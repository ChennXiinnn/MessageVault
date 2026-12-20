package com.messagevault.app.core

/**
 * Data simulasi notifikasi WhatsApp untuk unit test.
 * Struktur meniru notifikasi MessagingStyle yang dikirim WhatsApp di Android 10+.
 */
object SimulatedNotifications {
    const val T0 = 1_766_208_000_000L // 20 Des 2025 05:20 UTC (nilai tetap agar test deterministik)
    val MONITORED = setOf(MonitoredApps.WHATSAPP, MonitoredApps.WHATSAPP_BUSINESS, MonitoredApps.SIMULATION)

    fun snapshot(
        packageName: String = MonitoredApps.WHATSAPP,
        key: String = "0|com.whatsapp|1|budi|10123",
        title: String? = "Budi",
        text: String? = null,
        bigText: String? = null,
        conversationTitle: String? = null,
        shortcutId: String? = null,
        isGroup: Boolean = false,
        isGroupSummary: Boolean = false,
        isOngoing: Boolean = false,
        category: String? = "msg",
        selfName: String? = "Anda",
        messages: List<SnapshotMessage> = emptyList(),
        textLines: List<String> = emptyList(),
        whenTime: Long = T0
    ) = NotificationSnapshot(
        packageName = packageName,
        notificationKey = key,
        postTime = whenTime + 50,
        whenTime = whenTime,
        title = title,
        text = text,
        bigText = bigText,
        subText = null,
        conversationTitle = conversationTitle,
        shortcutId = shortcutId,
        isGroupConversation = isGroup,
        isGroupSummary = isGroupSummary,
        isOngoing = isOngoing,
        category = category,
        selfDisplayName = selfName,
        messages = messages,
        textLines = textLines
    )

    fun msg(sender: String?, text: String?, offsetSeconds: Int, self: Boolean = false, mime: String? = null) =
        SnapshotMessage(
            sender = sender,
            text = text,
            timestamp = T0 + offsetSeconds * 1000L,
            isFromSelf = self,
            dataMimeType = mime
        )

    fun privateChat(vararg messages: SnapshotMessage, key: String = "0|com.whatsapp|1|budi|10123") = snapshot(
        key = key,
        title = "Budi",
        text = messages.lastOrNull()?.text,
        shortcutId = "6281234567890@s.whatsapp.net",
        messages = messages.toList()
    )

    fun groupChat(vararg messages: SnapshotMessage, key: String = "0|com.whatsapp|1|keluarga|10123") = snapshot(
        key = key,
        title = "Keluarga Besar: ${messages.lastOrNull()?.sender}",
        text = messages.lastOrNull()?.text,
        conversationTitle = "Keluarga Besar (${messages.size} pesan)",
        shortcutId = "120363000000000000@g.us",
        isGroup = true,
        messages = messages.toList()
    )
}
