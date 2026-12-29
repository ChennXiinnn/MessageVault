package com.messagevault.app.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.data.repo.ActivityRepository
import com.messagevault.app.data.repo.ActivityType
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.AvatarStore
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.settings.DiagnosticsRepository
import com.messagevault.app.data.settings.SettingsRepository

/**
 * Alur pengarsipan satu notifikasi:
 * Notifikasi → snapshot → tafsir (NotificationInterpreter) → deteksi penarikan
 * (RevocationDetector) → simpan terenkripsi (ArchiveRepository) → catat diagnostik.
 *
 * Dipanggil BERURUTAN dari satu thread (lihat WhatsAppNotificationListener), sehingga
 * pemeriksaan duplikat & penarikan tidak saling bertabrakan.
 */
class CaptureProcessor(
    private val settings: SettingsRepository,
    private val archive: ArchiveRepository,
    private val diagnostics: DiagnosticsRepository,
    private val avatars: AvatarStore,
    private val activity: ActivityRepository,
    private val bd: BdRepository
) {
    private val detector = RevocationDetector()

    /** Grup → kapan terakhir isinya disembunyikan Android. */
    private val hiddenAt = HashMap<String, Long>()

    suspend fun process(sbn: StatusBarNotification, isSimulation: Boolean) {
        val now = System.currentTimeMillis()
        val prefs = settings.current()
        if (!prefs.archivingEnabled) {
            diagnostics.recordSkip(now, "Pengarsipan otomatis sedang dimatikan")
            return
        }
        val snapshot = NotificationSnapshotFactory.from(sbn, if (isSimulation) MonitoredApps.SIMULATION else null)
        when (val interpretation = NotificationInterpreter.interpret(snapshot, prefs.monitoredPackages())) {
            is Interpretation.Skip -> diagnostics.recordSkip(now, interpretation.reason.label)
            is Interpretation.Capture -> {
                if (interpretation.messages.any { it.type == MessageType.REDACTED } && !isSimulation) {
                    // Notifikasi yang sama sering dikirim ulang; ulangan dalam hitungan detik bukan pesan baru.
                    val last = hiddenAt.put(interpretation.conversation.keySource, now) ?: 0L
                    if (now - last < REPEAT_MS) return
                    diagnostics.recordHidden(now, 1)
                }
                val capture = if (prefs.recordHiddenNotifications) interpretation else interpretation.copy(
                    messages = interpretation.messages.filter { it.type != MessageType.HIDDEN }
                )
                if (capture.messages.isEmpty() && capture.placeholders.isEmpty()) {
                    diagnostics.recordSkip(now, "Notifikasi tanpa isi (pencatatan dimatikan)")
                    return
                }
                val detection = detector.update(capture)
                val outcome = archive.saveCapture(capture, detection, now)
                diagnostics.recordCapture(
                    now = now,
                    inserted = outcome.inserted + outcome.placeholdersStored,
                    duplicates = outcome.duplicates,
                    revoked = outcome.revoked + outcome.placeholdersStored,
                    possiblyRevoked = outcome.possiblyRevoked
                )
                if (!capture.conversation.isGroup && !isSimulation) {
                    avatars.maybeSave(outcome.conversationKey, sbn.notification)
                }
                if (!isSimulation) {
                    // Tombol "Balas" notifikasi ini (di memori saja) untuk fitur "Minta kirim ulang".
                    ReplyRegistry.register(outcome.conversationKey, sbn)
                    // Ketukan notifikasinya (di memori saja) untuk tombol "Buka grup" di Pantauan.
                    ChatOpener.register(outcome.conversationKey, sbn)
                }
                // Penyaring BD: hanya grup yang dipilih pengguna (diperiksa di BdRepository); grup lain & chat pribadi
                // tidak pernah dibaca di sini.
                if (outcome.insertedIds.isNotEmpty()) {
                    try {
                        bd.onMessagesCaptured(outcome.conversationId, outcome.insertedIds, now, announce = !isSimulation)
                    } catch (e: Exception) {
                        // Penyaring tidak boleh mengganggu pengarsipan; pesan tetap tersimpan dan bisa disaring ulang.
                        diagnostics.recordError(now, "Penyaring BD gagal: ${e.javaClass.simpleName}")
                    }
                }
                if (outcome.viewOnceReceived > 0) {
                    val senders = capture.messages.filter { it.isViewOnce }.map { it.senderName }.distinct()
                    val where = if (capture.conversation.isGroup) " di grup ${capture.conversation.title}" else ""
                    activity.log(
                        ActivityType.VIEW_ONCE,
                        "Media sekali lihat diterima dari ${senders.joinToString(", ")}$where (isi tidak tersedia bagi aplikasi ini)",
                        refId = outcome.insertedIds.firstOrNull(),
                        now = now
                    )
                }
            }
        }
    }

    /**
     * Notifikasi hilang dari panel. Penyebabnya tidak bisa dibuktikan (dibaca, diusap, atau ditarik),
     * jadi status pesan TIDAK diubah. Status perbandingan dilupakan agar pesan lama tidak
     * keliru dipasangkan dengan tanda penarikan pada notifikasi berikutnya.
     */
    suspend fun onRemoved(key: String, reason: Int) {
        detector.forget(key)
        ReplyRegistry.unregisterNotification(key)
        diagnostics.recordRemoval(removalReasonLabel(reason))
    }

    private fun removalReasonLabel(reason: Int): String = when (reason) {
        NotificationListenerService.REASON_CLICK -> "Diketuk pengguna"
        NotificationListenerService.REASON_CANCEL -> "Diusap/ditutup pengguna"
        NotificationListenerService.REASON_CANCEL_ALL -> "Semua notifikasi dibersihkan"
        NotificationListenerService.REASON_APP_CANCEL -> "Dibatalkan oleh WhatsApp (dibaca, dibuka, atau ditarik)"
        NotificationListenerService.REASON_APP_CANCEL_ALL -> "Semua dibatalkan oleh WhatsApp"
        NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED -> "Ringkasan grup ditutup"
        NotificationListenerService.REASON_PACKAGE_SUSPENDED -> "Aplikasi ditangguhkan"
        NotificationListenerService.REASON_CHANNEL_BANNED -> "Kanal notifikasi dimatikan"
        NotificationListenerService.REASON_SNOOZED -> "Ditunda pengguna"
        NotificationListenerService.REASON_TIMEOUT -> "Kedaluwarsa"
        else -> "Kode $reason"
    }.also { Log.d(TAG, "Notifikasi dihapus: $it") }

    private companion object {
        const val REPEAT_MS = 2_500L
        const val TAG = "CaptureProcessor"
    }
}
