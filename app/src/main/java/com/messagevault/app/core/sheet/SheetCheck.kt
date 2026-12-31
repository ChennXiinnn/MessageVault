package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json

/** Jenis temuan Pantauan, urut seperti di website. [key] sama dengan yang dipakai server, [short] untuk hitungan di samping angkanya. */
enum class FindingKind(val key: String, val title: String, val short: String, val help: String, val tone: Tone) {
    NOT_ENTERED("belum", "Belum diinput", "belum diinput", "Laporannya sudah masuk, barisnya belum ada di sheet", Tone.BAD),
    NOT_READY("ready", "Ready, belum di-RFU-kan", "Ready belum RFU", "Unitnya sudah Ready di grup, baris di sheet masih BD atau CONTINUE", Tone.READY),
    TWICE_OPEN("ganda", "BD dobel, yang lama belum RFU", "BD dobel", "Baris yang lebih baru sudah RFU, baris lamanya belum. UPDATE UNIT tetap membaca unitnya BD", Tone.READY),
    WRONG_READY("salah", "Salah Ready", "salah Ready", "Di sheet sudah RFU, padahal di grup unitnya masih BD", Tone.BAD),
    NOT_CARRIED("bawa", "Belum dibawa ke hari ini", "belum dibawa", "Masih BD kemarin, belum ditulis lagi di tanggal hari ini", Tone.WAIT),
    NO_STOP("gantung", "BD STOP masih kosong", "BD STOP kosong", "Barisnya dari tanggal yang sudah lewat, statusnya masih CONTINUE", Tone.WAIT),
    MISFIT("isi", "Salah isi", "salah isi", "Unit, KOMPONENT, CODE, atau posisi yang tidak cocok dengan problemnya", Tone.ASK),
    DATE("tanggal", "Tanggal, jam, atau HM janggal", "janggal", "Isian di sheet yang tidak masuk akal", Tone.ASK),
    DOUBLE("dobel", "Baris kembar", "kembar", "Satu kejadian tertulis dua kali", Tone.ASK),
    TIME("jam", "Jam berbeda", "jam berbeda", "Jam di sheet jauh berbeda dari laporannya", Tone.ASK),
    EMPTY("kosong", "Isian kosong", "isian kosong", "HM, lokasi, tindakan, atau man power di sheet belum diisi", Tone.ASK),
    SPELLING("ejaan", "Salah ketik biasa", "salah ketik", "Ejaannya saja, komponennya tetap benar. Boleh dilewati", Tone.ASK),
    CARRY("lanjut", "Pendingan atau kejadian baru?", "pendingan?", "BD semalam belum Ready, lalu ada laporan atau baris lain untuk unit yang sama", Tone.WAIT),
    MAYBE_READY("tanya", "BD yang sama?", "BD yang sama?", "Unitnya sudah RFU di sheet, tetapi masalah yang ditulis berbeda", Tone.ASK),
    UNSURE("ragu", "Belum dapat dipastikan", "belum pasti", "Datanya belum cukup untuk disimpulkan", Tone.ASK);

    enum class Tone { BAD, READY, WAIT, ASK }

    /** Barisnya belum ada di sheet: ditempel di baris kosong berikutnya, bukan di atas baris yang sudah ada. */
    val newRow: Boolean get() = this == NOT_ENTERED || this == NOT_CARRIED

    /** Yang menunggu keputusan orang, bukan sekadar disalin. */
    val toDecide: Boolean get() = this == CARRY || this == MAYBE_READY || this == UNSURE

    /** Di tengah kalimat: "1 Ready belum di-RFU-kan, 2 salah isi". */
    val phrase: String
        get() = when (this) {
            NOT_READY -> "Ready belum di-RFU-kan"
            TWICE_OPEN -> "BD dobel yang lama belum RFU"
            NO_STOP -> title
            DATE -> "tanggal atau jam janggal"
            CARRY -> "mungkin pendingan"
            MAYBE_READY -> "perlu dipastikan"
            else -> title.replaceFirstChar(Char::lowercase)
        }

    companion object {
        /** Bila satu laporan punya beberapa temuan, yang ini yang disebut lebih dulu. */
        private val URGENT = listOf(WRONG_READY, NOT_READY, CARRY, MAYBE_READY, NOT_ENTERED)
        internal val urgency: Comparator<FindingKind> = compareBy { k -> URGENT.indexOf(k).let { if (it < 0) URGENT.size + k.ordinal else it } }

        fun of(key: String?): FindingKind? = entries.firstOrNull { it.key == key }
    }
}

