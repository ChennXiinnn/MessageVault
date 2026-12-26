package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdStory
import java.time.Instant
import java.util.Locale

/** Menjawab dari pengetahuan membalas ([ChatBank]): mengisi kalimatnya dengan nama, waktu, dan keadaan shift, atau menyusun jawabannya dari laporan. */
internal class ChatCompanion(private val f: ChatFacts, private val m: ChatMemory, private val talk: ChatTalk) {
    private val clock = Instant.ofEpochMilli(f.now).atZone(f.zone)

    fun answer(topic: ChatBank.Topic): ChatReply {
        val next = m.copy(topic = topic.parent ?: topic.name, topicTurn = m.turn)
        val base = topic.withBrain.takeIf { f.brain && it.isNotEmpty() }.orEmpty().ifEmpty { topic.replies }.takeIf { it.isNotEmpty() }?.let { list -> list[Math.floorMod(m.turn * 5 + clock.minute, list.size)] }?.let(::fill)
        val live = when (topic.live) {
            null -> null
            ChatBank.Live.KERJAAN -> work()
            ChatBank.Live.KEADAAN -> ChatReply(talk.state(), chips = listOf("Unit apa yang masih BD?"))
            ChatBank.Live.TERBARU -> latest()
            ChatBank.Live.TERPARAH -> worst()
            ChatBank.Live.PAMIT -> talk.bye()
            ChatBank.Live.PAHAM -> understood()
            ChatBank.Live.ULANGI -> again()
            ChatBank.Live.BISA_APA -> talk.can()
            ChatBank.Live.SIAPA -> talk.who()
            ChatBank.Live.SAPA -> talk.hello()
            ChatBank.Live.LUCU -> talk.joke()
            ChatBank.Live.JAM -> talk.time(ChatWords.read(m.asked.orEmpty()))
            ChatBank.Live.TENTANG_SAYA -> aboutUser()
            ChatBank.Live.BAGIKAN -> talk.sharing()
            ChatBank.Live.TANYA_NAMA -> if (f.me.name == null) ChatReply("", memory = next.copy(pending = ChatPending.Name)) else ChatReply("Kalau Anda, saya sudah kenal: ${f.me.name}.")
            ChatBank.Live.TEBAKAN -> riddle()
            ChatBank.Live.PANTUN -> talk.joke(rhyme = true)
            ChatBank.Live.KELUHAN -> null
        }
        if (live == null) return ChatReply(base.orEmpty(), chips = topic.chips, memory = next)
        return live.copy(
            text = listOfNotNull(base, live.text.takeIf { it.isNotEmpty() }).joinToString(" "), chips = topic.chips.ifEmpty { live.chips },
            memory = live.memory.let { l -> if (l.turn == 0) next else l.copy(topic = next.topic, topicTurn = next.topicTurn) }
        )
    }

    private fun fill(s: String): String {
        val part = when (clock.hour) {
            in 4..10 -> "pagi"
            in 11..14 -> "siang"
            in 15..17 -> "sore"
            else -> "malam"
        }
        val open = f.open.size
        return s.replace("{,nama}", f.me.name?.let { ", $it" }.orEmpty()).replace("{Waktu}", part.replaceFirstChar { it.uppercase() }).replace("{waktu}", part).replace("{keadaan}", talk.state())
            .replace("{sisa}", talk.left()).replace("{jam}", "%02d.%02d".format(clock.hour, clock.minute)).replace("{shift}", if (clock.hour in 7..18) "Shift 1" else "Shift 2")
            .replace("{bd}", if (open == 0) "tidak ada unit yang tercatat BD" else "$open unit belum RFU").replace("{bot}", f.me.bot ?: "asisten Anda")
    }

    // ------------------------------------------------------------------ disusun dari laporan

