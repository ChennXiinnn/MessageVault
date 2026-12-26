package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BkCase
import com.messagevault.app.core.bd.BkCode
import com.messagevault.app.core.bd.BkPerson
import com.messagevault.app.core.bd.BkPlace
import com.messagevault.app.core.bd.BkUnit

/** Satu baris Google Sheet Base Control yang dipelajari. */
data class SheetLogRow(
    val tab: String, val row: Int, val date: String, val unit: String, val hm: String, val start: String, val stop: String, val code: String, val place: String,
    val problem: String, val major: String, val action: String, val people: String
) {
    internal val key: String get() = "$tab|$row"

    /** "26/12/2026" → 20261226, supaya bisa dibandingkan; 0 = tidak terbaca. */
    val day: Int get() = dayOf(date)

    internal fun list(): List<Any> = listOf(tab, row, date, unit, hm, start, stop, code, place, problem, major, action, people)

    companion object {
        internal fun of(v: Any?): SheetLogRow? {
            val l = v as? List<*> ?: return null
            fun s(i: Int) = l.getOrNull(i) as? String ?: ""
            val row = (l.getOrNull(1) as? Double)?.toInt() ?: return null
            return SheetLogRow(s(0), row, s(2), s(3).ifEmpty { return null }, s(4), s(5), s(6), s(7), s(8), s(9), s(10), s(11), s(12))
        }

        internal fun dayOf(date: String): Int = Regex("^(\\d{2})/(\\d{2})/(\\d{4})$").find(date)?.let { m -> (m.groupValues[3] + m.groupValues[2] + m.groupValues[1]).toInt() } ?: 0
    }
}

/** Satu halaman bahan belajar dari server. */
class SheetLessons(
    /** Penanda untuk permintaan berikutnya. */
    val next: String, val more: Boolean, val rows: List<SheetLogRow>,
    /** Baris terakhir tiap tab: yang sesudahnya sudah dihapus dari sheet. */
    val last: Map<String, Int>,
    val units: List<String>?, val people: List<BkPerson>?, val peopleAt: Long, val codes: List<BkCode>, val majors: List<String>
) {
    companion object {
        fun parse(text: String): SheetLessons? {
            val o = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull() ?: return null
            val next = o["sampai"] as? String ?: return null
            val staff = o["orang"] as? Map<*, *>
            val rules = o["ketentuan"] as? Map<*, *>
            return SheetLessons(
                next, o["lagi"] == true, (o["baris"] as? List<*> ?: return null).mapNotNull(SheetLogRow::of),
                (o["akhir"] as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) -> (v as? Double)?.let { k.toString() to it.toInt() } }.toMap(),
                (o["unit"] as? List<*>)?.filterIsInstance<String>(),
                (staff?.get("rows") as? List<*>)?.mapNotNull(SheetLog::person), (staff?.get("ts") as? Double)?.toLong() ?: 0L,
                (rules?.get("code") as? List<*>).orEmpty().mapNotNull { c -> (c as? List<*>)?.let { l -> (l.getOrNull(0) as? String)?.let { BkCode(it, l.getOrNull(1) as? String ?: "", l.getOrNull(2) as? String ?: "") } } },
                (rules?.get("komponen") as? List<*>).orEmpty().filterIsInstance<String>()
            )
        }
    }
}

/**
 * Yang sudah dipelajari dari Google Sheet Base Control lewat server: baris-barisnya, daftar unit, karyawan, dan pilihan resmi. Digabung ke pengetahuan
 * yang diimpor, tidak menggantikannya. Berisi nama karyawan, jadi hanya disimpan terenkripsi di HP.
 */
