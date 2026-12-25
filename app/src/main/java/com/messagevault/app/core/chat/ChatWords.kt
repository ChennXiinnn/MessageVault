package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdLexicon
import com.messagevault.app.core.bd.BdText
import com.messagevault.app.core.bd.BdToken
import com.messagevault.app.core.bd.BdTokenKind
import com.messagevault.app.core.bd.BdTokens

/** Satu kalimat obrolan yang sudah dirapikan: kata baku, unit, angka, dan tandanya. */
class ChatText(val original: String, val tokens: List<BdToken>, val words: List<String>, val question: Boolean) {
    /** Kata baku saja, dirangkai lagi dengan spasi; dipakai aturan yang mencari frasa. */
    val plain: String = words.joinToString(" ")

    /** Seperti [plain], tetapi angka, jam, dan tanggalnya tetap seperti yang ditulis. Dipakai untuk membaca waktu. */
    val spelled: String = tokens.mapNotNull { t ->
        when (t.kind) {
            BdTokenKind.WORD -> ChatWords.canonical(t.text)
            BdTokenKind.LINE -> null
            else -> t.text
        }
    }.joinToString(" ")
    fun has(vararg w: String): Boolean = w.any { it in words }
    fun find(pattern: Regex): MatchResult? = pattern.find(plain)
    fun matches(pattern: Regex): Boolean = pattern.containsMatchIn(plain)
}

