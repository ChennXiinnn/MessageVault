package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import java.util.Locale

/**
 * Kolom Google Sheet Base Control mulai SHIFT, urut dan bernama seperti di sana. [key] sama dengan yang dipakai server, [width] lebarnya di tabel (dp).
 * [KIND] bukan kolom: jenis unit (DT, ADT, EX) yang di sheet menyatu dengan UNIT, hanya untuk menyaring.
 */
enum class SheetField(val key: String, val title: String, val width: Int) {
    KIND("jenis", "JENIS UNIT", 0),
    SHIFT("shift", "SHIFT", 62),
    DATE("tanggal", "TANGGAL", 88),
    UNIT("unit", "UNIT", 98),
    HM("hm", "HM BD", 72),
    BD_DATE("bd_date", "BD DATE", 88),
    HOURS("hours", "HOURS BD", 66),
    START("bd_start", "BD START", 62),
    STOP("bd_stop", "BD STOP", 62),
    TOTAL("total", "TOTAL BD", 70),
    STATUS("status", "STATUS", 112),
    CODE("code", "CODE", 56),
    DESC("desc", "DESC CODE", 150),
    TYPE("type", "TYPE BD", 104),
    PLACE("posisi", "POSITION BD", 118),
    PROBLEM("problem", "PROBLEM", 230),
    MAJOR("komponen", "KOMPONENT", 150),
    ACTION("tindakan", "TINDAKAN PERBAIKAN", 280),
    GREASING("g", "GREASING", 80),
    SERVICE("s", "SERVICE", 70),
    INSPECTION("i", "INSPECTION", 88),
    TYRE("t", "TYRE", 52),
    FREQUENCY("f", "FREQUENSI BD", 88),
    PEOPLE("man_power", "MAN POWER", 230);

    companion object {
        /** Ke-23 kolomnya, urut seperti di sheet. */
        val columns: List<SheetField> = entries.drop(1)

        fun of(key: String?): SheetField? = entries.firstOrNull { it.key == key }
    }
}

/** Satu baris di sheet, apa adanya. */
data class SheetEntry(
    val row: Int,
    /** Isi kolom A: "TL", "G", biasanya kosong. */
    val mark: String,
    /** Isi [SheetField.columns], urutannya sama. */
    val cells: List<String>,
    /** Kolom STATUS; dihitung dari BD STOP bila rumusnya belum mengisi. */
    val status: String,
    /** Mulai berhenti di baris ini, dan mulai BD-nya menurut BD DATE; hanya untuk yang belum RFU di tanggal terbaru. */
    val since: Long?, val downSince: Long?
) {
    val unit: String get() = this[SheetField.UNIT]

    /** BD STOP masih kosong: lamanya dihitung di HP, karena rumus di sheet menjadi minus begitu lewat tengah malam. */
    val running: Boolean get() = status == CONTINUE && since != null

    /** Dibawa dari tanggal sebelumnya. */
    val carried: Boolean get() = since != null && downSince != null && downSince < since

    /** Jenis unitnya kata terakhir sebelum nomornya, juga bila di depannya ada nama perusahaan. */
    operator fun get(field: SheetField): String = if (field == SheetField.KIND) unit.substringBeforeLast('-').substringAfterLast('-') else cells[field.ordinal - 1]

    /** TOTAL BD dalam jam. */
    fun total(now: Long): Double? = if (running) maxOf(0.0, (now - since!!) / 3_600_000.0) else hours(this[SheetField.TOTAL])

    fun totalText(now: Long): String = if (running) hoursText(total(now)!!) else this[SheetField.TOTAL]

    /** Nilai baris ini untuk disaring; "" = kosong. Man power dipisah per nama, jadi bisa lebih dari satu. */
    fun values(field: SheetField, now: Long): List<String> = when (field) {
        SheetField.STATUS -> listOf(status)
        SheetField.TOTAL -> listOf(total(now)?.let { h -> RANGES.first { h < it.first }.second }.orEmpty())
        SheetField.PEOPLE -> this[field].split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf("") }
        else -> listOf(this[field])
    }

    /** Cari bebas di semua kolom: setiap kata harus ada. "dt904" juga menemukan DT-904. */
    fun matches(query: String): Boolean {
        val words = query.lowercase(Locale.ROOT).split(' ', '\n', '\t').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val text = (listOf(status) + cells).joinToString(" ").lowercase(Locale.ROOT)
        val tight by lazy { squeeze(text) }
        return words.all { w -> w in text || w.any { it.isDigit() } && w.any { it in 'a'..'z' } && squeeze(w) in tight }
    }

    companion object {
        const val BD = "BD"
        const val CONTINUE = "CONTINUE"
        const val RFU = "RFU"

        /** TOTAL BD disaring per rentang: angkanya hampir selalu berbeda-beda. */
        internal val RANGES = listOf(1.0 to "Di bawah 1 jam", 2.0 to "1 sampai 2 jam", 6.0 to "2 sampai 6 jam", 12.0 to "6 sampai 12 jam", 23.95 to "12 sampai 24 jam", Double.MAX_VALUE to "24 jam")

        /** "24,0" → 24.0 */
        fun hours(text: String): Double? = text.trim().replace(".", "").replace(',', '.').toDoubleOrNull()

        fun hoursText(h: Double): String = String.format(Locale.ROOT, "%.1f", h).replace('.', ',')

        /** Tulisan yang sama selain huruf besar dan tanda bacanya. */
        fun sameText(a: String, b: String): Boolean = squeeze(a) == squeeze(b)

        internal fun squeeze(s: String): String = s.lowercase(Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' }

        /** Yang berubah sejak pembaruan sebelumnya: nomor baris → kolom yang berubah, atau null bila barisnya baru. */
        fun changes(old: List<SheetEntry>, new: List<SheetEntry>): Map<Int, Set<SheetField>?> {
            val before = old.associateBy { it.row }
            val out = LinkedHashMap<Int, Set<SheetField>?>()
            for (e in new) {
                val b = before[e.row]
                if (b == null) out[e.row] = null
                else SheetField.columns.filterTo(LinkedHashSet()) { f -> b[f] != e[f] && !(f == SheetField.TOTAL && e.running) }.takeIf { it.isNotEmpty() }?.let { out[e.row] = it }
            }
            return out
        }
    }
}

