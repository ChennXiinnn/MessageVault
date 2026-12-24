package com.messagevault.app.service

import android.app.Notification
import android.content.res.Resources
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.SnapshotMessage

/**
 * Mengubah StatusBarNotification menjadi NotificationSnapshot (data murni).
 * Membaca EXTRA_TITLE, EXTRA_TEXT, EXTRA_BIG_TEXT, EXTRA_MESSAGES (MessagingStyle),
 * EXTRA_CONVERSATION_TITLE, EXTRA_TEXT_LINES, dan flag notifikasi.
 * Hanya membaca yang tersedia — tidak ada cara (dan tidak dicoba) membaca isi yang
 * disembunyikan WhatsApp.
 */
object NotificationSnapshotFactory {

    fun from(sbn: StatusBarNotification, packageOverride: String? = null): NotificationSnapshot {
        val notification = sbn.notification
        val extras: Bundle = notification.extras ?: Bundle()
        val (messages, selfName) = extractMessages(notification, extras)
        return NotificationSnapshot(
            packageName = packageOverride ?: sbn.packageName,
            notificationKey = sbn.key,
            postTime = sbn.postTime,
            whenTime = notification.`when`,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
            shortcutId = notification.shortcutId,
            isGroupConversation = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false),
            isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0,
            category = notification.category,
            selfDisplayName = selfName ?: extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString(),
            messages = messages,
            textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() } ?: emptyList(),
            systemHiddenText = systemHiddenText
        )
    }

    /** Kalimat "isi notifikasi disembunyikan" milik Android di HP ini, menurut bahasa yang sedang dipakai. */
    val systemHiddenText: String? get() = try {
        val res = Resources.getSystem()
        @Suppress("DiscouragedApi")
        val id = res.getIdentifier("redacted_notification_message", "string", "android")
        if (id == 0) null else res.getString(id)
    } catch (_: Exception) {
        null
    }

    private fun extractMessages(notification: Notification, extras: Bundle): Pair<List<SnapshotMessage>, String?> {
        val style = try {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        } catch (_: Throwable) {
            null
        }
        if (style != null) {
            val user = style.user
            val all = style.historicMessages + style.messages
            if (all.isNotEmpty()) {
                val list = all.map { m ->
                    val person = m.person
                    SnapshotMessage(
                        sender = person?.name?.toString(),
                        text = m.text?.toString(),
                        timestamp = m.timestamp,
                        isFromSelf = person == null || isSamePerson(person, user),
                        dataMimeType = m.dataMimeType
                    )
                }
                return list to user.name?.toString()
            }
        }
        return manualParse(extras) to null
    }

    private fun isSamePerson(a: Person, user: Person): Boolean {
        val keyA = a.key
        val keyUser = user.key
        if (keyA != null && keyUser != null) return keyA == keyUser
        val nameA = a.name?.toString()
        val nameUser = user.name?.toString()
        return keyA == null && keyUser == null && !nameA.isNullOrBlank() && nameA == nameUser
    }

    /** Cadangan bila MessagingStyle tidak bisa direkonstruksi: baca array EXTRA_MESSAGES langsung. */
    private fun manualParse(extras: Bundle): List<SnapshotMessage> {
        @Suppress("DEPRECATION")
        val array: Array<Parcelable>? = try {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        } catch (_: Exception) {
            null
        }
        if (array.isNullOrEmpty()) return emptyList()
        return array.mapNotNull { item ->
            val bundle = item as? Bundle ?: return@mapNotNull null
            @Suppress("DEPRECATION")
            val senderPerson = try {
                bundle.getParcelable<android.app.Person>("sender_person")
            } catch (_: Exception) {
                null
            }
            val sender = senderPerson?.name?.toString() ?: bundle.getCharSequence("sender")?.toString()
            SnapshotMessage(
                sender = sender,
                text = bundle.getCharSequence("text")?.toString(),
                timestamp = bundle.getLong("time"),
                isFromSelf = sender == null,
                dataMimeType = bundle.getString("type")
            )
        }
    }
}