    /** Yang sebaiknya dikerjakan sekarang, yang paling mendesak dulu. */
    fun work(): ChatReply {
        val items = ArrayList<Pair<ChatLine, String>>()
        fun add(title: String, detail: String, chip: String) { items += ChatLine(title, detail, plate = false) to chip }
        val checks = f.checks.filter { f.now - it.sentAt < DAY }
        val lacking = f.sure.filter { !it.copied && f.lacking(it).isNotEmpty() }
        val waiting = f.sure.filter { !it.copied }
        if (checks.isNotEmpty()) add("Periksa ${checks.size} pesan yang meragukan", "Belum ikut disalin sampai Anda pastikan.", "Ayo latihan")
        if (lacking.isNotEmpty()) add("Lengkapi ${lacking.size} laporan", lacking.take(3).joinToString("; ") { r -> "${r.unit ?: "tanpa unit"} belum ada ${f.lacking(r).joinToString(", ") { it.label.lowercase(Locale.ROOT) }}" }, "Buatkan pesan minta laporan dilengkapi")
        if (waiting.isNotEmpty()) add("Salin ${waiting.size} laporan ke Base Control", "Yang terbaru ${waiting.first().unit ?: "tanpa unit"}, ${BdStory.clock(waiting.first().sentAt, f.zone)}.", "Laporan yang belum disalin")
        f.open.firstOrNull { it.duration(f.now) >= 4 * HOUR }?.let { e -> add("Tanyakan kabar ${e.unit}", "Sudah berhenti ${BdStory.duration(e.duration(f.now))}" + (e.waiting?.let { ", menunggu $it" } ?: "") + ".", "${e.unit} kenapa?") }
        if (endsSoon()) add("Siapkan serah terima", "Shift ini tinggal ${talk.left()} lagi.", "Rekap shift ini")
        if (items.isEmpty()) return ChatReply("Tidak ada yang mendesak. ${talk.state()}", chips = listOf("Rekap shift ini", "Unit yang paling sering BD"))
        return ChatReply(if (items.size == 1) "Yang perlu dikerjakan sekarang tinggal satu:" else "Kerjakan berurutan dari atas:", items.map { it.first }, items.map { it.second }.distinct().take(3))
    }

    private fun endsSoon(): Boolean = clock.toLocalTime().let { t -> t.hour == 5 && t.minute >= 30 || t.hour == 6 || t.hour == 17 && t.minute >= 30 || t.hour == 18 }

    private fun latest(): ChatReply {
        val list = f.sure.take(3)
        if (list.isEmpty()) return ChatReply("Belum ada laporan yang masuk.", chips = listOf("Kenapa laporan tidak masuk?"))
        val r = list.first()
        val ago = BdStory.duration(f.now - r.sentAt)
        return ChatReply(
            "Yang terbaru ${r.unit ?: "laporan tanpa unit"} ${r.category.label}, dikirim ${r.sender} jam ${BdStory.clock(r.sentAt, f.zone)} ($ago lalu).",
            list.map { ChatLine(it.unit ?: "Unit ?", "${it.text.replace('\n', ' ').take(110)} · ${it.sender} ${BdStory.clock(it.sentAt, f.zone)}", it.status, it.itemId) },
            listOfNotNull(r.unit?.let { "$it kenapa?" }, "Rekap shift ini"), memory = m.copy(units = listOfNotNull(r.unit), rest = emptyList())
        )
    }

    /** Yang paling perlu diperhatikan: yang paling lama berhenti dan yang paling sering berulang, dengan alasannya. */
    private fun worst(): ChatReply {
        val long = f.open.maxByOrNull { it.duration(f.now) }
        val often = f.episodes.groupBy { it.unit }.maxByOrNull { it.value.size }?.takeIf { it.value.size > 1 }
        if (long == null && often == null) return ChatReply("Dari laporan yang ada, tidak ada unit yang BD lama atau berulang.", chips = listOf("Rekap shift ini"))
        val parts = listOfNotNull(
            long?.let { e -> "Kalau dilihat dari lamanya, ${e.unit}: sudah berhenti ${BdStory.duration(e.duration(f.now))}, ${e.why.replace('\n', ' ').replaceFirstChar { c -> c.lowercase() }}" + (e.waiting?.takeIf { _ -> e.problem != null }?.let { ", menunggu $it" } ?: "") + "." },
            often?.let { (u, e) -> "Kalau dilihat dari seringnya, $u: ${e.size} kali BD" + (e.mapNotNull { it.problem }.distinct().take(2).takeIf { it.isNotEmpty() }?.joinToString(" dan ", " karena ") { it.replace('\n', ' ').lowercase(Locale.ROOT) } ?: "") + "." }
        )
        val units = listOfNotNull(long?.unit, often?.key).distinct()
        return ChatReply(parts.joinToString(" "), chips = units.map { "$it kenapa?" } + "Unit yang paling lama BD", memory = m.copy(units = units, rest = emptyList()))
    }

    private fun understood(): ChatReply {
        val about = m.units.takeIf { it.isNotEmpty() }?.joinToString(" dan ") ?: m.intent?.ask?.trimEnd('?')?.replaceFirstChar { it.lowercase() }
        return if (about == null) ChatReply("Tulis saja maksudnya, nanti saya bilang kalau ada yang belum saya tangkap.", chips = listOf("Kamu bisa apa saja?"))
        else ChatReply("Yang saya tangkap, kita sedang membahas $about. Kalau bukan itu, tulis dengan kalimat lain.", chips = listOf("Kamu bisa apa saja?"))
    }

