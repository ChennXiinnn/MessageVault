package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.UnitBoard
import com.messagevault.app.core.sheet.UnitCase
import com.messagevault.app.core.sheet.UnitNow
import com.messagevault.app.core.sheet.UnitStatus
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * Keadaan unit yang sama dengan menu Cek laporan (patokannya sheet), untuk semua jawaban asisten: berapa unit yang belum RFU, DT-920 sudah Ready atau
 * belum, dan rekapnya. Yang sudah RFU di sheet tidak pernah disebut masih BD hanya karena kabar Ready-nya tidak ada di grup.
 */
internal object ChatBoard {
    private const val NEAR_MS = 90 * 60_000L

    /** Tidak ada pesannya di HP ini, jadi tidak ada lembar yang bisa dibuka. */
    const val NO_ITEM = -1L

    /** Lembar laporannya di HP ini; null = kejadiannya hanya ada di sheet. */
    val BdEpisode.item: Long? get() = last.itemId.takeIf { it > 0 }

    fun jobOf(code: String): BdJob = when (code) {
        "B13" -> BdJob.GREASING
        "B9" -> BdJob.SERVICE
        "B11" -> BdJob.INSPEKSI
        "B12" -> BdJob.MIDLIFE
        "B14", "B15" -> BdJob.ROLLING_TYRE
        "B10" -> BdJob.SCHEDULE
        else -> BdJob.BREAKDOWN
    }

    /** Unit yang belum RFU, yang paling lama dulu. Isian yang tidak ada di sheet (yang ditunggu, mekaniknya) diambil dari laporan grupnya. */
    fun open(board: UnitBoard, episodes: List<BdEpisode>, now: Long, zone: ZoneId): List<BdEpisode> = board.down.mapNotNull { u ->
        val c = u.case ?: return@mapNotNull null
        val e = episodes.filter { it.unit == u.unit }.maxByOrNull { it.startedAt }?.takeIf { it.open || c.from > 0 && abs(it.startedAt - c.from) <= NEAR_MS }
        val from = c.from.takeIf { it > 0 } ?: e?.startedAt ?: now
        val status = if (u.status == UnitStatus.CONTINUE) BdStatus.CONTINUE else BdStatus.BD
        val events = e?.events ?: listOf(record(u.unit, c, status, from, zone))
        BdEpisode(u.unit, from, !c.guessed, null, false, status, c.problem.ifEmpty { null } ?: e?.problem, e?.action, e?.waiting, e?.mechanic, c.place.ifEmpty { null } ?: e?.location, events)
    }.sortedBy { it.startedAt }

    /** Kejadian yang hanya ada di sheet, ditulis seperti laporan supaya ikut dihitung. */
    private fun record(unit: String, c: UnitCase, status: BdStatus, from: Long, zone: ZoneId): BdRecord = BdFilter.currentShift(from, zone).let { (date, shift) ->
        BdRecord(NO_ITEM, unit, status, jobOf(c.code), from, date, shift, start = c.start.ifEmpty { null }, finish = c.stop.ifEmpty { null }, problem = c.problem.ifEmpty { null }, location = c.place.ifEmpty { null }, hm = c.hm.ifEmpty { null })
    }

    private fun matches(e: BdEpisode, c: UnitCase, now: Long): Boolean = abs(c.from - e.startedAt) <= NEAR_MS || e.startedAt in c.from..(if (c.until > 0) c.until else now)

    private fun statusOf(c: UnitCase): BdStatus = when (c.status) {
        UnitStatus.READY -> BdStatus.RFU
        UnitStatus.CONTINUE -> BdStatus.CONTINUE
        else -> BdStatus.BD
    }

