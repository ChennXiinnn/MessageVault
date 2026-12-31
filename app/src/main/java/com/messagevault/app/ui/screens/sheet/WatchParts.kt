package com.messagevault.app.ui.screens.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.EarlyEnd
import com.messagevault.app.core.sheet.EarlyFinding
import com.messagevault.app.core.sheet.EarlyForm
import com.messagevault.app.core.sheet.EarlyWait
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.LatestNews
import com.messagevault.app.core.sheet.SheetSource
import com.messagevault.app.core.sheet.Trust
import com.messagevault.app.core.sheet.WatchText
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.theme.BarlowPlate
import com.messagevault.app.ui.theme.LocalPanel

internal fun dots(clock: String): String = clock.replace(':', '.')

/** Pesan aslinya: grup mana, siapa yang mengirim, jam berapa, dan jalan ke sana. */
@Composable
internal fun Quote(q: ChatQuote, unit: String, count: Int, onOpenGroup: (ChatQuote) -> Unit, onAll: (() -> Unit)?, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null) {
    Column(modifier) {
        QuoteBox(q, maxLines = 12, onOpen = onOpen)
        Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelButton("Buka grup", { onOpenGroup(q) }, kind = ButtonKind.OUTLINE, icon = Icons.AutoMirrored.Outlined.OpenInNew, compact = true, modifier = Modifier.testTag("grup_$unit"))
            if (onOpen != null) PanelButton("Lihat di arsip", onOpen, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("arsip_$unit"))
            if (onAll != null) PanelButton(if (count > 1) "Semua chat ($count)" else "Semua chat", onAll, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("chat_$unit"))
        }
    }
}

@Composable
private fun QuoteBox(q: ChatQuote, maxLines: Int, bar: Boolean = false, onOpen: (() -> Unit)? = null) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(panel.raised).border(1.dp, panel.line, shape).then(if (bar) Modifier.drawBehind { drawRect(panel.accent, size = size.copy(width = 3.dp.toPx())) } else Modifier)
            .then(if (onOpen != null) Modifier.clickable(onClickLabel = "Buka pesannya", onClick = onOpen) else Modifier)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(q.group.ifEmpty { "Grup tidak tercatat" }, style = MaterialTheme.typography.labelLarge, color = panel.rfu.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(q.sender.ifEmpty { "Tanpa nama" } + if (q.at > 0) " · ${Format.clockDay(q.at)}" else "", style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            q.text.trim(), style = MaterialTheme.typography.bodyMedium, color = if (q.gone) panel.ink3 else panel.ink, textDecoration = if (q.gone) TextDecoration.LineThrough else null, maxLines = maxLines,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)
        )
    }
}

/** Kejadian pertama lalu kabar terakhirnya; yang pertama tidak pernah ditimpa. */
@Composable
internal fun Timeline(firstAt: String, first: String, latest: LatestNews, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    @Composable
    fun line(on: Boolean, at: String, what: String) = Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(5.dp)).background(if (on) panel.accent else panel.ink3).padding(4.dp))
        Spacer(Modifier.width(9.dp))
        Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = panel.ink2)) { append(at) }
            append("  $what")
        }, style = MaterialTheme.typography.bodyMedium, color = panel.ink)
    }
    Column(modifier) {
        line(false, "Awal $firstAt", first)
        line(true, "Terakhir ${Format.clockDay(latest.at)}", listOf(latest.place, latest.problem, latest.hm.takeIf { it.isNotEmpty() }?.let { "HM $it" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "))
    }
}

/** "Mengapa sistem menyimpulkan begini?": yang mendukung, yang berbeda, dan yang sebaiknya ditanyakan. */
@Composable
internal fun Reasons(f: Finding, startOpen: Boolean, modifier: Modifier = Modifier) {
    if (f.why.isEmpty) return
    val panel = LocalPanel.current
    var open by rememberSaveable(f.id) { mutableStateOf(startOpen) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = !open }.padding(vertical = 7.dp).testTag("kenapa_${f.unit}"), verticalAlignment = Alignment.CenterVertically) {
            Text("Mengapa begitu?", style = MaterialTheme.typography.labelLarge, color = panel.ink2)
            f.trust?.let { t ->
                Text(
                    t.label, style = MaterialTheme.typography.labelMedium, color = when (t) { Trust.HIGH -> panel.rfu.text; Trust.MID -> panel.check.text; Trust.LOW -> panel.ink2 },
                    modifier = Modifier.padding(start = 9.dp).border(1.dp, panel.line, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = if (open) "Tutup" else "Buka", tint = panel.ink3)
        }
        if (open) {
            @Composable
            fun lines(mark: String, tone: androidx.compose.ui.graphics.Color, list: List<String>) = list.forEach { t ->
                Row(Modifier.padding(bottom = 4.dp)) {
                    Text(mark, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = tone, modifier = Modifier.width(20.dp))
                    Text(t, style = MaterialTheme.typography.bodyMedium, color = panel.ink)
                }
            }
            lines("✓", panel.rfu.text, f.why.support)
            lines("≠", panel.continued.text, f.why.against)
            lines("?", panel.running.text, f.why.ask)
        }
    }
}

/** Angka di atas, sekaligus saringannya. */
@Composable
internal fun NumberTile(label: String, count: Int, on: Boolean, tone: androidx.compose.ui.graphics.Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.clip(shape).background(if (on) panel.accent.copy(alpha = if (panel.dark) 0.14f else 0.2f) else panel.card).border(1.dp, if (on) panel.accent else panel.line, shape)
            .drawBehind { drawRect(if (count > 0) tone else panel.line, size = size.copy(width = 3.dp.toPx())) }.selectable(on, role = Role.Tab, onClick = onClick).padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 8.dp)
    ) {
        Text(count.toString(), fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 27.sp, color = if (count > 0) panel.ink else panel.ink3)
        Text(label, style = MaterialTheme.typography.labelMedium, color = panel.ink2, maxLines = 2)
    }
}

