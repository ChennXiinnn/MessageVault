package com.messagevault.app.core.otak

import com.messagevault.app.core.chat.ChatBank
import com.messagevault.app.core.chat.ChatText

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

    /** Yang paling cocok dulu; nilainya 0 sampai 1. Catatan tentang satu tempat tidak dipakai untuk pertanyaan yang tidak menyebutnya. */
    fun find(text: ChatText, max: Int = 2): List<Note> = index.rank(text).filter { (t, _) -> t.needs.isEmpty() || text.words.any { it in t.needs } }.take(max).map { (t, s) -> Note(t.name, t.replies.joinToString("\n"), s) }

    /** Praktis pertanyaan yang sama dengan salah satu contohnya. */
    const val STRONG = 0.8

    /** Cukup dekat untuk dijadikan dasar jawaban. */
    const val NEAR = 0.36
}
