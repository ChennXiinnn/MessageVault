package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdTokenKind
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pengetahuan membalas: ratusan topik obrolan sehari-hari, cara memakai aplikasi, pekerjaan Base Control, dan pengetahuan bengkel, masing-masing dengan
 * contoh kalimat dan balasannya sendiri (`chat_ai/balasan.txt`). Kalimat pengguna dicocokkan dengan contoh yang paling mirip: kata yang jarang lebih
 * menentukan daripada kata yang umum, dan salah ketik satu dua huruf dimaafkan.
 */
object ChatBank {
    private const val RESOURCE = "/chat_ai/balasan.txt"

    /** Balasan yang disusun dari data, bukan kalimat tetap. */
    enum class Live { KERJAAN, KEADAAN, TERBARU, TERPARAH, PAMIT, KELUHAN, PAHAM, ULANGI, BISA_APA, SIAPA, SAPA, LUCU, JAM, TENTANG_SAYA, TANYA_NAMA, TEBAKAN, PANTUN, BAGIKAN }

    /** [needs] = kalimatnya harus memuat salah satu kata ini; kosong = tidak ada syaratnya. */
    class Topic(
        val name: String, val examples: List<String>, val replies: List<String>, val chips: List<String>, val live: Live?, val needs: Set<String> = emptySet(),
        /** Dipakai sebagai ganti [replies] bila model bahasa bawaannya ada. */
        val withBrain: List<String> = emptyList()
    ) {
        /** Hanya berlaku tepat sesudah topik ini dijawab; null = kapan saja. */
        val parent: String? = name.substringBefore('/').takeIf { '/' in name }
    }

    /** [score] 0 sampai 1: seberapa mirip dengan contoh terdekat. */
    class Hit(val topic: Topic, val score: Double)

    /** Praktis kalimat yang sama dengan salah satu contohnya. */
    const val STRONG = 0.86

    /** Cukup mirip untuk dijawab bila tidak ada maksud lain yang lebih jelas. */
    const val LIKELY = 0.62

    val topics: List<Topic> by lazy { parse(checkNotNull(ChatBank::class.java.getResourceAsStream(RESOURCE)) { "pengetahuan membalas tidak ada" }.use { it.readBytes().toString(Charsets.UTF_8) }) }
    private val index: Index<Topic> by lazy { Index(topics.flatMap { t -> t.examples.map { it to t } }) }

    /** Topik yang paling cocok. [after] = topik yang baru saja dijawab; lanjutannya didahulukan. Null bila tidak ada yang mirip. */
    fun find(text: ChatText, after: String? = null): Hit? {
        val ranked = index.rank(text).filter { (t, _) -> t.needs.isEmpty() || text.words.any { it in t.needs } }
        val next = if (after == null) null else ranked.filter { it.first.parent == after }.maxByOrNull { it.second }?.takeIf { it.second >= LIKELY }
        val best = next ?: ranked.filter { it.first.parent == null }.maxByOrNull { it.second } ?: return null
        return Hit(best.first, best.second)
    }

    fun topic(name: String): Topic? = topics.firstOrNull { it.name == name }

    internal fun parse(text: String): List<Topic> = text.lineSequence().filterNot { it.startsWith("#") }.joinToString("\n").split(Regex("\n\\s*\n")).mapNotNull { block ->
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val name = lines.firstOrNull() ?: return@mapNotNull null
        fun rows(mark: Char) = lines.drop(1).filter { it.first() == mark }.map { it.drop(1).trim() }
        fun cells(mark: Char) = rows(mark).flatMap { r -> r.split('|').map { it.trim() } }.filter { it.isNotEmpty() }
        val needs = cells('!').ifEmpty { if (name.startsWith("cara-")) HOW else emptyList() }
        Topic(name, cells('?'), rows('=').map { it.replace("\\n", "\n") }, cells('+'), rows('@').firstOrNull()?.let { Live.valueOf(it) }, needs.map { ChatWords.canonical(it) }.toSet(), rows('~'))
    }

    /** Contoh kalimat dan artinya, siap dicari yang paling mirip. Dipakai juga untuk balasan yang diajarkan pengguna. */
    internal class Index<T>(examples: List<Pair<String, T>>) {
        private class Row<T>(val vector: Map<String, Double>, val asks: Set<String>, val value: T)