/** Satu laporan yang masih menunggu info mekanik atau GL. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EarlyCard(
    e: EarlyFinding, source: SheetSource, busy: Boolean, now: Long, onOpenGroup: (ChatQuote) -> Unit, onAll: () -> Unit, onEdit: () -> Unit, onEnd: (EarlyEnd) -> Unit, onOpenRow: (String) -> Unit
) {
    val panel = LocalPanel.current
    val late = now - e.since > LATE_MS
    PanelCard(Modifier.padding(bottom = 10.dp).testTag("awal_${e.unit}")) {
        Column(Modifier.drawBehind { drawRect(panel.accent, size = size.copy(width = 3.dp.toPx())) }.padding(start = 16.dp, end = 14.dp, top = 13.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UnitPlate(e.unit)
                Spacer(Modifier.width(10.dp))
                StatusChip(panel.check, e.title)
            }
            Text(e.problem.ifEmpty { "Masalahnya belum ditulis" }, style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.padding(top = 9.dp))
            Text(listOf("${e.date.take(5)} ${dots(e.start)}", e.place, e.hm.takeIf { it.isNotEmpty() }?.let { "HM $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            Text(
                buildString {
                    append("Menunggu ${WatchText.waited(now - e.since)}")
                    if (late) append(", sudah terlalu lama")
                    if (e.asked.isNotEmpty()) append(". Sudah ditanyakan ke ${e.asked}")
                    append('.')
                    if (e.note.isNotEmpty()) append(" ${e.note}")
                },
                style = MaterialTheme.typography.bodyMedium, color = if (late) panel.continued.text else panel.ink2, modifier = Modifier.padding(top = 5.dp)
            )
            e.latest?.let { Timeline("${e.date.take(5)} ${dots(e.start)}", listOf(e.place, e.problem).filter { t -> t.isNotEmpty() }.joinToString(" · "), it, Modifier.padding(top = 5.dp)) }
            e.quote?.let { Quote(it, e.unit, 0, onOpenGroup, onAll, Modifier.padding(top = 9.dp)) }
            e.row?.let { r ->
                Text("Ternyata sudah ada di sheet baris ${r.row}: ${r.date.take(5)} ${dots(r.start)}, ${r.status}, ${r.problem}", style = MaterialTheme.typography.bodyMedium, color = panel.rfu.text, modifier = Modifier.padding(top = 9.dp))
            }
            FlowRow(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (e.row != null) PanelButton("Selesai, sudah ada di sheet", { onEnd(EarlyEnd.KNOWN) }, compact = true, enabled = !busy, modifier = Modifier.testTag("putus_${e.unit}_KNOWN"))
                PanelButton("Konfirmasi BD", { onEnd(EarlyEnd.BD) }, kind = if (e.row == null) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("putus_${e.unit}_BD"))
                PanelButton("Ubah", onEdit, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("ubah_${e.unit}"))
                PanelButton("Unit aman", { onEnd(EarlyEnd.FINE) }, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("putus_${e.unit}_FINE"))
                PanelButton("Bukan BD", { onEnd(EarlyEnd.NOT_BD) }, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("putus_${e.unit}_NOT_BD"))
                e.row?.let { r -> source.takeUnless { it.pasted }?.link(source.letter + r.row, r.tab)?.let { link -> PanelButton("Buka baris ${r.row}", { onOpenRow(link) }, kind = ButtonKind.QUIET, compact = true) } }
            }
        }
    }
}

/** Sesudah selama ini tanpa kabar, temuan awalnya ditandai. */
private const val LATE_MS = 4 * 3_600_000L

