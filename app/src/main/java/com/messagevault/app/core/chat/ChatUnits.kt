package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdPlaces
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdUnitSense
import com.messagevault.app.core.bd.BookEntry
import com.messagevault.app.core.bd.BookPage
import java.time.Instant
import java.util.Locale

/**
 * "DT 901 di mana?", "HM DT 901 berapa?", "unit apa saja di workshop?": dijawab dari posisi dan HM yang disebut di pesan grup, laporan atau bukan,
 * selalu dengan jam dan pengirimnya. Juga menerima ejaan unit yang diajarkan ("exka itu EX").
 */
internal class ChatUnits(private val f: ChatFacts, private val typed: String, private val q: ChatQuery, private val m: ChatMemory) {
    private val lower = typed.lowercase(Locale.ROOT)
    private val plain = q.text.plain

    fun answer(): ChatReply? {
        spelling()?.let { return it }
        // "Kamu di mana": yang ditanya asistennya, bukan unitnya.
        if (q.units.isEmpty() && YOU.containsMatchIn(lower)) return null
        if (q.types.isNotEmpty() && HOW_MANY.containsMatchIn(plain) && q.words.isEmpty() && q.category == null && q.range == null && !q.text.has("laporan", "kali", "lama", "jam", "hm")) return howMany()
        // "HM-nya berapa?" sesudah membahas satu unit.
        val short = q.text.words.count { it != "?" } <= 5 && !COUNTING.containsMatchIn(plain) && !q.text.has("semua", "daftar", "unit", "alat") && typeAsked() == null
        val units = q.units.ifEmpty { if (short && m.units.size in 1..3 && q.words.all { it in OWN }) m.units else emptyList() }
        val asksHm = HM.containsMatchIn(lower)
        if (asksHm && !HOW.containsMatchIn(plain)) {
            if (q.units.isEmpty() && ODD.containsMatchIn(plain)) return oddHm()
            if (units.isNotEmpty()) return hm(units)
            if (LIST.containsMatchIn(plain) || typeAsked() != null) return allHm()
        }
        val hits = f.places.find(BdPlaces.split(lower))
        if (WHERE.containsMatchIn(plain) || ELSEWHERE.containsMatchIn(lower)) {
            if (units.isNotEmpty() && !REPORT.containsMatchIn(plain)) return where(units)
            if (q.units.isEmpty() && hits.isEmpty() && !COUNTING.containsMatchIn(plain) && !REPORT.containsMatchIn(plain) && (typeAsked() != null || q.text.has("unit", "alat"))) return everywhere()
        }
        val listing = q.units.isEmpty() && !REPORT.containsMatchIn(plain) && !COUNTING.containsMatchIn(plain) && (typeAsked() != null || q.text.has("unit", "alat")) && ASK.containsMatchIn(plain)
        if (listing && hits.isNotEmpty()) return at(hits.maxBy { it.last - it.first }.name)
        if (listing) partOfPlace()?.let { return at(it, part = true) }
        return null
    }

    // ------------------------------------------------------------------ posisi

