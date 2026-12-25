package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdStatus
import java.util.Locale

/** Yang diubah pada satu laporan lewat obrolan. */
sealed interface ChatChange {
    /** Unitnya sebenarnya [typed]. */
    data class Unit(val typed: String) : ChatChange
    data class Kind(val kind: BdIntent) : ChatChange
    data class Field(val part: BdPart, val value: String) : ChatChange
}

/**
 * Membetulkan laporan dengan kalimat biasa: "DT 901 seharusnya DT 910", "ubah DT 907 jadi RFU", "jam mulai DT 910 harusnya 12.30",
 * "problemnya bukan overheat tapi low power". Yang diubah selalu laporan terakhir unit itu, ditunjukkan hasilnya, dan bisa dibatalkan.
 */
internal class ChatEdit(private val f: ChatFacts, private val typed: String, private val text: ChatText, private val m: ChatMemory) {
    private val lower = typed.lowercase(Locale.ROOT).replace(Regex("[\"“”]"), " ").replace(Regex("\\s+"), " ").trim()
    private val units: List<String> = text.tokens.filter { it.kind == com.messagevault.app.core.bd.BdTokenKind.UNIT }.mapNotNull { BdFilter.unitCodeOf(it.text, f.prefixes) }
    private val unit = BdFilter.unitPatternFor(f.prefixes)

    fun answer(): ChatReply? {
        if (typed.length > 200 || '\n' in typed || ASKING.containsMatchIn(lower)) return null
        rename()?.let { return it }
        field()?.let { return it }
        kind()?.let { return it }
        return vague()
    }

    // ------------------------------------------------------------------ unitnya

    private fun rename(): ChatReply? {
        // "bukan DT 901 tapi DT 910", "yang benar DT 910 bukan DT 901"
        val denied = NOT.find(lower)?.let { after(it.range.last + 1) }
        val pair = units.distinct()
        if (pair.size == 2 && !FIELD.containsMatchIn(lower) && (denied in pair || VERB.containsMatchIn(lower) && TO.containsMatchIn(lower) || SHOULD.containsMatchIn(lower))) {
            val wrong = denied ?: pair[0]
            return change(wrong, ChatChange.Unit(pair.first { it != wrong }))
        }
        // "ganti DT 903 jadi 905": nomor saja meminjam jenis unitnya.
        if (pair.size == 1) {
            val number = Regex("(?:$TO_WORDS|$SHOULD_WORDS|tapi|bukan) (?:unit |nomor |no )?(\\d{2,4})(?: ya| dong| pak| bos)*[.!]?$").find(lower)?.groupValues?.get(1)
            if (number != null && !FIELD.containsMatchIn(lower) && (VERB.containsMatchIn(lower) || SHOULD.containsMatchIn(lower) || denied != null)) return change(pair[0], ChatChange.Unit(pair[0].substringBeforeLast('-') + "-" + number))
            // "unitnya DT 910", "unitnya salah, harusnya DT 910": yang sedang dibahas.
            if (UNIT_IS.containsMatchIn(lower)) {
                val old = m.units.singleOrNull()?.takeIf { it != pair[0] } ?: return which("Laporan yang mana yang unitnya ${pair[0]}?")
                return change(old, ChatChange.Unit(pair[0]))
            }
        }
        return null
    }

    // ------------------------------------------------------------------ isian

