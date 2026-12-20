package com.messagevault.app.core.media

import com.messagevault.app.core.MessageType
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class MediaCategory(val label: String) {
    IMAGE("Foto"),
    VIDEO("Video"),
    DOCUMENT("Dokumen"),
    AUDIO("Audio"),
    VOICE("Pesan suara"),
    STICKER("Stiker"),
    GIF("GIF"),
    VIDEO_NOTE("Pesan video"),
    PROFILE_PHOTO("Foto profil"),
    OTHER("Lainnya");

    /** Ditampilkan sebagai kotak gambar di galeri (bukan baris daftar). */
    val isVisual: Boolean get() = this == IMAGE || this == VIDEO || this == GIF || this == STICKER || this == VIDEO_NOTE || this == PROFILE_PHOTO

    /** Jenis pesan notifikasi yang sepadan, untuk pencocokan pengirim. */
    val messageTypes: Set<MessageType>
        get() = when (this) {
            IMAGE -> setOf(MessageType.IMAGE)
            VIDEO -> setOf(MessageType.VIDEO)
            VIDEO_NOTE -> setOf(MessageType.VIDEO)
            GIF -> setOf(MessageType.GIF, MessageType.VIDEO)
            STICKER -> setOf(MessageType.STICKER)
            VOICE -> setOf(MessageType.VOICE)
            AUDIO -> setOf(MessageType.AUDIO)
            DOCUMENT -> setOf(MessageType.DOCUMENT)
            PROFILE_PHOTO, OTHER -> emptySet()
        }

    companion object {
        fun fromName(name: String?): MediaCategory = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

enum class MediaDirection(val label: String) {
    RECEIVED("Diterima"),
    SENT("Dikirim"),
    UNKNOWN("Tidak diketahui");

    companion object {
        fun fromName(name: String?): MediaDirection = entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

/**
 * Mengenali isi folder Media WhatsApp (Android/media/com.whatsapp/WhatsApp/Media/...).
 * Penamaan folder & file mengikuti WhatsApp: "WhatsApp Images/Sent/IMG-20261220-WA0012.jpg", dst.
 */
object MediaPathClassifier {

    private val WA_NAME = Regex("""^(IMG|VID|AUD|PTT|DOC|STK|PTV|GIF)-(\d{8})-WA(\d{3,6})""", RegexOption.IGNORE_CASE)

    /** Folder/file tersembunyi (.Statuses, .nomedia, .trash, .Shared) sengaja dilewati. */
    fun isHidden(name: String): Boolean = name.startsWith(".")

    /** Jalur relatif terhadap folder "Media" (bila pengguna memilih folder induknya). */
    fun normalizeRelative(path: String): String {
        val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
        val idx = parts.indexOfFirst { it.equals("Media", ignoreCase = true) }
        val rest = if (idx >= 0 && idx < parts.lastIndex) parts.drop(idx + 1) else parts
        return rest.joinToString("/")
    }

    private fun topFolder(relative: String): String {
        val first = normalizeRelative(relative).substringBefore('/')
        return first.lowercase(Locale.ROOT)
            .removePrefix("whatsapp business ")
            .removePrefix("whatsapp ")
            .trim()
    }

    fun category(relativePath: String, mimeType: String?, fileName: String): MediaCategory {
        val byFolder = when (topFolder(relativePath)) {
            "images" -> MediaCategory.IMAGE
            "video" -> MediaCategory.VIDEO
            "video notes" -> MediaCategory.VIDEO_NOTE
            "documents" -> MediaCategory.DOCUMENT
            "audio" -> MediaCategory.AUDIO
            "voice notes" -> MediaCategory.VOICE
            "animated gifs" -> MediaCategory.GIF
            "stickers" -> MediaCategory.STICKER
            "profile photos" -> MediaCategory.PROFILE_PHOTO
            else -> null
        }
        if (byFolder != null) return byFolder
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        val prefix = WA_NAME.find(fileName)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
        return when {
            prefix == "PTT" -> MediaCategory.VOICE
            prefix == "STK" -> MediaCategory.STICKER
            prefix == "PTV" -> MediaCategory.VIDEO_NOTE
            mime == "image/webp" && fileName.startsWith("STK", ignoreCase = true) -> MediaCategory.STICKER
            mime.startsWith("image/gif") -> MediaCategory.GIF
            mime.startsWith("image/") -> MediaCategory.IMAGE
            mime.startsWith("video/") -> MediaCategory.VIDEO
            mime.startsWith("audio/") -> MediaCategory.AUDIO
            mime.startsWith("application/") || mime.startsWith("text/") -> MediaCategory.DOCUMENT
            else -> MediaCategory.OTHER
        }
    }

    fun direction(relativePath: String): MediaDirection {
        val segments = normalizeRelative(relativePath).split('/').map { it.lowercase(Locale.ROOT) }
        if (segments.size < 2) return MediaDirection.UNKNOWN
        // Pesan suara yang dikirim & diterima disimpan bersama di folder mingguan, tanpa subfolder "Sent".
        if (topFolder(relativePath) == "voice notes") return MediaDirection.UNKNOWN
        return if (segments.dropLast(1).drop(1).any { it == "sent" }) MediaDirection.SENT else MediaDirection.RECEIVED
    }

    /** Tanggal dari nama file WhatsApp (awal hari, zona perangkat), atau null. */
    fun dateFromName(fileName: String, zone: ZoneId): Long? {
        val digits = WA_NAME.find(fileName)?.groupValues?.get(2) ?: return null
        return runCatching {
            LocalDate.of(digits.substring(0, 4).toInt(), digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt())
                .atStartOfDay(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }

    fun sequence(fileName: String): Int? = WA_NAME.find(fileName)?.groupValues?.get(3)?.toIntOrNull()
}
