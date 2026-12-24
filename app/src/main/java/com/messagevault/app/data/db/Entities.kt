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
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** Media "sekali lihat" (v2): hanya penerimaannya yang dicatat, isinya tidak pernah tersedia. */
    @ColumnInfo(name = "is_view_once", defaultValue = "0") val isViewOnce: Boolean = false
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

// =====================================================================
// v2: Story Analytics (Status), Media Manager, riwayat aktivitas
// =====================================================================

/** Satu Status milik pengguna yang daftar penontonnya pernah terbaca. */
@Entity(
    tableName = "status_posts",
    indices = [
        Index(value = ["status_key"], unique = true),
        Index(value = ["posted_at"]),
        Index(value = ["last_captured_at"])
    ]
)
data class StatusPostEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    /** HMAC dari paket + waktu unggah (atau sesi baca bila waktu unggah tidak terbaca). */
    @ColumnInfo(name = "status_key") val statusKey: String,
    @ColumnInfo(name = "source_package") val sourcePackage: String,
    /** Waktu unggah menurut layar WhatsApp; null jika tidak terbaca. */
    @ColumnInfo(name = "posted_at") val postedAt: Long?,
    /** CLOCK (jam tertulis) / RELATIVE ("5 menit lalu", perkiraan menit) / null. */
    @ColumnInfo(name = "posted_precision") val postedPrecision: String?,
    /** "posted:<menit>" atau "session:<waktu mulai baca>" (tanpa data pribadi). */
    @ColumnInfo(name = "identity") val identity: String,
    /** Jumlah penonton menurut judul "Dilihat oleh N"; null jika tidak terbaca. */
    @ColumnInfo(name = "reported_viewers") val reportedViewers: Int?,
    @ColumnInfo(name = "label_encrypted") val labelEncrypted: ByteArray?,
    @ColumnInfo(name = "first_captured_at") val firstCapturedAt: Long,
    @ColumnInfo(name = "last_captured_at") val lastCapturedAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

/** Satu penonton pada satu Status. */
@Entity(
    tableName = "status_viewers",
    foreignKeys = [
        ForeignKey(
            entity = StatusPostEntity::class,
            parentColumns = ["id"],
            childColumns = ["status_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["status_id", "viewer_key"], unique = true),
        Index(value = ["viewer_key"]),
        Index(value = ["viewed_at"])
    ]
)
data class StatusViewerEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "status_id") val statusId: Long,
    /** HMAC dari paket + nama yang dinormalisasi (sama untuk orang yang sama di semua Status). */
    @ColumnInfo(name = "viewer_key") val viewerKey: String,
    @ColumnInfo(name = "display_name_encrypted") val displayNameEncrypted: ByteArray,
    /** Waktu tayang menurut WhatsApp; null jika teks waktunya tidak dikenali. */
    @ColumnInfo(name = "viewed_at") val viewedAt: Long?,
    /** Teks waktu apa adanya dari layar (bukan data pribadi), untuk ditampilkan bila tidak terurai. */
    @ColumnInfo(name = "viewed_text") val viewedText: String?,
    /** CLOCK / RELATIVE / null, lihat [StatusPostEntity.postedPrecision]. */
    @ColumnInfo(name = "viewed_precision") val viewedPrecision: String?,
    /** true/false bila tanda suka terbaca; null = tidak diketahui. */
    @ColumnInfo(name = "liked") val liked: Boolean?,
    @ColumnInfo(name = "first_captured_at") val firstCapturedAt: Long,
    @ColumnInfo(name = "last_captured_at") val lastCapturedAt: Long
)

/** Folder media WhatsApp yang aksesnya diberikan pengguna lewat Storage Access Framework. */
@Entity(tableName = "media_trees", indices = [Index(value = ["tree_uri"], unique = true)])
data class MediaTreeEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "tree_uri") val treeUri: String,
    /** com.whatsapp / com.whatsapp.w4b, atau null bila folder lain (pencocokan pengirim tidak dijalankan). */
    @ColumnInfo(name = "source_package") val sourcePackage: String?,
    @ColumnInfo(name = "label") val label: String,
    @ColumnInfo(name = "granted_at") val grantedAt: Long,
    @ColumnInfo(name = "last_scan_at") val lastScanAt: Long?,
    @ColumnInfo(name = "last_scan_files") val lastScanFiles: Int?,
    @ColumnInfo(name = "last_error") val lastError: String?
)

