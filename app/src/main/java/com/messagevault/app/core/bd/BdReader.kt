package com.messagevault.app.core.bd

import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** Isian laporan, urut seperti susunan laporan Base Control (format 6.4). */
enum class BdPart(val label: String) {
    TANGGAL("Tanggal"), SHIFT("Shift"), UNIT("Unit"), HM("HM / KM"), MULAI("Mulai"), SELESAI("Selesai"), LOKASI("Lokasi"), PROBLEM("Problem"),
    TINDAKAN("Tindakan"), STATUS("Status"), TUNGGU("Menunggu"), MEKANIK("Mekanik"), TEMUAN("Temuan"), OPERATOR("Operator"), PENGAWAS("Pengawas"),
    CATATAN("Catatan");

    companion object {
        fun fromName(name: String?): BdPart? = entries.firstOrNull { it.name == name }
    }
}

/** Dari mana satu isian berasal. Tidak ada isian yang dikarang: semuanya kutipan atau hitungan yang bisa ditelusuri. */
enum class BdOrigin(val label: String) {
    TERTULIS("tertulis di laporan"), POLA("tertulis di pesan"), AI("dibaca asisten"), HITUNG("dihitung"), ANDA("Anda isi")
}

data class BdEntry(
    val part: BdPart,
    val value: String,
    val origin: BdOrigin,
    /** 1–100; di bawah [BdReader.SURE] ditandai "perlu cek". */
    val confidence: Int = 100,
    /** Letaknya di teks asli, untuk disorot. */
    val range: IntRange? = null,
    val note: String? = null
) {
    val sure: Boolean get() = origin == BdOrigin.ANDA || confidence >= BdReader.SURE
}

/** Satu lembar laporan (satu unit). */
data class BdSheet(
    val unit: BdUnit?,
    val status: BdStatus,
    val job: BdJob,
    val entries: List<BdEntry>,
    /** Isian penting yang tidak ditemukan di pesannya. */
    val missing: List<BdPart>
) {
    operator fun get(part: BdPart): BdEntry? = entries.firstOrNull { it.part == part }
    fun value(part: BdPart): String? = get(part)?.value

    /** Ada isian yang dibaca asisten dengan keyakinan rendah. */
    val doubtful: List<BdEntry> get() = entries.filter { !it.sure }

    /** Kalimat pendek untuk kartu: masalahnya, atau pekerjaannya bila masalahnya tidak ditulis. */
    val headline: String?
        get() = when {
            status == BdStatus.RFU && job == BdJob.BREAKDOWN -> value(BdPart.TINDAKAN) ?: value(BdPart.PROBLEM)
            job.isScheduled -> value(BdPart.TINDAKAN) ?: value(BdPart.PROBLEM)
            else -> value(BdPart.PROBLEM) ?: value(BdPart.TUNGGU)?.let { "menunggu $it" } ?: value(BdPart.TINDAKAN)
        }
}

/**
 * Membaca satu pesan laporan menjadi lembar sesuai susunan Base Control. Baris berlabel dibaca apa adanya; kalimat bebas
 * dibaca [BdTagger]. Yang tidak tertulis dibiarkan kosong dan disebut di [BdSheet.missing], tidak ditebak.
 */
object BdReader {
    const val SURE = 75

    /** Di bawah ini bacaannya terlalu lemah untuk ditampilkan sekalipun dengan tanda "perlu cek". */
    private const val GUESS = 45
    private const val MAX_VALUE = 400

    private val EMPTY_VALUES = setOf("", "-", "--", "---", ".", "..", "...", "n/a", "na", "nihil", "tidak ada", "none", "0", "kosong", "x")
    private val BULLET = Regex("^\\s*(?:[-•▪◦●○*+>]|\\d{1,2}[.)])\\s+")
    private val EDGE = Regex("^[\\s,.;:/&+=\\-–|()]+|[\\s,.;:/&+=\\-–|(]+$")
    private val OTHER_LABEL = Regex("^[^:=]{2,40}[:=]")

    private class Line(val from: Int, val to: Int)

