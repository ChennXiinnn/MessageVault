package com.messagevault.app.service

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.messagevault.app.MessageVaultApp
import com.messagevault.app.core.bd.BdSchedule
import com.messagevault.app.core.media.MediaCategory
import com.messagevault.app.core.send.SendRetry
import com.messagevault.app.core.sheet.EarlyFinding
import com.messagevault.app.core.sheet.WatchText
import com.messagevault.app.data.repo.MediaRepository
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Pekerjaan berkala ringan (tiap 6 jam, tanpa foreground service):
 * 1. Jika izin ada & pengarsipan aktif tetapi listener tidak tersambung → minta sistem mengikat ulang.
 * 2. Menjalankan kebijakan penyimpanan arsip (hapus pesan lebih lama dari N hari, jika diatur).
 * 3. Membersihkan riwayat aktivitas lama dan memindai ulang folder media yang aksesnya sudah diberikan.
 * 4. Mengirim laporan yang masih menunggu ke alat Base Control, bila pengguna sudah menyambungkannya.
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
        try {
            container.activityLog.prune(now)
        } catch (_: Exception) {
        }
        // Berkas aplikasi yang dibuat untuk dibagikan besar; yang sudah lewat satu jam tidak ditinggalkan.
        container.sharing.clean(now)
        try {
            // Hitungan ketepatan disimpan sebelum pesan lamanya dibersihkan.
            container.assistant.freezeDaily(now)
            container.bd.prune(now)
        } catch (e: Exception) {
            container.diagnostics.recordError(now, "Pembersihan Kotak BD gagal: ${e.javaClass.simpleName}")
        }
        try {
            container.sender.send(check = true)
        } catch (e: Exception) {
            container.diagnostics.recordError(now, "Kirim ke Base Control gagal: ${e.javaClass.simpleName}")
        }
        try {
            if (container.database.mediaDao().getTrees().isNotEmpty()) container.media.scanAll(budgetMillis = 3 * 60_000L)
        } catch (e: Exception) {
            container.diagnostics.recordError(now, "Pindai media gagal: ${e.javaClass.simpleName}")
        }
        return Result.success()
    }
}

/**
 * Belajar malam: melatih asisten dari jawaban pengguna hari itu, lalu mengujinya. Berjalan sekali sehari sekitar pukul 02.30;
 * bila HP sedang hemat daya, Android menjalankannya begitu memungkinkan.
 */
class LearningWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        val now = System.currentTimeMillis()
        try {
            container.assistant.freezeDaily(now)
            if (container.settings.current().assistantLearning) container.assistant.learn(now = now)
        } catch (e: Exception) {
            container.diagnostics.recordError(now, "Belajar malam gagal: ${e.javaClass.simpleName}")
        }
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

/** Memindai folder media WhatsApp yang diizinkan (dipicu pengguna). */
class MediaScanWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        return try {
            container.media.scanAll(budgetMillis = 8 * 60_000L)
            Result.success()
        } catch (e: Exception) {
            container.diagnostics.recordError(System.currentTimeMillis(), "Pindai media gagal: ${e.javaClass.simpleName}")
            Result.failure()
        }
    }
}

/** Menyalin media ke folder cadangan pilihan pengguna, bertahap (dilanjutkan otomatis bila belum selesai). */
class MediaBackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        val categories = inputData.getStringArray(KEY_CATEGORIES)?.map { MediaCategory.fromName(it) }?.toSet()
            ?: MediaRepository.DEFAULT_BACKUP_CATEGORIES
        return try {
            val run = container.media.backupBatch(categories, budgetMillis = 8 * 60_000L)
            val progressed = run.copied + run.skippedExisting > 0
            if (run.error == null && run.remaining > 0 && progressed) {
                WorkScheduler.backupMedia(applicationContext, categories, continuation = true)
            }
            Result.success()
        } catch (e: Exception) {
            container.diagnostics.recordError(System.currentTimeMillis(), "Cadangan media gagal: ${e.javaClass.simpleName}")
            Result.failure()
        }
    }

    companion object {
        const val KEY_CATEGORIES = "categories"
    }
}

/** Mengirim lagi laporan yang tadi gagal, begitu HP punya internet. Berhenti bila sudah terkirim atau pengguna perlu masuk lagi. */
class SendWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MessageVaultApp).container
        return if (container.sender.send()?.retry == SendRetry.SOON) Result.retry() else Result.success()
    }
}

