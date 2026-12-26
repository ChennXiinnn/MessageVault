package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdTokenKind
import java.time.Instant
import java.util.Locale

/**
 * Menyusun kalimat untuk dikirim pengguna: balasan atas pesan orang, permintaan melengkapi laporan, kabar untuk atasan, dan sapaan grup.
 * Isinya diambil dari laporan; yang mengirim selalu pengguna sendiri.
 */
internal class ChatDraft(private val f: ChatFacts, private val typed: String, private val text: ChatText, private val q: ChatQuery, private val m: ChatMemory) {
    private val lower = typed.lowercase(Locale.ROOT)
    private val clock = Instant.ofEpochMilli(f.now).atZone(f.zone)

    fun answer(): ChatReply? {
        quoted()?.let { return reply(it) }
        if (SEND.containsMatchIn(lower)) return state().copy(after = CANNOT_SEND)
        if (!ASK.containsMatchIn(lower)) return null
        return when {
            Regex("lengkap|melengkapi|dilengkapi|kelengkapan").containsMatchIn(lower) -> complete()
            Regex("atasan|pengawas|bos\\b|pimpinan|manager|manajer|serah terima|kondisi|keadaan|rekap|laporan shift|shift ini").containsMatchIn(lower) && !Regex("izin|sakit|cuti").containsMatchIn(lower) -> state().let { if (REPORTING.containsMatchIn(lower) && !REQUESTING.containsMatchIn(lower.replace(POLITE, ""))) it else it.copy(loose = true) }
            Regex("izin|cuti|sakit|tidak masuk").containsMatchIn(lower) -> leave()
            Regex("ucapan|sapaan|selamat|salam").containsMatchIn(lower) -> greeting()
            else -> null
        }
    }

    /** Pesan orang yang minta dibalaskan: sesudah "ini", titik dua, baris baru, atau di dalam tanda kutip. */
    private fun quoted(): String? {
        if (!REPLY.containsMatchIn(lower)) return null
        Regex("[\"“”](.{3,}?)[\"“”]", RegexOption.DOT_MATCHES_ALL).find(typed)?.let { return it.groupValues[1].trim() }
        val end = THIS.find(lower)?.range?.last ?: return null
        return typed.substring((end + 1).coerceAtMost(typed.length)).trimStart(' ', ':', '\n', ',').trim().takeIf { it.length >= 4 && it.contains(' ') }
    }

    private fun reply(message: String): ChatReply {
        val asked = ChatWords.read(message, f.prefixes)
        val units = asked.tokens.filter { it.kind == BdTokenKind.UNIT }.mapNotNull { BdFilter.unitCodeOf(it.text, f.prefixes) }.distinct()
        val polite = if (Regex("\\b(?:pak|izin|mohon|bu|bos)\\b").containsMatchIn(message.lowercase(Locale.ROOT))) "Izin info pak, " else ""
        val body = when {
            units.isNotEmpty() -> units.take(4).joinToString("\n") { unit(it, asked) }
            asked.has("bd", "rusak", "status", "unit", "kondisi", "rekap") && asked.has("apa", "berapa", "mana", "bagaimana", "status", "rekap") -> openList()
            asked.has("laporan") && asked.has("mana", "belum", "lengkap", "kirim") -> "laporannya sedang saya rapikan, segera saya kirim."
            else -> return ChatReply(
                "Pesannya tidak menyebut unit atau hal yang ada di laporan, jadi saya hanya bisa membuat balasan umum:", listOf(ChatLine("Balasan", "Siap pak, saya cek dulu lalu saya kabari.", plate = false)),
                listOf(COPY), memory = m.copy(draft = "Siap pak, saya cek dulu lalu saya kabari."), loose = true
            )
        }
        return draft("Balasannya bisa begini:", if (polite.isEmpty()) body.replaceFirstChar { it.uppercase() } else polite + body, "Isinya dari laporan yang tersimpan. Periksa dulu sebelum dikirim.", units)
    }

    private fun unit(u: String, asked: ChatText): String {
        val name = u.replace('-', ' ')
        val e = f.episodes.firstOrNull { it.unit == u } ?: return f.sure.firstOrNull { it.unit == u }?.let { r -> "$name terakhir ${r.category.label}, laporan jam ${BdStory.clock(r.sentAt, f.zone)}." } ?: "$name belum ada laporannya di saya, saya cek dulu."
        fun low(s: String) = s.replace('\n', ' ').trim().replaceFirstChar { if (s.length > 1 && s[1].isUpperCase()) it else it.lowercaseChar() }
        val who = e.mechanic?.takeIf { asked.has("siapa", "mekanik", "dikerjakan") }?.let { " Dikerjakan $it." }.orEmpty()
        if (!e.open) return "$name sudah RFU jam ${BdStory.clock(e.endedAt!!, f.zone)}" + (e.action?.let { ", ${low(it)}" } ?: "") + "." + who
        val state = if (e.status == BdStatus.CONTINUE) "masih dikerjakan (Continue)" else "masih BD"
        return "$name $state sejak jam ${BdStory.clock(e.startedAt, f.zone)}" + (e.problem?.let { ", problem ${low(it)}" } ?: "") + (e.waiting?.let { ", menunggu $it" } ?: "") + "." + who + " Nanti saya kabari kalau sudah RFU."
    }

