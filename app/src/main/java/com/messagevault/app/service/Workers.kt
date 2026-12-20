package com.messagevault.app.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.messagevault.app.MessageVaultApp
import java.util.concurrent.TimeUnit

/**
 * Pekerjaan berkala ringan (tiap 6 jam, tanpa foreground service):
 * 1. Jika izin ada & pengarsipan aktif tetapi listener tidak tersambung → minta sistem mengikat ulang.
 * 2. Menjalankan kebijakan penyimpanan arsip (hapus pesan lebih lama dari N hari, jika diatur).
 * WorkManager otomatis menjadwalkan ulang pekerjaan ini setelah HP restart.
 */
class MaintenanceWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        val now = System.currentTimeMillis()
        val prefs = container.settings.current()
        if (prefs.archivingEnabled && ListenerControl.isPermissionGranted(applicationContext) && !ListenerStatus.connected.value) {
            if (ListenerControl.requestRebind(applicationContext)) container.diagnostics.recordRebindRequest(now)
        }
        val removed = try {
            container.archive.applyRetention(prefs.retentionDays, prefs.keepDeletedOnRetention, now)
        } catch (e: Exception) {
            container.diagnostics.recordError(now, "Retensi gagal: ${e.javaClass.simpleName}")
            0
        }
        container.diagnostics.recordMaintenance(now, removed)
        return Result.success()
    }
}

/** Mengirim notifikasi simulasi setelah jeda, untuk uji "pesan masuk saat layar mati". */
class SelfTestProbeWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val tag = inputData.getString(KEY_TAG) ?: return Result.failure()
        val container = (applicationContext as MessageVaultApp).container
        return try {
            container.selfTest.postDelayedProbe(tag)
            Result.success()
        } catch (e: Exception) {
            container.diagnostics.recordError(System.currentTimeMillis(), "Uji layar mati gagal: ${e.javaClass.simpleName}")
            Result.failure()
        }
    }

    companion object {
        const val KEY_TAG = "tag"
    }
}

object WorkScheduler {
    private const val MAINTENANCE = "messagevault-maintenance"
    private const val PROBE = "messagevault-selftest-probe"

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<MaintenanceWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(MAINTENANCE, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun runMaintenanceNow(context: Context) {
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<MaintenanceWorker>().build())
    }

    fun scheduleDelayedProbe(context: Context, tag: String, delaySeconds: Long) {
        val request = OneTimeWorkRequestBuilder<SelfTestProbeWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setInputData(workDataOf(SelfTestProbeWorker.KEY_TAG to tag))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(PROBE, ExistingWorkPolicy.REPLACE, request)
    }
}
