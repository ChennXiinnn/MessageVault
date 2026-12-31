package com.messagevault.app.core.sheet

/** Satu pesan grup di balik sebuah temuan: grup mana, siapa yang mengirim, jam berapa. [id] sama dengan pengenal kiriman di HP ini. */
data class ChatQuote(
    val id: String, val at: Long, val sender: String, val group: String, val status: String, val text: String,
    /** Dipakai laporan yang sedang dilihat, bukan hanya menyebut unitnya. */
    val used: Boolean = true,
    /** Dibatalkan dari HP sesudah terkirim. */
    val gone: Boolean = false
) {
    companion object {
        /** Bentuk ringkas di temuan (g, p, w, t), atau bentuk lengkap dari daftar chat. */
        fun of(v: Any?): ChatQuote? {
            val o = v as? Map<*, *> ?: return null
            val text = o.text(if (o.containsKey("t")) "t" else "teks").ifBlank { return null }
            return ChatQuote(
                o.text("id"), o.long(if (o.containsKey("w")) "w" else "waktu"), o.text(if (o.containsKey("p")) "p" else "pengirim"), o.text(if (o.containsKey("g")) "g" else "grup"),
                o.text(if (o.containsKey("s")) "s" else "status"), text, o["milik"] != false, o["batal"] == true
            )
        }

        /** Jawaban daftar chat satu unit, urut waktu. Null = bukan jawaban daftar chat. */
        fun list(text: String): List<ChatQuote>? = ((runCatching { com.messagevault.app.core.Json.parse(text) as? Map<*, *> }.getOrNull())?.get("pesan") as? List<*>)?.mapNotNull(::of)
    }
}

/** Kabar terakhir sebuah BD: lokasi, masalah, atau HM yang berbeda dari laporan pertamanya. */
data class LatestNews(val at: Long, val group: String, val place: String, val problem: String, val hm: String, val messageId: String) {
    companion object {
        fun of(v: Any?): LatestNews? = (v as? Map<*, *>)?.takeIf { it.long("w") > 0 }?.let { LatestNews(it.long("w"), it.text("g"), it.text("p"), it.text("m"), it.text("h"), it.text("i")) }
    }
}

/** Seberapa pasti kesimpulannya. Selain [HIGH], chat aslinya dibaca dulu. */
enum class Trust(val key: String, val label: String) {
    HIGH("TINGGI", "Yakin tinggi"), MID("SEDANG", "Perlu dicek"), LOW("RENDAH", "Belum pasti");

    companion object {
        fun of(key: String?): Trust? = entries.firstOrNull { it.key == key }
    }
}

/** Alasan sebuah temuan: yang mendukung, yang berbeda, dan yang sebaiknya ditanyakan. */
data class Why(val support: List<String> = emptyList(), val against: List<String> = emptyList(), val ask: List<String> = emptyList()) {
    val isEmpty: Boolean get() = support.isEmpty() && against.isEmpty() && ask.isEmpty()

    companion object {
        fun of(v: Any?): Why = (v as? Map<*, *>).let { Why(it.list("s").filterIsInstance<String>(), it.list("b").filterIsInstance<String>(), it.list("q").filterIsInstance<String>()) }
    }
}

/** Yang ditunggu sebuah Temuan awal. */
enum class EarlyWait(val key: String, val label: String) {
    EARLY("AWAL", "Temuan awal"), MECHANIC("MEKANIK", "Tunggu info mekanik"), GL("GL", "Tunggu info GL"), INFO("INFO", "Tunggu info lain"), RUNNING("RUNNING", "Unit masih running"), AGAIN("ULANG", "Periksa lagi nanti");

    companion object {
        fun of(key: String?): EarlyWait? = entries.firstOrNull { it.key == key }
    }
}

/** Keputusan untuk sebuah Temuan awal. */
enum class EarlyEnd(val key: String) {
    /** Memang BD; jamnya jam kejadian aslinya, kecuali mekanik menyebut jam lain. */
    BD("BD"),
    NOT_BD("BUKAN"),