    fun read(
        text: String,
        units: List<BdUnit>,
        job: BdJob,
        status: BdStatus,
        shiftDate: LocalDate? = null,
        shift: BdShift? = null,
        skill: BdSkill? = null,
        extraUnitPrefixes: Collection<String> = emptyList(),
        /** Isian yang dibetulkan pengguna selalu menang. */
        edits: Map<BdPart, String> = emptyMap()
    ): List<BdSheet> {
        // "over hit" dibaca over heat dan "917 bb pos 8" dibaca 917 ban bocor pos 8; yang disorot dan dikutip tetap tulisan aslinya.
        val words = BdSpelling.read(text, track = units.singleOrNull()?.type in TRACK)
        return read(words?.text ?: text, units, job, status, shiftDate, shift, skill, extraUnitPrefixes).map { sheet ->
            withEdits(if (words == null) sheet.copy(entries = sheet.entries.map { shortened(it, it.value) }) else sheet.copy(entries = sheet.entries.map { worded(it, words, text) }), edits)
        }
    }

    private val TRACK = setOf("EX", "RB", "D", "DZ")
    private val BOLD = Regex("[*_~]")
    private val GAP = Regex("\\s+")

    /** Isian yang istilahnya dibaca lain dari tulisannya: tulisan aslinya ikut disebut. */
    private fun worded(e: BdEntry, words: BdSpelling.Reading, text: String): BdEntry {
        val range = e.range?.let(words::back) ?: return shortened(e, e.value)
        val written = text.substring(range.first.coerceIn(0, text.length), (range.last + 1).coerceIn(0, text.length)).replace(BOLD, "").replace(GAP, " ").trim()
        val moved = shortened(e.copy(range = range), written)
        if (moved.note != e.note || !words.changed(range) || BdSpelling.same(written, e.value) || e.part != BdPart.PROBLEM && e.part != BdPart.TINDAKAN && e.part != BdPart.TEMUAN && e.part != BdPart.CATATAN) return moved
        return moved.copy(note = listOfNotNull(e.note, "ditulis \"${written.take(120)}\"").joinToString("; "))
    }

    /** "BB POS 8 NO 12" ditulis "Tyre Pos 8 No 12 Leak", seperti di sheet. */
    private fun shortened(e: BdEntry, written: String): BdEntry {
        if (e.part != BdPart.PROBLEM) return e
        val t = BdSpelling.leak(e.value, written) ?: return e
        return e.copy(value = t.text, note = listOfNotNull(e.note, "ditulis \"${written.take(120)}\", BB artinya ban bocor", "posisi bannya tidak ditulis".takeIf { t.noPosition }).joinToString("; "))
    }

