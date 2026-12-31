package com.messagevault.app.data.sheet

import android.content.Context
import android.util.AtomicFile
import com.messagevault.app.core.Json
import com.messagevault.app.core.send.SendLink
import com.messagevault.app.core.send.SendRetry
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.sheet.AskQuestion
import com.messagevault.app.core.sheet.AskedMessage
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.EarlyEnd
import com.messagevault.app.core.sheet.EarlyFinding
import com.messagevault.app.core.sheet.EarlyForm
import com.messagevault.app.core.sheet.EarlyReply
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.ReadyDay
import com.messagevault.app.core.sheet.ReadyRow
import com.messagevault.app.core.sheet.ReportDay
import com.messagevault.app.core.sheet.SearchResult
import com.messagevault.app.core.sheet.SheetAnswer
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.SheetCopies
import com.messagevault.app.core.sheet.SheetLessons
import com.messagevault.app.core.sheet.SheetLogRow
import com.messagevault.app.core.sheet.SheetProtocol
import com.messagevault.app.core.sheet.SheetPulse
import com.messagevault.app.core.sheet.SheetReply
import com.messagevault.app.core.sheet.SheetSnapshot
import com.messagevault.app.core.sheet.UnitBoard
import com.messagevault.app.data.net.BaseControlClient
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.send.SendStore
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Keadaan Pantauan untuk ditampilkan. */
data class SheetState(
    val access: Access = Access.LOADING,
    val check: SheetCheck? = null,
    /** Kapan [check] diambil dari server; 0 = belum pernah. */
    val checkedAt: Long = 0,
    val loading: Boolean = false,
    /** Permintaan terakhir gagal karena ini; [check] tetap hasil sebelumnya. */
    val trouble: SendTrouble? = null,
    val detail: String? = null,
    val copies: SheetCopies = SheetCopies(),
    val pulse: SheetPulse? = null,
    /** Terakhir kali belajar dari sheet. */
    val learnedAt: Long = 0,
    /** Pesan grup yang belum pasti; null = belum dimuat, atau websitenya belum bisa. */
    val asked: List<AskedMessage>? = null
) {
    /** Keadaan semua unit dengan patokan sheet; null = belum tersambung, sheetnya belum terbaca, atau website versi sebelumnya. */
    val board: UnitBoard? by lazy { check?.takeIf { access == Access.READY && it.setup.readAt > 0 }?.units?.with(asked) }

    enum class Access {
        LOADING,

        /** Belum tersambung ke server Base Control. */
        NOT_LINKED,

        /** Tersambung, tetapi masuknya sebelum ada Cek sheet: perlu masuk sekali lagi. */
        NOT_ALLOWED,

        /** Sudah masuk lagi, tetapi websitenya belum versi yang punya Cek sheet. */
        NOT_SUPPORTED,
        READY;

        companion object {
            fun of(loaded: Boolean, link: SendLink?): Access = when {
                !loaded -> LOADING
                link == null -> NOT_LINKED
                !link.sheet -> if (link.sheetAsked) NOT_SUPPORTED else NOT_ALLOWED
                else -> READY
            }
        }
    }

    /** Jumlah temuan yang terbaru diketahui; null = belum pernah dicek. */
    val counts: Map<FindingKind, Int>? get() = check?.counts() ?: pulse?.counts

    /** Temuan awal yang masih menunggu info. */
    val early: Int get() = check?.early?.size ?: pulse?.early ?: 0
}

/**
 * Hasil menjawab satu temuan: kalimat untuk ditampilkan, dan [undo] bila bisa diurungkan. [same] = unitnya masih punya BD lain, jadi ditanyakan dulu
 * apakah kejadian yang sama.
 */
data class SheetAnswered(val ok: Boolean, val text: String, val undo: String? = null, val same: EarlyReply.Same? = null)

/**
 * Pantauan di HP: chat grup, laporan, dan Google Sheet Base Control yang saling dicocokkan server, diambil dari server yang disetujui pengguna. HP
 * tidak membuka Google Sheet sendiri dan tidak pernah menulis ke sana.
 *
 * Juga mengambil baris sheet yang baru, supaya asisten belajar tiap hari dari yang benar-benar ditulis Base Control.
 */
