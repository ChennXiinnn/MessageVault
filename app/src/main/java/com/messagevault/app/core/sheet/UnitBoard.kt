package com.messagevault.app.core.sheet

import com.messagevault.app.core.bd.BdStory
import java.time.LocalDate
import java.time.ZoneOffset

/** Keadaan sebuah unit sekarang, seperti ditulis di website: RFU di sheet disebut READY. */
enum class UnitStatus(val key: String, val label: String) {
    BD("BD", "BD"), CONTINUE("CONTINUE", "CONTINUE"), READY("RFU", "READY"),

    /** STANDBY di UPDATE UNIT dan dilaporkan BD di grup: masuk BD atau tidak, Base Control yang memutuskan. */
    STANDBY("STANDBY", "STANDBY");

    companion object {
        fun of(key: String?): UnitStatus? = entries.firstOrNull { it.key == key }
    }
}

/** Satu kejadian sebuah unit: barisnya di sheet, atau laporan grup yang belum ada barisnya. */
data class UnitCase(
    val status: UnitStatus,
    /** Baris di sheet; 0 = belum diinput. */
    val row: Int,
    val date: String, val start: String, val stop: String,
    /** BD DATE dan HOURS BD, bila mulainya di tanggal lain. */
    val since: String, val hours: String,
    /** Waktu mulai dan waktu RFU-nya; 0 = tidak diketahui. */
    val from: Long, val until: Long,
    val problem: String, val place: String, val code: String, val hm: String,
    /** Nomor laporannya di website; kosong = tidak pernah dilaporkan di grup. */
    val no: String,
    /** Kata grup bila berbeda dari sheet, dan kapan. */
    val said: UnitStatus?, val saidAt: Long,
    /** Temuan Pantauan untuk kejadian ini. */
    val findings: List<String>,
    /** Unitnya sudah RFU di baris itu sesudah kejadian ini mulai; 0 = belum. */
    val closedRow: Int, val closedAt: String,
    /** Jam mulainya dari waktu kirim pesan, bukan ditulis di laporannya. */
    val guessed: Boolean,
    /** Hanya ada kabar Ready di grup, tanpa BD di mana pun. */
    val onlyReady: Boolean,
    /** Laporannya datang sesudah sheet terakhir dibaca: bila sudah diinput, tandanya hilang sendiri. */
    val waiting: Boolean,
    /** Tab barisnya bila bukan tab terbaru: di awal bulan, baris kemarin ada di tab bulan lalu. */
    val tab: String = "",
    /** Barisnya sudah tidak ada di sheet, karena tabnya dikosongkan atau dihapus sesudah ganti bulan. */
    val gone: Boolean = false
) {
    val entered: Boolean get() = row > 0

    /** "baris 12", atau "baris 12 tab DESEMBER". */
    val where: String get() = "baris $row" + if (tab.isEmpty()) "" else " tab $tab"

    /** Sudah berapa lama BD pada [now], "2 j 15 m"; null = sudah RFU atau mulainya tidak diketahui. */
    fun span(now: Long): String? = if (status == UnitStatus.READY || from <= 0L) null else BdStory.duration(maxOf(0L, now - from))

    /** "7.40–8.05", "BD sejak 21/12 11.00", dengan tanggalnya bila bukan [newest]. */
    fun hoursText(newest: String): String {
        val day = if (date.isNotEmpty() && date != newest) date.take(5) + " " else ""
        if (since.isNotEmpty()) return "BD sejak ${since.take(5)}" + (if (hours.isNotEmpty()) " ${dots(hours)}" else "") + (if (stop.isNotEmpty()) ", RFU $day${dots(stop)}" else "")
        return day + dots(start) + if (stop.isNotEmpty()) (if (start.isEmpty()) "sampai " else "–") + dots(stop) else ""
    }

    /** Rinciannya dalam satu baris: jam, lamanya, lokasi, CODE, dan HM. */
    fun detail(newest: String, now: Long): String = listOfNotNull(
        hoursText(newest), span(now), place, code, "HM $hm".takeIf { hm.isNotEmpty() }, "jam dari waktu kirim pesan".takeIf { guessed }, WAITING.takeIf { waiting }
    ).filter { it.isNotEmpty() }.joinToString(" · ")

    companion object {
        /** Laporannya datang sesudah sheet terakhir dibaca: bila sudah diinput, tandanya hilang sendiri. */
        const val WAITING = "menunggu sheet dibaca"

        internal fun of(v: Any?): UnitCase? {
            val o = v as? Map<*, *> ?: return null
            val closed = o.list("t")
            return UnitCase(
                UnitStatus.of(o["s"] as? String) ?: return null, o.long("r").toInt(), o.text("d"), o.text("m"), o.text("z"), o.text("bd"), o.text("h"), o.long("a"), o.long("b"), o.text("p"), o.text("l"), o.text("c"), o.text("hm"), o.text("no"),
                UnitStatus.of(o["gs"] as? String), o.long("gw"), o.list("x").filterIsInstance<String>(), (closed.getOrNull(0) as? Double)?.toInt() ?: 0, closed.getOrNull(1) as? String ?: "", o.long("kira") > 0, o.long("hanya") > 0, o.long("tunda") > 0, o.text("tb"), o.long("hl") > 0
            )
        }

        internal fun dots(clock: String) = clock.replace(':', '.')
    }
}

