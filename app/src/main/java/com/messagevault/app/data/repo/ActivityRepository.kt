package com.messagevault.app.data.repo

import com.messagevault.app.data.db.ActivityEventEntity
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class ActivityType(val label: String) {
    STATUS_NEW("Status tercatat"),
    STATUS_VIEWERS("Penonton tercatat"),
    VIEW_ONCE("Sekali lihat diterima"),
    RESEND_REQUEST("Minta kirim ulang"),
    MEDIA_FOLDER("Folder media"),
    MEDIA_SCAN("Pemindaian media"),
    MEDIA_BACKUP("Cadangan media"),
    CALIBRATION("Kalibrasi pembaca Status");

    companion object {
        fun fromName(name: String?): ActivityType = entries.firstOrNull { it.name == name } ?: STATUS_NEW
    }
}

data class ActivityItem(
    val id: Long,
    val type: ActivityType,
    val occurredAt: Long,
    val summary: String,
    val refId: Long?
)

/**
 * Riwayat aktivitas aplikasi (bukan isi pesan). Ringkasan bisa memuat nama kontak, jadi disimpan terenkripsi.
 * Dibersihkan otomatis setelah [RETENTION_DAYS] hari oleh MaintenanceWorker.
 */
class ActivityRepository(db: AppDatabase, private val crypto: CryptoManager) {
    private val dao = db.activityDao()

    suspend fun log(type: ActivityType, summary: String, refId: Long? = null, now: Long = System.currentTimeMillis()): Long? =
        withContext(Dispatchers.IO) {
            try {
                crypto.ensureReady()
                dao.insert(
                    ActivityEventEntity(
                        type = type.name,
                        occurredAt = now,
                        summaryEncrypted = crypto.encrypt(summary, Field.ACTIVITY_TEXT),
                        refId = refId
                    )
                )
            } catch (_: Exception) {
                null // Riwayat aktivitas bersifat pelengkap; kegagalan tidak boleh menggagalkan proses utama.
            }
        }

    suspend fun update(id: Long, summary: String, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        try {
            dao.update(id, crypto.encrypt(summary, Field.ACTIVITY_TEXT), now)
        } catch (_: Exception) {
        }
    }

    fun observe(type: ActivityType? = null, limit: Int = 300): Flow<List<ActivityItem>> =
        dao.observe(type?.name, limit).map { list ->
            list.map {
                ActivityItem(
                    id = it.id,
                    type = ActivityType.fromName(it.type),
                    occurredAt = it.occurredAt,
                    summary = crypto.decryptOrNull(it.summaryEncrypted, Field.ACTIVITY_TEXT) ?: "(tidak dapat dibaca)",
                    refId = it.refId
                )
            }
        }.flowOn(Dispatchers.Default)

    suspend fun prune(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        dao.deleteOlderThan(now - RETENTION_DAYS * 86_400_000L)
    }

    suspend fun clear() = withContext(Dispatchers.IO) { dao.deleteAll() }

    companion object {
        const val RETENTION_DAYS = 90L
    }
}
