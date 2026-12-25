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
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.ui.navigation.Routes

/** Pemberitahuan bahwa laporan berhenti terkirim ke alat Base Control sampai pengguna masuk lagi. Tidak memuat isi laporan. */
object SendNotice {
    private const val CHANNEL_ID = "mv_kirim"
    private const val NOTIFICATION_ID = 7320

    @SuppressLint("MissingPermission")
    fun show(context: Context, trouble: SendTrouble) {
        if (!BdReminder.canPost(context)) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("Kirim ke Base Control")
                .setDescription("Hanya bila pengirimannya berhenti dan Anda perlu masuk lagi").build()
        )
        val open = Intent(context, MainActivity::class.java).putExtra(BdReminder.EXTRA_OPEN_ROUTE, Routes.SEND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_stat_vault).setContentTitle("Kirim ke Base Control: ${trouble.title.replaceFirstChar { it.lowercase() }}").setContentText(trouble.help)
                .setStyle(NotificationCompat.BigTextStyle().bigText(trouble.help))
                .setContentIntent(PendingIntent.getActivity(context, NOTIFICATION_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(NotificationCompat.CATEGORY_STATUS).build()
        )
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
}
