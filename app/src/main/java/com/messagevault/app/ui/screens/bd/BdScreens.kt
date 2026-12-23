package com.messagevault.app.ui.screens.bd

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.data.repo.BdBox
import com.messagevault.app.data.repo.BdGroupChoice
import com.messagevault.app.data.repo.BdItem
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
    val selectionMode by vm.selectionMode.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val expanded by vm.expandedCopied.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is BdEvent.Message -> snackbar.showSnackbar(event.text)
                is BdEvent.Copied -> {
                    val extra = if (event.adjusted > 0) " ${event.adjusted} disesuaikan (lihat keterangan di kartu)." else ""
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
        subtitle = "Disaring di HP · tanpa internet",
        topLevel = true,
        snackbarHostState = snackbar,
        actions = {
            IconButton(onClick = { navigator.open(Routes.BD_SETTINGS) }) {
                Icon(Icons.Rounded.Tune, contentDescription = "Pengaturan Penyaring BD")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            if (box.loaded && box.selectedGroups == 0) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.Groups,
                        title = "Pilih grup laporan BD",
                        message = "Penyaring hanya membaca grup WhatsApp yang Anda pilih. Chat pribadi dan grup lain tidak pernah disaring."
                    ) {
                        Button(onClick = { navigator.open(Routes.BD_SETTINGS) }, modifier = Modifier.testTag("bd_choose_groups")) {
                            Text("Pilih grup")
                        }
                    }
                }
                return@LazyColumn
            }

            item { SummaryCard(box, selectionMode, selected.size, vm, navigator) }

            items(box.suggestions, key = { "rule-${it.id}" }) { rule ->
                RuleSuggestionCard(rule, onAccept = { vm.acceptRule(rule) }, onDismiss = { vm.dismissRule(rule) })
            }

            if (box.loaded && box.groups.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.Inventory,
                        title = "Belum ada laporan",
                        message = "Laporan BD dari grup terpilih muncul di sini begitu notifikasinya masuk. Obrolan biasa ada di \"Disaring\"."
                    )
                }
            }

            for (group in box.groups) {
                shiftSection(group, selectionMode, selected, expanded, vm)
            }
        }
    }
}