/** Baris di antaranya yang tidak ikut tampil: TANGGAL-nya lain, atau UNIT-nya bukan kode unit. */
data class SheetAside(val row: Int, val why: String)

/** Isi sheet untuk satu tanggal. Yang memilih tanggal terbarunya server, jadi website dan HP selalu menampilkan tanggal yang sama. */
class SheetDay(
    /** Penanda isi; dikirim lagi supaya server cukup menjawab "sama" bila tidak ada yang berubah. */
    val version: String,
    /** Tanggal yang ditampilkan, "27/12/2026"; kosong = belum ada baris. */
    val date: String,
    /** Tanggal terbaru yang dibuat di sheet. */
    val newest: String,
    /** Urut nomor barisnya, sama dengan di sheet. */
    val entries: List<SheetEntry>, val aside: List<SheetAside>, val source: SheetSource, val setup: SheetSetup
) {
    val isNewest: Boolean get() = date == newest

    fun with(setup: SheetSetup): SheetDay = SheetDay(version, date, newest, entries, aside, source, setup)

    companion object {
        /** Null bila bukan jawaban menu Laporan. */
        fun parse(text: String): SheetDay? = root(text)?.let(::of)

        internal fun of(o: Map<*, *>): SheetDay? {
            val setup = SheetCheck.setupOf(o["atur"] as? Map<*, *> ?: return null)
            val s = o["sumber"] as? Map<*, *> ?: return null
            val rows = o["baris"] as? List<*> ?: return null
            // Letak kolom menurut jawabannya, supaya kolom yang ditambahkan server kemudian hari tidak menggeser isinya.
            val order = (o["kolom"] as? List<*>).orEmpty()
            val at = SheetField.columns.map { order.indexOf(it.key) }
            val since = o["jalan"] as? Map<*, *>
            return SheetDay(
                o["v"] as? String ?: return null, o["tanggal"] as? String ?: "", o["baru"] as? String ?: "", rows.mapNotNull { entry(it, at, since) },
                (list(o["lain"]) { l -> SheetAside(number(l, 0) ?: return@list null, "TANGGAL-nya ${l.getOrNull(1)}, ${l.getOrNull(2)}") } +
                    list(o["tolak"]) { l -> SheetAside(number(l, 0) ?: return@list null, "UNIT-nya tertulis ${l.getOrNull(1)}") }).sortedBy { it.row },
                SheetSource(s["id"] as? String ?: "", s["tab"] as? String ?: "", (s["gid"] as? Double)?.toLong(), (s["huruf"] as? String).orEmpty().ifEmpty { "D" }, 0, emptyList(), emptyList(), s["tempel"] == true), setup
            )
        }

        /** Tanggal yang bisa dilihat beserta jumlah barisnya, yang terbaru di atas. */
        fun days(text: String): List<Pair<String, Int>>? = root(text)?.get("hari")?.let { h -> list(h) { l -> (l.getOrNull(0) as? String)?.let { it to (number(l, 1) ?: 0) } } }

        internal fun root(text: String): Map<*, *>? = runCatching { Json.parse(text) }.getOrNull() as? Map<*, *>
        private fun number(l: List<*>, i: Int): Int? = (l.getOrNull(i) as? Double)?.toInt()
        private fun <T : Any> list(v: Any?, of: (List<*>) -> T?): List<T> = (v as? List<*>).orEmpty().mapNotNull { (it as? List<*>)?.let(of) }

        private fun entry(v: Any?, at: List<Int>, since: Map<*, *>?): SheetEntry? {
            val l = v as? List<*> ?: return null
            val row = number(l, 0) ?: return null
            val raw = l.getOrNull(2) as? List<*> ?: return null
            val cells = at.map { i -> if (i < 0) "" else raw.getOrNull(i) as? String ?: "" }
            val mark = l.getOrNull(1) as? String ?: ""
            val stop = cells[SheetField.STOP.ordinal - 1]
            val status = cells[SheetField.STATUS.ordinal - 1].ifEmpty { if (mark.equals("G", true)) "GROUNDTEST" else if (stop.isEmpty()) SheetEntry.CONTINUE else if (stop == "7:00") SheetEntry.BD else SheetEntry.RFU }
            val from = since?.get(row.toString()) as? List<*>
            return SheetEntry(row, mark, cells, status, (from?.getOrNull(0) as? Double)?.toLong(), (from?.getOrNull(1) as? Double)?.toLong())
        }
    }
}