object WorkScheduler {
    private const val MAINTENANCE = "messagevault-maintenance"
    private const val PROBE = "messagevault-selftest-probe"
    private const val MEDIA_SCAN = "messagevault-media-scan"
    private const val MEDIA_BACKUP = "messagevault-media-backup"
    private const val BD_REMINDER = "messagevault-bd-reminder"
    private const val LEARNING = "messagevault-learning"
    private const val SEND = "messagevault-kirim"
    private const val SHIFT_CHECK = "messagevault-pantauan-shift"
    private const val EARLY = "messagevault-temuan-awal"
    private val LEARNING_TIME: LocalTime = LocalTime.of(2, 30)

    /** Belajar tiap malam sekitar 02.30 waktu HP. */
    fun scheduleLearning(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        val today = now.toLocalDate().atTime(LEARNING_TIME).atZone(now.zone)
        val first = if (today.isAfter(now)) today else today.plusDays(1)
        val request = PeriodicWorkRequestBuilder<LearningWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(Duration.between(now, first).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(LEARNING, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Dicoba begitu ada internet; bila servernya tetap tidak menjawab, jedanya makin panjang. Laporan baru selalu langsung mencoba sendiri. */
    fun sendWhenOnline(context: Context) {
        val request = OneTimeWorkRequestBuilder<SendWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SEND, ExistingWorkPolicy.KEEP, request)
    }

    fun scanMediaNow(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(MEDIA_SCAN, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<MediaScanWorker>().build())
    }

    fun backupMedia(context: Context, categories: Set<MediaCategory>, continuation: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<MediaBackupWorker>()
            .setInputData(workDataOf(MediaBackupWorker.KEY_CATEGORIES to categories.map { it.name }.toTypedArray()))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            MEDIA_BACKUP,
            if (continuation) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelMediaBackup(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(MEDIA_BACKUP)
    }

    /**
     * Pengingat Kotak Laporan BD berikutnya (06.30 atau 18.30, waktu HP).
     * KEEP saat aplikasi dibuka (jadwal yang ada dipertahankan), REPLACE saat pengguna menyalakan pengingat,
     * APPEND_OR_REPLACE dari dalam pekerja itu sendiri (tidak membatalkan pekerja yang sedang berjalan).
     */
    fun scheduleBdReminder(context: Context, policy: ExistingWorkPolicy) {
        val delay = BdSchedule.delayUntilNext(ZonedDateTime.now())
        val request = OneTimeWorkRequestBuilder<BdReminderWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(BD_REMINDER, policy, request)
    }

    /** Ringkasan Pantauan berikutnya, setengah jam sebelum ganti shift. */
    fun scheduleShiftCheck(context: Context, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<ShiftCheckWorker>()
            .setInitialDelay(BdSchedule.delayUntilNext(ZonedDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SHIFT_CHECK, policy, request)
    }

    /** Yang terakhir dijadwalkan, supaya hasil yang sama tidak menjadwalkan ulang terus-menerus. */
    @Volatile private var earlyPlan: Pair<Long, List<String>>? = null

    /** Pengingat Temuan awal berikutnya, menurut jarak yang dipilih di masing-masing temuan. */
    fun remindEarly(context: Context, list: List<EarlyFinding>, now: Long = System.currentTimeMillis()) {
        // Yang sudah lewat jamnya sedang atau baru saja diingatkan; website memajukan jamnya sendiri.
        val plan = WatchText.next(list.filter { it.remindAt > now }, now)
        if (plan == earlyPlan) return
        earlyPlan = plan
        val work = WorkManager.getInstance(context)
        if (plan == null) {
            work.cancelUniqueWork(EARLY)
            return
        }
        val request = OneTimeWorkRequestBuilder<EarlyWorker>()
            .setInitialDelay(plan.first - now, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(EarlyWorker.KEY_DUE to plan.second.toTypedArray()))
            .build()
        // Pengingat yang sedang berjalan mengambil hasil baru dan sampai ke sini: yang berikutnya menyusul di belakangnya, bukan membatalkannya.
        work.enqueueUniqueWork(EARLY, if (EarlyWorker.running) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelBdReminder(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(BD_REMINDER)
    }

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