    /**
     * Semua kejadian dengan patokan sheet: yang barisnya ada memakai jam dan status barisnya, dengan isi laporan grupnya; yang barisnya belum ada menurut
     * laporan grup; dan yang tidak pernah dilaporkan di grup ikut dari sheet. Satu baris satu kejadian, walaupun di grup ditulis beberapa kali.
     */
    fun episodes(list: List<BdEpisode>, board: UnitBoard, now: Long, zone: ZoneId): List<BdEpisode> {
        // Unit standby yang dilaporkan BD di grup belum dihitung BD sampai Base Control memutuskannya.
        val idle = board.units.filter { it.status == UnitStatus.STANDBY }.mapTo(HashSet()) { it.unit }
        val own = list.filter { !it.open || it.unit !in idle }.groupBy { it.unit }
        val out = ArrayList<BdEpisode>()
        for ((unit, told) in own) {
            val rows = board.of(unit)?.cases?.filter { it.entered && it.from > 0 }
            if (rows.isNullOrEmpty()) out += told
            else for ((c, l) in told.groupBy { e -> rows.filter { matches(e, it, now) }.minByOrNull { abs(it.from - e.startedAt) } }) if (c == null) l.mapTo(out) { closed(it, rows) } else out += merged(l, c)
        }
        for (u in board.units) if (u.unit !in idle) for (c in u.cases) if (c.from > 0 && !c.onlyReady && own[u.unit].orEmpty().none { matches(it, c, now) }) {
            val status = statusOf(c)
            out += BdEpisode(
                u.unit, c.from, !c.guessed, if (status == BdStatus.RFU) maxOf(c.from, c.until) else null, status == BdStatus.RFU, status, c.problem.ifEmpty { null }, null, null, null, c.place.ifEmpty { null }, listOf(record(u.unit, c, status, c.from, zone))
            )
        }
        return out.sortedByDescending { it.last.sentAt }
    }

    private fun merged(told: List<BdEpisode>, c: UnitCase): BdEpisode {
        val l = told.sortedByDescending { it.startedAt }
        val status = statusOf(c)
        return l[0].copy(
            startedAt = c.from, startWritten = true, endedAt = if (status == BdStatus.RFU) maxOf(c.from, c.until) else null, endWritten = status == BdStatus.RFU, status = status, problem = l.firstNotNullOfOrNull { it.problem } ?: c.problem.ifEmpty { null },
            action = l.firstNotNullOfOrNull { it.action }, waiting = l.firstNotNullOfOrNull { it.waiting }, mechanic = l.firstNotNullOfOrNull { it.mechanic }, location = l.firstNotNullOfOrNull { it.location } ?: c.place.ifEmpty { null },
            events = l.flatMap { it.events }.distinct().sortedBy { it.sentAt }
        )
    }

    /** Barisnya ditulis lain, tetapi unitnya sudah RFU di sheet sesudah kejadian ini mulai. */
    private fun closed(e: BdEpisode, rows: List<UnitCase>): BdEpisode {
        val later = if (e.open && rows.all { it.status == UnitStatus.READY }) rows.filter { it.until >= e.startedAt }.minByOrNull { it.until } else null
        return if (later == null) e else e.copy(endedAt = later.until, endWritten = true, status = BdStatus.RFU)
    }

    /** Yang ditanyakan tentang unitnya. */
    enum class Ask { STATE, READY, SPAN }

