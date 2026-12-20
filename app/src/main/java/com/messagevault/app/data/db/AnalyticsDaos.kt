package com.messagevault.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// =====================================================================
// Baris hasil query (POJO)
// =====================================================================

data class StatusPostSummaryRow(
    @Embedded val post: StatusPostEntity,
    @ColumnInfo(name = "captured_viewers") val capturedViewers: Int,
    @ColumnInfo(name = "liked_count") val likedCount: Int
)

data class ViewerHistoryRow(
    @Embedded val viewer: StatusViewerEntity,
    @ColumnInfo(name = "post_posted_at") val postPostedAt: Long?,
    @ColumnInfo(name = "post_first_captured_at") val postFirstCapturedAt: Long
)

data class MediaFileStamp(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "document_id") val documentId: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "last_modified") val lastModified: Long,
    @ColumnInfo(name = "missing") val missing: Boolean
)

data class MediaCategoryStat(
    @ColumnInfo(name = "category") val category: String,
    @ColumnInfo(name = "file_count") val fileCount: Int,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long
)

data class MediaCandidateRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "message_type") val messageType: String,
    @ColumnInfo(name = "original_timestamp") val originalTimestamp: Long,
    @ColumnInfo(name = "source_package") val sourcePackage: String?,
    @ColumnInfo(name = "is_outgoing") val isOutgoing: Boolean,
    @ColumnInfo(name = "is_view_once") val isViewOnce: Boolean
)

data class MediaNotificationRow(
    @Embedded val message: ArchivedMessageEntity,
    @ColumnInfo(name = "conv_title") val conversationTitle: ByteArray,
    @ColumnInfo(name = "conv_is_group") val conversationIsGroup: Boolean,
    @ColumnInfo(name = "conv_key") val conversationKey: String
)

data class MatchedFileRow(
    @ColumnInfo(name = "matched_message_id") val messageId: Long,
    @ColumnInfo(name = "id") val fileId: Long
)

// =====================================================================
// DAO
// =====================================================================

