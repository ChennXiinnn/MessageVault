package com.messagevault.app.core.bd

import com.messagevault.app.core.Json
import java.util.Locale

/** Satu keterangan yang tersimpan, selalu beserta jam kirim, pengirim, dan grupnya. */
data class BookEntry(
    /** Nama tempatnya, atau HM-nya siap tampil ("6.150,01"). */
    val text: String,
    val value: Double? = null,
    val heading: Boolean = false,
    /** HM seperti ditulis bila angkanya dibaca lain ("615001"). */
    val typed: String? = null,
    /** Pertama dan terakhir kali disebut berturut-turut dengan isi yang sama. */
    val since: Long,
    val at: Long,
    val sender: String,
    val group: String,
    val groupId: Long,
    val messageId: Long
)

/** Catatan satu unit; yang terbaru di depan. */
data class BookPage(val unit: String, val places: List<BookEntry> = emptyList(), val hms: List<BookEntry> = emptyList(), val seen: Int = 0) {
    val place: BookEntry? get() = places.firstOrNull()
    val hm: BookEntry? get() = hms.firstOrNull()
    val at: Long get() = maxOf(place?.at ?: 0, hm?.at ?: 0)
}

/**
 * Posisi dan HM terakhir tiap unit menurut pesan grup, termasuk pesan yang bukan laporan. Isinya tidak pernah masuk ke Cek laporan; dipakai untuk
 * menjawab "DT 901 di mana?", mengenali unit yang hanya ditulis nomornya, dan memeriksa HM yang tidak masuk akal.
 */
class BdUnitBook private constructor(private val pages: Map<String, BookPage>, val until: Long) {
    val isEmpty: Boolean get() = pages.isEmpty()
    val units: Collection<BookPage> get() = pages.values

    /** Pesan yang sudah tercatat. */
    val messages: Set<Long> get() = pages.values.flatMapTo(HashSet()) { p -> p.places.map { it.messageId } + p.hms.map { it.messageId } }

    fun page(unit: String): BookPage? = pages[unit]
    fun lastHm(unit: String): Double? = pages[unit]?.hm?.value

    /** Mencatat isi satu pesan. Pesan yang sama (atau versi suntingannya) menggantikan catatan lamanya. */
    fun with(notes: List<BdUnitNote>, at: Long, sender: String, group: String, groupId: Long, messageId: Long): BdUnitBook {
        val base = if (pages.values.any { p -> p.places.any { it.messageId == messageId } || p.hms.any { it.messageId == messageId } }) without(messageId).pages else pages
        if (notes.isEmpty()) return BdUnitBook(base, maxOf(until, at))
        val next = HashMap(base)
        for (n in notes) {
            val page = next[n.unit] ?: BookPage(n.unit)
            fun entry(text: String, value: Double? = null) = BookEntry(text, value, n.heading && value == null, if (value == null) null else n.hmTyped, at, at, sender, group, groupId, messageId)
            next[n.unit] = page.copy(
                places = if (n.place == null) page.places else insert(page.places, entry(n.place)),
                hms = if (n.hm == null) page.hms else insert(page.hms, entry(hmText(n.hm), n.hm)),
                seen = page.seen + 1
            )
        }
        return BdUnitBook(next, maxOf(until, at))
    }

    fun without(messageId: Long): BdUnitBook = filter { it.messageId != messageId }

    /** Grup yang dilepas pengguna: semua keterangan dari grup itu ikut dihapus. */
    fun withoutGroup(groupId: Long): BdUnitBook = filter { it.groupId != groupId }

    /** Yang lebih lama dari [before] dibuang, kecuali yang terakhir dari tiap unit. */
    fun trimmed(before: Long): BdUnitBook = BdUnitBook(pages.mapValues { (_, p) -> p.copy(places = p.places.filterIndexed { i, e -> i == 0 || e.at >= before }, hms = p.hms.filterIndexed { i, e -> i == 0 || e.at >= before }) }, until)

    private fun filter(keep: (BookEntry) -> Boolean): BdUnitBook =
        BdUnitBook(pages.mapValues { (_, p) -> p.copy(places = p.places.filter(keep), hms = p.hms.filter(keep)) }.filterValues { it.places.isNotEmpty() || it.hms.isNotEmpty() }, until)

    /** Unit yang terakhir disebut di tempat itu, yang terbaru dulu. */
    fun at(place: String, places: BdPlaces?): List<BookPage> {
        val wanted = places?.name(place) ?: place
        return pages.values.filter { p -> p.place?.let { !it.heading && (it.text.equals(wanted, ignoreCase = true) || places == null && it.text.contains(place, ignoreCase = true)) } == true }.sortedByDescending { it.place!!.at }
    }

