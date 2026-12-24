package com.messagevault.app.core.bd

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Jawaban asisten. Semua isinya dari laporan yang tersimpan di HP; yang tidak ada dikatakan tidak ada. */
data class AskAnswer(
    val text: String,
    val lines: List<AskLine> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val understood: Boolean = true
)

data class AskLine(val title: String, val detail: String, val status: BdStatus?, val itemId: Long?)

/**
 * Tanya jawab tentang laporan: "unit apa yang masih BD?", "DT 901 kenapa?", "siapa yang kerjakan EX 950?",
 * "berapa RFU tadi malam?", "ban bocor minggu ini". Aturan bahasa sederhana di HP, tanpa internet.
 */
object BdAsk {
    val EXAMPLES = listOf("Unit apa yang masih BD?", "Rekap shift ini", "Apa saja yang RFU tadi malam?", "Unit yang paling sering BD", "Laporan yang belum lengkap")
    private const val LIMIT = 12

    private class Range(val label: String, val match: (BdRecord) -> Boolean, val explicit: Boolean)

    fun answer(question: String, records: List<BdRecord>, now: Long, zone: ZoneId, prefixes: Collection<String> = emptyList()): AskAnswer {
        val tokens = BdTokens.split(BdText.of(question), prefixes)
        val words = tokens.filter { it.isWord }.map { it.key }
        if (words.isEmpty() && tokens.none { it.kind == BdTokenKind.UNIT || it.kind == BdTokenKind.NUMBER }) return unknown()
        val units = unitsAsked(tokens, records, prefixes)
        val range = rangeOf(question.lowercase(Locale.ROOT), now, zone)
        fun has(vararg w: String) = w.any { it in words }

        if (units.isNotEmpty()) return aboutUnits(units, words, records, now, zone)
        val sure = records.filter { !it.check }
        return when {
            has("rekap", "ringkasan", "rangkuman", "ringkas", "resume", "summary") -> recap(range, records, now, zone)
            has("sering", "terbanyak") || (has("paling") && has("banyak", "sering")) -> ranking(range, sure, zone)
            has("lengkap", "kurang") && !has("angin", "pakem", "tenaga", "dingin", "nahan") -> incomplete(range, sure, zone)
            has("cek") && has("perlu", "yang") || has("ragu", "yakin") -> toCheck(range, records, zone)
            has("terbuka", "sisa", "outstanding", "aktif") || (has("masih", "belum") && has("bd", "rfu", "ready", "selesai", "rusak", "siap", "beres")) -> open(records, now, zone)
            else -> list(question, words, range, sure, now, zone)
        }
    }

    private fun unknown() = AskAnswer(
        "Saya belum mengerti pertanyaannya. Coba sebut unitnya, atau pakai salah satu contoh ini.", suggestions = EXAMPLES, understood = false
    )

    /** Kode unit yang ditanyakan; "901" saja cukup bila hanya ada satu unit bernomor itu. */
    private fun unitsAsked(tokens: List<BdToken>, records: List<BdRecord>, prefixes: Collection<String>): List<String> {
        val written = tokens.filter { it.kind == BdTokenKind.UNIT }.mapNotNull { BdFilter.unitCodeOf(it.text, prefixes) }
        if (written.isNotEmpty()) return written.distinct()
        val known = records.mapNotNull { it.unit }.distinct()
        return tokens.filter { it.kind == BdTokenKind.NUMBER && it.text.length in 2..4 }
            .mapNotNull { t -> known.filter { it.substringAfterLast('-') == t.text.trimStart('0') }.singleOrNull() }.distinct()
    }

    private fun rangeOf(q: String, now: Long, zone: ZoneId): Range {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val (date, shift) = BdFilter.currentShift(now, zone)
        fun shiftRange(label: String, d: LocalDate, s: BdShift) = Range(label, { it.shiftDate == d && it.shift == s }, true)
        fun days(label: String, from: LocalDate, to: LocalDate) = Range(label, { it.shiftDate in from..to }, true)
        val m = Regex("\\b(?:tanggal|tgl)\\s*(\\d{1,2})\\b").find(q)
        return when {
            Regex("\\b(tadi malam|semalam|malam tadi|smalam)\\b").containsMatchIn(q) -> {
                val d = if (shift == BdShift.NIGHT && Instant.ofEpochMilli(now).atZone(zone).hour >= 19) date else if (shift == BdShift.NIGHT) date else date.minusDays(1)
                shiftRange("tadi malam", d, BdShift.NIGHT)
            }
            Regex("\\bshift (lalu|sebelumnya|kemarin|tadi)\\b").containsMatchIn(q) -> BdFilter.previousShift(date, shift).let { shiftRange("shift sebelumnya", it.first, it.second) }
            Regex("\\b(shift ini|shift sekarang|sekarang|saat ini)\\b").containsMatchIn(q) -> shiftRange("shift ini", date, shift)
            Regex("\\bhari ini\\b").containsMatchIn(q) -> days("hari ini", date, date)
            Regex("\\bkemarin\\b").containsMatchIn(q) -> days("kemarin", date.minusDays(1), date.minusDays(1))
            Regex("\\b(minggu ini|seminggu|7 hari|pekan ini)\\b").containsMatchIn(q) -> days("7 hari terakhir", date.minusDays(6), date)
            Regex("\\b(bulan ini|sebulan|30 hari)\\b").containsMatchIn(q) -> days("30 hari terakhir", date.minusDays(29), date)
            m != null -> {
                val day = m.groupValues[1].toInt()
                val d = generateSequence(today) { it.minusDays(1) }.take(31).firstOrNull { it.dayOfMonth == day }
                if (d == null) Range("semua laporan", { true }, false) else days("tanggal $day", d, d)
            }
            else -> Range("semua laporan yang tersimpan", { true }, false)
        }
    }