    /** Satu unit dalam beberapa kalimat: statusnya, barisnya, dan apa yang masih kurang. */
    fun tell(u: UnitNow, board: UnitBoard, now: Long, zone: ZoneId, ask: Ask = Ask.STATE): String {
        val c = u.case ?: return "${u.unit} tidak tercatat BD di sheet maupun di grup."
        val what = "\"${c.problem.replace('\n', ' ').trim().ifEmpty { "masalahnya belum ditulis" }}\""
        val row = if (c.entered) " (${c.where})" else ""
        val began = if (c.from > 0) "sejak ${BdStory.clock(c.from, zone)} ${day(c.from, now, zone)}" else ""
        // Lamanya ditulis sekali: di depan bila itu yang ditanyakan.
        val since = if (c.from <= 0 || ask == Ask.SPAN) "" else ", $began, sudah ${BdStory.duration(now - c.from)}"
        val head = when {
            u.status == UnitStatus.STANDBY -> "${u.unit} ${u.standby ?: "STANDBY"} di UPDATE UNIT. Di grup dilaporkan ${c.status.label}, belum diinput: $what" + (if (c.place.isEmpty()) "" else " di ${c.place}") + "$since. Masuk BD atau tidak, Anda yang memutuskan."
            u.status == UnitStatus.READY && c.entered -> "${u.unit} sudah RFU" + at(c, board) + " di sheet$row: $what" + (if (c.start.isNotEmpty() && c.since.isEmpty()) ", BD ${dots(c.start)}" else "") + "."
            u.status == UnitStatus.READY -> "${u.unit} sudah Ready" + at(c, board) + " menurut grup, dan belum diinput di sheet: $what."
            u.fromGroup -> "${u.unit} ${if (u.before?.status == UnitStatus.READY) "BD lagi" else "BD"} menurut grup, belum diinput di sheet: $what" + (if (c.place.isEmpty()) "" else " di ${c.place}") + "$since."
            else -> "${u.unit} masih ${u.status?.label ?: "BD"} di sheet$row: $what" + (if (c.place.isEmpty()) "" else " di ${c.place}") + "$since."
        }
        val more = ArrayList<String>()
        if (u.has(FindingKind.NOT_READY)) more += "Di grup sudah ditulis Ready" + said(u, UnitStatus.READY, now, zone) + ", jadi barisnya tinggal di-RFU-kan."
        if (u.overnight) more += "Di grup sudah ditulis Ready" + said(u, UnitStatus.READY, now, zone) + ", jadi tinggal dibuat baris hari ininya."
        if (u.has(FindingKind.TWICE_OPEN)) more += "Baris yang lebih baru sudah RFU, baris lamanya belum."
        if (u.has(FindingKind.WRONG_READY)) more += "Di grup ditulis BD lagi" + said(u, UnitStatus.BD, now, zone) + ", jadi perlu dipastikan."
        if (u.has(FindingKind.MAYBE_READY)) more += "Grup juga menulis masalah lain di jam yang sama, jadi perlu dipastikan."
        if (u.fromGroup) u.before?.let { b -> more += "Sebelumnya \"${b.problem}\" ${b.hoursText(board.newest)} ${if (b.status == UnitStatus.READY) "sudah RFU" else "masih ${b.status.label}"} (${b.where})." }
        for (x in u.alsoMissing.take(2)) more += "Yang belum diinput: \"${x.problem.ifEmpty { "masalahnya belum ditulis" }}\" ${x.hoursText(board.newest)}."
        val yes = when (ask) {
            Ask.STATE -> ""
            Ask.READY -> if (u.status == UnitStatus.READY) "Sudah. " else "Belum. "
            Ask.SPAN -> when {
                c.from <= 0 -> ""
                u.status == UnitStatus.READY -> if (c.until > c.from) "${u.unit} berhenti ${BdStory.duration(c.until - c.from)}. " else ""
                else -> "${u.unit} sudah berhenti ${BdStory.duration(now - c.from)}, $began. "
            }
        }
        return yes + (listOf(head) + more).joinToString(" ")
    }

    /** Laporan grup di HP ini untuk satu kejadian, supaya barisnya bisa diketuk. */
    fun itemOf(c: UnitCase, own: List<BdRecord>): Long? = own.filter { it.itemId > 0 && c.from > 0 && it.sentAt >= c.from - NEAR_MS && (c.until <= 0 || it.sentAt <= c.until + NEAR_MS) }.minByOrNull { abs(it.sentAt - c.from) }?.itemId

    /** Semua kejadian unitnya, terbaru dulu, dengan status menurut sheet. */
    fun lines(u: UnitNow, board: UnitBoard, own: List<BdRecord>): List<ChatLine> = u.cases.map { c ->
        ChatLine(
            u.unit, listOf(c.problem.replace('\n', ' ').ifEmpty { "problem belum ditulis" }, c.hoursText(board.newest), if (c.entered) c.where else if (c.onlyReady) "hanya di grup" else "belum diinput").filter { it.isNotEmpty() }.joinToString(" · "),
            statusOf(c), itemOf(c, own)
        )
    }

    private fun at(c: UnitCase, board: UnitBoard): String = if (c.stop.isEmpty()) "" else " jam ${dots(c.stop)}" + if (c.date.isEmpty() || c.date == board.newest) "" else " tanggal ${c.date.take(5)}"

    private fun said(u: UnitNow, status: UnitStatus, now: Long, zone: ZoneId): String = u.cases.firstOrNull { it.said == status && it.saidAt > 0 }?.let { " jam ${BdStory.clock(it.saidAt, zone)} ${day(it.saidAt, now, zone)}" }.orEmpty()

    private fun dots(clock: String) = clock.replace(':', '.')

    private fun day(at: Long, now: Long, zone: ZoneId): String {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (val d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()) {
            today -> "hari ini"
            today.minusDays(1) -> "kemarin"
            else -> "${d.dayOfMonth}/${d.monthValue}"
        }
    }
}