    private fun where(units: List<String>): ChatReply? {
        val pages = units.map { it to f.book.page(it)?.takeIf { p -> p.place != null } }
        if (pages.size == 1) {
            val (unit, page) = pages.single()
            // Belum ada di catatan, tetapi laporannya mungkin menulis lokasinya: jawaban laporan yang dipakai.
            if (page == null) return if (f.all.any { it.unit == unit && it.location != null }) null else say("Belum ada pesan grup yang menyebut posisi $unit.", units = units, chips = listOf("HM $unit berapa?", "$unit kenapa?"))
            val e = page.place!!
            val old = f.now - e.at > DAY
            return say(
                "$unit ${if (e.heading) "terakhir disebut menuju" else "terakhir di"} ${e.text}, menurut ${e.sender} ${whenSaid(e.at)}." +
                    (if (e.at - e.since >= HOUR && !e.heading) " Disebut di sana sejak ${whenSaid(e.since)}." else "") +
                    (if (old) " Kabarnya sudah lebih dari sehari, jadi bisa saja sudah pindah." else ""),
                page.places.drop(1).take(4).map { p -> ChatLine("${clock(p.at)}, ${day(p.at)}", (if (p.heading) "menuju " else "") + "${p.text}, ${p.sender}", plate = false) },
                units, chips = listOf("Unit apa saja di ${e.text}?".takeIf { !e.heading }, "HM $unit berapa?".takeIf { page.hm != null }, "$unit kenapa?").filterNotNull(), after = stopped(unit)
            )
        }
        val known = pages.filter { it.second != null }
        if (known.isEmpty()) return say("Belum ada pesan grup yang menyebut posisi unit itu.", units = units)
        return say("Posisi terakhirnya:", known.map { (u, p) -> placeLine(u, p!!.place!!) }, units, after = pages.filter { it.second == null }.takeIf { it.isNotEmpty() }?.joinToString(", ", postfix = " belum pernah disebut posisinya.") { it.first })
    }

    private fun placeLine(unit: String, e: BookEntry) = ChatLine(unit, (if (e.heading) "menuju " else "") + "${e.text} · ${clock(e.at)} ${day(e.at)}, ${e.sender}")

    /** "di quarry" padahal yang tercatat "Quarry Barat" dan "Quarry Timur": cukup sebagian namanya. */
    private fun partOfPlace(): String? {
        val asked = BdPlaces.split(lower).filter { it.length >= 4 && it.none(Char::isDigit) && it !in NOT_PLACE }.toSet()
        return f.book.units.mapNotNull { it.place?.text?.lowercase(Locale.ROOT) }.flatMap { it.split(' ') }.firstOrNull { it in asked }?.replaceFirstChar { it.uppercase() }
    }

    private fun at(place: String, part: Boolean = false): ChatReply {
        val type = typeAsked()
        fun here(e: BookEntry) = if (part) e.text.split(' ').any { it.equals(place, ignoreCase = true) } else e.text.equals(place, ignoreCase = true)
        val found = if (part) f.book.units.filter { p -> p.place?.let { !it.heading && here(it) } == true }.sortedByDescending { it.place!!.at } else f.book.at(place, f.places)
        val all = found.filter { type == null || typeOf(it) in type }
        val fresh = all.filter { f.now - it.place!!.at <= DAY }
        val what = type?.first() ?: "unit"
        val coming = f.book.units.filter { p -> p.place?.let { it.heading && here(it) && f.now - it.at <= DAY } == true && (type == null || typeOf(p) in type) }.map { it.unit }
        val list = fresh.ifEmpty { all }.map { placeLine(it.unit, it.place!!) }
        val still = if (place.isEmpty()) emptyList() else f.open.filter { e -> all.any { it.unit == e.unit } }.map { it.unit }
        return say(
            when {
                all.isEmpty() -> "Belum ada $what yang disebut di $place."
                fresh.isEmpty() -> "Dalam 24 jam tidak ada $what yang disebut di $place. Yang lebih lama, dan bisa saja sudah pindah:"
                else -> "${fresh.size} $what terakhir disebut di $place dalam 24 jam:"
            },
            list, all.map { it.unit }.take(12), chips = if (still.isNotEmpty()) listOf("${still.first()} kenapa?") else listOf("Posisi semua unit"),
            after = listOfNotNull(coming.takeIf { it.isNotEmpty() }?.let { "Yang disebut menuju ke sana: ${it.joinToString(", ")}." }, still.takeIf { it.isNotEmpty() }?.let { "Yang masih BD: ${it.joinToString(", ")}." }).joinToString(" ").ifEmpty { null }
        )
    }

