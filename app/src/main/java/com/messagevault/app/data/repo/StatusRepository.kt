package com.messagevault.app.data.repo

import androidx.room.withTransaction
import com.messagevault.app.core.stats.StatsMath
import com.messagevault.app.core.status.Bounds
import com.messagevault.app.core.status.StatusIdentity
import com.messagevault.app.core.status.StatusScreenParser
import com.messagevault.app.core.status.TimeExpressionParser
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.StatusPostEntity
import com.messagevault.app.data.db.StatusViewerEntity
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId

data class StatusPostItem(
    val id: Long,
    val sourcePackage: String,
    val postedAt: Long?,
    val postedPrecision: TimeExpressionParser.Precision?,
    val isSession: Boolean,
    val reportedViewers: Int?,
    val capturedViewers: Int,
    val likedCount: Int,
    val label: String?,
    val firstCapturedAt: Long,
    val lastCapturedAt: Long
) {
    /** Waktu acuan untuk urutan & tampilan: waktu unggah, atau saat pertama dibaca bila tidak terbaca. */
    val referenceTime: Long get() = postedAt ?: firstCapturedAt
}

data class StatusViewerItem(
    val id: Long,
    val statusId: Long,
    val viewerKey: String,
    val name: String,
    val viewedAt: Long?,
    val viewedText: String?,
    val viewedPrecision: TimeExpressionParser.Precision?,
    val liked: Boolean?,
    val firstCapturedAt: Long,
    val lastCapturedAt: Long
) {
    val avatarKey: String get() = StatusRepository.avatarKey(viewerKey)
    val isPhoneNumber: Boolean get() = StatusIdentity.looksLikePhoneNumber(name)
}

data class ViewerRanking(
    val viewerKey: String,
    val name: String,
    val statusesViewed: Int,
    val lastViewedAt: Long?,
    val likes: Int
) {
    val avatarKey: String get() = StatusRepository.avatarKey(viewerKey)
}

data class ViewerHistoryEntry(
    val statusId: Long,
    val statusTime: Long,
    val statusPostedKnown: Boolean,
    val viewedAt: Long?,
    val viewedText: String?,
    val liked: Boolean?
)

data class ViewerProfile(
    val viewerKey: String,
    val name: String,
    val statusesViewed: Int,
    val totalStatuses: Int,
    val likes: Int,
    val likesKnown: Boolean,
    val firstViewedAt: Long?,
    val lastViewedAt: Long?,
    /** Median selisih menit antara unggah dan tayang; null bila tidak ada pasangan waktu yang lengkap. */
    val medianDelayMinutes: Long?,
    val hourHistogram: IntArray,
    val history: List<ViewerHistoryEntry>
) {
    val avatarKey: String get() = StatusRepository.avatarKey(viewerKey)
    val isPhoneNumber: Boolean get() = StatusIdentity.looksLikePhoneNumber(name)
}

data class StatusSummary(val posts: Int, val uniqueViewers: Int)

/**
 * Story Analytics: menyimpan daftar penonton Status milik pengguna yang terbaca dari layar "Dilihat oleh"
 * (StatusAccessibilityService). Hanya data yang tampil di layar yang dicatat; tidak ada angka perkiraan.
 * Nama penonton & label dienkripsi; kunci penonton berupa HMAC sehingga tidak menyimpan nama dalam bentuk terbuka.
 */
