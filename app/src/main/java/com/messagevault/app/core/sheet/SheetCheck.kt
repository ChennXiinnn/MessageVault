package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json

/** Jenis temuan Cek sheet, dari yang paling mendesak. [key] sama dengan yang dipakai server. */
enum class FindingKind(val key: String, val title: String, val help: String, val tone: Tone) {
    WRONG_READY("salah", "Salah Ready", "Di sheet sudah RFU, padahal di grup unitnya masih BD", Tone.BAD),
    MAYBE_READY("tanya", "BD yang sama?", "Unitnya sudah RFU di sheet, tetapi masalah yang ditulis berbeda", Tone.ASK),
    NOT_READY("ready", "Belum di-Ready-kan", "Unitnya sudah Ready, baris di sheet masih BD atau CONTINUE", Tone.READY),
    NOT_ENTERED("belum", "Belum diinput", "Laporannya sudah masuk, barisnya belum ada di sheet", Tone.BAD),
    NOT_CARRIED("bawa", "Belum dibawa ke hari ini", "Masih BD kemarin, belum ditulis lagi di tanggal hari ini", Tone.WAIT),
    NO_STOP("gantung", "BD STOP masih kosong", "Barisnya dari tanggal yang sudah lewat, statusnya masih CONTINUE", Tone.WAIT),
    EMPTY("kosong", "Isian kosong", "HM, lokasi, tindakan, atau man power di sheet belum diisi", Tone.ASK),
    TIME("jam", "Jam berbeda", "Jam di sheet jauh berbeda dari laporannya", Tone.ASK),
    DOUBLE("dobel", "Baris kembar", "Satu kejadian tertulis dua kali", Tone.ASK),
    DATE("tanggal", "Tanggal atau jam salah", "Kemungkinan salah ketik", Tone.ASK);

    enum class Tone { BAD, READY, WAIT, ASK }

    /** Barisnya belum ada di sheet: ditempel di baris kosong berikutnya, bukan di atas baris yang sudah ada. */
    val newRow: Boolean get() = this == NOT_ENTERED || this == NOT_CARRIED

    companion object {
        fun of(key: String?): FindingKind? = entries.firstOrNull { it.key == key }
    }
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
    UNDO("urung")
}

/** Laporan di website yang dibandingkan dengan sheet. */
data class SheetReport(
    val no: String, val unit: String, val date: String, val start: String, val stop: String, val status: String, val problem: String, val group: String,
    val code: String, val major: String
)