    private fun field(): ChatReply? {
        val name = FIELD.find(lower) ?: return null
        val part = PARTS.first { (words, _) -> words.containsMatchIn(name.value) }.second
        if (!(VERB.containsMatchIn(lower) || ADD.containsMatchIn(lower) || SHOULD.containsMatchIn(lower) || NOT.containsMatchIn(lower) && BUT.containsMatchIn(lower))) return null
        // Nilainya sesudah kata penghubung yang terakhir; "tambahkan mekanik DT 921 Yoga" nilainya sesudah unitnya.
        val link = (BUT.findAll(lower) + TO.findAll(lower) + SHOULD.findAll(lower)).filter { it.range.first > name.range.first }.maxByOrNull { it.range.last }
        // Tanpa "jadi" atau "harusnya", isiannya disebut tepat sesudah perintahnya. "koreksi: hari ini DT 901 BD lagi, mekanik belum datang" kalimat biasa.
        if (link == null && (VERB.find(lower) ?: ADD.find(lower) ?: SHOULD.find(lower))?.let { v -> distance(v.range.last + 1, name.range.first) > 1 } != false) return null
        val from = link?.range?.last ?: maxOf(name.range.last, unit.findAll(lower).lastOrNull()?.range?.last ?: -1)
        val value = original(from + 1)?.trim(' ', ':', '=', ',', '.', '-', '!')?.replace(TAIL, "")?.trim().orEmpty()
        if (value.isEmpty()) return ChatReply("Diisi apa? Tulis misalnya \"${name.value.trim()} ${units.firstOrNull() ?: m.units.firstOrNull() ?: "DT 901"} harusnya ${EXAMPLE[part]}\".", memory = m)
        val clean = if (part == BdPart.MULAI || part == BdPart.SELESAI) clock(value) ?: return ChatReply("Saya butuh jamnya, misalnya 12.30.", memory = m) else value
        val of = units.firstOrNull() ?: m.units.singleOrNull() ?: return which("${part.label} laporan yang mana?")
        // "mekanik belum datang", "mekaniknya tidak ada": bukan nama orang.
        if (part == BdPart.MEKANIK && clean.split(' ').all { w -> ChatWords.known(w) && w.lowercase(Locale.ROOT) !in f.names }) return ChatReply(
            "Nama mekaniknya siapa? Tulis misalnya \"mekanik ${of.replace('-', ' ')} harusnya ${EXAMPLE[part]}\".", memory = m.copy(units = listOf(of))
        )
        return change(of, ChatChange.Field(part, clean))
    }

    /** Banyaknya kata lain di antara perintah dan nama isiannya. */
    private fun distance(from: Int, to: Int): Int =
        if (to <= from) 0 else lower.substring(from, to).replace(unit, " ").split(Regex("[^\\p{L}\\d]+")).count { it.isNotEmpty() && it !in LIGHT }

    private fun clock(s: String): String? {
        val g = Regex("^(?:jam |pukul )?(\\d{1,2})(?:[.:](\\d{2}))?(?: ?(?:wita|wib|wit))?( ?(?:pagi|siang|sore|malam))?$", RegexOption.IGNORE_CASE).find(s)?.groupValues ?: return null
        var hour = g[1].toInt()
        val late = g[3].trim().lowercase()
        if (hour in 1..11 && (late == "sore" || late == "malam" || late == "siang" && hour < 6)) hour += 12
        val minute = g[2].ifEmpty { "00" }.toInt()
        return if (hour > 23 || minute > 59) null else "%02d.%02d".format(hour, minute)
    }

    // ------------------------------------------------------------------ jenisnya

    private fun kind(): ChatReply? {
        val denied = Regex("\\bbukan ($KIND_WORDS)\\b").find(lower)?.groupValues?.get(1)?.let(::kindOf)
        val named = Regex("\\b($KIND_WORDS)\\b").findAll(lower).mapNotNull { kindOf(it.value) }.filter { it != denied }.toList()
        val kind = named.lastOrNull() ?: return null
        val told = VERB.containsMatchIn(lower) && Regex("(?:$TO_WORDS|sebagai|sudah|status(?:nya)?|jenis(?:nya)?|^jadikan .*|^tandai .*) ?(?:sudah |laporan |status |unit )?(?:$KIND_WORDS)\\b").containsMatchIn(lower)
        val should = SHOULD.containsMatchIn(lower) || denied != null
        if (!told && !should) return null
        val of = units.firstOrNull() ?: m.units.singleOrNull() ?: return which("Laporan yang mana yang diubah jadi ${name(kind)}?")
        return change(of, ChatChange.Kind(kind))
    }

    private fun kindOf(word: String): BdIntent? = when (word) {
        "bd", "breakdown", "rusak", "break down" -> BdIntent.BD
        "continue", "lanjut", "cont", "lanjutan" -> BdIntent.CONT
        "rfu", "ready", "selesai", "redy", "redi" -> BdIntent.RFU
        "service", "servis", "servise", "pm" -> BdIntent.SERV
        "greasing", "inspeksi", "grease" -> BdIntent.GREAS
        "running", "jalan" -> BdIntent.RUN
        else -> null
    }

    // ------------------------------------------------------------------ belum jelas apa yang salah