/**
 * Satu file di folder media WhatsApp. Nama file disimpan apa adanya karena file aslinya memang berada di
 * penyimpanan bersama; MessageVault tidak pernah mengubah atau menghapus file WhatsApp.
 */
@Entity(
    tableName = "media_files",
    foreignKeys = [
        ForeignKey(
            entity = MediaTreeEntity::class,
            parentColumns = ["id"],
            childColumns = ["tree_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ArchivedMessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["matched_message_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["tree_id", "document_id"], unique = true),
        Index(value = ["category", "last_modified"]),
        Index(value = ["last_modified"]),
        Index(value = ["matched_message_id"]),
        Index(value = ["missing"])
    ]
)
data class MediaFileEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "tree_id") val treeId: Long,
    @ColumnInfo(name = "document_id") val documentId: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String?,
    /** MediaCategory */
    @ColumnInfo(name = "category") val category: String,
    /** MediaDirection */
    @ColumnInfo(name = "direction") val direction: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "last_modified") val lastModified: Long,
    /** Tanggal dari nama file WhatsApp (IMG-YYYYMMDD-WA…), awal hari. */
    @ColumnInfo(name = "name_date") val nameDate: Long?,
    @ColumnInfo(name = "first_seen_at") val firstSeenAt: Long,
    @ColumnInfo(name = "last_seen_at") val lastSeenAt: Long,
    /** File sudah tidak ada di folder WhatsApp (riwayatnya dipertahankan). */
    @ColumnInfo(name = "missing") val missing: Boolean = false,
    /** Notifikasi media yang dicocokkan berdasarkan waktu (lihat SenderMatcher). */
    @ColumnInfo(name = "matched_message_id") val matchedMessageId: Long? = null,
    @ColumnInfo(name = "match_method") val matchMethod: String? = null,
    @ColumnInfo(name = "backed_up_at") val backedUpAt: Long? = null,
    @ColumnInfo(name = "backup_size") val backupSize: Long? = null
)

/** Riwayat aktivitas penting (ringkasannya terenkripsi karena bisa memuat nama). */
@Entity(
    tableName = "activity_events",
    indices = [Index(value = ["occurred_at"]), Index(value = ["type", "occurred_at"])]
)
data class ActivityEventEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    /** ActivityType */
    @ColumnInfo(name = "type") val type: String,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "summary_encrypted") val summaryEncrypted: ByteArray,
    /** Id terkait (pesan, Status, atau file) untuk membuka detailnya; boleh null. */
    @ColumnInfo(name = "ref_id") val refId: Long?
)

// =====================================================================
// v3: Penyaring laporan BD (Base Control) — lihat docs/PENYARING_BD.md
// =====================================================================

/**
 * Grup WhatsApp yang dipilih pengguna untuk disaring. Pesan dari chat lain tidak pernah disaring.
 * Baris dengan [excluded] = grup yang dilepas pengguna; saat "Semua grup" menyala, grup itu tetap tidak disaring.
 */
