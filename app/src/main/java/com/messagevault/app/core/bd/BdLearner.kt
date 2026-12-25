package com.messagevault.app.core.bd

import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Satu jawaban pengguna tentang sebuah pesan: laporan atau bukan, dan jenisnya bila disebut. */
class BdExample(val text: String, val report: Boolean, val intent: BdIntent? = null, val at: Long = 0)

/** Satu isian yang dibetulkan pengguna. */
class BdFieldExample(val text: String, val part: BdPart, val value: String, val at: Long = 0)

/** Rapor satu kali belajar. */
data class BdTraining(
    /** Null bila hasilnya tidak dipakai. */
    val skill: BdSkill?,
    val accepted: Boolean,
    /** Contoh pengguna yang dinilai benar: tanpa belajar, dan sesudah belajar (dinilai pada contoh yang tidak ikut dilatih). */
    val own: Int, val ownBefore: Int, val ownAfter: Int,
    /** Soal ujian bawaan: tanpa belajar dan sesudah belajar. */
    val exam: Int, val examBefore: Int, val examAfter: Int,
    /** Contoh isian (problem, lokasi, …) yang terbaca benar. */
    val fields: Int = 0, val fieldsBefore: Int = 0, val fieldsAfter: Int = 0,
    val note: String
)

/**
 * Belajar di HP: melatih penyesuaian kecil ([BdSkill]) di atas model bawaan dari jawaban pengguna. Dijalankan beberapa detik sesudah ada yang
 * dibetulkan, dan sekali lagi tiap malam.
 *
 * Supaya tidak salah belajar, tiap hasil diuji dulu: pada contoh pengguna yang tidak ikut dilatih, dan pada soal ujian
 * bawaan. Bila hasil ujian turun, kemampuan barunya dibuang dan yang lama tetap dipakai.
 */
object BdLearner {
    /**
     * Contoh paling sedikit sebelum penilaian laporan atau bukan ikut dilatih. Sebelum itu koreksinya tetap dipakai lewat pesan yang mirip.
     * Isian yang dibetulkan dipelajari sejak yang pertama.
     */
    const val MIN_EXAMPLES = 5

    /** Sesudah belajar, paling banyak sekian bagian kata di kalimat lain yang perannya boleh berubah. */
    private const val DRIFT = 0.01
    private const val MAX_EXAMPLES = 400
    private const val ANCHORS = 120
    private const val FOLDS = 5
    private const val EPOCHS = 24
    private const val LIMIT = 5f

    private class Item(val ids: IntArray, val base: FloatArray, val allowed: BooleanArray?, val weight: Float)

    private class Question(val report: Boolean, val text: String)

    private val exam: List<Question> by lazy { load("/bd_ai/ujian.tsv").map { Question(it[0] == "1", it[1]) } }
    private val replay: List<String> by lazy { load("/bd_ai/latihan.tsv").map { it.last() } }

    private fun load(name: String): List<List<String>> =
        BdLearner::class.java.getResourceAsStream(name)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            .lineSequence().filter { it.isNotBlank() && !it.startsWith("# ") }.map { l -> l.split('\t').map { it.replace("\\n", "\n") } }.toList()

    val examSize: Int get() = exam.size

