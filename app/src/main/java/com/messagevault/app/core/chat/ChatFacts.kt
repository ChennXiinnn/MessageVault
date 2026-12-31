package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdComponents
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdLevel
import com.messagevault.app.core.bd.BdLexicon
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdPlaces
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdText
import com.messagevault.app.core.bd.BdTokens
import com.messagevault.app.core.bd.BdUnitBook
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.bd.BkPlace
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.UnitBoard
import java.time.ZoneId
import java.util.Locale

/** Satu baris jawaban. [plate] = judulnya kode unit, jadi digambar sebagai pelat. */
data class ChatLine(val title: String, val detail: String, val status: BdStatus? = null, val itemId: Long? = null, val plate: Boolean = true)

/** Pesan yang disaring (bukan laporan) beserta alasannya. */
data class ChatFiltered(val itemId: Long, val text: String, val sender: String, val sentAt: Long, val kind: String, val reasons: List<String>)

/** Seberapa jauh asisten sudah belajar; semua angkanya hitungan sungguhan. */
data class ChatSelf(
    val percent: Int? = null, val checked: Int = 0, val level: BdLevel = BdLevel.BARU, val next: Pair<BdLevel, String>? = null,
    val lessons: Int = 0, val fieldLessons: Int = 0, val phrases: Int = 0, val trainedAt: Long? = null, val replies: Int = 0
)

data class ChatGroup(val title: String, val selected: Boolean, val read: Int, val senders: Int, val hidden: Int, val lastAt: Long)

/** Keadaan pembaca notifikasi. [problem] null = bekerja baik. */
data class ChatReader(val problem: String?, val advice: String?, val read24h: Int, val hidden24h: Int, val reports24h: Int, val checks24h: Int, val others24h: Int, val lastReadAt: Long, val groups: List<ChatGroup>)

/** Hasil menilai satu pesan yang ditempel di obrolan, dengan penyaring yang sama seperti pesan grup. */
data class ChatJudged(val text: String, val verdict: BdVerdict, val units: List<String>, val label: String, val headline: String?, val reasons: List<String>, val sender: String? = null)

