package com.messagevault.app.core.bd

import java.util.Locale

/**
 * Tulisan lapangan yang tidak baku tetapi artinya pasti: "jm 10.40", "perjam 10.40", "jam10.40", "jam 10,40", "jam 1040", "redy", dan kabar
 * tambahan di belakang masalahnya ("rem blong, unit aman di pinggir jalan, driver Beni"). Aturannya sama dengan alat Base Control dan website,
 * supaya HP dan website tidak membaca pesan yang sama dengan hasil berbeda.
 */
object BdWriting {
    // ------------------------------------------------------------------ cara menulis jam

    /** Teks yang jamnya sudah ditulis baku. [notes] = angka jam yang diubah, selalu disebut di alasannya. */
    class Tidy(val text: String, val notes: List<String>)

    private const val L = "(?<![\\p{L}\\d])"
    private const val R = "(?![\\p{L}\\d])"
    private const val HOUR = "(?:jam|pukul|pkl)"
    private const val ANY_HOUR = "(?:jam|jm|jamm+|pukul|pkl)"
    private const val CLOCK = "\\d{1,2}[.:;]\\d{2}(?!\\d)"

    /** "jam 10 20 menit lagi" bukan jam 10.20. */
    private const val NOT_TIME = "(?!\\d|[.:,;]\\d|\\s*(?:menit|mnt|jam|unit|km|hm|ton|liter|ltr|orang|org|pcs|ritase|rit|x|%))"
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val READY = rx("$L(?:reddy|redy|rady|raedy|readi|reday|rdy)$R")
    private val RFU = rx("${L}r\\.\\s?f\\.\\s?u\\b\\.?")
    private val DONE = rx("$L(?:udh|sudh|sdah|sudha|suda)$R")

    /** "08.15 s/d 10.40": "d 10" di dalamnya bukan unit D-10. */
    private val UNTIL = rx("${L}s\\s*/\\s*d(?=\\s*(?:$HOUR\\s*)?$CLOCK)")
    private val GLUED = rx("${L}pe?r(?=(?:jam|jm|pukul|pkl)\\s*[.:]?\\s*\\d)")
    private val SHORT = rx("$L(?:jm|jamm+)(?=\\s*[.:]?\\s*\\d)")
    private val STUCK = rx("$L($HOUR)(?=\\d)")
    private val SPLIT = rx("$L($HOUR)\\s*[:.]?\\s*(\\d{1,2})(?:\\s*[,;]\\s*|\\s+)(\\d{2})$NOT_TIME")
    private val SOLID = rx("$L($HOUR)\\s*[:.]?\\s*(\\d{1,2})(\\d{2})$NOT_TIME")
    /** "siap jalan per jam 10.40": kata depan. "patah per jam 10.40" adalah pegasnya. */
    private val PER = rx("(?<!\\b(?:patah|putus|lepas|copot|retak|bengkok|ganti|pasang|daun|anak|baut|klem|las|cek)\\s{1,3})${L}per\\s+(?=$HOUR\\s+\\d)")
    private val BEFORE = rx("$L(?:(?:terhitung|pada|pas|tepat)\\s+)+(?=(?:(?:mulai|sejak|dari|per)\\s+)*$HOUR\\s)")

    /** "ready mulai jam 10.40": jam unitnya siap, bukan jam mulai BD. */
    private val SINCE = rx("$L(ready|rfu|normal|operasi|beroperasi|jalan|produksi|hauling|pakai|dipakai|ya|use)([^\\p{L}\\d\\n]*)(?:(?:mulai|sejak|dari)\\s+)+(?=(?:per\\s+)?$HOUR\\s+\\d|$CLOCK)")
    private val ANY_CLOCK = Regex(CLOCK)

    /** Null bila tidak ada yang perlu dibetulkan. */
    fun tidy(text: String?): Tidy? {
        if (text.isNullOrEmpty()) return null
        val notes = ArrayList<String>()
        val out = text.split('\n').joinToString("\n") { line -> if (BdFilter.labelOf(line.lowercase(Locale.ROOT)) != null) line else tidyLine(line, notes) }
        return if (out == text) null else Tidy(out, notes.distinct())
    }

