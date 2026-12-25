package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdShift
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Rentang waktu yang ditanyakan, menurut tanggal dan shift laporannya. Batas null = tidak dibatasi. */
data class ChatRange(val label: String, val from: LocalDate?, val to: LocalDate?, val shift: BdShift? = null) {
    val all: Boolean get() = from == null && to == null && shift == null

    fun has(r: BdRecord): Boolean = (from == null || r.shiftDate >= from) && (to == null || r.shiftDate <= to) && (shift == null || r.shift == shift)

    /** Rentang sepanjang ini, tepat sebelumnya; null bila tidak terbatas. */
    fun before(): ChatRange? {
        val a = from ?: return null
        val b = to ?: return null
        if (shift != null && a == b) {
            val (d, s) = BdFilter.previousShift(a, shift)
            return ChatRange("shift sebelumnya", d, d, s)
        }
        val days = java.time.temporal.ChronoUnit.DAYS.between(a, b) + 1
        return ChatRange(if (days == 1L) "sehari sebelumnya" else "$days hari sebelumnya", a.minusDays(days), b.minusDays(days), shift)
    }

    companion object {
        val ALL = ChatRange("semua laporan yang tersimpan", null, null)
        fun day(label: String, d: LocalDate, shift: BdShift? = null) = ChatRange(label, d, d, shift)
    }
}

/** Membaca waktu dari kalimat: "tadi malam", "shift 1 kemarin", "tanggal 20", "3 hari terakhir", "semua yang tersimpan". */
object ChatTime {
    private val MONTHS = listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
    private const val MONTH = "(jan|feb|peb|mar|apr|mei|may|jun|jul|agu|agt|aug|ags|sep|okt|oct|nov|nop|des|dec)[a-z]*"
    private val DAYS = mapOf(
        "senin" to DayOfWeek.MONDAY, "selasa" to DayOfWeek.TUESDAY, "rabu" to DayOfWeek.WEDNESDAY, "kamis" to DayOfWeek.THURSDAY, "jumat" to DayOfWeek.FRIDAY,
        "sabtu" to DayOfWeek.SATURDAY, "minggu" to DayOfWeek.SUNDAY
    )

    private class Rule(val pattern: Regex, val build: (MatchResult, Now) -> ChatRange?)

    private class Now(val ms: Long, val zone: ZoneId, val text: String = "") {
        val clock = Instant.ofEpochMilli(ms).atZone(zone)
        val shift = BdFilter.currentShift(ms, zone)

        /** Tanggal shift sekarang; sesudah tengah malam masih tanggal kemarin. */
        val day: LocalDate = shift.first

        /** Hari kalender; pukul 01.00 sudah tanggal baru. */
        val today: LocalDate = clock.toLocalDate()

        fun monthOf(name: String): Int = when (name.take(3)) {
            "jan" -> 1; "feb", "peb" -> 2; "mar" -> 3; "apr" -> 4; "mei", "may" -> 5; "jun" -> 6; "jul" -> 7; "agu", "agt", "aug", "ags" -> 8; "sep" -> 9; "okt", "oct" -> 10; "nov", "nop" -> 11
            else -> 12
        }

        /** Tanggal terakhir yang cocok dan sudah lewat. */
        fun date(day: Int, month: Int?, year: Int?): LocalDate? {
            if (day !in 1..31) return null
            if (month != null) {
                val y = year?.let { if (it < 100) 2000 + it else it } ?: today.year
                val d = runCatching { LocalDate.of(y, month, day) }.getOrNull() ?: return null
                return if (year == null && d > today) d.minusYears(1) else d
            }
            return generateSequence(today) { it.minusDays(1) }.take(62).firstOrNull { it.dayOfMonth == day }
        }

        /** Malam terakhir yang sudah atau sedang berjalan: pagi dan siang = malam sebelumnya. */
        fun lastNight(): LocalDate = if (shift.second == BdShift.NIGHT) day else day.minusDays(1)
    }

    private fun dm(d: LocalDate): String = "${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"

