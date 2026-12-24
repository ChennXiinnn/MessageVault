package com.messagevault.app.core

import java.util.Locale

/**
 * Mengenali jenis pesan dan pola teks khusus WhatsApp.
 * Pola dibuat toleran terhadap bahasa Indonesia & Inggris (plus beberapa bahasa umum),
 * karena teks notifikasi mengikuti bahasa perangkat. Format WhatsApp bisa berubah
 * antar versi, jadi semua pola dikumpulkan di satu tempat ini.
 */
object MessageClassifier {

    /** Teks pengganti saat pesan ditarik ("hapus untuk semua orang"). Dicocokkan utuh, bukan sebagian. */
    private val DELETED_PLACEHOLDERS = setOf(
        "this message was deleted",
        "you deleted this message",
        "pesan ini telah dihapus",
        "pesan ini dihapus",
        "anda menghapus pesan ini",
        "kamu menghapus pesan ini",
        "este mensaje fue eliminado",
        "se eliminó este mensaje",
        "eliminaste este mensaje",
        "esta mensagem foi apagada",
        "mensagem apagada",
        "você apagou esta mensagem",
        "diese nachricht wurde gelöscht",
        "du hast diese nachricht gelöscht",
        "ce message a été supprimé",
        "vous avez supprimé ce message",
        "questo messaggio è stato eliminato",
        "hai eliminato questo messaggio",
        "bu mesaj silindi",
        "это сообщение удалено",
        "تم حذف هذه الرسالة"
    )

    /** Notifikasi yang isinya disembunyikan WhatsApp (mis. chat terkunci). */
    private val HIDDEN_PATTERNS = listOf(
        Regex("^\\d*\\s*new messages?$"),
        Regex("^you have \\d*\\s*new messages?$"),
        Regex("^\\d*\\s*pesan baru$"),
        Regex("^(anda|kamu) (memiliki|punya|mendapat) \\d*\\s*pesan baru$"),
        Regex("^\\d*\\s*(nuevos? mensajes?|mensajes? nuevos?)$"),
        Regex("^\\d*\\s*novas? mensage(m|ns)$"),
        Regex("^\\d*\\s*neue nachrichte?n?$"),
        Regex("^\\d*\\s*nouveaux? messages?$"),
        Regex("^(message|pesan)$")
    )

    /** Ringkasan "N pesan dari M chat" — bukan pesan, dilewati. */
    private val SUMMARY_PATTERNS = listOf(
        Regex("^\\d+\\s+(new\\s+)?messages?\\s+from\\s+\\d+\\s+chats?$"),
        Regex("^\\d+\\s+pesan(\\s+baru)?\\s+dari\\s+\\d+\\s+(chat|obrolan|percakapan)$"),
        Regex("^\\d+\\s+mensajes?\\s+de\\s+\\d+\\s+chats?$"),
        Regex("^\\d+\\s+mensage(m|ns)\\s+de\\s+\\d+\\s+conversas?$"),
        Regex("^\\d+\\s+nachrichten\\s+aus\\s+\\d+\\s+chats?$")
    )

    /** Notifikasi status aplikasi WhatsApp (bukan pesan). Dicocokkan di awal teks. */
    private val SYSTEM_NOISE_PREFIXES = listOf(
        "checking for new messages",
        "memeriksa pesan baru",
        "backup in progress",
        "backing up",
        "pencadangan sedang berlangsung",
        "mencadangkan",
        "restoring",
        "memulihkan",
        "whatsapp web is currently active",
        "whatsapp web sedang aktif",
        "sending message",
        "sending messages",
        "mengirim pesan",
        "ongoing voice call",
        "ongoing video call",
        "panggilan suara berlangsung",
        "panggilan video berlangsung",
        "incoming voice call",
        "incoming video call",
        "panggilan suara masuk",
        "panggilan video masuk",
        "missed voice call",
        "missed video call",
        "panggilan suara tak terjawab",
        "panggilan video tak terjawab"
    )

