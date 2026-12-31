package com.messagevault.app.ui.screens.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messagevault.app.core.sheet.AskedMessage
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.SheetCopies
import com.messagevault.app.core.sheet.SheetDate
import com.messagevault.app.core.sheet.UnitBoard
import com.messagevault.app.core.sheet.UnitCase
import com.messagevault.app.core.sheet.UnitFilter
import com.messagevault.app.core.sheet.UnitGroup
import com.messagevault.app.core.sheet.UnitNow
import com.messagevault.app.core.sheet.UnitStatus
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.StatusTone

/** Yang bisa dilakukan dari daftar semua unit. */
internal class UnitActions(
    val check: SheetCheck, val copies: SheetCopies, val busy: Set<String>, val act: DayActions, val now: Long,
    /** Unit yang rinciannya sedang dibuka. */
    val opened: Set<String>, val onOpen: (String) -> Unit, val onCopy: (List<Finding>) -> Unit,
    /** Kartu temuan dan kartu pertanyaan yang sama dengan bagian lain, lengkap dengan tombol keputusannya. */
    val card: @Composable (Finding) -> Unit, val question: @Composable (AskedMessage) -> Unit
)

internal fun PanelColors.of(status: UnitStatus?): StatusTone = when (status) {
    UnitStatus.BD -> bd
    UnitStatus.CONTINUE -> continued
    UnitStatus.READY -> rfu
    UnitStatus.STANDBY -> running
    null -> check
}

private fun PanelColors.of(filter: UnitFilter): StatusTone = when (filter) {
    UnitFilter.NOT_ENTERED -> check
    UnitFilter.TO_CLOSE -> rfu
    UnitFilter.TO_DECIDE -> running
    UnitFilter.BD, UnitFilter.DOWN -> bd
    UnitFilter.CONTINUE -> continued
    UnitFilter.READY -> rfu
}

/** Sekian unit pertama tiap bagian; selebihnya dibuka dengan satu ketukan. */
private val UnitGroup.shown: Int
    get() = when (this) {
        UnitGroup.TODO -> 40
        UnitGroup.CONTINUE, UnitGroup.BD -> 30
        UnitGroup.OLD -> 12
        UnitGroup.READY -> 15
    }

/**
 * Semua unit di TANGGAL terbaru sheet dan sehari sebelumnya, satu baris satu unit: sekarang BD, CONTINUE, atau READY. Yang barisnya sudah ada di sheet
 * selalu berstatus seperti di sheet; kejadian dari grup yang belum ada barisnya disebut belum diinput, dengan baris yang tinggal disalin.
 */
internal fun LazyListScope.unitsTab(board: UnitBoard, filter: UnitFilter?, onFilter: (UnitFilter?) -> Unit, folds: Set<String>, onFold: (String) -> Unit, on: UnitActions, onSearch: () -> Unit, batches: @Composable () -> Unit) {
    item(key = "unit-cari") { SearchDoor(onSearch) }
    item(key = "unit-angka") { Counters(board, filter, onFilter) }
    if (filter != null) {
        val list = board.units.filter(filter::takes)
        item(key = "unit-saringan") {
            SectionHeader("${filter.label} (${list.size})") { PanelButton("Tampilkan semua", { onFilter(null) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("unit_semua")) }
        }
        if (filter == UnitFilter.NOT_ENTERED) item(key = "unit-borong") { batches() }
        if (list.isEmpty()) item(key = "unit-kosong") { Plain("Tidak ada.") }
        more("saring-${filter.name}", list, 40, folds, onFold, on)
        return
    }
    val groups = board.groups()
    if (groups.none { it.first == UnitGroup.TODO }) item(key = "unit-beres") {
        Column(Modifier.padding(horizontal = 2.dp, vertical = 14.dp).testTag("unit_beres")) {
            Text("Semua cocok dengan sheet", style = MaterialTheme.typography.titleMedium, color = LocalPanel.current.rfu.text)
            Text("Tidak ada yang belum diinput dan tidak ada yang tinggal di-RFU-kan.", style = MaterialTheme.typography.bodyMedium, color = LocalPanel.current.ink2, modifier = Modifier.padding(top = 2.dp))
        }
    }
    for ((group, list) in groups) {
        val key = "unit-${group.name}"
        // BD lama dibawa terus dari tanggal ke tanggal dan jarang berubah, jadi dilipat.
        if (group == UnitGroup.OLD) {
            item(key = "judul-$key") { Fold("${group.title}, dari tanggal sebelumnya", list.size, key in folds, { onFold(key) }, Modifier.padding(top = 10.dp).testTag("unit_lama")) }
            if (key in folds) more("isi-$key", list, group.shown, folds, onFold, on)
        } else {
            item(key = "judul-$key") {
                Column {
                    SectionHeader("${group.title} (${list.size})")
                    help(group, board.newest)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.ink2, modifier = Modifier.padding(start = 2.dp, bottom = 9.dp)) }
                }
            }
            more("isi-$key", list, group.shown, folds, onFold, on)
        }
    }
}

