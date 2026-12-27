package com.messagevault.app.core.sheet

import com.messagevault.app.core.bd.BdComponents
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdStatus
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.min

/**
 * Menemukan pesan grup yang oleh asisten diragukan atau dianggap obrolan, padahal barisnya benar-benar ditulis Base Control di sheet. Sheet itu acuannya,
 * jadi pesan seperti itu menjadi pelajaran tanpa perlu ditanyakan ke pengguna.
 *
 * Sengaja hati-hati: unitnya harus sama, jam pesannya dekat dengan jam di barisnya, dan isinya harus menyebut hal yang sama. Yang tidak memenuhi dibiarkan.
 */
object SheetProof {
    /** Satu pesan grup yang belum dianggap laporan. */
    class Message(
        val id: Long, val text: String, val sentAt: Long,
        /** Unit yang terbaca. */
        val units: List<String>,
        /** Pilihan unit yang masih ditanyakan; dipakai hanya bila [units] kosong. */
        val options: List<String>,
        val status: BdStatus,
        /** Masih ditanyakan ke pengguna; false = dianggap obrolan. */
        val asked: Boolean
    )

    class Match(
        val message: Message, val row: SheetLogRow,
        /** Unit yang tadinya ditanyakan; null = unitnya memang sudah terbaca. */
        val unit: String?,
        /** Jenis laporannya, bila statusnya tidak tertulis di pesan. */
        val kind: BdIntent?
    )

    private class Timed(val row: SheetLogRow, val start: Long?, val stop: Long?, val words: Set<String>)
    private class Hit(val unit: String, val timed: Timed, val score: Double, val ready: Boolean)

    fun find(rows: List<SheetLogRow>, messages: List<Message>, synonyms: Map<String, String>, zone: ZoneId): List<Match> {
        if (rows.isEmpty() || messages.isEmpty()) return emptyList()
        val byUnit = rows.flatMap { timed(it, synonyms, zone) }.groupBy { it.row.unit }
        return messages.mapNotNull { m ->
            val written = m.units.distinct()
            // Pesan berisi beberapa unit, pertanyaan, atau permintaan: bukan urusan di sini.
            if (written.size > 1 || ASKING.containsMatchIn(m.text)) return@mapNotNull null
            val hits = written.ifEmpty { m.options }.distinct().flatMap { u -> byUnit[u].orEmpty().mapNotNull { t -> judge(m, t, synonyms)?.let { (score, ready) -> Hit(u, t, score, ready) } } }
            val best = hits.maxByOrNull { it.score } ?: return@mapNotNull null
            // Dua unit sama-sama cocok: tetap ditanyakan ke pengguna.
            if (written.isEmpty() && hits.any { it.unit != best.unit && it.score > best.score - 0.25 }) return@mapNotNull null
            Match(m, best.timed.row, best.unit.takeIf { written.isEmpty() }, if (m.status != BdStatus.BELUM_TERTULIS) null else if (best.ready) BdIntent.RFU else kindOf(best.timed.row.code))
        }
    }

    /** Seberapa cocok, dan apakah pesannya tentang unit yang sudah Ready; null = tidak cukup kuat. */
    private fun judge(m: Message, t: Timed, synonyms: Map<String, String>): Pair<Double, Boolean>? {
        val ready = m.status == BdStatus.RFU || m.status != BdStatus.BD && READY.containsMatchIn(m.text)
        val said = content(m.text, synonyms)
        val shared = said.count { w -> w in t.words || w.length >= 5 && t.words.any { it.length >= 5 && it.take(5) == w.take(5) } }
        val share = if (said.isEmpty() || t.words.isEmpty()) 0.0 else shared.toDouble() / min(4, min(said.size, t.words.size))
        if (ready) {
            val gap = abs(m.sentAt - (t.stop ?: return null)) / MINUTE
            return if (gap <= 45) (1.0 - gap / 90.0 + share) to true else null
        }
        val gap = abs(m.sentAt - (t.start ?: return null)) / MINUTE
        val near = 1.0 - gap / 120.0
        return when {
            // Dianggap obrolan: harus menyebut kerusakan yang sama.
            !m.asked -> if (gap <= 45 && shared > 0 && share >= 0.5) near + share else null
            gap <= 60 && share >= 0.34 && shared > 0 -> near + share
            // Unit dan statusnya tertulis, dan jamnya hampir sama.
            gap <= 20 && m.units.size == 1 && (m.status == BdStatus.BD || m.status == BdStatus.CONTINUE) -> near
            else -> null
        }?.let { it to false }
    }