    fun train(
        examples: List<BdExample>, fields: List<BdFieldExample> = emptyList(), prefixes: Collection<String> = emptyList(), seed: Long = 7
    ): BdTraining {
        val own = examples.sortedByDescending { it.at }.distinctBy { BdFilter.matchKey(it.text) }.filter { BdFilter.matchKey(it.text).isNotEmpty() }.take(MAX_EXAMPLES)
        val sheets = fields.sortedByDescending { it.at }.take(MAX_EXAMPLES)
        val examBase = examScore(null)
        fun result(accepted: Boolean, skill: BdSkill?, before: Int, after: Int, examAfter: Int, fb: Int, fa: Int, note: String) = BdTraining(
            skill.takeIf { accepted }, accepted, own.size, before, after, exam.size, examBase, examAfter, sheets.size, fb, fa, note
        )
        if (!BdBrain.available) return result(false, null, 0, 0, examBase, 0, 0, "Model AI tidak terbaca di HP ini.")
        if (own.size < MIN_EXAMPLES && sheets.isEmpty()) {
            return result(false, null, 0, 0, examBase, 0, 0, "Baru ${own.size} contoh. Untuk pesan yang mirip sudah berlaku; belajar yang lebih luas dimulai sesudah $MIN_EXAMPLES contoh.")
        }

        val replayItems = if (own.size < MIN_EXAMPLES) emptyList() else replay.map { item(it, null, null, 0.25f, prefixes) }
        val before = own.count { right(it, null, prefixes) }
        val fieldsBefore = sheets.count { rightField(it, null, prefixes) }
        var note = ""
        // Dari yang paling kuat; bila merusak soal ujian, dicoba lagi dengan langkah lebih kecil.
        for (strength in listOf(1f, 0.5f, 0.25f)) {
            val intent = if (own.size < MIN_EXAMPLES) emptyMap() else fit(own.map { item(it.text, it.report, it.intent, weightOf(it, own), prefixes) } + replayItems, strength, seed)
            val tags = if (sheets.isEmpty()) emptyMap() else fitTags(sheets, prefixes, strength, seed)
            val skill = BdSkill(intent, tags)
            val examAfter = examScore(skill)
            val after = if (intent.isEmpty()) before else crossCheck(own, replayItems, prefixes, strength, seed)
            // Contohnya baru satu dua: dinilai pada contohnya sendiri, dan pada kalimat lain yang tidak boleh berubah.
            val fieldsAfter = if (tags.isEmpty()) fieldsBefore else if (sheets.size < MIN_EXAMPLES) sheets.count { rightField(it, skill, prefixes) } else crossCheckFields(sheets, prefixes, strength, seed)
            val examOk = examAfter >= examBase - 1
            val steady = tags.isEmpty() || drift(skill) <= DRIFT
            if (examOk && steady && after >= before && fieldsAfter >= fieldsBefore) {
                return result(true, skill, before, after, examAfter, fieldsBefore, fieldsAfter, "Lulus ujian dan langsung dipakai.")
            }
            note = when {
                !examOk -> "Hasil belajar menurunkan nilai ujian ($examBase → $examAfter dari ${exam.size}), jadi tidak dipakai."
                !steady -> "Hasil belajar mengubah bacaan pesan lain, jadi tidak dipakai."
                else -> "Hasil belajar belum lebih baik dari sebelumnya, jadi tidak dipakai."
            }
        }
        return result(false, null, before, before, examBase, fieldsBefore, fieldsBefore, note)
    }

    /** Jawaban terbaru sedikit lebih berat, karena kebiasaan menulis di grup bisa berubah. */
    private fun weightOf(e: BdExample, all: List<BdExample>): Float {
        val i = all.indexOf(e)
        return 1.5f - 0.75f * i / max(all.size, 1)
    }

    // ------------------------------------------------------------------ maksud pesan

    private fun item(text: String, report: Boolean?, intent: BdIntent?, weight: Float, prefixes: Collection<String>): Item {
        val ids = BdFeatures.features(BdFeatures.prepare(text, prefixes))
        val base = BdBrain.base(ids) ?: FloatArray(BdIntent.entries.size) { 1f / BdIntent.entries.size }
        val allowed = if (report == null) null else BooleanArray(base.size) { c ->
            val x = BdIntent.entries[c]
            if (intent != null) x == intent else x.isReport == report
        }
        return Item(ids, base, allowed, weight)
    }

    /**
     * Regresi softmax di atas pendapat model bawaan. Contoh pengguna mendorong peluang ke jawaban yang benar; kalimat latihan
     * bawaan ([Item.allowed] null) menahan supaya pendapat lama tentang pesan lain tidak ikut bergeser.
     */
    private fun fit(items: List<Item>, strength: Float, seed: Long): Map<Int, FloatArray> {
        val classes = BdIntent.entries.size
        val rows = HashMap<Int, FloatArray>()
        val trained = items.filter { it.allowed != null }.flatMap { it.ids.asIterable() }.toSet()
        val order = items.indices.toMutableList()
        val random = Random(seed)
        for (epoch in 0 until EPOCHS) {
            order.shuffle(random)
            val rate = strength * 1.6f / (1f + epoch * 0.15f)
            for (k in order) {
                val it = items[k]
                val p = BdBrain.adjust(it.base, it.ids, rows)
                val target = FloatArray(classes)
                if (it.allowed == null) it.base.copyInto(target) else {
                    var sum = 0f
                    for (c in 0 until classes) if (it.allowed[c]) sum += p[c]
                    for (c in 0 until classes) if (it.allowed[c]) target[c] = if (sum > 1e-6f) p[c] / sum else 1f / it.allowed.count { a -> a }
                }
                val f = 1f / sqrt(max(it.ids.size, 1).toFloat())
                val step = FloatArray(classes) { c -> rate * it.weight * (target[c] - p[c]) * f }
                if (step.all { s -> kotlin.math.abs(s) < 1e-4f }) continue
                // Hanya ciri yang muncul di contoh pengguna yang disesuaikan; selebihnya tetap milik model bawaan.
                for (id in it.ids) if (id in trained) {
                    val row = rows.getOrPut(id) { FloatArray(classes) }
                    for (c in 0 until classes) row[c] = ((row[c] * 0.9995f) + step[c]).coerceIn(-LIMIT, LIMIT)
                }
            }
        }
        return rows.filterValues { r -> r.any { kotlin.math.abs(it) > 0.01f } }
    }