/** Semua yang boleh dipakai asisten untuk menjawab. Tidak ada yang berasal dari luar HP. */
class ChatFacts(
    records: List<BdRecord>, val now: Long, val zone: ZoneId, val filtered: List<ChatFiltered> = emptyList(), val knowledge: BdKnowledge? = null, val components: BdComponents? = null,
    val self: ChatSelf = ChatSelf(), val reader: ChatReader? = null, val prefixes: Collection<String> = emptyList(), private val bodies: ChatBodies = ChatBodies(),
    /** Posisi dan HM unit menurut pesan grup, laporan atau bukan. */
    val book: BdUnitBook = BdUnitBook.EMPTY, known: BdPlaces? = null,
    /** Nama pengguna, panggilan asisten, dan catatan titipan. */
    val me: ChatMe = ChatMe(),
    /** Balasan yang diajarkan pengguna. */
    val taught: ChatTaught = ChatTaught(),
    /** Model bahasa bawaan bisa dipakai di HP ini: obrolan bebas dan permintaan menulis dikerjakan olehnya. */
    val brain: Boolean = false,
    /** Hasil Cek sheet terakhir; null = HP ini belum boleh membukanya. */
    val sheet: SheetCheck? = null,
    /** Hanya jenis unit ini yang dibicarakan; kosong = semua. */
    private val types: Set<String> = emptySet()
) {
    /** Tempat yang dikenal: dari Base Control, dan yang pernah disebut di grup. */
    val places: BdPlaces by lazy { known ?: BdPlaces(knowledge?.places.orEmpty() + book.units.flatMap { it.places }.map { it.text }.distinct().map { BkPlace(it, 2, BdKnowledge.placeKey(it)) }) }

    val all: List<BdRecord> = records.sortedByDescending { it.sentAt }
    val sure: List<BdRecord> = all.filter { !it.check }
    val checks: List<BdRecord> = all.filter { it.check }
    val units: Set<String> by lazy { all.mapNotNull { it.unit }.toSet() }

    /** Keadaan semua unit dengan patokan sheet, sama dengan menu Cek laporan. Null = belum tersambung, sheetnya belum terbaca, atau website versi sebelumnya. */
    val board: UnitBoard? by lazy { sheet?.takeIf { it.setup.readAt > 0 }?.units?.let { b -> if (types.isEmpty()) b else b.copy(units = b.units.filter { isType(it.unit, types) }) } }
    val episodes: List<BdEpisode> by lazy { BdStory.episodes(all, zone).let { l -> board?.let { ChatBoard.episodes(l, it, now, zone) } ?: l } }

    /** Unit yang belum RFU, yang paling lama dulu. */
    val open: List<BdEpisode> by lazy { board?.let { ChatBoard.open(it, episodes, now, zone) } ?: BdStory.openNow(all, now, zone) }
    val oldest: BdRecord? get() = all.lastOrNull()

    fun body(r: BdRecord): Set<String> = bodies.of(r)

    /** Kodenya bisa berawalan nama perusahaan ("ABC-LV-93"), jadi yang dilihat bagian tepat sebelum nomornya. */
    fun isType(unit: String?, types: Set<String>): Boolean = unit != null && unit.substringBeforeLast('-').substringAfterLast('-') in types

    /** Fakta yang sama, hanya untuk jenis unit itu: "exa yang masih BD". */
    fun only(types: Set<String>): ChatFacts = ChatFacts(
        all.filter { isType(it.unit, types) }, now, zone, filtered, knowledge, components, self, reader, prefixes, bodies, book, places, me, taught, brain, sheet, types
    )

    /** Nama yang pernah tertulis sebagai mekanik atau pengirim, per kata. */
    val names: Set<String> by lazy {
        val out = HashSet<String>()
        for (r in all) {
            BdNames.split(r.mechanic).forEach { n -> n.lowercase(Locale.ROOT).split(' ').filterTo(out) { it.length >= 3 && !BdLexicon.isKnown(it) } }
            r.sender.lowercase(Locale.ROOT).split(Regex("[^\\p{L}]+")).filterTo(out) { it.length >= 3 && !BdLexicon.isKnown(it) }
        }
        out
    }

    private val alone: Set<String> by lazy { all.flatMap { BdNames.split(it.mechanic) }.map { it.lowercase(Locale.ROOT) }.filter { ' ' !in it }.toSet() }

    /** Nama mekanik di satu laporan. "dedi yoga" tanpa koma dibaca dua orang bila keduanya pernah ditulis sendiri-sendiri. */
    fun mechanics(r: BdRecord): List<String> = BdNames.split(r.mechanic).flatMap { n ->
        val parts = n.split(' ').filter { it.isNotBlank() }
        if (parts.size > 1 && parts.all { it.lowercase(Locale.ROOT) in alone }) parts else listOf(n)
    }

    private val stories: Map<Pair<Long, String?>, BdEpisode> by lazy { episodes.flatMap { e -> e.events.map { (it.itemId to it.unit) to e } }.toMap() }

    /** Isian yang masih kurang, sesudah dilihat laporan lain untuk kejadian yang sama. */
    fun lacking(r: BdRecord): List<BdPart> = BdStory.lacking(r.missing, r.status, stories[r.itemId to r.unit])

    fun touching(e: BdEpisode, range: ChatRange): Boolean = e.events.any(range::has)
    fun category(r: BdRecord): BdCategory = r.category
}

/** Kata-kata tiap laporan, disimpan supaya pertanyaan berikutnya langsung terjawab. */
class ChatBodies {
    private val cache = HashMap<Pair<Long, String?>, Set<String>>()

    @Synchronized
    fun of(r: BdRecord): Set<String> = cache.getOrPut(r.itemId to r.unit) {
        BdTokens.split(BdText.of(listOfNotNull(r.problem, r.action, r.waiting, r.location, r.mechanic, r.text, r.sender, r.group).joinToString(" ")))
            .filter { it.isWord }.flatMapTo(HashSet()) { listOf(it.key, it.text) }
    }

    /** Laporannya dibaca ulang (ada yang baru atau dibetulkan). */
    @Synchronized
    fun clear() = cache.clear()
}

