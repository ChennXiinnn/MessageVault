package com.messagevault.app.ui.screens.sheet

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.sheet.AskedMessage
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.EarlyEnd
import com.messagevault.app.core.sheet.EarlyFinding
import com.messagevault.app.core.sheet.EarlyForm
import com.messagevault.app.core.sheet.EarlyReply
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.FindingPlace
import com.messagevault.app.core.sheet.ReadyFilter
import com.messagevault.app.core.sheet.ReportFilter
import com.messagevault.app.core.sheet.SheetAnswer
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.SheetCopies
import com.messagevault.app.core.sheet.SheetDate
import com.messagevault.app.core.sheet.SheetLine
import com.messagevault.app.core.sheet.SheetPart
import com.messagevault.app.core.sheet.SheetReply
import com.messagevault.app.core.sheet.SheetSource
import com.messagevault.app.core.sheet.SheetSpot
import com.messagevault.app.core.sheet.SheetStill
import com.messagevault.app.core.sheet.UnitFilter
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.sheet.ChatDoor
import com.messagevault.app.data.sheet.SheetChecker
import com.messagevault.app.data.sheet.SheetState
import com.messagevault.app.service.SheetNotice
import com.messagevault.app.service.WatchNotice
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.FilterPill
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.StatusTone
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Kalimat di bawah layar; [undo] = bisa diurungkan, [link] = ada sheet yang bisa dibuka. */
data class SheetEvent(val text: String, val undo: String? = null, val link: String? = null)

/** Tempelan per bagian untuk baris yang berisi rumus. */
data class SheetPieces(val finding: Finding, val row: Int, val parts: List<SheetPart>)

/** Unitnya masih punya BD lain: dipastikan dulu apakah kejadian yang sama. */
data class SameAsk(val finding: EarlyFinding, val start: String, val same: EarlyReply.Same)

/** Satu pilihan komponen beserta alasannya; yang pertama paling utama. */
data class MajorPick(val name: String, val why: String)

class SheetViewModel(private val container: AppContainer) : ViewModel() {
    private val checker = container.sheet
    val state: StateFlow<SheetState> = checker.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SheetState())

    /** Temuan yang sedang dijawab. */
    val busy = MutableStateFlow<Set<String>>(emptySet())
    val pieces = MutableStateFlow<SheetPieces?>(null)

    /** Semua chat satu unit yang sedang dibuka. */
    val chat = MutableStateFlow<ChatView?>(null)
    val asking = MutableStateFlow<SameAsk?>(null)

    /** Kenapa temuan awal yang ditulis sendiri belum tersimpan. */
    val writeError = MutableStateFlow<String?>(null)
    private val _events = MutableSharedFlow<SheetEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SheetEvent> = _events.asSharedFlow()

    /** RFU, semua laporan, pencarian, dan pesan yang belum pasti: dimuat hanya selama dibuka. */
    val days = WatchDays(container, viewModelScope, busy) { _events.emit(it) }

    /** Saran komponen dari asisten, untuk laporan yang barisnya belum ada. */
    val advice: StateFlow<Map<String, List<MajorPick>>> = combine(state, container.knowledge.state) { s, k ->
        val components = (k as? KnowledgeStore.State.Ready)?.components
        s.check?.findings.orEmpty().filter { it.kind == FindingKind.NOT_ENTERED }.associate { f -> f.id to picks(f, components) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        container.knowledge.prepare()
        SheetNotice.cancel(container.app)
        WatchNotice.cancel(container.app)
    }

    /** Kebiasaan di sheet untuk masalah yang sama lebih dulu, lalu saran asisten di HP. */
    private fun picks(f: Finding, components: com.messagevault.app.core.bd.BdComponents?): List<MajorPick> {
        val out = LinkedHashMap<String, String>()
        f.advice.forEach { (name, n) -> out[name] = "$n baris di sheet" }
        components?.advise(f.report?.problem, null, f.unit.substringBeforeLast('-'), BdJob.BREAKDOWN)?.let { a ->
            if (a.major !in out) out[a.major] = "saran asisten"
            a.options.forEach { if (it.major !in out) out[it.major] = "saran asisten" }
        }
        return out.map { MajorPick(it.key, it.value) }.take(4)
    }

    suspend fun watch() = checker.watch().collect { }

    private fun run(id: String?, block: suspend () -> Unit) {
        if (id != null) {
            if (id in busy.value) return
            busy.update { it + id }
        }
        container.saveScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _events.emit(SheetEvent("Gagal: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                if (id != null) busy.update { it - id }
            }
        }
    }

    fun answer(f: Finding, a: SheetAnswer, label: String = "", form: EarlyForm? = null) = run(f.id) { checker.answer(f, a, label, form).let { _events.emit(SheetEvent(it.text, it.undo)) } }

    fun notBd(f: Finding) = run(f.id) { checker.notBd(f).let { _events.emit(SheetEvent(it.text, it.undo)) } }

    // ------------------------------------------------------------------ Temuan awal

    fun wait(e: EarlyFinding, form: EarlyForm) = run(e.no) { checker.wait(e, form).let { _events.emit(SheetEvent(it.text, it.undo)) } }

    fun end(e: EarlyFinding, end: EarlyEnd, start: String = "", into: String = "", force: Boolean = false) = run(e.no) {
        val r = checker.end(e, end, start, into, force)
        if (r.same != null) asking.value = SameAsk(e, start, r.same) else _events.emit(SheetEvent(r.text, r.undo))
    }

    /** [onDone] dipanggil bila tersimpan. */
    fun write(unit: String, problem: String, place: String, start: String, form: EarlyForm, onDone: () -> Unit) = run("tulis") {
        writeError.value = null
        val refused = checker.write(unit, problem, place, start, form)
        writeError.value = refused
        if (refused == null) {
            onDone()
            _events.emit(SheetEvent("$unit disimpan di Temuan awal."))
        }
    }

    // ------------------------------------------------------------------ chat asli

    fun openChat(unit: String, no: String?) {
        chat.value = ChatView(unit)
        container.saveScope.launch {
            val r = checker.chat(unit, no)
            chat.update { c ->
                if (c?.unit != unit) c else when (r) {
                    is SheetReply.Ok -> c.copy(list = r.value)
                    is SheetReply.Failed -> c.copy(error = if (r.trouble == SendTrouble.NOT_READY) "Pasang dulu versi website yang baru untuk melihat semua chatnya." else r.detail?.let { "$it." } ?: "${r.trouble.title}. ${r.trouble.help}")
                }
            }
        }
    }

    fun openGroup(context: Context, q: ChatQuote) = run("grup") {
        if (container.chats.open(context, container.chats.find(q)) == ChatDoor.NONE) _events.emit(SheetEvent("WhatsApp tidak bisa dibuka dari HP ini."))
    }

    fun openArchive(q: ChatQuote, navigator: Navigator) = run("arsip") {
        val place = container.chats.find(q)
        if (place.conversationId == null) _events.emit(SheetEvent("Chat ini tidak ada di arsip HP ini."))
        else {
            chat.value = null
            navigator.conversation(place.conversationId, place.messageId)
        }
    }

    /** Pesan itu di arsip HP ini, langsung di tempatnya. Bila pesannya tidak ada di sini: semua chat unitnya dari website. */
    fun openQuote(q: ChatQuote, unit: String, no: String?, navigator: Navigator) = run("arsip") {
        val place = container.chats.find(q)
        if (place.conversationId != null && place.messageId != null) navigator.conversation(place.conversationId, place.messageId)
        else if (unit.isNotEmpty()) openChat(unit, no)
        else _events.emit(SheetEvent("Pesan ini tidak ada di arsip HP ini."))
    }

    fun copyText(label: String, text: String, said: String) {
        container.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
        _events.tryEmit(SheetEvent(said))
    }

    fun undo(id: String) = run(id) { checker.undo(id).let { if (!it.ok) _events.emit(SheetEvent(it.text)) } }

    fun pick(f: Finding, major: String) = run(f.id) { checker.pick(f, "komponen", major)?.let { _events.emit(SheetEvent(it)) } }

    fun refresh() = run("muat") {
        val refused = checker.readAgain()
        _events.emit(SheetEvent(refused ?: "Sheet dibaca ulang paling lama dua menit lagi."))
        checker.refresh()
    }

    /** Menyalin satu atau beberapa baris; baris yang berisi rumus ditempel per bagian supaya rumusnya tidak terhapus. */
    fun copy(findings: List<Finding>) = run(null) {
        val s = state.value
        val check = s.check ?: return@run
        val first = findings.first()
        val cell = s.copies.shown(first, check)
        val row = cell?.dropWhile { it.isLetter() }?.toIntOrNull()
        if (row != null && row in check.source.formulaRows) {
            pieces.value = SheetPieces(first, row, check.source.parts(first.copies.first(), row))
            return@run
        }
        clip(SheetCopies.text(findings))
        checker.copied(findings)
        val rows = findings.sumOf { it.copies.size }
        _events.emit(SheetEvent((if (rows == 1) first.unit else "$rows baris") + " disalin." + (cell?.let { " Tempel di sel $it." } ?: ""), link = check.source.takeUnless { it.pasted }?.link(cell)))
    }

    fun copyPart(part: SheetPart) = clip(part.text)

    fun closePieces(done: Boolean) {
        val p = pieces.value ?: return
        pieces.value = null
        if (done) container.saveScope.launch { checker.copied(listOf(p.finding)) }
    }

    private fun clip(text: String) = container.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Baris sheet", text))
}