    // ------------------------------------------------------------------ satu unit

    private fun aboutUnits(units: List<String>, words: List<String>, records: List<BdRecord>, now: Long, zone: ZoneId): AskAnswer {
        val texts = ArrayList<String>()
        val lines = ArrayList<AskLine>()
        for (unit in units.take(3)) {
            val own = records.filter { it.unit == unit }.sortedByDescending { it.sentAt }
            if (own.isEmpty()) {
                texts += "Belum ada laporan $unit yang tersimpan di HP ini."
                continue
            }
            val last = own.first()
            val episode = BdStory.episodes(records.filter { it.unit == unit }, zone).firstOrNull()
            fun any(pick: (BdRecord) -> String?): Pair<String, BdRecord>? = own.firstNotNullOfOrNull { r -> pick(r)?.let { it to r } }
            texts += when {
                words.any { it == "siapa" } || words.any { it == "mekanik" } -> any { it.mechanic }?.let { (v, r) -> "$unit dikerjakan $v (${day(r, now, zone)})." } ?: "Nama mekanik $unit tidak tertulis di laporannya."
                words.any { it in setOf("mana", "dimana", "lokasi", "posisi") } -> any { it.location }?.let { (v, r) -> "$unit terakhir di $v (${day(r, now, zone)})." } ?: "Lokasi $unit tidak tertulis di laporannya."
                words.any { it == "hm" } -> any { it.hm }?.let { (v, r) -> "HM $unit terakhir $v (${day(r, now, zone)})." } ?: "HM $unit tidak tertulis di laporannya."
                words.any { it == "lama" } && episode != null -> "$unit BD selama ${BdStory.duration(episode.duration(now))}" + (if (episode.open) " dan belum ada RFU-nya." else ".") + timesNote(episode)
                else -> summary(unit, last, episode, now, zone)
            }
            lines += own.take(if (units.size == 1) LIMIT else 4).map { line(it, now, zone) }
        }
        val first = units.first()
        return AskAnswer(texts.joinToString("\n"), lines, listOf("Siapa mekanik $first?", "$first berapa lama BD?", "Rekap shift ini"))
    }

    private fun timesNote(e: BdEpisode): String = when {
        !e.startWritten && !e.endWritten && !e.open -> " Jam mulai dan selesainya tidak tertulis, jadi ini dihitung dari jam kirim."
        !e.startWritten -> " Jam mulainya tidak tertulis, jadi ini dihitung dari jam kirim."
        !e.open && !e.endWritten -> " Jam selesainya tidak tertulis, jadi ini dihitung dari jam kirim."
        else -> ""
    }

    private fun summary(unit: String, last: BdRecord, e: BdEpisode?, now: Long, zone: ZoneId): String {
        if (last.job.isScheduled) return "$unit terakhir ${last.job.label.lowercase(Locale.ROOT)}" + (last.finish?.let { " selesai $it" } ?: "") + " (${day(last, now, zone)})" + (last.mechanic?.let { ", mekanik $it" } ?: "") + "."
        if (e == null) return "$unit masih running" + (last.problem?.let { ", keluhannya $it" } ?: "") + " (${day(last, now, zone)})."
        val why = e.problem?.let { " karena $it" } ?: ", problemnya tidak tertulis"
        return if (e.open) "$unit masih ${if (e.status == BdStatus.CONTINUE) "Continue" else "BD"}$why, sejak ${BdStory.clock(e.startedAt, zone)} (${BdStory.duration(e.duration(now))})." +
            (e.waiting?.let { " Menunggu $it." } ?: "") + timesNote(e)
        else "$unit sudah RFU jam ${BdStory.clock(e.endedAt!!, zone)} (${day(last, now, zone)})" + (e.action?.let { ": $it" } ?: "") + ". BD ${BdStory.duration(e.duration(now))}$why." +
            (e.mechanic?.let { " Mekanik: $it." } ?: "") + timesNote(e)
    }

