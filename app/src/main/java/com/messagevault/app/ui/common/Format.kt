package com.messagevault.app.ui.common

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Format tanggal & ukuran dalam Bahasa Indonesia. */
object Format {
    private val locale: Locale = Locale.forLanguageTag("id-ID")
    private val time = DateTimeFormatter.ofPattern("HH.mm", locale)
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", locale)
    private val date = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
    private val fullDate = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)
    private val dateTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm", locale)
    private val dateTimeSeconds = DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm.ss", locale)
    private val fileStamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", locale)

    private fun zone(): ZoneId = ZoneId.systemDefault()
    private fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone())

    fun time(ms: Long): String = time.format(local(ms))
    fun date(ms: Long): String = date.format(local(ms))

    /** Jam saja untuk hari ini, "kemarin 22.15", atau "22 Des 22.15". */
    fun clockDay(ms: Long): String {
        val d = local(ms).toLocalDate()
        val today = LocalDate.now(zone())
        return when (d) {
            today -> time(ms)
            today.minusDays(1) -> "kemarin ${time(ms)}"
            else -> "${listDate(ms)} ${time(ms)}"
        }
    }

    fun dateTime(ms: Long): String = dateTime.format(local(ms))
    fun dateTimeSeconds(ms: Long): String = dateTimeSeconds.format(local(ms))
    fun fileStamp(ms: Long): String = fileStamp.format(local(ms))

    /** Untuk daftar percakapan: jam (hari ini), "Kemarin", tanggal. */
    fun listStamp(ms: Long): String {
        if (ms <= 0) return ""
        val d = local(ms).toLocalDate()
        val today = LocalDate.now(zone())
        return when {
            d == today -> time(ms)
            d == today.minusDays(1) -> "Kemarin"
            d.year == today.year -> dayMonth.format(d)
            else -> date.format(d)
        }
    }

    /** "24 Des", dengan tahun bila bukan tahun ini. */
    fun listDate(ms: Long): String = local(ms).toLocalDate().let { d -> (if (d.year == LocalDate.now(zone()).year) dayMonth else date).format(d) }

    /** Pemisah tanggal di layar percakapan. */
    fun dayHeader(ms: Long): String {
        val d = local(ms).toLocalDate()
        val today = LocalDate.now(zone())
        return when (d) {
            today -> "Hari ini"
            today.minusDays(1) -> "Kemarin"
            else -> fullDate.format(d).replaceFirstChar { it.titlecase(locale) }
        }
    }

    fun dayKey(ms: Long): Long = local(ms).toLocalDate().toEpochDay()

    fun relative(ms: Long): String {
        if (ms <= 0) return "Belum pernah"
        val diff = System.currentTimeMillis() - ms
        return when {
            diff < 60_000 -> "Baru saja"
            diff < 3_600_000 -> "${diff / 60_000} menit lalu"
            diff < 86_400_000 -> "${diff / 3_600_000} jam lalu"
            else -> dateTime(ms)
        }
    }

    fun bytes(size: Long): String = when {
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> String.format(locale, "%.1f KB", size / 1024.0)
        size < 1024L * 1024 * 1024 -> String.format(locale, "%.1f MB", size / (1024.0 * 1024))
        else -> String.format(locale, "%.2f GB", size / (1024.0 * 1024 * 1024))
    }

    fun number(value: Number): String = String.format(locale, "%,d", value.toLong())

    /** Batas awal & akhir hari (zona perangkat) dari tanggal UTC hasil DatePicker. */
    fun startOfDayFromPicker(utcMillis: Long): Long =
        Instant.ofEpochMilli(utcMillis).atZone(ZoneId.of("UTC")).toLocalDate().atStartOfDay(zone()).toInstant().toEpochMilli()

    fun endOfDayFromPicker(utcMillis: Long): Long =
        Instant.ofEpochMilli(utcMillis).atZone(ZoneId.of("UTC")).toLocalDate().plusDays(1)
            .atStartOfDay(zone()).toInstant().toEpochMilli() - 1
}