/** Tempat sebuah temuan di Pantauan. */
enum class FindingPlace {
    /** Harus dibereskan: TANGGAL terbaru di sheet dan sehari sebelumnya. */
    WORK,

    /** Butuh keputusan pengguna. */
    DECIDE,

    /** Dilaporkan BD, tetapi di UPDATE UNIT unitnya STANDBY: pengguna yang memutuskan masuk atau tidak. */
    STANDBY,
    SPELLING,

    /** Dari tanggal yang lebih lama: tetap bisa dibaca, tidak dihitung. */
    OLD
}

/** Jawaban pengguna untuk satu temuan, seperti yang dimengerti server. */
enum class SheetAnswer(val key: String, val follow: Boolean = false) {
    /** Sudah benar atau tidak perlu: tidak ditampilkan lagi. */
    DISMISS("abai"),

    /** Yang tertulis di sheet yang benar: laporannya di website disamakan. */
    FOLLOW("ikut"),

    /** BD yang sama dengan baris itu, seterusnya. */
    SAME("sama"),
    SAME_FOLLOW("sama", follow = true),

    /** Pendingan: memang kejadian yang sama. */
    YES("ya"),

    /** Pendingan: laporan yang digabung dijadikan BD baru. */
    SPLIT("pisah"),

    /** Disimpan sebagai Temuan awal; pilihannya di [EarlyForm]. */
    EARLY("awal"),

    /** Unit STANDBY tetap dimasukkan sebagai BD. */
    OPERATING("operasi"),

    /** RFU-nya dulu dinyatakan belum benar, ternyata memang Ready. */
    READY_AFTER_ALL("rfu"),

    /** Di sheet sudah RFU, lalu unitnya BD lagi: pesan sesudahnya dijadikan BD baru, jadi belum diinput. */
    AGAIN("lagi"),
    UNDO("urung")
}

/** Laporan di website yang dibandingkan dengan sheet. */
data class SheetReport(
    val no: String, val unit: String, val date: String, val start: String, val stop: String, val status: String, val problem: String, val group: String,
    val code: String, val major: String, val place: String = "", val hm: String = "",
    /** Kabar terakhirnya bila berbeda dari laporan pertamanya; yang pertama tidak ditimpa. */
    val latest: LatestNews? = null
)

/** Baris di sheet yang dibandingkan. */
data class SheetRow(
    val row: Int, val unit: String, val date: String, val start: String, val stop: String, val status: String, val problem: String, val code: String = "", val major: String = "", val place: String = "",
    val hm: String = "", val bdDate: String = "", val hours: String = "",
    /** Tab tempat barisnya, "DESEMBER"; kosong = tidak disebut. */
    val tab: String = "",
    /** Barisnya sudah tidak ada di sheet: tabnya dikosongkan atau dihapus sesudah ganti bulan. */
    val gone: Boolean = false
)

/** Satu baris siap tempel, mulai kolom UNIT; sel kolom rumus kosong. [row] = baris yang ditimpa, null = baris baru. */
data class SheetCopy(val date: String, val shift: String, val row: Int?, val text: String) {
    val cells: List<String> get() = text.split('\t')
}

/** Baris lain untuk unit yang sama, yang mungkin BD yang sama. */
data class SheetMaybe(val row: Int, val problem: String, val key: String)