    private fun tidyLine(line: String, notes: MutableList<String>): String {
        fun time(m: MatchResult): String {
            val h = m.groupValues[2].toInt()
            val min = m.groupValues[3]
            if (h > 23 || min.toInt() > 59) return m.value
            val written = m.value.substring(m.groupValues[1].length).trim(' ', ':', '.')
            notes += "jam \"$written\" dibaca $h.$min"
            return "${m.groupValues[1]} $h.$min"
        }
        var s = line.replace(READY, "ready").replace(RFU, "rfu").replace(DONE, "sudah").replace(UNTIL, "sampai").replace(GLUED, "").replace(SHORT, "jam").replace(STUCK, "$1 ")
        s = SPLIT.replace(s, ::time)
        s = SOLID.replace(s, ::time).replace(BEFORE, "").replace(PER, "")
        if (ANY_CLOCK.findAll(s).count() == 1) s = s.replace(SINCE, "$1$2")
        return s
    }

    // ------------------------------------------------------------------ yang bukan isi laporan

    private val ODD_TIME = Regex("${L}(?:pe?r)?$ANY_HOUR\\s*[:.]?\\s*\\d{1,2}(?:\\s*[.:,;]\\s*|\\s+)?\\d{2}$NOT_TIME(?:\\s*wi(?:ta|b|t)$R)?")
    private val PLAIN_TIME = Regex("$HOUR\\s+$CLOCK")
    private val LEAD_IN = Regex("$L(?:(?:terhitung|pada|pas|tepat|mulai|sejak|dari)\\s+)+(?=(?:per\\s+)?(?:$ANY_HOUR(?![\\p{L}])|$CLOCK|tadi$R|sekarang$R|skrg$R))|${L}per(?=\\s+$CLOCK)|(?<!\\b(?:patah|ganti|pasang|daun|lepas|putus|anak|retak|bengkok)\\s)${L}per(?=\\s+(?:sekarang|skrn?g|saat\\s+ini)$R)|${L}(?:saat|detik|menit)\\s+ini$R|${L}baru\\s+(?:saja|aja|sj)$R|(?<=ready\\s)to\\s+use$R")

    /** Letak kata-kata jam yang tidak baku dan kata depannya di teks yang sudah dinormalkan: tidak ikut menjadi problem atau tindakan. */
    internal fun noise(norm: String): List<IntRange> =
        ODD_TIME.findAll(norm).filter { !PLAIN_TIME.matches(it.value) }.map { it.range }.toList() + LEAD_IN.findAll(norm).map { it.range } +
            // "rem blong, unit tidak bisa lanjut": hanya bila kerusakannya memang disebut.
            CANNOT_GO_ON.findAll(norm).map { it.range }.toList().let { r -> if (r.isNotEmpty() && hasContent(CANNOT_GO_ON.replace(norm, " "))) r else emptyList() }

    // ------------------------------------------------------------------ kabar tambahan

    /** Kabar tentang unit, orang, dan tempatnya. Satu kata di luar daftar ini sudah cukup supaya bagiannya tetap ditulis. */
    private val TALK: Set<String> = ("sudah sdh udah udh dah telah baru barusan tadi sekarang skrg saat ini itu lagi kembali langsung lgsg lanjut lanjutkan terus trus tetap masih akan mau segera dulu dl dlu juga jg saja aja sj " +
        "pun dan atau yang yg untuk utk buat bagi agar supaya biar jadi karena krn dengan dgn sama oleh dari dr di d ke k pada per nya kan lah nih deh dong kok sih kah bisa boleh dapat siap sedia silahkan silakan silakhan slhkan monggo " +
        "mohon tolong tlg harap minta dimohon ditunggu tunggu menunggu nunggu ayo mari unit unitnya driver drivernya operator operatornya opr opt op sopir sopirnya supir supirnya pengawas pengawasnya gl foreman spv kami kita saya beliau " +
        "orang orangnya bersangkutan pak pk bapak bu ibu bos boss bang bg mas ndan komandan kak bro min gan admin all semua rekan tim team ya yah iya bawa dibawa ambil diambil jemput dijemput pakai dipakai pake dipake guna gunakan digunakan " +
        "operasi operasikan dioperasikan beroperasi pengoperasian jalan jalankan dijalankan berjalan naik turun keluar masuk pindah dipindah dipindahkan parkir parkiran diparkir terparkir standby stanby standbay stand by merapat geser digeser " +
        "serah terima serahkan diserahkan menyerahkan kunci kuncinya ada berada posisi posisinya lokasi area office kantor ws workshop bengkel mess info infokan diinfokan informasi informasikan diinformasikan infonya kabar kabari dikabari " +
        "hubungi dihubungi sampaikan disampaikan beritahu diberitahu beritahukan lapor laporkan dilaporkan laporan laporannya update diupdate detail detailnya data foto fotonya menyusul susul kirim dikirim terkirim grup group wa whatsapp japri " +
        "sheet input diinput catat dicatat maintenance menuju otw arah berangkat meluncur pit front loading loadingan dumping hauling produksi muat muatan rit ritase kerja bekerja crusher quarry tambang jetty port disposal shift siang malam " +
        "pagi sore besok hari aman terkendali lancar normal baik bagus oke ok sip siip mantap gas gass gaskan gaspol tempur running runing ready rfu done selesai beres kelar clear finish tidak tdk tak gak nggak kendala masalah nihil kasih " +
        "terimakasih makasih mksh trims thanks thx tks alhamdulillah syukur hati mekanik mekaniknya mek montir belum blm blom datang izin ijin arahan arahannya petunjuk petunjuknya penanganan bantuan bantuannya bantu dibantu tindak " +
        "tindaklanjut ditindaklanjuti kosong kosongan bermuatan penuh full monitor dimonitor copy cc off stop berhenti sementara dilokasi tempat sana sini situ pinggir tepi menghalangi halangi perlu butuh").split(' ').toSet()

