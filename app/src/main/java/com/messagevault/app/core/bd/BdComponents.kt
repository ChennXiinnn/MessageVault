package com.messagevault.app.core.bd

import java.text.Normalizer
import java.util.Locale
import java.util.Random
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Pilihan pengguna untuk satu laporan: komponen yang benar menurut Base Control. */
class BkLesson(val problem: String, val action: String, val unitType: String, val part: BkPart, val value: String, val at: Long = 0)

/** Isian Base Control yang disarankan, bukan dibaca dari laporan. */
enum class BkPart(val label: String) { MAJOR("Major Component"), SUB("Sub Component"), REASON("Reason"), CODE("Code") }

enum class BkConfidence(val label: String) { TINGGI("Tinggi"), SEDANG("Sedang"), RENDAH("Rendah") }

data class BkOption(val major: String, val sub: String, val percent: Int, val why: String?)

/** Saran isian Base Control untuk satu laporan. Selalu berupa saran: tidak pernah ditulis ke laporan atau teks salinan. */
data class BkAdvice(
    val major: String,
    val sub: String,
    val reason: String,
    val code: BkCode?,
    val confidence: BkConfidence,
    /** Keyakinan untuk Major Component, 1–99. */
    val percent: Int,
    val why: List<String>,
    /** Kasus di log yang paling mirip. */
    val examples: List<BkCase>,
    val options: List<BkOption>,
    /** Isian yang dipilih pengguna sendiri untuk laporan serupa. */
    val yours: Set<BkPart> = emptySet()
) {
    val ready: Boolean get() = confidence == BkConfidence.TINGGI
}

/**
 * Saran Major Component, Sub Component, Reason, dan CODE. Dua sumber digabung: aturan yang sudah ditentukan pengguna, dan kebiasaan di log
 * (model kecil yang dilatih di HP ini dari kasus-kasus log dan pilihan pengguna). Nilainya selalu persis ejaan di ketentuan.
 */