data class Finding(
    val id: String, val kind: FindingKind, val unit: String, val report: SheetReport?, val row: SheetRow?,
    /** Kolom yang berubah di baris yang sudah ada, dan isinya yang baru; kosong berarti dikosongkan. */
    val changes: Map<String, String>,
    val copies: List<SheetCopy>, val maybe: SheetMaybe?, val notes: List<String>, val since: Long,
    /** Komponen dari baris sheet yang masalahnya sama, yang paling sering dulu. */
    val advice: List<Pair<String, Int>>,
    /** Pesan grup yang paling menentukan, yang pertama paling penting. */
    val quotes: List<ChatQuote> = emptyList(),
    /** Berapa pesan grup yang dipakai laporannya. */
    val messages: Int = 0,
    val trust: Trust? = null, val why: Why = Why(),
    /** Laporannya datang sesudah sheet terakhir dibaca: bila sudah diinput, temuannya hilang sendiri. */
    val waiting: Boolean = false,
    /** TANGGAL Base Control-nya, "27/12/2026"; kosong = website versi sebelumnya. */
    val date: String = "",
    /** Keterangan unit ini di UPDATE UNIT, "STANDBY WAITING PLAN"; null = beroperasi. */
    val standby: String? = null,
    /** Website-nya sudah mengerti [SheetAnswer.AGAIN]. */
    val again: Boolean = false,
    /** BD semalam yang di grup sudah Ready sesudah jam 7: waktu Ready-nya. Barisnya kemarin sudah benar, yang kurang baris hari ini. 0 = bukan. */
    val readyAt: Long = 0
) {
    /** Di tengah kalimat: "Ready belum di-RFU-kan". */
    val phrase: String get() = if (readyAt > 0) FindingKind.NOT_READY.phrase else kind.phrase

    /** Di grup sudah Ready, di sheet belum: di barisnya sendiri, atau baris hari ininya belum dibuat. */
    val notClosed: Boolean get() = kind == FindingKind.NOT_READY || readyAt > 0

    /** Laporan shift berikutnya sudah digabung server ke BD semalam, dan bisa dipisah lagi. */
    val joined: Boolean get() = kind == FindingKind.CARRY && id.startsWith("lanjut|sambung|")

    /** Kunci baris RFU yang tadinya dinyatakan belum benar di daftar RFU; null = temuannya dari grup. */
    val rfuKey: String? get() = if (id.startsWith("salah|xrfu|")) id.split('|').drop(3).joinToString("|").ifEmpty { null } else null

    /** Yang belum tertulis di laporannya: "HM", "Lokasi", "Man power". */
    val lacking: List<String> get() = notes.filter { it.endsWith(LACK) }.map { it.removeSuffix(LACK) }

    /** Satu kalimat: apa yang salah, atau apa yang masih kurang. Selebihnya ada di rinciannya. */
    val said: String
        get() {
            val lack = lacking.takeIf { it.isNotEmpty() && (kind == FindingKind.NOT_ENTERED || notClosed) }?.let { "Belum ada: ${it.joinToString(", ")}" }
            val own = notes.filter { !it.endsWith(LACK) }
            val main = when {
                standby != null -> "Di UPDATE UNIT unit ini $standby. Anda yang memutuskan masuk BD atau tidak"
                kind == FindingKind.NOT_READY && row != null -> "Ready" + (report?.stop?.ifEmpty { null }?.let { " jam ${it.replace(':', '.')}" } ?: "") + " di grup, baris ${row.row} masih ${row.status}"
                kind == FindingKind.EMPTY -> "Belum diisi: ${own.joinToString("; ")}"
                kind == FindingKind.TWICE_OPEN -> own.joinToString(". ")
                else -> own.firstOrNull().orEmpty()
            }
            return listOfNotNull(main.ifEmpty { null }, lack).joinToString(". ")
        }

    /** Bisa disimpan sebagai Temuan awal: BD yang belum ada barisnya. */
    val canWait: Boolean get() = report != null && report.status != "RFU" && (kind == FindingKind.NOT_ENTERED || kind == FindingKind.UNSURE)

    /** Jawaban yang masuk akal untuk temuan ini, beserta tulisannya di tombol. */
    val answers: List<Pair<SheetAnswer, String>>
        get() = if (standby != null) listOf(SheetAnswer.OPERATING to "Masukkan sebagai BD", SheetAnswer.DISMISS to "Tidak perlu, unit standby") else when (kind) {
            FindingKind.WRONG_READY -> if (report == null && rfuKey != null) listOf(SheetAnswer.READY_AFTER_ALL to "Memang sudah Ready")
                else listOfNotNull(SheetAnswer.FOLLOW to "Memang sudah Ready", (SheetAnswer.AGAIN to "BD lagi, belum diinput").takeIf { again })
            FindingKind.MAYBE_READY -> listOf(SheetAnswer.SAME_FOLLOW to "Ya, sudah Ready", SheetAnswer.DISMISS to "Bukan, masih BD")
            FindingKind.NOT_READY -> listOf(SheetAnswer.FOLLOW to "Belum Ready, masih BD")
            FindingKind.NOT_CARRIED -> listOf(if (readyAt > 0) SheetAnswer.FOLLOW to "Belum Ready, masih BD" else SheetAnswer.DISMISS to "Sudah benar")
            FindingKind.CARRY -> if (joined) listOf(SheetAnswer.YES to "Ya, kejadian yang sama", SheetAnswer.SPLIT to "Bukan, BD baru") else listOf(SheetAnswer.DISMISS to "Bukan, kejadian baru")
            FindingKind.UNSURE -> if (id.startsWith("ragu|siap|")) listOf(SheetAnswer.FOLLOW to "Belum Ready, masih BD", SheetAnswer.DISMISS to "Abaikan") else listOf(SheetAnswer.DISMISS to "Abaikan")
            FindingKind.MISFIT -> listOf(SheetAnswer.DISMISS to "Memang begitu")
            FindingKind.NOT_ENTERED -> if (maybe != null) listOf(SheetAnswer.SAME to "Sama dengan baris ${maybe.row}", SheetAnswer.DISMISS to "Tidak perlu") else listOf(SheetAnswer.DISMISS to "Tidak perlu diinput")
            FindingKind.TIME -> listOf(SheetAnswer.FOLLOW to "Pakai jam di sheet")
            FindingKind.TWICE_OPEN -> listOf(SheetAnswer.DISMISS to "Yang lama masih BD")
            FindingKind.SPELLING -> listOf(SheetAnswer.DISMISS to "Biarkan")
            FindingKind.EMPTY -> listOf(SheetAnswer.DISMISS to "Abaikan")
            else -> listOf(SheetAnswer.DISMISS to "Sudah benar")
        }

    val status: String get() = report?.status ?: row?.status ?: "BD"
    val problem: String get() = (if (kind == FindingKind.EMPTY || kind == FindingKind.MISFIT) row?.problem else null) ?: report?.problem?.ifEmpty { null } ?: row?.problem.orEmpty()

    /** Id yang dihapus server untuk mengurungkan [answer]; null = jawabannya mengubah laporan, jadi tidak bisa diurungkan dari sini. */
    fun undoId(answer: SheetAnswer): String? = when (answer) {
        SheetAnswer.DISMISS, SheetAnswer.YES -> id
        SheetAnswer.SAME -> if (report != null && maybe != null) "sama|${report.no}|${maybe.key}" else null
        else -> null
    }

    /** Baris salinannya dengan satu kolom diganti, sesudah pengguna memilih komponen atau CODE. */
    fun with(column: String, value: String, source: SheetSource): Finding {
        val at = source.columns.indexOf(column)
        if (at < 0) return this
        return copy(
            copies = copies.map { c -> c.cells.toMutableList().let { l -> if (at < l.size) c.copy(text = l.also { it[at] = value }.joinToString("\t")) else c } },
            report = report?.let { if (column == "komponen") it.copy(major = value) else if (column == "code") it.copy(code = value) else it }
        )
    }

    fun cell(column: String, source: SheetSource): String = source.columns.indexOf(column).let { at -> if (at < 0) "" else copies.firstOrNull()?.cells?.getOrNull(at).orEmpty() }

    private companion object {
        const val LACK = " belum ada"
    }
}