class SheetChecker(
    context: Context,
    private val send: SendStore,
    private val client: BaseControlClient,
    private val knowledge: KnowledgeStore,
    private val crypto: CryptoManager,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    folder: String = "kirim"
) {
    /** Salah Ready yang baru ketahuan, sekali tiap temuan. */
    var onWrongReady: suspend (List<Finding>) -> Unit = {}

    /** Baris sheet yang baru atau berubah sejak terakhir belajar; bukan saat pertama kali. */
    var onNewRows: suspend (List<SheetLogRow>) -> Unit = {}

    /** Tokennya ditolak server: pengirim laporan yang menanganinya, seperti saat mengirim. */
    var onExpired: suspend () -> Unit = {}

    /** Temuan awal yang masih menunggu, tiap kali hasilnya diambil: pengingatnya dijadwalkan ulang. */
    var onEarly: (List<EarlyFinding>) -> Unit = {}

    /** Halamannya sedang dibuka, jadi tidak perlu diberitahukan lagi. */
    val watching: Boolean get() = watchers.get() > 0

    /** Yang diingat antarproses. */
    private data class Kept(
        val address: String = "", val at: Long = 0, val text: String = "", val copies: SheetCopies = SheetCopies(), val told: List<String> = emptyList(),
        val learnedAt: Long = 0, val afreshAt: Long = 0
    )

    private data class Live(val check: SheetCheck? = null, val loading: Boolean = false, val trouble: SendTrouble? = null, val detail: String? = null, val pulse: SheetPulse? = null)

    private val file = AtomicFile(File(File(context.filesDir, folder), "cek_sheet.bin"))
    private val fileMutex = Mutex()
    private val checking = Mutex()
    private val learning = Mutex()
    private var opened = false
    private val kept = MutableStateFlow(Kept())
    private val live = MutableStateFlow(Live())
    private val watchers = AtomicInteger()

    /** Pesan grup yang belum pasti menurut website; null = belum dimuat, atau websitenya belum bisa. */
    private val questions = MutableStateFlow<List<AskedMessage>?>(null)

    val state: Flow<SheetState> = combine(send.loaded, send.link, kept, live, questions) { loaded, link, k, l, q ->
        val access = SheetState.Access.of(loaded, link)
        if (access != SheetState.Access.READY) SheetState(access)
        else SheetState(access, l.check, if (l.check == null) 0 else k.at, l.loading, l.trouble ?: link?.trouble?.takeIf { it.retry == SendRetry.SIGN_IN }, l.detail, k.copies, l.pulse, k.learnedAt, q)
    }.distinctUntilChanged()

    /** Website-nya sudah menghitung keadaan semua unit, jadi Cek laporan berisi itu. False juga selama hasil terakhirnya belum dibuka; lihat [latest]. */
    val hasUnits: Boolean get() = live.value.check?.units != null

    /** Sambungan yang boleh membuka Cek sheet; sekaligus membuka hasil terakhir yang tersimpan. */
    private suspend fun ready(): SendLink? {
        send.load()
        open()
        val link = send.link.value?.takeIf { it.sheet && it.trouble?.retry != SendRetry.SIGN_IN } ?: return null
        if (kept.value.address != link.address) {
            live.value = Live()
            questions.value = null
            keep { Kept(link.address) }
        }
        return link
    }

    private suspend fun open() = fileMutex.withLock {
        if (opened) return@withLock
        val k = withContext(Dispatchers.IO) {
            try {
                if (!file.baseFile.exists()) null
                else {
                    crypto.ensureReady()
                    val o = Json.parse(crypto.decrypt(file.readFully(), Field.SHEET_CHECK)) as Map<*, *>
                    fun n(key: String) = (o[key] as? Double)?.toLong() ?: 0L
                    Kept(
                        o["address"] as? String ?: "", n("at"), o["text"] as? String ?: "", SheetCopies.decode(o["copies"] as? String ?: "[]").fresh(now()),
                        (o["told"] as? List<*>).orEmpty().filterIsInstance<String>(), n("learned"), n("afresh")
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
        if (k != null) {
            kept.value = k
            val check = withContext(Dispatchers.Default) { SheetCheck.parse(k.text) }
            if (check != null) live.update { it.copy(check = it.check ?: check) }
        }
        opened = true
    }

    private suspend fun keep(edit: (Kept) -> Kept) = fileMutex.withLock {
        val k = edit(kept.value)
        if (k == kept.value) return@withLock
        kept.value = k
        withContext(Dispatchers.IO) {
            file.baseFile.parentFile?.mkdirs()
            val bytes = crypto.encrypt(
                Json.write(mapOf("address" to k.address, "at" to k.at, "text" to k.text, "copies" to k.copies.encode(), "told" to k.told, "learned" to k.learnedAt, "afresh" to k.afreshAt)), Field.SHEET_CHECK
            )
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                file.finishWrite(stream)
            } catch (_: IOException) {
                // Penyimpanan penuh: tetap berlaku di memori.
                file.failWrite(stream)
            }
        }
    }

    private suspend fun failed(f: SheetReply.Failed) {
        live.update { it.copy(trouble = f.trouble, detail = f.detail) }
        if (f.trouble == SendTrouble.EXPIRED) onExpired()
    }

    // ------------------------------------------------------------------ hasil cek

    /** Mengambil hasil terbaru. Mengembalikan false bila gagal; alasannya ada di [state]. */
    suspend fun refresh(): Boolean {
        val link = ready() ?: return false
        return checking.withLock {
            live.update { it.copy(loading = true) }
            try {
                when (val r = client.check(link.address, link.token)) {
                    is SheetReply.Ok -> {
                        take(r.value)
                        // Yang belum pasti ikut di unitnya. Bila tidak ada yang ditanyakan, tidak perlu diminta.
                        if (r.value.check.units != null) loadAsked(r.value.check.watch?.fresh?.toCheck ?: 0)
                        true
                    }
                    is SheetReply.Failed -> {
                        failed(r)
                        false
                    }
                }
            } finally {
                live.update { it.copy(loading = false) }
            }
        }
    }

    private suspend fun take(s: SheetSnapshot) {
        live.update { it.copy(check = s.check, trouble = null, detail = null) }
        val wrong = s.check.findings.filter { it.kind == FindingKind.WRONG_READY }
        val fresh = wrong.filter { it.id !in kept.value.told }
        keep { k -> k.copy(at = now(), text = s.text, copies = k.copies.fresh(now()), told = (k.told.filter { id -> wrong.any { it.id == id } } + fresh.map { it.id }).distinct()) }
        // Sedang dibuka: sudah terlihat, tidak perlu diberitahukan lagi.
        if (fresh.isNotEmpty() && watchers.get() == 0) onWrongReady(fresh)
        runCatching { onEarly(s.check.early) }
    }

    /** Selama dikumpulkan (layarnya terbuka), hasilnya diperbarui sendiri. */
    fun watch(): Flow<Unit> = flow {
        while (true) {
            refresh()
            emit(Unit)
            delay(REFRESH_MS)
        }
    }.onStart { watchers.incrementAndGet() }.onCompletion { watchers.decrementAndGet() }

    /**
     * Hasil terakhir, diperbarui sendiri selama dikumpulkan: dipakai Beranda, daftar pesan grup, dan lembar satu laporan. Tanpa ini "Di sheet baris 12" baru
     * muncul sesudah Pantauan dibuka, karena jumlah temuannya bisa tetap sama walau satu barisnya baru diketik.
     */
    fun followed(): Flow<SheetState> = channelFlow {
        launch { state.collect { send(it) } }
        while (true) {
            if (ready() != null && now() - kept.value.at > ASK_GAP_MS) refresh()
            delay(FOLLOW_MS)
        }
    }

    /** Hasil terakhir untuk asisten; dengan [fresh] diambil dulu yang baru. Tanpa sinyal: yang tersimpan. */
    suspend fun latest(fresh: Boolean): SheetCheck? {
        ready() ?: return null
        if (fresh && now() - kept.value.at > ASK_GAP_MS) withTimeoutOrNull(ASK_WAIT_MS) { refresh() }
        return live.value.check
    }

    /** Jumlah temuan yang ikut di jawaban kiriman laporan. */
    fun onPulse(pulse: SheetPulse) {
        val old = live.value.pulse
        live.update { it.copy(pulse = pulse) }
        if (old != null && old.version == pulse.version && old.counts == pulse.counts) return
        scope.launch {
            open()
            val check = live.value.check
            if (watchers.get() > 0 || pulse.wrong.any { it !in kept.value.told } || old != null && pulse.counts != check?.counts() || pulse.early != (check?.early?.size ?: 0)) refresh()
            learn()
        }
    }

    /** Aplikasinya dibuka. */
    fun onOpened() {
        scope.launch {
            open()
            learn()
        }
    }

    // ------------------------------------------------------------------ menjawab dan mengatur

    suspend fun answer(finding: Finding, answer: SheetAnswer, label: String = "", form: EarlyForm? = null): SheetAnswered {
        val link = ready() ?: return SheetAnswered(false, "Belum tersambung ke website.")
        return when (val r = client.answer(link.address, link.token, SheetProtocol.answer(finding, answer, label, form))) {
            is SheetReply.Failed -> {
                failed(r)
                SheetAnswered(false, r.detail?.let { "$it." } ?: "${r.trouble.title}.")
            }
            is SheetReply.Ok -> {
                live.update { l -> l.copy(check = l.check?.let { c -> c.copy(findings = c.findings.filter { it.id != finding.id }) }) }
                scope.launch { refresh() }
                SheetAnswered(
                    true,
                    when {
                        r.value.isNotEmpty() -> "${finding.unit} mengikuti sheet: ${r.value.joinToString(", ")}."
                        answer == SheetAnswer.SAME -> "${finding.unit} dianggap BD yang sama dengan baris ${finding.maybe?.row}."
                        answer == SheetAnswer.YES -> "${finding.unit} dianggap kejadian yang sama."
                        answer == SheetAnswer.SPLIT -> "${finding.unit} dijadikan BD baru."
                        answer == SheetAnswer.AGAIN -> "${finding.unit} dijadikan BD baru, belum diinput."
                        answer == SheetAnswer.EARLY -> "${finding.unit} disimpan di Temuan awal."
                        answer == SheetAnswer.OPERATING -> "${finding.unit} dimasukkan ke Belum diinput."
                        answer == SheetAnswer.READY_AFTER_ALL -> "${finding.unit} dipastikan Ready."
                        answer == SheetAnswer.DISMISS -> "${finding.unit} tidak ditampilkan lagi."
                        else -> "Laporannya mengikuti sheet."
                    },
                    finding.undoId(answer) ?: if (answer == SheetAnswer.EARLY || answer == SheetAnswer.SPLIT || answer == SheetAnswer.AGAIN) DECISION + finding.unit else null
                )
            }
        }
    }

    /** Mengubah yang ditunggu sebuah Temuan awal. */
    suspend fun wait(e: EarlyFinding, form: EarlyForm): SheetAnswered = early(e.unit, SheetProtocol.wait(e.no, form))

    /** Memutuskan sebuah Temuan awal. [start] "9:55" hanya bila mekanik menyebut jam lain. */
    suspend fun end(e: EarlyFinding, end: EarlyEnd, start: String = "", into: String = "", force: Boolean = false): SheetAnswered = early(e.unit, SheetProtocol.end(e.no, end, start, into, force))

    /** Laporan ini bukan BD: dikeluarkan dari BD aktif dan Rekap, dan bisa diurungkan. */
    suspend fun notBd(f: Finding): SheetAnswered = f.report?.let { early(f.unit, SheetProtocol.end(it.no, EarlyEnd.NOT_BD, finding = f)) } ?: SheetAnswered(false, "Laporannya tidak ada.")

    private suspend fun early(unit: String, body: String): SheetAnswered {
        val link = ready() ?: return SheetAnswered(false, "Belum tersambung ke website.")
        return when (val r = client.early(link.address, link.token, body)) {
            is SheetReply.Failed -> {
                failed(r)
                SheetAnswered(false, r.detail?.let { "$it." } ?: "${r.trouble.title}.")
            }
            is SheetReply.Ok -> when (val v = r.value) {
                is EarlyReply.Same -> SheetAnswered(false, v.question, same = v)
                is EarlyReply.Done -> {
                    refresh()
                    SheetAnswered(true, "$unit: ${v.text}.", DECISION + unit)
                }
            }
        }
    }

    /** Kabar lewat radio atau telepon. Null = tersimpan. */
    suspend fun write(unit: String, problem: String, place: String, start: String, form: EarlyForm): String? {
        val link = ready() ?: return "Belum tersambung ke website."
        return when (val r = client.writeEarly(link.address, link.token, SheetProtocol.write(unit, problem, place, start, form))) {
            is SheetReply.Ok -> {
                refresh()
                null
            }
            is SheetReply.Failed -> {
                if (r.trouble == SendTrouble.EXPIRED) failed(r)
                r.detail?.let { "$it." } ?: "${r.trouble.title}. ${r.trouble.help}"
            }
        }
    }

    /** Semua pesan grup untuk satu unit di sekitar laporan [no]. */
    suspend fun chat(unit: String, no: String?): SheetReply<List<ChatQuote>> {
        val link = ready() ?: return SheetReply.Failed(SendTrouble.OFFLINE, "Belum tersambung ke website")
        return client.chat(link.address, link.token, unit, no)
    }

    // ------------------------------------------------------------------ per tanggal, cari, dan pesan yang belum pasti

    private suspend fun <T> ask(block: suspend (SendLink) -> SheetReply<T>): SheetReply<T> {
        val link = ready() ?: return SheetReply.Failed(SendTrouble.OFFLINE, "Belum tersambung ke website")
        return block(link).also { if (it is SheetReply.Failed && it.trouble == SendTrouble.EXPIRED) failed(it) }
    }

    /** Baris RFU satu tanggal dengan pesan grupnya; [date] null = tanggal terbaru di sheet. */
    suspend fun ready(date: String?): SheetReply<ReadyDay> = ask { client.ready(it.address, it.token, date) }

    suspend fun reports(date: String?): SheetReply<ReportDay> = ask { client.reports(it.address, it.token, date) }

    suspend fun search(query: String): SheetReply<SearchResult> = ask { client.search(it.address, it.token, query) }

    /** Memuat ulang pesan yang belum pasti. [waiting] = jumlahnya menurut website; 0 = tidak ada, jadi tidak perlu ditanyakan. */
    suspend fun loadAsked(waiting: Int? = null) {
        if (waiting == 0) questions.value = emptyList()
        else (ask { client.asked(it.address, it.token) } as? SheetReply.Ok)?.let { questions.value = it.value }
    }

    /** Keputusan satu baris RFU: 1 = memang Ready, -1 = belum Ready, 0 = dicabut. */
    suspend fun decideReady(row: ReadyRow, ready: Int): SheetAnswered = when (val r = ask { client.answer(it.address, it.token, SheetProtocol.decideReady(row.id, row.unit, row.report, ready)) }) {
        is SheetReply.Failed -> SheetAnswered(false, words(r))
        is SheetReply.Ok -> {
            scope.launch { refresh() }
            SheetAnswered(true, row.unit + if (ready > 0) " dipastikan Ready." else if (ready < 0) " dinyatakan belum Ready. Barisnya ada di Kerjakan." else ": keputusannya dicabut.")
        }
    }

    /** Hasil menjawab pesan yang belum pasti. [next] = masih ada pertanyaan lain untuk pesan yang sama. */
    data class Replied(val ok: Boolean, val text: String, val next: AskedMessage? = null, /** Pesannya sudah berubah atau sudah tidak ada: daftarnya perlu dimuat lagi. */ val stale: Boolean = false)

    private suspend fun reply(asked: AskedMessage, body: String, done: String): Replied = when (val r = ask { client.reply(it.address, it.token, body) }) {
        is SheetReply.Failed -> Replied(false, words(r), stale = r.trouble == SendTrouble.REJECTED)
        is SheetReply.Ok -> {
            scope.launch { refresh() }
            val next = AskedMessage.left(asked, r.value)
            questions.update { l -> l?.mapNotNull { if (it.id == asked.id) next else it } }
            Replied(true, done, next)
        }
    }

    suspend fun reply(asked: AskedMessage, question: AskQuestion, answer: Map<*, *>): Replied = reply(asked, SheetProtocol.reply(asked, question, answer), "${asked.unit.ifEmpty { "Pesannya" }} masuk ke daftar.")

    /** Bukan laporan; bisa dimasukkan lagi dengan [again]. */
    suspend fun drop(asked: AskedMessage): Replied = reply(asked, SheetProtocol.drop(asked.id, asked.version), "Dinyatakan bukan laporan.")

    /** Pesan yang ternyata bukan laporan, atau dimasukkan lagi. */
    suspend fun drop(id: String): SheetAnswered = kept(SheetProtocol.drop(id), "Dinyatakan bukan laporan.")

    suspend fun again(id: String, version: Long? = null): SheetAnswered = kept(SheetProtocol.again(id, version), "Dimasukkan lagi sebagai laporan.")

    private suspend fun kept(body: String, done: String): SheetAnswered = when (val r = ask { client.reply(it.address, it.token, body) }) {
        is SheetReply.Failed -> SheetAnswered(false, words(r))
        is SheetReply.Ok -> {
            scope.launch { refresh() }
            SheetAnswered(true, done)
        }
    }

    /** Kenapa sebuah bagian Pantauan tidak bisa dimuat. Website lama menolak alamat yang belum dikenalnya, dengan 404 atau dengan 403. */
    fun words(r: SheetReply.Failed): String =
        if (r.trouble == SendTrouble.NOT_READY || r.trouble == SendTrouble.FORBIDDEN && live.value.check?.newest.isNullOrEmpty()) NEEDS_NEW else r.detail?.let { "$it." } ?: "${r.trouble.title}. ${r.trouble.help}"

    /** [id] dari [SheetAnswered.undo], atau "*" untuk memunculkan lagi semua yang pernah dinyatakan benar. */
    suspend fun undo(id: String): SheetAnswered {
        val link = ready() ?: return SheetAnswered(false, "Belum tersambung ke website.")
        if (id.startsWith(DECISION)) {
            // Nomor keputusannya ada di hasil terbaru.
            refresh()
            val d = live.value.check?.watch?.lastDecision(id.removePrefix(DECISION)) ?: return SheetAnswered(false, "Tidak ada lagi yang bisa diurungkan.")
            return when (val r = client.undoDecision(link.address, link.token, d.id)) {
                is SheetReply.Failed -> {
                    failed(r)
                    SheetAnswered(false, r.detail?.let { "$it." } ?: "${r.trouble.title}.")
                }
                is SheetReply.Ok -> {
                    refresh()
                    SheetAnswered(true, "Diurungkan.")
                }
            }
        }
        return when (val r = client.answer(link.address, link.token, SheetProtocol.undo(id))) {
            is SheetReply.Failed -> {
                failed(r)
                SheetAnswered(false, r.detail?.let { "$it." } ?: "${r.trouble.title}.")
            }
            is SheetReply.Ok -> {
                refresh()
                SheetAnswered(true, "Ditampilkan lagi.")
            }
        }
    }

    /** Komponen atau CODE dipilih untuk satu laporan; salinannya langsung ikut berubah. Null = tersimpan, selain itu alasannya. */
    suspend fun pick(finding: Finding, column: String, value: String): String? {
        val link = ready() ?: return "Belum tersambung ke website."
        val report = finding.report ?: return "Laporannya tidak ada."
        fun put(f: Finding) = live.update { l -> l.copy(check = l.check?.let { c -> c.copy(findings = c.findings.map { if (it.id == f.id) f else it }) }) }
        val source = live.value.check?.source ?: return "Muat ulang dulu."
        put(finding.with(column, value, source))
        return when (val r = client.pick(link.address, link.token, SheetProtocol.pick(report.no, column, value))) {
            is SheetReply.Ok -> null
            is SheetReply.Failed -> {
                put(finding)
                failed(r)
                r.detail?.let { "$it." } ?: "${r.trouble.title}."
            }
        }
    }

    /** Link dan tab disimpan di server, jadi website dan HP selalu membaca sheet yang sama. Null = tersimpan. */
    suspend fun save(sheet: String, byMonth: Boolean, tab: String, units: String? = null): String? {
        val link = ready() ?: return "Belum tersambung ke website."
        return when (val r = client.setup(link.address, link.token, SheetProtocol.setup(sheet, byMonth, tab, units))) {
            is SheetReply.Ok -> {
                live.update { l -> l.copy(check = l.check?.copy(setup = r.value), trouble = null, detail = null) }
                scope.launch { refresh() }
                null
            }
            is SheetReply.Failed -> {
                if (r.trouble == SendTrouble.EXPIRED) failed(r)
                r.detail?.let { "$it." } ?: "${r.trouble.title}. ${r.trouble.help}"
            }
        }
    }

    /** Meminta sheetnya dibaca lagi. Null = diterima. */
    suspend fun readAgain(): String? {
        val link = ready() ?: return "Belum tersambung ke website."
        return when (val r = client.readAgain(link.address, link.token)) {
            is SheetReply.Ok -> null
            is SheetReply.Failed -> r.detail?.let { "$it." } ?: "${r.trouble.title}."
        }
    }

    suspend fun copied(findings: List<Finding>) {
        val check = live.value.check ?: return
        keep { it.copy(copies = it.copies.fresh(now()).with(findings, check, now())) }
    }

    // ------------------------------------------------------------------ belajar dari sheet

    /**
     * Mengambil baris sheet yang berubah sejak terakhir, paling sering tiap setengah jam kecuali [force]. Mengembalikan jumlah baris yang diterima,
     * atau null bila tidak jadi.
     */
    suspend fun learn(force: Boolean = false): Int? {
        val link = ready() ?: return null
        return learning.withLock {
            val k = kept.value
            if (!force && now() - k.learnedAt < LEARN_GAP_MS) return@withLock null
            // Sesekali dibaca ulang semuanya, supaya baris yang sudah dihapus dari sheet ikut hilang.
            val afresh = k.afreshAt == 0L || now() - k.afreshAt > AFRESH_MS
            val log = knowledge.sheetLog()
            val pages = ArrayList<SheetLessons>()
            var after = if (afresh) null else log.next
            while (pages.size < MAX_PAGES) {
                val r = client.lessons(link.address, link.token, after, if (afresh) 0 else log.peopleAt)
                if (r is SheetReply.Failed) {
                    if (r.trouble == SendTrouble.EXPIRED) failed(r)
                    // Dibaca ulang dari awal tetapi terputus: yang lama tetap dipakai.
                    if (afresh || pages.isEmpty()) return@withLock null
                    break
                }
                val page = (r as SheetReply.Ok).value
                pages += page
                after = page.next
                if (!page.more) break
            }
            knowledge.learn(pages, afresh)
            keep { it.copy(learnedAt = now(), afreshAt = if (afresh) now() else it.afreshAt) }
            val rows = pages.flatMap { it.rows }
            if (rows.isNotEmpty() && (!afresh || log.rows.isNotEmpty())) onNewRows(rows)
            rows.size
        }
    }

    /** Hapus seluruh arsip, atau sambungannya diputuskan. */
    suspend fun clear() = fileMutex.withLock {
        withContext(Dispatchers.IO) { file.delete() }
        kept.value = Kept()
        live.value = Live()
        questions.value = null
        opened = true
    }

    companion object {
        /** Website yang terpasang belum punya halaman yang diminta. */
        const val NEEDS_NEW = "Pasang dulu website versi 30 Desember atau sesudahnya. Yang terpasang sekarang belum bisa memberi ini."

        /** Awalan [SheetAnswered.undo] untuk keputusan yang diurungkan lewat riwayat keputusannya. */
        private const val DECISION = "keputusan:"
        private const val REFRESH_MS = 30_000L
        private const val FOLLOW_MS = 60_000L
        private const val ASK_GAP_MS = 20_000L
        private const val ASK_WAIT_MS = 6_000L
        private const val LEARN_GAP_MS = 30 * 60_000L
        private const val AFRESH_MS = 7 * 86_400_000L

        /** 600 baris sehalaman: jauh lebih banyak daripada setahun isi sheet yang masih disimpan. */
        private const val MAX_PAGES = 60
    }
}
