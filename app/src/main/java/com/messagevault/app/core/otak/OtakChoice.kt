package com.messagevault.app.core.otak

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdTokenKind
import com.messagevault.app.core.chat.ChatCauses
import com.messagevault.app.core.chat.ChatDraft
import com.messagevault.app.core.chat.ChatEngine
import com.messagevault.app.core.chat.ChatFacts
import com.messagevault.app.core.chat.ChatIntent
import com.messagevault.app.core.chat.ChatMemory
import com.messagevault.app.core.chat.ChatPending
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
    private const val LONG_TEXT = 900
    private const val CARE_TURNS = 6

    /** Jawaban yang tampil sesudah [written] selesai; lanjutannya ("lebih sopan", "kenapa begitu?") juga untuk modelnya. */
    fun answer(ask: OtakAsk, r: ChatReply, written: String): ChatReply = ChatReply(
        written, talk = true,
        chips = if (ask.writing) listOf(ChatEngine.COPY) else if (r.understood) emptyList() else r.chips.filter { ask.data.isNotBlank() || it == ChatEngine.TEACH_IT },
        memory = r.memory.copy(said = written, saidTalk = true, saidLines = emptyList(), written = true, draft = if (ask.writing) written else r.memory.draft, pending = null)
    )

    /**
     * "tadi kita bicara apa saja", "saya bilang apa tadi": dari percakapan yang sebenarnya. Modelnya sendiri akan menyebut contoh di petunjuknya sebagai
     * hal yang pernah dibicarakan.
     */
    fun recall(typed: String, r: ChatReply, turns: List<OtakTurn>): ChatReply? {
        if (r.action != null || r.settled || !RECALL.containsMatchIn(typed.lowercase(Locale.ROOT))) return null
        val said = turns.map { it.question.replace('\n', ' ').trim().let { q -> if (q.length > 90) q.take(90).trimEnd() + "…" else q } }.distinct()
        val text = when (said.size) {
            0 -> "Belum ada yang kita bahas dalam beberapa jam ini. Yang saya simpan untuk seterusnya hanya nama dan catatan yang Anda titipkan."
            1 -> "Baru satu: \"${said.single()}\"."
            else -> "Pesan Anda yang terakhir sebelum ini:\n" + said.joinToString("\n") { "- $it" }
        }
        return ChatReply(text, talk = true, memory = r.memory.copy(said = text, saidTalk = true, saidLines = emptyList(), pending = null, unclear = null, offered = emptyList()))
    }

    private val RECALL = Regex(
        "\\b(?:tadi|barusan|sebelumnya|dari tadi)\\b.{0,24}\\b(?:saya|aku|kita|kamu)\\b.{0,24}\\b(?:bilang|bicara|bicarakan|bahas|bahasnya|ngobrol|ngobrolin|omong|omongin|tanya|tanyakan|tulis|ngomong)\\b(?!.*\\b(?:unit|laporan|grup|mekanik|pengawas|atasan)\\b)|" +
            "\\b(?:saya|aku|kita|kamu)\\b (?:tadi |barusan )(?:sudah )?(?:bilang|bicara|bicarakan|bahas|ngobrol|omong|tanya|tulis|ngomong)(?:in|kan)? (?:apa|tentang apa|soal apa)\\b|\\b(?:apa|sebutkan)\\b.{0,20}\\b(?:kita|saya) (?:bicarakan|bahas|bilang|tanyakan|tulis) (?:tadi|barusan|sebelumnya)\\b|\\b(?:kita|saya) (?:bicara|bahas|bilang|tanya|ngobrol)(?:in|kan)? (?:apa|soal apa|tentang apa)\\b.{0,16}\\b(?:tadi|barusan|sebelumnya)\\b"
    )

    /** Pengguna menghentikannya sebelum ada satu kalimat pun: jawaban lama yang tidak jadi diganti ("saya belum yakin maksudnya") tidak dimunculkan. */
    fun stopped(r: ChatReply): ChatReply = ChatReply(STOPPED, talk = true, memory = r.memory.copy(said = STOPPED, saidTalk = true, saidLines = emptyList(), pending = null))

    private const val STOPPED = "Baik, saya berhenti."

    /** [r] = jawaban yang sudah ada untuk [typed]; [before] = ingatan sebelum pesan ini. Null = jawaban itu sudah cukup. */
    fun of(typed: String, r: ChatReply, before: ChatMemory, f: ChatFacts, turns: List<OtakTurn>): OtakAsk? {
        val low = typed.lowercase(Locale.ROOT).trim()
        // "rapikan: unit sudah dicek, menunggu part": yang dititipkan kalimatnya, walau isinya mirip laporan.
        // "bisa ganti bahasa ke inggris tidak" menanyakan aplikasinya; jawabannya sudah pasti.
        val asked = ChatDraft.asksWriting(typed) && !(r.talk && !r.loose && r.memory.draft == before.draft && CAN.containsMatchIn(low))
        val changes = before.draft != null && REWORK.containsMatchIn(low)
        // Pertanyaan balik yang menunggu ya atau tidak didahulukan, kecuali yang hanya meminta contoh pesan.
        val waiting = r.memory.pending.let { it != null && !asked && !(changes && it is ChatPending.Example) }
        if (r.action != null || r.settled || waiting || typed.length > MAX_TEXT || typed.none(Char::isLetter)) return null
        // Sesudah pesan yang mengkhawatirkan, jawabannya tidak diserahkan ke model.
        if (r.memory.turn - r.memory.careTurn < CARE_TURNS) return null
        val text = ChatWords.read(typed, f.prefixes)
        val units = text.tokens.filter { it.kind == BdTokenKind.UNIT }.mapNotNull { BdFilter.unitCodeOf(it.text, f.prefixes) }.distinct()
        val data = units.isNotEmpty() || text.words.any { it in DATA } || THIS_SHIFT.containsMatchIn(low)
        // Yang disusun dari laporan dipakai; kalimat umum yang sudah disiapkan boleh diganti dengan yang lebih sesuai.
        val drafted = r.memory.draft != null && r.memory.draft != before.draft && !r.loose
        val rework = changes && !drafted
        val writing = !drafted && (asked || rework)
        val certain = r.talk && !r.loose || r.lines.isNotEmpty()
        // "contohnya apa", "kenapa begitu", "lanjutkan": melanjutkan tulisan model yang tadi, walau kalimatnya mirip topik lain.
        val onward = before.written && ONWARD.containsMatchIn(low)
        val follow = onward || before.written && !certain && units.isEmpty() && text.words.count { it != "?" } <= FOLLOW_WORDS && (r.memory.intent == null || r.memory.intent == before.intent)
        // "apa itu turbo" lalu "kalau rusak gejalanya apa": yang ditanyakan masih istilah atau penyebab yang tadi.
        val deeper = before.intent in EXPLAINED && units.isEmpty() && DEEPER.containsMatchIn(low) && !UNITS.containsMatchIn(low) && r.memory.intent !in EXPLAINED
        if (!(writing || !r.understood || r.loose || follow || deeper)) return null
        // Tidak dimengerti karena pesannya menempelkan sesuatu yang berbentuk laporan: itu urusan penyaring.
        val advice = ADVICE.containsMatchIn(low)
        // "DT 907 kenapa?" lalu "penyebabnya apa ya, boleh dijalankan lagi tidak": masih tentang unit itu.
        val about = units.ifEmpty { if (!writing && !onward && r.memory.intent == ChatIntent.UNIT) before.units.takeIf { ABOUT_UNIT.containsMatchIn(low) }.orEmpty() else emptyList() }
        val facts = when {
            // Yang dirapikan atau diterjemahkan hanya kalimatnya; isi laporan malah ikut tertulis di sana.
            writing && (units.isEmpty() || rework || REWRITE.containsMatchIn(low)) -> ""
            // Cerita ("saya dituduh salah catat jam") tidak perlu daftar unit; pertanyaan dan permintaan saran perlu.
            about.isNotEmpty() || data && !deeper && !onward && (text.question || advice || low.split(' ').any { it in ASKS }) -> OtakFacts.full(f, about)
            else -> ""
        }
        val app = !writing && units.isEmpty() && APP.containsMatchIn(low)
        val near = if (app || writing || onward || about.isNotEmpty() || follow && text.words.size <= SHORT) emptyList() else OtakNotes.find(text).filter { it.score >= OtakNotes.NEAR }.let { list -> list.filter { it.score >= list.first().score * 0.8 } }.map { it.text }
        // Penjelasan istilah atau penyebab yang sudah ada tetap menjadi dasarnya, walau pertanyaannya agak lain.
        val cause = about.firstNotNullOfOrNull { u -> f.episodes.firstOrNull { it.unit == u }?.problem }?.let { ChatCauses.find(ChatWords.read(it, f.prefixes).plain) }
        // "kamu ingat adik saya tidak", "saya orangnya seperti apa": yang diketahui hanya nama dan catatan yang dititipkan.
        val him = if (writing || !ABOUT_HIM.containsMatchIn(low)) null else listOfNotNull(
            f.me.name?.let { "Namanya $it." }, f.me.notes.takeIf { it.isNotEmpty() }?.joinToString("; ", "Catatan yang dia titipkan: ", ".") { it.text },
            "Selain itu dan pesan-pesannya di atas, kamu belum tahu apa pun tentang dia, sifatnya, atau keluarganya. Katakan terus terang, lalu tanyakan."
        ).joinToString(" ")
        val notes = near + listOfNotNull(OtakNotes.app.takeIf { app }, him, cause) + listOfNotNull(r.text.takeIf { !writing && r.understood && r.memory.intent in EXPLAINED && r.lines.isEmpty() && it.length in 40..600 })
        val shift = f.episodes.filter { !it.open }
        val open = f.open.map { it.unit }
        return OtakAsk(
            message = translate(OtakWords.full(typed.trim())).let { if (rework && !asked) "ubah tulisan ini, $it: \"${before.draft.orEmpty().take(LONG_TEXT)}\"" else it },
            data = facts,
            notes = notes,
            history = if (writing || typed.length > LONG_TEXT) emptyList() else turns.takeLast(if (follow) 3 else 2).map { OtakTurn(it.question.take(300), it.answer.take(400)) },
            writing = writing,
            listing = writing && !rework && LISTING.containsMatchIn(low),
            faithful = writing && (rework || REWRITE.containsMatchIn(low)),
            // Salamnya hanya untuk pesan yang baru; tulisan yang diubah mengikuti aslinya.
            time = if (rework || REWRITE.containsMatchIn(low)) null else when (java.time.Instant.ofEpochMilli(f.now).atZone(f.zone).hour) {
                in 4..10 -> "pagi"
                in 11..14 -> "siang"
                in 15..17 -> "sore"
                else -> "malam"
            },
            open = open.map(::plain).toSet(),
            closed = shift.map { it.unit }.filter { it !in open }.map(::plain).toSet()
        )
    }

    private val EXPLAINED = setOf(ChatIntent.ISTILAH, ChatIntent.PENYEBAB)
    private val DEEPER = Regex("\\b(?:kalau|gejala|penyebab|fungsi|gunanya|cara|beda|bedanya|contoh|terus|lalu|akibat|bahaya|kenapa|ciri|letak|berapa lama)\\w*")
    private val UNITS = Regex("\\b(?:unit|laporan|bd|rfu|shift|mekanik|dt|exa|dozer|grader)\\b")

    private val CAN = Regex("^(?:apa(?:kah)? )?(?:bisa|boleh|ada)\\b.*\\b(?:tidak|tdk|gak|ga|nggak|enggak|kah)\\W*$")

    private val ABOUT_HIM = Regex(
        "\\b(?:kamu|anda|asisten)\\b.*\\b(?:tahu|tau|kenal|ingat|inget)\\b.*\\b(?:saya|aku|adik|kakak|istri|suami|anak|keluarga|ibu|bapak saya|pacar)\\b|\\b(?:saya|aku)\\b(?: ini| itu)? (?:orangnya|orang (?:yang )?(?:seperti|bagaimana|gimana|macam))|\\b(?:sifat|kepribadian|karakter) (?:saya|aku)\\b"
    )

    /** Pertanyaan tentang aplikasi ini sendiri; "aplikasi edit video yang bagus" bukan. */
    private val APP = Regex("\\b(?:aplikasi (?:ini|kamu|kita|saya)|aplikasinya|messagevault|fitur(?:nya)?|tombol(?:nya)?|halaman (?:ini|laporan|pesan|asisten|beranda|lainnya)|menu (?:laporan|asisten|lainnya|pembaca))\\b|\\baplikasi(?: (?:bisa|minta|baca|membaca|sudah|tidak|gak|kok|jadi|sering)\\b.*)?\\W*$")

    /** Panjang jawaban paling banyak, dalam token. */
    fun limit(ask: OtakAsk): Int = if (ask.writing) 420 else if (EXPLAIN.containsMatchIn(ask.message.lowercase(Locale.ROOT)) || ask.message.startsWith("lanjut", ignoreCase = true)) 320 else 190

    /** Yang berdasar catatan atau laporan ditulis setia pada isinya; obrolan boleh lebih luwes. */
    fun heat(ask: OtakAsk): Float = if (ask.notes.isNotEmpty() || ask.data.isNotBlank()) 0.3f else if (ask.writing) 0.45f else 0.6f

    private fun plain(unit: String) = unit.replace('-', ' ')

    /** "apa bahasa inggrisnya kampas rem habis" → permintaan terjemahan yang jelas. */
    private fun translate(s: String): String = TRANSLATE.find(s)?.let { m -> "terjemahkan ke bahasa ${m.groupValues[1]} yang wajar, semua katanya: ${s.removeRange(m.range).trim(' ', '?', ':', ',').ifEmpty { return s }}" } ?: s

    private const val FOLLOW_WORDS = 14
    private const val SHORT = 5
    private val ONWARD = Regex(
        "^(?:(?:coba|tolong|terus|lalu|oke|iya|ya) )*(?:(?:beri |kasih )?contoh(?:nya)?(?: (?:apa|dong|gimana|seperti apa))*|maksud(?:nya)?(?: (?:apa|gimana|bagaimana))*|jelaskan lagi|lanjut(?:kan)?(?: (?:dong|ceritanya|lagi))*|terus(?: (?:gimana|apa|bagaimana))?|lalu(?: (?:gimana|apa))?|" +
            "(?:kenapa|kok) (?:bisa )?(?:begitu|gitu|bisa)|misalnya(?: apa)?|(?:lebih )?(?:detail|rinci|jelas)(?:nya)?(?: (?:lagi|dong))*|apa lagi|selain itu(?: apa)?|artinya(?: apa)?|aman (?:tidak|gak|kah)|yakin)\\W*$"
    )
    private val ABOUT_UNIT = Regex("\\b(?:penyebab\\w*|sebab\\w*|boleh|aman|dijalankan|dipakai|dihidupkan|dicek|diperiksa|diapakan|solusi\\w*|masalah\\w*|kerusakan\\w*|parah|bahaya|berapa lama|kapan|selesai|diperbaiki|unitnya|unit itu|itu|harus)\\b")
    private val DATA = setOf("unit", "laporan", "bd", "rfu", "ready", "mekanik", "rekap", "breakdown", "hm", "salin", "part")

    /** "shift ini gimana" tentang laporannya; "lebih enak shift malam atau siang" bukan. */
    private val THIS_SHIFT = Regex("\\bshift (?:ini|tadi|kemarin|sebelumnya|malam ini|malam tadi|semalam)\\b")
    private const val PLEASE = "(?:tolong |coba |bisa |bisakah |mohon |boleh |bantu saya |bantuin saya |bantu |bantuin |minta |saya mau |saya minta )*"
    private val LISTING = Regex("^$PLEASE(?:buat|buatkan|buatin|bikin|bikinkan|bikinin|tulis|tuliskan|susun|susunkan)(?: \\S+){0,3} (?:daftar|jadwal|checklist|langkah|langkah-langkah|rencana|agenda|menu)\\b")

    /** Mengubah kalimat yang diberikan, bukan mengarang yang baru. */
    private val REWRITE = Regex("^$PLEASE(?:rapikan|rapihkan|rapiin|benerin|betulkan|perbaiki|koreksi|ringkas|ringkaskan|persingkat|singkatkan|panjangkan|ubah|ganti|terjemahkan|terjemahin|translate|artikan|(?:apa )?bahasa )")

    /** "lebih sopan", "yang lebih singkat dong": membenahi tulisan yang baru saja disusun. */
    private val REWORK = Regex("\\b(?:lebih|kurang|terlalu|jangan|ganti|ubah|ulangi|tambah|tambahkan|hapus|tanpa|versi|gaya|bahasa|buat yang|yang lain)\\b")
    private val ADVICE = Regex("\\b(?:menurut|sebaiknya|harusnya|saran|gimana|bagaimana|mending|kira-kira|kenapa|apa yang|mana yang|prioritas|didahulukan|bantu|pendapat|evaluasi|analisa|analisis|simpulkan)\\b")
    private val TRANSLATE = Regex("(?:apa )?(?:ya )?bahasa (inggris|indonesia|jawa|bugis|makassar|mandarin|arab|jepang|korea)nya(?: dari| untuk| itu| apa| ya)*", RegexOption.IGNORE_CASE)
    private val ASKS = setOf("apa", "berapa", "mana", "kapan", "siapa", "kenapa", "mengapa", "gimana", "bagaimana", "adakah", "apakah")
    private val EXPLAIN = Regex("\\b(?:jelaskan|jelasin|terangkan|kenapa|mengapa|bagaimana|gimana|cara|langkah|apa itu|apa bedanya|bedanya|perbedaan|ceritakan|uraikan|sebutkan|contoh)\\b")
}