class StatusRepository(
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val avatars: AvatarStore,
    private val activity: ActivityRepository
) {
    private val dao = db.statusDao()
    private val mutex = Mutex()

    /** Penggabungan entri riwayat aktivitas penonton per Status (agar riwayat tidak dibanjiri setiap guliran). */
    private val viewerActivity = HashMap<Long, ViewerActivityAggregate>()

    private class ViewerActivityAggregate(val eventId: Long, val startedAt: Long, val names: MutableList<String>, var count: Int)

    data class AvatarRequest(val viewerKey: String, val bounds: Bounds)

    data class RecordResult(
        val statusId: Long,
        val newViewers: Int,
        val totalCaptured: Int,
        val reportedTotal: Int?,
        val avatarRequests: List<AvatarRequest>
    )

    // =====================================================================
    // Menulis (dipanggil dari layanan Aksesibilitas)
    // =====================================================================

    /**
     * Menentukan Status yang sedang dibuka daftar penontonnya. Mengembalikan id baris status_posts.
     * [sessionStartedAt] dipakai sebagai identitas bila waktu unggah tidak terbaca.
     */
    suspend fun resolvePost(
        sourcePackage: String,
        list: StatusScreenParser.Result.ViewerList,
        sessionStartedAt: Long,
        now: Long
    ): Long = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val postedAt = list.postedAt
            val precision = list.postedPrecision
            val existing = if (postedAt != null) {
                val tolerance = StatusIdentity.tolerance(precision, postedAt, now)
                dao.findPostNear(sourcePackage, postedAt - tolerance, postedAt + tolerance, postedAt)
            } else {
                dao.findPostByKey(crypto.fingerprint(StatusIdentity.statusKeySource(sourcePackage, StatusIdentity.sessionIdentity(sessionStartedAt))))
            }
            if (existing != null) {
                if (postedAt != null && precision != null) dao.refinePostedAt(existing.id, postedAt, precision.name)
                dao.touchPost(existing.id, now, list.reportedTotal)
                return@withLock existing.id
            }
            val identity = if (postedAt != null) StatusIdentity.postedIdentity(postedAt) else StatusIdentity.sessionIdentity(sessionStartedAt)
            val key = crypto.fingerprint(StatusIdentity.statusKeySource(sourcePackage, identity))
            val inserted = dao.insertPost(
                StatusPostEntity(
                    statusKey = key,
                    sourcePackage = sourcePackage,
                    postedAt = postedAt,
                    postedPrecision = if (postedAt != null) precision?.name else null,
                    identity = identity,
                    reportedViewers = list.reportedTotal,
                    labelEncrypted = null,
                    firstCapturedAt = now,
                    lastCapturedAt = now,
                    createdAt = now
                )
            )
            val id = if (inserted != -1L) inserted else dao.findPostByKey(key)?.id ?: error("Status tidak dapat disimpan")
            if (inserted != -1L) {
                activity.log(
                    ActivityType.STATUS_NEW,
                    if (postedAt != null) "Status yang diunggah ${describeTime(postedAt)} mulai tercatat"
                    else "Status mulai tercatat (waktu unggah tidak terbaca di layar)",
                    refId = id,
                    now = now
                )
            }
            id
        }
    }

    suspend fun recordViewers(
        statusId: Long,
        sourcePackage: String,
        list: StatusScreenParser.Result.ViewerList,
        now: Long,
        wantAvatars: Boolean
    ): RecordResult = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            var created = 0
            val newNames = ArrayList<String>()
            val avatarRequests = ArrayList<AvatarRequest>()
            db.withTransaction {
                for (row in list.viewers) {
                    val viewerKey = crypto.fingerprint(StatusIdentity.viewerKeySource(sourcePackage, row.name))
                    val liked = if (list.likeSignalSeen) row.liked else null
                    val existing = dao.findViewer(statusId, viewerKey)
                    if (existing == null) {
                        val id = dao.insertViewer(
                            StatusViewerEntity(
                                statusId = statusId,
                                viewerKey = viewerKey,
                                displayNameEncrypted = crypto.encrypt(row.name, Field.VIEWER_NAME),
                                viewedAt = row.viewedAt,
                                viewedText = row.timeText.takeIf { it.isNotBlank() },
                                viewedPrecision = row.precision?.name,
                                liked = liked,
                                firstCapturedAt = now,
                                lastCapturedAt = now
                            )
                        )
                        if (id != -1L) {
                            created++
                            newNames += row.name
                        }
                    } else {
                        dao.touchViewer(existing.id, now, row.viewedAt, row.timeText.takeIf { it.isNotBlank() }, row.precision?.name, liked)
                    }
                    val bounds = row.avatar
                    if (wantAvatars && bounds != null) {
                        val age = avatars.ageMillis(avatarKey(viewerKey))
                        if (age == null || age > AVATAR_REFRESH_MS) avatarRequests += AvatarRequest(viewerKey, bounds)
                    }
                }
                dao.touchPost(statusId, now, list.reportedTotal)
            }
            if (created > 0) logNewViewers(statusId, newNames, created, now)
            RecordResult(
                statusId = statusId,
                newViewers = created,
                totalCaptured = dao.countViewers(statusId),
                reportedTotal = list.reportedTotal,
                avatarRequests = avatarRequests.distinctBy { it.viewerKey }
            )
        }
    }

    /** Daftar Status milik pengguna (dengan jumlah tayang) → riwayat Status walau daftar penonton belum dibuka. */
    suspend fun recordMyStatusList(sourcePackage: String, items: List<StatusScreenParser.MyStatusItem>, now: Long, zone: ZoneId): Int =
        withContext(Dispatchers.IO) {
            crypto.ensureReady()
            var touched = 0
            for (item in items) {
                val parsed = TimeExpressionParser.parse(item.postedText, now, zone) ?: continue
                val synthetic = StatusScreenParser.Result.ViewerList(
                    headerFound = false,
                    headerWindow = null,
                    reportedTotal = item.views,
                    postedText = item.postedText,
                    postedAt = parsed.epochMillis,
                    postedPrecision = parsed.precision,
                    viewers = emptyList(),
                    likeSignalSeen = false
                )
                resolvePost(sourcePackage, synthetic, now, now)
                touched++
            }
            touched
        }

    private suspend fun logNewViewers(statusId: Long, names: List<String>, count: Int, now: Long) {
        val post = dao.getPost(statusId)
        val statusText = post?.postedAt?.let { "Status ${describeTime(it)}" } ?: "Status"
        val current = viewerActivity[statusId]
        if (current != null && now - current.startedAt < ACTIVITY_MERGE_MS) {
            current.count += count
            current.names += names
            activity.update(current.eventId, viewersSummary(current.count, current.names, statusText), now)
        } else {
            val id = activity.log(ActivityType.STATUS_VIEWERS, viewersSummary(count, names, statusText), refId = statusId, now = now)
            if (id != null) viewerActivity[statusId] = ViewerActivityAggregate(id, now, names.toMutableList(), count)
        }
    }

    private fun viewersSummary(count: Int, names: List<String>, statusText: String): String {
        val shown = names.distinct().take(3)
        val rest = count - shown.size
        val who = if (rest > 0) shown.joinToString(", ") + " dan $rest lainnya" else shown.joinToString(", ")
        return "$count penonton baru tercatat di $statusText: $who"
    }

    // =====================================================================
    // Membaca (sudah didekripsi)
    // =====================================================================

    fun observePosts(): Flow<List<StatusPostItem>> = dao.observePostSummaries().map { rows ->
        rows.map { r ->
            val p = r.post
            StatusPostItem(
                id = p.id,
                sourcePackage = p.sourcePackage,
                postedAt = p.postedAt,
                postedPrecision = p.postedPrecision?.let { name -> TimeExpressionParser.Precision.entries.firstOrNull { it.name == name } },
                isSession = StatusIdentity.isSession(p.identity),
                reportedViewers = p.reportedViewers,
                capturedViewers = r.capturedViewers,
                likedCount = r.likedCount,
                label = crypto.decryptOrNull(p.labelEncrypted, Field.STATUS_LABEL),
                firstCapturedAt = p.firstCapturedAt,
                lastCapturedAt = p.lastCapturedAt
            )
        }
    }.flowOn(Dispatchers.Default)

    fun observePost(id: Long): Flow<StatusPostItem?> = observePosts().map { list -> list.firstOrNull { it.id == id } }

    fun observeViewers(statusId: Long): Flow<List<StatusViewerItem>> =
        dao.observeViewers(statusId).map { list -> list.map { it.toItem() } }.flowOn(Dispatchers.Default)

    fun observeSummary(): Flow<StatusSummary> =
        combine(dao.observePostCount(), dao.observeUniqueViewerCount()) { posts, viewers -> StatusSummary(posts, viewers) }

    /** Semua penonton, dikelompokkan per orang: berapa Status yang dilihat & kapan terakhir aktif. */
    fun observeRankings(): Flow<List<ViewerRanking>> = dao.observeAllViewers().map { all ->
        all.groupBy { it.viewerKey }.map { (key, rows) ->
            val latest = rows.maxByOrNull { it.lastCapturedAt }!!
            ViewerRanking(
                viewerKey = key,
                name = crypto.decryptOrNull(latest.displayNameEncrypted, Field.VIEWER_NAME) ?: UNREADABLE,
                statusesViewed = rows.map { it.statusId }.distinct().size,
                lastViewedAt = rows.mapNotNull { it.viewedAt }.maxOrNull(),
                likes = rows.count { it.liked == true }
            )
        }
    }.flowOn(Dispatchers.Default)

    fun observeViewerProfile(viewerKey: String, zone: ZoneId = ZoneId.systemDefault()): Flow<ViewerProfile?> =
        combine(dao.observeViewerHistory(viewerKey), dao.observePostCount()) { rows, total ->
            if (rows.isEmpty()) return@combine null
            val latest = rows.maxByOrNull { it.viewer.lastCapturedAt }!!.viewer
            val viewTimes = rows.mapNotNull { it.viewer.viewedAt }
            val delays = rows.mapNotNull { r ->
                val posted = r.postPostedAt ?: return@mapNotNull null
                val viewed = r.viewer.viewedAt ?: return@mapNotNull null
                (viewed - posted).takeIf { it >= 0 }?.div(60_000L)
            }
            ViewerProfile(
                viewerKey = viewerKey,
                name = crypto.decryptOrNull(latest.displayNameEncrypted, Field.VIEWER_NAME) ?: UNREADABLE,
                statusesViewed = rows.map { it.viewer.statusId }.distinct().size,
                totalStatuses = total,
                likes = rows.count { it.viewer.liked == true },
                likesKnown = rows.any { it.viewer.liked != null },
                firstViewedAt = viewTimes.minOrNull(),
                lastViewedAt = viewTimes.maxOrNull(),
                medianDelayMinutes = StatsMath.median(delays),
                hourHistogram = StatsMath.hourHistogram(viewTimes, zone),
                history = rows.map { r ->
                    ViewerHistoryEntry(
                        statusId = r.viewer.statusId,
                        statusTime = r.postPostedAt ?: r.postFirstCapturedAt,
                        statusPostedKnown = r.postPostedAt != null,
                        viewedAt = r.viewer.viewedAt,
                        viewedText = r.viewer.viewedText,
                        liked = r.viewer.liked
                    )
                }
            )
        }.flowOn(Dispatchers.Default)

    suspend fun rename(statusId: Long, label: String?) = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        dao.setLabel(statusId, label?.trim()?.takeIf { it.isNotEmpty() }?.let { crypto.encrypt(it, Field.STATUS_LABEL) })
    }

    suspend fun deletePost(statusId: Long) = withContext(Dispatchers.IO) { dao.deletePost(statusId) }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        val keys = dao.getAllViewers().map { it.viewerKey }.toSet()
        dao.deleteAll()
        keys.forEach { avatars.delete(avatarKey(it)) }
        viewerActivity.clear()
    }

    private fun StatusViewerEntity.toItem() = StatusViewerItem(
        id = id,
        statusId = statusId,
        viewerKey = viewerKey,
        name = crypto.decryptOrNull(displayNameEncrypted, Field.VIEWER_NAME) ?: UNREADABLE,
        viewedAt = viewedAt,
        viewedText = viewedText,
        viewedPrecision = viewedPrecision?.let { name -> TimeExpressionParser.Precision.entries.firstOrNull { it.name == name } },
        liked = liked,
        firstCapturedAt = firstCapturedAt,
        lastCapturedAt = lastCapturedAt
    )

    private fun describeTime(ms: Long): String =
        java.time.format.DateTimeFormatter.ofPattern("d MMM, HH.mm", java.util.Locale.forLanguageTag("id-ID"))
            .format(java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

    companion object {
        const val UNREADABLE = "(nama tidak dapat dibaca)"
        const val AVATAR_PREFIX = "v_"
        private const val AVATAR_REFRESH_MS = 3L * 24 * 60 * 60 * 1000
        private const val ACTIVITY_MERGE_MS = 10 * 60_000L

        fun avatarKey(viewerKey: String): String = AVATAR_PREFIX + viewerKey
    }
}
