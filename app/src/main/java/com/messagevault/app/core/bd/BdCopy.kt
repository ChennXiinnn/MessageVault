package com.messagevault.app.core.bd

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Teks salinan untuk ditempel ke alat Base Control (bagian 7.1 & 9.7):
 * `[JJ.MM, H/B/TTTT] Nama: teks asli`, satu pesan per blok, urut waktu kirim, tanpa baris tambahan.
 * Penyesuaian kecil dilakukan supaya alat versi sekarang tidak membuang laporan (7.10); setiap penyesuaian
 * dicatat dan ditampilkan. Teks asli di arsip tidak pernah diubah.
 */
object BdCopy {

    data class Adjusted(val text: String, val adjustments: List<String>)

    data class Block(val sentAt: Long, val sender: String?, val text: String)

    fun adjust(
        original: String,
        confirmedReport: Boolean,
        prefixUnit: String? = null,
        extraUnitPrefixes: Collection<String> = emptyList()
    ): Adjusted {
        var text = original.replace("\r\n", "\n").replace('\r', '\n').trim('\n')
        val notes = ArrayList<String>()

        if (prefixUnit != null) {
            text = "$prefixUnit $text"
            notes += "kode unit $prefixUnit (saran yang Anda pilih) ditambahkan di depan"
        }
        if (text.contains('@')) {
            text = text.replace("@", "")
            notes += "tanda @ dihapus, namanya tetap"
        }

        // Judul + kode unit di baris pertama ("Laporan BD DT 901 rem blong"): teks mulai kode unit pindah ke baris baru.
        val lines = text.split('\n').toMutableList()
        val firstIdx = lines.indexOfFirst { it.isNotBlank() }
        if (firstIdx >= 0 && BdFilter.isTitleLine(lines[firstIdx])) {
            val line = lines[firstIdx]
            val m = BdFilter.unitPatternFor(extraUnitPrefixes).find(line.lowercase(Locale.ROOT))
            if (m != null && m.range.first > 0 && line.length == line.lowercase(Locale.ROOT).length) {
                val head = line.substring(0, m.range.first).trimEnd()
                val tail = line.substring(m.range.first).trimStart()
                if (head.isNotBlank()) {
                    lines[firstIdx] = head
                    lines.add(firstIdx + 1, tail)
                    text = lines.joinToString("\n")
                    notes += "judul & kode unit di baris pertama dipisah: \"${tail.take(30)}\" pindah ke baris baru"
                }
            }
        }

        if (confirmedReport) {
            val trimmed = text.trimEnd()
            if (trimmed.endsWith("?")) {
                text = trimmed.trimEnd('?', ' ')
                notes += "tanda tanya di akhir dihapus (sudah Anda konfirmasi sebagai laporan)"
            }
        }
        return Adjusted(text, notes)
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