    private fun everywhere(): ChatReply {
        val type = typeAsked()
        val pages = f.book.units.filter { p -> p.place != null && (type == null || typeOf(p) in type) }
        val fresh = pages.filter { f.now - it.place!!.at <= DAY }
        if (fresh.isEmpty()) return say(if (pages.isEmpty()) "Belum ada pesan grup yang menyebut posisi ${type?.first() ?: "unit"}." else "Dalam 24 jam belum ada pesan grup yang menyebut posisi ${type?.first() ?: "unit"}.")
        val places = fresh.filter { !it.place!!.heading }.groupBy { it.place!!.text }.entries.sortedByDescending { it.value.size }
        val going = fresh.filter { it.place!!.heading }
        return say(
            "Posisi terakhir ${fresh.size} ${type?.first() ?: "unit"} dalam 24 jam, menurut pesan grup:",
            places.map { (name, list) -> ChatLine(name, "${list.size}: " + list.sortedByDescending { it.place!!.at }.joinToString(", ") { it.unit }, plate = false) } +
                listOfNotNull(going.takeIf { it.isNotEmpty() }?.let { g -> ChatLine("Di jalan", g.joinToString(", ") { "${it.unit} ke ${it.place!!.text}" }, plate = false) }),
            fresh.map { it.unit }.take(12), chips = places.take(2).map { "Unit apa saja di ${it.key}?" }
        )
    }

    /** "ada berapa DT?": dari daftar unit Base Control, dan yang disebut di grup. */
    private fun howMany(): ChatReply {
        val name = q.types.joinToString(" dan ")
        val listed = f.knowledge?.units?.keys?.count { f.isType(it, q.types) } ?: 0
        val seen = f.book.units.count { typeOf(it) in q.types }
        val open = f.open.filter { f.isType(it.unit, q.types) }
        val text = when {
            listed > 0 -> "Di daftar unit ada $listed $name." + if (seen > 0) " Yang disebut di grup dalam 60 hari terakhir $seen." else ""
            seen > 0 -> "Yang disebut di grup dalam 60 hari terakhir ada $seen $name."
            else -> "Belum ada $name yang disebut di grup."
        }
        return say(text + (if (open.isEmpty()) "" else " Yang masih BD ${open.size}: ${open.take(8).joinToString(", ") { it.unit }}."), units = open.map { it.unit }, chips = listOfNotNull(open.firstOrNull()?.let { "${it.unit} kenapa?" }, "Posisi semua unit".takeIf { seen > 0 }))
    }

    // ------------------------------------------------------------------ HM

    private fun hm(units: List<String>): ChatReply {
        if (units.size > 1) {
            val lines = units.mapNotNull { u -> f.book.page(u)?.hm?.let { hmLine(u, it) } }
            return if (lines.isEmpty()) say("Belum ada pesan grup yang menulis HM unit itu.", units = units) else say("HM terakhirnya:", lines, units)
        }
        val unit = units.single()
        val page = f.book.page(unit)
        val e = page?.hm
        if (e == null) {
            val log = f.knowledge?.let { k -> (k.units[unit] ?: k.units.values.firstOrNull { it.code.endsWith("-$unit") })?.hm?.let { hm -> " Di log Base Control terakhir ${BookPages.hm(hm.toDouble())}" + (k.until?.let { " (sampai $it)" } ?: "") + "." } }.orEmpty()
            return say("Belum ada pesan grup yang menulis HM $unit.$log", units = units, chips = listOf("$unit di mana?"))
        }
        val before = page.hms.getOrNull(1)
        val rise = before?.value?.let { e.value!! - it }
        val odd = f.book.hmProblem(unit, e.value!!, e.at, e.messageId)
        return say(
            "HM $unit terakhir ${e.text}, menurut ${e.sender} ${whenSaid(e.since)}." + (e.typed?.let { " Ditulis $it; saya baca ${e.text} karena titiknya tidak ditulis." } ?: "") +
                (if (rise != null && odd == null) " Naik ${BookPages.hm(rise)} dari ${before.text} (${clock(before.since)} ${day(before.since)})." else ""),
            page.hms.drop(1).take(4).map { h -> ChatLine("${clock(h.since)}, ${day(h.since)}", "${h.text}, ${h.sender}", plate = false) },
            units, chips = listOf("$unit di mana?", "$unit kenapa?"), after = odd?.let { "Perlu dicek: $it." }
        )
    }