class BdComponents private constructor(
    private val k: BdKnowledge,
    private val lessons: List<BkLesson>,
    private val labels: List<String>,
    private val index: Map<String, Int>,
    private val idf: FloatArray,
    /** [labels].size × (jumlah ciri + 1); yang terakhir bias. */
    private val w: FloatArray
) {
    private val width = index.size + 1
    private val cases: List<Pair<BkCase, Map<String, Float>>> by lazy { k.cases.map { it to vector(words(it.problem)) } }

    fun advise(problem: String?, action: String?, unitType: String?, job: BdJob, waiting: String? = null): BkAdvice? {
        if (!k.hasRules) return null
        val p = problem?.trim().orEmpty()
        val a = action?.trim().orEmpty()
        if (p.isEmpty() && a.isEmpty() && !job.isScheduled) return null
        val main = p.ifEmpty { a }
        val key = lessonKey(main)
        val own = lessons.filter { lessonKey(it.problem.ifEmpty { it.action }) == key }.sortedByDescending { it.at }.groupBy { it.part }.mapValues { it.value.first().value }
        val text = lower("$p $a")

        val hits = hitsOf(k, p, a)
        val items = itemsOf(main)
        val near = nearest(main, 40)
        val usual = near.groupingBy { it.first.major }.eachCount().maxByOrNull { it.value }
        // Aturan yang sudah ditentukan ikut memutuskan bila log belum punya yang mirip, atau kebanyakan kasus miripnya memang memakainya.
        val bestRule = hits.filter { it.rule.major != PM }.maxWithOrNull(compareBy({ it.at < 1000 }, { if (it.rule.major == AC) 0 else it.rule.weight }, { -it.at }))?.rule
        val agreed = usual == null || usual.key == bestRule?.major && usual.value * 2 > near.size
        val share = if (bestRule != null && agreed) RULE_SHARE else 0f
        var ranked = rank(score(p, a, unitType.orEmpty()).let { s -> FloatArray(s.size) { s[it] * (1 - share) + if (labels[it] == bestRule?.major) share else 0f } })
        // Kerusakan bukan pekerjaan terjadwal, walaupun tindakannya sama dengan yang biasa dikerjakan saat service.
        if (job == BdJob.BREAKDOWN && !PLANNED.containsMatchIn(text)) ranked = without(ranked, PM)
        if (!TOP_UP.containsMatchIn(text)) ranked = without(ranked, TOP)
        val why = ArrayList<String>()
        var top: String
        var percent: Int
        val planned = SCHEDULED[job]
        if (planned != null) {
            top = PM
            percent = 97
            why += "${job.label} adalah pekerjaan terjadwal."
        } else {
            // Aturan pengguna: AIR CONDITIONING hanya bila laporannya cuma AC; kebanyakan penambahan cairan → TOP UP.
            val fluids = items.count { TOP_UP.containsMatchIn(lower(it)) }
            if (ranked.first().first == AC && hits.any { it.rule.major != AC && it.rule.major != PM }) {
                ranked = without(ranked, AC)
                why += "AC hanya dipilih bila laporannya cuma AC."
            }
            top = ranked.first().first
            percent = (ranked.first().second * 100).roundToInt()
            if (items.isNotEmpty() && fluids * 2 > items.size && TOP in k.majors) {
                top = TOP
                percent = max(percent, 90)
                why += "Kebanyakan isinya penambahan cairan."
            }
        }
        own[BkPart.MAJOR]?.let {
            top = it
            percent = 97
            why.clear()
            why += "Sudah Anda tentukan untuk laporan serupa."
        }
        val rule = hits.filter { it.rule.major == top }.maxByOrNull { it.rule.weight }?.rule
        val alt = if (rule == null) hits.firstNotNullOfOrNull { h -> h.rule.alternatives.firstOrNull { it.major == top } } else null
        if (own[BkPart.MAJOR] == null && planned == null) (rule?.why ?: alt?.why)?.takeIf { it.isNotEmpty() }?.let { why += it }
        val same = near.filter { it.first.major == top }
        if (planned == null && own[BkPart.MAJOR] == null) when {
            usual == null -> why += "Belum ada kasus mirip di log."
            usual.key == top || same.size * 2 >= usual.value && same.isNotEmpty() -> why += "${same.size} dari ${near.size} kasus mirip di log memakai $top."
            usual.value >= 2 -> why += "Kasus mirip di log lebih sering memakai ${usual.key} (${usual.value} dari ${near.size})."
        }
        val confidence = when {
            planned != null || own[BkPart.MAJOR] != null -> BkConfidence.TINGGI
            percent >= HIGH || (percent >= AGREE && bestRule?.major == top) -> BkConfidence.TINGGI
            percent >= LOW -> BkConfidence.SEDANG
            else -> BkConfidence.RENDAH
        }
        val cause = rule ?: hits.firstOrNull { h -> h.rule.alternatives.any { it.major == top } }?.rule
        val part = partOf(main, top, cause)
        val sub = own[BkPart.SUB]?.takeIf { own[BkPart.MAJOR] == null || it in k.subsOf(top) } ?: planned?.first ?: subFor(top, part, rule, alt)
        val reason = own[BkPart.REASON] ?: planned?.let { PM } ?: reasonFor(top, part, cause)
        val code = codeOf(own[BkPart.CODE] ?: planned?.second ?: codeFor(top, text, waiting))
        val options = ranked.filter { it.first != top && it.second >= 0.04f && (planned == null) }.take(4).map { (m, s) ->
            val r = hits.filter { it.rule.major == m }.maxByOrNull { it.rule.weight }?.rule
            val x = hits.firstNotNullOfOrNull { h -> h.rule.alternatives.firstOrNull { it.major == m } }
            BkOption(m, subFor(m, partOf(main, m, r), r, x), (s * 100).roundToInt(), r?.why?.takeIf { it.isNotEmpty() } ?: x?.why)
        }
        return BkAdvice(top, sub, reason, code, confidence, min(percent, 99), why, same.take(3).map { it.first }, options, own.keys)
    }

    private fun codeOf(code: String): BkCode? = k.codes.firstOrNull { it.code == code }

    private fun codeFor(major: String, text: String, waiting: String?): String = when {
        major == "TYRE" -> "BT"
        major == PM -> if ("greas" in text) "B13" else if (SERVICE.containsMatchIn(text)) "B9" else if (MIDLIFE.containsMatchIn(text)) "B12" else "B11"
        major == "ACCIDENT" || ACCIDENT.containsMatchIn(text) -> "B2"
        WAIT_MECHANIC.containsMatchIn(text) -> "B6"
        WAIT_TOOL.containsMatchIn(text) -> "B5"
        waiting != null || WAIT_PART.containsMatchIn(text) -> "B1"
        else -> "B0"
    }

    private fun rank(scores: FloatArray): List<Pair<String, Float>> = labels.indices.sortedByDescending { scores[it] }.map { labels[it] to scores[it] }

    /** Membuang satu pilihan; peluang sisanya dihitung ulang. */
    private fun without(list: List<Pair<String, Float>>, major: String): List<Pair<String, Float>> {
        val rest = list.filter { it.first != major }.ifEmpty { return list }
        val sum = rest.sumOf { it.second.toDouble() }.toFloat()
        return if (sum <= 1e-6f) rest else rest.map { it.first to it.second / sum }
    }

    /** Bagian laporan yang membuat komponen itu dipilih: "stel rem" dari "lampu depan mati, stel rem, oil retarder low". */
    private fun partOf(main: String, major: String, rule: BkRule?): String {
        val items = itemsOf(main)
        if (items.size <= 1) return main
        items.firstOrNull { rule?.find(lower(it)) != null }?.let { return it }
        val c = labels.indexOf(major)
        return if (c < 0) main else items.maxBy { score(it, "", "")[c] }
    }

    private fun subFor(major: String, part: String, rule: BkRule?, alt: BkAlternative?): String {
        if (major == TOP) return fluidOf(part)
        val list = k.groupOf[major]?.let { k.subs[it] }.orEmpty()
        val fromRule = rule?.sub?.takeIf { it.isNotEmpty() } ?: alt?.sub?.takeIf { it.isNotEmpty() }
        // Komponen tanpa kelompok sendiri di ketentuan (VESSEL, TOP UP, …): aturan dulu, lalu nama yang disebut dari kelompok mana pun.
        if (list.isEmpty()) return fromRule ?: named(k.subs.values.flatten().distinct(), part) ?: "OTHER"
        // Sub Component yang disebut jelas di laporannya menang ("oil brake bocor" → OIL), kecuali yang sama dengan nama komponennya.
        return named(list.drop(1), part) ?: fromRule ?: list.first()
    }

    private fun fluidOf(part: String): String = lower(part).let { t ->
        if (Regex("oil|oli").containsMatchIn(t)) "OIL" else if (Regex("freon|refrigerant").containsMatchIn(t)) "FREON"
        else if (Regex("coolant|radiator").containsMatchIn(t)) "COOLANT" else if (Regex("fuel|solar").containsMatchIn(t)) "FUEL" else "OIL"
    }

    private fun named(list: List<String>, part: String): String? {
        val said = words(part).toSet()
        return list.filter { s -> words(s).let { w -> w.isNotEmpty() && w.all { it in said } } }.maxByOrNull { s -> words(s).size * 100 + s.length }
    }

    private fun reasonFor(major: String, part: String, rule: BkRule?): String {
        FIXED_REASON[major]?.let { return it }
        val t = lower(part)
        return k.reasonWords.mapNotNull { (re, r) -> re.find(t)?.let { it.range.first to r } }.minByOrNull { it.first }?.second
            ?: rule?.reason?.takeIf { it.isNotEmpty() } ?: "ABNORMAL"
    }

    /** Kasus di log yang problemnya paling mirip, yang paling mirip dulu. */
    fun nearest(text: String, limit: Int = 5): List<Pair<BkCase, Float>> {
        val q = vector(words(text))
        if (q.isEmpty()) return emptyList()
        return cases.mapNotNull { (c, v) ->
            var s = 0f
            for ((x, y) in q) s += y * (v[x] ?: 0f)
            if (s >= 0.45f) c to s else null
        }.sortedByDescending { it.second }.take(limit)
    }

    private fun vector(words: List<String>): Map<String, Float> {
        val out = HashMap<String, Float>()
        for (x in words) out[x] = (out[x] ?: 0f) + 1f
        var norm = 0f
        for (e in out.entries) {
            e.setValue(e.value * (index["w:" + e.key]?.let { idf[it] } ?: UNSEEN))
            norm += e.value * e.value
        }
        val n = sqrt(norm)
        if (n > 0) for (e in out.entries) e.setValue(e.value / n)
        return out
    }

    private fun words(s: String): List<String> = words(s, k.synonyms).filter { it.length > 1 && it !in STOP && !it.all { c -> c.isDigit() } }

    private fun score(problem: String, action: String, unitType: String): FloatArray {
        val f = features(k, problem, action, unitType)
        val ids = IntArray(f.size)
        val vals = FloatArray(f.size)
        var n = 0
        for (b in weigh(f, index, idf)) { ids[n] = b.first; vals[n++] = b.second }
        val out = FloatArray(labels.size)
        for (c in labels.indices) {
            var s = w[c * width + width - 1]
            for (i in 0 until n) s += w[c * width + ids[i]] * vals[i]
            out[c] = s
        }
        return softmax(out)
    }

    private class Hit(val rule: BkRule, val at: Int)

    companion object {
        const val HIGH = 85
        const val AGREE = 70
        const val LOW = 50
        private const val PM = "PREVENTIVE MAINTENANCE"
        private const val AC = "AIR CONDITIONING"
        private const val TOP = "TOP UP"
        private const val LESSON_WEIGHT = 3f
        private const val RULE_SHARE = 0.5f

        /** Bobot kata yang tidak pernah ada di log ("blong"): ringan, supaya kata lainnya tetap menemukan kasus yang mirip. */
        private const val UNSEEN = 2f

        private val SCHEDULED = mapOf(
            BdJob.GREASING to ("GREASING" to "B13"), BdJob.INSPEKSI to ("INSPECTION" to "B11"), BdJob.SERVICE to ("SERVICE" to "B9"),
            BdJob.MIDLIFE to ("MIDLIFE" to "B12"), BdJob.ROLLING_TYRE to ("ROLLING TYRE" to "B14"), BdJob.SCHEDULE to ("INSPECTION" to "B11")
        )
        private val FIXED_REASON = mapOf(PM to PM, TOP to "TOP UP / LOW LEVEL", "ACCIDENT" to "ACCIDENT")
        private val SERVICE = Regex("\\b(service|servis|periodical)\\b|\\bps ?\\d")
        private val PLANNED = Regex("greas|inspe[ck]|\\b(service|servis|schedule|sch|midlife|mid life|rolling|periodical)\\b|\\bps ?\\d")
        private val MIDLIFE = Regex("\\bmid ?life\\b")
        private val ACCIDENT = Regex("accident|insiden|incident|nabrak|tabrak|terguling")
        private val WAIT_PART = Regex("\\bw ?/ ?p\\b|\\bwp\\b|(waiting|wait|tunggu|menunggu|nunggu) (part|sparepart|barang)|part belum")
        private val WAIT_MECHANIC = Regex("(waiting|wait|tunggu|menunggu|nunggu) (mekanik|mechanic|man ?power|mp)\\b")
        private val WAIT_TOOL = Regex("(waiting|wait|tunggu|menunggu|nunggu) (tools?|alat|crane)\\b")
        private val TOP_UP = Regex("\\b(add|tambah|top ?up|isi)\\b.*\\b(oil|oli|freon|coolant|air radiator|grease|retarder|hyd)|\\b(oil|oli|coolant|freon|air radiator)\\b.*\\b(low|kurang|habis)\\b")
        private val ITEMS = Regex("\\s*[+;\\n]\\s*|\\s*,\\s*(?![^()]*\\))|\\s+&\\s+(?=(?:adjust|replace|add|check|cek|repair|top|ganti|stel|welding|clean))", RegexOption.IGNORE_CASE)
        private val STOP = setOf("di", "ke", "dan", "yang", "yg", "the", "and", "by", "of", "all", "pos", "no", "to", "dari", "untuk", "unit", "pada", "atau", "team")

        private fun lower(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(Regex("\\bbreak\\b"), "brake").replace(Regex("\\bstell\\b"), "stel")

        internal fun itemsOf(s: String): List<String> = s.split(ITEMS).map { it.trim(' ', '-', '•', '.', '*') }.filter { it.isNotEmpty() }

        internal fun words(s: String, synonyms: Map<String, String>): List<String> =
            lower(s).replace(Regex("[^a-z0-9/&]+"), " ").replace("work lamp", "worklamp").split(' ').filter { it.isNotEmpty() }.map { synonyms[it] ?: it }

        internal fun lessonKey(s: String): String = lower(s).replace(Regex("\\d+"), "0").replace(Regex("[^a-z0]+"), " ").trim()

        private fun hitsOf(k: BdKnowledge, problem: String, action: String): List<Hit> {
            val p = lower(problem)
            val a = lower(action)
            return k.rules.mapNotNull { r -> (r.find(p) ?: r.find(a)?.let { it + 1000 })?.let { Hit(r, it) } }
        }

        /** Ciri satu kasus: kata, potongan huruf (tahan salah ketik), kata tindakan, dan aturan yang cocok. */
        internal fun features(k: BdKnowledge, problem: String, action: String, unitType: String): Map<String, Float> {
            val f = HashMap<String, Float>()
            fun count(key: String) { f[key] = (f[key] ?: 0f) + 1f }
            val p = words(problem, k.synonyms)
            for (i in p.indices) {
                count("w:" + p[i])
                if (i > 0) count("w:" + p[i - 1] + " " + p[i])
                val s = " ${p[i]} "
                for (n in 3..5) {
                    if (s.length <= n) { count("c:$s"); break }
                    for (j in 0..s.length - n) count("c:" + s.substring(j, j + n))
                }
            }
            val a = words(action, k.synonyms)
            for (i in a.indices) {
                count("t:" + a[i])
                if (i > 0) count("t:" + a[i - 1] + " " + a[i])
            }
            val lp = lower(problem)
            val la = lower(action)
            var best: BkRule? = null
            var bestAt = 0
            var inProblem = false
            for (r in k.rules) {
                val x = r.find(lp)
                val y = r.find(la)
                if (x != null) f["r:p:" + r.id] = 1f
                if (y != null) f["r:a:" + r.id] = 1f
                val at = x ?: y ?: continue
                if (x != null && !inProblem) { inProblem = true; best = null }
                if (x == null && inProblem) continue
                if (best == null || r.weight > best.weight || (r.weight == best.weight && at < bestAt)) { best = r; bestAt = at }
            }
            best?.let { f["r:m:" + it.major] = 1f; f["r:i:" + it.id] = 1f }
            if (unitType.isNotEmpty()) f["r:u:$unitType"] = 1f
            return f
        }

        private val BLOCKS = mapOf('w' to 1f, 'c' to 0.8f, 't' to 0.6f)
        private const val RULE = 0.3f

        private class Term(val id: Int, val block: Char, var value: Float)

        /** TF-IDF per kelompok ciri, masing-masing dinormalkan lalu diberi bobot kelompoknya. */
        private fun weigh(f: Map<String, Float>, index: Map<String, Int>, idf: FloatArray): List<Pair<Int, Float>> {
            val terms = f.mapNotNull { (key, n) -> index[key]?.let { Term(it, key[0], if (key[0] == 'r') RULE else (1f + ln(n)) * idf[it]) } }
            for ((block, weight) in BLOCKS) {
                val own = terms.filter { it.block == block }
                val norm = sqrt(own.sumOf { (it.value * it.value).toDouble() }).toFloat()
                if (norm > 0) for (t in own) t.value *= weight / norm
            }
            return terms.map { it.id to it.value }
        }

        private fun softmax(s: FloatArray): FloatArray {
            val m = s.max()
            var sum = 0f
            val out = FloatArray(s.size) { exp(s[it] - m).also { v -> sum += v } }
            for (i in out.indices) out[i] /= sum
            return out
        }

        /** Melatih dari kasus log dan pilihan pengguna. Beberapa detik di HP; hasilnya selalu sama untuk masukan yang sama. */
        fun train(k: BdKnowledge, chosen: List<BkLesson> = emptyList(), epochs: Int = 12, seed: Long = 5): BdComponents {
            val lessons = k.decisions + chosen
            class Sample(val f: Map<String, Float>, val label: String, val weight: Float)
            val own = lessons.filter { it.part == BkPart.MAJOR && it.value in k.majors }
            val samples = k.cases.filter { it.major in k.majors }.map { Sample(features(k, it.problem, it.action, it.unit.substringBeforeLast('-')), it.major, 1f) } +
                own.map { Sample(features(k, it.problem, it.action, it.unitType), it.value, LESSON_WEIGHT) }
            val df = HashMap<String, Int>()
            for (s in samples) for (key in s.f.keys) df[key] = (df[key] ?: 0) + 1
            // Ciri yang hanya muncul sekali tidak membantu menebak laporan lain.
            val index = HashMap<String, Int>()
            for ((key, n) in df.entries.sortedBy { it.key }) if (n >= 2 || key[0] == 'r') index[key] = index.size
            val idf = FloatArray(index.size)
            for ((key, id) in index) idf[id] = ln((1f + samples.size) / (1f + df.getValue(key))) + 1f
            // Komponen yang belum pernah ada di log tetap bisa disarankan bila ada aturannya.
            val labels = (samples.map { it.label } + k.rules.map { it.major }.filter { it in k.majors }).distinct().sorted().ifEmpty { listOf(PM) }
            val width = index.size + 1
            val w = FloatArray(labels.size * width)
            val g = FloatArray(labels.size * width) { 1e-3f }
            val rows = samples.map { s -> weigh(s.f, index, idf).let { l -> Triple(IntArray(l.size) { l[it].first }, FloatArray(l.size) { l[it].second }, s) } }
            val target = labels.withIndex().associate { it.value to it.index }
            val order = rows.indices.toMutableList()
            val random = Random(seed)
            val scores = FloatArray(labels.size)
            val l2 = 1f / (C * max(rows.size, 1))
            for (epoch in 0 until epochs) {
                order.shuffle(random)
                for (i in order) {
                    val (ids, vals, s) = rows[i]
                    val y = target.getValue(s.label)
                    for (c in labels.indices) {
                        val at = c * width
                        var v = w[at + width - 1]
                        for (j in ids.indices) v += w[at + ids[j]] * vals[j]
                        scores[c] = v
                    }
                    val p = softmax(scores)
                    for (c in labels.indices) {
                        val d = ((if (c == y) 1f else 0f) - p[c]) * s.weight
                        if (d < 1e-4f && d > -1e-4f) continue
                        val at = c * width
                        for (j in ids.indices) {
                            val x = at + ids[j]
                            val grad = d * vals[j]
                            g[x] += grad * grad
                            val rate = RATE / sqrt(g[x])
                            w[x] = (w[x] + rate * grad) / (1f + rate * l2 * SHRINK)
                        }
                        val b = at + width - 1
                        g[b] += d * d
                        w[b] += RATE / sqrt(g[b]) * d * 0.3f
                    }
                }
            }
            return BdComponents(k, lessons, labels, index, idf, w)
        }

        private const val RATE = 0.35f
        private const val C = 5f
        private const val SHRINK = 30f
    }
}
