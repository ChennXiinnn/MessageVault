package com.messagevault.app.core.bd

import java.util.Locale

/**
 * Nama tempat di kalimat grup. Nama yang sudah pernah ditulis di Base Control dikenali walaupun ejaannya beda sedikit ("parkiran cut",
 * "kuari utara"), dan ejaan yang berbeda untuk tempat yang sama dijadikan satu, supaya "unit apa saja di workshop" menghitung semuanya.
 */
class BdPlaces(places: List<BkPlace>) {
    /** Tempat yang ditemukan: [name] menurut Base Control, dan letaknya di daftar katanya. */
    class Hit(val name: String, val first: Int, val last: Int, val strong: Boolean)

    private class Known(val name: String, val words: List<String>, val strong: Boolean)

    private val bySize: Map<Int, List<Known>>
    private val canon = HashMap<List<String>, Known>()

    /** "pitstop" dan "Pit Stop". */
    private val joined = HashMap<String, Known>()

    init {
        val kept = ArrayList<Known>()
        // Yang paling sering ditulis menjadi nama bakunya; ejaan lain mengikutinya.
        for (p in places.sortedByDescending { it.count }) {
            val words = words(p.name)
            if (words.isEmpty() || words.size > MAX_WORDS || words.sumOf { it.length } < 2) continue
            val same = kept.firstOrNull { matches(it.words, words) }
            if (same != null) canon[words] = same
            else if (p.count >= 2 || words.size <= 3) kept += Known(p.name, words, isStrong(words)).also { canon[words] = it }
        }
        bySize = kept.groupBy { it.words.size }
        for (p in kept) if (p.words.size > 1 && p.words.none { it.first().isDigit() }) joined.putIfAbsent(p.words.joinToString(""), p)
    }

    val size: Int get() = bySize.values.sumOf { it.size }

    /** Nama baku untuk satu tulisan tempat; null bila belum pernah ada. */
    fun name(raw: String): String? = match(SHORT[split(raw).joinToString("")]?.let { listOf(sound(it)) } ?: words(raw))?.name

    /** Semua tempat di [tokens] (kata kecil, huruf dan angkanya terpisah), yang paling panjang dulu dan tidak bertumpuk. */
    fun find(tokens: List<String>): List<Hit> {
        val out = ArrayList<Hit>()
        var i = 0
        while (i < tokens.size) {
            var next = i + 1
            for (n in minOf(MAX_WORDS, tokens.size - i) downTo 1) {
                val part = tokens.subList(i, i + n)
                if (part.any { it.isEmpty() }) continue
                val sounds = part.map(::sound)
                val hit = match(if (n == 1) SHORT[part[0]]?.let { listOf(sound(it)) } ?: sounds else sounds) ?: continue
                out += Hit(hit.name, i, i + n - 1, hit.strong)
                next = i + n
                break
            }
            i = next
        }
        return out
    }

    private fun match(words: List<String>): Known? = canon[words] ?: joined[words.joinToString("")] ?: bySize[words.size]?.firstOrNull { matches(it.words, words) }

    companion object {
        private const val MAX_WORDS = 4
        private val SHORT = mapOf("ws" to "workshop", "bengkel" to "workshop", "workshoop" to "workshop")

        /** Kata yang juga sering dipakai untuk hal lain: baru dianggap tempat bila ada petunjuknya ("di pit"). */
        private val GENERIC = setOf("pit", "parkiran", "tanjakan", "jalan", "jembatan", "office", "disposal", "hauling", "depan", "belakang", "atas", "bawah", "hm", "unit", "line", "blok", "pos").map(::sound).toSet()

        /** "ce3", "KM 9,5" → huruf dan angkanya dipisah; ejaannya disamakan menurut bunyinya. */
        fun split(s: String): List<String> = PIECE.findAll(s.lowercase(Locale.ROOT)).map { it.value }.toList()

        private val PIECE = Regex("[a-z]+|\\d+")
        private fun words(s: String): List<String> = split(s).map(::sound)
        private fun sound(w: String): String = if (w.first().isDigit()) w.trimStart('0').ifEmpty { "0" } else BdUnitSense.sound(w)
        private fun isStrong(words: List<String>): Boolean = words.size > 1 || words[0].length >= 5 && words[0] !in GENERIC

        /** Kata demi kata: angkanya harus sama persis, singkatan juga; kata yang panjang boleh beda satu huruf. */
        private fun matches(a: List<String>, b: List<String>): Boolean = a.size == b.size && a.indices.all { i ->
            val x = a[i]
            val y = b[i]
            x == y || !x.first().isDigit() && !y.first().isDigit() && maxOf(x.length, y.length) >= 4 && minOf(x.length, y.length) >= 3 && x.first() == y.first() && BdKnowledge.distance(x, y) == 1
        }
    }
}