/** Memecah isian mekanik "Dedi, Yoga & Tono" menjadi nama. */
object BdNames {
    private val SPLIT = Regex("\\s*(?:,|/|&|\\+|;|\\n|\\bdan\\b|\\bdn\\b|(?<=\\S)\\s-\\s)\\s*", RegexOption.IGNORE_CASE)
    private val HEAD = Regex("^(?:mp|mekanik|pak|mas|bang|bg|sdr|by|oleh)\\b[ .:]*", RegexOption.IGNORE_CASE)

    fun split(raw: String?): List<String> = raw?.split(SPLIT)?.map { it.replace(HEAD, "").trim(' ', '.', '-', '•', '*') }?.filter { n -> n.length >= 2 && n.any { it.isLetter() } }.orEmpty()

    /** "dedi SAPUTRA" → "Dedi Saputra". */
    fun title(name: String): String = name.lowercase(Locale.ROOT).split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}

/** Yang diingat dari obrolan yang sedang berjalan, supaya "siapa mekaniknya?" dan "kalau kemarin?" dimengerti. */
data class ChatMemory(
    val intent: ChatIntent? = null,
    val units: List<String> = emptyList(),
    val range: ChatRange? = null,
    val category: BdCategory? = null,
    val words: List<String> = emptyList(),
    val person: String? = null,
    val types: Set<String> = emptySet(),
    /** Baris daftar yang belum ditampilkan. */
    val rest: List<ChatLine> = emptyList(),
    /** Pesan terakhir yang dinilai atau ditanyakan ("yang tadi bukan laporan"). */
    val message: String? = null,
    val messageTurn: Int = 0,
    val pending: ChatPending? = null,
    /** Pertanyaan yang belum pasti dimengerti, dan pilihan yang ditawarkan; pilihannya dipelajari. */
    val unclear: String? = null,
    val offered: List<ChatIntent> = emptyList(),
    val asked: String? = null,
    /** Kalimat pengguna sebelum [asked], dan jawaban atasnya. */
    val before: String? = null,
    val said: String? = null,
    /** [said] obrolan biasa, bukan jawaban dari laporan. */
    val saidTalk: Boolean = false,
    val saidLines: List<ChatLine> = emptyList(),
    /** Topik [ChatBank] yang terakhir dijawab; lanjutannya ("sudah", "belum") hanya berlaku tepat sesudahnya. */
    val topic: String? = null,
    val topicTurn: Int = 0,
    /** Kalimat yang disusunkan untuk dikirim pengguna, menunggu disalin. */
    val draft: String? = null,
    /** [said] ditulis model bahasa bawaan, jadi lanjutannya ("kenapa begitu?") juga untuknya. */
    val written: Boolean = false,
    /** Giliran terakhir pengguna menulis hal yang mengkhawatirkan; sesudahnya hanya dijawab kalimat yang sudah disiapkan. */
    val careTurn: Int = -100,
    val turn: Int = 0
) {
    fun about(text: String): ChatMemory = copy(message = text, messageTurn = turn)

    /** Hanya pesan yang baru saja dibahas; "yang tadi" tidak pernah berarti pesan dari jauh di atas. */
    val recent: String? get() = message?.takeIf { turn - messageTurn <= 2 }
}

/** Yang sedang ditunggu asisten dari pengguna. */
sealed interface ChatPending {
    /** Menunggu contoh pesannya. */
    data class Example(val report: Boolean) : ChatPending

    /** Menunggu ya/tidak untuk memasukkan pesan ini sebagai laporan. */
    data class Insert(val text: String) : ChatPending

    /** Menunggu ya/tidak untuk mengeluarkan laporan yang berisi [word]. */
    data class Remove(val ids: List<Long>, val word: String) : ChatPending

    /** "hapus laporan DT 901": [latest] saja, atau semuanya. */
    data class Delete(val ids: List<Long>, val latest: Long) : ChatPending

    /** Latihan: menunggu jawaban laporan atau bukan untuk pesan ini. */
    data class Practice(val itemId: Long, val text: String) : ChatPending