/** Dari mana barisnya dibaca, dan susunan kolomnya. */
data class SheetSource(
    val id: String, val tab: String, val gid: Long?,
    /** Kolom UNIT, tempat menempel: "D". */
    val letter: String,
    /** Baris terakhir yang terisi. */
    val last: Int,
    /** Baris yang selnya berisi rumus; rumusnya mengisi baris-baris di bawahnya. */
    val formulaRows: List<Int>,
    /** Nama kolom mulai UNIT; kosong = kolom rumus yang dilewati. */
    val columns: List<String>,
    /** Barisnya ditempel sendiri di website, bukan dibaca jembatan. */
    val pasted: Boolean,
    /** Tab lain yang juga dibaca, beserta nomornya. Di awal bulan, baris bulan lalu ada di tabnya sendiri. */
    val others: Map<String, Long> = emptyMap(),
    /** Berkas untuk tab di [others], bila bukan berkas yang sekarang: bulan baru bisa memakai berkas sheet yang baru. */
    val files: Map<String, String> = emptyMap()
) {
    /** [tab] bila bukan tab terbaru; null = barisnya di tab terbaru. */
    fun other(tab: String?): String? = tab?.takeIf { it in others }

    /** Nama sel untuk ditempeli: "D5", atau "D5 tab DESEMBER" bila bukan di tab terbaru. */
    fun name(cell: String, tab: String?): String = cell + (other(tab)?.let { " tab $it" } ?: "")

    /** Alamat satu sel di Google Sheet; membukanya memilih sel itu. */
    fun link(cell: String? = null, tab: String? = null): String? {
        val old = other(tab)
        return if (id.isEmpty()) null else "https://docs.google.com/spreadsheets/d/${old?.let(files::get) ?: id}/edit" + ((old?.let(others::get) ?: gid)?.let { "#gid=$it" + if (cell != null) "&range=${cell.substringBefore(' ')}" else "" }).orEmpty()
    }

    /** Tautan ke satu baris; null = tidak bisa dibuka, karena barisnya ditempel sendiri di website atau sudah tidak ada di sheet. */
    fun link(row: Int, tab: String, gone: Boolean): String? = if (row <= 0 || gone || pasted) null else link(letter + row, tab)

    fun link(row: SheetRow?): String? = row?.let { link(it.row, it.tab, it.gone) }

    /** Baris yang hanya diketahui nomornya, dari laporan bertanggal [date]. Bulan lalu tabnya lain, jadi hanya yang sebulan dengan [newest] yang pasti di tab ini. */
    fun link(row: Int, date: String, newest: String): String? = if (others.isEmpty() || date.drop(3) == newest.drop(3)) link(row, "", false) else null

    /** "Buka baris 5", atau "Buka baris 5 tab DESEMBER". */
    fun title(row: SheetRow): String = name("baris ${row.row}", row.tab)

    /**
     * Potongan yang ditempel satu per satu bila barisnya berisi rumus: kelompok kolom yang bersebelahan tanpa kolom rumus. Menempel sebaris penuh
     * di baris itu akan menghapus rumus untuk seluruh tab.
     */
    fun parts(copy: SheetCopy, row: Int): List<SheetPart> {
        val cells = copy.cells
        val out = ArrayList<SheetPart>()
        var i = 0
        while (i < columns.size) {
            if (columns[i].isEmpty()) {
                i++
                continue
            }
            val from = i
            while (i + 1 < columns.size && columns[i + 1].isNotEmpty()) i++
            out += SheetPart(letterAt(numberOf(letter) + from) + row, (from..i).joinToString("\t") { cells.getOrNull(it).orEmpty() }, (from..i).map { columnName(columns[it]) })
            i++
        }
        return out
    }

    companion object {
        private val NAMES = mapOf(
            "unit" to "UNIT", "hm" to "HM BD", "bd_date" to "BD DATE", "hours" to "HOURS BD", "bd_start" to "BD START", "bd_stop" to "BD STOP", "code" to "CODE",
            "posisi" to "POSITION BD", "problem" to "PROBLEM", "komponen" to "KOMPONENT", "tindakan" to "TINDAKAN PERBAIKAN", "man_power" to "MAN POWER"
        )

        /** Judul kolomnya di sheet. */
        fun columnName(key: String): String = NAMES[key] ?: key.uppercase()

        /** 0 → A, 25 → Z, 26 → AA. */
        fun letterAt(index: Int): String {
            var n = index + 1
            val out = StringBuilder()
            while (n > 0) {
                out.append('A' + (n - 1) % 26)
                n = (n - 1) / 26
            }
            return out.reverse().toString()
        }

        fun numberOf(letters: String): Int = letters.fold(0) { n, c -> n * 26 + (c - 'A' + 1) } - 1
    }
}