@Composable
private fun SummaryCard(box: BdBox, selectionMode: Boolean, selectedCount: Int, vm: BdBoxViewModel, navigator: Navigator) {
    val status = LocalStatusColors.current
    Spacer(Modifier.height(4.dp))
    VaultCard {
        Text(
            "${box.pendingCount} laporan belum disalin · ${box.checkCount} perlu cek",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            "Format salinan sama dengan bagian 7.1: [JJ.MM, H/B/TTTT] Nama: teks. Teks asli di arsip tidak diubah.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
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
        } else {
            Button(
                onClick = vm::copyAll,
                enabled = box.pendingCount > 0,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("bd_copy_all")
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Salin semua (${box.pendingCount})", style = MaterialTheme.typography.titleSmall)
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
    vm: BdBoxViewModel
) {
    val key = "${group.date}-${group.shift}"
    item(key = "h-$key") { SectionHeader(shiftLabel(group.date, group.shift)) }
    if (group.check.isNotEmpty()) {
        item(key = "hc-$key") { SubHeader("Perlu cek (${group.check.size})", warning = true) }
        items(group.check, key = { "c-${it.id}" }) { item ->
            BdItemCard(item, selectionMode = false, selected = false, onToggle = {}) {
                CheckActions(item, vm)
            }
        }
    }
    if (group.pending.isNotEmpty()) {
        item(key = "hp-$key") { SubHeader("Belum disalin (${group.pending.size})") }
        items(group.pending, key = { "p-${it.id}" }) { item ->
            BdItemCard(item, selectionMode = selectionMode, selected = item.id in selected, onToggle = { vm.toggle(item.id) }) {
                TextButton(onClick = { vm.copyOne(item.id) }) { Text("Salin") }
                TextButton(onClick = { vm.setVerdict(item, BdItem.USER_BUKAN) }) { Text("Bukan laporan") }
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
                    if (item.userVerdict != null) TextButton(onClick = { vm.setVerdict(item, null) }) { Text("Kembalikan") }
                }
            }
        }
    }
}

@Composable
private fun CheckActions(item: BdItem, vm: BdBoxViewModel) {
    val suggestion = item.suggestedUnit
    if (item.effective == BdVerdict.LAPORAN && item.revokedUnconfirmed) {
        TextButton(onClick = { vm.keepRevoked(item) }) { Text("Tetap salin") }
        TextButton(onClick = { vm.setVerdict(item, BdItem.USER_BUKAN) }) { Text("Bukan laporan") }
        return
    }
    if (suggestion != null && item.units.isEmpty()) {
        TextButton(onClick = { vm.chooseSuggestedUnit(item) }) { Text("Pakai $suggestion") }
    }
    TextButton(onClick = { vm.setVerdict(item, BdItem.USER_LAPORAN) }, modifier = Modifier.testTag("bd_yes_${item.id}")) { Text("Ini laporan") }
    TextButton(onClick = { vm.setVerdict(item, BdItem.USER_BUKAN) }, modifier = Modifier.testTag("bd_no_${item.id}")) { Text("Bukan laporan") }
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
                    for (u in units) {
                        val (bg, fg) = statusColors(u.status)
                        Pill("${u.code} · ${u.status.label}", bg, fg)
                    }
                    if (units.isEmpty() && item.status != BdStatus.BELUM_TERTULIS) {
                        val (bg, fg) = statusColors(item.status)
                        Pill(item.status.label, bg, fg)
                    }
                    if (item.job != BdJob.BREAKDOWN) {
                        Pill(item.job.label, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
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
        if (times.isNotEmpty() && item.units.size <= 1) {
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
            if (item.userVerdict == BdItem.USER_BUKAN) Pill("Ditandai bukan laporan", MaterialTheme.colorScheme.surfaceVariant, muted)
            if (item.rule == 0) Pill("Aturan Anda", MaterialTheme.colorScheme.surfaceVariant, muted)
            item.copiedAt?.let { Pill("Disalin ${Format.time(it)}", status.successContainer, status.onSuccessContainer) }
        }
        Spacer(Modifier.height(6.dp))
        Text("Alasan: " + item.reasons.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted)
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
            Text(
                "Saran unit: $suggestion (laporan terakhir ${item.sender} di grup ini${item.suggestedAt?.let { ", ${Format.time(it)}" } ?: ""})" +
                    if (item.chosenUnit != null) " — dipakai" else " — tidak diisi otomatis",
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
    VaultScaffold(title = "Disaring", subtitle = "Obrolan dari grup terpilih · 3 hari terakhir", onBack = navigator::back) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item {
                Text(
                    "Pesan di bawah dianggap obrolan biasa dan tidak ikut disalin. Bila salah, ketuk \"Ini laporan\". " +
                        "Setiap koreksi dicatat; setelah 3 koreksi serupa dari pengirim yang sama, aplikasi menawarkan aturan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                )
            }
            val list = items
            if (list != null && list.isEmpty()) {
                item { EmptyState(Icons.Rounded.Block, "Belum ada yang disaring", "Obrolan dari grup terpilih akan tampil di sini.") }
            }
            items(list.orEmpty(), key = { it.id }) { item ->
                BdItemCard(item, selectionMode = false, selected = false, onToggle = {}) {
                    if (item.userVerdict == BdItem.USER_BUKAN) {
                        TextButton(onClick = { vm.setVerdict(item, null) }) { Text("Kembalikan") }
                    }
                    TextButton(onClick = { vm.setVerdict(item, BdItem.USER_LAPORAN) }) { Text("Ini laporan") }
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
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    var releaseCandidate by remember { mutableStateOf<BdGroupChoice?>(null) }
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
                    "Hanya pesan dari grup yang dipilih yang disaring. Chat pribadi dan grup lain tidak pernah disaring, " +
                        "ditampilkan di Kotak, atau dikirim ke mana pun. Grup muncul di sini setelah notifikasinya pernah diarsipkan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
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

            item { SectionHeader("Kata & kode unit tambahan") }
            item {
                var words by rememberSaveable(s.bdExtraProblemWords) { mutableStateOf(s.bdExtraProblemWords) }
                var prefixes by rememberSaveable(s.bdExtraUnitPrefixes) { mutableStateOf(s.bdExtraUnitPrefixes) }
                VaultCard {
                    Text(
                        "Bawaan sudah mengenali kata masalah (blong, bocor, mati, …) dan kode unit ADT, EX, EXHJP, DZ, D, DT, RB, LP, MH, ST, WT, FT, LV, MG, VB, CP, CT, GS, TL. " +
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

            item { SectionHeader("Aturan hasil belajar") }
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
                            "Penyaringan memakai aturan di HP ini (bukan AI di internet). MessageVault tidak memiliki izin internet, " +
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
