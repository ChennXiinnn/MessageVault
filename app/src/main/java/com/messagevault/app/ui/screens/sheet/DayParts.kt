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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.ArchiveLine
import com.messagevault.app.core.sheet.AskQuestion
import com.messagevault.app.core.sheet.AskedMessage
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.DroppedMessage
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.Found
import com.messagevault.app.core.sheet.GroupReport
import com.messagevault.app.core.sheet.Proof
import com.messagevault.app.core.sheet.ReadyFilter
import com.messagevault.app.core.sheet.ReadyNews
import com.messagevault.app.core.sheet.ReadyRow
import com.messagevault.app.core.sheet.ReportFilter
import com.messagevault.app.core.sheet.SheetDate
import com.messagevault.app.core.sheet.SheetSource
import com.messagevault.app.core.sheet.SheetSpot
import com.messagevault.app.core.sheet.UnitDown
import com.messagevault.app.core.sheet.UnitMistake
import com.messagevault.app.core.sheet.UnitSource
import com.messagevault.app.core.sheet.UnitUpdate
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.FilterPill
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.theme.LocalPanel

/** Yang bisa dibuka dari tiap bagian Cek laporan. */
internal class DayActions(
    /** Pesan itu di arsip HP ini; bila tidak ada, semua chat unitnya. */
    val openQuote: (ChatQuote, String, String?) -> Unit, val openLine: (ArchiveLine) -> Unit, val openGroup: (ChatQuote) -> Unit,
    /** Semua chat satu unit, dari semua grup. */
    val allChat: (String, String?) -> Unit, val openLink: (String) -> Unit,
    /** Semua temuan satu unit. */
    val showUnit: (String) -> Unit, val find: (String) -> Unit
)

/** Satu pesan grup: grup mana, siapa, jam berapa, dan bunyinya. Diketuk membuka pesan itu di arsip HP ini. */
@Composable
internal fun ChatLineBox(q: ChatQuote, onOpen: () -> Unit, modifier: Modifier = Modifier, label: String? = null, more: Int = 0) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(panel.raised).border(1.dp, panel.line, shape).clickable(onClickLabel = "Buka pesannya", onClick = onOpen).padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, color = panel.ink3, modifier = Modifier.padding(bottom = 2.dp))
            Text(q.group.ifEmpty { "Grup tidak tercatat" }, style = MaterialTheme.typography.labelLarge, color = panel.rfu.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(q.sender.ifEmpty { "Tanpa nama" } + if (q.at > 0) " · ${Format.clockDay(q.at)}" else "", style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(q.text.replace(Regex("\\s*\\n\\s*"), " / ").trim(), style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            if (more > 0) Text("dan $more pesan lain", style = MaterialTheme.typography.labelMedium, color = panel.ink3, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
    }
}

/** Kartu ringkas dengan garis warna di kirinya. */
@Composable
internal fun StripCard(line: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) = PanelCard(modifier.padding(bottom = 10.dp)) {
    Column(Modifier.fillMaxWidth().drawBehind { drawRect(line, size = size.copy(width = 3.dp.toPx())) }.padding(start = 16.dp, end = 13.dp, top = 12.dp, bottom = 10.dp)) { content() }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier, color: Color = LocalPanel.current.ink2) = Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)

@Composable
private fun StateChip(status: String) {
    val panel = LocalPanel.current
    val known = BdStatus.entries.firstOrNull { it.name == status }
    if (known != null) StatusChip(panel.tone(BdJob.BREAKDOWN, known), status) else if (status.isNotEmpty()) StatusChip(panel.running, status)
}

/** Bagian yang bisa dilipat, dengan jumlahnya. */
@Composable
internal fun Fold(title: String, count: Int?, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onToggle).padding(horizontal = 4.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title + (count?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.weight(1f))
        Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = if (open) "Tutup" else "Buka", tint = panel.ink3)
    }
}

// ------------------------------------------------------------------ memilih tanggal

