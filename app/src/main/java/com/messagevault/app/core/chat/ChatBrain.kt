package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdLexicon
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tanh

/** Tebakan maksud satu kalimat, yang paling mungkin dulu. */
class ChatGuess(val ranked: List<Pair<ChatIntent, Float>>) {
    val best: ChatIntent get() = ranked.first().first
    val share: Float get() = ranked.first().second
    operator fun get(intent: ChatIntent): Float = ranked.firstOrNull { it.first == intent }?.second ?: 0f
}

/** Ciri kalimat untuk [ChatBrain]. Kode yang sama dipakai saat modelnya dilatih (tools/obrolan), jadi hasilnya selalu sama. */
object ChatFeatures {
    const val DIM = 1 shl 15
    private const val MAX = 60

    fun of(text: ChatText): IntArray {
        val out = HashSet<Int>()
        fun f(s: String) { out += hash(s) }
        val words = text.words.filter { it != "#nl" }.take(MAX)
        val seq = ArrayList<String>(words.size + 2).apply { add("<s>"); addAll(words); add("</s>") }
        for (w in words) {
            f("w:$w")
            if (w.startsWith("#") || w.length < 2) continue
            f("r:" + ChatWords.stem(w))
            if (!ChatWords.known(w)) {
                f("oov")
                val b = "^$w$"
                for (n in 3..4) for (k in 0..b.length - n) f("c:" + b.substring(k, k + n))
            }
        }
        for (i in 0 until seq.size - 1) f("b:${seq[i]} ${seq[i + 1]}")
        for (i in 0 until seq.size - 2) {
            f("s:${seq[i]} ${seq[i + 2]}")
            f("t:${seq[i]} ${seq[i + 1]} ${seq[i + 2]}")
        }
        words.firstOrNull()?.let { f("f:$it") }
        words.lastOrNull { it != "?" }?.let { f("l:$it") }
        // Kelompok makna kata lapangan: "rem blong" dan "hose bocor" terasa sama bentuknya.
        val tags = words.mapNotNull { w -> if (w.startsWith("#")) w else BdLexicon.groupsOf(w).firstOrNull()?.name }
        tags.toSet().forEach { f("g:$it") }
        for (i in 0 until tags.size - 1) f("q:${tags[i]}>${tags[i + 1]}")
        f("nu:" + words.count { it == "#u" }.coerceAtMost(3))
        f("nw:" + intArrayOf(1, 2, 3, 5, 8, 13, 24).count { words.size > it })
        f("nl:" + text.words.count { it == "#nl" }.coerceAtMost(3))
        if (text.question) f("tanya")
        if (":" in words) f("titikdua")
        return out.toIntArray().also { it.sort() }
    }

    /** FNV-1a 32 bit, dilipat ke [DIM]. */
    private fun hash(s: String): Int {
        var h = -0x7ee3623b
        for (c in s) {
            h = h xor c.code
            h *= 0x01000193
        }
        h = h xor (h ushr 15)
        return h and (DIM - 1)
    }
}

/**
 * Mengenali maksud kalimat obrolan: jaringan saraf kecil di HP (tanpa internet), dilatih dari kalimat buatan di tools/obrolan. Bentuknya sama
 * dengan AI penyaring: jumlah vektor ciri → tanh → satu lapisan → satu nilai per maksud.
 */
object ChatBrain {
    private const val RESOURCE = "/chat_ai/niat.bin"

    private class Model(val k: Int, val h: Int, val c: Int, val scale: Float, val e: ByteArray, val b0: FloatArray, val w1: FloatArray, val b1: FloatArray, val w2: FloatArray, val b2: FloatArray)

    private val model: Model? by lazy { runCatching { load() }.getOrNull() }
    val available: Boolean get() = model != null

    private fun load(): Model {
        val bytes = checkNotNull(ChatBrain::class.java.getResourceAsStream(RESOURCE)) { "model obrolan tidak ada" }.use { it.readBytes() }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        check(ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII) == "BDAI" && b.int == 1) { "format model tidak dikenal" }
        val dim = b.int
        val k = b.int
        val h = b.int
        val c = b.int
        check(dim == ChatFeatures.DIM && c == ChatIntent.entries.size) { "model tidak cocok dengan aplikasi" }
        val scale = b.float
        val e = ByteArray(dim * k).also { b.get(it) }
        fun floats(n: Int) = FloatArray(n) { b.float }
        return Model(k, h, c, scale, e, floats(k), floats(k * h), floats(h), floats(h * c), floats(c)).also { check(!b.hasRemaining()) }
    }

    fun guess(text: ChatText): ChatGuess? {
        val p = shares(ChatFeatures.of(text)) ?: return null
        return ChatGuess(ChatIntent.entries.map { it to p[it.ordinal] }.sortedByDescending { it.second })
    }

    private fun shares(ids: IntArray): FloatArray? {
        val m = model ?: return null
        val z = FloatArray(m.k)
        for (id in ids) {
            var at = id * m.k
            for (j in 0 until m.k) z[j] += m.e[at++].toFloat()
        }
        val f = m.scale / sqrt(max(ids.size, 1).toFloat())
        for (j in 0 until m.k) z[j] = tanh(z[j] * f + m.b0[j])
        val r = FloatArray(m.h) { n ->
            var s = m.b1[n]
            for (j in 0 until m.k) s += z[j] * m.w1[j * m.h + n]
            max(s, 0f)
        }
        val o = FloatArray(m.c) { n ->
            var s = m.b2[n]
            for (j in 0 until m.h) s += r[j] * m.w2[j * m.c + n]
            s
        }
        val top = o.max()
        var sum = 0f
        for (n in o.indices) {
            o[n] = exp(o[n] - top)
            sum += o[n]
        }
        for (n in o.indices) o[n] /= sum
        return o
    }
}
