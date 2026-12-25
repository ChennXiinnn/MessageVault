package com.messagevault.app.core.bd

import java.util.Locale
import kotlin.math.max

/** Satu kode unit yang tidak ditulis baku ("Exa 950"), dan bagaimana asisten membacanya. */
data class BdUnitGuess(
    /** Tulisan aslinya di pesan, huruf kecil. */
    val typed: String,
    /** Kata jenisnya, "exa"; kosong bila hanya nomornya yang ditulis. */
    val word: String,
    val number: Int,
    /** Cukup yakin untuk langsung dipakai. Selain itu [options] ditanyakan dulu ke pengguna. */
    val sure: Boolean,
    /** Kode bakunya, yang paling mungkin dulu; kosong bila tidak ada petunjuk. */
    val options: List<String>,
    val why: List<String>,
    /** [typed] dengan huruf besar kecil aslinya, untuk ditampilkan. */
    val written: String = typed,
    /** Kodenya ditulis baku tetapi diragukan ("DT-3104 tidak ada di daftar unit, …"); null untuk yang jenisnya tidak jelas. */
    val doubt: String? = null
) {
    val code: String? get() = options.firstOrNull()

    /** Kalimat untuk pengguna: tulisan aslinya dan kemungkinannya. */
    val note: String
        get() = doubt ?: ("unitnya tertulis \"$written\"" + when (options.size) {
            0 -> ", belum dikenal"
            1 -> ", mungkin ${options[0]}"
            else -> ", bisa ${options.dropLast(1).joinToString(", ")} atau ${options.last()}"
        })

    /** Bentuk yang dimengerti [BdFilter.unitPatternFor], supaya tulisan ini dibaca sebagai unit di semua bagian. */
    val entry: String get() = BdUnitSense.entry(typed, options.first())
}

/**
 * Mengenali unit yang jenisnya salah ketik ("exa", "exka", "dumtruk"), memakai sebutan lapangan ("grader", "dump truck"), atau hanya ditulis
 * nomornya. Cara menilainya sama dengan alat Base Control: jenis yang ditulis, HM terakhir di daftar unit, dan kata di laporannya. Yang belum
 * pasti tidak ditebak, tetapi ditanyakan, lalu jawabannya diingat sebagai "exka=EX" di daftar awalan unit.
 */
object BdUnitSense {
    /** [strict]: katanya juga dipakai untuk hal lain, jadi hanya berlaku bila kodenya memang ada di daftar unit. */
    private class Name(val word: String, val types: List<String>, val strict: Boolean = false) {
        val sound = sound(word)
    }

    private fun names(types: String, words: String, strict: Boolean = false) = words.split(' ').map { Name(it, types.split(','), strict) }

    /** Sebutan lapangan → jenis unit. Ejaan lain yang bunyinya sama atau beda satu dua huruf ikut dikenali. */
    private val NAMES = names("EX", "exca exa excavator eksavator exavator") + names("RB", "rockbreaker") + names("DT", "dumptruck damtruk") + names("D,DZ", "dozer bulldozer") +
        names("MG", "grader motorgrader") + names("VB,CP", "vibro compactor") + names("WT", "watertruck watertank") + names("FT", "fueltruck") + names("ST", "servicetruck") +
        names("MH", "manhaul") + names("TL,LP", "towerlamp lamputower towerlight lighttower lightingtower lightingplant") + names("GS", "genset jenset") + names("CT", "cranetruck truckcrane") +
        names("RB", "breaker", strict = true) + names("DT", "truck truk dump hd", strict = true) + names("EX", "pc", strict = true)

    /** Mirip salah satu sebutan di atas, tetapi kata lain. */
    private val NOT_UNIT = setOf("exp", "ext", "exit", "expo", "extra", "exact", "exam", "manual", "grade", "graded", "vibra", "vibrasi", "track", "trek", "damper", "bumper")

