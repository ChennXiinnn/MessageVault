package com.messagevault.app.ui.screens.bd

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inventory
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.core.bd.BdBrain
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdResult
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.data.repo.BdBox
import com.messagevault.app.data.repo.BdGroupChoice
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdLessonView
import com.messagevault.app.data.repo.BdOpenUnit
import com.messagevault.app.data.repo.BdRuleView
import com.messagevault.app.data.repo.BdShiftGroup
import com.messagevault.app.data.settings.BD_COPIED_RETENTION_OPTIONS
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.IconBadge
import com.messagevault.app.ui.common.Pill
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shiftDateFormat = DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale.forLanguageTag("id-ID"))

private fun shiftLabel(date: LocalDate, shift: BdShift): String =
    shiftDateFormat.format(date) + " · " + if (shift == BdShift.DAY) "DAY (07.00–18.59)" else "NIGHT (19.00–06.59)"

// =====================================================================
// Kotak Laporan BD
// =====================================================================

@Composable
fun BdBoxScreen(navigator: Navigator) {
    val vm = vaultViewModel { BdBoxViewModel(it) }
    val box by vm.box.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val selectionMode by vm.selectionMode.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val expanded by vm.expandedCopied.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var deleteIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    LaunchedEffect(tab) { listState.scrollToItem(0) }
    LaunchedEffect(Unit) {
        // Pemberitahuan terbaru langsung menggantikan yang lama, supaya "Urungkan" selalu untuk tindakan terakhir.
        vm.events.collectLatest { event ->
            when (event) {
                is BdEvent.Message -> snackbar.showSnackbar(event.text)
                is BdEvent.Deleted -> {
                    val similar = if (event.undo.alsoHidden > 0) " ${event.undo.alsoHidden} pesan serupa ikut disaring." else ""
                    val result = snackbar.showSnackbar(
                        message = "${event.count} laporan dihapus.$similar",
                        actionLabel = "Urungkan",
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) vm.undoDelete(event.undo)
                }
                is BdEvent.Copied -> {
                    val extra = if (event.adjusted > 0) " ${event.adjusted} ditambah kode unit yang Anda pilih." else ""
                    val result = snackbar.showSnackbar(
                        message = "${event.count} laporan disalin. Tempel di alat Base Control.$extra",
                        actionLabel = "Urungkan",
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) vm.undoCopy(event.ids)
                }
            }
        }
    }

    VaultScaffold(
        title = "Kotak Laporan BD",
        subtitle = "Dipilah AI di HP ini · tanpa internet",
        topLevel = true,
        snackbarHostState = snackbar,
        belowTopBar = if (box.selectedGroups == 0) null else {
            { BdTabs(tab, box, vm::selectTab) }
        },
        actions = {
            IconButton(onClick = { navigator.open(Routes.BD_SETTINGS) }) {
                Icon(Icons.Rounded.Tune, contentDescription = "Pengaturan Penyaring BD")
            }
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.padding(padding).testTag("bd_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            if (box.loaded && box.selectedGroups == 0) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.Groups,
                        title = "Pilih grup laporan BD",
                        message = "Pilih grup yang berisi laporan, atau nyalakan \"Semua grup\". Setelah itu laporan BD, Continue, RFU, " +
                            "service, dan greasing masuk sendiri ke tabnya. Chat pribadi tidak pernah disaring."
                    ) {
                        Button(onClick = { navigator.open(Routes.BD_SETTINGS) }, modifier = Modifier.testTag("bd_choose_groups")) {
                            Text("Pilih grup")
                        }
                    }
                }
                return@LazyColumn
            }

            val groups = box.groups.mapNotNull { it.only(tab) }
            item { SummaryCard(box, tab, groups.sumOf { it.pending.size }, selectionMode, selected.size, vm, navigator) { deleteIds = selected } }

            if (tab == BdTab.SEMUA) {
                items(box.suggestions, key = { "rule-${it.id}" }) { rule ->
                    RuleSuggestionCard(rule, onAccept = { vm.acceptRule(rule) }, onDismiss = { vm.dismissRule(rule) })
                }
            }

            if (box.loaded && groups.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.Inventory,
                        title = when (tab) {
                            BdTab.SEMUA -> "Belum ada laporan"
                            BdTab.CEK -> "Tidak ada yang perlu dicek"
                            else -> "Belum ada laporan ${tab.category?.label}"
                        },
                        message = when (tab) {
                            BdTab.CEK -> "Pesan masuk ke sini hanya bila AI ragu atau kode unitnya tidak terbaca."
                            else -> "Laporan dari grup terpilih masuk ke sini begitu notifikasinya tiba. Info operasional dan obrolan ada di \"Disaring\"."
                        }
                    )
                }
            }

            for (group in groups) {
                shiftSection(group, selectionMode, selected, expanded, vm) { deleteIds = setOf(it) }
            }
        }
    }

    if (deleteIds.isNotEmpty()) {
        val targets = box.groups.flatMap { it.check + it.pending + it.copied }.filter { it.id in deleteIds }
        DeleteDialog(
            targets = targets,
            onDelete = { wrong ->
                vm.delete(deleteIds, wrong)
                deleteIds = emptySet()
            },
            onDismiss = { deleteIds = emptySet() }
        )
    }
}