    private fun read(
        text: String, units: List<BdUnit>, job: BdJob, status: BdStatus, shiftDate: LocalDate?, shift: BdShift?, skill: BdSkill?, extraUnitPrefixes: Collection<String>
    ): List<BdSheet> {
        val bd = BdText.of(text)
        // Unit yang tulisannya tidak baku ("exa 950") dikenali lagi di teksnya lewat bacaan penyaring.
        val words = extraUnitPrefixes.toList() + readings(units, extraUnitPrefixes).map { (raw, code) -> BdUnitSense.entry(raw, code) }
        val lines = linesOf(bd)
        val labeled = readLabels(bd, lines)
        // Laporan berlabel = minimal dua label, dan bukan daftar beberapa unit.
        val form = labeled.fields.size >= 2 && units.size <= 1
        val list = units.ifEmpty { listOf(null) }
        val segments = if (form) emptyList() else segmentsOf(bd, lines, words)
        return list.map { unit ->
            val found = LinkedHashMap<BdPart, BdEntry>()
            fun put(e: BdEntry?) {
                if (e != null && e.value.isNotBlank() && e.part !in found) found[e.part] = e
            }
            if (form) {
                labeled.fields.forEach { put(it) }
                // Formulir yang problem atau tindakannya ditulis di luar label: barisnya tetap dibaca AI.
                if (BdPart.PROBLEM !in found && BdPart.TINDAKAN !in found && labeled.free.isNotEmpty()) {
                    readSentence(bd, labeled.free, skill, words).forEach { put(it) }
                }
            } else {
                val segment = segments.firstOrNull { s -> unit != null && unit.code in s.codes }
                    ?: segments.firstOrNull { s -> unit != null && s.lines.any { bd.norm.substring(it.from, it.to).contains(unit.code.substringAfterLast('-')) } }
                val own = segment?.lines ?: lines
                labeled.fields.filter { e -> e.range == null || own.any { l -> inLine(bd, l, e.range) } }.forEach { put(it) }
                readSentence(bd, own, skill, words).forEach { put(it) }
                // Kalimat pembuka sebelum unit pertama berlaku untuk semua unit ("Di workshop:\nDT 901 …").
                val head = segments.firstOrNull { it.codes.isEmpty() }
                if (head != null && head !== segment) readSentence(bd, head.lines, skill, words)
                    .filter { it.part == BdPart.LOKASI || it.part == BdPart.MEKANIK || it.part == BdPart.PENGAWAS }.forEach { put(it) }
            }
            val st = unit?.status ?: status
            val jb = unit?.job ?: job
            if (unit != null) {
                val old = found[BdPart.UNIT]
                val raw = (old?.value ?: unit.raw).trim()
                val same = raw.filter { it.isLetterOrDigit() }.equals(unit.code.filter { it.isLetterOrDigit() }, ignoreCase = true)
                found[BdPart.UNIT] = BdEntry(BdPart.UNIT, unit.code, old?.origin ?: BdOrigin.POLA, range = old?.range, note = if (same) null else "ditulis \"$raw\"")
                // Isian "START : 00.00" pada greasing yang selesai malam berarti belum diisi.
                if (unit.start == null && found[BdPart.MULAI]?.value?.let(BdFilter::labelTime) == LocalTime.MIDNIGHT) found.remove(BdPart.MULAI)
                unit.start?.let { found[BdPart.MULAI] = BdEntry(BdPart.MULAI, it, found[BdPart.MULAI]?.origin ?: BdOrigin.POLA, range = found[BdPart.MULAI]?.range) }
                unit.finish?.let { found[BdPart.SELESAI] = BdEntry(BdPart.SELESAI, it, found[BdPart.SELESAI]?.origin ?: BdOrigin.POLA, range = found[BdPart.SELESAI]?.range) }
                // "per jam sekarang": jamnya jam pesannya dikirim, dan asalnya selalu ditulis.
                for (f in BdNow.find(bd)) {
                    val part = if (f.status == BdStatus.RFU) BdPart.SELESAI else BdPart.MULAI
                    found[part]?.let { e -> if (e.range == null || e.note == null && e.value.none(Char::isDigit)) found[part] = e.copy(range = f.range, note = "ditulis \"${f.written}\", jadi jam pesannya dikirim") }
                }
            }
            if (st != BdStatus.BELUM_TERTULIS) {
                val written = found[BdPart.STATUS]
                val origin = if (written != null) BdOrigin.TERTULIS else if (BdFilter.hasStatusWord(text)) BdOrigin.POLA else BdOrigin.AI
                found[BdPart.STATUS] = BdEntry(BdPart.STATUS, statusText(st, jb), origin, 100, written?.range,
                    written?.value?.takeIf { !it.equals(st.label, ignoreCase = true) }?.let { "ditulis \"$it\"" })
            }
            // Greasing/inspeksi tanpa jam mulai: alat memakai 5 menit sebelum selesai (6.3, 7.5).
            if ((jb == BdJob.GREASING || jb == BdJob.INSPEKSI) && BdPart.MULAI !in found) {
                found[BdPart.SELESAI]?.value?.let { minutesBefore(it, 5) }?.let {
                    put(BdEntry(BdPart.MULAI, it, BdOrigin.HITUNG, note = "selesai − 5 menit, sama seperti alat Base Control"))
                }
            }
            shiftDate?.let { found[BdPart.TANGGAL] = BdEntry(BdPart.TANGGAL, dateText(it), if (BdPart.TANGGAL in found) BdOrigin.TERTULIS else BdOrigin.HITUNG, range = found[BdPart.TANGGAL]?.range) }
            shift?.let { found[BdPart.SHIFT] = BdEntry(BdPart.SHIFT, if (it == BdShift.DAY) "1 (DAY)" else "2 (NIGHT)", if (BdPart.SHIFT in found) BdOrigin.TERTULIS else BdOrigin.HITUNG) }
            BdSheet(unit, st, jb, found.values.sortedBy { it.part.ordinal }, missingOf(found.keys, st, jb))
        }
    }

