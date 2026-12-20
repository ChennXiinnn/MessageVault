package com.messagevault.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Skema database MessageVault (Room, versi 1).
 *
 * Semua teks sensitif (isi pesan, nama pengirim, judul percakapan, nama file) disimpan
 * sebagai BLOB terenkripsi AES-256-GCM (lihat CryptoManager). Kolom yang tidak sensitif
 * (waktu, jenis, status) disimpan polos agar bisa difilter & diindeks oleh SQLite.
 * Kolom *_key / dedup_hash berisi HMAC-SHA256, bukan teks asli.
 */

@Entity(
    tableName = "conversations",
    indices = [
        Index(value = ["conversation_key"], unique = true),
        Index(value = ["last_message_at"]),
        Index(value = ["source_package"])
    ]
)
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    /** HMAC dari bahan kunci percakapan (shortcutId WhatsApp atau judul). */
    @ColumnInfo(name = "conversation_key") val conversationKey: String,
    /** Bahan kunci terenkripsi — diperlukan agar backup bisa dipulihkan di HP lain. */
    @ColumnInfo(name = "key_source_encrypted") val keySourceEncrypted: ByteArray,
    @ColumnInfo(name = "title_encrypted") val titleEncrypted: ByteArray,
    @ColumnInfo(name = "is_group") val isGroup: Boolean,
    /** com.whatsapp / com.whatsapp.w4b / import / manual / messagevault.simulation */
    @ColumnInfo(name = "source_package") val sourcePackage: String,
    /** SourceType saat percakapan pertama kali dibuat. */
    @ColumnInfo(name = "origin") val origin: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "last_message_at") val lastMessageAt: Long
)

@Entity(
    tableName = "contacts",
    indices = [Index(value = ["contact_key"], unique = true)]
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    /** HMAC dari nama pengirim yang dinormalisasi. */
    @ColumnInfo(name = "contact_key") val contactKey: String,
    @ColumnInfo(name = "display_name_encrypted") val displayNameEncrypted: ByteArray,
    @ColumnInfo(name = "is_self") val isSelf: Boolean = false,
    @ColumnInfo(name = "first_seen_at") val firstSeenAt: Long,
    @ColumnInfo(name = "last_seen_at") val lastSeenAt: Long
)

@Entity(
    tableName = "imported_chats",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["conversation_id"]),
        Index(value = ["file_fingerprint"]),
        Index(value = ["imported_at"])
    ]
)
data class ImportedChatEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    @ColumnInfo(name = "file_name_encrypted") val fileNameEncrypted: ByteArray?,
    /** HMAC isi file, untuk memberi tahu jika file yang sama pernah diimpor. */
    @ColumnInfo(name = "file_fingerprint") val fileFingerprint: String,
    /** "whatsapp_export_txt" atau "whatsapp_export_zip" */
    @ColumnInfo(name = "file_format") val fileFormat: String,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
    @ColumnInfo(name = "parsed_count") val parsedCount: Int,
    @ColumnInfo(name = "inserted_count") val insertedCount: Int,
    @ColumnInfo(name = "duplicate_count") val duplicateCount: Int,
    @ColumnInfo(name = "attachment_count") val attachmentCount: Int,
    @ColumnInfo(name = "first_message_at") val firstMessageAt: Long?,
    @ColumnInfo(name = "last_message_at") val lastMessageAt: Long?,
    @ColumnInfo(name = "date_order") val dateOrder: String,
    @ColumnInfo(name = "self_name_encrypted") val selfNameEncrypted: ByteArray?
)

@Entity(
    tableName = "archived_messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ContactEntity::class,
            parentColumns = ["id"],
            childColumns = ["contact_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = ImportedChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["imported_chat_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["dedup_hash"], unique = true),
        Index(value = ["conversation_id", "original_timestamp"]),
        Index(value = ["contact_id"]),
        Index(value = ["imported_chat_id"]),
        Index(value = ["deleted_status", "original_timestamp"]),
        Index(value = ["source_type", "original_timestamp"]),
        Index(value = ["is_favorite"]),
        Index(value = ["captured_timestamp"])
    ]
)
data class ArchivedMessageEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    @ColumnInfo(name = "contact_id") val contactId: Long?,
    @ColumnInfo(name = "sender_name_encrypted") val senderNameEncrypted: ByteArray,
    /** Null jika isi pesan tidak tersedia (disembunyikan WhatsApp). */
    @ColumnInfo(name = "message_body_encrypted") val messageBodyEncrypted: ByteArray?,
    /** MessageType */
    @ColumnInfo(name = "message_type") val messageType: String,
    /** SourceType: NOTIFICATION / IMPORT / MANUAL */
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "source_package") val sourcePackage: String?,
    @ColumnInfo(name = "is_outgoing") val isOutgoing: Boolean,
    @ColumnInfo(name = "content_available") val contentAvailable: Boolean,
    /** Waktu pesan menurut WhatsApp / file ekspor. */
    @ColumnInfo(name = "original_timestamp") val originalTimestamp: Long,
    /** Waktu MessageVault menangkap/mengimpor pesan. */
    @ColumnInfo(name = "captured_timestamp") val capturedTimestamp: Long,
    /** DeletedStatus */
    @ColumnInfo(name = "deleted_status") val deletedStatus: String,
    @ColumnInfo(name = "deleted_detected_at") val deletedDetectedAt: Long?,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean = false,
    /** notification_listener / whatsapp_export_txt / whatsapp_export_zip / manual_entry */
    @ColumnInfo(name = "import_source") val importSource: String?,
    @ColumnInfo(name = "imported_chat_id") val importedChatId: Long?,
    @ColumnInfo(name = "attachment_name_encrypted") val attachmentNameEncrypted: ByteArray?,
    @ColumnInfo(name = "is_edited") val isEdited: Boolean = false,
    /** Urutan pesan identik di file impor (bagian dari sidik jari anti-duplikat). */
    @ColumnInfo(name = "sequence_index") val sequenceIndex: Int = 0,
    /** Jika pesan ini versi baru (diedit) dari pesan lain di arsip. */
    @ColumnInfo(name = "revision_of_id") val revisionOfId: Long? = null,
    @ColumnInfo(name = "dedup_hash") val dedupHash: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(tableName = "app_settings")
data class AppSettingEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "value") val value: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(
    tableName = "backup_history",
    indices = [Index(value = ["created_at"])]
)
data class BackupHistoryEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    /** EXPORT / IMPORT_MERGE / RESTORE_REPLACE */
    @ColumnInfo(name = "operation") val operation: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "file_label") val fileLabel: String?,
    @ColumnInfo(name = "message_count") val messageCount: Int,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long?,
    /** SUCCESS / FAILED */
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "error_message") val errorMessage: String?
)
