package com.messagevault.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkerParameters
import com.messagevault.app.MainActivity
import com.messagevault.app.MessageVaultApp
import com.messagevault.app.R
import com.messagevault.app.core.sheet.EarlyFinding
import com.messagevault.app.core.sheet.WatchText
import com.messagevault.app.ui.navigation.Routes

/**
 * Pantauan setengah jam sebelum ganti shift (06.30 dan 18.30): unit mana yang masih harus dibereskan dan kenapa. Hanya bila HP ini boleh membaca hasil
 * dari website, dan tidak ada kabar bila semuanya sudah cocok.
 */
class ShiftCheckWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        try {
            if (container.settings.current().shiftCheckEnabled) container.sheet.latest(fresh = true)?.let(WatchText::shift)?.let { WatchNotice.shift(applicationContext, it) }
        } catch (e: Exception) {
            container.diagnostics.recordError(System.currentTimeMillis(), "Ringkasan ganti shift gagal: ${e.javaClass.simpleName}")
        } finally {
            WorkScheduler.scheduleShiftCheck(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }
}

/** Temuan awal yang sudah menunggu selama jarak pengingatnya dan masih belum diputuskan. */
class EarlyWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        val due = inputData.getStringArray(KEY_DUE).orEmpty().toSet()
        running = true
        try {
            // Tanpa sinyal: yang terakhir diketahui tetap diingatkan. Mengambil hasil baru juga menjadwalkan pengingat berikutnya.
            val open = container.sheet.latest(fresh = true)?.early.orEmpty().filter { it.no in due }
            if (open.isNotEmpty() && !container.sheet.watching) WatchNotice.early(applicationContext, open)
        } catch (e: Exception) {
            container.diagnostics.recordError(System.currentTimeMillis(), "Pengingat Temuan awal gagal: ${e.javaClass.simpleName}")
        } finally {
            running = false
        }
        return Result.success()
    }

    companion object {
        const val KEY_DUE = "due"

        /** Sedang berjalan: pengingat berikutnya menyusul di belakangnya, bukan membatalkannya. */
        @Volatile var running = false
            private set
    }
}

/** Pemberitahuan dari Pantauan. Unit dan masalahnya hanya tampil sesudah HP dibuka; di layar kunci cukup jumlahnya. */
object WatchNotice {
    private const val CHANNEL_ID = "mv_pantauan"
    private const val SHIFT_ID = 7331
    private const val EARLY_ID = 7332

    fun shift(context: Context, s: WatchText.Shift) = post(context, SHIFT_ID, s.title, s.lines.first(), s.lines.joinToString("\n"), "${s.count} perlu dibereskan sebelum ganti shift")

    fun early(context: Context, list: List<EarlyFinding>, now: Long = System.currentTimeMillis()) {
        val all = list.sortedBy { it.since }.map { WatchText.reminder(it, now) }
        if (all.size == 1) post(context, EARLY_ID, all[0].first, all[0].second, all[0].second, "1 temuan awal belum ada kabarnya")
        else post(context, EARLY_ID, "${all.size} temuan awal belum ada kabarnya", all.joinToString("; ") { it.first }, all.joinToString("\n") { "${it.first}. ${it.second}" }, "${all.size} temuan awal belum ada kabarnya")
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: Int, title: String, text: String, long: String, locked: String) {
        if (!BdReminder.canPost(context)) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH).setName("Cek laporan")
                .setDescription("Ringkasan sebelum ganti shift, dan temuan awal yang masih menunggu info").build()
        )
        val open = Intent(context, MainActivity::class.java).putExtra(BdReminder.EXTRA_OPEN_ROUTE, Routes.SHEET).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun builder() = NotificationCompat.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_stat_vault)
        manager.notify(
            id,
            builder().setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(long))
                .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setPublicVersion(builder().setContentTitle("Cek laporan").setContentText(locked).build())
                .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(NotificationCompat.CATEGORY_REMINDER).build()
        )
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).run {
        cancel(SHIFT_ID)
        cancel(EARLY_ID)
    }
}