/** Ejaan percakapan → kata baku. Melengkapi [BdLexicon], yang kosakatanya untuk pesan grup. Tidak memuat nama orang. */
object ChatWords {
    private val SLANG: Map<String, String> = buildMap {
        fun m(to: String, vararg from: String) = from.forEach { put(it, to) }
        m("saya", "gue", "gua", "gw", "ane", "awak", "beta", "aku", "ku", "akuu", "sya", "sy")
        m("kamu", "anda", "lu", "lo", "loe", "elu", "ente", "kau", "situ", "km", "kmu", "kamuu", "engkau", "dirimu", "kalian", "antum")
        m("mau", "ingin", "pengen", "pingin", "kepingin", "kepengen", "hendak", "pengin", "ingn", "mo", "mw", "maw", "ngin")
        m("tanya", "bertanya", "nanya", "nanyak", "tanyain", "nanyain", "menanyakan", "tanyakan", "ditanyakan", "ditanya", "tnya", "tanyak", "bertnya", "brtanya", "pertanyaan", "pertanyaanku", "pertanyaannya")
        m("tahu", "tau", "taw", "tahukah", "taukah", "ketahui", "mengetahui")
        m("lihat", "liat", "melihat", "lihatkan", "liatin", "ngeliat", "lihatin", "nampak")
        m("beri", "kasih", "kasi", "berikan", "kasihkan", "memberi", "memberikan", "kash")
        m("tampil", "tampilkan", "tampilin", "tunjukkan", "tunjukin", "tunjukan", "perlihatkan", "munculkan", "tampilkn")
        m("jelas", "jelaskan", "jelasin", "terangkan", "jabarkan", "uraikan")
        m("cerita", "ceritakan", "ceritain", "critakan"); m("cari", "carikan", "cariin", "mencari", "temukan")
        m("sebut", "sebutkan", "sebutin"); m("buat", "buatkan", "bikin", "bikinkan", "bikinin", "buatin", "membuat")
        m("jawab", "dijawab", "menjawab", "jawaban", "jawabannya", "jawabanmu", "jawabnya", "balas", "dibalas", "balasan", "balasannya", "membalas")
        m("ajar", "ajari", "mengajari", "ngajarin", "ajarin", "mengajar", "diajari", "diajarin", "ajarkan", "mengajarkan")
        m("latih", "melatih", "latihan", "dilatih", "berlatih", "melatihmu"); m("belajar", "belajarmu", "blajar", "pelajari", "mempelajari", "dipelajari")
        m("pintar", "pinter", "cerdas", "cerdik", "jago", "ahli", "expert", "mahir", "pandai", "canggih"); m("bodoh", "bego", "goblok", "tolol", "dungu", "oon", "payah")
        m("tepat", "akurat", "akurasi", "ketepatan", "ketepatannya", "akurasinya")
        m("rekap", "rekapan", "rekapnya", "rekp", "ringkasan", "rangkuman", "ringkas", "rangkum", "resume", "summary", "simpulkan", "kesimpulan", "ringkaskan", "rangkumkan", "ikhtisar")
        m("jumlah", "banyaknya", "total", "totalnya", "jumlahnya"); m("sering", "seringnya", "tersering", "kerap", "sringg", "sring", "serng")
        m("paling", "plg", "palng", "ter"); m("terbanyak", "terbanyaknya", "kebanyakan"); m("terlama", "terlamanya")
        m("bandingkan", "banding", "perbandingan", "dibanding", "dibandingkan", "daripada", "compare", "vs", "versus")
        m("salin", "salin", "copy", "kopi", "copas", "salinkan", "copykan", "menyalin", "nyalin", "nyalinnya", "dicopy", "disalin", "kopikan", "dikopi", "copi", "terkirim", "terkirimnya")
        m("input", "diinput", "inputkan", "menginput", "inputan"); m("simpan", "tersimpan", "disimpan", "menyimpan", "simpanan", "nyimpan")
        m("semua", "seluruh", "seluruhnya", "keseluruhan", "semuanya", "smuanya", "sluruh", "segala"); m("saja", "aja", "sj", "doang", "sja")
        m("contoh", "contohnya", "misal", "misalnya", "seumpama", "contohkan"); m("seperti", "kayak", "kyk", "kek", "macam", "mirip", "semacam", "sprt", "sperti")
        m("begini", "gini", "bgini"); m("begitu", "gitu", "bgitu", "gtu"); m("dong", "donk", "dongg"); m("sekali", "banget", "bgt", "bngt")
        m("grup", "grupnya", "group", "grub"); m("pesan", "pesannya", "chat", "chatnya", "chatting", "chatan", "message"); m("asisten", "assisten", "asistennya", "assistant", "asistenku", "aiku")
        m("maksud", "maksudnya", "maksudku", "maksutnya", "mksd", "mksud"); m("salah", "keliru", "slah", "kesalahan"); m("nyambung", "nyambungg", "connect")
        m("mengerti", "ngerti", "paham", "memahami", "mudeng", "mengertii", "fhm", "phm"); m("terakhir", "trakhir", "terkhir", "paling_akhir"); m("terbaru", "terkini", "teranyar", "barusan", "baru_saja")
        m("pernah", "prnah"); m("riwayat", "sejarah", "histori", "history", "rekam"); m("rata", "rerata", "ratarata", "average", "avg"); m("lama", "lamanya", "durasi", "lma")
        m("kemarin", "kemaren", "kmrn", "kmarin", "kemren", "kmren", "kemarn"); m("minggu", "mingu", "pekan", "week"); m("bulan", "bln", "buln"); m("hari", "hri", "hr"); m("tanggal", "tgl", "tggl"); m("semalam", "smalam", "smlm")
        m("kapan", "kpan", "kapankah"); m("siapa", "siapakah", "sapa", "spa", "siapaa"); m("apa", "apakah", "ap", "apaa", "apaan", "apasaja"); m("mana", "manakah", "yangmana"); m("berapa", "berapakah", "brapa", "brp", "brpa")
        m("kenapa", "mengapa", "knp", "knapa", "napa", "ngapa", "kenapakah"); m("bagaimana", "gimana", "gmn", "gmana", "bgmn", "gimna", "bagaimanakah", "gemana", "gmna")
        m("dimana", "dmn", "dimna", "dmana"); m("hapus", "hapuskan", "delete", "bersihkan", "clear"); m("batal", "batalkan", "urungkan", "undo", "cancel", "balikin", "kembalikan")
        m("lupa", "lupakan", "lupain"); m("masuk", "masukkan", "masukan", "masukin", "dimasukkan", "memasukkan", "msuk", "dimasukan"); m("saring", "saring", "disaring", "tersaring", "filter", "difilter", "menyaring", "memfilter", "filternya")
        m("pembuat", "pencipta", "perancang", "developer", "pengembang", "penciptamu", "pembuatmu"); m("buka", "bukain", "bukakan", "bukak")
        m("terima", "makasih", "makasi", "trims", "thanks", "thx", "tks", "tq", "suwun", "trimakasih", "terimakasih", "tengkyu", "mksih", "mksh"); m("halo", "hallo", "hello", "helo", "haloo", "hi", "hai", "hay", "hei", "hey", "alo", "woi", "oi", "oy", "hloo")
        m("oke", "ok", "okay", "okey", "okee", "okeh"); m("iya", "ya", "yaa", "yoi", "yes", "yup", "yap", "yess", "iyaa", "iyah"); m("bukan", "bkn", "bukn", "bukannya", "bukanlah"); m("jangan", "jgn", "jngan", "janganlah")
        m("laporan", "lpran", "lapran", "laporn", "laporanya", "laproan", "lporan", "laporannya", "laporanku", "laporanmu", "report", "reports", "lap"); m("whatsapp", "wa", "wasap", "watsap", "whatsap", "wassap")
        m("mekanik", "mekaniknya", "mekanix", "mknk", "teknisi", "montir"); m("problem", "problemnya", "masalah", "masalahnya", "keluhan", "keluhannya", "trouble", "penyebab", "penyebabnya", "sebab", "sebabnya", "gara_gara", "kendala"); m("kerusakan", "kerusakannya")
        m("lokasi", "lokasinya", "tempat", "tempatnya", "posisi", "posisinya", "area", "daerah"); m("status", "statusnya", "kondisi", "kondisinya", "keadaan", "situasi", "situasinya", "keadaannya"); m("kabar", "kabar", "kabarnya", "kabarmu"); m("komponen", "komponennya", "component", "komponenya")
        m("part", "sparepart", "partnya", "barang", "barangnya", "sukucadang"); m("dikerjakan", "mengerjakan", "kerjakan", "ngerjain", "dikerjain", "menangani", "ditangani", "dipegang", "pegang", "memperbaiki", "garap", "digarap")
        m("lengkap", "lengkapnya", "kelengkapan", "dilengkapi", "melengkapi", "lengkapi"); m("ragu", "ragukan", "meragukan", "diragukan", "bimbang", "raguraguu"); m("yakin", "yakinnya", "keyakinan"); m("periksa", "diperiksa", "memeriksa", "cek", "dicek", "ngecek", "check", "pengecekan", "mengecek")
    }

