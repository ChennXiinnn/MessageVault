package com.messagevault.app.ui.screens.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.core.sheet.SheetDay
import com.messagevault.app.core.sheet.SheetEntry
import com.messagevault.app.core.sheet.SheetField
import com.messagevault.app.core.sheet.SheetPick
import com.messagevault.app.core.sheet.SheetView
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.theme.LocalPanel

/**
 * Saringan seperti filter di sheet: daftar kolomnya, lalu isi satu kolom yang bisa dicentang. [field] null = daftar kolom. [entries] sudah melewati tab dan
 * pencarian, jadi yang ditawarkan hanya yang memang ada.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(field: SheetField?, entries: List<SheetEntry>, view: SheetView, now: Long, onField: (SheetField?) -> Unit, onView: ((SheetView) -> SheetView) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Row(Modifier.fillMaxWidth().padding(start = if (field == null) 18.dp else 6.dp, end = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (field != null) IconButton(onClick = { onField(null) }, modifier = Modifier.testTag("saring_kembali")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali ke daftar kolom") }
            Text(field?.title ?: "Saring dan kolom", style = MaterialTheme.typography.titleLarge, color = panel.ink, modifier = Modifier.weight(1f))
            PanelButton("Selesai", onDismiss, compact = true, modifier = Modifier.testTag("saring_selesai"))
        }
        if (field == null) Columns(view, onField, onView) else Values(field, entries, view, now, onView)
    }
}

@Composable
private fun Columns(view: SheetView, onField: (SheetField) -> Unit, onView: ((SheetView) -> SheetView) -> Unit) {
    val panel = LocalPanel.current
    LazyColumn(Modifier.testTag("saring_kolom"), contentPadding = PaddingValues(start = 18.dp, end = 10.dp, bottom = 28.dp)) {
        item { Text("Ketuk nama kolom untuk memilih isinya, seperti filter di sheet. Gambar mata menyembunyikan kolomnya.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(bottom = 8.dp, end = 8.dp)) }
        items(SheetField.entries, key = { it.key }) { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { onField(f) }.testTag("saring_kolom_${f.key}").padding(vertical = 10.dp)) {
                    Text(f.title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                    Text(view.summary(f), style = MaterialTheme.typography.bodySmall, color = if (f in view.picks) panel.accentText else panel.ink2, maxLines = 1)
                }
                // Unit selalu tampil: tanpa itu barisnya tidak bisa dikenali.
                if (f != SheetField.KIND && f != SheetField.UNIT) IconButton(onClick = { onView { v -> v.copy(hidden = if (f in v.hidden) v.hidden - f else v.hidden + f) } }, modifier = Modifier.testTag("saring_mata_${f.key}")) {
                    val on = view.shows(f)
                    Icon(if (on) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, contentDescription = (if (on) "Sembunyikan kolom " else "Tampilkan kolom ") + f.title, tint = if (on) panel.ink2 else panel.ink3)
                }
            }
            HorizontalDivider(color = panel.line)
        }
        item { PanelButton("Tampilkan semuanya lagi", { onView { SheetView(table = it.table) } }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.padding(top = 14.dp).testTag("saring_semula")) }
    }
}

@Composable
private fun Values(field: SheetField, entries: List<SheetEntry>, view: SheetView, now: Long, onView: ((SheetView) -> SheetView) -> Unit) {
    val panel = LocalPanel.current
    var query by remember(field) { mutableStateOf("") }
    val all = remember(field, entries, view, now) { view.values(entries, field, now) }
    val shown = remember(all, query) { SheetView.find(all, query) }
    if (all.size > 8 || query.isNotEmpty()) OutlinedTextField(
        query, { query = it }, singleLine = true, placeholder = { Text("Cari isi kolom ini") }, leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) }, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).testTag("saring_cari")
    )
    Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (query.isNotBlank()) PanelButton("Hanya ${shown.size} ini", { onView { it.pick(field, SheetPick(true, shown.map { v -> v.value }.toSet())) } }, kind = ButtonKind.OUTLINE, compact = true, enabled = shown.isNotEmpty(), modifier = Modifier.testTag("saring_hanya"))
        else {
            PanelButton("Pilih semua", { onView { it.pick(field, null) } }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("saring_semua"))
            PanelButton("Kosongkan", { onView { it.pick(field, SheetPick(true, emptySet())) } }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("saring_kosongkan"))
        }
    }
    LazyColumn(Modifier.testTag("saring_isi"), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp)) {
        items(shown, key = { it.value }) { v ->
            Row(
                Modifier.fillMaxWidth().toggleable(v.on, role = Role.Checkbox) { on -> onView { it.toggle(field, v.value, on, all.map { x -> x.value }) } }.testTag("saring_nilai_${v.value.ifEmpty { "kosong" }}").padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(v.on, onCheckedChange = null)
                Text(v.value.ifEmpty { "(kosong)" }, style = MaterialTheme.typography.bodyLarge, color = panel.ink, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                Text("${v.count}", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
            }
        }
        if (shown.isEmpty()) item { Text("Tidak ada.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(vertical = 16.dp)) }
    }
}

/** Tanggal yang ada di sheet. [onPick] null = ditutup tanpa memilih. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateSheet(vm: SheetBookViewModel, newest: String, asked: String?, onPick: (String?) -> Unit) {
    val panel = LocalPanel.current
    val days by vm.days.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = { onPick(null) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Text("Tanggal di sheet", style = MaterialTheme.typography.titleLarge, color = panel.ink, modifier = Modifier.padding(horizontal = 18.dp))
        Text("Yang tampil selalu tanggal terbaru yang dibuat di sheet, kecuali Anda memilih yang lain di sini.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
        LazyColumn(Modifier.testTag("lembar_tanggal_daftar"), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp)) {
            val list = listOf(newest to (days?.firstOrNull { it.first == newest }?.second ?: 0)) + days.orEmpty().filter { it.first != newest }
            items(list, key = { it.first }) { (date, count) ->
                val on = date == (asked ?: newest)
                Row(Modifier.fillMaxWidth().clickable { onPick(date) }.testTag("lembar_tanggal_$date").padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(withDayName(date), style = MaterialTheme.typography.bodyLarge, color = if (on) panel.accentText else panel.ink, modifier = Modifier.weight(1f))
                    Text((if (date == newest) "terbaru" else "") + (if (date == newest && count > 0) " · " else "") + if (count > 0) "$count baris" else "", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                }
                HorizontalDivider(color = panel.line)
            }
            if (days == null) item { Text("Mengambil tanggal lainnya…", style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(vertical = 14.dp)) }
        }
    }
}

/** Satu baris lengkap: ke-23 kolomnya urut seperti di sheet, termasuk yang kosong dan yang disembunyikan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntrySheet(e: SheetEntry, day: SheetDay, now: Long, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 28.dp).testTag("lembar_lengkap")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UnitPlate(e.unit.ifEmpty { "UNIT ?" })
                Spacer(Modifier.width(10.dp))
                StatusChip(panel.ofStatus(e.status), e.status)
                Spacer(Modifier.weight(1f))
                Text("Baris ${e.row}", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
            }
            Spacer(Modifier.padding(top = 8.dp))
            for (f in SheetField.columns) {
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Text(f.title, style = MaterialTheme.typography.labelMedium, color = panel.ink2, modifier = Modifier.width(126.dp).padding(top = 1.dp))
                    val text = if (f == SheetField.TOTAL) e.totalText(now) else if (f == SheetField.STATUS) e.status else e[f]
                    Text(text.ifEmpty { "–" } + if (f == SheetField.TOTAL && e.running) " (masih berjalan, dihitung di HP)" else "", style = MaterialTheme.typography.bodyMedium, color = if (text.isEmpty()) panel.ink3 else panel.ink, modifier = Modifier.weight(1f))
                }
                HorizontalDivider(color = panel.line)
            }
            day.source.takeUnless { it.pasted }?.link(day.source.letter + e.row)?.let { link ->
                PanelButton("Buka baris ${e.row} di Google Sheet", { onOpen(link) }, kind = ButtonKind.OUTLINE, modifier = Modifier.fillMaxWidth().padding(top = 14.dp).testTag("lembar_buka_baris"))
            }
        }
    }
}
