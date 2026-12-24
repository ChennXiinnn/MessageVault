package com.messagevault.app.core

/** Identitas percakapan hasil tafsir notifikasi. */
data class ConversationRef(
    /** Bahan kunci percakapan (di-HMAC sebelum disimpan sebagai kunci unik). */
    val keySource: String,
    val title: String,
    val isGroup: Boolean,
    val sourcePackage: String
)

/** Satu pesan yang siap diarsipkan. */
data class CapturedMessage(
    val senderName: String,
    val senderKey: String,
    /** Isi pesan; kosong jika WhatsApp menyembunyikan isi. */
    val body: String,
    val type: MessageType,
    val originalTimestamp: Long,
    val isOutgoing: Boolean,
    val contentAvailable: Boolean,
    val fingerprintSource: String,
    /** Media "sekali lihat": hanya penerimaannya yang dicatat; isinya tidak pernah tersedia. */
    val isViewOnce: Boolean = false
)

/** Tanda "pesan ini telah dihapus" yang muncul di notifikasi. */
data class RevokePlaceholder(
    val senderName: String,
    val senderKey: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val fingerprintSource: String
)

enum class SkipReason(val label: String) {
    PACKAGE_NOT_MONITORED("Bukan aplikasi yang dipantau"),
    GROUP_SUMMARY("Notifikasi ringkasan grup"),
    ONGOING("Notifikasi berjalan (panggilan/backup)"),
    CALL("Notifikasi panggilan"),
    SYSTEM_NOISE("Notifikasi status WhatsApp"),
    SUMMARY_TEXT("Ringkasan jumlah pesan"),
    EMPTY("Tidak ada isi yang bisa diarsipkan")
}

sealed interface Interpretation {
    data class Skip(val reason: SkipReason) : Interpretation

    data class Capture(
        val notificationKey: String,
        val conversation: ConversationRef,
        val messages: List<CapturedMessage>,
        val placeholders: List<RevokePlaceholder>,
        /** true jika data berasal dari MessagingStyle (daftar pesan lengkap per notifikasi). */
        val fromMessagingStyle: Boolean
    ) : Interpretation
}

/**
 * Menafsirkan NotificationSnapshot menjadi pesan yang bisa diarsipkan.
 *
 * Prinsip: hanya menyimpan apa yang BENAR-BENAR ada di notifikasi. Jika WhatsApp
 * menyembunyikan isi (chat terkunci, dsb.), pesan dicatat sebagai HIDDEN tanpa isi.
 */
object NotificationInterpreter {

    const val CATEGORY_CALL = "call"
    const val CATEGORY_MISSED_CALL = "missed_call"
    const val HIDDEN_CONVERSATION_TITLE = "Chat terkunci / tersembunyi"
    private const val UNKNOWN_SENDER = "Tidak dikenal"
    private val APP_TITLES = setOf("whatsapp", "whatsapp business")
    private val AT_GROUP = Regex("^(.+?) @ (.+)$")

