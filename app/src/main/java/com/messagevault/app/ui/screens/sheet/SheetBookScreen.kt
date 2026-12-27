package com.messagevault.app.ui.screens.sheet

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.send.SendRetry
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.sheet.SheetDay
import com.messagevault.app.core.sheet.SheetEntry
import com.messagevault.app.core.sheet.SheetField
import com.messagevault.app.core.sheet.SheetLine
import com.messagevault.app.core.sheet.SheetView
import com.messagevault.app.data.sheet.SheetBookState
import com.messagevault.app.data.sheet.SheetState
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.PlateNumber
import com.messagevault.app.ui.theme.StatusTone
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Yang tampil di menu Laporan: isi sheet sesudah pencarian, saringan, dan tab statusnya. */
data class SheetBookUi(
    val book: SheetBookState = SheetBookState(), val now: Long = 0,
    /** Status yang dipilih; "" = semua. */
    val tab: String = "", val query: String = "",
    /** Jumlah per status, sebelum tabnya dipilih. */
    val counts: Map<String, Int> = emptyMap(),
    val shown: List<SheetEntry> = emptyList()
) {
    val matching: Int get() = counts.values.sum()
}

class SheetBookViewModel(private val container: AppContainer) : ViewModel() {
    private val book = container.book
    val tab = MutableStateFlow("")
    val query = MutableStateFlow("")
    val days = MutableStateFlow<List<Pair<String, Int>>?>(null)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val ui: StateFlow<SheetBookUi> = combine(book.state, tab, query, ticks()) { s, t, q, now ->
        val passed = s.day?.entries.orEmpty().filter { it.matches(q) && s.view.passes(it, now) }
        // Status yang jarang (GROUNDTEST) tabnya hilang bersama barisnya.
        val at = t.takeIf { it in TABS || s.day?.entries.orEmpty().any { e -> e.status == it } }.orEmpty()
        SheetBookUi(s, now, at, q, passed.groupingBy { it.status }.eachCount(), if (at.isEmpty()) passed else passed.filter { it.status == at })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SheetBookUi())

    /** Lamanya BD yang masih berjalan dihitung ulang tiap setengah menit. */
    private fun ticks() = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000)
        }
    }

    suspend fun watch() = book.watch()

    fun ask(date: String?) {
        container.saveScope.launch { book.ask(date) }
    }

    fun loadDays() {
        container.saveScope.launch { book.days()?.let { days.value = it } }
    }

    fun setView(edit: (SheetView) -> SheetView) {
        container.saveScope.launch { book.setView(edit) }
    }

    fun readAgain() {
        container.saveScope.launch { _events.emit(book.readAgain() ?: "Sheet dibaca ulang paling lama dua menit lagi.") }
    }
}

internal val TABS = listOf("", SheetEntry.BD, SheetEntry.CONTINUE, SheetEntry.RFU)

internal fun PanelColors.ofStatus(status: String): StatusTone = when (status) {
    SheetEntry.BD -> bd
    SheetEntry.CONTINUE -> continued
    SheetEntry.RFU -> rfu
    else -> running
}

private val dayMonthYear = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)

/** "27/12/2026" → "Minggu, 27/12/2026" */
internal fun withDayName(date: String): String = runCatching { LocalDate.parse(date, dayMonthYear).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("id-ID")) }.getOrNull()?.let { "$it, $date" } ?: date

private fun lasting(ms: Long): String {
    val m = maxOf(0L, ms / 60_000)
    val h = m / 60
    return if (h >= 24) "${h / 24} hari ${h % 24} jam" else if (h > 0) "$h jam ${m % 60} menit" else "$m menit"
}

private fun clock(time: String) = time.replace(':', '.')

/**
 * Laporan: isi Google Sheet Base Control untuk tanggal terbaru yang dibuat di sana, hanya dilihat. Urutannya sama dengan di sheet dan tidak bisa diubah; yang
 * dipilih hanya mana yang tampil: tab status, saringan per kolom seperti filter di sheet, dan pencarian.
 */