    /** "laporan ini salah", "unitnya salah": ditanya dulu apa yang benar. */
    private fun vague(): ChatReply? {
        if (!WRONG_REPORT.containsMatchIn(lower)) return null
        val of = units.singleOrNull() ?: m.units.singleOrNull() ?: return which("Laporan yang mana yang salah?")
        val r = f.all.firstOrNull { it.unit == of } ?: return missing(of)
        val label = of.replace('-', ' ')
        return if ("unit" in lower) ChatReply("Unitnya seharusnya apa? Tulis kodenya, misalnya DT 910.", listOf(line(r)), memory = m.copy(units = listOf(of), pending = ChatPending.Rename(r.itemId, of)))
        else ChatReply(
            "Apa yang salah? Tulis yang benarnya, misalnya \"$label seharusnya ${if (label == "DT 910") "DT 901" else "DT 910"}\", \"ubah $label jadi RFU\", atau \"jam mulai $label harusnya 08.30\".", listOf(line(r)),
            listOf("Unitnya salah", "Hapus laporan $label", "$label bukan laporan"), memory = m.copy(units = listOf(of))
        )
    }

    // ------------------------------------------------------------------ alat

    private fun change(of: String, change: ChatChange): ChatReply {
        val r = target(of, change) ?: return missing(of)
        if (change is ChatChange.Unit && BdFilter.unitCodeOf(change.typed, f.prefixes) == of) return ChatReply("Unitnya memang sudah $of.", listOf(line(r)), memory = m)
        if (change is ChatChange.Kind && r.category == name(change.kind).let { n -> com.messagevault.app.core.bd.BdCategory.entries.firstOrNull { it.label == n } }) return ChatReply("Laporan $of memang sudah ${name(change.kind)}.", listOf(line(r)), memory = m.copy(units = listOf(of)))
        return ChatReply("", action = ChatAction.Edit(r.itemId, of, change), memory = m.copy(units = listOf((change as? ChatChange.Unit)?.let { BdFilter.unitCodeOf(it.typed, f.prefixes) } ?: of)))
    }

    /** Laporan yang paling masuk akal dimaksud: jam mulai dan problem ada di laporan BD-nya, jam selesai dan tindakan di laporan RFU-nya. */
    private fun target(of: String, change: ChatChange): BdRecord? {
        val own = f.all.filter { it.unit == of }
        val part = (change as? ChatChange.Field)?.part
        return when (part) {
            BdPart.MULAI, BdPart.PROBLEM -> own.firstOrNull { it.status == BdStatus.BD || it.status == BdStatus.CONTINUE }
            BdPart.SELESAI, BdPart.TINDAKAN -> own.firstOrNull { it.status == BdStatus.RFU }
            else -> null
        } ?: own.firstOrNull()
    }

    private fun which(question: String): ChatReply = ChatReply(question, chips = f.sure.mapNotNull { it.unit }.distinct().take(4), memory = m.copy(pending = ChatPending.Which(typed)))

    private fun missing(of: String) = ChatReply("Belum ada laporan $of yang tersimpan, jadi tidak ada yang bisa diubah.", chips = f.sure.mapNotNull { it.unit }.distinct().take(3).map { "$it kenapa?" }, memory = m)

    private fun line(r: BdRecord) = ChatLine(r.unit ?: "Unit ?", r.text.replace('\n', ' ').take(100), r.status, r.itemId)

    private fun after(at: Int): String? = unit.find(lower, at.coerceAtMost(lower.length))?.takeIf { it.range.first - at <= 6 }?.let { BdFilter.unitCodeOf(it.value, f.prefixes) }

    /** Potongan kalimat aslinya mulai huruf ke-[at] dari [lower], dengan huruf besar kecil seperti ditulis. */
    private fun original(at: Int): String? {
        val same = typed.replace(Regex("[\"“”]"), " ").replace(Regex("\\s+"), " ").trim()
        return if (at >= same.length) null else same.substring(at)
    }