/** Jawaban server untuk menu Laporan. */
sealed interface SheetDayAnswer {
    /** Isinya masih sama dengan yang sudah ada di HP; yang baru hanya keadaan jembatannya. */
    data class Same(val setup: SheetSetup) : SheetDayAnswer

    /** [text] disimpan supaya isi terakhirnya tetap bisa dilihat tanpa sinyal. */
    class Full(val text: String, val day: SheetDay) : SheetDayAnswer

    companion object {
        fun parse(text: String): SheetDayAnswer? {
            val o = SheetDay.root(text) ?: return null
            if (o["sama"] == true) return (o["atur"] as? Map<*, *>)?.let { Same(SheetCheck.setupOf(it)) }
            return SheetDay.of(o)?.let { Full(text, it) }
        }
    }
}

/**
 * Saringan satu kolom, cara kerjanya seperti filter Google Sheet. [only] false = semua kecuali [values], jadi nilai yang baru muncul tetap tampil;
 * true = hanya [values].
 */
data class SheetPick(val only: Boolean, val values: Set<String>) {
    fun shows(value: String): Boolean = (value in values) == only
}

/** Satu pilihan di daftar saringan beserta jumlah barisnya; "" = kosong. */
data class SheetValue(val value: String, val count: Int, val on: Boolean)

/** Yang dipilih pengguna untuk menu Laporan: saringan per kolom, kolom yang disembunyikan, dan tabel atau kartu. Urutan barisnya tidak pernah diubah. */
data class SheetView(val picks: Map<SheetField, SheetPick> = emptyMap(), val hidden: Set<SheetField> = emptySet(), val table: Boolean = false) {
    fun shows(field: SheetField): Boolean = field !in hidden

    fun passes(e: SheetEntry, now: Long, except: SheetField? = null): Boolean = picks.all { (f, p) -> f == except || e.values(f, now).any(p::shows) }

    /** Nilai yang ada di baris yang lolos saringan kolom lain. Kosong paling atas; yang dipilih tetapi sekarang tidak ada barisnya tetap ditulis. */
    fun values(entries: List<SheetEntry>, field: SheetField, now: Long): List<SheetValue> {
        val counts = LinkedHashMap<String, Int>()
        for (e in entries) if (passes(e, now, field)) for (v in e.values(field, now)) counts[v] = (counts[v] ?: 0) + 1
        val pick = picks[field]
        if (pick?.only == true) pick.values.forEach { counts.getOrPut(it) { 0 } }
        return counts.entries.sortedWith { a, b -> compare(field, a.key, b.key) }.map { SheetValue(it.key, it.value, pick?.shows(it.key) != false) }
    }

