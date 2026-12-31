package com.messagevault.app.ui.screens.bd

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.sheet.ReportView
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdRuleView
import com.messagevault.app.data.sheet.SheetState
import com.messagevault.app.service.ReaderState
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.FilterPill
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.reader.ReaderStrip
import com.messagevault.app.ui.screens.sheet.SheetScreen
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PlateNumber
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Menampilkan hasil [ReportActions] di bawah layar, dengan "Urungkan" untuk yang bisa dibatalkan. */
@Composable
fun ReportEvents(actions: ReportActions, snackbar: SnackbarHostState, onDeleted: () -> Unit = {}) {
    LaunchedEffect(actions) {
        // Pemberitahuan terbaru langsung menggantikan yang lama, supaya "Urungkan" selalu untuk tindakan terakhir.
        actions.events.collectLatest { event ->
            suspend fun undoable(message: String): Boolean =
                snackbar.showSnackbar(message, actionLabel = "Urungkan", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
            when (event) {
                is BdEvent.Message -> snackbar.showSnackbar(event.text)
                is BdEvent.Deleted -> {
                    onDeleted()
                    val similar = if (event.undo.alsoHidden > 0) " ${event.undo.alsoHidden} pesan serupa ikut disaring." else ""
                    if (undoable("${event.count} laporan dihapus.$similar")) actions.undoDelete(event.undo)
                }
                is BdEvent.Copied -> {
                    val extra = if (event.adjusted > 0) " ${event.adjusted} disesuaikan supaya terbaca alatnya." else ""
                    if (undoable("${event.count} laporan disalin. Tempel di alat Base Control.$extra")) actions.undoCopy(event.ids)
                }
                is BdEvent.Answered -> {
                    val similar = if (event.similar > 0) " ${event.similar} pesan serupa ikut dinilai ulang." else ""
                    if (undoable((if (event.report) "Masuk ke Cek laporan." else "Disaring sebagai bukan laporan.") + similar)) actions.undoAnswer(event.itemId)
                }
                is BdEvent.UnitChosen -> if (undoable(event.choice.message)) actions.undoUnit(event.choice)
            }
        }
    }
    // Menunggu sampai pesan "Urungkan" di atas selesai, supaya tidak menutupinya.
    LaunchedEffect(actions) { actions.news.collect { snackbar.showSnackbar(it) } }
}

@Composable
fun MessageEvents(events: SharedFlow<String>, snackbar: SnackbarHostState) {
    LaunchedEffect(events) { events.collectLatest { snackbar.showSnackbar(it) } }
}

/**
 * Menu Cek laporan. Tersambung ke website: keadaan semua unit dengan patokan sheet, dan daftar pesan grup satu ketukan dari sana. Belum tersambung, atau
 * websitenya belum menghitung keadaan unit: hanya daftar pesan grupnya.
 */
@Composable
fun ReportsScreen(navigator: Navigator) {
    val container = LocalAppContainer.current
    val sheet by remember { container.sheet.state }.collectAsStateWithLifecycle(SheetState())
    val messages by container.showGroupMessages.collectAsStateWithLifecycle()
    val linked = when (sheet.access) {
        SheetState.Access.READY -> sheet.check?.units != null || sheet.check == null
        SheetState.Access.LOADING -> true
        else -> false
    }
    if (linked && !messages) SheetScreen(navigator, home = { container.showGroupMessages.value = true })
    else ReportMessages(navigator, if (linked) ({ container.showGroupMessages.value = false }) else null)
}

/** Pesan laporan yang dibaca HP ini, satu kartu satu pesan. [onUnits] = kembali ke daftar semua unit. */
@Composable
private fun ReportMessages(navigator: Navigator, onUnits: (() -> Unit)?) {
    val vm = vaultViewModel { ReportsViewModel(it, followsHome = true) }
    val state by vm.state.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val selecting by vm.selecting.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val reader by vm.reader.collectAsStateWithLifecycle()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var searching by rememberSaveable { mutableStateOf(false) }
    var seen by rememberSaveable { mutableLongStateOf(0L) }
    var deleteIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    // Digulir ke atas sesudah daftarnya benar-benar berganti: kalau lebih dulu, LazyColumn bertahan di kartu yang tadi terlihat, dan laporan shift
    // terbaru tersembunyi di atasnya. Kembali dari lembar laporan tidak menggulir apa-apa.
    var shown by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.tab, state.query, state.view) {
        val key = "${state.tab.name} ${state.query} ${state.view}"
        if (shown.isNotEmpty() && shown != key) listState.scrollToItem(0)
        shown = key
    }
    // Laporan dan pertanyaan yang masuk selama halaman ini tidak dilihat ada di paling atas: daftarnya dibuka dari sana, bukan dari tempat terakhir digulir.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                if (seen > 0 && withTimeoutOrNull(2_000) { snapshotFlow { state.newest }.first { it > seen } } != null) {
                    // Ditunggu sampai daftarnya tersusun ulang: digulir lebih dulu, LazyColumn bertahan di kartu yang tadi teratas dan yang baru tersembunyi.
                    withFrameNanos { }
                    listState.scrollToItem(0)
                }
                awaitCancellation()
            } finally {
                seen = maxOf(seen, state.newest)
            }
        }
    }
    ReportEvents(vm.actions, snackbar)

    val box = state.box
    VaultScaffold(
        title = if (onUnits == null) "Cek laporan" else "Pesan grup",
        subtitle = when {
            !box.loaded -> null
            state.view != null -> state.views[ReportView.OPEN]?.takeIf { it > 0 }?.let { "$it belum beres di sheet" } ?: "Semua sudah beres di sheet"
            box.pendingCount > 0 -> "${box.pendingCount} belum disalin"
            state.counts[BdTab.SEMUA] == 0 -> "Belum ada laporan"
            state.sections.any { s -> s.open.any { it.delivered } } -> "Semua sudah terkirim ke Base Control"
            else -> "Semua sudah disalin"
        },
        topLevel = true,
        snackbarHostState = snackbar,
        belowTopBar = {
            if (searching) SearchField(query, onChange = { vm.query.value = it }) {
                vm.query.value = ""
                searching = false
            }
            state.view?.let { v -> if (query.isBlank()) Views(state, v, onUnits, vm::selectView) } ?: onUnits?.let { UnitsPill(it) }
            // Yang belum beres tinggal sedikit, jadi tidak perlu disaring lagi menurut jenisnya.
            if (state.view == null || state.view == ReportView.ALL || state.view == ReportView.DONE || tab != BdTab.SEMUA) Pills(state, tab, vm::selectTab) { navigator.open(Routes.BD_FILTERED) }
        },
        actions = {
            IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, contentDescription = "Cari laporan") }
            Menu(navigator, onSelect = vm::startSelecting)
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("daftar_laporan"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp)
            ) {
                reader?.report?.takeIf { it.blocking }?.let {
                    item(key = "pembaca") { ReaderStrip(reader, navigator, Modifier.padding(bottom = 10.dp)) }
                }
                if (tab == BdTab.SEMUA && query.isBlank()) {
                    items(box.suggestions, key = { "aturan-${it.id}" }) { rule ->
                        RuleSuggestionCard(rule, onAccept = { vm.acceptRule(rule) }, onDismiss = { vm.dismissRule(rule) })
                    }
                }
                questions(state, tab, vm, navigator) { deleteIds = setOf(it) }
                val now = state.now
                for (section in state.sections) {
                    val key = "${section.date}-${section.shift}"
                    item(key = "h-$key") {
                        val left = section.open.count { it.toCopy }
                        ShiftHeader(section.date, section.shift, if (left > 0) "$left belum disalin" else null)
                    }
                    items(section.open, key = { "l-${it.id}" }) { item ->
                        val states = item.sent?.let { sheet?.about(it.sendId) }.orEmpty()
                        // Sudah di website dan masih ada yang harus dikerjakan: baris siap tempelnya ada di unitnya.
                        val fix = states.firstOrNull { it.todo && it.unit.isNotEmpty() }?.unit
                        ReportCard(
                            item, state.links, now, onOpen = { navigator.report(item.id) }, onCopy = { vm.actions.copy(setOf(item.id)) }, onDelete = { deleteIds = setOf(item.id) },
                            modifier = Modifier.padding(bottom = 11.dp), selecting = selecting, selected = item.id in selected, sheet = states, onFix = fix?.let { u -> { navigator.open(Routes.sheet(u)) } }, onToggle = { vm.toggle(item.id) }
                        )
                    }
                    if (section.copied.isNotEmpty() && state.view != ReportView.DONE) item(key = "s-$key") {
                        Text(if (state.view == null) "Sudah disalin" else "Sudah beres", style = MaterialTheme.typography.labelLarge, color = LocalPanel.current.ink3, modifier = Modifier.padding(start = 2.dp, top = 4.dp, bottom = 7.dp))
                    }
                    items(section.copied, key = { "l-${it.id}" }) { item ->
                        CopiedRow(
                            item, onOpen = { navigator.report(item.id) }, onCopy = { vm.actions.copy(setOf(item.id)) },
                            modifier = Modifier.padding(bottom = 7.dp), selecting = selecting, selected = item.id in selected, sheet = item.sent?.let { sheet?.about(it.sendId) }.orEmpty(), onToggle = { vm.toggle(item.id) }
                        )
                    }
                }
                if (box.loaded && state.sections.isEmpty() && state.questions.isEmpty()) {
                    item(key = "kosong") { EmptyReports(tab, query.isNotBlank(), reader, navigator, state.view, state.views[ReportView.DONE] ?: 0) }
                }
                if (state.older > 0) item(key = "lama") {
                    PanelButton("${state.older} laporan lebih lama yang belum beres", vm::showOlder, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.padding(top = 10.dp).testTag("laporan_lama"))
                }
            }
            BottomAction(
                selecting, selected.size, state.ready.size, tab, Modifier.align(Alignment.BottomCenter),
                onCopyAll = vm::copyAll, onCopySelected = vm::copySelected, onDeleteSelected = { deleteIds = selected }, onCancel = vm::stopSelecting
            )
        }
    }

    if (deleteIds.isNotEmpty()) {
        val targets = box.groups.flatMap { it.check + it.pending + it.copied }.filter { it.id in deleteIds }.distinctBy { it.id }
        DeleteDialog(
            targets = targets,
            onDelete = { wrong ->
                vm.actions.delete(deleteIds, wrong)
                vm.stopSelecting()
                deleteIds = emptySet()
            },
            onDismiss = { deleteIds = emptySet() }
        )
    }
}

