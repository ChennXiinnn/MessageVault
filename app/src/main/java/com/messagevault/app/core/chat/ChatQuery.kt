package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdLexicon
import com.messagevault.app.core.bd.BdTokenKind
import com.messagevault.app.core.bd.BdUnitSense

/** Isian yang ditemukan di satu kalimat: unit, waktu, jenis, kata yang dicari, orang, dan jumlah yang diminta. */
class ChatQuery(
    val text: ChatText, val units: List<String>, val ranges: List<ChatRange>, val rest: List<String>, val category: BdCategory?, val words: List<String>, val person: String?, val limit: Int?,
    /** Jenis unit yang disebut tanpa nomor: "exa yang masih BD" → EX dan RB. */
    val types: Set<String> = emptySet(),
    /** Tidak ada isi lain selain jenisnya: "unit dt", "exa". */
    val onlyType: Boolean = false,
    /** Kata yang menyebut jenisnya, seperti ditulis pengguna. */
    private val typeWords: Set<String> = emptySet()
) {
    /** "ada berapa dt" → "ada berapa unit": maksud kalimatnya sama untuk semua jenis, jadi dikenali dari kalimat umumnya. */
    fun general(typed: String): String = typeWords.sortedByDescending { it.length }
        .fold(typed) { s, w -> s.replace(Regex("(?<![\\p{L}\\d])" + w.split(' ').joinToString("[ -]+") { Regex.escape(it) } + "(?![\\p{L}\\d])", RegexOption.IGNORE_CASE), "unit") }
        .replace(Regex("\\bunit(?: unit)+\\b", RegexOption.IGNORE_CASE), "unit")

    val range: ChatRange? get() = ranges.firstOrNull()

    /** Tidak ada isi lain selain waktu, jenis, atau unitnya ("kalau kemarin?", "yang RFU?"). */
    val bare: Boolean get() = rest.all { it in LINK }

    companion object {
        private val CATEGORY = mapOf(
            "bd" to BdCategory.BD, "rusak" to BdCategory.BD, "continue" to BdCategory.CONTINUE, "lanjut" to BdCategory.CONTINUE, "rfu" to BdCategory.RFU, "ready" to BdCategory.RFU, "selesai" to BdCategory.RFU,
            "service" to BdCategory.SERVICE, "greasing" to BdCategory.GREASING, "inspeksi" to BdCategory.GREASING, "running" to BdCategory.RUNNING
        )

        /** Penghubung yang tidak membawa isi sendiri; kalimat lanjutan sering hanya berisi ini dan satu isian baru. */
        private val LINK = setOf("kalau", "bagaimana", "yang", "untuk", "terus", "lalu", "dan", "itu", "tadi", "ada", "dengan", "di", "dari", "saja", "coba", "lihat", "tampil", "apa", "berapa", "nya", "kah", "sih", "dong", "iya", "pak", "bos", "ini", "unit", "laporan", "khusus", "sama", "juga", "masih", "?")

        private val STOP: Set<String> = (
            "unit apa saja yang berapa ada laporan tolong tampil lihat cari beri tahu mana dimana di ke dan atau ini itu tadi hari shift kemarin minggu bulan sekarang semua jumlah sudah masih belum pernah kena karena dengan untuk nya kah kapan jam terakhir lalu sebelumnya daftar list " +
                "siapa kenapa problem semalam tanggal sebut bagaimana info coba sih dong iya pak bang saat seminggu sebulan rekap saya kamu mau tanya bisa boleh kalau maka jadi begitu begini seperti juga lagi sering paling terbanyak terlama lama rata status kondisi kabar cerita jelas baru terbaru " +
                "nama kata berisi menyebut tulisan pesan grup banyak sedikit kali masuk keluar asisten bos mas bu min halo selamat pagi siang sore malam oke terima dulu nih tuh deh kok lah punya tidak bukan jangan cuma hanya lebih kurang dari sama tentang soal mengenai terkait per tiap setiap antara sampai hingga sejak mulai " +
                "dikerjakan mekanik lokasi komponen part kerusakan salin input simpan periksa ragu yakin lengkap bandingkan naik turun hasil isi data buat tepat pintar belajar ajar latih contoh maksud salah jawab mengerti teratas besar kecil buah orang bagian baik iyah tadinya sudahkah kira hitung selisih menunggu " +
                "terbuka open menggantung perhatikan prioritas utama penting diperhatikan didahulukan dulukan seluruh total cek detail muncul terjadi dilaporkan lapor kirim ingin perlu harus akan telah agar supaya sangat sekali seberapa hampir sekitar kepada oleh pada dalam luar atas bawah lain lainnya sisa sisanya yaitu adalah merupakan apakah siapakah kerja waktu orangnya jalan beroperasi #nl ? :"
            ).split(' ').toSet()

        private val COUNTED = setOf("laporan", "unit", "terbaru", "terakhir", "teratas", "besar", "bd", "rfu", "problem", "kerusakan", "mekanik", "pesan", "buah")
        private val NOT_UNIT_BEFORE = setOf("shift", "tanggal", "km", "top", "hm", "jam", "service", "ps", "pm", "no", "nomor", "rp", "sekitar")
        private val NOT_UNIT_AFTER = COUNTED + setOf("hari", "jam", "minggu", "bulan", "kali", "persen", "menit", "orang", "liter", "ton", "psi", "km")

        fun of(text: ChatText, f: ChatFacts, personHint: Boolean = false): ChatQuery {
            val time = ChatTime.find(text, f.now, f.zone)
            val rest = time.rest.split(' ').filter { it.isNotBlank() }
            val written = text.tokens.filter { it.kind == BdTokenKind.UNIT }.mapNotNull { BdFilter.unitCodeOf(it.text, f.prefixes) }.distinct()
            var limit: Int? = null
            val byNumber = ArrayList<String>()
            for ((i, w) in rest.withIndex()) {
                val n = w.toIntOrNull() ?: continue
                val prev = rest.getOrNull(i - 1)
                val next = rest.getOrNull(i + 1)
                if (next in COUNTED && n in 1..50 || prev == "top") limit = n
                else if (written.isEmpty() && w.length in 2..4 && prev !in NOT_UNIT_BEFORE && next !in NOT_UNIT_AFTER) unitNumbered(w, f)?.let { byNumber += it }
            }
            val units = written.ifEmpty { byNumber.distinct() }
            val unitTokens = text.tokens.filter { it.kind == BdTokenKind.UNIT }.flatMap { it.text.split(' ', '-') }.toSet()
            val category = rest.firstNotNullOfOrNull { CATEGORY[it] }
            val content = rest.filter { it.length > 1 && it !in STOP && it !in CATEGORY && it !in unitTokens && it.none(Char::isDigit) }.distinct()
            // Nama dicari dari tulisan aslinya, karena perbaikan ejaan bisa mengubahnya menjadi kata lain.
            val raw = text.tokens.filter { it.isWord && it.text.length >= 3 && !ChatWords.known(it.text) && ChatWords.canonical(it.text) !in STOP }.map { it.text }.distinct()
            fun isName(w: String) = w in f.names || (personHint && f.knowledge?.name(w)?.let { it.person != null || it.options.isNotEmpty() } == true)
            val named = raw.filter(::isName).ifEmpty { if (personHint) raw.filter { ChatWords.canonical(it) in content } else emptyList() }
            val person = named.takeIf { it.isNotEmpty() }?.joinToString(" ")
            val taken = named.map(ChatWords::canonical).toSet() + named
            val kinds = if (units.isEmpty()) typesIn(text, f.prefixes) else emptyMap()
            val kindWords = kinds.keys.flatMap { it.split(' ') }.flatMap { listOf(it, ChatWords.canonical(it)) }.toSet()
            val words = content.filter { it !in taken && it !in kindWords }
            return ChatQuery(text, units, time.ranges, rest, category, words, person, limit, kinds.values.flatten().flatMapTo(LinkedHashSet()) { BdKnowledge.family(it) },
                onlyType = kinds.isNotEmpty() && time.ranges.isEmpty() && text.tokens.all { t -> t.kind == BdTokenKind.MARK || t.isWord && (t.text in kindWords || ChatWords.canonical(t.text) in BESIDE_TYPE) },
                typeWords = kinds.keys)
        }

        private val BESIDE_TYPE = setOf("unit", "alat", "semua", "yang", "untuk", "khusus", "saja")

        /** Sebutan jenis unit dan kodenya: "exa" → EX, "dump truck" → DT. Dua kata didahulukan, supaya "water truck" tidak ikut dibaca truk. */
        private fun typesIn(text: ChatText, taught: Collection<String>): Map<String, List<String>> {
            val words = text.tokens.filter { it.isWord && it.text.length > 1 }.map { it.text }
            val out = LinkedHashMap<String, List<String>>()
            var i = 0
            while (i < words.size) {
                val pair = words.getOrNull(i + 1)?.let { words[i] + " " + it }
                val two = pair?.let { BdUnitSense.typesNamed(it, taught) }
                if (two != null) out[pair] = two else BdUnitSense.typesNamed(words[i], taught)?.let { out[words[i]] = it }
                i += if (two != null) 2 else 1
            }
            return out
        }

        /** "901" saja cukup bila hanya satu unit bernomor itu yang pernah dilaporkan (atau ada di daftar unit). */
        private fun unitNumbered(w: String, f: ChatFacts): String? {
            val n = w.trimStart('0')
            return f.units.filter { it.substringAfterLast('-') == n }.singleOrNull() ?: f.knowledge?.unitsNumbered(n.toIntOrNull() ?: return null)?.singleOrNull()
        }
    }
}
