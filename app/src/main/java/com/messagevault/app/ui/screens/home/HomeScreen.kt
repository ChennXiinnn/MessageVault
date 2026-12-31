package com.messagevault.app.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.reader.ReaderIssue
import com.messagevault.app.core.sheet.ReportState
import com.messagevault.app.core.sheet.UnitBoard
import com.messagevault.app.core.sheet.UnitFilter
import com.messagevault.app.data.repo.AssistantProgress
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.service.ReaderState
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.DialMark
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.ShiftDial
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.bd.BdTab
import com.messagevault.app.ui.screens.bd.OpenUnitRow
import com.messagevault.app.ui.screens.bd.ReportActions
import com.messagevault.app.ui.screens.bd.ReportEvents
import com.messagevault.app.ui.screens.bd.ShiftClock
import com.messagevault.app.ui.screens.bd.asHeadline
import com.messagevault.app.ui.screens.bd.kindLabel
import com.messagevault.app.ui.screens.bd.minutes
import com.messagevault.app.ui.screens.reader.ReaderStrip
import com.messagevault.app.ui.screens.send.SendStrip
import com.messagevault.app.ui.screens.share.SharedSkillCard
import com.messagevault.app.ui.screens.sheet.SheetStrip
import com.messagevault.app.ui.screens.sheet.UnitCount
import com.messagevault.app.ui.screens.sheet.UnitRow
import com.messagevault.app.ui.screens.sheet.of
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.PlateNumber
import com.messagevault.app.ui.theme.StatusTone
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Satu titik di lingkaran jam, belum berwarna. */
data class ShiftMark(val minute: Int, val category: BdCategory)

data class HomeState(
    val clock: ShiftClock,
    val now: Long,
    /** Laporan shift ini, termasuk yang sudah disalin. */
    val counts: Map<BdCategory, Int> = emptyMap(),
    val check: Int = 0,
    val total: Int = 0,
    val marks: List<ShiftMark> = emptyList(),
    val open: List<BdEpisode> = emptyList(),
    /** Keadaan semua unit dengan patokan sheet; menggantikan [open] dan [counts], yang hanya dari laporan grup di HP ini. Null = belum tersambung. */
    val board: UnitBoard? = null,
    val pending: Int = 0,
    val latest: List<BdItem> = emptyList(),
    /** Kata sheet tentang tiap laporan di [latest]: pesan BD yang barisnya sudah RFU tidak ditulis BD lagi. */
    val said: Map<Long, ReportState> = emptyMap(),
    val loaded: Boolean = false
) {
    /** Unit yang belum RFU, angka besar di jam shift. */
    val down: Int get() = board?.down?.size ?: open.size
}

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    val actions = ReportActions(container)

    /** Diperbarui sendiri selama Beranda terbuka, jadi angkanya selalu sama dengan Cek laporan. */
    private val sheet = container.sheet.followed().map { it.board to it.check }.onStart { emit(null to null) }.distinctUntilChanged()

    val state: StateFlow<HomeState> = combine(container.bd.observeBox(), minutes(), sheet) { box, now, (board, check) ->
        val zone = ZoneId.systemDefault()
        val clock = ShiftClock.at(now, zone)
        val here = box.groups.firstOrNull { it.date == clock.date && it.shift == clock.shift }
        val sure = here?.let { it.pending + it.copied }.orEmpty()
        val latest = box.groups.flatMap { it.pending + it.copied }.sortedByDescending { it.sentAt }.take(4)
        HomeState(
            clock = clock,
            now = now,
            counts = BdCategory.entries.associateWith { c -> sure.count { c in it.categories } },
            // Pertanyaan yang belum dijawab tetap ditagih walaupun shiftnya sudah lewat.
            check = box.checkCount,
            total = sure.size,
            marks = sure.flatMap { it.records() }.map { r ->
                val written = if (r.status == BdStatus.RFU || r.job.isScheduled) r.finish ?: r.start else r.start
                fun minute(at: Long) = ((at - clock.start) / 60_000L).toInt()
                val event = BdStory.at(written, r.sentAt, zone)?.let(::minute)?.takeIf { it in 0..719 }
                ShiftMark(event ?: minute(r.sentAt).coerceIn(0, 719), r.category)
            },
            open = box.openUnits,
            board = board,
            pending = box.pendingCount,
            latest = latest,
            said = if (check == null) emptyMap() else latest.mapNotNull { x -> x.sent?.let { check.about(it.sendId).firstOrNull() }?.let { x.id to it } }.toMap(),
            loaded = box.loaded
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState(ShiftClock.at(System.currentTimeMillis()), System.currentTimeMillis()))

    val reader: StateFlow<ReaderState?> = container.reader.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val progress: StateFlow<AssistantProgress> = container.assistant.observeProgress().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantProgress())
    val settings: StateFlow<AppSettings?> = container.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() = container.reader.refresh()
    fun lockNow() = container.appLock.lockNow()
    fun hideSetup() {
        container.saveScope.launch { container.settings.setSetupDone(true) }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("id-ID"))

private fun PanelColors.toneOf(tab: BdTab): StatusTone = tab.category?.let { tone(it) } ?: check