class SheetLog(
    val next: String? = null, val rows: List<SheetLogRow> = emptyList(), val units: List<String> = emptyList(), val people: List<BkPerson> = emptyList(), val peopleAt: Long = 0,
    val codes: List<BkCode> = emptyList(), val majors: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = rows.isEmpty() && units.isEmpty() && people.isEmpty()

    /** Baris bernomor sama digantikan, dan yang sudah tidak ada di sheet dibuang. Yang disimpan paling banyak [MAX_ROWS] baris terbaru. */
    fun plus(page: SheetLessons): SheetLog {
        val all = LinkedHashMap<String, SheetLogRow>(rows.size + page.rows.size)
        rows.forEach { all[it.key] = it }
        page.rows.forEach { all[it.key] = it }
        val kept = all.values.filter { r -> page.last[r.tab.substringAfter('/')]?.let { r.row <= it } != false }
        // Daftar yang datang kosong (servernya belum memuat data induknya) tidak menghapus yang sudah dikenal.
        val staff = page.people?.takeIf { it.isNotEmpty() }
        return SheetLog(
            page.next, if (kept.size > MAX_ROWS) kept.sortedBy { it.day }.takeLast(MAX_ROWS) else kept, page.units?.takeIf { it.isNotEmpty() } ?: units, staff ?: people, if (staff != null) page.peopleAt else peopleAt,
            page.codes.ifEmpty { codes }, page.majors.ifEmpty { majors }
        )
    }

    fun encode(): String = Json.write(
        mapOf(
            "next" to next, "rows" to rows.map { it.list() }, "units" to units, "people" to people.map { listOf(it.name, it.section, it.code, it.job, it.mechanic) }, "peopleAt" to peopleAt,
            "codes" to codes.map { listOf(it.code, it.label, it.schedule) }, "majors" to majors
        )
    )

    /** [base] ditambah semua yang dipelajari dari sheet; [base] null = belum ada berkas pengetahuan yang diimpor. */
    fun improve(base: BdKnowledge?): BdKnowledge? {
        if (isEmpty) return base
        val known = base ?: BdKnowledge.empty()
        // Tanggal yang barisnya sudah ada di berkas pengetahuan tidak dihitung dua kali.
        val fresh = rows.filter { it.date !in known.days }
        val newest = fresh.sortedWith(compareBy({ it.day }, { it.row }))

        val units = LinkedHashMap(known.units)
        this.units.forEach { if (it !in units) units[it] = BkUnit(it, null, emptyList(), 0) }
        for (r in newest) {
            val old = units[r.unit] ?: BkUnit(r.unit, null, emptyList(), 0)
            val hm = hourMeter(r.hm)?.takeIf { h -> old.hm == null || h - old.hm in 0..MAX_HM_STEP }
            units[r.unit] = old.copy(hm = hm ?: old.hm, places = if (r.place.isEmpty()) old.places else (listOf(r.place) + old.places.filter { it != r.place }).take(6), count = old.count + 1)
        }

        val places = LinkedHashMap<String, BkPlace>()
        known.places.forEach { places[it.key] = it }
        for (r in fresh) if (r.place.isNotEmpty()) {
            val key = BdKnowledge.placeKey(r.place)
            if (key.isNotEmpty()) places[key] = places[key]?.let { it.copy(count = it.count + 1) } ?: BkPlace(r.place, 1, key)
        }

        val cases = fresh.filter { it.problem.isNotEmpty() && it.major.isNotEmpty() }.groupBy { Triple(it.problem.lowercase(), it.major, it.action.lowercase()) }
            .map { (_, l) -> l.last().let { BkCase(it.problem, it.major, it.action, l.size, it.unit, it.code) } }

        val codes = known.codes + this.codes.filter { c -> known.codes.none { it.code == c.code } }
        val majors = if (known.majors.isEmpty()) known.majors else known.majors + majors.filter { it !in known.majors }.associateWith { "" }
        return known.with(
            units = units, places = places.values.toList(), people = if (people.isNotEmpty() && peopleAt > known.peopleAt) people else known.people, cases = known.cases + cases, codes = codes, majors = majors,
            until = newest.lastOrNull()?.takeIf { it.day > SheetLogRow.dayOf(known.until.orEmpty()) }?.date ?: known.until
        )
    }

    companion object {
        /** Kira-kira dua bulan isi sheet. */
        const val MAX_ROWS = 6_000
        private const val MAX_HM_STEP = 1_500

        fun decode(text: String): SheetLog? = runCatching {
            val o = Json.parse(text) as Map<*, *>
            fun list(k: String) = o[k] as? List<*> ?: emptyList<Any?>()
            SheetLog(
                o["next"] as? String, list("rows").mapNotNull(SheetLogRow::of), list("units").filterIsInstance<String>(), list("people").mapNotNull(::person), (o["peopleAt"] as? Double)?.toLong() ?: 0L,
                list("codes").mapNotNull { c -> (c as? List<*>)?.let { l -> (l.getOrNull(0) as? String)?.let { BkCode(it, l.getOrNull(1) as? String ?: "", l.getOrNull(2) as? String ?: "") } } }, list("majors").filterIsInstance<String>()
            )
        }.getOrNull()

        internal fun person(v: Any?): BkPerson? {
            val l = v as? List<*> ?: return null
            fun s(i: Int) = l.getOrNull(i) as? String ?: ""
            return BkPerson(s(0).ifBlank { return null }, s(1), s(2), s(3), l.getOrNull(4) == true)
        }

        /** "6.647" dan "6647" → 6647; "6.443,6" → 6443. */
        internal fun hourMeter(text: String): Int? = text.substringBefore(',').filter { it.isDigit() }.takeIf { it.length in 1..6 }?.toIntOrNull()?.takeIf { it > 0 }
    }
}