    private val RULES: List<Rule> = listOf(
        Rule(Regex("(?:dari |antara |mulai )?(?:tanggal )?(\\d{1,2})(?: $MONTH)? (?:sampai|hingga|sd|s / d|-|ke) (?:tanggal )?(\\d{1,2})(?: $MONTH)?(?= |$)")) { m, n ->
            val month = m.groupValues[4].ifEmpty { m.groupValues[2] }.takeIf { it.isNotEmpty() }?.let(n::monthOf)
            if (month == null && "tanggal" !in m.value) return@Rule null
            val b = n.date(m.groupValues[3].toInt(), month, null) ?: return@Rule null
            val a = runCatching { b.withDayOfMonth(m.groupValues[1].toInt()) }.getOrNull() ?: return@Rule null
            val from = if (a > b) a.minusMonths(1) else a
            ChatRange("${dm(from)} sampai ${dm(b)}", from, b)
        },
        Rule(Regex("(?:sejak|mulai|dari) (?:tanggal )?(\\d{1,2})(?: $MONTH)?(?= |$)")) { m, n ->
            if ("tanggal" !in m.value && m.groupValues[2].isEmpty()) return@Rule null
            n.date(m.groupValues[1].toInt(), m.groupValues[2].takeIf { it.isNotEmpty() }?.let(n::monthOf), null)?.let { ChatRange("sejak ${dm(it)}", it, n.day) }
        },
        Rule(Regex("(?:sejak|dari|mulai) kemarin")) { m, n ->
            // "lebih banyak dari kemarin" membandingkan dengan kemarin, bukan "sejak kemarin".
            if (m.value.startsWith("dari") && COMPARE.containsMatchIn(n.text)) ChatRange.day("kemarin", n.day.minusDays(1)) else ChatRange("sejak kemarin", n.day.minusDays(1), n.day)
        },
        Rule(Regex("shift (1|2|satu|dua|siang|malam|day|night|pagi)(?: (?:tanggal )?(\\d{1,2})(?: $MONTH)?(?= |$))?(?: (hari ini|kemarin|ini|tadi|lalu))?")) { m, n ->
            val shift = if (m.groupValues[1] in setOf("1", "satu", "siang", "day", "pagi")) BdShift.DAY else BdShift.NIGHT
            val name = if (shift == BdShift.DAY) "shift 1" else "shift 2"
            val date = m.groupValues[2].toIntOrNull()
            when {
                date != null -> n.date(date, m.groupValues[3].takeIf { it.isNotEmpty() }?.let(n::monthOf), null)?.let { ChatRange.day("$name tanggal ${dm(it)}", it, shift) }
                m.groupValues[4] == "kemarin" || m.groupValues[4] == "lalu" -> ChatRange.day("$name kemarin", n.day.minusDays(1), shift)
                // Shift 2 yang disebut siang hari berarti malam yang sudah lewat.
                shift == BdShift.NIGHT -> n.lastNight().let { ChatRange.day(if (it == n.day) "shift 2 ini" else "shift 2 tadi malam", it, shift) }
                else -> ChatRange.day("shift 1 hari ini", n.day, shift)
            }
        },
        Rule(Regex("kemarin malam|malam kemarin")) { _, n -> ChatRange.day("kemarin malam", n.day.minusDays(1), BdShift.NIGHT) },
        Rule(Regex("kemarin (?:siang|pagi|sore)|(?:siang|pagi|sore) kemarin")) { _, n -> ChatRange.day("kemarin siang", n.day.minusDays(1), BdShift.DAY) },
        Rule(Regex("tadi malam|semalam|malam tadi")) { _, n -> ChatRange.day("tadi malam", if (n.shift.second == BdShift.NIGHT && n.clock.hour >= 19) n.day else n.lastNight(), BdShift.NIGHT) },
        Rule(Regex("tadi (?:pagi|siang|sore)|(?:pagi|siang|sore) (?:ini|tadi)")) { _, n -> ChatRange.day("siang ini", n.day, BdShift.DAY) },
        Rule(Regex("malam ini")) { _, n -> ChatRange.day("malam ini", n.day, BdShift.NIGHT) },
        Rule(Regex("shift (?:lalu|sebelumnya|kemarin|tadi|sebelum ini|barusan)")) { _, n -> BdFilter.previousShift(n.shift.first, n.shift.second).let { ChatRange.day("shift sebelumnya", it.first, it.second) } },
        Rule(Regex("shift (?:ini|sekarang|saya)")) { _, n -> ChatRange.day("shift ini", n.shift.first, n.shift.second) },
        Rule(Regex("(?:kemarin lusa|lusa kemarin|kemarin dulu)")) { _, n -> n.day.minusDays(2).let { ChatRange.day("${dm(it)}", it) } },
        Rule(Regex("(\\d{1,2}|dua|tiga|empat|lima) hari (?:yang )?lalu")) { m, n -> n.day.minusDays(count(m.groupValues[1]).toLong()).let { ChatRange.day(dm(it), it) } },
        Rule(Regex("(\\d{1,2}|dua|tiga|empat|lima|tujuh|sepuluh) hari(?: (?:terakhir|belakangan|ini|ke belakang))?")) { m, n ->
            count(m.groupValues[1]).takeIf { it in 1..92 }?.let { ChatRange("$it hari terakhir", n.day.minusDays(it - 1L), n.day) }
        },
        Rule(Regex("(\\d{1,2}|dua|tiga|empat) minggu(?: (?:terakhir|belakangan|ini))?")) { m, n -> (count(m.groupValues[1]) * 7).takeIf { it in 1..92 }?.let { ChatRange("$it hari terakhir", n.day.minusDays(it - 1L), n.day) } },
        Rule(Regex("hari ini|seharian|sehari ini")) { _, n -> ChatRange.day("hari ini", n.day) },
        Rule(Regex("minggu (?:lalu|kemarin|sebelumnya)")) { _, n -> ChatRange("minggu lalu", n.day.minusDays(13), n.day.minusDays(7)) },
        Rule(Regex("minggu ini|seminggu(?: (?:ini|terakhir))?|sepekan|semingguan")) { _, n -> ChatRange("7 hari terakhir", n.day.minusDays(6), n.day) },
        Rule(Regex("bulan (?:lalu|kemarin|sebelumnya)")) { _, n -> YearMonth.from(n.day).minusMonths(1).let { ChatRange("bulan ${MONTHS[it.monthValue - 1]}", it.atDay(1), it.atEndOfMonth()) } },
        Rule(Regex("bulan ini")) { _, n -> ChatRange("bulan ini", n.day.withDayOfMonth(1), n.day) },
        Rule(Regex("sebulan(?: (?:ini|terakhir))?")) { _, n -> ChatRange("30 hari terakhir", n.day.minusDays(29), n.day) },
        Rule(Regex("bulan $MONTH")) { m, n ->
            val month = n.monthOf(m.groupValues[1])
            val y = YearMonth.of(if (month > n.day.monthValue) n.day.year - 1 else n.day.year, month)
            ChatRange("bulan ${MONTHS[month - 1]}", y.atDay(1), y.atEndOfMonth())
        },
        Rule(Regex("(?<!\\S)(\\d{1,2}) ?[/-] ?(\\d{1,2}) ?[/-] ?(\\d{2,4})(?!\\S)")) { m, n -> n.date(m.groupValues[1].toInt(), m.groupValues[2].toInt().takeIf { it in 1..12 }, m.groupValues[3].toInt())?.let { ChatRange.day(dm(it), it) } },
        Rule(Regex("(?:tanggal )?(\\d{1,2}) $MONTH(?: (\\d{4}))?(?= |$)")) { m, n -> n.date(m.groupValues[1].toInt(), n.monthOf(m.groupValues[2]), m.groupValues[3].toIntOrNull())?.let { ChatRange.day(dm(it), it) } },
        Rule(Regex("tanggal (\\d{1,2})(?: ?/ ?(\\d{1,2}))?(?= |$)")) { m, n -> n.date(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 }, null)?.let { ChatRange.day(dm(it), it) } },
        Rule(Regex("(?:hari )?(senin|selasa|rabu|kamis|jumat|sabtu)(?: (?:lalu|kemarin|ini|tadi))?|hari minggu(?: (?:lalu|kemarin))?")) { m, n ->
            val want = DAYS[m.groupValues[1].ifEmpty { "minggu" }]
            generateSequence(n.day) { it.minusDays(1) }.take(7).firstOrNull { it.dayOfWeek == want }?.let { ChatRange.day("${m.groupValues[1].ifEmpty { "minggu" }} ${dm(it)}", it) }
        },
        Rule(Regex("kemarin")) { _, n -> ChatRange.day("kemarin", n.day.minusDays(1)) },
        Rule(Regex("(?:sekarang|saat ini|lagi jalan)")) { _, n -> ChatRange.day("shift ini", n.shift.first, n.shift.second) }
    )

    private val COMPARE = Regex("\\b(?:lebih|naik|turun|bandingkan|meningkat|berkurang|banyakan|beda)\\b")
    private val EVERYTHING = Regex("semua|selama ini|sejauh ini|dari awal|sepanjang|simpan|keseluruhan|arsip")

    private fun count(w: String): Int = w.toIntOrNull() ?: when (w) {
        "dua" -> 2; "tiga" -> 3; "empat" -> 4; "lima" -> 5; "tujuh" -> 7; "sepuluh" -> 10
        else -> 1
    }

    /** Hasil membaca waktu: rentangnya menurut urutan disebut, dan sisa kalimat tanpa kata waktunya. */
    class Found(val ranges: List<ChatRange>, val rest: String) {
        val first: ChatRange? get() = ranges.firstOrNull()
    }

    fun find(text: ChatText, now: Long, zone: ZoneId): Found {
        val n = Now(now, zone, text.spelled)
        var s = text.spelled
        val hits = ArrayList<Pair<Int, ChatRange>>()
        for (rule in RULES) {
            var from = 0
            while (hits.size < 3) {
                val m = rule.pattern.find(s, from) ?: break
                val bounded = (m.range.first == 0 || !s[m.range.first - 1].isLetterOrDigit()) && (m.range.last == s.length - 1 || !s[m.range.last + 1].isLetterOrDigit())
                val range = if (bounded) rule.build(m, n) else null
                if (range == null) {
                    from = m.range.first + 1
                    continue
                }
                hits += m.range.first to range
                s = s.replaceRange(m.range, " ".repeat(m.value.length))
                from = 0
            }
        }
        val ranges = hits.sortedBy { it.first }.map { it.second }
        val rest = s.replace(Regex("\\s+"), " ").trim()
        if (ranges.isEmpty() && EVERYTHING.containsMatchIn(s)) return Found(listOf(ChatRange.ALL), rest.replace(EVERYTHING, " ").replace(Regex("\\s+"), " ").trim())
        return Found(ranges, rest)
    }

    fun shiftNow(now: Long, zone: ZoneId): ChatRange = Now(now, zone).let { ChatRange.day("shift ini", it.shift.first, it.shift.second) }
    fun date(d: LocalDate): String = dm(d)
}
