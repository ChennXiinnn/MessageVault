package com.messagevault.app.core.status

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * Mengubah teks waktu yang tampil di layar WhatsApp menjadi epoch millis.
 *
 * Contoh yang dikenali: "Hari ini 10.23", "Hari ini, 10.23", "Kemarin pukul 22.10", "Today, 10:23 AM",
 * "Yesterday at 9:41 PM", "10.23", "Baru saja", "5 menit yang lalu", "2 hours ago", "20/12/26 10.23".
 *
 * Bentuk lain dikembalikan null: waktu TIDAK ditebak.
 */
object TimeExpressionParser {

    enum class Precision { CLOCK, RELATIVE }

    data class Parsed(val epochMillis: Long, val precision: Precision)

    private val TODAY = listOf("hari ini", "today", "hoy", "hoje", "heute", "aujourd'hui", "aujourd’hui", "oggi")
    private val YESTERDAY = listOf("kemarin", "yesterday", "ayer", "ontem", "gestern", "hier", "ieri")
    private val NOW_WORDS = setOf("baru saja", "just now", "ahora", "agora", "gerade eben", "à l'instant", "à l’instant", "adesso", "now", "sekarang")

    private const val CLOCK = """(\d{1,2})[:.](\d{2})(?:\s*([ap])\.?\s?m\.?)?"""
    private val DAY_WORDS = (TODAY + YESTERDAY).joinToString("|") { Regex.escape(it) }
    private const val CONNECTOR = """(?:,|\s)\s*(?:pukul|pkl\.?|jam|at|a las|às|um|à|alle)?\s*"""

    private val DAY_THEN_CLOCK = Regex("""^($DAY_WORDS)$CONNECTOR$CLOCK$""")
    private val CLOCK_THEN_DAY = Regex("""^$CLOCK\s*,?\s*($DAY_WORDS)$""")
    private val CLOCK_ONLY = Regex("""^$CLOCK$""")
    private val DATE_CLOCK = Regex("""^(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{2,4})\s*,?\s*(?:pukul\s*|at\s*)?$CLOCK$""")
    private val MINUTES_AGO = Regex("""^(\d{1,3})\s*(?:menit|mnt|min|mins|minute|minutes|minuto|minutos|minuten|minutes?)\.?\s*(?:yang\s+)?(?:lalu|ago|atrás|atras|her)?$""")
    private val MINUTES_AGO_PREFIX = Regex("""^(?:hace|vor|il y a)\s+(\d{1,3})\s*(?:min|minutos|minuten|minutes)\.?$""")
    private val HOURS_AGO = Regex("""^(\d{1,2})\s*(?:jam|j|hour|hours|hr|hrs|h|hora|horas|stunde|stunden|heure|heures)\.?\s*(?:yang\s+)?(?:lalu|ago|atrás|atras|her)?$""")
    private val HOURS_AGO_PREFIX = Regex("""^(?:hace|vor|il y a)\s+(\d{1,2})\s*(?:h|horas?|stunden?|heures?)\.?$""")

