package com.messagevault.app.core.bd

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Satu laporan satu unit, siap dirangkai menjadi cerita unit, rekap, dan jawaban asisten. */
data class BdRecord(
    val itemId: Long,
    val unit: String?,
    val status: BdStatus,
    val job: BdJob,
    val sentAt: Long,
    val shiftDate: LocalDate,
    val shift: BdShift,
    val start: String? = null,
    val finish: String? = null,
    val problem: String? = null,
    val action: String? = null,
    val waiting: String? = null,
    val location: String? = null,
    val mechanic: String? = null,
    val hm: String? = null,
    val sender: String = "",
    val group: String = "",
    val text: String = "",
    /** Belum pasti laporan (perlu cek). */
    val check: Boolean = false,
    val missing: List<BdPart> = emptyList(),
    /** Selesai: sudah disalin, atau sudah sampai sendiri di alat Base Control. */
    val copied: Boolean = false,
    /** Sampai sendiri di alat Base Control, bukan disalin. */
    val sent: Boolean = false
) {
    val category: BdCategory get() = BdCategory.of(job, status)
}

/** Satu kejadian BD dari mulai sampai RFU. */
data class BdEpisode(
    val unit: String,
    val startedAt: Long,
    /** Jam mulainya tertulis; false = memakai jam kirim laporannya. */
    val startWritten: Boolean,
    val endedAt: Long?,
    val endWritten: Boolean,
    val status: BdStatus,
    val problem: String?,
    val action: String?,
    val waiting: String?,
    val mechanic: String?,
    val location: String?,
    val events: List<BdRecord>
) {
    val open: Boolean get() = endedAt == null
    val last: BdRecord get() = events.last()

    /** BREAKDOWN bila ada laporan kerusakannya; selain itu pekerjaan terjadwal (service, midlife, …). */
    val job: BdJob get() = if (events.any { it.job == BdJob.BREAKDOWN }) BdJob.BREAKDOWN else events.first().job

    /** Kenapa unitnya berhenti, sependek mungkin. */
    val why: String
        get() = problem ?: waiting?.let { "menunggu $it" } ?: if (job.isScheduled) job.label.lowercase(Locale.ROOT) else action ?: "problem tidak tertulis"

    fun duration(now: Long): Long = ((endedAt ?: now) - startedAt).coerceAtLeast(0)
}

object BdStory {
    /** Laporan sesudah jeda ini dianggap kejadian baru walaupun RFU-nya tidak pernah tertangkap. */
    private const val GAP_MS = 4 * 24 * 3_600_000L
    private const val TOLERANCE_MS = 60 * 60_000L

    /** Waktu kejadian dari jam yang tertulis: hari kirim, atau kemarin bila jamnya melewati jam kirim. */
    fun at(time: String?, sentAt: Long, zone: ZoneId): Long? {
        val m = Regex("^(\\d{1,2})[.:](\\d{2})$").find(time?.trim() ?: return null) ?: return null
        val h = m.groupValues[1].toInt()
        if (h > 23) return null
        val sent = Instant.ofEpochMilli(sentAt).atZone(zone)
        val same = sent.toLocalDate().atTime(h, m.groupValues[2].toInt()).atZone(zone).toInstant().toEpochMilli()
        return if (same - sentAt > TOLERANCE_MS) same - 24 * 3_600_000L else same
    }

    /**
     * Kejadian unit berhenti per unit, yang terbaru dulu: BD, dan service yang membuat unitnya berhenti. Greasing dan inspeksi
     * tidak ikut, karena sering dikerjakan sambil unitnya BD: "greasing selesai" bukan berarti rem blongnya sudah RFU.
     */
    fun episodes(events: List<BdRecord>, zone: ZoneId): List<BdEpisode> = events
        .filter { it.unit != null && !it.check && it.job != BdJob.GREASING && it.job != BdJob.INSPEKSI && it.status != BdStatus.RUNNING && it.status != BdStatus.BELUM_TERTULIS }
        .groupBy { it.unit!! }
        .flatMap { (unit, list) -> ofUnit(unit, list.sortedBy { it.sentAt }, zone) }
        .sortedByDescending { it.events.last().sentAt }

    /** Unit yang belum ada RFU-nya menurut laporan shift ini dan shift sebelumnya, yang paling lama berhenti dulu. */
    fun openNow(events: List<BdRecord>, now: Long, zone: ZoneId): List<BdEpisode> {
        val current = BdFilter.currentShift(now, zone)
        val shifts = setOf(current, BdFilter.previousShift(current.first, current.second))
        return episodes(events, zone).filter { it.open && (it.last.shiftDate to it.last.shift) in shifts }.sortedBy { it.startedAt }
    }