    private fun again(): ChatReply = m.said?.let { ChatReply(it, m.saidLines) } ?: ChatReply("Belum ada yang saya katakan sebelumnya.")

    private fun aboutUser(): ChatReply {
        val me = f.me
        val name = me.name?.let { "Nama Anda $it." }
        if (name == null && me.notes.isEmpty()) return ChatReply("Saya belum tahu nama Anda. Tulis saja, misalnya \"nama saya Budi\".", memory = m.copy(pending = ChatPending.Name))
        return ChatReply(
            listOfNotNull(name ?: "Nama Anda belum saya tahu.", if (me.notes.isEmpty()) null else "Yang Anda titipkan:").joinToString(" "),
            me.notes.asReversed().take(ChatAnswers.PAGE).map { n -> ChatLine(BdStory.clock(n.at, f.zone) + " " + Instant.ofEpochMilli(n.at).atZone(f.zone).let { "${it.dayOfMonth}/${it.monthValue}" }, n.text, plate = false) },
            if (me.notes.isEmpty()) emptyList() else listOf("Hapus catatan saya")
        )
    }

    // ------------------------------------------------------------------ tebak-tebakan

    private fun riddle(): ChatReply {
        val i = Math.floorMod(m.turn * 7 + clock.dayOfYear + clock.minute, RIDDLES.size)
        return ChatReply(RIDDLES[i].first, chips = listOf("Menyerah"), memory = m.copy(pending = ChatPending.Riddle(i), topic = "game", topicTurn = m.turn))
    }

    fun riddleAnswer(i: Int, text: ChatText): ChatReply? {
        val (_, answer, key) = RIDDLES[Math.floorMod(i, RIDDLES.size)]
        if (key.containsMatchIn(text.original.lowercase(Locale.ROOT))) return ChatReply("Betul! $answer", chips = listOf("Tebakan lagi", "Unit apa yang masih BD?"), memory = m)
        val short = text.words.count { it != "?" } <= 6 && text.tokens.none { it.kind == com.messagevault.app.core.bd.BdTokenKind.UNIT }
        return if (short) ChatReply("Jawabannya: $answer", chips = listOf("Tebakan lagi", "Unit apa yang masih BD?"), memory = m) else null
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        val RIDDLES = listOf(
            Triple("Unit apa yang paling sopan?", "Dozer, karena selalu mendorong dari belakang tanpa menyalip.", Regex("dozer|doser|buldoser")),
            Triple("Kenapa dump truck tidak bisa menyimpan rahasia?", "Karena isinya selalu ditumpahkan.", Regex("tumpah|dumping|dibuang")),
            Triple("Benda apa yang makin banyak diambil, makin besar?", "Lubang.", Regex("lubang|lobang")),
            Triple("Apa yang selalu datang tetapi tidak pernah sampai?", "Besok.", Regex("besok|hari esok")),
            Triple("Apa yang punya gigi tetapi tidak bisa menggigit makanan?", "Bucket excavator. Gigi gear juga boleh.", Regex("bucket|baket|gear|sisir|gergaji|exca|exa")),
            Triple("Naik tidak pernah turun, apa itu?", "HM unit. Umur juga boleh.", Regex("\\bhm\\b|umur|usia|hour")),
            Triple("Kenapa mekanik tidak takut hantu?", "Karena sudah biasa menangani yang tidak bergerak tetapi berbunyi.", Regex("bunyi|bergerak|unit")),
            Triple("Aku berputar terus tetapi tidak pernah pusing. Siapa aku?", "Ban. Roda gila juga boleh.", Regex("\\bban\\b|roda|velg|kipas|fan")),
            Triple("Makin panas makin dicari orang shift malam, apa itu?", "Kopi.", Regex("kopi|teh")),
            Triple("Apa bedanya unit RFU dengan gajian?", "RFU ditunggu pengawas, gajian ditunggu semua orang.", Regex("tunggu|semua")),
            Triple("Punya kunci tetapi tidak bisa membuka pintu rumah, apa itu?", "Kotak perkakas mekanik.", Regex("toolbox|tool|mekanik|perkakas|kunci")),
            Triple("Diisi malah ringan, dikosongkan malah berat kerjanya. Apa itu?", "Tangki solar: kalau kosong, unitnya harus didorong.", Regex("solar|tangki|bensin|fuel"))
        )
    }
}