/** Apa yang ditunggu, siapa yang ditanya, dan kapan diingatkan. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EarlySheet(unit: String, problem: String, start: EarlyForm, onSave: (EarlyForm) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    var wait by rememberSaveable { mutableStateOf(start.wait) }
    var asked by rememberSaveable { mutableStateOf(start.asked) }
    var note by rememberSaveable { mutableStateOf(start.note) }
    var remind by rememberSaveable { mutableIntStateOf(start.remind) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 18.dp, end = 18.dp, bottom = 24.dp).testTag("form_awal"), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Column {
                Text("$unit belum bisa diinput", style = MaterialTheme.typography.titleLarge, color = panel.ink)
                Text(problem.ifEmpty { "Masalahnya belum ditulis" } + ". Tidak dihitung BD dan tidak masuk Rekap sampai Anda memutuskan.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
            }
            WaitFields(wait, { wait = it }, asked, { asked = it }, note, { note = it }, remind) { remind = it }
            PanelButton("Simpan", { onSave(EarlyForm(wait, asked, note, remind)) }, modifier = Modifier.fillMaxWidth().testTag("awal_simpan"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaitFields(wait: EarlyWait, onWait: (EarlyWait) -> Unit, asked: String, onAsked: (String) -> Unit, note: String, onNote: (String) -> Unit, remind: Int, onRemind: (Int) -> Unit) {
    val panel = LocalPanel.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (w in EarlyWait.entries) Option(w.label, w == wait, "tunggu_${w.name}") { onWait(w) }
    }
    OutlinedTextField(asked, { onAsked(it.take(80)) }, label = { Text("Siapa yang ditanya (boleh kosong)") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth().testTag("awal_tanya"))
    OutlinedTextField(note, { onNote(it.take(300)) }, label = { Text("Catatan (boleh kosong)") }, maxLines = 3, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth().testTag("awal_catatan"))
    Column {
        Text("Ingatkan tiap", style = MaterialTheme.typography.labelMedium, color = panel.ink2, modifier = Modifier.padding(bottom = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) { for ((m, name) in EarlyForm.REMIND) Option(name, m == remind, "ingat_$m") { onRemind(m) } }
    }
}

@Composable
private fun Option(label: String, on: Boolean, tag: String, onClick: () -> Unit) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(10.dp)
    Text(
        label, style = MaterialTheme.typography.labelLarge, color = if (on) panel.background else panel.ink,
        modifier = Modifier.clip(shape).background(if (on) panel.ink else panel.raised).border(1.dp, if (on) panel.ink else panel.line, shape).selectable(on, role = Role.RadioButton, onClick = onClick).testTag(tag).padding(horizontal = 13.dp, vertical = 11.dp)
    )
}

/** Jam BD-nya: sudah terisi jam kejadian aslinya, diubah hanya bila mekanik menyebut jam lain. */
@Composable
internal fun StartDialog(e: EarlyFinding, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var start by rememberSaveable { mutableStateOf(dots(e.start)) }
    val clean = start.trim().replace('.', ':').replace(',', ':')
    val valid = Regex("([01]?\\d|2[0-3]):[0-5]\\d").matches(clean)
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("${e.unit} jadi BD") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("BD mulai dari jam kejadiannya. Ubah hanya bila mekanik menyebut jam lain.")
                OutlinedTextField(start, { start = it.take(5) }, label = { Text("BD mulai") }, singleLine = true, isError = !valid, supportingText = if (valid) null else { { Text("Contoh 9.55") } }, modifier = Modifier.fillMaxWidth().testTag("awal_jam"))
            }
        },
        confirmButton = { PanelButton("Jadikan BD", { onSave(if (clean == e.start) "" else clean) }, compact = true, enabled = valid, modifier = Modifier.testTag("awal_jadi_bd")) },
        dismissButton = { PanelButton("Batal", onDismiss, kind = ButtonKind.QUIET, compact = true) }
    )
}