/** Tanggal terbaru di sheet dan kemarinnya disebut namanya; tanggal yang lebih lama ada di daftarnya. */
@Composable
internal fun DayPills(days: List<Pair<String, Int>>, current: String, newest: String, onPick: (String) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    val yesterday = SheetDate.plus(newest, -1)
    val shown = days.take(4).let { l -> if (current.isEmpty() || l.any { it.first == current }) l else l + (current to (days.firstOrNull { it.first == current }?.second ?: 0)) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((d, n) in shown) FilterPill(d.take(5) + if (d == newest) " terbaru" else if (d == yesterday) " kemarin" else "", n, d == current, { onPick(d) }, Modifier.testTag("tgl_${d.take(5)}"))
        if (days.size > 4) FilterPill("Tanggal lain", null, false, { all = true }, Modifier.testTag("tgl_lain"))
    }
    if (all) DayList(days, current, { onPick(it); all = false }) { all = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayList(days: List<Pair<String, Int>>, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        LazyColumn(Modifier.testTag("daftar_tanggal"), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp)) {
            items(days, key = { it.first }) { (d, n) ->
                Row(Modifier.fillMaxWidth().clickable { onPick(d) }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${SheetDate.day(d)} $d", style = MaterialTheme.typography.bodyLarge, color = panel.ink, fontWeight = if (d == current) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                    Text("$n", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                }
                HorizontalDivider(color = panel.line)
            }
        }
    }
}

// ------------------------------------------------------------------ RFU

/** Baris RFU per tanggal dengan pesan grup yang mengatakannya, supaya tiap RFU bisa diperiksa sebelum dipercaya. */
internal fun LazyListScope.readyTab(
    v: ReadyView, findings: List<Finding>, filter: ReadyFilter, onFilter: (ReadyFilter) -> Unit, busy: Set<String>, act: DayActions, onDate: (String) -> Unit, onDecide: (ReadyRow, Int) -> Unit, onNotReport: (String) -> Unit
) {
    val d = v.day
    if (d == null) {
        item(key = "rfu-muat") { Loading(v.error) }
        return
    }
    val work = d.rows.filter { !it.routine }
    val chat = work.count { it.proof != Proof.NONE }
    val here = work.count { it.proof == Proof.NONE && it.id in v.here }
    item(key = "rfu-atas") {
        Column {
            DayPills(d.days, v.wanted ?: d.date, d.newest, onDate)
            Note(
                if (v.error != null) v.error else if (v.loading) "Memuat…" else buildString {
                    append("${work.size} RFU BD dan ban, $chat ada pesannya di grup")
                    if (here > 0) append(", $here hanya di arsip HP ini")
                    (work.size - chat - here).takeIf { it > 0 }?.let { append(", $it tidak ada (bisa jadi lewat radio atau kertas)") }
                    append('.')
                },
                Modifier.padding(start = 2.dp, top = 11.dp, bottom = 4.dp).testTag("rfu_ringkas")
            )
        }
    }
    val waiting = d.waitingUnits
    if (waiting.isNotEmpty()) {
        item(key = "rfu-belum") {
            Column {
                SectionHeader("Ready di grup, belum ada baris RFU-nya (${waiting.size})")
                Text("Barisnya masih BD, belum ditulis, atau pesannya bukan laporan.", style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
            }
        }
        items(waiting, key = { "rfu-belum-${it.first}" }) { (unit, news) -> WaitingCard(unit, news, findings.firstOrNull { it.unit == unit && (it.notClosed || it.kind == FindingKind.UNSURE || it.kind == FindingKind.NOT_ENTERED && it.status == "RFU") }, busy, act, onNotReport) }
    }
    item(key = "rfu-saring") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in ReadyFilter.entries) {
                val n = d.rows.count { f.shows(it, it.id in v.here) }
                if (n > 0 || f == filter) FilterPill(f.label, n, f == filter, { onFilter(f) }, Modifier.testTag("rfu_${f.name}"))
            }
        }
    }
    val shown = d.rows.filter { filter.shows(it, it.id in v.here) }
    if (shown.isEmpty()) item(key = "rfu-kosong") { Note("Tidak ada di bagian ini.", Modifier.padding(horizontal = 2.dp, vertical = 16.dp)) }
    items(shown, key = { "rfu-${it.id}-${it.row}" }) { r -> ReadyCard(r, v.here[r.id].orEmpty(), d.spot, r.id in busy, act, { onDecide(r, it) }, onNotReport) }
}