/** Pertanyaan "Ini laporan?": satu di "Semua" supaya laporannya tetap terlihat, semuanya di "Perlu cek". */
private fun LazyListScope.questions(state: ReportsState, tab: BdTab, vm: ReportsViewModel, navigator: Navigator, onDelete: (Long) -> Unit) {
    val shown = if (tab == BdTab.CEK) state.questions else state.questions.take(1)
    items(shown, key = { "t-${it.id}" }) { item ->
        QuestionCard(
            item,
            onYes = { vm.actions.answer(item, true) },
            onNo = { if (item.effective == com.messagevault.app.core.bd.BdVerdict.LAPORAN) onDelete(item.id) else vm.actions.answer(item, false) },
            onUseUnit = { vm.actions.useSuggestedUnit(item) },
            onUnit = { vm.actions.chooseUnit(item.id, it) },
            onNoUnit = { vm.actions.withoutUnit(item) },
            onKeepRevoked = { vm.actions.keepRevoked(item) },
            onOpen = { navigator.report(item.id) },
            modifier = Modifier.padding(bottom = 11.dp).testTag("tanya_${item.id}")
        )
    }
    val rest = state.questions.size - shown.size
    if (rest > 0) item(key = "t-sisa") {
        PanelButton("Jawab $rest pesan lagi", { vm.selectTab(BdTab.CEK) }, kind = ButtonKind.QUIET, compact = true)
    }
}