private fun help(group: UnitGroup, newest: String): String? = when (group) {
    UnitGroup.TODO -> "Belum diinput, tinggal di-RFU-kan, atau perlu Anda pastikan."
    UnitGroup.CONTINUE -> "BD STOP-nya masih kosong di sheet."
    UnitGroup.BD -> "Mulai ${SheetDate.plus(newest, -1).take(5)} atau sesudahnya, masih BD di sheet."
    UnitGroup.READY -> "Sudah RFU di sheet, yang terbaru di atas."
    UnitGroup.OLD -> null
}

private fun LazyListScope.more(key: String, list: List<UnitNow>, limit: Int, folds: Set<String>, onFold: (String) -> Unit, on: UnitActions) {
    val shown = if (key in folds || list.size <= limit + 3) list else list.take(limit)
    units(shown, on)
    if (shown.size < list.size) item(key = "lagi-$key") { PanelButton("Lihat ${list.size - shown.size} lagi", { onFold(key) }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.padding(bottom = 10.dp).testTag("lagi_$key")) }
}

/** Kartu tiap unit; yang dibuka diikuti pertanyaannya, semua kejadiannya, dan temuannya. */
internal fun LazyListScope.units(list: List<UnitNow>, on: UnitActions, alwaysOpen: Boolean = false) {
    for (u in list) {
        val open = alwaysOpen || u.unit in on.opened
        val found = on.check.findings.filter { it.unit == u.unit }
        item(key = "unit-${u.unit}") { UnitCard(u, found, open, if (alwaysOpen) null else ({ on.onOpen(u.unit) }), on) }
        if (!open) continue
        items(u.asked, key = { "unit-tanya-${u.unit}-${it.id}" }) { on.question(it) }
        if (u.cases.isNotEmpty()) item(key = "unit-kejadian-${u.unit}") { Cases(u, on) }
        items(found, key = { "unit-temuan-${it.id}" }) { on.card(it) }
        item(key = "unit-tombol-${u.unit}") { UnitButtons(u, on) }
    }
}

/** Hasil mencari di daftar ini, langsung selagi diketik. Nomor yang tidak ada berarti unitnya tidak tercatat BD. */
internal fun LazyListScope.unitHits(board: UnitBoard, query: String, on: UnitActions) {
    val hits = board.find(query)
    val number = query.any(Char::isDigit)
    if (hits.isEmpty()) {
        if (number) item(key = "unit-tidak-ada") {
            val days = listOf(SheetDate.plus(board.newest, -1).take(5), board.newest.take(5)).joinToString(" dan ")
            Plain("Tidak ada BD untuk \"${query.trim()}\" di sheet maupun di grup pada $days, jadi unitnya tidak tercatat BD.", "unit_tidak_ada")
        }
        return
    }
    units(hits.take(HITS), on)
    if (hits.size > HITS) item(key = "unit-hits-lagi") { Plain("Dan ${hits.size - HITS} unit lain. Tulis nomornya lebih lengkap.") }
}

