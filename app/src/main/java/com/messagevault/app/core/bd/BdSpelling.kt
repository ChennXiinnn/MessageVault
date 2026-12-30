package com.messagevault.app.core.bd

import java.util.Locale

/**
 * Membetulkan salah ketik istilah bengkel: "Baut TogRoad Kiri Longgar" menjadi "Baut Torque Rod Kiri Longgar", dan membuka singkatan driver "BB POS 8"
 * menjadi ban bocor. Data dan caranya sama dengan website dan alat Base Control (`bd_ai/ejaan.txt` ditulis `tools/build-ejaan.mjs` di sana), supaya HP
 * dan website tidak membaca tulisan yang sama dengan hasil berbeda.
 *
 * Tiga lapis, dari yang paling pasti: salah ketik yang memang pernah ditulis, istilah dua kata yang ditulis bermacam-macam, lalu kata yang tinggal
 * selisih satu atau dua huruf dari istilah bengkel. Kata Indonesia dan Inggris yang memang ada tidak disentuh, dan yang calonnya lebih dari satu
 * dibiarkan. Yang diubah selalu bisa disebut: tulisan aslinya dan hasilnya.
 */
object BdSpelling {
    data class Change(val from: String, val to: String)

    /** [doubts] = kata yang artinya lebih dari satu, dibiarkan seperti tertulis. */
    class Fixed(val text: String, val changes: List<Change>, val doubts: List<Pair<String, List<String>>> = emptyList())

    /** Tebakan untuk satu kata yang belum pernah ditemui: satu calon, atau beberapa yang sama dekatnya. */
    internal class Guess(val word: String?, val several: List<String>)

    private class Rule(val pattern: Regex, val to: String)

    private class Data(
        val known: Map<String, String>, val strong: List<String>, val valid: Set<String>, val two: Map<String, List<String>>, val rules: List<Rule>
    )

    private const val RESOURCE = "/bd_ai/ejaan.txt"

    private val data: Data by lazy {
        val text = checkNotNull(BdSpelling::class.java.getResourceAsStream(RESOURCE)) { "data ejaan tidak ada" }.use { it.readBytes().toString(Charsets.UTF_8) }
        parse(text)
    }

    private fun parse(text: String): Data {
        val known = HashMap<String, String>()
        val valid = HashSet<String>()
        var strong = emptyList<String>()
        val two = HashMap<String, List<String>>()
        val rules = ArrayList<Rule>()
        for (line in text.split('\n')) {
            fun words(mark: String): List<String> = line.removePrefix(mark).split(' ').filter { it.isNotBlank() }
            when {
                line.isBlank() -> Unit
                line.startsWith("~") -> line.drop(1).split('\t').let { (p, to) -> rules += Rule(Regex(p, RegexOption.IGNORE_CASE), to) }
                line.startsWith("#KUAT ") -> strong = words("#KUAT ").also { valid += it }
                line.startsWith("#BUKAN ") -> valid += words("#BUKAN ")
                line.startsWith("#BIARKAN ") -> valid += words("#BIARKAN ")
                line.startsWith("#DUA ") -> for (e in words("#DUA ")) two[e.substringBefore('=')] = e.substringAfter('=').split('/')
                line.startsWith("#") -> Unit
                else -> {
                    val right = line.substringBefore('=')
                    valid += right.lowercase(Locale.ROOT).split(' ')
                    for (w in line.substringAfter('=').split(' ')) if (w.isNotEmpty() && w != right.lowercase(Locale.ROOT)) known[w] = right
                }
            }
        }
        return Data(known, strong, valid + two.keys, two, rules)
    }

    // ------------------------------------------------------------------ kata yang belum pernah ditemui