    // ------------------------------------------------------------------ daftar

    private fun open(records: List<BdRecord>, now: Long, zone: ZoneId): AskAnswer {
        val list = BdStory.openNow(records, now, zone)
        // Yang kabar terakhirnya lebih dari dua shift lalu disebut terpisah: bisa jadi RFU-nya tidak pernah ditulis di grup.
        val shown = list.map { it.unit }.toSet()
        val old = BdStory.episodes(records, zone).filter { it.open && it.unit !in shown && now - it.last.sentAt <= 3 * 24 * 3_600_000L }.sortedBy { it.startedAt }
        fun line(e: BdEpisode) = AskLine(
            e.unit,
            listOfNotNull(e.why, e.waiting?.takeIf { e.problem != null }?.let { "menunggu $it" }, "sejak ${BdStory.clock(e.startedAt, zone)} (${BdStory.duration(e.duration(now))})").joinToString(" · "),
            e.status, e.last.itemId
        )
        val oldText = "${old.size} unit lain kabar BD terakhirnya sudah lebih dari dua shift lalu, tanpa RFU"
        if (list.isEmpty()) return AskAnswer(
            "Tidak ada unit yang masih BD menurut laporan dua shift terakhir." + if (old.isEmpty()) "" else " $oldText:", old.take(LIMIT).map { line(it) },
            listOf("Apa saja yang RFU tadi malam?", "Rekap shift ini")
        )
        return AskAnswer(
            "${list.size} unit belum ada RFU-nya" + (if (old.isEmpty()) ":" else ". $oldText:"), (list + old).take(LIMIT).map { line(it) }, listOf("${list.first().unit} kenapa?", "Rekap shift ini")
        )
    }

    private fun recap(range: Range, records: List<BdRecord>, now: Long, zone: ZoneId): AskAnswer {
        val (d, s) = BdFilter.currentShift(now, zone)
        val target = if (!range.explicit) d to s else records.firstOrNull { range.match(it) }?.let { it.shiftDate to it.shift } ?: (d to s)
        val r = BdRecap.of(records, target.first, target.second, zone)
        if (r.total == 0) return AskAnswer("Belum ada laporan ${if (range.explicit) range.label else "shift ini"}.", suggestions = listOf("Rekap shift sebelumnya", "Unit apa yang masih BD?"))
        return AskAnswer(r.text(now, zone).replace("*", ""), suggestions = listOf("Rekap shift sebelumnya", "Laporan yang belum lengkap"))
    }

    private fun ranking(range: Range, records: List<BdRecord>, zone: ZoneId): AskAnswer {
        val list = BdStory.episodes(records.filter(range.match), zone).filter { it.job == BdJob.BREAKDOWN }.groupBy { it.unit }.entries.sortedByDescending { it.value.size }
        if (list.isEmpty()) return none(range)
        return AskAnswer(
            "Unit yang paling sering BD (${range.label}):",
            list.take(8).map { (u, e) -> AskLine(u, "${e.size} kali · " + e.mapNotNull { it.problem }.distinct().take(3).joinToString("; ").ifEmpty { "problem tidak tertulis" }, null, e.first().last.itemId) },
            listOf("${list.first().key} kenapa?")
        )
    }

    private fun incomplete(range: Range, records: List<BdRecord>, zone: ZoneId): AskAnswer {
        val list = records.filter(range.match).filter { it.missing.isNotEmpty() && !it.copied }.sortedByDescending { it.sentAt }
        if (list.isEmpty()) return AskAnswer("Semua laporan yang belum disalin sudah lengkap.", suggestions = listOf("Unit apa yang masih BD?"))
        return AskAnswer(
            "${list.size} laporan belum lengkap:",
            list.take(LIMIT).map { AskLine(it.unit ?: "Unit ?", "belum ada " + it.missing.joinToString(", ") { p -> p.label.lowercase(Locale.ROOT) } + " · ${it.sender} ${BdStory.clock(it.sentAt, zone)}", it.status, it.itemId) }
        )
    }

    private fun toCheck(range: Range, records: List<BdRecord>, zone: ZoneId): AskAnswer {
        val list = records.filter(range.match).filter { it.check }.sortedByDescending { it.sentAt }
        if (list.isEmpty()) return AskAnswer("Tidak ada pesan yang perlu dicek.")
        return AskAnswer("${list.size} pesan perlu dicek:", list.take(LIMIT).map { AskLine(it.unit ?: "Unit ?", it.text.replace('\n', ' ').take(90) + " · " + BdStory.clock(it.sentAt, zone), it.status, it.itemId) })
    }

