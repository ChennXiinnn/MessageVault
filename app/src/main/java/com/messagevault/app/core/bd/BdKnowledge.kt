package com.messagevault.app.core.bd

import com.messagevault.app.core.Json
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Satu orang di daftar man power. */
data class BkPerson(val name: String, val section: String, val code: String, val job: String, val mechanic: Boolean) {
    internal val tokens: List<String> = BdKnowledge.nameTokens(name)

    /** "Wheel Medium", "Tyre", …: tempat kerjanya, pendek untuk layar. */
    val place: String
        get() {
            val s = if (code == "OJT") job else section
            return s.removePrefix("MTC ").removePrefix("SUPPORT ").lowercase(Locale.ROOT).split(' ').joinToString(" ") { w -> if (w in UPPER) w.uppercase(Locale.ROOT) else w.replaceFirstChar { it.uppercase() } }
        }

    private companion object {
        val UPPER = setOf("a2b", "dt", "ojt", "fgdp", "bmc")
    }
}

/** Satu unit di daftar: HM terakhir dan tempat yang biasa. */
data class BkUnit(val code: String, val hm: Int?, val places: List<String>, val count: Int) {
    val type: String get() = code.substringBeforeLast('-')
    val number: Int get() = code.substringAfterLast('-').toIntOrNull() ?: -1
}

data class BkPlace(val name: String, val count: Int, val key: String)

/** Satu kasus dari log: problem dan tindakannya, serta komponen dan kode yang dipakai. */
data class BkCase(val problem: String, val major: String, val action: String, val count: Int, val unit: String, val code: String)

data class BkCode(val code: String, val label: String, val schedule: String)

/** Aturan yang sudah ditentukan pengguna: kata di laporan → komponen. Dipakai bersama kasus dari log. */
class BkRule(
    val id: String, val pattern: Regex, val unless: Regex?, val major: String, val sub: String, val reason: String, val weight: Int, val why: String,
    val alternatives: List<BkAlternative>
) {
    fun find(text: String): Int? = if (unless != null && unless.containsMatchIn(text)) null else pattern.find(text)?.range?.first
}

data class BkAlternative(val major: String, val sub: String, val why: String)

/** Hasil mencocokkan satu nama yang ditulis di laporan dengan daftar man power. */
data class BkName(val typed: String, val state: State, val person: BkPerson?, val options: List<BkPerson> = emptyList(), val note: String? = null) {
    enum class State {
        /** Namanya cocok. */
        PASTI,
        /** Ejaannya berbeda, tetapi hanya satu orang yang cocok. */
        EJAAN,
        /** Lebih dari satu orang cocok, atau hanya mirip: perlu dipilih. */
        PILIH,
        /** Ada di daftar, tetapi bukan mekanik. */
        BUKAN_MEKANIK,
        TIDAK_ADA
    }

    val sure: Boolean get() = state == State.PASTI || state == State.EJAAN
}

/** Hasil memeriksa kode unit. */
data class BkUnitCheck(val known: Boolean, val options: List<String> = emptyList(), val note: String? = null)

/**
 * Pengetahuan Base Control dari berkas yang diimpor pengguna: daftar unit, man power, lokasi, ketentuan (Major Component, Sub Component,
 * Reason, CODE), dan kasus dari log. Bentuk berkasnya sama dengan data.json alat Base Control, ditambah bagian "ketentuan".
 *
 * Isinya internal: hanya disimpan terenkripsi di HP, tidak pernah ada di kode aplikasi.
 */