/** Baris di sheet yang dibandingkan. */
data class SheetRow(val row: Int, val unit: String, val date: String, val start: String, val stop: String, val status: String, val problem: String)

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
    val advice: List<Pair<String, Int>>
) {
    /** Jawaban yang masuk akal untuk temuan ini, beserta tulisannya di tombol. */
    val answers: List<Pair<SheetAnswer, String>>
        get() = when (kind) {
            FindingKind.WRONG_READY -> listOf(SheetAnswer.FOLLOW to "Memang sudah Ready")
            FindingKind.MAYBE_READY -> listOf(SheetAnswer.SAME_FOLLOW to "Ya, sudah Ready", SheetAnswer.DISMISS to "Bukan, masih BD")
            FindingKind.NOT_READY -> listOf(SheetAnswer.FOLLOW to "Belum Ready, masih BD")
            FindingKind.NOT_ENTERED -> if (maybe != null) listOf(SheetAnswer.SAME to "Sama dengan baris ${maybe.row}", SheetAnswer.DISMISS to "Tidak perlu") else listOf(SheetAnswer.DISMISS to "Tidak perlu diinput")
            FindingKind.TIME -> listOf(SheetAnswer.FOLLOW to "Pakai jam di sheet")
            FindingKind.EMPTY -> listOf(SheetAnswer.DISMISS to "Abaikan")
            else -> listOf(SheetAnswer.DISMISS to "Sudah benar")
        }

    val status: String get() = report?.status ?: row?.status ?: "BD"
    val problem: String get() = (if (kind == FindingKind.EMPTY) row?.problem else null) ?: report?.problem?.ifEmpty { null } ?: row?.problem.orEmpty()

    /** Id yang dihapus server untuk mengurungkan [answer]; null = jawabannya mengubah laporan, jadi tidak bisa diurungkan dari sini. */
    fun undoId(answer: SheetAnswer): String? = when (answer) {
        SheetAnswer.DISMISS -> id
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
    val pasted: Boolean
) {
    /** Alamat satu sel di Google Sheet; membukanya memilih sel itu. */
    fun link(cell: String? = null): String? =
        if (id.isEmpty()) null else "https://docs.google.com/spreadsheets/d/$id/edit" + (gid?.let { "#gid=$it" + if (cell != null) "&range=$cell" else "" }).orEmpty()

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
    val by: String, val changedAt: Long
) {
    val readAt: Long get() = maxOf(bridgeReadAt, pastedAt)
}

/** Unit yang masih BD di sheet tetapi laporannya tidak ada di website. */
data class SheetStill(val unit: String, val row: Int, val since: String, val problem: String)

/** Hasil Cek sheet dari server: laporan dibandingkan dengan baris Google Sheet Base Control. */
data class SheetCheck(
    val setup: SheetSetup, val at: Long, val source: SheetSource, val findings: List<Finding>, val still: List<SheetStill>, val matched: Int,
    /** Temuan yang dinyatakan sudah benar, jadi tidak ditampilkan. */
    val hidden: Int,
    /** CODE dan artinya, serta Major Component, menurut tab KETENTUAN. */
    val codes: List<Pair<String, String>>, val majors: List<String>
) {
    fun counts(): Map<FindingKind, Int> = findings.groupingBy { it.kind }.eachCount()

    companion object {
        /** Null bila bukan jawaban Cek sheet. */
        fun parse(text: String): SheetCheck? {
            val root = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull() ?: return null
            val setup = setupOf(root["atur"] as? Map<*, *> ?: return null)
            val r = root["hasil"] as? Map<*, *> ?: return null
            val s = r["sumber"] as? Map<*, *> ?: return null
            val choices = r["pilihan"] as? Map<*, *>
            return SheetCheck(
                setup, r.long("t"),
                SheetSource(
                    s.text("id"), s.text("tab"), (s["gid"] as? Double)?.toLong(), s.text("huruf").ifEmpty { "D" }, s.long("akhir").toInt(),
                    s.list("rumus").mapNotNull { (it as? Double)?.toInt() }, s.list("kolom").map { it as? String ?: "" }, s["tempel"] == true
                ),
                r.list("temuan").mapNotNull(::finding),
                r.list("masih").mapNotNull { x -> (x as? Map<*, *>)?.let { SheetStill(it.text("unit"), it.long("baris").toInt(), it.text("bd_date"), it.text("problem")) } },
                r.long("cocok").toInt(), r.long("diabaikan").toInt(),
                choices.list("code").mapNotNull { c -> (c as? List<*>)?.let { (it.getOrNull(0) as? String)?.let { k -> k to (c.getOrNull(1) as? String).orEmpty() } } },
                choices.list("komponen").filterIsInstance<String>()
            )
        }

        fun parseSetup(text: String): SheetSetup? = (runCatching { Json.parse(text) as? Map<*, *> }.getOrNull())?.takeIf { it.containsKey("mode") }?.let(::setupOf)

        internal fun setupOf(a: Map<*, *>): SheetSetup {
            val bridge = a["jembatan"] as? Map<*, *>
            return SheetSetup(
                a.text("link"), a.text("id"), a.text("mode") != "tetap", a.text("tab"), a.text("bulan"), a.list("daftar").filterIsInstance<String>(), a.list("dibaca").filterIsInstance<String>(),
                a.text("galat"), bridge?.get("ada") == true, bridge.long("baca"), a.long("tempel"), a.text("oleh"), a.long("diubah")
            )
        }

        private fun finding(v: Any?): Finding? {
            val o = v as? Map<*, *> ?: return null
            // Jenis baru dari server yang lebih baru: dilewati, bukan ditampilkan salah.
            val kind = FindingKind.of(o["k"] as? String) ?: return null
            val l = o["l"] as? Map<*, *>
            val r = o["r"] as? Map<*, *>
            val m = o["mungkin"] as? Map<*, *>
            return Finding(
                o.text("id").ifEmpty { return null }, kind, o.text("unit"),
                l?.let { SheetReport(it.text("no"), it.text("unit"), it.text("tanggal"), it.text("mulai"), it.text("selesai"), it.text("status"), it.text("problem"), it.text("grup"), it.text("code"), it.text("komponen")) },
                r?.let { SheetRow(it.long("baris").toInt(), it.text("unit"), it.text("tanggal"), it.text("mulai"), it.text("selesai"), it.text("status"), it.text("problem")) },
                (o["ubah"] as? Map<*, *>).orEmpty().entries.associate { (k, x) -> k.toString() to words(x) },
                o.list("salin").mapNotNull { c -> (c as? Map<*, *>)?.let { SheetCopy(it.text("tanggal"), it.text("shift"), (it["baris"] as? Double)?.toInt(), it["teks"] as? String ?: return@mapNotNull null) } },
                m?.let { SheetMaybe(it.long("baris").toInt(), it.text("problem"), it.text("kunci")) },
                o.list("catatan").filterIsInstance<String>(), o.long("sejak"),
                o.list("saran").mapNotNull { x -> (x as? List<*>)?.let { (it.getOrNull(0) as? String)?.let { k -> k to ((x.getOrNull(1) as? Double)?.toInt() ?: 0) } } }
            )
        }

        private fun words(v: Any?): String = when (v) {
            null -> ""
            is Double -> if (v == Math.rint(v)) v.toLong().toString() else v.toString()
            else -> v.toString()
        }

        private fun Map<*, *>?.text(key: String): String = words(this?.get(key))
        private fun Map<*, *>?.long(key: String): Long = (this?.get(key) as? Double)?.takeIf { it.isFinite() }?.toLong() ?: 0L
        private fun Map<*, *>?.list(key: String): List<*> = this?.get(key) as? List<*> ?: emptyList<Any?>()
    }
}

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
    val version: Long
) {
    val total: Int get() = counts?.values?.sum() ?: 0

    companion object {
        fun of(v: Any?): SheetPulse? {
            val o = v as? Map<*, *> ?: return null
            fun n(k: String) = (o[k] as? Double)?.toLong() ?: 0L
            return SheetPulse(
                (o["jumlah"] as? Map<*, *>)?.entries?.mapNotNull { (k, x) -> FindingKind.of(k as? String)?.let { it to ((x as? Double)?.toInt() ?: 0) } }?.toMap(),
                n("baca"), o["tab"] as? String ?: "", o["galat"] as? String ?: "", (o["salah"] as? List<*>).orEmpty().filterIsInstance<String>(), n("v")
            )
        }

        fun of(check: SheetCheck): SheetPulse = SheetPulse(
            check.counts(), check.setup.readAt, check.source.tab, check.setup.error, check.findings.filter { it.kind == FindingKind.WRONG_READY }.map { it.id }, 0
        )
    }
}