    /**
     * Tulisan unit di pesan yang tidak sama dengan kode bakunya, dan tidak akan dibaca begitu saja: "exa 950" → EX-950, "904" → DT-904.
     * Nomor lanjutan ("DT 901, 905") sudah dibaca alat Base Control sendiri.
     */
    fun readings(units: List<BdUnit>, extraUnitPrefixes: Collection<String> = emptyList()): List<Pair<String, String>> =
        units.filter { u -> u.raw.any(Char::isDigit) && (u.raw.any(Char::isLetter) || units.size == 1) && BdFilter.unitCodeOf(u.raw, extraUnitPrefixes) != u.code }.map { it.raw to it.code }.distinct()

    /** Isian yang dibetulkan pengguna selalu menang; nilai kosong = isiannya memang tidak ada. */
    fun withEdits(sheet: BdSheet, edits: Map<BdPart, String>): BdSheet {
        if (edits.isEmpty()) return sheet
        val found = sheet.entries.associateBy { it.part }.toMutableMap()
        for ((part, value) in edits) if (value.isBlank()) found.remove(part) else found[part] = BdEntry(part, value, BdOrigin.ANDA, range = found[part]?.range)
        return sheet.copy(entries = found.values.sortedBy { it.part.ordinal }, missing = missingOf(found.keys, sheet.status, sheet.job))
    }

    /** Isian yang dibutuhkan alat Base Control agar barisnya siap disalin (7.8). */
    private fun missingOf(have: Set<BdPart>, status: BdStatus, job: BdJob): List<BdPart> = buildList {
        if (BdPart.UNIT !in have) add(BdPart.UNIT)
        if (status == BdStatus.RUNNING) return@buildList
        // BD yang jamnya tidak ditulis memakai jam pesannya dikirim di grup, jadi jam mulai hanya bisa kurang di laporan selesai.
        if (status == BdStatus.RFU && BdPart.MULAI !in have) add(BdPart.MULAI)
        if (status == BdStatus.RFU && BdPart.SELESAI !in have) add(BdPart.SELESAI)
        if (!job.isScheduled && BdPart.PROBLEM !in have) add(BdPart.PROBLEM)
    }

    fun statusText(status: BdStatus, job: BdJob): String = when {
        status == BdStatus.RUNNING -> "MASIH RUNNING"
        else -> status.label
    } + if (job.isScheduled) " · ${job.label}" else ""

    // ------------------------------------------------------------------ baris berlabel

    private class Labeled(val fields: List<BdEntry>, val free: List<Line>)

    private fun partOf(f: BdFilter.Field, label: String): BdPart = when (f) {
        BdFilter.Field.DATE -> BdPart.TANGGAL
        BdFilter.Field.SHIFT -> BdPart.SHIFT
        BdFilter.Field.UNIT -> BdPart.UNIT
        BdFilter.Field.HM -> BdPart.HM
        BdFilter.Field.START -> BdPart.MULAI
        BdFilter.Field.FINISH -> BdPart.SELESAI
        BdFilter.Field.LOCATION -> BdPart.LOKASI
        BdFilter.Field.PROBLEM -> BdPart.PROBLEM
        BdFilter.Field.ACTION -> BdPart.TINDAKAN
        BdFilter.Field.STATUS -> BdPart.STATUS
        BdFilter.Field.MP -> BdPart.MEKANIK
        BdFilter.Field.SUPERVISOR -> BdPart.PENGAWAS
        BdFilter.Field.OPERATOR -> BdPart.OPERATOR
        BdFilter.Field.NOTE -> BdPart.CATATAN
        BdFilter.Field.FINDING -> BdPart.TEMUAN
    }