/** Satu tempelan untuk baris yang berisi rumus. */
data class SheetPart(val cell: String, val text: String, val columns: List<String>)

/** Link dan tab yang dibaca, serta keadaan jembatannya. */
data class SheetSetup(
    val link: String, val id: String,
    /** Tabnya dipilih dari nama bulan; false = selalu [tab]. */
    val byMonth: Boolean,
    val tab: String,
    /** Nama bulan berjalan, "DESEMBER". */
    val month: String,
    /** Semua tab di berkas itu, bila jembatannya sudah pernah membacanya. */
    val tabs: List<String>,
    /** Tab yang sekarang dibaca. */
    val reading: List<String>,
    /** Kenapa sheetnya tidak bisa dibaca; kosong = tidak ada masalah. */
    val error: String,
    val bridgeMade: Boolean, val bridgeReadAt: Long, val pastedAt: Long,
    val by: String, val changedAt: Long,
    /** File UPDATE UNIT; linknya kosong = belum diisi, null = website versi sebelumnya. */
    val units: UnitSource? = null
) {
    val readAt: Long get() = maxOf(bridgeReadAt, pastedAt)
}

/** Unit yang masih BD di sheet tetapi laporannya tidak ada di website. */
data class SheetStill(val unit: String, val row: Int, val since: String, val problem: String)