    fun interpret(
        snapshot: NotificationSnapshot,
        monitoredPackages: Set<String>,
        selfLabel: String = "Saya"
    ): Interpretation {
        if (snapshot.packageName !in monitoredPackages) return Interpretation.Skip(SkipReason.PACKAGE_NOT_MONITORED)
        if (snapshot.isGroupSummary) return Interpretation.Skip(SkipReason.GROUP_SUMMARY)
        if (snapshot.category == CATEGORY_CALL || snapshot.category == CATEGORY_MISSED_CALL) {
            return Interpretation.Skip(SkipReason.CALL)
        }
        if (snapshot.isOngoing) return Interpretation.Skip(SkipReason.ONGOING)

        val title = TextTools.stripCountSuffix(TextTools.cleanLabel(snapshot.title))
        val rawText = snapshot.bigText?.takeIf { it.isNotBlank() } ?: snapshot.text
        val hasStyleMessages = snapshot.messages.isNotEmpty()

        if (!hasStyleMessages) {
            if (MessageClassifier.isSystemNoise(rawText) || MessageClassifier.isSystemNoise(title)) {
                return Interpretation.Skip(SkipReason.SYSTEM_NOISE)
            }
            if (MessageClassifier.isSummary(rawText)) return Interpretation.Skip(SkipReason.SUMMARY_TEXT)
        }

        val isAppTitle = title.isBlank() || TextTools.normalizeKey(title) in APP_TITLES
        val conversationTitleExtra = TextTools.stripCountSuffix(TextTools.cleanLabel(snapshot.conversationTitle))
        val shortcut = snapshot.shortcutId?.trim()?.takeIf { it.isNotEmpty() }
        var isGroup = snapshot.isGroupConversation || shortcut?.endsWith("@g.us") == true
        var fallbackSender: String? = null

        val conversationTitle: String = if (hasStyleMessages) {
            if (!isGroup && conversationTitleExtra.isNotBlank()) {
                // Di MessagingStyle, judul percakapan umumnya hanya diisi untuk grup.
                val senders = snapshot.messages.mapNotNull { m -> m.sender?.let { TextTools.cleanLabel(it) } }.toSet()
                if (conversationTitleExtra !in senders) isGroup = true
            }
            when {
                conversationTitleExtra.isNotBlank() -> conversationTitleExtra
                !isAppTitle -> title
                else -> snapshot.messages.lastOrNull { !it.isFromSelf && !it.sender.isNullOrBlank() }
                    ?.sender?.let { TextTools.cleanLabel(it) }
                    ?: HIDDEN_CONVERSATION_TITLE
            }
        } else {
            val atMatch = AT_GROUP.find(title)
            when {
                conversationTitleExtra.isNotBlank() -> {
                    isGroup = isGroup || conversationTitleExtra != title
                    if (isGroup && conversationTitleExtra != title) fallbackSender = title
                    conversationTitleExtra
                }
                atMatch != null -> {
                    // Format lama: "Pengirim @ Grup"
                    isGroup = true
                    fallbackSender = atMatch.groupValues[1].trim()
                    atMatch.groupValues[2].trim()
                }
                isGroup && title.contains(": ") -> {
                    // Format lama: "Grup: Pengirim"
                    fallbackSender = title.substringAfter(": ").trim()
                    title.substringBefore(": ").trim()
                }
                isAppTitle -> HIDDEN_CONVERSATION_TITLE
                else -> title
            }
        }

        val keySource = Fingerprints.notificationConversation(snapshot.packageName, shortcut, conversationTitle)
        val conversation = ConversationRef(
            keySource = keySource,
            title = conversationTitle,
            isGroup = isGroup,
            sourcePackage = snapshot.packageName
        )
        val selfName = TextTools.cleanLabel(snapshot.selfDisplayName).ifBlank { selfLabel }

        val messages = ArrayList<CapturedMessage>()
        val placeholders = ArrayList<RevokePlaceholder>()

        // Android 15+: isi notifikasi diganti satu pesan tanpa nama pengirim dan tanpa nama pemilik HP. WhatsApp sendiri selalu
        // mengisi keduanya, jadi bentuk ini dikenali walaupun kalimat penggantinya memakai bahasa lain.
        val hiddenShape = snapshot.messages.singleOrNull()?.let { m ->
            m.sender != null && m.sender.isBlank() && snapshot.selfDisplayName.isNullOrBlank() && m.dataMimeType == null
        } == true
        val hidden = if (hasStyleMessages) {
            hiddenShape || snapshot.messages.any { MessageClassifier.isHiddenBySystem(it.text, snapshot.systemHiddenText) }
        } else MessageClassifier.isHiddenBySystem(rawText, snapshot.systemHiddenText)
        if (hidden) {
            val ts = snapshot.messages.maxOfOrNull { it.timestamp }?.takeIf { it > 0 } ?: fallbackTime(snapshot)
            messages += CapturedMessage(
                senderName = UNKNOWN_SENDER, senderKey = Fingerprints.senderKey(UNKNOWN_SENDER, false), body = "",
                type = MessageType.REDACTED, originalTimestamp = ts, isOutgoing = false, contentAvailable = false,
                fingerprintSource = Fingerprints.hidden(keySource, ts)
            )
            return Interpretation.Capture(snapshot.notificationKey, conversation, messages, placeholders, fromMessagingStyle = false)
        }

        fun addMessage(senderRaw: String?, bodyRaw: String?, timestamp: Long, outgoing: Boolean, mime: String?) {
            val sender = if (outgoing) selfName else TextTools.cleanLabel(senderRaw).ifBlank {
                if (isGroup) UNKNOWN_SENDER else conversationTitle
            }
            val senderKey = Fingerprints.senderKey(sender, outgoing)
            val body = TextTools.cleanBody(bodyRaw)
            if (body.isEmpty()) {
                // Media tanpa keterangan (mis. gambar dengan dataMimeType) tetap dicatat sebagai jenis media.
                val mediaType = mimeToType(mime) ?: return
                messages += CapturedMessage(
                    senderName = sender, senderKey = senderKey, body = "", type = mediaType,
                    originalTimestamp = timestamp, isOutgoing = outgoing, contentAvailable = true,
                    fingerprintSource = Fingerprints.notification(keySource, timestamp, senderKey, "[${mediaType.name}]")
                )
                return
            }
            if (MessageClassifier.isDeletedPlaceholder(body)) {
                placeholders += RevokePlaceholder(
                    senderName = sender, senderKey = senderKey, timestamp = timestamp, isOutgoing = outgoing,
                    fingerprintSource = Fingerprints.placeholder(keySource, timestamp, senderKey)
                )
                return
            }
            if (MessageClassifier.isHiddenContent(body)) {
                messages += CapturedMessage(
                    senderName = if (isAppTitle && !hasStyleMessages) HIDDEN_CONVERSATION_TITLE else sender,
                    senderKey = senderKey, body = "", type = MessageType.HIDDEN,
                    originalTimestamp = timestamp, isOutgoing = outgoing, contentAvailable = false,
                    fingerprintSource = Fingerprints.hidden(keySource, timestamp)
                )
                return
            }
            if (MessageClassifier.isViewOnce(body)) {
                messages += CapturedMessage(
                    senderName = sender, senderKey = senderKey, body = "", type = MessageClassifier.viewOnceType(body),
                    originalTimestamp = timestamp, isOutgoing = outgoing, contentAvailable = false,
                    fingerprintSource = Fingerprints.notification(keySource, timestamp, senderKey, body),
                    isViewOnce = true
                )
                return
            }
            messages += CapturedMessage(
                senderName = sender, senderKey = senderKey, body = body,
                type = mimeToType(mime) ?: MessageClassifier.classify(body),
                originalTimestamp = timestamp, isOutgoing = outgoing, contentAvailable = true,
                fingerprintSource = Fingerprints.notification(keySource, timestamp, senderKey, body)
            )
        }

        if (hasStyleMessages) {
            for (m in snapshot.messages) {
                val ts = if (m.timestamp > 0) m.timestamp else fallbackTime(snapshot)
                addMessage(m.sender, m.text, ts, m.isFromSelf, m.dataMimeType)
            }
        } else {
            val ts = fallbackTime(snapshot)
            val lines = if (snapshot.textLines.isNotEmpty()) snapshot.textLines else listOfNotNull(rawText)
            for (line in lines) {
                var sender = fallbackSender
                var body: String = line
                if (isGroup && sender == null) {
                    // Baris gaya InboxStyle grup: "Pengirim: pesan"
                    val idx = line.indexOf(": ")
                    if (idx in 1..60) {
                        sender = line.substring(0, idx)
                        body = line.substring(idx + 2)
                    }
                }
                addMessage(sender, body, ts, false, null)
            }
        }

        if (messages.isEmpty() && placeholders.isEmpty()) return Interpretation.Skip(SkipReason.EMPTY)

        return Interpretation.Capture(
            notificationKey = snapshot.notificationKey,
            conversation = conversation,
            messages = messages,
            placeholders = placeholders,
            fromMessagingStyle = hasStyleMessages
        )
    }

    private fun fallbackTime(snapshot: NotificationSnapshot): Long =
        if (snapshot.whenTime > 0) snapshot.whenTime else snapshot.postTime

    private fun mimeToType(mime: String?): MessageType? {
        if (mime.isNullOrBlank()) return null
        return when {
            mime.startsWith("image/gif") -> MessageType.GIF
            mime.startsWith("image/") -> MessageType.IMAGE
            mime.startsWith("video/") -> MessageType.VIDEO
            mime.startsWith("audio/") -> MessageType.AUDIO
            else -> MessageType.DOCUMENT
        }
    }
}
