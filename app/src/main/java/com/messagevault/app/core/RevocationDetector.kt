package com.messagevault.app.core

import kotlin.math.abs

/**
 * Mendeteksi pesan yang ditarik dengan membandingkan pembaruan notifikasi yang sama.
 *
 * Dua jenis bukti:
 * 1. KUAT  — tanda "pesan ini telah dihapus" muncul, dan pada pembaruan yang sama sebuah
 *            pesan dari pengirim yang sama hilang. Pasangan ini → REVOKED_DETECTED.
 *            (Repository juga mencocokkan placeholder dengan pesan arsip yang waktunya sama.)
 * 2. LEMAH — pesan hilang dari TENGAH daftar (pesan yang lebih lama masih ada) tanpa
 *            placeholder → POSSIBLY_REVOKED ("kemungkinan ditarik", bukan bukti).
 *
 * Pesan terlama yang tergeser karena batas jumlah pesan di notifikasi TIDAK dianggap hilang.
 * Status disimpan di memori per kunci notifikasi; jika proses Android dihentikan, perbandingan
 * mulai lagi dari pembaruan berikutnya (pencocokan waktu di database tetap berjalan).
 */
class RevocationDetector(private val maxTracked: Int = 300) {

    data class Ref(val fingerprintSource: String, val senderKey: String, val timestamp: Long)

    data class Result(
        val paired: List<Pair<RevokePlaceholder, Ref>>,
        val unpairedPlaceholders: List<RevokePlaceholder>,
        val vanished: List<Ref>
    ) {
        val isEmpty: Boolean get() = paired.isEmpty() && unpairedPlaceholders.isEmpty() && vanished.isEmpty()
    }

    private val lastSeen = object : LinkedHashMap<String, List<Ref>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Ref>>?): Boolean =
            size > maxTracked
    }

    @Synchronized
    fun update(capture: Interpretation.Capture): Result {
        val current = capture.messages
            .filter { it.type != MessageType.HIDDEN }
            .map { Ref(it.fingerprintSource, it.senderKey, it.originalTimestamp) }
        val previous = lastSeen[capture.notificationKey]
        lastSeen[capture.notificationKey] = current

        if (previous == null || !capture.fromMessagingStyle) {
            return Result(emptyList(), capture.placeholders, emptyList())
        }

        val currentKeys = current.mapTo(HashSet()) { it.fingerprintSource }
        val missing = previous.filter { it.fingerprintSource !in currentKeys }.toMutableList()

        val paired = ArrayList<Pair<RevokePlaceholder, Ref>>()
        val unpaired = ArrayList<RevokePlaceholder>()
        for (placeholder in capture.placeholders) {
            val match = missing
                .filter { it.senderKey == placeholder.senderKey }
                .minByOrNull { abs(it.timestamp - placeholder.timestamp) }
            if (match != null) {
                paired += placeholder to match
                missing.remove(match)
            } else {
                unpaired += placeholder
            }
        }

        val oldestCurrent = current.minOfOrNull { it.timestamp }
        val vanished = if (oldestCurrent == null) emptyList() else missing.filter { it.timestamp > oldestCurrent }

        return Result(paired, unpaired, vanished)
    }

    @Synchronized
    fun forget(notificationKey: String) {
        lastSeen.remove(notificationKey)
    }
}
