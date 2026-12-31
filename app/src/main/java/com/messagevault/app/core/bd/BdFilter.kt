package com.messagevault.app.core.bd

import com.messagevault.app.core.WhatsAppCopyParser
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/*
 * Penyaring laporan BD (breakdown) untuk Base Control — logika murni tanpa Android, diuji di JVM.
 * Sumber aturan: "Panduan Integrasi Aplikasi Base Control (Laporan BD)" bagian 6, 7, dan 9.
 * Maksud kalimat dinilai AI kecil di HP ([BdBrain]); aturan membaca format, unit, status, dan jamnya.
 * Prinsip: akurasi lebih penting dari kecepatan; bila ragu hasilnya CEK (perlu cek), bukan tebakan diam-diam.
 */

enum class BdVerdict { LAPORAN, CEK, OBROLAN }

enum class BdStatus(val label: String) {
    BD("BD"), CONTINUE("CONTINUE"), RFU("RFU"), RUNNING("RUNNING"), BELUM_TERTULIS("Status belum tertulis");

    companion object {
        fun fromName(name: String?): BdStatus? = entries.firstOrNull { it.name == name }
    }
}

enum class BdJob(val label: String) {
    BREAKDOWN("Breakdown"), GREASING("Greasing"), INSPEKSI("Inspeksi"), SERVICE("Service"),
    MIDLIFE("Midlife"), ROLLING_TYRE("Rolling tyre"), SCHEDULE("Schedule");

    val isScheduled: Boolean get() = this != BREAKDOWN

    companion object {
        fun fromName(name: String?): BdJob = entries.firstOrNull { it.name == name } ?: BREAKDOWN
    }
}

enum class BdShift(val label: String) {
    DAY("DAY"), NIGHT("NIGHT");

    companion object {
        fun fromName(name: String?): BdShift = entries.firstOrNull { it.name == name } ?: DAY
    }
}

data class BdInput(
    /** Teks asli pesan; untuk media: teks notifikasi/keterangannya. */
    val text: String?,
    /** Waktu kirim WhatsApp (epoch ms). */
    val sentAt: Long,
    val zone: ZoneId = ZoneId.systemDefault(),
    val isMedia: Boolean = false,
    val isSystem: Boolean = false,
    val extraProblemWords: Collection<String> = emptyList(),
    val extraUnitPrefixes: Collection<String> = emptyList(),
    /** Tanda pengirimnya (bukan namanya), untuk unit yang hanya diganti bila ditulis orang yang sama; lihat [BdUnitSense.SENDER]. */
    val sender: String? = null,
    /** Koreksi pengguna sebelumnya; pesan yang mirip ikut dinilai menurut koreksi itu. */
    val lessons: BdLessonBook = BdLessonBook.EMPTY,
    /** Daftar unit pengguna, untuk memastikan kode yang salah ketik; null bila belum dimasukkan. */
    val knowledge: BdKnowledge? = null,
    /** False = aturan saja (untuk pengujian). */
    val useAi: Boolean = true,
    /** Kemampuan yang dipelajari di HP ini ([BdLearner]); null = model bawaan saja. */
    val skill: BdSkill? = null,
    /** False = tanpa kata penentu (lebih cepat, untuk ujian belajar). */
    val explain: Boolean = true
)

/** Satu unit di dalam pesan beserta status & jam yang tertulis untuknya. */
data class BdUnit(
    /** Ditulis ulang sebagai TIPE-NOMOR, mis. DT-901. */
    val code: String,
    /** Tulisan aslinya, mis. "dt901". */
    val raw: String,
    val status: BdStatus,
    val start: String?,
    val finish: String?,
    /** Jenis pekerjaan unit ini (dalam satu pesan bisa berbeda-beda). */
    val job: BdJob = BdJob.BREAKDOWN
) {
    /** Jenis unitnya, mis. "DT". */
    val type: String get() = code.substringBeforeLast('-')
}

data class BdResult(
    val verdict: BdVerdict,
    /** Nomor aturan bagian 9.3 yang memutuskan (0 = aturan Anda, 12 = AI, 13 = mirip koreksi Anda). */
    val rule: Int,
    val reasons: List<String>,
    val units: List<BdUnit>,
    val status: BdStatus,
    val job: BdJob,
    val start: String?,
    val finish: String?,
    val writtenDate: LocalDate?,
    val shiftDate: LocalDate,
    val shift: BdShift,
    /** Tanda yang perlu dilihat Base Control (mis. "jam selesai tidak tertulis"). */
    val flags: List<String>,
    /** Foto ber-keterangan panjang (format 6.5): hanya judul, rinciannya di pesan berikutnya. */
    val detailFollows: Boolean,
    /** Judul format aplikasi (6.4/6.5): unit & jenis, untuk menggabungkan foto + teks lanjutan. */
    val titleUnit: String?,
    val titleKind: String?,
    /** Maksud pesan menurut AI; null bila AI tidak dipakai (format aplikasi, pesan kosong). */
    val intent: BdIntent? = null,
    /** Keyakinan AI 50–99. */
    val confidence: Int? = null,
    val keywords: List<String> = emptyList(),
    /** "920 ban bocor": hanya nomor yang tertulis, jenis unitnya tidak. */
    val numberOnly: String? = null,
    /** Kode yang ditawarkan untuk [unitAsk] atau tulisan seperti "DT : 901"; belum pasti, jadi tidak diisi sendiri. */
    val looseUnit: String? = null,
    /** Unitnya tertulis, tetapi belum pasti yang mana ("Merah 950"): ditanyakan ke pengguna. */
    val unitAsk: BdUnitGuess? = null,
    /** Kalimat yang sama pernah dijawab pengguna: true = laporan, false = bukan; null bila belum pernah. */
    val taught: Boolean? = null,
    /** Kabar yang mengubah keadaan unitnya ("otw workshop", "sudah tiba", "ready di parkiran"); null bila bukan kabar seperti itu. */
    val move: BdMove? = null
) {
    /** Keputusannya dipengaruhi koreksi pengguna yang mirip. */
    val lessonUsed: Boolean get() = rule == BdFilter.RULE_LESSON

    val isReport: Boolean get() = verdict == BdVerdict.LAPORAN
}

object BdFilter {

    // =====================================================================
    // Normalisasi (9.3)
    // =====================================================================

