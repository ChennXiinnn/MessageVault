package com.messagevault.app.core.otak

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdTokenKind
import com.messagevault.app.core.chat.ChatFacts
import com.messagevault.app.core.chat.ChatMemory
import com.messagevault.app.core.chat.ChatReply
import com.messagevault.app.core.chat.ChatText
import com.messagevault.app.core.chat.ChatWords
import java.util.Locale

/**
 * Memutuskan pesan mana yang dijawab model bahasa bawaan, dan fakta apa yang diperlihatkan kepadanya. Pertanyaan tentang isi laporan tetap dijawab
 * dengan hitungan pasti; modelnya untuk obrolan bebas, pertanyaan umum, dan menulis kalimat.
 */
object OtakChoice {
    private const val MAX_TEXT = 2_000
    private const val CARE_TURNS = 6

    /** [r] = jawaban yang sudah ada untuk [typed]; [before] = ingatan sebelum pesan ini. Null = jawaban itu sudah cukup. */
    fun of(typed: String, r: ChatReply, before: ChatMemory, f: ChatFacts, turns: List<OtakTurn>): OtakAsk? {
        if (r.action != null || r.memory.pending != null || typed.length > MAX_TEXT || typed.none(Char::isLetter)) return null
        // Sesudah pesan yang mengkhawatirkan, jawabannya tidak diserahkan ke model.
        if (r.memory.turn - r.memory.careTurn < CARE_TURNS) return null
        val low = typed.lowercase(Locale.ROOT).trim()
        val text = ChatWords.read(typed, f.prefixes)
        val units = text.tokens.filter { it.kind == BdTokenKind.UNIT }.mapNotNull { BdFilter.unitCodeOf(it.text, f.prefixes) }.distinct()
        val data = units.isNotEmpty() || text.words.any { it in DATA }
        // Yang disusun dari laporan dipakai; kalimat umum yang sudah disiapkan boleh diganti dengan yang lebih sesuai.
        val drafted = r.memory.draft != null && r.memory.draft != before.draft && !r.loose
        val rework = before.draft != null && REWORK.containsMatchIn(low) && !drafted
        val writing = !drafted && (WRITE.containsMatchIn(low) || rework)
        val certain = r.talk && !r.loose || r.lines.isNotEmpty()
        val follow = before.written && !certain && units.isEmpty() && text.words.count { it != "?" } <= FOLLOW_WORDS && (r.memory.intent == null || r.memory.intent == before.intent)
        if (!(writing || !r.understood || r.loose || follow)) return null
        // Tidak dimengerti karena pesannya menempelkan sesuatu yang berbentuk laporan: itu urusan penyaring.
        val advice = ADVICE.containsMatchIn(low)
        val facts = when {
            writing && units.isEmpty() -> ""
            // Cerita ("saya dituduh salah catat jam") tidak perlu daftar unit; pertanyaan dan permintaan saran perlu.
            units.isNotEmpty() || data && (text.question || advice || low.split(' ').any { it in ASKS }) -> OtakFacts.full(f, units)
            else -> ""
        }
        val notes = if (writing) emptyList() else OtakNotes.find(text).filter { it.score >= OtakNotes.NEAR }.let { list -> list.filter { it.score >= list.first().score * 0.8 } }.map { it.text }
        val shift = f.episodes.filter { !it.open }
        val open = f.open.map { it.unit }
        return OtakAsk(
            message = translate(OtakWords.full(typed.trim())),
            data = facts,
            notes = notes,
            history = if (writing && !rework) emptyList() else turns.takeLast(if (follow || rework) 3 else 2).map { OtakTurn(it.question.take(300), it.answer.take(400)) },
            writing = writing,
            time = when (java.time.Instant.ofEpochMilli(f.now).atZone(f.zone).hour) {
                in 4..10 -> "pagi"
                in 11..14 -> "siang"
                in 15..17 -> "sore"
                else -> "malam"
            },
            open = open.map(::plain).toSet(),
            closed = shift.map { it.unit }.filter { it !in open }.map(::plain).toSet()
        )
    }

