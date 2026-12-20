package com.messagevault.app.data.settings

/**
 * Pengaturan "portabel": dicerminkan ke tabel database `app_settings` dan ikut di dalam file backup,
 * sehingga terbawa saat arsip dipulihkan (mode *ganti*) di HP baru.
 *
 * SENGAJA tidak termasuk: PIN, status kunci aplikasi, biometrik, jumlah percobaan PIN, status
 * onboarding, dan folder tujuan cadangan media (izin folder SAF hanya berlaku di perangkat ini). Keamanan di perangkat baru harus diatur sendiri oleh pemiliknya, dan memulihkan PIN lama
 * dari file backup justru bisa mengunci pemilik di luar aplikasinya sendiri.
 */
object PortableSettings {
    const val ARCHIVING = "archiving_enabled"
    const val MONITOR_WA = "monitor_whatsapp"
    const val MONITOR_WAB = "monitor_whatsapp_business"
    const val RECORD_HIDDEN = "record_hidden_notifications"
    const val THEME = "theme_mode"
    const val AUTO_LOCK = "auto_lock_seconds"
    const val SECURE_SCREEN = "secure_screen"
    const val RETENTION = "retention_days"
    const val KEEP_DELETED = "keep_deleted_on_retention"
    const val STATUS_RECORDING = "status_recording_enabled"
    const val STATUS_AVATAR = "status_avatar_capture"
    const val MEDIA_MATCHING = "media_sender_matching"

    /** Nilai pengaturan saat ini dalam bentuk teks (urutan tetap, agar mudah dibaca di backup). */
    fun encode(s: AppSettings): Map<String, String> = linkedMapOf(
        ARCHIVING to s.archivingEnabled.toString(),
        MONITOR_WA to s.monitorWhatsApp.toString(),
        MONITOR_WAB to s.monitorWhatsAppBusiness.toString(),
        RECORD_HIDDEN to s.recordHiddenNotifications.toString(),
        THEME to s.themeMode.name,
        AUTO_LOCK to s.autoLockSeconds.toString(),
        SECURE_SCREEN to s.secureScreen.toString(),
        RETENTION to s.retentionDays.toString(),
        KEEP_DELETED to s.keepDeletedOnRetention.toString(),
        STATUS_RECORDING to s.statusRecordingEnabled.toString(),
        STATUS_AVATAR to s.statusAvatarCapture.toString(),
        MEDIA_MATCHING to s.mediaSenderMatching.toString()
    )

    /**
     * Perubahan yang akan diterapkan. `null` berarti kunci tidak ada atau nilainya tidak valid,
     * dan nilai yang sedang berlaku dipertahankan.
     */
    data class Update(
        val archivingEnabled: Boolean? = null,
        val monitorWhatsApp: Boolean? = null,
        val monitorWhatsAppBusiness: Boolean? = null,
        val recordHiddenNotifications: Boolean? = null,
        val themeMode: ThemeMode? = null,
        val autoLockSeconds: Int? = null,
        val secureScreen: Boolean? = null,
        val retentionDays: Int? = null,
        val keepDeletedOnRetention: Boolean? = null,
        val statusRecordingEnabled: Boolean? = null,
        val statusAvatarCapture: Boolean? = null,
        val mediaSenderMatching: Boolean? = null
    ) {
        /** Jumlah pengaturan yang benar-benar akan diterapkan. */
        val count: Int
            get() = listOf(
                archivingEnabled, monitorWhatsApp, monitorWhatsAppBusiness, recordHiddenNotifications,
                themeMode, autoLockSeconds, secureScreen, retentionDays, keepDeletedOnRetention,
                statusRecordingEnabled, statusAvatarCapture, mediaSenderMatching
            ).count { it != null }
    }

    /**
     * Membaca nilai dari tabel/backup dengan validasi ketat. Kunci yang tidak dikenal (misalnya dari
     * versi aplikasi yang lebih baru) diabaikan. Nilai di luar pilihan yang tersedia di layar Pengaturan
     * juga diabaikan, sehingga file backup yang diubah tangan tidak bisa memasukkan nilai aneh.
     */
    fun decode(values: Map<String, String>): Update = Update(
        archivingEnabled = values[ARCHIVING].strictBoolean(),
        monitorWhatsApp = values[MONITOR_WA].strictBoolean(),
        monitorWhatsAppBusiness = values[MONITOR_WAB].strictBoolean(),
        recordHiddenNotifications = values[RECORD_HIDDEN].strictBoolean(),
        themeMode = values[THEME]?.trim()?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } },
        autoLockSeconds = values[AUTO_LOCK]?.trim()?.toIntOrNull()?.takeIf { it in AUTO_LOCK_OPTIONS },
        secureScreen = values[SECURE_SCREEN].strictBoolean(),
        retentionDays = values[RETENTION]?.trim()?.toIntOrNull()?.takeIf { it in RETENTION_OPTIONS },
        keepDeletedOnRetention = values[KEEP_DELETED].strictBoolean(),
        statusRecordingEnabled = values[STATUS_RECORDING].strictBoolean(),
        statusAvatarCapture = values[STATUS_AVATAR].strictBoolean(),
        mediaSenderMatching = values[MEDIA_MATCHING].strictBoolean()
    )

    private fun String?.strictBoolean(): Boolean? = this?.trim()?.toBooleanStrictOrNull()
}