/** Hasil Pantauan dari server: chat grup, laporan, dan baris Google Sheet Base Control yang saling dicocokkan. */
data class SheetCheck(
    val setup: SheetSetup, val at: Long, val source: SheetSource, val findings: List<Finding>, val still: List<SheetStill>, val matched: Int,
    /** Temuan yang dinyatakan sudah benar, jadi tidak ditampilkan. */
    val hidden: Int,
    /** CODE dan artinya, serta Major Component, menurut tab KETENTUAN. */
    val codes: List<Pair<String, String>>, val majors: List<String>,
    /** Null = website versi lama, yang belum punya Pantauan: tanpa Temuan awal dan chat asli. */
    val watch: Watch? = null,
    /** TANGGAL terbaru yang dibuat di sheet; kosong = website versi sebelumnya, yang belum membaginya per tanggal. */
    val newest: String = "",
    /** Isi laporan UPDATE UNIT; null = website versi sebelumnya. */
    val update: UnitUpdate? = null,
    /** Semua salah ketik biasa; di [findings] hanya contohnya. */
    val misspelled: Int = 0,
    /** Keadaan semua unit; null = website versi sebelumnya. */
    val units: UnitBoard? = null
) {
    private val first: java.time.LocalDate? = SheetDate.of(newest)?.minusDays(1)

    fun place(f: Finding): FindingPlace = when {
        first != null && SheetDate.of(f.date)?.isBefore(first) == true -> FindingPlace.OLD
        f.standby != null -> FindingPlace.STANDBY
        f.kind == FindingKind.SPELLING -> FindingPlace.SPELLING
        f.kind.toDecide -> FindingPlace.DECIDE
        else -> FindingPlace.WORK
    }

    fun at(vararg places: FindingPlace): List<Finding> = findings.filter { place(it) in places }

    /** Yang harus dibereskan, per tanggal Base Control. Tanggal terbaru dan kemarinnya selalu ada, juga bila sudah beres. */
    fun days(): List<Pair<String, List<Finding>>> {
        val work = at(FindingPlace.WORK)
        if (first == null) return if (work.isEmpty()) emptyList() else listOf("" to work)
        return (listOf(newest, SheetDate.text(first)) + work.map { it.date }).distinct().sortedWith(SheetDate.NEWEST_FIRST).map { d -> d to work.filter { it.date == d } }
    }

    /** Yang perlu dikerjakan atau diputuskan; sama dengan hitungan di website. */
    fun counts(): Map<FindingKind, Int> = at(FindingPlace.WORK, FindingPlace.DECIDE).groupingBy { it.kind }.eachCount()

    /** Temuan awal yang masih menunggu, yang paling lama dulu. */
    val early: List<EarlyFinding> get() = watch?.early.orEmpty().filter { it.open }.sortedBy { it.since }

    /** Ada temuan atau Temuan awal untuk [unit], jadi ada yang bisa dilihat di Pantauan. */
    fun concerns(unit: String): Boolean = findings.any { it.unit == unit } || early.any { it.unit == unit }

    /** Tautan ke baris [row] milik laporan [unit] bertanggal [date]. Laporan hanya mencatat nomor barisnya; tabnya dilihat dari kejadian unitnya. */
    fun link(unit: String, row: Int, date: String): String? {
        val case = units?.of(unit)?.cases?.firstOrNull { it.row == row && row > 0 } ?: return source.link(row, date, newest)
        return source.link(case.row, case.tab, case.gone)
    }

    /** Keadaan laporan di balik kiriman [sendId], satu tiap unit yang disebutnya. Kosong = tidak ada yang bisa dikatakan. */
    fun about(sendId: String): List<ReportState> = watch?.marks?.get(sendId).orEmpty().mapNotNull { m ->
        ReportState.of(m, findings.filter { it.report?.no == m.no && it.kind != FindingKind.SPELLING }.minWithOrNull(compareBy(FindingKind.urgency) { it.kind }), full = watch?.asked != null)
    }.ifEmpty { listOfNotNull(watch?.other(sendId)) }

    /** Masih ada yang harus dikerjakan untuk kiriman [sendId]? Null = website belum tahu, atau belum bisa memberi tahu. */
    fun standing(sendId: String): Standing? {
        if (watch?.asked == null) return null
        val said = about(sendId).ifEmpty { return null }
        return if (said.any { it.todo }) Standing.TO_DO else if (said.any { it.tone != ReportState.Tone.GOOD }) Standing.WAITING else Standing.DONE
    }

    companion object {
        /** Null bila bukan jawaban Cek sheet. */
        fun parse(text: String): SheetCheck? {
            val whole = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull() ?: return null
            // Jawaban Pantauan membungkus jawaban Cek sheet versi sebelumnya.
            val root = whole["cek"] as? Map<*, *> ?: whole
            val setup = setupOf(root["atur"] as? Map<*, *> ?: return null)
            val r = root["hasil"] as? Map<*, *> ?: return null
            val s = r["sumber"] as? Map<*, *> ?: return null
            val choices = r["pilihan"] as? Map<*, *>
            val board = UnitBoard.of(r)
            val again = board != null
            return SheetCheck(
                setup, r.long("t"),
                SheetSource(
                    s.text("id"), s.text("tab"), (s["gid"] as? Double)?.toLong(), s.text("huruf").ifEmpty { "D" }, s.long("akhir").toInt(),
                    s.list("rumus").mapNotNull { (it as? Double)?.toInt() }, s.list("kolom").map { it as? String ?: "" }, s["tempel"] == true,
                    (s["lain"] as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) -> (v as? Double)?.let { k.toString() to it.toLong() } }.toMap(),
                    (s["berkas"] as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotEmpty() }?.let { k.toString() to it } }.toMap()
                ),
                r.list("temuan").mapNotNull { finding(it, again) },
                r.list("masih").mapNotNull { x -> (x as? Map<*, *>)?.let { SheetStill(it.text("unit"), it.long("baris").toInt(), it.text("bd_date"), it.text("problem")) } },
                r.long("cocok").toInt(), r.long("diabaikan").toInt(),
                choices.list("code").mapNotNull { c -> (c as? List<*>)?.let { (it.getOrNull(0) as? String)?.let { k -> k to (c.getOrNull(1) as? String).orEmpty() } } },
                choices.list("komponen").filterIsInstance<String>(), if (root === whole) null else Watch.of(whole, r["awal"] as? Map<*, *>), r.text("terbaru"), UnitUpdate.of(r["uu"]), r.long("ejaan").toInt(), board
            )
        }

        fun parseSetup(text: String): SheetSetup? = (runCatching { Json.parse(text) as? Map<*, *> }.getOrNull())?.takeIf { it.containsKey("mode") }?.let(::setupOf)

        internal fun setupOf(a: Map<*, *>): SheetSetup {
            val bridge = a["jembatan"] as? Map<*, *>
            return SheetSetup(
                a.text("link"), a.text("id"), a.text("mode") != "tetap", a.text("tab"), a.text("bulan"), a.list("daftar").filterIsInstance<String>(), a.list("dibaca").filterIsInstance<String>(),
                a.text("galat"), bridge?.get("ada") == true, bridge.long("baca"), a.long("tempel"), a.text("oleh"), a.long("diubah"), UnitSource.of(a["uu"])
            )
        }

        private fun finding(v: Any?, again: Boolean): Finding? {
            val o = v as? Map<*, *> ?: return null
            // Jenis baru dari server yang lebih baru: dilewati, bukan ditampilkan salah.
            val kind = FindingKind.of(o["k"] as? String) ?: return null
            val l = o["l"] as? Map<*, *>
            val r = o["r"] as? Map<*, *>
            val m = o["mungkin"] as? Map<*, *>
            return Finding(
                o.text("id").ifEmpty { return null }, kind, o.text("unit"),
                l?.let {
                    SheetReport(
                        it.text("no"), it.text("unit"), it.text("tanggal"), it.text("mulai"), it.text("selesai"), it.text("status"), it.text("problem"), it.text("grup"), it.text("code"), it.text("komponen"),
                        it.text("posisi"), it.text("hm"), LatestNews.of(it["kini"])
                    )
                },
                r?.let {
                    SheetRow(
                        it.long("baris").toInt(), it.text("unit"), it.text("tanggal"), it.text("mulai"), it.text("selesai"), it.text("status"), it.text("problem"), it.text("code"), it.text("komponen"),
                        it.text("posisi"), it.text("hm"), it.text("bd_date"), it.text("hours"), it.text("tab").substringAfterLast('/'), it.long("h") > 0
                    )
                },
                (o["ubah"] as? Map<*, *>).orEmpty().entries.associate { (k, x) -> k.toString() to words(x) },
                o.list("salin").mapNotNull { c -> (c as? Map<*, *>)?.let { SheetCopy(it.text("tanggal"), it.text("shift"), (it["baris"] as? Double)?.toInt(), it["teks"] as? String ?: return@mapNotNull null) } },
                m?.let { SheetMaybe(it.long("baris").toInt(), it.text("problem"), it.text("kunci")) },
                o.list("catatan").filterIsInstance<String>(), o.long("sejak"),
                o.list("saran").mapNotNull { x -> (x as? List<*>)?.let { (it.getOrNull(0) as? String)?.let { k -> k to ((x.getOrNull(1) as? Double)?.toInt() ?: 0) } } },
                o.list("chat").mapNotNull(ChatQuote::of), o.long("pesan").toInt(), Trust.of(o["yakin"] as? String), Why.of(o["sebab"]), o["tunda"] == true, o.text("tgl"),
                o.text("std").ifEmpty { null }, again, if (kind == FindingKind.NOT_CARRIED) o.long("siap") else 0L
            )
        }

        internal fun words(v: Any?): String = when (v) {
            null -> ""
            is Double -> if (v == Math.rint(v)) v.toLong().toString() else v.toString()
            else -> v.toString()
        }
    }
}