@Entity(
    tableName = "bd_groups",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BdGroupEntity(
    @PrimaryKey @ColumnInfo(name = "conversation_id") val conversationId: Long,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    @ColumnInfo(name = "excluded", defaultValue = "0") val excluded: Boolean = false
)

/**
 * Hasil saring satu pesan dari grup terpilih. Teks, nama, unit, alasan, dan tanda disimpan terenkripsi di
 * [payloadEncrypted] (JSON); kolom polos hanya berisi waktu, kategori, dan sidik jari HMAC.
 * Baris tetap ada walau pesan aslinya terhapus dari arsip ([messageId] menjadi NULL).
 */
@Entity(
    tableName = "bd_items",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ArchivedMessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["message_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = ArchivedMessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["root_message_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = BdItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["merged_into"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["conversation_id", "message_time"]),
        Index(value = ["message_id"]),
        Index(value = ["root_message_id"]),
        Index(value = ["text_hash", "message_time"]),
        Index(value = ["merged_into"]),
        Index(value = ["shift_date", "shift"]),
        Index(value = ["copied_at"]),
        Index(value = ["sender_key", "message_time"]),
        Index(value = ["verdict", "message_time"])
    ]
)
data class BdItemEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    /** Pesan arsip yang teksnya dipakai (versi terbaru bila diedit); NULL bila pesan aslinya sudah terhapus. */
    @ColumnInfo(name = "message_id") val messageId: Long?,
    /** Pesan pertama (sebelum diedit), untuk menemukan laporan ini saat versi suntingannya datang. */
    @ColumnInfo(name = "root_message_id") val rootMessageId: Long?,
    /** HMAC nama pengirim (untuk saran unit & aturan hasil belajar). */
    @ColumnInfo(name = "sender_key") val senderKey: String,
    /** Waktu kirim WhatsApp. */
    @ColumnInfo(name = "message_time") val messageTime: Long,
    /** Tanggal shift yyyy-MM-dd (bagian 9.4). */
    @ColumnInfo(name = "shift_date") val shiftDate: String,
    /** DAY / NIGHT */
    @ColumnInfo(name = "shift") val shift: String,
    /** Hasil penyaring: LAPORAN / CEK / OBROLAN. */
    @ColumnInfo(name = "verdict") val verdict: String,
    /** Keputusan pengguna (selalu menang): LAPORAN / BUKAN (bukan laporan) / HAPUS (laporannya salah) / NULL. */
    @ColumnInfo(name = "user_verdict") val userVerdict: String?,
    /** BD / CONTINUE / RFU / RUNNING / BELUM_TERTULIS (unit pertama). */
    @ColumnInfo(name = "status") val status: String,
    /** BREAKDOWN / GREASING / INSPEKSI / SERVICE / MIDLIFE / ROLLING_TYRE / SCHEDULE */
    @ColumnInfo(name = "job") val job: String,
    @ColumnInfo(name = "payload_encrypted") val payloadEncrypted: ByteArray,
    /** HMAC huruf & angka teks (pengenal "pesan sama" lintas grup, 9.5). */
    @ColumnInfo(name = "text_hash") val textHash: String,
    /** NOTIFICATION / IMPORT (pesan yang baru diketahui dari Cek kelengkapan). */
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "edited") val edited: Boolean = false,
    /** Pengguna tetap ingin menyalin laporan yang ditarik pengirim. */
    @ColumnInfo(name = "keep_revoked") val keepRevoked: Boolean = false,
    /** Digabung ke laporan lain (pesan sama di grup lain, atau foto + rincian di pesan berikutnya). */
    @ColumnInfo(name = "merged_into") val mergedInto: Long? = null,
    @ColumnInfo(name = "copied_at") val copiedAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

/**
 * Koreksi pengguna yang dikelompokkan per pengirim + bentuk pesan (9.9). Setelah 3 koreksi serupa,
 * aplikasi MENAWARKAN aturan; aturan baru berlaku setelah pengguna menyetujuinya (state ACTIVE).
 */
@Entity(
    tableName = "bd_rules",
    indices = [Index(value = ["sender_key", "shape_hash", "action"], unique = true), Index(value = ["state"])]
)
data class BdRuleEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "sender_key") val senderKey: String,
    @ColumnInfo(name = "shape_hash") val shapeHash: String,
    /** LAPORAN (selalu laporan) / BUKAN (abaikan). */
    @ColumnInfo(name = "action") val action: String,
    /** COUNTING / SUGGESTED / ACTIVE / DISMISSED */
    @ColumnInfo(name = "state") val state: String,
    @ColumnInfo(name = "corrections") val corrections: Int,
    @ColumnInfo(name = "sender_encrypted") val senderEncrypted: ByteArray,
    @ColumnInfo(name = "shape_encrypted") val shapeEncrypted: ByteArray,
    /** Contoh pesan terakhir yang dikoreksi (ditampilkan saat aturan ditawarkan). */
    @ColumnInfo(name = "example_encrypted") val exampleEncrypted: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