/** Beranda: jam shift, unit yang belum RFU, dan satu tombol untuk menyalin laporan. */
@Composable
fun HomeScreen(navigator: Navigator) {
    val vm = vaultViewModel { HomeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val reader by vm.reader.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    ReportEvents(vm.actions, snackbar)

    Scaffold(
        containerColor = panel.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).statusBarsPadding().testTag("beranda"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
            item(key = "kepala") {
                Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (state.clock.shift == BdShift.DAY) "Shift 1 · DAY" else "Shift 2 · NIGHT", style = MaterialTheme.typography.headlineMedium, color = panel.ink, maxLines = 1)
                        Text(dayFormat.format(state.clock.date), style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                    }
                    Text("sisa ${state.clock.left}", style = PlateNumber, color = panel.accentText)
                    IconButton(onClick = { navigator.open(Routes.MESSAGES) }, modifier = Modifier.testTag("beranda_pesan")) { Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Pesan", tint = panel.ink2) }
                    if (settings?.appLockEnabled == true) IconButton(onClick = vm::lockNow) { Icon(Icons.Outlined.Lock, contentDescription = "Kunci sekarang", tint = panel.ink2) }
                }
            }
            item(key = "bekal") { SharedSkillCard(navigator, Modifier.padding(bottom = 12.dp)) }
            val s = settings
            val facts = reader?.facts
            // Petunjuk "4 langkah" tampil sampai izin dan grupnya beres; setelah itu cukup status pembacanya.
            val setup = s != null && facts != null && !s.setupDone && (!facts.permission || !facts.anyGroup)
            item(key = "pembaca") {
                if (setup) SetupCard(navigator, permission = facts?.permission == true) else ReaderStrip(reader, navigator)
                SendStrip(navigator, Modifier.padding(top = 9.dp))
                SheetStrip(navigator, Modifier.padding(top = 9.dp))
            }
            item(key = "jam") { Dial(state, navigator) }
            item(key = "jumlah") { state.board?.let { UnitTiles(it, navigator) } ?: Tiles(state, navigator) }
            item(key = "salin") {
                Spacer(Modifier.height(12.dp))
                when {
                    state.pending > 0 -> PanelButton("Salin ${state.pending} laporan", { vm.actions.copy(null) }, icon = Icons.Outlined.ContentCopy, modifier = Modifier.fillMaxWidth().testTag("beranda_salin"))
                    state.loaded && state.total == 0 && reader?.report?.ok == true -> EmptyShift(reader, navigator)
                }
            }
            val board = state.board
            if (board != null) {
                val first = board.first()
                if (state.down > 0) item(key = "terbuka-judul") {
                    SectionHeader("Unit belum RFU") { PanelButton("Semua ${state.down}", navigator::down, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("beranda_semua_unit")) }
                }
                items(first.take(SHOWN_OPEN), key = { "unit-${it.unit}" }) { u -> UnitRow(u, board.newest, state.now, Modifier.padding(bottom = 9.dp)) { navigator.open(Routes.sheet(u.unit)) } }
            } else if (state.open.isNotEmpty()) {
                item(key = "terbuka-judul") {
                    SectionHeader("Unit belum RFU") {
                        if (state.open.size > SHOWN_OPEN) PanelButton("Semua ${state.open.size}", { navigator.open(Routes.BD_OPEN) }, kind = ButtonKind.QUIET, compact = true)
                    }
                }
                items(state.open.take(SHOWN_OPEN), key = { "buka-${it.unit}" }) { e -> OpenUnitRow(e, state.now, { navigator.report(e.last.itemId) }, Modifier.padding(bottom = 9.dp)) }
            }
            if (state.latest.isNotEmpty()) {
                item(key = "baru-judul") { SectionHeader("Laporan terbaru") }
                items(state.latest, key = { "baru-${it.id}" }) { item -> LatestRow(item, state.said[item.id]) { navigator.report(item.id) } }
            }
            item(key = "asisten") {
                Spacer(Modifier.height(14.dp))
                AssistantCard(progress, state.check) { navigator.openTopLevel(Routes.ASSISTANT) }
            }
        }
    }
}

private const val SHOWN_OPEN = 4

@Composable
private fun SetupCard(navigator: Navigator, permission: Boolean) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("kartu_siapkan"), highlighted = true, onClick = { navigator.open(Routes.SETUP) }) {
        Column(Modifier.padding(15.dp)) {
            Text("Siapkan pembaca, empat langkah", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text(
                if (permission) "Izinnya sudah menyala. Tinggal memilih grup laporannya." else "Sesudah itu laporan masuk sendiri saat itu juga, tanpa membuka WhatsApp.",
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp)
            )
            Spacer(Modifier.height(12.dp))
            PanelButton("Mulai", { navigator.open(Routes.SETUP) }, compact = true)
        }
    }
}

