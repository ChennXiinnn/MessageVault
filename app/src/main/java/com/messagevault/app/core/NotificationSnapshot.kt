package com.messagevault.app.core

/**
 * Salinan data notifikasi yang sudah dilepas dari objek Android.
 * Dibuat oleh NotificationSnapshotFactory (lapisan Android), lalu ditafsirkan oleh
 * NotificationInterpreter (logika murni yang diuji dengan data simulasi).
 */
data class SnapshotMessage(
    /** Nama pengirim dari MessagingStyle; null untuk pesan milik pengguna sendiri. */
    val sender: String?,
    val text: String?,
    /** Waktu pesan menurut MessagingStyle (milidetik epoch). */
    val timestamp: Long,
    val isFromSelf: Boolean,
    val dataMimeType: String? = null
)

data class NotificationSnapshot(
    val packageName: String,
    /** StatusBarNotification.key — stabil untuk satu notifikasi percakapan. */
    val notificationKey: String,
    val postTime: Long,
    val whenTime: Long,
    /** EXTRA_TITLE */
    val title: String?,
    /** EXTRA_TEXT */
    val text: String?,
    /** EXTRA_BIG_TEXT */
    val bigText: String?,
    val subText: String?,
    /** EXTRA_CONVERSATION_TITLE (MessagingStyle, biasanya nama grup) */
    val conversationTitle: String?,
    val shortcutId: String?,
    /** EXTRA_IS_GROUP_CONVERSATION */
    val isGroupConversation: Boolean,
    val isGroupSummary: Boolean,
    val isOngoing: Boolean,
    val category: String?,
    /** Nama pengguna menurut MessagingStyle (EXTRA_SELF_DISPLAY_NAME / user Person). */
    val selfDisplayName: String?,
    /** Pesan dari EXTRA_MESSAGES / MessagingStyle (urut lama -> baru). */
    val messages: List<SnapshotMessage>,
    /** EXTRA_TEXT_LINES (InboxStyle lama). */
    val textLines: List<String> = emptyList(),
    /** Kalimat pengganti milik Android di HP ini (bahasa HP) saat isi notifikasi disembunyikan; null bila tidak diketahui. */
    val systemHiddenText: String? = null
)