    /** [all] = semua nilai yang sekarang ada di daftarnya. */
    fun toggle(field: SheetField, value: String, on: Boolean, all: Collection<String>): SheetView {
        val old = picks[field]
        val only = old?.only == true
        val values = old?.values.orEmpty().let { if (on == only) it + value else it - value }
        return pick(field, if (if (only) values.containsAll(all) else values.isEmpty()) null else SheetPick(only, values))
    }

    /** Null = tampilkan semua. */
    fun pick(field: SheetField, pick: SheetPick?): SheetView = copy(picks = if (pick == null) picks - field else picks + (field to pick))

    fun summary(field: SheetField): String {
        val p = picks[field] ?: return "semua"
        if (p.values.isEmpty()) return "tidak ada yang dipilih"
        return (if (p.only) "" else "tanpa ") + p.values.take(2).joinToString(", ") { it.ifEmpty { "(kosong)" } } + if (p.values.size > 2) ", dan ${p.values.size - 2} lagi" else ""
    }

    fun encode(): Map<String, Any?> = mapOf("saring" to picks.entries.associate { (f, p) -> f.key to mapOf("hanya" to p.only, "v" to p.values.toList()) }, "sembunyi" to hidden.map { it.key }, "tabel" to table)

    companion object {
        fun decode(v: Any?): SheetView {
            val o = v as? Map<*, *> ?: return SheetView()
            val picks = LinkedHashMap<SheetField, SheetPick>()
            (o["saring"] as? Map<*, *>).orEmpty().forEach { (k, p) ->
                val f = SheetField.of(k as? String) ?: return@forEach
                val m = p as? Map<*, *> ?: return@forEach
                picks[f] = SheetPick(m["hanya"] == true, (m["v"] as? List<*>).orEmpty().filterIsInstance<String>().toSet())
            }
            return SheetView(picks, (o["sembunyi"] as? List<*>).orEmpty().mapNotNull { SheetField.of(it as? String) }.toSet(), o["tabel"] == true)
        }

        /** Pencarian di daftar pilihan: yang diawali tulisannya lebih dulu, jadi "dt-9" tidak ikut memunculkan ADT-96. */
        fun find(list: List<SheetValue>, query: String): List<SheetValue> {
            val q = query.trim().lowercase(Locale.ROOT)
            if (q.isEmpty()) return list
            val tight = SheetEntry.squeeze(q)
            val first = list.filter { it.value.lowercase(Locale.ROOT).startsWith(q) || tight.isNotEmpty() && SheetEntry.squeeze(it.value).startsWith(tight) }
            return first.ifEmpty { list.filter { q in it.value.lowercase(Locale.ROOT) || tight.isNotEmpty() && tight in SheetEntry.squeeze(it.value) } }
        }

        private fun compare(field: SheetField, a: String, b: String): Int {
            if (a.isEmpty() || b.isEmpty()) return a.isNotEmpty().compareTo(b.isNotEmpty())
            return when (field) {
                SheetField.TOTAL -> place(a).compareTo(place(b))
                SheetField.DATE, SheetField.BD_DATE -> SheetLogRow.dayOf(a).compareTo(SheetLogRow.dayOf(b))
                SheetField.HOURS, SheetField.START, SheetField.STOP -> minutes(a).compareTo(minutes(b))
                SheetField.HM -> compareValuesBy(a, b, { SheetEntry.hours(it) ?: 0.0 }, { it })
                else -> natural(a, b)
            }
        }

        private fun place(v: String) = SheetEntry.RANGES.indexOfFirst { it.second == v }
        private fun minutes(v: String): Int = v.split(':').let { p -> (p.getOrNull(0)?.toIntOrNull() ?: return 9_999) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: return 9_999) }

        /** Angka di dalamnya dibandingkan sebagai angka: KM 9 sebelum KM 19. */
        internal fun natural(a: String, b: String): Int {
            val x = PARTS.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
            val y = PARTS.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
            for (i in 0 until minOf(x.size, y.size)) {
                val p = x[i]
                val q = y[i]
                val c = if (p[0].isDigit() && q[0].isDigit()) p.trimStart('0').let { m -> q.trimStart('0').let { n -> compareValuesBy(m, n, { it.length }, { it }) } } else p.compareTo(q)
                if (c != 0) return c
            }
            return if (x.size != y.size) x.size.compareTo(y.size) else a.compareTo(b)
        }

        private val PARTS = Regex("\\d+|\\D+")
    }
}
