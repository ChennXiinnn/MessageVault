package com.messagevault.app.core.chat

import com.messagevault.app.core.ParsedChatMessage
import com.messagevault.app.core.WhatsAppCopyParser
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdLexicon
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdTokenKind
import com.messagevault.app.core.bd.BdUnitSense
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.otak.OtakNotes

/** Kalimat yang maksudnya pernah dipilihkan pengguna; kalimat yang mirip langsung dimengerti. */
class ChatPhrases(items: List<Pair<String, ChatIntent>> = emptyList()) {
    private class Known(val bag: Set<String>, val intent: ChatIntent)

    private val known = items.map { (text, intent) -> Known(bag(ChatWords.read(text)), intent) }.filter { it.bag.isNotEmpty() }
    val size: Int get() = known.size

    fun find(text: ChatText): ChatIntent? {
        val b = bag(text)
        if (b.isEmpty()) return null
        return known.map { it to 2.0 * it.bag.count { w -> w in b } / (it.bag.size + b.size) }.filter { it.second >= 0.8 }.maxByOrNull { it.second }?.first?.intent
    }

    private fun bag(t: ChatText): Set<String> = t.words.filter { it != "?" && it != "#nl" && it !in LIGHT }.toSet()

    private companion object {
        val LIGHT = setOf("dong", "iya", "pak", "sih", "nih", "tuh", "deh", "bos", "tolong", "coba", "saya", "halo", "asisten", "kah", "nya", "ini", "itu")
    }
}

/**
 * Percakapan dengan asisten: mengenali maksud kalimat bebas, mengingat apa yang sedang dibahas, dan menjawab dari laporan yang tersimpan.
 * Seluruhnya di HP. Yang tidak dimengerti ditanyakan balik dengan pilihan, lalu pilihannya diingat untuk lain kali.
 */
class ChatEngine(private val phrases: ChatPhrases = ChatPhrases(), private val judge: (String) -> ChatJudged) {

    fun reply(input: String, memory: ChatMemory, f: ChatFacts): ChatReply {
        val typed = input.trim()
        val r = withSheet(typed, respond(typed, memory.copy(turn = memory.turn + 1, before = memory.asked, asked = typed, written = false), f), f)
        return if (r.text.isEmpty()) r else r.copy(memory = r.memory.copy(said = r.text, saidLines = r.lines, saidTalk = r.talk))
    }

    /** "DT 903 sudah ready belum?" dijawab dari laporan grup; bila sheetnya berkata lain, itu disebut juga, bukan ditunggu ditanyakan. */
    private fun withSheet(typed: String, r: ChatReply, f: ChatFacts): ChatReply {
        if (f.sheet == null || r.text.isEmpty() || r.action != null || r.talk || !r.understood || r.memory.pending != null || r.chips.any { it.startsWith(ChatSheet.OPEN) }) return r
        val unit = ChatQuery.of(ChatWords.read(typed, f.prefixes), f).units.singleOrNull() ?: return r
        // Jawaban status sudah menyebut barisnya dan apa yang masih kurang.
        if (f.board?.of(unit)?.case != null && (" sheet" in r.text || "UPDATE UNIT" in r.text)) return r.copy(chips = (listOf("${ChatSheet.OPEN} $unit") + r.chips).take(3))
        val aside = ChatSheet.aside(unit, f) ?: return r
        return r.copy(after = listOfNotNull(r.after, aside).joinToString(" "), chips = (listOf("${ChatSheet.OPEN} $unit") + r.chips).take(3))
    }

    private fun respond(typed: String, m: ChatMemory, f: ChatFacts): ChatReply {
        // "kirimkan data unit BD ke saya" meminta ditampilkan di sini, bukan dikirim lewat WhatsApp.
        SHOW_ME.find(typed.lowercase())?.let { g -> return respond("tampilkan daftar " + typed.substring(g.range.last + 1).replace(TO_ME, "").trim(), m, f) }
        val text = ChatWords.read(typed, f.prefixes)
        val talk = ChatTalk(f, m)
        if (ChatTalk.DISTRESS.containsMatchIn(text.plain) || ChatTalk.DISTRESS.containsMatchIn(typed.lowercase())) return talk.distress().let { it.copy(memory = it.memory.copy(careTurn = it.memory.turn)) }
        if (text.words.none { it != "?" && it != ":" }) return EMOJI.firstOrNull { (signs, _) -> signs.any { it in typed } }?.let { ChatBank.topic(it.second) }?.let { ChatCompanion(f, m, talk).answer(it).copy(talk = true) }
            ?: ChatReply("Tulis saja pertanyaannya, atau tempel pesan grup di sini.", memory = m, understood = false)
        // Yang ditempel saat diminta contoh adalah contohnya, bukan laporan yang harus dimasukkan.
        (m.pending as? ChatPending.Example)?.let { p -> copied(typed, f).takeIf { it.isNotEmpty() }?.let { list -> return ChatReply("", action = ChatAction.Teach(list.map { it.body }, p.report), memory = m.copy(pending = null, message = null)) } }
        pasted(typed, m, f)?.let { return it }
        m.pending?.let { p -> answerPending(p, typed, text, m.copy(pending = null), f)?.let { return it } }
        if (typed.equals(TEACH_IT, ignoreCase = true)) (m.unclear ?: m.before)?.let { question ->
            return ChatReply("Kalau Anda tulis \"${question.take(120)}\", saya sebaiknya jawab apa?", chips = listOf("Batal"), memory = m.copy(unclear = null, offered = emptyList(), pending = ChatPending.Reply(question)))
        }
        // Pilihan yang tadi ditawarkan: dijawab, dan kalimat aslinya diingat.
        if (m.unclear != null) m.offered.firstOrNull { it.ask.equals(typed, ignoreCase = true) }?.let { chosen ->
            val r = act(chosen, ChatQuery.of(text, f), m.copy(unclear = null, offered = emptyList()), f, talk)
            return r.copy(action = r.action ?: ChatAction.Phrase(m.unclear, chosen))
        }
        val clean = m.copy(pending = null, unclear = null, offered = emptyList())
        PAGES[typed.lowercase().trimEnd('.', '?', '!').removePrefix("tolong ")]?.let { page ->
            // Sesudah tersambung ke website, Cek laporan berisi keadaan semua unit; pesan grupnya satu bagian di dalamnya.
            val all = page == ChatAction.Page.REPORTS && f.sheet != null && "pesan" !in typed.lowercase()
            return ChatReply("Saya buka halamannya.", action = ChatAction.Open(if (all) ChatAction.Page.SHEET else page), memory = clean)
        }
        ChatSheet.OPEN_UNIT.matchEntire(typed.lowercase().trim())?.let { return ChatReply("Saya buka halamannya.", action = ChatAction.Open(ChatAction.Page.SHEET, it.groupValues[1].uppercase()), memory = clean) }
        if (m.draft != null && (typed.equals(ChatDraft.COPY, ignoreCase = true) || text.matches(COPY_IT))) return ChatReply("Sudah disalin, tinggal ditempel di WhatsApp.", action = ChatAction.CopyText(m.draft), memory = clean)
        teachReply(typed, clean, f)?.let { return it }
        remember(typed, text, clean, f)?.let { return it }
        // Balasan yang diajarkan pengguna selalu didahulukan, kecuali untuk pertanyaan tentang unit: itu dijawab dari laporannya.
        if (text.tokens.none { it.kind == BdTokenKind.UNIT }) f.taught.find(text)?.let { return ChatReply(it, memory = clean) }
        val asked = ChatQuery.of(text, f)
        ChatEdit(f, typed, text, clean).answer()?.let { return it }
        // "apa yang belum diinput?", "DT 901 di sheet sudah RFU belum?"
        if (!ChatDraft.replies(typed)) ChatSheet(f, typed, asked, clean).answer()?.let { return it }
        // "unit BD 2x hari ini", "laporkan BD di atas 2 jam ke pengawas"; pesan orang yang minta dibalaskan tetap dibalas.
        if (!ChatDraft.replies(typed)) ChatAnswers(f, asked, clean).daily(typed)?.let { return it }
        ChatDraft(f, typed, text, asked, clean).answer()?.let { return it }
        delete(text, asked, clean, f)?.let { return it }
        // Kalimat yang praktis sama dengan salah satu contohnya, atau lanjutan topik yang baru saja dijawab.
        val hit = if (asked.units.isEmpty()) ChatBank.find(text, clean.topic.takeIf { clean.turn - clean.topicTurn <= 1 }) else null
        if (hit != null && (hit.topic.parent != null || hit.score >= ChatBank.STRONG)) return bank(hit, clean, f, talk)
        // "low power dicek apanya dulu?", "apa bedanya turbo dan supercharger?": jawabannya sudah ada di catatan.
        val note = if (asked.units.isEmpty() && asked.range == null) OtakNotes.find(text, 1).firstOrNull() else null
        if (note != null && note.score >= OtakNotes.STRONG) return ChatReply(note.text, memory = clean.copy(written = true))
        // "teman saya kecelakaan, kakinya terjepit": langkah daruratnya sudah disiapkan dan selalu didahulukan.
        if (asked.units.isEmpty() && EMERGENCY.containsMatchIn(typed.lowercase())) ChatBank.topic("kecelakaan")?.let { return bank(ChatBank.Hit(it, 1.0), clean, f, talk).copy(settled = true) }
        // "kamu ini pintar tidak sih", "jelaskan apa saja yang sudah kamu pelajari dari saya": dihitung dari pelajarannya, tidak pernah dikarang.
        if (asked.units.isEmpty() && LEARNED.containsMatchIn(typed.lowercase())) return talk.smart(text).let { it.copy(chips = listOf("Yang sudah dipelajari") + it.chips.take(2)) }
        // "unit nunggu operator dihitung BD tidak ya": menanyakan aturannya, bukan daftar unitnya.
        if (asked.units.isEmpty() && IS_BD.containsMatchIn(typed.lowercase())) OtakNotes.topics.first { it.name == "termasuk-bd" }.let { return ChatReply(it.replies.single(), memory = clean.copy(written = true)) }
        (ChatMath.nextService(typed) ?: if (asked.units.isEmpty()) ChatMath.hours(typed) else null)?.let { return ChatReply(it, memory = clean) }
        ChatUnits(f, typed, asked, clean).answer()?.let { return it }
        followUp(typed, text, clean, f, talk)?.let { return it }
        ChatMath.answer(typed)?.let { a -> if (ChatBrain.guess(text)?.let { it[ChatIntent.HITUNG] > 0.2f } != false) return ChatReply(a, memory = clean) }
        if (text.words.count { it != "?" } <= 4 && text.matches(DOUBTED)) return talk.source(clean)
        if (text.words.count { it != "?" } <= 3 && text.matches(MORE_ASK)) return talk.ask()
        if (text.words.count { it != "?" } <= 5 && text.matches(TIRED) && text.tokens.none { it.kind == BdTokenKind.UNIT }) return talk.mood(text)
        // "RFU itu apa?", "apa itu midlife", "arti DT": pasti menanyakan artinya bila istilahnya dikenal.
        if (text.matches(MEANING) && ChatTerms.find(typed).isNotEmpty()) return act(ChatIntent.ISTILAH, ChatQuery.of(text, f), clean, f, talk)
        // "unit dt", "exa": hanya jenisnya yang disebut, jadi diceritakan keadaan jenis itu.
        ChatQuery.of(text, f).takeIf { it.onlyType }?.let { return act(ChatIntent.SEMUA, it, clean, f, talk) }
        // Tidak ada satu pun kata yang dikenal: dikatakan terus terang, bukan ditebak.
        if (text.words.none { w -> w.startsWith("#") || w != "?" && (ChatWords.known(w) || w in f.names || f.sure.any { w in f.body(it) }) } && f.knowledge?.name(typed)?.person == null) return ChatReply(
            "Saya tidak mengenali \"${typed.take(40)}\". Coba tulis dengan kata lain.", chips = listOf("Kamu bisa apa saja?", "Unit apa yang masih BD?"), memory = clean, understood = false
        )
        // "siapa udin?": namanya ada di man power atau di laporan.
        named(typed, f)?.let { return act(ChatIntent.ORANG, ChatQuery.of(text, f, personHint = true).let { q -> ChatQuery(q.text, emptyList(), q.ranges, q.rest, null, emptyList(), it, null) }, clean, f, talk) }
        phrases.find(text)?.let { return act(it, ChatQuery.of(text, f, personHint = it == ChatIntent.ORANG), clean, f, talk) }
        // "apakah yang saya ajari akan hilang kalau aplikasinya dibagikan atau di-update?", sepanjang apa pun kalimatnya.
        if (TAUGHT.containsMatchIn(typed) && LOST.containsMatchIn(typed) && !SELF.containsMatchIn(typed)) return talk.kept()
        // "unit mana yang harus saya perhatikan?": yang belum RFU, paling lama dulu.
        val q = asked
        // "laporan DT 901 sudah lengkap belum?"
        if (q.units.isNotEmpty() && text.has("lengkap") && !text.has("salin")) return act(ChatIntent.BELUM_LENGKAP, q, clean, f, talk)
        // "unit mana yang belum pernah service", "service terakhir kapan": bukan tentang unit yang masih BD.
        if (q.units.isEmpty() && q.category == BdCategory.SERVICE && text.has("belum", "tidak", "terakhir") && !text.has("salin", "lengkap", "selesai", "perlu", "masuk")) return act(ChatIntent.TERLAMA, q, clean, f, talk)
        if (q.units.isEmpty() && HOW_MANY.containsMatchIn(typed.lowercase())) return act(ChatIntent.SERING_ORANG, q, clean, f, talk)
        if (q.units.isEmpty() && text.matches(URGENT) && text.has("unit", "apa", "mana", "alat") && !YOU.containsMatchIn(typed.lowercase()) && ':' !in typed) return act(ChatIntent.MASIH_BD, q, clean, f, talk)
        val guess = ChatBrain.guess(if (q.types.isEmpty()) text else ChatWords.read(q.general(typed), f.prefixes)) ?: return talk.outside()
        return decide(guess, text, clean, f, talk, hit, note)
    }