    private val VOICE_KEYWORD = Regex("^(voice message|pesan suara|mensaje de voz|mensagem de voz|sprachnachricht|message vocal)(\\s*\\(\\d{1,2}:\\d{2}\\))?$")

    private fun normalize(text: String?): String =
        TextTools.normalizeKey(text)
            .removePrefix("🚫")
            .trim()
            .trimEnd('.', '!', ' ')
            .trim()

    fun isDeletedPlaceholder(text: String?): Boolean = normalize(text) in DELETED_PLACEHOLDERS

    /**
     * Kalimat pengganti dari Android 15+ saat isi notifikasi dikira kode rahasia (OTP). Asisten notifikasi Android menandai
     * pesan yang memuat angka 4–8 digit seperti HM, jadi laporan BD berformat sering terkena.
     */
    private val SYSTEM_HIDDEN = listOf(
        Regex("^sensitive notification content (is )?hidden$"),
        Regex("^(konten|isi) notifikasi (sensitif|rahasia) (di)?sembunyikan$"),
        Regex("^(konten|isi) (sensitif|rahasia) (di )?notifikasi disembunyikan$"),
        Regex("^(contenido|conteúdo|conteudo) .*(sensible|confidencial|sensitivo).*ocult.*$")
    )

    /** [systemText] = kalimat itu persis seperti yang dipakai HP ini (dibaca dari sumber daya Android). */
    fun isHiddenBySystem(text: String?, systemText: String? = null): Boolean {
        val t = normalize(text)
        if (t.isEmpty() || t.length > 120) return false
        return (systemText != null && t == normalize(systemText)) || SYSTEM_HIDDEN.any { it.matches(t) }
    }

    /**
     * Media "sekali lihat" (View Once). WhatsApp tidak menampilkan pratinjaunya di notifikasi dan isinya
     * dilindungi; MessageVault hanya mencatat bahwa media itu diterima, tidak pernah isinya.
     */
    private val VIEW_ONCE_PATTERNS = listOf(
        Regex("^(?:(?:foto|video|gambar|pesan suara|audio|pesan)\\s+)?(?:sekali lihat|lihat sekali|dilihat sekali|sekali putar|putar sekali|sekali dengar)(?:\\s+(?:foto|video|pesan suara))?$"),
        Regex("^view[ -]once(?:\\s+(?:photo|video|voice message|message|audio))?$"),
        Regex("^(?:photo|video|voice message|audio)\\s*\\(?view[ -]once\\)?$"),
        Regex("^(?:(?:foto|vídeo|video|mensaje de voz|mensagem de voz)\\s+)?(?:de\\s+)?(?:ver una vez|visualização única|visualizacao unica)$"),
        Regex("^(?:(?:foto|video|sprachnachricht)\\s+)?(?:zum\\s+)?einmal ansehen$"),
        Regex("^(?:(?:photo|vidéo|message vocal)\\s+)?(?:à\\s+)?vue unique$"),
        Regex("^(?:(?:foto|video|messaggio vocale)\\s+)?(?:da\\s+)?visualizza(?:re)? una volta$")
    )

    /** Hanya label pendek utuh ("Foto sekali lihat", "View once photo"), bukan potongan kalimat biasa. */
    fun isViewOnce(text: String?): Boolean {
        val t = normalize(text).trimStart { !it.isLetterOrDigit() }.trim()
        if (t.isEmpty() || t.length > 40) return false
        return VIEW_ONCE_PATTERNS.any { it.matches(t) }
    }

    /** Jenis media sekali lihat berdasarkan teksnya (bawaan: foto). */
    fun viewOnceType(text: String?): MessageType {
        val t = normalize(text)
        val byText = classify(text)
        return when {
            byText == MessageType.VIDEO || t.contains("video") -> MessageType.VIDEO
            byText == MessageType.VOICE || t.contains("suara") || t.contains("voice") || t.contains("audio") ||
                t.contains("putar") || t.contains("dengar") -> MessageType.VOICE
            else -> MessageType.IMAGE
        }
    }

