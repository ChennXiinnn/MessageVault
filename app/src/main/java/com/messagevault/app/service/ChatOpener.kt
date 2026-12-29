package com.messagevault.app.service

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * Jalan masuk ke sebuah chat WhatsApp: ketukan notifikasi terakhir chat itu, disimpan sementara di memori (tidak pernah ke disk).
 *
 * WhatsApp tidak menyediakan alamat untuk membuka sebuah grup dari aplikasi lain. Yang dipakai di sini persis yang terjadi bila pengguna mengetuk
 * notifikasinya sendiri, dan hanya saat pengguna menekan "Buka grup". Ketukannya tetap berlaku sesudah notifikasinya diusap. Yang hilang (HP atau
 * aplikasi ini baru dinyalakan ulang) terisi lagi begitu ada pesan baru di chat itu.
 */
object ChatOpener {
    private val taps = ConcurrentHashMap<String, PendingIntent>()

    fun register(conversationKey: String, sbn: StatusBarNotification) {
        val n = sbn.notification
        // Notifikasi ringkasan ("5 pesan dari 3 chat") membuka daftar chat, bukan chatnya.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        n.contentIntent?.let { taps[conversationKey] = it }
    }

    fun knows(conversationKey: String): Boolean = taps.containsKey(conversationKey)

    /** Membuka chatnya; false = jalannya belum diketahui atau sudah tidak berlaku. */
    fun open(context: Context, conversationKey: String): Boolean {
        val tap = taps[conversationKey] ?: return false
        return try {
            val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ActivityOptions.makeBasic().apply { allowFromHere() }.toBundle() else null
            tap.send(context, 0, null, null, null, null, options)
            true
        } catch (_: PendingIntent.CanceledException) {
            taps.remove(conversationKey)
            false
        } catch (_: Exception) {
            false
        }
    }

    /** Sejak Android 14, membuka halaman lewat ketukan milik aplikasi lain perlu dinyatakan. Aplikasi ini sedang dilihat pengguna saat itu. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Suppress("DEPRECATION")
    private fun ActivityOptions.allowFromHere() {
        pendingIntentBackgroundActivityStartMode =
            if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
    }

    fun clear() = taps.clear()
}