    /** Kata yang sering berdiri di depan angka dan bukan unit. */
    private val PLAIN = setOf(
        "no", "nomor", "nomer", "unit", "code", "kode", "lambung", "number", "jam", "pukul", "pkl", "tgl", "tanggal", "shift", "hm", "km", "kilo", "rl", "elevasi", "pit", "pos", "line", "blok", "blog", "ce", "sp", "sta", "seam", "front", "disposal", "dispo",
        "di", "ke", "dari", "dan", "sama", "sampai", "sd", "s", "sekitar", "total", "sisa", "tekanan", "psi", "bar", "ps", "pm", "service", "servis", "wo", "wr", "part", "pn", "rp", "hp", "wa", "telp", "ext", "gl", "ban", "roda", "gigi", "speed", "rpm", "volt",
        "tim", "team", "grup", "group", "tahun", "bulan", "minggu", "hari", "ok", "oke", "siap", "x", "kali", "ritase", "rit", "ton", "muatan", "liter", "suhu", "temp", "level", "kelas", "nik", "id", "rt", "rw", "jl", "gang", "wp", "w", "p"
    )
    private val NUMBER_WORDS = setOf("no", "nomor", "nomer", "unit", "code", "kode")
    private val FILLER = Regex("^(?:(?:no|nomor|nomer|unit|code|kode|lambung|number)\\b[\\s.:#-]*)+")

    /** Satu atau dua kata lalu nomor: "exa 950", "dump truck 901", "dt no 901", "ex.950". */
    private val MENTION = Regex(
        "(?<![\\p{L}\\d])((?:[a-z]{1,10}[ -]{1,2})?[a-z]{1,14})((?:[ ]{0,3}(?:no|nomor|nomer|unit|code|kode)\\b)?[ ]{0,3}[-.#/:–]?[ ]{0,3})(\\d{1,5})(?![\\d]|[.,:;]\\d|\\p{L}|[ ]{0,2}(?:%|(?:unit|buah|jam|menit|mnt|hari|ton|liter|ltr|rit|ret|km|pcs|orang|persen|x|kali|bulan|minggu|psi|bar|volt|rpm|cm|mm|meter)\\b))"
    )

    /** Awal pesan, paling banyak tiga kata pembuka: di sinilah kode unit yang belum dikenal biasanya ditulis. */
    private val OPENING = Regex("^\\W*(?:(?:unit|info|izin|ijin|lapor|laporan|update|pak|bang|bd|rfu|no|nomor|breakdown)\\W+){0,3}$")

    internal fun entry(typed: String, code: String): String = typed.trim() + "=" + code.lowercase(Locale.ROOT)

    /** "ks" dibaca "x", "c" dibaca "k", huruf ganda jadi satu: "eksavator" dan "exavator" terdengar sama. */
    internal fun sound(s: String): String {
        val t = s.lowercase(Locale.ROOT).filter { it in 'a'..'z' }.replace("ck", "k").replace('c', 'k').replace('q', 'k').replace("ks", "x").replace('z', 's').replace('v', 'f').replace('y', 'i')
        return buildString { for (c in t) if (isEmpty() || last() != c) append(c) }
    }

    private class Kind(val types: List<String>, val exact: Boolean, val strict: Boolean, val why: String?)

    /** Kata jenis yang dikenal: awalan baku dan yang diajarkan pengguna ("exka" → EX, "komatsu" → EX atau D). */
    private class Words(val pattern: BdFilter.UnitPattern, val taught: Map<String, List<String>>)

    /** Jenis unit untuk satu sebutan yang sudah pasti artinya: "dt", "exa", "dump truck", "excavator"; null untuk kata lain. */
    internal fun typeNamed(word: String): String? {
        val w = letters(word)
        if (w in BdFilter.unitPattern(emptyList()).words) return w.uppercase(Locale.ROOT)
        return NAMES.firstOrNull { it.word == w && !it.strict }?.types?.first()
    }