@Composable
private fun Loading(error: String?) = Note(error ?: "Memuat…", Modifier.padding(horizontal = 2.dp, vertical = 22.dp).testTag("bagian_muat"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaitingCard(unit: String, news: List<ReadyNews>, found: Finding?, busy: Set<String>, act: DayActions, onNotReport: (String) -> Unit) {
    val panel = LocalPanel.current
    StripCard(panel.continued.lamp, Modifier.testTag("siap_$unit")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(unit.ifEmpty { "UNIT ?" })
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    news.any { it.asked } -> "menunggu jawaban Anda di Putuskan"
                    found?.row != null -> "baris ${found.row.row} masih ${found.row.status}"
                    found?.kind == FindingKind.NOT_ENTERED -> "belum diinput sama sekali"
                    else -> "belum ada barisnya"
                },
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2
            )
        }
        for (n in news.take(3)) ChatLineBox(n.quote, { act.openQuote(n.quote, unit, found?.report?.no) }, Modifier.padding(top = 9.dp).testTag("siap_pesan_$unit"))
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (found != null) PanelButton("Bereskan", { act.showUnit(unit) }, compact = true, modifier = Modifier.testTag("siap_beres_$unit"))
            PanelButton("Buka grup", { act.openGroup(news[0].quote) }, kind = ButtonKind.OUTLINE, icon = Icons.AutoMirrored.Outlined.OpenInNew, compact = true, modifier = Modifier.testTag("siap_grup_$unit"))
            news[0].quote.id.takeIf { it.isNotEmpty() }?.let { id -> PanelButton("Bukan laporan", { onNotReport(id) }, kind = ButtonKind.QUIET, compact = true, enabled = id !in busy, modifier = Modifier.testTag("siap_bukan_$unit")) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadyCard(r: ReadyRow, here: List<ArchiveLine>, spot: SheetSpot, busy: Boolean, act: DayActions, onDecide: (Int) -> Unit, onNotReport: (String) -> Unit) {
    val panel = LocalPanel.current
    val tone = when {
        r.decided < 0 -> panel.bd
        r.decided > 0 || r.proof == Proof.MATCH || r.proof == Proof.LATER -> panel.rfu
        r.proof == Proof.OFF -> panel.continued
        else -> panel.running
    }
    StripCard(tone.lamp, Modifier.testTag("rfu_${r.unit}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(r.unit)
            Spacer(Modifier.width(10.dp))
            StatusChip(tone, if (r.decided > 0) "sudah Anda pastikan" else if (r.decided < 0) "Anda nyatakan belum Ready" else if (r.proof == Proof.NONE && here.isNotEmpty()) "ada di arsip HP ini" else r.proof.label)
        }
        Text(r.problem.ifEmpty { "Problem belum ditulis" }, style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.padding(top = 8.dp))
        Text(r.line + if (spot.pasted) "" else " · baris ${r.row}", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        val first = r.quotes.firstOrNull()
        if (r.proof == Proof.OFF && first != null && r.decided == 0) Note("Di grup ${Format.time(first.at)}, di sheet RFU ${dots(r.stop)}. Baca pesannya, lalu pilih.", Modifier.padding(top = 6.dp))
        r.quotes.take(2).forEachIndexed { i, q -> ChatLineBox(q, { act.openQuote(q, r.unit, r.report) }, Modifier.padding(top = 9.dp).testTag("rfu_pesan_${r.unit}"), more = if (i == 1 && r.messages > 2) r.messages - 2 else 0) }
        here.forEachIndexed { i, l -> ChatLineBox(l.quote, { act.openLine(l) }, Modifier.padding(top = 9.dp).testTag("rfu_arsip_${r.unit}"), label = if (i == 0) "Hanya ada di arsip HP ini, tidak dikirim ke website" else null) }
        if (first == null && here.isEmpty()) Note("Tidak ada pesan Ready di grup yang dibaca HP ini.", Modifier.padding(top = 7.dp), panel.ink3)
        FlowRow(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (r.decided != 0) PanelButton("Urungkan", { onDecide(0) }, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("rfu_urung_${r.unit}"))
            else {
                PanelButton("Benar Ready", { onDecide(1) }, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("rfu_benar_${r.unit}"))
                PanelButton("Belum Ready", { onDecide(-1) }, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("rfu_belum_${r.unit}"))
            }
            val source = first ?: here.firstOrNull()?.quote
            if (source != null) PanelButton("Buka grup", { act.openGroup(source) }, kind = ButtonKind.QUIET, icon = Icons.AutoMirrored.Outlined.OpenInNew, compact = true, modifier = Modifier.testTag("rfu_grup_${r.unit}"))
            else PanelButton("Cari chat ${r.unit}", { act.find(r.unit) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("rfu_cari_${r.unit}"))
            if (r.decided == 0) first?.id?.takeIf { it.isNotEmpty() }?.let { id -> PanelButton("Pesannya bukan laporan", { onNotReport(id) }, kind = ButtonKind.QUIET, compact = true, enabled = !busy) }
            spot.link(r.row)?.let { link -> PanelButton("Buka baris ${r.row}", { act.openLink(link) }, kind = ButtonKind.QUIET, compact = true) }
        }
    }
}

// ------------------------------------------------------------------ UPDATE UNIT

/** Isi laporan UPDATE UNIT sebelum dikirim, dan unit yang akan keliru terbaca. */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.updateTab(
    u: UnitUpdate?, source: SheetSource, file: UnitSource?, readAt: Long, wanted: String?, onReport: (String) -> Unit, folded: Set<String>, onFold: (String) -> Unit, act: DayActions, onCopy: (String) -> Unit, onFix: (UnitMistake) -> Unit, old: String
) {
    if (u == null) {
        item(key = "uu-lama") { Loading(old) }
        return
    }
    val report = wanted ?: u.reports.firstOrNull()?.key.orEmpty()
    item(key = "uu-atas") {
        val panel = LocalPanel.current
        Column(Modifier.padding(top = 12.dp)) {
            Text("UPDATE UNIT ${u.date.take(5)}", style = MaterialTheme.typography.titleLarge, color = panel.ink)
            Note("Isi laporan itu bila halamannya disegarkan sekarang, dihitung dari sheet yang terbaca ${Format.clockDay(readAt)}. Yang dibaca hanya TANGGAL ${u.date}.")
            FlowRow(Modifier.padding(top = 11.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("Salin daftar BD", { onCopy(u.text(report, Format.time(System.currentTimeMillis()))) }, icon = Icons.Outlined.ContentCopy, compact = true, modifier = Modifier.testTag("uu_salin"))
                file?.link?.takeIf { it.isNotEmpty() }?.let { link -> PanelButton("Buka UPDATE UNIT", { act.openLink(link) }, kind = ButtonKind.OUTLINE, compact = true) }
            }
            if (u.ahead.isNotEmpty()) Note(
                "TANGGAL ${u.ahead.joinToString(", ") { "${it.date} di baris ${it.row} (${it.unit})" }} lebih maju dari hari ini. Selama itu belum dibetulkan, UPDATE UNIT hanya membaca tanggal itu dan unit lain terbaca RFU.",
                Modifier.padding(top = 8.dp), panel.bd.text
            )
        }
    }
    if (u.mistakes.isEmpty()) item(key = "uu-beres") { Note("Laporannya sudah sesuai: tidak ada unit yang akan keliru terbaca menurut chat grup dan sheet.", Modifier.padding(horizontal = 2.dp, vertical = 12.dp).testTag("uu_beres"), LocalPanel.current.rfu.text) }
    else {
        item(key = "uu-keliru") {
            Column {
                SectionHeader("Akan keliru terbaca (${u.mistakes.size})")
                Text("Bereskan dulu di sheet Base Control, lalu segarkan UPDATE UNIT.", style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
            }
        }
        items(u.mistakes, key = { "uu-k-${it.finding}" }) { m ->
            val panel = LocalPanel.current
            PanelCard(Modifier.padding(bottom = 8.dp).testTag("uu_keliru_${m.unit}"), onClick = { onFix(m) }) {
                Row(Modifier.padding(horizontal = 13.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    UnitPlate(m.unit, fontSize = 16.sp)
                    Text(m.text, style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.weight(1f).padding(horizontal = 11.dp))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Bereskan", tint = panel.ink3)
                }
            }
        }
    }
    val shown = u.shown
    if (shown.isNotEmpty()) item(key = "uu-laporan") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in shown) FilterPill(r.label, u.down.count { it.report == r.key }, r.key == report, { onReport(r.key) }, Modifier.testTag("uu_lap_${r.key}"))
        }
    } else if (file != null && (file.oldBridge || file.error.isNotEmpty())) item(key = "uu-file") {
        Note(if (file.error.isNotEmpty()) "File UPDATE UNIT belum terbaca: ${file.error}." else "Unit STANDBY dan pembagian laporannya belum terbaca. Perbarui kode jembatannya sekali dari komputer: website, menu Cek laporan, Pengaturan.", Modifier.padding(top = 10.dp), LocalPanel.current.continued.text)
    }
    val groups = u.groups(report)
    if (groups.isEmpty()) item(key = "uu-kosong") { Note("Tidak ada unit BD di laporan ini.", Modifier.padding(horizontal = 2.dp, vertical = 16.dp)) }
    for ((name, list) in groups) {
        // Yang sudah lebih dari seminggu jarang berubah, jadi dilipat dulu.
        val open = (name in folded) == name.startsWith("Lebih")
        item(key = "uu-g-$name") { Fold(name, list.size, open, { onFold(name) }, Modifier.padding(top = 8.dp)) }
        if (open) items(list, key = { "uu-${it.unit}" }) { x -> DownRow(x, u, source, act) }
    }
}

@Composable
private fun DownRow(x: UnitDown, u: UnitUpdate, source: SheetSource, act: DayActions) {
    val panel = LocalPanel.current
    PanelCard(Modifier.padding(bottom = 7.dp).testTag("uu_${x.unit}"), onClick = { act.find(x.unit) }) {
        Row(Modifier.padding(start = 13.dp, end = 5.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(x.unit, fontSize = 16.sp)
            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(x.problem.ifEmpty { "Problem belum ditulis" }, style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(x.line, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            }
            x.open.firstOrNull()?.let { row -> source.link(row, u.tab, u.gone)?.let { link -> PanelButton("baris $row", { act.openLink(link) }, kind = ButtonKind.QUIET, compact = true) } }
        }
    }
}

// ------------------------------------------------------------------ pesan yang belum pasti

/** Satu pesan yang belum masuk ke mana pun sampai dijawab. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AskedCard(m: AskedMessage, busy: Boolean, act: DayActions, onAnswer: (AskQuestion, Map<*, *>) -> Unit, onUnit: (AskQuestion, String) -> Unit, onDrop: () -> Unit) {
    val panel = LocalPanel.current
    StripCard(panel.check.lamp, Modifier.testTag("tanya_${m.unit}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(m.unit.ifEmpty { "UNIT ?" })
            Spacer(Modifier.width(10.dp))
            StateChip(m.status)
        }
        ChatLineBox(m.quote, { act.openQuote(m.quote, m.unit, null) }, Modifier.padding(top = 9.dp))
        for (q in m.questions) {
            Text(q.text, style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.padding(top = 11.dp))
            if (q.note.isNotEmpty()) Text(q.note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                q.choices.forEachIndexed { i, c -> PanelButton(c.label, { onAnswer(q, c.answer) }, kind = if (i == 0) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("tanya_${m.unit}_$i")) }
            }
            if (q.asksUnit) {
                var unit by rememberSaveable(m.id, q.index) { mutableStateOf("") }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        unit, { unit = it.take(24) }, singleLine = true, placeholder = { Text(if (q.choices.isEmpty()) "Contoh DT 901" else "Unit lain") }, modifier = Modifier.weight(1f).testTag("tanya_${m.unit}_unit"),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (unit.isNotBlank()) onUnit(q, unit) })
                    )
                    Spacer(Modifier.width(8.dp))
                    PanelButton("Pakai", { onUnit(q, unit) }, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy && unit.isNotBlank(), modifier = Modifier.testTag("tanya_${m.unit}_pakai"))
                }
            }
        }
        PanelButton("Bukan laporan", onDrop, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.padding(top = 4.dp).testTag("tanya_${m.unit}_bukan"))
    }
}

// ------------------------------------------------------------------ semua laporan satu tanggal

internal fun LazyListScope.reportsTab(v: ReportsView, newest: String, source: SheetSource, filter: ReportFilter, onFilter: (ReportFilter) -> Unit, busy: Set<String>, act: DayActions, onDate: (String) -> Unit, onAgain: (DroppedMessage) -> Unit, dropped: Boolean, onDropped: () -> Unit) {
    val d = v.day
    if (d == null) {
        item(key = "sm-muat") { Loading(v.error) }
        return
    }
    item(key = "sm-atas") {
        Column {
            DayPills(d.days, v.wanted ?: d.date, newest, onDate)
            Note(if (v.error != null) v.error else if (v.loading) "Memuat…" else "${d.reports.size} laporan grup, ${d.reports.count { it.row > 0 }} sudah berpasangan dengan barisnya di sheet.", Modifier.padding(start = 2.dp, top = 11.dp).testTag("semua_ringkas"))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (f in ReportFilter.entries) {
                    val n = d.reports.count { f.shows(it) }
                    if (n > 0 || f == filter) FilterPill(f.label, n, f == filter, { onFilter(f) }, Modifier.testTag("semua_${f.name}"))
                }
            }
        }
    }
    val shown = d.reports.filter { filter.shows(it) }
    if (shown.isEmpty()) item(key = "sm-kosong") { Note(if (d.reports.isEmpty()) "Belum ada laporan di tanggal ini." else "Tidak ada di bagian ini.", Modifier.padding(horizontal = 2.dp, vertical = 14.dp)) }
    items(shown, key = { "sm-${it.no}" }) { r -> GroupReportCard(r, source.link(r.row, d.date, newest), act) }
    if (d.dropped.isNotEmpty()) {
        item(key = "sm-bukan") { Fold("Anda nyatakan bukan laporan", d.dropped.size, dropped, onDropped, Modifier.testTag("lipat_bukan")) }
        if (dropped) items(d.dropped, key = { "sm-b-${it.id}" }) { x ->
            StripCard(LocalPanel.current.running.lamp) {
                ChatLineBox(x.quote, { act.openQuote(x.quote, x.units.firstOrNull().orEmpty(), null) })
                PanelButton("Ternyata laporan, masukkan", { onAgain(x) }, kind = ButtonKind.OUTLINE, compact = true, enabled = x.id !in busy, modifier = Modifier.padding(top = 8.dp).testTag("masukkan_lagi"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupReportCard(r: GroupReport, link: String?, act: DayActions) {
    val panel = LocalPanel.current
    StripCard(if (r.row > 0) panel.rfu.lamp else if (r.notDown != null) panel.running.lamp else panel.bd.lamp, Modifier.testTag("lap_${r.unit}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(r.unit)
            Spacer(Modifier.width(9.dp))
            if (r.notDown != null) StatusChip(panel.running, r.notDown.label) else StateChip(r.status)
            Spacer(Modifier.weight(1f))
            if (r.row > 0 || r.notDown == null) Text(if (r.row > 0) "baris ${r.row}" else "belum di sheet", style = MaterialTheme.typography.labelLarge, color = if (r.row > 0) panel.rfu.text else panel.bd.text)
        }
        Text(r.problem.ifEmpty { "Masalahnya tidak ditulis" } + if (r.fromSheet) " (di sheet)" else "", style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.padding(top = 8.dp))
        if (r.line.isNotEmpty()) Text(r.line, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        ChatLineBox(r.quote, { act.openQuote(r.quote, r.unit, r.no) }, Modifier.padding(top = 9.dp), more = if (r.ready == null) r.messages - 1 else 0)
        r.ready?.let { q -> ChatLineBox(q, { act.openQuote(q, r.unit, r.no) }, Modifier.padding(top = 7.dp), more = r.messages - 2) }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            PanelButton("Semua chat", { act.allChat(r.unit, r.no) }, kind = ButtonKind.QUIET, compact = true)
            PanelButton("Riwayat ${r.unit}", { act.find(r.unit) }, kind = ButtonKind.QUIET, compact = true)
            if (link != null) PanelButton("Buka baris ${r.row}", { act.openLink(link) }, kind = ButtonKind.QUIET, compact = true)
        }
    }
}

// ------------------------------------------------------------------ hasil pencarian

/** Riwayat satu unit atau satu kata: baris sheet, pesan di website, dan pesan yang hanya ada di arsip HP ini, terbaru dulu. */
internal fun LazyListScope.searchResults(v: SearchView, source: SheetSource, act: DayActions) {
    val lines = (v.result?.found.orEmpty() + v.here.map { Found.InChat(it.quote, emptyList(), "", onlyHere = true) }).sortedByDescending { it.at }
    val chats = lines.count { it is Found.InChat }
    item(key = "cari-ringkas") {
        Note(
            when {
                v.loading && v.result == null -> "Mencari…"
                lines.isEmpty() -> v.error ?: "Tidak ada \"${v.query}\" di chat grup maupun di sheet."
                else -> "${v.result?.units?.joinToString(", ")?.ifEmpty { null } ?: "\"${v.query}\""}: $chats pesan grup dan ${lines.size - chats} baris sheet, terbaru di atas." + (if (v.result?.cut == true) " Yang lebih lama tidak ditampilkan." else "") + (v.error?.let { " $it" } ?: "")
            },
            Modifier.padding(start = 2.dp, top = 8.dp, bottom = 10.dp).testTag("cari_ringkas")
        )
    }
    val places = v.here.associateBy { it.quote }
    val one = v.result?.units?.size == 1
    var day = ""
    lines.forEachIndexed { i, x ->
        val d = if (x.at > 0) Format.dayHeader(x.at) else ""
        if (d != day && d.isNotEmpty()) item(key = "cari-h-$i") { Text(d, style = MaterialTheme.typography.labelLarge, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, top = 6.dp, bottom = 7.dp)) }
        day = d
        item(key = "cari-$i") {
            when (x) {
                is Found.InChat -> ChatLineBox(
                    x.quote, { places[x.quote]?.let(act.openLine) ?: act.openQuote(x.quote, x.units.firstOrNull().orEmpty(), null) }, Modifier.padding(bottom = 8.dp).testTag("cari_chat"),
                    label = if (x.onlyHere) "Hanya di arsip HP ini" else if (x.state == "bukan") "Dinyatakan bukan laporan" else if (x.state == "cek") "Menunggu jawaban Anda" else null
                )
                is Found.InSheet -> SheetHit(x, one, source, act)
            }
        }
    }
}

@Composable
private fun SheetHit(x: Found.InSheet, one: Boolean, source: SheetSource, act: DayActions) {
    val panel = LocalPanel.current
    val link = source.link(x.row, x.tab, x.gone)
    PanelCard(Modifier.padding(bottom = 8.dp).testTag("cari_sheet"), onClick = link?.let { l -> { act.openLink(l) } }) {
        Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!one) {
                    UnitPlate(x.unit, fontSize = 15.sp)
                    Spacer(Modifier.width(8.dp))
                }
                StateChip(x.status)
                Spacer(Modifier.weight(1f))
                Text("sheet " + source.name("baris ${x.row}", x.tab), style = MaterialTheme.typography.labelLarge, color = if (link != null) panel.accentText else panel.ink2)
            }
            Text(x.problem.ifEmpty { "Problem belum ditulis" }, style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.padding(top = 6.dp))
            Text(x.line, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
    }
}

/** Kotak kecil berwarna, dipakai sebagai penanda tanggal lama di kartu. */
@Composable
internal fun Tag(text: String) {
    val panel = LocalPanel.current
    Box(Modifier.clip(RoundedCornerShape(7.dp)).border(1.dp, panel.line, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) { Text(text, style = MaterialTheme.typography.labelMedium, color = panel.ink2) }
}