/** Saringan di atas daftarnya, dengan jumlah unitnya. [short] untuk kotak angkanya yang sempit. */
enum class UnitFilter(val key: String, val label: String, val short: String = label) {
    NOT_ENTERED("belum", "Belum diinput"), TO_CLOSE("siap", "Tinggal di-RFU-kan", "Tinggal RFU"), TO_DECIDE("pasti", "Perlu dipastikan", "Pastikan"), BD("bd", "BD"), CONTINUE("cont", "CONTINUE"), READY("rfu", "READY"),

    /** BD dan CONTINUE sekaligus: dibuka dari angka di Beranda, jadi tidak punya kotak angka sendiri. */
    DOWN("turun", "Belum RFU");

    fun takes(u: UnitNow): Boolean = when (this) {
        NOT_ENTERED -> u.has(FindingKind.NOT_ENTERED) && u.standby == null
        TO_CLOSE -> u.has(FindingKind.NOT_READY) || u.has(FindingKind.TWICE_OPEN) || u.overnight
        TO_DECIDE -> u.asked.isNotEmpty() || DECIDE.any { u.has(it) && !(it == FindingKind.NOT_CARRIED && u.overnight) } || u.standby != null && u.has(FindingKind.NOT_ENTERED)
        BD -> u.status == UnitStatus.BD
        CONTINUE -> u.status == UnitStatus.CONTINUE
        READY -> u.status == UnitStatus.READY
        DOWN -> u.status == UnitStatus.BD || u.status == UnitStatus.CONTINUE
    }

    companion object {
        /** Yang punya kotak angka, urut dari kiri: yang harus dikerjakan, lalu keadaannya. */
        val shown: List<UnitFilter> = entries.filter { it != DOWN }

        private val DECIDE = listOf(FindingKind.WRONG_READY, FindingKind.MAYBE_READY, FindingKind.CARRY, FindingKind.UNSURE, FindingKind.NOT_CARRIED, FindingKind.NO_STOP)
    }
}