/** Belum beres, menunggu, sudah beres di sheet, atau semuanya. */
@Composable
private fun Views(state: ReportsState, view: ReportView, onUnits: (() -> Unit)?, onSelect: (ReportView) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onUnits != null) FilterPill("Semua unit", null, false, onUnits, Modifier.testTag("ke_semua_unit"))
        for (v in ReportView.entries) {
            val count = state.views[v] ?: 0
            if (v != ReportView.WAITING || count > 0 || view == v) FilterPill(v.label, count, v == view, { onSelect(v) }, Modifier.testTag("bagian_${v.name}"))
        }
    }
}

/** Hasil dari website belum lengkap, jadi pesannya belum bisa dibagi: jalan kembali ke semua unit tetap ada. */
@Composable
private fun UnitsPill(onUnits: () -> Unit) = Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp)) { FilterPill("Semua unit", null, false, onUnits, Modifier.testTag("ke_semua_unit")) }

@Composable
private fun Pills(state: ReportsState, tab: BdTab, onSelect: (BdTab) -> Unit, onFiltered: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BdTab.entries.forEach { t ->
            val count = state.counts[t] ?: 0
            // "Running" jarang dipakai: hanya muncul bila ada isinya.
            if (t != BdTab.RUNNING || count > 0 || tab == t) FilterPill(t.label, count, t == tab, { onSelect(t) }, Modifier.testTag("saring_${t.name}"))
        }
        FilterPill("Disaring", null, false, onFiltered, Modifier.testTag("saring_DISARING"))
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text("Cari unit, masalah, atau nama") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = { IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Tutup pencarian") } },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp).testTag("cari_laporan")
    )
}

