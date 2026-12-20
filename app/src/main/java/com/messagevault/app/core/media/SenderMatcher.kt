package com.messagevault.app.core.media

import com.messagevault.app.core.MessageType

/**
 * Mencocokkan file media di folder WhatsApp dengan notifikasi media yang diarsipkan, berdasarkan waktu.
 *
 * Metadata file tidak menyimpan pengirim, jadi ini kesimpulan, bukan data asli. Karena itu aturannya ketat:
 * file dan notifikasi harus berjenis sama, dari aplikasi yang sama, waktunya berdekatan, dan HANYA cocok jika
 * keduanya saling satu-satunya kandidat. Selebihnya pengirim tetap "tidak tersedia".
 */
object SenderMatcher {

    const val METHOD = "TIME_UNIQUE"

    /** File biasanya tersimpan setelah notifikasi muncul (unduhan otomatis). */
    const val BEFORE_NOTIFICATION_MS = 2 * 60_000L
    const val AFTER_NOTIFICATION_MS = 15 * 60_000L

    data class FileCandidate(
        val id: Long,
        val category: MediaCategory,
        val direction: MediaDirection,
        val sourcePackage: String,
        val savedAt: Long
    )

    data class NotificationCandidate(
        val messageId: Long,
        val type: MessageType,
        val sourcePackage: String?,
        val timestamp: Long,
        val isOutgoing: Boolean,
        val isViewOnce: Boolean
    )

    data class Match(val fileId: Long, val messageId: Long)

    private fun compatible(f: FileCandidate, n: NotificationCandidate): Boolean {
        if (f.direction == MediaDirection.SENT) return false
        if (n.isOutgoing || n.isViewOnce) return false
        if (n.sourcePackage != null && n.sourcePackage != f.sourcePackage) return false
        if (n.type !in f.category.messageTypes) return false
        val delta = f.savedAt - n.timestamp
        return delta >= -BEFORE_NOTIFICATION_MS && delta <= AFTER_NOTIFICATION_MS
    }

    fun match(
        files: List<FileCandidate>,
        notifications: List<NotificationCandidate>,
        alreadyMatchedMessages: Set<Long>
    ): List<Match> {
        val available = notifications.filter { it.messageId !in alreadyMatchedMessages }
        val candidatesForFile = files.associate { f -> f.id to available.filter { compatible(f, it) } }
        val filesForNotification = HashMap<Long, MutableList<Long>>()
        for ((fileId, list) in candidatesForFile) {
            for (n in list) filesForNotification.getOrPut(n.messageId) { ArrayList() } += fileId
        }
        val result = ArrayList<Match>()
        for ((fileId, list) in candidatesForFile) {
            if (list.size != 1) continue
            val n = list[0]
            if (filesForNotification[n.messageId]?.size == 1) result += Match(fileId, n.messageId)
        }
        return result
    }
}