    /** HM yang turun atau naik lebih cepat daripada waktunya; null bila wajar atau belum ada pembandingnya. */
    fun hmProblem(unit: String, value: Double, at: Long, messageId: Long? = null): String? {
        val last = pages[unit]?.hms?.firstOrNull { it.at <= at && it.messageId != messageId && it.value != null } ?: return null
        BdKnowledge.missingPoint(value.toInt(), last.value!!.toInt())?.let { return "titiknya mungkin tidak ditulis: $it, sebelumnya ${last.text}" }
        val hours = (at - last.at) / 3_600_000.0
        val rise = value - last.value
        return when {
            rise < -1 -> "HM turun, sebelumnya ${last.text}"
            // Unit bekerja paling lama 24 jam sehari; kilometer kendaraan ringan bisa lebih cepat.
            rise > hours + 24 && unit.substringBefore('-') !in KILOMETER -> "HM naik ${hmText(rise)} dalam ${hours.toInt()} jam, sebelumnya ${last.text}"
            else -> null
        }
    }

    /** Daftar unit yang HM dan tempatnya diperbarui dengan catatan ini, supaya unit yang hanya ditulis nomornya dikenali dari yang terbaru. */
    fun improve(knowledge: BdKnowledge?): BdKnowledge? {
        if (knowledge == null || knowledge.units.isEmpty() || isEmpty) return knowledge
        val byShort = knowledge.units.values.associateBy { it.code.split('-').takeLast(2).joinToString("-") }
        val units = LinkedHashMap(knowledge.units)
        for (p in pages.values) {
            val known = knowledge.units[p.unit] ?: byShort[p.unit]
            val hm = p.hms.firstOrNull { e -> e.value != null && (known?.hm == null || e.value >= known.hm - 30) }?.value?.toInt()
            val places = p.places.filter { !it.heading }.map { it.text }.distinct()
            if (known != null) units[known.code] = known.copy(hm = maxOf(hm ?: 0, known.hm ?: 0).takeIf { it > 0 }, places = (places + known.places).distinct().take(12))
            // Unit baru yang belum ada di log tetapi sudah beberapa kali disebut di grup.
            else if (p.seen >= NEW_UNIT) units[p.unit] = BkUnit(p.unit, hm, places, p.seen)
        }
        return knowledge.withUnits(units)
    }

    fun encode(): String = Json.write(
        mapOf(
            "v" to 1, "until" to until,
            "units" to pages.values.map { p -> listOf(p.unit, p.seen, p.places.map(::pack), p.hms.map(::pack)) }
        )
    )

    private fun pack(e: BookEntry): List<Any?> = listOf(e.text, e.value, e.heading, e.typed, e.since, e.at, e.sender, e.group, e.groupId, e.messageId)

    companion object {
        val EMPTY = BdUnitBook(emptyMap(), 0)
        private const val KEEP = 12
        private const val NEW_UNIT = 3
        private val KILOMETER = setOf("LV", "MH")

        /** "6150.01" → "6.150,01", "1574.0" → "1.574". */
        fun hmText(v: Double): String {
            val cents = Math.round(v * 100)
            val rest = (cents % 100).toInt()
            return "%,d".format(Locale.ROOT, cents / 100).replace(',', '.') + if (rest == 0) "" else "," + "%02d".format(rest).trimEnd('0')
        }

        private fun insert(list: List<BookEntry>, e: BookEntry): List<BookEntry> {
            val i = list.indexOfFirst { it.at <= e.at }.let { if (it < 0) list.size else it }
            val before = list.getOrNull(i)
            // Disebut lagi di tempat atau dengan HM yang sama: jam pertamanya tetap diingat.
            if (before != null && before.text == e.text && before.heading == e.heading) return list.toMutableList().also { it[i] = e.copy(since = before.since) }
            return (list.subList(0, i) + e + list.subList(i, list.size)).take(KEEP)
        }

        fun decode(text: String): BdUnitBook {
            val root = Json.parse(text) as? Map<*, *> ?: return EMPTY
            fun long(v: Any?) = (v as? Double)?.toLong() ?: 0
            fun entry(v: Any?): BookEntry? {
                val r = v as? List<*> ?: return null
                return BookEntry(
                    r.getOrNull(0) as? String ?: return null, r.getOrNull(1) as? Double, r.getOrNull(2) == true, r.getOrNull(3) as? String, long(r.getOrNull(4)), long(r.getOrNull(5)),
                    r.getOrNull(6) as? String ?: "", r.getOrNull(7) as? String ?: "", long(r.getOrNull(8)), long(r.getOrNull(9))
                )
            }
            val pages = (root["units"] as? List<*>).orEmpty().mapNotNull { row ->
                val r = row as? List<*> ?: return@mapNotNull null
                val unit = r.getOrNull(0) as? String ?: return@mapNotNull null
                BookPage(unit, (r.getOrNull(2) as? List<*>).orEmpty().mapNotNull(::entry), (r.getOrNull(3) as? List<*>).orEmpty().mapNotNull(::entry), long(r.getOrNull(1)).toInt())
            }
            return BdUnitBook(pages.associateBy { it.unit }, long(root["until"]))
        }
    }
}
