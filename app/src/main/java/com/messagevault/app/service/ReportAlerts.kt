package com.messagevault.app.service

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.messagevault.app.MainActivity
import com.messagevault.app.MessageVaultApp
import com.messagevault.app.R
import com.messagevault.app.core.bd.BdAlert
import com.messagevault.app.core.bd.BdAlertItem
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.settings.DiagnosticsRepository
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.ui.screens.bd.asHeadline
import com.messagevault.app.ui.screens.bd.kindLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Kabar "laporan baru": begitu pesan grup yang dipilih dinilai laporan, HP memberi tahu saat itu juga, dengan tombol Salin di notifikasinya.
 * Hanya laporan yang berbunyi, bukan semua chat grupnya. Satu notifikasi untuk semua yang belum disalin, jadi tidak menumpuk.
 * Bila unitnya salah ketik dan belum dikenal, notifikasinya bertanya, dengan satu tombol per pilihan.
 *
 * Bila kunci aplikasi menyala, yang ditulis hanya jumlahnya dan tidak ada tombol Salin.
 */
class ReportAlerts(private val context: Context, private val settings: SettingsRepository, private val bd: BdRepository, private val diagnostics: DiagnosticsRepository) {
    private val mutex = Mutex()
    private var lastSoundAt = 0L

    /** Laporan yang terakhir dikabarkan: tetap ditulis walaupun sudah terkirim sendiri ke alat Base Control. */
    private var announced: Set<Long> = emptySet()

    /** [ids] baru saja dinilai laporan. */
    suspend fun onNewReports(ids: List<Long>, now: Long = System.currentTimeMillis()) {
        if (!settings.current().bdAlertsEnabled || !BdReminder.canPost(context)) return
        mutex.withLock {
            // Yang datang bersamaan dikabarkan bersama; kabar yang lebih lama cukup ada di halaman Cek laporan.
            announced = if (now - lastSoundAt < QUIET_MS) announced + ids else ids.toSet()
            val items = waiting(now)
            // Pesan lama yang baru terbaca (mis. HP baru dinyalakan) tetap tercatat di Cek laporan, tetapi tidak dikabarkan.
            if (items.none { it.id in ids }) return
            // Beberapa pesan yang datang bersamaan cukup berbunyi sekali.
            val quiet = now - lastSoundAt < QUIET_MS
            if (!quiet) lastSoundAt = now
            show(items, quiet)
        }
    }