    /** Biasanya satu; dua bila tidak pasti pagi yang mana. */
    private fun timed(r: SheetLogRow, synonyms: Map<String, String>, zone: ZoneId): List<Timed> {
        val day = Regex("^(\\d{2})/(\\d{2})/(\\d{4})$").find(r.date) ?: return emptyList()
        val (d, mo, y) = day.destructured
        val first = runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull()?.atTime(7, 0)?.atZone(zone)?.toInstant()?.toEpochMilli() ?: return emptyList()
        // Tanggal di sheet dimulai jam 7 pagi: jam 2.30 sudah lewat tengah malam.
        fun at(minute: Int) = first + ((minute - DAWN + DAY) % DAY) * MINUTE
        val start = minuteOf(r.start)
        val stop = minuteOf(r.stop)
        // Mulai 7:00 hampir selalu lanjutan BD kemarin, dan selesai 7:00 berarti masih BD sampai pagi.
        val from = start?.takeIf { it != DAWN }?.let(::at)
        val until = stop?.takeIf { it != DAWN }?.let(::at)
        val words = content(r.problem + " " + r.action, synonyms)
        val usual = Timed(r, from, until?.takeIf { from == null || it >= from }, words)
        // Menjelang ganti shift: di baris shift DAY, 6.34 itu pagi tanggal itu juga, bukan pagi berikutnya. Shiftnya tidak ikut di sini, jadi dua-duanya dicoba.
        if (start == null || start !in EARLY until DAWN) return listOf(usual)
        val same = from!! - DAY * MINUTE
        return listOf(usual, Timed(r, same, stop?.takeIf { it != DAWN }?.let { same + ((it - start + DAY) % DAY) * MINUTE }, words))
    }

    private fun content(text: String, synonyms: Map<String, String>): Set<String> =
        BdComponents.words(text, synonyms).filterTo(HashSet()) { w -> w.length >= 3 && w !in COMMON && !w.any(Char::isDigit) }

    /** CODE pekerjaan terjadwal di sheet: B9 service, B13 greasing, B11 B12 B14 lainnya. */
    private fun kindOf(code: String): BdIntent = when (code) {
        "B13" -> BdIntent.GREAS
        "B9", "B10", "B11", "B12", "B14" -> BdIntent.SERV
        else -> BdIntent.BD
    }

    private fun minuteOf(s: String): Int? = Regex("^(\\d{1,2})[:.](\\d{2})").find(s.trim())?.let { m -> m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt() }?.takeIf { it in 0 until DAY }

    private const val MINUTE = 60_000L
    private const val DAY = 1_440
    private const val DAWN = 420
    private const val EARLY = 300
    private val READY = Regex("\\b(ready|redy|rfu|selesai|done|normal kembali|sudah normal|bisa jalan|lanjut produksi|lanjut operasi|beres|siap operasi)\\b", RegexOption.IGNORE_CASE)
    private val ASKING = Regex("\\?|\\b(tolong|mohon|minta|kapan|berapa|gimana|bagaimana|apakah|siapa)\\b", RegexOption.IGNORE_CASE)

    /** Kata yang ada di hampir semua pesan, jadi tidak membuktikan apa-apa. */
    private val COMMON = setOf(
        "unit", "breakdown", "ready", "rfu", "continue", "running", "problem", "action", "status", "start", "finish", "location", "lokasi", "posisi", "shift", "day", "night", "code", "activity", "pak",
        "dan", "yang", "yg", "ada", "sudah", "sdh", "masih", "msh", "lagi", "untuk", "dari", "the", "and", "all", "check", "cek", "replace", "ganti", "adjust", "repair", "perbaikan", "workshop", "mekanik", "man", "power"
    )
}