private const val HITS = 30

@Composable
private fun Plain(text: String, tag: String = "unit_kosong") = Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalPanel.current.ink2, modifier = Modifier.padding(horizontal = 2.dp, vertical = 14.dp).testTag(tag))

/** Kelihatan seperti kotak cari, tetapi membuka pencarian di atas layar supaya hasilnya tidak tertutup papan ketik. */
@Composable
private fun SearchDoor(onClick: () -> Unit) {
    val panel = LocalPanel.current
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier.padding(top = 10.dp).fillMaxWidth().clip(shape).background(panel.raised).border(1.dp, panel.line, shape).clickable(role = Role.Button, onClickLabel = "Cari unit", onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp).testTag("unit_cari"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = panel.ink2)
        Text("Cari unit, contoh 904", style = MaterialTheme.typography.bodyLarge, color = panel.ink2, modifier = Modifier.padding(start = 11.dp))
    }
}

/** Jumlah unit tiap keadaan, sekaligus saringannya. */
@Composable
private fun Counters(board: UnitBoard, filter: UnitFilter?, onFilter: (UnitFilter?) -> Unit) {
    Column(Modifier.padding(top = 10.dp, bottom = 2.dp).testTag("unit_angka_tiap_keadaan"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in UnitFilter.shown.chunked(3)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in row) UnitCount(f, board.count(f), f == filter, Modifier.weight(1f).fillMaxHeight()) { onFilter(if (f == filter) null else f) }
        }
    }
}