    private fun hmLine(unit: String, e: BookEntry) = ChatLine(unit, "${e.text} · ${clock(e.since)} ${day(e.since)}, ${e.sender}")

    private fun allHm(): ChatReply {
        val type = typeAsked()
        val pages = f.book.units.filter { it.hm != null && (type == null || typeOf(it) in type) }.sortedByDescending { it.hm!!.at }
        if (pages.isEmpty()) return say("Belum ada pesan grup yang menulis HM ${type?.first() ?: "unit"}.")
        return say("HM terakhir ${pages.size} ${type?.first() ?: "unit"} menurut pesan grup, yang terbaru dulu:", pages.map { hmLine(it.unit, it.hm!!) }, chips = listOf("HM yang perlu dicek"))
    }

    private fun oddHm(): ChatReply {
        val list = f.book.units.mapNotNull { p -> p.hm?.let { e -> f.book.hmProblem(p.unit, e.value!!, e.at, e.messageId)?.let { why -> ChatLine(p.unit, "${e.text} · ${clock(e.at)} ${day(e.at)}, ${e.sender}. $why") } } }
        return if (list.isEmpty()) say("Tidak ada HM yang janggal. Yang saya periksa: HM yang turun, atau naik lebih cepat daripada waktunya.", chips = listOf("HM semua unit"))
        else say("${list.size} HM perlu dicek:", list)
    }

    // ------------------------------------------------------------------ mengajari ejaan unit

    /** "exka itu EX", "merah 950 = EX 950". */
    private fun spelling(): ChatReply? {
        val g = MEANS.find(typed.trim())?.groupValues ?: return null
        val left = g[1].lowercase(Locale.ROOT).trim()
        val type = BdUnitSense.typeNamed(g[3]) ?: return null
        val base = BdFilter.unitPattern(emptyList()).words
        if (left in base || left in NOT_WORD || g[2].isNotEmpty() && g[4].isNotEmpty() && g[2].trimStart('0') != g[4].trimStart('0')) return null
        if (BdUnitSense.typeNamed(left) == type) return ChatReply("Itu sudah saya mengerti: \"$left\" dibaca $type.", memory = m)
        return ChatReply("", action = ChatAction.Spelling("$left=${type.lowercase(Locale.ROOT)}"), memory = m)
    }

    // ------------------------------------------------------------------ alat

    private fun say(text: String, lines: List<ChatLine> = emptyList(), units: List<String> = emptyList(), chips: List<String> = emptyList(), after: String? = null): ChatReply {
        val rest = lines.drop(ChatAnswers.PAGE)
        return ChatReply(
            text, lines.take(ChatAnswers.PAGE), (if (rest.isNotEmpty()) listOf("Tampilkan ${rest.size} lainnya") else emptyList()) + chips, after = after,
            memory = m.copy(units = units.ifEmpty { m.units }, rest = rest, intent = ChatIntent.UNIT)
        )
    }

    private fun stopped(unit: String): String? = f.open.firstOrNull { it.unit == unit }?.let { e -> "Unit ini masih BD: ${e.why.replace('\n', ' ').replaceFirstChar { it.lowercase() }}, sudah ${BdStory.duration(e.duration(f.now))}." }

    private fun typeOf(p: BookPage): String = p.unit.substringBeforeLast('-').substringAfterLast('-')

    /** Jenis unit yang disebut tanpa nomor: "dt apa saja di quarry" → DT; "exa" → EX dan RB. */
    private fun typeAsked(): List<String>? = TYPE.findAll(lower).firstNotNullOfOrNull { m -> BdUnitSense.typeNamed(m.groupValues[1]) }?.let { t -> listOf(t) + (BdKnowledge.family(t) - t) }