        private val read = examples.map { (text, value) -> words(ChatWords.read(text)) to value }.filter { it.first.isNotEmpty() }
        private val count = HashMap<String, Int>().apply { for ((ws, _) in read) for (w in features(ws).keys) merge(w, 1, Int::plus) }
        private val vocabulary = read.flatMapTo(HashSet()) { it.first }
        private val rows = read.map { (ws, value) -> Row(vector(ws), ws.filterTo(HashSet()) { it in ASKING }, value) }
        private val byFeature = HashMap<String, MutableList<Int>>().apply { rows.forEachIndexed { i, r -> r.vector.keys.forEach { getOrPut(it) { ArrayList() } += i } } }

        /** Nilai terbaik tiap arti; yang tidak punya satu kata pun yang sama tidak ikut. */
        fun rank(text: ChatText): List<Pair<T, Double>> {
            val query = words(text).map(::corrected)
            if (query.isEmpty()) return emptyList()
            val v = vector(query)
            val sums = HashMap<Int, Double>()
            for ((f, x) in v) byFeature[f]?.forEach { i -> sums.merge(i, x * rows[i].vector.getValue(f), Double::plus) }
            val best = LinkedHashMap<T, Double>()
            // "seberapa pintar kamu" bukan "kamu pintar": kata tanyanya harus sama.
            val asks = query.filterTo(HashSet()) { it in ASKING }
            for ((i, s) in sums) best.merge(rows[i].value, rows[i].let { r -> s * PENALTY.pow(asks.count { it !in r.asks }) * LESS.pow(r.asks.count { it !in asks }) }, ::maxOf)
            return best.entries.map { it.key to it.value }.sortedByDescending { it.second }
        }

        /** "mokan" → "makan": hanya kata yang tidak dikenal, dan hanya bila bedanya kecil. */
        private fun corrected(w: String): String {
            if (w in vocabulary || w.length < 5 || w.startsWith("#") || ChatWords.known(w)) return w
            val limit = if (w.length >= 8) 2 else 1
            return vocabulary.filter { kotlin.math.abs(it.length - w.length) <= limit && it.first() == w.first() }.map { it to BdKnowledge.distance(it, w) }.filter { it.second <= limit }.minByOrNull { it.second }?.first ?: w
        }

        private fun vector(ws: List<String>): Map<String, Double> {
            val raw = features(ws).mapValues { (f, x) -> x * (ln((read.size + 1.0) / ((count[f] ?: 0) + 0.5)) + 0.3).coerceAtLeast(0.1) }
            val norm = sqrt(raw.values.sumOf { it * it })
            return raw.mapValues { it.value / norm }
        }

        private fun features(ws: List<String>): Map<String, Double> {
            val out = HashMap<String, Double>()
            for (w in ws) {
                out[w] = 1.0
                if (!w.startsWith("#")) out.merge("~" + ChatWords.stem(w), 0.5, ::maxOf)
            }
            for (i in 0 until ws.size - 1) out["${ws[i]} ${ws[i + 1]}"] = 0.45
            return out
        }

        private fun words(t: ChatText): List<String> {
            val all = t.tokens.flatMap { x -> if (x.isWord) owned(x.text) else if (x.kind == BdTokenKind.LINE || x.kind == BdTokenKind.MARK) emptyList() else listOf(x.key) }
            return all.filter { it !in LIGHT }.ifEmpty { all }
        }

        /** "namamu" → "nama kamu", "maksudku" → "maksud saya": siapa yang dimaksud menentukan artinya. */
        private fun owned(word: String): List<String> {
            val who = if (word.endsWith("mu")) "kamu" else if (word.endsWith("ku")) "saya" else null
            if (who == null || word.length < 6 || word in WHOLE) return listOf(ChatWords.canonical(word))
            return listOf(ChatWords.canonical(word.dropLast(2)), who)
        }
    }

    private const val PENALTY = 0.72
    private const val LESS = 0.86
    private val ASKING = setOf("siapa", "berapa", "seberapa", "kapan", "dimana", "kenapa", "bagaimana", "mana", "kemana")

    /** Berakhiran "mu" atau "ku", tetapi bukan milik siapa pun. */
    private val WHOLE = setOf("bertemu", "ketemu", "melaku", "berlaku", "laku", "perilaku", "sesuku", "membeku", "waktuku")
    private val HOW = listOf("cara", "caranya", "bagaimana", "dimana", "mana", "lupa", "kenapa", "gimana", "kalau")

    /** Kata sapaan dan penegas yang tidak mengubah maksud kalimat. */
    private val LIGHT = setOf("dong", "pak", "sih", "nih", "tuh", "deh", "bos", "kah", "nya", "lah", "kok", "bang", "mas", "bu", "min", "asisten", "coba", "tolong", "sekali", "juga", "iya", "kan", "loh", "lho", "yuk", "bro", "gan", "om", "banget", "sangat")
}
