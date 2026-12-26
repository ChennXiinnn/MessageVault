package com.messagevault.app.core.otak

import java.util.Locale

/**
 * Memeriksa tulisan model bahasa, kalimat demi kalimat, sebelum terlihat pengguna. Model kecil kadang salah sebut unit atau jam, atau berjanji
 * mengerjakan sesuatu yang tidak bisa dilakukannya. Kalimat seperti itu tidak pernah ditampilkan: tulisannya berhenti di kalimat sebelumnya, atau
 * jawaban dari laporan yang dipakai.
 */
class OtakGuard(private val ask: OtakAsk) {
    private val knownUnits: Set<String>
    private val knownNumbers: Set<String>
    private val raw = StringBuilder()

    /** Bagian [raw] yang kalimatnya sudah utuh dan sudah diperiksa. */
    private var checked = 0
    private val accepted = StringBuilder()

    /** Kenapa tulisannya dihentikan; null = belum ada yang salah. */
    var why: String? = null
        private set

    /** Yang boleh terlihat sekarang. */
    val shown: String get() = tidy(accepted.toString(), cut = false).let { if (ask.writing) bare(it) else if (ask.notes.isNotEmpty() || ask.data.isNotBlank()) unsourced(it) else it }

    init {
        val given = (listOf(ask.data, ask.notes.joinToString("\n"), ask.message) + ask.history.flatMap { listOf(it.question, it.answer) }).joinToString("\n")
        knownUnits = units(given)
        knownNumbers = numbers(given) + clocks(given)
    }

    /** Menambahkan potongan tulisan; false = hentikan, kalimat terakhirnya tidak layak. */
    fun add(piece: String): Boolean {
        raw.append(piece)
        while (true) {
            val end = END.find(raw, checked)?.range?.last ?: break
            if (!accept(raw.substring(checked, end + 1))) return false
            checked = end + 1
        }
        return true
    }

    /** Tulisan akhirnya, atau null bila tidak layak ditampilkan. [cut] = terpotong batas panjang, jadi kalimat terakhirnya dibuang. */
    fun finish(cut: Boolean): String? {
        if (why == null && !cut && checked < raw.length) accept(raw.substring(checked))
        val text = shown
        if (text.length < 2 || text.none(Char::isLetter)) {
            why = why ?: "kosong"
            return null
        }
        // Berhenti di tengah hanya layak bila yang sudah terbaca bisa berdiri sendiri.
        return text.takeIf { why == null || text.length >= MIN_ALONE && !text.endsWith(":") }
    }

    private fun accept(sentence: String): Boolean {
        why = fault(sentence)
        if (why != null) return false
        accepted.append(sentence)
        return true
    }

    /** Yang salah di satu kalimat, atau null. */
    private fun fault(s: String): String? {
        val low = s.lowercase(Locale.ROOT)
        if ("<|" in s || "|>" in s) return "tanda percakapan"
        val mentioned = units(s)
        (mentioned - knownUnits).firstOrNull()?.let { return "menyebut unit yang tidak ada: $it" }
        if (mentioned.isNotEmpty()) {
            val rest = UNIT.replace(low, " ")
            (numbers(rest) - knownNumbers).firstOrNull()?.let { return "angka yang tidak ada di laporan: $it" }
            if (mentioned.any { it in ask.open } && mentioned.none { it in ask.closed } && READY.containsMatchIn(rest) && !UNSURE.containsMatchIn(rest)) return "unit yang masih BD disebut sudah selesai"
            if (mentioned.any { it in ask.closed } && mentioned.none { it in ask.open } && STILL.containsMatchIn(rest)) return "unit yang sudah RFU disebut masih BD"
        }
        if (ask.faithful) (numbers(s) - knownNumbers).firstOrNull()?.let { return "angka yang tidak ada di kalimat aslinya: $it" }
        // Jam dan jumlah laporan yang disebut tanpa unitnya juga harus ada di faktanya.
        if (!ask.writing && ask.data.isNotBlank()) COUNT.findAll(low).firstOrNull { m -> numbers(m.value).any { it !in knownNumbers } }?.let { return "jumlah yang tidak ada di laporan: ${it.value}" }
        if (!ask.writing && PROMISE.find(low)?.let { m -> !SAYING.containsMatchIn(low.substring(0, m.range.first)) } == true && !CANNOT.containsMatchIn(low)) return "menjanjikan yang tidak bisa dikerjakan"
        // Pengguna tidak melihat catatan yang diberikan ke modelnya.
        if (ask.notes.isNotEmpty() && "catatan" !in ask.message.lowercase(Locale.ROOT) && accepted.isNotEmpty() && NOTED.containsMatchIn(low)) return "menyebut catatan"
        return null
    }

