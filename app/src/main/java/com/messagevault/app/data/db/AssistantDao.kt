package com.messagevault.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Keputusan asisten atas satu pesan dan keputusan pengguna, untuk menghitung ketepatan (tanpa isi pesan). */
data class BdDecisionRow(
    @ColumnInfo(name = "message_time") val messageTime: Long,
    @ColumnInfo(name = "verdict") val verdict: String,
    @ColumnInfo(name = "user_verdict") val userVerdict: String?,
    @ColumnInfo(name = "copied_at") val copiedAt: Long?
)

/** Pesan grup terpilih yang terbaca dan yang disembunyikan Android, sejak waktu tertentu. */
data class ReaderCountsRow(
    @ColumnInfo(name = "read_count") val read: Int,
    @ColumnInfo(name = "hidden_count") val hidden: Int,
    @ColumnInfo(name = "read_since_hidden") val readSinceHidden: Int,
    @ColumnInfo(name = "last_read") val lastRead: Long?,
    @ColumnInfo(name = "last_hidden") val lastHidden: Long?
)

/** Keadaan satu grup untuk halaman "Grup yang dibaca". */
data class ReaderGroupRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "title_encrypted") val titleEncrypted: ByteArray,
    @ColumnInfo(name = "source_package") val sourcePackage: String,
    @ColumnInfo(name = "selected") val selected: Boolean,
    @ColumnInfo(name = "read_count") val read: Int,
    @ColumnInfo(name = "hidden_count") val hidden: Int,
    @ColumnInfo(name = "sender_count") val senders: Int,
    @ColumnInfo(name = "last_at") val lastAt: Long?
)

/** Seorang pengirim di satu grup. */
data class GroupSenderRow(@ColumnInfo(name = "id") val id: Long, @ColumnInfo(name = "name") val nameEncrypted: ByteArray)

/** Sidik keadaan laporan: berubah setiap kali ada laporan yang masuk, berubah, atau dihapus. */
data class ReportsStamp(
    @ColumnInfo(name = "items") val items: Int,
    @ColumnInfo(name = "updated") val updated: Long,
    @ColumnInfo(name = "newest") val newest: Long,
    @ColumnInfo(name = "revoked") val revoked: Int,
    @ColumnInfo(name = "chosen") val chosen: Int
)

/** Satu grup dan jumlah pengirim yang dikenali di dalamnya. */
data class SenderGroupRow(@ColumnInfo(name = "id") val id: Long, @ColumnInfo(name = "senders") val senders: Int)

@Dao
interface AssistantDao {
    // ------------------------------------------------------------------ pembaca

    @Query(
        """SELECT COALESCE(SUM(m.message_type != 'REDACTED'), 0) AS read_count, COALESCE(SUM(m.message_type = 'REDACTED'), 0) AS hidden_count,
        COALESCE(SUM(m.message_type != 'REDACTED' AND m.captured_timestamp > COALESCE((SELECT MAX(x.captured_timestamp) FROM archived_messages x WHERE x.message_type = 'REDACTED'), 0)), 0) AS read_since_hidden,
        (SELECT MAX(r.captured_timestamp) FROM archived_messages r JOIN bd_groups rg ON rg.conversation_id = r.conversation_id AND rg.excluded = 0
            WHERE r.source_type = 'NOTIFICATION' AND r.message_type != 'REDACTED') AS last_read,
        (SELECT MAX(h.captured_timestamp) FROM archived_messages h WHERE h.message_type = 'REDACTED') AS last_hidden
        FROM archived_messages m JOIN conversations c ON c.id = m.conversation_id
        WHERE m.source_type = 'NOTIFICATION' AND m.captured_timestamp >= :since AND c.is_group = 1 AND c.source_package != :except
        AND (m.message_type = 'REDACTED' OR EXISTS(SELECT 1 FROM bd_groups g WHERE g.conversation_id = m.conversation_id AND g.excluded = 0))"""
    )
    fun observeReaderCounts(since: Long, except: String): Flow<ReaderCountsRow>

    /** Siapa saja yang pesannya masuk lewat notifikasi, per percakapan. */
    @Query(
        """SELECT DISTINCT m.conversation_id AS id, k.display_name_encrypted AS name FROM archived_messages m JOIN contacts k ON k.id = m.contact_id
        WHERE m.source_type = 'NOTIFICATION' AND m.captured_timestamp >= :since AND k.is_self = 0"""
    )
    suspend fun sendersSince(since: Long): List<GroupSenderRow>

