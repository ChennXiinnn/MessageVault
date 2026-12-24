package com.messagevault.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Hasil query gabungan
// ---------------------------------------------------------------------------

data class ConversationSummaryRow(
    @Embedded val conversation: ConversationEntity,
    @ColumnInfo(name = "msg_count") val messageCount: Int,
    @ColumnInfo(name = "last_body") val lastBody: ByteArray?,
    @ColumnInfo(name = "last_sender") val lastSender: ByteArray?,
    @ColumnInfo(name = "last_type") val lastType: String?,
    @ColumnInfo(name = "last_outgoing") val lastOutgoing: Boolean?,
    @ColumnInfo(name = "last_content_available") val lastContentAvailable: Boolean?,
    @ColumnInfo(name = "last_ts") val lastTimestamp: Long?
)

data class MessageWithConversation(
    @Embedded val message: ArchivedMessageEntity,
    @ColumnInfo(name = "conv_title") val conversationTitle: ByteArray,
    @ColumnInfo(name = "conv_is_group") val conversationIsGroup: Boolean
)

data class SearchRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    @ColumnInfo(name = "sender_name_encrypted") val senderNameEncrypted: ByteArray,
    @ColumnInfo(name = "message_body_encrypted") val messageBodyEncrypted: ByteArray?,
    @ColumnInfo(name = "original_timestamp") val originalTimestamp: Long,
    @ColumnInfo(name = "message_type") val messageType: String
)

data class ImportedChatWithTitle(
    @Embedded val chat: ImportedChatEntity,
    @ColumnInfo(name = "conv_title") val conversationTitle: ByteArray
)

data class ArchiveStats(
    @ColumnInfo(name = "total_messages") val totalMessages: Int,
    @ColumnInfo(name = "total_senders") val totalSenders: Int,
    @ColumnInfo(name = "total_groups") val totalGroups: Int,
    @ColumnInfo(name = "total_conversations") val totalConversations: Int,
    @ColumnInfo(name = "deleted_after_archive") val deletedAfterArchive: Int,
    @ColumnInfo(name = "revoked_detected") val revokedDetected: Int,
    @ColumnInfo(name = "possibly_revoked") val possiblyRevoked: Int,
    @ColumnInfo(name = "user_marked_deleted") val userMarkedDeleted: Int,
    @ColumnInfo(name = "notification_messages") val notificationMessages: Int,
    @ColumnInfo(name = "imported_messages") val importedMessages: Int,
    @ColumnInfo(name = "manual_messages") val manualMessages: Int,
    @ColumnInfo(name = "own_messages") val ownMessages: Int,
    @ColumnInfo(name = "favorite_messages") val favoriteMessages: Int,
    @ColumnInfo(name = "hidden_messages") val hiddenMessages: Int,
    @ColumnInfo(name = "last_capture_at") val lastCaptureAt: Long?
) {
    companion object {
        val EMPTY = ArchiveStats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, null)
    }
}

// ---------------------------------------------------------------------------
// DAO
// ---------------------------------------------------------------------------