    companion object {
        private const val TO_WORDS = "jadi|menjadi|dengan|ke|jd|=|->|→"
        private const val SHOULD_WORDS = "seharusnya|harusnya|hrsnya|mestinya|semestinya|yang benar(?:nya)?(?: itu| adalah)?|yg benar(?:nya)?|yang betul|benarnya|maksudnya|maksud saya|sebenarnya"
        private const val KIND_WORDS = "break down|breakdown|bd|rusak|continue|lanjutan|lanjut|cont|rfu|ready|redy|redi|selesai|service|servise|servis|pm|greasing|grease|inspeksi|running"
        private val TO = Regex("(?:^| )(?:$TO_WORDS)(?= )")
        private val SHOULD = Regex("(?:^|[ ,])(?:$SHOULD_WORDS)(?=[ :])")
        private val NOT = Regex("\\bbukan(?=[ ,])")
        private val BUT = Regex("(?:^|[ ,])(?:tapi|tetapi|melainkan|tp)(?= )")
        private val VERB = Regex("^(?:tolong |coba |mohon |bisa |pak |kamu |eh |oh |itu )*(?:ganti|gantikan|ubah|ubahkan|rubah|edit|betulkan|benarkan|perbaiki|koreksi|jadikan|set|setel|tandai|pindahkan|pindah|tukar|update)\\b")
        private val ADD = Regex("^(?:tolong |coba |mohon )*(?:tambahkan|tambah|isi|isikan|lengkapi|masukkan|tulis|catat)\\b")
        private val UNIT_IS = Regex("\\bunit(?:nya)?\\b.*\\b(?:salah|bukan|seharusnya|harusnya|yang benar|maksudnya)\\b|^(?:eh |oh |bukan |maaf )*unitnya (?:itu |adalah )?(?=[a-z]{1,6}[ -]?\\d)")
        private val WRONG_REPORT = Regex("^(?:unit(?:nya)?|laporan(?:nya)?|yang|isi(?:nya)?)?(?: laporan)?(?: ini| itu| tadi)?(?: unit)?(?: [a-z]{1,6}[ -]?\\d{1,4})?(?: ini| itu)? (?:salah|keliru|tidak benar|kurang tepat|salah baca|salah unit)(?: ya| pak| tuh| nih)*[.!]?$")

        /** Kalimat tanya tidak pernah mengubah apa pun. */
        private val ASKING = Regex("\\?|\\b(?:apa|apakah|siapa|kenapa|mengapa|bagaimana|gimana|gmn|kapan|berapa|dimana|cara|caranya|bisa ?kah|boleh ?kah|kalau|bukan laporan)\\b")
        private val PARTS: List<Pair<Regex, BdPart>> = listOf(
            Regex("mulai|jam bd|jam rusak|jam berhenti") to BdPart.MULAI, Regex("selesai|jam rfu|jam ready") to BdPart.SELESAI, Regex("problem|masalah|kendala|keluhan|kerusakan") to BdPart.PROBLEM,
            Regex("tindakan|perbaikan|action") to BdPart.TINDAKAN, Regex("lokasi|posisi|tempat") to BdPart.LOKASI, Regex("mekanik|\\bmp\\b|man ?power|teknisi") to BdPart.MEKANIK, Regex("\\bhm\\b|hour ?meter|\\bkm\\b") to BdPart.HM,
            Regex("menunggu|nunggu|tunggu|\\bpart") to BdPart.TUNGGU
        )
        private val FIELD = Regex("\\b(?:jam mulai|jam bd|jam rusak|jam berhenti|jam selesai|jam rfu|jam ready|mulai|problem|masalah|kendala|keluhan|kerusakan|tindakan|lokasi|posisi|tempat|mekanik|mp|man ?power|teknisi|hm|hour ?meter|part yang ditunggu|yang ditunggu|menunggu|nunggu)(?:nya)?\\b")
        private val LIGHT = setOf("laporan", "unit", "di", "pada", "untuk", "yang", "itu", "ini", "tadi", "isi", "isian", "nama", "dong", "ya")
        private val TAIL = Regex("(?: (?:ya|dong|pak|bos|saja|aja|itu|nih))+$", RegexOption.IGNORE_CASE)
        private val EXAMPLE = mapOf(BdPart.MULAI to "08.30", BdPart.SELESAI to "13.05", BdPart.PROBLEM to "rem blong", BdPart.TINDAKAN to "ganti kampas rem", BdPart.LOKASI to "km 12", BdPart.MEKANIK to "Dedi", BdPart.HM to "14023", BdPart.TUNGGU to "kampas rem")

        /** Nama jenisnya di layar. */
        fun name(kind: BdIntent): String = when (kind) {
            BdIntent.BD -> "BD"
            BdIntent.CONT -> "Continue"
            BdIntent.RFU -> "RFU"
            BdIntent.SERV -> "Service"
            BdIntent.GREAS -> "Greasing & Inspeksi"
            BdIntent.RUN -> "Masih running"
            else -> kind.label
        }
    }
}