    private fun openList(): String {
        val open = f.open
        if (open.isEmpty()) return "saat ini tidak ada unit yang tercatat masih BD."
        return "yang masih BD ${open.size} unit:\n" + open.take(15).joinToString("\n") { e -> "- ${e.unit.replace('-', ' ')}: ${e.why.replace('\n', ' ')}, sejak ${BdStory.clock(e.startedAt, f.zone)}" + (e.waiting?.takeIf { e.problem != null }?.let { ", menunggu $it" } ?: "") }
    }

    private fun complete(): ChatReply {
        val asked = q.units.ifEmpty { m.units.takeIf { text.has("itu", "ini", "tadi") }.orEmpty() }
        val list = f.sure.filter { r -> f.lacking(r).isNotEmpty() && if (asked.isEmpty()) !r.copied else r.unit in asked }.distinctBy { it.itemId to it.unit }
        if (list.isEmpty()) return ChatReply(if (asked.isEmpty()) "Semua laporan yang belum disalin sudah lengkap, jadi tidak ada yang perlu diminta." else "Laporan ${asked.joinToString(" dan ")} sudah lengkap.", memory = m, settled = true)
        val rows = list.take(12).joinToString("\n") { r -> "- ${r.unit?.replace('-', ' ') ?: "Laporan jam ${BdStory.clock(r.sentAt, f.zone)}"}: ${f.lacking(r).joinToString(", ") { label(it) }}" }
        return draft("Pesannya bisa begini:", "Mohon rekan-rekan melengkapi laporan berikut:\n$rows\nTerima kasih.", null, list.mapNotNull { it.unit }.distinct())
    }

    private fun label(p: BdPart) = when (p) {
        BdPart.MULAI -> "jam mulai"
        BdPart.SELESAI -> "jam selesai"
        else -> p.label.lowercase(Locale.ROOT)
    }

    private fun state(): ChatReply {
        // "buatkan laporan DT 907 ke atasan": hanya unit itu.
        if (q.units.isNotEmpty()) return draft("Laporannya bisa begini:", "Izin melaporkan:\n" + q.units.take(6).joinToString("\n") { "- " + unit(it, text) }, null, q.units)
        // "buat laporan ke atasan soal unit yang sering bd".
        if (Regex("\\bsering\\b").containsMatchIn(lower)) ChatAnswers(f, ChatQuery.of(ChatWords.read("unit yang paling sering bd", f.prefixes), f), m).topUnits().takeIf { it.lines.isNotEmpty() }?.let { r ->
            return draft("Laporannya bisa begini:", "Izin melaporkan unit yang paling sering BD:\n" + r.lines.take(8).joinToString("\n") { "- ${it.title.replace('-', ' ')}: ${it.detail}" }, "Hitungannya dari laporan yang tersimpan di HP ini.", emptyList())
        }
        val recap = ChatAnswers(f, q, m).recapText() ?: return draft("Laporannya bisa begini:", "Izin melaporkan, ${openList()}", null, emptyList())
        return draft("Laporannya bisa begini:", "Izin melaporkan kondisi unit:\n\n$recap", null, emptyList())
    }

    private fun leave(): ChatReply = draft(
        "Pesannya bisa begini:", "Selamat ${part()} pak. Mohon izin, ${if ("besok" in lower) "besok" else "hari ini"} saya tidak bisa masuk kerja karena ${if ("sakit" in lower) "sakit" else "ada keperluan keluarga"}. Pekerjaan saya sudah saya serahkan ke rekan satu shift. Terima kasih.",
        "Sesuaikan alasannya sebelum dikirim.", emptyList()
    ).copy(loose = true)

    private fun greeting(): ChatReply {
        val time = Regex("selamat (pagi|siang|sore|malam)").find(lower)?.groupValues?.get(1) ?: part()
        val list = listOf(
            "Selamat $time rekan-rekan. Semoga hari ini lancar dan semua pulang dengan selamat. Mohon laporan unitnya ditulis lengkap: jam, problem, dan mekaniknya. Terima kasih.",
            "Selamat $time semuanya. Tetap semangat, jaga jarak aman, dan jangan lupa pakai APD. Laporan BD dan RFU mohon langsung dikirim ke grup ya."
        )
        return draft("Ucapannya bisa begini:", list[Math.floorMod(m.turn, list.size)], null, emptyList()).copy(loose = true)
    }

    private fun part() = when (clock.hour) {
        in 4..10 -> "pagi"
        in 11..14 -> "siang"
        in 15..17 -> "sore"
        else -> "malam"
    }