    /** Isian yang boleh berlanjut ke baris-baris di bawah labelnya. */
    private val MULTILINE = setOf(BdPart.PROBLEM, BdPart.TINDAKAN, BdPart.MEKANIK, BdPart.TEMUAN, BdPart.CATATAN)

    private fun readLabels(bd: BdText, lines: List<Line>): Labeled {
        class Open(val part: BdPart, val pieces: ArrayList<Line>, var bulleted: Boolean = false)
        val opens = ArrayList<Open>()
        val free = ArrayList<Line>()
        var current: Open? = null
        var lastEnd = 0
        for (line in lines) {
            val s = bd.norm.substring(line.from, line.to)
            val gap = bd.norm.substring(minOf(lastEnd, line.from), line.from).count { it == '\n' } > 1
            lastEnd = line.to
            val label = BdFilter.labelOf(s)
            if (label != null) {
                val (at, after) = BdFilter.separatorOf(s)!!
                current = Open(partOf(label.first, s.substring(0, at)), arrayListOf(Line(line.from + after, line.to))).also { opens += it }
                continue
            }
            // "Analisa :", "major comp :" — label lain mengakhiri isian sebelumnya.
            if (OTHER_LABEL.containsMatchIn(s) && s.substringBefore(':').substringBefore('=').none(Char::isDigit)) {
                current = null
                continue
            }
            val open = current
            val bullet = BULLET.containsMatchIn(s)
            // Sesudah daftar berpoin, baris tanpa poin yang didahului baris kosong adalah judul bagian lain.
            val other = open != null && open.bulleted && gap && !bullet
            if (open != null && open.part in MULTILINE && !other) {
                open.pieces += line
                open.bulleted = open.bulleted || bullet
            } else {
                free += line
                current = null
            }
        }
        val out = LinkedHashMap<BdPart, BdEntry>()
        for (open in opens) {
            val pieces = open.pieces.mapNotNull { l -> valueOf(bd, l) }
            val value = pieces.map { it.first }.distinctBy { it.lowercase(Locale.ROOT) }.joinToString(if (open.part == BdPart.MEKANIK) ", " else "\n").take(MAX_VALUE)
            if (value.lowercase(Locale.ROOT) in EMPTY_VALUES) continue
            val range = pieces.first().second.first..pieces.last().second.last
            val old = out[open.part]
            out[open.part] = when {
                old == null -> BdEntry(open.part, value, BdOrigin.TERTULIS, range = range)
                // "Keluhan operator" lalu "Trouble" dengan isi sama cukup ditulis sekali.
                old.value.lowercase(Locale.ROOT).contains(value.lowercase(Locale.ROOT)) -> old
                open.part in MULTILINE -> old.copy(value = (old.value + "\n" + value).take(MAX_VALUE))
                else -> old
            }
        }
        return Labeled(out.values.toList(), free)
    }

    private fun valueOf(bd: BdText, line: Line): Pair<String, IntRange>? {
        var from = line.from
        var to = line.to
        while (from < to && bd.norm[from] == ' ') from++
        while (to > from && bd.norm[to - 1] == ' ') to--
        if (from >= to) return null
        val value = bd.slice(from, to).replace(BULLET, "").trim().trimEnd(',', ';').trim()
        return if (value.none { it.isLetterOrDigit() }) null else value to bd.range(from, to)
    }

    // ------------------------------------------------------------------ kalimat bebas

    private class Segment(val codes: Set<String>, val lines: ArrayList<Line>)

    private fun segmentsOf(bd: BdText, lines: List<Line>, prefixes: Collection<String>): List<Segment> {
        val out = ArrayList<Segment>()
        for (line in lines) for (piece in splitUnits(bd, line, prefixes)) {
            val codes = unitsIn(bd.norm.substring(piece.from, piece.to), prefixes)
            if (codes.isNotEmpty() || out.isEmpty()) out += Segment(codes, arrayListOf(piece)) else out.last().lines += piece
        }
        return out
    }