@Composable
fun SheetBookScreen(navigator: Navigator) {
    val vm = vaultViewModel { SheetBookViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val cards = rememberLazyListState()
    val table = rememberLazyListState()
    val across = rememberScrollState()
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }
    var filtering by rememberSaveable { mutableStateOf(false) }
    var field by rememberSaveable { mutableStateOf<SheetField?>(null) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<Int?>(null) }
    var unseen by remember { mutableIntStateOf(0) }
    var lit by remember { mutableStateOf<Map<Int, Set<SheetField>?>>(emptyMap()) }
    var turned by rememberSaveable { mutableLongStateOf(0L) }

    val book = ui.book
    val day = book.day
    val view = book.view
    val list = if (view.table) table else cards
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.watch() } }
    LaunchedEffect(vm) { vm.events.collectLatest { snackbar.showSnackbar(it) } }

    var atEnd by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        snapshotFlow { list.layoutInfo.totalItemsCount > 0 && !list.canScrollForward }.collect {
            atEnd = it
            if (it) unseen = 0
        }
    }
    // Yang baru berubah menyala beberapa detik. Yang sedang berada di baris terakhir tetap di sana saat baris baru masuk; selain itu jumlahnya ditulis di
    // tombolnya, dan daftarnya tidak digeser.
    LaunchedEffect(book.fresh.at) {
        val f = book.fresh
        if (f.at == 0L || System.currentTimeMillis() - f.at > LIT_MS) return@LaunchedEffect
        val follow = atEnd && list.canScrollBackward
        val added = ui.shown.count { it.row in f.rows && f.rows[it.row] == null }
        lit = f.rows
        if (added > 0 && follow) {
            // Ditunggu sampai daftarnya tersusun ulang dengan baris barunya.
            withFrameNanos { }
            withFrameNanos { }
            list.scrollToItem(maxOf(0, list.layoutInfo.totalItemsCount - 1))
        } else unseen += added
        delay(LIT_MS)
        lit = emptyMap()
    }
    // Ada tanggal baru di sheet: daftarnya mulai lagi dari atas.
    LaunchedEffect(book.turnedAt) {
        if (book.turnedAt <= turned) return@LaunchedEffect
        turned = book.turnedAt
        unseen = 0
        // Cukup diminta, tidak ditunggu: daftar yang sedang tidak tampil bisa belum pernah tersusun, dan menunggunya tidak pernah selesai.
        cards.requestScrollToItem(0)
        table.requestScrollToItem(0)
        if (System.currentTimeMillis() - book.turnedAt < 60_000) snackbar.showSnackbar("Tanggal baru di sheet: ${day?.date}")
    }
    LaunchedEffect(ui.tab) { unseen = 0 }

    val ready = book.access == SheetState.Access.READY && day != null && day.date.isNotEmpty()
    VaultScaffold(
        title = "Laporan", subtitle = if (ready && day != null) subtitle(day) else null, topLevel = true, snackbarHostState = snackbar,
        belowTopBar = {
            if (ready && day != null) {
                if (searching) SearchField(ui.query, { vm.query.value = it }) {
                    vm.query.value = ""
                    searching = false
                }
                Head(
                    book, day, onDates = {
                        vm.loadDays()
                        choosing = true
                    }, onNewest = { vm.ask(null) }, onTable = { on -> vm.setView { it.copy(table = on) } }
                )
                Tabs(ui) { vm.tab.value = it }
                if (view.picks.isNotEmpty() || view.hidden.isNotEmpty()) Picked(ui, onField = {
                    field = it
                    filtering = true
                }, onHidden = {
                    field = null
                    filtering = true
                }, onClear = { vm.setView { it.copy(picks = emptyMap()) } })
            }
        },
        actions = {
            if (ready) {
                IconButton(onClick = { searching = true }, modifier = Modifier.testTag("lembar_cari")) { Icon(Icons.Rounded.Search, contentDescription = "Cari di laporan") }
                IconButton(onClick = {
                    field = null
                    filtering = true
                }, modifier = Modifier.testTag("lembar_saring")) {
                    BadgedBox(badge = { if (view.picks.isNotEmpty()) Badge(containerColor = LocalPanel.current.accent, contentColor = LocalPanel.current.onAccent) { Text("${view.picks.size}") } }) {
                        Icon(Icons.Outlined.FilterAlt, contentDescription = "Saring dan kolom")
                    }
                }
            }
            if (book.access != SheetState.Access.LOADING) Menu(navigator, day?.source?.takeUnless { it.pasted }?.link(), vm::readAgain) { link -> openLink(context, container, link) }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                book.access == SheetState.Access.LOADING -> Unit
                !ready || day == null -> LazyColumn(Modifier.testTag("lembar_belum"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
                    item { Waiting(book, navigator) { vm.ask(null) } }
                }
                view.table -> Column(Modifier.fillMaxSize()) {
                    Notices(book, day, Modifier.padding(horizontal = 16.dp)) { link -> openLink(context, container, link) }
                    if (ui.shown.isEmpty()) Nothing(ui) else SheetTable(ui, lit, table, across, { opened = it.row }) {
                        field = it
                        filtering = true
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize().testTag("lembar_kartu"), state = cards, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp)) {
                    item(key = "kabar") { Notices(book, day, Modifier) { link -> openLink(context, container, link) } }
                    if (ui.shown.isEmpty()) item(key = "kosong") { Nothing(ui) }
                    items(ui.shown, key = { it.row }) { e -> EntryCard(e, day, view, ui.now, e.row in lit, lit[e.row].orEmpty()) { opened = e.row } }
                }
            }
            val more by remember(list) { derivedStateOf { list.canScrollForward && list.layoutInfo.totalItemsCount > 8 } }
            if (ready && more) PanelButton(
                if (unseen > 0) "$unseen baris baru" else "Baris terakhir",
                {
                    unseen = 0
                    scope.launch { list.scrollToItem(maxOf(0, list.layoutInfo.totalItemsCount - 1)) }
                },
                Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("lembar_bawah"), icon = Icons.Rounded.ArrowDownward, compact = true
            )
        }
    }

    if (filtering && day != null) FilterSheet(
        field, day.entries.filter { (ui.tab.isEmpty() || it.status == ui.tab) && it.matches(ui.query) }, view, ui.now, onField = { field = it }, onView = vm::setView
    ) { filtering = false }
    if (choosing && day != null) DateSheet(vm, day.newest, book.asked) { date ->
        choosing = false
        if (date != null) vm.ask(date.takeIf { it != day.newest })
    }
    val entry = opened?.let { n -> day?.entries?.firstOrNull { it.row == n } }
    if (entry != null && day != null) EntrySheet(entry, day, ui.now, { link -> openLink(context, container, link) }) { opened = null }
}

