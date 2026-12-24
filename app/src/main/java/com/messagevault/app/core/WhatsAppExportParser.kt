package com.messagevault.app.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.DateTimeException

enum class DateOrder(val label: String) {
    DAY_FIRST("Hari/Bulan/Tahun"),
    MONTH_FIRST("Bulan/Hari/Tahun"),
    YEAR_FIRST("Tahun/Bulan/Hari")
}

data class ParsedChatMessage(
    /** Waktu pesan (milidetik epoch) menurut zona waktu yang dipakai saat parsing. */
    val timestamp: Long,
    /** Null untuk pesan sistem (mis. "Pesan dan panggilan terenkripsi..."). */
    val sender: String?,
    val body: String,
    val type: MessageType,
    /** Nama file lampiran jika ada. Lampiran TIDAK ikut dipulihkan, hanya dicatat. */
    val attachmentName: String?,
    val isSystem: Boolean,
    val isEdited: Boolean,
    /** Urutan kemunculan pesan yang identik (waktu+pengirim+isi sama) untuk anti-duplikat. */
    val sequenceIndex: Int,
    val lineNumber: Int
)

data class ParsedChat(
    val suggestedTitle: String?,
    val messages: List<ParsedChatMessage>,
    /** Pengirim, diurutkan dari yang paling banyak mengirim pesan. */
    val participants: List<String>,
    val dateOrder: DateOrder,
    /** true jika urutan tanggal tidak bisa dipastikan dari data (semua angka ≤ 12). */
    val dateOrderAmbiguous: Boolean,
    /** Baris yang tidak bisa dikaitkan ke pesan mana pun (mis. sebelum pesan pertama). */
    val skippedLines: Int,
    val attachmentCount: Int,
    val systemCount: Int,
    val editedCount: Int,
    /** true jika [suggestedTitle] memang ditulis WhatsApp di nama berkasnya, bukan nama berkas yang sudah diganti orang. */
    val titleCertain: Boolean = false
) {
    val firstTimestamp: Long? get() = messages.minOfOrNull { it.timestamp }
    val lastTimestamp: Long? get() = messages.maxOfOrNull { it.timestamp }
    val userMessageCount: Int get() = messages.count { !it.isSystem }
}

class ExportParseException(message: String) : Exception(message)

/**
 * Parser file TXT hasil fitur "Ekspor chat" WhatsApp (Android & iOS, berbagai bahasa).
 *
 * Contoh format yang didukung:
 *   20/12/26 13.24 - Budi: Halo                      (Android, Indonesia)
 *   12/20/26, 1:24 PM - Budi: Hello                  (Android, Inggris AS)
 *   20/12/2026, 13:24 - Budi: Hello                  (Android, Inggris UK)
 *   [20/12/26 13.24.10] Budi: Halo                   (iPhone)
 *   20.12.26, 13:24 - Budi: Hallo                    (Jerman)
 *   2026-12-20 13:24 - Budi: Halo                    (format ISO)
 * Baris tanpa awalan tanggal dianggap lanjutan pesan sebelumnya (pesan multiline).
 */
object WhatsAppExportParser {

    private val HEADER = Regex(
        "^[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]*" +
            "\\[?" +
            "(\\d{1,4})[./-](\\d{1,2})[./-](\\d{1,4})" +
            ",?\\s+" +
            "(\\d{1,2})[.:](\\d{2})(?:[.:](\\d{2}))?" +
            "(?:[\\s\\u202F\\u00A0]*([AaPp])\\.?\\s?[Mm]\\.?)?" +
            "\\]?" +
            "(?:\\s*[-–]\\s+|\\s+)" +
            "(.*)$"
    )

    private val MEDIA_OMITTED = Regex(
        "^<\\s*(media omitted|media tidak disertakan|media tidak dilampirkan|media dihilangkan|" +
            "media disembunyikan|multimedia omitido|mídia oculta|medien ausgeschlossen|médias omis|" +
            "image omitted|video omitted|audio omitted|sticker omitted|gif omitted|document omitted|" +
            "gambar tidak disertakan|video tidak disertakan|audio tidak disertakan|stiker tidak disertakan|" +
            "dokumen tidak disertakan)\\s*>$",
        RegexOption.IGNORE_CASE
    )
    private val ATTACHED_IOS = Regex(
        "^<\\s*(?:attached|terlampir|lampiran|adjunto|anexado|angehängt|pièce jointe)\\s*:\\s*(.+?)\\s*>$",
        RegexOption.IGNORE_CASE
    )
    private val ATTACHED_ANDROID = Regex(
        "^(.+?\\.[A-Za-z0-9]{2,5})\\s+\\((?:file attached|file terlampir|berkas terlampir|archivo adjunto|arquivo anexado|datei angehängt|fichier joint)\\)\\s*(?:\\n([\\s\\S]*))?$",
        RegexOption.IGNORE_CASE
    )
    private val EDITED_SUFFIX = Regex(
        "\\s*<\\s*(this message was edited|pesan ini (telah )?diedit|se editó este mensaje|mensagem editada|diese nachricht wurde bearbeitet|ce message a été modifié)\\s*>\\s*$",
        RegexOption.IGNORE_CASE
    )
    private val LOCATION = Regex("^(location|lokasi|ubicación|localização|standort)\\s*:\\s*https?://\\S+", RegexOption.IGNORE_CASE)
    private val TITLE_FROM_FILE = Regex(
        "^(?:WhatsApp Chat with|Chat WhatsApp dengan|Chat WhatsApp bersama|WhatsApp Chat -|Chat de WhatsApp con|" +
            "Conversa do WhatsApp com|WhatsApp Chat mit|Discussion WhatsApp avec|Chat di WhatsApp con)\\s+(.+)$",
        RegexOption.IGNORE_CASE
    )