    private fun ofUnit(unit: String, list: List<BdRecord>, zone: ZoneId): List<BdEpisode> {
        val out = ArrayList<BdEpisode>()
        var open: BdEpisode? = null
        for (e in list) {
            val start = at(e.start, e.sentAt, zone)
            val finish = at(e.finish, e.sentAt, zone)
            val current = open?.takeIf { e.sentAt - it.events.last().sentAt <= GAP_MS }
            if (open != null && current == null) out += open
            if (e.status == BdStatus.RFU) {
                val end = finish ?: e.sentAt
                val base = current ?: BdEpisode(unit, start ?: end, start != null, null, false, e.status, null, null, null, null, null, emptyList())
                out += base.with(e).copy(
                    startedAt = if (current == null || (start != null && !current.startWritten)) start ?: base.startedAt else base.startedAt,
                    startWritten = base.startWritten || start != null,
                    endedAt = end, endWritten = finish != null, status = BdStatus.RFU, waiting = null
                )
                open = null
            } else {
                val base = current ?: BdEpisode(unit, start ?: e.sentAt, start != null, null, false, e.status, null, null, null, null, null, emptyList())
                open = base.with(e).let { if (start != null && !it.startWritten) it.copy(startedAt = start, startWritten = true) else it }
            }
        }
        open?.let { out += it }
        return out
    }

    private fun BdEpisode.with(e: BdRecord) = copy(
        status = e.status, problem = problem ?: e.problem, action = e.action ?: action, waiting = e.waiting ?: waiting,
        mechanic = e.mechanic ?: mechanic, location = location ?: e.location, events = events + e
    )

    /** "2 j 25 m". */
    fun duration(ms: Long): String {
        val minutes = ms / 60_000L
        return when {
            minutes < 60 -> "$minutes m"
            minutes < 48 * 60 -> "${minutes / 60} j" + if (minutes % 60 == 0L) "" else " ${minutes % 60} m"
            else -> "${minutes / 1440} hari" + if (minutes % 1440 < 60) "" else " ${minutes % 1440 / 60} j"
        }
    }

    fun clock(ms: Long, zone: ZoneId): String = Instant.ofEpochMilli(ms).atZone(zone).let { "%02d.%02d".format(it.hour, it.minute) }
}

/** Rekap satu shift. Semua angkanya hitungan dari laporan yang benar-benar terbaca. */
data class BdRecap(
    val date: LocalDate,
    val shift: BdShift,
    val counts: Map<BdCategory, Int>,
    val open: List<BdEpisode>,
    val closed: List<BdEpisode>,
    val check: Int,
    /** Rata-rata lama BD yang jam mulai dan selesainya sama-sama tertulis; null bila tidak ada. */
    val averageRepairMs: Long?
) {
    val total: Int get() = counts.values.sum()

    fun text(now: Long, zone: ZoneId): String = buildString {
        append("*REKAP SHIFT ").append(if (shift == BdShift.DAY) "1 (DAY)" else "2 (NIGHT)").append("*\n")
        append(BdReader.dateText(date)).append("\n\n")
        append(BdCategory.entries.mapNotNull { c -> counts[c]?.takeIf { it > 0 }?.let { "${c.label} $it" } }.joinToString(" · ").ifEmpty { "Belum ada laporan" }).append('\n')
        if (open.isNotEmpty()) {
            append("\n*Belum RFU (").append(open.size).append(")*\n")
            for (e in open) append("- ").append(e.unit).append(": ").append(e.why)
                .append(" (").append(if (e.status == BdStatus.CONTINUE) "continue, " else "").append(BdStory.duration(e.duration(now))).append(")\n")
        }
        if (closed.isNotEmpty()) {
            append("\n*RFU (").append(closed.size).append(")*\n")
            for (e in closed) append("- ").append(e.unit).append(' ').append(BdStory.clock(e.endedAt!!, zone)).append(": ").append(e.action ?: e.problem ?: "tindakan tidak tertulis").append('\n')
        }
    }.trimEnd()

    companion object {
        fun of(events: List<BdRecord>, date: LocalDate, shift: BdShift, zone: ZoneId): BdRecap {
            val own = events.filter { it.shiftDate == date && it.shift == shift }
            val sure = own.filter { !it.check }
            val episodes = BdStory.episodes(events, zone)
            val touched = sure.map { it.itemId }.toSet()
            val here = episodes.filter { e -> e.events.any { it.itemId in touched } }
            val closed = here.filter { !it.open && it.job == BdJob.BREAKDOWN && it.last.itemId in touched }
            val written = closed.filter { it.startWritten && it.endWritten }.map { it.duration(0) }.filter { it > 0 }
            return BdRecap(
                date, shift,
                BdCategory.entries.associateWith { c -> sure.count { it.category == c } },
                here.filter { it.open }, closed, own.count { it.check },
                if (written.isEmpty()) null else written.sum() / written.size
            )
        }
    }
}
