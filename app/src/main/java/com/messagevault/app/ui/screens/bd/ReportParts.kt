package com.messagevault.app.ui.screens.bd

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdReplyLink
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdUnitSense
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.sheet.ReportState
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.PlateNumber
import com.messagevault.app.ui.theme.StatusTone
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))

fun shiftName(shift: BdShift): String = if (shift == BdShift.DAY) "Shift 1 (DAY)" else "Shift 2 (NIGHT)"

/** Nama status di lampu: "BD", "Continue", "Greasing", "Service selesai". */
fun kindLabel(job: BdJob, status: BdStatus): String = when {
    job == BdJob.BREAKDOWN -> when (status) {
        BdStatus.BD -> "BD"
        BdStatus.CONTINUE -> "Continue"
        BdStatus.RFU -> "RFU"
        BdStatus.RUNNING -> "Masih running"
        BdStatus.BELUM_TERTULIS -> "Status?"
    }
    job == BdJob.GREASING || job == BdJob.INSPEKSI -> job.label
    status == BdStatus.RFU -> "${job.label} selesai"
    status == BdStatus.CONTINUE -> "${job.label} lanjut"
    else -> job.label
}

/** Huruf pertama dibesarkan dan barisnya disatukan; hanya untuk judul kartu, teks aslinya tidak berubah. */
fun String.asHeadline(): String = replace('\n', ' ').trim().replaceFirstChar { it.titlecase(Locale.getDefault()) }

/** Kaitan satu laporan dengan kejadian unitnya: dipakai untuk "BD 2 j 25 m" dan jam mulai dari laporan BD-nya. */
typealias StoryLinks = Map<Pair<Long, String>, BdEpisode>

fun linksOf(episodes: List<BdEpisode>): StoryLinks = buildMap {
    for (e in episodes) for (r in e.events) put(r.itemId to e.unit, e)
}

/** Jam kejadian yang tertulis di laporan; null bila hanya jam kirimnya yang diketahui. */
fun BdSheet.eventTime(): String? =
    if (status == BdStatus.RFU || job.isScheduled) value(BdPart.SELESAI) ?: value(BdPart.MULAI) else value(BdPart.MULAI) ?: value(BdPart.SELESAI)

/** Baris kecil di bawah judul: yang paling berguna untuk statusnya, paling banyak tiga. */
fun BdSheet.details(episode: BdEpisode?, now: Long): String = buildList {
    val used = headline
    fun add(part: BdPart, text: (String) -> String = { it }) {
        value(part)?.takeIf { it != used }?.let { add(text(it.replace('\n', ' '))) }
    }
    when {
        status == BdStatus.RFU && job == BdJob.BREAKDOWN -> {
            add(BdPart.MEKANIK) { "mekanik $it" }
            if (episode != null && (episode.events.size > 1 || (episode.startWritten && episode.endWritten))) add("BD ${BdStory.duration(episode.duration(now))}")
            add(BdPart.LOKASI)
        }
        status == BdStatus.CONTINUE -> {
            add(BdPart.TUNGGU) { "menunggu $it" }
            add(BdPart.LOKASI)
            episode?.takeIf { it.events.size > 1 || it.startWritten }?.let { add("sejak ${Format.time(it.startedAt)}") }
        }
        else -> {
            add(BdPart.LOKASI)
            add(BdPart.HM) { "HM $it" }
            add(BdPart.OPERATOR) { "operator $it" }
            add(BdPart.MEKANIK) { "mekanik $it" }
        }
    }
}.take(3).joinToString(" · ")

/** Yang belum tertulis; jam mulai dan problem RFU tidak dianggap kurang bila sudah ada di laporan BD-nya. */
fun BdSheet.lacking(episode: BdEpisode?): List<BdPart> = BdStory.lacking(missing, status, episode)