/** Satu kotak angka: lampu, jumlah unit, dan artinya. Dipakai di Cek laporan dan di Beranda. */
@Composable
internal fun UnitCount(filter: UnitFilter, count: Int, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(modifier.testTag("unit_saring_${filter.key}"), highlighted = selected, onClick = onClick) {
        Column(Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lamp(panel.of(filter).lamp, size = 10.dp, on = count > 0)
                Spacer(Modifier.width(9.dp))
                Text(count.toString(), style = MaterialTheme.typography.headlineSmall, color = if (count > 0) panel.ink else panel.ink3)
            }
            Text(filter.short, style = MaterialTheme.typography.bodySmall, color = if (selected) panel.ink else panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Mark(text: String, tone: StatusTone) = Box(Modifier.clip(RoundedCornerShape(7.dp)).background(tone.lamp.copy(alpha = 0.15f)).padding(horizontal = 9.dp, vertical = 5.dp)) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = tone.text, maxLines = 1)
}

/** Pelat, status, dan "belum diinput" bila barisnya belum ada di sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Head(u: UnitNow, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        UnitPlate(u.unit)
        if (u.status == null) Mark("belum pasti", panel.check) else StatusChip(panel.of(u.status), u.status.label)
        u.case?.takeIf { !it.entered }?.let { Mark(if (u.status == UnitStatus.STANDBY) "${it.status.label} di grup" else if (it.onlyReady) "hanya di grup" else "belum diinput", if (it.onlyReady) panel.running else panel.check) }
        if (u.standby != null && u.status != UnitStatus.STANDBY) Mark("standby", panel.running)
    }
}

@Composable
private fun UnitCard(u: UnitNow, found: List<Finding>, open: Boolean, onOpen: (() -> Unit)?, on: UnitActions) {
    val panel = LocalPanel.current
    val c = u.case
    val newest = on.check.newest
    val line = panel.of(u.status).lamp
    val ask = u.asked.firstOrNull()
    PanelCard(Modifier.padding(bottom = if (open) 7.dp else 9.dp).testTag("unit_${u.unit}")) {
        Column(Modifier.fillMaxWidth().drawBehind { drawRect(line, size = size.copy(width = 3.dp.toPx())) }) {
            Column(Modifier.fillMaxWidth().then(if (onOpen == null) Modifier else Modifier.clickable(onClickLabel = if (open) "Tutup rinciannya" else "Buka rinciannya", onClick = onOpen)).testTag("unit_rinci_${u.unit}").padding(start = 16.dp, end = 11.dp, top = 11.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Head(u, Modifier.weight(1f))
                    if (onOpen != null) Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = panel.ink3)
                }
                val text = c?.problem ?: ask?.quote?.text?.replace(BREAK, " / ").orEmpty()
                Text(text.ifEmpty { "Masalahnya belum ditulis" }, style = MaterialTheme.typography.titleSmall, color = panel.ink, maxLines = if (open) 6 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                val under = if (c != null) u.line(newest, on.now) else ask?.let { listOf(Format.clockDay(it.quote.at), it.quote.sender, it.quote.group).filter { t -> t.isNotEmpty() }.joinToString(" · ") }
                if (!under.isNullOrEmpty()) Text(under, style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.testTag("unit_baris_${u.unit}"))
                u.why(newest) { Format.clockDay(it) }?.let { Text("$it.", style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.padding(top = 6.dp).testTag("unit_kenapa_${u.unit}")) }
                // Kejadian sebelumnya: "low power 7.00–9.00 sudah READY", supaya jelas yang sekarang memang kejadian lain.
                val before = u.before
                if (!open && before != null && c != null && (!c.entered || u.status != UnitStatus.READY)) Text(
                    "Sebelumnya ${before.problem.ifEmpty { "tanpa keterangan" }}, ${before.hoursText(newest)}, ${before.status.label} di ${before.where}", style = MaterialTheme.typography.bodySmall, color = panel.ink2,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp).testTag("unit_sebelum_${u.unit}")
                )
            }
            if (!open) Column(Modifier.padding(start = 16.dp, end = 11.dp)) {
                if (ask != null) Row(Modifier.padding(bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (c == null) ask.questions.firstOrNull()?.text ?: "Pesan ini belum pasti" else "Pesan ${Format.clockDay(ask.quote.at)} \"${ask.quote.text.replace(BREAK, " ").take(70)}\" belum pasti", style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    PanelButton("Jawab", { onOpen?.invoke() }, kind = if (c == null) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("unit_jawab_${u.unit}"))
                }
                found.filter { (it.kind in COPY || it.notClosed) && it.standby == null && it.copies.isNotEmpty() }.forEachIndexed { i, f -> CopyRow(u, f, if (i == 0) "" else "_$i", on) }
            }
        }
    }
}

private val BREAK = Regex("\\s*\\n\\s*")
private val COPY = setOf(FindingKind.NOT_ENTERED, FindingKind.NOT_READY, FindingKind.TWICE_OPEN)

/** Satu ketukan: barisnya tersalin, dan tertulis di sel mana ditempel. Kejadian yang bukan status utamanya disebut dulu, supaya jelas baris mana yang disalin. */
@Composable
private fun CopyRow(u: UnitNow, f: Finding, tag: String, on: UnitActions) {
    val panel = LocalPanel.current
    val copied = on.copies.marks[f.id]
    val case = u.cases.firstOrNull { f.id in it.findings }
    if (case != null && case !== u.case && !case.entered) Text(
        "Belum diinput: ${case.status.label} ${case.hoursText(on.check.newest)} ${case.problem.ifEmpty { "masalahnya belum ditulis" }}", style = MaterialTheme.typography.bodyMedium, color = panel.check.text, modifier = Modifier.padding(bottom = 6.dp)
    )
    Row(Modifier.padding(bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        PanelButton(
            if (copied != null) "Salin lagi" else if (f.copies.size > 1) "Salin ${f.copies.size} baris" else if (f.kind == FindingKind.NOT_ENTERED) "Salin baris" else "Salin baris RFU", { on.onCopy(listOf(f)) }, icon = Icons.Outlined.ContentCopy, compact = true,
            enabled = f.id !in on.busy, kind = if (copied != null) ButtonKind.OUTLINE else ButtonKind.PRIMARY, modifier = Modifier.testTag("unit_salin_${u.unit}$tag")
        )
        Column(Modifier.padding(start = 11.dp)) {
            val first = f.copies[0]
            on.copies.shown(f, on.check)?.let { cell ->
                Text((if (copied != null) "Disalin ${Format.time(copied.at)}. Tempel di sel " else "tempel di sel ") + cell, style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.testTag("unit_sel_${u.unit}$tag"))
            }
            // Baris barunya mulai dari kolom UNIT, jadi TANGGAL dan SHIFT diketik sendiri.
            if (first.row == null && first.date.isNotEmpty()) Text("TANGGAL ${first.date.take(5)}" + if (first.shift.isEmpty()) "" else ", SHIFT ${first.shift}", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (f.kind == FindingKind.NOT_ENTERED && f.cell("komponen", on.check.source).isEmpty()) Text("komponen belum dipilih", style = MaterialTheme.typography.bodySmall, color = panel.bd.text)
        }
    }
}

/** Semua kejadian satu unit, terbaru dulu: yang di sheet dengan nomor barisnya, yang di grup dengan "belum diinput". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Cases(u: UnitNow, on: UnitActions) {
    val panel = LocalPanel.current
    val source = on.check.source
    PanelCard(Modifier.padding(bottom = 9.dp).testTag("unit_kejadian_${u.unit}")) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (c in u.cases) Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    StatusChip(panel.of(c.status), c.status.label)
                    if (c.entered) Text(c.where, style = MaterialTheme.typography.labelLarge, color = panel.ink2)
                    else Mark(if (c.onlyReady) "hanya di grup" else "belum diinput", if (c.onlyReady) panel.running else panel.check)
                }
                Text(c.problem.ifEmpty { "Masalahnya belum ditulis" }, style = MaterialTheme.typography.bodyLarge, color = panel.ink, modifier = Modifier.padding(top = 5.dp))
                c.detail(on.check.newest, on.now).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = panel.ink2) }
                if (c.said != null && c.saidAt > 0) Text("Grup: ${if (c.said == UnitStatus.READY) "Ready" else "BD lagi"} ${Format.clockDay(c.saidAt)}", style = MaterialTheme.typography.bodySmall, color = panel.continued.text)
                if (c.closedRow > 0) Text("Unitnya sudah RFU ${UnitCase.dots(c.closedAt)} di baris ${c.closedRow} sesudah ini", style = MaterialTheme.typography.bodySmall, color = panel.continued.text)
                val link = if (c.entered && !source.pasted) source.link(source.letter + c.row, c.tab) else null
                if (link != null || c.no.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (link != null) PanelButton("Buka ${c.where}", { on.act.openLink(link) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("unit_ke_baris_${c.row}"))
                    if (c.no.isNotEmpty()) PanelButton("Chat aslinya", { on.act.allChat(u.unit, c.no) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("unit_chat_${u.unit}_${u.cases.indexOf(c)}"))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnitButtons(u: UnitNow, on: UnitActions) = FlowRow(Modifier.padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    PanelButton("Semua chat ${u.unit}", { on.act.allChat(u.unit, null) }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("unit_semua_chat_${u.unit}"))
    PanelButton("Riwayat ${u.unit}", { on.act.find(u.unit) }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("unit_riwayat_${u.unit}"))
}

/** Satu unit dalam satu baris, untuk Beranda. */
@Composable
internal fun UnitRow(u: UnitNow, newest: String, now: Long, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val panel = LocalPanel.current
    val c = u.case
    PanelCard(modifier.testTag("belum_rfu_${u.unit}"), onClick = onClick) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(u.unit, fontSize = 17.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Lamp(panel.of(u.status).lamp, size = 8.dp)
                    Spacer(Modifier.width(7.dp))
                    Text(
                        listOfNotNull(u.status?.label, if (u.fromGroup) "belum diinput" else if (u.has(FindingKind.NOT_READY) || u.overnight) "sudah Ready di grup" else null, c?.span(now)).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge, color = panel.of(u.status).text, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Text(c?.problem.orEmpty().ifEmpty { "Masalahnya belum ditulis" }, style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