    /** Dijawab dengan pengetahuan membalas. */
    private fun bank(hit: ChatBank.Hit, m: ChatMemory, f: ChatFacts, talk: ChatTalk): ChatReply {
        val topic = hit.topic
        if (topic.live == ChatBank.Live.KELUHAN) return complaint(m, f)
        // Pernah dititipkan lewat "ingat: ...": yang ditunjukkan catatannya, bukan "belum pernah".
        if (topic.name == "keluarga-anda" && f.me.notes.isNotEmpty()) ChatBank.topic("ingat-apa")?.let { return ChatCompanion(f, m, talk).answer(it) }
        val exact = topic.parent != null || hit.score >= ChatBank.STRONG || hit.score >= ChatBank.LIKELY && (topic.name in AS_IS || topic.name.startsWith("cara-")) || topic.live != null && hit.score >= (if (topic.live in ABOUT_ME) ChatBank.LIKELY else 0.75)
        return ChatCompanion(f, m, talk).answer(topic).copy(talk = topic.live == null, loose = !exact)
    }

    // ------------------------------------------------------------------ diajari menjawab, dan mengenal pengguna

    /** "kalau saya tulis oke gas jawab siap komandan", "harusnya jawab ...". */
    private fun teachReply(typed: String, m: ChatMemory, f: ChatFacts): ChatReply? {
        val (question, answer) = ChatTeach.rule(typed) ?: return null
        val q = question ?: m.before ?: return ChatReply("Untuk pesan yang mana? Tulis lengkap, misalnya: kalau saya tulis \"oke gas\" jawab \"siap komandan\".", memory = m)
        return taughtReply(q, answer, m, f)
    }

    private fun taughtReply(question: String, answer: String, m: ChatMemory, f: ChatFacts): ChatReply {
        if (ChatWords.read(question, f.prefixes).tokens.any { it.kind == BdTokenKind.UNIT }) return ChatReply(
            "Pertanyaan tentang unit saya jawab dari laporannya, supaya tidak pernah basi. Kalau isi laporannya yang salah, betulkan laporannya, misalnya \"problem DT 901 harusnya rem blong\".", memory = m
        )
        return ChatReply("", action = ChatAction.TeachReply(question.take(200), answer.take(500)), memory = m)
    }

    private fun remember(typed: String, text: ChatText, m: ChatMemory, f: ChatFacts): ChatReply? {
        if (typed.trimEnd().endsWith("?")) return null
        ChatTeach.yourName(typed)?.let { return ChatReply("", action = ChatAction.Remember(f.me.copy(bot = it), "Mulai sekarang nama saya $it."), memory = m) }
        ChatTeach.myName(typed)?.let { return greeted(it, m, f) }
        if (f.me.notes.isNotEmpty() && text.matches(FORGET_NOTES)) return ChatReply("", action = ChatAction.Remember(f.me.copy(notes = emptyList()), "Catatannya sudah saya hapus."), memory = m)
        val note = ChatTeach.note(typed) ?: return null
        // "catat DT 912 BD rem blong jam 14.00" adalah laporan, "ingat ini bukan laporan" adalah pelajaran, dan jam berarti minta alarm.
        val inside = ChatWords.read(note, f.prefixes)
        if (inside.tokens.any { it.kind == BdTokenKind.UNIT } || inside.has("laporan") || text.words.first() == "ingatkan" || Regex("^(?:tolong |coba )?ingatkan", RegexOption.IGNORE_CASE).containsMatchIn(typed)) return null
        return ChatReply("", action = ChatAction.Remember(f.me.copy(notes = (f.me.notes + ChatNote(note, f.now)).takeLast(ChatMe.MAX_NOTES)), "Saya catat: $note."), memory = m)
    }

    private fun greeted(name: String, m: ChatMemory, f: ChatFacts) = ChatReply("", action = ChatAction.Remember(f.me.copy(name = name), if (f.me.name == name) "Iya, saya ingat, $name." else "Senang berkenalan, $name. Mulai sekarang saya ingat."), memory = m)

    private fun named(typed: String, f: ChatFacts): String? {
        val name = WHO.find(typed.lowercase())?.groupValues?.get(1)?.trim() ?: return null
        val words = name.split(' ')
        if (words.size > 3 || words.any(ChatWords::known)) return null
        return name.takeIf { f.knowledge?.name(name)?.let { it.person != null || it.options.isNotEmpty() } == true || words.all { it in f.names } }
    }

    private fun decide(guess: ChatGuess, text: ChatText, m: ChatMemory, f: ChatFacts, talk: ChatTalk, hit: ChatBank.Hit?, note: OtakNotes.Note?): ChatReply {
        var intent = guess.best
        var share = guess.share
        val q = ChatQuery.of(text, f, personHint = intent == ChatIntent.ORANG)
        // "buatkan pesan untuk grup: mulai besok ..." meminta tulisan: yang sesudah titik dua bukan laporan dan bukan pelajaran.
        if (ChatDraft.asksWriting(text.original) && (intent == ChatIntent.PESAN || intent == ChatIntent.AJAR_BUKAN || intent == ChatIntent.AJAR_LAPORAN)) return ChatReply(
            "Kalimat bebas seperti itu belum bisa saya susunkan. Yang bisa: balasan pesan grup, izin, dan permintaan melengkapi laporan.", chips = listOf("Buatkan pesan minta laporan dilengkapi"), memory = m, understood = false, loose = true
        )
        // Hanya pesan yang benar-benar berbentuk laporan atau info grup yang dinilai sebagai pesan.
        if (intent == ChatIntent.PESAN && !looksLikeMessage(text, q)) {
            guess.ranked.first { it.first != ChatIntent.PESAN }.let { (i, s) ->
                intent = if (q.units.isNotEmpty() && q.words.size <= 2) ChatIntent.UNIT else i
                share = if (intent == ChatIntent.UNIT) 1f else (s / (1f - guess.share).coerceAtLeast(0.01f))
            }
        }
        if (q.units.isEmpty() && q.range == null && text.matches(ALL_READY) && !text.has("salin", "berapa", "jumlah")) {
            intent = ChatIntent.MASIH_BD
            share = 1f
        }
        if (q.units.isNotEmpty() && (intent in ABOUT_ANY || text.question && share < SURE && intent !in TALK)) {
            intent = ChatIntent.UNIT
            share = 1f
        }
        // "exa yang BD", "dozer ada yang BD?": yang ditanyakan keadaannya sekarang, bukan daftar laporannya.
        if ((intent in BY_TYPE || share < SURE) && q.types.isNotEmpty() && q.units.isEmpty() && q.category == BdCategory.BD && q.range == null && !text.has("laporan", "sering", "paling", "kali", "kenapa", "lama", "part", "menunggu", "salin", "rata")) {
            intent = ChatIntent.MASIH_BD
            share = 1f
        }
        // "kerusakan exa yang paling sering": yang dihitung kerusakannya, bukan unitnya.
        if (intent == ChatIntent.SERING_UNIT && q.types.isNotEmpty() && DAMAGE.containsMatchIn(text.original)) intent = ChatIntent.SERING_MASALAH
        // Menyebut nama orang yang memang ada di laporan: yang ditanyakan orangnya.
        if (q.person != null && q.units.isEmpty() && q.category == null && q.words.isEmpty() && intent in PEOPLE && share < 0.9f) {
            intent = ChatIntent.ORANG
            share = 1f
        }
        // "Batalkan" dan "salin" mengubah sesuatu, jadi hanya bila memang diminta dengan kata itu.
        if (intent == ChatIntent.LUPAKAN && !text.has("batal", "lupa", "hapus", "mulai", "ulang", "obrolan") || intent == ChatIntent.SALIN && !text.has("salin", "kirim", "input")) share = 0f
        // Obrolan biasa, atau pertanyaan data yang tidak menyebut satu pun hal dari laporan: dicocokkan dengan pengetahuan membalas.
        val aboutData = q.units.isNotEmpty() || q.types.isNotEmpty() || q.category != null || q.range != null || q.person != null || text.words.any { it in DATA_WORDS }
        // "cara menyalin laporan gimana": yang ditanyakan caranya, jadi dijelaskan dan tidak langsung disalin.
        if (text.has("salin") && text.has("cara", "caranya", "bagaimana")) ChatBank.topic("cara-salin")?.let { return bank(ChatBank.Hit(it, 1.0), m, f, talk) }
        // "salin laporan rfu" adalah perintah, bukan pertanyaan tentang bentuk laporannya. "Makasih ya" dan "sudah pintar belum" punya jawabannya sendiri,
        // jadi topik yang hanya agak mirip tidak mengambil alih.
        val command = intent == ChatIntent.SALIN && share >= 0.8f && !text.has("kenapa", "lupa") || intent in OWN && share >= 0.9f && (hit?.score ?: 0.0) < ChatBank.STRONG
        if (hit != null && !command && (intent in TALK || intent in LOOSE || share < SURE || !aboutData) && hit.score >= (if (intent in TALK || !aboutData) ChatBank.LIKELY - 0.08 else ChatBank.LIKELY)) return bank(hit, m, f, talk)
        // Pertanyaan bengkel atau kantor yang tidak menyebut hal dari laporan: catatan yang paling dekat.
        if (note != null && !command && note.score >= ChatBank.LIKELY && (!aboutData || intent in TALK || intent in LOOSE || share < SURE)) return ChatReply(note.text, memory = m.copy(written = true), loose = true)
        if (share < SURE && intent !in TALK) {
            val options = guess.ranked.map { it.first }.filter { it.ask != null }.take(3)
            return ChatReply(
                "Saya belum yakin maksudnya. Apakah salah satu dari ini?", chips = options.mapNotNull { it.ask } + TEACH_IT, memory = m.copy(unclear = text.original, offered = options), understood = false,
                after = "Pilih yang paling dekat, nanti saya ingat."
            )
        }
        // Tidak menyebut satu pun hal dari laporan, jadi maksud yang dikenali hanya tebakan: boleh dijawab lebih bebas.
        val stranger = intent == ChatIntent.ORANG && q.person?.let { p -> p.lowercase().split(' ').none { it in f.names } && f.knowledge?.name(p)?.person == null } == true
        // Menyebut hal dari laporan, tetapi bercerita atau meminta pendapat: "lebih baik kerja shift malam atau siang?".
        val story = q.units.isEmpty() && !(text.has("unit") && text.has("mana", "apa", "berapa")) && (intent in STORY || intent == ChatIntent.CARA_AJAR && !TAUGHT.containsMatchIn(text.original) || OPINION.containsMatchIn(text.original.lowercase()))
        // "apa bedanya excavator PC200 dan PC300": menyebut jenis unit, tetapi bukan tentang laporannya.
        val general = q.units.isEmpty() && q.types.isNotEmpty() && GENERAL.containsMatchIn(text.original.lowercase())
        if (intent == ChatIntent.KELUHAN && f.brain && q.units.isEmpty() && text.words.size >= TOLD_WORDS - 2 && OTHERS.containsMatchIn(text.original.lowercase())) return talk.outside().copy(loose = true)
        val exact = intent in EXACT && share >= CLEAR
        // "saya bingung mau ngomong apa ke atasan soal laporan telat": terlalu panjang untuk sekadar sapaan atau "kamu bisa apa".
        // "tadi mekanik bilang unitnya sudah bisa jalan": bercerita, bukan meminta siapa yang paling banyak mengerjakan.
        val low = text.original.lowercase()
        val telling = q.units.isEmpty() && !text.question && text.words.size >= TOLD_WORDS - 2 && COUNTED[intent]?.containsMatchIn(low) == false && !ASKED.containsMatchIn(low)
        val component = intent == ChatIntent.KOMPONEN && f.components != null && SHEET.containsMatchIn(text.original.lowercase())
        val told = intent in TALK && share < CLEAR && text.words.count { it != "?" } >= TOLD_WORDS
        return act(intent, q, m, f, talk).let { if (!exact && !component && (stranger || story || general || told || telling || !aboutData)) it.copy(loose = true) else it }
    }