/** Garis sobek di atas kaki kartu, seperti lembar laporan rangkap. */
fun Modifier.dashedTop(color: Color): Modifier = drawBehind {
    drawLine(color, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
}

/** Pelat unit, lampu status, dan jam di kanan. */
@Composable
fun UnitLine(sheet: BdSheet, sentAt: Long, modifier: Modifier = Modifier, plateSize: TextUnit = 19.sp, showTime: Boolean = true) {
    val panel = LocalPanel.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val code = sheet.value(BdPart.UNIT)
        if (code != null) UnitPlate(code, fontSize = plateSize) else UnitPlate("UNIT ?", fontSize = plateSize)
        Spacer(Modifier.width(9.dp))
        StatusChip(panel.tone(sheet.job, sheet.status), kindLabel(sheet.job, sheet.status))
        Spacer(Modifier.weight(1f))
        if (showTime) {
            val time = sheet.eventTime()
            Text(time ?: Format.time(sentAt), style = PlateNumber, color = if (time != null) panel.ink else panel.ink3)
        }
    }
}

/**
 * Kartu satu laporan: unit, status, masalah atau pekerjaannya, dan dari mana. Ketuk = lembar laporannya; tekan lama = pilih beberapa.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReportCard(
    item: BdItem,
    links: StoryLinks,
    now: Long,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    selecting: Boolean = false,
    selected: Boolean = false,
    /** Kata Pantauan: sudah di sheet baris berapa, belum diinput, atau masih Temuan awal. */
    sheet: List<ReportState> = emptyList(),
    /** Membuka baris siap tempelnya di Pantauan; menggantikan tombol Salin. */
    onFix: (() -> Unit)? = null,
    onToggle: () -> Unit = {}
) {
    val panel = LocalPanel.current
    val shape = MaterialTheme.shapes.large
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panel.card)
            .border(1.dp, if (selected) panel.accent else panel.line, shape)
            .combinedClickable(onClick = { if (selecting) onToggle() else onOpen() }, onLongClick = onToggle)
            .testTag("laporan_${item.id}")
            .padding(start = 15.dp, end = 15.dp, top = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (selecting) {
                Checkbox(checked = selected, onCheckedChange = { onToggle() }, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                ReportBody(item, links, now, sheet)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().dashedTop(panel.line),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${item.group} · ${item.sender} ${Format.time(item.sentAt)}",
                style = MaterialTheme.typography.bodySmall, color = panel.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            if (!selecting) {
                IconButton(onClick = onDelete, modifier = Modifier.size(46.dp).testTag("hapus_${item.id}")) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus laporan", tint = panel.ink3, modifier = Modifier.size(21.dp))
                }
                if (onFix != null) PanelButton("Bereskan", onFix, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("bereskan_${item.id}"))
                else PanelButton("Salin", onCopy, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("salin_${item.id}"))
            } else Spacer(Modifier.height(46.dp))
        }
    }
}

