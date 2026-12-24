package com.messagevault.app.service

import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import com.messagevault.app.R
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdVerdict
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/**
 * "Tes baca": aplikasi mengirim tiga contoh laporan ke dirinya sendiri lewat notifikasi bergaya WhatsApp, lalu melihat apakah
 * isinya sampai utuh. Contohnya tidak masuk arsip maupun laporan. Dengan begini penyembunyian isi oleh Android 15+ ketahuan
 * di HP ini juga, bukan hanya diduga.
 */
class ReadingProbe(context: Context) {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)
    private val received = ConcurrentHashMap<String, String>()

    enum class Sample(val title: String, val text: String, val expect: String) {
        KETIKAN("Ketikan mekanik", "DT 901 BD rem blong di km 12 jam 08.15", "DT-901"),
        GREASING(
            "Format greasing",
            "*Shift: 1 (day)*\n\nCode Unit : ST 90\nHM/KM : 12314\nSTART : \nFINISH : 16.15\nLocation : Workshop\nProblem : Schedule greasing\nAction : Greasing, Inspeksi\nStatus : RFU\nMP : Dedi, Yoga",
            "ST-90"
        ),
        OPERATOR(
            "Format operator",
            "🚨 LAPORAN KERUSAKAN UNIT / BREAKDOWN REPORT 🚨\n\nUnit No.: ADT 930\n\nHour Meter (HM): 14023.8\n\nLokasi / Posisi: Mega tower\n\nPROBLEM / KENDALA: rembesan oli engine",
            "ADT-930"
        )
    }

    enum class Outcome { READ, HIDDEN, MISSED }

    data class Result(val sample: Sample, val outcome: Outcome, /** Yang dibaca asisten, mis. "DT-901 · BD · rem blong". */ val reading: String?)

    /** Dipanggil listener untuk notifikasi bertanda [TAG_PREFIX]; tidak diteruskan ke arsip. */
    fun onReceived(sbn: StatusBarNotification) {
        val tag = sbn.tag ?: return
        val capture = NotificationInterpreter.interpret(NotificationSnapshotFactory.from(sbn, MonitoredApps.SIMULATION), setOf(MonitoredApps.SIMULATION)) as? Interpretation.Capture
        val message = capture?.messages?.lastOrNull() ?: return
        received[tag] = if (message.type == MessageType.REDACTED) HIDDEN else message.body
    }

    suspend fun run(onProgress: (Sample) -> Unit = {}): List<Result> {
        val run = System.currentTimeMillis().toString().takeLast(6)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Tes baca laporan").setDescription("Contoh laporan yang dikirim aplikasi ini ke dirinya sendiri saat Anda menekan Tes baca").build()
        )
        return Sample.entries.map { sample ->
            onProgress(sample)
            val tag = "$TAG_PREFIX-$run-${sample.name}"
            post(tag, sample)
            var waited = 0
            while (waited < TIMEOUT_MS && !received.containsKey(tag)) {
                delay(150)
                waited += 150
            }
            // Tanda "sensitif" bisa datang sesaat sesudah notifikasinya; beri waktu kiriman ulangnya.
            delay(700)
            manager.cancel(tag, NOTIFICATION_ID + sample.ordinal)
            val text = received.remove(tag)
            when {
                text == null -> Result(sample, Outcome.MISSED, null)
                text == HIDDEN -> Result(sample, Outcome.HIDDEN, null)
                else -> Result(sample, Outcome.READ, describe(text))
            }
        }
    }

    private fun describe(text: String): String? {
        val r = BdFilter.classify(BdInput(text, System.currentTimeMillis()))
        if (r.verdict == BdVerdict.OBROLAN) return null
        val s = BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).first()
        return listOfNotNull(s.value(BdPart.UNIT), s.value(BdPart.STATUS), s.headline?.replace('\n', ' ')).joinToString(" · ")
    }

    @SuppressLint("MissingPermission")
    private fun post(tag: String, sample: Sample) {
        val now = System.currentTimeMillis()
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("Anda").setKey("mv-self").build())
            .setConversationTitle("Tes baca laporan").setGroupConversation(true)
            .addMessage(NotificationCompat.MessagingStyle.Message(sample.text, now, Person.Builder().setName("Contoh").setKey("mv-contoh").build()))
        val notification: Notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vault).setStyle(style).setCategory(NotificationCompat.CATEGORY_MESSAGE).setWhen(now).setSilent(true).setTimeoutAfter(15_000)
            .build()
        manager.notify(tag, NOTIFICATION_ID + sample.ordinal, notification)
    }

    companion object {
        const val TAG_PREFIX = "mv-tesbaca"
        const val CHANNEL_ID = "mv_reading_test"
        private const val NOTIFICATION_ID = 7400
        private const val TIMEOUT_MS = 6_000
        private const val HIDDEN = "\u0000disembunyikan"

        /** Android 15 mulai menyembunyikan isi notifikasi yang dikira kode rahasia. */
        val canHide: Boolean get() = Build.VERSION.SDK_INT >= 35
    }
}