@Dao
interface StatusDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPost(entity: StatusPostEntity): Long

    @Query("SELECT * FROM status_posts WHERE status_key = :key")
    suspend fun findPostByKey(key: String): StatusPostEntity?

    /** Status dengan waktu unggah berdekatan (waktu relatif seperti "5 menit lalu" bergeser antar pembacaan). */
    @Query(
        """SELECT * FROM status_posts WHERE source_package = :pkg AND posted_at BETWEEN :from AND :to
        ORDER BY ABS(posted_at - :center) LIMIT 1"""
    )
    suspend fun findPostNear(pkg: String, from: Long, to: Long, center: Long): StatusPostEntity?

    @Query("UPDATE status_posts SET last_captured_at = :at, reported_viewers = COALESCE(:reported, reported_viewers) WHERE id = :id")
    suspend fun touchPost(id: Long, at: Long, reported: Int?)

    /** Waktu unggah yang lebih tepat (jam tertulis) menggantikan perkiraan dari "x menit lalu". */
    @Query(
        """UPDATE status_posts SET posted_at = :postedAt, posted_precision = :precision
        WHERE id = :id AND (posted_at IS NULL OR (COALESCE(posted_precision, '') != 'CLOCK' AND :precision = 'CLOCK'))"""
    )
    suspend fun refinePostedAt(id: Long, postedAt: Long, precision: String)

    @Query("SELECT * FROM status_posts WHERE id = :id")
    suspend fun getPost(id: Long): StatusPostEntity?

    @Query("SELECT * FROM status_posts ORDER BY id")
    suspend fun getAllPosts(): List<StatusPostEntity>

    @Query("SELECT * FROM status_viewers ORDER BY id")
    suspend fun getAllViewers(): List<StatusViewerEntity>

    @Query("UPDATE status_posts SET label_encrypted = :label WHERE id = :id")
    suspend fun setLabel(id: Long, label: ByteArray?)

    @Query("DELETE FROM status_posts WHERE id = :id")
    suspend fun deletePost(id: Long)

    @Query("DELETE FROM status_posts")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertViewer(entity: StatusViewerEntity): Long

    @Query("SELECT * FROM status_viewers WHERE status_id = :statusId AND viewer_key = :key")
    suspend fun findViewer(statusId: Long, key: String): StatusViewerEntity?

    /**
     * Memperbarui penonton yang sudah tercatat. Waktu tayang hanya diganti bila belum ada, atau bila bacaan baru
     * berupa jam tertulis (CLOCK) sedangkan yang tersimpan masih perkiraan. Tanda suka yang pernah terbaca
     * tidak dihapus oleh bacaan berikutnya.
     */
    @Query(
        """UPDATE status_viewers SET last_captured_at = :at,
        viewed_text = CASE WHEN :viewedAt IS NOT NULL AND (viewed_at IS NULL OR (COALESCE(viewed_precision, '') != 'CLOCK' AND :precision = 'CLOCK')) THEN :viewedText ELSE COALESCE(viewed_text, :viewedText) END,
        viewed_precision = CASE WHEN :viewedAt IS NOT NULL AND (viewed_at IS NULL OR (COALESCE(viewed_precision, '') != 'CLOCK' AND :precision = 'CLOCK')) THEN :precision ELSE viewed_precision END,
        viewed_at = CASE WHEN :viewedAt IS NOT NULL AND (viewed_at IS NULL OR (COALESCE(viewed_precision, '') != 'CLOCK' AND :precision = 'CLOCK')) THEN :viewedAt ELSE viewed_at END,
        liked = CASE WHEN liked = 1 THEN 1 ELSE COALESCE(:liked, liked) END
        WHERE id = :id"""
    )
    suspend fun touchViewer(id: Long, at: Long, viewedAt: Long?, viewedText: String?, precision: String?, liked: Boolean?)

    @Query("SELECT COUNT(*) FROM status_viewers WHERE status_id = :statusId")
    suspend fun countViewers(statusId: Long): Int

    @Query(
        """SELECT p.*,
        (SELECT COUNT(*) FROM status_viewers v WHERE v.status_id = p.id) AS captured_viewers,
        (SELECT COUNT(*) FROM status_viewers v WHERE v.status_id = p.id AND v.liked = 1) AS liked_count
        FROM status_posts p
        ORDER BY COALESCE(p.posted_at, p.first_captured_at) DESC"""
    )
    fun observePostSummaries(): Flow<List<StatusPostSummaryRow>>

    @Query("SELECT * FROM status_posts WHERE id = :id")
    fun observePost(id: Long): Flow<StatusPostEntity?>

    @Query("SELECT * FROM status_viewers WHERE status_id = :statusId ORDER BY viewed_at DESC")
    fun observeViewers(statusId: Long): Flow<List<StatusViewerEntity>>

    @Query("SELECT * FROM status_viewers")
    fun observeAllViewers(): Flow<List<StatusViewerEntity>>

    @Query(
        """SELECT v.*, p.posted_at AS post_posted_at, p.first_captured_at AS post_first_captured_at
        FROM status_viewers v JOIN status_posts p ON p.id = v.status_id
        WHERE v.viewer_key = :key
        ORDER BY COALESCE(p.posted_at, p.first_captured_at) DESC"""
    )
    fun observeViewerHistory(key: String): Flow<List<ViewerHistoryRow>>

    @Query("SELECT COUNT(*) FROM status_posts")
    fun observePostCount(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT viewer_key) FROM status_viewers")
    fun observeUniqueViewerCount(): Flow<Int>
}

