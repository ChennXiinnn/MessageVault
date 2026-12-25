package com.messagevault.app.core.bd

/**
 * Pelajaran dari koreksi pengguna: satu pesan yang dihapus ("bukan laporan") atau dikembalikan ("ini laporan").
 * Disimpan terenkripsi di HP, bisa dilihat dan dihapus satu per satu, dan tidak pernah mengubah modelnya.
 */
class BdLesson(
    val id: Long,
    val isReport: Boolean,
    val text: String,
    val createdAt: Long,
    extraUnitPrefixes: Collection<String> = emptyList(),
    /** Jenis yang dipilih pengguna untuk laporan ini ("sebenarnya RFU"); null bila hanya laporan atau bukan. */
    val intent: BdIntent? = null
) {
    /** Kata status yang tertulis di pesannya: jenis pilihan pengguna hanya berlaku untuk pesan yang menulis status yang sama. */
    internal val written: BdStatus? by lazy { BdFilter.statusIn(BdFilter.normalize(text).lowercase()) }
    internal val bag: Map<String, Float> = BdLikeness.bag(BdFeatures.prepare(text, extraUnitPrefixes))
}

/** Kemiripan dua pesan berdasarkan kata intinya; nomor unit, jam, angka, nama, dan sapaan hampir tidak dihitung. */
object BdLikeness {
    /** Mulai dianggap mirip. */
    const val SIMILAR = 0.72f

    /** Praktis pesan yang sama: hanya unit, jam, angka, atau sapaannya yang berbeda. */
    const val SAME = 0.88f

    private val LIGHT = setOf(BdLexicon.Group.ORANG, BdLexicon.Group.SAPA)

    fun bag(p: BdFeatures.Prepared): Map<String, Float> {
        val out = HashMap<String, Float>()
        for (w in p.content) {
            val groups = BdLexicon.groupsOf(w)
            val weight = when {
                w.startsWith("#") || w == "?" -> 0.3f
                groups.isNotEmpty() && groups.all { it in LIGHT } -> 0.15f
                groups.isEmpty() && BdLexicon.isKnown(w) -> 0.4f
                else -> 1f
            }
            // Kata yang diulang tidak menambah kemiripan.
            out[w] = weight
        }
        return out
    }

    /** 0 (tidak ada yang sama) sampai 1 (semua kata inti sama). */
    fun similarity(a: Map<String, Float>, b: Map<String, Float>): Float {
        val total = a.values.sum() + b.values.sum()
        if (total <= 0f) return 0f
        var same = 0f
        for ((w, v) in a) if (w in b) same += v
        return 2f * same / total
    }
}

class BdLessonBook(val lessons: List<BdLesson>) {
    data class Match(val lesson: BdLesson, val similarity: Float, /** Koreksi searah yang sama miripnya. */ val count: Int)

    /** Koreksi paling mirip; bila sama miripnya, yang terbaru. Null bila tidak ada yang cukup mirip. */
    fun nearest(prepared: BdFeatures.Prepared): Match? {
        if (lessons.isEmpty()) return null
        val bag = BdLikeness.bag(prepared)
        val scored = lessons.map { it to BdLikeness.similarity(bag, it.bag) }.filter { it.second >= BdLikeness.SIMILAR }
        val (best, score) = scored.maxWithOrNull(compareBy({ it.second }, { it.first.createdAt }, { it.first.id })) ?: return null
        return Match(best, score, scored.count { it.first.isReport == best.isReport && it.second >= BdLikeness.SAME })
    }

    companion object {
        val EMPTY = BdLessonBook(emptyList())
    }
}