/** Dalam satu baris, untuk Beranda dan menu Lainnya. */
fun SheetState.line(now: Long = System.currentTimeMillis()): SheetLine? {
    val setup = check?.setup
    // Yang ikut di jawaban kiriman bisa lebih baru daripada hasil lengkapnya, dan sebaliknya.
    val readAt = maxOf(setup?.readAt ?: 0, pulse?.readAt ?: 0)
    return SheetLine.of(counts, check?.source?.tab ?: pulse?.tab.orEmpty(), readAt, setup?.error ?: pulse?.error.orEmpty(), now, early, Format::clockDay)
}

/** Untuk menu Lainnya. */
fun SheetState.summary(): String = when (access) {
    SheetState.Access.LOADING -> ""
    SheetState.Access.NOT_LINKED -> "Sambungkan dulu ke website"
    SheetState.Access.NOT_ALLOWED -> "Masuk sekali lagi untuk membukanya"
    SheetState.Access.NOT_SUPPORTED -> "Websitenya belum versi yang bisa mencocokkan sheet"
    SheetState.Access.READY -> line()?.let { if (it.tone == SheetLine.Tone.GOOD) "${it.title}. ${it.text}" else it.title.removePrefix(SheetLine.PREFIX) } ?: "Chat grup, laporan, dan Google Sheet dicocokkan"
}

internal fun PanelColors.of(tone: SheetLine.Tone): StatusTone = when (tone) {
    SheetLine.Tone.GOOD -> rfu
    SheetLine.Tone.WAIT -> continued
    SheetLine.Tone.BAD -> bd
    SheetLine.Tone.OFF -> running
}

private fun PanelColors.of(kind: FindingKind): StatusTone = when (kind.tone) {
    FindingKind.Tone.BAD -> bd
    FindingKind.Tone.READY -> rfu
    FindingKind.Tone.WAIT -> continued
    FindingKind.Tone.ASK -> check
}

/** Membuka Google Sheet di aplikasinya atau di browser; bukan aplikasi ini yang tersambung ke Google. */
internal fun openLink(context: Context, container: AppContainer, link: String): Boolean = try {
    container.appLock.allowExternalTrip()
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
}