private const val LIT_MS = 6_000L

private fun subtitle(day: SheetDay): String =
    (if (day.setup.readAt > 0) "Terbaca ${Format.clockDay(day.setup.readAt)}" else "Belum terbaca") + if (day.source.pasted) ", dari tempelan" else if (day.source.tab.isNotEmpty()) ", tab ${day.source.tab}" else ""

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onClose: () -> Unit) = OutlinedTextField(
    value = value, onValueChange = onChange, singleLine = true, placeholder = { Text("Cari unit, masalah, atau nama") }, leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
    trailingIcon = { IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Tutup pencarian") } }, shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 6.dp).testTag("lembar_kata")
)

/** Tanggal yang tampil, sekaligus tombol untuk melihat tanggal sebelumnya, dan pilihan tabel atau kartu. */
@Composable
private fun Head(book: SheetBookState, day: SheetDay, onDates: () -> Unit, onNewest: () -> Unit, onTable: (Boolean) -> Unit) {
    val panel = LocalPanel.current
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.clip(RoundedCornerShape(9.dp)).clickable(onClickLabel = "Pilih tanggal", onClick = onDates).padding(horizontal = 6.dp, vertical = 4.dp).testTag("lembar_tanggal"), verticalAlignment = Alignment.CenterVertically) {
                Text(withDayName(day.date), style = MaterialTheme.typography.titleMedium, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = panel.accentText, modifier = Modifier.size(22.dp))
            }
            if (book.asked != null) Text(
                "Kembali ke ${day.newest}, yang terbaru", style = MaterialTheme.typography.labelLarge, color = panel.accentText,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onNewest).padding(horizontal = 6.dp, vertical = 5.dp).testTag("lembar_terbaru")
            )
        }
        val shape = RoundedCornerShape(11.dp)
        Row(Modifier.clip(shape).background(panel.card).border(1.dp, panel.line, shape).selectableGroup().padding(3.dp)) {
            Look(Icons.Outlined.TableRows, "Tabel", book.view.table) { onTable(true) }
            Look(Icons.Outlined.ViewAgenda, "Kartu", !book.view.table) { onTable(false) }
        }
    }
}

@Composable
private fun Look(icon: ImageVector, name: String, on: Boolean, onClick: () -> Unit) {
    val panel = LocalPanel.current
    Box(
        Modifier.clip(RoundedCornerShape(9.dp)).background(if (on) panel.accent else Color.Transparent).selectable(on, role = Role.RadioButton, onClick = onClick).testTag("lembar_$name").size(width = 44.dp, height = 36.dp),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = name, tint = if (on) panel.onAccent else panel.ink2, modifier = Modifier.size(21.dp)) }
}