    private const val NOT = "(?:tidak|tdk|tak|gak|gk|ga|nggak|ngga|enggak|kurang|krg|belum|blm)"
    private val NO_TROUBLE = Regex("$L(?:no|zero|nihil|tanpa|$NOT\\s+ada(?:\\s+lagi)?)\\s+(?:problem|trouble|masalah|kendala|kerusakan|temuan)\\p{L}*")
    private val BY_TEAM = Regex("$L(?:oleh|sama|by|dgn|dengan|dari|dr)\\s+(?:tim|team|mekanik|orang)\\p{L}*(?:\\s+(?:tyre|tire|ban|elektrik|electric|electrical|las|welder|hydraulic|hidrolik|engine|service|greasing|workshop))*")

    /** "minta tyre man", "mohon mekanik elektrik merapat". */
    private val CALLS = Regex("$L(?:minta|mohon|tolong|butuh|perlu|panggil|cc)\\s+(?:(?:tim|team|mekanik)\\s+)?(?:tyre\\s?man|tyreman|mekanik\\p{L}*|tyre|elektrik|electric|electrical|welder|las|hydraulic|hidrolik)$R")

    /** "ban bocor. minta tyre man": yang diminta datang, bukan bagian kerusakannya. */
    private val CREW = Regex("(?:(?:tim|team|mekanik)\\s+)?(?:tyre\\s?man|tyreman|elektrik|electrical|welder|mekanik)")

    /** "unit tidak bisa lanjut": akibatnya, bukan kerusakannya, dan bukan status CONTINUE. */
    internal val CANNOT_GO_ON = Regex("$L(?:(?:jadi|sehingga|makanya)\\s+)?(?:unit(?:nya)?\\s+)?$NOT\\s+(?:(?:bisa|dapat|mau)\\s+)?(?:di\\s?)?lanjut(?:kan)?$R(?:\\s+(?:jalan|operasi|hauling|kerja|produksi|muat)$R)?")
    private val WEAK = Regex("$L$NOT\\s+(?:bisa|mau|dapat|berfungsi|fungsi|nyala|menyala|hidup|jalan|naik|turun|masuk|keluar|normal|aman|bagus|baik|lancar|enak|pas|ok|oke|kuat|dingin|menahan|nahan|pakem|kerja|bekerja)$R")
    private val UNIT_CODE by lazy { BdFilter.unitPatternFor() }
    private val PLACE_NUMBER = Regex("$L(?:km|ce|cb|cw|cute|chute)\\s*\\d*$R")
    private val NOT_LETTERS = Regex("[^\\p{L}\\d]+")
    private val SUFFIX = Regex("(?:nya|lah)$")

    /** "tidak bisa", "kurang dingin": bukan kabar biasa. [text] huruf kecil. */
    internal fun weak(text: String): Boolean = WEAK.containsMatchIn(text.replace(CANNOT_GO_ON, " ").replace(NO_TROUBLE, " "))

