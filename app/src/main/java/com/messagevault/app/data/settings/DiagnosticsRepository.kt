package com.messagevault.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.diagnosticsStore: DataStore<Preferences> by preferencesDataStore(name = "diagnostics")

/** Statistik kesehatan layanan pengarsipan. Tidak pernah berisi isi pesan atau nama kontak. */
data class Diagnostics(
    val lastConnectedAt: Long = 0,
    val lastDisconnectedAt: Long = 0,
    val lastNotificationAt: Long = 0,
    val lastCaptureAt: Long = 0,
    val notificationsSeen: Long = 0,
    val messagesSaved: Long = 0,
    val duplicatesSkipped: Long = 0,
    val notificationsSkipped: Long = 0,
    val lastSkipReason: String? = null,
    val revocationsDetected: Long = 0,
    val possibleRevocations: Long = 0,
    val lastRevocationAt: Long = 0,
    val errorCount: Long = 0,
    val lastError: String? = null,
    val lastErrorAt: Long = 0,
    val lastRemovalReason: String? = null,
    val lastRebindRequestAt: Long = 0,
    val lastMaintenanceAt: Long = 0,
    val lastRetentionDeleted: Long = 0,
    val delayedTestTag: String? = null,
    val delayedTestScheduledAt: Long = 0,
    /** Pesan yang isinya disembunyikan Android: jumlah seluruhnya dan kapan terakhir. */
    val hiddenBySystem: Long = 0,
    val lastHiddenAt: Long = 0,
    /** "Tes baca" terakhir: kapan, dan apakah ada contoh laporan yang disembunyikan. */
    val readTestAt: Long = 0,
    val readTestHidden: Boolean = false
)

class DiagnosticsRepository(context: Context) {
    private val store = context.applicationContext.diagnosticsStore

    private object K {
        val CONNECTED = longPreferencesKey("last_connected_at")
        val DISCONNECTED = longPreferencesKey("last_disconnected_at")
        val NOTIFICATION = longPreferencesKey("last_notification_at")
        val CAPTURE = longPreferencesKey("last_capture_at")
        val SEEN = longPreferencesKey("notifications_seen")
        val SAVED = longPreferencesKey("messages_saved")
        val DUPLICATES = longPreferencesKey("duplicates_skipped")
        val SKIPPED = longPreferencesKey("notifications_skipped")
        val SKIP_REASON = stringPreferencesKey("last_skip_reason")
        val REVOKED = longPreferencesKey("revocations_detected")
        val POSSIBLE = longPreferencesKey("possible_revocations")
        val REVOKED_AT = longPreferencesKey("last_revocation_at")
        val ERRORS = longPreferencesKey("error_count")
        val ERROR = stringPreferencesKey("last_error")
        val ERROR_AT = longPreferencesKey("last_error_at")
        val REMOVAL = stringPreferencesKey("last_removal_reason")
        val REBIND = longPreferencesKey("last_rebind_request_at")
        val MAINTENANCE = longPreferencesKey("last_maintenance_at")
        val RETENTION_DELETED = longPreferencesKey("last_retention_deleted")
        val DELAYED_TAG = stringPreferencesKey("delayed_test_tag")
        val DELAYED_AT = longPreferencesKey("delayed_test_scheduled_at")
        val HIDDEN = longPreferencesKey("hidden_by_system")
        val HIDDEN_AT = longPreferencesKey("last_hidden_at")
        val READ_TEST_AT = longPreferencesKey("read_test_at")
        val READ_TEST_HIDDEN = longPreferencesKey("read_test_hidden")
    }