/** Semua, BD, CONTINUE, RFU, dan jumlahnya masing-masing. */
@Composable
private fun Tabs(ui: SheetBookUi, onSelect: (String) -> Unit) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(13.dp)
    val rare = ui.book.day?.entries.orEmpty().map { it.status }.distinct().filter { it !in TABS }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).clip(shape).background(panel.card).border(1.dp, panel.line, shape).selectableGroup().padding(3.dp)) {
        for (t in TABS + rare) {
            val on = ui.tab == t
            val tone = if (t.isEmpty()) null else panel.ofStatus(t)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) panel.groove else Color.Transparent).selectable(on, role = Role.Tab) { onSelect(t) }.testTag("lembar_tab_${t.ifEmpty { "SEMUA" }}")
                    .drawBehind { if (on) drawRect(tone?.lamp ?: panel.accent, topLeft = Offset(0f, size.height - 3.dp.toPx()), size = Size(size.width, 3.dp.toPx())) }.padding(start = 7.dp, end = 3.dp, top = 5.dp, bottom = 7.dp)
            ) {
                Text("${if (t.isEmpty()) ui.matching else ui.counts[t] ?: 0}", style = PlateNumber, color = panel.ink, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (tone != null) {
                        Lamp(tone.lamp, size = 7.dp)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(t.ifEmpty { "Semua" }, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp), color = if (on) panel.ink else panel.ink2, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** Saringan yang sedang dipakai, supaya baris yang tidak tampil tidak disangka hilang. */
@Composable
private fun Picked(ui: SheetBookUi, onField: (SheetField) -> Unit, onHidden: () -> Unit, onClear: () -> Unit) {
    val panel = LocalPanel.current
    val view = ui.book.view
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 8.dp).testTag("lembar_dipilih"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (f in view.picks.keys) Chip("${f.title}: ${view.summary(f)}") { onField(f) }
        if (view.hidden.isNotEmpty()) Chip("${view.hidden.size} kolom disembunyikan", onHidden)
        if (view.picks.isNotEmpty()) {
            Text("${ui.shown.size} dari ${ui.book.day?.entries?.size ?: 0} baris", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            PanelButton("Hapus saringan", onClear, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("lembar_hapus_saringan"))
        }
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.clip(shape).background(panel.accent.copy(alpha = 0.13f)).border(1.dp, panel.accent.copy(alpha = 0.55f), shape).clickable(onClick = onClick).defaultMinSize(minHeight = 38.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = panel.ink, maxLines = 1)
    }
}

@Composable
private fun Menu(navigator: Navigator, link: String?, onReadAgain: () -> Unit, onOpen: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("lembar_menu")) { Icon(Icons.Rounded.MoreVert, contentDescription = "Menu laporan sheet") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun pick(action: () -> Unit): () -> Unit = {
                open = false
                action()
            }
            DropdownMenuItem(text = { Text("Cek sheet") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.FactCheck, contentDescription = null) }, onClick = pick { navigator.open(Routes.SHEET) })
            if (link != null) DropdownMenuItem(text = { Text("Buka Google Sheet") }, onClick = pick { onOpen(link) })
            DropdownMenuItem(text = { Text("Baca ulang sheet") }, onClick = pick(onReadAgain))
            DropdownMenuItem(text = { Text("Link dan nama tab") }, onClick = pick { navigator.open(Routes.SHEET_SETUP) })
        }
    }
}