/** Kabar lewat radio atau telepon, yang tidak ada pesannya di grup. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WriteEarlySheet(busy: Boolean, error: String?, onSave: (String, String, String, String, EarlyForm) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    var unit by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf("") }
    var place by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(Format.time(System.currentTimeMillis())) }
    var wait by rememberSaveable { mutableStateOf(EarlyWait.EARLY) }
    var asked by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var remind by rememberSaveable { mutableIntStateOf(60) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 18.dp, end = 18.dp, bottom = 24.dp).testTag("tulis_awal"), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Column {
                Text("Tulis temuan awal", style = MaterialTheme.typography.titleLarge, color = panel.ink)
                Text("Untuk kabar lewat radio atau telepon. Belum dihitung BD sampai Anda konfirmasi.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(unit, { unit = it.take(24) }, label = { Text("Unit") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false), modifier = Modifier.weight(1.5f).testTag("tulis_unit"))
                OutlinedTextField(start, { start = it.take(5) }, label = { Text("Jam") }, singleLine = true, modifier = Modifier.weight(1f).testTag("tulis_jam"))
            }
            OutlinedTextField(problem, { problem = it.take(300) }, label = { Text("Temuannya") }, maxLines = 3, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth().testTag("tulis_masalah"))
            OutlinedTextField(place, { place = it.take(60) }, label = { Text("Lokasi (boleh kosong)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("tulis_lokasi"))
            WaitFields(wait, { wait = it }, asked, { asked = it }, note, { note = it }, remind) { remind = it }
            if (error != null) Text(error, style = MaterialTheme.typography.bodyMedium, color = panel.bd.text, modifier = Modifier.testTag("tulis_galat"))
            PanelButton(
                if (busy) "Menyimpan…" else "Simpan", { onSave(unitCode(unit), problem, place, start.trim().replace('.', ':'), EarlyForm(wait, asked, note, remind)) }, enabled = !busy && unit.isNotBlank() && problem.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("tulis_simpan")
            )
        }
    }
}

/** "dt 940" dan "dt940" menjadi "DT-940". */
internal fun unitCode(typed: String): String = typed.trim().uppercase().replace(Regex("^([A-Z-]*[A-Z])[\\s-]*(\\d+)$"), "$1-$2")

/** Semua pesan grup untuk satu unit, dari semua grup, urut waktu. */
data class ChatView(val unit: String, val list: List<ChatQuote>? = null, val error: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatSheet(view: ChatView, onOpenGroup: (ChatQuote) -> Unit, onArchive: (ChatQuote) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    var group by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 8.dp)) {
            Text("Chat asli ${view.unit}", style = MaterialTheme.typography.titleLarge, color = panel.ink)
            Text("Yang bergaris kuning dipakai di laporan ini. Hanya pesan yang menyebut unit ini, 14 hari terakhir.", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
        val list = view.list
        if (list == null) {
            Text(view.error ?: "Memuat…", style = MaterialTheme.typography.bodyLarge, color = panel.ink2, modifier = Modifier.padding(horizontal = 18.dp, vertical = 24.dp))
            return@ModalBottomSheet
        }
        val groups = list.map { it.group }.distinct()
        LazyColumn(Modifier.testTag("daftar_chat"), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (groups.size > 1) item(key = "grup") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Option("Semua grup", group.isEmpty(), "chat_semua") { group = "" }
                    for (g in groups) Option(g.ifEmpty { "Tanpa nama" }, g == group, "chat_grup_$g") { group = g }
                }
            }
            val shown = list.filter { group.isEmpty() || it.group == group }
            if (shown.isEmpty()) item(key = "kosong") { Text("Tidak ada pesannya lagi.", style = MaterialTheme.typography.bodyLarge, color = panel.ink2) }
            items(shown.withIndex().toList(), key = { (i, q) -> q.id.ifEmpty { "$i" } }) { (_, q) ->
                Column {
                    QuoteBox(q, maxLines = 40, bar = q.used)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PanelButton("Buka grup", { onOpenGroup(q) }, kind = ButtonKind.QUIET, compact = true)
                        PanelButton("Lihat di arsip HP ini", { onArchive(q) }, kind = ButtonKind.QUIET, compact = true)
                    }
                }
            }
        }
    }
}