    /** Ada yang baru sampai di alat Base Control: tombol Salin di kabarnya tidak diperlukan lagi. */
    suspend fun onDelivered(now: Long = System.currentTimeMillis()) = mutex.withLock {
        val showing = context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == NOTIFICATION_ID }
        if (showing && BdReminder.canPost(context)) show(waiting(now), quiet = true)
    }

    /** Menyalin semua laporan yang dikabarkan, dari tombol di notifikasi. */
    suspend fun copyAll(now: Long = System.currentTimeMillis()) = mutex.withLock {
        if (settings.current().appLockEnabled) return@withLock
        val batch = bd.buildCopy(waiting(now).filter { !it.delivered }.map { it.id }, now)
        if (batch.count == 0) {
            cancel()
            return@withLock
        }
        withContext(Dispatchers.Main) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Laporan BD", batch.text))
        }
        bd.markCopied(batch.ids, now)
        post(
            builder().setContentTitle(if (batch.count == 1) "1 laporan disalin" else "${batch.count} laporan disalin").setContentText("Tinggal ditempel di alat Base Control.")
                .setSilent(true).setTimeoutAfter(DONE_MS)
                .addAction(0, "Batalkan", action(ReportAlertReceiver.UNDO, batch.ids))
        )
    }

    /** Jawaban "Unitnya yang mana?" dari tombol di notifikasi; sesudahnya laporannya siap disalin. */
    suspend fun chooseUnit(id: Long, code: String, now: Long = System.currentTimeMillis()) = mutex.withLock {
        if (settings.current().appLockEnabled) return@withLock
        bd.chooseUnit(id, code, now)
        show(waiting(now), quiet = true)
    }

    suspend fun undoCopy(ids: List<Long>, now: Long = System.currentTimeMillis()) = mutex.withLock {
        bd.unmarkCopied(ids, now)
        show(waiting(now), quiet = true)
    }

    fun cancel() = cancel(context)

    private suspend fun waiting(now: Long): List<BdItem> =
        bd.loadBox(now).filter { !it.closed && (!it.delivered || it.id in announced) && (it.readyToCopy || it.asksUnit && !it.revokedUnconfirmed) && now - it.sentAt <= BdAlert.WINDOW_MS }

    private suspend fun show(items: List<BdItem>, quiet: Boolean) {
        val text = BdAlert.text(items.map(::alertItem), settings.current().appLockEnabled)
        if (text == null) {
            cancel()
            return
        }
        val builder = builder().setContentTitle(text.title).setContentText(text.text).setNumber(items.size).setWhen(items.maxOf { it.sentAt }).setShowWhen(true).setSilent(quiet)
            .setPublicVersion(builder().setContentTitle("Laporan baru").setContentText(BdAlert.text(items.map(::alertItem), locked = true)!!.text).build())
        if (text.lines.isNotEmpty()) builder.setStyle(NotificationCompat.InboxStyle().also { style -> text.lines.forEach(style::addLine) })
        else builder.setStyle(NotificationCompat.BigTextStyle().bigText(text.text))
        // Android menampilkan paling banyak tiga tombol: pilihan unitnya lebih dulu.
        text.ask?.let { ask -> ask.options.take(2).forEach { code -> builder.addAction(0, code, action(ReportAlertReceiver.UNIT, listOf(ask.id), code)) } }
        text.copy?.let { builder.addAction(0, it, action(ReportAlertReceiver.COPY, emptyList())) }
        builder.addAction(0, "Buka", open())
        post(builder)
    }

    private fun alertItem(item: BdItem): BdAlertItem {
        val sheet = item.sheets.firstOrNull()
        val units = item.effectiveUnits.map { it.code }
        return BdAlertItem(
            unit = units.firstOrNull()?.let { if (units.size > 1) "$it dan ${units.size - 1} unit lain" else it },
            label = kindLabel(sheet?.job ?: item.job, sheet?.status ?: item.status),
            // Balasan pendek tidak punya isi problem: yang ditulis kalimatnya sendiri, beserta laporan yang dibalas.
            headline = if (item.units.isEmpty() && item.replyOptions.isNotEmpty()) item.text.asHeadline().take(80) + item.reply?.quote?.ifBlank { null }?.let { " (membalas: ${it.take(60)})" }.orEmpty() else item.headline?.asHeadline(), sender = item.sender, sentAt = item.sentAt,
            ask = item.unitAsk?.written?.takeIf { item.asksUnit }, options = item.unitOptions, id = item.id, sent = item.delivered
        )
    }

    private fun builder(): NotificationCompat.Builder = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_vault).setContentIntent(open()).setAutoCancel(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH)

    @SuppressLint("MissingPermission")
    private suspend fun post(builder: NotificationCompat.Builder) {
        createChannel(context)
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            diagnostics.recordError(System.currentTimeMillis(), "Kabar laporan tidak bisa ditampilkan: izin notifikasi dicabut")
        }
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(
        context, NOTIFICATION_ID,
        Intent(context, MainActivity::class.java).putExtra(BdReminder.EXTRA_OPEN_ROUTE, "bd").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun action(name: String, ids: List<Long>, unit: String? = null): PendingIntent = PendingIntent.getBroadcast(
        context, (name + unit.orEmpty()).hashCode(),
        Intent(context, ReportAlertReceiver::class.java).setAction(name).putExtra(ReportAlertReceiver.EXTRA_IDS, ids.toLongArray()).putExtra(ReportAlertReceiver.EXTRA_UNIT, unit),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    companion object {
        const val CHANNEL_ID = "mv_laporan_baru"
        const val NOTIFICATION_ID = 7310
        private const val QUIET_MS = 6_000L
        private const val DONE_MS = 60_000L

        private fun createChannel(context: Context) = NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH).setName("Laporan baru")
                .setDescription("Begitu ada laporan BD, continue, RFU, service, atau greasing di grup yang dibaca").setVibrationEnabled(true).build()
        )

        private fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

        /** Daftarnya sudah terlihat begitu aplikasi dibuka, jadi kabarnya tidak perlu lagi. Dipanggil sekali dari Application. */
        fun clearWhenOpened(context: Context) =
            ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) cancel(context) })

        /** Pengaturan bunyi dan getar kabar ini di HP. */
        fun soundSettings(context: Context): Intent {
            createChannel(context)
            return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        }
    }
}

/** Tombol "Salin", "Batalkan", dan pilihan unit di notifikasi laporan baru. Hanya bisa dipanggil aplikasi ini sendiri. */
class ReportAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as MessageVaultApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                when (intent.action) {
                    COPY -> container.alerts.copyAll()
                    UNDO -> container.alerts.undoCopy(intent.getLongArrayExtra(EXTRA_IDS)?.toList().orEmpty())
                    UNIT -> {
                        val id = intent.getLongArrayExtra(EXTRA_IDS)?.firstOrNull()
                        val code = intent.getStringExtra(EXTRA_UNIT)
                        if (id != null && code != null) container.alerts.chooseUnit(id, code)
                    }
                }
            } catch (e: Exception) {
                container.diagnostics.recordError(System.currentTimeMillis(), "Tombol notifikasi laporan gagal: ${e.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val COPY = "com.messagevault.app.SALIN_LAPORAN"
        const val UNDO = "com.messagevault.app.BATAL_SALIN"
        const val UNIT = "com.messagevault.app.PILIH_UNIT"
        const val EXTRA_IDS = "ids"
        const val EXTRA_UNIT = "unit"
    }
}