/** Belum ada yang bisa ditampilkan: sebabnya, dan satu tombol untuk membereskannya. */
@Composable
private fun Waiting(book: SheetBookState, navigator: Navigator, onNewest: () -> Unit) {
    val panel = LocalPanel.current
    val setup = book.day?.setup
    val old = book.trouble == SendTrouble.NOT_READY
    val signIn = book.access != SheetState.Access.READY || book.trouble?.retry == SendRetry.SIGN_IN
    PanelCard(Modifier.testTag("lembar_keterangan")) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val (title, text) = when {
                book.access == SheetState.Access.NOT_LINKED -> "Sambungkan dulu ke website" to "Isi Google Sheet Base Control dibaca lewat website Laporan BD. Sambungkan HP ini ke sana, cukup sekali."
                book.access == SheetState.Access.NOT_ALLOWED -> "Masuk sekali lagi" to "Sambungan HP ini dibuat sebelum ada Cek sheet, jadi hanya boleh mengirim. Tulis password sekali lagi supaya juga boleh membaca isi sheet."
                book.access == SheetState.Access.NOT_SUPPORTED -> "Websitenya belum versi baru" to "Pasang dulu versi website yang baru, lalu masuk sekali lagi di sini supaya HP ini juga boleh membaca isi sheet."
                old -> "Websitenya belum punya menu Laporan" to "Pasang dulu versi website yang baru. Sesudah itu isi sheet tampil di sini dengan sendirinya."
                book.trouble != null -> book.trouble.title to (book.detail?.let { "$it." } ?: if (book.trouble == SendTrouble.OFFLINE) "Isi sheet tampil begitu HP tersambung ke internet." else if (book.trouble.retry == SendRetry.SIGN_IN) "Tulis password sekali lagi untuk melihat isi sheet." else "Dicoba lagi sendiri beberapa detik lagi.")
                setup == null -> "Mengambil isi sheet…" to "Sebentar, isinya diambil dari website."
                setup.id.isEmpty() && setup.pastedAt == 0L -> "Link sheet belum diisi" to "Tempel link Google Sheet Base Control di pengaturan."
                setup.error.isNotEmpty() -> setup.error to "Periksa link dan nama tabnya di pengaturan."
                setup.readAt == 0L -> "Jembatannya belum dipasang" to "Sheet ini tidak dibuka untuk umum, jadi yang membacanya skrip kecil di akun Google Anda. Dipasang sekali dari komputer: buka website, menu Cek sheet, lalu Pengaturan."
                else -> "Belum ada unit di sheet" to "Baris yang ada TANGGAL dan UNIT-nya langsung tampil di sini."
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
            if (signIn && !old) PanelButton(if (book.access == SheetState.Access.NOT_LINKED) "Sambungkan" else "Masuk lagi", { navigator.open(Routes.SEND) }, modifier = Modifier.fillMaxWidth().testTag("lembar_masuk"))
            else if (setup != null && setup.id.isEmpty() && setup.pastedAt == 0L || setup?.error?.isNotEmpty() == true) PanelButton("Isi link sheet", { navigator.open(Routes.SHEET_SETUP) }, compact = true)
            // Tanggal lama yang diminta tidak sampai, misalnya karena sinyal putus.
            if (book.asked != null) PanelButton("Kembali ke tanggal terbaru", onNewest, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("lembar_terbaru"))
        }
    }
}

