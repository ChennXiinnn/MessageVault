package com.messagevault.app.core.otak

import com.messagevault.app.core.chat.ChatBank
import com.messagevault.app.core.chat.ChatText
import com.messagevault.app.core.chat.ChatWords
import kotlin.math.ln

/**
 * Catatan pengetahuan bengkel, tambang, dan kantor (`chat_ai/catatan.txt`) yang sudah diperiksa. Pertanyaan yang jelas cocok dijawab dengan catatannya
 * apa adanya; selain itu catatan yang paling dekat diberikan ke model bahasa sebagai dasar jawaban, supaya ia tidak mengarang.
 */
object OtakNotes {
    private const val RESOURCE = "/chat_ai/catatan.txt"

    class Note(val name: String, val text: String, val score: Double)

    internal val topics: List<ChatBank.Topic> by lazy {
        ChatBank.parse(checkNotNull(OtakNotes::class.java.getResourceAsStream(RESOURCE)) { "catatan pengetahuan tidak ada" }.use { it.readBytes().toString(Charsets.UTF_8) })
    }
    private val index: ChatBank.Index<ChatBank.Topic> by lazy { ChatBank.Index(topics.flatMap { t -> t.examples.map { it to t } }) }

    /** Halaman dan fitur aplikasi ini yang sebenarnya; tanpa ini modelnya mengarang nama menu. */
    val app: String by lazy { topics.first { it.name == "peta-aplikasi" }.replies.joinToString("\n") }

    /** Kata dasar yang ada di contoh dan isi tiap catatan, dan berapa contoh yang memakai kata itu. */
    private val about: Map<ChatBank.Topic, Set<String>> by lazy { topics.associateWith { t -> (t.examples + t.replies).flatMapTo(HashSet()) { content(ChatWords.read(it)) } } }
    private val common: Map<String, Int> by lazy { topics.flatMap { it.examples }.flatMap { content(ChatWords.read(it)).distinct() }.groupingBy { it }.eachCount() }

    private fun content(t: ChatText): List<String> = t.words.filter { it.length > 1 && it !in EMPTY }.map(ChatWords::stem).filter { it !in EMPTY }

    /**
     * Seberapa banyak isi pertanyaannya memang dibicarakan catatan itu; kata yang jarang dihitung lebih berat. "Bearing roda panas" bukan urusan catatan mesin
     * panas, walau sama-sama menyebut panas. Catatan yang salah lebih buruk daripada tanpa catatan, karena modelnya mengikutinya.
     */
    private fun covered(text: ChatText, t: ChatBank.Topic): Double {
        val asked = content(text).distinct()
        if (asked.isEmpty()) return 1.0
        val weight = asked.associateWith { ln((topics.size * 4 + 1.0) / ((common[it] ?: 0) + 0.5)) + 0.3 }
        val known = about.getValue(t)
        return weight.filterKeys { it in known }.values.sum() / weight.values.sum()
    }

    /** Yang paling cocok dulu; nilainya 0 sampai 1. Catatan tentang satu tempat tidak dipakai untuk pertanyaan yang tidak menyebutnya. */
    fun find(text: ChatText, max: Int = 2): List<Note> {
        // "bedanya dozer dan grader" dijawab dari dua catatan, jadi masing-masing hanya memuat separuhnya.
        val need = if (text.words.any { ChatWords.stem(it) in COMPARE }) COVERED / 2 else COVERED
        return index.rank(text).filter { (t, s) -> (t.needs.isEmpty() || text.words.any { it in t.needs }) && (s >= STRONG || s < NEAR || covered(text, t) >= need) }
            .take(max).map { (t, s) -> Note(t.name, t.replies.joinToString("\n"), s) }
    }

    /** Praktis pertanyaan yang sama dengan salah satu contohnya. */
    const val STRONG = 0.8

    /** Cukup dekat untuk dijadikan dasar jawaban. */
    const val NEAR = 0.36
    private const val COVERED = 0.6
    private val COMPARE = setOf("beda", "banding", "atau", "lebih", "pilih")

    /** Kata tanya dan kata umum yang tidak menunjukkan apa yang ditanyakan. */
    private val EMPTY = setOf(
        "apa", "itu", "ini", "yang", "di", "ke", "dari", "dan", "atau", "untuk", "dengan", "pada", "kenapa", "bagaimana", "berapa", "kapan", "siapa", "mana", "dimana", "cara", "fungsi", "guna", "arti", "maksud", "jelaskan",
        "beda", "bisa", "boleh", "harus", "kalau", "saja", "ada", "tidak", "sudah", "sering", "biasanya", "tanda", "ciri", "gejala", "penyebab", "akibat", "sebab", "cek", "periksa", "dong", "ya", "iya", "pak", "saya", "kamu", "unit", "sama", "antara", "turun", "naik", "sih", "kok", "nih", "deh", "banget", "sekali", "terus"
    )
}