    /** Hasil saringan sejak [since]: id = 0, 1, atau 2 untuk laporan, perlu cek, dan bukan laporan. */
    @Query(
        """SELECT CASE verdict WHEN 'LAPORAN' THEN 0 WHEN 'CEK' THEN 1 ELSE 2 END AS id, COUNT(*) AS senders FROM bd_items
        WHERE created_at >= :since GROUP BY 1"""
    )
    suspend fun verdictsSince(since: Long): List<SenderGroupRow>

    @Query("SELECT COUNT(*) FROM conversations WHERE is_group = 1 AND source_package != :except")
    fun observeKnownGroups(except: String): Flow<Int>

    @Query(
        """SELECT c.id, c.title_encrypted, c.source_package,
        EXISTS(SELECT 1 FROM bd_groups g WHERE g.conversation_id = c.id AND g.excluded = 0) AS selected,
        (SELECT COUNT(*) FROM archived_messages m WHERE m.conversation_id = c.id AND m.source_type = 'NOTIFICATION' AND m.captured_timestamp >= :since AND m.message_type != 'REDACTED') AS read_count,
        (SELECT COUNT(*) FROM archived_messages m WHERE m.conversation_id = c.id AND m.captured_timestamp >= :since AND m.message_type = 'REDACTED') AS hidden_count,
        (SELECT COUNT(DISTINCT m.contact_id) FROM archived_messages m WHERE m.conversation_id = c.id AND m.source_type = 'NOTIFICATION' AND m.captured_timestamp >= :since AND m.is_outgoing = 0) AS sender_count,
        (SELECT MAX(m.original_timestamp) FROM archived_messages m WHERE m.conversation_id = c.id) AS last_at
        FROM conversations c WHERE c.is_group = 1 AND c.source_package != :except ORDER BY selected DESC, last_at DESC"""
    )
    fun observeReaderGroups(since: Long, except: String): Flow<List<ReaderGroupRow>>

    /** Pesan teks dari versi lama yang mungkin sebenarnya kalimat pengganti dari Android. */
    @Query(
        """SELECT * FROM archived_messages WHERE source_type = 'NOTIFICATION' AND message_type = 'TEXT' AND is_outgoing = 0
        AND captured_timestamp >= :since AND id > :afterId ORDER BY id ASC LIMIT :limit"""
    )
    suspend fun textMessages(since: Long, afterId: Long, limit: Int): List<ArchivedMessageEntity>

    @Query("UPDATE archived_messages SET message_type = 'REDACTED', message_body_encrypted = NULL, content_available = 0, contact_id = NULL WHERE id IN (:ids)")
    suspend fun markRedacted(ids: List<Long>): Int

    @Query("DELETE FROM bd_items WHERE message_id IN (:ids) OR root_message_id IN (:ids)")
    suspend fun deleteItemsOfMessages(ids: List<Long>): Int

    /** Grup tempat para pengirim ini pernah menulis, yang paling banyak dikenali dulu. */
    @Query(
        """SELECT m.conversation_id AS id, COUNT(DISTINCT m.contact_id) AS senders FROM archived_messages m
        JOIN contacts k ON k.id = m.contact_id JOIN conversations c ON c.id = m.conversation_id
        WHERE c.is_group = 1 AND k.contact_key IN (:contactKeys) GROUP BY m.conversation_id ORDER BY senders DESC LIMIT 2"""
    )
    suspend fun groupsOfSenders(contactKeys: List<String>): List<SenderGroupRow>

    /** Laporan satu grup yang tersimpan (termasuk "perlu cek"), untuk menghitung yang baru dimasukkan. */
    @Query(
        """SELECT COUNT(*) FROM bd_items WHERE conversation_id = :conversationId AND merged_into IS NULL
        AND ((user_verdict IS NULL AND verdict IN ('LAPORAN', 'CEK')) OR user_verdict = 'LAPORAN')"""
    )
    suspend fun countReports(conversationId: Long): Int

    /** Supaya obrolan hanya membaca ulang laporannya bila memang ada yang berubah. */
    @Query(
        """SELECT COUNT(*) AS items, COALESCE(MAX(updated_at), 0) AS updated, COALESCE(MAX(id), 0) AS newest,
        (SELECT COUNT(*) FROM bd_items x JOIN archived_messages m ON m.id IN (x.message_id, x.root_message_id) WHERE m.deleted_status != 'NONE') AS revoked,
        (SELECT COUNT(*) FROM bd_groups WHERE excluded = 0) AS chosen FROM bd_items"""
    )
    suspend fun reportsStamp(): ReportsStamp

