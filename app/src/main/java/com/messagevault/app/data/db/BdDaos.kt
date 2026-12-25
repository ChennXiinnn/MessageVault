package com.messagevault.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Grup percakapan yang bisa dipilih untuk Penyaring BD. */
data class BdGroupChoiceRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "title_encrypted") val titleEncrypted: ByteArray,
    @ColumnInfo(name = "source_package") val sourcePackage: String,
    @ColumnInfo(name = "last_message_at") val lastMessageAt: Long,
    @ColumnInfo(name = "selected") val selected: Boolean
)

/** Judul satu percakapan grup, untuk mencocokkan grup yang sama. */
data class GroupTitleRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "title_encrypted") val titleEncrypted: ByteArray,
    @ColumnInfo(name = "source_package") val sourcePackage: String
)

/** [live] = grup terpilih yang notifikasinya sudah pernah masuk; [waiting] = dipilih lewat nama atau Ekspor chat. */
data class GroupCountsRow(
    @ColumnInfo(name = "live") val live: Int,
    @ColumnInfo(name = "waiting") val waiting: Int
)

/** Satu laporan beserta status pesan aslinya (ditarik/tidak) dan judul grupnya. */
data class BdItemRow(
    @Embedded val item: BdItemEntity,
    @ColumnInfo(name = "msg_deleted") val messageDeletedStatus: String?,
    @ColumnInfo(name = "root_deleted") val rootDeletedStatus: String?,
    @ColumnInfo(name = "group_title") val groupTitleEncrypted: ByteArray?
)

/** Baris yang digabung ke laporan lain (pesan sama di grup lain / foto + rincian). */
data class BdMergedRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "merged_into") val mergedInto: Long,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    @ColumnInfo(name = "message_time") val messageTime: Long,
    @ColumnInfo(name = "text_hash") val textHash: String,
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "group_title") val groupTitleEncrypted: ByteArray?
)

@Dao
interface BdDao {
    // ------------------------------------------------------------------ grup terpilih

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putGroup(entity: BdGroupEntity)

    @Query("SELECT * FROM bd_groups")
    suspend fun allGroups(): List<BdGroupEntity>