@Dao
interface ConversationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ConversationEntity): Long

    @Query("SELECT * FROM conversations WHERE conversation_key = :key LIMIT 1")
    suspend fun findByKey(key: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun getById(id: Long): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observeById(id: Long): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations ORDER BY last_message_at DESC")
    suspend fun getAll(): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE source_package = :pkg")
    suspend fun getByPackage(pkg: String): List<ConversationEntity>

    @Query("UPDATE conversations SET title_encrypted = :title WHERE id = :id")
    suspend fun updateTitle(id: Long, title: ByteArray)

    @Query("UPDATE conversations SET is_group = 1 WHERE id = :id")
    suspend fun markGroup(id: Long)

    @Query("UPDATE conversations SET last_message_at = MAX(last_message_at, :timestamp) WHERE id = :id")
    suspend fun touch(id: Long, timestamp: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM conversations WHERE source_package = :pkg")
    suspend fun deleteByPackage(pkg: String): Int

    /** Grup yang dipilih untuk dibaca tetap ada walaupun belum atau sudah tidak punya pesan, supaya pilihannya tidak hilang. */
    @Query(
        """DELETE FROM conversations WHERE id NOT IN (SELECT DISTINCT conversation_id FROM archived_messages)
        AND id NOT IN (SELECT conversation_id FROM bd_groups WHERE excluded = 0)"""
    )
    suspend fun deleteEmpty(): Int

    @Query(
        """
        SELECT c.*,
            (SELECT COUNT(*) FROM archived_messages WHERE conversation_id = c.id) AS msg_count,
            m.message_body_encrypted AS last_body,
            m.sender_name_encrypted AS last_sender,
            m.message_type AS last_type,
            m.is_outgoing AS last_outgoing,
            m.content_available AS last_content_available,
            m.original_timestamp AS last_ts
        FROM conversations c
        LEFT JOIN archived_messages m ON m.id = (
            SELECT id FROM archived_messages
            WHERE conversation_id = c.id
            ORDER BY original_timestamp DESC, id DESC
            LIMIT 1
        )
        WHERE m.id IS NOT NULL
        ORDER BY m.original_timestamp DESC
        """
    )
    fun observeSummaries(): Flow<List<ConversationSummaryRow>>
}

@Dao
interface ContactDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ContactEntity): Long

    @Query("SELECT * FROM contacts WHERE contact_key = :key LIMIT 1")
    suspend fun findByKey(key: String): ContactEntity?

    @Query("UPDATE contacts SET last_seen_at = MAX(last_seen_at, :timestamp) WHERE id = :id")
    suspend fun touch(id: Long, timestamp: Long)

    @Query("SELECT * FROM contacts WHERE is_self = 0 ORDER BY last_seen_at DESC")
    fun observeOthers(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts")
    suspend fun getAll(): List<ContactEntity>

    @Query("DELETE FROM contacts WHERE id NOT IN (SELECT DISTINCT contact_id FROM archived_messages WHERE contact_id IS NOT NULL)")
    suspend fun deleteUnused(): Int
}