    private fun splitUnits(bd: BdText, line: Line, prefixes: Collection<String>): List<Line> =
        BdFilter.splitUnits(bd.norm.substring(line.from, line.to), prefixes).map { Line(line.from + it.first, line.from + it.last + 1) }

    private fun unitsIn(line: String, prefixes: Collection<String>): Set<String> =
        BdFilter.unitPatternFor(prefixes).findAll(line).mapNotNull { BdFilter.unitCodeOf(it.value, prefixes) }.toSet()

    private fun readSentence(bd: BdText, lines: List<Line>, skill: BdSkill?, prefixes: Collection<String>): List<BdEntry> {
        if (lines.isEmpty()) return emptyList()
        val from = lines.first().from
        val to = lines.last().to
        // "per jam sekarang" dan "per" di depan jam bukan isi laporannya.
        val noise = BdNow.noise(bd.norm, BdNow.find(bd))
        val tokens = BdTokens.split(bd, prefixes).filter { it.start >= from && it.end <= to && lines.any { l -> it.start >= l.from && it.end <= l.to || it.kind == BdTokenKind.LINE } && noise.none { n -> it.start in n } }
        if (tokens.isEmpty()) return emptyList()
        val out = ArrayList<BdEntry>()
        tokens.firstOrNull { it.kind == BdTokenKind.METER }?.let { t ->
            BdTokens.meterValue(t)?.let { out += BdEntry(BdPart.HM, it, BdOrigin.POLA, range = bd.range(t.start, t.end)) }
        }
        val tagged = BdTagger.tag(tokens, skill) ?: return out
        // "rem blong, unit aman di pinggir jalan": kabarnya tidak ikut ditulis sebagai problem atau tindakan.
        out += entriesOf(bd, tagged).mapNotNull { e ->
            when (e.part) {
                BdPart.PROBLEM, BdPart.TINDAKAN -> BdWriting.content(e.value, action = e.part == BdPart.TINDAKAN)?.let { v -> if (v == e.value) e else e.copy(value = v) }?.let { withPosition(bd, it) }
                BdPart.LOKASI -> e.takeIf { BdWriting.isPlace(it.value) }
                else -> e
            }
        }
        if (out.none { it.part == BdPart.PROBLEM || it.part == BdPart.TINDAKAN || it.part == BdPart.TUNGGU }) damageIn(bd, tagged)?.let { out += it }
        return out
    }

    /** "DT 901 low power", "DT 901 cant running di KM 12 jam 08.15": kerusakan yang pasti tetap ditulis walaupun AI tidak menandainya. */
    private fun damageIn(bd: BdText, r: BdTagger.Tagged): BdEntry? {
        val t = r.tokens
        fun word(i: Int) = i < t.size && r.tags[i] == BdTag.LAIN && t[i].kind == BdTokenKind.WORD && t[i].text.lowercase(Locale.ROOT) !in BREAKING
        var from = 0
        while (from < t.size) {
            if (!word(from)) { from++; continue }
            var to = from
            while (word(to + 1) || to + 1 < t.size && t[to + 1].kind == BdTokenKind.NUMBER && r.tags[to + 1] == BdTag.LAIN) to++
            val next = to + 1
            while (from <= to && t[from].text.lowercase(Locale.ROOT) in LEADING) from++
            while (to >= from && t[to].text.lowercase(Locale.ROOT) in TRAILING) to--
            if (from <= to && BdTimes.damaged(bd.norm.substring(t[from].start, t[to].end))) {
                BdWriting.content(bd.slice(t[from].start, t[to].end).trim())?.let { return BdEntry(BdPart.PROBLEM, it, BdOrigin.POLA, range = bd.range(t[from].start, t[to].end)) }
            }
            from = next
        }
        return null
    }