    companion object {
        private const val MIN_ALONE = 24

        /** Akhir kalimat: tanda baca yang diikuti spasi, atau baris baru. "10.25" dan "No. 5" bukan akhir kalimat. */
        private val END = Regex("(?<!\\b(?:no|mis|dll|dsb|dst|hal|jl|tgl|bpk|sdr))[.!?…]+[\"”')]*(?=\\s)|\\n", RegexOption.IGNORE_CASE)

        /** "Tentu, ini daftarnya:", "Berikut pesannya:", "Saya akan buatkan sekarang.": pengantar yang tidak diminta. */
        internal fun bare(s: String): String {
            var t = s.replace(SURE, "")
            repeat(3) {
                val lead = LEAD.find(t)?.value ?: return t
                val low = lead.lowercase(Locale.ROOT)
                if (!lead.trimEnd().endsWith(":") && "anda" !in low && !low.startsWith("saya")) return t
                t = t.removePrefix(lead).trim()
            }
            return t
        }

        /** "Saya mengerti, berdasarkan catatan, aplikasinya ...": yang diminta isinya; pengguna tidak melihat catatannya. */
        internal fun unsourced(s: String): String {
            val t = s.replace(SOURCED, "").trimStart()
            return if (t.length == s.length || t.isEmpty()) s else t.replaceFirstChar { it.uppercase(Locale.ROOT) }
        }

        private val SOURCED = Regex(
            "^(?:(?:saya mengerti|baik(?:lah)?|oke|tentu)[,.] )?(?:berdasarkan|menurut|dari|sesuai)(?: (?:isi|data|informasi))?(?: di| dari| pada)? (?:catatan|laporan)(?:nya)?(?: (?:yang ada|yang tertulis|itu|ini|tersebut|saya|di laporan))*, ",
            RegexOption.IGNORE_CASE
        )

        private val NOTED = Regex("\\b(?:di|dari|pada|menurut|sesuai|seperti)(?: yang)?(?: (?:ada|tertulis))?(?: (?:di|dalam|pada))? catatan\\b")

        private val SURE = Regex("^(?:tentu(?: saja)?|baiklah|baik|oke|siap)[,!.]\\s+(?=(?:ini|berikut|saya)\\b)", RegexOption.IGNORE_CASE)
        private val LEAD = Regex(
            "^(?:(?:ini(?:lah)?|berikut(?: ini)?)\\b(?: \\S+){0,3} ?(?:daftar|pesan|contoh|kalimat|versi|hasil|tulisan|jadwal|ucapan|terjemahan|ringkasan|rencana|checklist|undangan|caption|surat)\\w*\\b|saya (?:akan |bisa |coba )?(?:buatkan|bantu|susunkan|tuliskan)\\b)[^\\n.!?:]{0,90}[.:!]\\s*",
            RegexOption.IGNORE_CASE
        )

        /** Tanda markdown dan pembuka kosong dibuang; yang terpotong dirapikan. */
        fun tidy(raw: String, cut: Boolean): String {
            var s = raw.replace("\r", "").replace(MARKS, "").replace(Regex("(?m)^#+\\s+"), "").replace(Regex("(?m)^\\s*[*•]\\s+"), "- ")
            s = s.replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
            s = s.replace(Regex("^(?:asisten|balasan|jawaban|pesan)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
            // "Anda bisa kirim pesan ini: "..."": yang diminta hanya isinya.
            Regex("^[^\n\"“:]{0,90}:\\s*[\"“]([^\"“”]{8,})[\"”]\\.?$").find(s)?.let { s = it.groupValues[1].trim() }
            if (s.length > 2 && s.first() in "\"“" && s.last() in "\"”" && s.drop(1).dropLast(1).none { it in "\"“”" }) s = s.substring(1, s.length - 1).trim()
            if (cut) {
                val end = s.indexOfLast { it in ".!?\n" }
                if (end > s.length / 3) s = s.substring(0, end + 1).trim()
            }
            return s
        }

        /** Tanda tebal dan miring di tepi kata. Yang di tengah dibiarkan: "logical_test" dan "=A2*24" bukan hiasan. */
        private val MARKS = Regex("(?<![\\p{L}\\d)])[*_]{1,3}(?=\\S)|(?<=\\S)[*_]{1,3}(?![\\p{L}\\d(])|`+")

        /** "DT 901", "dt-901", dan "DT0901" adalah unit yang sama. */
        internal fun units(s: String): Set<String> = UNIT.findAll(s).map { "${it.groupValues[1].uppercase(Locale.ROOT)} ${it.groupValues[2].trimStart('0')}" }.filter { it.substringBefore(' ') !in NOT_UNIT }.toSet()

        /** Angka dan jam, dengan titik dua disamakan dengan titik. */
        internal fun numbers(s: String): Set<String> = NUMBER.findAll(s).map { it.value.replace(':', '.').trimEnd('.').trimStart('0').ifEmpty { "0" } }.toSet()

        /** "jam 9 mlm" boleh ditulis "jam 21.00": bentuk lain dari jam yang memang disebut. */
        internal fun clocks(s: String): Set<String> = CLOCK.findAll(s.lowercase(Locale.ROOT)).flatMap { m ->
            val hour = m.groupValues[1].ifEmpty { m.groupValues[3] }.toInt()
            val minute = m.groupValues[2].ifEmpty { m.groupValues[4] }.ifEmpty { "00" }
            if (hour > 24) emptyList() else listOf(hour, (hour + 12) % 24).flatMap { h -> numbers("$h") + numbers("%02d.%s".format(h, minute)) }
        }.toSet()

        private val CLOCK = Regex("\\b(?:jam|pukul|pkl|jm)\\s*(\\d{1,2})(?:[.:](\\d{2}))?\\b|\\b(\\d{1,2})(?:[.:](\\d{2}))?\\s*(?:pagi|siang|sore|malam|mlm|am|pm)\\b")
        private val UNIT = Regex("\\b([A-Za-z]{1,3})[- ]?(\\d{2,4})\\b(?![.:,]\\d)")
        private val NOT_UNIT = setOf(
            "JAM", "KM", "HM", "NO", "SHI", "RP", "TGL", "BD", "RFU", "KE", "DI", "ADA", "DAN", "PS", "PM", "OLI", "TOP", "LOG", "KIT", "BAR", "PSI", "CM", "MM", "KG", "TON", "SAE", "HP", "API", "ISO", "V", "A", "R", "Q", "NM", "CC", "RPM", "W",
            "ATF", "TO", "CI", "CK", "CF", "SOS", "PER", "KW", "KVA", "SMA", "SMK", "JL", "RT", "RW", "BAB", "HAL", "DES", "JAN", "FEB", "MAR", "APR", "MEI", "JUN", "JUL", "AGU", "SEP", "OKT", "NOV", "DEC", "L", "X", "Y", "C", "B"
        )
        private val NUMBER = Regex("\\d+(?:[.:]\\d+)*")
        private val COUNT = Regex("\\b\\d+ (?:unit|laporan)\\b|\\bjam \\d{1,2}[.:]\\d{2}\\b|\\btinggal (?:sekitar )?\\d+ jam\\b|\\bshift [12]\\b")
        private val READY = Regex("\\b(?:sudah|telah|udah|kini|sekarang) (?:di)?(?:rfu|ready|selesai|beres|normal|siap|jadi|bisa (?:dipakai|jalan|digunakan)|diperbaiki)\\b")
        private val STILL = Regex("\\b(?:masih (?:bd|rusak|dikerjakan|diperbaiki|berhenti|menunggu)|belum (?:rfu|ready|selesai|siap))\\b")
        private val UNSURE = Regex("\\b(?:belum|kalau|bila|jika|nanti|setelah|sesudah|sampai|semoga|apakah|begitu|supaya|agar|jam mulai)\\b")
        private val PROMISE = Regex("\\bsaya (?:akan |segera |sudah |langsung |bantu |nanti |bisa )*(?:ingatkan|kirim|kirimkan|catat|catatkan|hubungi|telepon|telpon|jadwalkan|pasang|pasangkan|setel|sampaikan ke|teruskan|laporkan ke|ubah|hapus|simpan|input|masukkan|carikan di internet|pantau terus)\\b|\\bsaya (?:akan|segera|nanti|bantu) (?:cek|periksa|cari tahu|tanyakan|urus|pantau)\\b")

        /** "Anda bisa bilang bahwa laporannya segera saya kirim": kalimat untuk diucapkan pengguna, bukan janji asisten. */
        private val SAYING = Regex("\\b(?:bilang|katakan|sampaikan|ucapkan|jawab|tulis|jelaskan|misalnya|contohnya|begini|seperti)\\b|[\"“:]")
        private val CANNOT = Regex("\\b(?:tidak bisa|belum bisa|tidak dapat|tak bisa|bukan)\\b")
    }
}