    /** Panjang jawaban paling banyak, dalam token. */
    fun limit(ask: OtakAsk): Int = if (ask.writing) 420 else if (EXPLAIN.containsMatchIn(ask.message.lowercase(Locale.ROOT))) 320 else 190

    /** Yang berdasar catatan atau laporan ditulis setia pada isinya; obrolan boleh lebih luwes. */
    fun heat(ask: OtakAsk): Float = if (ask.notes.isNotEmpty() || ask.data.isNotBlank()) 0.3f else if (ask.writing) 0.45f else 0.6f

    private fun plain(unit: String) = unit.replace('-', ' ')

    /** "apa bahasa inggrisnya kampas rem habis" → permintaan terjemahan yang jelas. */
    private fun translate(s: String): String = TRANSLATE.find(s)?.let { m -> "terjemahkan ke bahasa ${m.groupValues[1]} yang wajar, semua katanya: ${s.removeRange(m.range).trim(' ', '?', ':', ',').ifEmpty { return s }}" } ?: s

    private const val FOLLOW_WORDS = 14
    private val DATA = setOf("unit", "laporan", "bd", "rfu", "ready", "mekanik", "shift", "rekap", "breakdown", "hm", "salin", "part")
    private const val PLEASE = "(?:tolong |coba |bisa |bisakah |mohon |boleh |bantu |minta |saya mau |saya minta )*"
    private val WRITE = Regex(
        "^$PLEASE(?:(?:rapikan|rapihkan|rapiin|benerin|betulkan|perbaiki|koreksi|ringkas|ringkaskan|persingkat|singkatkan|panjangkan|ubah|ganti)(?: \\S+){0,3} (?:kalimat|kata|kata-kata|tulisan|pesan|teks|bahasa|ejaan)\\b|" +
            "(?:rapikan|rapihkan|ringkas|ringkaskan|persingkat|terjemahkan|terjemahin|translate|artikan)\\b|(?:apa )?bahasa (?:inggris|indonesia|jawa|bugis|makassar|mandarin|cina)(?:nya)?\\b|" +
            "(?:buat|buatkan|buatin|bikin|bikinkan|bikinin|tulis|tuliskan|tulisin|susun|susunkan|karang|karangkan)(?: \\S+){0,4} (?:pesan|kalimat|ucapan|surat|caption|pengumuman|puisi|cerita|email|balasan|status|judul|teks|kata|pantun|pidato|sambutan|undangan|permintaan|izin|contoh|daftar|jadwal)\\b)"
    )

    /** "lebih sopan", "yang lebih singkat dong": membenahi tulisan yang baru saja disusun. */
    private val REWORK = Regex("\\b(?:lebih|kurang|terlalu|jangan|ganti|ubah|ulangi|tambah|tambahkan|hapus|tanpa|versi|gaya|bahasa|buat yang|yang lain)\\b")
    private val ADVICE = Regex("\\b(?:menurut|sebaiknya|harusnya|saran|gimana|bagaimana|mending|kira-kira|kenapa|apa yang|mana yang|prioritas|didahulukan|bantu|pendapat|evaluasi|analisa|analisis|simpulkan)\\b")
    private val TRANSLATE = Regex("(?:apa )?(?:ya )?bahasa (inggris|indonesia|jawa|bugis|makassar|mandarin|arab|jepang|korea)nya(?: dari| untuk| itu| apa| ya)*", RegexOption.IGNORE_CASE)
    private val ASKS = setOf("apa", "berapa", "mana", "kapan", "siapa", "kenapa", "mengapa", "gimana", "bagaimana", "adakah", "apakah")
    private val EXPLAIN = Regex("\\b(?:jelaskan|jelasin|terangkan|kenapa|mengapa|bagaimana|gimana|cara|langkah|apa itu|apa bedanya|bedanya|perbedaan|ceritakan|uraikan|sebutkan|contoh)\\b")
}
