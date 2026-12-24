package com.messagevault.app.core

/**
 * Bahan sidik jari (fingerprint) untuk mencegah duplikat.
 *
 * Setiap string di sini dibentuk HANYA dari data yang juga tersimpan di database
 * (kunci percakapan, waktu, pengirim, isi). Dengan begitu sidik jari bisa dihitung ulang
 * saat memulihkan backup di HP lain, lalu di-HMAC dengan kunci rahasia perangkat
 * (lihat CryptoManager.fingerprint). Isi pesan tidak pernah disimpan sebagai hash polos.
 */
object Fingerprints {
    /** Penanda pengirim untuk pesan milik pengguna, agar tidak bergantung bahasa ("Anda"/"You"). */
    const val SELF_KEY = "~self"

    fun senderKey(senderName: String, isOutgoing: Boolean): String =
        if (isOutgoing) SELF_KEY else TextTools.normalizeKey(senderName)

    fun notification(conversationKeySource: String, timestamp: Long, senderKey: String, body: String): String =
        "N|$conversationKeySource|$timestamp|$senderKey|$body"

    fun hidden(conversationKeySource: String, timestamp: Long): String =
        "H|$conversationKeySource|$timestamp"

    fun placeholder(conversationKeySource: String, timestamp: Long, senderKey: String): String =
        "P|$conversationKeySource|$timestamp|$senderKey"

    /** Penanda pengirim untuk pesan sistem hasil impor (tanpa pengirim). */
    const val SYSTEM_KEY = "~system"

    fun imported(
        conversationKeySource: String,
        timestamp: Long,
        senderKey: String,
        body: String,
        attachmentName: String?,
        sequence: Int
    ): String = "I|$conversationKeySource|$timestamp|$senderKey|$body|${attachmentName.orEmpty()}|$sequence"

    fun manual(conversationKeySource: String, timestamp: Long, senderKey: String, body: String): String =
        "M|$conversationKeySource|$timestamp|$senderKey|$body"

    /** Kunci percakapan dari notifikasi: pakai shortcutId WhatsApp bila ada (tahan ganti nama), jika tidak pakai judul. */
    fun notificationConversation(packageName: String, shortcutId: String?, title: String): String =
        if (!shortcutId.isNullOrBlank()) "$packageName|sc:${shortcutId.trim()}"
        else "$packageName|t:${TextTools.normalizeKey(title)}"

    fun importConversation(title: String): String = "${MonitoredApps.IMPORT}|t:${TextTools.normalizeKey(title)}"

    fun manualConversation(title: String): String = "${MonitoredApps.MANUAL}|t:${TextTools.normalizeKey(title)}"

    fun contact(name: String): String = "c|${TextTools.normalizeKey(name)}"

    /**
     * Menghitung ulang bahan sidik jari dari data yang TERSIMPAN di database.
     * Dipakai saat memulihkan backup di perangkat lain (kunci HMAC berbeda), dan harus selalu
     * menghasilkan string yang sama dengan jalur penyimpanan asli (notifikasi/impor/manual).
     * Konsistensinya dijaga oleh unit test.
     */
    fun forStored(
        conversationKeySource: String,
        sourceType: SourceType,
        type: MessageType,
        senderName: String,
        isOutgoing: Boolean,
        body: String?,
        attachmentName: String?,
        sequence: Int,
        timestamp: Long
    ): String {
        val senderKey = senderKey(senderName, isOutgoing)
        return when (sourceType) {
            SourceType.NOTIFICATION -> when (type) {
                MessageType.HIDDEN, MessageType.REDACTED -> hidden(conversationKeySource, timestamp)
                MessageType.DELETED_PLACEHOLDER -> placeholder(conversationKeySource, timestamp, senderKey)
                else -> notification(
                    conversationKeySource, timestamp, senderKey,
                    if (body.isNullOrEmpty()) "[${type.name}]" else body
                )
            }
            SourceType.IMPORT -> imported(
                conversationKeySource, timestamp,
                if (type == MessageType.SYSTEM) SYSTEM_KEY else senderKey,
                body.orEmpty(), attachmentName, sequence
            )
            SourceType.MANUAL -> manual(conversationKeySource, timestamp, senderKey, body.orEmpty())
        }
    }
}
