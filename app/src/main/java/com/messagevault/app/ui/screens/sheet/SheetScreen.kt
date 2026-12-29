package com.messagevault.app.ui.screens.sheet

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.EarlyEnd
import com.messagevault.app.core.sheet.EarlyFinding
import com.messagevault.app.core.sheet.EarlyForm
import com.messagevault.app.core.sheet.EarlyReply
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.SheetAnswer
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.SheetCopies
import com.messagevault.app.core.sheet.SheetLine
import com.messagevault.app.core.sheet.SheetPart
import com.messagevault.app.core.sheet.SheetReply
import com.messagevault.app.core.sheet.SheetSource
import com.messagevault.app.core.sheet.SheetStill
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.sheet.ChatDoor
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
    SheetState.Access.NOT_SUPPORTED -> "Websitenya belum versi yang punya Pantauan"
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

/** Saringan di atas daftar. Yang [number] tampil sebagai angka besar, sama dengan di website; selebihnya tombol kecil di bawahnya. */
private enum class SheetFilter(val label: String, val kinds: Set<FindingKind>, val number: Boolean) {
    ALL("Total temuan", FindingKind.entries.toSet(), true),
    NOT_ENTERED("Belum diinput", setOf(FindingKind.NOT_ENTERED), true),
    EARLY("Temuan awal", emptySet(), true),
    WRONG("Salah Ready", setOf(FindingKind.WRONG_READY), true),
    EMPTY("Data kosong", setOf(FindingKind.EMPTY), true),
    DECIDE("Perlu konfirmasi", FindingKind.entries.filter { it.toDecide }.toSet(), true),
    NOT_READY("Belum di-Ready-kan", setOf(FindingKind.NOT_READY), false),
    MISFIT("Salah isi", setOf(FindingKind.MISFIT), false),
    OTHER("Lainnya", setOf(FindingKind.NOT_CARRIED, FindingKind.NO_STOP, FindingKind.TIME, FindingKind.DOUBLE, FindingKind.DATE), false);

    fun count(findings: List<Finding>, early: List<EarlyFinding>): Int = findings.count { it.kind in kinds } + if (this == ALL || this == EARLY) early.size else 0
}

private fun PanelColors.of(f: SheetFilter): Color = when (f) {
    SheetFilter.ALL -> ink
    SheetFilter.NOT_ENTERED, SheetFilter.WRONG -> bd.lamp
    SheetFilter.EARLY -> accent
    SheetFilter.EMPTY -> continued.lamp
    else -> running.lamp
}

/**
 * Pantauan: chat grup, laporan, dan Google Sheet Base Control yang saling dicocokkan. Tiap temuan membawa chat aslinya, alasannya, dan baris siap tempel;
 * yang belum bisa diinput menunggu di Temuan awal. [unit] = hanya temuan unit itu.
 */