    private val STEM_TAIL = Regex("(nya|lah|kah|kan|mu|ku|in|an|i)$")
    private val STEM_HEAD = Regex("^(memper|diper|meng|menge|meny|men|mem|me|ber|ter|di|ke|se|nge|ng|peng|pem|pen|pe)")

    /** Kata baku untuk satu kata obrolan; ejaan percakapan dulu, lalu ejaan lapangan. */
    fun canonical(word: String): String {
        SLANG[word]?.let { return it }
        val known = BdLexicon.canonical(word)
        if (known != word || BdLexicon.isKnown(word)) return SLANG[known] ?: known
        // "laporannyaa", "unitnya": akhiran dilepas hanya bila kata dasarnya memang dikenal.
        for (tail in listOf("nya", "lah", "kah", "ku", "mu")) if (word.length > tail.length + 3 && word.endsWith(tail)) {
            val base = word.dropLast(tail.length)
            SLANG[base]?.let { return it }
            if (BdLexicon.isKnown(base)) return BdLexicon.canonical(base)
        }
        return word
    }

    fun known(word: String): Boolean = word in SLANG || word in SLANG_VALUES || BdLexicon.isKnown(word)

    private val SLANG_VALUES: Set<String> = SLANG.values.toSet()

    /** Kata dasar kira-kira; hanya dipakai sebagai ciri tambahan, tidak pernah ditampilkan. */
    fun stem(word: String): String {
        var w = word
        if (w.length > 5) w = w.replace(STEM_TAIL, "")
        if (w.length > 5) w = w.replaceFirst(STEM_HEAD, "")
        return if (w.length >= 3) w else word
    }

    /** "bisa tidak DT 907 selesai hari ini": pertanyaan walau tanpa tanda tanya. "Tidak bisa hidup" bukan. */
    private val ASKED = Regex("^(?:(?:kira-kira|pak|terus|jadi) )?(?:bisa|boleh|aman|mungkin|perlu) (?:tidak|tdk|gak|ga|nggak|enggak)\\b|^(?:apakah|bisakah|bolehkah|mungkinkah|perlukah)\\b", RegexOption.IGNORE_CASE)

    fun read(text: String, prefixes: Collection<String> = emptyList()): ChatText {
        val tokens = BdTokens.split(BdText.of(text), prefixes)
        val words = ArrayList<String>(tokens.size)
        for (t in tokens) when (t.kind) {
            BdTokenKind.WORD -> words += canonical(t.text)
            BdTokenKind.LINE -> words += "#nl"
            BdTokenKind.MARK -> if (t.text == "?" || t.text == ":") words += t.text
            else -> words += t.key
        }
        return ChatText(text, tokens, words, text.trimEnd().endsWith("?") || ASKED.containsMatchIn(text.trimStart()))
    }
}
