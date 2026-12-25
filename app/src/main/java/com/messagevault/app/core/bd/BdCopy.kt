package com.messagevault.app.core.bd

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Teks salinan untuk ditempel ke alat Base Control (bagian 7.1 & 9.7):
 * `[JJ.MM, H/B/TTTT] Nama: teks asli`, satu pesan per blok, urut waktu kirim, tanpa baris tambahan.
 * Teks aslinya disalin apa adanya; sebutan @nama, judul satu baris, dan tanda tanya dibaca sendiri oleh alat
 * (versi 23 Desember 2026 atau lebih baru).
 *
 * Yang berbeda hanya tiga hal, dan selalu ditulis di laporannya: kode unit yang tidak ditulis baku diganti kode yang sudah dipastikan
 * ("Exa 950" menjadi "EX-950"), pemisah label berhias ("NO UNIT <=> …") ditulis ":", dan "per jam sekarang" ditulis jam pesannya dikirim,
 * karena alat tidak membacanya.
 */
object BdCopy {

    data class Adjusted(val text: String, val adjustments: List<String>)

    data class Block(val sentAt: Long, val sender: String?, val text: String)

    private val DECORATED = Regex("\\s*[<>~-]*[:=][:=<>~]*")

    /**
     * [chosen] = kode yang dipilih pengguna untuk laporan yang unitnya belum terbaca; [typed] = tulisan unit yang meragukan itu, bila ada.
     * [readings] = tulisan yang sudah dibaca asisten → kode bakunya. [clock] = jam pesannya dikirim, untuk "per jam sekarang". [source] = dari
     * mana kode [chosen] berasal.
     */
    fun adjust(
        original: String, chosen: String? = null, typed: String? = null, readings: List<Pair<String, String>> = emptyList(), clock: String? = null, source: String = "pilihan Anda"
    ): Adjusted {
        val timed = clock?.let { BdNow.replace(original, it) }
        val lines = (timed?.first ?: original).split('\n').toMutableList()
        val labels = lines.map { BdFilter.labelOf(BdFilter.normalize(it).lowercase(Locale.ROOT))?.first }
        val notes = ArrayList<String>()
        var mark: String? = null
        for (i in lines.indices) {
            if (labels[i] == null) continue
            val sep = DECORATED.find(lines[i]) ?: continue
            if (sep.value.none { it == '<' || it == '>' }) continue
            mark = mark ?: sep.value.trim()
            lines[i] = lines[i].replaceRange(sep.range, " :")
        }
        val unitLine = labels.indexOf(BdFilter.Field.UNIT)
        // "920 ban bocor" dengan unit pilihan DT-920: nomornya diganti kodenya, bukan ditulis dua kali.
        val loose = typed ?: chosen?.substringAfterLast('-')?.let { number -> BdFilter.bareNumber(BdFilter.normalize(original).lowercase(Locale.ROOT))?.takeIf { it.trimStart('0') == number } }
        val fixes = readings + listOfNotNull(chosen?.let { loose.orEmpty() to it })
        for ((raw, code) in fixes) {
            val by = if (code == chosen) " ($source)" else ""
            val value = unitLine.takeIf { it >= 0 }?.let { lines[it].substring(DECORATED.find(lines[it])!!.range.last + 1).trim() }
            val pattern = raw.takeIf { it.isNotBlank() }?.let { r -> Regex("(?<![\\p{L}\\d])" + r.trim().split(Regex("\\s+")).joinToString("[\\s*_~]+") { Regex.escape(it) } + "(?!\\d)", RegexOption.IGNORE_CASE) }
            when {
                value != null && (code == chosen || pattern?.containsMatchIn(value) == true) -> {
                    val head = lines[unitLine].substring(0, DECORATED.find(lines[unitLine])!!.range.last + 1)
                    // Tulisan aslinya tetap ikut, di dalam kurung.
                    lines[unitLine] = "$head $code" + if (value.any { it.isLetterOrDigit() }) " ($value)" else ""
                    notes += if (value.any { it.isLetterOrDigit() }) "unit \"$value\" ditulis $code$by" else "unit $code$by ditambahkan"
                }
                pattern != null && lines.any { pattern.containsMatchIn(it) } -> {
                    val at = lines.indexOfFirst { pattern.containsMatchIn(it) }
                    notes += "\"${pattern.find(lines[at])!!.value}\" ditulis $code$by"
                    lines[at] = pattern.replaceFirst(lines[at], code)
                }
                // Formulir tanpa baris unit: kode di depan judulnya membuat alat membaca dua laporan, jadi ditulis sebagai baris sendiri.
                labels.count { it != null } >= 2 -> {
                    lines += "UNIT : $code"
                    notes += "baris \"UNIT : $code\"$by ditambahkan di akhir"
                }
                else -> {
                    lines[0] = "$code ${lines[0]}"
                    notes += "kode unit $code$by ditambahkan di depan"
                }
            }
        }
        timed?.let { (_, found) -> notes += "\"${found.first().written}\" ditulis jam $clock, jam pesannya dikirim" }
        if (mark != null) notes += "tanda \"$mark\" ditulis \":\" supaya terbaca alat Base Control"
        return Adjusted(lines.joinToString("\n"), notes)
    }

