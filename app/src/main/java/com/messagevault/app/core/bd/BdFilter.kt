package com.messagevault.app.core.bd

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/*
 * Penyaring laporan BD (breakdown) untuk Base Control — logika murni tanpa Android, diuji di JVM.
 * Sumber aturan: "Panduan Integrasi Aplikasi Base Control (Laporan BD)" bagian 6, 7, dan 9.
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
    val extraUnitPrefixes: Collection<String> = emptyList()
)

/** Satu unit di dalam pesan beserta status & jam yang tertulis untuknya. */
data class BdUnit(
    /** Ditulis ulang sebagai TIPE-NOMOR, mis. DT-901. */
    val code: String,
    /** Tulisan aslinya, mis. "dt901". */
    val raw: String,
    val status: BdStatus,
    val start: String?,
    val finish: String?
)

data class BdResult(
    val verdict: BdVerdict,
    /** Nomor aturan bagian 9.3 yang memutuskan (0 = aturan hasil belajar). */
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
    val titleKind: String?
) {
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
        val nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC)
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
        return sb.toString().split('\n').joinToString("\n") { it.replace(SPACES, " ").trim() }.trim('\n', ' ')
    }

    private val SPACES = Regex(" {2,}")

    private fun isInvisible(cp: Int): Boolean =
        cp in 0x200B..0x200F || cp in 0x2060..0x2064 || cp == 0xFEFF || cp == 0x00AD || cp in 0xFE00..0xFE0F ||
            cp in 0x202A..0x202E || cp in 0x2066..0x2069 || cp == 0x20E3 || cp in 0xE0020..0xE007F || cp == 0x034F

    private fun isSpecialSpace(cp: Int): Boolean =
        cp == 0x00A0 || cp in 0x2000..0x200A || cp == 0x202F || cp == 0x205F || cp == 0x3000 || cp == 0x1680

    private fun isEmoji(cp: Int): Boolean =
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
        "adt", "exhjp", "ex", "dz", "dt", "rb", "lp", "mh", "st", "wt", "ft", "lv", "mg", "vb", "cp", "ct", "gs", "tl", "d"
    )

    /** Pola kode unit (bawaan + awalan tambahan pengguna), untuk teks huruf kecil. */
    fun unitPatternFor(extra: Collection<String> = emptyList()): Regex = unitRegex(extra)

    /** Baris pertama berupa judul laporan (pola JUDUL bagian 6, bukan judul format aplikasi). */
    fun isTitleLine(line: String): Boolean = JUDUL.containsMatchIn(normalize(line).lowercase(Locale.ROOT))

    private fun unitRegex(extra: Collection<String>): Regex {
        val all = (DEFAULT_PREFIXES + extra.map { it.trim().lowercase(Locale.ROOT) }.filter { it.matches(Regex("[a-z]{1,8}")) })
            .distinct()
            .sortedByDescending { it.length } // awalan panjang dulu (exhjp sebelum ex)
        return Regex("\\b(" + all.joinToString("|") + ")\\s*-?\\s*(\\d{1,5})\\b")
    }

    private val TIME = Regex("(?<![\\d.:/])\\b([01]?\\d|2[0-3])[.:;]([0-5]\\d)\\b(?![.:/]\\d)")
    private val FINISH_CUE = Regex("\\b(ready|rfu|selesai|finish|stop|done|beres|kelar)\\b")

    private val STATUS_RUNNING = Regex("\\bmasih\\s+(running|jalan|operasi|beroperasi)\\b")
    private val STATUS_RFU = Regex(
        "\\b(rfu|ready(?!\\s+(part|parts|stock|stok|sparepart))|siap\\s+(operasi|pakai|kerja)|sudah\\s+normal|normal\\s+kembali)\\b"
    )
    private val STATUS_CONTINUE = Regex(
        "(\\b(continue|lanjut|dilanjutkan|masih\\s+proses|masih\\s+dikerjakan|menunggu\\s+part|tunggu\\s+part|waiting\\s+part)\\b|\\bw/p\\b)"
    )
    private val STATUS_BD = Regex("\\b(bd|breakdown|rusak)\\b")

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
    private val GREASING_WORD = Regex("\\b(greasing|grease|ganeral\\s+greasing|general\\s+greasing)\\b")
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
        Field.UNIT to setOf("code unit", "kode unit", "unit", "no unit", "unit no", "code number", "no lambung"),
        Field.HM to setOf("hm", "hm/km", "hour meter", "odometer", "km"),
        Field.START to setOf("start", "mulai", "jam mulai", "bd start", "waktu mulai"),
        Field.FINISH to setOf("finish", "selesai", "jam selesai", "stop", "bd stop", "jam rfu"),
        Field.LOCATION to setOf("location", "lokasi", "posisi", "lokasi/posisi"),
        Field.PROBLEM to setOf("problem", "kendala", "keluhan", "keluhan operator", "masalah", "trouble", "kerusakan"),
        Field.ACTION to setOf("action", "tindakan", "perbaikan", "pekerjaan", "troubleshooting"),
        Field.STATUS to setOf("status", "status unit"),
        Field.MP to setOf("mp", "man power", "mekanik", "teknisi", "pelaksana"),
        Field.SUPERVISOR to setOf("pengawas", "pengawas lapangan", "supervisor", "gl"),
        Field.OPERATOR to setOf("operator", "driver"),
        Field.NOTE to setOf("note", "noted", "catatan", "keterangan"),
        Field.FINDING to setOf("temuan")
    )

    data class LabelLine(val field: Field, val value: String, val lineIndex: Int)

    /** Label = teks sebelum ':' atau '=' pertama (dalam 40 karakter pertama); isi kurung & tanda *_. diabaikan. */
    fun labelOf(line: String): Pair<Field, String>? {
        val head = line.take(40)
        val idx = head.indexOfFirst { it == ':' || it == '=' }
        if (idx <= 0) return null
        val rawLabel = line.substring(0, idx)
        val label = rawLabel
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("[*_.]"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s*/\\s*"), "/")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (label.isEmpty() || label.any { it.isDigit() }) return null
        val value = line.substring(idx + 1).trim()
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

    fun classify(input: BdInput): BdResult {
        val zone = input.zone
        val sent = Instant.ofEpochMilli(input.sentAt).atZone(zone)
        val unitPattern = unitRegex(input.extraUnitPrefixes)
        val problemPattern = problemRegex(input.extraProblemWords)

        val normalized = normalize(input.text)
        val lower = normalized.lowercase(Locale.ROOT)
        val lines = lower.split('\n').filter { it.isNotBlank() }
        val firstLine = lines.firstOrNull().orEmpty()
        val singleLine = lines.size <= 1

        fun result(
            verdict: BdVerdict, rule: Int, reasons: List<String>, analysis: Analysis? = null, extraFlags: List<String> = emptyList()
        ): BdResult {
            val a = analysis ?: analyze(normalized, lower, unitPattern, problemPattern, sent.toLocalDate(), zone, input.sentAt, labeled = false)
            return BdResult(
                verdict = verdict,
                rule = rule,
                reasons = reasons,
                units = a.units,
                status = a.units.firstOrNull()?.status ?: a.statusWithoutUnit ?: BdStatus.BELUM_TERTULIS,
                job = a.job,
                start = a.start,
                finish = a.finish,
                writtenDate = a.writtenDate,
                shiftDate = a.shiftDate,
                shift = a.shift,
                flags = (a.flags + extraFlags).distinct(),
                detailFollows = a.detailFollows,
                titleUnit = a.titleUnit,
                titleKind = a.titleKind
            )
        }

        // --- Aturan 1: kosong, pesan sistem, media tanpa keterangan, "Laporan … sudah/diterima" ---
        if (input.isSystem) return result(BdVerdict.OBROLAN, 1, listOf("pesan sistem WhatsApp"))
        if (normalized.isBlank()) {
            return result(BdVerdict.OBROLAN, 1, listOf(if (input.isMedia) "media tanpa keterangan" else "pesan kosong"))
        }
        if (isWhatsAppSystemText(lower)) return result(BdVerdict.OBROLAN, 1, listOf("pesan sistem WhatsApp"))
        val units = unitPattern.findAll(lower).toList()
        if (singleLine && units.isEmpty() && LAPORAN_SUDAH.containsMatchIn(firstLine)) {
            return result(BdVerdict.OBROLAN, 1, listOf("kalimat \"Laporan … sudah/diterima\" tanpa kode unit"))
        }

        // --- Aturan 2: judul laporan ---
        val appTitle = JUDUL_APLIKASI.find(firstLine)
        if (appTitle != null || JUDUL.containsMatchIn(firstLine)) {
            val a = analyze(normalized, lower, unitPattern, problemPattern, sent.toLocalDate(), zone, input.sentAt, labeled = true)
            val why = if (appTitle != null) "judul format aplikasi: ${appTitle.value.trim().uppercase(Locale.ROOT)}"
            else "judul laporan: \"${lines.first().take(60)}\""
            if (a.detailFollows) {
                return result(
                    BdVerdict.CEK, 2, listOf(why, "foto berketerangan judul saja; rincian laporan ada di pesan berikutnya"), a,
                    listOf("rincian di pesan berikutnya belum tertangkap")
                )
            }
            return result(BdVerdict.LAPORAN, 2, listOf(why) + a.unitReason(), a)
        }

        // --- Aturan 3: minimal dua label dikenali, termasuk unit, dan salah satu problem/tindakan/status/jam ---
        val labels = lines.mapIndexedNotNull { i, l -> labelOf(l)?.let { LabelLine(it.first, it.second, i) } }
        val fields = labels.map { it.field }.toSet()
        val core = setOf(Field.PROBLEM, Field.ACTION, Field.STATUS, Field.START, Field.FINISH)
        if (fields.size >= 2 && Field.UNIT in fields && fields.any { it in core }) {
            val a = analyze(normalized, lower, unitPattern, problemPattern, sent.toLocalDate(), zone, input.sentAt, labeled = true)
            val names = fields.map { fieldLabel(it) }
            return result(BdVerdict.LAPORAN, 3, listOf("label laporan: ${names.joinToString(", ")}") + a.unitReason(), a)
        }

        val a = analyze(normalized, lower, unitPattern, problemPattern, sent.toLocalDate(), zone, input.sentAt, labeled = false)
        val hasUnit = a.units.isNotEmpty()
        val statusWord = firstStatusWord(lower)
        val problemWord = problemPattern.find(lower)?.value
        val hasTime = TIME.containsMatchIn(lower)
        val unitText = a.units.joinToString(", ") { it.code }

        // --- Aturan 4: pertanyaan pendek ---
        if (lower.trimEnd().endsWith("?") && normalized.length < 80) {
            return if (hasUnit && (problemWord != null || hasTime)) {
                result(
                    BdVerdict.CEK, 4,
                    listOf("pertanyaan pendek", "memuat unit $unitText dan ${if (problemWord != null) "kata masalah \"$problemWord\"" else "jam"}"), a
                )
            } else {
                result(BdVerdict.OBROLAN, 4, listOf("pertanyaan pendek"), a)
            }
        }

        // --- Aturan 5: sapaan pendek tanpa unit & tanpa kata status ---
        if (!hasUnit && statusWord == null && normalized.length < 40) {
            GREETING_START.find(lower)?.let { m ->
                return result(BdVerdict.OBROLAN, 5, listOf("sapaan pendek \"${m.value}\""), a)
            }
        }

        // --- Aturan 6: unit + kata status, atau unit + pekerjaan terjadwal + kata selesai/jam ---
        if (hasUnit && statusWord != null) {
            return result(BdVerdict.LAPORAN, 6, listOf("unit $unitText", "kata status \"$statusWord\""), a)
        }
        if (hasUnit && a.job.isScheduled && (SCHEDULED_DONE.containsMatchIn(lower) || hasTime)) {
            val cue = SCHEDULED_DONE.find(lower)?.value ?: "jam"
            return result(BdVerdict.LAPORAN, 6, listOf("unit $unitText", "pekerjaan terjadwal \"${a.job.label.lowercase(Locale.ROOT)}\" + \"$cue\""), a)
        }

        // --- Aturan 7: unit + kata masalah ---
        if (hasUnit && problemWord != null) {
            return result(BdVerdict.LAPORAN, 7, listOf("unit $unitText", "kata masalah \"$problemWord\""), a)
        }

        // --- Aturan 8: memuat @, atau diawali tolong/mohon/minta ---
        if (lower.contains('@')) return result(BdVerdict.OBROLAN, 8, listOf("memuat tanda @ (sapaan/penugasan)"), a)
        REQUEST_START.find(lower)?.let { return result(BdVerdict.OBROLAN, 8, listOf("diawali \"${it.value}\""), a) }

        // --- Aturan 9: kata status tanpa kode unit ---
        if (!hasUnit && statusWord != null) {
            return result(BdVerdict.CEK, 9, listOf("kata status \"$statusWord\" tanpa kode unit"), a, listOf("unit tidak tertulis"))
        }

        // --- Aturan 10: kode unit saja, atau kata masalah + jam tanpa kode unit ---
        if (hasUnit) return result(BdVerdict.CEK, 10, listOf("hanya kode unit $unitText, tanpa kata status atau masalah"), a)
        if (problemWord != null && hasTime) {
            return result(BdVerdict.CEK, 10, listOf("kata masalah \"$problemWord\" + jam, tanpa kode unit"), a, listOf("unit tidak tertulis"))
        }

        // --- Aturan 11 ---
        return result(BdVerdict.OBROLAN, 11, listOf("tidak ada tanda laporan"), a)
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

    /** Kata status pertama yang dikenali (urutan prioritas: RUNNING, RFU, CONTINUE, BD). */
    private fun firstStatusWord(lower: String): String? =
        STATUS_RUNNING.find(lower)?.value ?: STATUS_RFU.find(lower)?.value ?: STATUS_CONTINUE.find(lower)?.value
            ?: STATUS_BD.find(lower)?.value

    private fun statusOfText(lower: String): BdStatus? = when {
        STATUS_RUNNING.containsMatchIn(lower) -> BdStatus.RUNNING
        STATUS_RFU.containsMatchIn(lower) -> BdStatus.RFU
        STATUS_CONTINUE.containsMatchIn(lower) -> BdStatus.CONTINUE
        STATUS_BD.containsMatchIn(lower) -> BdStatus.BD
        else -> null
    }

    /** Status dari isian label "Status :" (mis. "Rfu", "continue", "Beroperasi"). */
    private fun statusOfLabelValue(value: String): BdStatus? {
        val v = value.lowercase(Locale.ROOT).trim()
        if (v.isEmpty()) return null
        if (Regex("\\b(running|beroperasi|operasi|jalan)\\b").containsMatchIn(v) && !STATUS_RFU.containsMatchIn(v)) return BdStatus.RUNNING
        return statusOfText(v)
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
        val titleKind: String?
    ) {
        fun unitReason(): List<String> = if (units.isEmpty()) emptyList() else listOf("unit ${units.joinToString(", ") { it.code }}")
    }

    private data class TimeHit(val time: LocalTime, val text: String, val isFinish: Boolean)

    private fun analyze(
        normalized: String,
        lower: String,
        unitPattern: Regex,
        problemPattern: Regex,
        sentDate: LocalDate,
        zone: ZoneId,
        sentAt: Long,
        labeled: Boolean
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
        val job = jobOf(lower, titleKind)

        // --- Jam ---
        val times = ArrayList<TimeHit>()
        val labeledStart = labels.firstOrNull { it.first == Field.START }?.second
        val labeledFinish = labels.firstOrNull { it.first == Field.FINISH }?.second
        if (labeled) {
            labeledStart?.let { v -> TIME.find(v)?.let { times += TimeHit(toTime(it), it.value, false) } }
            labeledFinish?.let { v -> TIME.find(v)?.let { times += TimeHit(toTime(it), it.value, true) } }
        }
        val freeTimes = if (labeled && (labeledStart != null || labeledFinish != null)) emptyList() else timesIn(lines)
        times += freeTimes

        // --- Unit & status per unit ---
        val unitEntries = ArrayList<BdUnit>()
        val statusFromLabel = labels.firstOrNull { it.first == Field.STATUS }?.second?.let { statusOfLabelValue(it) }
        val statusFromTitle = when (titleKind) {
            "breakdown" -> BdStatus.BD
            "continue" -> BdStatus.CONTINUE
            "rfu" -> BdStatus.RFU
            "masih running" -> BdStatus.RUNNING
            else -> null
        }
        if (labeled) {
            // Satu unit per laporan berformat: dari label unit, judul, atau kode unit pertama.
            val unitValue = labels.firstOrNull { it.first == Field.UNIT }?.second
            val m = unitValue?.let { unitPattern.find(it) } ?: titleUnitRaw?.let { unitPattern.find(it) } ?: unitPattern.find(lower)
            val scheduledDone = job.isScheduled && (labeledFinish?.let { TIME.containsMatchIn(it) } == true || SCHEDULED_DONE.containsMatchIn(lower))
            // Isian "Status :" paling dipercaya, lalu judul format aplikasi, lalu kata status di teks.
            val status = statusFromLabel ?: statusFromTitle ?: statusOfText(lower) ?: if (scheduledDone) BdStatus.RFU else BdStatus.BD
            val start = times.firstOrNull { !it.isFinish }?.text?.let { formatTime(it) }
            val finish = times.firstOrNull { it.isFinish }?.text?.let { formatTime(it) }
            if (m != null) unitEntries += BdUnit(unitCode(m), m.value, status, start, finish)
        } else {
            unitEntries += unitsFromFreeText(lines, unitPattern, job)
        }
        val statusWithoutUnit = if (unitEntries.isEmpty()) (statusFromLabel ?: statusOfText(lower)) else null

        // --- Tanda tambahan ---
        for (u in unitEntries) {
            if (u.status == BdStatus.RFU && u.finish == null) flags += "jam selesai tidak tertulis (${u.code})"
            if (u.status == BdStatus.RUNNING) flags += "${u.code} masih running: pengingat, bukan BD (alat Base Control versi sekarang membacanya BD, koreksi di alat)"
        }
        if (job.isScheduled && unitEntries.any { it.status == BdStatus.RFU } && !labeled) {
            flags += "${job.label} selesai dibaca RFU (alat Base Control versi sekarang membaca jamnya sebagai jam mulai, koreksi di alat)"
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
            titleUnit = titleUnitRaw?.let { raw -> unitPattern.find(raw)?.let { unitCode(it) } ?: raw.uppercase(Locale.ROOT) },
            titleKind = titleKind
        )
    }

    /** Unit di teks bebas: tiap baris yang memuat kode unit memulai bagian unit itu; baris lain ikut bagian sebelumnya. */
    private fun unitsFromFreeText(lines: List<String>, unitPattern: Regex, job: BdJob): List<BdUnit> {
        data class Segment(val units: MutableList<MatchResult>, val text: StringBuilder)
        val segments = ArrayList<Segment>()
        for (line in lines) {
            val found = unitPattern.findAll(line).toList()
            if (found.isNotEmpty()) {
                segments += Segment(found.toMutableList(), StringBuilder(line))
            } else if (segments.isNotEmpty()) {
                segments.last().text.append('\n').append(line)
            } else {
                segments += Segment(mutableListOf(), StringBuilder(line))
            }
        }
        // Teks sebelum unit pertama (mis. "Laporan:\nDT 901 ...") ikut ke bagian unit pertama.
        if (segments.size > 1 && segments.first().units.isEmpty()) {
            val head = segments.removeAt(0)
            segments.first().text.insert(0, head.text.toString() + "\n")
        }
        val out = ArrayList<BdUnit>()
        for (seg in segments) {
            if (seg.units.isEmpty()) continue
            val text = seg.text.toString()
            val times = timesIn(text.split('\n'))
            val scheduledDone = job.isScheduled && (SCHEDULED_DONE.containsMatchIn(text) || times.isNotEmpty())
            val status = statusOfText(text) ?: if (scheduledDone) BdStatus.RFU else BdStatus.BD
            var start = times.firstOrNull { !it.isFinish }?.text?.let { formatTime(it) }
            var finish = times.firstOrNull { it.isFinish }?.text?.let { formatTime(it) }
            // Pekerjaan terjadwal yang sudah selesai dengan satu jam tanpa kata "mulai": jam itu adalah jam selesai.
            if (finish == null && start != null && status == BdStatus.RFU && job.isScheduled && times.size == 1 &&
                !Regex("\\b(mulai|start)\\b").containsMatchIn(text)
            ) {
                finish = start
                start = null
            }
            for (m in seg.units) out += BdUnit(unitCode(m), m.value, status, start, finish)
        }
        return out
    }

    private fun timesIn(lines: List<String>): List<TimeHit> {
        val out = ArrayList<TimeHit>()
        for (line in lines) {
            val label = labelOf(line)?.first
            if (label == Field.DATE || label == Field.HM || label == Field.UNIT) continue
            for (m in TIME.findAll(line)) {
                val before = line.substring(0, m.range.first).takeLast(28)
                // Jam sesudah ready/rfu/selesai/finish/stop = jam selesai, kecuali ada jam lain di antaranya.
                val lastCue = FINISH_CUE.findAll(before).lastOrNull()
                val lastTimeBefore = TIME.findAll(before).lastOrNull()
                val isFinish = lastCue != null && (lastTimeBefore == null || lastTimeBefore.range.first < lastCue.range.first)
                out += TimeHit(toTime(m), m.value, isFinish)
            }
        }
        return out
    }

    private fun toTime(m: MatchResult): LocalTime =
        LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())

    /** "8.15", "08:15", "8;15" → "08.15". */
    fun formatTime(raw: String): String {
        val m = TIME.find(raw) ?: return raw
        return "%02d.%s".format(m.groupValues[1].toInt(), m.groupValues[2])
    }

    private fun unitCode(m: MatchResult): String =
        m.groupValues[1].uppercase(Locale.ROOT) + "-" + m.groupValues[2].trimStart('0').ifEmpty { "0" }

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
        t = unitRegex(extraUnitPrefixes).replace(t, " UNIT ")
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
