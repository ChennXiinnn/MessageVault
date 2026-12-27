package com.messagevault.app.data.repo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.AtomicFile
import com.messagevault.app.core.WhatsAppCopyParser
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdResult
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.chat.ChatAction
import com.messagevault.app.core.chat.ChatBodies
import com.messagevault.app.core.chat.ChatChange
import com.messagevault.app.core.chat.ChatEngine
import com.messagevault.app.core.chat.ChatEntry
import com.messagevault.app.core.chat.ChatFacts
import com.messagevault.app.core.chat.ChatFiltered
import com.messagevault.app.core.chat.ChatGroup
import com.messagevault.app.core.chat.ChatIntent
import com.messagevault.app.core.chat.ChatJudged
import com.messagevault.app.core.chat.ChatLog
import com.messagevault.app.core.chat.ChatMe
import com.messagevault.app.core.chat.ChatMemory
import com.messagevault.app.core.chat.ChatReader
import com.messagevault.app.core.chat.ChatReply
import com.messagevault.app.core.chat.ChatSelf
import com.messagevault.app.core.chat.ChatSheet
import com.messagevault.app.core.otak.OtakChoice
import com.messagevault.app.core.otak.OtakTurn
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.ReportsStamp
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import com.messagevault.app.service.ReaderMonitor
import java.io.File
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Obrolan dengan asisten: menyiapkan fakta dari laporan di HP, menjawab lewat [ChatEngine], lalu mengerjakan yang diminta (belajar, memasukkan,
 * menghapus, menyalin). Yang terakhir dikerjakan selalu bisa dibatalkan. Obrolannya disimpan terenkripsi di HP ini saja dan ikut terhapus
 * bersama seluruh arsip.
 */
