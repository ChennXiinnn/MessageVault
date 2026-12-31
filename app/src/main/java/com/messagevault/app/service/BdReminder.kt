package com.messagevault.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkerParameters
import com.messagevault.app.MainActivity
import com.messagevault.app.MessageVaultApp
import com.messagevault.app.R
import com.messagevault.app.core.bd.BdSchedule
import com.messagevault.app.core.sheet.UnitFilter

/**
 * Pengingat 06.30 & 18.30 (opsional, bawaan mati): "5 laporan belum disalin, 2 unit BD belum ada RFU".
 * Notifikasi hanya berisi jumlah — tidak ada isi pesan, nama, atau kode unit. Setelah berjalan, pekerjaan
 * menjadwalkan dirinya sendiri untuk waktu pengingat berikutnya. WorkManager bisa sedikit terlambat saat HP
 * dalam mode hemat daya (alarm tepat waktu butuh izin tambahan yang sengaja tidak diminta).
 */
class BdReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        if (!container.settings.current().bdRemindersEnabled) return Result.success()
        try {
            val counts = container.bd.reminderCounts()
            // Unit yang sudah RFU di sheet tidak diingatkan lagi walaupun Ready-nya tidak pernah ditulis di grup.
            val board = container.sheet.latest(fresh = true)?.takeIf { it.setup.readAt > 0 }?.units
            BdReminder.show(applicationContext, BdSchedule.message(counts.pending, counts.check, counts.openUnits, board?.count(UnitFilter.NOT_ENTERED), board?.count(UnitFilter.TO_CLOSE) ?: 0))
        } catch (e: Exception) {
            container.diagnostics.recordError(System.currentTimeMillis(), "Pengingat BD gagal: ${e.javaClass.simpleName}")
        } finally {
            WorkScheduler.scheduleBdReminder(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }
}

object BdReminder {
    const val CHANNEL_ID = "mv_bd_reminder"
    const val EXTRA_OPEN_ROUTE = "com.messagevault.app.OPEN_ROUTE"
    private const val NOTIFICATION_ID = 7300

    fun canPost(context: Context): Boolean {
        val permissionOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permissionOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    @SuppressLint("MissingPermission")
    fun show(context: Context, text: String?) {
        if (text == null || !canPost(context)) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("Pengingat Kotak Laporan BD")
                .setDescription("Jumlah laporan yang belum disalin menjelang pergantian shift (tanpa isi pesan)")
                .build()
        )
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_ROUTE, "bd")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, NOTIFICATION_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle("Kotak Laporan BD")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}