    val diagnostics: Flow<Diagnostics> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            Diagnostics(
                lastConnectedAt = p[K.CONNECTED] ?: 0L,
                lastDisconnectedAt = p[K.DISCONNECTED] ?: 0L,
                lastNotificationAt = p[K.NOTIFICATION] ?: 0L,
                lastCaptureAt = p[K.CAPTURE] ?: 0L,
                notificationsSeen = p[K.SEEN] ?: 0L,
                messagesSaved = p[K.SAVED] ?: 0L,
                duplicatesSkipped = p[K.DUPLICATES] ?: 0L,
                notificationsSkipped = p[K.SKIPPED] ?: 0L,
                lastSkipReason = p[K.SKIP_REASON],
                revocationsDetected = p[K.REVOKED] ?: 0L,
                possibleRevocations = p[K.POSSIBLE] ?: 0L,
                lastRevocationAt = p[K.REVOKED_AT] ?: 0L,
                errorCount = p[K.ERRORS] ?: 0L,
                lastError = p[K.ERROR],
                lastErrorAt = p[K.ERROR_AT] ?: 0L,
                lastRemovalReason = p[K.REMOVAL],
                lastRebindRequestAt = p[K.REBIND] ?: 0L,
                lastMaintenanceAt = p[K.MAINTENANCE] ?: 0L,
                lastRetentionDeleted = p[K.RETENTION_DELETED] ?: 0L,
                delayedTestTag = p[K.DELAYED_TAG],
                delayedTestScheduledAt = p[K.DELAYED_AT] ?: 0L,
                hiddenBySystem = p[K.HIDDEN] ?: 0L,
                lastHiddenAt = p[K.HIDDEN_AT] ?: 0L,
                readTestAt = p[K.READ_TEST_AT] ?: 0L,
                readTestHidden = (p[K.READ_TEST_HIDDEN] ?: 0L) > 0
            )
        }

    suspend fun recordConnected(now: Long) = store.edit { it[K.CONNECTED] = now }
    suspend fun recordDisconnected(now: Long) = store.edit { it[K.DISCONNECTED] = now }
    suspend fun recordRebindRequest(now: Long) = store.edit { it[K.REBIND] = now }
    suspend fun recordRemoval(reason: String) = store.edit { it[K.REMOVAL] = reason }

    suspend fun recordSkip(now: Long, reason: String) = store.edit {
        it[K.NOTIFICATION] = now
        it[K.SEEN] = (it[K.SEEN] ?: 0L) + 1
        it[K.SKIPPED] = (it[K.SKIPPED] ?: 0L) + 1
        it[K.SKIP_REASON] = reason
    }

    suspend fun recordCapture(now: Long, inserted: Int, duplicates: Int, revoked: Int, possiblyRevoked: Int) = store.edit {
        it[K.NOTIFICATION] = now
        it[K.SEEN] = (it[K.SEEN] ?: 0L) + 1
        if (inserted > 0) {
            it[K.CAPTURE] = now
            it[K.SAVED] = (it[K.SAVED] ?: 0L) + inserted
        }
        if (duplicates > 0) it[K.DUPLICATES] = (it[K.DUPLICATES] ?: 0L) + duplicates
        if (revoked > 0) {
            it[K.REVOKED] = (it[K.REVOKED] ?: 0L) + revoked
            it[K.REVOKED_AT] = now
        }
        if (possiblyRevoked > 0) it[K.POSSIBLE] = (it[K.POSSIBLE] ?: 0L) + possiblyRevoked
    }

    suspend fun recordHidden(now: Long, count: Int) = store.edit {
        it[K.HIDDEN] = (it[K.HIDDEN] ?: 0L) + count
        it[K.HIDDEN_AT] = now
    }

    suspend fun recordReadTest(now: Long, hidden: Int) = store.edit {
        it[K.READ_TEST_AT] = now
        it[K.READ_TEST_HIDDEN] = hidden.toLong()
    }

    suspend fun recordError(now: Long, message: String) = store.edit {
        it[K.ERRORS] = (it[K.ERRORS] ?: 0L) + 1
        it[K.ERROR] = message.take(300)
        it[K.ERROR_AT] = now
    }

    suspend fun recordMaintenance(now: Long, retentionDeleted: Int) = store.edit {
        it[K.MAINTENANCE] = now
        it[K.RETENTION_DELETED] = retentionDeleted.toLong()
    }

    suspend fun setDelayedTest(tag: String?, scheduledAt: Long) = store.edit {
        if (tag == null) it.remove(K.DELAYED_TAG) else it[K.DELAYED_TAG] = tag
        it[K.DELAYED_AT] = scheduledAt
    }

    suspend fun resetCounters() = store.edit {
        listOf(K.SEEN, K.SAVED, K.DUPLICATES, K.SKIPPED, K.REVOKED, K.POSSIBLE, K.ERRORS, K.HIDDEN, K.HIDDEN_AT, K.READ_TEST_HIDDEN).forEach { key -> it.remove(key) }
        it.remove(K.ERROR)
        it.remove(K.SKIP_REASON)
    }
}