class BdKnowledge(
    val built: String,
    val source: String,
    /** Tanggal laporan terakhir di log, "24/12/2026". */
    val until: String?,
    val units: Map<String, BkUnit>,
    val places: List<BkPlace>,
    val people: List<BkPerson>,
    val cases: List<BkCase>,
    /** Major Component dan kodenya, ejaan resmi. */
    val majors: Map<String, String>,
    /** Sub Component per kelompok, ejaan resmi. */
    val subs: Map<String, List<String>>,
    /** Major Component → kelompok Sub Component. */
    val groupOf: Map<String, String>,
    val reasons: List<String>,
    val codes: List<BkCode>,
    val rules: List<BkRule>,
    /** Kata di laporan → Reason, menurut urutan disebut. */
    val reasonWords: List<Pair<Regex, String>>,
    /** Kata yang disamakan saat membandingkan kasus ("bocor" = "leak"). */
    val synonyms: Map<String, String>,
    /** Komponen yang sudah pernah ditentukan pengguna untuk laporan tertentu; selalu menang atas kebiasaan di log. */
    val decisions: List<BkLesson>,
    private val aliases: Map<String, String>,
    private val sections: Map<String, List<String>>,
    /** Tanggal yang baris log-nya sudah lengkap di berkas ini. */
    val days: Set<String> = emptySet(),
    /** Kapan daftar man power-nya dibuat; 0 = tidak tertulis di berkasnya. */
    val peopleAt: Long = 0
) {
    val mechanics: Int get() = people.count { it.mechanic }
    val hasRules: Boolean get() = majors.isNotEmpty()

    private val nameWords: Set<String> by lazy { people.flatMapTo(HashSet()) { p -> p.tokens.map { it.lowercase(Locale.ROOT) }.filter { it.length >= 4 } } }

    /** Kata huruf kecil yang merupakan bagian nama di daftar man power: tidak pernah dianggap salah ketik istilah. */
    fun isName(word: String): Boolean = word in nameWords

    /** Pengetahuan yang sama dengan daftar unit yang lebih baru (HM dan posisi dari pesan grup). */
    fun withUnits(units: Map<String, BkUnit>): BdKnowledge = with(units = units)

    /** Pengetahuan yang sama dengan sebagian isinya diganti yang lebih baru; aturan dan nama panggilannya tetap. */
    internal fun with(
        units: Map<String, BkUnit> = this.units, places: List<BkPlace> = this.places, people: List<BkPerson> = this.people, cases: List<BkCase> = this.cases,
        codes: List<BkCode> = this.codes, majors: Map<String, String> = this.majors, until: String? = this.until
    ): BdKnowledge = BdKnowledge(built, source, until, units, places, people, cases, majors, subs, groupOf, reasons, codes, rules, reasonWords, synonyms, decisions, aliases, sections, days, peopleAt)

    private val byNumber: Map<Int, List<BkUnit>> = units.values.groupBy { it.number }
    private val placeByKey: Map<String, BkPlace> = places.associateBy { it.key }

    /** Sub Component yang sah untuk satu Major Component; yang tidak punya kelompok sendiri di ketentuan memakai semuanya. */
    fun subsOf(major: String): List<String> = groupOf[major]?.let { subs[it] }.orEmpty().ifEmpty { subs.values.flatten().distinct() }

    // ------------------------------------------------------------------ unit

    /** Unit bernomor itu di daftar, apa adanya. */
    fun numbered(number: Int): List<BkUnit> = byNumber[number].orEmpty()

    /** Unit bernomor sama, yang paling mungkin dulu. */
    fun unitsNumbered(number: Int, typed: String? = null, hm: Int? = null, place: String? = null): List<String> {
        val family = typed?.let { t -> FAMILY.firstOrNull { t in it } ?: setOf(t) }
        return byNumber[number].orEmpty().map { u ->
            var score = min(0.5, u.count / 100.0)
            if (family != null) score += if (u.type in family || u.type.substringAfterLast('-') in family) 3.0 else -1.5
            if (hm != null && u.hm != null) (hm - u.hm).let { d -> score += if (d in 0..500) 4.0 else if (d in 0..1500) 2.0 else if (d in -30..-1) 0.5 else -3.0 }
            if (place != null && u.places.any { placeKey(it) == placeKey(place) }) score += 1.5
            u.code to score
        }.sortedByDescending { it.second }.map { it.first }
    }

    /** Apakah kodenya ada di daftar unit; bila tidak, unit bernomor sama atau yang nomornya beda satu angka. */
    fun checkUnit(code: String, hm: Int? = null, place: String? = null): BkUnitCheck {
        // Kode di daftar bisa berawalan nama perusahaan, mis. ABC-LV-93; di grup cukup "LV 93".
        val known = units[code] ?: units.values.firstOrNull { it.code.endsWith("-$code") }
        if (known != null) {
            val last = known.hm
            if (hm != null && last != null && hm < last - 30) return BkUnitCheck(true, note = "HM lebih kecil dari yang terakhir tercatat ($last)")
            return BkUnitCheck(true, note = if (hm == null || last == null) null else missingPoint(hm, last)?.let { "titiknya mungkin tidak ditulis: $it (terakhir $last)" })
        }
        val type = code.substringBeforeLast('-')
        val digits = code.substringAfterLast('-')
        val number = digits.toIntOrNull() ?: return BkUnitCheck(false)
        val same = unitsNumbered(number, type, hm, place)
        val near = if (same.isNotEmpty()) emptyList() else units.values.filter { it.type == type && distance(it.code.substringAfterLast('-'), digits) == 1 }
            .sortedWith(compareBy({ if (hm != null && it.hm != null) abs(hm - it.hm) else Int.MAX_VALUE }, { -it.count })).take(4).map { it.code }
        return BkUnitCheck(false, (same + near).take(4), "tidak ada di daftar unit")
    }

    // ------------------------------------------------------------------ lokasi

    /** Nama lokasi seperti yang biasa ditulis di Base Control; null bila belum pernah ada. */
    fun place(raw: String): BkPlace? {
        val key = placeKey(raw)
        if (key.isEmpty()) return null
        placeByKey[PLACE_SHORT[key] ?: key]?.let { return it }
        val limit = if (key.length <= 3) 0 else if (key.length <= 6) 1 else 2
        // Angka tidak boleh berubah: "km 12" bukan "km 17".
        val digits = key.filter { it.isDigit() }
        places.filter { it.count >= 3 && it.key.filter { c -> c.isDigit() } == digits && distance(key, it.key) <= limit }
            .minWithOrNull(compareBy({ distance(key, it.key) }, { -it.count }))?.let { return it }
        // "parkiran dth dekat mess" diawali lokasi baku "Parkiran DTH".
        val words = words(raw)
        return places.filter { p -> p.count >= 3 && words(p.name).let { w -> w.isNotEmpty() && w.size < words.size && words.subList(0, w.size) == w } }.maxByOrNull { it.name.length }
    }

    // ------------------------------------------------------------------ nama mekanik

    /** Semua nama di satu isian ("dedi, yoga & pak rian"), masing-masing dicocokkan. [unitType] membantu memilih nama kembar. */
    fun names(raw: String, unitType: String? = null, chosen: Map<String, String> = emptyMap()): List<BkName> {
        val parts = raw.split(Regex("[\\n,;&/+]+|\\s+dan\\s+", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
        val seen = HashSet<String>()
        return parts.flatMap { p ->
            // "dedi yoga" tanpa koma: dua orang bila bukan satu nama dan tiap katanya dikenal.
            val w = clean(p)
            if (parts.size == 1 && w.size in 2..6 && find(w).isEmpty() && phrase(w).isEmpty() && w.all { x -> x.length >= 3 && (find(listOf(x)).isNotEmpty() || x in aliases) }) w else listOf(p)
        }.map { name(it, unitType, chosen) }.filter { it.person == null || seen.add(it.person.name) }
    }

    fun name(typed: String, unitType: String? = null, chosen: Map<String, String> = emptyMap()): BkName {
        val shown = typed.trim().trim('-', '•', '*', '·', '.', ' ')
        val words = clean(shown)
        if (words.isEmpty()) return BkName(shown, BkName.State.TIDAK_ADA, null)
        chosen[words.joinToString(" ")]?.let { full -> people.firstOrNull { it.name == full } }?.let { return BkName(shown, BkName.State.PASTI, it, note = "pilihan Anda") }
        val area = unitType?.let { sections[it] ?: sections[it.substringAfterLast('-')] }
        fun near(p: BkPerson) = area != null && area.any { p.section == it || p.job.contains(it) }

        val exact = find(words)
        val mechanics = exact.filter { it.mechanic }
        if (mechanics.isNotEmpty()) {
            val here = mechanics.filter(::near)
            return when {
                here.size == 1 -> BkName(shown, BkName.State.PASTI, here[0], mechanics - here[0])
                here.size > 1 -> BkName(shown, BkName.State.PILIH, here[0], here, "${here.size} orang bernama ini di ${here[0].place}")
                mechanics.size == 1 -> BkName(shown, BkName.State.PASTI, mechanics[0])
                else -> BkName(shown, BkName.State.PILIH, mechanics[0], mechanics, "${mechanics.size} orang bernama ini")
            }
        }
        alias(words)?.let { found ->
            val pick = found.filter(::near).ifEmpty { found }
            return if (pick.size == 1) BkName(shown, BkName.State.EJAAN, pick[0], note = "nama panggilan") else BkName(shown, BkName.State.PILIH, pick[0], pick)
        }
        if (exact.isNotEmpty()) return BkName(shown, BkName.State.BUKAN_MEKANIK, exact[0], note = exact[0].job)
        // "tri m": inisial nama belakang.
        if (words.size >= 2 && words.last().length == 1) {
            val head = words.dropLast(1)
            val list = people.filter { p -> p.mechanic && indexOf(p.tokens, head).let { i -> i >= 0 && p.tokens.getOrNull(i + head.size)?.startsWith(words.last()) == true } }
            val pick = list.filter(::near).ifEmpty { list }
            if (pick.size == 1) return BkName(shown, BkName.State.EJAAN, pick[0], note = "inisial ${words.last().uppercase(Locale.ROOT)}")
            if (pick.size > 1) return BkName(shown, BkName.State.PILIH, pick[0], pick)
        }
        if (words.size >= 2) {
            val list = phrase(words)
            val best = list.filter { it.second == list.minOf { x -> x.second } }.map { it.first }
            val pick = best.filter(::near).ifEmpty { best }
            if (pick.size == 1) return BkName(shown, BkName.State.EJAAN, pick[0], note = "ejaan dibetulkan")
            if (pick.size > 1) return BkName(shown, BkName.State.PILIH, pick[0], pick)
        }
        val word = words.joinToString(" ")
        if (word.length < 3) return BkName(shown, BkName.State.TIDAK_ADA, null, note = "tidak ada di daftar man power")
        // Satu huruf berbeda dan hanya satu orang yang cocok: dianggap salah ketik. Selebihnya ditawarkan saja.
        val similar = people.filter { it.mechanic }.mapNotNull { p -> closeness(word, p)?.let { p to it } }.sortedBy { it.second }
        val typo = similar.filter { it.second <= 1.0 }
        if (word.length >= 6 && typo.size == 1) return BkName(shown, BkName.State.EJAAN, typo[0].first, note = "ejaan dibetulkan")
        val local = similar.filter { near(it.first) }
        val pick = local.ifEmpty { if (area == null) similar else similar.filter { it.second <= 1.0 } }.take(4).map { it.first }
        if (pick.isNotEmpty()) return BkName(shown, BkName.State.PILIH, pick[0], pick, "tidak ada di daftar, ini yang paling mirip")
        return BkName(shown, BkName.State.TIDAK_ADA, null, note = "tidak ada di daftar man power")
    }

    /** Kata terpendek yang oleh rumus sheet dibaca sebagai orang ini (rumusnya mengambil orang pertama yang memuat kata itu). */
    fun sheetName(p: BkPerson): String {
        val words = p.name.split(Regex("\\s+")).map { it.replace(Regex("[(),]"), "") }
        val order = buildList {
            for (i in words.indices) add(i to i)
            for (i in words.indices) for (j in i + 1 until words.size) add(i to j)
        }
        for ((a, b) in order) {
            val text = words.subList(a, b + 1).joinToString(" ")
            if (a == b && nameTokens(text).joinToString("").length < 3) continue
            if (find(nameTokens(text)).firstOrNull() == p) return text
        }
        return p.name
    }

    private fun find(words: List<String>): List<BkPerson> = if (words.isEmpty()) emptyList() else people.filter { indexOf(it.tokens, words) >= 0 }

    private fun alias(words: List<String>): List<BkPerson>? =
        aliases[words.joinToString(" ")]?.let { find(nameTokens(it)).filter { p -> p.mechanic } }?.takeIf { it.isNotEmpty() }

    /** Beberapa kata yang semuanya mirip kata-kata satu orang, sedikitnya satu persis. */
    private fun phrase(words: List<String>): List<Pair<BkPerson, Int>> = people.filter { it.mechanic }.mapNotNull { p ->
        val left = p.tokens.toMutableList()
        var total = 0
        var exact = 0
        for (w in words) {
            val best = left.minByOrNull { t -> if (w.length >= 3 && t.startsWith(w)) min(1, distance(w, t)) else distance(w, t) } ?: return@mapNotNull null
            val d = if (w.length >= 3 && best.startsWith(w)) min(1, distance(w, best)) else distance(w, best)
            if (d > (if (w.length <= 4) 1 else 2)) return@mapNotNull null
            left.remove(best)
            total += d
            if (d == 0) exact++
        }
        if (exact >= 1) p to total else null
    }

    private fun closeness(word: String, p: BkPerson): Double? {
        val q = word.replace("'", "")
        val best = p.tokens.minOfOrNull { t0 ->
            val t = t0.replace("'", "")
            var d = distance(q, t).toDouble()
            if (q.length >= 3 && t.length > q.length && t.startsWith(q)) d = min(d, 1.5)
            if (q.length >= 4 && t.length > q.length && t.endsWith(q)) d = min(d, 1.5)
            d
        } ?: return null
        return best.takeIf { it <= if (q.length <= 4) 1.5 else 2.0 }
    }

    companion object {
        /** Jenis yang satu keluarga: RB adalah excavator dengan breaker, DZ sama dengan D, TL dan LP sama-sama lampu tower. */
        private val FAMILY = listOf(setOf("EX", "RB"), setOf("D", "DZ"), setOf("LP", "TL"), setOf("VB", "CP"), setOf("TH", "LB"))

        /** "615001" padahal HM terakhirnya 6097: hampir pasti 6150.01. Null bila angkanya memang cocok atau tetap tidak masuk akal. */
        internal fun missingPoint(hm: Int, last: Int): String? = if (hm < 100_000 || hm - last in -30..1500) null
        else listOf(10 to 1, 100 to 2).firstOrNull { (by, _) -> hm / by - last in -30..1500 }?.let { (by, len) -> "${hm / by}." + (hm % by).toString().padStart(len, '0') }

        /** Jenis yang bisa tertukar tulisannya, termasuk [type] sendiri. */
        internal fun family(type: String): Set<String> = FAMILY.firstOrNull { type in it } ?: setOf(type)
        private val PLACE_SHORT = mapOf("ws" to "workshop", "bengkel" to "workshop", "workshoop" to "workshop")
        private val FILLER = setOf(
            "pak", "p", "bpk", "bapak", "mas", "bang", "ojt", "om", "kak", "mr", "bp", "ibu", "bu", "schedule", "sch", "team", "tim", "crew", "helper", "dll", "itu",
            "trackman", "welder", "tyreman", "elektrik", "electrician", "fabrikasi", "mekanik", "mp"
        )

        internal fun nameTokens(s: String): List<String> =
            Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace('’', '\'').split(Regex("[^a-z0-9']+")).filter { it.isNotEmpty() && it != "'" }

        private fun clean(s: String): List<String> = nameTokens(s.replace(Regex("\\([^)]*\\)"), " ")).filter { it !in FILLER }

        /** Kunci untuk mengingat orang yang dipilih pengguna untuk satu nama panggilan. */
        fun nameKey(typed: String): String = clean(typed.trim('-', '•', '*', '·', '.', ' ')).joinToString(" ")

        fun placeKey(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

        private fun words(s: String) = s.lowercase(Locale.ROOT).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

        private fun indexOf(hay: List<String>, needle: List<String>): Int =
            (0..hay.size - needle.size).firstOrNull { i -> needle.indices.all { hay[i + it] == needle[it] } } ?: -1

        /** Jarak sunting (sisip, hapus, ganti, tukar tetangga). */
        internal fun distance(a: String, b: String): Int {
            if (a == b) return 0
            if (abs(a.length - b.length) > 3) return max(a.length, b.length)
            val d = Array(a.length + 1) { IntArray(b.length + 1) }
            for (i in 0..a.length) d[i][0] = i
            for (j in 0..b.length) d[0][j] = j
            for (i in 1..a.length) for (j in 1..b.length) {
                var v = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, d[i - 2][j - 2] + 1)
                d[i][j] = v
            }
            return d[a.length][b.length]
        }

        /** Belum ada berkas yang diimpor. */
        fun empty(): BdKnowledge = BdKnowledge(
            "", "", null, emptyMap(), emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap(), emptyList(), emptyMap(), emptyMap()
        )

        /** Membaca berkasnya. Melempar [Json.Invalid] dengan pesan yang bisa ditampilkan bila bukan berkas yang dimaksud. */
        fun parse(text: String): BdKnowledge {
            val root = Json.parse(text) as? Map<*, *> ?: throw Json.Invalid("Ini bukan berkas pengetahuan Base Control.")
            val people = list(root["manpower"]).mapNotNull { row ->
                val r = row as? List<*> ?: return@mapNotNull null
                val name = str(r.getOrNull(0)) ?: return@mapNotNull null
                BkPerson(name, str(r.getOrNull(1)).orEmpty(), str(r.getOrNull(2)).orEmpty(), str(r.getOrNull(3)).orEmpty(), truthy(r.getOrNull(4)))
            }
            val units = (root["units"] as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) ->
                val code = str(k)?.takeIf { Regex("^[A-Z]+(?:-[A-Z]+)?-\\d+$").matches(it) } ?: return@mapNotNull null
                val u = v as? Map<*, *>
                BkUnit(code, num(u?.get("hm")), list(u?.get("pos")).mapNotNull(::str), num(u?.get("n")) ?: 0)
            }.associateBy { it.code }
            if (people.isEmpty() && units.isEmpty()) throw Json.Invalid("Berkas ini tidak berisi daftar unit atau man power Base Control.")
            val rules = root["ketentuan"] as? Map<*, *>
            val cases = list(root["logIndex"]).mapNotNull { row ->
                val r = row as? List<*> ?: return@mapNotNull null
                val problem = str(r.getOrNull(0)) ?: return@mapNotNull null
                val major = str(r.getOrNull(1)) ?: return@mapNotNull null
                BkCase(problem, major, str(r.getOrNull(2)).orEmpty(), num(r.getOrNull(3)) ?: 1, str(r.getOrNull(4)).orEmpty(), str(r.getOrNull(5)).orEmpty())
            }
            fun strings(v: Any?): Map<String, String> = (v as? Map<*, *>).orEmpty().entries.mapNotNull { (k, x) -> str(k)?.let { a -> str(x)?.let { a to it } } }.toMap()
            fun lists(v: Any?): Map<String, List<String>> = (v as? Map<*, *>).orEmpty().entries.mapNotNull { (k, x) -> str(k)?.let { it to list(x).mapNotNull(::str) } }.toMap()
            return BdKnowledge(
                built = str(root["built"]).orEmpty(), source = str(root["source"]).orEmpty(), until = list(root["days"]).mapNotNull(::str).lastOrNull(),
                units = units,
                places = list(root["locations"]).mapNotNull { row ->
                    val r = row as? List<*> ?: return@mapNotNull null
                    str(r.getOrNull(0))?.let { BkPlace(it, num(r.getOrNull(1)) ?: 1, str(r.getOrNull(2)) ?: placeKey(it)) }
                },
                people = people, cases = cases,
                majors = strings(rules?.get("majors")), subs = lists(rules?.get("subs")), groupOf = strings(rules?.get("groupOf")),
                reasons = list(rules?.get("reasons")).mapNotNull(::str),
                codes = list(rules?.get("codes")).mapNotNull { row -> (row as? List<*>)?.let { r -> str(r.getOrNull(0))?.let { BkCode(it, str(r.getOrNull(1)).orEmpty(), str(r.getOrNull(2)).orEmpty()) } } },
                rules = list(rules?.get("rules")).mapNotNull(::rule),
                reasonWords = list(rules?.get("reasonWords")).mapNotNull { row -> (row as? List<*>)?.let { r -> regex(r.getOrNull(0))?.let { x -> str(r.getOrNull(1))?.let { x to it } } } },
                synonyms = strings(rules?.get("synonyms")), decisions = list(rules?.get("decisions")).flatMap(::decision), aliases = strings(root["alias"]), sections = lists(root["typeSection"]),
                days = list(root["days"]).mapNotNull(::str).toSet(), peopleAt = (root["mpTs"] as? Double)?.takeIf { it.isFinite() }?.toLong() ?: 0L
            )
        }

        private fun rule(v: Any?): BkRule? {
            val r = v as? Map<*, *> ?: return null
            return BkRule(
                id = str(r["id"]) ?: return null, pattern = regex(r["re"]) ?: return null, unless = regex(r["unless"]), major = str(r["major"]) ?: return null,
                sub = str(r["sub"]).orEmpty(), reason = str(r["reason"]).orEmpty(), weight = num(r["w"]) ?: 1, why = str(r["why"]).orEmpty(),
                alternatives = list(r["alt"]).mapNotNull { a -> (a as? List<*>)?.let { x -> str(x.getOrNull(0))?.let { BkAlternative(it, str(x.getOrNull(1)).orEmpty(), str(x.getOrNull(2)).orEmpty()) } } }
            )
        }

        /** [problem, tindakan, jenis unit, major, sub, reason, code]; yang kosong berarti tidak ditentukan. */
        private fun decision(v: Any?): List<BkLesson> {
            val r = v as? List<*> ?: return emptyList()
            val problem = str(r.getOrNull(0)) ?: return emptyList()
            return listOf(BkPart.MAJOR to 3, BkPart.SUB to 4, BkPart.REASON to 5, BkPart.CODE to 6)
                .mapNotNull { (part, i) -> str(r.getOrNull(i))?.let { BkLesson(problem, str(r.getOrNull(1)).orEmpty(), str(r.getOrNull(2)).orEmpty(), part, it) } }
        }

        private fun regex(v: Any?): Regex? = str(v)?.let { runCatching { Regex(it) }.getOrNull() }
        private fun str(v: Any?): String? = (v as? String)?.trim()?.takeIf { it.isNotEmpty() }
        private fun num(v: Any?): Int? = when (v) {
            is Double -> v.takeIf { it.isFinite() }?.toInt()
            is String -> v.filter { it.isDigit() }.toIntOrNull()
            else -> null
        }
        private fun truthy(v: Any?): Boolean = v == true || (v is Double && v != 0.0)
        private fun list(v: Any?): List<*> = v as? List<*> ?: emptyList<Any?>()
    }
}