/**
 * Cek laporan: keadaan semua unit (BD, CONTINUE, READY) dengan patokan Google Sheet Base Control, lalu bagian-bagian menurut pekerjaannya. Yang harus
 * dikerjakan hanya TANGGAL terbaru di sheet dan sehari sebelumnya; yang lebih lama tetap bisa dibaca di Semua laporan.
 *
 * [unit] = hanya unit itu. [home] = halaman ini menu bawahnya sendiri, dan [home] membuka daftar pesan grup di HP ini. Dengan website versi sebelumnya,
 * yang belum menghitung keadaan unit, isinya Pantauan seperti dulu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SheetScreen(navigator: Navigator, unit: String? = null, home: (() -> Unit)? = null) {
    val vm = vaultViewModel { SheetViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val advice by vm.advice.collectAsStateWithLifecycle()
    val pieces by vm.pieces.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val owner = LocalLifecycleOwner.current
    val list = rememberLazyListState()
    var picked by rememberSaveable { mutableStateOf(WatchTab.UNITS) }
    var unitFilter by rememberSaveable { mutableStateOf<UnitFilter?>(null) }
    var openUnits by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var kind by rememberSaveable { mutableStateOf<FindingKind?>(null) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var folds by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var readyFilter by rememberSaveable { mutableStateOf(ReadyFilter.WORK) }
    var reportFilter by rememberSaveable { mutableStateOf(ReportFilter.ALL) }
    var update by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var picking by remember { mutableStateOf<Finding?>(null) }
    var only by rememberSaveable(unit) { mutableStateOf(unit) }
    var saving by remember { mutableStateOf<Finding?>(null) }
    var editing by remember { mutableStateOf<EarlyFinding?>(null) }
    var starting by remember { mutableStateOf<EarlyFinding?>(null) }
    var writing by rememberSaveable { mutableStateOf(false) }
    val chat by vm.chat.collectAsStateWithLifecycle()
    val asking by vm.asking.collectAsStateWithLifecycle()
    val writeError by vm.writeError.collectAsStateWithLifecycle()
    val ready by vm.days.ready.collectAsStateWithLifecycle()
    val reports by vm.days.reports.collectAsStateWithLifecycle()
    val found by vm.days.search.collectAsStateWithLifecycle()
    val open: (String) -> Unit = { link -> openLink(context, container, link) }
    val check = state.check
    val asked = state.asked
    val board = state.board
    val tab = if (picked == WatchTab.UNITS && check != null && board == null) WatchTab.WORK else picked
    fun search(q: String) {
        searching = true
        typed = q
        vm.days.find(q)
    }
    fun closeSearch() {
        searching = false
        typed = ""
        vm.days.find("")
    }
    fun go(t: WatchTab, filter: UnitFilter? = null) {
        picked = t
        unitFilter = filter
        kind = null
        only = null
        closeSearch()
    }
    // Angka yang diketuk di Beranda membuka daftarnya, dengan saringan yang sama.
    if (home != null) LaunchedEffect(container) {
        container.pendingUnits.collect { name ->
            if (name != null) {
                container.pendingUnits.value = null
                go(WatchTab.UNITS, UnitFilter.entries.firstOrNull { it.name == name })
            }
        }
    }
    fun fold(id: String) {
        folds = if (id in folds) folds - id else folds + id
    }
    val act = remember(vm, navigator) {
        DayActions(
            openQuote = { q, u, no -> vm.openQuote(q, u, no, navigator) }, openLine = { l -> navigator.conversation(l.conversationId, l.messageId) }, openGroup = { vm.openGroup(context, it) }, allChat = { u, no -> vm.openChat(u, no) }, openLink = open,
            // Rincian unitnya baru saja dibaca, jadi dilipat: riwayat dan chatnya langsung terlihat di bawah kartunya.
            showUnit = { u -> closeSearch(); only = u }, find = { q -> openUnits = openUnits - q; search(q) }
        )
    }
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.watch() } }
    LaunchedEffect(owner, tab, state.access) { if (state.access == SheetState.Access.READY) owner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.days.follow(tab) } }
    // Pindah bagian atau membuka satu unit dimulai dari atas. Kembali dari chat aslinya tidak menggulir apa-apa.
    var place by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(tab, only, searching, unitFilter) {
        val here = "$tab $only $searching $unitFilter"
        if (place.isNotEmpty() && place != here) list.scrollToItem(0)
        place = here
    }
    LaunchedEffect(vm) {
        vm.events.collect { e ->
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val r = snackbar.showSnackbar(e.text, actionLabel = if (e.undo != null) "Urungkan" else if (e.link != null) "Buka sheet" else null, duration = if (e.undo != null || e.link != null) SnackbarDuration.Long else SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) {
                    if (e.undo != null) vm.undo(e.undo) else e.link?.let { openLink(context, container, it) }
                }
            }
        }
    }
    BackHandler(enabled = searching || only != null && unit == null) { if (searching) closeSearch() else only = null }
    val readable = state.access == SheetState.Access.READY && check != null && check.setup.readAt > 0
    VaultScaffold(
        title = if (home == null && check != null && check.units == null) "Pantauan" else "Cek laporan", subtitle = if (state.access == SheetState.Access.READY) check?.source?.tab?.ifEmpty { null }?.let { "Tab $it" } else null,
        onBack = if (home != null) null else navigator::back, topLevel = home != null, snackbarHostState = snackbar,
        belowTopBar = when {
            readable -> ({
                if (searching) SearchBox(typed, { typed = it; vm.days.find(it) }, ::closeSearch)
                else if (only == null) Tabs(check!!, tab, board != null, home) { go(it) }
            })
            // Hasilnya belum ada: daftar pesan grup tetap bisa dibuka.
            home != null -> ({ Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp)) { FilterPill("Pesan grup", null, false, home, Modifier.testTag("bagian_PESAN")) } })
            else -> null
        },
        actions = {
            if (readable && !searching) IconButton(onClick = { searching = true }, modifier = Modifier.testTag("sheet_cari")) { Icon(Icons.Rounded.Search, contentDescription = "Cari unit, masalah, atau nama") }
            if (state.access == SheetState.Access.READY) IconButton(onClick = { navigator.open(Routes.SHEET_SETUP) }, modifier = Modifier.testTag("sheet_atur")) { Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan sheet") }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("cek_sheet"), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 40.dp)) {
            if (state.access == SheetState.Access.LOADING) return@LazyColumn
            if (state.access != SheetState.Access.READY) {
                item(key = "belum") { NotYet(state.access, navigator) }
                return@LazyColumn
            }
            val status: @Composable () -> Unit = { StatusCard(state, "muat" in busy, vm::refresh, { navigator.open(Routes.SHEET_SETUP) }, navigator, open) }
            if (check == null || check.setup.readAt == 0L) {
                item(key = "keadaan") { status() }
                return@LazyColumn
            }
            val card: @Composable (Finding) -> Unit = { f ->
                FindingCard(
                    f, check, state.copies, f.id in busy, advice[f.id].orEmpty(), expanded = opened == f.id, onExpand = { opened = if (opened == f.id) null else f.id }, onCopy = { vm.copy(listOf(f)) },
                    onAnswer = { a, label -> vm.answer(f, a, label) }, onPick = { vm.pick(f, it) }, onMore = { picking = f }, act = act, onEarly = if (f.canWait && f.standby == null && check.watch != null) ({ saving = f }) else null,
                    onNotBd = if (f.kind == FindingKind.NOT_ENTERED && f.canWait && check.watch != null) ({ vm.notBd(f) }) else null
                )
            }
            val early: @Composable (EarlyFinding) -> Unit = { e ->
                EarlyCard(e, check.source, e.no in busy, System.currentTimeMillis(), act.openGroup, { vm.openChat(e.unit, e.no) }, { editing = e }, { end -> if (end == EarlyEnd.BD) starting = e else vm.end(e, end) }, open)
            }
            val spot = SheetSpot(check.source.id, check.source.gid, check.source.letter, check.source.pasted)
            val hits = found
            val one = only
            val on = UnitActions(
                check, state.copies, busy, act, System.currentTimeMillis(), openUnits, { u -> openUnits = if (u in openUnits) openUnits - u else openUnits + u }, vm::copy, card
            ) { m -> AskedCard(m, m.id in busy, act, { q, a -> vm.days.reply(m, q, a) }, { q, u -> vm.days.replyUnit(m, q, u) }) { vm.days.drop(m) } }
            when {
                searching -> {
                    // Keadaan unitnya sekarang langsung muncul selagi diketik; riwayat dan chatnya menyusul dari website.
                    if (board != null && typed.isNotBlank()) unitHits(board, typed, on)
                    if (hits != null) searchResults(hits, spot, act) else if (board == null || typed.isBlank()) item(key = "cari-kosong") {
                        Text("Tulis nomor unit, masalah, lokasi, atau nama. Yang dicari sheet Base Control dan chat grup.", style = MaterialTheme.typography.bodyMedium, color = LocalPanel.current.ink2, modifier = Modifier.padding(horizontal = 2.dp, vertical = 14.dp))
                    }
                }
                one != null -> {
                    item(key = "satu-unit") {
                        FlowRow(Modifier.padding(top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterPill("Hanya $one  ✕", null, true, { only = null }, Modifier.testTag("saring_unit"))
                            if (check.newest.isNotEmpty()) FilterPill("Riwayat $one", null, false, { search(one) }, Modifier.testTag("riwayat_unit"))
                        }
                    }
                    val mine = check.findings.filter { it.unit == one }
                    val waits = check.early.filter { it.unit == one }
                    val now = board?.of(one)
                    items(waits, key = { "awal-${it.no}" }) { early(it) }
                    if (now != null) units(listOf(now), on, alwaysOpen = true)
                    else {
                        if (mine.isEmpty() && waits.isEmpty()) item(key = "kosong") { Quiet(if (board == null) "Tidak ada temuan untuk $one." else "$one tidak tercatat BD di sheet maupun di grup, pada tanggal terbaru dan kemarinnya.") }
                        items(mine, key = { it.id }) { card(it) }
                    }
                }
                tab == WatchTab.UNITS -> {
                    item(key = "keadaan") { status() }
                    if (board != null) unitsTab(board, unitFilter, { unitFilter = it }, folds, ::fold, on, { searching = true }) { Batches(check, state.copies, "", vm::copy) }
                }
                tab == WatchTab.WORK -> {
                    item(key = "keadaan") { status() }
                    // Jenis yang disaring sudah habis dibereskan: yang lain tampil lagi, bukan halaman kosong.
                    val chosen = kind?.takeIf { k -> check.at(FindingPlace.WORK).any { it.kind == k } }
                    workTab(check, state.copies, chosen, { kind = if (chosen == it) null else it }, folds, ::fold, vm::copy, ::go, card)
                }
                tab == WatchTab.READY -> readyTab(ready, check.findings, readyFilter, { readyFilter = it }, busy, act, vm.days::pickReady, vm.days::decide, vm.days::notReport)
                tab == WatchTab.UPDATE -> updateTab(check.update, check.source, check.setup.units, check.setup.readAt, update, { update = it }, folds, ::fold, act, { vm.copyText("Daftar BD", it, "Daftar BD disalin. Tempel di WhatsApp.") }, { m -> only = m.unit }, SheetChecker.NEEDS_NEW)
                tab == WatchTab.DECIDE -> decideTab(check, asked, busy, act, vm.days, card, early) { writing = true }
                else -> {
                    reportsTab(reports, check.newest, spot, reportFilter, { reportFilter = it }, busy, act, vm.days::pickReports, { vm.days.again(it.id, it.version) }, "bukan" in folds, { fold("bukan") })
                    olderFindings(check, folds, ::fold, card)
                    if (check.hidden > 0) item(key = "tersembunyi") {
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${check.hidden} temuan yang sudah Anda nyatakan benar tidak ditampilkan.", style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink3, modifier = Modifier.weight(1f))
                            PanelButton("Tampilkan lagi", { vm.undo("*") }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("sheet_munculkan"))
                        }
                    }
                }
            }
        }
    }
    picking?.let { f -> check?.let { MajorSheet(f, it, advice[f.id].orEmpty(), { major -> vm.pick(f, major); picking = null }) { picking = null } } }
    pieces?.let { PiecesSheet(it, vm::copyPart) { vm.closePieces(true) } }
    saving?.let { f -> EarlySheet(f.unit, f.problem, EarlyForm(), { form -> vm.answer(f, SheetAnswer.EARLY, form.wait.label, form); saving = null }) { saving = null } }
    editing?.let { e -> EarlySheet(e.unit, e.problem, e.form, { form -> vm.wait(e, form); editing = null }) { editing = null } }
    starting?.let { e -> StartDialog(e, { start -> vm.end(e, EarlyEnd.BD, start); starting = null }) { starting = null } }
    if (writing) WriteEarlySheet("tulis" in busy, writeError, { u, problem, place, start, form -> vm.write(u, problem, place, start, form) { writing = false } }) {
        writing = false
        vm.writeError.value = null
    }
    chat?.let { ChatSheet(it, act.openGroup, { q -> vm.openArchive(q, navigator) }) { vm.chat.value = null } }
    asking?.let { a ->
        AlertDialog(
            onDismissRequest = { vm.asking.value = null }, title = { Text("Kejadian yang sama?") }, text = { Text(a.same.question) },
            confirmButton = {
                PanelButton("Ya, gabung", {
                    vm.asking.value = null
                    vm.end(a.finding, EarlyEnd.KNOWN, into = a.same.no)
                }, compact = true, modifier = Modifier.testTag("sama_gabung"))
            },
            dismissButton = {
                PanelButton("Bukan, BD kedua", {
                    vm.asking.value = null
                    vm.end(a.finding, EarlyEnd.BD, a.start, force = true)
                }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("sama_kedua"))
            }
        )
    }
}

/** Bagian-bagiannya, dengan jumlah yang menunggu di tiap bagian. Yang dipilih digeser sampai terlihat utuh. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tabs(check: SheetCheck, tab: WatchTab, units: Boolean, onMessages: (() -> Unit)?, onPick: (WatchTab) -> Unit) {
    val work = check.at(FindingPlace.WORK)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in WatchTab.entries) {
            if (t == WatchTab.UNITS && !units) continue
            val n = when (t) {
                WatchTab.UNITS -> 0
                WatchTab.WORK -> work.size
                WatchTab.READY -> work.count { it.kind == FindingKind.NOT_READY }
                WatchTab.UPDATE -> check.update?.mistakes?.size ?: 0
                WatchTab.DECIDE -> check.at(FindingPlace.DECIDE, FindingPlace.STANDBY).size + check.early.size + (check.watch?.fresh?.toCheck ?: 0)
                WatchTab.ALL -> 0
            }
            val view = remember(t) { BringIntoViewRequester() }
            LaunchedEffect(t == tab) { if (t == tab) view.bringIntoView() }
            FilterPill(t.label, n.takeIf { it > 0 }, t == tab, { onPick(t) }, Modifier.bringIntoViewRequester(view).testTag("bagian_${t.name}"))
        }
        // Pesan laporan yang dibaca HP ini, satu kartu satu pesan: untuk menyalin, menghapus, dan mengajari asisten.
        if (onMessages != null) FilterPill("Pesan grup", null, false, onMessages, Modifier.testTag("bagian_PESAN"))
    }
}

@Composable
private fun SearchBox(value: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    OutlinedTextField(
        value, { onChange(it.take(60)) }, singleLine = true, placeholder = { Text("Contoh 901, torque rod, nama mekanik") }, leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = { IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Tutup pencarian") } }, shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp).focusRequester(focus).testTag("cari_pantauan")
    )
    // Dibuka dari tombol cari: langsung bisa mengetik. Dibuka dengan isi ("Riwayat DT-901"): hasilnya yang dilihat, bukan papan ketiknya.
    LaunchedEffect(Unit) { if (value.isEmpty()) focus.requestFocus() }
}

@Composable
private fun Quiet(text: String, tag: String = "tidak_ada") = Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalPanel.current.ink2, modifier = Modifier.padding(horizontal = 2.dp, vertical = 16.dp).testTag(tag))

/** Yang harus dibereskan, per tanggal Base Control: terbaru, lalu kemarin. */
private fun LazyListScope.workTab(
    check: SheetCheck, copies: SheetCopies, kind: FindingKind?, onKind: (FindingKind) -> Unit, folds: Set<String>, onFold: (String) -> Unit, onCopy: (List<Finding>) -> Unit, onGo: (WatchTab) -> Unit, card: @Composable (Finding) -> Unit
) {
    val days = check.days()
    if (days.isEmpty()) item(key = "kosong") { Quiet("Semua laporan sudah cocok dengan sheet.") }
    for ((date, all) in days) {
        item(key = "tgl-$date") { DayHead(date, check.newest, all, kind, onKind) }
        for (k in FindingKind.entries) {
            val list = all.filter { it.kind == k && (kind == null || kind == k) }.ifEmpty { null } ?: continue
            item(key = "judul-$date-${k.name}") {
                Column {
                    SectionHeader("${k.title} (${list.size})")
                    Text(k.help, style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
                    if (k == FindingKind.NOT_ENTERED) Batches(check, copies, date, onCopy)
                }
            }
            val id = "banyak-$date-${k.name}"
            val shown = if (id in folds || list.size <= MANY + 2) list else list.take(MANY)
            items(shown, key = { it.id }) { card(it) }
            if (shown.size < list.size) item(key = id) { PanelButton("Lihat ${list.size - shown.size} lagi", { onFold(id) }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.padding(bottom = 10.dp)) }
        }
    }
    if (kind == null) {
        findingsOf(check, FindingPlace.STANDBY, "Unit STANDBY", "Dilaporkan BD di grup, tetapi di UPDATE UNIT unitnya STANDBY. Anda yang memutuskan masuk BD atau tidak.", card)
        val spelled = check.at(FindingPlace.SPELLING)
        if (spelled.isNotEmpty()) {
            item(key = "ejaan") { Fold("Salah ketik biasa", maxOf(check.misspelled, spelled.size), "ejaan" in folds, { onFold("ejaan") }, Modifier.testTag("lipat_ejaan")) }
            if ("ejaan" in folds) items(spelled, key = { it.id }) { card(it) }
        }
    }
    item(key = "kaki") {
        val decide = check.at(FindingPlace.DECIDE).size + check.early.size + (check.watch?.fresh?.toCheck ?: 0)
        val old = check.at(FindingPlace.OLD).size
        Column(Modifier.padding(top = 10.dp)) {
            if (decide > 0) PanelButton("$decide menunggu keputusan Anda", { onGo(WatchTab.DECIDE) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("ke_putuskan"))
            if (old > 0) PanelButton("$old temuan dari tanggal yang lebih lama", { onGo(WatchTab.ALL) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("ke_lama"))
        }
    }
    if (check.newest.isEmpty()) {
        // Website sebelumnya belum punya bagian Semua, jadi yang ini tetap di sini.
        if (check.still.isNotEmpty()) item(key = "masih") { StillDown(check.still) }
    }
}

private const val MANY = 12

private fun LazyListScope.findingsOf(check: SheetCheck, place: FindingPlace, title: String, help: String, card: @Composable (Finding) -> Unit) {
    val list = check.at(place)
    if (list.isEmpty()) return
    item(key = "judul-${place.name}") {
        Column {
            SectionHeader("$title (${list.size})")
            Text(help, style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
        }
    }
    items(list, key = { it.id }) { card(it) }
}

/** "Minggu 27/12, terbaru di Base Control", dengan hitungan tiap jenisnya. Hitungannya sekaligus saringan. */
@Composable
private fun DayHead(date: String, newest: String, list: List<Finding>, kind: FindingKind?, onKind: (FindingKind) -> Unit) {
    val panel = LocalPanel.current
    Column(Modifier.padding(top = 14.dp).testTag("tanggal_${date.take(5)}")) {
        if (date.isNotEmpty()) Row(verticalAlignment = Alignment.Bottom) {
            Text(SheetDate.title(date), style = MaterialTheme.typography.titleLarge, color = panel.ink)
            val name = if (date == newest) "terbaru di Base Control" else if (date == SheetDate.plus(newest, -1)) "kemarin" else "belum dibuat di sheet"
            Text(name, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(start = 9.dp, bottom = 2.dp))
        }
        if (list.isEmpty()) Text("Sudah beres semua.", style = MaterialTheme.typography.bodyLarge, color = panel.rfu.text, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp).testTag("beres_${date.take(5)}"))
        else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in FindingKind.entries) list.count { it.kind == k }.takeIf { it > 0 }?.let { n -> FilterPill(k.short, n, kind == k, { onKind(k) }, Modifier.testTag("jenis_${k.key}_${date.take(5)}")) }
        }
    }
}

/** Yang butuh jawaban: pesan yang belum pasti, unit standby, BD yang sama atau bukan, dan temuan awal. */
private fun LazyListScope.decideTab(check: SheetCheck, asked: List<AskedMessage>?, busy: Set<String>, act: DayActions, days: WatchDays, card: @Composable (Finding) -> Unit, early: @Composable (EarlyFinding) -> Unit, onWrite: () -> Unit) {
    val waiting = check.watch?.fresh?.toCheck ?: 0
    if (!asked.isNullOrEmpty()) {
        item(key = "judul-tanya") {
            Column {
                SectionHeader("Pesan yang belum pasti (${asked.size})")
                Text("Belum masuk BD aktif dan Rekap sampai dijawab.", style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
            }
        }
        items(asked, key = { "tanya-${it.id}" }) { m -> AskedCard(m, m.id in busy, act, { q, a -> days.reply(m, q, a) }, { q, u -> days.replyUnit(m, q, u) }) { days.drop(m) } }
    } else if (asked == null && waiting > 0) item(key = "tanya-website") { Quiet("$waiting pesan belum pasti. Jawab di website, atau pasang website versi 30 Desember supaya bisa dijawab dari sini.", "tanya_website") }
    findingsOf(check, FindingPlace.STANDBY, "Unit STANDBY", "Dilaporkan BD di grup, tetapi di UPDATE UNIT unitnya STANDBY. Tentukan masuk BD atau tidak.", card)
    val decide = check.at(FindingPlace.DECIDE)
    for (k in FindingKind.entries.filter { it.toDecide }) {
        val list = decide.filter { it.kind == k }.ifEmpty { null } ?: continue
        item(key = "judul-${k.name}") {
            Column {
                SectionHeader("${k.title} (${list.size})")
                Text(k.help, style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
            }
        }
        items(list, key = { it.id }) { card(it) }
    }
    if (check.watch != null) {
        item(key = "judul-awal") {
            Column {
                SectionHeader(if (check.early.isEmpty()) "Temuan awal" else "Temuan awal (${check.early.size})")
                Text("Belum bisa diinput: masih menunggu info dari mekanik atau GL. Tidak dihitung BD aktif.", style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
                PanelButton("Tulis temuan awal", onWrite, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.padding(bottom = 12.dp).testTag("sheet_tulis"))
            }
        }
        items(check.early, key = { "awal-${it.no}" }) { early(it) }
    }
    if (decide.isEmpty() && check.early.isEmpty() && asked.isNullOrEmpty() && waiting == 0 && check.at(FindingPlace.STANDBY).isEmpty()) item(key = "kosong") { Quiet("Tidak ada yang menunggu keputusan Anda.") }
}

/** Temuan dari tanggal yang lebih lama, dan BD lama yang laporannya tidak ada di website. */
private fun LazyListScope.olderFindings(check: SheetCheck, folds: Set<String>, onFold: (String) -> Unit, card: @Composable (Finding) -> Unit) {
    val old = check.at(FindingPlace.OLD)
    if (old.isNotEmpty()) {
        item(key = "lama") { Fold("Temuan dari tanggal yang lebih lama", old.size, "lama" in folds, { onFold("lama") }, Modifier.padding(top = 6.dp).testTag("lipat_lama")) }
        if ("lama" in folds) items(old, key = { it.id }) { card(it) }
    }
    if (check.still.isNotEmpty()) item(key = "masih") { StillDown(check.still) }
}

@Composable
private fun NotYet(access: SheetState.Access, navigator: Navigator) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("sheet_belum")) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                when (access) {
                    SheetState.Access.NOT_LINKED -> "Sambungkan dulu ke website"
                    SheetState.Access.NOT_SUPPORTED -> "Websitenya belum bisa mencocokkan sheet"
                    else -> "Masuk sekali lagi"
                },
                style = MaterialTheme.typography.titleMedium, color = panel.ink
            )
            Text(
                when (access) {
                    SheetState.Access.NOT_LINKED -> "Yang membandingkan laporan dengan Google Sheet adalah website Laporan BD. Sambungkan HP ini ke sana, cukup sekali."
                    SheetState.Access.NOT_SUPPORTED -> "Pasang dulu versi website yang baru (v291127 atau sesudahnya), lalu masuk sekali lagi di sini."
                    else -> "Sambungan HP ini hanya boleh mengirim. Tulis password sekali lagi supaya juga boleh membaca hasilnya."
                },
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2
            )
            PanelButton(if (access == SheetState.Access.NOT_LINKED) "Sambungkan" else "Masuk lagi", { navigator.open(Routes.SEND) }, modifier = Modifier.fillMaxWidth().testTag("sheet_masuk"))
        }
    }
}

