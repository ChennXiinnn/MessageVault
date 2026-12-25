package com.messagevault.app.service

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Status pembaca layar Status (layanan Aksesibilitas) yang bisa diamati UI. Hanya di memori. */
object StatusReaderState {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    data class LastCapture(
        val at: Long,
        val statusId: Long,
        val capturedViewers: Int,
        val reportedViewers: Int?,
        val newViewers: Int
    )

    private val _lastCapture = MutableStateFlow<LastCapture?>(null)
    val lastCapture: StateFlow<LastCapture?> = _lastCapture.asStateFlow()

    data class CalibrationEntry(val capturedAt: Long, val layoutHash: Int, val recognized: String, val text: String)

    private val _calibrationUntil = MutableStateFlow(0L)
    val calibrationUntil: StateFlow<Long> = _calibrationUntil.asStateFlow()

    private val _calibration = MutableStateFlow<List<CalibrationEntry>>(emptyList())
    val calibration: StateFlow<List<CalibrationEntry>> = _calibration.asStateFlow()

    internal fun setConnected(value: Boolean) {
        _connected.value = value
    }

    internal fun reportCapture(capture: LastCapture) {
        _lastCapture.value = capture
    }

    fun armCalibration(durationMillis: Long = 3 * 60_000L) {
        _calibration.value = emptyList()
        _calibrationUntil.value = System.currentTimeMillis() + durationMillis
    }

    fun stopCalibration() {
        _calibrationUntil.value = 0L
    }

    fun clearCalibration() {
        _calibration.value = emptyList()
    }

    fun isCalibrating(now: Long = System.currentTimeMillis()): Boolean = now < _calibrationUntil.value

    /** Menyimpan rekaman (sudah disamarkan) bila struktur layarnya belum ada; maksimal [MAX_ENTRIES] terakhir. */
    internal fun addCalibration(entry: CalibrationEntry) {
        _calibration.update { list ->
            if (list.any { it.layoutHash == entry.layoutHash }) list
            else (list + entry).takeLast(MAX_ENTRIES)
        }
    }

    private const val MAX_ENTRIES = 8
}

/** Membuka pengaturan & memeriksa izin layanan Aksesibilitas pembaca Status. */
object AccessibilityControl {

    fun component(context: Context) = ComponentName(context, StatusAccessibilityService::class.java)

    fun isEnabled(context: Context): Boolean {
        // Saat aplikasinya sedang dilepas, Android menolak pertanyaan ini dengan SecurityException.
        val enabled = runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }.getOrNull()
            ?: return false
        val me = component(context)
        return enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == me }
    }

    /** Membuka halaman layanan ini di Pengaturan Aksesibilitas (atau daftar Aksesibilitas bila tidak didukung). */
    fun openSettings(context: Context): Boolean {
        val component = component(context).flattenToString()
        val candidates = listOf(
            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, component),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }

    /** Info aplikasi: di Android 13+ di sini ada menu ⋮ → "Izinkan setelan terbatas" untuk APK dari luar Play Store. */
    fun openAppInfo(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: ActivityNotFoundException) {
        }
    }
}
