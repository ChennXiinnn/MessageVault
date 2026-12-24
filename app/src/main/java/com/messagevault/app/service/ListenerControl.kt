package com.messagevault.app.service

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Status koneksi listener di proses aplikasi ini (true saat sistem sedang mengikat layanan). */
object ListenerStatus {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    internal fun setConnected(value: Boolean) {
        _connected.value = value
    }
}

/** Utilitas izin Notification Access, koneksi ulang listener, dan pengaturan baterai. */
object ListenerControl {

    fun component(context: Context) = ComponentName(context, WhatsAppNotificationListener::class.java)

    /** Apakah pemilik HP sudah memberi izin Notification Access untuk MessageVault. */
    fun isPermissionGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Meminta sistem mengikat ulang listener (resmi, API 24+). */
    fun requestRebind(context: Context): Boolean {
        if (!isPermissionGranted(context)) return false
        return try {
            NotificationListenerService.requestRebind(component(context))
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Pemulihan lebih kuat: menonaktifkan lalu mengaktifkan kembali komponen listener agar
     * sistem melakukan bind ulang. Izin Notification Access tetap tersimpan.
     */
    fun forceRebind(context: Context) {
        val pm = context.packageManager
        val component = component(context)
        try {
            pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        } catch (_: Exception) {
        }
        requestRebind(context)
    }

    /** Membuka halaman izin Notification Access (langsung ke MessageVault bila didukung). */
    fun openPermissionSettings(context: Context) {
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())
                )
            }
            add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        startFirstAvailable(context, intents)
    }

    /** Halaman Info Aplikasi — dibutuhkan untuk "Izinkan setelan terbatas" di Android 13+. */
    fun openAppDetails(context: Context) {
        startFirstAvailable(
            context,
            listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        )
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Daftar pengecualian optimasi baterai (tidak butuh izin khusus). */
    fun openBatterySettings(context: Context) {
        startFirstAvailable(
            context,
            listOf(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            )
        )
    }

    /**
     * Setelan yang menyembunyikan isi notifikasi: halaman asisten notifikasi bila HP-nya menyediakan, atau halaman Notifikasi.
     * Di Samsung: Notifikasi → Pengaturan lanjutan → "Sarankan tindakan dan balasan untuk notifikasi".
     */
    fun openHiddenContentSettings(context: Context): Boolean = startFirstAvailable(
        context,
        listOf(
            Intent("android.settings.NOTIFICATION_ASSISTANT_SETTINGS"),
            Intent("android.settings.NOTIFICATION_SETTINGS"),
            Intent("android.settings.ALL_APPS_NOTIFICATION_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS)
        )
    )

    /** Notifikasi WhatsApp di setelan HP, untuk memeriksa apakah dimatikan. */
    fun openAppNotificationSettings(context: Context, packageName: String): Boolean = startFirstAvailable(
        context,
        listOf(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        )
    )

    fun isAppInstalled(context: Context, packageName: String): Boolean = try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun openApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return startFirstAvailable(context, listOf(intent))
    }

    private fun startFirstAvailable(context: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }
}