@Dao
interface MediaDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTree(entity: MediaTreeEntity): Long

    @Query("SELECT * FROM media_trees ORDER BY id")
    suspend fun getTrees(): List<MediaTreeEntity>

    @Query("SELECT * FROM media_trees ORDER BY id")
    fun observeTrees(): Flow<List<MediaTreeEntity>>

    @Query("SELECT * FROM media_trees WHERE tree_uri = :uri")
    suspend fun findTree(uri: String): MediaTreeEntity?

    @Query("SELECT * FROM media_trees WHERE id = :id")
    suspend fun getTree(id: Long): MediaTreeEntity?

    @Query("UPDATE media_trees SET last_scan_at = :at, last_scan_files = :files, last_error = :error WHERE id = :id")
    suspend fun updateTreeScan(id: Long, at: Long, files: Int, error: String?)

    @Query("DELETE FROM media_trees WHERE id = :id")
    suspend fun deleteTree(id: Long)

    @Query("SELECT id, document_id, size_bytes, last_modified, missing FROM media_files WHERE tree_id = :treeId")
    suspend fun stamps(treeId: Long): List<MediaFileStamp>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFiles(list: List<MediaFileEntity>): List<Long>

    @Query(
        """UPDATE media_files SET size_bytes = :size, last_modified = :modified, mime_type = :mime,
        last_seen_at = :seen, missing = 0 WHERE id = :id"""
    )
    suspend fun updateChanged(id: Long, size: Long, modified: Long, mime: String?, seen: Long)

    @Query("UPDATE media_files SET last_seen_at = :seen, missing = 0 WHERE id IN (:ids)")
    suspend fun markSeen(ids: List<Long>, seen: Long)

    @Query("UPDATE media_files SET missing = 1 WHERE tree_id = :treeId AND missing = 0 AND last_seen_at < :scanStartedAt")
    suspend fun markMissing(treeId: Long, scanStartedAt: Long): Int

    @Query(
        """SELECT * FROM media_files WHERE missing = 0
        AND (:category IS NULL OR category = :category)
        AND (:direction IS NULL OR direction = :direction)
        AND (:query IS NULL OR display_name LIKE '%' || :query || '%')
        AND last_modified BETWEEN :from AND :to
        ORDER BY last_modified DESC LIMIT :limit"""
    )
    fun observeFiles(category: String?, direction: String?, query: String?, from: Long, to: Long, limit: Int): Flow<List<MediaFileEntity>>

    @Query(
        """SELECT category, COUNT(*) AS file_count, COALESCE(SUM(size_bytes), 0) AS total_bytes
        FROM media_files WHERE missing = 0 GROUP BY category"""
    )
    fun observeCategoryStats(): Flow<List<MediaCategoryStat>>

    @Query("SELECT * FROM media_files WHERE id = :id")
    fun observeFile(id: Long): Flow<MediaFileEntity?>

    @Query("SELECT * FROM media_files WHERE id = :id")
    suspend fun getFile(id: Long): MediaFileEntity?

    @Query("SELECT matched_message_id, id FROM media_files WHERE matched_message_id IS NOT NULL AND missing = 0")
    fun observeMatchedPairs(): Flow<List<MatchedFileRow>>

    @Query("SELECT * FROM media_files WHERE missing = 0 AND matched_message_id IS NULL AND direction != 'SENT' AND last_modified >= :from")
    suspend fun unmatchedSince(from: Long): List<MediaFileEntity>

    @Query("SELECT matched_message_id FROM media_files WHERE matched_message_id IS NOT NULL")
    suspend fun matchedMessageIds(): List<Long>

    @Query("UPDATE media_files SET matched_message_id = :messageId, match_method = :method WHERE id = :id AND matched_message_id IS NULL")
    suspend fun setMatch(id: Long, messageId: Long, method: String): Int

    @Query("UPDATE media_files SET matched_message_id = NULL, match_method = NULL")
    suspend fun clearMatches()

    @Query(
        """SELECT * FROM media_files WHERE missing = 0 AND backed_up_at IS NULL
        AND category IN (:categories) AND id > :afterId
        ORDER BY id ASC LIMIT :limit"""
    )
    suspend fun pendingBackup(categories: List<String>, afterId: Long, limit: Int): List<MediaFileEntity>

    @Query("SELECT COUNT(*) FROM media_files WHERE missing = 0 AND backed_up_at IS NULL AND category IN (:categories)")
    suspend fun countPendingBackup(categories: List<String>): Int

    @Query("SELECT COUNT(*) FROM media_files WHERE missing = 0 AND backed_up_at IS NULL")
    fun observePendingBackup(): Flow<Int>

    @Query("SELECT COALESCE(SUM(size_bytes), 0) FROM media_files WHERE missing = 0 AND backed_up_at IS NULL")
    fun observePendingBackupBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM media_files WHERE missing = 0 AND backed_up_at IS NOT NULL")
    fun observeBackedUp(): Flow<Int>

    @Query("UPDATE media_files SET backed_up_at = :at, backup_size = :size WHERE id = :id")
    suspend fun markBackedUp(id: Long, at: Long, size: Long)

    @Query("UPDATE media_files SET backed_up_at = NULL, backup_size = NULL")
    suspend fun resetBackupMarks()

    @Query("SELECT COUNT(*) FROM media_files WHERE missing = 0")
    fun observeCount(): Flow<Int>
}

@Dao
interface ActivityDao {
    @Insert
    suspend fun insert(entity: ActivityEventEntity): Long

    @Query("SELECT * FROM activity_events WHERE (:type IS NULL OR type = :type) ORDER BY occurred_at DESC LIMIT :limit")
    fun observe(type: String?, limit: Int): Flow<List<ActivityEventEntity>>

    @Query("SELECT * FROM activity_events WHERE type = :type ORDER BY occurred_at DESC LIMIT 1")
    suspend fun latest(type: String): ActivityEventEntity?

    @Query("DELETE FROM activity_events WHERE occurred_at < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long): Int

    @Query("DELETE FROM activity_events")
    suspend fun deleteAll()

    @Query("UPDATE activity_events SET summary_encrypted = :summary, occurred_at = :at WHERE id = :id")
    suspend fun update(id: Long, summary: ByteArray, at: Long)
}