    /** Baris pilihan grup ini: null = belum pernah dipilih; excluded = dilepas pengguna. */
    @Query("SELECT * FROM bd_groups WHERE conversation_id = :conversationId")
    suspend fun group(conversationId: Long): BdGroupEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM bd_groups WHERE conversation_id = :conversationId AND excluded = 0)")
    suspend fun isGroupSelected(conversationId: Long): Boolean

    @Query("SELECT COUNT(*) FROM bd_groups WHERE excluded = 0")
    fun observeGroupCount(): Flow<Int>

    @Query(
        """SELECT COALESCE(SUM(c.source_package NOT IN ('import', 'manual')), 0) AS live, COALESCE(SUM(c.source_package IN ('import', 'manual')), 0) AS waiting
        FROM bd_groups g JOIN conversations c ON c.id = g.conversation_id WHERE g.excluded = 0"""
    )
    fun observeGroupCounts(): Flow<GroupCountsRow>

    @Query(
        """SELECT c.id, c.title_encrypted, c.source_package FROM conversations c JOIN bd_groups g ON g.conversation_id = c.id
        WHERE g.excluded = 0 AND c.is_group = 1"""
    )
    suspend fun chosenTitles(): List<GroupTitleRow>

    @Query("SELECT id, title_encrypted, source_package FROM conversations WHERE is_group = 1")
    suspend fun groupTitles(): List<GroupTitleRow>

    /** Grup dari notifikasi yang belum pernah dipilih maupun dilepas pengguna. */
    @Query(
        """SELECT c.id, c.title_encrypted, c.source_package FROM conversations c WHERE c.is_group = 1 AND c.source_package IN ('com.whatsapp', 'com.whatsapp.w4b')
        AND NOT EXISTS(SELECT 1 FROM bd_groups g WHERE g.conversation_id = c.id)"""
    )
    suspend fun undecidedLiveGroups(): List<GroupTitleRow>

    @Query("SELECT COUNT(*) FROM archived_messages WHERE conversation_id = :conversationId")
    suspend fun messageCount(conversationId: Long): Int

    /** Semua percakapan grup yang belum disaring (untuk "Semua grup"). */
    @Query(
        """SELECT c.id FROM conversations c WHERE c.is_group = 1 AND c.source_package != :except
        AND NOT EXISTS(SELECT 1 FROM bd_groups g WHERE g.conversation_id = c.id AND g.excluded = 0)
        ORDER BY c.last_message_at DESC"""
    )
    suspend fun unselectedGroupIds(except: String): List<Long>

    @Query(
        """SELECT c.id, c.title_encrypted, c.source_package, c.last_message_at,
        EXISTS(SELECT 1 FROM bd_groups g WHERE g.conversation_id = c.id AND g.excluded = 0) AS selected
        FROM conversations c WHERE c.is_group = 1 ORDER BY selected DESC, c.last_message_at DESC"""
    )
    fun observeGroupChoices(): Flow<List<BdGroupChoiceRow>>

    // ------------------------------------------------------------------ laporan

    @Insert
    suspend fun insertItem(entity: BdItemEntity): Long

    @Update
    suspend fun updateItem(entity: BdItemEntity)

    @Query("SELECT * FROM bd_items WHERE id = :id")
    suspend fun item(id: Long): BdItemEntity?

    @Query("SELECT * FROM bd_items WHERE id IN (:ids)")
    suspend fun items(ids: List<Long>): List<BdItemEntity>

    /** Semua pesan berteks sama yang masih tersimpan, disaring atau tidak. */
    @Query("SELECT * FROM bd_items WHERE text_hash = :textHash AND merged_into IS NULL ORDER BY message_time DESC")
    suspend fun itemsByText(textHash: String): List<BdItemEntity>

    /** Laporan yang sudah dibuat untuk pesan ini (sebagai versi terbaru atau versi pertama). */
    @Query("SELECT * FROM bd_items WHERE message_id = :messageId OR root_message_id = :messageId ORDER BY id ASC LIMIT 1")
    suspend fun itemForMessage(messageId: Long): BdItemEntity?

    /** Laporan lain dengan teks sama (huruf & angka) dalam rentang waktu, untuk digabung (9.5). */
    @Query(
        """SELECT * FROM bd_items WHERE text_hash = :textHash AND message_time BETWEEN :from AND :to
        AND merged_into IS NULL AND (user_verdict = 'LAPORAN' OR verdict IN ('LAPORAN', 'CEK'))
        ORDER BY message_time ASC, id ASC"""
    )
    suspend fun sameTextItems(textHash: String, from: Long, to: Long): List<BdItemEntity>

    /** Semua laporan di grup yang dibaca dalam rentang waktu, untuk mencari laporan yang dibalas. */
    @Query(
        """SELECT i.* FROM bd_items i JOIN bd_groups g ON g.conversation_id = i.conversation_id AND g.excluded = 0
        WHERE i.message_time BETWEEN :from AND :to AND i.merged_into IS NULL
        AND (i.user_verdict = 'LAPORAN' OR (i.user_verdict IS NULL AND i.verdict IN ('LAPORAN', 'CEK')))
        ORDER BY i.message_time ASC, i.id ASC"""
    )
    suspend fun reportsBetween(from: Long, to: Long): List<BdItemEntity>

    /** Laporan (mungkin di grup lain) tempat pesan-pesan grup ini digabung. */
    @Query("SELECT DISTINCT merged_into FROM bd_items WHERE conversation_id = :conversationId AND merged_into IS NOT NULL AND message_time BETWEEN :from AND :to")
    suspend fun mergedInto(conversationId: Long, from: Long, to: Long): List<Long>

    /** Grup lain tempat laporan ini juga dikirim. */
    @Query("SELECT DISTINCT conversation_id FROM bd_items WHERE merged_into = :id")
    suspend fun childConversations(id: Long): List<Long>

    /** Pesan lain dari pengirim yang sama di grup yang sama (foto + rincian, saran unit). */
    @Query(
        """SELECT * FROM bd_items WHERE conversation_id = :conversationId AND sender_key = :senderKey
        AND message_time BETWEEN :from AND :to AND merged_into IS NULL AND id != :excludeId
        ORDER BY message_time DESC LIMIT 30"""
    )
    suspend fun senderItems(conversationId: Long, senderKey: String, from: Long, to: Long, excludeId: Long): List<BdItemEntity>

    /** Semua laporan grup ini dalam rentang waktu (untuk Cek kelengkapan). */
    @Query("SELECT * FROM bd_items WHERE conversation_id = :conversationId AND message_time BETWEEN :from AND :to")
    suspend fun itemsInRange(conversationId: Long, from: Long, to: Long): List<BdItemEntity>

    /** Laporan yang belum diputuskan pengguna & belum disalin (diulang saring setelah pengaturan berubah). */
    @Query(
        """SELECT * FROM bd_items WHERE message_time >= :since AND user_verdict IS NULL AND copied_at IS NULL
        AND merged_into IS NULL ORDER BY message_time ASC"""
    )
    suspend fun reclassifiable(since: Long): List<BdItemEntity>

    /** Laporan yang dipastikan pengguna dan belum disalin. */
    @Query("SELECT * FROM bd_items WHERE message_time >= :since AND user_verdict = 'LAPORAN' AND copied_at IS NULL AND merged_into IS NULL")
    suspend fun confirmedUncopied(since: Long): List<BdItemEntity>

    @Query(
        """SELECT i.*, m.deleted_status AS msg_deleted, r.deleted_status AS root_deleted, c.title_encrypted AS group_title
        FROM bd_items i
        JOIN bd_groups g ON g.conversation_id = i.conversation_id AND g.excluded = 0
        LEFT JOIN archived_messages m ON m.id = i.message_id
        LEFT JOIN archived_messages r ON r.id = i.root_message_id
        LEFT JOIN conversations c ON c.id = i.conversation_id
        WHERE i.merged_into IS NULL
          AND (i.user_verdict = 'LAPORAN' OR (i.user_verdict IS NULL AND i.verdict IN ('LAPORAN', 'CEK')))
          AND (i.copied_at IS NULL OR i.copied_at >= :copiedSince)
        ORDER BY i.message_time ASC, i.id ASC"""
    )
    fun observeBox(copiedSince: Long): Flow<List<BdItemRow>>

    @Query(
        """SELECT i.*, m.deleted_status AS msg_deleted, r.deleted_status AS root_deleted, c.title_encrypted AS group_title
        FROM bd_items i
        JOIN bd_groups g ON g.conversation_id = i.conversation_id AND g.excluded = 0
        LEFT JOIN archived_messages m ON m.id = i.message_id
        LEFT JOIN archived_messages r ON r.id = i.root_message_id
        LEFT JOIN conversations c ON c.id = i.conversation_id
        WHERE i.merged_into IS NULL
          AND (i.user_verdict = 'LAPORAN' OR (i.user_verdict IS NULL AND i.verdict IN ('LAPORAN', 'CEK')))
          AND (i.copied_at IS NULL OR i.copied_at >= :copiedSince)
        ORDER BY i.message_time ASC, i.id ASC"""
    )
    suspend fun box(copiedSince: Long): List<BdItemRow>

    @Query(
        """SELECT i.*, m.deleted_status AS msg_deleted, r.deleted_status AS root_deleted, c.title_encrypted AS group_title
        FROM bd_items i
        JOIN bd_groups g ON g.conversation_id = i.conversation_id AND g.excluded = 0
        LEFT JOIN archived_messages m ON m.id = i.message_id
        LEFT JOIN archived_messages r ON r.id = i.root_message_id
        LEFT JOIN conversations c ON c.id = i.conversation_id
        WHERE i.merged_into IS NULL AND i.message_time >= :since
          AND (i.user_verdict IN ('BUKAN', 'HAPUS') OR (i.user_verdict IS NULL AND i.verdict = 'OBROLAN'))
        ORDER BY i.message_time DESC, i.id DESC LIMIT :limit"""
    )
    fun observeFiltered(since: Long, limit: Int): Flow<List<BdItemRow>>

    @Query(
        """SELECT i.*, m.deleted_status AS msg_deleted, r.deleted_status AS root_deleted, c.title_encrypted AS group_title
        FROM bd_items i
        JOIN bd_groups g ON g.conversation_id = i.conversation_id AND g.excluded = 0
        LEFT JOIN archived_messages m ON m.id = i.message_id
        LEFT JOIN archived_messages r ON r.id = i.root_message_id
        LEFT JOIN conversations c ON c.id = i.conversation_id
        WHERE i.merged_into IS NULL AND i.message_time >= :since
          AND (i.user_verdict IN ('BUKAN', 'HAPUS') OR (i.user_verdict IS NULL AND i.verdict = 'OBROLAN'))
        ORDER BY i.message_time DESC, i.id DESC LIMIT :limit"""
    )
    suspend fun filtered(since: Long, limit: Int): List<BdItemRow>

    /** Laporan dari grup sungguhan yang mungkin perlu dikirim ke alat Base Control. */
    @Query(
        """SELECT i.*, m.deleted_status AS msg_deleted, r.deleted_status AS root_deleted, c.title_encrypted AS group_title
        FROM bd_items i
        JOIN bd_groups g ON g.conversation_id = i.conversation_id AND g.excluded = 0
        JOIN conversations c ON c.id = i.conversation_id AND c.is_group = 1 AND c.source_package != :except
        LEFT JOIN archived_messages m ON m.id = i.message_id
        LEFT JOIN archived_messages r ON r.id = i.root_message_id
        WHERE i.merged_into IS NULL AND i.message_time >= :from
          AND (i.user_verdict = 'LAPORAN' OR (i.user_verdict IS NULL AND i.verdict IN ('LAPORAN', 'CEK')))
        ORDER BY i.message_time ASC, i.id ASC"""
    )
    suspend fun sendable(from: Long, except: String): List<BdItemRow>

    /** Yang pernah dikirim, apa pun keputusannya sekarang: dibetulkan, dihapus, ditarik, atau digabung. */
    @Query(
        """SELECT i.*, m.deleted_status AS msg_deleted, r.deleted_status AS root_deleted, c.title_encrypted AS group_title
        FROM bd_items i
        LEFT JOIN archived_messages m ON m.id = i.message_id
        LEFT JOIN archived_messages r ON r.id = i.root_message_id
        LEFT JOIN conversations c ON c.id = i.conversation_id
        WHERE i.id IN (:ids)"""
    )
    suspend fun rows(ids: List<Long>): List<BdItemRow>

    /** Satu pesan untuk lembar laporannya, apa pun keputusannya. */
    @Query(
        """SELECT i.*, m.deleted_status AS msg_deleted, r.deleted_status AS root_deleted, c.title_encrypted AS group_title
        FROM bd_items i
        LEFT JOIN archived_messages m ON m.id = i.message_id
        LEFT JOIN archived_messages r ON r.id = i.root_message_id
        LEFT JOIN conversations c ON c.id = i.conversation_id
        WHERE i.id = :id"""
    )
    fun observeItem(id: Long): Flow<BdItemRow?>

    @Query(
        """SELECT d.id, d.merged_into, d.conversation_id, d.message_time, d.text_hash, d.source, c.title_encrypted AS group_title
        FROM bd_items d LEFT JOIN conversations c ON c.id = d.conversation_id
        WHERE d.merged_into IS NOT NULL AND d.message_time >= :since"""
    )
    fun observeMerged(since: Long): Flow<List<BdMergedRow>>

    @Query(
        """SELECT d.id, d.merged_into, d.conversation_id, d.message_time, d.text_hash, d.source, c.title_encrypted AS group_title
        FROM bd_items d LEFT JOIN conversations c ON c.id = d.conversation_id
        WHERE d.merged_into IS NOT NULL AND d.message_time >= :since"""
    )
    suspend fun merged(since: Long): List<BdMergedRow>

    @Query(
        """SELECT COUNT(*) FROM bd_items i JOIN bd_groups g ON g.conversation_id = i.conversation_id AND g.excluded = 0
        WHERE i.merged_into IS NULL AND i.copied_at IS NULL AND i.user_verdict IS NULL AND i.verdict = 'CEK'"""
    )
    fun observeCheckCount(): Flow<Int>

    @Query(
        """UPDATE bd_items SET user_verdict = :verdict, updated_at = :now
        WHERE id = :id OR merged_into = :id"""
    )
    suspend fun setUserVerdict(id: Long, verdict: String?, now: Long)

    @Query("UPDATE bd_items SET keep_revoked = :keep, updated_at = :now WHERE id = :id")
    suspend fun setKeepRevoked(id: Long, keep: Boolean, now: Long)

    /** Tandai disalin, termasuk baris yang digabung ke laporan itu (agar tidak muncul lagi bila grup utamanya dilepas). */
    @Query("UPDATE bd_items SET copied_at = :copiedAt, updated_at = :now WHERE id IN (:ids) OR merged_into IN (:ids)")
    suspend fun setCopied(ids: List<Long>, copiedAt: Long?, now: Long)

    @Query("UPDATE bd_items SET merged_into = :into, updated_at = :now WHERE id = :id")
    suspend fun setMergedInto(id: Long, into: Long?, now: Long)

    @Query("UPDATE bd_items SET merged_into = NULL, updated_at = :now WHERE merged_into = :id")
    suspend fun unmergeChildren(id: Long, now: Long): Int

    @Query("DELETE FROM bd_items WHERE conversation_id = :conversationId")
    suspend fun deleteForConversation(conversationId: Long): Int

    // ------------------------------------------------------------------ pembersihan

    @Query(
        """DELETE FROM bd_items WHERE merged_into IN (SELECT id FROM bd_items WHERE merged_into IS NULL AND copied_at IS NULL
        AND (user_verdict IN ('BUKAN', 'HAPUS') OR (user_verdict IS NULL AND verdict = 'OBROLAN')) AND message_time < :cutoff)"""
    )
    suspend fun deleteChatChildrenBefore(cutoff: Long): Int

    @Query(
        """DELETE FROM bd_items WHERE merged_into IS NULL AND copied_at IS NULL
        AND (user_verdict IN ('BUKAN', 'HAPUS') OR (user_verdict IS NULL AND verdict = 'OBROLAN')) AND message_time < :cutoff"""
    )
    suspend fun deleteChatBefore(cutoff: Long): Int

    @Query(
        """DELETE FROM bd_items WHERE merged_into IN (SELECT id FROM bd_items WHERE merged_into IS NULL
        AND copied_at IS NOT NULL AND copied_at < :cutoff)"""
    )
    suspend fun deleteCopiedChildrenBefore(cutoff: Long): Int

    @Query("DELETE FROM bd_items WHERE merged_into IS NULL AND copied_at IS NOT NULL AND copied_at < :cutoff")
    suspend fun deleteCopiedBefore(cutoff: Long): Int

    @Query(
        """DELETE FROM bd_items WHERE merged_into IN (SELECT id FROM bd_items WHERE merged_into IS NULL
        AND copied_at IS NULL AND message_time < :cutoff)"""
    )
    suspend fun deleteOldChildrenBefore(cutoff: Long): Int

    @Query("DELETE FROM bd_items WHERE merged_into IS NULL AND copied_at IS NULL AND message_time < :cutoff")
    suspend fun deleteOldBefore(cutoff: Long): Int

    // ------------------------------------------------------------------ pesan arsip (sumber penyaring)

    @Query(
        """SELECT * FROM archived_messages WHERE conversation_id = :conversationId AND original_timestamp >= :from
        ORDER BY original_timestamp ASC, sequence_index ASC, id ASC"""
    )
    suspend fun messagesSince(conversationId: Long, from: Long): List<ArchivedMessageEntity>

    @Query("SELECT * FROM archived_messages WHERE id IN (:ids) ORDER BY original_timestamp ASC, id ASC")
    suspend fun messages(ids: List<Long>): List<ArchivedMessageEntity>

    // ------------------------------------------------------------------ aturan hasil belajar

    @Query("SELECT * FROM bd_rules WHERE sender_key = :senderKey AND shape_hash = :shapeHash AND action = :action")
    suspend fun rule(senderKey: String, shapeHash: String, action: String): BdRuleEntity?

    @Query("SELECT * FROM bd_rules WHERE sender_key = :senderKey AND shape_hash = :shapeHash AND state = 'ACTIVE' ORDER BY updated_at DESC LIMIT 1")
    suspend fun activeRule(senderKey: String, shapeHash: String): BdRuleEntity?

    @Query("SELECT * FROM bd_rules WHERE id = :id")
    suspend fun ruleById(id: Long): BdRuleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRule(entity: BdRuleEntity): Long

    @Update
    suspend fun updateRule(entity: BdRuleEntity)

    @Query("UPDATE bd_rules SET state = :state, updated_at = :now WHERE id = :id")
    suspend fun setRuleState(id: Long, state: String, now: Long)

    @Query("DELETE FROM bd_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("SELECT * FROM bd_rules WHERE state IN ('SUGGESTED', 'ACTIVE') ORDER BY state DESC, updated_at DESC")
    fun observeRules(): Flow<List<BdRuleEntity>>

    // ------------------------------------------------------------------ pelajaran AI

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLesson(entity: BdLessonEntity): Long

    @Query("SELECT * FROM bd_lessons ORDER BY created_at DESC, id DESC")
    suspend fun lessons(): List<BdLessonEntity>

    @Query("SELECT * FROM bd_lessons WHERE text_hash = :textHash")
    suspend fun lessonOf(textHash: String): BdLessonEntity?

    @Query("SELECT * FROM bd_lessons ORDER BY created_at DESC, id DESC")
    fun observeLessons(): Flow<List<BdLessonEntity>>

    @Query("DELETE FROM bd_lessons WHERE id = :id")
    suspend fun deleteLesson(id: Long): Int

    @Query("DELETE FROM bd_lessons WHERE text_hash = :textHash")
    suspend fun deleteLessonByText(textHash: String): Int

    @Query("DELETE FROM bd_lessons")
    suspend fun deleteAllLessons(): Int

    /** Hanya [keep] pelajaran terbaru yang disimpan. */
    @Query("DELETE FROM bd_lessons WHERE id NOT IN (SELECT id FROM bd_lessons ORDER BY created_at DESC, id DESC LIMIT :keep)")
    suspend fun trimLessons(keep: Int): Int
}