@Composable
private fun Dial(state: HomeState, navigator: Navigator) {
    val panel = LocalPanel.current
    val open = state.down
    val shift = if (state.clock.shift == BdShift.DAY) "Shift 1" else "Shift 2"
    Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 14.dp), contentAlignment = Alignment.Center) {
        ShiftDial(
            shift = state.clock.shift,
            minuteNow = state.clock.minute,
            marks = state.marks.map { DialMark(it.minute, panel.tone(it.category), it.category == BdCategory.SERVICE || it.category == BdCategory.GREASING) },
            value = open.toString(),
            label = "unit belum RFU",
            description = "$shift berjalan, sisa ${state.clock.left}. $open unit belum RFU, ${state.total} laporan.",
            modifier = Modifier.widthIn(max = 330.dp).fillMaxWidth(0.84f).testTag("jam_shift"),
            valueColor = if (open > 0) panel.ink else panel.rfu.text,
            onClick = navigator::down
        )
    }
}

@Composable
private fun Tiles(state: HomeState, navigator: Navigator) {
    val rows = listOf(listOf(BdTab.BD, BdTab.CONTINUE, BdTab.RFU), listOf(BdTab.SERVICE, BdTab.GREASING, BdTab.CEK))
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        for (row in rows) Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            for (tab in row) Tile(tab, tab.category?.let { state.counts[it] ?: 0 } ?: state.check, Modifier.weight(1f)) { navigator.reports(tab.name) }
        }
    }
}

/** Angka yang sama dengan Cek laporan; diketuk membuka unitnya. */
@Composable
private fun UnitTiles(board: UnitBoard, navigator: Navigator) {
    Column(Modifier.testTag("beranda_angka"), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        for (row in UnitFilter.shown.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            for (f in row) UnitCount(f, board.count(f), false, Modifier.weight(1f)) { navigator.units(f) }
        }
    }
}

@Composable
private fun Tile(tab: BdTab, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(modifier.testTag("jumlah_${tab.name}"), onClick = onClick) {
        Column(Modifier.padding(start = 13.dp, end = 10.dp, top = 9.dp, bottom = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lamp(panel.toneOf(tab).lamp, size = 10.dp, on = count > 0)
                Spacer(Modifier.width(9.dp))
                Text(count.toString(), style = MaterialTheme.typography.headlineSmall, color = if (count > 0) panel.ink else panel.ink3)
            }
            Text(tab.label, style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Belum ada laporan di shift ini padahal pembacanya sehat: tidak ada yang perlu dilakukan, dan cara memastikannya. */
@Composable
private fun EmptyShift(reader: ReaderState?, navigator: Navigator) {
    val panel = LocalPanel.current
    PanelCard {
        Column(Modifier.padding(15.dp)) {
            Text("Belum ada laporan di shift ini", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text(
                "Begitu ada laporan di grup, langsung masuk ke sini saat itu juga. WhatsApp tidak perlu dibuka.",
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp)
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (reader?.problems?.any { it.issue == ReaderIssue.HIDDEN } != true) PanelButton("Tes baca", { navigator.open(Routes.READER) }, kind = ButtonKind.OUTLINE, compact = true)
                PanelButton("Ambil pesan lama", { navigator.open(Routes.INTAKE) }, kind = ButtonKind.QUIET, compact = true)
            }
        }
    }
}

@Composable
private fun LatestRow(item: BdItem, said: ReportState?, onClick: () -> Unit) {
    val panel = LocalPanel.current
    val sheet = item.sheets.firstOrNull()
    val now = said?.status
    PanelCard(Modifier.padding(bottom = 9.dp).testTag("terbaru_${item.id}"), onClick = onClick) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(item.effectiveUnits.firstOrNull()?.code ?: "UNIT ?", fontSize = 17.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (sheet != null) {
                        val tone = if (now != null) panel.of(now) else panel.tone(sheet.job, sheet.status)
                        Lamp(tone.lamp, size = 8.dp)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            when {
                                now != null -> said?.text.orEmpty()
                                else -> kindLabel(sheet.job, sheet.status) + (if (item.sheets.size > 1) ", ${item.sheets.size} unit" else "") + (if (said?.todo == true) " · " + said.text.replaceFirstChar(Char::lowercase) else "")
                            },
                            style = MaterialTheme.typography.labelLarge, color = tone.text, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text((item.headline ?: item.text).asHeadline(), style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text(Format.listStamp(item.sentAt), style = MaterialTheme.typography.bodySmall, color = panel.ink3)
        }
    }
}

@Composable
private fun AssistantCard(progress: AssistantProgress, questions: Int, onClick: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("kartu_asisten"), onClick = onClick) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(progress.percent?.let { "$it%" } ?: "AI", style = MaterialTheme.typography.headlineMedium, color = panel.ink)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (questions > 0) "Asisten perlu jawaban Anda" else "Tanya asisten", style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Text(
                    when {
                        questions > 0 -> "$questions pesan yang ia ragukan"
                        progress.percent != null -> "Tepat membaca ${progress.right} dari ${progress.checked} laporan yang Anda periksa"
                        else -> "Tentang unit, rekap shift, atau RFU tadi malam"
                    },
                    style = MaterialTheme.typography.bodySmall, color = panel.ink2
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3, modifier = Modifier.size(22.dp))
        }
    }
}
