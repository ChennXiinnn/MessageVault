package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json

/** Satu pilihan jawaban. [answer] dikirim kembali apa adanya. */
data class AskChoice(val label: String, val answer: Map<*, *>)

/** Satu yang belum pasti di sebuah pesan. Pesan berisi beberapa unit bisa punya beberapa pertanyaan. */
data class AskQuestion(
    val index: Int, val unit: String, val status: String, val problem: String,
    /** Yang ditanyakan unitnya, jadi kode lain boleh ditulis. */
    val asksUnit: Boolean, val text: String, val note: String, val choices: List<AskChoice>
)

/** Pesan grup yang belum pasti, jadi belum masuk BD aktif dan Rekap sampai dijawab. */
data class AskedMessage(val id: String, val version: Long, val quote: ChatQuote, val questions: List<AskQuestion>) {
    val unit: String get() = questions.firstOrNull { it.unit.isNotEmpty() }?.unit.orEmpty()
    val status: String get() = questions.firstOrNull { it.status.isNotEmpty() }?.status.orEmpty()

    /** Unit yang ditanyakan. "929 ready" yang pilihannya hanya EX-929 dihitung milik EX-929. */
    val units: List<String>
        get() = questions.mapNotNull { q -> q.unit.ifEmpty { if (q.asksUnit && q.choices.size == 1) ((q.choices[0].answer["unit"] as? List<*>)?.singleOrNull() as? String).orEmpty() else "" }.ifEmpty { null } }.distinct()

    companion object {
        /** Null = bukan daftar pertanyaan. */
        fun list(text: String): List<AskedMessage>? = (runCatching { Json.parse(text) }.getOrNull() as? List<*>)?.mapNotNull { x ->
            val o = x as? Map<*, *> ?: return@mapNotNull null
            AskedMessage(o.text("id").ifEmpty { return@mapNotNull null }, o.long("versi"), ChatQuote.of(o)?.copy(id = o.text("id")) ?: return@mapNotNull null, o.list("sebab").mapNotNull(::question))
        }

        private fun question(v: Any?): AskQuestion? {
            val q = v as? Map<*, *> ?: return null
            return AskQuestion(
                q.long("i").toInt(), q.text("u"), q.text("st"), q.text("p"), q["q"] == "unit", q.text("t").ifEmpty { return null }, q.text("a"),
                q.list("o").mapNotNull { c -> (c as? Map<*, *>)?.let { AskChoice(it.text("t"), it["j"] as? Map<*, *> ?: return@mapNotNull null) } }
            )
        }

        /** Sesudah dijawab: pertanyaan berikutnya, atau null bila pesannya sudah selesai. */
        internal fun left(asked: AskedMessage, body: String): AskedMessage? {
            val o = runCatching { Json.parse(body) as? Map<*, *> }.getOrNull() ?: return null
            if (o["tempat"] != "cek") return null
            return asked.copy(questions = o.list("sebab").mapNotNull(::question)).takeIf { it.questions.isNotEmpty() }
        }
    }
}