/** Keadaan sumbernya. Selama semuanya terbaca cukup satu baris; kartu lengkapnya muncul hanya bila ada yang perlu dibereskan. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusCard(state: SheetState, busy: Boolean, onRefresh: () -> Unit, onSetup: () -> Unit, navigator: Navigator, onOpen: (String) -> Unit) {
    val panel = LocalPanel.current
    val check = state.check
    val setup = check?.setup
    val line = state.line()
    val trouble = state.trouble
    val stale = line != null && line.tone == SheetLine.Tone.WAIT && line.title.startsWith("Sheet")
    if (check != null && setup != null && trouble == null && setup.readAt > 0 && setup.error.isEmpty() && !stale) {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp).testTag("sheet_keadaan"), verticalAlignment = Alignment.CenterVertically) {
            Lamp(panel.rfu.lamp, size = 9.dp)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text("Sheet terbaca ${Format.clockDay(setup.readAt)}", style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.testTag("sheet_judul"))
                Text(
                    listOfNotNull("${check.matched} laporan sudah cocok", check.watch?.fresh?.chat?.takeIf { it > 0 }?.let { "chat terakhir ${Format.clockDay(it)}" }).joinToString(", ") + if (check.source.pasted) ", memakai baris yang ditempel" else "",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.testTag("sheet_segar")
                )
            }
            IconButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.testTag("sheet_ulang")) { Icon(Icons.Rounded.Refresh, contentDescription = "Baca ulang sheet", tint = if (busy || state.loading) panel.ink3 else panel.ink2) }
            check.source.takeUnless { it.pasted }?.link()?.let { link -> IconButton(onClick = { onOpen(link) }, modifier = Modifier.testTag("sheet_buka")) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Buka sheet", tint = panel.ink2) } }
        }
        OldSite(check)
        return
    }
    PanelCard(Modifier.testTag("sheet_keadaan")) {
        Column(Modifier.padding(15.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Lamp(if (trouble != null) panel.continued.lamp else if (setup == null || setup.readAt == 0L) panel.ink3 else if (stale) panel.continued.lamp else panel.rfu.lamp, Modifier.padding(top = 6.dp), size = 11.dp, on = setup != null)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            trouble != null -> trouble.title
                            setup == null -> if (state.loading) "Memeriksa…" else "Belum diperiksa"
                            setup.id.isEmpty() && setup.pastedAt == 0L -> "Link sheet belum diisi"
                            setup.error.isNotEmpty() -> setup.error
                            setup.readAt == 0L -> "Jembatannya belum dipasang"
                            else -> "Sheet terbaca ${Format.clockDay(setup.readAt)}"
                        },
                        style = MaterialTheme.typography.titleMedium, color = panel.ink, modifier = Modifier.testTag("sheet_judul")
                    )
                    val note = when {
                        trouble != null -> (state.detail?.let { "$it. " } ?: "${trouble.help} ") + if (state.checkedAt > 0) "Yang tampil hasil ${Format.clockDay(state.checkedAt)}." else ""
                        setup == null -> null
                        setup.id.isEmpty() && setup.pastedAt == 0L -> "Tempel link Google Sheet Base Control di pengaturan."
                        setup.readAt == 0L && setup.error.isEmpty() -> "Sheet ini tidak dibuka untuk umum, jadi yang membacanya skrip kecil di akun Google Anda. Dipasang sekali dari komputer: buka website, menu Cek laporan, lalu Pengaturan."
                        line?.tone == SheetLine.Tone.WAIT && line.title == "Sheet belum terbaca lagi" -> line.text
                        else -> "${check!!.matched} laporan sudah cocok" + if (check.source.pasted) ", memakai baris yang ditempel di website." else "."
                    }
                    if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp))
                    check?.watch?.fresh?.chat?.takeIf { it > 0 }?.let { Text("Chat grup terakhir ${Format.clockDay(it)}.", style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(top = 3.dp).testTag("sheet_segar")) }
                }
            }
            val link = check?.source?.takeUnless { it.pasted }?.link()
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    trouble?.retry == com.messagevault.app.core.send.SendRetry.SIGN_IN -> PanelButton("Masuk lagi", { navigator.open(Routes.SEND) }, compact = true)
                    setup != null && setup.id.isEmpty() && setup.pastedAt == 0L -> PanelButton("Isi link sheet", onSetup, compact = true, modifier = Modifier.testTag("sheet_isi_link"))
                    else -> PanelButton(if (busy || state.loading) "Memeriksa…" else "Baca ulang", onRefresh, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("sheet_ulang"))
                }
                if (link != null) PanelButton("Buka sheet", { onOpen(link) }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("sheet_buka"))
            }
        }
    }
    check?.takeIf { it.setup.readAt > 0 }?.let { OldSite(it) }
}

/** Websitenya belum versi terbaru: apa yang belum bisa tampil, dan sebabnya. */
@Composable
private fun OldSite(check: SheetCheck) {
    val panel = LocalPanel.current
    if (check.watch == null || check.newest.isEmpty()) Text(
        if (check.watch == null) "Chat asli dan Temuan awal muncul sesudah websitenya diganti ke versi baru." else "RFU per tanggal, UPDATE UNIT, dan pencarian muncul sesudah websitenya diganti ke versi 30 Desember.",
        style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 20.dp, top = 2.dp).testTag("sheet_website_lama")
    )
}