/**
 * Pelajaran AI: satu pesan yang pernah dikoreksi pengguna. Teksnya terenkripsi; dipakai untuk menilai pesan
 * yang mirip, bisa dilihat dan dihapus di Pengaturan BD.
 */
@Entity(
    tableName = "bd_lessons",
    indices = [Index(value = ["text_hash"], unique = true), Index(value = ["created_at"])]
)
data class BdLessonEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    /** HMAC huruf & angka teks: koreksi baru atas teks yang sama menggantikan yang lama. */
    @ColumnInfo(name = "text_hash") val textHash: String,
    /** true = "ini laporan"; false = "bukan laporan". */
    @ColumnInfo(name = "is_report") val isReport: Boolean,
    @ColumnInfo(name = "text_encrypted") val textEncrypted: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** Jenis yang dipilih pengguna (nama BdIntent: BD, CONT, RFU, RUN, SERV, GREAS); NULL = hanya "laporan" atau "bukan". */
    @ColumnInfo(name = "intent") val intent: String? = null
)

// =====================================================================
// v5: Asisten yang belajar di HP — lihat docs/ASISTEN.md
// =====================================================================

/** Satu isian yang dibetulkan pengguna (mis. lokasinya "CE3"). Teks dan nilainya terenkripsi. */
@Entity(
    tableName = "bd_field_lessons",
    indices = [Index(value = ["text_hash", "part"], unique = true), Index(value = ["created_at"])]
)
data class BdFieldLessonEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "text_hash") val textHash: String,
    /** Nama BdPart: PROBLEM, TINDAKAN, LOKASI, … */
    @ColumnInfo(name = "part") val part: String,
    @ColumnInfo(name = "value_encrypted") val valueEncrypted: ByteArray,
    @ColumnInfo(name = "text_encrypted") val textEncrypted: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

/**
 * Hitungan per hari untuk menilai ketepatan asisten: hanya angka, tanpa isi pesan. Hari yang laporannya masih lengkap
 * dihitung langsung dari bd_items; hari yang lebih lama memakai angka yang disimpan di sini.
 */
@Entity(tableName = "bd_daily")
data class BdDailyEntity(
    /** yyyy-MM-dd */
    @PrimaryKey @ColumnInfo(name = "day") val day: String,
    /** Pesan grup yang dibaca. */
    @ColumnInfo(name = "read_count") val read: Int = 0,
    @ColumnInfo(name = "reports") val reports: Int = 0,
    /** Keputusan asisten yang sudah diperiksa pengguna, dan yang ternyata benar. */
    @ColumnInfo(name = "checked") val checked: Int = 0,
    @ColumnInfo(name = "right_count") val right: Int = 0
)

/** Rapor satu kali belajar, termasuk yang hasilnya dibuang karena tidak lulus ujian. */
@Entity(tableName = "bd_trainings", indices = [Index(value = ["created_at"]), Index(value = ["active"])])
data class BdTrainingEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "accepted") val accepted: Boolean,
    /** Kemampuan yang sedang dipakai; paling banyak satu baris. */
    @ColumnInfo(name = "active") val active: Boolean,
    @ColumnInfo(name = "own") val own: Int,
    @ColumnInfo(name = "own_before") val ownBefore: Int,
    @ColumnInfo(name = "own_after") val ownAfter: Int,
    @ColumnInfo(name = "exam") val exam: Int,
    @ColumnInfo(name = "exam_before") val examBefore: Int,
    @ColumnInfo(name = "exam_after") val examAfter: Int,
    @ColumnInfo(name = "fields") val fields: Int,
    @ColumnInfo(name = "fields_before") val fieldsBefore: Int,
    @ColumnInfo(name = "fields_after") val fieldsAfter: Int,
    @ColumnInfo(name = "note") val note: String,
    /** Bobot hasil belajar (BdSkill), terenkripsi; NULL bila tidak dipakai atau sudah lama. */
    @ColumnInfo(name = "skill_encrypted") val skillEncrypted: ByteArray?
)
