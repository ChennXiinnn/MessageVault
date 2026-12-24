package com.messagevault.app.data.repo

import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.SourceType

/** Model siap tampil (sudah didekripsi). Hanya hidup di memori, tidak pernah ditulis ke disk. */

data class ConversationSummary(
    val id: Long,
    val conversationKey: String,
    val title: String,
    val isGroup: Boolean,
    val sourcePackage: String,
    val origin: SourceType,
    val messageCount: Int,
    val lastPreview: String,
    val lastSender: String?,
    val lastOutgoing: Boolean,
    val lastTimestamp: Long,
    val decryptFailed: Boolean
)

data class ConversationHeader(
    val id: Long,
    val conversationKey: String,
    val title: String,
    val isGroup: Boolean,
    val sourcePackage: String,
    val origin: SourceType
)

data class MessageItem(
    val id: Long,
    val conversationId: Long,
    val sender: String,
    val body: String,
    val type: MessageType,
    val source: SourceType,
    val sourcePackage: String?,
    val isOutgoing: Boolean,
    val contentAvailable: Boolean,
    val originalTimestamp: Long,
    val capturedTimestamp: Long,
    val deletedStatus: DeletedStatus,
    val deletedDetectedAt: Long?,
    val isFavorite: Boolean,
    val importSource: String?,
    val attachmentName: String?,
    val isEdited: Boolean,
    val isRevision: Boolean,
    val decryptFailed: Boolean,
    val conversationTitle: String? = null,
    val conversationIsGroup: Boolean = false,
    /** Media "sekali lihat": hanya bukti penerimaan, isi tidak pernah tersedia bagi aplikasi ini. */
    val isViewOnce: Boolean = false
)

data class ContactItem(val id: Long, val name: String)

data class ImportedChatItem(
    val id: Long,
    val conversationId: Long,
    val conversationTitle: String,
    val fileName: String?,
    val fileFormat: String,
    val importedAt: Long,
    val parsedCount: Int,
    val insertedCount: Int,
    val duplicateCount: Int,
    val attachmentCount: Int,
    val firstMessageAt: Long?,
    val lastMessageAt: Long?
)

data class SearchHit(
    val messageId: Long,
    val conversationId: Long,
    val conversationTitle: String,
    val sender: String,
    val body: String,
    val type: MessageType,
    val timestamp: Long
)

enum class RecoveryCategory(val title: String) {
    REVOKED("Pesan Ditarik"),
    DELETED("Pesan Dihapus"),
    IMPORTED("Riwayat Chat Impor"),
    PERSONAL("Arsip Pribadi"),
    FAVORITES("Favorit")
}

data class RecoveryFilter(
    val from: Long = 0L,
    val to: Long = Long.MAX_VALUE,
    val contactId: Long? = null
)

/** Sumber pesan yang tercatat di kolom import_source. */
object ImportSources {
    const val NOTIFICATION = "notification_listener"
    const val EXPORT_TXT = "whatsapp_export_txt"
    const val EXPORT_ZIP = "whatsapp_export_zip"
    const val MANUAL = "manual_entry"
    const val PASTED = "pasted_text"

    fun label(value: String?): String = when (value) {
        NOTIFICATION -> "Notifikasi WhatsApp"
        EXPORT_TXT -> "File Export Chat (.txt)"
        EXPORT_ZIP -> "File Export Chat (.zip)"
        MANUAL -> "Ditambahkan manual"
        PASTED -> "Ditempel dari WhatsApp"
        null -> "-"
        else -> value
    }
}
