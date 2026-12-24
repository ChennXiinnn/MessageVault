package com.messagevault.app.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.messagevault.app.MessageVaultApp
import com.messagevault.app.core.MonitoredApps
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Layanan pengarsipan notifikasi WhatsApp.
 *
 * - Diikat (bind) oleh sistem Android setelah pemilik HP mengaktifkan Notification Access
 *   secara manual. Tidak memakai foreground service ataupun root. (Fitur Story Analytics memakai
 *   layanan Aksesibilitas terpisah yang hanya membaca layar daftar penonton Status, bukan percakapan.)
 * - Hanya memproses com.whatsapp dan com.whatsapp.w4b. Notifikasi aplikasi lain langsung
 *   diabaikan tanpa dibaca isinya.
 * - Pemrosesan berjalan di satu thread latar belakang agar urutan & anti-duplikat terjaga.
 * - Sistem otomatis mengikat ulang layanan setelah HP restart; saat tersambung, notifikasi
 *   WhatsApp yang masih ada di panel ikut diarsipkan.
 */
class WhatsAppNotificationListener : NotificationListenerService() {

    private lateinit var executor: ExecutorService
    private lateinit var scope: CoroutineScope

    private val container get() = (application as MessageVaultApp).container

    override fun onCreate() {
        super.onCreate()
        executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "messagevault-capture").apply { isDaemon = true }
        }
        val handler = CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "Pemrosesan notifikasi gagal: ${error.javaClass.simpleName}")
        }
        scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher() + handler)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        ListenerStatus.setConnected(true)
        val now = System.currentTimeMillis()
        scope.launch {
            container.diagnostics.recordConnected(now)
            val active: Array<StatusBarNotification>? = try {
                activeNotifications
            } catch (_: Exception) {
                null
            }
            active?.filter { isRelevant(it) && !isProbe(it) }?.forEach { safeProcess(it) }
        }
    }

    override fun onListenerDisconnected() {
        ListenerStatus.setConnected(false)
        val now = System.currentTimeMillis()
        scope.launch {
            container.diagnostics.recordDisconnected(now)
            if (ListenerControl.requestRebind(applicationContext)) {
                container.diagnostics.recordRebindRequest(now)
            }
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || !isRelevant(sbn)) return
        if (isProbe(sbn)) {
            scope.launch { container.readingProbe.onReceived(sbn) }
            return
        }
        scope.launch { safeProcess(sbn) }
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: NotificationListenerService.RankingMap?,
        reason: Int
    ) {
        if (sbn == null || !isRelevant(sbn) || isProbe(sbn)) return
        val key = sbn.key
        scope.launch {
            try {
                container.capture.onRemoved(key, reason)
            } catch (e: Exception) {
                Log.w(TAG, "Gagal mencatat penghapusan notifikasi: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun onDestroy() {
        ListenerStatus.setConnected(false)
        if (::scope.isInitialized) scope.cancel()
        if (::executor.isInitialized) executor.shutdown()
        super.onDestroy()
    }

    private fun isRelevant(sbn: StatusBarNotification): Boolean =
        sbn.packageName == MonitoredApps.WHATSAPP ||
            sbn.packageName == MonitoredApps.WHATSAPP_BUSINESS ||
            isSimulation(sbn) || isProbe(sbn)

    /** Contoh laporan dari "Tes baca": hanya dilihat apakah isinya sampai, tidak pernah diarsipkan. */
    private fun isProbe(sbn: StatusBarNotification): Boolean =
        sbn.packageName == packageName && sbn.tag?.startsWith(ReadingProbe.TAG_PREFIX) == true

    /** Notifikasi simulasi dari fitur Uji Mandiri (dikirim aplikasi ini sendiri dengan tag khusus). */
    private fun isSimulation(sbn: StatusBarNotification): Boolean =
        sbn.packageName == packageName && sbn.tag?.startsWith(SelfTestRunner.TAG_PREFIX) == true

    private suspend fun safeProcess(sbn: StatusBarNotification) {
        try {
            container.capture.process(sbn, isSimulation(sbn))
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengarsipkan: ${e.javaClass.simpleName}")
            try {
                container.diagnostics.recordError(
                    System.currentTimeMillis(),
                    "${e.javaClass.simpleName}: ${e.message ?: "tanpa keterangan"}"
                )
            } catch (_: Exception) {
            }
        }
    }

    private companion object {
        const val TAG = "WhatsAppListener"
    }
}
