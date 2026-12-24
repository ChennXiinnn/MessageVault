package com.messagevault.app.core

import java.util.Locale

/** Utilitas teks yang dipakai parser notifikasi dan parser Export Chat. */
object TextTools {

    /** Karakter tak terlihat (tanda arah teks, zero-width, BOM) yang sering disisipkan WhatsApp. */
    private val INVISIBLE = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFEFF]")
    private val WHITESPACE = Regex("\\s+")

    /** Akhiran berkas yang disimpan lebih dari sekali, mis. "Grup BD (1)". */
    private val COPY_SUFFIX = Regex("\\s*\\(\\d{1,2}\\)$")

    /**
     * Akhiran jumlah pesan pada judul notifikasi, mis. "Budi (2 pesan)" atau
     * "Keluarga (5 messages)". Sengaja hanya mencocokkan kata hitungan yang dikenal
     * agar nama grup seperti "Reuni (2010 angkatan)" tidak terpotong.
     */
    private val COUNT_SUFFIX = Regex(
        "\\s*\\(\\s*\\d+\\s+(?:new\\s+)?(?:messages?|pesan(?:\\s+baru)?|mensajes?|mensagens?|" +
            "nachrichten|messaggi|сообщени[яей])\\s*\\)\\s*$",
        RegexOption.IGNORE_CASE
    )

    /** Membersihkan label (nama kontak, judul grup): hapus karakter tak terlihat & rapikan spasi. */
    fun cleanLabel(value: CharSequence?): String {
        if (value == null) return ""
        return value.toString()
            .replace(INVISIBLE, "")
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace(WHITESPACE, " ")
            .trim()
    }

    /** Isi pesan: hanya buang karakter tak terlihat di tepi dan spasi di awal/akhir. Isi tengah dipertahankan. */
    fun cleanBody(value: CharSequence?): String {
        if (value == null) return ""
        return value.toString().trim { it.isWhitespace() || INVISIBLE.matches(it.toString()) }
    }

    /** Kunci pembanding yang stabil: huruf kecil, tanpa karakter tak terlihat, spasi tunggal. */
    fun normalizeKey(value: CharSequence?): String = cleanLabel(value).lowercase(Locale.ROOT)

    /**
     * Yang bernama [title] di antara [items]. Nama berkas "Ekspor chat" tidak bisa memuat tanda seperti "/" dan bisa mendapat akhiran " (1)",
     * jadi bila tidak ada yang sama persis, yang dibandingkan huruf dan angkanya saja. Tidak pernah menebak dari nama yang sekadar mirip.
     */
    fun <T> sameTitle(title: String?, items: List<T>, titleOf: (T) -> String): List<T> {
        val key = normalizeKey(title)
        fun letters(value: String) = normalizeKey(value).filter { it.isLetterOrDigit() }
        for (wanted in listOf(key, key.replace(COPY_SUFFIX, ""))) {
            if (wanted.isEmpty()) continue
            val exact = items.filter { normalizeKey(titleOf(it)) == wanted }
            if (exact.isNotEmpty()) return exact
            val plain = letters(wanted)
            if (plain.isNotEmpty()) items.filter { letters(titleOf(it)) == plain }.let { if (it.isNotEmpty()) return it }
        }
        return emptyList()
    }

    fun stripCountSuffix(title: String): String = title.replace(COUNT_SUFFIX, "").trim()

    /** Inisial untuk avatar, mis. "Budi Santoso" -> "BS". */
    fun initials(name: String): String {
        val words = cleanLabel(name).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return "?"
        val first = words.first().firstLetterOrDigit()
        val second = if (words.size > 1) words.last().firstLetterOrDigit() else ""
        return (first + second).uppercase(Locale.ROOT).ifBlank { "#" }
    }

    private fun String.firstLetterOrDigit(): String {
        val index = indexOfFirst { it.isLetterOrDigit() }
        if (index < 0) return ""
        val cp = codePointAt(index)
        return String(Character.toChars(cp))
    }
}