/** Beberapa laporan baru di [date] yang bisa ditempel sekaligus. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Batches(check: SheetCheck, copies: SheetCopies, date: String, onCopy: (List<Finding>) -> Unit) {
    val groups = remember(check, copies, date) { SheetCopies.batches(check, copies).filter { date.isEmpty() || it[0].date == date } }
    if (groups.isEmpty()) return
    FlowRow(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groups.forEachIndexed { i, g ->
            PanelButton("Salin ${g.size} baris ${g[0].copies[0].date.take(5)} ${g[0].copies[0].shift}", { onCopy(g) }, icon = Icons.Outlined.ContentCopy, compact = true, modifier = Modifier.testTag("sheet_borong_$i"))
        }
    }
}

/** Satu temuan: apa yang salah dalam satu kalimat, pesan grup yang menjadi buktinya, dan tindakannya. Selebihnya di rinciannya. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindingCard(
    f: Finding, check: SheetCheck, copies: SheetCopies, busy: Boolean, picks: List<MajorPick>, expanded: Boolean, onExpand: () -> Unit, onCopy: () -> Unit, onAnswer: (SheetAnswer, String) -> Unit,
    onPick: (String) -> Unit, onMore: () -> Unit, act: DayActions, onEarly: (() -> Unit)?, onNotBd: (() -> Unit)?
) {
    val panel = LocalPanel.current
    val copied = copies.marks[f.id]
    // Unit standby belum tentu masuk BD: yang ditampilkan keputusannya, bukan baris salinnya.
    val rows = if (f.standby != null) emptyList() else f.copies
    val decide = f.standby != null || f.kind.toDecide && rows.isEmpty()
    val now = f.cell("komponen", check.source)
    StripCard((if (f.standby != null) panel.running else panel.of(f.kind)).lamp, Modifier.testTag("temuan_${f.kind.key}_${f.unit}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(f.unit)
            Spacer(Modifier.width(10.dp))
            val status = BdStatus.entries.firstOrNull { it.name == f.status } ?: BdStatus.BD
            StatusChip(panel.tone(BdJob.BREAKDOWN, status), f.status)
            Spacer(Modifier.width(8.dp))
            if (check.newest.isNotEmpty() && f.date.isNotEmpty() && f.date != check.newest) Tag(f.date.take(5))
            if (f.waiting) Text("menunggu sheet dibaca", style = MaterialTheme.typography.labelMedium, color = panel.ink3, modifier = Modifier.padding(start = 6.dp))
        }
        Text(f.problem.ifEmpty { "Masalahnya belum ditulis" }, style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.padding(top = 8.dp))
        Text(whenAndWhere(f, check.source), style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        val report = f.report
        val latest = report?.latest
        // Pendingan yang digabung: garis waktunya sudah menjelaskan semuanya, jadi kalimat panjangnya tidak diulang.
        if (report != null && latest != null && (expanded || f.joined)) Timeline("${report.date.take(5)} ${dots(report.start)}", listOf(report.place, report.problem).filter { it.isNotEmpty() }.joinToString(" · "), latest, Modifier.padding(top = 5.dp))
        if (latest == null || !f.joined) f.said.takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 6.dp)) }
        val quote = f.quotes.firstOrNull()
        when {
            quote != null && !expanded -> ChatLineBox(quote, { act.openQuote(quote, f.unit, report?.no) }, Modifier.padding(top = 9.dp).testTag("pesan_${f.unit}"), more = f.messages - 1)
            quote != null -> Quote(quote, f.unit, f.messages, act.openGroup, { act.allChat(f.unit, report?.no) }, Modifier.padding(top = 9.dp)) { act.openQuote(quote, f.unit, report?.no) }
            check.watch != null && (f.kind == FindingKind.TWICE_OPEN || f.kind == FindingKind.WRONG_READY) -> PanelButton("Lihat chat ${f.unit}", { act.allChat(f.unit, null) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("chat_${f.unit}"))
        }
        // Yang komponennya belum ada tidak bisa disalin utuh, jadi pilihannya langsung terlihat.
        val pickNow = f.kind == FindingKind.NOT_ENTERED && f.standby == null
        if (pickNow && now.isEmpty() && !expanded) Majors(f, check, picks, busy, onPick, onMore)
        if (expanded) {
            f.notes.drop(if (f.said.isEmpty()) 0 else 1).filter { it !in f.said }.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 5.dp)) }
            Reasons(f, startOpen = true, Modifier.padding(top = 4.dp))
            f.copies.forEachIndexed { i, c ->
                Spacer(Modifier.height(if (i == 0) 10.dp else 8.dp))
                if (f.copies.size > 1) Text(c.date + if (c.shift.isEmpty()) "" else ", shift ${c.shift}", style = MaterialTheme.typography.labelMedium, color = panel.ink2, modifier = Modifier.padding(bottom = 4.dp))
                Cells(f, i, check.source)
            }
            if (pickNow) Majors(f, check, picks, busy, onPick, onMore)
        }
        if (decide) FlowRow(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            f.answers.forEachIndexed { i, (a, label) -> PanelButton(label, { onAnswer(a, label) }, kind = if (i == 0) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("jawab_${f.unit}_${a.name}")) }
        }
        if (rows.isNotEmpty()) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelButton(
                if (copied != null) "Salin lagi" else if (rows.size == 1) "Salin baris" else "Salin ${rows.size} baris", onCopy, icon = Icons.Outlined.ContentCopy, compact = true, enabled = !busy,
                kind = if (copied != null) ButtonKind.OUTLINE else ButtonKind.PRIMARY, modifier = Modifier.testTag("salin_${f.unit}")
            )
            copies.shown(f, check)?.let { cell ->
                Text(
                    (if (copied != null) "Disalin ${Format.time(copied.at)}. Tempel di sel " else "tempel di sel ") + cell, style = MaterialTheme.typography.bodySmall, color = panel.ink2,
                    modifier = Modifier.padding(start = 11.dp).testTag("sel_${f.unit}")
                )
            }
        }
        FlowRow(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.Center) {
            val link = f.row?.let { check.source.takeUnless { s -> s.pasted }?.link(check.source.letter + it.row) }
            if (link != null) PanelButton("Buka baris ${f.row!!.row}", { act.openLink(link) }, kind = ButtonKind.QUIET, compact = true)
            if (!decide) for ((a, label) in f.answers) PanelButton(label, { onAnswer(a, label) }, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("jawab_${f.unit}_${a.name}"))
            if (onNotBd != null) PanelButton("Bukan BD", onNotBd, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("bukan_${f.unit}"))
            if (onEarly != null) PanelButton("Temuan awal, tunggu info", onEarly, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("tunda_${f.unit}"))
            if (expanded && check.newest.isNotEmpty()) PanelButton("Riwayat ${f.unit}", { act.find(f.unit) }, kind = ButtonKind.QUIET, compact = true)
            PanelButton(if (expanded) "Tutup rincian" else "Rincian", onExpand, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("rinci_${f.unit}"))
        }
    }
}

private fun whenAndWhere(f: Finding, source: SheetSource): String {
    val l = f.report?.takeIf { f.kind != FindingKind.EMPTY && f.kind != FindingKind.MISFIT }
    val r = f.row
    fun clock(from: String, to: String) = if (from.isNotEmpty()) from.replace(':', '.') + (if (to.isNotEmpty()) "–" + to.replace(':', '.') else "") else if (to.isNotEmpty()) "Ready " + to.replace(':', '.') else ""
    val parts = if (l != null) listOf(l.date.take(5), clock(l.start, l.stop), l.place.ifEmpty { if (f.quotes.isEmpty()) l.group else "" }) else if (r != null) listOf(r.date.take(5), clock(r.start, r.stop), if (source.pasted) "" else "baris ${r.row}") else emptyList()
    return parts.filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Barisnya seperti di sheet, bisa digeser ke samping. Kolom rumus diarsir: selnya kosong saat disalin, jadi rumusnya tidak terhapus. */