@Composable
private fun Menu(navigator: Navigator, onSelect: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu_laporan")) { Icon(Icons.Rounded.MoreVert, contentDescription = "Menu laporan") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun pick(action: () -> Unit): () -> Unit = {
                open = false
                action()
            }
            DropdownMenuItem(text = { Text("Pilih beberapa") }, onClick = pick(onSelect))
            DropdownMenuItem(text = { Text("Unit belum RFU") }, onClick = pick(navigator::down))
            DropdownMenuItem(text = { Text("Ambil pesan lama") }, onClick = pick { navigator.open(Routes.INTAKE) })
            DropdownMenuItem(text = { Text("Pesan yang disaring") }, onClick = pick { navigator.open(Routes.BD_FILTERED) })
            DropdownMenuItem(text = { Text("Kirim ke Base Control") }, onClick = pick { navigator.open(Routes.SEND) })
            DropdownMenuItem(text = { Text("Pengaturan laporan") }, onClick = pick { navigator.open(Routes.BD_SETTINGS) })
        }
    }
}

/** Tombol utama yang selalu terjangkau jempol: salin semua, atau tindakan untuk yang dipilih. */
@Composable
private fun BottomAction(
    selecting: Boolean, selected: Int, ready: Int, tab: BdTab, modifier: Modifier, onCopyAll: () -> Unit, onCopySelected: () -> Unit, onDeleteSelected: () -> Unit, onCancel: () -> Unit
) {
    if (selecting) {
        Row(modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            PanelButton("Salin $selected", onCopySelected, icon = Icons.Outlined.ContentCopy, enabled = selected > 0, modifier = Modifier.weight(1f).testTag("salin_terpilih"))
            PanelButton("Hapus $selected", onDeleteSelected, icon = Icons.Outlined.DeleteOutline, kind = ButtonKind.OUTLINE, enabled = selected > 0, modifier = Modifier.weight(1f).testTag("hapus_terpilih"))
            PanelButton("Batal", onCancel, kind = ButtonKind.OUTLINE)
        }
    } else if (ready > 0) {
        val what = if (tab.category == null) "laporan" else tab.label
        PanelButton("Salin $ready $what", onCopyAll, icon = Icons.Outlined.ContentCopy, modifier = modifier.fillMaxWidth().padding(16.dp).testTag("salin_semua"))
    }
}

@Composable
private fun EmptyReports(tab: BdTab, searching: Boolean, reader: ReaderState?, navigator: Navigator, view: ReportView? = null, done: Int = 0) {
    val panel = LocalPanel.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            when {
                searching -> "Tidak ada yang cocok"
                tab == BdTab.CEK -> "Tidak ada yang perlu dicek"
                view == ReportView.OPEN -> "Semua laporan sudah beres"
                view == ReportView.WAITING -> "Tidak ada yang sedang menunggu"
                tab.category != null -> "Belum ada laporan ${tab.label}"
                else -> "Belum ada laporan"
            },
            style = MaterialTheme.typography.titleLarge, color = panel.ink, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                searching -> "Coba kode unit saja, misalnya 901."
                tab == BdTab.CEK -> "Pesan masuk ke sini hanya bila asisten ragu atau kode unitnya tidak terbaca."
                view == ReportView.OPEN && reader?.report?.blocking != true -> "$done laporan sudah ada barisnya di sheet atau tidak perlu diinput. Laporan baru langsung muncul di sini."
                view == ReportView.WAITING -> "Temuan awal dan unit yang menuju workshop muncul di sini sampai ada kabar lagi."
                reader?.report?.blocking == true -> "Laporan belum bisa masuk. Perbaiki dulu yang tertulis di atas."
                else -> "Begitu ada laporan di grup, langsung masuk ke sini saat itu juga. WhatsApp tidak perlu dibuka."
            },
            style = MaterialTheme.typography.bodyMedium, color = panel.ink2, textAlign = TextAlign.Center
        )
        if (!searching && tab != BdTab.CEK && view == null) {
            Spacer(Modifier.height(18.dp))
            PanelButton("Ambil pesan lama", { navigator.open(Routes.INTAKE) }, kind = ButtonKind.QUIET)
        }
    }
}