internal fun Map<*, *>?.text(key: String): String = SheetCheck.words(this?.get(key))
internal fun Map<*, *>?.long(key: String): Long = (this?.get(key) as? Double)?.takeIf { it.isFinite() }?.toLong() ?: 0L
internal fun Map<*, *>?.list(key: String): List<*> = this?.get(key) as? List<*> ?: emptyList<Any?>()

/** Jawaban server apa adanya beserta isinya: teksnya disimpan supaya hasil terakhir tetap bisa dilihat tanpa sinyal. */
class SheetSnapshot(val text: String, val check: SheetCheck) {
    companion object {
        fun parse(text: String): SheetSnapshot? = SheetCheck.parse(text)?.let { SheetSnapshot(text, it) }
    }
}

/** Jumlah temuan yang ikut di jawaban kiriman laporan, supaya HP tidak perlu bertanya sendiri terus-menerus. */
data class SheetPulse(
    val counts: Map<FindingKind, Int>?,
    /** Terakhir sheetnya terbaca; 0 = belum pernah. */
    val readAt: Long,
    val tab: String, val error: String,
    /** Id temuan Salah Ready yang sekarang ada. */
    val wrong: List<String>,
    /** Naik tiap isi sheet berubah. */
    val version: Long,
    /** Temuan awal yang masih menunggu info mekanik atau GL. */
    val early: Int = 0
) {
    val total: Int get() = counts?.values?.sum() ?: 0

    companion object {
        fun of(v: Any?): SheetPulse? {
            val o = v as? Map<*, *> ?: return null
            fun n(k: String) = (o[k] as? Double)?.toLong() ?: 0L
            return SheetPulse(
                (o["jumlah"] as? Map<*, *>)?.entries?.mapNotNull { (k, x) -> FindingKind.of(k as? String)?.let { it to ((x as? Double)?.toInt() ?: 0) } }?.toMap(),
                n("baca"), o["tab"] as? String ?: "", o["galat"] as? String ?: "", (o["salah"] as? List<*>).orEmpty().filterIsInstance<String>(), n("v"), n("awal").toInt()
            )
        }

        fun of(check: SheetCheck): SheetPulse = SheetPulse(
            check.counts(), check.setup.readAt, check.source.tab, check.setup.error, check.findings.filter { it.kind == FindingKind.WRONG_READY }.map { it.id }, 0, check.early.size
        )
    }
}