/** Bagian shift yang tampil di [tab]; null bila tidak ada isinya. */
private fun BdShiftGroup.only(tab: BdTab): BdShiftGroup? {
    val part = BdShiftGroup(
        date = date,
        shift = shift,
        check = if (tab == BdTab.SEMUA || tab == BdTab.CEK) check else emptyList(),
        pending = pending.filter { tab.shows(it) },
        copied = copied.filter { tab.shows(it) }
    )
    return part.takeIf { it.check.isNotEmpty() || it.pending.isNotEmpty() || it.copied.isNotEmpty() }
}

@Composable
private fun BdTabs(selected: BdTab, box: BdBox, onSelect: (BdTab) -> Unit) {
    val status = LocalStatusColors.current
    ScrollableTabRow(
        selectedTabIndex = selected.ordinal,
        edgePadding = 8.dp,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        BdTab.entries.forEach { tab ->
            val count = tab.count(box)
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                modifier = Modifier.testTag("bd_tab_${tab.name}"),
                text = {
                    Text(
                        if (count > 0) "${tab.label} · $count" else tab.label,
                        maxLines = 1,
                        color = if (tab == BdTab.CEK && count > 0) status.warning else Color.Unspecified
                    )
                }
            )
        }
    }
}

/** "Bukan laporan" mengajari AI; "Laporannya salah" hanya menyingkirkan laporan ini. */
@Composable
private fun DeleteDialog(targets: List<BdItem>, onDelete: (wrongReport: Boolean) -> Unit, onDismiss: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (targets.size > 1) "Hapus ${targets.size} laporan?" else "Hapus laporan ini?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                targets.singleOrNull()?.let { item ->
                    Text(
                        "${item.sender}: ${item.text.ifBlank { "(tanpa teks)" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VaultCard(
                    modifier = Modifier.testTag("bd_delete_not_report"),
                    onClick = { onDelete(false) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Text("Bukan laporan", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        "AI belajar: pesan serupa berikutnya langsung disaring.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                VaultCard(
                    modifier = Modifier.testTag("bd_delete_wrong"),
                    onClick = { onDelete(true) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Text("Laporannya salah", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        "Hanya laporan ini yang dihapus. Cara AI membaca tidak berubah.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Text(
                    "Yang dihapus pindah ke \"Disaring\" dan bisa dikembalikan selama 3 hari. Pesan aslinya tetap ada di arsip.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun SummaryCard(
    box: BdBox, tab: BdTab, pending: Int, selectionMode: Boolean, selectedCount: Int, vm: BdBoxViewModel, navigator: Navigator, onDeleteSelected: () -> Unit
) {
    val status = LocalStatusColors.current
    Spacer(Modifier.height(8.dp))
    VaultCard {
        Text(
            when (tab) {
                BdTab.SEMUA -> "$pending laporan belum disalin · ${box.checkCount} perlu cek"
                BdTab.CEK -> "${box.checkCount} pesan perlu cek"
                else -> "$pending laporan ${tab.category?.label} belum disalin"
            },
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            if (tab == BdTab.CEK) "AI ragu, atau kode unitnya tidak terbaca. Tentukan di sini; pilihan Anda juga mengajari AI."
            else "Yang disalin adalah teks asli apa adanya, siap ditempel di alat Base Control.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        if (tab == BdTab.CEK) {
            OutlinedButton(onClick = { navigator.open(Routes.BD_FILTERED) }, modifier = Modifier.fillMaxWidth()) { Text("Lihat yang disaring") }
            return@VaultCard
        }
        if (selectionMode) {
            Button(
                onClick = vm::copySelected,
                enabled = selectedCount > 0,
                modifier = Modifier.fillMaxWidth().testTag("bd_copy_selected")
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Salin terpilih ($selectedCount)")
            }
            OutlinedButton(
                onClick = onDeleteSelected,
                enabled = selectedCount > 0,
                modifier = Modifier.fillMaxWidth().testTag("bd_delete_selected")
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Hapus terpilih ($selectedCount)")
            }
        } else {
            Button(
                onClick = vm::copyAll,
                enabled = pending > 0,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("bd_copy_all")
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (tab == BdTab.SEMUA) "Salin semua ($pending)" else "Salin semua ${tab.label} ($pending)",
                    style = MaterialTheme.typography.titleSmall
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = vm::toggleSelectionMode, modifier = Modifier.weight(1f)) {
                Text(if (selectionMode) "Batal pilih" else "Pilih")
            }
            OutlinedButton(onClick = { navigator.open(Routes.BD_FILTERED) }, modifier = Modifier.weight(1f)) { Text("Disaring") }
        }
        Spacer(Modifier.height(4.dp))
        val open = box.openUnits.size
        TextButton(onClick = { navigator.open(Routes.BD_OPEN) }, modifier = Modifier.fillMaxWidth().testTag("bd_open_units")) {
            Icon(Icons.Rounded.Build, contentDescription = null, tint = if (open > 0) status.warning else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(if (open > 0) "$open unit BD belum ada RFU (2 shift terakhir)" else "BD terbuka: tidak ada (2 shift terakhir)")
        }
    }
}

private fun LazyListScope.shiftSection(
    group: BdShiftGroup,
    selectionMode: Boolean,
    selected: Set<Long>,
    expanded: Set<String>,
    vm: BdBoxViewModel,
    onDelete: (Long) -> Unit
) {
    val key = "${group.date}-${group.shift}"
    item(key = "h-$key") { SectionHeader(shiftLabel(group.date, group.shift)) }
    if (group.check.isNotEmpty()) {
        item(key = "hc-$key") { SubHeader("Perlu cek (${group.check.size})", warning = true) }
        items(group.check, key = { "c-${it.id}" }) { item ->
            BdItemCard(item, selectionMode = false, selected = false, onToggle = {}) {
                CheckActions(item, vm, onDelete)
            }
        }
    }
    if (group.pending.isNotEmpty()) {
        item(key = "hp-$key") { SubHeader("Belum disalin (${group.pending.size})") }
        items(group.pending, key = { "p-${it.id}" }) { item ->
            BdItemCard(item, selectionMode = selectionMode, selected = item.id in selected, onToggle = { vm.toggle(item.id) }) {
                TextButton(onClick = { vm.copyOne(item.id) }) { Text("Salin") }
                TextButton(onClick = { onDelete(item.id) }, modifier = Modifier.testTag("bd_delete_${item.id}")) { Text("Hapus") }
                if (item.userVerdict != null) TextButton(onClick = { vm.setVerdict(item, null) }) { Text("Kembalikan") }
                if (item.alsoIn.isNotEmpty() || item.resentTimes.isNotEmpty() || item.absorbedPhotos > 0) {
                    TextButton(onClick = { vm.unmerge(item) }) { Text("Pisahkan") }
                }
            }
        }
    }
    if (group.copied.isNotEmpty()) {
        val open = key in expanded
        item(key = "hd-$key") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SubHeader("Sudah disalin (${group.copied.size})", modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.toggleCopied(key) }) {
                    Icon(
                        if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (open) "Sembunyikan yang sudah disalin" else "Tampilkan yang sudah disalin"
                    )
                }
            }
        }
        if (open) {
            items(group.copied, key = { "d-${it.id}" }) { item ->
                BdItemCard(item, selectionMode = selectionMode && item.readyToCopy, selected = item.id in selected, onToggle = { vm.toggle(item.id) }) {
                    TextButton(onClick = { vm.copyOne(item.id) }) { Text("Salin lagi") }
                    TextButton(onClick = { onDelete(item.id) }) { Text("Hapus") }
                    if (item.userVerdict != null) TextButton(onClick = { vm.setVerdict(item, null) }) { Text("Kembalikan") }
                }
            }
        }
    }
}

@Composable
private fun CheckActions(item: BdItem, vm: BdBoxViewModel, onDelete: (Long) -> Unit) {
    val suggestion = item.suggestedUnit
    if (item.effective == BdVerdict.LAPORAN && item.revokedUnconfirmed) {
        TextButton(onClick = { vm.keepRevoked(item) }) { Text("Tetap salin") }
        TextButton(onClick = { onDelete(item.id) }) { Text("Hapus") }
        return
    }
    if (suggestion != null && item.units.isEmpty()) {
        TextButton(onClick = { vm.chooseSuggestedUnit(item) }) { Text("Pakai $suggestion") }
    }
    TextButton(onClick = { vm.setVerdict(item, BdItem.USER_LAPORAN) }, modifier = Modifier.testTag("bd_yes_${item.id}")) { Text("Ini laporan") }
    TextButton(onClick = { vm.delete(setOf(item.id), wrongReport = false) }, modifier = Modifier.testTag("bd_no_${item.id}")) { Text("Bukan laporan") }
}

@Composable
private fun SubHeader(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    val status = LocalStatusColors.current
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (warning) status.warning else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp)
    )
}

@Composable
private fun RuleSuggestionCard(rule: BdRuleView, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val status = LocalStatusColors.current
    Spacer(Modifier.height(12.dp))
    VaultCard(containerColor = status.warningContainer) {
        val question = if (rule.action == BdItem.USER_BUKAN) {
            "Abaikan pesan seperti ini dari ${rule.sender}?"
        } else {
            "Selalu anggap laporan pesan seperti ini dari ${rule.sender}?"
        }
        Text(question, style = MaterialTheme.typography.titleSmall, color = status.onWarningContainer)
        Text(
            "Anda sudah ${rule.corrections} kali menandai pesan berbentuk \"${rule.shape}\" sebagai " +
                (if (rule.action == BdItem.USER_BUKAN) "bukan laporan" else "laporan") + ". Contoh terakhir: \"${rule.example.take(120)}\"",
            style = MaterialTheme.typography.bodySmall,
            color = status.onWarningContainer
        )
        Row {
            TextButton(onClick = onAccept) { Text("Ya, buat aturan") }
            TextButton(onClick = onDismiss) { Text("Tidak") }
        }
    }
}

// =====================================================================
// Kartu laporan
// =====================================================================

@Composable
private fun statusColors(status: BdStatus): Pair<Color, Color> {
    val s = LocalStatusColors.current
    return when (status) {
        BdStatus.BD -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        BdStatus.CONTINUE -> s.warningContainer to s.onWarningContainer
        BdStatus.RFU -> s.successContainer to s.onSuccessContainer
        BdStatus.RUNNING -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        BdStatus.BELUM_TERTULIS -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BdItemCard(
    item: BdItem,
    selectionMode: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    var open by rememberSaveable(item.id) { mutableStateOf(false) }
    val status = LocalStatusColors.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Spacer(Modifier.height(8.dp))
    VaultCard(
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
        onClick = { if (selectionMode) onToggle() else open = !open }
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onToggle() })
                Spacer(Modifier.width(4.dp))
            }
            Column(Modifier.weight(1f)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val units = item.effectiveUnits
                    if (units.isEmpty() && item.effective != BdVerdict.OBROLAN) {
                        Pill("Unit tidak tertulis", status.warningContainer, status.onWarningContainer)
                    }
                    if (item.effective == BdVerdict.OBROLAN) {
                        // Bukan laporan: unit hanya disebut, jadi statusnya tidak ditampilkan.
                        Pill(BdFilteredKind.of(item).label, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                        for (u in units.take(8)) Pill(u.code, MaterialTheme.colorScheme.surfaceVariant, muted)
                    } else for (u in units) {
                        val (bg, fg) = statusColors(u.status)
                        Pill("${u.code} · ${u.status.label}", bg, fg)
                    }
                    if (units.isEmpty() && item.effective != BdVerdict.OBROLAN && item.status != BdStatus.BELUM_TERTULIS) {
                        val (bg, fg) = statusColors(item.status)
                        Pill(item.status.label, bg, fg)
                    }
                    val jobs = (item.units.map { it.job }.ifEmpty { listOf(item.job) }).distinct().filter { it != BdJob.BREAKDOWN }
                    if (item.effective != BdVerdict.OBROLAN) for (job in jobs) {
                        Pill(job.label, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${item.sender} · ${item.group} · ${Format.time(item.sentAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            item.text.ifBlank { if (item.isMedia) "(media tanpa keterangan)" else "(tanpa teks)" },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (open) Int.MAX_VALUE else 5,
            overflow = TextOverflow.Ellipsis
        )
        val times = listOfNotNull(item.start?.let { "Mulai $it" }, item.finish?.let { "Selesai $it" })
        if (item.effective == BdVerdict.OBROLAN) {
            // Jam di pesan biasa bukan jam BD.
        } else if (times.isNotEmpty() && item.units.size <= 1) {
            Text(times.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        } else if (item.units.size > 1) {
            Text(
                item.units.joinToString(" · ") { u -> u.code + listOfNotNull(u.start?.let { " mulai $it" }, u.finish?.let { " selesai $it" }).joinToString("") },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (item.revoked) Pill("Ditarik pengirim", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            if (item.possiblyRevoked) Pill("Mungkin ditarik", status.warningContainer, status.onWarningContainer)
            if (item.edited) Pill("Diedit", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            if (item.fromImport) Pill("Dari impor", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
            if (item.alsoIn.isNotEmpty()) {
                Pill("Ada di ${item.alsoIn.map { it.first }.distinct().size + 1} grup", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            }
            if (item.resentTimes.isNotEmpty()) {
                Pill("Dikirim ${item.resentTimes.size + 1}×", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            }
            if (item.userVerdict == BdItem.USER_LAPORAN) Pill("Dikonfirmasi laporan", status.successContainer, status.onSuccessContainer)
            if (item.userVerdict == BdItem.USER_BUKAN) Pill("Bukan laporan", MaterialTheme.colorScheme.surfaceVariant, muted)
            if (item.userVerdict == BdItem.USER_HAPUS) Pill("Laporannya salah", MaterialTheme.colorScheme.surfaceVariant, muted)
            if (item.rule == 0) Pill("Aturan Anda", MaterialTheme.colorScheme.surfaceVariant, muted)
            item.copiedAt?.let { Pill("Disalin ${Format.time(it)}", status.successContainer, status.onSuccessContainer) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Alasan: " + item.reasons.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            maxLines = if (open) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis
        )
        for (flag in item.flags) {
            Text("⚠ $flag", style = MaterialTheme.typography.bodySmall, color = status.warning)
        }
        for (note in item.notes) {
            Text("• $note", style = MaterialTheme.typography.bodySmall, color = muted)
        }
        if (item.alsoIn.isNotEmpty()) {
            Text(
                "Juga dikirim di: " + item.alsoIn.joinToString(", ") { "${it.first} (${Format.time(it.second)})" },
                style = MaterialTheme.typography.bodySmall,
                color = muted
            )
        }
        if (item.resentTimes.isNotEmpty()) {
            Text("Dikirim ulang: " + item.resentTimes.joinToString(", ") { Format.time(it) }, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        if (item.absorbedPhotos > 0) {
            Text("Foto berjudul digabung: ${item.absorbedPhotos} — yang disalin hanya teks lengkap.", style = MaterialTheme.typography.bodySmall, color = muted)
        }
        val suggestion = item.suggestedUnit
        if (suggestion != null && item.units.isEmpty()) {
            val at = item.suggestedAt?.let { ", ${Format.time(it)}" }.orEmpty()
            val source = when (item.suggestedFrom) {
                BdItem.SUGGEST_TEXT -> "dari tulisannya; alat Base Control tidak membaca cara menulis seperti ini"
                BdItem.SUGGEST_NUMBER -> "satu-satunya unit bernomor itu di grup ini$at"
                else -> "unit terakhir yang disebut ${item.sender} di grup ini$at"
            }
            Text(
                "Saran unit: $suggestion ($source)" + if (item.chosenUnit != null) " — dipakai" else " — tidak diisi otomatis",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (item.copyPreview.adjustments.isNotEmpty() && item.effective != BdVerdict.OBROLAN) {
            Text(
                "Saat disalin: " + item.copyPreview.adjustments.joinToString("; "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                fontWeight = FontWeight.Medium
            )
            if (open) {
                Text("Hasil salinan:\n${item.copyPreview.text}", style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
        if (open && item.previousText != null) {
            Text("Sebelumnya: ${item.previousText}", style = MaterialTheme.typography.bodySmall, color = muted)
        }
        if (open) {
            Text(
                "Tanggal shift: ${shiftLabel(item.shiftDate, item.shift)} · dikirim ${Format.dateTime(item.sentAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = muted
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            actions()
        }
    }
}

// =====================================================================
// Disaring (obrolan dari grup terpilih)
// =====================================================================

@Composable
fun BdFilteredScreen(navigator: Navigator) {
    val vm = vaultViewModel { BdFilteredViewModel(it) }
    val items by vm.items.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }
    val all = items.orEmpty()
    VaultScaffold(
        title = "Disaring",
        subtitle = "Bukan laporan · 3 hari terakhir",
        onBack = navigator::back,
        snackbarHostState = snackbar,
        belowTopBar = {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BdFilteredKind.entries.forEach { k ->
                    val n = all.count { k.shows(it) }
                    FilterChip(
                        selected = k == kind,
                        onClick = { vm.kind.value = k },
                        label = { Text(if (n > 0) "${k.label} · $n" else k.label) },
                        modifier = Modifier.testTag("bd_kind_${k.name}")
                    )
                }
            }
        }
    ) { padding ->
        val shown = all.filter { kind.shows(it) }
        LazyColumn(
            modifier = Modifier.padding(padding).testTag("bd_filtered_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item {
                Text(
                    "Pesan di bawah dibaca AI sebagai bukan laporan, walaupun menyebut kode unit, dan tidak ikut disalin. " +
                        "Bila ada yang keliru, ketuk \"Ini laporan\": pesannya pindah ke Laporan BD dan AI belajar dari pilihan itu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                )
            }
            if (items != null && shown.isEmpty()) {
                item { EmptyState(Icons.Rounded.Block, "Tidak ada pesan", "Pesan jenis ini dari grup terpilih akan tampil di sini.") }
            }
            items(shown, key = { it.id }) { item ->
                BdItemCard(item, selectionMode = false, selected = false, onToggle = {}) {
                    if (item.deletedByUser) {
                        TextButton(onClick = { vm.restore(item) }, modifier = Modifier.testTag("bd_restore_${item.id}")) { Text("Kembalikan") }
                    } else {
                        TextButton(onClick = { vm.markReport(item) }, modifier = Modifier.testTag("bd_report_${item.id}")) { Text("Ini laporan") }
                    }
                }
            }
        }
    }
}

// =====================================================================
// BD terbuka
// =====================================================================

@Composable
fun BdOpenScreen(navigator: Navigator) {
    val vm = vaultViewModel { BdBoxViewModel(it) }
    val box by vm.box.collectAsStateWithLifecycle()
    VaultScaffold(title = "BD terbuka", subtitle = "BD/CONTINUE tanpa RFU · 2 shift terakhir", onBack = navigator::back) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item {
                Text(
                    "Dihitung dari laporan di Kotak (shift berjalan dan sebelumnya). RFU yang dikirim sesudahnya menutup unit. " +
                        "Laporan yang ditarik dan belum dikonfirmasi tidak dihitung.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                )
            }
            if (box.loaded && box.openUnits.isEmpty()) {
                item { EmptyState(Icons.Rounded.Build, "Tidak ada BD terbuka", "Semua unit yang dilaporkan BD sudah ada RFU-nya.") }
            }
            items(box.openUnits, key = { it.unit }) { unit -> OpenUnitCard(unit) }
        }
    }
}

@Composable
private fun OpenUnitCard(unit: BdOpenUnit) {
    val (bg, fg) = statusColors(unit.status)
    Spacer(Modifier.height(8.dp))
    VaultCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(unit.unit, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Pill(unit.status.label, bg, fg)
        }
        Text(
            "Sejak ${Format.dateTime(unit.since)} · terakhir ${Format.time(unit.lastAt)} oleh ${unit.sender} (${unit.group})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(unit.text, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

// =====================================================================
// Pengaturan Penyaring BD
// =====================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BdSettingsScreen(navigator: Navigator) {
    val vm = vaultViewModel { BdSettingsViewModel(it) }
    val groups by vm.groups.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val tryResult by vm.tryResult.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    var releaseCandidate by remember { mutableStateOf<BdGroupChoice?>(null) }
    var confirmAllGroups by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setReminders(true, permissionGranted = granted)
    }
    val s = settings ?: return

    VaultScaffold(title = "Penyaring BD", subtitle = "Pengaturan Kotak Laporan BD", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item { SectionHeader("Grup laporan BD") }
            item {
                Text(
                    "Pesan dari grup yang menyala dipilah AI ke Laporan BD. Chat pribadi tidak pernah disaring, dan tidak ada yang " +
                        "dikirim ke mana pun. Grup muncul di sini setelah notifikasinya diarsipkan atau riwayat chatnya diimpor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        icon = Icons.Rounded.Groups,
                        title = "Semua grup",
                        subtitle = "Semua grup WhatsApp disaring, termasuk grup baru. Grup yang Anda matikan di bawah tetap tidak disaring.",
                        enabled = !busy
                    ) {
                        Switch(
                            checked = s.bdAllGroups,
                            enabled = !busy,
                            modifier = Modifier.testTag("bd_all_groups"),
                            onCheckedChange = { on -> if (on) confirmAllGroups = true else vm.setAllGroups(false) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    val list = groups
                    when {
                        list == null -> Text("Memuat…", modifier = Modifier.padding(12.dp))
                        list.isEmpty() -> Text(
                            "Belum ada grup di arsip. Pastikan pengarsipan aktif dan tunggu notifikasi grup WhatsApp masuk.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                        else -> list.forEach { g ->
                            SettingRow(
                                icon = Icons.Rounded.Groups,
                                title = g.title,
                                subtitle = (if (g.selected) "Disaring" else "Tidak disaring") + " · pesan terakhir ${Format.relative(g.lastMessageAt)}",
                                enabled = !busy
                            ) {
                                Switch(
                                    checked = g.selected,
                                    enabled = !busy,
                                    modifier = Modifier.testTag("bd_group_${g.conversationId}"),
                                    onCheckedChange = { on -> if (on) vm.setGroup(g, true) else releaseCandidate = g }
                                )
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Coba AI") }
            item { TryCard(tryResult, onTry = vm::tryText, onClear = vm::clearTry) }

            item { SectionHeader("Pelajaran AI (${lessons.size})") }
            item { LessonsCard(lessons, onForget = { vm.forgetLesson(it) }, onForgetAll = { confirmForget = true }) }

            item { SectionHeader("Kata & kode unit tambahan") }
            item {
                var words by rememberSaveable(s.bdExtraProblemWords) { mutableStateOf(s.bdExtraProblemWords) }
                var prefixes by rememberSaveable(s.bdExtraUnitPrefixes) { mutableStateOf(s.bdExtraUnitPrefixes) }
                VaultCard {
                    Text(
                        "AI sudah mengenali istilah bengkel yang umum dan kode unit ADT, EX, EXHJP, DZ, D, DT, RB, LP, MH, ST, WT, FT, LV, MG, VB, CP, CT, GS, TL. " +
                            "Tambahkan bila di lapangan memakai istilah lain. Pisahkan dengan koma.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = words,
                        onValueChange = { words = it },
                        label = { Text("Kata masalah tambahan") },
                        placeholder = { Text("mis. ngadat, getar") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = prefixes,
                        onValueChange = { prefixes = it },
                        label = { Text("Awalan kode unit tambahan") },
                        placeholder = { Text("mis. hjp, bs") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { vm.saveWords(words, prefixes) }, modifier = Modifier.fillMaxWidth()) { Text("Simpan & saring ulang 48 jam") }
                }
            }

            item { SectionHeader("Aturan per pengirim") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    if (rules.isEmpty()) {
                        Text(
                            "Belum ada. Setelah 3 koreksi serupa dari pengirim yang sama, aplikasi menawarkan aturan di Kotak. " +
                                "Aturan tidak pernah dibuat diam-diam.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    rules.forEach { rule ->
                        val verb = if (rule.action == BdItem.USER_BUKAN) "Abaikan" else "Selalu laporan"
                        SettingRow(
                            icon = if (rule.action == BdItem.USER_BUKAN) Icons.Rounded.Block else Icons.Rounded.Inventory,
                            title = "$verb: \"${rule.shape}\" dari ${rule.sender}",
                            subtitle = (if (rule.state == "ACTIVE") "Berlaku" else "Ditawarkan, belum berlaku") + " · ${rule.corrections} koreksi"
                        ) {
                            Row {
                                if (rule.state != "ACTIVE") {
                                    TextButton(onClick = { vm.acceptRule(rule) }) { Text("Pakai") }
                                }
                                IconButton(onClick = { vm.deleteRule(rule) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Hapus aturan")
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Pengingat") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Pengingat 06.30 & 18.30",
                        subtitle = "Contoh: \"5 laporan belum disalin, 2 unit BD belum ada RFU\". Hanya jumlah, tanpa isi pesan. Bisa terlambat beberapa menit saat HP hemat daya."
                    ) {
                        Switch(
                            checked = s.bdRemindersEnabled,
                            onCheckedChange = { on ->
                                if (on && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    vm.setReminders(on)
                                }
                            }
                        )
                    }
                }
            }

            item { SectionHeader("Penyimpanan Kotak") }
            item {
                VaultCard {
                    Text("Laporan yang sudah disalin disimpan", style = MaterialTheme.typography.bodyLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BD_COPIED_RETENTION_OPTIONS.forEach { days ->
                            FilterChip(
                                selected = s.bdCopiedRetentionDays == days,
                                onClick = { vm.setCopiedRetention(days) },
                                label = { Text("$days hari") }
                            )
                        }
                    }
                    Text(
                        "Obrolan yang disaring disimpan 3 hari, laporan yang belum disalin 30 hari. Semua isi Kotak terenkripsi " +
                            "seperti arsip pesan dan ikut terkunci oleh kunci aplikasi. Arsip pesan asli tidak terpengaruh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item { SectionHeader("Cek kelengkapan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        icon = Icons.Rounded.FileOpen,
                        title = "Impor Ekspor chat grup",
                        subtitle = "Di WhatsApp: grup → Ekspor chat → Tanpa media → bagikan ke MessageVault, lalu pilih \"Gabungkan ke percakapan\" grup ini. " +
                            "Pesan 48 jam terakhir dibandingkan; yang tidak tertangkap notifikasi ditandai \"dari impor\".",
                        onClick = { navigator.open(Routes.IMPORT) }
                    )
                }
            }

            item { SectionHeader("Privasi") }
            item {
                VaultCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.PrivacyTip, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "AI-nya kecil dan berjalan di HP ini, bukan layanan AI di internet. MessageVault tidak memiliki izin internet, " +
                                "jadi isi pesan, daftar unit, dan nama tidak dikirim ke server mana pun. Google Spreadsheet Base Control tetap data resmi; " +
                                "aplikasi ini hanya menyiapkan teks untuk ditempel di alat Base Control.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (confirmAllGroups) {
        ConfirmDialog(
            title = "Saring semua grup?",
            message = "Pesan dari semua grup WhatsApp yang diarsipkan aplikasi ini dibaca AI di HP ini untuk mencari laporan, termasuk grup keluarga " +
                "atau grup lain di luar pekerjaan. Grup yang tidak perlu bisa dimatikan satu per satu. Chat pribadi tidak pernah ikut.",
            confirmLabel = "Saring semua",
            onConfirm = {
                vm.setAllGroups(true)
                confirmAllGroups = false
            },
            onDismiss = { confirmAllGroups = false }
        )
    }
    if (confirmForget) {
        ConfirmDialog(
            title = "Lupakan semua pelajaran?",
            message = "AI kembali ke kemampuan bawaannya. Laporan yang sudah Anda tandai atau hapus tidak berubah.",
            confirmLabel = "Lupakan",
            destructive = true,
            onConfirm = {
                vm.forgetLesson(null)
                confirmForget = false
            },
            onDismiss = { confirmForget = false }
        )
    }
    releaseCandidate?.let { g ->
        ConfirmDialog(
            title = "Lepas grup \"${g.title}\"?",
            message = "Pesan grup ini tidak disaring lagi dan isi Kotak dari grup ini dihapus. Arsip pesannya tetap ada.",
            confirmLabel = "Lepas",
            onConfirm = {
                vm.setGroup(g, false)
                releaseCandidate = null
            },
            onDismiss = { releaseCandidate = null }
        )
    }
}

/** Menilai satu teks persis seperti pesan sungguhan, tanpa menyimpannya. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TryCard(result: BdResult?, onTry: (String) -> Unit, onClear: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val status = LocalStatusColors.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    VaultCard {
        Text(
            "Ketik atau tempel satu pesan untuk melihat cara AI membacanya. Teksnya tidak disimpan.",
            style = MaterialTheme.typography.bodySmall,
            color = muted
        )
        if (!BdBrain.available) {
            Text("⚠ Model AI tidak terbaca di HP ini; penyaring memakai aturan saja.", style = MaterialTheme.typography.bodySmall, color = status.warning)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                onClear()
            },
            label = { Text("Pesan") },
            placeholder = { Text("mis. DT 911 perdana RNI") },
            modifier = Modifier.fillMaxWidth().testTag("bd_try_text")
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                focus.clearFocus() // menutup papan ketik supaya hasilnya terlihat
                onTry(text)
            },
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().testTag("bd_try_run")
        ) { Text("Nilai pesan ini") }
        if (result == null) return@VaultCard
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (result.verdict) {
                BdVerdict.LAPORAN -> BdCategory.of(result.units, result.job, result.status).forEach {
                    Pill("Masuk tab ${it.label}", status.successContainer, status.onSuccessContainer)
                }
                BdVerdict.CEK -> Pill("Perlu cek", status.warningContainer, status.onWarningContainer)
                BdVerdict.OBROLAN -> Pill("Disaring: bukan laporan", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            }
            for (u in result.units) {
                Pill(if (result.verdict == BdVerdict.OBROLAN) u.code else "${u.code} · ${u.status.label}", MaterialTheme.colorScheme.surfaceVariant, muted)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Alasan: " + result.reasons.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted)
        for (flag in result.flags) Text("⚠ $flag", style = MaterialTheme.typography.bodySmall, color = status.warning)
    }
}

@Composable
private fun LessonsCard(lessons: List<BdLessonView>, onForget: (BdLessonView) -> Unit, onForgetAll: () -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    VaultCard(contentPadding = PaddingValues(6.dp)) {
        if (lessons.isEmpty()) {
            Text(
                "Belum ada. Setiap kali Anda mengetuk \"Bukan laporan\" atau \"Ini laporan\", pesannya disimpan di sini (terenkripsi) dan dipakai AI " +
                    "untuk menilai pesan yang mirip. Laporan yang jelas tertulis BD atau RFU tidak pernah hilang karena pelajaran ini.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp)
            )
            return@VaultCard
        }
        (if (all) lessons else lessons.take(5)).forEach { lesson ->
            SettingRow(
                icon = if (lesson.isReport) Icons.Rounded.Lightbulb else Icons.Rounded.Block,
                title = lesson.text.replace('\n', ' ').take(90),
                subtitle = (if (lesson.isReport) "Laporan" else "Bukan laporan") + " · ${Format.dateTime(lesson.createdAt)}"
            ) {
                IconButton(onClick = { onForget(lesson) }) { Icon(Icons.Rounded.Delete, contentDescription = "Lupakan pelajaran ini") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
            if (lessons.size > 5) TextButton(onClick = { all = !all }) { Text(if (all) "Ringkas" else "Lihat semua (${lessons.size})") }
            TextButton(onClick = onForgetAll) { Text("Lupakan semua") }
        }
    }
}

/** Kartu ringkas untuk Dashboard. */
@Composable
fun BdDashboardCard(box: BdBox, onOpen: () -> Unit) {
    val status = LocalStatusColors.current
    VaultCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Inventory, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (box.selectedGroups == 0) "Penyaring BD belum aktif" else "${box.pendingCount} belum disalin · ${box.checkCount} perlu cek",
                    style = MaterialTheme.typography.titleSmall
                )
                val counts = BdCategory.entries.mapNotNull { c -> box.counts[c]?.takeIf { it > 0 }?.let { "${c.label} $it" } }
                if (counts.isNotEmpty()) Text(counts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                Text(
                    when {
                        box.selectedGroups == 0 -> "Pilih grup laporan BD untuk mulai menyaring"
                        box.openUnits.isNotEmpty() -> "${box.openUnits.size} unit BD belum ada RFU · ${box.selectedGroups} grup disaring"
                        else -> "${box.selectedGroups} grup disaring · tidak ada BD terbuka"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (box.openUnits.isNotEmpty()) status.warning else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (box.checkCount > 0) Icon(Icons.Rounded.Warning, contentDescription = "Ada yang perlu cek", tint = status.warning)
        }
    }
}
