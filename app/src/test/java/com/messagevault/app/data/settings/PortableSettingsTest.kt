package com.messagevault.app.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pengaturan yang ikut backup harus utuh bolak-balik, tervalidasi, dan tidak pernah memuat data keamanan. */
class PortableSettingsTest {

    /** Meniru SettingsRepository.applyPortable terhadap model (tanpa DataStore). */
    private fun AppSettings.with(u: PortableSettings.Update) = copy(
        archivingEnabled = u.archivingEnabled ?: archivingEnabled,
        monitorWhatsApp = u.monitorWhatsApp ?: monitorWhatsApp,
        monitorWhatsAppBusiness = u.monitorWhatsAppBusiness ?: monitorWhatsAppBusiness,
        recordHiddenNotifications = u.recordHiddenNotifications ?: recordHiddenNotifications,
        themeMode = u.themeMode ?: themeMode,
        autoLockSeconds = u.autoLockSeconds ?: autoLockSeconds,
        secureScreen = u.secureScreen ?: secureScreen,
        retentionDays = u.retentionDays ?: retentionDays,
        keepDeletedOnRetention = u.keepDeletedOnRetention ?: keepDeletedOnRetention,
        statusRecordingEnabled = u.statusRecordingEnabled ?: statusRecordingEnabled,
        statusAvatarCapture = u.statusAvatarCapture ?: statusAvatarCapture,
        mediaSenderMatching = u.mediaSenderMatching ?: mediaSenderMatching
    )

    private val custom = AppSettings(
        archivingEnabled = false,
        monitorWhatsApp = true,
        monitorWhatsAppBusiness = false,
        recordHiddenNotifications = false,
        themeMode = ThemeMode.LIGHT,
        autoLockSeconds = 300,
        secureScreen = false,
        retentionDays = 90,
        keepDeletedOnRetention = false,
        statusRecordingEnabled = false,
        statusAvatarCapture = false,
        mediaSenderMatching = false
    )

    @Test
    fun encodeLaluDecode_kembaliUtuh() {
        val update = PortableSettings.decode(PortableSettings.encode(custom))
        assertEquals(12, update.count)
        assertEquals(custom, AppSettings().with(update))
    }

    @Test
    fun dataKeamananTidakPernahIkut() {
        val secured = custom.copy(
            appLockEnabled = true, biometricEnabled = true, pinHash = "hash", pinSalt = "salt",
            pinIterations = 120_000, onboardingDone = true, pinFailedAttempts = 3, pinLockoutUntil = 99L,
            mediaBackupTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ABackup"
        )
        val encoded = PortableSettings.encode(secured)
        assertEquals(
            setOf(
                "archiving_enabled", "monitor_whatsapp", "monitor_whatsapp_business", "record_hidden_notifications",
                "theme_mode", "auto_lock_seconds", "secure_screen", "retention_days", "keep_deleted_on_retention",
                "status_recording_enabled", "status_avatar_capture", "media_sender_matching"
            ),
            encoded.keys
        )
        assertFalse(encoded.values.any { it == "hash" || it == "salt" || it.startsWith("content://") })
        // Diterapkan ke perangkat lain: PIN & kunci di sana tetap seperti semula.
        val target = AppSettings(appLockEnabled = false, pinHash = null, onboardingDone = false)
        val restored = target.with(PortableSettings.decode(encoded))
        assertFalse(restored.appLockEnabled)
        assertNull(restored.pinHash)
        assertFalse(restored.onboardingDone)
    }

    @Test
    fun nilaiTidakValidDiabaikan() {
        val update = PortableSettings.decode(
            mapOf(
                "retention_days" to "45",          // bukan pilihan di layar Pengaturan
                "auto_lock_seconds" to "-1",
                "theme_mode" to "NEON",
                "secure_screen" to "ya",
                "archiving_enabled" to "TRUE ",   // spasi dibuang, tetapi huruf besar ditolak (strict)
                "monitor_whatsapp" to " false ",
                "pin_hash" to "coba-coba",        // kunci tak dikenal/terlarang diabaikan
                "kunci_versi_baru" to "x"
            )
        )
        assertNull(update.retentionDays)
        assertNull(update.autoLockSeconds)
        assertNull(update.themeMode)
        assertNull(update.secureScreen)
        assertNull(update.archivingEnabled)
        assertEquals(false, update.monitorWhatsApp)
        assertEquals(1, update.count)
    }

    @Test
    fun semuaPilihanDiLayarPengaturanDiterima() {
        for (days in RETENTION_OPTIONS) {
            assertEquals(days, PortableSettings.decode(mapOf("retention_days" to days.toString())).retentionDays)
        }
        for (seconds in AUTO_LOCK_OPTIONS) {
            assertEquals(seconds, PortableSettings.decode(mapOf("auto_lock_seconds" to seconds.toString())).autoLockSeconds)
        }
        for (mode in ThemeMode.entries) {
            assertEquals(mode, PortableSettings.decode(mapOf("theme_mode" to mode.name)).themeMode)
        }
        assertTrue(PortableSettings.decode(emptyMap()).count == 0)
    }
}