    /** Sudah ada laporan atau barisnya. */
    KNOWN("ADA"),

    /** Unitnya aman dan lanjut jalan. */
    FINE("SELESAI")
}

/** Pilihan saat menyimpan Temuan awal. [remind] = pengingat tiap sekian menit, 0 = tidak diingatkan. */
data class EarlyForm(val wait: EarlyWait = EarlyWait.EARLY, val asked: String = "", val note: String = "", val remind: Int = 60) {
    companion object {
        val REMIND: List<Pair<Int, String>> = listOf(30 to "30 menit", 60 to "1 jam", 120 to "2 jam", 240 to "4 jam", 480 to "8 jam", 0 to "Tidak usah")
    }
}

/** Barisnya ternyata sudah diketik di sheet. */
data class EarlyRow(val row: Int, val date: String, val start: String, val status: String, val problem: String, val tab: String = "", val gone: Boolean = false)

/**
 * Laporan yang belum bisa diinput karena masih menunggu info mekanik atau GL. Tidak dihitung BD aktif dan tidak ikut baris salin sampai diputuskan;
 * lalu laporan yang sama yang menjadi BD, jadi tidak pernah ada BD kedua.
 */
data class EarlyFinding(
    val no: String, val unit: String, val wait: EarlyWait?, val title: String, val open: Boolean, val asked: String, val note: String, val since: Long, val remind: Int,
    /** Waktu pengingat berikutnya; 0 = tidak diingatkan. */
    val remindAt: Long,
    val date: String, val shift: String, val start: String, val hm: String, val place: String, val problem: String, val quote: ChatQuote?, val latest: LatestNews?, val row: EarlyRow?
) {
    val form: EarlyForm get() = EarlyForm(wait ?: EarlyWait.EARLY, asked, note, remind)

    companion object {
        fun of(v: Any?, rows: Map<*, *>?): EarlyFinding? {
            val o = v as? Map<*, *> ?: return null
            val no = o.text("no").ifEmpty { return null }
            val wait = EarlyWait.of(o["status"] as? String)
            return EarlyFinding(
                no, o.text("unit"), wait, o.text("nama"), o["buka"] == true && wait != null, o.text("ditanya"), o.text("alasan"), o.long("sejak"), o.long("ingat").toInt(), o.long("ingat_lagi"), o.text("tanggal"),
                o.text("shift"), o.text("jam"), o.text("hm"), o.text("posisi"), o.text("problem"),
                o.text("teks").ifBlank { null }?.let { ChatQuote(o.list("pesan").filterIsInstance<String>().firstOrNull().orEmpty(), o.long("waktu"), o.text("pengirim"), o.text("grup"), "", it) }, LatestNews.of(o["kini"]),
                (rows?.get(no) as? Map<*, *>)?.let { EarlyRow(it.long("baris").toInt(), it.text("tanggal"), it.text("mulai"), it.text("status"), it.text("problem"), it.text("tab"), it.long("h") > 0) }
            )
        }
    }
}

/** Kapan tiap sumber terakhir memberi kabar. */
data class Freshness(val chat: Long, val phone: Long, val reports: Long, val sheet: Long, val waiting: Int, val toCheck: Int)

/** Satu keputusan yang tercatat di website. */
data class Decision(val id: Long, val kind: String, val unit: String, val answer: String, val text: String, val by: String, val at: Long, val undoneAt: Long, val canUndo: Boolean)

/** Keadaan satu laporan di website: nomornya, statusnya, dan baris sheet-nya (0 = belum ada). */
data class ReportMark(
    val no: String, val unit: String, val status: String, val row: Int, val early: EarlyWait?,
    /** Belum dihitung BD: menuju workshop, masih running, atau selesai tanpa BD. */
    val notDown: NotYetDown? = null,
    /** Pengguna menyatakan tidak perlu diinput. */
    val skipped: Boolean = false,
    /** Status barisnya di sheet; null = belum ada barisnya, atau website versi sebelumnya. Tanpa baris tetapi READY = unitnya sudah RFU di baris lain. */
    val inSheet: UnitStatus? = null,
    /** Waktu RFU di sheet; 0 = belum RFU. */
    val readyAt: Long = 0
)

