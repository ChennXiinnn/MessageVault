package com.messagevault.app.core.chat

import com.messagevault.app.core.Json
import java.util.Locale

/**
 * Yang diingat asisten tentang penggunanya: nama, panggilan untuk asisten, dan catatan. Disimpan terenkripsi di HP ini saja; tidak ikut
 * saat aplikasinya dibagikan, dan terhapus bersama arsip.
 */
data class ChatMe(val name: String? = null, val bot: String? = null, val notes: List<ChatNote> = emptyList()) {
    fun encode(): String = Json.write(buildMap { name?.let { put("n", it) }; bot?.let { put("b", it) }; if (notes.isNotEmpty()) put("c", notes.map { listOf(it.text, it.at) }) })

    companion object {
        const val MAX_NOTES = 40

        fun decode(json: String): ChatMe = try {
            val o = Json.parse(json) as Map<*, *>
            ChatMe(o["n"] as? String, o["b"] as? String, (o["c"] as? List<*>).orEmpty().filterIsInstance<List<*>>().map { ChatNote(it[0] as String, (it[1] as Double).toLong()) })
        } catch (_: Exception) {
            ChatMe()
        }
    }
}

data class ChatNote(val text: String, val at: Long)

/** Balasan yang diajarkan pengguna: "kalau saya tulis oke gas jawab siap komandan". Ikut terbawa saat aplikasinya dibagikan. */
class ChatTaught(items: List<Pair<String, String>> = emptyList()) {
    private val index = ChatBank.Index(items)
    val size: Int = items.size

    fun find(text: ChatText): String? = if (size == 0) null else index.rank(text).firstOrNull()?.takeIf { it.second >= ENOUGH }?.first

    private companion object {
        /** Cukup longgar untuk "oke gas ya", cukup ketat supaya tidak menjawab kalimat lain. */
        const val ENOUGH = 0.8
    }
}

/** Kalimat yang memperkenalkan diri, menitip catatan, atau mengajari balasan. */
internal object ChatTeach {
    private const val WHEN = "(?:kalau|kalo|klo|jika|bila|saat|ketika|setiap)"
    private const val SAID = "(?:tulis|nulis|bilang|ketik|tanya|nanya|chat|ngomong|kirim|sapa|menulis|berkata|panggil)"
    private const val REPLY = "(?:jawab|balas|bilang|jawabnya|balasnya|jawabannya|balasannya|dijawab|dibalas|jawablah|balaslah)"
    private const val Q = "[\"“”']"
    private val RULE = Regex("^(?:tolong |ingat |ingat ya |mulai sekarang |nanti )*$WHEN (?:saya |aku |ada yang |orang |sy )?$SAID(?: ke kamu)?[ :]*$Q?(.{2,160}?)$Q?[ ,:]+(?:maka |kamu |tolong |harus |ya |langsung |cukup |mohon )*$REPLY(?: dengan| begini| gini| aja| saja)?[ :]*$Q?(.{1,400}?)$Q?[ ]*$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SHOULD = Regex("^(?:tadi |itu |kamu |lain kali |besok ?besok |nanti |mestinya |bukan begitu,? ?|salah,? ?)*(?:harusnya|seharusnya|mestinya|harus|lain kali|tolong|cukup)?(?: kamu| tadi| itu)* ?$REPLY(?: dengan| begini| gini| aja| saja)?[ :]+$Q(.{1,400}?)$Q[ .!]*$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SHOULD_PLAIN = Regex("^(?:tadi |itu |salah,? ?)*(?:harusnya|seharusnya|mestinya|lain kali)(?: kamu| tadi)* $REPLY(?: dengan| begini| gini| aja| saja)?[ :]+(.{1,400}?)[ ]*$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** Pertanyaan dan balasannya; pertanyaannya null = kalimat sebelumnya. */
    fun rule(typed: String): Pair<String?, String>? {
        RULE.find(typed.trim())?.let { return it.groupValues[1].trim() to it.groupValues[2].trim() }
        (SHOULD.find(typed.trim()) ?: SHOULD_PLAIN.find(typed.trim()))?.let { return null to it.groupValues[1].trim() }
        return null
    }

    private val MY_NAME = Regex("^(?:halo |hai |oh iya |oke |kenalkan |perkenalkan )*(?:nama (?:saya|aku|gue|sy|ku)|namaku|panggil(?: saja)? (?:saya|aku)|saya (?:biasa )?dipanggil)(?: itu| adalah| dengan)?[ :]+([\\p{L}][\\p{L} .']{1,30}?)(?: ya| pak| dong| saja| aja)*[.!]?$", RegexOption.IGNORE_CASE)
    private val YOUR_NAME = Regex("^(?:oke |mulai sekarang |sekarang )*(?:nama (?:kamu|mu)|namamu|kamu (?:saya|aku) (?:panggil|namai|beri nama)|(?:saya|aku) (?:panggil|namai) kamu|kamu namanya|panggil dirimu)(?: itu| adalah| sekarang| jadi)*[ :]+([\\p{L}][\\p{L} .']{1,24}?)(?: ya| dong| saja| aja)*[.!]?$", RegexOption.IGNORE_CASE)

    fun myName(typed: String): String? = named(MY_NAME, typed)
    fun yourName(typed: String): String? = named(YOUR_NAME, typed)

    /** Jawaban atas "nama Anda siapa?": namanya saja, atau "saya Budi". */
    fun nameOnly(typed: String): String? = myName(typed) ?: typed.trim().replace(Regex("^(?:saya|aku|panggil(?: saja)?|nama saya|pak|bang|mas|bu) ", RegexOption.IGNORE_CASE), "").trim(' ', '.', '!')
        .takeIf { s -> s.split(' ').let { w -> w.size <= 3 && w.none { ChatWords.known(it.lowercase(Locale.ROOT)) } } && (ChatBank.find(ChatWords.read(typed))?.score ?: 0.0) < ChatBank.LIKELY }?.let(::clean)

    private fun named(pattern: Regex, typed: String): String? = pattern.find(typed.trim())?.groupValues?.get(1)?.let(::clean)

    private fun clean(raw: String): String? {
        val words = raw.trim().split(Regex("\\s+"))
        if (words.size > 3 || words.any { w -> w.length < 2 || !w.all { it.isLetter() || it == '.' || it == '\'' } }) return null
        // "nama saya siapa", "panggil saya nanti": bukan nama.
        if (words.any { ChatWords.canonical(it.lowercase(Locale.ROOT)) in NOT_NAME }) return null
        return words.joinToString(" ") { w -> if (w.length <= 3 && w.all(Char::isUpperCase)) w else w.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() } }
    }

    private val NOT_NAME = setOf("siapa", "apa", "nanti", "kalau", "tidak", "belum", "saya", "kamu", "ada", "mau", "bukan", "yang", "salah", "lupa", "tahu", "sudah", "ganti", "hapus", "sebut", "mana", "dong", "capek", "lapar", "ngantuk", "sakit")

    private val NOTE = Regex("^(?:tolong |coba )?(?:ingat|ingatkan|catat|catatkan|simpan catatan|jangan lupa)(?: ya| dong| bahwa| kalau| kalo| ini| baik ?baik)*[ :,]+(.{4,300})$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun note(typed: String): String? = NOTE.find(typed.trim())?.groupValues?.get(1)?.trim()
}