    private fun verdict(text: String, skill: BdSkill?, prefixes: Collection<String>): BdResult =
        BdFilter.classify(BdInput(text, 1_766_500_000_000L, extraUnitPrefixes = prefixes, skill = skill, explain = false))

    private fun right(e: BdExample, skill: BdSkill?, prefixes: Collection<String>): Boolean {
        val r = verdict(e.text, skill, prefixes)
        if (!e.report) return r.verdict == BdVerdict.OBROLAN
        return r.verdict == BdVerdict.LAPORAN || (r.verdict == BdVerdict.CEK && r.units.isEmpty())
    }

    private fun crossCheck(own: List<BdExample>, replay: List<Item>, prefixes: Collection<String>, strength: Float, seed: Long): Int {
        val folds = min(FOLDS, own.size)
        var right = 0
        for (f in 0 until folds) {
            val train = own.filterIndexed { i, _ -> i % folds != f }.map { item(it.text, it.report, it.intent, weightOf(it, own), prefixes) }
            val skill = BdSkill(fit(train + replay, strength, seed + f), emptyMap())
            right += own.filterIndexed { i, _ -> i % folds == f }.count { right(it, skill, prefixes) }
        }
        return right
    }

    private fun examScore(skill: BdSkill?): Int = exam.count { q ->
        val v = verdict(q.text, skill, emptyList()).verdict
        if (q.report) v != BdVerdict.OBROLAN else v != BdVerdict.LAPORAN
    }

    // ------------------------------------------------------------------ isian

    private fun tagOf(part: BdPart): BdTag? = when (part) {
        BdPart.PROBLEM -> BdTag.PROBLEM
        BdPart.TINDAKAN -> BdTag.TINDAKAN
        BdPart.LOKASI -> BdTag.LOKASI
        BdPart.MEKANIK -> BdTag.MEKANIK
        BdPart.TUNGGU -> BdTag.TUNGGU
        BdPart.OPERATOR, BdPart.PENGAWAS -> BdTag.ORANG
        else -> null
    }

    /** Isian ini bisa dipakai belajar: perannya dikenal dan nilainya memang kutipan dari pesannya. */
    fun canTeach(text: String, part: BdPart, value: String): Boolean =
        tagOf(part) != null && value.isNotBlank() && spanOf(BdText.of(text), BdTokens.split(BdText.of(text)), value) != null

    private fun spanOf(bd: BdText, tokens: List<BdToken>, value: String): IntRange? {
        val want = BdTokens.split(BdText.of(value)).filter { it.kind != BdTokenKind.LINE && it.kind != BdTokenKind.MARK }.map { it.text }
        if (want.isEmpty()) return null
        val real = tokens.indices.filter { tokens[it].kind != BdTokenKind.LINE && tokens[it].kind != BdTokenKind.MARK }
        for (s in 0..real.size - want.size) if (want.indices.all { tokens[real[s + it]].text == want[it] }) return real[s]..real[s + want.size - 1]
        return null
    }

    private class Sentence(val tokens: List<BdToken>, val features: Array<IntArray>, val allowed: (Int, Int) -> Boolean, val weight: Float)

    private fun sentence(e: BdFieldExample, prefixes: Collection<String>): Sentence? {
        val tag = tagOf(e.part)?.ordinal ?: return null
        val bd = BdText.of(e.text)
        val tokens = BdTokens.split(bd, prefixes)
        val span = spanOf(bd, tokens, e.value) ?: return null
        val guess = BdTagger.tag(tokens)?.tags ?: return null
        return Sentence(tokens, BdTagger.features(tokens), { i, y ->
            when {
                i in span -> y == tag || tokens[i].kind == BdTokenKind.MARK
                guess[i].ordinal == tag -> y != tag
                else -> y == guess[i].ordinal
            }
        }, 1f)
    }

