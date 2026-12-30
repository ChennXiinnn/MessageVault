package com.messagevault.app.core.sheet

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Satu pesan grup di arsip HP ini. Dipakai di HP saja, tidak pernah dikirim. */
data class ArchiveLine(val messageId: Long, val conversationId: Long, val group: String, val sender: String, val text: String, val at: Long) {
    val quote: ChatQuote get() = ChatQuote("", at, sender, group, "", text)
}

/**
 * Mencari kabar Ready sebuah unit di arsip HP ini. Website hanya menyimpan pesan yang terbaca sebagai laporan, sedangkan "918 sudah jalan ya pak" bisa
 * jadi terbaca sebagai obrolan dan tinggal di HP; pesan seperti itu tetap bisa diperiksa dari sini.
 */
object ReadyTalk {
    private val READY = Regex("\\b(?:rfu|read+y|redy|redi|siap\\s+(?:jalan|operasi|produksi|pakai)|(?:sudah|sdh|udh|udah)\\s+(?:bisa\\s+)?(?:jalan|normal|aman|beres|selesai|jadi))\\b", RegexOption.IGNORE_CASE)
    private val NOT_YET = Regex("\\b(?:belum|blm|blum|belom|tdk|tidak|gk|ga|gak)\\s+(?:bisa\\s+)?(?:rfu|read+y|siap|jalan|selesai)\\b", RegexOption.IGNORE_CASE)

    /** Sebutan jenis unit di grup → jenis di daftar unit. */
    private val TYPES = mapOf("EXCA" to "EX", "EXCAVATOR" to "EX", "BREAKER" to "RB", "DOZER" to "D", "DZ" to "D", "GRADER" to "MG")
    private val PREFIX = Regex("([A-Za-z]+)\\s*[-.:]?\\s*0*$")

    /** Kata di depan nomor yang bukan jenis unit, tetapi nomornya memang bukan nomor unit: "HM 917", "KM 21". */
    private val NOT_A_UNIT = setOf("HM", "KM", "RL", "POS", "NO POS", "SEQ", "JAM", "PKL", "PUKUL", "TGL", "TANGGAL", "PSI", "CN", "WO", "SHIFT", "CE", "RP")

    fun says(text: String): Boolean = READY.containsMatchIn(text) && !NOT_YET.containsMatchIn(text)

    /** [unit] "DT-918": pesannya menulis DT 918, dt918, atau hanya 918. Nomor dua angka harus dengan jenisnya, karena bisa jadi jam atau KM. */
    fun mentions(text: String, unit: String): Boolean {
        val number = unit.substringAfterLast('-').trimStart('0').ifEmpty { return false }
        val type = unit.substringBeforeLast('-').substringAfterLast('-').uppercase(Locale.ROOT)
        return Regex("(?<!\\d)(?<!\\d[.,:])0*$number(?!\\d|[.,:]\\d)").findAll(text).any { m ->
            val word = PREFIX.find(text.substring(0, m.range.first))?.groupValues?.get(1)?.uppercase(Locale.ROOT)
            when {
                word == null || word in NEUTRAL -> number.length > 2
                word in NOT_A_UNIT -> false
                else -> (TYPES[word] ?: word).let { it == (TYPES[type] ?: type) } || word.length > 4 && number.length > 2 && word !in TYPES
            }
        }
    }

    private val NEUTRAL = setOf("UNIT", "NO", "CODE", "KODE", "DAN", "PAK", "YG", "YANG", "INFO", "UTK", "SAMA", "UNTUK", "DGN", "DENGAN", "BD", "RFU", "IZIN", "IJIN", "NOMOR", "OK", "OKE", "SIAP", "READY", "UPDATE", "LAPOR", "BANG", "MAS", "BUAT", "TIM", "SDH", "SUDAH")

    /** Jam di sheet pada [date]; sebelum 07.00 berarti sudah lewat tengah malam. Null = tidak tertulis. */
    fun at(date: String, clock: String, zone: ZoneId): Long? {
        val d: LocalDate = SheetDate.of(date) ?: return null
        val p = clock.split(':', '.').map { it.trim().toIntOrNull() ?: return null }
        if (p.size != 2 || p[0] !in 0..23 || p[1] !in 0..59) return null
        val minutes = p[0] * 60 + p[1]
        return d.plusDays(if (minutes < DAY_START) 1 else 0).atTime(p[0], p[1]).atZone(zone).toInstant().toEpochMilli()
    }

    /** Pesan di arsip yang mungkin kabar Ready untuk [row], yang paling dekat dengan BD STOP-nya dulu. */
    fun proof(row: ReadyRow, date: String, lines: List<ArchiveLine>, zone: ZoneId): List<ArchiveLine> {
        val stop = at(date, row.stop, zone) ?: return emptyList()
        val start = (if (row.since.isEmpty()) at(date, row.start, zone) else at(row.since, "7:00", zone)) ?: (stop - 12 * HOUR)
        return lines.filter { it.at in (minOf(start, stop) - HOUR / 2)..(stop + 12 * HOUR) && says(it.text) && mentions(it.text, row.unit) }.sortedBy { kotlin.math.abs(it.at - stop) }.take(3)
    }

    /** Awal dan akhir waktu yang perlu dibaca dari arsip untuk satu TANGGAL sheet. */
    fun window(date: String, zone: ZoneId): LongRange? = at(date, "7:00", zone)?.let { (it - 24 * HOUR)..(it + 36 * HOUR) }

    /** Pesan di arsip yang belum ada di [found]: tidak pernah dikirim ke website, jadi hanya bisa dilihat di HP ini. */
    fun onlyHere(lines: List<ArchiveLine>, found: List<Found>): List<ArchiveLine> {
        val known = found.filterIsInstance<Found.InChat>().map { key(it.quote.at, it.quote.text) }.toSet()
        return lines.filter { key(it.at, it.text) !in known }
    }

    private fun key(at: Long, text: String): String = "${at / 60_000} " + text.filter { it.isLetterOrDigit() }.take(60).lowercase(Locale.ROOT)

    private const val DAY_START = 7 * 60
    private const val HOUR = 3_600_000L
}