    private val CATEGORY_WORDS = mapOf(
        "bd" to BdCategory.BD, "rusak" to BdCategory.BD, "continue" to BdCategory.CONTINUE, "lanjut" to BdCategory.CONTINUE, "rfu" to BdCategory.RFU, "ready" to BdCategory.RFU, "selesai" to BdCategory.RFU,
        "service" to BdCategory.SERVICE, "greasing" to BdCategory.GREASING, "inspeksi" to BdCategory.GREASING, "running" to BdCategory.RUNNING
    )
    private val FILLER = setOf(
        "unit", "apa", "saja", "yang", "berapa", "ada", "laporan", "tolong", "tampilkan", "lihat", "cari", "carikan", "kasih", "tahu", "mana", "dimana", "di", "ke", "dan", "atau", "ini", "itu", "tadi", "malam", "siang", "pagi", "hari", "shift",
        "kemarin", "minggu", "bulan", "sekarang", "semua", "jumlah", "total", "sudah", "masih", "belum", "pernah", "kena", "karena", "dengan", "untuk", "nya", "kah", "kapan", "jam", "terakhir", "lalu", "sebelumnya", "daftar", "list", "siapa", "kenapa", "problem",
        "semalam", "tanggal", "tgl", "sebutkan", "bagaimana", "info", "coba", "sih", "dong", "ya", "pak", "bang", "saat", "seminggu", "sebulan", "pekan", "ringkasan"
    )

    private fun list(question: String, words: List<String>, range: Range, records: List<BdRecord>, now: Long, zone: ZoneId): AskAnswer {
        val category = words.firstNotNullOfOrNull { CATEGORY_WORDS[it] }
        val keywords = words.filter { it !in FILLER && it !in CATEGORY_WORDS && it.length > 1 }.distinct()
        if (category == null && keywords.isEmpty() && !range.explicit && words.none { it == "berapa" || it == "laporan" }) return unknown()
        // Pertanyaan tanpa waktu tentang jumlah/daftar status dijawab untuk shift ini; pencarian kata untuk semua laporan.
        val (d, s) = BdFilter.currentShift(now, zone)
        val scope = if (!range.explicit && keywords.isEmpty()) Range("shift ini", { it.shiftDate == d && it.shift == s }, true) else range
        val found = records.filter(scope.match).filter { category == null || it.category == category }.filter { r ->
            if (keywords.isEmpty()) return@filter true
            val body = BdTokens.split(BdText.of(listOfNotNull(r.problem, r.action, r.waiting, r.location, r.mechanic, r.text, r.sender).joinToString(" "))).filter { it.isWord }.map { it.key }.toSet()
            keywords.all { it in body }
        }.sortedByDescending { it.sentAt }
        val what = listOfNotNull(category?.label, keywords.takeIf { it.isNotEmpty() }?.joinToString(" ")?.let { "\"$it\"" }).joinToString(" ").ifEmpty { "laporan" }
        if (found.isEmpty()) return AskAnswer("Tidak ada $what untuk ${scope.label}.", suggestions = listOf("Rekap shift ini", "Unit apa yang masih BD?"), understood = keywords.isEmpty() || category != null || range.explicit)
        val shown = found.take(LIMIT)
        return AskAnswer(
            "${found.size} $what (${scope.label})" + (if (found.size > shown.size) ", ${shown.size} yang terbaru:" else ":"), shown.map { line(it, now, zone) },
            found.firstNotNullOfOrNull { it.unit }?.let { listOf("$it kenapa?") }.orEmpty()
        )
    }

    private fun none(range: Range) = AskAnswer("Tidak ada laporan untuk ${range.label}.", suggestions = listOf("Rekap shift ini"))

    private fun line(r: BdRecord, now: Long, zone: ZoneId): AskLine {
        val main = when {
            r.status == BdStatus.RFU && !r.job.isScheduled -> r.action ?: r.problem
            r.job.isScheduled -> r.action ?: r.job.label
            else -> r.problem ?: r.waiting?.let { "menunggu $it" } ?: r.action
        } ?: r.text.replace('\n', ' ').take(70)
        val time = r.finish?.takeIf { r.status == BdStatus.RFU }?.let { "selesai $it" } ?: r.start?.let { "mulai $it" } ?: "dikirim ${BdStory.clock(r.sentAt, zone)}"
        return AskLine(r.unit ?: "Unit ?", main.replace('\n', ' ') + " · $time, ${day(r, now, zone)}", r.status, r.itemId)
    }

    private fun day(r: BdRecord, now: Long, zone: ZoneId): String {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val d = Instant.ofEpochMilli(r.sentAt).atZone(zone).toLocalDate()
        return when (d) {
            today -> "hari ini"
            today.minusDays(1) -> "kemarin"
            else -> "${d.dayOfMonth}/${d.monthValue}"
        }
    }
}
