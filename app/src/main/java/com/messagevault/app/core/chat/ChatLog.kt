package com.messagevault.app.core.chat

import com.messagevault.app.core.Json
import com.messagevault.app.core.bd.BdStatus

/** Satu gelembung obrolan: kalimat pengguna ([question]) atau jawaban asisten ([reply]). [greeting] = sapaan pembuka, diganti yang baru bila belum ditanggapi. */
data class ChatEntry(val id: Long, val at: Long, val question: String? = null, val reply: ChatReply? = null, val greeting: Boolean = false)

/** Bentuk obrolan yang disimpan di HP. Ingatan dan pekerjaannya tidak ikut: sesudah aplikasi ditutup, obrolannya hanya untuk dibaca. */
object ChatLog {
    const val KEEP = 120

    fun encode(entries: List<ChatEntry>): String = Json.write(
        entries.takeLast(KEEP).map { e ->
            buildMap {
                put("t", e.at)
                e.question?.let { put("q", it) }
                e.reply?.let { r ->
                    put("a", r.text)
                    if (r.lines.isNotEmpty()) put("l", r.lines.map { l -> listOf(l.title, l.detail, l.status?.name, l.itemId, l.plate) })
                    if (r.chips.isNotEmpty()) put("c", r.chips)
                    r.after?.let { put("z", it) }
                }
                if (e.greeting) put("g", true)
            }
        }
    )

    /** Kosong bila berkasnya rusak: obrolan lama hilang, tetapi asisten tetap jalan. */
    fun decode(json: String): List<ChatEntry> = try {
        (Json.parse(json) as List<*>).mapIndexedNotNull { i, x ->
            val o = x as? Map<*, *> ?: return@mapIndexedNotNull null
            val answer = o["a"] as? String
            ChatEntry(
                id = i.toLong(), at = (o["t"] as Double).toLong(), question = o["q"] as? String, greeting = o["g"] == true,
                reply = answer?.let { text ->
                    ChatReply(
                        text, after = o["z"] as? String, chips = (o["c"] as? List<*>).orEmpty().filterIsInstance<String>(),
                        lines = (o["l"] as? List<*>).orEmpty().filterIsInstance<List<*>>().map { l -> ChatLine(l[0] as String, l[1] as String, BdStatus.fromName(l[2] as? String), (l[3] as? Double)?.toLong(), l[4] == true) }
                    )
                }
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}