    // ------------------------------------------------------------------ menjawab satu maksud

    private fun act(intent: ChatIntent, q: ChatQuery, m: ChatMemory, f: ChatFacts, talk: ChatTalk): ChatReply {
        // "exa yang masih BD": pertanyaan yang sama, hanya dari jenis unit itu.
        val kind = q.types.takeIf { it.isNotEmpty() && q.units.isEmpty() && intent in BY_TYPE }
        val a = ChatAnswers(if (kind == null) f else f.only(kind), q, m)
        val r = when (intent) {
            ChatIntent.MASIH_BD -> a.open()
            ChatIntent.UNIT -> q.units.ifEmpty { m.units.take(1) }.takeIf { it.isNotEmpty() }?.let(a::units) ?: whichUnit(m, f)
            ChatIntent.REKAP -> a.recap()
            ChatIntent.DAFTAR -> a.list()
            ChatIntent.SERING_UNIT -> a.topUnits()
            ChatIntent.SERING_MASALAH -> a.topProblems()
            ChatIntent.SERING_LOKASI -> a.topPlaces()
            ChatIntent.SERING_ORANG -> a.topPeople()
            ChatIntent.TERLAMA -> a.longest()
            ChatIntent.RATA_LAMA -> a.average()
            ChatIntent.BELUM_LENGKAP -> a.incomplete()
            ChatIntent.PERLU_CEK -> a.toCheck()
            ChatIntent.BELUM_SALIN -> a.notCopied()
            ChatIntent.TUNGGU_PART -> a.waitingPart()
            ChatIntent.BANDING -> a.compare()
            ChatIntent.ORANG -> person(q, m, f)
            ChatIntent.SEMUA -> a.overview(q.range ?: ChatRange.ALL)
            ChatIntent.KOMPONEN -> f.components?.let(a::component) ?: ChatReply(
                "Untuk menyarankan komponen saya perlu berkas pengetahuan Base Control. Masukkan sekali di menu Asisten, Pengetahuan Base Control.", chips = listOf("Buka Pengetahuan"), memory = m
            )
            ChatIntent.SAPA -> talk.hello()
            ChatIntent.MAU_TANYA -> talk.ask()
            ChatIntent.TERIMA_KASIH -> if (q.text.matches(PRAISE)) talk.praised() else talk.thanks()
            ChatIntent.OKE -> talk.okay()
            ChatIntent.KABAR -> talk.howAreYou()
            ChatIntent.SIAPA_KAMU -> talk.who()
            ChatIntent.BISA_APA -> talk.can()
            ChatIntent.PAMIT -> talk.bye()
            ChatIntent.KELUHAN -> complaint(m, f)
            ChatIntent.ISTILAH -> term(q, m, f)
            // "ban sobek samping bisa ditambal tidak" menyebut bagiannya, tetapi yang ditanyakan bukan penyebabnya.
            ChatIntent.PENYEBAB -> ChatCauses.find(q.text.plain)?.let { ChatReply(it, chips = similar(q, f), memory = m, loose = q.text.original.lowercase().let { low -> !CAUSE.containsMatchIn(low) || !FAILING.containsMatchIn(low) }) } ?: ChatReply(
                "Saya belum punya daftar penyebab untuk itu. Sebut komponennya, misalnya \"kalau rem blong cek apa dulu\".", memory = m, understood = false
            )
            ChatIntent.HITUNG -> ChatMath.answer(q.text.original)?.let { ChatReply(it, memory = m) } ?: ChatReply("Tulis angkanya, misalnya \"250 dibagi 8\" atau \"dari 19.20 sampai 04.15 berapa lama\".", memory = m, understood = false)
            ChatIntent.CANDA -> talk.joke(rhyme = PANTUN.containsMatchIn(q.text.original))
            ChatIntent.CURHAT -> talk.mood(q.text)
            ChatIntent.LUAR -> talk.outside()
            ChatIntent.KEPINTARAN -> if (q.text.matches(SHARING)) talk.sharing() else if (q.text.matches(KEPT)) talk.kept() else talk.smart(q.text)
            ChatIntent.CARA_AJAR -> if (q.text.matches(SHARING)) talk.sharing() else if (q.text.matches(KEPT)) talk.kept() else if (q.text.has("latih", "uji") || q.text.matches(Regex("tanya saya"))) ChatReply("Boleh, kita latihan.", action = ChatAction.Practice, memory = m) else talk.teachHow()
            ChatIntent.AJAR_BUKAN -> teach(q, m, f, report = false)
            ChatIntent.AJAR_LAPORAN -> teach(q, m, f, report = true)
            ChatIntent.TIDAK_MASUK -> reading(m, f)
            ChatIntent.GRUP -> groups(m, f)
            ChatIntent.ALASAN -> a.reasons()
            ChatIntent.SALIN -> copy(q, m, f, a)
            ChatIntent.WAKTU -> talk.time(q.text)
            ChatIntent.LUPAKAN -> if (q.text.matches(Regex("(hapus|mulai).*(pesan|obrolan|percakapan|riwayat|awal|baru)")) || q.text.has("obrolan", "percakapan")) ChatReply("Obrolannya saya bersihkan. Pelajaran dan laporannya tetap ada.", action = ChatAction.Clear, memory = ChatMemory(turn = m.turn))
            else ChatReply("", action = ChatAction.Undo, memory = m)
            ChatIntent.PESAN -> judged(listOf(judge(q.text.original)), q.text.original, m, f, copied = false)
        }
        val text = if (kind == null || r.text.isEmpty()) r.text
        else "Khusus ${kind.joinToString(" dan ")}" + (if (':' in r.text) ", " else ": ") + r.text.replaceFirstChar { c -> if (r.text.getOrNull(1)?.isLowerCase() == true) c.lowercaseChar() else c }
        return r.copy(text = text, talk = r.talk || intent in FREE, memory = r.memory.copy(intent = if (intent in TALK) m.intent else intent, turn = m.turn, asked = m.asked, before = m.before))
    }

    private fun whichUnit(m: ChatMemory, f: ChatFacts) = ChatReply(
        "Unit yang mana? Sebut kodenya, misalnya ${f.sure.firstNotNullOfOrNull { it.unit } ?: "DT 901"}.", chips = f.open.take(3).map { "${it.unit} kenapa?" }, memory = m
    )

    private fun person(q: ChatQuery, m: ChatMemory, f: ChatFacts): ChatReply {
        ChatAnswers(f, q, m).person()?.let { return it }
        val name = (q.person ?: q.words.joinToString(" ")).ifBlank { return ChatAnswers(f, q, m).topPeople() }
        return ChatReply(
            if (f.knowledge == null) "Tidak ada laporan yang menulis nama \"$name\", dan daftar man power belum dimasukkan." else "\"$name\" tidak ada di man power maupun di laporan yang tersimpan.", chips = listOf("Mekanik yang paling banyak mengerjakan"), memory = m
        )
    }

    /** Sesudah menjelaskan penyebab umum: laporan yang masalahnya sama, bila ada. */
    private fun similar(q: ChatQuery, f: ChatFacts): List<String> {
        val part = q.text.words.firstOrNull { w -> BdLexicon.Group.KOMPONEN in BdLexicon.groupsOf(w) && f.sure.any { w in f.body(it) } }
        return listOfNotNull(part?.let { "Laporan masalah $it" }, if (f.components != null) "Komponen untuk ${q.words.joinToString(" ").ifBlank { part ?: return listOfNotNull(null) }}?" else null)
    }