    private class RawHeader(
        val a: Int, val b: Int, val c: Int, val aDigits: Int,
        val hour: Int, val minute: Int, val second: Int, val ampm: Char?,
        val rest: String, val lineNumber: Int
    )

    private class Draft(val header: RawHeader, val sender: String?, val body: StringBuilder)

    /** Menebak judul percakapan dari nama file, mis. "WhatsApp Chat with Budi.txt" -> "Budi". */
    fun titleFromFileName(fileName: String?): String? {
        if (fileName.isNullOrBlank()) return null
        val base = baseName(fileName)
        if (base.isBlank() || base.equals("_chat", ignoreCase = true)) return null
        val match = TITLE_FROM_FILE.find(base)
        return (match?.groupValues?.get(1) ?: base).trim().ifBlank { null }
    }

    private fun baseName(fileName: String): String = fileName.substringAfterLast('/').substringBeforeLast('.').trim()

    /**
     * @param forcedOrder isi jika pengguna memilih urutan tanggal secara manual.
     * @param zone zona waktu untuk mengubah waktu lokal di file menjadi epoch.
     */
    fun parse(
        content: String,
        fileName: String? = null,
        forcedOrder: DateOrder? = null,
        zone: ZoneId = ZoneId.systemDefault()
    ): ParsedChat {
        val text = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val lines = text.split('\n')

        val drafts = ArrayList<Draft>()
        var skipped = 0
        lines.forEachIndexed { index, line ->
            val header = parseHeader(line, index + 1)
            if (header != null) {
                val (sender, body) = splitSender(header.rest)
                drafts += Draft(header, sender, StringBuilder(body))
            } else {
                val last = drafts.lastOrNull()
                if (last != null) {
                    last.body.append('\n').append(line)
                } else if (line.isNotBlank()) {
                    skipped++
                }
            }
        }
        if (drafts.isEmpty()) {
            throw ExportParseException(
                "Tidak ditemukan pesan berformat Export Chat WhatsApp. Pastikan file berasal dari menu " +
                    "WhatsApp > chat > ⋮ > Lainnya > Ekspor chat."
            )
        }

        val detected = detectOrder(drafts.map { it.header })
        val order = forcedOrder ?: detected.first
        val ambiguous = forcedOrder == null && detected.second

        val messages = ArrayList<ParsedChatMessage>(drafts.size)
        val occurrences = HashMap<String, Int>()
        var attachments = 0
        var systems = 0
        var edited = 0
        var invalidDates = 0

        for (draft in drafts) {
            val timestamp = toEpoch(draft.header, order, zone)
            if (timestamp == null) {
                invalidDates++
                continue
            }
            // iPhone menyisipkan tanda arah teks (U+200E) di awal lampiran; bersihkan tepi isi pesan.
            var body = TextTools.cleanBody(draft.body)
            var isEdited = false
            EDITED_SUFFIX.find(body)?.let {
                isEdited = true
                body = TextTools.cleanBody(body.substring(0, it.range.first))
            }

            val isSystem = draft.sender == null
            var attachmentName: String? = null
            val type: MessageType = when {
                isSystem -> MessageType.SYSTEM
                MessageClassifier.isDeletedPlaceholder(body) -> MessageType.DELETED_PLACEHOLDER
                MEDIA_OMITTED.matches(body.trim()) -> MessageType.MEDIA_OMITTED
                else -> {
                    val ios = ATTACHED_IOS.find(body.trim())
                    val android = if (ios == null) ATTACHED_ANDROID.find(body.trim()) else null
                    when {
                        ios != null -> {
                            attachmentName = ios.groupValues[1].trim()
                            MessageClassifier.classifyAttachment(attachmentName)
                        }
                        android != null -> {
                            attachmentName = android.groupValues[1].trim()
                            val caption = android.groupValues.getOrNull(2)?.trim().orEmpty()
                            body = if (caption.isNotEmpty()) caption else ""
                            MessageClassifier.classifyAttachment(attachmentName)
                        }
                        LOCATION.containsMatchIn(body) -> MessageType.LOCATION
                        else -> {
                            val t = MessageClassifier.classify(body)
                            if (t == MessageType.UNKNOWN) MessageType.TEXT else t
                        }
                    }
                }
            }
            if (attachmentName != null && type != MessageType.MEDIA_OMITTED) {
                if (body.trim().startsWith("<")) body = ""
            }
            if (attachmentName != null || type == MessageType.MEDIA_OMITTED) attachments++
            if (isSystem) systems++
            if (isEdited) edited++

            val sender = draft.sender?.let { TextTools.cleanLabel(it) }
            val identity = "$timestamp|${sender ?: ""}|$body|${attachmentName ?: ""}"
            val sequence = occurrences.getOrDefault(identity, 0)
            occurrences[identity] = sequence + 1

            messages += ParsedChatMessage(
                timestamp = timestamp,
                sender = sender,
                body = body,
                type = type,
                attachmentName = attachmentName,
                isSystem = isSystem,
                isEdited = isEdited,
                sequenceIndex = sequence,
                lineNumber = draft.header.lineNumber
            )
        }

        if (messages.isEmpty()) {
            throw ExportParseException("Tanggal pada file tidak dapat dibaca. Coba pilih urutan tanggal secara manual.")
        }

        val participants = messages.asSequence()
            .mapNotNull { it.sender }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

        return ParsedChat(
            suggestedTitle = titleFromFileName(fileName),
            messages = messages,
            participants = participants,
            dateOrder = order,
            dateOrderAmbiguous = ambiguous,
            skippedLines = skipped + invalidDates,
            attachmentCount = attachments,
            systemCount = systems,
            editedCount = edited,
            titleCertain = fileName != null && TITLE_FROM_FILE.containsMatchIn(baseName(fileName))
        )
    }

