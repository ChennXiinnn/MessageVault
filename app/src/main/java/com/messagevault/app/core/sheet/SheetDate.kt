package com.messagevault.app.core.sheet

import java.time.LocalDate
import java.util.Locale

/** Tanggal seperti di sheet, "27/12/2026". Yang tidak berbentuk begitu dibiarkan apa adanya, bukan ditebak. */
object SheetDate {
    private val DAYS = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")
    private val SHAPE = Regex("(\\d{1,2})/(\\d{1,2})/(\\d{4})")

    fun of(text: String): LocalDate? = SHAPE.matchEntire(text.trim())?.let { m -> runCatching { LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull() }

    fun text(d: LocalDate): String = String.format(Locale.ROOT, "%02d/%02d/%04d", d.dayOfMonth, d.monthValue, d.year)

    fun plus(text: String, days: Long): String = of(text)?.let { text(it.plusDays(days)) } ?: text

    /** "Minggu"; kosong bila bukan tanggal. */
    fun day(text: String): String = of(text)?.let { DAYS[it.dayOfWeek.value - 1] }.orEmpty()

    /** "Minggu 27/12". */
    fun title(text: String): String = "${day(text)} ${text.take(5)}".trim()

    /** Yang terbaru dulu. */
    val NEWEST_FIRST: Comparator<String> = Comparator { a, b -> (of(b) ?: LocalDate.MIN).compareTo(of(a) ?: LocalDate.MIN) }
}