    private fun clock(ms: Long) = BdStory.clock(ms, f.zone)
    private fun day(ms: Long): String {
        val today = Instant.ofEpochMilli(f.now).atZone(f.zone).toLocalDate()
        return when (val d = Instant.ofEpochMilli(ms).atZone(f.zone).toLocalDate()) {
            today -> "hari ini"
            today.minusDays(1) -> "kemarin"
            else -> "${d.dayOfMonth}/${d.monthValue}"
        }
    }

    /** "pukul 07.40 hari ini (2 j 10 m lalu)". */
    private fun whenSaid(ms: Long): String = "pukul ${clock(ms)} ${day(ms)}" + if (f.now - ms in 60_000..DAY) " (${BdStory.duration(f.now - ms)} lalu)" else ""

    private object BookPages {
        fun hm(v: Double) = com.messagevault.app.core.bd.BdUnitBook.hmText(v)
    }

    private companion object {
        /** "ada berapa DT", "jumlah exa", "total unit dozer". */
        private val HOW_MANY = Regex("^(?:ada |total |jumlah |semua |unit )*(?:berapa|jumlah|total)\\b|\\bada berapa\\b|\\bberapa (?:jumlah|total|banyak)\\b|\\b(?:jumlahnya|totalnya)\\b")
        val OWN = setOf("hm", "meter", "hour", "lokasi", "posisi", "letak", "keberadaan", "operasi")
        val NOT_PLACE = setOf("unit", "alat", "jalan", "lapangan", "area", "semua", "dalam", "depan", "yang", "mana")
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        val HM = Regex("\\bhm(?:nya)?\\b|hour ?meter|jam operasi")
        val YOU = Regex("\\b(kamu|anda|kau|asisten|saya|aku)\\b")
        val HOW = Regex("\\b(apa itu|itu apa|arti|artinya|maksud|kepanjangan)\\b")
        val ODD = Regex("\\b(janggal|aneh|salah|periksa|perlu|turun|lompat|loncat|melompat|tidak wajar)\\b")
        val LIST = Regex("\\b(semua|daftar|tampil|lihat|berapa|terakhir|terbaru|unit)\\b")
        val WHERE = Regex("\\b(dimana|di mana|lokasi|mana saja|ke mana|kemana)\\b")
        val ELSEWHERE = Regex("\\b(lagi di ?mana|ada di ?mana|letaknya|keberadaan)\\b")
        val ASK = Regex("\\?|\\b(apa|siapa|berapa|mana|daftar|ada|lihat|sebut|tampil|cek|periksa|jumlah|semua)\\b")
        val REPORT = Regex("\\b(bd|breakdown|rusak|rfu|ready|continue|running|laporan|problem|mekanik|kerusakan|service|greasing|selesai|kenapa)\\b")
        val COUNTING = Regex("\\b(paling|sering|terbanyak|rata|terlama|banyak)\\b")
        val TYPE = Regex("\\b([a-z]{1,12}(?: truck| truk| tower)?)\\b(?![\\s.-]*\\d)")
        val MEANS = Regex(
            "^(?:kalau |kata |tulisan |ingat |ingat ya |catat |unit |kode |jadi )*[\"“']?([a-z][a-z .]{1,20}?)(?:[\\s.-]*(\\d{2,5}))?[\"”']?\\s*(?:itu|=|adalah|artinya|berarti|maksudnya|dibaca|sama dengan|itu sama dengan|itu artinya|itu maksudnya)\\s*(?:unit |kode |juga |sama dengan )*[\"“']?([a-z]{1,12}(?: (?:truck|truk|tower|lamp|lampu))?)[\\s.-]*(\\d{2,5})?[\"”']?(?:\\s+(?:ya|pak|dong|juga|bos))*[.!]?$",
            RegexOption.IGNORE_CASE
        )
        val NOT_WORD = setOf("apa", "siapa", "yang", "ini", "itu", "tadi", "saya", "kamu", "laporan", "unit", "kode", "bd", "rfu")
    }
}
