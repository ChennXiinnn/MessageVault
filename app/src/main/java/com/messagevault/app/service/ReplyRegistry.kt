package com.messagevault.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * Tombol "Balas" milik notifikasi WhatsApp yang masih tampil, disimpan sementara di memori (tidak pernah ke disk).
 *
 * Dipakai hanya untuk fitur "Minta kirim ulang" pada media sekali lihat: setelah pemilik HP mengetik/menyetujui
 * teks dan menekan Kirim, teks dikirim lewat aksi balasan resmi notifikasi tersebut, persis seperti membalas dari
 * panel notifikasi. Begitu notifikasinya hilang, entri ini ikut dihapus dan aplikasi beralih ke membuka WhatsApp
 * (pengguna memilih sendiri chatnya).
 */
object ReplyRegistry {

    private class Entry(
        val notificationKey: String,
        val action: Notification.Action,
        val inputs: Array<RemoteInput>,
        val registeredAt: Long
    )

    private val byConversation = ConcurrentHashMap<String, Entry>()

    fun register(conversationKey: String, sbn: StatusBarNotification) {
        val action = findReplyAction(sbn.notification) ?: return
        val inputs = action.remoteInputs?.filter { it.allowFreeFormInput }?.toTypedArray() ?: return
        if (inputs.isEmpty()) return
        byConversation[conversationKey] = Entry(sbn.key, action, inputs, System.currentTimeMillis())
    }

    /** Notifikasi dihapus dari panel → tombol balasnya tidak lagi berlaku. */
    fun unregisterNotification(notificationKey: String) {
        byConversation.entries.removeIf { it.value.notificationKey == notificationKey }
    }

    fun canReply(conversationKey: String): Boolean = byConversation.containsKey(conversationKey)

    /** Mengirim [text] lewat tombol balas notifikasi. Hanya dipanggil setelah konfirmasi eksplisit pengguna. */
    fun send(context: Context, conversationKey: String, text: String): Boolean {
        val entry = byConversation[conversationKey] ?: return false
        return try {
            val intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            val results = Bundle()
            entry.inputs.forEach { results.putCharSequence(it.resultKey, text) }
            RemoteInput.addResultsToIntent(entry.inputs, intent, results)
            entry.action.actionIntent.send(context, 0, intent)
            true
        } catch (e: PendingIntent.CanceledException) {
            byConversation.remove(conversationKey)
            false
        } catch (e: Exception) {
            false
        }
    }

    fun clear() = byConversation.clear()

    private fun findReplyAction(notification: Notification): Notification.Action? {
        val candidates = buildList {
            notification.actions?.let { addAll(it) }
            try {
                addAll(Notification.WearableExtender(notification).actions)
            } catch (_: Exception) {
            }
        }
        val withInput = candidates.filter { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        return withInput.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY } ?: withInput.firstOrNull()
    }
}