    /** Seluruhnya kabar: "sudah bisa dibawa", "unit aman di pinggir jalan", "info ke drivernya". */
    fun isTalk(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT).replace(CANNOT_GO_ON, " ").replace(NO_TROUBLE, " ").replace(BY_TEAM, " ").replace(CALLS, " ")
        if (WEAK.containsMatchIn(t)) return false
        return t.replace(UNIT_CODE, " ").replace(PLACE_NUMBER, " ").split(NOT_LETTERS).filter { it.isNotEmpty() }.all { w -> w in TALK || w.replace(SUFFIX, "") in TALK }
    }

    /** Ada kerusakan, pekerjaan, atau bagian unit di dalamnya. */
    private fun hasContent(text: String, groups: Set<BdLexicon.Group> = CONTENT): Boolean {
        val t = text.lowercase(Locale.ROOT)
        if (weak(t)) return true
        val words = t.split(NOT_LETTERS).filter { it.isNotEmpty() }
        val keys = words.map(BdLexicon::canonical)
        return words.indices.any { i ->
            words[i] !in TALK && BdLexicon.groupsOf(keys[i]).any { it in groups } || keys.getOrNull(i + 1)?.let { BdLexicon.pair(keys[i], it) }?.let { BdLexicon.Group.RUSAK in BdLexicon.groupsOf(it) } == true
        }
    }

    /** Yang sudah berarti sendiri tanpa kata di belakangnya. Nama bagian saja belum ("layar" di "layar monitor off"). */
    private val WHOLE = setOf(BdLexicon.Group.RUSAK, BdLexicon.Group.KERJA, BdLexicon.Group.JADWAL)
    private val CONTENT = setOf(BdLexicon.Group.RUSAK, BdLexicon.Group.KERJA, BdLexicon.Group.KOMPONEN, BdLexicon.Group.JADWAL)
    private val OPENS = Regex(
        "[\\s,.;:-]+(?=(?:unit(?:nya)?|mohon|minta|tolong|tlg|harap|butuh|perlu|info(?:nya)?|monitor|copy|izin|ijin|cc|mekanik|posisi(?:nya)?|kosongan|bermuatan|muatan\\s+(?:kosong|penuh|full)|kosong\\s+muatan|stop\\s+operasi|off\\s+dulu|" +
            "parkir|standby|stanby|segera|dilokasi|di\\s+(?:lokasi|pinggir|tepi|tempat)|pinggir\\s+jalan|(?:pagi|siang|sore|malam|hari)\\s+ini|driver(?:nya)?|operator(?:nya)?|opr|sopir|supir)$R)"
    )
    private val WHO = Regex("^[\\s,.;:-]*(?:driver|operator|opr|sopir|supir)(?:nya)?\\s*:?\\s+(?:(?:pak|pk|bang|mas|bu)\\s+)?(?!seat|side|door|pintu|kaca|cabin|jok|spion|belt|ac$R|kanan|kiri)[a-z][a-z'.]+(?:\\s+[a-z][a-z'.]+)?\\s*$")
    private val HEAD = Regex(
        "^\\s*(?:(?:(?:mohon\\s+)?(?:izin|ijin)(?:kan)?$R[\\s,.]*(?:(?:pak|pk|bapak|bos+|bang|bg|ndan|komandan|gan|bu|mas|info|lapor)$R[\\s,.]*)*)+|(?:(?:info(?:nya)?|dari|dr|kata|menurut|laporan|keluhan|lapor)\\s+)+(?:pak\\s+)?(?:driver|operator|opr|op|sopir|supir)(?:nya)?$R\\s*[:,]?\\s*|" +
            "(?:driver|operator|opr|sopir|supir)(?:nya)?\\s+(?:lapor|melapor|info|bilang|komplain|mengeluh|keluhkan|mengeluhkan)$R\\s*[:,]?\\s*|(?:unit(?:nya)?\\s+)?(?:stop|berhenti)\\s+(?!lamp|lampu|light|switch)|(?:(?:kembali|muncul\\s+lagi|kambuh|ternyata|malah|sekarang|skrg)\\s+(?:lagi\\s+)?)+(?=\\p{L}+\\s))"
    )
    /** "rem blong stop jam 08.15": kata jamnya ikut terbaca. "tidak bisa start" dan "lampu stop" tetap. */
    private val TAIL = Regex("(?<!\\b(?:bisa|mau|susah|sulit|gagal|cant|can't|motor|dinamo|lampu|lamp|light|emergency|switch|engine|mesin|relay|tombol|button|sensor|kabel))\\s+(?:stop|start|mulai|berhenti|bd|breakdown|sejak|dari|tiba|sampai|sekarang|skrg|ready|rfu|setelah|sesudah|sehabis)\\s*$")
    private val CUE = Regex("\\s*(?:stop|start|mulai|berhenti|bd|breakdown|sejak|dari|tadi|tiba|sampai|sekarang|skrg|ready|rfu)\\s*")
    private val PIECE = Regex("\\s*(?:[;\\n]|,(?!\\d)|(?<!\\d),|\\.(?=\\s))\\s*")

    /**
     * Isian problem atau tindakan tanpa kabar tambahannya. Null bila seluruhnya kabar. Yang dipotong hanya bagian yang seluruh katanya kata kabar,
     * jadi "kaca pintu driver pecah" dan "tidak kuat naik muatan" tetap utuh. [action] = isian tindakan: hanya bagian yang dipisah koma yang dibuang.
     */
    fun content(value: String, action: Boolean = false): String? {
        if (isTalk(value)) return null
        if (!hasContent(value)) return value
        val lower = value.lowercase(Locale.ROOT)
        val keep = ArrayList<IntRange>()
        var from = 0
        fun piece(a: Int, b: Int) {
            if (a >= b) return
            var start = a
            var end = b
            HEAD.find(lower.substring(start, end))?.let { h -> if (hasContent(lower.substring(start + h.range.last + 1, end))) start += h.range.last + 1 }
            if (!action) TAIL.find(lower.substring(start, end))?.let { t -> if (hasContent(lower.substring(start, start + t.range.first))) end = start + t.range.first }
            val text = lower.substring(start, end)
            if (text.none { it.isLetterOrDigit() }) return
            if (isTalk(text) || CUE.matches(text) || !hasContent(text) && WHO.matches(text) || !action && CREW.matches(text.trim())) return
            if (!action) for (m in OPENS.findAll(text)) {
                val front = text.substring(0, m.range.first)
                val tail = text.substring(m.range.first)
                if (front.count { it == '(' } > front.count { it == ')' } || !hasContent(front, WHOLE)) continue
                if (isTalk(tail) || !hasContent(tail) && WHO.matches(tail)) {
                    end = start + m.range.first
                    break
                }
            }
            keep += start until end
        }
        for (m in PIECE.findAll(lower)) {
            piece(from, m.range.first)
            from = m.range.last + 1
        }
        piece(from, lower.length)
        if (keep.isEmpty()) return value
        // Yang berurutan tetap memakai pemisah aslinya.
        val out = StringBuilder()
        keep.forEachIndexed { i, r ->
            if (i > 0) out.append(value.substring(keep[i - 1].last + 1, r.first).let { gap -> if (gap.length <= 3 && gap.isNotEmpty()) gap else ", " })
            out.append(value, r.first, r.last + 1)
        }
        return out.toString().trim()
    }

    /** Posisi yang ditulis tepat di belakang masalahnya: "per patah" + " pos 3". [after] = teks huruf kecil sesudahnya. */
    internal fun positionAfter(after: CharSequence): Int = POSITION.find(after)?.value?.length ?: 0
    private val POSITION = Regex("^\\s+(?:pos|posisi|no)\\s*\\.?\\s*\\d{1,2}(?:\\s*(?:,|/|&|dan)\\s*\\d{1,2})*(?!\\d|[.:;]\\d|\\s*(?:menit|jam))")

    private val VERB_PLACE = setOf("bawa", "ambil", "pakai", "pake", "jemput", "info", "infokan", "kirim", "serahkan", "terima", "gunakan", "operasikan", "jalankan", "parkir", "input", "update", "cek", "perbaiki", "ganti", "kerjakan", "bantu", "catat", "lanjut", "lanjutkan", "tunggu", "lagi", "kembali")

    /** "sudah di bawa driver": "bawa" bukan lokasi. */
    internal fun isPlace(value: String): Boolean = value.lowercase(Locale.ROOT).split(NOT_LETTERS).firstOrNull { it.isNotEmpty() } !in VERB_PLACE
}