/** Satu unit dengan keadaannya sekarang. */
data class UnitNow(
    val unit: String,
    /** Null = baru ada pesan yang belum pasti. */
    val status: UnitStatus?,
    /** Statusnya dari grup: kejadiannya belum ada barisnya di sheet. */
    val fromGroup: Boolean,
    /** Kejadian yang menentukan statusnya. */
    val main: Int,
    /** Waktu yang menentukan urutannya: mulai BD, atau RFU-nya. */
    val at: Long,
    /** Keterangan di UPDATE UNIT, "STANDBY WAITING PLAN"; null = beroperasi. */
    val standby: String?,
    val section: String, val flags: Set<FindingKind>, val cases: List<UnitCase>,
    /** Pesan grup yang masih ditanyakan. */
    val asked: List<AskedMessage> = emptyList(),
    /** BD semalam yang di grup sudah Ready sesudah jam 7: barisnya kemarin sudah benar, yang kurang baris hari ini yang sudah RFU. */
    val overnight: Boolean = false
) {
    val case: UnitCase? get() = cases.getOrNull(main) ?: cases.firstOrNull()

    /** Kejadian lain yang barisnya belum ada di sheet. */
    val alsoMissing: List<UnitCase> get() = cases.filter { c -> c !== case && !c.entered && c.findings.any { it.startsWith("belum|") } }

    /** Kejadian sebelumnya yang sudah ada di sheet: "Low power 7.00–9.00 sudah READY". */
    val before: UnitCase? get() = cases.firstOrNull { it !== case && it.entered }

    fun has(kind: FindingKind): Boolean = kind in flags

    /** "Ready 9.00, BD 7.00 · KM 14 · baris 12", atau "10.02 · 45 m · KM 14" untuk yang masih BD. */
    fun line(newest: String, now: Long): String {
        val c = case ?: return ""
        val time = when {
            status != UnitStatus.READY -> c.hoursText(newest)
            c.stop.isEmpty() -> ""
            else -> "Ready " + (if (c.date.isNotEmpty() && c.date != newest) c.date.take(5) + " " else "") + UnitCase.dots(c.stop) + if (c.start.isNotEmpty() && c.since.isEmpty()) ", BD ${UnitCase.dots(c.start)}" else ""
        }
        return listOfNotNull(time, if (status == UnitStatus.READY) null else c.span(now), c.place, if (c.entered) c.where else if (c.waiting) UnitCase.WAITING else null).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /** Ada yang harus dikerjakan atau dijawab. */
    val todo: Boolean get() = UnitFilter.NOT_ENTERED.takes(this) || UnitFilter.TO_CLOSE.takes(this) || UnitFilter.TO_DECIDE.takes(this)

    /** Kenapa unit ini perlu dikerjakan, dalam satu kalimat; null bila statusnya sudah cukup jelas. [clock] = penulisan jam. */
    fun why(newest: String, clock: (Long) -> String): String? {
        val out = ArrayList<String>()
        if (standby != null && has(FindingKind.NOT_ENTERED)) out += "Di UPDATE UNIT unit ini $standby. Masuk BD atau tidak, Anda yang memutuskan"
        val ready = cases.firstOrNull { it.said == UnitStatus.READY }?.let { " " + clock(it.saidAt) } ?: ""
        if (has(FindingKind.NOT_READY)) out += "Di grup sudah Ready$ready, di sheet belum RFU"
        if (has(FindingKind.TWICE_OPEN)) out += "Baris yang lebih baru sudah RFU, baris lamanya belum"
        if (has(FindingKind.WRONG_READY)) out += "Di sheet sudah RFU, tetapi grup menulis BD lagi" + (cases.firstOrNull { it.said == UnitStatus.BD }?.let { " " + clock(it.saidAt) } ?: "")
        if (has(FindingKind.MAYBE_READY)) out += "Di sheet sudah RFU, grup juga menulis masalah lain di jam yang sama"
        if (has(FindingKind.CARRY)) out += "Mungkin pendingan BD semalam"
        if (overnight) out += "Di grup sudah Ready$ready, baris hari ini belum ada" else if (has(FindingKind.NOT_CARRIED)) out += "Masih BD kemarin, belum ditulis di ${newest.take(5)}"
        if (has(FindingKind.NO_STOP)) out += "BD STOP masih kosong di tanggal yang sudah lewat"
        if (has(FindingKind.UNSURE) && !has(FindingKind.NOT_READY)) out += if (case?.onlyReady == true) "Ada kabar Ready di grup, tetapi BD-nya tidak ada di grup maupun di sheet" else "Belum dapat dipastikan dari data yang ada"
        return out.joinToString(". ").ifEmpty { null }
    }

    companion object {
        internal fun of(v: Any?): UnitNow? {
            val o = v as? Map<*, *> ?: return null
            return UnitNow(
                o.text("u").ifEmpty { return null }, UnitStatus.of(o["s"] as? String) ?: return null, o.long("g") > 0, o.long("i").toInt(), o.long("w"), o.text("std").ifEmpty { null }, o.text("sek"),
                o.list("f").mapNotNull { FindingKind.of(it as? String) }.toSet(), o.list("k").mapNotNull(UnitCase::of),
                overnight = o.long("pg") > 0
            )
        }
    }
}

/** Bagian daftar "Semua unit", urut dari atas. */
enum class UnitGroup(val title: String) { TODO("Perlu dikerjakan"), CONTINUE("CONTINUE"), BD("BD"), OLD("BD lama"), READY("READY") }

/**
 * Keadaan semua unit di TANGGAL terbaru sheet dan sehari sebelumnya. Dihitung server dengan patokan sheet, dan dipakai semua menu di HP maupun di website:
 * yang barisnya sudah ada di sheet berstatus seperti di sheet, dan kejadian dari grup yang belum ada barisnya disebut belum diinput.
 */
data class UnitBoard(val newest: String, val units: List<UnitNow>) {
    private val first: LocalDate? = SheetDate.of(newest)?.minusDays(1)

    /** Pesan grup yang masih ditanyakan ikut di unitnya. Unit yang belum punya kejadian apa pun ditambahkan. */
    fun with(asked: List<AskedMessage>?): UnitBoard {
        // Mulai jam 7 pagi WITA di tanggal kemarinnya; yang lebih lama tetap ada di Putuskan.
        val since = first?.atTime(7, 0)?.toInstant(ZoneOffset.ofHours(8))?.toEpochMilli() ?: 0L
        val by = LinkedHashMap<String, MutableList<AskedMessage>>()
        asked.orEmpty().filter { it.quote.at >= since }.forEach { m -> m.units.forEach { by.getOrPut(it) { ArrayList(1) } += m } }
        if (by.isEmpty()) return this
        val known = units.mapTo(HashSet()) { it.unit }
        return copy(units = units.map { u -> by[u.unit]?.let { u.copy(asked = it) } ?: u } + by.filterKeys { it !in known }.map { (u, l) -> UnitNow(u, null, true, 0, l[0].quote.at, null, "", emptySet(), emptyList(), l) })
    }

    fun of(unit: String): UnitNow? = units.firstOrNull { it.unit == unit }

    fun count(filter: UnitFilter): Int = units.count(filter::takes)

    /** Untuk Beranda: yang harus dikerjakan dulu, lalu BD yang paling baru. BD lama dibawa terus tiap tanggal, jadi tidak ikut. */
    fun first(): List<UnitNow> = down.filter { !old(it) || it.todo }.sortedWith(compareByDescending<UnitNow> { UnitFilter.NOT_ENTERED.takes(it) || UnitFilter.TO_CLOSE.takes(it) }.thenByDescending { it.at })

    /** Yang sekarang BD atau CONTINUE, yang sudah ada di sheet maupun yang belum. */
    val down: List<UnitNow> get() = units.filter(UnitFilter.DOWN::takes)

    val todo: List<UnitNow>
        get() = units.filter { it.todo }.sortedBy { u -> if (UnitFilter.NOT_ENTERED.takes(u) || UnitFilter.TO_CLOSE.takes(u) || u.has(FindingKind.NOT_ENTERED)) 0 else if (u.asked.isNotEmpty()) 1 else 2 }

    /** BD yang mulainya sebelum kemarin: dibawa terus dari tanggal ke tanggal, jadi dilipat. */
    fun old(u: UnitNow): Boolean = u.case?.since?.let(SheetDate::of)?.let { d -> first != null && d.isBefore(first) } == true

    /** Isi tiap bagian; yang kosong tidak ikut. */
    fun groups(): List<Pair<UnitGroup, List<UnitNow>>> {
        val rest = units.filter { !it.todo }
        val bd = rest.filter { it.status == UnitStatus.BD }
        return listOf(
            UnitGroup.TODO to todo, UnitGroup.CONTINUE to rest.filter { it.status == UnitStatus.CONTINUE }, UnitGroup.BD to bd.filter { !old(it) }, UnitGroup.OLD to bd.filter(::old), UnitGroup.READY to rest.filter { it.status == UnitStatus.READY }
        ).filter { it.second.isNotEmpty() }
    }

    /**
     * Mencari selagi diketik: "92" menemukan DT-920, "ex 929" menemukan EX-929, dan kata lain dicari di masalah, lokasi, dan pesannya. Yang nomornya
     * persis sama paling depan.
     */
    fun find(query: String): List<UnitNow> {
        val q = query.trim()
        if (q.isEmpty()) return units
        val m = CODE.matchEntire(q.uppercase())
        if (m != null) {
            val type = m.groupValues[1].let { ALIAS[it] ?: it }
            val number = m.groupValues[2]
            val hits = units.mapNotNull { u -> NUMBER.matchEntire(u.unit)?.let { Triple(u, it.groupValues[1], it.groupValues[2]) } }.filter { (_, t, n) -> n.startsWith(number) && (type.isEmpty() || t == type || type == "D" && t == "DZ") }
            return hits.sortedBy { (_, t, n) -> if (n == number) (if (t == "DT") 0 else 1) else 2 }.map { it.first }
        }
        val words = q.lowercase().split(' ').filter { it.isNotEmpty() }
        return units.filter { u -> (u.unit + " " + u.cases.joinToString(" ") { it.problem + " " + it.place } + " " + u.asked.joinToString(" ") { it.quote.text }).lowercase().let { t -> words.all { it in t } } }
    }

    companion object {
        private val CODE = Regex("(?:(?:[A-Z]{2,4}[\\s-]+)?(DT|EXCA|EX|ADT|LV|WT|MG|DZ|D|GS|LP|TL|RB|FT|MH|CT|TH|ST|CP|VB|LB|CS|WP|BREAKER|DOZER)\\s*[-. ]*\\s*)?0*(\\d{1,4})")
        private val NUMBER = Regex("(?:.*-)?([A-Z]+)-0*(\\d+)")
        private val ALIAS = mapOf("EXCA" to "EX", "BREAKER" to "RB", "DOZER" to "D")

        /** Null = website versi sebelumnya, yang belum menghitungnya. */
        internal fun of(result: Map<*, *>): UnitBoard? = if (result["unit"] !is List<*>) null else UnitBoard(result.text("terbaru"), result.list("unit").mapNotNull(UnitNow::of))
    }
}