/** Apakah masih ada yang harus dikerjakan pengguna untuk satu pesan. */
enum class Standing {
    TO_DO,

    /** Sedang menunggu kabar lain atau pembacaan sheet berikutnya. */
    WAITING,

    /** Sudah ada di sheet, atau memang tidak perlu diinput. */
    DONE
}

/** Kata Pantauan tentang satu laporan, untuk ditulis di Cek laporan: "Di sheet baris 2138", "Belum ada di sheet", "Temuan awal, tunggu info GL". */
data class ReportState(
    val unit: String, val text: String, val tone: Tone, val row: Int = 0,
    /** Ada yang harus dikerjakan atau dijawab. */
    val todo: Boolean = tone == Tone.BAD,
    /** Keadaannya menurut sheet; null = barisnya belum ada, atau masih ada yang belum cocok. Dipakai menggantikan status pesannya di daftar singkat. */
    val status: UnitStatus? = null
) {
    enum class Tone { GOOD, WAIT, BAD }

    companion object {
        /** Jam di sheet selalu WITA. */
        private fun clock(at: Long): String = java.time.Instant.ofEpochMilli(at).atOffset(java.time.ZoneOffset.ofHours(8)).let { "%d.%02d".format(java.util.Locale.ROOT, it.hour, it.minute) }

        /** [full] = website-nya menyebut keadaan semua pesan, jadi laporan tanpa baris dan tanpa temuan memang tidak perlu diinput. */
        internal fun of(mark: ReportMark, found: Finding?, full: Boolean = false): ReportState? {
            val row = found?.row?.row ?: mark.row
            val at = if (row > 0) ", baris $row" else ""
            fun state(text: String, tone: Tone, todo: Boolean = tone == Tone.BAD, status: UnitStatus? = null) = ReportState(mark.unit, text, tone, row, todo, status)
            return when {
                mark.early != null -> state(if (mark.early == EarlyWait.EARLY) mark.early.label else "Temuan awal, " + mark.early.label.replaceFirstChar(Char::lowercase), Tone.WAIT)
                found == null -> when {
                    row > 0 && mark.inSheet != null -> state(mark.inSheet.label + (if (mark.inSheet == UnitStatus.READY && mark.readyAt > 0) " ${clock(mark.readyAt)}" else "") + " di sheet, baris $row", Tone.GOOD, status = mark.inSheet)
                    row > 0 -> state("Di sheet baris $row", Tone.GOOD)
                    mark.inSheet == UnitStatus.READY -> state("Unitnya sudah READY" + (if (mark.readyAt > 0) " ${clock(mark.readyAt)}" else "") + " di sheet", Tone.GOOD, status = UnitStatus.READY)
                    mark.notDown == NotYetDown.DONE -> state("Selesai tanpa BD", Tone.GOOD)
                    mark.notDown != null -> state("${mark.notDown.label.replaceFirstChar(Char::uppercase)}, belum BD", Tone.WAIT)
                    mark.skipped -> state("Anda nyatakan tidak perlu", Tone.GOOD)
                    full -> state("Tidak ada yang perlu diinput", Tone.GOOD)
                    else -> null
                }
                found.standby != null -> state("Unit standby, tunggu keputusan Anda", Tone.WAIT, todo = true)
                found.notClosed -> state("Di sheet belum Ready$at", Tone.WAIT, todo = true)
                else -> when (found.kind) {
                    FindingKind.WRONG_READY -> state("Di sheet sudah RFU$at", Tone.BAD)
                    FindingKind.NOT_ENTERED -> state("Belum ada di sheet", Tone.BAD)
                    FindingKind.CARRY -> state("Mungkin pendingan$at", Tone.WAIT, todo = true)
                    FindingKind.MAYBE_READY -> state("Perlu dipastikan$at", Tone.WAIT, todo = true)
                    FindingKind.UNSURE -> state("Belum dapat dipastikan", Tone.WAIT, todo = true)
                    FindingKind.TWICE_OPEN -> state("BD dobel, yang lama belum RFU$at", Tone.WAIT, todo = true)
                    else -> state("${found.kind.title.trimEnd('?')}$at", Tone.WAIT, todo = true)
                }
            }
        }
    }
}

