package com.messagevault.app.data.settings

import com.messagevault.app.core.MonitoredApps

enum class ThemeMode(val label: String) {
    DARK("Gelap"),
    LIGHT("Terang"),
    SYSTEM("Ikuti sistem")
}

/** Pilihan kebijakan penyimpanan arsip (0 = simpan selamanya). */
val RETENTION_OPTIONS = listOf(0, 30, 90, 180, 365)
val AUTO_LOCK_OPTIONS = listOf(0, 30, 60, 300)

data class AppSettings(
    val archivingEnabled: Boolean = true,
    val monitorWhatsApp: Boolean = true,
    val monitorWhatsAppBusiness: Boolean = true,
    val recordHiddenNotifications: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val pinIterations: Int = 0,
    val autoLockSeconds: Int = 60,
    val secureScreen: Boolean = true,
    val retentionDays: Int = 0,
    val keepDeletedOnRetention: Boolean = true,
    val onboardingDone: Boolean = false,
    val pinFailedAttempts: Int = 0,
    val pinLockoutUntil: Long = 0L,
    /** Story Analytics: rekam daftar penonton saat layar "Dilihat oleh" dibuka (butuh izin Aksesibilitas). */
    val statusRecordingEnabled: Boolean = true,
    /** Ambil foto profil penonton dari layar (tangkapan sesaat, hanya area foto yang disimpan). */
    val statusAvatarCapture: Boolean = true,
    /** Media Manager: cocokkan file dengan notifikasi media berdasarkan waktu (hanya jika pasti). */
    val mediaSenderMatching: Boolean = true,
    /** Folder tujuan cadangan media (URI SAF); khusus perangkat ini, tidak ikut backup. */
    val mediaBackupTreeUri: String? = null
) {
    val pinConfigured: Boolean get() = !pinHash.isNullOrBlank() && !pinSalt.isNullOrBlank()

    /** Paket yang boleh diarsipkan. Simulasi selalu diizinkan agar Uji Mandiri bisa berjalan. */
    fun monitoredPackages(): Set<String> = buildSet {
        if (monitorWhatsApp) add(MonitoredApps.WHATSAPP)
        if (monitorWhatsAppBusiness) add(MonitoredApps.WHATSAPP_BUSINESS)
        add(MonitoredApps.SIMULATION)
    }
}