@Composable
fun SheetScreen(navigator: Navigator, unit: String? = null) {
    val vm = vaultViewModel { SheetViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val advice by vm.advice.collectAsStateWithLifecycle()
    val pieces by vm.pieces.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val owner = LocalLifecycleOwner.current
    var filter by rememberSaveable { mutableStateOf(SheetFilter.ALL) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<Finding?>(null) }
    var only by rememberSaveable(unit) { mutableStateOf(unit) }
    var saving by remember { mutableStateOf<Finding?>(null) }
    var editing by remember { mutableStateOf<EarlyFinding?>(null) }
    var starting by remember { mutableStateOf<EarlyFinding?>(null) }
    var writing by rememberSaveable { mutableStateOf(false) }
    val chat by vm.chat.collectAsStateWithLifecycle()
    val asking by vm.asking.collectAsStateWithLifecycle()
    val writeError by vm.writeError.collectAsStateWithLifecycle()
    val openGroup: (ChatQuote) -> Unit = { vm.openGroup(context, it) }
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.watch() } }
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
    val check = state.check
    VaultScaffold(
        title = "Pantauan", subtitle = if (state.access == SheetState.Access.READY) check?.source?.tab?.ifEmpty { null }?.let { "Tab $it" } else null, onBack = navigator::back, snackbarHostState = snackbar,
        actions = {
            if (state.access == SheetState.Access.READY) IconButton(onClick = { navigator.open(Routes.SHEET_SETUP) }, modifier = Modifier.testTag("sheet_atur")) { Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan sheet") }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("cek_sheet"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 40.dp)) {
            if (state.access == SheetState.Access.LOADING) return@LazyColumn
            if (state.access != SheetState.Access.READY) {
                item(key = "belum") { NotYet(state.access, navigator) }
                return@LazyColumn
            }
            item(key = "keadaan") { StatusCard(state, "muat" in busy, vm::refresh, { navigator.open(Routes.SHEET_SETUP) }, navigator, onWrite = if (check?.watch != null) ({ writing = true }) else null) { link -> openLink(context, container, link) } }
            if (check == null || check.setup.readAt == 0L) return@LazyColumn
            val mine = check.findings.filter { only == null || it.unit == only }
            val early = check.early.filter { only == null || it.unit == only }
            val shown = mine.filter { it.kind in filter.kinds }
            val earlyShown = if (filter == SheetFilter.ALL || filter == SheetFilter.EARLY) early else emptyList()
            if (check.findings.isNotEmpty() || check.early.isNotEmpty() || check.watch != null) item(key = "saring") {
                Column(Modifier.padding(top = 12.dp, bottom = 10.dp).testTag("angka"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in SheetFilter.entries.filter { it.number }.chunked(3)) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (f in row) NumberTile(f.label, f.count(mine, early), filter == f, LocalPanel.current.of(f), { filter = if (filter == f) SheetFilter.ALL else f }, Modifier.weight(1f).fillMaxHeight().testTag("saring_${f.name}"))
                    }
                    val small = SheetFilter.entries.filter { !it.number && (it.count(mine, early) > 0 || it == filter) }
                    if (small.isNotEmpty() || only != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        only?.let { u -> FilterPill("Hanya $u  ✕", null, true, { only = null }, Modifier.testTag("saring_unit")) }
                        for (f in small) FilterPill(f.label, f.count(mine, early), filter == f, { filter = if (filter == f) SheetFilter.ALL else f }, Modifier.testTag("saring_${f.name}"))
                    }
                }
            }
            if (shown.isEmpty() && earlyShown.isEmpty()) item(key = "kosong") {
                Text(
                    if (only != null) "Tidak ada temuan untuk $only." else if (filter == SheetFilter.EARLY) "Tidak ada yang sedang menunggu." else if (check.findings.isEmpty()) "Semua laporan sudah cocok dengan sheet." else "Tidak ada di bagian ini.",
                    style = MaterialTheme.typography.bodyLarge, color = LocalPanel.current.ink2, modifier = Modifier.padding(horizontal = 2.dp, vertical = 18.dp)
                )
            }
            if (earlyShown.isNotEmpty()) {
                item(key = "judul-awal") {
                    Column {
                        SectionHeader("Temuan awal (${earlyShown.size})")
                        Text("Belum bisa diinput: masih menunggu info dari mekanik atau GL. Tidak dihitung BD aktif.", style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
                    }
                }
                items(earlyShown, key = { "awal-${it.no}" }) { e ->
                    EarlyCard(e, check.source, e.no in busy, System.currentTimeMillis(), openGroup, { vm.openChat(e.unit, e.no) }, { editing = e }, { end -> if (end == EarlyEnd.BD) starting = e else vm.end(e, end) }) { link -> openLink(context, container, link) }
                }
            }
            for (kind in FindingKind.entries) {
                val list = shown.filter { it.kind == kind }
                if (list.isEmpty()) continue
                item(key = "judul-${kind.name}") {
                    Column {
                        SectionHeader("${kind.title} (${list.size})")
                        Text(kind.help, style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
                        if (kind == FindingKind.NOT_ENTERED) Batches(check, state.copies, vm::copy)
                    }
                }
                items(list, key = { it.id }) { f ->
                    FindingCard(
                        f, check, state.copies, f.id in busy, advice[f.id].orEmpty(), expanded = opened == f.id, onExpand = { opened = if (opened == f.id) null else f.id }, onCopy = { vm.copy(listOf(f)) },
                        onAnswer = { a, label -> vm.answer(f, a, label) }, onPick = { vm.pick(f, it) }, onMore = { picking = f }, onOpenRow = { link -> openLink(context, container, link) },
                        onOpenGroup = openGroup, onChat = { vm.openChat(f.unit, f.report?.no) }, onEarly = if (f.canWait && check.watch != null) ({ saving = f }) else null,
                        onNotBd = if (f.kind == FindingKind.NOT_ENTERED && f.canWait && check.watch != null) ({ vm.notBd(f) }) else null
                    )
                }
            }
            if (filter == SheetFilter.ALL && check.still.isNotEmpty()) item(key = "masih") { StillDown(check.still) }
            if (check.hidden > 0) item(key = "tersembunyi") {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${check.hidden} temuan yang sudah Anda nyatakan benar tidak ditampilkan.", style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink3, modifier = Modifier.weight(1f))
                    PanelButton("Tampilkan lagi", { vm.undo("*") }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("sheet_munculkan"))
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
    chat?.let { ChatSheet(it, openGroup, { q -> vm.openArchive(q, navigator) }) { vm.chat.value = null } }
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

@Composable
private fun NotYet(access: SheetState.Access, navigator: Navigator) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("sheet_belum")) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                when (access) {
                    SheetState.Access.NOT_LINKED -> "Sambungkan dulu ke website"
                    SheetState.Access.NOT_SUPPORTED -> "Websitenya belum punya Pantauan"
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusCard(state: SheetState, busy: Boolean, onRefresh: () -> Unit, onSetup: () -> Unit, navigator: Navigator, onWrite: (() -> Unit)?, onOpen: (String) -> Unit) {
    val panel = LocalPanel.current
    val check = state.check
    val setup = check?.setup
    val line = state.line()
    val trouble = state.trouble
    PanelCard(Modifier.testTag("sheet_keadaan")) {
        Column(Modifier.padding(15.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Lamp(if (trouble != null) panel.continued.lamp else if (setup == null || setup.readAt == 0L) panel.ink3 else if (line != null && line.tone == SheetLine.Tone.WAIT && line.title.startsWith("Sheet")) panel.continued.lamp else panel.rfu.lamp, Modifier.padding(top = 6.dp), size = 11.dp, on = setup != null)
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
                        setup.readAt == 0L && setup.error.isEmpty() -> "Sheet ini tidak dibuka untuk umum, jadi yang membacanya skrip kecil di akun Google Anda. Dipasang sekali dari komputer: buka website, menu Pantauan, lalu Pengaturan."
                        line?.tone == SheetLine.Tone.WAIT && line.title == "Sheet belum terbaca lagi" -> line.text
                        else -> "${check!!.matched} laporan sudah cocok" + if (check.source.pasted) ", memakai baris yang ditempel di website." else "."
                    }
                    if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp))
                    if (check != null && check.watch == null && check.setup.readAt > 0) Text(
                        "Chat asli dan Temuan awal muncul sesudah websitenya diganti ke v291127.", style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(top = 3.dp).testTag("sheet_website_lama")
                    )
                    check?.watch?.fresh?.let { f ->
                        val said = listOfNotNull(f.chat.takeIf { it > 0 }?.let { "Chat grup terakhir ${Format.clockDay(it)}" }, f.toCheck.takeIf { it > 0 }?.let { "$it pesan belum pasti, jawab di menu Pantauan website" })
                        if (said.isNotEmpty()) Text(said.joinToString(". ") + ".", style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(top = 3.dp).testTag("sheet_segar"))
                    }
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
                if (onWrite != null) PanelButton("Tulis temuan awal", onWrite, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("sheet_tulis"))
            }
        }
    }
}

/** Beberapa laporan baru yang bisa ditempel sekaligus. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Batches(check: SheetCheck, copies: SheetCopies, onCopy: (List<Finding>) -> Unit) {
    val groups = remember(check, copies) { SheetCopies.batches(check, copies) }
    if (groups.isEmpty()) return
    FlowRow(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groups.forEachIndexed { i, g ->
            PanelButton("Salin ${g.size} baris ${g[0].copies[0].date.take(5)} ${g[0].copies[0].shift}", { onCopy(g) }, icon = Icons.Outlined.ContentCopy, compact = true, modifier = Modifier.testTag("sheet_borong_$i"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindingCard(
    f: Finding, check: SheetCheck, copies: SheetCopies, busy: Boolean, picks: List<MajorPick>, expanded: Boolean, onExpand: () -> Unit, onCopy: () -> Unit, onAnswer: (SheetAnswer, String) -> Unit,
    onPick: (String) -> Unit, onMore: () -> Unit, onOpenRow: (String) -> Unit, onOpenGroup: (ChatQuote) -> Unit, onChat: () -> Unit, onEarly: (() -> Unit)?, onNotBd: (() -> Unit)?
) {
    val panel = LocalPanel.current
    val copied = copies.marks[f.id]
    PanelCard(Modifier.padding(bottom = 10.dp).testTag("temuan_${f.kind.key}_${f.unit}")) {
        Column(Modifier.drawBehind { drawRect(panel.of(f.kind).lamp, size = size.copy(width = 3.dp.toPx())) }.padding(start = 16.dp, end = 14.dp, top = 13.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UnitPlate(f.unit)
                Spacer(Modifier.width(10.dp))
                val status = BdStatus.entries.firstOrNull { it.name == f.status } ?: BdStatus.BD
                StatusChip(panel.tone(BdJob.BREAKDOWN, status), f.status)
                if (f.waiting) Text("menunggu sheet dibaca", style = MaterialTheme.typography.labelMedium, color = panel.ink3, modifier = Modifier.padding(start = 9.dp))
            }
            Text(f.problem.ifEmpty { "Masalahnya belum ditulis" }, style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.padding(top = 9.dp))
            val report = f.report
            val latest = report?.latest
            // Dengan kabar terakhirnya, jam dan tempatnya sudah tertulis di garis waktunya.
            if (latest == null) Text(whenAndWhere(f, check.source), style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (report != null && latest != null) Timeline("${report.date.take(5)} ${dots(report.start)}", listOf(report.place, report.problem).filter { it.isNotEmpty() }.joinToString(" · "), latest, Modifier.padding(top = 5.dp))
            if (latest == null || !f.joined) f.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 5.dp)) }
            f.quotes.firstOrNull()?.let { q -> Quote(q, f.unit, f.messages, onOpenGroup, onChat, Modifier.padding(top = 9.dp)) }
            Reasons(f, startOpen = f.kind.toDecide, Modifier.padding(top = 4.dp))
            // Yang menunggu keputusan dan tidak ada barisnya untuk disalin: jawabannya yang jadi tombol utama.
            val decide = f.kind.toDecide && f.copies.isEmpty()
            if (decide) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                f.answers.forEachIndexed { i, (a, label) ->
                    PanelButton(label, { onAnswer(a, label) }, kind = if (i == 0) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("jawab_${f.unit}_${a.name}"))
                }
            }
            if (f.copies.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                f.copies.forEachIndexed { i, c ->
                    if (f.copies.size > 1) Text(c.date + if (c.shift.isEmpty()) "" else ", shift ${c.shift}", style = MaterialTheme.typography.labelMedium, color = panel.ink2, modifier = Modifier.padding(top = if (i > 0) 8.dp else 0.dp, bottom = 4.dp))
                    if (i == 0 || expanded) Cells(f, i, check.source)
                }
                if (f.copies.size > 1 && !expanded) PanelButton("Lihat ${f.copies.size} baris", onExpand, kind = ButtonKind.QUIET, compact = true)
            }
            if (f.kind == FindingKind.NOT_ENTERED) Majors(f, check, picks, busy, onPick, onMore)
            if (f.copies.isNotEmpty()) Row(Modifier.padding(top = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelButton(
                    if (copied != null) "Salin lagi" else if (f.copies.size == 1) "Salin baris" else "Salin ${f.copies.size} baris", onCopy, icon = Icons.Outlined.ContentCopy, compact = true, enabled = !busy,
                    kind = if (copied != null) ButtonKind.OUTLINE else ButtonKind.PRIMARY, modifier = Modifier.testTag("salin_${f.unit}")
                )
                copies.shown(f, check)?.let { cell ->
                    Text(
                        (if (copied != null) "Disalin ${Format.time(copied.at)}. Tempel di sel " else "tempel di sel ") + cell, style = MaterialTheme.typography.bodySmall, color = panel.ink2,
                        modifier = Modifier.padding(start = 11.dp).testTag("sel_${f.unit}")
                    )
                }
            }
            if (onEarly != null) PanelButton("Temuan awal, tunggu info", onEarly, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.padding(top = 9.dp).testTag("tunda_${f.unit}"))
            FlowRow(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.Center) {
                val link = f.row?.let { check.source.takeUnless { s -> s.pasted }?.link(check.source.letter + it.row) }
                if (link != null) PanelButton("Buka baris ${f.row!!.row}", { onOpenRow(link) }, kind = ButtonKind.QUIET, compact = true)
                if (onNotBd != null) PanelButton("Bukan BD", onNotBd, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("bukan_${f.unit}"))
                if (!decide) for ((a, label) in f.answers) PanelButton(label, { onAnswer(a, label) }, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("jawab_${f.unit}_${a.name}"))
            }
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

/** Di Beranda: hanya tampil bila ada yang perlu dibereskan, atau perlu masuk lagi supaya Pantauan terbuka. */
@Composable
fun SheetStrip(navigator: Navigator, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val state by remember { container.sheet.state }.collectAsStateWithLifecycle(SheetState())
    val panel = LocalPanel.current
    val line = when (state.access) {
        SheetState.Access.READY -> state.line()?.takeIf { it.tone != SheetLine.Tone.GOOD }
        SheetState.Access.NOT_ALLOWED -> SheetLine("Pantauan sudah bisa di HP", "Masuk sekali lagi supaya HP ini boleh membaca hasilnya.", SheetLine.Tone.OFF)
        else -> null
    } ?: return
    PanelCard(modifier.testTag("beranda_sheet"), highlighted = line.tone == SheetLine.Tone.BAD, onClick = { navigator.open(Routes.SHEET) }) {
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