    /** Latihan: menunggu unit yang dimaksud tulisan yang belum dikenal. */
    data class Unit(val itemId: Long) : ChatPending
    data class Group(val text: String, val titles: List<String>) : ChatPending

    /** Menunggu nama pengguna. */
    data object Name : ChatPending

    /** Menunggu jawaban tebak-tebakan. */
    data class Riddle(val index: Int) : ChatPending

    /** Menunggu kode unit yang benar untuk satu laporan: "unitnya salah". */
    data class Rename(val itemId: Long, val unit: String) : ChatPending

    /** Pembetulan [text] sudah jelas, tinggal unitnya yang mana. */
    data class Which(val text: String) : ChatPending

    /** Menunggu balasan yang seharusnya untuk [question]. */
    data class Reply(val question: String) : ChatPending
}

/** Pekerjaan yang diminta lewat obrolan; dikerjakan aplikasi, hasilnya disampaikan [ChatEngine.done]. */
sealed interface ChatAction {
    /** Belajar dari contoh pesannya, biasanya satu; beberapa bila ditempel sekaligus. */
    data class Teach(val texts: List<String>, val report: Boolean) : ChatAction
    data class Insert(val text: String, val group: String? = null) : ChatAction
    /** [wrong] = laporannya salah dan cukup dihapus; selain itu bukan laporan, dan asisten belajar darinya. */
    data class Remove(val ids: List<Long>, val wrong: Boolean = false) : ChatAction
    data class Answer(val itemId: Long, val report: Boolean) : ChatAction
    data class Skip(val itemId: Long) : ChatAction

    /** Unit yang dimaksud satu laporan; [typed] null = memang tanpa unit. Ejaannya ikut diingat. */
    data class ChooseUnit(val itemId: Long, val typed: String?) : ChatAction

    /** Ejaan jenis unit yang diajarkan lewat obrolan: "exka=ex". */
    data class Spelling(val entry: String) : ChatAction

    /** Mengingat bahwa kalimat ini bermaksud [intent]. */
    data class Phrase(val text: String, val intent: ChatIntent) : ChatAction
    data class CopyReports(val ids: List<Long>) : ChatAction
    data class CopyText(val text: String) : ChatAction

    /** Membetulkan satu laporan; [unit] = unitnya sekarang. */
    data class Edit(val itemId: Long, val unit: String?, val change: ChatChange) : ChatAction

    /** Mengingat balasan yang diajarkan pengguna untuk [question]. */
    data class TeachReply(val question: String, val answer: String) : ChatAction

    /** Mengingat tentang pengguna: nama, panggilan asisten, atau catatan. */
    data class Remember(val me: ChatMe, val what: String) : ChatAction

    /** [unit] hanya untuk [Page.SHEET]: langsung ke unit itu. */
    data class Open(val page: Page, val unit: String? = null) : ChatAction
    data object Undo : ChatAction
    data object Clear : ChatAction
    data object Practice : ChatAction
    enum class Page { REPORTS, READER, HIDDEN, LEARNED, PROGRESS, KNOWLEDGE, SHARE, REPORT_SETTINGS, UNITS, SHEET, SHEET_BOOK, MESSAGES }
}

/** Jawaban asisten. [chips] = kalimat lanjutan yang tinggal diketuk; [action] dikerjakan sesudah teksnya tampil. */
data class ChatReply(
    val text: String, val lines: List<ChatLine> = emptyList(), val chips: List<String> = emptyList(), val action: ChatAction? = null,
    val memory: ChatMemory = ChatMemory(), val understood: Boolean = true,
    /** Kalimat tambahan sesudah daftarnya. */
    val after: String? = null,
    /** Obrolan biasa, bukan jawaban dari laporan. */
    val talk: Boolean = false,
    /** Kecocokannya tidak pasti, jadi boleh ditulis ulang supaya lebih sesuai dengan pesannya. */
    val loose: Boolean = false,
    /** Selalu ditampilkan apa adanya: menanggapi keluhan (dengan pilihan jawabannya) dan keadaan darurat. */
    val settled: Boolean = false
)

internal fun ZoneId.shiftOf(now: Long) = BdFilter.currentShift(now, this)