    /** Kata di tepi kerusakan yang bukan bagiannya: status, jam, dan tempat. */
    private val LEADING = setOf("bd", "breakdown", "unit", "info", "lapor", "update", "temuan", "status", "stop", "berhenti", "rfu", "ready", "di", "dan", "karena", "krn", "sudah", "sdh", "udah", "masih", "msh", "tetap", "sekarang", "skrg", "kembali", "lagi", "malah", "ternyata", "muncul", "kambuh")
    private val BREAKING = setOf("tapi", "tetapi", "namun", "cuma", "hanya", "padahal")
    private val TRAILING = setOf("di", "d", "ke", "dari", "dr", "jam", "pukul", "pkl", "mulai", "sejak", "tadi", "stop", "berhenti", "posisi", "lokasi", "unit", "bd", "breakdown", "area", "dan", "sekarang", "skrg", "lagi", "kembali", "kambuh", "setelah", "sesudah", "sehabis", "habis", "ready", "rfu")

    /** "per patah pos 3, mohon dibantu": posisinya ikut masalahnya walaupun kata sesudahnya kabar biasa. */
    private fun withPosition(bd: BdText, e: BdEntry): BdEntry {
        if (e.part != BdPart.PROBLEM) return e
        val key = e.value.lowercase(Locale.ROOT)
        val at = bd.norm.indexOf(key).takeIf { it >= 0 && bd.norm.indexOf(key, it + 1) < 0 } ?: return e
        val more = BdWriting.positionAfter(bd.norm.subSequence(at + key.length, bd.norm.length))
        return if (more == 0) e else e.copy(value = bd.slice(at, at + key.length + more), range = bd.range(at, at + key.length + more))
    }

    private val PEOPLE_BOSS = setOf("pengawas", "gl", "foreman", "spv", "supervisor")

    private fun entriesOf(bd: BdText, r: BdTagger.Tagged): List<BdEntry> {
        class Span(val tag: BdTag, var first: Int, var last: Int)
        val spans = ArrayList<Span>()
        for (i in r.tokens.indices) {
            if (r.tags[i] == BdTag.LAIN) continue
            val last = spans.lastOrNull()
            val gap = last != null && last.tag == r.tags[i] && (last.last + 1 until i).all { r.tokens[it].kind == BdTokenKind.MARK || r.tokens[it].kind == BdTokenKind.LINE }
            if (gap) last!!.last = i else spans += Span(r.tags[i], i, i)
        }
        val parts = LinkedHashMap<BdPart, BdEntry>()
        for (s in spans) {
            val words = (s.first..s.last).filter { r.tokens[it].kind != BdTokenKind.MARK && r.tokens[it].kind != BdTokenKind.LINE }
            if (words.isEmpty()) continue
            val part = when (s.tag) {
                BdTag.PROBLEM -> BdPart.PROBLEM
                BdTag.TINDAKAN -> BdPart.TINDAKAN
                BdTag.LOKASI -> BdPart.LOKASI
                BdTag.MEKANIK -> BdPart.MEKANIK
                BdTag.TUNGGU -> BdPart.TUNGGU
                BdTag.ORANG -> {
                    val cue = (s.first - 1 downTo maxOf(0, s.first - 3)).map { r.tokens[it] }.firstOrNull { it.isWord }?.key
                    if (cue in PEOPLE_BOSS) BdPart.PENGAWAS else BdPart.OPERATOR
                }
                BdTag.LAIN -> continue
            }
            val value = clean(bd.slice(r.tokens[words.first()].start, r.tokens[s.last].end))
            if (value.none { it.isLetterOrDigit() }) continue
            val confidence = (words.map { r.confidence[it] }.average() * 100).toInt().coerceIn(1, 99)
            if (confidence < GUESS) continue
            val range = bd.range(r.tokens[words.first()].start, r.tokens[words.last()].end)
            val old = parts[part]
            parts[part] = if (old == null) BdEntry(part, value, BdOrigin.AI, confidence, range)
            else old.copy(value = (old.value + ", " + value).take(MAX_VALUE), confidence = minOf(old.confidence, confidence))
        }
        return parts.values.toList()
    }

