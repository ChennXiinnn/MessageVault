package com.messagevault.app.core.otak

import java.util.Locale

/**
 * Memeriksa tulisan model bahasa sebelum ditampilkan. Model kecil kadang salah sebut unit atau jam, atau berjanji mengerjakan sesuatu yang tidak
 * bisa dilakukannya; yang seperti itu tidak pernah ditampilkan, dan jawaban dari laporan yang dipakai.
 */
object OtakGuard {
    /** [text] null = tidak layak ditampilkan, karena [why]. */
    class Verdict(val text: String?, val why: String? = null)

    /** [open] dan [closed] = unit yang masih berhenti dan yang sudah RFU, dalam bentuk "DT 901". [cut] = tulisannya terpotong batas panjang. */
    fun check(raw: String, ask: OtakAsk, open: Set<String> = emptySet(), closed: Set<String> = emptySet(), cut: Boolean = false): Verdict {
        val text = tidy(raw, cut)
        if (text.length < 2 || text.none(Char::isLetter)) return Verdict(null, "kosong")
        val given = (listOf(ask.data, ask.message) + ask.history.flatMap { listOf(it.question, it.answer) }).joinToString("\n")
        val knownUnits = units(given)
        val knownNumbers = numbers(given)
        for (s in sentences(text)) {
            val mentioned = units(s)
            (mentioned - knownUnits).firstOrNull()?.let { return Verdict(null, "menyebut unit yang tidak ada: $it") }
            if (mentioned.isNotEmpty()) {
                val rest = UNIT.replace(s, " ")
                (numbers(rest) - knownNumbers).firstOrNull()?.let { return Verdict(null, "angka yang tidak ada di laporan: $it") }
                val low = rest.lowercase(Locale.ROOT)
                if (mentioned.any { it in open } && mentioned.none { it in closed } && READY.containsMatchIn(low) && !UNSURE.containsMatchIn(low)) return Verdict(null, "unit yang masih BD disebut sudah selesai")
                if (mentioned.any { it in closed } && mentioned.none { it in open } && STILL.containsMatchIn(low)) return Verdict(null, "unit yang sudah RFU disebut masih BD")
            }
            if (!ask.writing && PROMISE.containsMatchIn(s.lowercase(Locale.ROOT)) && !CANNOT.containsMatchIn(s.lowercase(Locale.ROOT))) return Verdict(null, "menjanjikan yang tidak bisa dikerjakan")
        }
        return Verdict(text)
    }

    /** Tanda baca markdown, kalimat pengantar kosong, dan kalimat terakhir yang terpotong dibuang. */
    fun tidy(raw: String, cut: Boolean): String {
        var s = raw.replace("\r", "").replace(Regex("[*_#`]{1,3}(?=\\S)|(?<=\\S)[*_`]{1,3}"), "").replace(Regex("(?m)^#+\\s*"), "").replace(Regex("(?m)^\\s*[*•]\\s+"), "- ")
        s = s.replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
        s = s.replace(Regex("^(?:asisten|balasan|jawaban|pesan)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
        if (s.length > 2 && s.first() in "\"“" && s.last() in "\"”" && s.drop(1).dropLast(1).none { it in "\"“”" }) s = s.substring(1, s.length - 1).trim()
        if (cut) {
            val end = s.indexOfLast { it in ".!?\n" }
            if (end > s.length / 3) s = s.substring(0, end + 1).trim()
        }
        return s
    }

    private fun sentences(s: String): List<String> = s.split(Regex("(?<=[.!?])\\s+|\\n")).filter { it.isNotBlank() }
    private fun units(s: String): Set<String> = UNIT.findAll(s).map { "${it.groupValues[1].uppercase(Locale.ROOT)} ${it.groupValues[2].trimStart('0')}" }.filter { it.substringBefore(' ') !in NOT_UNIT }.toSet()

    /** Angka dan jam, dengan titik dua disamakan dengan titik. */
    private fun numbers(s: String): Set<String> = NUMBER.findAll(s).map { it.value.replace(':', '.').trimEnd('.').trimStart('0').ifEmpty { "0" } }.toSet()

    private val UNIT = Regex("\\b([A-Za-z]{2,3})[- ]?(\\d{2,4})\\b")
    private val NOT_UNIT = setOf("JAM", "KM", "HM", "NO", "SHI", "RP", "TGL", "BD", "RFU", "KE", "DI", "ADA", "DAN", "PS", "PM", "OLI", "TOP", "LOG", "KIT", "BAR", "PSI", "CM", "MM", "KG", "TON", "SAE", "HP")
    private val NUMBER = Regex("\\d+(?:[.:]\\d+)*")
    private val READY = Regex("\\b(?:sudah|telah|udah|kini|sekarang) (?:di)?(?:rfu|ready|selesai|beres|normal|siap|jadi|bisa (?:dipakai|jalan|digunakan)|diperbaiki)\\b")
    private val STILL = Regex("\\b(?:masih (?:bd|rusak|dikerjakan|diperbaiki|berhenti|menunggu)|belum (?:rfu|ready|selesai|siap))\\b")
    private val UNSURE = Regex("\\b(?:belum|kalau|bila|jika|nanti|setelah|sesudah|sampai|semoga|apakah|begitu|supaya|agar|jam mulai)\\b")
    private val PROMISE = Regex("\\bsaya (?:akan |segera |sudah |langsung |bantu |nanti )*(?:ingatkan|kirim|kirimkan|catat|catatkan|hubungi|telepon|telpon|jadwalkan|pasang|pasangkan|setel|sampaikan ke|teruskan|laporkan ke|ubah|hapus|simpan|input|masukkan|carikan di internet)\\b")
    private val CANNOT = Regex("\\b(?:tidak bisa|belum bisa|tidak dapat|tak bisa|bukan)\\b")
}