    // ------------------------------------------------------------------ ketepatan

    @Query("SELECT message_time, verdict, user_verdict, copied_at FROM bd_items WHERE merged_into IS NULL AND message_time >= :since")
    fun observeDecisions(since: Long): Flow<List<BdDecisionRow>>

    @Query("SELECT message_time, verdict, user_verdict, copied_at FROM bd_items WHERE merged_into IS NULL AND message_time >= :since")
    suspend fun decisions(since: Long): List<BdDecisionRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDaily(rows: List<BdDailyEntity>)

    @Query("SELECT * FROM bd_daily WHERE day >= :from ORDER BY day ASC")
    fun observeDaily(from: String): Flow<List<BdDailyEntity>>

    @Query("SELECT * FROM bd_daily ORDER BY day ASC")
    suspend fun allDaily(): List<BdDailyEntity>

    @Query("DELETE FROM bd_daily WHERE day < :before")
    suspend fun trimDaily(before: String): Int

    // ------------------------------------------------------------------ belajar

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putFieldLesson(entity: BdFieldLessonEntity): Long

    @Query("SELECT * FROM bd_field_lessons ORDER BY created_at DESC, id DESC")
    suspend fun fieldLessons(): List<BdFieldLessonEntity>

    @Query("SELECT * FROM bd_field_lessons ORDER BY created_at DESC, id DESC")
    fun observeFieldLessons(): Flow<List<BdFieldLessonEntity>>

    @Query("DELETE FROM bd_field_lessons WHERE id = :id")
    suspend fun deleteFieldLesson(id: Long): Int

    @Query("DELETE FROM bd_field_lessons WHERE text_hash = :textHash AND part = :part")
    suspend fun deleteFieldLesson(textHash: String, part: String): Int

    @Query("DELETE FROM bd_field_lessons")
    suspend fun deleteAllFieldLessons(): Int

    @Insert
    suspend fun insertTraining(entity: BdTrainingEntity): Long

    @Query("SELECT * FROM bd_trainings ORDER BY created_at DESC, id DESC LIMIT :limit")
    fun observeTrainings(limit: Int): Flow<List<BdTrainingEntity>>

    @Query("SELECT * FROM bd_trainings WHERE active = 1 ORDER BY id DESC LIMIT 1")
    suspend fun activeTraining(): BdTrainingEntity?

    @Query("SELECT * FROM bd_trainings ORDER BY created_at DESC, id DESC LIMIT 1")
    suspend fun lastTraining(): BdTrainingEntity?

    /** Kemampuan sebelum yang ini, untuk "Kembalikan". */
    @Query("SELECT * FROM bd_trainings WHERE accepted = 1 AND skill_encrypted IS NOT NULL AND id < :id ORDER BY id DESC LIMIT 1")
    suspend fun trainingBefore(id: Long): BdTrainingEntity?

    @Query("UPDATE bd_trainings SET active = (id = :id)")
    suspend fun setActiveTraining(id: Long)

    /** Bobot lama tidak perlu disimpan semua; rapornya tetap ada. */
    @Query("UPDATE bd_trainings SET skill_encrypted = NULL WHERE active = 0 AND id NOT IN (SELECT id FROM bd_trainings WHERE skill_encrypted IS NOT NULL ORDER BY id DESC LIMIT :keep)")
    suspend fun trimSkills(keep: Int): Int

    @Query("DELETE FROM bd_trainings WHERE active = 0 AND id NOT IN (SELECT id FROM bd_trainings ORDER BY id DESC LIMIT :keep)")
    suspend fun trimTrainings(keep: Int): Int

    @Query("DELETE FROM bd_trainings")
    suspend fun deleteAllTrainings(): Int

    /** Waktu jawaban pengguna terbaru, untuk tahu apakah ada yang baru dilatih. Cara bertanya di obrolan tidak dilatih, langsung dipakai. */
    @Query("SELECT MAX(at) FROM (SELECT MAX(created_at) AS at FROM bd_lessons UNION ALL SELECT MAX(created_at) AS at FROM bd_field_lessons WHERE part != 'CHAT')")
    suspend fun newestLesson(): Long?
}
