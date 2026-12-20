package com.messagevault.app.core.stats

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Perhitungan statistik sederhana untuk grafik (tanpa angka perkiraan: hanya dari data yang terekam). */
object StatsMath {

    /** Jumlah kejadian per jam (0–23) menurut zona perangkat. */
    fun hourHistogram(times: List<Long>, zone: ZoneId): IntArray {
        val out = IntArray(24)
        for (t in times) out[Instant.ofEpochMilli(t).atZone(zone).hour]++
        return out
    }

    /** Jumlah kejadian per hari untuk [days] hari terakhir (termasuk hari ini), urut dari yang terlama. */
    fun dailyCounts(times: List<Long>, zone: ZoneId, days: Int, now: Long): List<Pair<LocalDate, Int>> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.minusDays((days - 1).toLong())
        val counts = IntArray(days)
        for (t in times) {
            val d = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
            if (d.isBefore(start) || d.isAfter(today)) continue
            counts[(d.toEpochDay() - start.toEpochDay()).toInt()]++
        }
        return (0 until days).map { start.plusDays(it.toLong()) to counts[it] }
    }

    /**
     * Jumlah penonton kumulatif sejak Status diunggah, pada batas menit tertentu.
     * Waktu tayang sebelum waktu unggah (selisih jam/zona) diabaikan.
     */
    fun cumulativeSincePost(
        postedAt: Long,
        viewTimes: List<Long>,
        checkpointsMinutes: List<Int> = listOf(15, 30, 60, 120, 240, 480, 720, 1440)
    ): List<Pair<Int, Int>> {
        val deltas = viewTimes.map { (it - postedAt) / 60_000L }.filter { it >= 0 }.sorted()
        return checkpointsMinutes.map { cp -> cp to deltas.count { it <= cp } }
    }

    fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    /** Jam dengan kejadian terbanyak, atau null bila kosong. */
    fun peakHour(histogram: IntArray): Int? {
        val max = histogram.maxOrNull() ?: return null
        if (max == 0) return null
        return histogram.indexOfFirst { it == max }
    }
}