/** "Bukan laporan" mengajari asisten; "Laporannya salah" hanya menyingkirkan laporan ini. */
@Composable
fun DeleteDialog(targets: List<BdItem>, onDelete: (wrongReport: Boolean) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = panel.card,
        title = { Text(if (targets.size > 1) "Hapus ${targets.size} laporan?" else "Hapus laporan ini?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                targets.singleOrNull()?.let { item ->
                    Text("“${item.text.ifBlank { "Media tanpa keterangan" }}”", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Choice("Bukan laporan", "Asisten belajar: pesan serupa berikutnya disaring.", Modifier.testTag("hapus_bukan_laporan")) { onDelete(false) }
                Choice("Laporannya salah", "Hanya laporan ini yang dihapus. Cara asisten membaca tidak berubah.", Modifier.testTag("hapus_salah")) { onDelete(true) }
                Text("Yang dihapus pindah ke Disaring dan bisa dikembalikan selama 3 hari. Pesan aslinya tetap ada di arsip.", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun Choice(title: String, note: String, modifier: Modifier, onClick: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(modifier, onClick = onClick) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
    }
}

@Composable
private fun RuleSuggestionCard(rule: BdRuleView, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    val ignore = rule.action == BdItem.USER_BUKAN
    PanelCard(Modifier.padding(bottom = 11.dp), highlighted = true) {
        Column(Modifier.padding(15.dp)) {
            Text(if (ignore) "Abaikan pesan seperti ini dari ${rule.sender}?" else "Selalu anggap laporan pesan seperti ini dari ${rule.sender}?", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text(
                "Sudah ${rule.corrections} kali Anda menandainya ${if (ignore) "bukan laporan" else "laporan"}. Terakhir: “${rule.example.take(120)}”",
                style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PanelButton("Ya, buat aturan", onAccept, compact = true)
                PanelButton("Tidak", onDismiss, kind = ButtonKind.OUTLINE, compact = true)
            }
        }
    }
}

// =====================================================================
// Disaring
// =====================================================================

@Composable
fun BdFilteredScreen(navigator: Navigator) {
    val vm = vaultViewModel { BdFilteredViewModel(it) }
    val items by vm.items.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    MessageEvents(vm.events, snackbar)
    val all = items.orEmpty()
    VaultScaffold(
        title = "Disaring",
        subtitle = "Bukan laporan, 3 hari terakhir",
        onBack = navigator::back,
        snackbarHostState = snackbar,
        belowTopBar = {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BdFilteredKind.entries.forEach { k ->
                    val n = all.count { k.shows(it) }
                    FilterPill(k.label, n, k == kind, { vm.kind.value = k }, Modifier.testTag("jenis_${k.name}"))
                }
            }
        }
    ) { padding ->
        val shown = all.filter { kind.shows(it) }
        LazyColumn(modifier = Modifier.padding(padding).testTag("daftar_disaring"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item {
                Text(
                    "Pesan ini dibaca asisten sebagai bukan laporan, walaupun menyebut kode unit. Bila ada yang keliru, ketuk Ini laporan.",
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp, bottom = 12.dp)
                )
            }
            if (items != null && shown.isEmpty()) {
                item { Text("Tidak ada pesan jenis ini.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp)) }
            }
            items(shown, key = { it.id }) { item ->
                FilteredCard(item, onOpen = { navigator.report(item.id) }, onReport = { vm.markReport(item) }, onRestore = { vm.restore(item) })
            }
        }
    }
}

@Composable
private fun FilteredCard(item: BdItem, onOpen: () -> Unit, onReport: () -> Unit, onRestore: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(Modifier.padding(bottom = 10.dp), onClick = onOpen) {
        Column(Modifier.padding(start = 15.dp, end = 15.dp, top = 13.dp, bottom = 5.dp)) {
            Text(item.text.ifBlank { "Media tanpa keterangan" }, style = MaterialTheme.typography.bodyLarge, color = panel.ink, maxLines = 5, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val why = when (item.userVerdict) {
                    BdItem.USER_BUKAN -> "Anda tandai bukan laporan"
                    BdItem.USER_HAPUS -> "Anda hapus, laporannya salah"
                    else -> BdFilteredKind.of(item).label + (item.confidence?.let { ", yakin $it%" } ?: "")
                }
                Column(Modifier.weight(1f)) {
                    Text(why, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                    Text("${item.sender} · ${item.group} · ${Format.time(item.sentAt)}", style = MaterialTheme.typography.bodySmall, color = panel.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (item.deletedByUser) PanelButton("Kembalikan", onRestore, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("kembalikan_${item.id}"))
                else PanelButton("Ini laporan", onReport, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("jadikan_${item.id}"))
            }
        }
    }
}

// =====================================================================
// Unit belum RFU
// =====================================================================

/** Satu unit yang belum RFU dalam satu baris: pelat, kenapa, sudah berapa lama, dan sedang menunggu apa. */
@Composable
fun OpenUnitRow(episode: BdEpisode, now: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    PanelCard(modifier.testTag("belum_rfu_${episode.unit}"), onClick = onClick) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(episode.unit)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(episode.why.asHeadline(), style = MaterialTheme.typography.titleSmall, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(BdStory.duration(episode.duration(now)), episode.waitingNote() ?: episode.location).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (episode.status == BdStatus.CONTINUE) {
                Spacer(Modifier.width(8.dp))
                StatusChip(panel.tone(episode.job, episode.status), kindLabel(episode.job, episode.status))
            }
        }
    }
}

/** Yang ditunggu, bila belum menjadi judulnya. */
private fun BdEpisode.waitingNote(): String? = waiting?.takeIf { problem != null }?.let { "menunggu $it" }

/** Kartu lengkapnya: lama berhenti di kanan atas seperti jam di kartu laporan, lalu sejak kapan dan kabar terakhirnya. */
@Composable
private fun OpenUnitCard(episode: BdEpisode, now: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    PanelCard(modifier.testTag("belum_rfu_${episode.unit}"), onClick = onClick) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UnitPlate(episode.unit)
                Spacer(Modifier.width(9.dp))
                StatusChip(panel.tone(episode.job, episode.status), kindLabel(episode.job, episode.status))
                Spacer(Modifier.weight(1f))
                Text(BdStory.duration(episode.duration(now)), style = PlateNumber, color = panel.ink)
            }
            Spacer(Modifier.height(9.dp))
            Text(episode.why.asHeadline(), style = MaterialTheme.typography.titleMedium, color = panel.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val rest = listOfNotNull(episode.waitingNote(), episode.location)
            if (rest.isNotEmpty()) Text(rest.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = panel.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Column(Modifier.padding(top = 11.dp).fillMaxWidth().dashedTop(panel.line).padding(top = 10.dp)) {
                Text(
                    if (episode.startWritten) "Berhenti sejak ${Format.clockDay(episode.startedAt)}"
                    else "Dilaporkan ${Format.clockDay(episode.startedAt)}, jam mulainya tidak tertulis",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink2
                )
                Text("Kabar terakhir ${Format.clockDay(episode.last.sentAt)}, ${episode.last.sender}", style = MaterialTheme.typography.bodySmall, color = panel.ink3)
            }
        }
    }
}

@Composable
fun BdOpenScreen(navigator: Navigator) {
    val vm = vaultViewModel { ReportsViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val panel = LocalPanel.current
    val open = state.box.openUnits
    VaultScaffold(title = "Unit belum RFU", subtitle = if (state.box.loaded) "${open.size} unit, menurut dua shift terakhir" else null, onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            if (state.box.loaded && open.isEmpty()) {
                item {
                    Text("Semua unit yang dilaporkan BD sudah ada RFU-nya.", style = MaterialTheme.typography.bodyLarge, color = panel.ink2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
                }
            }
            items(open, key = { it.unit }) { e -> OpenUnitCard(e, state.now, { navigator.report(e.last.itemId) }, Modifier.padding(bottom = 10.dp)) }
            item {
                Text(
                    "Menurut laporan di grup saja, belum dicocokkan dengan sheet: shift ini dan shift sebelumnya. RFU yang dikirim sesudahnya menutup unitnya; laporan greasing dan inspeksi tidak.",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 2.dp, top = 6.dp)
                )
            }
        }
    }
}