    private fun term(q: ChatQuery, m: ChatMemory, f: ChatFacts): ChatReply {
        val found = ChatTerms.find(q.text.original)
        if (found.isNotEmpty()) return ChatReply(found.joinToString("\n\n"), memory = m)
        val words = q.text.tokens.filter { it.isWord }.map { it.text }.filter { ChatWords.canonical(it) !in TERM_WORDS }
        ChatTerms.inRules(words, f.knowledge)?.let { return ChatReply(it, memory = m) }
        return ChatReply(if (words.isEmpty()) "Istilah yang mana?" else "Saya belum punya penjelasan untuk \"${words.joinToString(" ")}\", dan saya tidak mau mengarang.", chips = listOf("Apa itu RFU?", "Apa itu midlife?"), memory = m, understood = false)
    }

    /** Jawaban tadi tidak pas: pertanyaannya dibaca ulang, arti lain ditawarkan, dan jawabannya bisa diajarkan. */
    private fun complaint(m: ChatMemory, f: ChatFacts): ChatReply = sorry(m, f).copy(settled = true)

    private fun sorry(m: ChatMemory, f: ChatFacts): ChatReply {
        val question = m.before?.takeIf { it.length in 3..200 && '\n' !in it }
        // Keluhan kedua berturut-turut, atau keluhan tentang jawaban obrolan: tidak ada gunanya menawarkan pertanyaan laporan.
        val again = question != null && ChatBank.find(ChatWords.read(question, f.prefixes))?.let { it.topic.live == ChatBank.Live.KELUHAN && it.score >= ChatBank.LIKELY } == true
        if (again) return ChatReply(
            "Maaf, saya memang belum menangkapnya. Tulis satu kalimat lengkap, misalnya \"DT 901 sudah berapa lama BD\", atau ajari langsung: kalau saya tulis \"...\" jawab \"...\".", chips = listOf("Kamu bisa apa saja?"), memory = m, understood = false
        )
        if (question != null && m.saidTalk) return ChatReply(
            "Maaf, jawaban saya untuk \"$question\" kurang pas. Sebaiknya saya jawab apa? Ajari saja, nanti saya pakai.", chips = listOf(TEACH_IT), memory = m.copy(unclear = question), understood = false
        )
        val near = question?.let { ChatBrain.guess(ChatWords.read(it, f.prefixes)) }?.ranked.orEmpty().take(5).filter { it.second > 0.03f }.map { it.first }
        val options = (near + listOf(ChatIntent.MASIH_BD, ChatIntent.REKAP, ChatIntent.DAFTAR)).filter { it != m.intent && it.ask != null && it !in TALK }.distinct().take(3)
        return ChatReply(
            if (question == null) "Maaf. Coba tulis dengan kalimat lain, sebut unit atau waktunya, atau pilih yang paling dekat:"
            else "Maaf, jawaban saya untuk \"$question\" tidak pas. Maksudnya salah satu dari ini? Kalau bukan, tulis dengan kalimat lain, atau ajari saya jawabannya.",
            chips = options.mapNotNull { it.ask } + (if (question == null) emptyList() else listOf(TEACH_IT)), memory = m.copy(unclear = question, offered = options), understood = false
        )
    }

    // ------------------------------------------------------------------ pembaca, grup, salin

    private fun reading(m: ChatMemory, f: ChatFacts): ChatReply {
        val r = f.reader ?: return ChatReply("Keadaan pembacanya bisa dilihat di halaman Pembaca.", chips = listOf("Buka Pembaca"), memory = m)
        if (r.problem != null) return ChatReply("Ada sebabnya: ${r.problem.replaceFirstChar { it.lowercase() }}. ${r.advice.orEmpty()}", chips = listOf("Buka Pembaca", "Grup apa saja yang dibaca?"), memory = m)
        val seen = r.read24h
        return ChatReply(
            if (seen == 0) "Pembacanya menyala, tetapi dalam 24 jam belum ada pesan dari grup yang dipilih. Pastikan grupnya disetel Semua di WhatsApp dan tidak dibisukan."
            else "Pembacanya bekerja, tanpa WhatsApp dibuka. Dalam 24 jam saya membaca $seen pesan grup: ${r.reports24h} laporan, ${r.checks24h} perlu dicek, ${r.others24h} bukan laporan." +
                (if (r.hidden24h > 0) " ${r.hidden24h} pesan isinya disembunyikan Android." else ""),
            chips = listOf("Apa saja yang disaring?", "Buka Pembaca"), after = "Kalau ada laporan yang terlewat, tempel pesannya di sini.", memory = m
        )
    }

    private fun groups(m: ChatMemory, f: ChatFacts): ChatReply {
        val r = f.reader ?: return reading(m, f)
        val chosen = r.groups.filter { it.selected }
        if (chosen.isEmpty()) return ChatReply("Belum ada grup yang dipilih.", chips = listOf("Buka Pembaca"), memory = m)
        return ChatReply(
            "${chosen.size} grup saya baca:", chosen.sortedByDescending { it.read }.take(20).map { g -> ChatLine(g.title, if (g.lastAt <= 0) "menunggu pesan pertamanya" else "${g.read} pesan dari ${g.senders} orang dalam 24 jam" + (if (g.hidden > 0) ", ${g.hidden} disembunyikan" else ""), plate = false) },
            listOf("Buka Pembaca", "Kenapa laporan tidak masuk?"), memory = m
        )
    }

    private fun copy(q: ChatQuery, m: ChatMemory, f: ChatFacts, a: ChatAnswers): ChatReply {
        if (q.text.has("rekap")) return a.recapText()?.let { ChatReply("Rekapnya sudah disalin, tinggal ditempel.", action = ChatAction.CopyText(it), memory = m) } ?: ChatReply("Belum ada laporan di shift itu yang bisa direkap.", memory = m)
        val list = f.sure.filter { r -> !r.copied && (q.types.isEmpty() || f.isType(r.unit, q.types)) && (q.range?.has(r) ?: true) && (q.category == null || r.category == q.category) && (q.units.isEmpty() || r.unit in q.units) }
        if (list.isEmpty()) return ChatReply("Tidak ada laporan yang belum disalin" + (if (q.category != null || q.range != null || q.units.isNotEmpty() || q.types.isNotEmpty()) " untuk itu." else "."), chips = listOf("Rekap shift ini"), memory = m)
        return ChatReply("", action = ChatAction.CopyReports(list.map { it.itemId }.distinct()), memory = m)
    }

    // ------------------------------------------------------------------ mengajari

    private fun teach(q: ChatQuery, m: ChatMemory, f: ChatFacts, report: Boolean): ChatReply {
        val example = exampleIn(q.text.original)
        val words = q.words.filter { it !in TEACH_WORDS }
        val previous = m.recent.takeIf { words.isEmpty() && q.text.has("tadi", "itu", "ini", "terakhir", "terbaru") }
        val target = example?.takeIf { it.split(Regex("\\s+")).size >= 3 || it.any(Char::isDigit) } ?: previous
        // "masukkan ini sebagai laporan DT 903 kopling slip": yang diminta memasukkannya, bukan hanya mengingatnya.
        if (target != null && report && q.text.has("masuk", "catat", "tambah", "simpan", "input")) return ChatReply("", action = ChatAction.Insert(target), memory = m.copy(message = null))
        if (target != null) return ChatReply("", action = ChatAction.Teach(listOf(target), report), memory = m.copy(message = null))
        // "info muatan jangan dimasukkan": dicari di laporan yang masih masuk.
        if (words.isNotEmpty()) {
            val label = words.joinToString(" ")
            if (report) {
                val hit = f.filtered.filter { d -> words.all { w -> has(d.text, w) } }
                return if (hit.isEmpty()) ChatReply("Belum ada pesan berisi \"$label\" yang disaring. Tempel satu contoh pesannya di sini, nanti saya pelajari.", memory = m.copy(pending = ChatPending.Example(true)))
                else ChatReply("Ada ${hit.size} pesan berisi \"$label\" yang saya saring. Yang ini laporan?\n\"${hit.first().text.take(200)}\"", chips = listOf("Ya, laporan", "Bukan laporan"), memory = m.copy(pending = ChatPending.Practice(hit.first().itemId, hit.first().text)))
            }
            val inside = f.all.filter { r -> !r.copied && words.all { it in f.body(r) } }
            val outside = f.filtered.count { d -> words.all { w -> has(d.text, w) } }
            if (inside.isNotEmpty()) return ChatReply(
                "Ada ${inside.size} pesan berisi \"$label\" yang masuk Cek laporan. Keluarkan dan ingat sebagai bukan laporan?", inside.take(ChatAnswers.PAGE).map { r -> ChatLine(r.unit ?: "Unit ?", r.text.replace('\n', ' ').take(100), r.status, r.itemId) },
                listOf("Ya, keluarkan", "Tidak"), memory = m.copy(pending = ChatPending.Remove(inside.map { it.itemId }.distinct(), label))
            )
            return ChatReply(
                if (outside > 0) "Pesan berisi \"$label\" sudah saya saring, $outside pesan dalam tiga hari terakhir. Tidak ada yang masuk Cek laporan." else "Belum ada pesan berisi \"$label\" yang tersimpan. Tempel satu contoh pesannya di sini, nanti saya pelajari.",
                memory = m.copy(pending = if (outside > 0) null else ChatPending.Example(false))
            )
        }
        return ChatReply("Boleh. Tempel atau ketik contoh pesan yang ${if (report) "laporan" else "bukan laporan"}.", memory = m.copy(pending = ChatPending.Example(report)))
    }

    /** "hapus laporan DT 901": ditunjukkan dulu yang mana, baru dihapus. "Hapus obrolan" dan "hapus pelajaran itu" bukan ini. */
    private fun delete(text: ChatText, q: ChatQuery, m: ChatMemory, f: ChatFacts): ChatReply? {
        if (!text.matches(DELETE) || text.has("obrolan", "percakapan", "chat", "riwayat", "pelajaran", "arsip", "pesan") || !text.has("laporan") && q.units.isEmpty()) return null
        val words = q.words.filter { it !in TEACH_WORDS && it !in DELETE_WORDS }
        val units = q.units.ifEmpty { m.units.takeIf { words.isEmpty() && q.range == null && q.types.isEmpty() && text.has("itu", "ini", "tadi", "nya") }.orEmpty() }
        val person = q.person?.split(' ').orEmpty()
        val types = if (units.isEmpty()) q.types else emptySet()
        if (units.isEmpty() && types.isEmpty() && words.isEmpty() && person.isEmpty() && q.range == null && q.category == null) return ChatReply("Laporan yang mana? Sebut unitnya, misalnya \"hapus laporan ${f.all.firstNotNullOfOrNull { it.unit } ?: "DT 901"}\".", memory = m)
        val hit = f.all.filter { r -> (units.isEmpty() || r.unit in units) && (types.isEmpty() || f.isType(r.unit, types)) && (q.range?.has(r) ?: true) && (q.category == null || r.category == q.category) && words.all { it in f.body(r) } && person.all { it in f.body(r) || it in r.sender.lowercase() } }
        val ids = hit.map { it.itemId }.distinct()
        val what = listOfNotNull(q.category?.label, types.joinToString(" dan "), (units + words + person).joinToString(" "), q.range?.takeIf { !it.all }?.label).filter { it.isNotEmpty() }.joinToString("") { " $it" }
        if (ids.isEmpty()) return ChatReply("Tidak ada laporan$what yang tersimpan.", memory = m)
        return ChatReply(
            if (ids.size == 1) "Hapus laporan ini?" else "Ada ${ids.size} laporan$what. Hapus yang terakhir saja, atau semuanya?",
            hit.distinctBy { it.itemId }.take(ChatAnswers.PAGE).map { r -> ChatLine(r.unit ?: "Unit ?", r.text.replace('\n', ' ').take(100), r.status, r.itemId) },
            if (ids.size == 1) listOf("Ya, hapus", "Tidak") else listOf("Yang terakhir saja", "Semuanya", "Tidak"),
            memory = m.copy(pending = ChatPending.Delete(ids, ids.first()), units = units.ifEmpty { m.units }), after = "Kalau pesannya memang bukan laporan, tulis \"bukan laporan\" supaya saya ingat."
        )
    }

