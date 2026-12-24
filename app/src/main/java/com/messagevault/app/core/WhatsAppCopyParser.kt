package com.messagevault.app.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Membaca teks yang disalin langsung dari WhatsApp (tekan lama beberapa pesan → Salin):
 *
 *     [17.05, 24/12/2026] Tono: DT 901 BD rem blong
 *     [24/12 17.10] Dedi: DT 901 RFU
 *
 * Satu pesan yang disalin sendirian tidak punya nama dan jam; pesan seperti itu dianggap satu pesan yang dikirim sekarang.
 */
object WhatsAppCopyParser {
    private val HEADER = Regex(
        "^[\\u200E\\u200F\\u202A-\\u202E]*\\[(?:(\\d{1,2})[.:](\\d{2})(?:[.:]\\d{2})?\\s*([AaPp][Mm])?,\\s*(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2,4}))?" +
            "|(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2,4}))?,?\\s+(\\d{1,2})[.:](\\d{2})(?:[.:]\\d{2})?\\s*([AaPp][Mm])?)\\]\\s*([^:\\n]{1,60}?):\\s?(.*)$"
    )
    const val UNKNOWN_SENDER = "Ditempel"

    /**
     * Pesan yang disalin dari grup lain lalu dikirim ulang membawa "[17.05, 24/12/2026] Tono: " di depannya. Jam dan nama itu bukan isi laporannya,
     * jadi diganti spasi sama panjang: tidak ikut dibaca, dan letak kata lainnya tidak bergeser.
     */
    fun blankHeaders(text: String): String {
        if ('[' !in text) return text
        return text.split('\n').joinToString("\n") { line ->
            val body = HEADER.find(line)?.groups?.get(14)?.range?.first ?: return@joinToString line
            " ".repeat(body) + line.substring(body)
        }
    }

    /** Null bila teksnya kosong. */
    fun parse(text: String, now: Long, zone: ZoneId): ParsedChat? {
        val clean = text.replace("\r\n", "\n").trim('\n', ' ')
        if (clean.isBlank()) return null
        class Open(val at: Long, val sender: String, val lines: ArrayList<String>, val line: Int)
        val found = ArrayList<Open>()
        var skipped = 0
        clean.split('\n').forEachIndexed { i, line ->
            val m = HEADER.find(line)
            val at = m?.let { timeOf(it.groupValues, now, zone) }
            when {
                m != null && at != null -> found += Open(at, m.groupValues[13].trim().removePrefix("~").trim(), arrayListOf(m.groupValues[14]), i + 1)
                found.isNotEmpty() -> found.last().lines += line
                else -> skipped++
            }
        }
        if (found.isEmpty()) {
            found += Open(now, UNKNOWN_SENDER, ArrayList(clean.split('\n')), 1)
            skipped = 0
        }
        val seen = HashMap<String, Int>()
        val messages = found.map { o ->
            val body = o.lines.joinToString("\n").trimEnd()
            val key = "${o.at}|${o.sender}|$body"
            val sequence = seen.getOrDefault(key, 0)
            seen[key] = sequence + 1
            ParsedChatMessage(o.at, o.sender, body, MessageType.TEXT, null, isSystem = false, isEdited = false, sequenceIndex = sequence, lineNumber = o.line)
        }.filter { it.body.isNotBlank() }
        if (messages.isEmpty()) return null
        return ParsedChat(
            null, messages, messages.groupingBy { it.sender.orEmpty() }.eachCount().entries.sortedByDescending { it.value }.map { it.key },
            DateOrder.DAY_FIRST, dateOrderAmbiguous = false, skippedLines = skipped, attachmentCount = 0, systemCount = 0, editedCount = 0
        )
    }

    private fun timeOf(g: List<String>, now: Long, zone: ZoneId): Long? {
        val timeFirst = g[1].isNotEmpty()
        val hour = (if (timeFirst) g[1] else g[10]).toInt()
        val minute = (if (timeFirst) g[2] else g[11]).toInt()
        val half = (if (timeFirst) g[3] else g[12]).lowercase()
        val a = (if (timeFirst) g[4] else g[7]).toInt()
        val b = (if (timeFirst) g[5] else g[8]).toInt()
        val year = (if (timeFirst) g[6] else g[9])
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val h = when {
            half == "pm" && hour < 12 -> hour + 12
            half == "am" && hour == 12 -> 0
            else -> hour
        }
        // Hari/bulan; bila tidak mungkin (mis. 12/24), berarti bulan/hari.
        val (day, month) = if (b > 12 && a <= 12) b to a else a to b
        return try {
            val y = when (year.length) {
                0 -> today.year
                2 -> 2000 + year.toInt()
                else -> year.toInt()
            }
            var date = LocalDate.of(y, month, day)
            // Tanpa tahun: tanggal yang masih di depan berarti tahun lalu.
            if (year.isEmpty() && date.isAfter(today.plusDays(1))) date = date.minusYears(1)
            date.atTime(LocalTime.of(h, minute)).atZone(zone).toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            null
        }
    }
}