    fun isHiddenContent(text: String?): Boolean {
        val t = normalize(text)
        if (t.isEmpty()) return false
        return HIDDEN_PATTERNS.any { it.matches(t) }
    }

    fun isSummary(text: String?): Boolean {
        val t = normalize(text)
        if (t.isEmpty()) return false
        return SUMMARY_PATTERNS.any { it.matches(t) }
    }

    fun isSystemNoise(text: String?): Boolean {
        val t = normalize(text)
        if (t.isEmpty()) return false
        return SYSTEM_NOISE_PREFIXES.any { t == it || t.startsWith("$it ") || t.startsWith("$it…") || t.startsWith("$it...") }
    }

    /** Menentukan jenis pesan dari teks yang tampil di notifikasi. */
    fun classify(text: String?): MessageType {
        val raw = TextTools.cleanLabel(text)
        if (raw.isEmpty()) return MessageType.UNKNOWN
        if (isDeletedPlaceholder(raw)) return MessageType.DELETED_PLACEHOLDER

        // WhatsApp menandai media dengan emoji di depan teks, mis. "📷 Foto" atau "📷 <caption>".
        val byEmoji = when {
            raw.startsWith("📷") || raw.startsWith("🖼") -> MessageType.IMAGE
            raw.startsWith("🎥") || raw.startsWith("📹") || raw.startsWith("🎬") -> MessageType.VIDEO
            raw.startsWith("🎤") || raw.startsWith("🎙") -> MessageType.VOICE
            raw.startsWith("🎵") || raw.startsWith("🎶") -> MessageType.AUDIO
            raw.startsWith("📄") || raw.startsWith("📃") || raw.startsWith("📎") || raw.startsWith("📑") -> MessageType.DOCUMENT
            raw.startsWith("👤") || raw.startsWith("👥") -> MessageType.CONTACT
            raw.startsWith("📍") || raw.startsWith("🗺") -> MessageType.LOCATION
            raw.startsWith("📊") -> MessageType.POLL
            raw.startsWith("👾") -> MessageType.GIF
            raw.startsWith("🏷") -> MessageType.STICKER
            else -> null
        }
        if (byEmoji != null) return byEmoji

        val lower = raw.lowercase(Locale.ROOT)
        if (VOICE_KEYWORD.matches(lower)) return MessageType.VOICE
        return when (lower) {
            "photo", "foto", "image", "gambar" -> MessageType.IMAGE
            "video" -> MessageType.VIDEO
            "audio" -> MessageType.AUDIO
            "sticker", "stiker", "pegatina", "figurinha" -> MessageType.STICKER
            "gif" -> MessageType.GIF
            "document", "dokumen", "documento" -> MessageType.DOCUMENT
            "contact", "contact card", "kontak", "kartu kontak", "contacto", "contato" -> MessageType.CONTACT
            "location", "live location", "lokasi", "lokasi terkini", "ubicación", "localização" -> MessageType.LOCATION
            else -> MessageType.TEXT
        }
    }

    /** Jenis pesan berdasarkan nama file lampiran (dipakai saat impor Export Chat). */
    fun classifyAttachment(fileName: String): MessageType {
        val name = fileName.lowercase(Locale.ROOT)
        val ext = name.substringAfterLast('.', "")
        return when {
            name.startsWith("stk-") || name.contains("-sticker-") -> MessageType.STICKER
            name.startsWith("ptt-") || name.contains("-audio-") && ext == "opus" -> MessageType.VOICE
            ext == "opus" -> MessageType.VOICE
            ext in setOf("jpg", "jpeg", "png", "heic", "heif", "bmp") -> MessageType.IMAGE
            ext == "webp" -> MessageType.STICKER
            ext == "gif" -> MessageType.GIF
            ext in setOf("mp4", "3gp", "mov", "mkv", "webm", "avi") -> MessageType.VIDEO
            ext in setOf("mp3", "m4a", "aac", "wav", "ogg", "amr", "flac") -> MessageType.AUDIO
            ext == "vcf" -> MessageType.CONTACT
            else -> MessageType.DOCUMENT
        }
    }
}