/** Yang perlu diketahui sebelum membaca daftarnya: sinyal putus, sheet lama tidak terbaca, atau baris yang tidak ikut tampil. */
@Composable
private fun Notices(book: SheetBookState, day: SheetDay, modifier: Modifier, onOpen: (String) -> Unit) {
    val panel = LocalPanel.current
    val setup = day.setup
    val stale = !day.source.pasted && setup.readAt > 0 && System.currentTimeMillis() - setup.readAt > SheetLine.STALE_MS
    val text = when {
        book.trouble != null -> (book.trouble.title to "Yang tampil isi sheet ${Format.clockDay(book.checkedAt)}.")
        setup.error.isNotEmpty() -> (setup.error to "Yang tampil isi yang terakhir terbaca.")
        stale -> ("Sheet belum terbaca lagi" to "Terakhir ${Format.clockDay(setup.readAt)}. Cek jembatannya di website.")
        else -> null
    }
    Column(modifier) {
        if (text != null) PanelCard(Modifier.padding(bottom = 10.dp).testTag("lembar_kabar")) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Lamp(panel.continued.lamp, size = 10.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(text.first, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                    Text(text.second, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                }
            }
        }
        if (day.isNewest && day.aside.isNotEmpty()) {
            var open by rememberSaveable { mutableStateOf(false) }
            PanelCard(Modifier.padding(bottom = 10.dp).testTag("lembar_lain"), onClick = { open = !open }) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Text("${day.aside.size} baris di antaranya tidak ikut tampil", style = MaterialTheme.typography.titleSmall, color = panel.ink)
                    Text(if (open) "Mungkin salah ketik. Betulkan di sheet, nanti ikut tampil sendiri." else "Mungkin salah ketik. Ketuk untuk melihatnya.", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                    if (open) for (a in day.aside) Text(
                        "Baris ${a.row}: ${a.why}", style = MaterialTheme.typography.bodyMedium, color = panel.accentText,
                        modifier = Modifier.fillMaxWidth().clickable { day.source.takeUnless { it.pasted }?.link(day.source.letter + a.row)?.let(onOpen) }.padding(vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Nothing(ui: SheetBookUi) = Text(
    when {
        ui.book.day?.entries.isNullOrEmpty() -> "Belum ada baris di tanggal ini."
        ui.query.isNotBlank() || ui.book.view.picks.isNotEmpty() -> "Tidak ada baris yang cocok dengan pencarian atau saringannya."
        else -> "Tidak ada yang ${ui.tab} di tanggal ini."
    },
    style = MaterialTheme.typography.bodyLarge, color = LocalPanel.current.ink2, modifier = Modifier.padding(horizontal = 18.dp, vertical = 26.dp).testTag("lembar_kosong")
)

// =====================================================================
// Kartu
// =====================================================================

/** Satu baris sheet sebagai kartu, dengan semua isian yang ada. [changed] = kolom yang baru saja berubah. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryCard(e: SheetEntry, day: SheetDay, view: SheetView, now: Long, lit: Boolean, changed: Set<SheetField>, onOpen: () -> Unit) {
    val panel = LocalPanel.current
    val tone = panel.ofStatus(e.status)
    fun get(f: SheetField) = if (view.shows(f)) e[f] else ""
    fun color(f: SheetField, usual: Color) = if (f in changed) panel.accentText else usual
    PanelCard(Modifier.padding(bottom = 10.dp).testTag("lembar_baris_${e.row}"), onClick = onOpen, highlighted = lit) {
        Column(Modifier.drawBehind { drawRect(tone.lamp, size = size.copy(width = 3.dp.toPx())) }.padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UnitPlate(e.unit.ifEmpty { "UNIT ?" }, fontSize = 18.sp)
                Spacer(Modifier.width(9.dp))
                if (view.shows(SheetField.STATUS)) StatusChip(tone, e.status)
                Spacer(Modifier.weight(1f))
                if (view.shows(SheetField.TOTAL)) e.totalText(now).takeIf { it.isNotEmpty() }?.let {
                    if (e.running) {
                        Lamp(tone.lamp, size = 7.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text("$it jam", style = PlateNumber.copy(fontSize = 18.sp), color = if (e.running) tone.text else color(SheetField.TOTAL, panel.ink), maxLines = 1)
                }
            }
            if (view.shows(SheetField.PROBLEM)) Text(e[SheetField.PROBLEM].ifEmpty { "PROBLEM kosong" }, style = MaterialTheme.typography.titleSmall, color = color(SheetField.PROBLEM, panel.ink), modifier = Modifier.padding(top = 8.dp))
            val start = get(SheetField.START)
            val stop = get(SheetField.STOP)
            val time = if (start.isNotEmpty()) clock(start) + "–" + (if (stop.isNotEmpty()) clock(stop) else "sekarang") else if (stop.isNotEmpty()) "STOP " + clock(stop) else ""
            Text(
                listOf("Baris ${e.row}", e.mark, get(SheetField.SHIFT), time).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = if (SheetField.START in changed || SheetField.STOP in changed) panel.accentText else panel.ink2
            )
            if (e.carried && view.shows(SheetField.BD_DATE)) Text(
                "BD sejak ${e[SheetField.BD_DATE]}${e[SheetField.HOURS].let { if (it.isEmpty()) "" else " " + clock(it) }}, sudah ${lasting(now - (e.downSince ?: now))}", style = MaterialTheme.typography.bodySmall, color = panel.ink2,
                modifier = Modifier.padding(top = 6.dp)
            )
            val action = get(SheetField.ACTION)
            if (action.isNotEmpty() || e.status == SheetEntry.RFU && view.shows(SheetField.ACTION)) {
                val same = action.isNotEmpty() && SheetEntry.sameText(action, e[SheetField.PROBLEM])
                Text(SheetField.ACTION.title + if (same) " sama dengan PROBLEM" else "", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp), color = panel.ink3, modifier = Modifier.padding(top = 8.dp))
                if (!same) Text(action.ifEmpty { "kosong" }, style = MaterialTheme.typography.bodyMedium, color = if (action.isEmpty()) panel.check.text else color(SheetField.ACTION, panel.ink), maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            FlowRow(Modifier.fillMaxWidth().padding(top = 9.dp).drawBehind { drawRect(panel.line, size = size.copy(height = 1.dp.toPx())) }.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                @Composable
                fun value(name: String, text: String, f: SheetField, needed: Boolean = false, modifier: Modifier = Modifier) {
                    if (!view.shows(f) || text.isEmpty() && !needed) return
                    Column(modifier) {
                        Text(name, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp), color = panel.ink3, maxLines = 1)
                        Text(text.ifEmpty { "kosong" }, style = MaterialTheme.typography.bodyMedium, color = if (text.isEmpty()) panel.check.text else color(f, panel.ink))
                    }
                }
                value(SheetField.HM.title, get(SheetField.HM), SheetField.HM, needed = true)
                if (!e.carried && get(SheetField.BD_DATE) != day.date) value(SheetField.BD_DATE.title, listOf(get(SheetField.BD_DATE), get(SheetField.HOURS)).filter { it.isNotEmpty() }.joinToString(" "), SheetField.BD_DATE)
                value(SheetField.CODE.title, listOf(get(SheetField.CODE), get(SheetField.DESC)).filter { it.isNotEmpty() }.joinToString(" "), SheetField.CODE)
                value(SheetField.TYPE.title, get(SheetField.TYPE), SheetField.TYPE)
                value(SheetField.PLACE.title, get(SheetField.PLACE), SheetField.PLACE, needed = true)
                value(SheetField.MAJOR.title, get(SheetField.MAJOR), SheetField.MAJOR, needed = true)
                val planned = listOf(SheetField.GREASING, SheetField.SERVICE, SheetField.INSPECTION, SheetField.TYRE).filter { get(it).isNotEmpty() }
                if (planned.isNotEmpty()) value("SCH MAINTENANCE", planned.joinToString(", ") { it.title + if (get(it) == "1") "" else " " + get(it) }, planned.first())
                value(SheetField.FREQUENCY.title, get(SheetField.FREQUENCY).takeIf { it != "0" }.orEmpty(), SheetField.FREQUENCY)
                value(SheetField.PEOPLE.title, get(SheetField.PEOPLE), SheetField.PEOPLE, needed = e.status == SheetEntry.RFU, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// =====================================================================
// Tabel
// =====================================================================

private val NUMBER_WIDTH = 50.dp
private val LINE_HEIGHT = 46.dp

/**
 * Isi sheet seperti di sheet: ke-23 kolomnya digeser ke samping, nomor baris tetap di kiri, dan UNIT menempel di sebelahnya begitu kolomnya terlewati.
 * Mengetuk judul kolom membuka saringannya, mengetuk barisnya menampilkan isi lengkapnya.
 */
@Composable
private fun SheetTable(ui: SheetBookUi, lit: Map<Int, Set<SheetField>?>, state: LazyListState, across: ScrollState, onOpen: (SheetEntry) -> Unit, onField: (SheetField) -> Unit) {
    val panel = LocalPanel.current
    val view = ui.book.view
    val columns = remember(view.hidden) { SheetField.columns.filter { view.shows(it) } }
    val density = LocalDensity.current
    val grid = remember(columns, density, across) { TableGrid(columns, columns.runningFold(0) { x, f -> x + with(density) { f.width.dp.roundToPx() } }, across, with(density) { 420.dp.roundToPx() }) }
    Column(Modifier.fillMaxSize()) {
        TableLine(40.dp, panel.raised, grid, { Text("Baris", style = headStyle(), color = panel.ink2, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 7.dp)) }) { f ->
            val on = f in view.picks || f == SheetField.UNIT && SheetField.KIND in view.picks
            Row(Modifier.fillMaxSize().clickable(onClickLabel = "Saring ${f.title}") { onField(f) }.testTag("lembar_kolom_${f.key}").padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.title, style = headStyle(), color = if (on) panel.accentText else panel.ink2, maxLines = 2, modifier = Modifier.weight(1f))
                Icon(Icons.Outlined.FilterAlt, contentDescription = null, tint = if (on) panel.accentText else panel.ink3, modifier = Modifier.size(14.dp))
            }
        }
        LazyColumn(Modifier.fillMaxSize().testTag("lembar_tabel"), state = state, contentPadding = PaddingValues(bottom = 90.dp)) {
            items(ui.shown, key = { it.row }) { e ->
                val fresh = e.row in lit
                val changed = lit[e.row]
                val back = if (fresh && changed == null) panel.accent.copy(alpha = 0.22f).compositeOver(panel.card) else panel.card
                val tone = panel.ofStatus(e.status)
                TableLine(LINE_HEIGHT, back, grid, {
                    Column(Modifier.align(Alignment.CenterEnd).padding(end = 7.dp), horizontalAlignment = Alignment.End) {
                        Text("${e.row}", style = cellStyle(), color = panel.ink2, maxLines = 1)
                        if (e.mark.isNotEmpty()) Text(e.mark, style = headStyle(), color = panel.ink3, maxLines = 1)
                    }
                }, Modifier.clickable { onOpen(e) }.testTag("lembar_baris_${e.row}"), tone.lamp) { f ->
                    val touched = changed != null && f in changed
                    Box(Modifier.fillMaxSize().background(if (touched) panel.accent.copy(alpha = 0.3f) else Color.Transparent).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                        when (f) {
                            SheetField.STATUS -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Lamp(tone.lamp, size = 8.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(e.status, style = cellStyle().copy(fontWeight = FontWeight.SemiBold), color = tone.text, maxLines = 1)
                            }
                            SheetField.UNIT -> Text(e.unit, style = cellStyle().copy(fontWeight = FontWeight.Bold), color = panel.ink, maxLines = 1)
                            SheetField.TOTAL -> Text(e.totalText(ui.now), style = cellStyle(), color = if (e.running) tone.text else panel.ink, maxLines = 1)
                            else -> Text(e[f], style = cellStyle(), color = panel.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun headStyle() = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)

@Composable
private fun cellStyle() = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")

/** Susunan kolom tabel. [lefts] = tepi kiri tiap kolom dalam piksel, ditutup lebar seluruhnya. */
private class TableGrid(val columns: List<SheetField>, val lefts: List<Int>, val across: ScrollState, usualWidth: Int) {
    /** Yang disusun hanya kolom yang terlihat dan satu di kiri kanannya: 23 kolom di setiap baris membuat gulirannya tersendat di HP sederhana. */
    val seen: IntRange by derivedStateOf {
        val from = across.value
        val to = from + if (across.viewportSize > 0) across.viewportSize else usualWidth
        val first = lefts.indexOfLast { it <= from } - 1
        val last = lefts.indexOfFirst { it >= to }.let { if (it < 0) columns.size else it }
        maxOf(0, first)..minOf(columns.size - 1, last)
    }
}

/** Satu baris tabel. Kolom UNIT digambar di atas yang lain supaya bisa berhenti di sebelah nomor baris. */
@Composable
private fun TableLine(height: Dp, background: Color, grid: TableGrid, number: @Composable BoxScope.() -> Unit, modifier: Modifier = Modifier, lamp: Color? = null, cell: @Composable (SheetField) -> Unit) {
    val panel = LocalPanel.current
    val density = LocalDensity.current
    val unitAt = grid.columns.indexOf(SheetField.UNIT)
    fun Modifier.ruled() = drawBehind {
        val w = 1.dp.toPx()
        drawRect(panel.line, topLeft = Offset(size.width - w, 0f), size = Size(w, size.height))
        drawRect(panel.line, topLeft = Offset(0f, size.height - w), size = Size(size.width, w))
    }
    Box(modifier.fillMaxWidth().height(height).background(background)) {
        Row(Modifier.padding(start = NUMBER_WIDTH).fillMaxHeight().horizontalScroll(grid.across)) {
            val seen = grid.seen
            Spacer(Modifier.width(with(density) { grid.lefts[seen.first].toDp() }))
            for (i in seen) key(grid.columns[i]) { Box(Modifier.width(grid.columns[i].width.dp).fillMaxHeight().ruled()) { if (i != unitAt) cell(grid.columns[i]) } }
            Spacer(Modifier.width(with(density) { (grid.lefts.last() - grid.lefts[seen.last + 1]).toDp() }))
        }
        Box(Modifier.width(NUMBER_WIDTH).fillMaxHeight().background(panel.raised).ruled().drawBehind { if (lamp != null) drawRect(lamp, size = size.copy(width = 3.dp.toPx())) }) { number() }
        if (unitAt >= 0) Box(Modifier.offset { IntOffset(NUMBER_WIDTH.roundToPx() + maxOf(0, grid.lefts[unitAt] - grid.across.value), 0) }.width(SheetField.UNIT.width.dp).fillMaxHeight().background(background).ruled()) { cell(SheetField.UNIT) }
    }
}
