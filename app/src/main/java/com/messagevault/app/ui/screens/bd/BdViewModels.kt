package com.messagevault.app.ui.screens.bd

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import com.messagevault.app.AppContainer
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdUnitNotes
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.bd.BkPart
import com.messagevault.app.core.sheet.ReportView
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.SheetDate
import com.messagevault.app.data.repo.BdBox
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdRuleView
import com.messagevault.app.data.repo.BdUndo
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.repo.UnitChoice
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.data.sheet.ChatDoor
import com.messagevault.app.service.ReaderState
import com.messagevault.app.service.WorkScheduler
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Saringan di halaman Cek laporan. Laporan masuk ke jenisnya sendiri; yang belum pasti hanya ada di "Perlu cek" (dan "Semua"). */
enum class BdTab(val label: String, val category: BdCategory?) {
    SEMUA("Semua", null),
    BD("BD", BdCategory.BD),
    CONTINUE("Continue", BdCategory.CONTINUE),
    RFU("RFU", BdCategory.RFU),
    SERVICE("Service", BdCategory.SERVICE),
    GREASING("Greasing", BdCategory.GREASING),
    RUNNING("Running", BdCategory.RUNNING),
    CEK("Perlu cek", null);

    /** Apakah laporan ini tampil bila saringannya dipilih. */
    fun shows(item: BdItem): Boolean = when (this) {
        SEMUA -> true
        CEK -> item.needsCheck
        else -> !item.needsCheck && category in item.categories
    }

    companion object {
        fun of(category: BdCategory): BdTab = entries.first { it.category == category }
    }
}

/** Jenis pesan di halaman "Disaring". */
enum class BdFilteredKind(val label: String) {
    SEMUA("Semua"),
    INFO("Info operasional"),
    HSE("Keselamatan"),
    TUGAS("Permintaan & tanya"),
    OBROLAN("Obrolan"),
    DIHAPUS("Anda hapus");

    fun shows(item: BdItem): Boolean = when (this) {
        SEMUA -> true
        DIHAPUS -> item.deletedByUser
        else -> of(item) == this
    }

    companion object {
        fun of(item: BdItem): BdFilteredKind = when {
            item.deletedByUser -> DIHAPUS
            item.intent == BdIntent.INFO -> INFO
            item.intent == BdIntent.HSE -> HSE
            // Pertanyaan pendek (aturan 7.3) tetap pertanyaan, apa pun dugaan AI tentang isinya.
            item.intent == BdIntent.TUGAS || item.rule == 4 -> TUGAS
            else -> OBROLAN
        }
    }
}

sealed interface BdEvent {
    data class Copied(val count: Int, val ids: List<Long>, val adjusted: Int) : BdEvent
    data class Deleted(val count: Int, val undo: BdUndo) : BdEvent

    /** Jawaban "Ini laporan?" yang masih bisa dibatalkan. */
    data class Answered(val itemId: Long, val report: Boolean, val similar: Int) : BdEvent

    /** Unit yang dipilih untuk satu laporan, beserta ejaan yang ikut diingat; masih bisa dibatalkan. */
    data class UnitChosen(val choice: UnitChoice) : BdEvent
    data class Message(val text: String) : BdEvent
}

/** Tindakan atas laporan yang dipakai Beranda, Laporan, lembar laporan, dan Asisten; hasilnya bisa diurungkan. */
class ReportActions(private val container: AppContainer) {
    private val bd = container.bd
    private val _events = MutableSharedFlow<BdEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<BdEvent> = _events.asSharedFlow()

    /** Pembetulan yang baru dibuat sudah selesai dipelajari. */
    val news: SharedFlow<String> = container.assistant.news