    /** Normalisasi spasi khusus (U+202F, U+00A0) dan huruf kecil. */
    fun normalize(text: String): String =
        text.replace('\u202F', ' ').replace('\u00A0', ' ').replace('\u2009', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase(Locale.ROOT)

    /** true jika teks berbentuk ekspresi waktu yang dikenali (tanpa perlu waktu "sekarang"). */
    fun isTimeLike(text: String?): Boolean {
        if (text.isNullOrBlank() || text.length > 40) return false
        val t = normalize(text)
        if (t in NOW_WORDS) return true
        return DAY_THEN_CLOCK.matches(t) || CLOCK_THEN_DAY.matches(t) || validClockOnly(t) || DATE_CLOCK.matches(t) ||
            MINUTES_AGO.matches(t) || MINUTES_AGO_PREFIX.matches(t) || HOURS_AGO.matches(t) || HOURS_AGO_PREFIX.matches(t)
    }

    private fun validClockOnly(t: String): Boolean {
        val m = CLOCK_ONLY.matchEntire(t) ?: return false
        return toLocalTime(m.groupValues[1], m.groupValues[2], m.groupValues[3]) != null
    }

    /**
     * @param nowMillis waktu sekarang (dipakai untuk "hari ini", "kemarin", dan waktu relatif).
     * Waktu jam tanpa keterangan hari yang lebih dari 5 menit di masa depan dianggap kemarin,
     * karena daftar penonton Status hanya berisi waktu yang sudah lewat.
     */
    fun parse(text: String?, nowMillis: Long, zone: ZoneId): Parsed? {
        if (text.isNullOrBlank() || text.length > 40) return null
        val t = normalize(text)
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val today = now.toLocalDate()

        if (t in NOW_WORDS) return Parsed(nowMillis, Precision.RELATIVE)

        (MINUTES_AGO.matchEntire(t) ?: MINUTES_AGO_PREFIX.matchEntire(t))?.let { m ->
            val minutes = m.groupValues[1].toLongOrNull() ?: return null
            return Parsed(nowMillis - minutes * 60_000L, Precision.RELATIVE)
        }
        (HOURS_AGO.matchEntire(t) ?: HOURS_AGO_PREFIX.matchEntire(t))?.let { m ->
            val hours = m.groupValues[1].toLongOrNull() ?: return null
            return Parsed(nowMillis - hours * 3_600_000L, Precision.RELATIVE)
        }

        DAY_THEN_CLOCK.matchEntire(t)?.let { m ->
            val date = if (m.groupValues[1] in YESTERDAY) today.minusDays(1) else today
            val time = toLocalTime(m.groupValues[2], m.groupValues[3], m.groupValues[4]) ?: return null
            return clock(date, time, zone)
        }
        CLOCK_THEN_DAY.matchEntire(t)?.let { m ->
            val date = if (m.groupValues[4] in YESTERDAY) today.minusDays(1) else today
            val time = toLocalTime(m.groupValues[1], m.groupValues[2], m.groupValues[3]) ?: return null
            return clock(date, time, zone)
        }
        CLOCK_ONLY.matchEntire(t)?.let { m ->
            val time = toLocalTime(m.groupValues[1], m.groupValues[2], m.groupValues[3]) ?: return null
            var candidate = today.atTime(time).atZone(zone).toInstant().toEpochMilli()
            if (candidate > nowMillis + FUTURE_TOLERANCE) {
                candidate = today.minusDays(1).atTime(time).atZone(zone).toInstant().toEpochMilli()
            }
            return Parsed(candidate, Precision.CLOCK)
        }
        DATE_CLOCK.matchEntire(t)?.let { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            var year = m.groupValues[3].toInt()
            if (year < 100) year += 2000
            val amPm = m.groupValues[6]
            // Urutan bawaan hari/bulan (Indonesia & sebagian besar dunia). AM/PM menandakan gaya AS (bulan/hari).
            val (day, month) = when {
                a > 12 -> a to b
                b > 12 -> b to a
                amPm.isNotEmpty() -> b to a
                else -> a to b
            }
            val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
            val time = toLocalTime(m.groupValues[4], m.groupValues[5], amPm) ?: return null
            return clock(date, time, zone)
        }
        return null
    }

    private fun clock(date: LocalDate, time: LocalTime, zone: ZoneId) =
        Parsed(date.atTime(time).atZone(zone).toInstant().toEpochMilli(), Precision.CLOCK)

    private fun toLocalTime(h: String, m: String, amPm: String?): LocalTime? {
        var hour = h.toIntOrNull() ?: return null
        val minute = m.toIntOrNull() ?: return null
        if (minute !in 0..59) return null
        when (amPm?.lowercase(Locale.ROOT)) {
            "a" -> {
                if (hour !in 1..12) return null
                if (hour == 12) hour = 0
            }
            "p" -> {
                if (hour !in 1..12) return null
                if (hour != 12) hour += 12
            }
            else -> if (hour !in 0..23) return null
        }
        return LocalTime.of(hour, minute)
    }

    private const val FUTURE_TOLERANCE = 5 * 60_000L
}