    /** Ganti, tambah, hilang, atau dua huruf tertukar dihitung satu; lebih dari [max] cukup disebut [max] + 1. */
    internal fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var before: IntArray? = null
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            var least = i
            for (j in 1..b.length) {
                var v = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, before!![j - 2] + 1)
                next[j] = v
                if (v < least) least = v
            }
            if (least > max) return max + 1
            before = row
            row = next
        }
        return row[b.length]
    }

    private val HARD_C = Regex("ck|c(?=[aou])")
    private val VOWELS = Regex("[aeiouy]")
    private val TWICE = Regex("(.)\\1+")

    /** Kerangka huruf mati: "hydroulik" dan "hydraulic" sama kerangkanya. */
    private fun frame(w: String): String = w.replace(HARD_C, "k").replace("ph", "f").replace(VOWELS, "").replace(TWICE, "$1")

    private val guesses = object : LinkedHashMap<String, Guess?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Guess?>): Boolean = size > 2_000
    }

    internal fun guess(word: String): Guess? {
        if (word.length < 6 || word in data.valid) return null
        synchronized(guesses) { if (guesses.containsKey(word)) return guesses[word] }
        var best: Pair<String, Double>? = null
        var tied = ArrayList<String>()
        for (b in data.strong) {
            val max = if (maxOf(word.length, b.length) >= 9) 2 else 1
            val d = distance(word, b, max)
            if (d > max) continue
            // Dua huruf berbeda: huruf depannya harus sama, dan kerangka huruf matinya hampir sama.
            if (d == 2 && (word[0] != b[0] || distance(frame(word), frame(b), 1) > 1)) continue
            val v = d + (if (word[0] == b[0]) 0.0 else 0.5) + if (frame(word) == frame(b)) 0.0 else 0.25
            val now = best
            if (now == null || v < now.second) {
                best = b to v
                tied = arrayListOf(b)
            } else if (v == now.second) tied += b
        }
        val out = best?.let { if (tied.size > 1) Guess(null, tied) else Guess(it.first, emptyList()) }
        synchronized(guesses) { guesses[word] = out }
        return out
    }

    // ------------------------------------------------------------------ membetulkan

    private val LETTERS = Regex("[A-Za-z]{3}")
    private val WORD = Regex("[A-Za-z][A-Za-z'’]*[A-Za-z]")
    private val LONG_WORD = Regex("[A-Za-z]{6,}")
    private val INNER_CAPITAL = Regex("[a-z][A-Z]")
    private val CAPITALS = Regex("[a-z\\s][A-Z]")
    private val GAPS = Regex("[\\s-]+")
    private val QUOTES = Regex("[’`´]")
    private val SPACES = Regex("\\s+")

    private fun capital(w: String): String = w.replaceFirstChar { it.uppercaseChar() }

    /** Besar kecil hurufnya mengikuti tulisan aslinya: "TogRoad" menjadi "Torque Rod", "TOGROAD" menjadi "TORQUE ROD". */
    private fun sameCase(from: String, to: String, first: Boolean): String {
        val letters = from.filter { it in 'a'..'z' || it in 'A'..'Z' }
        if (letters.length > 2 && letters == letters.uppercase(Locale.ROOT)) return to.uppercase(Locale.ROOT)
        if (from.firstOrNull() !in 'A'..'Z') return to
        val every = CAPITALS.containsMatchIn(from) || !first
        return to.split(' ').mapIndexed { i, w -> if (i == 0 || every) capital(w) else w }.joinToString(" ")
    }

    private operator fun CharRange.contains(c: Char?): Boolean = c != null && c >= first && c <= last

    /**
     * Teks yang sedang dibetulkan, dan letak tiap hurufnya di teks asli. [frozen] = letak yang tidak boleh diubah (label, nama operator, unit); null
     * bila semuanya boleh.
     */
    private class Traced(var text: String, private val frozen: BooleanArray? = null) {
        var from: IntArray = IntArray(text.length) { it }
            private set

        /** Letak di teks asli yang tulisannya berubah. */
        val touched = ArrayList<IntRange>()

        /** Potongan pengganti: [value], dan letak asalnya untuk huruf ke-i. */
        class Piece(val value: String, val at: (Int) -> Int)

        fun replace(pattern: Regex, by: (MatchResult) -> String?) = pieces(pattern) { m ->
            by(m)?.takeIf { it != m.value }?.let { v -> listOf(Piece(v) { i -> if (i == v.length - 1) m.range.last else minOf(m.range.first + i, m.range.last) }) }
        }

        fun pieces(pattern: Regex, by: (MatchResult) -> List<Piece>?) {
            val out = StringBuilder()
            val map = ArrayList<Int>(text.length + 16)
            var at = 0
            var changed = false
            for (m in pattern.findAll(text)) {
                val r = m.range
                if (r.isEmpty() || frozen != null && r.any { frozen[from[it]] || text[it] == '\n' }) continue
                val new = by(m) ?: continue
                for (i in at until r.first) map += from[i]
                out.append(text, at, r.first)
                for (p in new) {
                    for (i in p.value.indices) map += from[p.at(i)]
                    out.append(p.value)
                }
                touched += from[r.first]..from[r.last]
                at = r.last + 1
                changed = true
            }
            if (!changed) return
            for (i in at until text.length) map += from[i]
            out.append(text, at, text.length)
            text = out.toString()
            from = map.toIntArray()
        }
    }

    /**
     * [track] = unitnya memakai track ("braker" di EX adalah breaker, di truk biasanya brake). [isName] = kata yang dikenal sebagai nama orang: tidak
     * disentuh.
     */
    fun fix(text: String, track: Boolean = false, isName: (String) -> Boolean = { false }): Fixed {
        val t = Traced(text)
        val doubts = ArrayList<Pair<String, List<String>>>()
        return Fixed(t.text, emptyList()).takeIf { !LETTERS.containsMatchIn(text) } ?: correct(t, track, isName, doubts).let { Fixed(t.text, it, doubts) }
    }

    private fun correct(t: Traced, track: Boolean, isName: (String) -> Boolean, doubts: MutableList<Pair<String, List<String>>>): List<Change> {
        val changes = ArrayList<Change>()
        fun note(from: String, to: String) {
            if (from.lowercase(Locale.ROOT).replace(SPACES, " ") != to.lowercase(Locale.ROOT) && changes.none { it.from == from }) changes += Change(from, to)
        }
        // 1. salah ketik yang sudah dikenal, per kata
        t.replace(WORD) { m ->
            val w = m.value
            val key = w.lowercase(Locale.ROOT)
            val two = data.two[key]
            val right = if (two != null) two[0].takeIf { track } else data.known[key]
            if (two != null && !track) doubts += w to two
            if (right == null) null else sameCase(w, right, m.range.first == 0 && !INNER_CAPITAL.containsMatchIn(w)).also { note(w, it) }
        }
        // 2. istilah dua kata
        for (rule in data.rules) t.replace(rule.pattern) { m ->
            val plain = (if ("$1" in rule.to) rule.to.replace("$1", m.groupValues.getOrElse(1) { "" }.lowercase(Locale.ROOT)) else rule.to).trimEnd()
            if (m.value.trim().lowercase(Locale.ROOT).replace(GAPS, " ").replace(QUOTES, "'") == plain.lowercase(Locale.ROOT)) null
            else (sameCase(m.value, plain, false) + if (m.value.last().isWhitespace()) " " else "").also { note(m.value.trim(), it.trim()) }
        }
        // 3. kata yang belum pernah ditemui; kode seperti "KM20A" dibiarkan
        val now = t.text
        t.replace(LONG_WORD) { m ->
            val w = m.value
            val key = w.lowercase(Locale.ROOT)
            val beside = now.getOrNull(m.range.first - 1)?.isDigit() == true || now.getOrNull(m.range.last + 1)?.isDigit() == true
            val g = if (beside || isName(key)) null else guess(key)
            when {
                g == null -> null
                g.word == null -> null.also { doubts += w to g.several }
                else -> sameCase(w, g.word, false).also { note(w, it) }
            }
        }
        return changes
    }

    // ------------------------------------------------------------------ singkatan driver

    private const val NUMBER = "(?:(?:pos(?:isi)?|post|ps|no(?:mor|mer)?|nmr)\\s*[.:]?\\s*)"
    private const val BB = "(?:b\\s*[./]?\\s*b|bnbcr|bn\\s*bcr|ban\\s*bcr)"
    private val BB_AT = Regex("(^|[,;&+(\\n]|\\bdan\\b|\\b(?:unit|kendala|problem)\\b)\\s*$BB\\s*[.:,-]?\\s*(?=$NUMBER\\d|\\d{1,2}\\b(?!\\s*(?:liter|ltr|l|jam|hari|%)\\b))", RegexOption.IGNORE_CASE)
    private val BB_ONLY = Regex("^\\W*b\\s*[./]?\\s*b\\W*$", RegexOption.IGNORE_CASE)
    /** "muat di BB pos 3" adalah nama tempat. */
    private val BB_FREE = Regex("(?<!\\b(?:di|ke|dari|area|arah|lokasi|posisi|muat|dumping|menuju|jalur)\\s{1,3})\\bb\\s*[./]?\\s*b\\b\\s*[.:,-]?\\s*(?=$NUMBER\\d)", RegexOption.IGNORE_CASE)
    private val BB_UNIT = Regex("(^|[\\n,;])(\\W*)(b\\s*[./]?\\s*b\\s+)((?:unit\\s+)?(?:[a-z]{1,4}\\s*-?\\s*)?\\d{2,5}\\s+)(?=$NUMBER\\d{1,2}\\b)", RegexOption.IGNORE_CASE)
    private const val AT = "((?:pos(?:isi)?|post|no(?:mor|mer)?|nmr)?\\s*[.:]?\\s*\\d{1,2}(?:\\s*(?:,|&|/|dan|\\+|-)?\\s*(?:pos(?:isi)?\\s*|no(?:mor)?\\.?\\s*)?\\d{1,2})*)"
    private const val TYRE = "(?:ban|tyre|tire|tyer|ban\\s*tyre)"
    private const val LEAK = "(?:bocor|leak|leaks|kebocoran|bocor\\s*halus)"
    private val TYRE_LEAKS = listOf(
        Regex("^\\W*(?:unit\\s+)?$TYRE\\s+$LEAK\\s*(?:di\\s*)?[,:-]?\\s*$AT\\W*$", RegexOption.IGNORE_CASE),
        Regex("^\\W*$LEAK\\s+$TYRE\\s*(?:di\\s*)?[,:-]?\\s*$AT\\W*$", RegexOption.IGNORE_CASE),
        Regex("^\\W*$TYRE\\s*[,:-]?\\s*$AT\\s*$LEAK\\W*$", RegexOption.IGNORE_CASE)
    )
    private val SPLIT = Regex("(\\s*(?:;;|;|\\n|,(?!\\s*\\d)|\\+(?!\\s*\\d)|&(?!\\s*\\d)|\\bdan\\b(?!\\s*\\d))\\s*)", RegexOption.IGNORE_CASE)
    private val POS = Regex("\\bpos(?:isi|t)?\\b\\s*[.:]?\\s*", RegexOption.IGNORE_CASE)
    private val NO = Regex("\\b(?:no(?:mor|mer)?|nmr)\\b\\s*[.:]?\\s*", RegexOption.IGNORE_CASE)
    private val COMMA = Regex("\\s*,\\s*")
    private val SLASH = Regex("\\s*/\\s*")
    private val AND = Regex("\\s+dan\\s+", RegexOption.IGNORE_CASE)
    private val AMPERSAND = Regex("\\s*&\\s*")
    private val LEADING_NUMBER = Regex("^\\s*(?=\\d)")

    const val MEANING = "BB = ban bocor"

    /** [short] = singkatan yang diartikan, null bila tidak ada. [noPosition] = posisi bannya tidak ditulis. */
    class Tyre(val text: String, val short: String?, val noPosition: Boolean)

    private fun position(p: String): String = p.replace(POS, " Pos ").replace(NO, " No ").replaceFirst(LEADING_NUMBER, "Pos ").replace(COMMA, ",").replace(SLASH, "/")
        .replace(AND, " & ").replace(AMPERSAND, " & ").replace(SPACES, " ").trim()

    /**
     * "BB POS 8 NO 12" dan "ban bocor pos 8" ditulis seperti di sheet: "Tyre Pos 8 No 12 Leak". Satu laporan bisa memuat beberapa masalah: "BB pos 5,
     * lampu mati" dibetulkan bagian bannya saja. "BB habis" (bisa berarti bahan bakar) dan "BBE 2" (nama tempat) dibiarkan.
     */
    fun tyre(problem: String): Tyre {
        var short: String? = null
        var none = false
        fun one(q: String): String {
            if (q.isEmpty()) return q
            if (BB_ONLY.matches(q)) {
                short = MEANING
                none = true
                return "Tyre Leak"
            }
            var t = q
            if (BB_AT.containsMatchIn(t)) {
                t = BB_AT.replace(t) { it.groupValues[1] + " ban bocor " }.replace(SPACES, " ").trim()
                short = MEANING
            }
            for (r in TYRE_LEAKS) r.find(t)?.let { return "Tyre ${position(it.groupValues[1])} Leak" }
            return t
        }
        val out = StringBuilder()
        var from = 0
        for (m in SPLIT.findAll(problem)) {
            if (m.value.isEmpty()) continue
            out.append(one(problem.substring(from, m.range.first))).append(m.value)
            from = m.range.last + 1
        }
        out.append(one(problem.substring(from)))
        return Tyre(out.toString(), short, none)
    }

    private const val OPENED = "ban bocor "

    private fun open(t: Traced) {
        t.replace(BB_FREE) { OPENED }
        // Baris barunya ikut di depan polanya, jadi yang diganti dihitung per bagian: unitnya tetap, singkatannya pindah ke depan posisi bannya.
        t.pieces(BB_UNIT) { m ->
            val lead = m.groupValues[1].length + m.groupValues[2].length
            val short = m.groupValues[3].length
            val start = m.range.first
            listOf(Traced.Piece(m.value.take(lead)) { start + it }, Traced.Piece(m.groupValues[4]) { start + lead + short + it }, Traced.Piece(OPENED) { start + lead + minOf(it, 1) })
        }
    }

    /** Hanya membuka singkatannya, untuk kalimat bebas: "917 bb pos 8" menjadi "917 ban bocor pos 8", "BB DT 917 pos 8" menjadi "DT 917 ban bocor pos 8". */
    fun open(text: String): String = Traced(text).also(::open).text

    // ------------------------------------------------------------------ satu pesan

    /**
     * Pesan yang istilahnya sudah dibaca. [notes] = yang dibaca lain dari tulisannya, selalu disebut di alasannya. [back] = letaknya di pesan asli,
     * supaya yang disorot dan dikutip tetap tulisan aslinya.
     */
    class Reading internal constructor(val text: String, val notes: List<String>, private val from: IntArray, private val touched: List<IntRange>) {
        fun back(r: IntRange): IntRange = if (r.isEmpty() || from.isEmpty()) r else from[r.first.coerceIn(from.indices)]..from[r.last.coerceIn(from.indices)]

        /** Ada tulisan yang dibaca lain di bagian pesan asli itu. */
        fun changed(r: IntRange): Boolean = touched.any { it.first <= r.last && r.first <= it.last }
    }

    /** "cant start" dan "can't start": huruf-hurufnya sama, jadi tidak perlu disebut. */
    internal fun same(a: String, b: String): Boolean = a.filter { it.isLetterOrDigit() }.equals(b.filter { it.isLetterOrDigit() }, ignoreCase = true)

    /** Isian yang bukan masalah atau pekerjaan (nama operator, lokasi, unit) tidak disentuh. */
    private val WORDED = setOf(BdFilter.Field.PROBLEM, BdFilter.Field.ACTION, BdFilter.Field.FINDING, BdFilter.Field.NOTE)
    private const val MAX = 6_000

    /** Null bila tidak ada yang perlu dibaca lain. */
    fun read(text: String?, track: Boolean = false, isName: (String) -> Boolean = { false }): Reading? {
        if (text.isNullOrBlank() || text.length > MAX) return null
        val frozen = BooleanArray(text.length)
        var at = 0
        for (line in text.split('\n')) {
            val label = BdFilter.labelOf(line.lowercase(Locale.ROOT))
            val free = if (label == null) 0 else if (label.first in WORDED) BdFilter.separatorOf(line)!!.second else line.length
            for (i in at until at + free) frozen[i] = true
            at += line.length + 1
        }
        val t = Traced(text, frozen)
        open(t)
        val short = t.touched.isNotEmpty()
        val changes = correct(t, track, isName, ArrayList())
        if (!short && changes.isEmpty()) return null
        return Reading(t.text, (listOfNotNull("\"BB\" dibaca ban bocor".takeIf { short }) + changes.filter { !same(it.from, it.to) }.map { "\"${it.from}\" dibaca ${it.to}" }).take(6), t.from, t.touched)
    }

    // ------------------------------------------------------------------ satu isian

    /**
     * Ban bocor yang ditulis driver dengan singkatan ditulis seperti di sheet: "BB POS 8 NO 12" menjadi "Tyre Pos 8 No 12 Leak". "ban bocor pos 8" yang
     * ditulis lengkap dibiarkan. [value] = isinya setelah singkatannya dibuka, [written] = tulisan aslinya. Null bila bukan singkatan itu.
     */
    fun leak(value: String, written: String): Tyre? = tyre(value).takeIf { r -> r.short != null || BB_WORD.containsMatchIn(written) && !BB_WORD.containsMatchIn(value) }
    private val BB_WORD = Regex("\\bb\\s*[./]?\\s*b\\b", RegexOption.IGNORE_CASE)
}