    private fun run(failure: String, block: suspend () -> Unit) {
        container.saveScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _events.emit(BdEvent.Message("$failure: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    fun say(text: String) {
        _events.tryEmit(BdEvent.Message(text))
    }

    private fun toClipboard(label: String, text: String) {
        container.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /** Menyalin [ids], atau semua yang belum disalin bila null. Yang disalin teks aslinya, siap ditempel di alat Base Control. */
    fun copy(ids: Set<Long>?) = run("Gagal menyalin") {
        val batch = bd.buildCopy(ids)
        if (batch.count == 0) {
            say("Tidak ada laporan yang siap disalin.")
            return@run
        }
        toClipboard("Laporan BD", batch.text)
        bd.markCopied(batch.ids)
        container.alerts.cancel()
        _events.emit(BdEvent.Copied(batch.count, batch.ids, batch.adjusted))
    }

    fun copyText(label: String, text: String, message: String) = run("Gagal menyalin") {
        toClipboard(label, text)
        say(message)
    }

    fun undoCopy(ids: List<Long>) = run("Gagal mengurungkan") { bd.unmarkCopied(ids) }

    /** [wrongReport] = laporannya salah (hanya dihapus); selain itu "bukan laporan" dan asisten belajar dari pesan ini. */
    fun delete(ids: Set<Long>, wrongReport: Boolean) {
        if (ids.isEmpty()) return
        run("Gagal menghapus") {
            val undo = bd.delete(ids, wrongReport)
            _events.emit(BdEvent.Deleted(undo.previous.size, undo))
        }
    }

    fun undoDelete(undo: BdUndo) = run("Gagal mengurungkan") { bd.undo(undo) }

    fun answer(item: BdItem, report: Boolean) = run("Gagal menyimpan jawaban") {
        val similar = bd.answer(item.id, report)
        _events.emit(BdEvent.Answered(item.id, report, similar))
    }

    fun undoAnswer(itemId: Long) = run("Gagal mengurungkan") { bd.undoAnswer(itemId) }
    fun useSuggestedUnit(item: BdItem) = item.suggestedUnit?.let { chooseUnit(item.id, it) }

    /**
     * Unit yang dipilih atau diketik pengguna. Tulisannya langsung diingat, jadi pesan lain yang menulisnya sama ikut terbaca. [of] = unit yang
     * diganti, bila pesannya berisi beberapa unit.
     */
    fun chooseUnit(itemId: Long, typed: String, of: String? = null) = run("Gagal menyimpan unit") {
        val choice = bd.chooseUnit(itemId, typed, of = of)
        if (choice == null) say("\"$typed\" tidak bisa dipakai. Tulis kode unitnya, misalnya DT 901" + (if (of == null) "." else ", yang belum ada di pesan ini.")) else _events.emit(BdEvent.UnitChosen(choice))
    }

    fun undoUnit(choice: UnitChoice) = run("Gagal mengurungkan") { bd.undo(choice) }

    /** Laporannya dipakai tanpa kode unit; pertanyaannya selesai. */
    fun withoutUnit(item: BdItem) = run("Gagal menyimpan pilihan") {
        bd.skipUnit(item.id)
        if (item.effective == BdVerdict.LAPORAN) say("Dipakai tanpa kode unit. Kodenya bisa ditulis nanti di lembarnya.")
        else _events.emit(BdEvent.Answered(item.id, true, bd.answer(item.id, true)))
    }

    fun keepRevoked(item: BdItem) = run("Gagal menyimpan pilihan") { bd.setKeepRevoked(item.id, true) }
    fun restore(item: BdItem) = run("Gagal menyimpan pilihan") {
        bd.setUserVerdict(item.id, null)
        say("Dikembalikan ke bacaan asisten.")
    }

    fun unmerge(item: BdItem) = run("Gagal memisahkan") {
        val n = bd.unmerge(item.id)
        say(if (n > 0) "$n pesan dipisah menjadi laporan sendiri." else "Tidak ada pesan gabungan.")
    }
}

/** Keadaan halaman Cek laporan. */
data class ReportsState(
    val box: BdBox = BdBox(),
    /** Saringan dan kata cari yang menghasilkan [sections]; keduanya bisa sudah berganti sementara daftarnya masih disusun. */
    val tab: BdTab = BdTab.SEMUA,
    val query: String = "",
    val sections: List<ReportSection> = emptyList(),
    /** Jumlah laporan di daftar per saringan, termasuk yang sudah disalin. */
    val counts: Map<BdTab, Int> = emptyMap(),
    /** Yang akan disalin tombol utama untuk saringan ini. */
    val ready: Set<Long> = emptySet(),
    val questions: List<BdItem> = emptyList(),
    val links: StoryLinks = emptyMap(),
    val now: Long = System.currentTimeMillis(),
    /** Bagian yang sedang dibuka; null = belum tersambung ke Pantauan yang tahu mana yang sudah beres, jadi tidak dibagi. */
    val view: ReportView? = null,
    /** Jumlah per bagian, hanya dari tanggal terbaru di sheet dan sehari sebelumnya untuk yang belum beres. */
    val views: Map<ReportView, Int> = emptyMap(),
    /** Yang belum beres dari tanggal yang lebih lama; dibuka bila diminta. */
    val older: Int = 0
) {
    /** Nomor laporan atau pertanyaan yang paling akhir masuk; 0 = belum ada. */
    val newest: Long = box.groups.maxOfOrNull { g -> (g.check + g.pending + g.copied).maxOfOrNull { it.id } ?: 0L } ?: 0L
}

data class ReportSection(val date: LocalDate, val shift: BdShift, val open: List<BdItem>, val copied: List<BdItem>)

/** Yang dipilih pengguna di halaman Cek laporan. */
private data class ReportPick(val tab: BdTab, val query: String, val view: ReportView, val older: Boolean)

fun minutes(): Flow<Long> = flow {
    while (true) {
        emit(System.currentTimeMillis())
        delay(30_000)
    }
}

/** [followsHome] = halaman Cek laporan sendiri, yang menuruti saringan yang diketuk di Beranda. */
class ReportsViewModel(private val container: AppContainer, followsHome: Boolean = false) : ViewModel() {
    private val bd = container.bd
    val actions = ReportActions(container)

    val tab = MutableStateFlow(BdTab.SEMUA)
    val query = MutableStateFlow("")
    val view = MutableStateFlow(ReportView.OPEN)

    /** Yang belum beres dari tanggal yang lebih lama ikut ditampilkan. */
    val older = MutableStateFlow(false)
    val selected = MutableStateFlow<Set<Long>>(emptySet())
    val selecting = MutableStateFlow(false)

    val reader: StateFlow<ReaderState?> = container.reader.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Hasil Pantauan terakhir, supaya tiap laporan menulis sudah ada di baris berapa. Diperbarui sendiri selama halamannya terbuka. */
    val sheet: StateFlow<SheetCheck?> = container.sheet.followed().map { it.check }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val picks: Flow<ReportPick> = combine(tab, query, view, older) { t, q, v, o -> ReportPick(t, q, v, o) }

    val state: StateFlow<ReportsState> = combine(bd.observeBox(), picks, sheet, minutes()) { box, pick, check, now ->
        val tab = pick.tab
        val query = pick.query
        val words = TextTools.normalizeKey(query).split(' ').filter { it.isNotBlank() }
        fun matches(item: BdItem): Boolean {
            if (words.isEmpty()) return true
            val body = TextTools.normalizeKey("${item.text} ${item.sender} ${item.group} ${item.effectiveUnits.joinToString(" ") { it.code + " " + it.code.replace("-", "") + " " + it.code.replace('-', ' ') }}")
            return words.all { it in body }
        }
        val all = box.groups.flatMap { it.check + it.pending + it.copied }
        val matching = all.filter(::matches)
        val zone = ZoneId.systemDefault()
        // Dibagi hanya bila website bisa menyebut keadaan tiap laporan. Mencari selalu di semuanya.
        val divided = check != null && check.newest.isNotEmpty() && check.watch?.asked != null
        val view = if (!divided) null else if (words.isNotEmpty()) ReportView.ALL else pick.view
        val newest = check?.let { SheetDate.of(it.newest) }
        val place = if (!divided) emptyMap() else matching.filter { !it.needsCheck }.associate { it.id to ReportView.of(it.sent?.let { s -> check!!.standing(s.sendId) }, it.closed) }
        fun late(item: BdItem) = place[item.id] == ReportView.OPEN && !ReportView.recent(item.shiftDate, newest)
        val lateOnes = matching.count(::late)
        fun inView(item: BdItem): Boolean = view == null || view == ReportView.ALL || place[item.id] == view && (view != ReportView.OPEN || pick.older || !late(item))
        val found = matching.filter { it.needsCheck || inView(it) }
        ReportsState(
            box = box,
            tab = tab,
            query = query,
            // Terbaru di atas; di dalam satu shift juga, supaya laporan yang baru masuk langsung terlihat.
            sections = if (tab == BdTab.CEK) emptyList() else box.groups.mapNotNull { g ->
                val open = g.pending.filter { tab.shows(it) && matches(it) && inView(it) }
                val copied = g.copied.filter { tab.shows(it) && matches(it) && inView(it) }
                // Yang disalin tetapi ternyata belum ada di sheet tetap belum beres; yang sudah beres cukup satu baris, disalin dari sini atau tidak.
                val (cards, rows) = when (view) {
                    ReportView.OPEN, ReportView.WAITING -> open + copied to emptyList()
                    ReportView.DONE -> emptyList<BdItem>() to open + copied
                    ReportView.ALL -> (open + copied).partition { place[it.id] != ReportView.DONE }
                    null -> open to copied
                }
                ReportSection(g.date, g.shift, cards.sortedByDescending { it.sentAt }, rows.sortedByDescending { it.sentAt }).takeIf { cards.isNotEmpty() || rows.isNotEmpty() }
            },
            counts = BdTab.entries.associateWith { t -> found.count { t.shows(it) } },
            ready = found.filter { it.toCopy && tab.shows(it) }.map { it.id }.toSet(),
            questions = if ((tab == BdTab.SEMUA || tab == BdTab.CEK) && view != ReportView.WAITING && view != ReportView.DONE) found.filter { it.needsCheck }.sortedByDescending { it.sentAt } else emptyList(),
            links = linksOf(BdStory.episodes(all.flatMap { it.records() }, zone)),
            now = now,
            view = view,
            views = if (view == null) emptyMap() else ReportView.entries.associateWith { v -> if (v == ReportView.ALL) matching.size else place.values.count { it == v } - if (v == ReportView.OPEN) lateOnes else 0 },
            older = if (view == ReportView.OPEN && !pick.older) lateOnes else 0
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsState())

    init {
        // Saringan yang diketuk di Beranda.
        if (followsHome) viewModelScope.launch {
            container.pendingReportTab.collect { name ->
                val wanted = BdTab.entries.firstOrNull { it.name == name } ?: return@collect
                container.pendingReportTab.value = null
                selectTab(wanted)
                // Yang diketuk di Beranda satu jenis laporan: ditampilkan semuanya, juga yang sudah beres.
                if (wanted != BdTab.SEMUA && wanted != BdTab.CEK) view.value = ReportView.ALL
                query.value = ""
            }
        }
    }

    fun selectTab(value: BdTab) {
        tab.value = value
        stopSelecting()
    }

    fun selectView(value: ReportView) {
        view.value = value
        older.value = false
        tab.value = BdTab.SEMUA
        stopSelecting()
    }

    fun showOlder() {
        older.value = true
    }

    fun toggle(id: Long) {
        selecting.value = true
        selected.value = if (id in selected.value) selected.value - id else selected.value + id
    }

    fun startSelecting() {
        selecting.value = true
    }

    fun stopSelecting() {
        selecting.value = false
        selected.value = emptySet()
    }

    fun copyAll() = actions.copy(state.value.ready)
    fun copySelected() {
        actions.copy(selected.value)
        stopSelecting()
    }

    fun acceptRule(rule: BdRuleView) {
        container.saveScope.launch {
            bd.acceptRule(rule.id)
            actions.say("Aturan dibuat. Bisa dihapus di Pengaturan laporan.")
        }
    }

    fun dismissRule(rule: BdRuleView) {
        container.saveScope.launch { bd.dismissRule(rule.id) }
    }
}

/** Halaman "Disaring": pesan yang bukan laporan dari grup yang dibaca (3 hari terakhir), termasuk yang dihapus pengguna. */
class BdFilteredViewModel(private val container: AppContainer) : ViewModel() {
    private val bd = container.bd
    val items: StateFlow<List<BdItem>?> = bd.observeFiltered().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val kind = MutableStateFlow(BdFilteredKind.SEMUA)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun markReport(item: BdItem) {
        container.saveScope.launch {
            val similar = bd.setUserVerdict(item.id, BdItem.USER_LAPORAN)
            _events.emit("Masuk ke Cek laporan." + if (similar > 0) " $similar pesan serupa ikut dinilai ulang." else "")
        }
    }

    fun restore(item: BdItem) {
        container.saveScope.launch {
            bd.setUserVerdict(item.id, null)
            _events.emit("Dikembalikan ke Cek laporan.")
        }
    }
}

/** Pengaturan laporan: kata tambahan, aturan per pengirim, pengingat, dan lama penyimpanan. */
class BdSettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val bd = container.bd
    val rules: StateFlow<List<BdRuleView>> = bd.observeRules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings?> = container.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun saveWords(words: String, prefixes: String) {
        container.saveScope.launch {
            container.settings.setBdExtraProblemWords(words)
            container.settings.setBdExtraUnitPrefixes(prefixes)
            val n = bd.reclassifyRecent()
            _events.emit("Disimpan. $n laporan 48 jam terakhir disaring ulang.")
        }
    }

    fun deleteRule(rule: BdRuleView) {
        container.saveScope.launch {
            bd.deleteRule(rule.id)
            _events.emit("Aturan dihapus.")
        }
    }

    fun acceptRule(rule: BdRuleView) {
        container.saveScope.launch { bd.acceptRule(rule.id) }
    }

    fun setReminders(enabled: Boolean, permissionGranted: Boolean = true) {
        container.saveScope.launch {
            container.settings.setBdReminders(enabled)
            if (enabled) WorkScheduler.scheduleBdReminder(container.app, ExistingWorkPolicy.REPLACE)
            else WorkScheduler.cancelBdReminder(container.app)
            _events.emit(
                when {
                    !enabled -> "Pengingat dimatikan."
                    !permissionGranted -> "Pengingat aktif, tetapi izin notifikasi ditolak. Izinkan notifikasi MessageVault di Pengaturan Android agar pengingat muncul."
                    else -> "Pengingat aktif: 06.30 dan 18.30."
                }
            )
        }
    }

    fun setAlerts(enabled: Boolean, permissionGranted: Boolean = true) {
        container.saveScope.launch {
            container.settings.setBdAlerts(enabled)
            if (!enabled) container.alerts.cancel()
            _events.emit(
                when {
                    !enabled -> "Kabar laporan baru dimatikan. Laporannya tetap masuk."
                    !permissionGranted -> "Izin notifikasinya ditolak. Izinkan notifikasi MessageVault di Pengaturan HP supaya kabarnya muncul."
                    else -> "HP mengabari begitu ada laporan baru."
                }
            )
        }
    }

    fun setCopiedRetention(days: Int) {
        container.saveScope.launch { container.settings.setBdCopiedRetentionDays(days) }
    }
}

/** Lembar satu laporan beserta cerita unitnya. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ReportSheetViewModel(private val container: AppContainer, private val itemId: Long) : ViewModel() {
    private val bd = container.bd
    val actions = ReportActions(container)

    /** Hasil Pantauan terakhir untuk laporan ini. */
    val sheet: StateFlow<SheetCheck?> = container.sheet.followed().map { it.check }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun openGroup(context: Context, item: BdItem) {
        container.saveScope.launch {
            if (container.chats.open(context, container.chats.of(item.conversationId, item.messageId, item.group)) == ChatDoor.NONE) actions.say("WhatsApp tidak bisa dibuka dari HP ini.")
        }
    }

    sealed interface State {
        data object Loading : State
        data object Gone : State

        /**
         * [episodes] = semua kejadian unit-unit di laporan ini, yang terbaru dulu; [known] = pengetahuan Base Control per lembar, null bila belum dimasukkan;
         * [hm] = HM yang tidak masuk akal dibanding pesan grup sebelumnya, per unit.
         */
        data class Ready(val item: BdItem, val episodes: List<BdEpisode>, val now: Long, val known: List<SheetKnowledge>? = null, val hm: Map<String, String> = emptyMap()) : State
    }

    init {
        container.knowledge.prepare()
    }

    val state: StateFlow<State> = combine(bd.observeItem(itemId), minutes(), container.knowledge.state) { item, now, k -> Triple(item, now, k) }.mapLatest { (item, now, k) ->
        if (item == null) State.Gone
        else {
            // Cerita unitnya dari semua laporan yang masih tersimpan, bukan hanya yang ada di daftar.
            val units = item.effectiveUnits.map { it.code }.toSet()
            val records = if (units.isEmpty()) emptyList() else bd.loadHistory().flatMap { it.records() }.filter { it.unit in units }
            val episodes = BdStory.episodes(records, ZoneId.systemDefault())
            State.Ready(item, episodes, now, (k as? KnowledgeStore.State.Ready)?.let { ready -> item.sheets.map { s -> SheetKnowledge.of(ready, item, s, storyOf(item, s, episodes)) } }, hmProblems(item))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State.Loading)

    private suspend fun hmProblems(item: BdItem): Map<String, String> {
        val book = container.unitBook.current()
        return item.sheets.mapNotNull { s ->
            val unit = s.unit?.code ?: return@mapNotNull null
            val hm = s.value(BdPart.HM)?.let(BdUnitNotes::hmValue) ?: return@mapNotNull null
            book.hmProblem(unit, hm, item.sentAt - 1)?.let { unit to it }
        }.toMap()
    }

    /** Laporan RFU sering hanya berisi tindakan; problemnya diambil dari laporan BD unit itu. */
    private fun storyOf(item: BdItem, sheet: BdSheet, episodes: List<BdEpisode>): String? =
        episodes.firstOrNull { e -> e.unit == sheet.unit?.code && e.events.any { it.itemId == item.id } }?.problem

    val knowledge: BdKnowledge? get() = (container.knowledge.state.value as? KnowledgeStore.State.Ready)?.knowledge

    fun chooseComponent(sheet: BdSheet, problem: String?, part: BkPart, value: String) {
        container.saveScope.launch {
            container.knowledge.choose(sheet, problem, part, value)
            actions.say("${part.label} diganti. Asisten memakainya untuk laporan serupa.")
        }
    }

    fun chooseName(typed: String, fullName: String) {
        val person = (container.knowledge.state.value as? KnowledgeStore.State.Ready)?.knowledge?.people?.firstOrNull { it.name == fullName } ?: return
        container.saveScope.launch {
            container.knowledge.chooseName(typed, person)
            actions.say("\"$typed\" diingat sebagai $fullName.")
        }
    }

    fun copyAdvice(known: SheetKnowledge, sheet: BdSheet) {
        val advice = known.advice ?: return
        actions.copyText("Saran Base Control", advice.asText(known.problem, sheet.value(BdPart.TINDAKAN), known.manPower), "Saran disalin.")
    }

    /** Membetulkan satu isian; [value] null = kembali ke bacaan asisten, kosong = memang tidak ada. */
    fun edit(unit: String?, part: BdPart, value: String?) {
        container.saveScope.launch {
            val learned = bd.editField(itemId, unit, part, value)
            if (value != null) actions.say(if (learned) "Tersimpan. Asisten langsung mempelajarinya." else "Tersimpan di laporan ini.")
        }
    }

    fun setKind(unit: String?, kind: BdIntent) {
        container.saveScope.launch {
            val similar = bd.setKind(itemId, unit, kind)
            actions.say("Jenis laporan diganti." + if (similar > 0) " $similar laporan serupa ikut diganti." else if (unit == null) " Laporan yang serupa akan mengikutinya." else "")
        }
    }

    fun copyTidy(item: BdItem) {
        val text = item.sheets.joinToString("\n\n") { BdReader.tidy(it) }
        actions.copyText("Laporan rapi", text, "Susunan rapi disalin. Untuk alat Base Control, pakai Salin asli.")
    }
}

/** Awal shift yang sedang berjalan dan menit yang sudah lewat. */
data class ShiftClock(val date: LocalDate, val shift: BdShift, val start: Long, val minute: Int) {
    val left: String
        get() = (720 - minute).coerceAtLeast(0).let { m -> if (m >= 60) "${m / 60} j ${m % 60} m" else "$m m" }

    companion object {
        fun at(now: Long, zone: ZoneId = ZoneId.systemDefault()): ShiftClock {
            val (date, shift) = BdFilter.currentShift(now, zone)
            val start = date.atTime(if (shift == BdShift.DAY) 7 else 19, 0).atZone(zone).toInstant().toEpochMilli()
            return ShiftClock(date, shift, start, ((now - start) / 60_000L).toInt().coerceIn(0, 719))
        }
    }
}
