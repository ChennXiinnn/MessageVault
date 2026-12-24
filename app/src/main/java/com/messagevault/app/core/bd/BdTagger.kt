package com.messagevault.app.core.bd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln

/** Peran satu kata di kalimat laporan. */
enum class BdTag { LAIN, PROBLEM, TINDAKAN, LOKASI, MEKANIK, TUNGGU, ORANG }

/**
 * AI pembaca isian: menandai kata mana yang problem, tindakan, lokasi, mekanik, part yang ditunggu, dan operator/pengawas
 * pada kalimat bebas ("DT 901 ready 10.40 ganti relay retarder mp dedi, yoga"). Model kecil (rantai CRF) yang berjalan di HP, dilatih dari
 * kalimat buatan di tools/bd-ai, dan bisa disetel ulang dari koreksi pengguna lewat [BdSkill].
 */
object BdTagger {
    const val DIM = 1 shl 15
    val TAGS: Int = BdTag.entries.size
    private const val RESOURCE = "/bd_ai/isian.bin"

    private class Model(val scale: Float, val w: ByteArray, val trans: FloatArray, val start: FloatArray)

    private val model: Model? by lazy { runCatching { load() }.getOrNull() }
    val available: Boolean get() = model != null

    private fun load(): Model {
        val bytes = checkNotNull(BdTagger::class.java.getResourceAsStream(RESOURCE)) { "model pembaca isian tidak ada" }.use { it.readBytes() }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        check(ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII) == "BDIS" && b.int == 1) { "format model tidak dikenal" }
        check(b.int == DIM && b.int == TAGS) { "model tidak cocok dengan aplikasi" }
        val scale = b.float
        val trans = FloatArray(TAGS * TAGS) { b.float }
        val start = FloatArray(TAGS) { b.float }
        val w = ByteArray(DIM * TAGS).also { b.get(it) }
        check(!b.hasRemaining())
        return Model(scale, w, trans, start)
    }

    /** Hasil penandaan: peran tiap kata dan keyakinannya (0–1). */
    class Tagged(val tokens: List<BdToken>, val tags: Array<BdTag>, val confidence: FloatArray)

    private val CUES = setOf(
        "di", "posisi", "lokasi", "ke", "mp", "mekanik", "oleh", "by", "operator", "driver", "pengawas", "gl", "part", "menunggu", "w/p", "selesai", "ready", "rfu", "done",
        "bd", "problem", "keluhan", "temuan", "lanjut", "continue", "tindakan", "action", "masih", "sudah", "tolong", "perlu", "minta", "karena", "hasil", "sementara", "sedang", "proses"
    )
    private val STATUS = mapOf(
        "rfu" to "rfu", "ready" to "rfu", "selesai" to "rfu", "done" to "rfu", "finish" to "rfu", "beres" to "rfu", "normal" to "rfu", "continue" to "cont", "lanjut" to "cont",
        "proses" to "cont", "menunggu" to "cont", "w/p" to "cont", "pending" to "cont", "bd" to "bd", "rusak" to "bd", "running" to "run"
    )

    /** Nomor ciri tiap kata. Fungsi yang sama dipakai saat melatih (tools/bd-ai) dan di HP. */
    fun features(tokens: List<BdToken>): Array<IntArray> {
        val n = tokens.size
        val status = tokens.firstNotNullOfOrNull { STATUS[it.key] } ?: "-"
        val hasUnit = tokens.any { it.kind == BdTokenKind.UNIT }
        fun key(i: Int) = if (i < 0) "<s>" else if (i >= n) "</s>" else tokens[i].key
        fun group(i: Int): String = if (i !in 0 until n) "-" else tokens[i].groups.firstOrNull()?.name ?: if (tokens[i].isWord) (if (BdLexicon.isKnown(tokens[i].key)) "kata" else "asing") else tokens[i].key
        var cue = "-"
        var cueAt = 0
        var lineStart = 0
        var units = 0
        return Array(n) { i ->
            val t = tokens[i]
            if (t.kind == BdTokenKind.LINE) {
                cue = "-"
                lineStart = i + 1
            }
            val out = IntArray(40)
            var size = 0
            fun f(s: String) {
                if (size < out.size) out[size++] = hash(s)
            }
            f("0:" + key(i)); f("-1:" + key(i - 1)); f("+1:" + key(i + 1)); f("-2:" + key(i - 2)); f("+2:" + key(i + 2))
            f("a:" + key(i - 1) + " " + key(i)); f("b:" + key(i) + " " + key(i + 1))
            f("g0:" + group(i)); f("g-:" + group(i - 1)); f("g+:" + group(i + 1)); f("g--:" + group(i - 2)); f("g++:" + group(i + 2))
            f("ga:" + group(i - 1) + ">" + group(i)); f("gb:" + group(i) + ">" + group(i + 1)); f("gc:" + group(i - 1) + ">" + group(i) + ">" + group(i + 1))
            f("ka:" + key(i - 1) + ">" + group(i)); f("kb:" + group(i) + ">" + key(i + 1))
            for (g in t.groups.drop(1).take(3)) f("g0:" + g.name)
            f("c:$cue"); f("cg:" + cue + ">" + group(i)); f("cd:" + cue + ":" + minOf(i - cueAt, 4))
            f("s:" + status + ">" + group(i)); f("p:" + minOf(i - lineStart, 3) + ">" + group(i))
            f("u:" + (if (!hasUnit) "x" else minOf(units, 2).toString()) + ">" + group(i))
            if (t.isWord && !BdLexicon.isKnown(t.key)) {
                f("oov")
                f("p3:" + t.text.take(3)); f("s3:" + t.text.takeLast(3))
                f("len:" + minOf(t.text.length, 8))
            }
            if (t.isWord && t.key in CUES) {
                cue = t.key
                cueAt = i
            }
            if (t.kind == BdTokenKind.UNIT) {
                units++
                cue = "#u"
                cueAt = i
            }
            if (t.kind == BdTokenKind.TIME) {
                cue = "#j"
                cueAt = i
            }
            out.copyOf(size).also { it.sort() }
        }
    }

    private fun hash(s: String): Int {
        var h = -0x7ee3623b
        for (c in s) {
            h = h xor c.code
            h *= 0x01000193
        }
        h = h xor (h ushr 15)
        return h and (DIM - 1)
    }

    /** Skor tiap kata × peran menurut model dasar ditambah hasil belajar di HP ini. */
    fun scores(features: Array<IntArray>, skill: BdSkill?): FloatArray? {
        val m = model ?: return null
        val out = FloatArray(features.size * TAGS)
        for (i in features.indices) {
            for (id in features[i]) {
                var at = id * TAGS
                for (y in 0 until TAGS) out[i * TAGS + y] += m.w[at++] * m.scale
                skill?.tagRow(id)?.let { row -> for (y in 0 until TAGS) out[i * TAGS + y] += row[y] }
            }
        }
        return out
    }

    fun transition(from: Int, to: Int): Float = model?.trans?.get(from * TAGS + to) ?: 0f
    fun startScore(tag: Int): Float = model?.start?.get(tag) ?: 0f

    fun tag(tokens: List<BdToken>, skill: BdSkill? = null): Tagged? {
        if (tokens.isEmpty()) return Tagged(tokens, emptyArray(), FloatArray(0))
        val score = scores(features(tokens), skill) ?: return null
        val marginal = marginals(score, tokens.size) ?: return null
        // Jalur terbaik (Viterbi).
        val n = tokens.size
        val best = FloatArray(n * TAGS)
        val from = IntArray(n * TAGS)
        for (y in 0 until TAGS) best[y] = startScore(y) + score[y]
        for (i in 1 until n) for (y in 0 until TAGS) {
            var top = Float.NEGATIVE_INFINITY
            var arg = 0
            for (p in 0 until TAGS) {
                val v = best[(i - 1) * TAGS + p] + transition(p, y)
                if (v > top) {
                    top = v
                    arg = p
                }
            }
            best[i * TAGS + y] = top + score[i * TAGS + y]
            from[i * TAGS + y] = arg
        }
        val path = IntArray(n)
        path[n - 1] = (0 until TAGS).maxBy { best[(n - 1) * TAGS + it] }
        for (i in n - 1 downTo 1) path[i - 1] = from[i * TAGS + path[i]]
        return Tagged(tokens, Array(n) { BdTag.entries[path[it]] }, FloatArray(n) { marginal[it * TAGS + path[it]] })
    }

    /** Peluang tiap peran per kata (maju–mundur). [allowed] membatasi peran yang boleh, dipakai saat belajar. */
    fun marginals(score: FloatArray, n: Int, allowed: ((Int, Int) -> Boolean)? = null, transitions: DoubleArray? = null): FloatArray? {
        if (n == 0) return FloatArray(0)
        val no = Double.NEGATIVE_INFINITY
        fun s(i: Int, y: Int): Double = if (allowed != null && !allowed(i, y)) no else score[i * TAGS + y].toDouble()
        val fw = DoubleArray(n * TAGS)
        val bw = DoubleArray(n * TAGS)
        for (y in 0 until TAGS) fw[y] = startScore(y) + s(0, y)
        val tmp = DoubleArray(TAGS)
        for (i in 1 until n) for (y in 0 until TAGS) {
            for (p in 0 until TAGS) tmp[p] = fw[(i - 1) * TAGS + p] + transition(p, y)
            fw[i * TAGS + y] = logSum(tmp) + s(i, y)
        }
        for (i in n - 2 downTo 0) for (y in 0 until TAGS) {
            for (q in 0 until TAGS) tmp[q] = transition(y, q) + s(i + 1, q) + bw[(i + 1) * TAGS + q]
            bw[i * TAGS + y] = logSum(tmp)
        }
        for (y in 0 until TAGS) tmp[y] = fw[(n - 1) * TAGS + y]
        val z = logSum(tmp)
        if (z.isNaN() || z == no) return null
        transitions?.let { out ->
            for (i in 1 until n) for (p in 0 until TAGS) for (y in 0 until TAGS) {
                out[p * TAGS + y] += exp(fw[(i - 1) * TAGS + p] + transition(p, y) + s(i, y) + bw[i * TAGS + y] - z)
            }
        }
        return FloatArray(n * TAGS) { exp(fw[it] + bw[it] - z).toFloat() }
    }

    private fun logSum(xs: DoubleArray): Double {
        val m = xs.max()
        if (m == Double.NEGATIVE_INFINITY) return m
        var s = 0.0
        for (x in xs) s += exp(x - m)
        return m + ln(s)
    }
}