@Dao
interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ArchivedMessageEntity): Long

    /** Riwayat notifikasi media yang diterima (v2, Media Manager). */
    @Query(
        """SELECT m.*, c.title_encrypted AS conv_title, c.is_group AS conv_is_group, c.conversation_key AS conv_key
        FROM archived_messages m JOIN conversations c ON c.id = m.conversation_id
        WHERE m.source_type = 'NOTIFICATION' AND m.is_outgoing = 0 AND m.message_type IN (:types)
        AND (:viewOnceOnly = 0 OR m.is_view_once = 1)
        ORDER BY m.original_timestamp DESC LIMIT :limit"""
    )
    fun observeMediaNotifications(types: List<String>, viewOnceOnly: Boolean, limit: Int): Flow<List<MediaNotificationRow>>

    @Query(
        """SELECT id, message_type, original_timestamp, source_package, is_outgoing, is_view_once
        FROM archived_messages
        WHERE source_type = 'NOTIFICATION' AND message_type IN (:types) AND original_timestamp BETWEEN :from AND :to"""
    )
    suspend fun mediaCandidates(types: List<String>, from: Long, to: Long): List<MediaCandidateRow>

    @Query("SELECT COUNT(*) FROM archived_messages WHERE is_view_once = 1")
    fun observeViewOnceCount(): Flow<Int>

    @Query(
        """SELECT m.*, c.title_encrypted AS conv_title, c.is_group AS conv_is_group, c.conversation_key AS conv_key
        FROM archived_messages m JOIN conversations c ON c.id = m.conversation_id WHERE m.id = :id"""
    )
    fun observeWithConversation(id: Long): Flow<MediaNotificationRow?>

    @Query(
        """SELECT original_timestamp FROM archived_messages
        WHERE source_type = 'NOTIFICATION' AND is_outgoing = 0 AND original_timestamp >= :from"""
    )
    fun observeIncomingTimestampsSince(from: Long): Flow<List<Long>>

    @Query("SELECT * FROM archived_messages WHERE id = :id")
    suspend fun getById(id: Long): ArchivedMessageEntity?

    @Query(
        """
        SELECT * FROM archived_messages
        WHERE conversation_id = :conversationId
        ORDER BY original_timestamp ASC, sequence_index ASC, id ASC
        """
    )
    fun observeByConversation(conversationId: Long): Flow<List<ArchivedMessageEntity>>

    @Query(
        """
        SELECT * FROM archived_messages
        WHERE conversation_id = :conversationId
        ORDER BY original_timestamp ASC, sequence_index ASC, id ASC
        """
    )
    suspend fun getByConversation(conversationId: Long): List<ArchivedMessageEntity>

    /** Kandidat pesan asli untuk placeholder "pesan ini telah dihapus" dengan waktu yang sama. */
    @Query(
        """
        SELECT * FROM archived_messages
        WHERE conversation_id = :conversationId
          AND original_timestamp = :timestamp
          AND message_type != 'DELETED_PLACEHOLDER'
          AND message_type != 'HIDDEN'
        ORDER BY id ASC
        """
    )
    suspend fun findAtTimestamp(conversationId: Long, timestamp: Long): List<ArchivedMessageEntity>

    @Query(
        """
        UPDATE archived_messages
        SET deleted_status = :status, deleted_detected_at = :detectedAt
        WHERE dedup_hash IN (:hashes) AND deleted_status IN (:fromStatuses)
        """
    )
    suspend fun updateStatusByHashes(hashes: List<String>, status: String, detectedAt: Long?, fromStatuses: List<String>): Int

    @Query("UPDATE archived_messages SET deleted_status = :status, deleted_detected_at = :detectedAt WHERE id IN (:ids)")
    suspend fun updateStatusByIds(ids: List<Long>, status: String, detectedAt: Long?): Int

    @Query(
        """
        UPDATE archived_messages SET deleted_status = :status, deleted_detected_at = :detectedAt
        WHERE conversation_id = :conversationId AND deleted_status = 'NONE'
        """
    )
    suspend fun markConversationStatus(conversationId: Long, status: String, detectedAt: Long): Int

    @Query("UPDATE archived_messages SET revision_of_id = :originalId WHERE id = :id")
    suspend fun setRevisionOf(id: Long, originalId: Long)

    @Query("UPDATE archived_messages SET is_favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("DELETE FROM archived_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        """
        SELECT m.*, c.title_encrypted AS conv_title, c.is_group AS conv_is_group
        FROM archived_messages m
        JOIN conversations c ON c.id = m.conversation_id
        WHERE m.deleted_status IN (:statuses)
          AND m.original_timestamp BETWEEN :from AND :to
          AND (:contactId IS NULL OR m.contact_id = :contactId)
        ORDER BY m.original_timestamp DESC, m.id DESC
        LIMIT :limit
        """
    )
    fun observeByStatuses(statuses: List<String>, from: Long, to: Long, contactId: Long?, limit: Int): Flow<List<MessageWithConversation>>

    @Query(
        """
        SELECT m.*, c.title_encrypted AS conv_title, c.is_group AS conv_is_group
        FROM archived_messages m
        JOIN conversations c ON c.id = m.conversation_id
        WHERE m.source_type = :sourceType
          AND m.original_timestamp BETWEEN :from AND :to
          AND (:contactId IS NULL OR m.contact_id = :contactId)
        ORDER BY m.original_timestamp DESC, m.id DESC
        LIMIT :limit
        """
    )
    fun observeBySource(sourceType: String, from: Long, to: Long, contactId: Long?, limit: Int): Flow<List<MessageWithConversation>>

    @Query(
        """
        SELECT m.*, c.title_encrypted AS conv_title, c.is_group AS conv_is_group
        FROM archived_messages m
        JOIN conversations c ON c.id = m.conversation_id
        WHERE (m.is_outgoing = 1 OR m.source_type = 'MANUAL')
          AND m.original_timestamp BETWEEN :from AND :to
          AND (:contactId IS NULL OR m.contact_id = :contactId)
        ORDER BY m.original_timestamp DESC, m.id DESC
        LIMIT :limit
        """
    )
    fun observeOwnArchive(from: Long, to: Long, contactId: Long?, limit: Int): Flow<List<MessageWithConversation>>

    @Query(
        """
        SELECT m.*, c.title_encrypted AS conv_title, c.is_group AS conv_is_group
        FROM archived_messages m
        JOIN conversations c ON c.id = m.conversation_id
        WHERE m.is_favorite = 1
        ORDER BY m.original_timestamp DESC, m.id DESC
        LIMIT :limit
        """
    )
    fun observeFavorites(limit: Int): Flow<List<MessageWithConversation>>

    @Query(
        """
        SELECT id, conversation_id, sender_name_encrypted, message_body_encrypted, original_timestamp, message_type
        FROM archived_messages WHERE id > :afterId ORDER BY id ASC LIMIT :limit
        """
    )
    suspend fun searchRowsAfter(afterId: Long, limit: Int): List<SearchRow>

    @Query("SELECT id FROM archived_messages")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM archived_messages ORDER BY id ASC LIMIT :limit OFFSET :offset")
    suspend fun page(limit: Int, offset: Int): List<ArchivedMessageEntity>

    @Query("SELECT COUNT(*) FROM archived_messages")
    suspend fun count(): Int

    @Query(
        """
        DELETE FROM archived_messages
        WHERE original_timestamp < :cutoff
          AND is_favorite = 0
          AND (:keepDeleted = 0 OR deleted_status = 'NONE')
        """
    )
    suspend fun deleteOlderThan(cutoff: Long, keepDeleted: Boolean): Int

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM archived_messages) AS total_messages,
            (SELECT COUNT(DISTINCT contact_id) FROM archived_messages
                WHERE is_outgoing = 0 AND contact_id IS NOT NULL AND message_type != 'HIDDEN') AS total_senders,
            (SELECT COUNT(*) FROM conversations WHERE is_group = 1) AS total_groups,
            (SELECT COUNT(*) FROM conversations) AS total_conversations,
            (SELECT COUNT(*) FROM archived_messages WHERE deleted_status != 'NONE') AS deleted_after_archive,
            (SELECT COUNT(*) FROM archived_messages WHERE deleted_status = 'REVOKED_DETECTED') AS revoked_detected,
            (SELECT COUNT(*) FROM archived_messages WHERE deleted_status = 'POSSIBLY_REVOKED') AS possibly_revoked,
            (SELECT COUNT(*) FROM archived_messages WHERE deleted_status = 'USER_MARKED_DELETED') AS user_marked_deleted,
            (SELECT COUNT(*) FROM archived_messages WHERE source_type = 'NOTIFICATION') AS notification_messages,
            (SELECT COUNT(*) FROM archived_messages WHERE source_type = 'IMPORT') AS imported_messages,
            (SELECT COUNT(*) FROM archived_messages WHERE source_type = 'MANUAL') AS manual_messages,
            (SELECT COUNT(*) FROM archived_messages WHERE is_outgoing = 1) AS own_messages,
            (SELECT COUNT(*) FROM archived_messages WHERE is_favorite = 1) AS favorite_messages,
            (SELECT COUNT(*) FROM archived_messages WHERE message_type = 'HIDDEN') AS hidden_messages,
            (SELECT MAX(captured_timestamp) FROM archived_messages WHERE source_type = 'NOTIFICATION') AS last_capture_at
        """
    )
    fun observeStats(): Flow<ArchiveStats>
}

@Dao
interface ImportedChatDao {
    @Insert
    suspend fun insert(entity: ImportedChatEntity): Long

    @Query(
        """
        UPDATE imported_chats SET inserted_count = :inserted, duplicate_count = :duplicates
        WHERE id = :id
        """
    )
    suspend fun updateCounts(id: Long, inserted: Int, duplicates: Int)

    @Query("SELECT * FROM imported_chats WHERE file_fingerprint = :fingerprint ORDER BY imported_at DESC LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): ImportedChatEntity?

    @Query(
        """
        SELECT * FROM imported_chats
        WHERE conversation_id = :conversationId AND imported_at = :importedAt AND parsed_count = :parsedCount
        LIMIT 1
        """
    )
    suspend fun findSame(conversationId: Long, importedAt: Long, parsedCount: Int): ImportedChatEntity?

    @Query("SELECT * FROM imported_chats ORDER BY id ASC")
    suspend fun getAll(): List<ImportedChatEntity>

    @Query(
        """
        SELECT i.*, c.title_encrypted AS conv_title
        FROM imported_chats i
        JOIN conversations c ON c.id = i.conversation_id
        ORDER BY i.imported_at DESC
        """
    )
    fun observeWithTitles(): Flow<List<ImportedChatWithTitle>>
}

@Dao
interface AppSettingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppSettingEntity)

    @Query("SELECT * FROM app_settings WHERE `key` = :key")
    suspend fun get(key: String): AppSettingEntity?

    @Query("SELECT * FROM app_settings")
    suspend fun getAll(): List<AppSettingEntity>
}

@Dao
interface BackupHistoryDao {
    @Insert
    suspend fun insert(entity: BackupHistoryEntity): Long

    @Query("SELECT * FROM backup_history ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<BackupHistoryEntity>>

    @Query("SELECT * FROM backup_history WHERE operation = 'EXPORT' AND status = 'SUCCESS' ORDER BY created_at DESC LIMIT 1")
    fun observeLastExport(): Flow<BackupHistoryEntity?>
}