    /**
     * Salinan teks untuk dicocokkan: NFKC, karakter tak terlihat dihapus, spasi khusus menjadi spasi biasa,
     * emoji dan tanda * _ ~ dibuang, spasi per baris dirapikan. Huruf besar/kecil TIDAK diubah di sini.
     */
    fun normalize(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        val nfkc = Normalizer.normalize(WhatsAppCopyParser.blankHeaders(text), Normalizer.Form.NFKC)
        val sb = StringBuilder(nfkc.length)
        var i = 0
        while (i < nfkc.length) {
            val cp = nfkc.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == '\r'.code -> Unit
                cp == '\n'.code -> sb.append('\n')
                cp == '*'.code || cp == '_'.code || cp == '~'.code -> Unit
                isInvisible(cp) -> Unit
                isSpecialSpace(cp) || cp == '\t'.code -> sb.append(' ')
                isEmoji(cp) -> sb.append(' ')
                else -> sb.appendCodePoint(cp)
            }
        }
        val clean = sb.toString().split('\n').joinToString("\n") { it.replace(SPACES, " ").trim() }.trim('\n', ' ')
        val second = secondTimeLabels(clean)
        if (second.isEmpty()) return clean
        return StringBuilder(clean).apply { second.forEach { setCharAt(it, '\n') } }.toString()
    }

    private val SPACES = Regex(" {2,}")

    /**
     * "START : 08.10 FINISH : 09.20" (atau "START : FINISH : 19.20") adalah dua isian di satu baris. Yang dikembalikan: letak spasi di depan label
     * keduanya, untuk dianggap ganti baris. Jumlah hurufnya tetap, jadi letak kata lain tidak bergeser.
     */
    internal fun secondTimeLabels(text: CharSequence): List<Int> = SECOND_TIME_LABEL.findAll(text).mapNotNull { m -> m.groups[1]?.range?.first }.toList()

    private val SECOND_TIME_LABEL = Regex(
        "(?:start|mulai)\\s?[.:=]{1,3}[^\\n:=]{0,24}?(?:[:.]\\d{2}[^\\n:=]{0,12}?)?(\\s)(?:bd\\s+|jam\\s+)?(?:finish|selesai|stop)\\s?[.:=]{1,3}", RegexOption.IGNORE_CASE
    )

    internal fun isInvisible(cp: Int): Boolean =
        cp in 0x200B..0x200F || cp in 0x2060..0x2064 || cp == 0xFEFF || cp == 0x00AD || cp in 0xFE00..0xFE0F ||
            cp in 0x202A..0x202E || cp in 0x2066..0x2069 || cp == 0x20E3 || cp in 0xE0020..0xE007F || cp == 0x034F

    internal fun isSpecialSpace(cp: Int): Boolean =
        cp == 0x00A0 || cp in 0x2000..0x200A || cp == 0x202F || cp == 0x205F || cp == 0x3000 || cp == 0x1680

    internal fun isEmoji(cp: Int): Boolean =
        cp >= 0x1F000 || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF || cp in 0x2B00..0x2BFF ||
            cp in 0x2190..0x21FF || cp in 0x25A0..0x25FF || cp == 0x203C || cp == 0x2049 || cp == 0x2122 ||
            cp == 0x2139 || cp in 0x2934..0x2935 || cp in 0x3030..0x303D || cp == 0x3297 || cp == 0x3299 ||
            cp == 0x00A9 || cp == 0x00AE

    /** Huruf & angka saja (huruf kecil): dasar pengenal "pesan sama" (9.5). */
    fun matchKey(text: String?): String =
        normalize(text).lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    // =====================================================================
    // Pola (bagian 6 & 7)
    // =====================================================================

    private val JUDUL = Regex(
        "^\\W*(laporan\\s+(unit|kerusakan|bd|breakdown|harian|perbaikan|greasing|inspeksi|service|pekerjaan|rfu|continue)|" +
            "breakdown\\s+report|report\\s+(unit|bd)|daily\\s+breakdown(\\s+log)?|breakdown\\s+log|" +
            "daily\\s+(inspection|inspeksi|check(ing)?|report|greasing|service)\\b|(inspeksi|inspection|greasing)\\s+harian\\b)"
    )

    private val JUDUL_APLIKASI = Regex(
        "^\\W*([a-z]{1,6}(?:-[a-z]{1,4})?-?\\d{1,5})\\s*[·|]\\s*" +
            "(breakdown|continue|rfu|service|greasing|inspeksi|midlife|rolling\\s+tyre|schedule|masih\\s+running)\\b"
    )

    private val DEFAULT_PREFIXES = listOf(
        "adt", "exhjp", "ex", "dz", "dt", "rb", "lp", "mh", "st", "wt", "ft", "lv", "mg", "vb", "cp", "ct", "gs", "tl", "th", "md", "lb", "d"
    )

    /** Pola kode unit untuk teks huruf kecil: bawaan, awalan tambahan pengguna, dan yang diajarkan ("exka=ex"). */
    fun unitPatternFor(extra: Collection<String> = emptyList()): Regex = unitPattern(extra).regex

    /**
     * Pola kode unit beserta cara membacanya. Isi daftarnya: awalan ("hjp"), sebutan lain untuk satu jenis ("exka=ex"), atau satu tulisan untuk
     * satu unit ("exa 950=ex-950", dari [BdUnitSense]).
     */
    internal class UnitPattern(val regex: Regex, val words: Set<String>, private val types: Map<String, String>, private val exact: Map<String, String>) {
        fun code(m: MatchResult): String = exact[BdUnitSense.squash(m.value)] ?: (typeOf(m) + "-" + m.groupValues[3].trimStart('0').ifEmpty { "0" })
        fun typeOf(m: MatchResult): String = exact[BdUnitSense.squash(m.value)]?.substringBeforeLast('-') ?: key(m.groupValues[2]).let { types[it] ?: it.uppercase(Locale.ROOT) }
        fun digits(m: MatchResult): String = m.groupValues[3].ifEmpty { exact[BdUnitSense.squash(m.value)]?.substringAfterLast('-').orEmpty() }
    }

    private fun key(s: String): String = s.trim().replace(BLANKS, " ")

    private val patterns = java.util.concurrent.ConcurrentHashMap<List<String>, UnitPattern>()

    internal fun unitPattern(extra: Collection<String>): UnitPattern {
        val list = extra as? List<String> ?: extra.toList()
        patterns[list]?.let { return it }
        if (patterns.size > 60) patterns.clear()
        return compile(list).also { patterns[list.toList()] = it }
    }

    private fun compile(extra: List<String>): UnitPattern {
        val types = HashMap<String, String>()
        val exact = HashMap<String, String>()
        val forms = LinkedHashSet<String>()
        val words = LinkedHashSet(DEFAULT_PREFIXES)
        for (raw in extra) {
            val e = raw.trim().lowercase(Locale.ROOT)
            val left = key(e.substringBefore('='))
            val right = e.substringAfter('=', "").trim()
            when {
                '=' !in e -> if (left.matches(Regex("[a-z]{1,8}"))) words += left
                // Sebutan untuk dua jenis ("komatsu=ex/d") tetap unit; jenisnya di sini yang pertama.
                right.matches(Regex("[a-z]{1,8}(?:-[a-z]{1,4})?(?:/[a-z]{1,8})*")) && left.matches(Regex("[a-z][a-z ]{0,20}")) -> {
                    words += left
                    types[left] = right.substringBefore('/').uppercase(Locale.ROOT)
                }
                // "#904=dt-904" hanya berlaku di tempat unit biasa ditulis, dan "dt 950@…" hanya untuk satu pengirim: keduanya dinilai [BdUnitSense.find].
                right.matches(Regex("[a-z]{1,8}(?:-[a-z]{1,4})?-\\d{1,5}")) && left.any(Char::isDigit) && !left.startsWith(BdUnitSense.NUMBER) && BdUnitSense.SENDER !in left -> {
                    exact[BdUnitSense.squash(left)] = right.uppercase(Locale.ROOT)
                    forms += left
                }
            }
        }
        fun loose(s: String) = s.split(' ').joinToString("\\s+") { Regex.escape(it) }
        // Awalan panjang dulu (exhjp sebelum ex); satu tulisan untuk satu unit paling dulu.
        val one = forms.sortedByDescending { it.length }.joinToString("|") { f -> PIECES.findAll(f).joinToString("[^\\p{L}\\d\\n]{0,6}") { it.value } }.ifEmpty { "(?!)" }
        val all = words.sortedByDescending { it.length }.joinToString("|") { loose(it) }
        // "EX 5 unit", "DT 20 unit" adalah jumlah, bukan kode unit; "th 2026" adalah tahun.
        return UnitPattern(Regex("(?<![\\p{L}\\d])(?!th\\s*-?\\s*(?:19|20)\\d{2}\\b)(?:($one)|($all)\\s*-?\\s*(?!\\d{1,2}\\s*(?:unit|buah)\\b)(\\d{1,5}))\\b"), words, types, exact)
    }

    /** Potongan huruf dan angka satu tulisan unit: "dt.950" → "dt", "950". */
    private val PIECES = Regex("\\p{L}+|\\d+")

    /** Baris pertama berupa judul laporan (pola JUDUL bagian 6, bukan judul format aplikasi). */
    fun isTitleLine(line: String): Boolean = JUDUL.containsMatchIn(normalize(line).lowercase(Locale.ROOT))

    /** Satu kode unit yang ditemukan; [listed] = nomor lanjutan tanpa jenis ("DT 901, 905" → DT-905). */
    private class UnitHit(val code: String, val raw: String, val listed: Boolean = false)

    private val LIST_NUMBER = Regex("\\G\\s*(?:,|&|\\+|dan\\b|sama\\b)\\s*(\\d{2,5})\\b(?![.:,]\\d|\\s*(?:unit|buah|jam|menit|ton|liter|ltr|rit|ret|km|pcs|orang|persen|%))")

    private fun findUnits(text: String, pattern: UnitPattern): List<UnitHit> {
        val out = ArrayList<UnitHit>()
        for (m in pattern.regex.findAll(text)) {
            out += UnitHit(pattern.code(m), m.value)
            var at = m.range.last + 1
            while (true) {
                val next = LIST_NUMBER.find(text, at)?.takeIf { it.range.first == at } ?: break
                val number = next.groupValues[1]
                if (number.length != pattern.digits(m).length) break
                out += UnitHit(pattern.typeOf(m) + "-" + number.trimStart('0').ifEmpty { "0" }, number, listed = true)
                at = next.range.last + 1
            }
        }
        return out
    }

    /** Kode tiap unit di satu baris beserta letaknya, termasuk nomor lanjutan ("DT 901, 905"). */
    internal fun unitSpans(line: String, pattern: UnitPattern): List<Pair<String, IntRange>> {
        val out = ArrayList<Pair<String, IntRange>>()
        for (m in pattern.regex.findAll(line)) {
            out += pattern.code(m) to m.range
            var at = m.range.last + 1
            while (true) {
                val next = LIST_NUMBER.find(line, at)?.takeIf { it.range.first == at } ?: break
                val group = next.groups[1]!!
                if (group.value.length != pattern.digits(m).length) break
                out += pattern.typeOf(m) + "-" + group.value.trimStart('0').ifEmpty { "0" } to group.range
                at = next.range.last + 1
            }
        }
        return out
    }

    /** Sebutan lapangan → jenis unit di Base Control. */
    private val UNIT_ALIASES = mapOf(
        "excavator" to "EX", "eksavator" to "EX", "exavator" to "EX", "exca" to "EX", "exa" to "EX", "dump truck" to "DT", "dumptruck" to "DT",
        "grader" to "MG", "vibro" to "VB", "water truck" to "WT", "fuel truck" to "FT", "service truck" to "ST", "manhaul" to "MH", "man haul" to "MH",
        "tower lamp" to "TL", "genset" to "GS"
    )
    private val LOOSE_UNIT = Regex(
        "\\b(" + (UNIT_ALIASES.keys + DEFAULT_PREFIXES.filter { it.length > 1 }).sortedByDescending { it.length }.joinToString("|") { it.replace(" ", "\\s+") } +
            ")\\s*(?:[.:_#/-]|\\bno(?:mor)?\\b\\.?|\\bunit\\b)?\\s*(\\d{1,5})\\b(?!\\s*(?:unit|buah)\\b|[.:,]\\d)"
    )

    /** "hjp 905 bd rem blong": tampak seperti kode unit, tetapi awalannya belum ada di daftar. */
    private val CODE_LIKE = Regex("^\\W*(?:(?:unit|info|izin|ijin|lapor|laporan|pak|bang)\\W+){0,3}(([a-z]{2,6})\\s?-?\\s?\\d{2,5})\\b(?![.:]\\d)")

    /** "hjp 905" yang awalannya belum dikenal: ditanyakan, dan jawabannya diingat. */
    private fun unknownCode(lower: String, knowledge: BdKnowledge?): BdUnitGuess? = CODE_LIKE.find(lower)?.takeIf { !BdLexicon.isKnown(it.groupValues[2]) }?.let { m ->
        val typed = m.groupValues[1]
        val number = typed.filter { it.isDigit() }.toInt()
        BdUnitGuess(typed, m.groupValues[2], number, false, knowledge?.unitsNumbered(number).orEmpty().take(4), emptyList())
    }

    private fun looseUnitOf(lower: String): String? = LOOSE_UNIT.find(lower)?.let { m ->
        val type = m.groupValues[1].replace(Regex("\\s+"), " ")
        (UNIT_ALIASES[type] ?: type.uppercase(Locale.ROOT)) + "-" + m.groupValues[2].trimStart('0').ifEmpty { "0" }
    }

    private val TIME = Regex("(?<![\\d.:/])\\b([01]?\\d|2[0-3])[.:;]([0-5]\\d)\\b(?![.:/]\\d)")
    private val FINISH_CUE = Regex("\\b(ready|rfu|selesai|finish|stop|done|beres|kelar)\\b")
    private val START_CUE = Regex("\\b(mulai|start|bd|breakdown)\\b")

    private val MOVING = Regex("\\b(?:jalan|jln|berjalan|operasi|beroperasi|running|produksi|hauling|loading|muat|muatan|dipakai|digunakan|aman|otw|menuju|move)\\b")
    private val STATUS_RUNNING = Regex("\\bmasih\\s+(running|jalan|operasi|beroperasi)\\b")
    private val STATUS_RFU = Regex(
        "\\b(rfu|ready(?!\\s+(part|parts|stock|stok|sparepart))|siap\\s+(operasi|pakai|kerja)|sudah\\s+normal|normal\\s+kembali)\\b"
    )
    private val STATUS_CONTINUE = Regex(
        "(\\b(continue|lanjut|dilanjutkan|masih\\s+proses|masih\\s+dikerjakan|menunggu\\s+part|tunggu\\s+part|waiting\\s+part)\\b|\\bw/p\\b)"
    )
    private val FOLLOW_UP = Regex("\\b(?:di)?tindak\\s?lanjut(?:i|nya|kan)?\\b")

    /** "BD 21", "BD : 3 unit" = jumlah di rekap, bukan status satu unit ("BD 08.15" dan "BD 3 jam" tetap status). */
    private const val NOT_COUNT = "(?!\\s*[:=]?\\s*\\d{1,3}\\b(?![.:;]\\d|\\s*(?:jam|hari|menit|x)\\b))"
    private val STATUS_BD = Regex("\\b(?:(bd|b/d|breakdown|break\\s+down)\\b$NOT_COUNT|rusak\\b|(?:stop|berhenti)\\s+(?:operasi|beroperasi|jalan)\\b)")

    /** "belum ready", "belum RFU", "belum selesai": masih dikerjakan (7.4). */
    private val STATUS_NOT_YET = Regex(
        "\\b(belum|blm|blum|belom|blom)\\s+(bisa\\s+)?(ready|rfu|selesai|siap|normal|beres|kelar|jalan|operasi|beroperasi)\\b"
    )
    private val STATUS_NOT_READY = Regex("\\b(tidak|tdk|gak|ga|nggak|tak)\\s+(bisa\\s+)?(ready|rfu|siap|normal)\\b")

    /** Kata yang jelas-jelas laporan; pesan berkode unit dengan kata ini tidak pernah dibuang diam-diam. */
    private val STATUS_EXPLICIT = Regex("\\b(?:(bd|b/d|breakdown|break\\s+down)\\b$NOT_COUNT|(?:rfu|rusak)\\b)")

    /** "920 ban bocor", "unit 920 rem blong": nomor tanpa jenis unit. */
    private val BARE_NUMBER = Regex(
        "^\\W*(?:(?:unit|no|nomor|info|izin|ijin|lapor|laporan|update|pak|bang)\\W+){0,3}(\\d{2,4})\\b(?![.,:/-]\\d|\\s*(?:unit|jam|menit|ton|liter|ltr|rit|ret|km|pcs|orang|persen|%))"
    )

    /** "920" di "920 ban bocor"; null bila pesannya tidak diawali nomor seperti itu. */
    internal fun bareNumber(lower: String): String? = BARE_NUMBER.find(lower)?.groupValues?.get(1)

    private val DEFAULT_PROBLEM_WORDS = listOf(
        "blong", "bocor", "mati", "pecah", "patah", "putus", "lepas", "retak", "panas", "overheat", "macet", "slip",
        "bunyi", "error", "alarm", "low power", "lemah", "rusak", "trouble", "tidak berfungsi", "tidak bisa"
    )

    private fun problemRegex(extra: Collection<String>): Regex {
        val words = (DEFAULT_PROBLEM_WORDS + extra.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() })
            .distinct()
            .sortedByDescending { it.length }
            .map { w -> w.split(Regex("\\s+")).joinToString("\\s+") { Regex.escape(it) } }
        return Regex("\\b(" + words.joinToString("|") + ")\\b")
    }

    private val GREETINGS = listOf(
        "terima kasih", "siap", "ok", "oke", "noted", "sip", "mantap", "thanks", "makasih", "aman", "done", "baik", "copy", "roger"
    )
    private val GREETING_START = Regex("^(" + GREETINGS.joinToString("|") { it.replace(" ", "\\s+") } + ")\\b")
    private val REQUEST_START = Regex("^(tolong|mohon|minta)\\b")
    private val LAPORAN_SUDAH = Regex("^laporan\\b.*\\b(sudah|diterima)\\b")

    // Pekerjaan terjadwal (7.7). "service truck" adalah nama unit, bukan pekerjaan.
    private val SERVICE_WORD = Regex("\\b(service|servis)\\b(?!\\s+(truck|truk|car|mobil))|\\bps\\s*-?\\s*\\d")
    private val GREASING_WORD = Regex(
        "(?<!\\b(?:hose|selang|nipple|niple|nepel|pompa|pump|line|jalur|tangki|tank|gun)\\s)\\b(greasing|grease)\\b(?!\\s+(?:pump|line|nipple|niple|gun|tank)\\b)"
    )
    private val INSPEKSI_WORD = Regex("\\b(inspeksi|inspection|inspek)\\b")
    private val MIDLIFE_WORD = Regex("\\b(midlife|mid\\s+life)\\b")
    private val ROLLING_WORD = Regex("\\brolling\\s+(tyre|tire|ban)\\b")
    private val SCHEDULE_WORD = Regex("\\b(schedule|terjadwal)\\b")
    private val PS_OR_PM = Regex("\\b(greasing|ps\\s*-?\\s*\\d|pm)\\b")
    private val SCHEDULED_DONE = Regex("\\b(selesai|done|rfu|ready|beres|kelar|finish)\\b")

    private val MONTHS = mapOf(
        "januari" to 1, "jan" to 1, "februari" to 2, "feb" to 2, "pebruari" to 2, "maret" to 3, "mar" to 3,
        "april" to 4, "apr" to 4, "mei" to 5, "may" to 5, "juni" to 6, "jun" to 6, "juli" to 7, "jul" to 7,
        "agustus" to 8, "agu" to 8, "agt" to 8, "aug" to 8, "august" to 8, "september" to 9, "sep" to 9, "sept" to 9,
        "oktober" to 10, "okt" to 10, "oct" to 10, "october" to 10, "november" to 11, "nov" to 11, "nopember" to 11,
        "desember" to 12, "des" to 12, "dec" to 12, "december" to 12, "january" to 1, "february" to 2, "march" to 3,
        "june" to 6, "july" to 7
    )
    private val DATE_NUMERIC = Regex("(?<!\\d)(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2}|\\d{4})(?!\\d)")
    private val DATE_TEXT = Regex("(?<!\\d)(\\d{1,2})\\s+([a-z]{3,9})\\.?,?\\s+(\\d{4})(?!\\d)")

    // =====================================================================
    // Label baris (bagian 6)
    // =====================================================================

    enum class Field { DATE, SHIFT, UNIT, HM, START, FINISH, LOCATION, PROBLEM, ACTION, STATUS, MP, SUPERVISOR, OPERATOR, NOTE, FINDING }

    private val LABELS: Map<Field, Set<String>> = mapOf(
        Field.DATE to setOf("date", "tanggal", "tgl", "hari/tanggal", "hari"),
        Field.SHIFT to setOf("shift"),
        Field.UNIT to setOf("code unit", "kode unit", "unit", "no unit", "unit no", "code number", "no lambung", "cn", "c/n", "unit code", "equipment"),
        Field.HM to setOf("hm", "hm/km", "hour meter", "odometer", "km"),
        Field.START to setOf("start", "mulai", "jam mulai", "bd start", "waktu mulai", "jam bd", "start bd", "mulai bd", "jam breakdown", "time in"),
        Field.FINISH to setOf("finish", "selesai", "jam selesai", "stop", "bd stop", "jam rfu", "jam ready", "finish bd", "selesai bd", "time out"),
        Field.LOCATION to setOf("location", "lokasi", "posisi", "lokasi/posisi", "area"),
        Field.PROBLEM to setOf("problem", "kendala", "keluhan", "keluhan operator", "masalah", "trouble", "kerusakan"),
        Field.ACTION to setOf("action", "tindakan", "perbaikan", "pekerjaan", "troubleshooting", "penanganan", "activity", "aktivitas"),
        Field.STATUS to setOf("status", "status unit"),
        Field.MP to setOf("mp", "man power", "mekanik", "teknisi", "pelaksana"),
        Field.SUPERVISOR to setOf("pengawas", "pengawas lapangan", "supervisor", "gl"),
        Field.OPERATOR to setOf("operator", "driver"),
        Field.NOTE to setOf("note", "noted", "catatan", "keterangan"),
        Field.FINDING to setOf("temuan")
    )

    private val CORE_FIELDS = setOf(Field.PROBLEM, Field.ACTION, Field.STATUS, Field.START, Field.FINISH)

    private val PARENTHESES = Regex("\\([^)]*\\)")
    private val LABEL_MARKS = Regex("[*_.]")
    private val SLASHES = Regex("\\s*/\\s*")
    private val BLANKS = Regex("\\s+")

    /**
     * Letak pemisah label di satu baris: awal tandanya, dan awal isiannya. Tandanya ":" atau "=", juga yang dihias seperti "<=>", "=>", atau "::".
     * Null bila tidak ada dalam 40 huruf pertama.
     */
    internal fun separatorOf(line: String): Pair<Int, Int>? {
        val at = line.take(40).indexOfFirst { it == ':' || it == '=' }
        if (at <= 0) return null
        var from = at
        while (from > 0 && line[from - 1] in "<>~-=" ) from--
        var to = at + 1
        while (to < line.length && line[to] in ":=<>~") to++
        return if (from == 0) null else from to to
    }

    /** Label = teks sebelum ':' atau '=' pertama (dalam 40 karakter pertama); isi kurung & tanda *_. diabaikan. */
    fun labelOf(line: String): Pair<Field, String>? {
        val (idx, after) = separatorOf(line) ?: return null
        val rawLabel = line.substring(0, idx)
        val label = rawLabel
            .replace(PARENTHESES, " ")
            .replace(LABEL_MARKS, "")
            .lowercase(Locale.ROOT)
            .replace(SLASHES, "/")
            .replace(BLANKS, " ")
            .trim { !it.isLetterOrDigit() }
        if (label.isEmpty() || label.any { it.isDigit() }) return null
        val value = line.substring(after).trim()
        for ((field, names) in LABELS) {
            if (label in names) return field to value
        }
        // Label gabungan "PROBLEM / KENDALA", "Lokasi / Posisi", "DRIVER/OPERATOR".
        val parts = label.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size > 1) {
            for ((field, names) in LABELS) {
                if (parts.any { it in names }) return field to value
            }
        }
        return null
    }

    // =====================================================================
    // Klasifikasi (9.3)
    // =====================================================================

    /** Nomor "aturan" untuk keputusan yang diambil AI atau koreksi pengguna (1–11 = aturan panduan bagian 9.3). */
    const val RULE_AI = 12
    const val RULE_LESSON = 13

    /**
     * Menilai satu pesan. Aturan panduan (9.3) membaca format, unit, status, dan jam; AI ([BdBrain]) menilai
     * maksud kalimatnya, karena kode unit saja belum berarti laporan ("DT 911 perdana RNI" adalah info ritase).
     * Yang tertulis jelas (format laporan, kata BD/RFU) tidak pernah dibuang hanya karena AI.
     */
    fun classify(input: BdInput): BdResult {
        // "jm 10.40", "jam 10,40", dan "redy" dibaca seperti tulisan bakunya; "Ready per jam sekarang" sebagai "Ready jam 08.45", jam pesannya dikirim.
        val clock = BdNow.clock(input.sentAt, input.zone)
        // "baut togroad", "over hit", dan "BB pos 8" dinilai seperti tulisan bakunya: baut torque rod, over heat, dan ban bocor.
        val words = BdSpelling.read(input.text) { input.knowledge?.isName(it) == true }
        val tidy = BdWriting.tidy(words?.text ?: input.text)
        val now = BdNow.replace(tidy?.text ?: words?.text ?: input.text, clock)
        val text = now?.first ?: tidy?.text ?: words?.text ?: return classify(input, null)
        val r = classify(input.copy(text = text), null, said = input.text)
        if (r.verdict == BdVerdict.OBROLAN) return r
        return r.copy(reasons = r.reasons + words?.notes.orEmpty() + tidy?.notes.orEmpty() + listOfNotNull(now?.let { "\"${it.second.first().written}\" dibaca $clock, jam pesannya dikirim" }))
    }

    /** [accepted] = nomor tanpa jenis yang sudah dipastikan dari isi pesannya. [said] = kalimat aslinya bila "per jam sekarang" sudah ditulis sebagai jam. */
    private fun classify(input: BdInput, accepted: BdUnitGuess?, said: String? = null): BdResult {
        val zone = input.zone
        val sentDate = Instant.ofEpochMilli(input.sentAt).atZone(zone).toLocalDate()
        val problemPattern = problemRegex(input.extraProblemWords)

        val normalized = normalize(input.text)
        val lower = normalized.lowercase(Locale.ROOT)
        val lines = lower.split('\n').filter { it.isNotBlank() }
        val firstLine = lines.firstOrNull().orEmpty()
        val labels = lines.mapNotNull { labelOf(it) }

        // Unit yang jenisnya salah ketik atau tidak ditulis. Yang pasti dibaca sebagai unit di semua langkah berikutnya; yang belum, ditanyakan.
        val hm = BdUnitSense.hmOf(labels.firstOrNull { it.first == Field.HM }?.second)
        fun asWritten(g: BdUnitGuess): BdUnitGuess = normalized.indexOf(g.typed, ignoreCase = true).let { at -> if (at < 0) g else g.copy(written = normalized.substring(at, at + g.typed.length)) }
        val guesses = if (accepted != null) listOf(accepted) else BdUnitSense.find(
            lower, input.extraUnitPrefixes, input.knowledge, label = labels.firstOrNull { it.first == Field.UNIT }?.second,
            hm = hm, place = labels.firstOrNull { it.first == Field.LOCATION }?.second, sender = input.sender
        ).map(::asWritten)
        // Ejaan yang diajarkan ("exka=ex") sudah dinilai di atas bersama daftar unit; yang pasti masuk sebagai satu tulisan untuk satu unit.
        val prefixes = input.extraUnitPrefixes.filter { '=' !in it } + guesses.filter { it.sure }.map { it.entry }
        val unitPattern = unitPattern(prefixes)

        fun analysis(labeled: Boolean, ai: BdOpinion?) =
            analyze(lower, unitPattern, sentDate, zone, input.sentAt, labeled, ai, prefixes, input.skill)

        fun result(
            verdict: BdVerdict, rule: Int, reasons: List<String>, a: Analysis, extraFlags: List<String> = emptyList(),
            ai: BdOpinion? = null, keywords: List<String> = emptyList(), numberOnly: String? = null, looseUnit: String? = null, ask: BdUnitGuess? = null
        ) = BdResult(
            verdict = verdict,
            rule = rule,
            // Yang dibetulkan selalu terlihat: tulisan aslinya, bacaannya, dan alasannya.
            reasons = if (verdict == BdVerdict.OBROLAN) reasons else reasons + guesses.filter { it.sure && it.code in a.units.map { u -> u.code } }.map(::readingNote),
            units = a.units,
            status = a.units.firstOrNull()?.status ?: a.statusWithoutUnit ?: BdStatus.BELUM_TERTULIS,
            job = a.job,
            start = a.start,
            finish = a.finish,
            writtenDate = a.writtenDate,
            shiftDate = a.shiftDate,
            shift = a.shift,
            flags = (if (verdict == BdVerdict.OBROLAN) emptyList() else a.flags + extraFlags).distinct(),
            detailFollows = a.detailFollows,
            titleUnit = a.titleUnit,
            titleKind = a.titleKind,
            intent = ai?.intent,
            confidence = ai?.confidence,
            keywords = keywords,
            numberOnly = numberOnly,
            looseUnit = looseUnit,
            unitAsk = ask,
            move = a.move
        )

        // --- Aturan 1: kosong, pesan sistem, media tanpa keterangan, "Laporan … sudah/diterima" ---
        val dismissed = when {
            input.isSystem || isWhatsAppSystemText(lower) -> "pesan sistem WhatsApp"
            normalized.isBlank() -> if (input.isMedia) "media tanpa keterangan" else "pesan kosong"
            lines.size <= 1 && !unitPattern.regex.containsMatchIn(lower) && LAPORAN_SUDAH.containsMatchIn(firstLine) ->
                "kalimat \"Laporan … sudah/diterima\" tanpa kode unit"
            else -> null
        }
        if (dismissed != null) return result(BdVerdict.OBROLAN, 1, listOf(dismissed), analysis(false, null))

        val prepared = BdFeatures.prepare(input.text, prefixes)
        val ai = if (input.useAi) BdBrain.read(prepared, input.skill) else null

        // --- Aturan 2 & 3: judul laporan, atau minimal dua label termasuk unit dan salah satu problem/tindakan/status/jam ---
        val appTitle = JUDUL_APLIKASI.find(firstLine)
        val plainTitle = appTitle == null && JUDUL.containsMatchIn(firstLine)
        val fields = labels.map { it.first }.toSet()
        val form = fields.size >= 2 && Field.UNIT in fields && fields.any { it in CORE_FIELDS }
        val formatted = appTitle != null || plainTitle || form

        val a = analysis(formatted, ai)
        val hasUnit = a.units.isNotEmpty()
        val unitText = a.units.joinToString(", ") { it.code }
        val statusWord = statusMatch(lower)?.second
        val problemWord = problemPattern.find(lower)?.value
        val hasTime = TIME.containsMatchIn(lower)
        /** Kata yang tidak mungkin diabaikan: BD, breakdown, RFU, rusak. */
        val explicit = STATUS_EXPLICIT.find(lower)?.value

        val rule = if (formatted) {
            val why = when {
                appTitle != null -> "judul format aplikasi: ${appTitle.value.trim().uppercase(Locale.ROOT)}"
                plainTitle -> "judul laporan: \"${firstLine.take(60)}\""
                else -> "label laporan: ${fields.joinToString(", ") { fieldLabel(it) }}"
            }
            if (a.detailFollows) {
                return result(
                    BdVerdict.CEK, 2, listOf(why, "foto berketerangan judul saja; rincian laporan ada di pesan berikutnya"), a,
                    listOf("rincian di pesan berikutnya belum tertangkap")
                )
            }
            Draft(BdVerdict.LAPORAN, if (appTitle != null || plainTitle) 2 else 3, listOf(why) + a.unitReason())
        } else {
            freeTextRules(normalized, lower, a, statusWord, problemWord, hasTime, unitText)
        }
        // Unitnya ditulis tetapi belum pasti: pertanyaannya hanya bila tidak ada unit lain yang terbaca.
        val misnumbered = a.units.singleOrNull()?.takeIf { u -> guesses.none { it.sure && it.code == u.code } }
            ?.let { BdUnitSense.misnumbered(it, hm ?: hmIn(lower), input.extraUnitPrefixes, input.knowledge) }?.let(::asWritten)
        // Kode baku yang pernah diganti pengguna untuk pengirim lain: dipakai seperti tertulis, sambil ditanyakan.
        val doubted = a.units.singleOrNull()?.let { u -> guesses.firstOrNull { !it.sure && it.doubt != null && u.code in it.options } }
        // "EX 919 ban bocor": excavator memakai track, jadi nomor atau jenis unitnya salah tulis.
        val tyreless = a.units.singleOrNull()?.takeIf { doubted == null && misnumbered == null }?.let { BdUnitSense.tyreless(it, lower, input.knowledge) }?.let(::asWritten)
        val ask = if (hasUnit) doubted ?: misnumbered ?: tyreless else guesses.firstOrNull { !it.sure } ?: unknownCode(lower, input.knowledge)?.let(::asWritten)
        if (ai == null) return result(rule.verdict, rule.number, rule.reasons, a, rule.flags, ask = ask)
        // "905 rem blong", hanya satu unit bernomor itu di daftar, dan isinya jelas laporan kerusakan.
        if (accepted == null && !hasUnit && ask != null && ask.word.isEmpty() && ask.options.size == 1 && input.knowledge != null && problemWord != null && ai.report >= 0.9f) {
            return classify(input, ask.copy(sure = true), said)
        }

        // --- AI menilai maksudnya ---
        val view = a.best ?: (prepared to ai) // pesan berisi beberapa unit: bagian yang paling mirip laporan
        val p = view.second.report
        val looseUnit = if (hasUnit) null else ask?.code ?: looseUnitOf(lower)
        val numberOnly = if (hasUnit || looseUnit != null) null else bareNumber(lower)
        // Isian yang memang isi laporan: problem, tindakan, atau status yang dikenali.
        val contentful = appTitle != null || labels.any { (f, v) ->
            v.any { it.isLetterOrDigit() } && (f == Field.PROBLEM || f == Field.ACTION || (f == Field.STATUS && statusOfLabelValue(v) != null))
        }
        // Komponen dan kerusakannya tertulis ("ban dalam kempes"), walaupun katanya tidak ada di daftar masalah panduan.
        val damage = prepared.tokens.any { BdLexicon.Group.RUSAK in BdLexicon.groupsOf(it) }
        val part = prepared.tokens.any { BdLexicon.Group.KOMPONEN in BdLexicon.groupsOf(it) }
        val worded = damage && part
        val work = prepared.tokens.any { BdLexicon.Group.KERJA in BdLexicon.groupsOf(it) }
        // "DT 901 di workshop": posisinya dicatat, tetapi bukan laporan, kecuali Anda mengajarkan sebaliknya.
        val positional = rule.number == 10 && hasUnit && BdUnitNotes.onlyPosition(lower, unitSpans(lower, unitPattern(input.extraUnitPrefixes)).map { it.second })
        val decided: BdVerdict = when {
            appTitle != null -> BdVerdict.LAPORAN
            // "otw workshop", "sudah tiba di workshop", "Ready DT 901": menurut AI mirip info operasional, padahal keadaan unitnya berubah.
            // "ready malam ini DT 34 EX 11 ADT 9" adalah jumlah unit tiap jenis.
            hasUnit && a.move?.needsOpen == false && !((a.move == BdMove.READY || a.move == BdMove.READY_LATER) && a.units.map { it.type }.distinct().size > 1 && a.units.all { it.code.substringAfterLast('-').length < 3 }) -> BdVerdict.LAPORAN
            formatted -> when {
                contentful -> if (p >= 0.08f || explicit != null) BdVerdict.LAPORAN else BdVerdict.CEK
                p >= 0.5f -> BdVerdict.LAPORAN
                explicit != null -> if (p >= 0.1f) BdVerdict.CEK else BdVerdict.OBROLAN
                else -> if (p >= 0.3f) BdVerdict.CEK else BdVerdict.OBROLAN
            }
            // Pertanyaan pendek tentang kerusakan/jam unit tetap diperiksa pengguna (7.3); pertanyaan lain bukan laporan.
            rule.number == 4 -> when {
                rule.verdict == BdVerdict.CEK -> if (p >= 0.12f) BdVerdict.CEK else BdVerdict.OBROLAN
                else -> if (worded && p >= 0.5f) BdVerdict.CEK else BdVerdict.OBROLAN
            }
            rule.number == 5 -> BdVerdict.OBROLAN
            hasUnit -> when {
                p >= 0.6f -> BdVerdict.LAPORAN
                positional -> BdVerdict.OBROLAN
                explicit != null -> if (p >= 0.1f) BdVerdict.CEK else BdVerdict.OBROLAN
                rule.verdict == BdVerdict.LAPORAN || worded -> if (p >= 0.2f) BdVerdict.CEK else BdVerdict.OBROLAN
                // "penutup vessel tidak rapat": bagian unitnya disebut, tetapi katanya tidak ada di daftar kerusakan. Ditanyakan, bukan dibuang diam-diam.
                else -> if (p >= if (part) 0.15f else if (work) 0.3f else 0.42f) BdVerdict.CEK else BdVerdict.OBROLAN
            }
            (numberOnly != null || looseUnit != null) && p >= 0.5f -> BdVerdict.CEK
            rule.verdict == BdVerdict.CEK -> if (p >= 0.4f) BdVerdict.CEK else BdVerdict.OBROLAN
            else -> if (p >= 0.6f) BdVerdict.CEK else BdVerdict.OBROLAN
        }

        // --- Koreksi pengguna yang mirip (9.9): yang tertulis jelas tetap laporan ---
        val lesson = input.lessons.nearest(if (said == null) prepared else BdFeatures.prepare(said, prefixes))
        val learned = when {
            lesson == null || rule.number == 5 -> decided
            lesson.lesson.isReport -> when {
                decided == BdVerdict.LAPORAN -> decided
                lesson.similarity >= BdLikeness.SAME && hasUnit -> BdVerdict.LAPORAN
                else -> BdVerdict.CEK
            }
            decided == BdVerdict.OBROLAN || contentful || explicit != null -> decided
            damage && p >= 0.85f && lesson.count < 2 -> decided
            lesson.similarity >= BdLikeness.SAME || decided == BdVerdict.CEK -> BdVerdict.OBROLAN
            else -> BdVerdict.CEK
        }

        val keywords = if (input.explain) BdBrain.keywords(view.first, view.second, skill = input.skill) else emptyList()
        val reasons = ArrayList<String>()
        val flags = ArrayList(rule.flags)
        if (learned != decided && lesson != null) {
            val said = if (lesson.lesson.isReport) "Anda tandai laporan" else "Anda hapus (bukan laporan)"
            reasons += "mirip pesan yang pernah $said: \"${lesson.lesson.text.replace('\n', ' ').take(60)}\""
        }
        when {
            // Aturan tidak menemukan apa-apa, tetapi AI membacanya sebagai laporan: alasannya cukup unit dan pendapat AI.
            learned != BdVerdict.OBROLAN && (rule.verdict == BdVerdict.OBROLAN && rule.number != 4 || learned == BdVerdict.LAPORAN && rule.number == 10) ->
                if (hasUnit) reasons += "unit $unitText"
            learned != BdVerdict.OBROLAN || rule.verdict == BdVerdict.OBROLAN -> reasons += rule.reasons
            positional -> reasons += "hanya menyebut posisi atau HM $unitText"
            hasUnit -> reasons += "$unitText disebut, tetapi isinya bukan laporan mekanik"
        }
        if (a.move != null && hasUnit && learned != BdVerdict.OBROLAN) reasons += "keadaan unitnya: ${a.move.label}"
        val doubt = decided == BdVerdict.CEK && p in 0.1f..0.9f
        // Pertanyaan pendek ditentukan aturan 7.3; pendapat AI yang sebaliknya hanya membingungkan.
        if ((rule.number != 4 && !positional) || learned != BdVerdict.OBROLAN || !view.second.intent.isReport) {
            reasons += (if (doubt) "AI ragu, kemungkinan laporan ${(p * 100).toInt()}%" else "AI: ${view.second.intent.label}, yakin ${view.second.confidence}%") +
                if (keywords.isEmpty()) "" else " (kata penentu: ${keywords.joinToString(", ")})"
        }
        if (learned == BdVerdict.CEK && !hasUnit) {
            flags.remove("unit tidak tertulis")
            flags += when {
                ask != null -> ask.note
                looseUnit != null -> "kode unit $looseUnit ditulis dengan cara yang tidak dibaca alat Base Control"
                numberOnly != null -> "jenis unit tidak tertulis (hanya nomor $numberOnly)"
                else -> "unit tidak tertulis"
            }
        } else if (learned != BdVerdict.OBROLAN && ask != null) flags += ask.note
        a.units.singleOrNull()?.let { BdUnitSense.hmNote(it.code, hm ?: hmIn(lower), input.knowledge) }?.let { flags += it }
        val number = when {
            learned != decided -> RULE_LESSON
            decided != rule.verdict -> RULE_AI
            else -> rule.number
        }
        val same = lesson?.takeIf { it.similarity >= BdLikeness.SAME }?.lesson
        val r = result(learned, number, reasons, a, flags, view.second, keywords, numberOnly, looseUnit, ask).copy(taught = same?.isReport)
        // Jenis pesan yang praktis sama pernah diganti pengguna: laporan ini mengikutinya.
        val kind = same?.takeIf { it.isReport && learned != BdVerdict.OBROLAN && a.units.size <= 1 && it.written == statusMatch(lower)?.first }?.intent ?: return r
        val (status, job) = kind.applyTo(r.status, r.job)
        if (status == r.status && job == r.job) return r
        val units = r.units.map { it.copy(status = status, job = job) }
        return r.copy(
            status = status, job = job, units = units, reasons = r.reasons + "jenisnya mengikuti laporan serupa yang Anda ganti: \"${same.text.replace('\n', ' ').take(60)}\"",
            // Tanda yang menyangkut status lamanya diganti dengan yang sesuai status barunya.
            flags = r.flags.filterNot { it.startsWith(NO_FINISH) || it.startsWith("status ") || it.endsWith(STILL_RUNNING) || it.endsWith(ON_THE_WAY) } + units.mapNotNull(::statusFlag)
        )
    }

    private const val NO_FINISH = "jam selesai tidak tertulis"
    private const val STILL_RUNNING = "masih running: pengingat, bukan BD"
    private const val ON_THE_WAY = "menuju workshop: belum BD, BD mulai saat unitnya tiba"
    private fun statusFlag(u: BdUnit): String? = if (u.status == BdStatus.RFU && u.finish == null) "$NO_FINISH (${u.code})" else if (u.status == BdStatus.RUNNING) "${u.code} $STILL_RUNNING" else null

    private fun readingNote(g: BdUnitGuess): String = "unit ditulis \"${g.written}\", dibaca ${g.code}" + if (g.why.isEmpty()) "" else ": ${g.why.joinToString(", ")}"

    /** HM di kalimat bebas ("DT 901 HM 14.023 rem blong"). */
    private fun hmIn(lower: String): Int? = FREE_HM.find(lower)?.groupValues?.get(1)?.let(BdUnitSense::hmOf)
    private val FREE_HM = Regex("\\bhm\\s*[:=]?\\s*(\\d[\\d.,]*)")

    private class Draft(val verdict: BdVerdict, val number: Int, val reasons: List<String>, val flags: List<String> = emptyList())

    /** Aturan 4–11 (9.3) untuk kalimat bebas, dipakai sebagai bukti tertulis di samping pendapat AI. */
    private fun freeTextRules(
        normalized: String, lower: String, a: Analysis, statusWord: String?, problemWord: String?, hasTime: Boolean, unitText: String
    ): Draft {
        val hasUnit = a.units.isNotEmpty()

        // --- Aturan 4: pertanyaan pendek ---
        if (lower.trimEnd().endsWith("?") && normalized.length < 80) {
            return if (hasUnit && (problemWord != null || hasTime)) {
                Draft(
                    BdVerdict.CEK, 4,
                    listOf("pertanyaan pendek", "memuat unit $unitText dan ${if (problemWord != null) "kata masalah \"$problemWord\"" else "jam"}")
                )
            } else {
                Draft(BdVerdict.OBROLAN, 4, listOf("pertanyaan pendek"))
            }
        }
        // --- Aturan 5: sapaan pendek tanpa unit & tanpa kata status ---
        if (!hasUnit && statusWord == null && normalized.length < 40) {
            GREETING_START.find(lower)?.let { m -> return Draft(BdVerdict.OBROLAN, 5, listOf("sapaan pendek \"${m.value}\"")) }
        }
        // --- Aturan 6: unit + kata status, atau unit + pekerjaan terjadwal + kata selesai/jam ---
        if (hasUnit && statusWord != null) {
            return Draft(BdVerdict.LAPORAN, 6, listOf("unit $unitText", "kata status \"$statusWord\""))
        }
        if (hasUnit && a.job.isScheduled && (SCHEDULED_DONE.containsMatchIn(lower) || hasTime)) {
            val cue = SCHEDULED_DONE.find(lower)?.value ?: "jam"
            return Draft(BdVerdict.LAPORAN, 6, listOf("unit $unitText", "pekerjaan terjadwal \"${a.job.label.lowercase(Locale.ROOT)}\" + \"$cue\""))
        }
        // --- Aturan 7: unit + kata masalah ---
        if (hasUnit && problemWord != null) {
            return Draft(BdVerdict.LAPORAN, 7, listOf("unit $unitText", "kata masalah \"$problemWord\""))
        }
        // --- Aturan 8: memuat @, atau diawali tolong/mohon/minta ---
        if (lower.contains('@')) return Draft(BdVerdict.OBROLAN, 8, listOf("memuat tanda @ (sapaan/penugasan)"))
        REQUEST_START.find(lower)?.let { return Draft(BdVerdict.OBROLAN, 8, listOf("diawali \"${it.value}\"")) }
        // --- Aturan 9: kata status tanpa kode unit ---
        if (!hasUnit && statusWord != null) {
            return Draft(BdVerdict.CEK, 9, listOf("kata status \"$statusWord\" tanpa kode unit"), listOf("unit tidak tertulis"))
        }
        // --- Aturan 10: kode unit saja, atau kata masalah + jam tanpa kode unit ---
        if (hasUnit) return Draft(BdVerdict.CEK, 10, listOf("kode unit $unitText tanpa kata status atau masalah"))
        if (problemWord != null && hasTime) {
            return Draft(BdVerdict.CEK, 10, listOf("kata masalah \"$problemWord\" + jam, tanpa kode unit"), listOf("unit tidak tertulis"))
        }
        // --- Aturan 11 ---
        return Draft(BdVerdict.OBROLAN, 11, listOf("tidak ada tanda laporan"))
    }

    private fun fieldLabel(f: Field): String = when (f) {
        Field.DATE -> "tanggal"; Field.SHIFT -> "shift"; Field.UNIT -> "unit"; Field.HM -> "HM"
        Field.START -> "jam mulai"; Field.FINISH -> "jam selesai"; Field.LOCATION -> "lokasi"; Field.PROBLEM -> "problem"
        Field.ACTION -> "tindakan"; Field.STATUS -> "status"; Field.MP -> "man power"; Field.SUPERVISOR -> "pengawas"
        Field.OPERATOR -> "operator"; Field.NOTE -> "catatan"; Field.FINDING -> "temuan"
    }

    /** Teks pengganti dari WhatsApp (dicocokkan utuh). Pesan sistem dari impor sudah ditandai parser. */
    private val SYSTEM_TEXTS = listOf(
        Regex("^pesan ini (telah )?dihapus\\.?$"), Regex("^(anda|kamu) menghapus pesan ini\\.?$"), Regex("^this message was deleted\\.?$"),
        Regex("^you deleted this message\\.?$"), Regex("^<?media (tidak disertakan|omitted)>?$"), Regex("^<?(file|berkas) (tidak disertakan|omitted)>?$"),
        Regex("^pesan dan panggilan terenkripsi.*"), Regex("^messages and calls are end-to-end encrypted.*"),
        Regex("^<?pesan ini diedit>?$"), Regex("^<?this message was edited>?$"), Regex("^null$")
    )

    private fun isWhatsAppSystemText(lower: String): Boolean {
        if (lower.contains('\n') || lower.length > 120) return false
        return SYSTEM_TEXTS.any { it.matches(lower.trim()) }
    }

    /** Kata status pertama beserta artinya (urutan: RUNNING, RFU, CONTINUE, BD). "belum ready" berarti CONTINUE, bukan RFU. */
    private fun statusMatch(lower: String): Pair<BdStatus, String>? {
        STATUS_RUNNING.find(lower)?.let { return BdStatus.RUNNING to it.value }
        val notYet = STATUS_NOT_YET.find(lower)
        val notReady = STATUS_NOT_READY.find(lower)
        val rest = if (notYet == null && notReady == null) lower else STATUS_NOT_READY.replace(STATUS_NOT_YET.replace(lower, " "), " ")
        STATUS_RFU.find(rest)?.let { return BdStatus.RFU to it.value }
        // "mohon tindak lanjut" dan "unit tidak bisa lanjut" bukan pekerjaan yang dilanjutkan.
        (notYet ?: STATUS_CONTINUE.find(lower.replace(FOLLOW_UP, " ").replace(BdWriting.CANNOT_GO_ON, " ")))?.let { return BdStatus.CONTINUE to it.value }
        (STATUS_BD.find(lower) ?: notReady)?.let { return BdStatus.BD to it.value }
        return null
    }

    private fun statusOfText(lower: String): BdStatus? = statusMatch(lower)?.first

    /** Status yang tertulis di teks huruf kecil ini; null bila tidak ada kata statusnya. */
    internal fun statusIn(lower: String): BdStatus? = statusMatch(lower)?.first

    /** Kata statusnya benar-benar tertulis (bukan dugaan AI). */
    internal fun hasStatusWord(text: String): Boolean = statusMatch(normalize(text).lowercase(Locale.ROOT)) != null

    /** Status dari isian label "Status :" (mis. "Rfu", "continue", "Beroperasi"). */
    private fun statusOfLabelValue(value: String): BdStatus? {
        val v = value.lowercase(Locale.ROOT).trim()
        if (v.isEmpty()) return null
        val s = statusOfText(v)
        if (s != BdStatus.RFU && s != BdStatus.CONTINUE && Regex("\\b(running|beroperasi|operasi|jalan)\\b").containsMatchIn(v)) return BdStatus.RUNNING
        return s
    }

    // =====================================================================
    // Analisis isi: unit, status, jenis, jam, tanggal & shift (9.4)
    // =====================================================================

    private class Analysis(
        val units: List<BdUnit>,
        val statusWithoutUnit: BdStatus?,
        val job: BdJob,
        val start: String?,
        val finish: String?,
        val writtenDate: LocalDate?,
        val shiftDate: LocalDate,
        val shift: BdShift,
        val flags: List<String>,
        val detailFollows: Boolean,
        val titleUnit: String?,
        val titleKind: String?,
        /** Bagian yang paling mirip laporan di pesan berisi beberapa unit; null = pakai penilaian seluruh pesan. */
        val best: Pair<BdFeatures.Prepared, BdOpinion>?,
        val move: BdMove?
    ) {
        fun unitReason(): List<String> = if (units.isEmpty()) emptyList() else listOf("unit ${units.joinToString(", ") { it.code }}")
    }

    private data class TimeHit(val time: LocalTime, val text: String, val isFinish: Boolean)

    private fun analyze(
        lower: String,
        unitPattern: UnitPattern,
        sentDate: LocalDate,
        zone: ZoneId,
        sentAt: Long,
        labeled: Boolean,
        ai: BdOpinion?,
        prefixes: Collection<String>,
        skill: BdSkill?
    ): Analysis {
        val lines = lower.split('\n').filter { it.isNotBlank() }
        val flags = ArrayList<String>()
        val labels = lines.mapNotNull { labelOf(it) }

        // Judul format aplikasi (6.4) & foto dengan rincian menyusul (6.5).
        val appTitle = lines.firstOrNull()?.let { JUDUL_APLIKASI.find(it) }
        val titleUnitRaw = appTitle?.groupValues?.get(1)
        val titleKind = appTitle?.groupValues?.get(2)?.replace(Regex("\\s+"), " ")
        val detailFollows = appTitle != null && lower.contains("rincian laporan di pesan berikutnya")

        // --- Jenis pekerjaan (7.7) ---
        val job = jobFor(lower, titleKind, ai)

        // --- Jam ---
        val times = ArrayList<TimeHit>()
        val labeledStart = labels.firstOrNull { it.first == Field.START }?.second
        val labeledFinish = labels.firstOrNull { it.first == Field.FINISH }?.second
        if (labeled) {
            val stop = labeledFinish?.let(::labelTime)
            // Greasing/inspeksi berjam "00.00" yang selesai siang atau malam: jam mulainya tidak diisi, sama seperti cara alat membacanya.
            val begin = labeledStart?.let(::labelTime)?.takeUnless { job.isScheduled && it == LocalTime.MIDNIGHT && stop != null && stop.hour >= 4 }
            begin?.let { times += TimeHit(it, clockText(it), false) }
            stop?.let { times += TimeHit(it, clockText(it), true) }
        }
        val freeTimes = if (labeled && (labeledStart != null || labeledFinish != null)) emptyList() else timesIn(lines)
        times += freeTimes

        // --- Unit & status per unit ---
        val unitEntries = ArrayList<BdUnit>()
        var best: Pair<BdFeatures.Prepared, BdOpinion>? = null
        var move: BdMove? = null
        val moves = HashMap<String, BdMove>()
        val statusFromLabel = labels.firstOrNull { it.first == Field.STATUS }?.second?.let { statusOfLabelValue(it) }
        val statusFromTitle = when (titleKind) {
            "breakdown" -> BdStatus.BD
            "continue" -> BdStatus.CONTINUE
            "rfu" -> BdStatus.RFU
            "masih running" -> BdStatus.RUNNING
            else -> null
        }
        // Judul lalu daftar beberapa unit ("Laporan BD" + satu baris per unit) dibaca per baris, bukan sebagai satu formulir.
        val listed = labeled && appTitle == null && labels.none { it.first == Field.UNIT } &&
            findUnits(lower, unitPattern).map { it.code }.distinct().size > 1
        if (labeled && !listed) {
            // Satu unit per laporan berformat: dari label unit, judul, atau kode unit pertama.
            val unitValue = labels.firstOrNull { it.first == Field.UNIT }?.second
            val m = unitValue?.let { unitPattern.regex.find(it) } ?: titleUnitRaw?.let { unitPattern.regex.find(it) } ?: unitPattern.regex.find(lower)
            val scheduledDone = job.isScheduled && (labeledFinish?.let(::labelTime) != null || SCHEDULED_DONE.containsMatchIn(lower))
            // Isian "Status :" paling dipercaya, lalu judul format aplikasi, lalu kata status di teks, lalu maksudnya menurut AI.
            val start = times.firstOrNull { !it.isFinish }?.text?.let { formatTime(it) }
            val finish = times.firstOrNull { it.isFinish }?.text?.let { formatTime(it) }
            // Formulir yang jam mulai dan selesainya belum diisi, dengan lokasi "otw workshop": unitnya belum BD.
            val told = BdMove.of(lower, lower)
            move = told?.takeIf { it == BdMove.TO_WORKSHOP && start == null && finish == null && statusFromLabel != BdStatus.RFU && statusFromLabel != BdStatus.CONTINUE }
            val text = statusOfText(lower)?.let { w -> if (w == BdStatus.RFU && told == BdMove.READY_LATER) (if (STATUS_BD.containsMatchIn(lower)) BdStatus.BD else BdStatus.CONTINUE) else w }
            val status = if (move != null) BdStatus.RUNNING else statusFromLabel ?: statusFromTitle ?: text ?: when {
                scheduledDone -> BdStatus.RFU
                else -> ai?.status(0.75f) ?: BdStatus.BD
            }
            if (m != null) unitEntries += BdUnit(unitPattern.code(m), m.value, status, start, finish, job)
        } else {
            val free = unitsFromFreeText(lines, unitPattern, job, ai, prefixes, skill, Instant.ofEpochMilli(sentAt).atZone(zone).let { it.hour * 60 + it.minute })
            unitEntries += free.units
            flags += free.notes
            best = free.best
            moves += free.moves
            move = free.units.firstNotNullOfOrNull { free.moves[it.code]?.takeIf { m -> !m.needsOpen } } ?: free.moves.values.firstOrNull()
        }
        val statusWithoutUnit = if (unitEntries.isEmpty()) (statusFromLabel ?: statusOfText(lower) ?: ai?.status()) else null

        // --- Tanda tambahan ---
        for (u in unitEntries) {
            if (u.status == BdStatus.RUNNING && (moves[u.code] ?: move) == BdMove.TO_WORKSHOP) flags += "${u.code} $ON_THE_WAY" else statusFlag(u)?.let { flags += it }
        }

        // --- Tanggal tertulis & tanggal shift (9.4) ---
        val written = writtenDateOf(lines)
        val shiftLabel = labels.firstOrNull { it.first == Field.SHIFT }?.second ?: lines.firstNotNullOfOrNull { l ->
            Regex("^shift\\s*(1|2|day|night|siang|malam)\\b.*").find(l)?.groupValues?.get(1)
        }
        val sentLocal = Instant.ofEpochMilli(sentAt).atZone(zone)
        val sentTime = sentLocal.toLocalTime()
        val multiUnit = unitEntries.map { it.code }.distinct().size > 1
        val eventTime: LocalTime? = if (multiUnit) null else times.firstOrNull { !it.isFinish }?.time ?: times.firstOrNull()?.time
        val (shiftDate, shiftFromTime) = shiftDateOf(written, eventTime, sentDate, sentTime)
        val explicitShift = shiftLabel?.let { s ->
            val v = s.lowercase(Locale.ROOT)
            when {
                Regex("\\b(2|night|nigth|malam)\\b").containsMatchIn(v) -> BdShift.NIGHT
                Regex("\\b(1|day|siang|pagi)\\b").containsMatchIn(v) -> BdShift.DAY
                else -> null
            }
        }
        val shift = explicitShift ?: shiftFromTime

        val start = unitEntries.singleOrNull()?.start ?: if (unitEntries.isEmpty()) times.firstOrNull { !it.isFinish }?.text?.let { formatTime(it) } else null
        val finish = unitEntries.singleOrNull()?.finish ?: if (unitEntries.isEmpty()) times.firstOrNull { it.isFinish }?.text?.let { formatTime(it) } else null

        return Analysis(
            units = unitEntries.distinctBy { it.code },
            statusWithoutUnit = statusWithoutUnit,
            job = job,
            start = start,
            finish = finish,
            writtenDate = written,
            shiftDate = shiftDate,
            shift = shift,
            flags = flags.distinct(),
            detailFollows = detailFollows,
            titleUnit = titleUnitRaw?.let { raw -> unitPattern.regex.find(raw)?.let { unitPattern.code(it) } ?: raw.uppercase(Locale.ROOT) },
            titleKind = titleKind,
            best = best,
            move = move
        )
    }

    private val LIST_GAP = Regex("[\\s,;/&+\\-]*(?:dan|sama|serta|and|atau)?[\\s,;/&+\\-]*")
    private val PIECE_END = Regex("[\\s,;/&+\\-]*(?:\\b(?:dan|serta|lalu|sedangkan)\\s*)?$")
    private val PIECE_START = Regex("^[\\s,;/&+\\-]*(?:(?:dan|serta|lalu|sedangkan)\\b\\s*)?")
    private val LETTERS = Regex("[a-z]{2,}")

    /**
     * Beberapa unit di satu baris dengan masalahnya masing-masing dipecah per unit: "DT 903 BD kopling slip, DT 906 RFU ganti lampu".
     * Unit yang ditulis berderet ("DT 903, DT 906 BD ban bocor") tetap satu, karena masalahnya sama. [line] = baris huruf kecil.
     */
    internal fun splitUnits(line: String, prefixes: Collection<String>): List<IntRange> {
        if (line.isEmpty()) return emptyList()
        val whole = listOf(line.indices)
        val groups = ArrayList<IntRange>()
        for (m in unitPatternFor(prefixes).findAll(line)) {
            val last = groups.lastOrNull()
            if (last != null && LIST_GAP.matches(line.substring(last.last + 1, m.range.first))) groups[groups.size - 1] = last.first..m.range.last else groups += m.range
        }
        if (groups.size < 2) return whole
        // "kopling slip DT 903, lampu mati DT 906": masalahnya ditulis sebelum unitnya.
        val problemFirst = !LETTERS.containsMatchIn(line.substring(groups.last().last + 1)) && LETTERS.containsMatchIn(line.substring(0, groups.first().first))
        // Kata pembuka sebelum unit pertama ("RFU : DT 903 …, DT 906 …") berlaku untuk semua unit, jadi berdiri sendiri.
        val cuts = (listOf(0) + (if (problemFirst) groups.dropLast(1).map { it.last + 1 } else groups.map { it.first }) + line.length).distinct()
        return cuts.zipWithNext { a, b ->
            val piece = line.substring(a, b)
            val from = PIECE_START.find(piece)?.value?.length ?: 0
            val to = PIECE_END.find(piece)?.range?.first ?: piece.length
            a + minOf(from, to) until a + maxOf(from, to)
        }.filter { !it.isEmpty() }.ifEmpty { whole }
    }

    private class FreeUnits(val units: List<BdUnit>, val notes: List<String>, val best: Pair<BdFeatures.Prepared, BdOpinion>?, val moves: Map<String, BdMove>)

    /**
     * Unit di teks bebas: tiap baris yang memuat kode unit memulai bagian unit itu; baris lain ikut bagian sebelumnya.
     * Bila ada beberapa bagian, AI menilai tiap bagian sendiri: di satu pesan bisa ada unit BD dan unit yang hanya info.
     */
    private fun unitsFromFreeText(
        lines: List<String>, unitPattern: UnitPattern, job: BdJob, ai: BdOpinion?, prefixes: Collection<String>, skill: BdSkill?, sentMinute: Int
    ): FreeUnits {
        /** [whole] = berisi baris utuh; potongan satu baris hanya dipakai untuk status tiap unit, bukan untuk menilai pesannya. */
        class Segment(val units: List<UnitHit>, val text: StringBuilder, val whole: Boolean) {
            val codes: String get() = units.joinToString(", ") { it.code }
        }
        val segments = ArrayList<Segment>()
        for (line in lines) {
            val pieces = splitUnits(line, prefixes)
            for (piece in pieces.map { line.substring(it) }) {
                val found = findUnits(piece, unitPattern)
                when {
                    found.isNotEmpty() -> segments += Segment(found, StringBuilder(piece), pieces.size == 1)
                    segments.isNotEmpty() -> segments.last().text.append('\n').append(piece)
                    else -> segments += Segment(emptyList(), StringBuilder(piece), pieces.size == 1)
                }
            }
        }
        // Teks sebelum unit pertama (mis. "RFU malam ini:\nDT 901 …\nDT 902 …") berlaku untuk semua unit di bawahnya.
        val head = if (segments.size > 1 && segments.first().units.isEmpty()) segments.removeAt(0).text.toString() else null
        val headStatus = head?.let { h ->
            val kinds = listOf(STATUS_RFU, STATUS_CONTINUE, STATUS_BD).count { it.containsMatchIn(h) }
            if (kinds <= 1) statusOfText(h) else null
        }
        val multi = segments.size > 1

        class Part(val segment: Segment, val text: String, val bare: Boolean, val prepared: BdFeatures.Prepared?, val opinion: BdOpinion?)
        val parts = segments.filter { it.units.isNotEmpty() }.take(60).map { seg ->
            val own = seg.text.toString()
            if (ai == null || !multi) return@map Part(seg, if (head != null) head + "\n" + own else own, false, null, ai)
            val bare = BdFeatures.prepare(own, prefixes).tokens.all { w -> w.startsWith("#") || BdLexicon.Group.SAPA in BdLexicon.groupsOf(w) }
            if (bare) return@map Part(seg, own, true, null, ai)
            val prepared = BdFeatures.prepare(if (head != null) head + "\n" + own else own, prefixes)
            Part(seg, own, false, prepared, BdBrain.read(prepared, skill))
        }
        val strongest = parts.filter { it.segment.whole && it.prepared != null && it.opinion != null }.maxByOrNull { it.opinion!!.report }
        val best = strongest?.takeIf { ai != null && it.opinion!!.report > ai.report }?.let { it.prepared!! to it.opinion!! }
        val top = maxOf(ai?.report ?: 0f, best?.second?.report ?: 0f)

        val out = ArrayList<BdUnit>()
        val notes = ArrayList<String>()
        val moves = LinkedHashMap<String, BdMove>()
        for (part in parts) {
            val text = part.text
            val opinion = part.opinion
            val flat = text.split('\n').filter { it.isNotBlank() }.joinToString(", ").replace(BLANKS, " ")
            // "tadi sudah ready, sekarang rem blong lagi": Ready-nya sudah lewat.
            val again = BdAgain.rest(flat)
            // "sudah selesai ganti ban, lanjut ganti hose": baru sebagian, jadi BD-nya belum ditutup.
            val partial = again == null && BdPartial.unfinished(flat)
            val written = if (again != null) BdStatus.BD to "rusak lagi" else if (partial) BdStatus.CONTINUE to "belum selesai semua" else statusMatch(text)
            if (partial) notes += "pekerjaan ${part.segment.codes} belum selesai semua, jadi dibaca Continue"
            // "Unit ready:" lalu daftar kode unit saja: judulnya yang menulis keadaannya.
            val whole = if (part.bare && head != null) head + "\n" + text else text
            val move = BdMove.of(whole, TIME.replace(unitPattern.regex.replace(whole, " "), " "))
            if (move != null) for (u in part.segment.units) moves[u.code] = move
            if (multi && opinion != null && !part.bare && top >= 0.5f && opinion.report < 0.2f && !STATUS_EXPLICIT.containsMatchIn(text) && move?.needsOpen != false) {
                notes += part.segment.codes + " di pesan ini hanya info, tidak dihitung sebagai laporan"
                continue
            }
            val ownJob = if (multi) jobFor(text, null, opinion).let { if (it == BdJob.BREAKDOWN && part.bare) job else it } else job
            val times = timesIn(text.split('\n'))
            val scheduledDone = ownJob.isScheduled && (SCHEDULED_DONE.containsMatchIn(text) || times.isNotEmpty())
            val sure = opinion?.status(0.7f)
            val codes = part.segment.codes
            val read = when {
                move == BdMove.READY_LATER -> BdStatus.CONTINUE
                move == BdMove.READY -> BdStatus.RFU
                // "tunggu part, sudah di workshop" tetap CONTINUE.
                move == BdMove.TO_WORKSHOP && (written == null || written.first != BdStatus.CONTINUE || written.second.startsWith("lanjut")) -> BdStatus.RUNNING
                (move == BdMove.AT_WORKSHOP || move == BdMove.TOWED) && (written == null || written.first == BdStatus.RUNNING || written.second.startsWith("lanjut")) -> BdStatus.BD
                // "rem blong lanjut ke workshop": kata "lanjut" di sini bukan status, jadi maksud kalimatnya yang dipakai.
                written != null && !STATUS_EXPLICIT.containsMatchIn(text) && sure != null && sure != written.first &&
                    (written.second == "lanjut" || written.second == "ready") -> {
                    notes += "status $codes dibaca ${sure.label} oleh AI (kata \"${written.second}\" bukan status di kalimat ini)"
                    sure
                }
                written != null -> written.first
                headStatus != null -> headStatus
                scheduledDone -> BdStatus.RFU
                else -> {
                    // "hose bocor. unit aman di pinggir jalan": yang aman tempatnya. Kerusakan tanpa kata siap dan tanpa pekerjaan tetap BD.
                    // "sudah diganti tapi masih bocor": tanpa kata jalan atau operasi, kerusakan tidak pernah dianggap unit yang masih berjalan.
                    val guess = opinion?.status()?.let { g ->
                        if (BdTimes.damaged(text) && (g == BdStatus.RFU && !BdTimes.worked(text) || g == BdStatus.RUNNING && !MOVING.containsMatchIn(text))) BdStatus.BD else g
                    }
                    // Alat Base Control membaca kalimat tanpa kata status sebagai BD, jadi perbedaannya selalu ditulis.
                    if (guess != null && guess != BdStatus.BD) notes += "status $codes dibaca ${guess.label} oleh AI; alat bisa membacanya BD karena kata statusnya tidak tertulis"
                    guess ?: BdStatus.BD
                }
            }
            val roles = BdTimes.of(again ?: flat, read == BdStatus.RFU, sentMinute)
            // "bd jam 08.15 rem blong, selesai jam 10.40": pekerjaannya sudah selesai.
            val status = if (roles.done && read == BdStatus.BD) BdStatus.RFU else read
            var start = roles.start
            var finish = roles.finish
            // Pekerjaan terjadwal yang sudah selesai dengan satu jam tanpa kata "mulai": jam itu adalah jam selesai.
            if (finish == null && start != null && status == BdStatus.RFU && ownJob.isScheduled && times.size == 1 &&
                !Regex("\\b(mulai|start)\\b").containsMatchIn(text)
            ) {
                finish = start
                start = null
            }
            for (u in part.segment.units) out += BdUnit(u.code, u.raw, status, start, finish, ownJob)
            val listed = part.segment.units.filter { it.listed }
            if (listed.isNotEmpty()) {
                notes += "${listed.joinToString(", ") { it.code }} ditulis nomornya saja: alat hanya membaca ${part.segment.units.first { !it.listed }.code}, lengkapi di alat"
            }
        }
        return FreeUnits(out, notes, best, moves)
    }

    private fun timesIn(lines: List<String>): List<TimeHit> {
        val out = ArrayList<TimeHit>()
        for (line in lines) {
            val label = labelOf(line)?.first
            if (label == Field.DATE || label == Field.HM || label == Field.UNIT) continue
            for (m in TIME.findAll(line)) {
                val before = line.substring(0, m.range.first).takeLast(28)
                // Jam sesudah ready/rfu/selesai/finish/stop = jam selesai, kecuali ada jam lain di antaranya.
                // Di kalimat bebas, kata terdekat di depan jam yang menentukan: "selesai 16.15", "mulai 08.15" (7.4).
                val lastCue = FINISH_CUE.findAll(before).lastOrNull()
                val lastStart = START_CUE.findAll(before).lastOrNull()
                val lastTimeBefore = TIME.findAll(before).lastOrNull()
                val isFinish = lastCue != null && (lastTimeBefore == null || lastTimeBefore.range.first < lastCue.range.first) &&
                    (lastStart == null || lastStart.range.first < lastCue.range.first)
                out += TimeHit(toTime(m), m.value, isFinish)
            }
        }
        return out
    }

    /** Jam di isian START/FINISH: selain "19.20" juga "19,20", "19 20", dan "1920", yang di kalimat bebas bisa berarti hal lain. */
    internal fun labelTime(value: String): LocalTime? = (TIME.find(value) ?: LABEL_TIME.matchEntire(value.trim()))?.let(::toTime)

    private val LABEL_TIME = Regex("(?:(?:jam|pukul|pkl)\\s+)?([01]?\\d|2[0-3])\\s*[.,:;]{0,2}\\s*([0-5]\\d)(?:\\s*wi(?:ta|t|b))?\\s*[.,/-]*")

    private fun clockText(t: LocalTime): String = "%02d.%02d".format(t.hour, t.minute)

    private fun toTime(m: MatchResult): LocalTime =
        LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())

    /** "8.15", "08:15", "8;15" → "08.15". */
    fun formatTime(raw: String): String {
        val m = TIME.find(raw) ?: return raw
        return "%02d.%s".format(m.groupValues[1].toInt(), m.groupValues[2])
    }

    /** "dt901" → DT-901; null bila bukan kode unit. */
    internal fun unitCodeOf(raw: String, extra: Collection<String> = emptyList()): String? = unitPattern(extra).let { p -> p.regex.find(raw.lowercase(Locale.ROOT))?.let { p.code(it) } }

    /** Jenis pekerjaan menurut kata tertulis (7.7), dibantu AI untuk salah ketik ("gresing") dan "hose grease bocor". */
    private fun jobFor(lower: String, titleKind: String?, ai: BdOpinion?): BdJob {
        val written = jobOf(lower, titleKind)
        if (ai == null || titleKind != null) return written
        val service = ai[BdIntent.SERV]
        val greasing = ai[BdIntent.GREAS]
        return when {
            written == BdJob.BREAKDOWN && greasing >= 0.6f ->
                if (lower.contains("insp") && !lower.contains("gre")) BdJob.INSPEKSI else BdJob.GREASING
            written == BdJob.BREAKDOWN && service >= 0.6f -> BdJob.SERVICE
            written.isScheduled && service + greasing < 0.1f && ai[BdIntent.BD] + ai[BdIntent.CONT] + ai[BdIntent.RFU] + ai[BdIntent.RUN] >= 0.8f -> BdJob.BREAKDOWN
            else -> written
        }
    }

    private fun jobOf(lower: String, titleKind: String?): BdJob {
        when (titleKind) {
            "service" -> return BdJob.SERVICE
            "greasing" -> return BdJob.GREASING
            "inspeksi" -> return BdJob.INSPEKSI
            "midlife" -> return BdJob.MIDLIFE
            "rolling tyre" -> return BdJob.ROLLING_TYRE
            "schedule" -> return BdJob.SCHEDULE
        }
        val service = SERVICE_WORD.find(lower)
        val firstOther = PS_OR_PM.find(lower)
        // Service yang ditulis sebelum greasing, PS, dan PM dibaca sebagai service.
        if (service != null && (firstOther == null || service.range.first <= firstOther.range.first) &&
            !Regex("^\\s*ps").containsMatchIn(service.value)
        ) return BdJob.SERVICE
        return when {
            GREASING_WORD.containsMatchIn(lower) -> BdJob.GREASING
            INSPEKSI_WORD.containsMatchIn(lower) -> BdJob.INSPEKSI
            MIDLIFE_WORD.containsMatchIn(lower) -> BdJob.MIDLIFE
            ROLLING_WORD.containsMatchIn(lower) -> BdJob.ROLLING_TYRE
            SCHEDULE_WORD.containsMatchIn(lower) -> BdJob.SCHEDULE
            service != null -> BdJob.SERVICE
            else -> BdJob.BREAKDOWN
        }
    }

    private fun writtenDateOf(lines: List<String>): LocalDate? {
        for (line in lines) {
            val label = labelOf(line)?.first
            // Hanya baris tanggal: berlabel tanggal, atau baris pendek yang isinya tanggal (judul format 6.3/6.4).
            val candidate = when {
                label == Field.DATE -> line
                label == null && line.length <= 40 -> line
                else -> null
            } ?: continue
            DATE_NUMERIC.find(candidate)?.let { m ->
                val d = m.groupValues[1].toInt()
                val mo = m.groupValues[2].toInt()
                var y = m.groupValues[3].toInt()
                if (y < 100) y += 2000
                validDate(y, mo, d)?.let { return it }
            }
            DATE_TEXT.find(candidate)?.let { m ->
                val mo = MONTHS[m.groupValues[2]] ?: return@let
                validDate(m.groupValues[3].toInt(), mo, m.groupValues[1].toInt())?.let { return it }
            }
        }
        return null
    }

    private fun validDate(y: Int, m: Int, d: Int): LocalDate? =
        if (y in 2000..2100 && m in 1..12 && d in 1..31) runCatching { LocalDate.of(y, m, d) }.getOrNull() else null

    private val DAY_START: LocalTime = LocalTime.of(7, 0)
    private val NIGHT_START: LocalTime = LocalTime.of(19, 0)

    /**
     * Tanggal shift (9.4):
     * 1. Ada tanggal tertulis → pakai; bila jam kejadian < 07.00 dan tanggalnya sama dengan tanggal kirim, mundur sehari.
     * 2. Tanpa tanggal, ada jam kejadian → tanggal kirim, atau kemarin bila jam kejadian lebih dari jam kirim
     *    (selisih > 60 menit; selisih kecil dianggap jam HP pengirim/pelapor berbeda); jam < 07.00 mundur sehari lagi.
     * 3. Tanpa keduanya → jam kirim dengan aturan shift.
     * Shift dari jam kejadian, atau jam kirim bila tidak ada.
     */
    fun shiftDateOf(written: LocalDate?, eventTime: LocalTime?, sentDate: LocalDate, sentTime: LocalTime): Pair<LocalDate, BdShift> {
        val refTime = eventTime ?: sentTime
        val shift = if (!refTime.isBefore(DAY_START) && refTime.isBefore(NIGHT_START)) BdShift.DAY else BdShift.NIGHT
        val date = when {
            written != null -> if (eventTime != null && eventTime.isBefore(DAY_START) && written == sentDate) written.minusDays(1) else written
            eventTime != null -> {
                var d = if (eventTime.toSecondOfDay() - sentTime.toSecondOfDay() > 3600) sentDate.minusDays(1) else sentDate
                if (eventTime.isBefore(DAY_START)) d = d.minusDays(1)
                d
            }
            else -> if (sentTime.isBefore(DAY_START)) sentDate.minusDays(1) else sentDate
        }
        return date to shift
    }

    /** Tanggal & shift yang sedang berjalan pada [epochMs]. */
    fun currentShift(epochMs: Long, zone: ZoneId): Pair<LocalDate, BdShift> {
        val t = Instant.ofEpochMilli(epochMs).atZone(zone)
        return shiftDateOf(null, null, t.toLocalDate(), t.toLocalTime())
    }

    // =====================================================================
    // Bentuk pesan untuk aturan hasil belajar (9.9)
    // =====================================================================

    /**
     * "Bentuk" pesan: 4 kata pertama setelah kode unit → UNIT, jam → JAM, angka → N. Dua pesan dengan bentuk sama
     * dari pengirim yang sama dianggap serupa (mis. "DT 905 aman pak" dan "DT 901 aman pak").
     */
    fun shape(text: String?, extraUnitPrefixes: Collection<String> = emptyList()): String {
        var t = normalize(text).lowercase(Locale.ROOT)
        val question = t.trimEnd().endsWith("?")
        t = unitPatternFor(extraUnitPrefixes).replace(t, " UNIT ")
        t = TIME.replace(t, " JAM ")
        t = Regex("\\d+").replace(t, " N ")
        t = t.replace(Regex("[^\\p{L}\\p{N}@ ]"), " ")
        val words = t.split(Regex("\\s+")).filter { it.isNotBlank() }.take(4)
        return words.joinToString(" ") + if (question) " ?" else ""
    }

    // =====================================================================
    // Media: keterangan foto/dokumen
    // =====================================================================

    private val MEDIA_PLACEHOLDER_LINE = Regex("^<\\s*[^<>]{2,60}>$")
    private val MEDIA_PLACEHOLDER_WORD = Regex(
        "(media|gambar|foto|image|video|audio|stiker|sticker|dokumen|document|gif|omitted|disertakan|dilampirkan|dihilangkan)",
        RegexOption.IGNORE_CASE
    )

    /** Baris pertama "<Media tidak disertakan>" pada hasil Ekspor chat dibuang; keterangan di bawahnya dipertahankan. */
    fun stripMediaPlaceholder(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        val lines = text.split('\n')
        val first = lines.first().trim()
        return if (MEDIA_PLACEHOLDER_LINE.matches(first) && MEDIA_PLACEHOLDER_WORD.containsMatchIn(first)) {
            lines.drop(1).joinToString("\n").trim()
        } else text
    }

    /** Shift sebelum [date]/[shift]: DAY tanggal D ← NIGHT tanggal D-1; NIGHT tanggal D ← DAY tanggal D. */
    fun previousShift(date: LocalDate, shift: BdShift): Pair<LocalDate, BdShift> =
        if (shift == BdShift.DAY) date.minusDays(1) to BdShift.NIGHT else date to BdShift.DAY

    private val MEDIA_LABELS = setOf(
        "foto", "photo", "gambar", "image", "video", "dokumen", "document", "audio", "pesan suara", "voice message",
        "stiker", "sticker", "gif", "kontak", "contact", "lokasi", "location", "lokasi terkini", "live location", "polling", "poll",
        "file", "berkas", "media"
    )
    private val FILE_NAME = Regex("^[\\p{L}\\p{N} _.,()'&+\\-]{1,120}\\.(pdf|docx?|xlsx?|pptx?|csv|txt|zip|rar|7z|apk|jpe?g|png|webp|heic|mp4|3gp|mov|opus|ogg|mp3|m4a|aac|wav)$")

    /** Penanda media yang ditambahkan WhatsApp di depan teks notifikasi ("📷 Foto", "📄 file.pdf", "🎥 Video"). */
    private val MEDIA_MARKERS = setOf(
        0x1F4F7, 0x1F4F8, 0x1F4F9, 0x1F3A5, 0x1F4C4, 0x1F4CE, 0x1F3B5, 0x1F3A4, 0x1F399, 0x1F5BC, 0x1F47E, 0x1F4CD, 0x1F464, 0x1F4CA
    )

    private fun stripMediaMarker(text: String): String {
        val t = text.trimStart()
        if (t.isEmpty()) return t
        val cp = t.codePointAt(0)
        if (cp !in MEDIA_MARKERS) return t
        var i = Character.charCount(cp)
        while (i < t.length && (t[i] == '\uFE0F' || t[i] == ' ' || t[i] == '\u00A0')) i++
        return t.substring(i)
    }

    /**
     * Keterangan media dari teks notifikasi ("📷 DT 901 BD rem blong" → "DT 901 BD rem blong").
     * Hanya penanda media dari WhatsApp yang dibuang; isi keterangan dipertahankan apa adanya (termasuk emoji & tanda * pengirim).
     * Null bila hanya label media ("📷 Foto") atau nama file ("📄 15 NOVEMBER 7.00.pdf").
     */
    fun mediaCaption(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val caption = stripMediaMarker(text.trim())
        val n = normalize(caption)
        if (n.isBlank()) return null
        val firstLine = n.lineSequence().first().trim()
        val low = firstLine.lowercase(Locale.ROOT)
        if (!n.contains('\n') && (low in MEDIA_LABELS || FILE_NAME.matches(low))) return null
        if (!n.contains('\n') && Regex("^(\\d+\\s+)?(foto|photo|video|dokumen|document|stiker|sticker|gif|file)$").matches(low)) return null
        return caption.trim()
    }
}