    /** Jenis unit yang ditanyakan: kode dan kata yang dikenal, yang diajarkan pengguna ("exka" → EX), dan "truk" untuk dump truck. */
    internal fun typesNamed(word: String, extra: Collection<String>): List<String>? {
        val w = letters(word)
        extra.firstOrNull { isSpelling(it) && letters(it.substringBefore('=')) == w }?.let { e -> return e.substringAfter('=').split('/').map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() } }
        return (typeNamed(word) ?: ASKED[w])?.let(::listOf)
    }

    /** "exka=ex" atau "komatsu=ex/d": sebutan yang diajarkan pengguna. "exa 950=ex-950" (satu tulisan untuk satu unit) bukan. */
    internal fun isSpelling(entry: String): Boolean = '=' in entry && entry.substringAfter('=').let { right -> right.isNotBlank() && right.none(Char::isDigit) }

    /** Kata yang di laporan bisa berarti lain, tetapi di pertanyaan ("truk yang masih BD") jelas maksudnya. */
    private val ASKED = mapOf("truk" to "DT", "truck" to "DT", "hd" to "DT", "pc" to "EX")

    private fun letters(s: String): String = s.lowercase(Locale.ROOT).filter { it in 'a'..'z' }

    private fun wordsOf(extra: Collection<String>): Words = Words(
        BdFilter.unitPattern(extra.filterNot(::isSpelling)),
        extra.filter(::isSpelling).associate { e -> letters(e.substringBefore('=')) to e.substringAfter('=').split('/').map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() } }
    )

    /** Jenis unit yang dimaksud satu kata; null bila tidak mirip apa pun. */
    private fun kindOf(word: String, words: Words): Kind? {
        val w = word.filter { it in 'a'..'z' }
        if (w.isEmpty()) return null
        words.taught[w]?.let { return Kind(it, exact = true, strict = false, why = "Anda ajarkan \"$word\" berarti ${it.joinToString(" atau ")}") }
        val prefixes = words.pattern.words
        if (w in prefixes) return Kind(listOf(w.uppercase(Locale.ROOT)), exact = true, strict = false, why = null)
        NAMES.firstOrNull { it.word == w }?.let { return Kind(it.types, exact = true, strict = it.strict, why = null) }
        if (w in NOT_UNIT || w in PLAIN) return null
        if (Regex("ex[a-z]{1,2}").matches(w)) return Kind(listOf("EX"), exact = false, strict = false, why = "mirip \"exca\"")
        if (w.length < 4 || BdLexicon.isKnown(w) && NAMES.none { it.word == BdLexicon.canonical(w) }) return null
        val s = sound(w)
        val best = NAMES.filter { !it.strict }.map { it to BdKnowledge.distance(s, it.sound) }.minByOrNull { it.second } ?: return null
        val limit = if (max(s.length, best.first.sound.length) >= 7) 2 else 1
        if (best.second > limit || best.second > 0 && s.first() != best.first.sound.first()) return null
        return Kind(best.first.types, exact = false, strict = false, why = "mirip \"${best.first.word}\"")
    }

    /** Yang diketahui dari laporannya, untuk memilih di antara unit yang nomornya sama. */
    private class Clues(val knowledge: BdKnowledge?, val hm: Int?, val place: String?, val text: String, several: Boolean) {
        /** Isi laporannya hanya menjadi petunjuk bila pesannya tentang satu unit. */
        val content: String = if (several) "" else text

        /** Bagian yang hanya dimiliki sebagian jenis unit: ada ban berarti bukan excavator atau dozer, ada boom berarti bukan truk. */
        val ruled: Pair<String, Set<String>>? = TYRE.find(content)?.let { "ada ${it.value}" to TRACKED } ?: ARM.find(content)?.let { "ada ${it.value}" to TRUCKS }
        val hms: List<Int> = listOfNotNull(hm) + if (hm != null && hm >= 100_000) listOf(hm / 10, hm / 100) else emptyList()
    }

    /**
     * Semua sebutan unit di [lower] yang belum terbaca sebagai kode baku. [label] = isi baris "No unit : …" bila ada; [hm] dan [place] dari
     * laporannya, dicocokkan dengan HM terakhir dan tempat yang biasa di daftar unit.
     */
    fun find(lower: String, extra: Collection<String>, knowledge: BdKnowledge?, label: String? = null, hm: Int? = null, place: String? = null): List<BdUnitGuess> {
        val words = wordsOf(extra)
        val pattern = words.pattern
        val known = pattern.regex.findAll(lower).map { it.range }.toList()
        val mentions = MENTION.findAll(lower).filter { m -> known.none { it.first <= m.range.last && m.range.first <= it.last } }.toList()
        val clues = Clues(knowledge, hm, place, lower, several = label == null && known.size + mentions.count { kindOf(it.groupValues[1].split(' ', '-').last(), words) != null } > 1)
        val out = ArrayList<BdUnitGuess>()
        if (label != null && !pattern.regex.containsMatchIn(label)) fromLabel(label, words, clues)?.let { out += it }
        for (m in mentions) {
            if (out.any { it.typed in m.value }) continue
            guess(m, words, clues)?.let { out += it }
        }
        // "920 ban bocor": nomornya saja, di awal pesan. Baru dipastikan bila daftar unit dan isi laporannya sama-sama menunjuk satu unit.
        if (out.isEmpty() && known.isEmpty() && label == null) BdFilter.bareNumber(lower)?.takeIf { it.length >= 3 }?.let { digits ->
            judge(digits, "", digits.toInt(), null, clues, needsList = true, evidence = true)?.let { out += it }
        }
        return out.distinctBy { it.typed }
    }

    private fun guess(m: MatchResult, known: Words, clues: Clues): BdUnitGuess? {
        val lower = clues.text
        // "dt no 901": katanya "dt", bukan "no".
        val words = m.groupValues[1].split(' ', '-').filter { it.isNotEmpty() }.let { w -> if (w.size == 2 && w[1] in NUMBER_WORDS) w.take(1) else w }
        val between = m.groupValues[2]
        val number = m.groupValues[3].toInt()
        val joined = words.joinToString("")
        val lone = words.last()
        val pair = if (words.size == 2) kindOf(joined, known)?.takeIf { it.exact || joined.length >= 7 } else null
        // "hjp" adalah nama tempat; "exa hjp 950" tetap exa.
        val site = words.size == 2 && lone == "hjp"
        val (word, kind) = when {
            pair != null -> m.groupValues[1] to pair
            site -> words.first() to kindOf(words.first(), known)
            else -> lone to kindOf(lone, known)
        }
        val from = if (pair != null || site) m.range.first else m.range.first + m.groupValues[1].lastIndexOf(lone)
        val typed = lower.substring(from, m.range.last + 1)
        // "DT : 45" di rekap adalah jumlah; titik dua hanya dipercaya untuk nomor panjang yang ada di daftar unit.
        val colon = ':' in between
        if (colon && m.groupValues[3].length < 3) return null
        if (kind != null) return judge(typed, word, number, kind, clues, needsList = kind.strict || colon)
        // Kata yang belum dikenal di awal pesan, dan nomornya ada di daftar unit: ditanyakan.
        val opening = OPENING.matches(lower.substring(0, from))
        if (!opening || colon || lone in PLAIN || lone.length < 2 || m.groupValues[3].length < 3 || BdLexicon.isKnown(lone)) return null
        if (clues.knowledge?.numbered(number).isNullOrEmpty()) return null
        return judge(typed, lone, number, near(lone, known.pattern.words), clues, needsList = true)
    }

    /** "td" atau "dy" untuk "dt": terlalu pendek untuk dipastikan, tetapi cukup untuk mengurutkan pilihannya. */
    private fun near(word: String, prefixes: Set<String>): Kind? {
        if (word.length !in 2..5) return null
        val hits = prefixes.filter { it.length >= 2 && BdKnowledge.distance(word, it) == 1 }
        return if (hits.isEmpty()) null else Kind(hits.map { it.uppercase(Locale.ROOT) }, exact = false, strict = true, why = null)
    }

    /** Isi label unit pasti unit, walaupun jenisnya tidak dikenal atau tidak ditulis. */
    private fun fromLabel(value: String, known: Words, clues: Clues): BdUnitGuess? {
        val clean = value.replace(FILLER, "").trim()
        val m = Regex("([a-z]+(?:[\\s.-]*[a-z]+)?)?[\\s.:#/–-]*(\\d{1,5})(?!\\d)").find(clean) ?: return null
        val number = m.groupValues[2].toInt()
        val words = m.groupValues[1].split(Regex("[\\s.-]+")).filter { it.isNotEmpty() && it != "hjp" }
        val site = "hjp" in m.groupValues[1]
        val word = words.joinToString(" ")
        val kind = kindOf(words.joinToString(""), known) ?: words.lastOrNull()?.let { kindOf(it, known) } ?: near(words.joinToString(""), known.pattern.words)
        return judge(m.value.trim(), word, number, kind, clues, needsList = kind == null, site = site)
            ?: BdUnitGuess(m.value.trim(), word, number, false, byContent(number, clues), emptyList())
    }

    /** Tanpa daftar unit: ada ban berarti kemungkinan besar DT atau ADT, ada boom berarti EX. Hanya untuk ditawarkan. */
    private fun byContent(number: Int, clues: Clues): List<String> = when (clues.ruled?.second) {
        TRACKED -> listOf("DT-$number", "ADT-$number")
        TRUCKS -> listOf("EX-$number")
        else -> emptyList()
    }

    /** [evidence] = isi laporannya harus ikut menunjuk unit itu, bukan hanya nomornya. */
    private fun judge(typed: String, word: String, number: Int, kind: Kind?, clues: Clues, needsList: Boolean, site: Boolean = false, evidence: Boolean = false): BdUnitGuess? {
        val direct = kind?.types.orEmpty().map { "$it-$number" }
        val same = clues.knowledge?.numbered(number).orEmpty()
        if (same.isEmpty()) {
            if (needsList || direct.isEmpty()) return null
            // Tidak ada daftar unit, atau unitnya belum pernah ada di sana: cukup dari jenis yang ditulis.
            return BdUnitGuess(typed, word, number, sure = direct.size == 1 && !kind!!.strict, options = direct, why = listOfNotNull(reason(kind!!, word, kind.types.first())))
        }
        val out = clues.ruled?.second.orEmpty().takeIf { kind == null }.orEmpty()
        class Score(val unit: BkUnit, val points: Double, val typeFits: Boolean, val hmFits: Boolean, val hmWrong: Boolean, val fits: Int, val why: List<String>)
        val scored = same.map { u ->
            var points = minOf(0.5, u.count / 100.0)
            val why = ArrayList<String>()
            val type = u.type.substringAfterLast('-')
            var typeFits = false
            var fits = 0
            if (kind != null) {
                typeFits = type in kind.types.flatMap { BdKnowledge.family(it) }
                points += if (!typeFits) -1.5 else if (kind.exact || !kind.strict) 3.0 else 1.5
                if (typeFits) reason(kind, word, type)?.let { why += it }
            }
            val last = u.hm
            var close = false
            var wrong = false
            if (last != null && clues.hms.isNotEmpty()) {
                val best = clues.hms.firstOrNull { it - last in 0..1500 }
                close = best != null
                wrong = best == null && clues.hms.none { it - last in -30..-1 }
                points += if (best != null) (if (best - last <= 500) 4.0 else 2.0) else if (wrong) -3.0 else 0.5
                if (best != null) why += "HM ${number(best)} cocok dengan yang terakhir ${number(last)}" + if (best != clues.hm) " (titiknya tidak ditulis)" else ""
            }
            if (site && (type == "EX" || type == "RB")) points += 1.5
            clues.place?.let { typedPlace -> u.places.firstOrNull { samePlace(it, typedPlace) } }?.let {
                points += 1.5
                fits++
                why += "biasa di $it"
            }
            if (TYPE_WORDS[type]?.containsMatchIn(clues.content) == true) {
                points += 1.5
                fits++
                why += "isi laporannya cocok untuk $type"
            }
            Score(u, points, typeFits, close, wrong, fits, why)
        }.sortedByDescending { it.points }
        // Jenis yang tidak mungkin menurut isi laporannya tidak ikut ditawarkan, kecuali memang jenis itu yang ditulis.
        // HM-nya justru cocok dengan yang dikesampingkan: petunjuknya bertentangan, jadi ditanyakan dengan semua pilihannya.
        val conflict = scored.any { it.hmFits && it.unit.type.substringAfterLast('-') in out }
        val left = if (conflict) scored else scored.filter { it.unit.type.substringAfterLast('-') !in out }
        val best = left.firstOrNull()
        val options = left.map { shortCode(it.unit.code) }
        // Jenisnya jelas ("exa") tetapi nomornya hanya ada di jenis lain: unit baru, atau nomornya yang salah.
        if (kind != null && !kind.strict && scored.none { it.typeFits }) return if (needsList) null else BdUnitGuess(typed, word, number, sure = false, options = (direct + options).distinct().take(4), why = listOfNotNull(reason(kind, word, kind.types.first())))
        if (best == null) return if (evidence) null else BdUnitGuess(typed, word, number, sure = false, options = scored.map { shortCode(it.unit.code) }.take(4), why = emptyList())
        val gap = left.getOrNull(1)?.let { best.points - it.points } ?: 99.0
        val ruledOut = scored.size > left.size
        val sure = when {
            conflict || best.hmWrong && !best.typeFits -> false
            kind != null && !kind.strict -> best.typeFits && best.points >= 2 && gap >= 2
            kind != null -> best.typeFits && gap >= 2 && (best.hmFits || kind.exact)
            // Kata jenisnya tidak dikenal ("hitachi"): hanya HM yang cukup kuat untuk memastikannya.
            word.isNotEmpty() -> best.hmFits && gap >= 2
            // Hanya nomor: satu-satunya unit bernomor itu, atau HM, tempat, dan isi laporannya menunjuk unit yang sama.
            else -> (best.hmFits && gap >= 2) || ((left.size == 1 || gap >= 2) && (best.fits > 0 || ruledOut || left.size == 1 && (!evidence || clues.ruled != null)))
        }
        val why = ArrayList(best.why)
        if (kind == null && scored.size == 1) why.add(0, "nomor $number hanya milik ${shortCode(best.unit.code)} di daftar unit")
        if (kind == null && ruledOut) why += "${clues.ruled!!.first}, jadi bukan ${scored.filter { it !in left }.joinToString(" atau ") { shortCode(it.unit.code) }}"
        return BdUnitGuess(typed, word, number, sure, options.take(4), why)
    }

    private fun reason(kind: Kind, word: String, type: String): String? = kind.why ?: if (kind.exact && word != type.lowercase(Locale.ROOT) && word.replace(" ", "") != type.lowercase(Locale.ROOT)) "\"$word\" sebutan untuk $type" else null

    private fun number(n: Int): String = "%,d".format(Locale.ROOT, n).replace(',', '.')

    /** "parkiran timor" dan "Parkiran Timur" tempat yang sama; angkanya tidak boleh berbeda ("km 12" bukan "km 17"). */
    private fun samePlace(a: String, b: String): Boolean {
        val x = BdKnowledge.placeKey(a)
        val y = BdKnowledge.placeKey(b)
        if (x.isEmpty() || y.isEmpty() || x.filter { it.isDigit() } != y.filter { it.isDigit() }) return false
        return BdKnowledge.distance(x, y) <= if (minOf(x.length, y.length) <= 4) 0 else if (minOf(x.length, y.length) <= 7) 1 else 2
    }

    /** "ABC-LV-93" di daftar cukup ditulis "LV-93", seperti di grup. */
    private fun shortCode(code: String): String = code.split('-').let { if (it.size > 2) it.takeLast(2).joinToString("-") else code }.let { c -> c.substringBeforeLast('-') + "-" + c.substringAfterLast('-').trimStart('0').ifEmpty { "0" } }

    /** Unit yang berjalan dengan track, jadi tidak punya ban. */
    private val TRACKED = setOf("EX", "RB", "D", "DZ")
    private val TYRE = Regex("\\b(?:tyre|tyres|tire|tires|tayer|tayre|taier|taer|tayar|tyer|tyr|teyer|ban|roda|velg|pelek|rim)\\b")

    /** Truk tidak punya bagian-bagian ini. */
    private val TRUCKS = setOf("DT", "ADT", "WT", "FT", "ST", "CT", "LV", "MH")
    private val ARM = Regex("\\b(?:boom|bucket|baket|swing|undercarriage|ripper|travel motor|track (?:shoe|link|roller|adjuster|frame))\\b")

    /** Kata di laporan yang hanya cocok untuk jenis unit tertentu (sama dengan alat Base Control). */
    private val TYPE_WORDS = mapOf(
        "EX" to Regex("bucket|boom|\\barm\\b|swing|travel|undercarriage|track|kuku|tooth|breaker"), "RB" to Regex("breaker|chisel|hammer|bucket|boom|swing|track"),
        "DT" to Regex("vessel|tail ?gate|dump|hoist|retarder|\\bpto\\b|exhaust brake|propel|gardan|\\bper\\b"), "ADT" to Regex("vessel|dump|hoist|retarder|articul|hungry board"),
        "D" to Regex("blade|ripper|undercarriage|sprocket"), "DZ" to Regex("blade|ripper|undercarriage|sprocket"), "MG" to Regex("blade|circle|moldboard|scarifier"), "VB" to Regex("drum|vibrat|compact"),
        "CP" to Regex("drum|pad ?foot|compact"), "LP" to Regex("lampu|lamp|tower|genset"), "TL" to Regex("lampu|lamp|tower"), "GS" to Regex("genset|generator"), "WT" to Regex("water|spray|sprinkl"),
        "FT" to Regex("flow ?meter|nozzle|solar"), "ST" to Regex("kompres|compres|lube")
    )

    /**
     * "DT 3104" yang tidak ada di daftar unit, padahal HM-nya cocok dengan DT-3014: nomornya kemungkinan salah ketik, jadi ditanyakan. Null bila
     * unitnya dikenal, sudah pernah dipastikan pengguna, atau tidak ada unit lain yang benar-benar cocok.
     */
    fun misnumbered(unit: BdUnit, hm: Int?, extra: Collection<String>, knowledge: BdKnowledge?): BdUnitGuess? {
        if (hm == null || hm < 100 || knowledge == null || knowledge.units.isEmpty() || knowledge.checkUnit(unit.code).known) return null
        val number = unit.code.substringAfterLast('-').toIntOrNull() ?: return null
        val type = unit.code.substringBeforeLast('-')
        if (number < 100 || knowledge.numbered(number).isNotEmpty() || extra.any { it.substringAfter('=', "") == unit.code.lowercase(Locale.ROOT) }) return null
        val family = BdKnowledge.family(type)
        val fits = knowledge.units.values.filter { u ->
            u.type.substringAfterLast('-') in family && u.hm != null && hm - u.hm in 0..1500 && BdKnowledge.distance(u.code.substringAfterLast('-').trimStart('0'), number.toString()) == 1
        }.sortedBy { hm - it.hm!! }
        if (fits.isEmpty()) return null
        val best = fits.first()
        return BdUnitGuess(
            unit.raw.lowercase(Locale.ROOT).trim(), type.lowercase(Locale.ROOT), number, false, (fits.take(2).map { shortCode(it.code) } + unit.code).distinct(),
            emptyList(), unit.raw, doubt = "${unit.code} tidak ada di daftar unit; HM ${number(hm)} cocok dengan ${shortCode(best.code)} (terakhir ${number(best.hm!!)})"
        )
    }

    /** Kode yang ditulis jelas, tetapi HM-nya cocok dengan unit lain bernomor sama: disebutkan, tidak diganti. */
    fun hmNote(code: String, hm: Int?, knowledge: BdKnowledge?): String? {
        if (hm == null || knowledge == null) return null
        val number = code.substringAfterLast('-').toIntOrNull() ?: return null
        val list = knowledge.numbered(number)
        val own = list.firstOrNull { shortCode(it.code) == code }?.hm ?: return null
        if (hm - own in -30..1500) return null
        val other = list.filter { shortCode(it.code) != code }.firstOrNull { u -> u.hm != null && hm - u.hm in 0..500 } ?: return null
        return "HM ${number(hm)} tidak cocok dengan $code (terakhir ${number(own)}), cocok dengan ${shortCode(other.code)}"
    }

    /** "1574.0" → 1574, "14.023" → 14023, "7.004,5" → 7004; null bila bukan HM. */
    fun hmOf(value: String?): Int? {
        val raw = value?.let { Regex("\\d[\\d.,]*").find(it)?.value?.trimEnd('.', ',') } ?: return null
        val whole = if (Regex("\\d{1,3}(?:[.,]\\d{3})+(?:[.,]\\d{1,2})?").matches(raw)) raw.replace(Regex("[.,]\\d{1,2}$"), "").filter { it.isDigit() } else raw.split('.', ',').first()
        return whole.toIntOrNull()
    }

    /** "exa 950" yang sudah dibaca, diuraikan lagi supaya pembetulannya bisa dipelajari. */
    fun guessOf(raw: String): BdUnitGuess? {
        val m = Regex("^\\W*([a-z][a-z .-]*?)?[\\s.:#/–-]*(\\d{1,5})\\D*$").find(raw.lowercase(Locale.ROOT)) ?: return null
        return BdUnitGuess(raw.lowercase(Locale.ROOT), m.groupValues[1].trim().removeSuffix(" hjp"), m.groupValues[2].toInt(), false, emptyList(), emptyList())
    }

    /**
     * Pelajaran dari jawaban pengguna: "exka 950" adalah EX-950 → "exka=ex", berlaku untuk nomor lain juga. "DT 3104" yang memang benar → unit itu
     * diingat sebagai unit yang dikenal. Null bila tidak ada yang bisa diingat (hanya nomor, atau nomornya yang salah ketik).
     */
    fun lesson(guess: BdUnitGuess, code: String): String? {
        val word = guess.word.trim().lowercase(Locale.ROOT)
        val type = code.substringBeforeLast('-').lowercase(Locale.ROOT)
        val base = BdFilter.unitPattern(emptyList()).words
        if (guess.doubt != null) return if (code == "${word.uppercase(Locale.ROOT)}-${guess.number}") entry(guess.typed, code) else null
        if (word.length < 2 || word in PLAIN || word.any { !it.isLetter() && it != ' ' }) return null
        // "DT 950" atau "exa 950" yang ternyata unit jenis lain adalah kekeliruan sekali itu, bukan arti baru; begitu juga nama komponen.
        if (word in base || BdLexicon.groupsOf(BdLexicon.canonical(word)).any { it == BdLexicon.Group.KOMPONEN || it == BdLexicon.Group.RUSAK }) return null
        if (kindOf(word, wordsOf(emptyList()))?.takeIf { !it.strict }?.types?.none { type.uppercase(Locale.ROOT) in BdKnowledge.family(it) } == true) return null
        return if (code.substringAfterLast('-').toIntOrNull() == guess.number) "$word=$type" else null
    }

    /**
     * Daftar ejaan sesudah [lesson] diingat. Kata yang sudah diajarkan untuk jenis lain memakai keduanya ("komatsu=ex/d"): mana yang dimaksud lalu
     * dilihat dari daftar unit, atau ditanyakan.
     */
    fun learned(entries: List<String>, lesson: String): List<String> {
        val left = lesson.substringBefore('=')
        val old = entries.firstOrNull { it.substringBefore('=') == left && isSpelling(it) }
        if (old == null || !isSpelling(lesson)) return (entries + lesson).distinct()
        val types = (old.substringAfter('=').split('/') + lesson.substringAfter('=')).map { it.trim() }.distinct()
        return entries.map { if (it == old) "$left=${types.joinToString("/")}" else it }
    }
}