/** Yang ditambahkan Pantauan di atas Cek sheet versi sebelumnya. */
data class Watch(
    val early: List<EarlyFinding>, val fresh: Freshness?, val decisions: List<Decision>,
    /** Pengenal kiriman HP ini → keadaan laporannya, dua hari terakhir. Satu pesan bisa menyebut beberapa unit. */
    val marks: Map<String, List<ReportMark>>,
    /** Pasangan tulisan yang menunggu persetujuan di website. */
    val lessons: Int,
    /** Kiriman yang menunggu jawaban pengguna; null = website versi sebelumnya, yang belum menyebut keadaan semua pesan. */
    val asked: Set<String>? = null,
    /** Kiriman yang dinyatakan bukan laporan. */
    val dropped: Set<String> = emptySet()
) {
    /** Kiriman yang belum atau tidak jadi laporan di website. */
    internal fun other(sendId: String): ReportState? = when {
        asked != null && sendId in asked -> ReportState("", "Menunggu jawaban Anda", ReportState.Tone.WAIT, todo = true)
        sendId in dropped -> ReportState("", "Dinyatakan bukan laporan", ReportState.Tone.GOOD)
        else -> null
    }

    /** Keputusan terakhir untuk [unit] yang masih bisa diurungkan. */
    fun lastDecision(unit: String): Decision? = decisions.filter { it.unit == unit && it.canUndo }.maxByOrNull { it.at }

    companion object {
        internal fun of(root: Map<*, *>, rows: Map<*, *>?): Watch {
            val s = root["segar"] as? Map<*, *>
            val marks = HashMap<String, MutableList<ReportMark>>()
            root.list("laporan").forEach { x ->
                val l = x as? List<*> ?: return@forEach
                val mark = ReportMark(l.getOrNull(0) as? String ?: return@forEach, l.getOrNull(1) as? String ?: "", l.getOrNull(2) as? String ?: "", (l.getOrNull(3) as? Double)?.toInt() ?: 0, EarlyWait.of(l.getOrNull(4) as? String), NotYetDown.of(l.getOrNull(6) as? String), l.getOrNull(6) == "ABAI", UnitStatus.of(l.getOrNull(7) as? String), (l.getOrNull(8) as? Double)?.toLong() ?: 0L)
                (l.getOrNull(5) as? List<*>)?.forEach { id -> if (id is String) marks.getOrPut(id) { ArrayList(1) } += mark }
            }
            return Watch(
                root.list("awal").mapNotNull { EarlyFinding.of(it, rows) }, s?.let { Freshness(it.long("pesan"), it.long("hp"), it.long("laporan"), it.long("sheet"), it.long("antre").toInt(), it.long("cek").toInt()) },
                root.list("keputusan").mapNotNull { x -> (x as? Map<*, *>)?.let { Decision(it.long("id"), it.text("k"), it.text("unit"), it.text("jawab"), it.text("teks"), it.text("oleh"), it.long("waktu"), it.long("urung"), it["bisa"] == true) } }, marks,
                root.list("pelajaran").count { (it as? Map<*, *>)?.get("status") == "usul" }, (root["lain"] as? Map<*, *>)?.list("cek")?.filterIsInstance<String>()?.toSet(),
                (root["lain"] as? Map<*, *>).list("bukan").filterIsInstance<String>().toSet()
            )
        }
    }
}