    private fun draft(head: String, body: String, after: String?, units: List<String>) =
        ChatReply(head + "\n\n" + body, chips = listOf(COPY), after = after, memory = m.copy(draft = body, units = units.ifEmpty { m.units }, intent = null))

    companion object {
        const val COPY = "Salin balasannya"

        /** "buatkan pesan untuk grup: ...", "rapikan: ...", "terjemahkan ...": meminta dibuatkan tulisan. Isinya bukan laporan dan bukan pelajaran. */
        fun asksWriting(typed: String): Boolean = WRITING.containsMatchIn(typed.lowercase(Locale.ROOT).trim())

        /** "balas pesan ini: ...", "jawab ...": menyusun balasan untuk orang lain. */
        fun replies(typed: String): Boolean = REPLY.containsMatchIn(typed.lowercase(Locale.ROOT).trim())
        fun sends(low: String): Boolean = SEND.containsMatchIn(low)
        const val CANNOT_SEND = "Saya tidak bisa mengirim sendiri. Salin, lalu kirim lewat WhatsApp."
        private const val PLEASE = "(?:tolong |coba |bisa |bisakah |mohon |boleh |bantu saya |bantuin saya |bantu |bantuin |minta |saya mau |saya minta )*"

        /** "bisa minta tolong buatkan ...": "minta" di sini bukan yang diminta ke penerimanya. */
        private val POLITE = Regex("^$PLEASE")

        /** "kirim laporan ke atasan dong": disusunkan; yang mengirim tetap pengguna. */
        private val SEND = Regex("^$PLEASE(?:kirim|kirimkan|kirimin|laporkan|lapor|kabarkan|kabari)(?: \\S+){0,8} (?:ke|kepada|sama|buat|untuk) (?:pak |bapak )?(?:atasan|pengawas|bos|pimpinan|manager|manajer|foreman|supervisor)\\b")
        private const val REPLY_TO = "^$PLEASE(?:(?:buat|buatkan|bikin|bikinkan|susun|susunkan|tulis|tuliskan|carikan) )?(?:balas|balasan|jawab|jawaban|balaskan|jawabkan)(?: untuk| buat| dari| atas)?(?: pesan| chat| wa| pertanyaan)?"
        private val REPLY = Regex("$REPLY_TO\\b")

        /** "balas pesan ini ...", "balasan untuk: ...": sesudahnya barulah pesan orangnya. */
        private val THIS = Regex("$REPLY_TO(?:(?: orang| grup)?(?: ini| berikut)(?: ini)?|(?= ?[:\n]))")
        private const val WISH = "(?:tolong |coba |bisa |bisakah |mohon |boleh |bantu saya |bantuin saya |bantu |bantuin |minta |saya mau |saya minta )*"
        private val WRITING = Regex(
            "^$WISH(?:(?:rapikan|rapihkan|rapiin|benerin|betulkan|perbaiki|koreksi|ringkas|ringkaskan|persingkat|singkatkan|panjangkan|ubah|ganti)(?: \\S+){0,3} (?:kalimat|kata|kata-kata|tulisan|pesan|teks|bahasa|ejaan)\\b|" +
                "(?:contoh )?(?:kalimat|kata kata|kata-kata|pesan|ucapan|caption|balasan) (?:untuk|buat|ke|yang|minta|izin|nanya|tanya|menolak)\\b|" +
                "(?:rapikan|rapihkan|ringkas|ringkaskan|persingkat|terjemahkan|terjemahin|translate|artikan)\\b|(?:koreksi|betulkan|benerin|perbaiki|edit) ?:|(?:apa )?bahasa (?:inggris|indonesia|jawa|bugis|makassar|mandarin|cina)(?:nya)?\\b|" +
                "(?:buat|buatkan|buatin|bikin|bikinkan|bikinin|tulis|tuliskan|tulisin|susun|susunkan|karang|karangkan)(?: \\S+){0,4} (?:pesan|kalimat|ucapan|surat|caption|pengumuman|puisi|cerita|email|balasan|status|judul|teks|kata|pantun|pidato|sambutan|undangan|permintaan|izin|contoh|daftar|jadwal|checklist|rencana|agenda|menu|langkah|langkah-langkah|lamaran|proposal|notulen|slogan|motto|yel-yel)\\b)"
        )
        /** Yang dikabarkan keadaan unitnya; "buatkan pesan ke pengawas minta mekanik tambahan" meminta hal lain. */
        private val REPORTING = Regex("lapor|kondisi|keadaan|rekap|serah terima|\\bunit|\\bbd\\b|\\brfu\\b|shift ini|status|update")
        private val REQUESTING = Regex("\\b(?:minta|meminta|butuh|perlu|tambah|tambahan|pinjam|terima kasih|maaf)\\b")
        private val ASK = Regex("^$PLEASE(?:buat|buatkan|bikin|bikinkan|susun|susunkan|tulis|tuliskan|siapkan|karang|rangkai)\\b")
    }
}