    /** Nama pengirim: tanpa titik dua & @, maksimal 40 karakter, kosong menjadi "Tanpa Nama". */
    fun cleanName(name: String?): String =
        name.orEmpty().replace(":", "").replace("@", "").replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
            .take(40).trim().ifEmpty { "Tanpa Nama" }

    fun block(b: Block, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(b.sentAt).atZone(zone)
        val prefix = "[%02d.%02d, %d/%d/%d] %s: ".format(t.hour, t.minute, t.dayOfMonth, t.monthValue, t.year, cleanName(b.sender))
        return prefix + b.text.trim('\n')
    }

    /** Semua blok, urut waktu kirim, dipisah baris baru saja. */
    fun join(blocks: List<Block>, zone: ZoneId): String =
        blocks.sortedBy { it.sentAt }.joinToString("\n") { block(it, zone) }
}

/** Aturan penggabungan kasus khusus (9.5), logika murni. */
object BdMerge {
    /** Jarak maksimal teks lanjutan sesudah foto berketerangan judul (6.5). */
    const val FOLLOW_UP_WINDOW_MS = 10 * 60_000L

    /** "Pesan sama" bila huruf & angkanya sama dalam 24 jam (teks panjang, mis. laporan berformat). */
    const val SAME_TEXT_WINDOW_MS = 24 * 60 * 60_000L

    /**
     * Teks pendek ("DT 901 ready") bisa benar-benar terulang untuk kejadian berbeda di hari yang sama,
     * jadi hanya digabung bila jaraknya paling lama 2 jam. Akurasi lebih penting: lebih baik tampil dua kali
     * daripada satu laporan hilang.
     */
    const val SHORT_TEXT_WINDOW_MS = 2 * 60 * 60_000L
    const val LONG_TEXT_KEY = 40

    fun windowFor(key: String): Long = if (key.length >= LONG_TEXT_KEY) SAME_TEXT_WINDOW_MS else SHORT_TEXT_WINDOW_MS

    /** Pesan lanjutan 6.4 untuk foto 6.5: pengirim & grup sama, judul (unit + jenis) sama, dalam 10 menit sesudahnya. */
    fun isFollowUp(
        photo: BdResult, photoSender: String, photoGroup: Long, photoAt: Long,
        next: BdResult, nextSender: String, nextGroup: Long, nextAt: Long
    ): Boolean =
        photo.detailFollows && !next.detailFollows && photoGroup == nextGroup &&
            photoSender.trim().equals(nextSender.trim(), ignoreCase = true) &&
            nextAt >= photoAt && nextAt - photoAt <= FOLLOW_UP_WINDOW_MS &&
            photo.titleUnit != null && photo.titleUnit == next.titleUnit && photo.titleKind == next.titleKind

    fun sameText(keyA: String, atA: Long, keyB: String, atB: Long): Boolean =
        keyA.isNotEmpty() && keyA == keyB && kotlin.math.abs(atA - atB) <= windowFor(keyA)
}