/** Isi kartu: satu unit ditulis lengkap, beberapa unit ditulis per baris. */
@Composable
private fun ReportBody(item: BdItem, links: StoryLinks, now: Long, states: List<ReportState>) {
    val panel = LocalPanel.current
    val sheets = item.sheets
    if (sheets.size <= 1) {
        val sheet = sheets.firstOrNull()
        if (sheet == null) {
            Text(if (item.decryptFailed) "Isi laporan ini tidak bisa dibuka." else item.text, style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 4, overflow = TextOverflow.Ellipsis)
            return
        }
        val episode = sheet.unit?.let { links[item.id to it.code] }
        UnitLine(sheet, item.sentAt)
        Spacer(Modifier.height(9.dp))
        val headline = sheet.headline?.asHeadline()
        Text(headline ?: item.text.ifBlank { "Media tanpa keterangan" }, style = MaterialTheme.typography.titleMedium, color = panel.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val details = sheet.details(episode, now)
        if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        LackLine(sheet.lacking(episode))
        if (item.units.isEmpty()) item.reply?.let { ReplyQuote(it, Modifier.padding(top = 9.dp)) }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            for (sheet in sheets.take(MAX_UNITS)) {
                Column {
                    UnitLine(sheet, item.sentAt, plateSize = 17.sp)
                    sheet.headline?.let {
                        Text(it.asHeadline(), style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            if (sheets.size > MAX_UNITS) Text("dan ${sheets.size - MAX_UNITS} unit lagi", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
    }
    Marks(item, states)
}

private const val MAX_UNITS = 5

/** Warna lampu untuk kata Pantauan tentang sebuah laporan. */
fun PanelColors.of(tone: ReportState.Tone): StatusTone = when (tone) {
    ReportState.Tone.GOOD -> rfu
    ReportState.Tone.WAIT -> continued
    ReportState.Tone.BAD -> bd
}

@Composable
private fun LackLine(missing: List<BdPart>) {
    if (missing.isEmpty()) return
    Text(
        "Belum tertulis: " + missing.joinToString(", ") { it.label.lowercase(Locale.ROOT) },
        style = MaterialTheme.typography.bodySmall, color = LocalPanel.current.check.text, modifier = Modifier.padding(top = 3.dp)
    )
}

/** "Terkirim 08.46" bila laporannya sudah ada di alat Base Control, atau kenapa tidak bisa; null = belum atau tidak dikirim. */
fun BdItem.sentNote(): String? = when {
    sent == null || sent.cancelled -> null
    sent.refused != null -> "Ditolak server: ${sent.refused}"
    sent.taken -> "Sudah disalin ke sheet di alatnya"
    else -> "Terkirim ke Base Control ${Format.time(sent.sentAt)}"
}

/** Hal yang perlu diketahui sebelum menyalin: ditarik, diedit, dikirim ke beberapa grup, unit ditambahkan. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Marks(item: BdItem, states: List<ReportState>) {
    val panel = LocalPanel.current
    val sent = item.sentNote()
    val marks = buildList {
        if (item.revoked) add("Ditarik pengirimnya")
        if (item.edited) add("Diedit pengirimnya")
        if (item.alsoIn.isNotEmpty()) add("Ada di ${item.alsoIn.map { it.first }.distinct().size + 1} grup")
        if (item.resentTimes.isNotEmpty()) add("Dikirim ${item.resentTimes.size + 1} kali")
        if (item.fromImport) add("Dari chat yang dimasukkan")
        for (typed in item.rewritten) add("Ditulis \"$typed\"")
        if (item.units.isEmpty() && (item.unitAsk == null || item.unitAsk.written.isBlank())) (item.chosenUnit ?: item.reply?.unit)?.let { add("Unit $it ditambahkan saat disalin") }
    }
    if (marks.isEmpty() && sent == null && states.isEmpty()) return
    FlowRow(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        // Sudah ditemukan di sheet: "terkirim" sudah pasti, jadi cukup barisnya.
        if (sent != null && states.none { it.tone == ReportState.Tone.GOOD }) SentMarkLine(sent, item.delivered, Modifier.testTag("terkirim_${item.id}"))
        for (s in states.take(MAX_UNITS)) SheetMark(s, states.size > 1, Modifier.testTag("sheet_${item.id}"))
        for (m in marks) {
            Text(
                m, style = MaterialTheme.typography.labelMedium, color = panel.ink2,
                modifier = Modifier.clip(MaterialTheme.shapes.extraSmall).background(panel.groove).padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
    }
}

/** "Di sheet baris 2138", dengan titik lampu supaya terlihat sekilas mana yang belum beres. */
@Composable
private fun SheetMark(s: ReportState, named: Boolean, modifier: Modifier = Modifier) {
    val tone = LocalPanel.current.let { it.of(s.tone) }
    Row(modifier.padding(end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Lamp(tone.lamp, size = 8.dp)
        Spacer(Modifier.width(6.dp))
        Text((if (named) "${s.unit}: " else "") + s.text, style = MaterialTheme.typography.labelMedium, color = tone.text)
    }
}

/** Centang hijau dan jamnya; tanpa centang bila servernya menolak. */
@Composable
private fun SentMarkLine(text: String, ok: Boolean, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    val color = if (ok) panel.rfu.text else panel.bd.text
    Row(modifier.padding(end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ok) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** Laporan yang dibalas, ditampilkan seperti kutipan di WhatsApp. */
@Composable
fun ReplyQuote(link: BdReplyLink, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val panel = LocalPanel.current
    val bar = panel.bd.lamp
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(panel.groove)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Buka laporan yang dibalas", onClick = onClick) else Modifier)
            .drawBehind { drawRect(bar, size = Size(3.dp.toPx(), size.height)) }
            .testTag("kutipan_${link.itemId}")
            .padding(start = 12.dp, end = 10.dp, top = 7.dp, bottom = 7.dp)
    ) {
        Text("Membalas ${link.sender} · ${Format.time(link.at)}", style = MaterialTheme.typography.labelMedium, color = panel.bd.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(link.unit, link.quote.asHeadline().ifEmpty { null }).joinToString(": ").ifEmpty { "Laporan tanpa kode unit" },
            style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}

/** "Ready", "masih dikerjakan", "BD": kabar tanpa kode unit yang ditanyakan untuk unit mana. */
private fun newsLabel(status: BdStatus): String = when (status) {
    BdStatus.RFU -> "Ready"
    BdStatus.CONTINUE -> "Masih dikerjakan"
    BdStatus.RUNNING -> "Masih running"
    else -> "BD"
}

/** Laporan yang mungkin dibalas, beserta masalahnya supaya mudah dikenali. Yang diketuk, unitnya dipakai. */
@Composable
fun ReplyChoices(options: List<BdReplyLink>, onUnit: (String) -> Unit, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    val shape = MaterialTheme.shapes.medium
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (o in options) {
            val unit = o.unit ?: continue
            Row(
                Modifier.fillMaxWidth().clip(shape).background(panel.card).border(1.dp, panel.line, shape).clickable(onClickLabel = "Pakai unit $unit") { onUnit(unit) }
                    .testTag("unit_$unit").padding(horizontal = 11.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UnitPlate(unit, fontSize = 16.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.quote.asHeadline().ifEmpty { "Problem tidak tertulis" }, style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${o.sender} · ${Format.time(o.at)}", style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Laporan yang sudah selesai, disalin dari sini atau dari alat Base Control: satu baris saja, tetap bisa dibuka atau disalin lagi. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CopiedRow(item: BdItem, onOpen: () -> Unit, onCopy: () -> Unit, modifier: Modifier = Modifier, selecting: Boolean = false, selected: Boolean = false, sheet: List<ReportState> = emptyList(), onToggle: () -> Unit = {}) {
    val panel = LocalPanel.current
    val shape = MaterialTheme.shapes.large
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, if (selected) panel.accent else panel.line, shape)
            .combinedClickable(onClick = { if (selecting) onToggle() else onOpen() }, onLongClick = onToggle)
            .testTag("laporan_${item.id}")
            .padding(start = 13.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selecting) {
            Checkbox(checked = selected, onCheckedChange = { onToggle() }, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
        }
        val first = item.sheets.firstOrNull()
        UnitPlate(first?.value(BdPart.UNIT) ?: "UNIT ?", fontSize = 16.sp)
        if (item.sheets.size > 1) Text(" +${item.sheets.size - 1}", style = MaterialTheme.typography.labelLarge, color = panel.ink2)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(first?.let { kindLabel(it.job, it.status) }, item.headline?.asHeadline()).joinToString(" · ").ifEmpty { item.text },
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = panel.rfu.text, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                val said = sheet.map { it.text }.distinct().joinToString(", ").ifEmpty { null } ?: item.copiedAt?.takeIf { item.sent?.taken != true }?.let { "Disalin ${Format.time(it)}" } ?: item.sentNote().orEmpty()
                Text(said, style = MaterialTheme.typography.bodySmall, color = panel.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("sheet_${item.id}"))
            }
        }
        IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Salin lagi", tint = panel.ink2, modifier = Modifier.size(20.dp)) }
    }
}

/** Kepala bagian satu shift: "Shift 1 (DAY) ————— 24 Des". */
@Composable
fun ShiftHeader(date: LocalDate, shift: BdShift, note: String?, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    Row(modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(shiftName(shift), style = PlateNumber.copy(fontSize = 18.sp), color = panel.ink2)
        if (note != null) Text("  $note", style = MaterialTheme.typography.bodySmall, color = panel.ink3)
        Box(Modifier.weight(1f).padding(horizontal = 11.dp).height(1.dp).background(panel.line))
        Text(shortDate.format(date), style = PlateNumber.copy(fontSize = 18.sp), color = panel.ink2)
    }
}

/**
 * Pertanyaan untuk pesan yang belum pasti: "Ini laporan?", atau "Unitnya yang mana?" bila unitnya salah ketik dan belum dikenal. Jawabannya
 * sekaligus mengajari asisten. Yang ditarik pengirimnya ditanya lain: tetap dipakai atau dihapus.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuestionCard(
    item: BdItem,
    onYes: () -> Unit,
    onNo: () -> Unit,
    modifier: Modifier = Modifier,
    onUseUnit: (() -> Unit)? = null,
    onUnit: ((String) -> Unit)? = null,
    onNoUnit: (() -> Unit)? = null,
    onKeepRevoked: (() -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
    onSkip: (() -> Unit)? = null,
    maxLines: Int = 6
) {
    val panel = LocalPanel.current
    val revoked = onKeepRevoked != null && item.effective == BdVerdict.LAPORAN && item.revokedUnconfirmed
    val asksUnit = !revoked && onUnit != null && item.unitOpen
    // "Ready per jam sekarang" tanpa kode unit: yang ditanyakan laporan mana yang dibalas.
    val news = item.units.isEmpty() && item.replyOptions.isNotEmpty()
    val guess = item.suggestedUnit?.takeIf { onUseUnit != null && item.units.isEmpty() }
    PanelCard(modifier, highlighted = true, onClick = onOpen) {
        Column(Modifier.padding(15.dp)) {
            Text(
                when {
                    revoked -> "Laporan ini ditarik pengirimnya. Tetap dipakai?"
                    news && asksUnit -> "${newsLabel(item.status)}: untuk unit yang mana?"
                    news && guess != null -> "${newsLabel(item.status)}: untuk $guess?"
                    !asksUnit -> "Ini laporan?"
                    item.effective == BdVerdict.LAPORAN -> "Unitnya yang mana?"
                    else -> "Ini laporan? Unitnya yang mana?"
                },
                style = MaterialTheme.typography.titleMedium, color = panel.ink
            )
            Spacer(Modifier.height(4.dp))
            Text("“${item.text.trim().ifBlank { "Media tanpa keterangan" }}”", style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
            Text("${item.sender} · ${item.group} · ${Format.time(item.sentAt)}", style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            // Kenapa ditanyakan: yang kurang di pesannya lebih dulu, baru pendapat asistennya.
            (item.unitAsk?.note?.takeIf { asksUnit } ?: item.flags.firstOrNull() ?: item.reasons.lastOrNull())?.takeIf { !revoked }?.let {
                Text(it.asHeadline(), style = MaterialTheme.typography.bodySmall, color = panel.check.text, modifier = Modifier.padding(top = 3.dp))
            }
            if (news && !asksUnit && !revoked) item.replyOptions.firstOrNull { it.unit == guess }?.let { ReplyQuote(it, Modifier.padding(top = 9.dp)) }
            Spacer(Modifier.height(12.dp))
            if (news && asksUnit) {
                ReplyChoices(item.replyOptions, onUnit!!)
                Spacer(Modifier.height(9.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (revoked) {
                    PanelButton("Tetap dipakai", onKeepRevoked!!, compact = true)
                    PanelButton("Hapus", onNo, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("bukan_${item.id}"))
                } else if (asksUnit) {
                    UnitChoices(item, onUnit!!)
                    if (onNoUnit != null && item.units.isEmpty()) PanelButton("Tanpa unit", onNoUnit, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("tanpa_unit_${item.id}"))
                    PanelButton("Bukan laporan", onNo, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("bukan_${item.id}"))
                } else {
                    if (guess != null) PanelButton("Ya, unit $guess", onUseUnit!!, compact = true)
                    PanelButton(if (guess != null) "Ya, tanpa unit" else "Ya, laporan", onYes, kind = if (guess != null) ButtonKind.OUTLINE else ButtonKind.PRIMARY, compact = true, modifier = Modifier.testTag("ya_${item.id}"))
                    PanelButton("Bukan", onNo, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("bukan_${item.id}"))
                }
                if (onSkip != null) PanelButton("Lewati", onSkip, kind = ButtonKind.QUIET, compact = true)
            }
        }
    }
}

/** "exka=ex/d" → "exka = EX atau D", "#904=dt-904" → "904 = DT-904". */
fun spellingLabel(entry: String): String = "${BdUnitSense.shown(entry)} = ${entry.substringAfter('=').uppercase(Locale.ROOT).replace("/", " atau ")}"

/** Satu tombol per kemungkinan unit, lalu "Unit lain" untuk mengetiknya sendiri. Laporan yang mungkin dibalas sudah ditampilkan [ReplyChoices]. */
@Composable
fun UnitChoices(item: BdItem, onUnit: (String) -> Unit) {
    var typing by remember(item.id) { mutableStateOf(false) }
    val listed = item.units.isEmpty() && item.replyOptions.any { it.unit != null }
    val options = if (listed) emptyList() else item.unitOptions
    options.forEachIndexed { i, code ->
        PanelButton(code, { onUnit(code) }, kind = if (i == 0) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("unit_$code"))
    }
    val first = options.isEmpty() && !listed
    PanelButton(if (first) "Tulis unitnya" else "Unit lain", { typing = true }, kind = if (first) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("unit_lain"))
    if (typing) UnitSheet(item, onSave = {
        typing = false
        onUnit(it)
    }, onDismiss = { typing = false })
}

/** Mengetik atau membetulkan kode unit satu laporan. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UnitSheet(item: BdItem, of: String? = null, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    val now = of ?: item.units.singleOrNull()?.code ?: item.chosenUnit ?: item.reply?.unit
    // Yang tertulis di pesannya, bila tidak sama dengan kodenya.
    val typed = (item.unitAsk?.written ?: item.units.firstOrNull { it.code == now }?.raw?.takeIf { BdUnitSense.squash(it) != BdUnitSense.squash(now.orEmpty()) }?.let { raw -> item.rewritten.firstOrNull { it.equals(raw, ignoreCase = true) } ?: raw })?.takeIf { it.isNotBlank() }
    var value by remember { mutableStateOf(now.orEmpty()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 24.dp)) {
            Text("Unit untuk laporan ini", style = MaterialTheme.typography.titleLarge, color = panel.ink)
            if (typed != null) Text("Di pesannya ditulis \"$typed\".", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp))
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = value, onValueChange = { value = it }, singleLine = true, placeholder = { Text("Contoh: DT 901") }, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().testTag("isi_nilai")
            )
            Text(
                "Tulisan di pesannya langsung diingat, jadi laporan lain yang menulisnya sama ikut dibetulkan. Pesan aslinya tidak berubah; yang dibetulkan hanya laporannya dan teks salinannya.",
                style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 8.dp)
            )
            Spacer(Modifier.height(18.dp))
            PanelButton("Simpan", { onSave(value.trim()) }, enabled = value.isNotBlank() && value.trim() != now, modifier = Modifier.fillMaxWidth().testTag("isi_simpan"))
        }
    }
}