    private fun fitTags(fields: List<BdFieldExample>, prefixes: Collection<String>, strength: Float, seed: Long): Map<Int, FloatArray> {
        val n = BdTagger.TAGS
        val own = fields.mapNotNull { sentence(it, prefixes) }
        val trained = own.flatMap { s -> s.features.flatMap { it.asIterable() } }.toSet()
        val anchors = replay.take(ANCHORS).mapNotNull { text ->
            val tokens = BdTokens.split(BdText.of(text))
            val guess = BdTagger.tag(tokens)?.tags ?: return@mapNotNull null
            Sentence(tokens, BdTagger.features(tokens), { i, y -> y == guess[i].ordinal }, 0.3f)
        }
        val rows = HashMap<Int, FloatArray>()
        val all = (own + anchors).toMutableList()
        val random = Random(seed)
        for (epoch in 0 until EPOCHS) {
            all.shuffle(random)
            val rate = strength * 0.25f / (1f + epoch * 0.15f)
            for (s in all) {
                val size = s.tokens.size
                if (size == 0) continue
                val score = BdTagger.scores(s.features, BdSkill(emptyMap(), rows)) ?: return emptyMap()
                val p = BdTagger.marginals(score, size) ?: continue
                val t = BdTagger.marginals(score, size, s.allowed) ?: continue
                for (i in 0 until size) for (id in s.features[i]) if (id in trained) {
                    val row = rows.getOrPut(id) { FloatArray(n) }
                    for (y in 0 until n) row[y] = (row[y] * 0.9995f + rate * s.weight * (t[i * n + y] - p[i * n + y])).coerceIn(-LIMIT, LIMIT)
                }
            }
        }
        return rows.filterValues { r -> r.any { kotlin.math.abs(it) > 0.01f } }
    }

    /** Kalimat lain yang tidak ikut dilatih, untuk memastikan bacaannya tidak ikut berubah. */
    private val others: List<Pair<List<BdToken>, Array<BdTag>>> by lazy {
        replay.drop(ANCHORS).take(160).mapNotNull { text -> BdTokens.split(BdText.of(text)).let { t -> BdTagger.tag(t)?.let { t to it.tags } } }
    }

    /** Bagian kata di kalimat lain yang perannya berubah karena [skill]. */
    private fun drift(skill: BdSkill): Double {
        var words = 0
        var changed = 0
        for ((tokens, was) in others) {
            val now = BdTagger.tag(tokens, skill)?.tags ?: continue
            words += tokens.size
            changed += tokens.indices.count { now[it] != was[it] }
        }
        return if (words == 0) 0.0 else changed.toDouble() / words
    }

    private fun rightField(e: BdFieldExample, skill: BdSkill?, prefixes: Collection<String>): Boolean {
        val tag = tagOf(e.part) ?: return false
        val bd = BdText.of(e.text)
        val tokens = BdTokens.split(bd, prefixes)
        val span = spanOf(bd, tokens, e.value) ?: return false
        val tags = BdTagger.tag(tokens, skill)?.tags ?: return false
        return tokens.indices.all { i -> tokens[i].kind == BdTokenKind.MARK || tokens[i].kind == BdTokenKind.LINE || (tags[i] == tag) == (i in span) }
    }

    private fun crossCheckFields(fields: List<BdFieldExample>, prefixes: Collection<String>, strength: Float, seed: Long): Int {
        val folds = min(FOLDS, fields.size)
        var right = 0
        for (f in 0 until folds) {
            val skill = BdSkill(emptyMap(), fitTags(fields.filterIndexed { i, _ -> i % folds != f }, prefixes, strength, seed + f))
            right += fields.filterIndexed { i, _ -> i % folds == f }.count { rightField(it, skill, prefixes) }
        }
        return right
    }
}

/** Tingkat kemampuan asisten, dihitung dari keputusan yang benar-benar sudah diperiksa pengguna. */
enum class BdLevel(val label: String, val needed: Int, val accuracy: Int) {
    BARU("Baru mulai", 0, 0),
    BELAJAR("Sedang belajar", 20, 0),
    TERAMPIL("Terampil", 40, 90),
    MAHIR("Mahir", 80, 95),
    AHLI("Ahli", 150, 98);

    companion object {
        /** [right] dari [checked] keputusan benar. */
        fun of(checked: Int, right: Int): BdLevel {
            val percent = if (checked == 0) 0.0 else right * 100.0 / checked
            return entries.last { checked >= it.needed && percent >= it.accuracy }
        }

        fun percent(checked: Int, right: Int): Int? = if (checked == 0) null else (right * 100.0 / checked).let { if (right < checked) min(it.roundToInt(), 99) else 100 }

        /** Yang masih kurang untuk naik satu tingkat; null bila sudah Ahli. */
        fun next(checked: Int, right: Int): Pair<BdLevel, String>? {
            val level = of(checked, right)
            val next = entries.getOrNull(level.ordinal + 1) ?: return null
            val lack = next.needed - checked
            val percent = percent(checked, right) ?: 0
            return next to when {
                lack > 0 -> "$lack laporan lagi yang Anda periksa" + if (percent < next.accuracy) ", dengan ketepatan ${next.accuracy}%" else ""
                else -> "ketepatan ${next.accuracy}% (sekarang $percent%)"
            }
        }
    }
}