    private fun has(text: String, word: String): Boolean = ChatWords.read(text).words.any { it == word } || word in text.lowercase()

    private fun exampleIn(s: String): String? {
        Regex("[\"“”](.{3,})[\"“”]").find(s)?.let { return it.groupValues[1].trim() }
        val colon = s.indexOf(':').takeIf { i -> i > 0 && s.substring(0, i).split(' ').size <= 9 && !s.substring(0, i).any(Char::isDigit) } ?: s.indexOf('\n').takeIf { it > 0 }
        if (colon != null) return s.substring(colon + 1).trim().takeIf { it.length >= 3 }
        // "DT 911 perdana RNI itu bukan laporan", "masukkan sebagai laporan DT 903 kopling slip"
        val m = Regex("^(.{6,}?)\\s*,?\\s*(?:itu|ini|adalah|seharusnya|harusnya)*\\s*(?:bukan|bkn|adalah|termasuk)?\\s*laporan\\b(.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(s) ?: return null
        val head = m.groupValues[1].trim()
        val tail = m.groupValues[2].trim(' ', ',', '.', '-')
        val unit = BdFilter.unitPatternFor()
        return listOf(tail, head).firstOrNull { unit.containsMatchIn(it.lowercase()) && it.split(Regex("\\s+")).size >= 3 }
    }

    // ------------------------------------------------------------------ pesan grup yang ditempel

    /** Pesan yang disalin dari WhatsApp beserta jam dan nama pengirimnya; kosong bila bukan. */
    private fun copied(typed: String, f: ChatFacts): List<ParsedChatMessage> =
        if ('[' in typed) WhatsAppCopyParser.parse(typed, f.now, f.zone)?.messages.orEmpty().filter { it.sender != WhatsAppCopyParser.UNKNOWN_SENDER } else emptyList()

    private fun pasted(typed: String, m: ChatMemory, f: ChatFacts): ChatReply? {
        val chat = copied(typed, f)
        if (chat.isNotEmpty()) return judged(chat.map { judge(it.body).copy(sender = it.sender) }, typed, m, f, copied = true)
        val labels = typed.lines().count { BdFilter.labelOf(it.lowercase())?.second?.isNotBlank() == true }
        return if (labels >= 3 && m.pending !is ChatPending.Example) judged(listOf(judge(typed)), typed, m, f, copied = false) else null
    }

    private fun judged(list: List<ChatJudged>, raw: String, m: ChatMemory, f: ChatFacts, copied: Boolean): ChatReply {
        val yes = list.filter { it.verdict == BdVerdict.LAPORAN }
        val maybe = list.filter { it.verdict == BdVerdict.CEK }
        fun line(j: ChatJudged) = ChatLine(j.units.firstOrNull() ?: "Unit ?", listOfNotNull(j.label, j.headline, j.sender).joinToString(" · "), null)
        if (copied) {
            if (yes.isEmpty() && maybe.isEmpty()) return ChatReply("Saya baca ${list.size} pesan, tidak ada yang laporan.", chips = listOf("Yang tadi itu laporan"), memory = m.about(list.last().text))
            return ChatReply("", (yes + maybe).map(::line).take(ChatAnswers.PAGE), action = ChatAction.Insert(raw), memory = m.about((yes + maybe).last().text))
        }
        val j = list.single()
        val why = j.reasons.firstOrNull { it.isNotBlank() }?.let { " Dasarnya: ${it.trimEnd('.')}." }.orEmpty()
        // "DT 907 itu sudah ready": disebut kerusakan yang sedang tercatat, supaya jelas RFU-nya untuk yang mana.
        val open = j.units.singleOrNull()?.takeIf { j.label == BdCategory.RFU.label }?.let { u -> f.open.firstOrNull { it.unit == u } }
        val about = open?.let { "${it.unit} tercatat BD sejak ${BdStory.clock(it.startedAt, f.zone)} (${it.why.replace('\n', ' ')}). Masukkan RFU ini ke Cek laporan?" }
        return when (j.verdict) {
            BdVerdict.LAPORAN -> ChatReply("Ini laporan. Saya membacanya begini:", listOf(line(j)), listOf("Ya, masukkan", "Bukan laporan"), after = about ?: "Masukkan ke Cek laporan?", memory = m.about(j.text).copy(pending = ChatPending.Insert(raw)))
            BdVerdict.CEK -> ChatReply("Saya belum pasti ini laporan.$why", listOf(line(j)), listOf("Ya, masukkan", "Bukan laporan"), after = "Menurut Anda?", memory = m.about(j.text).copy(pending = ChatPending.Insert(raw)))
            BdVerdict.OBROLAN -> ChatReply("Menurut saya ini bukan laporan.$why", chips = listOf("Yang tadi itu laporan"), memory = m.about(j.text))
        }
    }

    private fun looksLikeMessage(text: ChatText, q: ChatQuery): Boolean {
        if (text.question) return false
        if (text.words.size <= 3) return false
        if (text.words.any { it == "kenapa" || it == "berapa" || it == "siapa" || it == "bagaimana" || it == "kapan" }) return false
        val v = judge(text.original).verdict
        return v != BdVerdict.OBROLAN || (q.units.isNotEmpty() && text.words.size >= 5)
    }

    // ------------------------------------------------------------------ jawaban yang ditunggu

    private fun answerPending(p: ChatPending, typed: String, text: ChatText, m: ChatMemory, f: ChatFacts): ChatReply? {
        val no = text.matches(NO) || typed.equals("Bukan laporan", true)
        val yes = !no && text.matches(YES)
        return when (p) {
            is ChatPending.Example -> if (text.matches(CANCEL)) ChatReply("Oke, tidak jadi.", memory = m) else if (ChatBrain.guess(text)?.let { it.best != ChatIntent.PESAN && it.share > 0.85f && text.question } == true) null
            else ChatReply("", action = ChatAction.Teach(listOf(typed), p.report), memory = m.copy(message = null))
            is ChatPending.Insert -> when {
                no -> ChatReply("", action = ChatAction.Teach(listOf(p.text), false), memory = m)
                yes -> ChatReply("", action = ChatAction.Insert(p.text), memory = m)
                else -> null
            }
            is ChatPending.Remove -> when {
                no -> ChatReply("Oke, dibiarkan.", memory = m)
                yes -> ChatReply("", action = ChatAction.Remove(p.ids), memory = m)
                else -> null
            }
            is ChatPending.Delete -> when {
                typed.equals("Bukan laporan", true) || text.matches(Regex("^(?:itu |ini )?bukan laporan")) -> ChatReply("", action = ChatAction.Remove(listOf(p.latest)), memory = m)
                no -> ChatReply("Oke, tidak jadi.", memory = m)
                text.has("semua", "seluruh") -> ChatReply("", action = ChatAction.Remove(p.ids, wrong = true), memory = m)
                yes && p.ids.size == 1 || text.has("terakhir", "terbaru") -> ChatReply("", action = ChatAction.Remove(listOf(p.latest), wrong = true), memory = m)
                else -> null
            }
            is ChatPending.Practice -> when {
                text.has("lewati", "skip", "lewat", "tahu") -> ChatReply("", action = ChatAction.Skip(p.itemId), memory = m)
                text.has("cukup", "sudah", "berhenti", "stop") && !text.has("laporan") -> ChatReply("Oke, latihannya cukup. Terima kasih, ini membantu.", memory = m)
                no -> ChatReply("", action = ChatAction.Answer(p.itemId, false), memory = m)
                yes -> ChatReply("", action = ChatAction.Answer(p.itemId, true), memory = m)
                else -> null
            }
            is ChatPending.Unit -> when {
                text.has("lewati", "skip", "lewat", "tahu") -> ChatReply("", action = ChatAction.Skip(p.itemId), memory = m)
                text.has("cukup", "berhenti", "stop") -> ChatReply("Oke, latihannya cukup. Terima kasih, ini membantu.", memory = m)
                typed.equals("Tanpa unit", true) || text.matches(Regex("^(?:tidak ada|tanpa|memang) ?(?:unit|kode)?")) -> ChatReply("", action = ChatAction.ChooseUnit(p.itemId, null), memory = m)
                no -> ChatReply("", action = ChatAction.Answer(p.itemId, false), memory = m)
                typed.any(Char::isDigit) && typed.length <= 24 && !text.question -> ChatReply("", action = ChatAction.ChooseUnit(p.itemId, typed), memory = m)
                else -> null
            }
            is ChatPending.Name -> if (text.question || text.matches(CANCEL)) null else ChatTeach.nameOnly(typed)?.let { greeted(it, m, f) }
            is ChatPending.Riddle -> ChatCompanion(f, m, ChatTalk(f, m)).riddleAnswer(p.index, text)
            is ChatPending.Reply -> if (text.matches(CANCEL)) ChatReply("Oke, tidak jadi.", memory = m) else taughtReply(p.question, typed.trim('"', '“', '”', ' '), m, f)
            is ChatPending.Rename -> when {
                text.matches(CANCEL) -> ChatReply("Oke, tidak jadi.", memory = m)
                typed.any(Char::isDigit) && typed.length <= 24 && !text.question -> ChatReply("", action = ChatAction.Edit(p.itemId, p.unit, ChatChange.Unit(Regex("^\\D*(\\d{2,4})$").find(typed.trim())?.takeIf { g -> g.value == g.groupValues[1] }?.let { p.unit.substringBeforeLast('-') + "-" + it.value } ?: typed)), memory = m)
                else -> null
            }
            is ChatPending.Which -> BdFilter.unitCodeOf(typed, f.prefixes)?.takeIf { typed.length <= 24 }?.let { unit -> ChatEdit(f, p.text, ChatWords.read(p.text, f.prefixes), m.copy(units = listOf(unit))).answer() }
            is ChatPending.Group -> p.titles.firstOrNull { it.equals(typed, true) }?.let { ChatReply("", action = ChatAction.Insert(p.text, it), memory = m) }
        }
    }

    // ------------------------------------------------------------------ lanjutan dari yang sedang dibahas

    private fun followUp(typed: String, text: ChatText, m: ChatMemory, f: ChatFacts, talk: ChatTalk): ChatReply? {
        if (m.rest.isNotEmpty() && (typed.startsWith("Tampilkan") && "lainnya" in typed || text.matches(MORE))) {
            val next = m.rest.take(ChatAnswers.PAGE)
            val left = m.rest.drop(ChatAnswers.PAGE)
            return ChatReply("Lanjutannya:", next, if (left.isEmpty()) emptyList() else listOf("Tampilkan ${left.size} lainnya"), memory = m.copy(rest = left))
        }
        if (typed.equals("Lagi dong", true)) return talk.joke()
        if (typed.equals("Pantun lagi dong", true)) return talk.joke(rhyme = true)
        // "apa itu DT?" menanyakan arti, bukan melanjutkan daftar tadi dengan jenis DT.
        if (m.intent == null || text.words.size > 7 || text.matches(MEANING) && !text.has("maksud") && ChatTerms.find(typed).isNotEmpty()) return null
        val q = ChatQuery.of(text, f)
        // "kamu siapa?": yang ditanya asistennya, bukan unit yang sedang dibahas.
        val aboutMe = YOU.containsMatchIn(typed.lowercase()) && !text.has("mekanik", "unit")
        if (!aboutMe && q.units.isEmpty() && q.person == null && q.words.isEmpty() && q.category == null && q.range == null && !text.has("saja", "paling", "sering", "semua", "banyak")) {
            if (m.units.size == 1 && text.matches(ASPECT)) return act(ChatIntent.UNIT, ChatQuery.of(text, f).let { ChatQuery(it.text, m.units, it.ranges, it.rest, null, it.words, null, null) }, m, f, talk)
            // "kenapa?" sesudah daftar beberapa unit.
            if (m.units.size > 1 && text.words.count { it != "?" } <= 3 && text.matches(ASPECT)) return ChatReply("Unit yang mana?", chips = m.units.take(5).map { "$it ${typed.trimEnd('?', ' ').lowercase()}?" }, memory = m)
        }
        // "kalau kemarin?", "yang RFU?", "kalau DT 905?": pertanyaan yang sama dengan isian baru.
        if (text.words.count { it != "?" } > 4 && text.words.first() !in STARTERS) return null
        val fresh = q.rest.filter { it !in SMALL }
        val status = setOf("bd", "rfu", "ready", "service", "greasing", "continue", "lanjut", "inspeksi", "running", "selesai", "rusak")
        val onlyNew = fresh.all { it in status || BdUnitSense.typeNamed(it) != null } && (q.range != null || q.category != null || q.types.isNotEmpty())
        if (onlyNew && q.units.isEmpty() && q.person == null) {
            val again = when {
                q.types.isNotEmpty() && q.category == BdCategory.BD && q.range == null && !text.has("laporan") -> return act(ChatIntent.MASIH_BD, q, m, f, talk)
                q.category != null && !(m.intent == ChatIntent.MASIH_BD && q.types.isNotEmpty()) -> ChatIntent.DAFTAR
                q.types.isNotEmpty() && m.intent in BY_TYPE -> if (text.has("laporan")) ChatIntent.DAFTAR else m.intent
                m.intent in RANGED -> m.intent
                m.intent == ChatIntent.ORANG && m.person != null -> return act(ChatIntent.ORANG, ChatQuery(text, emptyList(), q.ranges, q.rest, null, emptyList(), m.person, null), m, f, talk)
                else -> null
            } ?: return null
            // Rentang yang disebut sebelumnya tetap dipakai bila yang berganti hanya jenisnya.
            val ranges = q.ranges.ifEmpty { listOfNotNull(m.range) }
            return act(again, ChatQuery(text, emptyList(), ranges, q.rest, q.category ?: m.category.takeIf { again == ChatIntent.DAFTAR && !text.has("laporan", "semua") }, m.words.takeIf { again == m.intent }.orEmpty(), null, null, q.types.ifEmpty { m.types.takeIf { q.category == null || text.words.first() in STARTERS }.orEmpty() }), m, f, talk)
        }
        return null
    }

    companion object {
        /** Di bawah ini asisten bertanya balik, bukan menebak. */
        private const val SURE = 0.42f

        private val TALK = setOf(
            ChatIntent.SAPA, ChatIntent.MAU_TANYA, ChatIntent.TERIMA_KASIH, ChatIntent.OKE, ChatIntent.KABAR, ChatIntent.PAMIT, ChatIntent.KELUHAN, ChatIntent.LUAR, ChatIntent.CANDA, ChatIntent.CURHAT, ChatIntent.SIAPA_KAMU, ChatIntent.BISA_APA,
            ChatIntent.WAKTU, ChatIntent.HITUNG
        )

        /** Punya jawabannya sendiri: pengetahuan membalas hanya dipakai bila kalimatnya praktis sama. */
        private val OWN = setOf(ChatIntent.TERIMA_KASIH, ChatIntent.KEPINTARAN)

        /** Pertanyaan umum yang, bila menyebut satu unit, sebenarnya tentang unit itu. */
        private val ABOUT_ANY = setOf(
            ChatIntent.MASIH_BD, ChatIntent.REKAP, ChatIntent.DAFTAR, ChatIntent.SERING_UNIT, ChatIntent.SERING_MASALAH, ChatIntent.SERING_LOKASI, ChatIntent.SERING_ORANG, ChatIntent.TERLAMA, ChatIntent.RATA_LAMA, ChatIntent.TUNGGU_PART, ChatIntent.SEMUA, ChatIntent.ORANG,
            ChatIntent.KABAR, ChatIntent.LUAR, ChatIntent.PENYEBAB, ChatIntent.ISTILAH, ChatIntent.WAKTU
        )
        private val PEOPLE = setOf(ChatIntent.DAFTAR, ChatIntent.SERING_ORANG, ChatIntent.UNIT, ChatIntent.LUAR, ChatIntent.SIAPA_KAMU, ChatIntent.ORANG, ChatIntent.REKAP)
        private val RANGED = setOf(
            ChatIntent.MASIH_BD, ChatIntent.REKAP, ChatIntent.DAFTAR, ChatIntent.SERING_UNIT, ChatIntent.SERING_MASALAH, ChatIntent.SERING_LOKASI, ChatIntent.SERING_ORANG, ChatIntent.TERLAMA, ChatIntent.RATA_LAMA, ChatIntent.BELUM_LENGKAP, ChatIntent.BELUM_SALIN,
            ChatIntent.BANDING, ChatIntent.ALASAN, ChatIntent.PERLU_CEK, ChatIntent.SEMUA
        )
        /** Pertanyaan yang jawabannya bisa dibatasi ke satu jenis unit. */
        private val BY_TYPE = setOf(
            ChatIntent.MASIH_BD, ChatIntent.DAFTAR, ChatIntent.SERING_UNIT, ChatIntent.SERING_MASALAH, ChatIntent.SERING_LOKASI, ChatIntent.SERING_ORANG, ChatIntent.TERLAMA, ChatIntent.RATA_LAMA, ChatIntent.BELUM_LENGKAP,
            ChatIntent.BELUM_SALIN, ChatIntent.TUNGGU_PART, ChatIntent.BANDING, ChatIntent.REKAP, ChatIntent.SEMUA
        )
        /** Obrolan biasa: jawabannya boleh diganti kalimat lain yang lebih pas. */
        private val FREE = setOf(ChatIntent.SAPA, ChatIntent.TERIMA_KASIH, ChatIntent.OKE, ChatIntent.KABAR, ChatIntent.LUAR, ChatIntent.CANDA, ChatIntent.CURHAT)

        /** Maksud yang kalimatnya sering mirip dengan pertanyaan umum di pengetahuan membalas. */
        private val LOOSE = setOf(ChatIntent.ISTILAH, ChatIntent.PENYEBAB, ChatIntent.KEPINTARAN, ChatIntent.CARA_AJAR, ChatIntent.LUPAKAN, ChatIntent.SALIN, ChatIntent.PESAN)

        /** Kata yang menunjukkan pertanyaannya tentang isi laporan. */
        private val DATA_WORDS = setOf(
            "unit", "alat", "laporan", "bd", "rfu", "ready", "rusak", "kerusakan", "problem", "rekap", "shift", "mekanik", "mp", "part", "lokasi", "komponen", "hm", "service", "greasing", "continue", "salin", "grup", "saring", "pesan", "workshop", "perbaikan",
            "menunggu", "lengkap", "disalin", "breakdown", "running"
        )
        private const val TOLD_WORDS = 8
        private val SHOW_ME = Regex("^(?:tolong |coba |bisa |mohon )*(?:kirim|kirimkan|kirimin|kasih|kasihkan|berikan|share)(?: saya| ke saya)? (?:data|datanya|daftar|list|info)\\b")
        private val TO_ME = Regex("\\b(?:ke|untuk|buat|kepada) (?:saya|aku)\\b", RegexOption.IGNORE_CASE)

        /** Kata yang seharusnya ada bila yang diminta memang hitungan itu. */
        private val COUNTED = mapOf(
            ChatIntent.SERING_ORANG to Regex("\\b(?:siapa|paling|sering|banyak|terbanyak|berapa|jumlah|daftar|rajin|mana|semua|nama)\\b"),
            ChatIntent.SERING_UNIT to Regex("\\b(?:paling|sering|banyak|terbanyak|berapa|kali|langganan|daftar|mana)\\b"),
            ChatIntent.SERING_MASALAH to Regex("\\b(?:paling|sering|banyak|terbanyak|berapa|kali|langganan|daftar|apa)\\b"),
            ChatIntent.SERING_LOKASI to Regex("\\b(?:paling|sering|banyak|terbanyak|berapa|kali|mana|dimana|daftar)\\b"),
            ChatIntent.TERLAMA to Regex("\\b(?:lama|terlama|lambat|tertua)\\w*"), ChatIntent.RATA_LAMA to Regex("\\b(?:rata|lama|lamanya|berapa|cepat|total|jumlah|downtime)\\w*"),
            ChatIntent.TUNGGU_PART to Regex("part|tunggu|barang|spare"), ChatIntent.BANDING to Regex("banding|beda|lebih|turun|naik|daripada|sama")
        )
        private val ASKED = Regex("\\b(?:apa|apakah|siapa|mana|dimana|berapa|kapan|kenapa|mengapa|bagaimana|gimana|tampilkan|lihat|sebutkan|cek|daftar|tolong)\\b")
        private val LEARNED = Regex(
            "\\b(?:kamu|asisten)\\b.{0,16}\\b(?:pintar|cerdas|pinter) (?:tidak|gak|ga|nggak|enggak|kah|atau tidak)\\b|\\b(?:apa|apa saja|sebutkan|jelaskan|ceritakan) (?:saja )?(?:yang )?(?:sudah |telah )?(?:kamu |asisten )(?:sudah |telah )?(?:pelajari|belajar)\\b|" +
                "\\b(?:apa|sebutkan|jelaskan)\\b.*\\byang (?:sudah |telah )?(?:kamu |saya )?(?:sudah |telah )?(?:pelajari|ajarkan|ajari)\\b.*\\b(?:dari saya|dariku|ke kamu|selama ini|sejauh ini)\\b"
        )
        private val SHEET = Regex("\\b(?:major|sub ?component|sub|reason|code|kode|komponen|component)\\b")
        private val IS_BD = Regex("\\b(?:dihitung|terhitung|termasuk|masuk|itu|dianggap|disebut|tergolong|jadi) (?:bd|breakdown) (?:tidak|bukan|gak|ga|nggak|enggak|kah|atau (?:tidak|bukan|standby))\\b")
        private val HOW_MANY = Regex("\\bberapa (?:orang|mekanik)\\b.*\\b(?:lapor|melapor|kirim|mengirim|kerja|bekerja|mengerjakan)\\b")

        /** "laporan saya tidak dibaca atasan": keluhannya tentang orang lain, bukan tentang jawaban asisten. */
        private val OTHERS = Regex("\\b(?:atasan|pengawas|bos|mekanik|operator|driver|teman|rekan|dia|mereka|orang|istri|suami|anak|grup)\\b")
        const val TEACH_IT = "Ajari jawabannya"
        const val COPY = ChatDraft.COPY

        private const val CLEAR = 0.8f

        /** Maksud untuk cerita dan obrolan, bukan pertanyaan tentang laporan. */
        private val STORY = setOf(ChatIntent.PESAN, ChatIntent.CURHAT, ChatIntent.CANDA, ChatIntent.LUAR, ChatIntent.KABAR)
        private val OPINION = Regex(
            "\\b(?:menurut (?:kamu|anda|mu)|menurutmu|lebih baik|mending|enakan|enaknya|sebaiknya|bagusnya|saran(?:nya)?|pendapat(?:mu)?|(?:bagaimana|gimana|cara) (?:supaya|agar)|harus (?:saya|aku|kita) (?:lakukan|bilang|jawab|buat|jelaskan)|(?:saya|aku) harus (?:bagaimana|gimana))\\b|\\bcara (?:bicara|berbicara|ngomong|menegur|negur|menghadapi|hadapi|menyampaikan|meminta|minta|menolak|menagih|mengajak|membujuk)\\b|\\bkenapa (?:ya|sih)\\b.*\\b(?:orang|mekanik|mereka|dia|operator|teman)\\b"
        )

        private val GENERAL = Regex("\\b(?:beda|bedanya|perbedaan|perbedaannya|fungsi|fungsinya|gunanya|kapasitas|kapasitasnya|ukuran|ukurannya|beratnya|merek|merk|buatan|kelebihan|kekurangan|cara kerja|bagaimana kerja|sejarah|penemu)\\b")
        private const val PEOPLE_WORDS = "teman|teman-teman|kawan|rekan|operator|mekanik|driver|sopir|orang|ada yang|anak buah|helper|karyawan|kaki|kakinya|tangan|tangannya|jari|jarinya"
        private const val HURT = "kecelakaan|terjepit|kejepit|tertabrak|ketabrak|tertimpa|ketimpa|terlindas|terluka|tersetrum|kesetrum|pingsan|tidak sadar|jatuh dari|terbalik di dalam"
        private val EMERGENCY = Regex("\\b(?:$PEOPLE_WORDS)\\b.{0,40}\\b(?:$HURT)\\b|\\b(?:$HURT)\\b.{0,25}\\b(?:$PEOPLE_WORDS)\\b")
        /** Bagiannya bermasalah; "kenapa bannya enam di belakang" bukan menanyakan kerusakan. */
        private val FAILING = Regex(
            "\\b(?:bocor|rembes|pecah|blong|panas|overheat|macet|mati|rusak|kerusakan|slip|selip|bunyi|berisik|getar|bergetar|goyang|asap|berasap|aus|habis|lemah|lemot|low power|ngempos|putus|retak|patah|sobek|kempes|gundul|susah|sulit|berat|keras|error|alarm|nyala|" +
                "turun|naik|boros|kotor|tersumbat|mampet|longgar|lepas|copot|hilang|drop|kurang|tekor|soak|jebol|bengkok|miring|kendor|kendur|ngadat|mogok|bermasalah|masalah|problem|trouble|cek|dicek|tidak (?:bisa|mau|kuat|normal|ada|jalan|naik|turun))\\b"
        )
        private val CAUSE = Regex("\\b(?:kenapa|knp|mengapa|sebab|penyebab|sebabnya|penyebabnya|cek|dicek|periksa|diperiksa|gejala|tanda|solusi|solusinya|diapakan|apanya|ngecek)\\b")

        /** Maksud yang jawabannya pasti walaupun tidak menyebut hal dari laporan. */
        private val EXACT = setOf(ChatIntent.HITUNG, ChatIntent.WAKTU, ChatIntent.TERIMA_KASIH, ChatIntent.OKE, ChatIntent.PAMIT, ChatIntent.SAPA, ChatIntent.MAU_TANYA, ChatIntent.SIAPA_KAMU, ChatIntent.LUPAKAN, ChatIntent.SALIN, ChatIntent.KELUHAN, ChatIntent.BISA_APA)

        /** Tentang asistennya sendiri dan obrolan ini: hanya jawaban yang disusun aplikasi yang benar. */
        private val ABOUT_ME = setOf(ChatBank.Live.BISA_APA, ChatBank.Live.SIAPA, ChatBank.Live.ULANGI, ChatBank.Live.TENTANG_SAYA, ChatBank.Live.PAHAM)

        /** Topik yang balasannya selalu dipakai apa adanya: tentang aplikasinya, dan saat pengguna sedang susah. */
        private val AS_IS = setOf(
            "sedih", "marah", "stres", "takut", "sendiri", "sakit", "duka", "musibah", "ngantuk", "siapa-kamu", "nama-kamu", "pembuat", "ai-apa", "manusia", "rahasia", "internet", "arsip", "ingat-apa", "belum-dibaca", "baterai", "ajar-balasan", "belajar-edit",
            "presiden", "berita", "bola", "harga", "jadwal-sholat", "cuaca", "input-benar", "format-bd", "format-rfu", "format-continue", "kapan-pulang", "hp-hilang", "lambat", "kamu-capek", "mekanik-tercepat",
            // Tentang aplikasinya sendiri: jawabannya pasti, jadi tidak ditulis ulang.
            "keluarga-anda", "beda-ai", "belajar-obrolan", "salah-jenis", "salah-baca", "alarm", "telepon", "buka-wa",
            "tema", "warna-laporan", "perlu-cek-arti", "jam-beda", "penonton-status", "iphone", "ukuran", "otak-matikan", "salin-kenapa", "excel", "dua-hp", "bagikan", "atasan-pasang", "chat-rahasia", "resmi", "gratis", "notif-wa", "fitur-aplikasi",
            "untung-aplikasi", "beda-halaman", "cari-laporan", "kembalikan", "hapus-arsip", "lihat-media", "status-orang", "balas-otomatis", "izin-aksesibilitas", "izin-notifikasi", "bahasa-aplikasi", "arsip-kosong", "lama-shift", "produksi"
        )
        private val COPY_IT = Regex("^(?:oke |iya |tolong )*salin(?: (?:itu|ini|saja|balasan|jawab|pesan|teks|kalimat))*$")
        private val FORGET_NOTES = Regex("^(?:tolong )?(?:hapus|lupa|bersih) (?:semua )?catat")
        private val EMOJI: List<Pair<List<String>, String>> = listOf(
            listOf("😂", "🤣", "😄", "😆", "😁", "😅", "😹") to "ketawa", listOf("😢", "😭", "😔", "😞", "🥺", "💔") to "sedih", listOf("😡", "🤬", "😠", "👿") to "marah", listOf("😴", "🥱") to "ngantuk",
            listOf("❤", "🥰", "😍", "😘", "💕") to "sayang", listOf("🙏") to "sama-sama", listOf("👍", "👌", "✅", "💪", "🔥", "🫡", "👏") to "siap"
        )
        private val STARTERS = setOf("kalau", "bagaimana", "terus", "lalu", "yang", "dan", "untuk", "khusus", "kalo")
        private val MEANING = Regex("\\b(?:itu apa|apa itu|arti|artinya|apa arti|kepanjangan|singkatan|maksud)\\b")
        private val ALL_READY = Regex("(?:semua|seluruh) (?:unit |alat )?(?:sudah )?(?:rfu|ready|selesai|jalan|normal|beres)|(?:rfu|ready|selesai|beres) semua")
        private val TIRED = Regex("^(?:saya |lagi |masih |iya |aduh |badan |sudah |pak |sangat )*(?:capek|cape|lelah|ngantuk|bosan|jenuh|lapar|haus|sedih|stres|stress|galau|bete|kesal|pusing)\\b")
        private val KEPT = Regex("\\b(hilang|hapus|update|uninstall|bagikan|dibagikan|bagi|pindah|ganti hp|atasan)\\b")
        private val PANTUN = Regex("\\bpantun", RegexOption.IGNORE_CASE)
        private val TAUGHT = Regex("\\b(?:ajari|ajarkan|ajarin|diajari|diajarkan|mengajari|pelajaran|pelajarannya|dipelajari|mempelajari|latihannya|belajar)\\b", RegexOption.IGNORE_CASE)
        private val LOST = Regex("\\b(?:hilang|menghilang|terhapus|lenyap|dari awal|dari nol|mengulang|ulang lagi)\\b", RegexOption.IGNORE_CASE)
        /** "saya mau belajar excel dari nol": penggunanya yang belajar, bukan asistennya. */
        private val SELF = Regex("\\b(?:saya|aku|gue|gw) (?:mau|ingin|pengen|pingin|lagi|sedang|baru|harus|mulai|masih)? ?(?:belajar|latihan)\\b", RegexOption.IGNORE_CASE)
        private val DAMAGE = Regex("\\b(?:kerusakan|masalah|problem|trouble|keluhan)", RegexOption.IGNORE_CASE)
        private val URGENT = Regex("\\b(?:(?:di)?perhatikan|prioritas(?:kan)?|(?:di)?(?:dahulu|dulu)kan|urgent|genting|mendesak)\\b")
        private val DOUBTED = Regex("^(?:yakin|kamu yakin|serius|masa|masa sih|benar kah|benarkah|beneran|apa benar|dari ?mana (?:kamu |anda )?(?:tahu|tau|dapat|datanya)|(?:kamu |anda )?(?:tahu|tau) dari ?mana|sumbernya|datanya dari ?mana)\\b")
        private val MORE_ASK = Regex("^(?:apa lagi|terus apa|lalu apa|terus apa lagi)\\b")
        private val YOU = Regex("\\b(?:kamu|anda|kau|asisten|namamu)\\b")
        private val WHO = Regex("^(?:coba |tolong )?siapa(?: sih| itu| nama)? (?:pak |bang |mas |bu )?([a-z][a-z .']{2,30}?)(?: itu| sih| ya)?[?. ]*$")
        private val SHARING = Regex("^(?!.*\\bhilang\\b).*\\b(?:bagaimana|cara|caranya|mau|ingin|bisa|bisakah|boleh|tolong)\\b.*\\b(?:bagikan|bagi|membagikan|berbagi|share|kirim|mengirim|atasan|teman|hp lain)\\b")
        private val PRAISE = Regex("\\b(?:pintar|hebat|keren|mantap|mantul|bagus|cerdas|jago|canggih)\\b")
        private val ASPECT = Regex("\\b(kenapa|siapa|mekanik|dimana|lokasi|kapan|hm|problem|tindakan|diapakan|menunggu|riwayat|statusnya|status|selesai|rfu|ready)\\b|berapa lama|sudah lama|di mana|jam berapa|berapa jam|sejak kapan|berapa kali|ganti apa")
        private val MORE = Regex("^(?:tampil |lihat |coba )*(?:lagi|lainnya|yang lain|selanjutnya|sisanya|sisa|terus|lanjut|semua|yang lainnya)(?: \\?)?$")
        private val YES = Regex("^(?:iya|oke|betul|benar|masuk|masuk saja|boleh|silakan|keluar|keluarkan|laporan|setuju|lanjut|siap)\\b")
        private val DELETE = Regex("^(?:tolong |coba |mohon )?(?:hapus|buang|hilangkan|keluarkan|delete)\\b")
        private val NO = Regex("^(?:tidak|bukan|jangan|batal|belum)\\b")
        private val CANCEL = Regex("^(?:batal|tidak jadi|tidak|jangan)\\b")
        private val SMALL = setOf("kalau", "bagaimana", "yang", "untuk", "terus", "lalu", "dan", "itu", "tadi", "ada", "dengan", "di", "dari", "saja", "coba", "lihat", "tampil", "apa", "berapa", "nya", "kah", "sih", "dong", "iya", "pak", "bos", "ini", "unit", "laporan", "khusus", "sama", "juga", "sudah", "?", "pada", "waktu", "halo", "nah", "oke")
        private val TEACH_WORDS = setOf("kata", "berisi", "isi", "anggap", "catat", "baca", "ambil", "abaikan", "buang", "singkirkan", "urusan", "tugas", "operasional", "seperti", "contoh", "pesan", "adalah", "termasuk", "berarti", "harusnya", "seharusnya", "model", "stop", "usah", "kalimat", "tulisannya", "masukkan", "laporan", "baru", "manual", "tambah")
        private val DELETE_WORDS = setOf("hapus", "hilang", "hilangkan", "buang", "keluar", "keluarkan", "delete", "terakhir", "terbaru", "semua", "salah")
        private val TERM_WORDS = setOf(
            "apa", "itu", "arti", "artinya", "maksud", "kepanjangan", "kepanjangannya", "singkatan", "singkatannya", "dari", "fungsi", "fungsinya", "jelas", "tentang", "soal", "saya", "belum", "tidak", "tahu", "mengerti", "istilah", "yang", "dimaksud", "beda", "bedanya", "perbedaan", "dan", "dengan", "sama", "guna", "gunanya",
            "kegunaan", "definisi", "iya", "sih", "dong", "pak", "tolong", "coba", "mau", "tanya", "kah", "untuk", "adalah", "ini"
        )
        private val PAGES = mapOf(
            "buka pembaca" to ChatAction.Page.READER, "buka cek laporan" to ChatAction.Page.REPORTS, "buka pesan grup" to ChatAction.Page.REPORTS, "buka laporan" to ChatAction.Page.SHEET_BOOK, "buka pengetahuan" to ChatAction.Page.KNOWLEDGE, "lihat yang dipelajari" to ChatAction.Page.LEARNED, "yang sudah dipelajari" to ChatAction.Page.LEARNED,
            "cara membukanya" to ChatAction.Page.HIDDEN, "bagikan aplikasi" to ChatAction.Page.SHARE, "buka pengaturan laporan" to ChatAction.Page.REPORT_SETTINGS, "buka perkembangan" to ChatAction.Page.PROGRESS,
            "buka posisi unit" to ChatAction.Page.UNITS, "buka posisi dan hm" to ChatAction.Page.UNITS, "buka daftar posisi" to ChatAction.Page.UNITS,
            "buka pantauan" to ChatAction.Page.SHEET, "buka cek sheet" to ChatAction.Page.SHEET, "buka temuan awal" to ChatAction.Page.SHEET, "buka sheet" to ChatAction.Page.SHEET_BOOK, "buka isi sheet" to ChatAction.Page.SHEET_BOOK, "buka laporan sheet" to ChatAction.Page.SHEET_BOOK,
            "buka pesan" to ChatAction.Page.MESSAGES
        )

        // ---------------------------------------------------------------- kalimat sesudah pekerjaannya selesai

        /** Sapaan pembuka. [first] = belum pernah mengobrol, jadi sekalian dijelaskan caranya. */
        fun greet(f: ChatFacts, m: ChatMemory, first: Boolean): ChatReply {
            val talk = ChatTalk(f, m)
            return if (first) talk.welcome() else talk.hello()
        }

        /** [similar] = pesan lain yang ikut pindah karena pelajaran ini; [clearReport] = pesannya sendiri tetap dibaca laporan. */
        fun taught(texts: List<String>, report: Boolean, similar: Int, clearReport: Boolean, m: ChatMemory): ChatReply {
            val what = if (texts.size == 1) "pesan seperti itu" else "${texts.size} contoh itu"
            // Satu contoh laporan yang belum ada di HP: sekalian ditawarkan untuk dimasukkan.
            val offer = texts.singleOrNull()?.takeIf { report && similar == 0 }
            return ChatReply(
                "Saya ingat, $what ${if (report) "laporan" else "bukan laporan"}." + (if (similar > 0) " $similar pesan yang tersimpan ikut ${if (report) "masuk ke Cek laporan" else "pindah ke Disaring"}." else "") +
                    (if (!report && clearReport) " Pesan yang jelas tertulis BD atau RFU tetap saya masukkan, supaya tidak ada laporan yang hilang." else " Berlaku mulai pesan berikutnya."),
                chips = (if (offer != null) listOf("Ya, masukkan", "Tidak") else emptyList()) + listOf("Batalkan yang tadi") + (if (report) emptyList() else listOf("Ayo latihan")),
                after = offer?.let { "Mau sekalian saya masukkan ke Cek laporan?" }, memory = m.copy(pending = offer?.let { ChatPending.Insert(it) })
            )
        }

        fun inserted(read: Int, reports: Int, group: String): ChatReply = ChatReply(
            when {
                reports > 0 -> "$reports laporan masuk ke Cek laporan, dari grup $group." + (if (read > reports) " ${read - reports} pesan lain bukan laporan atau sudah pernah masuk." else "")
                else -> "Tidak ada yang baru. Laporannya sudah pernah masuk dari grup $group."
            }, chips = listOf("Buka Cek laporan")
        )

        fun copied(count: Int): ChatReply = ChatReply("$count laporan disalin. Tinggal ditempel di alat Base Control.", chips = listOf("Batalkan yang tadi"))
        fun removed(count: Int): ChatReply = ChatReply("$count pesan dikeluarkan dari Cek laporan, dan saya ingat untuk pesan yang mirip.", chips = listOf("Batalkan yang tadi"))
        fun deleted(count: Int): ChatReply = ChatReply(if (count == 1) "Laporannya dihapus." else "$count laporan dihapus.", chips = listOf("Batalkan yang tadi"))
        fun undone(what: String?): ChatReply = ChatReply(if (what == null) "Tidak ada yang bisa dibatalkan." else "$what dibatalkan.")
        fun practice(itemId: Long, text: String, sender: String, left: Int, m: ChatMemory, first: Boolean): ChatReply = ChatReply(
            (if (first) "Boleh. Saya tunjukkan pesan yang saya ragukan, Anda jawab laporan atau bukan." else "Terima kasih.") + "\n\n\"${text.take(400)}\"\n$sender", chips = listOf("Ya, laporan", "Bukan laporan", "Lewati", "Cukup"),
            after = if (left > 1) "Masih ada ${left - 1} lagi sesudah ini." else null, memory = m.copy(pending = ChatPending.Practice(itemId, text))
        )

        /** Latihan untuk laporan yang unitnya salah ketik dan belum dikenal. */
        fun practiceUnit(itemId: Long, text: String, sender: String, note: String, options: List<String>, left: Int, m: ChatMemory, first: Boolean): ChatReply = ChatReply(
            (if (first) "Boleh. Yang ini pasti laporan, tetapi unitnya belum jelas." else "Terima kasih. Yang ini unitnya belum jelas.") + "\n\n\"${text.take(400)}\"\n$sender", chips = options + listOf("Tanpa unit", "Lewati", "Cukup"),
            after = note.replaceFirstChar { it.uppercase() } + ". Pilih, atau ketik kodenya." + if (left > 1) " Masih ada ${left - 1} lagi sesudah ini." else "", memory = m.copy(pending = ChatPending.Unit(itemId))
        )

        fun notUnit(typed: String, itemId: Long, m: ChatMemory): ChatReply = ChatReply("\"$typed\" bukan kode unit yang saya kenal. Contoh: DT 901.", chips = listOf("Tanpa unit", "Lewati"), memory = m.copy(pending = ChatPending.Unit(itemId)), understood = false)

        /** [entry] = ejaan yang diingat, "exka=ex"; [reread] = laporan tersimpan yang ikut terbaca. */
        fun spelled(entry: String, reread: Int): ChatReply {
            val left = entry.substringBefore('=')
            val right = entry.substringAfter('=').uppercase().replace("/", " atau ")
            return ChatReply("Saya ingat: \"$left\" berarti $right." + (if (reread > 0) " $reread laporan yang tersimpan ikut terbaca." else " Berlaku untuk semua nomor."), chips = listOf("Batalkan yang tadi", "Lihat yang dipelajari"))
        }

        fun practiceDone(answered: Boolean): ChatReply = ChatReply(
            if (answered) "Sudah habis, terima kasih. Jawaban Anda langsung berlaku untuk pesan yang mirip." else "Tidak ada pesan yang saya ragukan sekarang. Kalau ada, saya tanyakan.", chips = listOf("Seberapa pintar kamu sekarang?", "Rekap shift ini")
        )

        fun replyTaught(question: String, answer: String): ChatReply =
            ChatReply("Siap, saya ingat. Kalau Anda tulis \"$question\", saya jawab \"$answer\".", chips = listOf("Batalkan yang tadi", "Yang sudah dipelajari"))

        fun gone(m: ChatMemory): ChatReply = ChatReply("Laporannya sudah tidak ada, jadi tidak ada yang diubah.", memory = m)

        fun kindChanged(unit: String?, kind: com.messagevault.app.core.bd.BdIntent, similar: Int): String =
            "${unit ?: "Laporan itu"} sekarang ${ChatEdit.name(kind)}, dan saya ingat untuk pesan yang mirip." + if (similar > 0) " $similar laporan serupa ikut diganti." else ""

        fun fieldChanged(unit: String?, part: com.messagevault.app.core.bd.BdPart, value: String, learned: Boolean): String =
            "${part.label} ${unit ?: "laporan itu"} sekarang $value." + if (learned) " Sekalian saya pelajari." else ""

        /** Sesudah laporannya dibetulkan lewat obrolan: ditunjukkan hasilnya. [copied] = sudah telanjur disalin ke sheet. */
        fun edited(done: String, records: List<com.messagevault.app.core.bd.BdRecord>, copied: Boolean, m: ChatMemory): ChatReply = ChatReply(
            done, records.take(4).map { r ->
                ChatLine(
                    r.unit ?: "Unit ?", listOfNotNull(r.category.label, r.problem, r.action, r.start?.let { "mulai $it" }, r.finish?.let { "selesai $it" }, r.location, r.mechanic?.let { "mekanik $it" }).joinToString(" · ").replace('\n', ' ').take(160), r.status, r.itemId
                )
            }, listOf("Batalkan yang tadi"), memory = m.copy(units = records.mapNotNull { it.unit }.distinct().take(4).ifEmpty { m.units }),
            after = if (copied) "Laporan ini sudah pernah disalin, jadi betulkan juga di sheet." else null
        )

        fun askGroup(text: String, titles: List<String>, m: ChatMemory): ChatReply = ChatReply("Pesan ini dari grup mana?", chips = titles.take(6), memory = m.copy(pending = ChatPending.Group(text, titles.take(6))))
    }
}
