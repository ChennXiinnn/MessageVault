package com.messagevault.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.messagevault.app.MainActivity
import com.messagevault.app.R
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.ui.navigation.Routes

/**
 * Pemberitahuan "Salah Ready": di sheet unitnya sudah RFU, padahal di grup masih ada kabar belum ready. Hanya jenis ini yang memberi tahu sendiri, karena
 * unit yang salah di-Ready-kan bisa telanjur dianggap siap jalan. Di layar kunci hanya jumlahnya yang tampil.
 */
object SheetNotice {
    private const val CHANNEL_ID = "mv_cek_sheet"
    private const val NOTIFICATION_ID = 7330

    @SuppressLint("MissingPermission")
    fun show(context: Context, found: List<Finding>) {
        if (found.isEmpty() || !BdReminder.canPost(context)) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH).setName("Salah Ready di sheet")
                .setDescription("Unit yang di Google Sheet sudah RFU, padahal di grup masih BD").build()
        )
        val units = found.joinToString(", ") { it.unit }
        val open = Intent(context, MainActivity::class.java).putExtra(BdReminder.EXTRA_OPEN_ROUTE, Routes.SHEET).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun builder() = NotificationCompat.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_stat_vault)
        manager.notify(
            NOTIFICATION_ID,
            builder().setContentTitle("Salah Ready di sheet: $units")
                .setContentText(found.first().notes.firstOrNull() ?: "Di sheet sudah RFU, di grup masih BD")
                .setStyle(NotificationCompat.BigTextStyle().bigText(found.joinToString("\n") { f -> "${f.unit}, baris ${f.row?.row}: ${f.notes.firstOrNull() ?: "di sheet sudah RFU, di grup masih BD"}" }))
                .setContentIntent(PendingIntent.getActivity(context, NOTIFICATION_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setPublicVersion(builder().setContentTitle("Cek laporan").setContentText("${found.size} unit perlu dicek").build())
                .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(NotificationCompat.CATEGORY_STATUS).build()
        )
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
}