@Composable
private fun Cells(f: Finding, index: Int, source: SheetSource) {
    val panel = LocalPanel.current
    val copy = f.copies[index]
    val cells = copy.cells
    val shape = RoundedCornerShape(9.dp)
    Row(Modifier.clip(shape).background(panel.raised).border(1.dp, panel.line, shape).horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min).testTag("baris_${f.unit}")) {
        source.columns.forEachIndexed { i, key ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(panel.line))
            if (key.isEmpty()) Box(
                Modifier.width(13.dp).fillMaxHeight().drawBehind {
                    var y = -size.width
                    while (y < size.height) {
                        drawLine(panel.line, Offset(0f, y + size.width), Offset(size.width, y), strokeWidth = 1.5.dp.toPx())
                        y += 6.dp.toPx()
                    }
                }
            ) else {
                val value = cells.getOrNull(i).orEmpty()
                val changed = copy.row != null && key in f.changes
                val needed = value.isEmpty() && key in NEEDED
                Column(Modifier.fillMaxHeight().background(if (changed) panel.rfu.lamp.copy(alpha = 0.16f) else Color.Transparent).widthIn(min = 58.dp, max = if (key == "problem" || key == "tindakan") 230.dp else 150.dp).padding(horizontal = 10.dp, vertical = 7.dp)) {
                    Text(SheetSource.columnName(key), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp), color = panel.ink3, maxLines = 1)
                    Text(
                        value.ifEmpty { if (needed) "belum ada" else if (changed) "dikosongkan" else "–" }, style = MaterialTheme.typography.bodyMedium, color = if (needed) panel.bd.text else panel.ink, maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val NEEDED = setOf("hm", "posisi", "komponen")

/** Pilihan komponen, yang paling utama dulu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Majors(f: Finding, check: SheetCheck, picks: List<MajorPick>, busy: Boolean, onPick: (String) -> Unit, onMore: () -> Unit) {
    val panel = LocalPanel.current
    val now = f.cell("komponen", check.source)
    Column(Modifier.padding(top = 10.dp)) {
        Text(if (now.isEmpty()) "Pilih komponennya" else "Komponen", style = MaterialTheme.typography.labelMedium, color = if (now.isEmpty()) panel.bd.text else panel.ink2)
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val shown = (if (now.isEmpty() || picks.any { it.name == now }) picks else listOf(MajorPick(now, "dipakai sekarang")) + picks).take(4)
            shown.forEachIndexed { i, p ->
                val on = p.name == now
                Column(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) panel.ink else panel.raised).border(1.dp, if (on) panel.ink else panel.line, RoundedCornerShape(10.dp))
                        .clickable(enabled = !busy && !on) { onPick(p.name) }.testTag("komponen_${f.unit}_$i").padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(p.name, style = MaterialTheme.typography.labelLarge, color = if (on) panel.background else panel.ink)
                    Text((if (i == 0) "utama" else "pilihan lain") + " · " + p.why, style = MaterialTheme.typography.labelSmall, color = if (on) panel.background.copy(alpha = 0.75f) else panel.ink2)
                }
            }
            PanelButton(if (shown.isEmpty()) "Pilih dari daftar" else "Lainnya…", onMore, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("komponen_${f.unit}_lain"))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MajorSheet(f: Finding, check: SheetCheck, picks: List<MajorPick>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    val now = f.cell("komponen", check.source)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 12.dp)) {
            Text("Komponen ${f.unit}", style = MaterialTheme.typography.titleLarge, color = panel.ink)
            Text(f.problem, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(bottom = 8.dp))
        }
        LazyColumn(Modifier.testTag("daftar_komponen"), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp)) {
            val names = picks.map { it.name }
            items((names + check.majors.filter { it !in names })) { name ->
                Row(Modifier.fillMaxWidth().clickable { onPick(name) }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.bodyLarge, color = panel.ink, modifier = Modifier.weight(1f))
                    val note = if (name == now) "sekarang" else picks.firstOrNull { it.name == name }?.why
                    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                }
                HorizontalDivider(color = panel.line)
            }
        }
    }
}

/** Baris pertama tab berisi rumus untuk seluruh kolom: ditempel per bagian, melewati sel rumusnya. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PiecesSheet(p: SheetPieces, onCopy: (SheetPart) -> Unit, onDone: () -> Unit) {
    val panel = LocalPanel.current
    var done by remember { mutableStateOf(emptySet<String>()) }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 24.dp).testTag("sheet_bagian"), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Baris ${p.row} berisi rumus", style = MaterialTheme.typography.titleLarge, color = panel.ink)
            Text("Ini baris pertama tabnya. Tempel per bagian, supaya rumusnya tidak terhapus. Baris berikutnya kembali seperti biasa.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
            for (part in p.parts) PanelCard(Modifier.testTag("bagian_${part.cell}"), highlighted = part.cell in done, onClick = {
                onCopy(part)
                done = done + part.cell
            }) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Text((if (part.cell in done) "Disalin. Tempel di sel " else "Salin untuk sel ") + part.cell, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                    Text(part.columns.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                }
            }
            PanelButton("Selesai", onDone, kind = ButtonKind.OUTLINE, modifier = Modifier.fillMaxWidth().testTag("bagian_selesai"))
        }
    }
}

/** BD di sheet yang laporannya tidak ada di website: biasanya BD lama. */
@Composable
private fun StillDown(list: List<SheetStill>) {
    val panel = LocalPanel.current
    var open by rememberSaveable { mutableStateOf(false) }
    PanelCard(Modifier.padding(top = 8.dp).testTag("sheet_masih"), onClick = { open = !open }) {
        Column(Modifier.padding(15.dp)) {
            Text("Masih BD di sheet, belum ada laporannya (${list.size})", style = MaterialTheme.typography.titleSmall, color = panel.ink)
            Text("Biasanya BD lama yang mulainya sebelum HP membaca grup. Tidak perlu diapa-apakan.", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (open) for (s in list) Row(Modifier.padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                UnitPlate(s.unit, fontSize = 15.sp)
                Text("${s.since.take(5)} ${s.problem}", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(start = 10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Di Beranda: hanya tampil bila ada yang perlu dibereskan, atau perlu masuk lagi supaya hasil dari website terbaca. */
@Composable
fun SheetStrip(navigator: Navigator, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val state by remember { container.sheet.state }.collectAsStateWithLifecycle(SheetState())
    val panel = LocalPanel.current
    val line = when (state.access) {
        // Jumlah yang harus dikerjakan sudah ada di kotak angka Beranda; yang ditulis di sini hanya bila sheetnya tidak terbaca.
        SheetState.Access.READY -> state.line()?.takeIf { it.tone != SheetLine.Tone.GOOD && (state.board == null || !it.title.startsWith(SheetLine.PREFIX)) }
        SheetState.Access.NOT_ALLOWED -> SheetLine("Cek laporan dengan sheet sudah bisa di HP", "Masuk sekali lagi supaya HP ini boleh membaca hasilnya.", SheetLine.Tone.OFF)
        else -> null
    } ?: return
    PanelCard(modifier.testTag("beranda_sheet"), highlighted = line.tone == SheetLine.Tone.BAD, onClick = navigator::watch) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Lamp(panel.of(line.tone).lamp, size = 11.dp)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(line.title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Text(line.text, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
        }
    }
}