class AssistantChat(
    private val context: Context,
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val settings: SettingsRepository,
    private val bd: BdRepository,
    private val assistant: AssistantRepository,
    private val knowledge: KnowledgeStore,
    private val unitBook: UnitBookStore,
    private val intake: ReportIntake,
    private val reader: ReaderMonitor,
    private val scope: CoroutineScope,
    /** Laporannya sudah disalin dari sini, jadi kabar "laporan baru" tidak perlu lagi. */
    private val onCopied: () -> Unit = {},
    /** Model bahasa bawaan untuk obrolan bebas dan permintaan menulis; null = tidak dipakai. */
    private val otak: OtakWriter? = null,
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
    /** Hasil Cek sheet; true = diperbarui dulu dari server. Null = HP ini belum boleh membukanya. */
    private val sheet: suspend (Boolean) -> SheetCheck? = { null }
) {
    private class Undo(val what: String, val run: suspend () -> Unit)
    private class Reports(val stamp: ReportsStamp, val skill: Long, val prefixes: List<String>, val items: List<BdItem>, val records: List<BdRecord>, val filtered: List<BdItem>)

    private val folder = File(context.filesDir, "assistant").apply { mkdirs() }
    private val file = AtomicFile(File(folder, "obrolan.bin"))

    /** Nama pengguna, panggilan asisten, dan catatan titipan. Hanya di HP ini: tidak ikut dibagikan maupun dicadangkan. */
    private val meFile = AtomicFile(File(folder, "pengguna.bin"))
    private val turn = Mutex()
    private val loading = Mutex()
    private val _entries = MutableStateFlow<List<ChatEntry>?>(null)
    private val _busy = MutableStateFlow(false)
    private val _open = MutableSharedFlow<ChatAction.Page>(extraBufferCapacity = 4)

    /** Null selama obrolan tersimpannya masih dibuka. */
    val entries: StateFlow<List<ChatEntry>?> = _entries.asStateFlow()
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Jawaban yang sedang ditulis model bahasa bawaan, kalimat demi kalimat; kosong = sedang dipikirkan, null = tidak sedang menulis. */
    val writing: StateFlow<String?> get() = _writing
    private val _writing = MutableStateFlow<String?>(null)

    @Volatile
    private var stopping = false

    /** Cukup sampai di situ: kalimat yang sudah utuh menjadi jawabannya. */
    fun stopWriting() {
        stopping = true
    }

    /** Halaman yang diminta dibuka lewat obrolan. */
    val open: SharedFlow<ChatAction.Page> = _open.asSharedFlow()

    @Volatile
    private var me: ChatMe? = null
    private var memory = ChatMemory()
    private var last: Undo? = null
    private val skipped = HashSet<Long>()
    private val bodies = ChatBodies()

    @Volatile
    private var cache: Reports? = null

    /** Keadaan pembaca dan ketepatan asisten; disiapkan selama halamannya terlihat supaya jawabannya tidak menunggu. */
    private val surroundings: Flow<Pair<ChatReader, ChatSelf>> = combine(reader.state, bd.observeReaderGroups(), assistant.observeProgress(), assistant.observeTrainings(1)) { r, groups, p, trainings ->
        val counts = db.assistantDao().verdictsSince(r.facts.now - BdRepository.DAY_MS).associate { it.id to it.senders }
        ChatReader(
            problem = r.report.title.takeIf { !r.report.ok }, advice = r.report.message.takeIf { !r.report.ok }, read24h = r.facts.read24h, hidden24h = r.facts.hidden24h,
            reports24h = counts[0L] ?: 0, checks24h = counts[1L] ?: 0, others24h = counts[2L] ?: 0, lastReadAt = r.facts.lastReadAt,
            groups = groups.map { ChatGroup(it.title, it.selected, it.read, it.senders, it.hidden, if (it.waiting) 0 else it.lastAt) }
        ) to ChatSelf(p.percent, p.checked, p.level, p.next, p.lessons, p.fieldLessons, p.phrases, trainings.firstOrNull()?.at, p.replies)
    }.flowOn(Dispatchers.Default)
    val around: StateFlow<Pair<ChatReader, ChatSelf>?> = surroundings.stateIn(scope, SharingStarted.WhileSubscribed(60_000), null)

    // =====================================================================
    // Membuka dan menyimpan obrolan
    // =====================================================================

    /** Dipanggil saat halamannya dibuka: obrolan lama ditampilkan, disapa bila sudah berganti shift, dan laporannya disiapkan. */
    fun prepare() {
        knowledge.prepare()
        if (otak != null) scope.launch { runCatching { otak.prepare() } }
        scope.launch(Dispatchers.Default) {
            try {
                val list = load()
                val now = System.currentTimeMillis()
                val tail = list.lastOrNull()
                val stale = tail == null || BdFilter.currentShift(tail.at, zoneProvider()) != BdFilter.currentShift(now, zoneProvider())
                if (stale || tail?.greeting == true) turn.withLock {
                    val current = _entries.value.orEmpty()
                    if (current.lastOrNull() !== tail) return@withLock
                    val reply = ChatEngine.greet(facts(now), memory, first = current.none { !it.greeting })
                    _entries.value = (if (tail?.greeting == true) current.dropLast(1) else current) + ChatEntry(nextId(), now, reply = reply, greeting = true)
                } else facts(now)
            } catch (_: Exception) {
                // Kunci belum siap atau basis data sedang dibuka: obrolannya tetap bisa dipakai, sapaannya menyusul.
                if (_entries.value == null) _entries.value = emptyList()
            }
        }
    }

    private suspend fun load(): List<ChatEntry> = loading.withLock {
        _entries.value ?: withContext(Dispatchers.IO) {
            if (!file.baseFile.exists()) return@withContext emptyList()
            crypto.ensureReady()
            try {
                ChatLog.decode(crypto.decryptBytes(file.readFully(), Field.CHAT).toString(Charsets.UTF_8))
            } catch (_: Exception) {
                emptyList()
            }
        }.also { _entries.value = it }
    }

    private suspend fun save() = withContext(Dispatchers.IO) {
        val list = _entries.value.orEmpty()
        if (list.all { it.greeting }) file.delete() else write(file, ChatLog.encode(list))
    }

    /** Bila penyimpanannya penuh, isinya tetap terlihat sampai aplikasi ditutup. */
    private suspend fun write(target: AtomicFile, text: String): Unit = withContext(Dispatchers.IO) {
        val bytes = crypto.encryptBytes(text.toByteArray(), Field.CHAT)
        val stream = target.startWrite()
        try {
            stream.write(bytes)
            target.finishWrite(stream)
        } catch (_: IOException) {
            target.failWrite(stream)
        }
    }

    private suspend fun user(): ChatMe = me ?: withContext(Dispatchers.IO) {
        if (!meFile.baseFile.exists()) return@withContext ChatMe()
        try {
            ChatMe.decode(crypto.decryptBytes(meFile.readFully(), Field.CHAT).toString(Charsets.UTF_8))
        } catch (_: Exception) {
            ChatMe()
        }
    }.also { me = it }

    private suspend fun keep(next: ChatMe) {
        me = next
        if (next == ChatMe()) meFile.delete() else write(meFile, next.encode())
    }

    /** Arsipnya dihapus seluruhnya: obrolan, nama, dan catatannya ikut terhapus. */
    fun clear() {
        file.delete()
        meFile.delete()
        me = null
        _entries.value = null
        memory = ChatMemory()
        last = null
        cache = null
        skipped.clear()
    }

    private fun nextId(): Long = (_entries.value?.maxOfOrNull { it.id } ?: -1) + 1

    private fun add(question: String? = null, reply: ChatReply? = null) {
        _entries.value = (_entries.value.orEmpty() + ChatEntry(nextId(), System.currentTimeMillis(), question, reply)).takeLast(ChatLog.KEEP)
    }

    // =====================================================================
    // Bertanya
    // =====================================================================

    /** Berjalan di luar halamannya, jadi laporan yang sedang dimasukkan tidak terpotong bila pengguna pindah menu. */
    fun send(text: String) {
        scope.launch { ask(text) }
    }

    suspend fun ask(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        load()
        turn.withLock {
            add(question = text)
            _busy.value = true
            val reply = try {
                withContext(Dispatchers.Default) { answer(text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChatReply("Maaf, itu gagal dikerjakan: ${e.message ?: e.javaClass.simpleName}.", memory = memory.copy(pending = null), understood = false)
            } finally {
                _busy.value = false
            }
            memory = reply.memory
            if (reply.action == ChatAction.Clear) _entries.value = emptyList()
            add(reply = reply)
            save()
        }
    }

    private suspend fun answer(text: String): ChatReply {
        crypto.ensureReady()
        val now = System.currentTimeMillis()
        if (ChatSheet.about(text)) runCatching { sheet(true) }
        val read = bd.reader(now)
        val engine = ChatEngine(assistant.phrases()) { t -> judged(t, read(t)) }
        var r = engine.reply(text, memory, facts(now))
        // Saran komponen dilatih saat aplikasinya baru dibuka: ditunggu sebentar, bukan dijawab "belum ada".
        if (r.memory.intent == ChatIntent.KOMPONEN && (knowledge.state.value as? KnowledgeStore.State.Ready)?.let { it.components == null && it.knowledge.hasRules } == true) {
            knowledge.prepare()
            withTimeoutOrNull(20_000) { knowledge.state.first { (it as? KnowledgeStore.State.Ready)?.components != null } }
            r = engine.reply(text, memory, facts(now))
        }
        return write(text, perform(r, now), memory, now)
    }

    /**
     * Obrolan bebas, pertanyaan umum, dan permintaan menulis disusun model bahasa bawaan, dengan fakta dari laporan. Pertanyaan tentang isi laporan tetap
     * dijawab dengan hitungan pasti ([OtakChoice]). Bila modelnya tidak ada atau tulisannya tidak layak, [r] yang dipakai.
     */
    private suspend fun write(text: String, r: ChatReply, before: ChatMemory, now: Long): ChatReply {
        OtakChoice.recall(text, r, turns(now))?.let { return it }
        if (otak == null) return r
        val ask = OtakChoice.of(text, r, before, facts(now), turns(now)) ?: return r
        if (!otak.available()) return r
        stopping = false
        _writing.value = ""
        val written = try {
            otak.write(ask, { stopping }) { _writing.value = it }
        } finally {
            _writing.value = null
        } ?: return if (stopping) OtakChoice.stopped(r) else r
        return OtakChoice.answer(ask, r, written)
    }

    /** Percakapan terakhir, untuk melanjutkan yang sedang dibahas. */
    private fun turns(now: Long): List<OtakTurn> {
        val list = _entries.value.orEmpty().filter { !it.greeting && now - it.at < TALK_MS }
        return list.mapIndexedNotNull { i, e -> e.question?.let { q -> list.getOrNull(i + 1)?.reply?.text?.takeIf { it.isNotBlank() }?.let { OtakTurn(q, it) } } }.takeLast(4)
    }

    private fun judged(text: String, read: Pair<BdResult, List<BdSheet>>): ChatJudged {
        val (r, sheets) = read
        val sheet = sheets.firstOrNull()
        return ChatJudged(text, r.verdict, r.units.map { it.code }, BdCategory.of(sheet?.job ?: r.job, sheet?.status ?: r.status).label, sheet?.headline?.replace('\n', ' '), r.reasons)
    }

    private suspend fun reports(now: Long): Reports {
        val stamp = bd.stamp()
        val skill = db.assistantDao().activeTraining()?.id ?: 0
        val prefixes = settings.current().bdUnitPrefixes()
        cache?.let { if (it.stamp == stamp && it.skill == skill && it.prefixes == prefixes) return it }
        val items = bd.loadHistory()
        bodies.clear()
        return Reports(stamp, skill, prefixes, items, items.flatMap { it.records() }, bd.loadFiltered(now)).also { cache = it }
    }

    private suspend fun facts(now: Long): ChatFacts {
        val r = reports(now)
        val known = knowledge.state.value.let { s -> if (s == KnowledgeStore.State.Loading) withTimeoutOrNull(3_000) { knowledge.state.first { it != KnowledgeStore.State.Loading } } else s } as? KnowledgeStore.State.Ready
        val book = unitBook.current()
        val (reading, self) = around.value ?: withTimeoutOrNull(3_000) { around.first { it != null } } ?: (null to ChatSelf())
        return ChatFacts(
            r.records, now, zoneProvider(), r.filtered.map { ChatFiltered(it.id, it.text, it.sender, it.sentAt, kindOf(it), it.reasons) }, known?.knowledge, known?.components, self, reading, r.prefixes, bodies,
            book, unitBook.allPlaces(known?.knowledge, book), user(), assistant.replies(), brain = otak?.available() == true, sheet = sheet(false)
        )
    }

    private fun kindOf(item: BdItem): String = when {
        item.deletedByUser -> "Anda hapus"
        item.intent == BdIntent.INFO -> "info operasional"
        item.intent == BdIntent.HSE -> "keselamatan"
        item.intent == BdIntent.TUGAS || item.rule == 4 -> "permintaan dan pertanyaan"
        else -> "obrolan"
    }

    // =====================================================================
    // Mengerjakan yang diminta
    // =====================================================================

    private suspend fun perform(r: ChatReply, now: Long): ChatReply = when (val a = r.action) {
        null -> r
        is ChatAction.Teach -> {
            val taught = a.texts.map { bd.teach(it, a.report, now) }
            last = Undo("Pelajaran itu") { taught.asReversed().forEach { bd.undo(it) } }
            val still = !a.report && bd.reader(now).let { read -> a.texts.any { read(it).first.verdict == BdVerdict.LAPORAN } }
            ChatEngine.taught(a.texts, a.report, taught.sumOf { it.similar }, still, r.memory)
        }
        is ChatAction.Insert -> insert(a, r, now)
        is ChatAction.Remove -> {
            val undo = bd.delete(a.ids, wrongReport = a.wrong, now)
            last = Undo("Penghapusan itu") { bd.undo(undo) }
            (if (a.wrong) ChatEngine.deleted(undo.previous.size) else ChatEngine.removed(undo.previous.size + undo.alsoHidden)).copy(memory = r.memory)
        }
        is ChatAction.Answer -> {
            bd.answer(a.itemId, a.report, now = now)
            last = Undo("Jawaban tadi") { bd.undoAnswer(a.itemId) }
            practice(first = false, answered = true, r.memory, now)
        }
        is ChatAction.ChooseUnit -> {
            val typed = a.typed
            val choice = if (typed == null) null else bd.chooseUnit(a.itemId, typed, now)
            when {
                typed == null -> {
                    bd.skipUnit(a.itemId, now)
                    practice(first = false, answered = true, r.memory, now)
                }
                choice == null -> ChatEngine.notUnit(typed, a.itemId, r.memory)
                else -> {
                    last = Undo("Unit yang tadi dipilih") { bd.undo(choice) }
                    practice(first = false, answered = true, r.memory, now)
                }
            }
        }
        is ChatAction.Edit -> edit(a, r, now)
        is ChatAction.TeachReply -> {
            val before = assistant.keepReply(a.question, a.answer, now)
            last = Undo("Balasan itu") { if (before == null) assistant.forgetReply(a.question) else assistant.keepReply(a.question, before, now) }
            ChatEngine.replyTaught(a.question, a.answer).copy(memory = r.memory)
        }
        is ChatAction.Remember -> {
            val before = user()
            keep(a.me)
            last = Undo("Catatan itu") { keep(before) }
            ChatReply(a.what, memory = r.memory, chips = if (a.me.notes.size > before.notes.size) listOf("Apa yang kamu ingat tentang saya?") else emptyList())
        }
        is ChatAction.Spelling -> {
            val done = bd.learnSpelling(a.entry, now)
            last = Undo("Ejaan unit itu") { bd.restoreSpellings(done.before) }
            ChatEngine.spelled(done.entry, done.reread).copy(memory = r.memory)
        }
        is ChatAction.Skip -> {
            skipped += a.itemId
            practice(first = false, answered = false, r.memory, now)
        }
        is ChatAction.Phrase -> r.also { assistant.keepPhrase(a.text, a.intent, now) }
        is ChatAction.CopyReports -> {
            val batch = bd.buildCopy(a.ids, now)
            if (batch.count == 0) ChatReply("Tidak ada laporan yang siap disalin.", memory = r.memory)
            else {
                toClipboard("Laporan BD", batch.text)
                bd.markCopied(batch.ids, now)
                onCopied()
                last = Undo("Tanda sudah disalin") { bd.unmarkCopied(batch.ids) }
                ChatEngine.copied(batch.count).copy(memory = r.memory)
            }
        }
        is ChatAction.CopyText -> r.also { toClipboard("Dari asisten", a.text) }
        is ChatAction.Open -> r.also { _open.tryEmit(a.page) }
        ChatAction.Undo -> {
            val u = last
            last = null
            u?.run?.invoke()
            ChatEngine.undone(u?.what).copy(memory = r.memory.copy(pending = null))
        }
        ChatAction.Clear -> r
        ChatAction.Practice -> practice(first = true, answered = false, r.memory, now)
    }

    /** Pembetulan lewat obrolan dikerjakan sama seperti di lembar laporannya, jadi langsung dipelajari juga. */
    private suspend fun edit(a: ChatAction.Edit, r: ChatReply, now: Long): ChatReply {
        val done: String
        when (val c = a.change) {
            is ChatChange.Unit -> {
                val choice = bd.chooseUnit(a.itemId, c.typed, now, of = a.unit) ?: return ChatEngine.notUnit(c.typed, a.itemId, r.memory).copy(memory = r.memory.copy(pending = null), chips = emptyList())
                last = Undo("Penggantian unit") { bd.undo(choice) }
                done = choice.message
            }
            is ChatChange.Kind -> {
                val before = bd.before(a.itemId) ?: return ChatEngine.gone(r.memory)
                val similar = bd.setKind(a.itemId, a.unit?.takeIf { before.several }, c.kind, now)
                last = Undo("Perubahan jenis") { bd.undo(before) }
                done = ChatEngine.kindChanged(a.unit, c.kind, similar)
            }
            is ChatChange.Field -> {
                val before = bd.before(a.itemId) ?: return ChatEngine.gone(r.memory)
                val learned = bd.editField(a.itemId, a.unit?.takeIf { before.several }, c.part, c.value, now)
                last = Undo("Perubahan isian") { bd.undo(before) }
                done = ChatEngine.fieldChanged(a.unit, c.part, c.value, learned)
            }
        }
        val now2 = bd.loadHistory().firstOrNull { it.id == a.itemId }
        return ChatEngine.edited(done, now2?.records().orEmpty(), copied = now2?.closed == true, r.memory)
    }

    private suspend fun toClipboard(label: String, text: String) = withContext(Dispatchers.Main) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private suspend fun practice(first: Boolean, answered: Boolean, m: ChatMemory, now: Long): ChatReply {
        val r = reports(now)
        val left = assistant.doubtful(r.items.filter { !it.closed } + r.filtered, skipped, now)
        val q = left.firstOrNull() ?: return ChatEngine.practiceDone(answered).copy(memory = m)
        val from = "${q.sender}, ${BdStory.clock(q.sentAt, zoneProvider())}"
        val ask = q.unitAsk
        // Kabar tanpa kode unit: laporan yang mungkin dibalas disebut beserta masalahnya.
        val open = q.replyOptions.filter { it.unit != null }.joinToString("") { "\n• ${it.unit}: ${it.quote.ifBlank { "problem tidak tertulis" }}, dari ${it.sender} ${BdStory.clock(it.at, zoneProvider())}" }
        return if (q.asksUnit && ask != null) ChatEngine.practiceUnit(q.id, q.text, from, ask.note + if (open.isEmpty()) "" else ":$open\nLaporan yang mana", q.unitOptions, left.size, m, first)
        else ChatEngine.practice(q.id, q.text, from, left.size, m, first)
    }

    /** Pesan yang ditempel masuk ke grupnya seperti pesan biasa, jadi yang sudah pernah terbaca tidak digandakan. */
    private suspend fun insert(a: ChatAction.Insert, r: ChatReply, now: Long): ChatReply {
        val draft = intake.fromCopiedText(a.text, now)
        val typed = draft.chat.messages.singleOrNull()?.takeIf { it.sender == WhatsAppCopyParser.UNKNOWN_SENDER }
        val chosen = draft.groups.filter { it.selected }
        fun named(name: String?): BdGroupChoice? = draft.groups.filter { it.title == name }.let { same -> same.firstOrNull { it.selected } ?: same.firstOrNull() }
        var group = if (a.group != null) named(a.group) else draft.group
        if (group == null && a.group == null) {
            val titles = chosen.ifEmpty { draft.groups.sortedByDescending { it.lastMessageAt } }.map { it.title }.distinct()
            if (titles.size > 1) return ChatEngine.askGroup(a.text, titles, r.memory)
            group = named(titles.singleOrNull())
        }
        val before = bd.loadHistory().map { it.id }.toSet()
        val window = now - (draft.chat.firstTimestamp ?: now) + 60_000L
        val result = intake.accept(draft, group, a.group ?: "Dari obrolan", window, now)
        // Satu pesan yang diketik lalu dipastikan sendiri: masuk apa pun penilaian penyaringnya, dan menjadi pelajaran.
        if (typed != null) bd.confirmReport(result.conversationId, typed.body, now)
        val added = bd.loadHistory().map { it.id }.filter { it !in before }
        if (added.isNotEmpty()) last = Undo("Laporan yang tadi dimasukkan") { bd.delete(added, wrongReport = true) }
        val done = ChatEngine.inserted(result.read, added.size, result.group)
        return done.copy(lines = r.lines, chips = if (added.isEmpty()) done.chips else done.chips + "Batalkan yang tadi", memory = r.memory.copy(pending = null))
    }

    private companion object {
        /** Obrolan yang lebih lama dari ini dianggap sudah selesai. */
        const val TALK_MS = 3 * 3_600_000L
    }
}