    private fun clean(value: String): String {
        var v = value.replace('\n', ' ').replace(Regex(" {2,}"), " ").trim()
        v = v.replace(EDGE, "").trim()
        // Kurung tutup yang pasangannya terpotong.
        if (v.endsWith(')') && '(' !in v) v = v.dropLast(1).trim()
        return v.take(MAX_VALUE)
    }

    private fun linesOf(bd: BdText): List<Line> {
        val out = ArrayList<Line>()
        var from = 0
        for (i in 0..bd.norm.length) {
            if (i == bd.norm.length || bd.norm[i] == '\n') {
                var a = from
                var b = i
                while (a < b && bd.norm[a] == ' ') a++
                while (b > a && bd.norm[b - 1] == ' ') b--
                if (a < b) out += Line(a, b)
                from = i + 1
            }
        }
        return out
    }

    private fun inLine(bd: BdText, line: Line, range: IntRange): Boolean {
        val r = bd.range(line.from, line.to)
        return range.first >= r.first && range.first <= r.last
    }

    // ------------------------------------------------------------------ tanggal & jam

    private val DAYS = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")
    private val MONTHS = listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")

    fun dateText(d: LocalDate): String = "${DAYS[d.dayOfWeek.value - 1]}, ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]} ${d.year}"

    /** "16.15" dikurangi [minutes] menit → "16.10". */
    fun minutesBefore(time: String, minutes: Int): String? {
        val m = Regex("^(\\d{1,2})[.:](\\d{2})$").find(time.trim()) ?: return null
        val t = Math.floorMod(m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt() - minutes, 24 * 60)
        return "%02d.%02d".format(t / 60, t % 60)
    }

    // ------------------------------------------------------------------ susunan rapi (format 6.4)

    private fun mark(status: BdStatus): String = when (status) {
        BdStatus.BD, BdStatus.BELUM_TERTULIS -> "🔴"
        BdStatus.CONTINUE -> "🟠"
        BdStatus.RFU -> "🟢"
        BdStatus.RUNNING -> "🔵"
    }

    /**
     * Lembar ini dalam susunan laporan Base Control, untuk dikirim ulang ke grup. Hanya memuat isian yang ada.
     * Ini bukan teks untuk alat: yang ditempel ke alat tetap pesan aslinya ([BdCopy]).
     */
    fun tidy(sheet: BdSheet): String = buildString {
        val kind = when {
            sheet.job.isScheduled -> sheet.job.label.uppercase(Locale.ROOT)
            sheet.status == BdStatus.RUNNING -> "MASIH RUNNING"
            sheet.status == BdStatus.CONTINUE -> "CONTINUE"
            sheet.status == BdStatus.RFU -> "RFU"
            else -> "BREAKDOWN"
        }
        append(mark(sheet.status)).append(" *").append(sheet.value(BdPart.UNIT) ?: "UNIT ?").append(" · ").append(kind).append("*\n")
        sheet.value(BdPart.TANGGAL)?.let { append(it.uppercase(Locale.ROOT)).append('\n') }
        sheet.value(BdPart.SHIFT)?.let { append("SHIFT ").append(it).append('\n') }
        append('\n')
        fun row(label: String, part: BdPart) {
            val v = sheet.value(part) ?: return
            append('*').append(label).append(":* ")
            if ('\n' in v) append("\n- ").append(v.split('\n').joinToString("\n- ")) else append(v)
            append('\n')
        }
        row("CODE UNIT", BdPart.UNIT); row("HM/KM", BdPart.HM); row("START", BdPart.MULAI); row("FINISH", BdPart.SELESAI); row("LOCATION", BdPart.LOKASI)
        row("PROBLEM", BdPart.PROBLEM); row("ACTION", BdPart.TINDAKAN)
        if (sheet.status != BdStatus.BELUM_TERTULIS) append("*STATUS:* ").append(sheet.status.label).append('\n')
        row("MP", BdPart.MEKANIK); row("MENUNGGU", BdPart.TUNGGU); row("TEMUAN", BdPart.TEMUAN); row("OPERATOR", BdPart.OPERATOR); row("PENGAWAS", BdPart.PENGAWAS); row("NOTE", BdPart.CATATAN)
    }.trimEnd()
}