    private fun parseHeader(line: String, lineNumber: Int): RawHeader? {
        val m = HEADER.find(line) ?: return null
        val g = m.groupValues
        val a = g[1].toIntOrNull() ?: return null
        val b = g[2].toIntOrNull() ?: return null
        val c = g[3].toIntOrNull() ?: return null
        val hour = g[4].toIntOrNull() ?: return null
        val minute = g[5].toIntOrNull() ?: return null
        val second = g[6].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        val ampm = g[7].takeIf { it.isNotEmpty() }?.first()?.uppercaseChar()
        if (hour > 23 || minute > 59 || second > 59) return null
        if (ampm != null && (hour < 1 || hour > 12)) return null
        // Tanggal harus berbentuk wajar agar baris biasa yang kebetulan berisi angka tidak salah dibaca.
        val aDigits = g[1].length
        if (aDigits == 4) {
            if (b !in 1..12 || c !in 1..31) return null
        } else {
            if (a !in 1..31 || b !in 1..31) return null
            if (g[3].length != 2 && g[3].length != 4) return null
        }
        return RawHeader(a, b, c, aDigits, hour, minute, second, ampm, g[8], lineNumber)
    }

    /** Memisahkan "Pengirim: isi". Jika tidak ada pengirim yang wajar, baris dianggap pesan sistem. */
    private fun splitSender(rest: String): Pair<String?, String> {
        val idx = rest.indexOf(": ")
        if (idx <= 0) {
            // Pesan kosong dengan format "Nama:" di akhir baris
            if (rest.endsWith(":") && rest.length in 2..61 && !rest.contains('"')) {
                return rest.dropLast(1) to ""
            }
            return null to rest
        }
        val candidate = rest.substring(0, idx)
        val looksLikeName = candidate.length <= 60 &&
            !candidate.contains('"') && !candidate.contains('“') && !candidate.contains('”') &&
            !candidate.contains('\n')
        return if (looksLikeName) candidate to rest.substring(idx + 2) else null to rest
    }

    /** @return pasangan (urutan, ambigu?) */
    private fun detectOrder(headers: List<RawHeader>): Pair<DateOrder, Boolean> {
        if (headers.any { it.aDigits == 4 }) return DateOrder.YEAR_FIRST to false
        val firstOver12 = headers.any { it.a > 12 }
        val secondOver12 = headers.any { it.b > 12 }
        return when {
            firstOver12 && !secondOver12 -> DateOrder.DAY_FIRST to false
            secondOver12 && !firstOver12 -> DateOrder.MONTH_FIRST to false
            firstOver12 && secondOver12 -> DateOrder.DAY_FIRST to true
            else -> DateOrder.DAY_FIRST to true
        }
    }

    private fun toEpoch(h: RawHeader, order: DateOrder, zone: ZoneId): Long? {
        val (year, month, day) = when (order) {
            DateOrder.YEAR_FIRST -> Triple(h.a, h.b, h.c)
            DateOrder.DAY_FIRST -> Triple(expandYear(h.c), h.b, h.a)
            DateOrder.MONTH_FIRST -> Triple(expandYear(h.c), h.a, h.b)
        }
        var hour = h.hour
        when (h.ampm) {
            'A' -> if (hour == 12) hour = 0
            'P' -> if (hour != 12) hour += 12
        }
        return try {
            LocalDateTime.of(year, month, day, hour, h.minute, h.second)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun expandYear(y: Int): Int = if (y < 100) 2000 + y else y
}
