package com.messagevault.app.core

/** Teks ringkas untuk daftar percakapan & kartu Recovery. */
object MessagePreview {

    fun icon(type: MessageType): String = when (type) {
        MessageType.IMAGE -> "📷"
        MessageType.VIDEO -> "🎥"
        MessageType.VOICE -> "🎤"
        MessageType.AUDIO -> "🎵"
        MessageType.DOCUMENT -> "📄"
        MessageType.STICKER -> "🏷️"
        MessageType.GIF -> "🎞️"
        MessageType.CONTACT -> "👤"
        MessageType.LOCATION -> "📍"
        MessageType.POLL -> "📊"
        MessageType.MEDIA_OMITTED -> "📎"
        MessageType.DELETED_PLACEHOLDER -> "🚫"
        MessageType.HIDDEN, MessageType.REDACTED -> "🔒"
        MessageType.SYSTEM -> "ℹ️"
        else -> ""
    }

    fun text(type: MessageType, body: String?, contentAvailable: Boolean, attachmentName: String? = null): String {
        val clean = body?.trim().orEmpty()
        return when {
            type == MessageType.REDACTED -> "🔒 Isi disembunyikan Android. Buka WhatsApp untuk membacanya"
            type == MessageType.HIDDEN || !contentAvailable && type != MessageType.DELETED_PLACEHOLDER ->
                "🔒 Isi pesan tidak tersedia (disembunyikan WhatsApp)"
            type == MessageType.DELETED_PLACEHOLDER ->
                "🚫 Pesan ditarik — isi asli tidak sempat tertangkap"
            type == MessageType.MEDIA_OMITTED -> "📎 Media tidak disertakan saat ekspor"
            type.isMedia && clean.isEmpty() -> {
                val name = attachmentName?.let { " · $it" }.orEmpty()
                "${icon(type)} ${type.label}$name"
            }
            clean.isEmpty() -> "(kosong)"
            else -> clean
        }
    }
}
