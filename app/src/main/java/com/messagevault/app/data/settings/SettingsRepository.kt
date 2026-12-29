package com.messagevault.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Pengaturan aplikasi disimpan di DataStore (lokal, di penyimpanan privat aplikasi). */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsStore

    private object Keys {
        val ARCHIVING = booleanPreferencesKey("archiving_enabled")
        val MONITOR_WA = booleanPreferencesKey("monitor_whatsapp")
        val MONITOR_WAB = booleanPreferencesKey("monitor_whatsapp_business")
        val RECORD_HIDDEN = booleanPreferencesKey("record_hidden_notifications")
        val THEME = stringPreferencesKey("theme_mode")
        val LOCK = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC = booleanPreferencesKey("biometric_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_ITER = intPreferencesKey("pin_iterations")
        val AUTO_LOCK = intPreferencesKey("auto_lock_seconds")
        val SECURE = booleanPreferencesKey("secure_screen")
        val RETENTION = intPreferencesKey("retention_days")
        val KEEP_DELETED = booleanPreferencesKey("keep_deleted_on_retention")
        val ONBOARDING = booleanPreferencesKey("onboarding_done")
        val PIN_FAILED = intPreferencesKey("pin_failed_attempts")
        val PIN_LOCKOUT = longPreferencesKey("pin_lockout_until")
        val STATUS_RECORDING = booleanPreferencesKey("status_recording_enabled")
        val STATUS_AVATAR = booleanPreferencesKey("status_avatar_capture")
        val MEDIA_MATCHING = booleanPreferencesKey("media_sender_matching")
        val MEDIA_BACKUP_TREE = stringPreferencesKey("media_backup_tree_uri")
        val BD_WORDS = stringPreferencesKey("bd_extra_problem_words")
        val BD_PREFIXES = stringPreferencesKey("bd_extra_unit_prefixes")
        val BD_REMINDERS = booleanPreferencesKey("bd_reminders_enabled")
        val SHIFT_CHECK = booleanPreferencesKey("shift_check_enabled")
        val BD_ALERTS = booleanPreferencesKey("bd_alerts_enabled")
        val GROUPS_ALL = booleanPreferencesKey("groups_set_to_all")
        val BD_COPIED_DAYS = intPreferencesKey("bd_copied_retention_days")
        val BD_ALL_GROUPS = booleanPreferencesKey("bd_all_groups")
        val BD_ENGINE = intPreferencesKey("bd_engine_version")
        val LEARNING = booleanPreferencesKey("assistant_learning")
        val OTAK = booleanPreferencesKey("otak_enabled")
        val HIDDEN_REPAIR = booleanPreferencesKey("hidden_repair_done")
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        val SEND_HINT = booleanPreferencesKey("send_hint_hidden")
    }

    val settings: Flow<AppSettings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val defaults = AppSettings()
            AppSettings(
                archivingEnabled = p[Keys.ARCHIVING] ?: defaults.archivingEnabled,
                monitorWhatsApp = p[Keys.MONITOR_WA] ?: defaults.monitorWhatsApp,
                monitorWhatsAppBusiness = p[Keys.MONITOR_WAB] ?: defaults.monitorWhatsAppBusiness,
                recordHiddenNotifications = p[Keys.RECORD_HIDDEN] ?: defaults.recordHiddenNotifications,
                themeMode = p[Keys.THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
                    ?: defaults.themeMode,
                appLockEnabled = p[Keys.LOCK] ?: defaults.appLockEnabled,
                biometricEnabled = p[Keys.BIOMETRIC] ?: defaults.biometricEnabled,
                pinHash = p[Keys.PIN_HASH],
                pinSalt = p[Keys.PIN_SALT],
                pinIterations = p[Keys.PIN_ITER] ?: 0,
                autoLockSeconds = p[Keys.AUTO_LOCK] ?: defaults.autoLockSeconds,
                secureScreen = p[Keys.SECURE] ?: defaults.secureScreen,
                retentionDays = p[Keys.RETENTION] ?: defaults.retentionDays,
                keepDeletedOnRetention = p[Keys.KEEP_DELETED] ?: defaults.keepDeletedOnRetention,
                onboardingDone = p[Keys.ONBOARDING] ?: defaults.onboardingDone,
                pinFailedAttempts = p[Keys.PIN_FAILED] ?: 0,
                pinLockoutUntil = p[Keys.PIN_LOCKOUT] ?: 0L,
                statusRecordingEnabled = p[Keys.STATUS_RECORDING] ?: defaults.statusRecordingEnabled,
                statusAvatarCapture = p[Keys.STATUS_AVATAR] ?: defaults.statusAvatarCapture,
                mediaSenderMatching = p[Keys.MEDIA_MATCHING] ?: defaults.mediaSenderMatching,
                mediaBackupTreeUri = p[Keys.MEDIA_BACKUP_TREE],
                bdExtraProblemWords = p[Keys.BD_WORDS] ?: defaults.bdExtraProblemWords,
                bdExtraUnitPrefixes = p[Keys.BD_PREFIXES] ?: defaults.bdExtraUnitPrefixes,
                bdRemindersEnabled = p[Keys.BD_REMINDERS] ?: defaults.bdRemindersEnabled,
                shiftCheckEnabled = p[Keys.SHIFT_CHECK] ?: defaults.shiftCheckEnabled,
                bdAlertsEnabled = p[Keys.BD_ALERTS] ?: defaults.bdAlertsEnabled,
                groupsSetToAll = p[Keys.GROUPS_ALL] ?: defaults.groupsSetToAll,
                bdCopiedRetentionDays = p[Keys.BD_COPIED_DAYS] ?: defaults.bdCopiedRetentionDays,
                bdAllGroups = p[Keys.BD_ALL_GROUPS] ?: defaults.bdAllGroups,
                bdEngineVersion = p[Keys.BD_ENGINE] ?: defaults.bdEngineVersion,
                assistantLearning = p[Keys.LEARNING] ?: defaults.assistantLearning,
                otakEnabled = p[Keys.OTAK] ?: defaults.otakEnabled,
                hiddenRepairDone = p[Keys.HIDDEN_REPAIR] ?: defaults.hiddenRepairDone,
                setupDone = p[Keys.SETUP_DONE] ?: defaults.setupDone,
                sendHintHidden = p[Keys.SEND_HINT] ?: defaults.sendHintHidden
            )
        }

    suspend fun current(): AppSettings = settings.first()

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        store.edit { block(it) }
    }

    suspend fun setArchivingEnabled(value: Boolean) = edit { it[Keys.ARCHIVING] = value }
    suspend fun setMonitorWhatsApp(value: Boolean) = edit { it[Keys.MONITOR_WA] = value }
    suspend fun setMonitorWhatsAppBusiness(value: Boolean) = edit { it[Keys.MONITOR_WAB] = value }
    suspend fun setRecordHidden(value: Boolean) = edit { it[Keys.RECORD_HIDDEN] = value }
    suspend fun setThemeMode(value: ThemeMode) = edit { it[Keys.THEME] = value.name }
    suspend fun setAutoLockSeconds(value: Int) = edit { it[Keys.AUTO_LOCK] = value }
    suspend fun setSecureScreen(value: Boolean) = edit { it[Keys.SECURE] = value }
    suspend fun setRetention(days: Int, keepDeleted: Boolean) = edit {
        it[Keys.RETENTION] = days
        it[Keys.KEEP_DELETED] = keepDeleted
    }
    suspend fun setOnboardingDone(value: Boolean) = edit { it[Keys.ONBOARDING] = value }
    suspend fun setStatusRecording(value: Boolean) = edit { it[Keys.STATUS_RECORDING] = value }
    suspend fun setStatusAvatarCapture(value: Boolean) = edit { it[Keys.STATUS_AVATAR] = value }
    suspend fun setMediaSenderMatching(value: Boolean) = edit { it[Keys.MEDIA_MATCHING] = value }
    suspend fun setMediaBackupTree(uri: String?) = edit {
        if (uri == null) it.remove(Keys.MEDIA_BACKUP_TREE) else it[Keys.MEDIA_BACKUP_TREE] = uri
    }
    suspend fun setBiometricEnabled(value: Boolean) = edit { it[Keys.BIOMETRIC] = value }
    suspend fun setBdExtraProblemWords(value: String) = edit { it[Keys.BD_WORDS] = splitList(value).joinToString(", ") }
    suspend fun setBdExtraUnitPrefixes(value: String) = edit { it[Keys.BD_PREFIXES] = splitList(value).joinToString(", ") }
    suspend fun setBdReminders(value: Boolean) = edit { it[Keys.BD_REMINDERS] = value }
    suspend fun setShiftCheck(value: Boolean) = edit { it[Keys.SHIFT_CHECK] = value }
    suspend fun setBdAlerts(value: Boolean) = edit { it[Keys.BD_ALERTS] = value }
    suspend fun setGroupsSetToAll(value: Boolean) = edit { it[Keys.GROUPS_ALL] = value }
    suspend fun setBdCopiedRetentionDays(value: Int) = edit { it[Keys.BD_COPIED_DAYS] = value }
    suspend fun setBdAllGroups(value: Boolean) = edit { it[Keys.BD_ALL_GROUPS] = value }
    suspend fun setBdEngineVersion(value: Int) = edit { it[Keys.BD_ENGINE] = value }
    suspend fun setAssistantLearning(value: Boolean) = edit { it[Keys.LEARNING] = value }
    suspend fun setOtakEnabled(value: Boolean) = edit { it[Keys.OTAK] = value }
    suspend fun setHiddenRepairDone() = edit { it[Keys.HIDDEN_REPAIR] = true }
    suspend fun setSetupDone(value: Boolean) = edit { it[Keys.SETUP_DONE] = value }
    suspend fun setSendHintHidden(value: Boolean) = edit { it[Keys.SEND_HINT] = value }

    suspend fun setAppLockEnabled(value: Boolean) = edit {
        it[Keys.LOCK] = value
        if (!value) it[Keys.BIOMETRIC] = false
    }

    suspend fun savePin(hash: String, salt: String, iterations: Int) = edit {
        it[Keys.PIN_HASH] = hash
        it[Keys.PIN_SALT] = salt
        it[Keys.PIN_ITER] = iterations
        it[Keys.PIN_FAILED] = 0
        it[Keys.PIN_LOCKOUT] = 0L
    }

    suspend fun clearPin() = edit {
        it.remove(Keys.PIN_HASH)
        it.remove(Keys.PIN_SALT)
        it.remove(Keys.PIN_ITER)
        it[Keys.LOCK] = false
        it[Keys.BIOMETRIC] = false
        it[Keys.PIN_FAILED] = 0
        it[Keys.PIN_LOCKOUT] = 0L
    }

    suspend fun recordPinAttempt(failedAttempts: Int, lockoutUntil: Long) = edit {
        it[Keys.PIN_FAILED] = failedAttempts
        it[Keys.PIN_LOCKOUT] = lockoutUntil
    }

    /** Menerapkan pengaturan portabel hasil restore backup. Pengaturan keamanan tidak pernah disentuh. */
    suspend fun applyPortable(update: PortableSettings.Update) = edit { p ->
        update.archivingEnabled?.let { p[Keys.ARCHIVING] = it }
        update.monitorWhatsApp?.let { p[Keys.MONITOR_WA] = it }
        update.monitorWhatsAppBusiness?.let { p[Keys.MONITOR_WAB] = it }
        update.recordHiddenNotifications?.let { p[Keys.RECORD_HIDDEN] = it }
        update.themeMode?.let { p[Keys.THEME] = it.name }
        update.autoLockSeconds?.let { p[Keys.AUTO_LOCK] = it }
        update.secureScreen?.let { p[Keys.SECURE] = it }
        update.retentionDays?.let { p[Keys.RETENTION] = it }
        update.keepDeletedOnRetention?.let { p[Keys.KEEP_DELETED] = it }
        update.statusRecordingEnabled?.let { p[Keys.STATUS_RECORDING] = it }
        update.statusAvatarCapture?.let { p[Keys.STATUS_AVATAR] = it }
        update.mediaSenderMatching?.let { p[Keys.MEDIA_MATCHING] = it }
    }
}
