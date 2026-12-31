package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdComponents
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdLexicon
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdRecap
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdText
import com.messagevault.app.core.bd.BdTokens
import com.messagevault.app.core.bd.BkName
import com.messagevault.app.core.chat.ChatBoard.item
import com.messagevault.app.core.sheet.SheetDate
import com.messagevault.app.core.sheet.UnitBoard
import com.messagevault.app.core.sheet.UnitNow
import com.messagevault.app.core.sheet.UnitStatus
import java.time.Instant
import java.util.Locale

/** Jawaban yang isinya diambil dari laporan yang tersimpan. Yang tidak tertulis di laporan dikatakan tidak tertulis; tidak ada perkiraan. */
internal class ChatAnswers(private val f: ChatFacts, private val q: ChatQuery, private val m: ChatMemory) {
    private val now = f.now
    private val zone = f.zone

    /** Unit berhenti: BD dan pekerjaan yang membuatnya berhenti. */
    private val breakdowns: List<BdEpisode> get() = f.episodes.filter { it.job == BdJob.BREAKDOWN }

    private fun say(text: String, lines: List<ChatLine> = emptyList(), chips: List<String> = emptyList(), after: String? = null, units: List<String>? = null, range: ChatRange? = q.range): ChatReply {
        val shown = lines.take(PAGE)
        val rest = lines.drop(PAGE)
        return ChatReply(
            text, shown, (if (rest.isNotEmpty()) listOf("Tampilkan ${rest.size} lainnya") else emptyList()) + chips, after = after,
            memory = m.copy(units = units ?: lines.filter { it.plate }.map { it.title }.distinct().take(12), range = range ?: m.range, category = q.category, words = q.words, person = q.person ?: m.person, types = q.types, rest = rest)
        )
    }

    private fun clock(ms: Long) = BdStory.clock(ms, zone)
    private fun span(ms: Long) = BdStory.duration(ms)

    private fun day(ms: Long): String {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        return when (d) {
            today -> "hari ini"
            today.minusDays(1) -> "kemarin"
            else -> "${d.dayOfMonth}/${d.monthValue}"
        }
    }

    private fun lower(s: String) = s.replace('\n', ' ').trim().replaceFirstChar { if (s.length > 1 && s[1].isUpperCase()) it else it.lowercaseChar() }

    /** Yang cocok dengan kata, orang, dan jenis yang disebut. */
    private fun matches(r: BdRecord, category: Boolean = true): Boolean {
        if (category && q.category != null && r.category != q.category) return false
        if (q.words.isEmpty() && q.person == null) return true
        val body = f.body(r)
        return q.words.all { it in body } && (q.person?.split(' ')?.all { it in body } ?: true)
    }

    private val asked: String get() = listOfNotNull(q.words.takeIf { it.isNotEmpty() }?.joinToString(" ")?.let { "\"$it\"" }, q.person?.let { BdNames.title(it) }).joinToString(" dan ")

    private fun line(r: BdRecord): ChatLine {
        val main = when {
            r.status == BdStatus.RFU && !r.job.isScheduled -> r.action ?: r.problem
            r.job.isScheduled -> r.action ?: r.job.label
            else -> r.problem ?: r.waiting?.let { "menunggu $it" } ?: r.action
        } ?: r.text.replace('\n', ' ').take(70)
        val time = r.finish?.takeIf { r.status == BdStatus.RFU }?.let { "selesai $it" } ?: r.start?.let { "mulai $it" } ?: "dikirim ${clock(r.sentAt)}"
        return ChatLine(r.unit ?: "Unit ?", main.replace('\n', ' ') + " · $time, ${day(r.sentAt)}", r.status, r.itemId.takeIf { it > 0 })
    }

    private fun line(e: BdEpisode): ChatLine = ChatLine(
        e.unit,
        listOfNotNull(
            e.why, e.waiting?.takeIf { e.problem != null }?.let { "menunggu $it" },
            if (e.open) "sejak ${clock(e.startedAt)}, ${day(e.startedAt)} (${span(e.duration(now))})" else "${span(e.duration(now))}, RFU ${clock(e.endedAt!!)} ${day(e.endedAt)}"
        ).joinToString(" · "),
        e.status, e.item
    )

    /** Untuk jawaban yang rentangnya lebih panjang daripada isi arsip. */
    private fun since(range: ChatRange): String? {
        val oldest = f.oldest?.shiftDate ?: return null
        if (range.from == null || range.from >= oldest) return null
        // Yang lama terhapus sendiri sesuai setelan; kalau baru beberapa hari dipakai, memang belum ada.
        val limited = java.time.temporal.ChronoUnit.DAYS.between(oldest, Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) >= 13
        return "Laporan yang tersimpan baru mulai ${ChatTime.date(oldest)}." + if (limited) " Lama simpannya bisa diatur di Pengaturan laporan." else ""
    }

    private fun empty(range: ChatRange, what: String = "laporan"): ChatReply = say(
        "Tidak ada $what untuk ${range.label}." + (since(range)?.let { " $it" } ?: ""), chips = listOf("Semua laporan yang tersimpan", "Rekap shift ini").filter { !range.all || it != "Semua laporan yang tersimpan" }, range = range
    )

    // ------------------------------------------------------------------ laporan harian Base Control

    /**
     * Pertanyaan yang ada batas angkanya: BD 2x, BD di atas 2 jam, total jam BD, siapa yang lebih sering, RFU tanpa BD, dan laporan di antara dua jam.
     * Dibaca dari kalimatnya, bukan ditebak pemilah maksud, karena angkanya menentukan. Null bila bukan salah satunya.
     */
    fun daily(typed: String): ChatReply? {
        val low = typed.lowercase(Locale.ROOT).trim()
        // "kalau unit BD lebih dari 2 jam harus gimana" menanyakan apa yang dilakukan, bukan daftarnya.
        if (HOW_TO.containsMatchIn(low)) return null
        val r = (if (q.types.isEmpty()) this else ChatAnswers(f.only(q.types), q, m)).let { a -> a.repeated(low) ?: a.beyond(low) ?: a.total(low) ?: a.oftener(low) ?: a.withoutBd(low) ?: a.between(low) } ?: return null
        // "buatkan laporan unit BD 2x": bentuk yang tinggal dikirim.
        val sent = ChatDraft.sends(low)
        if (!sent && !ORDERED.containsMatchIn(low) || r.lines.isEmpty()) return r
        val body = "Izin melaporkan ${r.text.trimEnd(':').replaceFirstChar { it.lowercase(Locale.ROOT) }}:\n" + (r.lines + r.memory.rest).joinToString("\n") { "- ${it.title.replace('-', ' ')}: ${it.detail}" }
        return ChatReply("Laporannya bisa begini:\n\n$body", chips = listOf(ChatDraft.COPY), after = listOfNotNull(r.after, ChatDraft.CANNOT_SEND.takeIf { sent }).joinToString(" ").ifEmpty { null }, memory = r.memory.copy(draft = body, rest = emptyList()))
    }

    private val today: ChatRange get() = ChatTime.find(ChatWords.read("hari ini"), now, zone).first!!

    /** Masih berlangsung sekarang, jadi ikut dihitung walau mulainya sebelum rentangnya. */
    private fun ChatRange.current() = all || from == null || BdFilter.currentShift(now, zone).first.let { d -> (from <= d) && (to == null || to >= d) }

    /** "hari ini" dan "dari kemarin sampai sekarang": yang dijawab keadaan sekarang. Rentang yang lebih lama tidak ada di papannya. */
    private fun ChatRange.nowOn(b: UnitBoard): Boolean = from != null && current() && SheetDate.of(b.newest)?.let { from >= it.minusDays(1) } == true

    private fun count(s: String): Int = s.toIntOrNull() ?: NUMBERS[s] ?: 0

    /** BD 2x: unit yang BD dua kali atau lebih di hari itu (tanggal shift). */
    private fun repeated(low: String): ChatReply? {
        if (q.units.isNotEmpty() || !DOWN.containsMatchIn(low) || Regex("\\bberapa (?:kali|x)\\b").containsMatchIn(low)) return null
        val times = TIMES.find(low)?.let { count(it.groupValues[1]) } ?: if (AGAIN.containsMatchIn(low)) 2 else return null
        if (times !in 2..20) return null
        val range = q.range ?: today
        val starts = breakdowns.filter { range.has(it.events.first()) }
        val many = starts.groupBy { it.unit to it.events.first().shiftDate }.entries.filter { it.value.size >= times }.sortedWith(compareByDescending<Map.Entry<Pair<String, java.time.LocalDate>, List<BdEpisode>>> { it.value.size }.thenByDescending { it.key.second })
        val what = "BD $times kali atau lebih" + if (range.from != null && range.from == range.to) "" else " dalam sehari"
        val oneDay = range.from != null && range.from == range.to
        if (many.isEmpty()) {
            // Tidak ada dalam satu hari, tetapi berulang di hari yang berbeda.
            val again = if (oneDay) emptyList() else starts.groupBy { it.unit }.entries.filter { it.value.size >= times }.sortedByDescending { it.value.size }
            return say(
                "Tidak ada unit yang $what (${range.label})." + (if (again.isNotEmpty()) " Yang berulang di hari berbeda:" else if (oneDay && starts.isNotEmpty()) " ${starts.map { it.unit }.distinct().size} unit BD sekali." else ""),
                again.map { (u, list) -> ChatLine(u, "${list.size} kali · " + list.sortedBy { it.startedAt }.joinToString("; ") { "${lower(it.why)} ${day(it.startedAt)}" }, null, list.maxBy { it.startedAt }.item) },
                listOf("Unit BD di atas 2 jam", "Rekap shift ini"), after = since(range), range = range
            )
        }
        return say(
            "${many.map { it.key.first }.distinct().size} unit $what (${range.label}):",
            many.map { (k, list) -> ChatLine(k.first, (if (oneDay) "" else "${ChatTime.date(k.second)} · ") + "${list.size} kali · " + list.sortedBy { it.startedAt }.joinToString("; ") { "${lower(it.why)} ${hours(it)}" }, list.maxBy { it.startedAt }.status, list.maxBy { it.startedAt }.item) },
            listOf("Buatkan laporan BD ${times}x", "Unit BD di atas 2 jam"), after = since(range), range = range
        )
    }

    private fun hours(e: BdEpisode) = clock(e.startedAt) + (e.endedAt?.let { "–${clock(it)}" } ?: ", belum RFU")

    /** BD di atas dua jam (atau di bawahnya), yang masih BD dihitung sampai sekarang. */
    private fun beyond(low: String): ChatReply? {
        if (q.units.isNotEmpty() || !DOWN.containsMatchIn(low)) return null
        val g = LIMIT.find(low)?.groupValues ?: return null
        val n = if (g[2] == "setengah") 0.5 else count(g[2]).toDouble()
        if (n <= 0) return null
        val limit = (n * when (g[3]) { "menit" -> 60_000L; "hari" -> 24 * 3_600_000L; else -> 3_600_000L }).toLong()
        val under = g[1].startsWith("kurang") || g[1].contains("bawah") || g[1].startsWith("<")
        val range = q.range ?: today
        val list = breakdowns.filter { f.touching(it, range) || it.open && range.current() && now - it.last.sentAt <= 3 * DAY }
            // RFU yang laporan BD-nya tidak pernah masuk: lamanya tidak diketahui.
            .filter { e -> e.startWritten || e.events.any { it.status == BdStatus.BD || it.status == BdStatus.CONTINUE } }.filter { e -> e.duration(now).let { d -> if (under) d < limit else d > limit } }.sortedByDescending { it.duration(now) }
        val what = "BD ${if (under) "di bawah" else "di atas"} ${g[2].let { if (it.toIntOrNull() != null) it else count(it).takeIf { c -> c > 0 }?.toString() ?: it }} ${g[3]}"
        if (list.isEmpty()) return say("Tidak ada $what (${range.label}).", chips = listOf("Unit apa yang masih BD?", "Rekap shift ini"), after = since(range), range = range, units = emptyList())
        val guessed = list.count { !it.startWritten || !it.open && !it.endWritten }
        return say(
            "${list.size} $what (${range.label}):", list.map(::line), listOf("Buatkan laporan $what", "Unit BD 2x hari ini"),
            after = listOfNotNull(if (list.any { it.open }) "Yang belum RFU dihitung sampai sekarang." else null, if (guessed > 0) "$guessed di antaranya memakai jam kirim, karena jamnya tidak tertulis." else null, since(range)).joinToString(" ").ifEmpty { null }, range = range
        )
    }

    /** "berapa total jam BD DT 901". */
    private fun total(low: String): ChatReply? {
        if (q.units.isEmpty() || !Regex("\\b(?:total|jumlah|semua)\\b.*\\b(?:jam|lama|waktu|downtime|bd|breakdown)\\b|\\bdowntime\\b").containsMatchIn(low) || Regex("\\bkali\\b").containsMatchIn(low)) return null
        val range = q.range ?: ChatRange.ALL
        val list = breakdowns.filter { it.unit in q.units && f.touching(it, range) }
        if (list.isEmpty()) return say("Tidak ada BD ${q.units.joinToString(" dan ")} (${range.label}).", units = q.units, range = range)
        return say(
            q.units.mapNotNull { u -> list.filter { it.unit == u }.takeIf { it.isNotEmpty() }?.let { "$u berhenti total ${span(it.sumOf { e -> e.duration(now) })} dari ${it.size} kejadian BD" } }.joinToString("; ") + " (${range.label}).",
            list.sortedByDescending { it.startedAt }.map(::line), after = listOfNotNull(if (list.any { it.open }) "Yang belum RFU dihitung sampai sekarang." else null, list.count { !it.startWritten || !it.open && !it.endWritten }.takeIf { it > 0 }?.let { "$it kejadian memakai jam kirim, karena jamnya tidak tertulis." }).joinToString(" ").ifEmpty { null },
            units = q.units, range = range
        )
    }

    /** "DT 905 sama DT 901 siapa yang lebih sering rusak". */
    private fun oftener(low: String): ChatReply? {
        if (q.units.size < 2 || !Regex("\\b(?:lebih|paling) (?:sering|banyak|parah)\\b").containsMatchIn(low)) return null
        val range = q.range ?: ChatRange.ALL
        val list = q.units.map { u -> u to breakdowns.filter { it.unit == u && f.touching(it, range) } }.sortedByDescending { it.second.size }
        val (first, second) = list
        val head = if (first.second.isEmpty()) "Tidak satu pun tercatat BD" else if (first.second.size == second.second.size) "Sama, ${first.second.size} kali BD" else "${first.first} lebih sering, ${first.second.size} kali BD"
        return say("$head (${range.label}).", list.map { (u, e) -> ChatLine(u, "${e.size} kali" + (if (e.isEmpty()) "" else " · " + e.map { lower(it.why) }.distinct().take(3).joinToString("; ") + " · total ${span(e.sumOf { it.duration(now) })}"), null, e.firstOrNull()?.item) }, units = q.units, range = range)
    }

    /** "RFU tapi tidak ada BD-nya": laporan awalnya tidak pernah masuk, jadi jam mulainya perlu ditanyakan. */
    private fun withoutBd(low: String): ChatReply? {
        if (q.units.isNotEmpty() || !Regex("\\b(?:rfu|ready)\\b.*\\b(?:tidak|tdk|tanpa|belum|gak|ga|nggak)\\b.{0,14}\\b(?:bd|breakdown)").containsMatchIn(low)) return null
        val range = q.range ?: ChatRange.ALL
        val list = f.episodes.filter { e -> !e.open && e.job == BdJob.BREAKDOWN && e.item != null && range.has(e.last) && e.events.none { it.status == BdStatus.BD || it.status == BdStatus.CONTINUE } }.sortedByDescending { it.last.sentAt }
        if (list.isEmpty()) return say("Tidak ada. Semua RFU (${range.label}) punya laporan BD-nya.", range = range, units = emptyList())
        return say("${list.size} RFU tanpa laporan BD (${range.label}):", list.map { line(it.last) }, after = "Laporan BD-nya tidak pernah masuk ke sini, jadi jam mulainya perlu ditanyakan.", range = range)
    }

    /** "laporan jam 8 sampai jam 10", menurut jam kirimnya. */
    private fun between(low: String): ChatReply? {
        if (q.units.isNotEmpty() || !Regex("\\b(?:laporan|unit|bd|rfu)\\b").containsMatchIn(low) || Regex("\\blama\\b|\\bdurasi\\b").containsMatchIn(low)) return null
        val g = BETWEEN.find(low)?.groupValues ?: return null
        val a = g[1].toInt() * 60 + (g[2].toIntOrNull() ?: 0)
        val b = g[3].toInt() * 60 + (g[4].toIntOrNull() ?: 0)
        if (a >= 24 * 60 || b > 24 * 60 || a == b) return null
        val calendar = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val from = (q.range?.from ?: calendar).atStartOfDay(zone).plusMinutes(a.toLong())
        // Jam yang belum lewat hari ini berarti yang kemarin.
        val start = if (q.range == null && from.toInstant().toEpochMilli() > now) from.minusDays(1) else from
        val end = start.plusMinutes(Math.floorMod(b - a, 24 * 60).toLong())
        val list = f.sure.filter { it.sentAt >= start.toInstant().toEpochMilli() && it.sentAt < end.toInstant().toEpochMilli() && (q.category == null || it.category == q.category) }
        val label = "%02d.%02d sampai %02d.%02d, ${day(start.toInstant().toEpochMilli())}".format(a / 60, a % 60, b / 60 % 24, b % 60)
        val kind = q.category?.let { it.label + " " }.orEmpty()
        return if (list.isEmpty()) say("Tidak ada laporan $kind($label).", units = emptyList()) else say("${list.size} laporan $kind($label), menurut jam kirimnya:", list.map(::line))
    }

    // ------------------------------------------------------------------ unit yang masih berhenti

    /** Tanpa waktu yang disebut, yang diingat "sekarang", bukan rentang dari pertanyaan sebelumnya. */
    fun open(): ChatReply = stopped().let { if (q.range == null) it.copy(memory = it.memory.copy(range = null)) else it }

    private fun stopped(): ChatReply {
        val board = f.board
        val wide = q.range != null && q.range!!.label != "shift ini" && (board == null || !q.range!!.nowOn(board))
        val base = if (wide) f.episodes.filter { it.open && (q.range!!.all || f.touching(it, q.range!!)) }.sortedBy { it.startedAt } else f.open
        // "kondisi lapangan aman?": kata yang tidak pernah ada di laporan bukan saringan.
        val words = q.words.filter(::searchable)
        val filter = words.isNotEmpty() || q.person != null
        val list = base.filter { e -> !filter || e.events.any { r -> f.body(r).let { body -> words.all { it in body } && (q.person?.split(' ')?.all { it in body } ?: true) } } }
        val names = list.map { it.unit }.toSet()
        if (board != null && !wide) return onBoard(board, list, if (!filter) "" else " untuk $asked")
        // Kabar terakhirnya sudah lewat dua shift: disebut terpisah, karena bisa jadi RFU-nya tidak pernah ditulis di grup.
        val old = if (wide || filter) emptyList() else f.episodes.filter { it.open && it.unit !in names && now - it.last.sentAt <= 3 * DAY }.sortedBy { it.startedAt }
        val oldNote = if (old.isEmpty()) null else "${old.size} unit lain kabar BD terakhirnya sudah lebih dari dua shift lalu tanpa RFU: ${old.take(6).joinToString(", ") { it.unit }}."
        val scope = if (!filter) "" else " untuk " + listOfNotNull(words.takeIf { it.isNotEmpty() }?.joinToString(" ")?.let { "\"$it\"" }, q.person?.let(BdNames::title)).joinToString(" dan ")
        if (list.isEmpty()) return say(
            if (f.all.isEmpty() && q.types.isEmpty()) "Belum ada laporan yang tersimpan, jadi belum ada unit yang bisa saya sebut."
            else "Tidak ada unit yang masih BD$scope" + (if (wide) " (${q.range!!.label})." else " menurut laporan dua shift terakhir."),
            chips = listOf("Apa saja yang RFU hari ini?", "Rekap shift ini"), after = oldNote, units = old.map { it.unit }
        )
        val first = list.first()
        val text = if (list.size == 1) "Tinggal satu yang belum RFU$scope: ${first.unit}, ${lower(first.why)}, sudah ${span(first.duration(now))}."
        else "${list.size} unit belum RFU$scope. Yang paling lama ${first.unit}, sudah ${span(first.duration(now))}."
        return say(text, list.map(::line), listOf("${first.unit} kenapa?", "Unit yang menunggu part", "Rekap shift ini"), after = oldNote)
    }

    /** Unit yang belum RFU menurut sheet dan grup. Yang baru di atas: BD lama dibawa terus dari tanggal ke tanggal, jadi jarang dicari. */
    private fun onBoard(b: UnitBoard, list: List<BdEpisode>, scope: String): ChatReply {
        // "unit BD hari ini": yang sudah RFU hari ini juga disebut.
        val done = if (q.range == null || scope.isNotEmpty()) emptyList() else breakdowns.filter { !it.open && f.touching(it, q.range!!) }.map { it.unit }.distinct().filter { u -> list.none { it.unit == u } }
        val read = (if (done.isEmpty()) "" else "Yang sudah RFU ${q.range!!.label}: ${done.joinToString(", ")}. ") + "Menurut sheet yang terbaca ${clock(f.sheet!!.setup.readAt)} dan laporan grup sesudahnya."
        if (list.isEmpty()) return say("Tidak ada unit yang masih BD$scope, di sheet maupun di grup.", chips = listOf("Apa saja yang RFU hari ini?", "Rekap shift ini"), after = read, units = emptyList())
        if (list.size == 1) return say(b.of(list[0].unit)?.let { ChatBoard.tell(it, b, now, zone) }.orEmpty().let { "Tinggal satu yang belum RFU$scope. $it" }, list.map(::line), listOf("${list[0].unit} kenapa?", "Rekap shift ini"), after = read)
        val units = list.mapNotNull { b.of(it.unit) }
        val going = units.count { it.status == UnitStatus.CONTINUE }
        val missing = units.count { it.fromGroup }
        val (old, recent) = list.partition { e -> b.of(e.unit)?.let(b::old) == true }
        val sorted = recent.sortedWith(compareByDescending<BdEpisode> { b.of(it.unit)?.fromGroup == true }.thenByDescending { it.startedAt }) + old
        return say(
            "${list.size} unit belum RFU$scope: ${list.size - going} BD" + (if (going > 0) " dan $going CONTINUE" else "") + "." + (if (missing > 0) " $missing di antaranya belum diinput di sheet." else "") +
                (if (old.isNotEmpty() && recent.isNotEmpty()) " ${old.size} di antaranya BD lama, saya taruh di bawah." else ""),
            sorted.map(::line), listOfNotNull("${sorted.first().unit} kenapa?", "Apa yang belum diinput?".takeIf { missing > 0 }, "Unit yang menunggu part", "Unit yang paling lama BD").take(3), after = read
        )
    }

    /** "unit yang sudah lama tidak service": service terakhir tiap unit menurut laporan yang tersimpan. */
    private fun lastService(): ChatReply {
        val last = f.sure.filter { it.job == BdJob.SERVICE && it.unit != null }.groupBy { it.unit!! }.map { (_, list) -> list.maxBy { it.sentAt } }.sortedBy { it.sentAt }
        if (last.isEmpty()) return say("Belum ada laporan service yang tersimpan, jadi saya tidak tahu kapan service terakhirnya. Yang pasti ada di jadwal service dari planner.")
        val without = f.sure.mapNotNull { it.unit }.distinct().size - last.size
        return say(
            "Service terakhir menurut laporan yang tersimpan, yang paling lama dulu:", last.map(::line), after = "Yang service-nya sebelum laporan pertama di sini tidak terlihat" + (if (without > 0) ", termasuk $without unit yang belum ada laporan service-nya." else "."),
            units = last.mapNotNull { it.unit }
        )
    }

    fun longest(): ChatReply {
        if (q.category == BdCategory.SERVICE && q.text.has("tidak", "belum", "terakhir")) return lastService()
        val closedAsked = q.text.has("selesai", "rfu") || q.range != null && q.range!!.label != "shift ini"
        val open = (if (q.range?.all == true) f.episodes.filter { it.open }.sortedBy { it.startedAt } else f.open).filter { it.job == BdJob.BREAKDOWN || it.open }
        if (!closedAsked && open.isNotEmpty()) {
            val e = open.first()
            return say(
                "Yang paling lama masih berhenti ${e.unit}, sudah ${span(e.duration(now))} sejak ${clock(e.startedAt)} ${day(e.startedAt)}. ${cause(e)}" + (if (open.size > 1) " Urutannya:" else ""),
                if (open.size > 1) open.map(::line) else emptyList(), listOf("${e.unit} kenapa?", "Rata-rata lama perbaikan"), units = open.map { it.unit }
            )
        }
        val range = q.range ?: ChatRange.ALL
        val list = breakdowns.filter { f.touching(it, range) }.sortedByDescending { it.duration(now) }
        if (list.isEmpty()) return empty(range, "unit BD")
        val e = list.first()
        return say("BD paling lama (${range.label}): ${e.unit}, ${span(e.duration(now))}" + (if (e.open) " dan belum RFU" else "") + ". ${cause(e)}", list.map(::line), listOf("${e.unit} kenapa?"), after = since(range), range = range)
    }

    private fun cause(e: BdEpisode): String = when {
        e.problem != null -> "Problemnya ${lower(e.problem)}" + (e.waiting?.takeIf { _ -> e.open }?.let { ", menunggu $it" } ?: "") + "."
        e.waiting != null && e.open -> "Menunggu ${e.waiting}. Problemnya tidak tertulis."
        e.job.isScheduled -> "Pekerjaannya ${e.job.label.lowercase(Locale.ROOT)}."
        else -> "Problemnya tidak tertulis di laporan."
    }

    fun waitingPart(): ChatReply {
        val list = f.open.filter { it.waiting != null }.ifEmpty { f.episodes.filter { it.open && it.waiting != null } }
        if (list.isEmpty()) return say("Tidak ada unit yang tertulis menunggu part.", chips = listOf("Unit apa yang masih BD?"))
        return say(
            "${list.size} unit menunggu part:", list.map { ChatLine(it.unit, "menunggu ${it.waiting}" + (it.problem?.let { p -> " · ${lower(p)}" } ?: "") + " · ${span(it.duration(now))}", it.status, it.item) },
            listOf("${list.first().unit} kenapa?", "Unit yang paling lama BD")
        )
    }

    // ------------------------------------------------------------------ satu unit

    private enum class Aspect { SEBAB, PELAPOR, MULAI, MEKANIK, LOKASI, HM, LAMA, SELESAI, RIWAYAT, TINDAKAN, TUNGGU, CERITA }

    /** Yang jawabannya status unitnya, bukan isian laporannya. */
    private val STATE = setOf(Aspect.CERITA, Aspect.SEBAB, Aspect.SELESAI, Aspect.LAMA, Aspect.MULAI)

    private fun aspect(): Aspect {
        val t = q.text
        return when {
            // "siapa yang lapor DT 901?" (lapor dan laporan dibaca satu kata)
            SENDER.containsMatchIn(t.original) || t.has("siapa") && t.has("laporan", "melapor", "kirim", "mengirim") && !t.has("mekanik") -> Aspect.PELAPOR
            t.has("siapa", "mekanik", "mp", "dikerjakan") -> Aspect.MEKANIK
            t.has("dimana", "lokasi") || t.matches(Regex("\\bdi mana\\b")) -> Aspect.LOKASI
            t.has("hm", "km", "#hm") -> Aspect.HM
            t.has("riwayat", "pernah", "sebelumnya", "sering") || t.matches(Regex("berapa kali|semua laporan")) -> Aspect.RIWAYAT
            t.has("lama") || t.matches(Regex("berapa jam|sejak kapan")) -> Aspect.LAMA
            t.has("tindakan", "diapakan", "perbaiki", "diganti") || t.matches(Regex("ganti apa|apa yang ganti")) -> Aspect.TINDAKAN
            t.has("menunggu") -> Aspect.TUNGGU
            t.matches(Regex("jam berapa|\\bkapan\\b|sejak kapan")) && t.has("bd", "rusak", "mulai", "berhenti", "mogok") && !t.has("rfu", "ready", "selesai", "beres") -> Aspect.MULAI
            t.has("rfu", "ready", "selesai", "beres", "jadi", "normal") || t.has("kapan") || t.matches(Regex("jam berapa|sudah bisa|bisa jalan")) -> Aspect.SELESAI
            t.has("kenapa", "problem", "rusak", "kerusakan") -> Aspect.SEBAB
            else -> Aspect.CERITA
        }
    }

    fun units(units: List<String>): ChatReply {
        val a = aspect()
        val texts = ArrayList<String>()
        val lines = ArrayList<ChatLine>()
        for (u in units.take(3)) {
            val own = f.sure.filter { it.unit == u }.let { list -> q.range?.takeIf { !it.all }?.let { r -> list.filter(r::has).ifEmpty { list } } ?: list }
            // Statusnya dari sheet dan grup sekaligus, sama dengan yang tampil di Cek laporan.
            val board = f.board
            val here = board?.of(u)?.takeIf { it.case != null }
            if (board != null && here != null && (own.isEmpty() || a in STATE)) {
                val lead = if (a in STATE) "" else onlyInSheet(u, here, a)
                texts += lead + ChatBoard.tell(here, board, now, zone, if (a == Aspect.SELESAI) ChatBoard.Ask.READY else if (a == Aspect.LAMA) ChatBoard.Ask.SPAN else ChatBoard.Ask.STATE) +
                    (f.episodes.firstOrNull { it.unit == u && it.open }?.let { e -> listOfNotNull(e.waiting?.let { "Menunggu $it." }, e.mechanic?.let { "Yang mengerjakan ${it.replace('\n', ' ')}." }).joinToString("") { " $it" } } ?: "")
                lines += ChatBoard.lines(here, board, own)
                continue
            }
            // Tidak ada di sheet tanggal terbaru dan kemarinnya, dan kabar grupnya sudah lebih lama dari itu: bukan BD lagi, walaupun Ready-nya tidak pernah ditulis.
            if (board != null && here == null && a in STATE && own.none { it.sentAt > f.sheet!!.at }) {
                texts += "$u tidak tercatat BD di sheet maupun di grup pada ${days(board)}." + (own.firstOrNull()?.let { " Laporan grup terakhirnya ${line(it).detail}." } ?: "")
                lines += own.take(3).map(::line)
                continue
            }
            if (own.isEmpty()) {
                texts += missing(u)
                continue
            }
            val e = f.episodes.firstOrNull { it.unit == u }
            texts += about(u, own, e, a)
            lines += own.map(::line)
        }
        val first = units.first()
        val known = f.sure.any { it.unit == first } || f.board?.of(first) != null
        val chips = if (!known) listOf("Unit apa yang masih BD?") else listOfNotNull(
            "Siapa mekaniknya?".takeIf { a != Aspect.MEKANIK }, "Sudah berapa lama?".takeIf { a != Aspect.LAMA }, "Komponen untuk $first?".takeIf { f.components != null }, "Riwayat $first".takeIf { a != Aspect.RIWAYAT }
        ).take(3)
        return say(texts.joinToString("\n"), if (a == Aspect.CERITA || a == Aspect.RIWAYAT || units.size > 1) lines.distinct() else lines.take(1), chips, units = units)
    }

    private fun days(b: UnitBoard): String = listOf(SheetDate.plus(b.newest, -1).take(5), b.newest.take(5)).joinToString(" dan ")

    /** Unitnya hanya ada di sheet, tidak pernah dilaporkan di grup: apa yang bisa dijawab dari barisnya. */
    private fun onlyInSheet(u: String, now: UnitNow, a: Aspect): String {
        val c = now.case ?: return ""
        return when (a) {
            Aspect.LOKASI -> if (c.place.isEmpty()) "Lokasi $u tidak tertulis. " else "$u di ${c.place}, menurut sheet. "
            Aspect.HM -> if (c.hm.isEmpty()) "HM $u tidak tertulis. " else "HM $u ${c.hm}, menurut sheet. "
            Aspect.MEKANIK -> "Nama mekanik $u tidak ada di laporan grup. "
            Aspect.PELAPOR -> "$u tidak dilaporkan di grup yang dibaca HP ini. "
            else -> ""
        }
    }

    /** Unit yang belum pernah dilaporkan di HP ini: apa yang diketahui dari daftar unit dan log. */
    private fun missing(u: String): String {
        val waiting = f.checks.firstOrNull { it.unit == u }
        if (waiting != null) return "$u baru ada di pesan yang belum pasti laporan: \"${waiting.text.replace('\n', ' ').take(90)}\"."
        val dropped = f.filtered.firstOrNull { r -> BdTokens.split(BdText.of(r.text), f.prefixes).any { t -> BdFilter.unitCodeOf(t.text, f.prefixes) == u } }
        val k = f.knowledge
        val log = k?.cases?.filter { it.unit == u }.orEmpty()
        val check = k?.checkUnit(u)
        return listOfNotNull(
            "Belum ada laporan $u yang tersimpan di HP ini.",
            dropped?.let { "Ada pesan yang menyebutnya tetapi saya saring: \"${it.text.replace('\n', ' ').take(80)}\" (${it.kind})." },
            if (check != null && !check.known) "Kodenya juga tidak ada di daftar unit." + (check.options.takeIf { it.isNotEmpty() }?.let { " Mungkin ${it.take(3).joinToString(" atau ")}?" } ?: "") else null,
            if (log.isNotEmpty()) "Di log Base Control ada ${log.sumOf { it.count }} kasusnya, terbanyak ${topMajors(log).joinToString(", ")}." else null
        ).joinToString(" ")
    }

    private fun topMajors(cases: List<com.messagevault.app.core.bd.BkCase>): List<String> =
        cases.groupBy { it.major }.entries.sortedByDescending { (_, c) -> c.sumOf { it.count } }.take(3).map { (major, c) -> "$major ${c.sumOf { it.count }}" }

    private fun about(u: String, own: List<BdRecord>, e: BdEpisode?, a: Aspect): String {
        fun pick(get: (BdRecord) -> String?): Pair<String, BdRecord>? = own.firstNotNullOfOrNull { r -> get(r)?.let { it to r } }
        val last = own.first()
        val state = when {
            e == null -> null
            e.open -> "$u masih ${if (e.status == BdStatus.CONTINUE) "Continue" else "BD"}"
            else -> "$u sudah RFU"
        }
        return when (a) {
            Aspect.MEKANIK -> pick { it.mechanic }?.let { (v, r) -> "$u dikerjakan ${v.replace('\n', ' ')} (${day(r.sentAt)})." + full(v) } ?: "Nama mekanik $u tidak tertulis di laporannya. Yang mengirim laporan terakhirnya ${last.sender}."
            Aspect.PELAPOR -> own.take(4).joinToString("; ", "Laporan $u: ", ".") { r -> "${r.sender} pukul ${clock(r.sentAt)} ${day(r.sentAt)} (${r.category.label})" }
            Aspect.MULAI -> if (e == null) "$u tidak tercatat BD. Laporan terakhirnya ${line(last).detail}." else "$u BD sejak ${clock(e.startedAt)} ${day(e.startedAt)}" + (if (e.open) ", dan belum RFU." else ", RFU ${clock(e.endedAt!!)} (${day(e.endedAt)}).") + " ${cause(e)}" + times(e)
            Aspect.LOKASI -> pick { it.location }?.let { (v, r) -> "Terakhir $u di ${v.replace('\n', ' ')}, menurut laporan ${clock(r.sentAt)} ${day(r.sentAt)}." } ?: "Lokasi $u tidak tertulis di laporannya."
            Aspect.HM -> pick { it.hm }?.let { (v, r) -> "HM terakhir $u yang tertulis $v (${day(r.sentAt)})." } ?: ("HM $u tidak tertulis di laporannya." + (f.knowledge?.units?.get(u)?.hm?.let { " Di daftar unit, HM terakhirnya $it." } ?: ""))
            Aspect.LAMA -> if (e == null) "$u tidak tercatat berhenti." else (if (e.open) "$u sudah berhenti ${span(e.duration(now))}, sejak ${clock(e.startedAt)} ${day(e.startedAt)}, dan belum RFU." else "$u berhenti ${span(e.duration(now))}, dari ${clock(e.startedAt)} sampai RFU ${clock(e.endedAt!!)} (${day(e.endedAt)}).") + times(e)
            Aspect.SELESAI -> when {
                e == null -> "$u tidak tercatat BD. Laporan terakhirnya ${line(last).detail}."
                e.open -> "Belum. ${state!!}, sejak ${clock(e.startedAt)} ${day(e.startedAt)}. ${cause(e)} Perkiraan selesainya tidak tertulis."
                else -> "Sudah. $u RFU jam ${clock(e.endedAt!!)} (${day(e.endedAt)})" + (e.action?.let { ", tindakannya ${lower(it)}" } ?: "") + "." + times(e)
            }
            Aspect.TINDAKAN -> pick { it.action }?.let { (v, r) -> "Tindakan di $u: ${lower(v)} (${day(r.sentAt)})." } ?: "Tindakan untuk $u belum tertulis di laporannya."
            Aspect.TUNGGU -> e?.takeIf { it.open }?.waiting?.let { "$u menunggu $it." } ?: "Tidak tertulis $u menunggu apa."
            Aspect.RIWAYAT -> {
                val eps = f.episodes.filter { it.unit == u && it.job == BdJob.BREAKDOWN }
                val log = f.knowledge?.cases?.filter { it.unit == u }.orEmpty()
                "$u tercatat ${eps.size} kali BD di laporan yang tersimpan" + (eps.mapNotNull { it.problem }.distinct().take(4).takeIf { it.isNotEmpty() }?.joinToString("; ", prefix = ": ") { lower(it) } ?: "") + "." +
                    (if (log.isNotEmpty()) " Di log Base Control ada ${log.sumOf { it.count }} kasus, terbanyak ${topMajors(log).joinToString(", ")}." else "")
            }
            Aspect.SEBAB -> if (e != null && (e.open || e.problem != null)) "${state!!}. ${cause(e)}" + (if (e.open) " Sudah ${span(e.duration(now))}." else "") else story(u, last, e)
            Aspect.CERITA -> story(u, last, e)
        }
    }

    /** Nama panggilan di laporan → nama lengkap di man power, hanya bila pasti satu orang. */
    private fun full(raw: String): String {
        val k = f.knowledge ?: return ""
        val names = BdNames.split(raw).take(3).mapNotNull { n -> k.name(n).takeIf { it.state == BkName.State.PASTI || it.state == BkName.State.EJAAN }?.person?.let { p -> "${BdNames.title(p.name)}, ${p.place}" } }
        return if (names.isEmpty()) "" else " Di man power: ${names.joinToString("; ")}."
    }

    private fun story(u: String, last: BdRecord, e: BdEpisode?): String {
        if (last.job.isScheduled && (e == null || !e.open)) return "$u terakhir ${last.job.label.lowercase(Locale.ROOT)}" + (last.finish?.let { " selesai $it" } ?: "") + " (${day(last.sentAt)})" + (last.mechanic?.let { ", mekanik $it" } ?: "") + "."
        if (e == null) return "$u masih running" + (last.problem?.let { ", keluhannya ${lower(it)}" } ?: "") + " (${day(last.sentAt)})."
        val why = e.problem?.let { " karena ${lower(it)}" } ?: ", problemnya tidak tertulis"
        return if (e.open) "$u masih ${if (e.status == BdStatus.CONTINUE) "Continue" else "BD"}$why, sejak ${clock(e.startedAt)} ${day(e.startedAt)} (${span(e.duration(now))})." + (e.waiting?.let { " Menunggu $it." } ?: "") + (e.mechanic?.let { " Yang mengerjakan $it." } ?: "") + times(e)
        else "$u sudah RFU jam ${clock(e.endedAt!!)} (${day(e.endedAt)})" + (e.action?.let { ": ${lower(it)}" } ?: "") + ". BD ${span(e.duration(now))}$why." + (e.mechanic?.let { " Mekaniknya $it." } ?: "") + times(e)
    }

    private fun times(e: BdEpisode): String = when {
        !e.startWritten && !e.endWritten && !e.open -> " Jam mulai dan selesainya tidak tertulis, jadi saya hitung dari jam kirim."
        !e.startWritten -> " Jam mulainya tidak tertulis, jadi saya hitung dari jam kirim."
        !e.open && !e.endWritten -> " Jam selesainya tidak tertulis, jadi saya hitung dari jam kirim."
        else -> ""
    }

    // ------------------------------------------------------------------ rekap dan daftar

    fun recap(): ChatReply {
        val range = q.range ?: ChatTime.shiftNow(now, zone)
        if (range.shift == null || range.from != range.to) return overview(range)
        val r = BdRecap.of(f.all, range.from!!, range.shift, zone, f.episodes)
        if (r.total == 0) {
            val before = range.before()
            return say("Belum ada laporan untuk ${range.label}.", chips = listOfNotNull("Rekap shift sebelumnya".takeIf { before != null }, "Unit apa yang masih BD?"), range = range)
        }
        val counts = BdCategory.entries.mapNotNull { c -> r.counts[c]?.takeIf { it > 0 }?.let { "${c.label} $it" } }.joinToString(", ")
        val head = "${range.label.replaceFirstChar { it.uppercase() }}, ${BdReader.dateText(r.date)}: ${r.total} laporan ($counts)."
        val open = r.open
        val board = f.board?.takeIf { BdFilter.currentShift(now, zone) == r.date to r.shift }
        val openText = if (board != null) (if (board.down.isEmpty()) "Sekarang tidak ada unit yang BD, di sheet maupun di grup." else "Sekarang ${board.down.size} unit belum RFU menurut sheet dan grup.") else when (open.size) {
            0 -> "Semua yang BD sudah RFU."
            1 -> "Satu unit belum RFU."
            else -> "${open.size} unit belum RFU."
        }
        return say(
            "$head $openText" + (r.averageRepairMs?.let { " Rata-rata perbaikannya ${span(it)}." } ?: ""), open.map(::line) + r.closed.map(::line),
            listOfNotNull("Salin rekapnya".takeIf { q.types.isEmpty() }, "Rekap shift sebelumnya", "Laporan yang belum lengkap"), after = if (r.check > 0) "${r.check} pesan masih perlu dicek." else null, range = range
        )
    }

    /** Teks rekap yang siap ditempel ke grup. */
    fun recapText(): String? {
        val range = (q.range ?: m.range)?.takeIf { it.shift != null && it.from == it.to } ?: ChatTime.shiftNow(now, zone)
        val r = BdRecap.of(f.all, range.from!!, range.shift!!, zone, f.episodes)
        return if (r.total == 0) null else r.text(now, zone)
    }

    fun overview(range: ChatRange): ChatReply {
        val list = f.sure.filter(range::has)
        if (list.isEmpty()) return if (f.all.isEmpty()) say("Belum ada laporan yang tersimpan. Begitu ada laporan di grup yang dipilih, langsung bisa Anda tanyakan di sini.", chips = listOf("Kenapa laporan tidak masuk?"), range = range) else empty(range)
        val counts = BdCategory.entries.mapNotNull { c -> list.count { it.category == c }.takeIf { it > 0 }?.let { "$it ${c.label}" } }.joinToString(", ")
        val units = list.mapNotNull { it.unit }.distinct().size
        val from = list.minOf { it.shiftDate }
        val to = list.maxOf { it.shiftDate }
        val dates = if (from == to) ChatTime.date(from) else "${ChatTime.date(from)} sampai ${ChatTime.date(to)}"
        val top = problems(range).firstOrNull()
        val stopped = f.episodes.count { it.open && f.touching(it, range) }
        val head = if (range.all) "Ada ${list.size} laporan yang tersimpan, untuk $units unit, $dates: $counts." else "${range.label.replaceFirstChar { it.uppercase() }} ada ${list.size} laporan untuk $units unit: $counts."
        return say(
            head + (if (stopped > 0) " $stopped unit di antaranya belum ada RFU-nya." else "") + (top?.takeIf { it.value.size > 1 }?.let { " Yang paling sering rusak ${it.key} (${it.value.size} kali)." } ?: ""),
            chips = listOf("Unit yang paling sering BD", "Kerusakan yang paling sering", "Unit yang paling lama BD"),
            after = listOfNotNull(
                f.checks.count(range::has).takeIf { it > 0 }?.let { "$it pesan lain masih perlu dicek." }, since(range),
                if (range.all) "Pertanyaan berikutnya saya jawab dari semuanya, sampai Anda menyebut waktu lain." else null
            ).joinToString(" ").ifEmpty { null }, range = range, units = emptyList()
        )
    }

    /** Kata yang bisa menjadi saringan: pernah ada di laporan, atau memang istilah kerusakan. */
    private fun searchable(w: String) = f.sure.any { w in f.body(it) } || BdLexicon.groupsOf(w).any { it == BdLexicon.Group.KOMPONEN || it == BdLexicon.Group.RUSAK || it == BdLexicon.Group.KERJA || it == BdLexicon.Group.TUJUAN }

    fun list(): ChatReply {
        // Kata yang tidak dikenal diabaikan bila masih ada isian lain; bila hanya itu isinya, dikatakan tidak ada.
        val useful = q.words.filter(::searchable)
        if (useful.size < q.words.size && (useful.isNotEmpty() || q.category != null || q.range != null || q.limit != null || q.person != null)) return ChatAnswers(f, ChatQuery(q.text, q.units, q.ranges, q.rest, q.category, useful, q.person, q.limit, q.types), m).list()
        val content = q.words.isNotEmpty() || q.person != null
        val latest = q.text.has("terbaru", "terakhir") && !content && q.category == null
        // Jumlah atau daftar tanpa waktu dijawab untuk shift ini; pencarian kata untuk semua laporan.
        val range = q.range ?: m.range?.takeIf { it.all } ?: if (content || latest || q.limit != null) ChatRange.ALL else ChatTime.shiftNow(now, zone)
        // Yang ditanyakan unitnya, bukan laporannya: statusnya menurut sheet, sama dengan Cek laporan.
        val b = f.board
        if (b != null && !content && q.limit == null && !q.text.has("laporan")) when (q.category) {
            BdCategory.RFU -> readied(b, range)?.let { return it }
            BdCategory.BD, BdCategory.CONTINUE -> if (q.range == null || q.range!!.nowOn(b)) return if (q.category == BdCategory.BD) open() else going(b)
            else if (q.category == BdCategory.BD) downIn(b, range)?.let { return it }
            else -> Unit
        }
        val found = f.sure.filter(range::has).filter { matches(it) }.let { list -> q.limit?.let(list::take) ?: if (latest) list.take(5) else list }
        val what = listOfNotNull(q.category?.let { if (it == BdCategory.BD) "laporan BD" else it.label }, asked.takeIf { it.isNotEmpty() }?.let { "yang menyebut $it" }).joinToString(" ").ifEmpty { "laporan" }
        if (found.isEmpty()) {
            val elsewhere = if (range.all) 0 else f.sure.count { matches(it) }
            // "ban bocor" tidak ada, tetapi masalah ban ada: itu yang ditunjukkan.
            val parts = q.words.filter { BdLexicon.Group.KOMPONEN in BdLexicon.groupsOf(it) }
            if (elsewhere == 0 && parts.isNotEmpty() && parts.size < q.words.size) {
                val near = f.sure.filter(range::has).filter { r -> (q.category == null || r.category == q.category) && parts.all { it in f.body(r) } }
                if (near.isNotEmpty()) return say(
                    "Tidak ada yang menyebut $asked (${range.label}), tetapi ada ${near.size} yang menyebut \"${parts.joinToString(" ")}\":", near.map(::line), listOfNotNull(near.firstNotNullOfOrNull { it.unit }?.let { "$it kenapa?" }), after = since(range), range = range
                )
            }
            val known = q.words.filter(::searchable)
            if (content && q.words.isNotEmpty() && known.isEmpty() && q.category == null) return say("Tidak ada laporan yang menyebut $asked. Coba kata lain, atau sebut unitnya.", chips = listOf("Semua laporan yang tersimpan", "Kamu bisa apa saja?")).copy(understood = false)
            return say(
                "Tidak ada $what untuk ${range.label}." + (if (elsewhere > 0) " Di semua laporan yang tersimpan ada $elsewhere." else since(range)?.let { " $it" } ?: ""),
                chips = if (elsewhere > 0) listOf("Semua laporan yang tersimpan") else listOf("Rekap shift ini", "Unit apa yang masih BD?"), range = range
            )
        }
        val units = found.mapNotNull { it.unit }.distinct()
        val head = when {
            latest || q.limit != null -> "${found.size} laporan terbaru:"
            found.size == 1 -> "Ada satu $what (${range.label}):"
            else -> "Ada ${found.size} $what (${range.label})" + (if (units.size < found.size && units.isNotEmpty()) ", dari ${units.size} unit" else "") + ":"
        }
        return say(head, found.map(::line), listOfNotNull(units.firstOrNull()?.let { "$it kenapa?" }, "Kerusakan yang paling sering".takeIf { found.size > 5 }, "Salin semua laporan".takeIf { found.any { r -> !r.copied } && !content }), after = since(range), range = range)
    }

    private fun going(b: UnitBoard): ChatReply {
        val list = f.open.filter { it.status == BdStatus.CONTINUE }.sortedByDescending { it.startedAt }
        val read = "Menurut sheet yang terbaca ${clock(f.sheet!!.setup.readAt)} dan laporan grup sesudahnya."
        return if (list.isEmpty()) say("Tidak ada unit yang CONTINUE.", chips = listOf("Unit apa yang masih BD?"), after = read, units = emptyList())
        else say("${list.size} unit CONTINUE dari ${b.down.size} yang belum RFU:", list.map(::line), listOf("${list.first().unit} kenapa?", "Unit apa yang masih BD?"), after = read)
    }

    /** "unit yang BD hari ini": semua kejadiannya, yang belum RFU dulu. Null = lebih lama dari dua tanggal terbaru di sheet. */
    private fun downIn(b: UnitBoard, range: ChatRange): ChatReply? {
        val newest = SheetDate.of(b.newest) ?: return null
        if (range.from == null || range.from < newest.minusDays(1)) return null
        val list = breakdowns.filter { f.touching(it, range) }.sortedWith(compareBy<BdEpisode> { !it.open }.thenByDescending { it.startedAt })
        if (list.isEmpty()) return null
        val open = list.count { it.open }
        val units = list.map { it.unit }.distinct().size
        return say(
            "$units unit BD (${range.label})" + (if (units < list.size) ", ${list.size} kejadian" else "") + ". " + (if (open == 0) "Semuanya sudah RFU." else if (open == list.size) "Belum ada yang RFU." else "$open belum RFU, ${list.size - open} sudah."),
            list.map(::line), listOf("${list.first().unit} kenapa?", "Apa saja yang RFU hari ini?"), after = "Menurut sheet yang terbaca ${clock(f.sheet!!.setup.readAt)} dan laporan grup.", range = range
        )
    }

    /** "apa saja yang RFU hari ini": yang sudah RFU di sheet, dan yang sudah Ready di grup tetapi barisnya belum di-RFU-kan. Null = di luar dua tanggal terbarunya. */
    private fun readied(b: UnitBoard, range: ChatRange): ChatReply? {
        val newest = SheetDate.of(b.newest) ?: return null
        val from = range.from?.takeIf { it >= newest.minusDays(1) } ?: return null
        fun inside(at: Long) = at > 0 && BdFilter.currentShift(at, zone).let { (d, s) -> d >= from && (range.to == null || d <= range.to) && (range.shift == null || s == range.shift) }
        val done = b.units.flatMap { u -> u.cases.filter { it.status == UnitStatus.READY && !it.onlyReady && inside(it.until) && !ChatBoard.jobOf(it.code).isScheduled }.map { u to it } }.sortedByDescending { it.second.until }
        val waiting = b.units.filter { u -> u.cases.any { it.said == UnitStatus.READY && inside(it.saidAt) } }.map { it.unit }
        val also = if (waiting.isEmpty()) null else "Di grup juga sudah Ready, tetapi barisnya belum di-RFU-kan: ${waiting.joinToString(", ")}."
        val read = "Menurut sheet yang terbaca ${clock(f.sheet!!.setup.readAt)}."
        if (done.isEmpty()) return say("Belum ada yang RFU di sheet (${range.label}).", chips = listOf("Unit apa yang masih BD?"), after = listOfNotNull(also, read).joinToString(" "), range = range, units = waiting)
        val units = done.map { it.first.unit }.distinct()
        return say(
            "Ada ${done.size} RFU di sheet (${range.label})" + (if (units.size < done.size) ", dari ${units.size} unit" else "") + ":",
            done.map { (u, c) -> ChatLine(u.unit, listOf(lower(c.problem).ifEmpty { "problem belum ditulis" }, c.hoursText(b.newest), if (c.entered) "baris ${c.row}" else "belum diinput").joinToString(" · "), BdStatus.RFU, ChatBoard.itemOf(c, f.sure.filter { it.unit == u.unit })) },
            listOf("${units.first()} kenapa?", "Unit apa yang masih BD?"), after = listOfNotNull(also, read).joinToString(" "), range = range
        )
    }

    fun incomplete(): ChatReply {
        if (q.units.isNotEmpty()) {
            val own = f.sure.filter { it.unit in q.units }
            val last = own.firstOrNull() ?: return units(q.units)
            val lacking = own.filter { f.lacking(it).isNotEmpty() }
            if (lacking.isEmpty()) return say("Sudah lengkap. " + line(last).let { "Laporan ${it.title} terakhir: ${it.detail}." }, units = q.units)
            return say("Belum lengkap:", lacking.map(::lackingLine), units = q.units)
        }
        val part = when {
            q.text.has("selesai") && !q.text.has("mulai") -> setOf("SELESAI")
            q.text.has("mulai") && !q.text.has("selesai") -> setOf("MULAI")
            else -> INCOMPLETE.firstOrNull { (words, _) -> words.any { it in q.text.words } }?.second
        }
        val range = q.range ?: ChatRange.ALL
        val list = f.sure.filter(range::has).filter { f.lacking(it).let { l -> l.isNotEmpty() && (part == null || l.any { p -> p.name in part }) } && (!it.copied || q.range != null) }
        if (list.isEmpty()) return say(if (part == null) "Semua laporan yang belum disalin sudah lengkap." else "Tidak ada laporan belum disalin yang kekurangan itu.", chips = listOf("Laporan yang belum disalin"))
        return say(
            "${list.size} laporan belum lengkap:", list.map(::lackingLine),
            listOf("Laporan yang belum disalin")
        )
    }

    private fun lackingLine(r: BdRecord) =
        ChatLine(r.unit ?: "Unit ?", "belum ada " + f.lacking(r).joinToString(", ") { it.label.lowercase(Locale.ROOT) } + " · ${r.sender} ${clock(r.sentAt)}, ${day(r.sentAt)}", r.status, r.itemId)

    fun toCheck(): ChatReply {
        val list = f.checks.filter { q.range?.has(it) ?: true }
        if (list.isEmpty()) return say("Tidak ada pesan yang saya ragukan sekarang.", chips = listOf("Rekap shift ini", "Apa saja yang disaring?"))
        return say(
            if (list.size == 1) "Ada satu pesan yang belum pasti:" else "${list.size} pesan belum pasti laporan atau bukan:",
            list.map { ChatLine(it.unit ?: "Unit ?", it.text.replace('\n', ' ').take(100) + " · ${it.sender} ${clock(it.sentAt)}", it.status, it.itemId) }, listOf("Ayo latihan")
        )
    }

    /** Laporan bisa selesai karena disalin, atau karena sampai sendiri di alat Base Control. */
    private fun doneWord(list: List<BdRecord>): String = when {
        list.none { it.sent } -> "sudah disalin"
        list.all { it.sent } -> "sudah terkirim ke Base Control"
        else -> "sudah disalin atau terkirim"
    }

    fun notCopied(): ChatReply {
        if (q.units.isNotEmpty()) {
            val own = f.sure.filter { it.unit in q.units }.ifEmpty { return units(q.units) }
            val left = own.filter { !it.copied }
            val name = q.units.joinToString(" dan ")
            return if (left.isEmpty()) say("Sudah. Semua laporan $name ${doneWord(own)}.", units = q.units)
            else say(if (left.size == own.size) "Belum, ini laporan $name yang belum disalin:" else "Baru sebagian. Yang belum disalin:", left.map(::line), listOf("Salin laporan ${q.units.first()}"), units = q.units)
        }
        val range = q.range ?: ChatRange.ALL
        // "apakah semua laporan sudah disalin": yang ditanyakan masih adakah yang belum.
        val whole = q.text.has("semua") && q.text.has("sudah")
        if (whole) f.sure.filter(range::has).filter { !it.copied }.let { left ->
            return if (left.isEmpty()) say("Sudah. Semua laporan ${doneWord(f.sure.filter(range::has))}.", chips = listOf("Rekap shift ini"))
            else say("Belum. Masih ada ${left.size} laporan yang belum disalin" + (if (range.all) ":" else " (${range.label}):"), left.map(::line), listOf("Salin semua laporan"), range = range, units = left.mapNotNull { it.unit }.distinct())
        }
        val done = q.text.matches(Regex("\\bsudah\\b")) && !q.text.has("belum")
        val kind = q.category?.let { it.label + " " }.orEmpty()
        val within = f.sure.filter(range::has).filter { q.category == null || it.category == q.category }
        val list = within.filter { it.copied == done }
        if (list.isEmpty()) return say(
            if (within.isEmpty() && q.category != null) "Tidak ada laporan $kind(${range.label})." else if (done) "Belum ada laporan ${kind}yang disalin (${range.label})." else "Tidak ada. Semua laporan $kind${doneWord(within)}.",
            chips = listOf("Rekap shift ini")
        )
        return say("${list.size} laporan $kind" + (if (done) doneWord(list) else "belum disalin") + (if (range.all) ":" else " (${range.label}):"), list.map(::line), if (done) emptyList() else listOf("Salin semua laporan", "Laporan yang belum lengkap"), range = range)
    }

    // ------------------------------------------------------------------ yang paling sering

    fun topUnits(): ChatReply {
        val range = q.range ?: ChatRange.ALL
        val list = breakdowns.filter { f.touching(it, range) && (q.words.isEmpty() || it.events.any { r -> matches(r, category = false) }) }.groupBy { it.unit }.entries.sortedWith(compareByDescending<Map.Entry<String, List<BdEpisode>>> { it.value.size }.thenByDescending { it.value.first().last.sentAt })
        if (list.isEmpty()) return empty(range, "unit BD" + (if (asked.isEmpty()) "" else " $asked"))
        val top = list.first()
        val repeat = list.filter { it.value.size > 1 }
        if (repeat.isEmpty()) return say("Belum ada unit yang BD lebih dari sekali (${range.label}). ${list.size} unit masing-masing sekali BD.", chips = listOf("Kerusakan yang paling sering", "Unit yang paling lama BD"), after = since(range), range = range)
        return say(
            "${top.key} paling sering BD, ${top.value.size} kali (${range.label})." + (if (repeat.size > 1) " Yang lebih dari sekali:" else ""),
            repeat.map { (u, e) -> ChatLine(u, "${e.size} kali · " + e.mapNotNull { it.problem }.distinct().take(3).joinToString("; ") { lower(it) }.ifEmpty { "problem tidak tertulis" }, null, e.first().item) },
            listOf("Riwayat ${top.key}", "Kerusakan yang paling sering"), after = since(range), range = range
        )
    }

    /** Kejadian BD dikelompokkan menurut komponen yang disebut di problemnya. */
    private fun problems(range: ChatRange): List<Map.Entry<String, List<BdEpisode>>> = breakdowns.filter { f.touching(it, range) }.mapNotNull { e -> componentOf(e)?.let { it to e } }.groupBy({ it.first }, { it.second }).entries.sortedByDescending { it.value.size }

    private fun componentOf(e: BdEpisode): String? {
        val text = e.problem ?: e.action ?: return null
        val parts = BdTokens.split(BdText.of(text)).filter { it.isWord && BdLexicon.Group.KOMPONEN in it.groups }.map { it.key }
        return (parts.firstOrNull { it !in GENERIC } ?: parts.firstOrNull())?.let { SHOWN[it] ?: it }
    }

    fun topProblems(): ChatReply {
        val range = q.range ?: ChatRange.ALL
        val list = problems(range)
        val total = breakdowns.count { f.touching(it, range) }
        if (list.isEmpty()) return if (total == 0) empty(range, "unit BD") else say("Dari $total kejadian BD (${range.label}), problemnya tidak ada yang menyebut komponennya.", range = range)
        val named = list.sumOf { it.value.size }
        val top = list.first()
        return say(
            if (top.value.size == 1) "Belum ada kerusakan yang berulang (${range.label}). Yang tercatat:" else "Yang paling sering bermasalah ${top.key}, ${top.value.size} dari $total kejadian BD (${range.label}).",
            list.take(12).map { (k, e) -> ChatLine(k, "${e.size} kali · ${e.map { it.unit }.distinct().take(5).joinToString(", ")}" + (if (e.map { it.unit }.distinct().size > 5) ", …" else ""), plate = false) },
            listOf("Laporan masalah ${top.key}", "Unit yang paling sering BD"), after = listOfNotNull(if (named < total) "${total - named} kejadian lain tidak menyebut komponennya." else null, since(range)).joinToString(" ").ifEmpty { null }, range = range, units = emptyList()
        )
    }

    fun topPlaces(): ChatReply {
        val range = q.range ?: ChatRange.ALL
        val all = breakdowns.filter { f.touching(it, range) }
        val list = all.filter { it.location != null }.groupBy { placeName(it.location!!) }.entries.sortedByDescending { it.value.size }
        if (list.isEmpty()) return if (all.isEmpty()) empty(range, "unit BD") else say("Tidak ada satu pun dari ${all.size} kejadian BD (${range.label}) yang menulis lokasinya.", range = range)
        val top = list.first()
        val written = list.sumOf { it.value.size }
        return say(
            "Paling banyak di ${top.key}, ${top.value.size} kejadian (${range.label}).", list.take(12).map { (k, e) -> ChatLine(k, "${e.size} kejadian · ${e.map { it.unit }.distinct().take(5).joinToString(", ")}", plate = false) },
            listOf("Unit yang paling sering BD"), after = if (written < all.size) "${all.size - written} kejadian lain tidak menulis lokasinya." else null, range = range, units = emptyList()
        )
    }

    private fun placeName(raw: String): String {
        val clean = raw.replace('\n', ' ').trim()
        f.knowledge?.place(clean)?.let { return it.name }
        return BdTokens.split(BdText.of(clean)).filter { it.isWord || it.kind == com.messagevault.app.core.bd.BdTokenKind.NUMBER }.joinToString(" ") { if (it.isWord) it.key else it.text }.ifEmpty { clean.lowercase(Locale.ROOT) }
    }

    fun topPeople(): ChatReply {
        val range = q.range ?: ChatRange.ALL
        val senders = q.text.has("kirim", "lapor", "melapor") || Regex("\\b(?:lapor|melapor|kirim|mengirim)\\b").containsMatchIn(q.text.original.lowercase(Locale.ROOT)) || q.text.matches(Regex("(kirim|sering|banyak) laporan")) || REPORTER.containsMatchIn(q.text.original.lowercase(Locale.ROOT))
        if (senders && q.text.has("lengkap") && q.text.has("tidak", "kurang", "belum")) {
            val short = f.sure.filter(range::has).filter { f.lacking(it).isNotEmpty() }.groupBy { it.sender }.entries.sortedByDescending { it.value.size }
            if (short.isEmpty()) return say("Tidak ada. Semua laporan (${range.label}) sudah lengkap.", range = range)
            return say(
                "Yang laporannya paling sering tidak lengkap ${short.first().key}, ${short.first().value.size} laporan (${range.label}).",
                short.map { (n, v) -> ChatLine(n, "${v.size} laporan · kurang ${v.flatMap(f::lacking).groupingBy { it.label.lowercase(Locale.ROOT) }.eachCount().entries.sortedByDescending { it.value }.take(3).joinToString(", ") { it.key }}", plate = false) },
                listOf("Buatkan pesan minta laporan dilengkapi"), range = range, units = emptyList()
            )
        }
        val counts = LinkedHashMap<String, LinkedHashSet<String>>()
        if (senders) for (r in f.sure.filter(range::has)) counts.getOrPut(r.sender) { LinkedHashSet() } += r.itemId.toString()
        else for (e in f.episodes.filter { f.touching(it, range) }) for (r in e.events) for (n in f.mechanics(r)) counts.getOrPut(personName(n)) { LinkedHashSet() } += "${e.unit}|${e.startedAt}"
        if (!senders) for (r in f.sure.filter(range::has).filter { it.job.isScheduled }) for (n in f.mechanics(r)) counts.getOrPut(personName(n)) { LinkedHashSet() } += "${r.unit}|${r.itemId}"
        val list = counts.entries.sortedByDescending { it.value.size }
        if (list.isEmpty()) return say(if (f.sure.none(range::has)) "Tidak ada laporan untuk ${range.label}." else "Nama mekanik tidak tertulis di laporan ${range.label}.", range = range)
        val top = list.first()
        val unit = if (senders) "laporan" else "pekerjaan"
        return say(
            when {
                q.text.has("berapa", "jumlah") && !q.text.has("banyak", "sering") -> if (senders) "${list.size} orang mengirim laporan" else "${list.size} mekanik tertulis di laporan"
                senders -> "Yang paling banyak mengirim laporan ${top.key}, ${top.value.size} laporan"
                else -> "Yang paling banyak tertulis sebagai mekanik ${top.key}, ${top.value.size} pekerjaan"
            } + " (${range.label}).",
            list.take(24).map { (n, v) -> ChatLine(n, if (senders) "${v.size} $unit" else "${v.size} $unit · ${v.map { it.substringBefore('|') }.filter { it != "null" }.distinct().take(5).joinToString(", ")}", plate = false) },
            if (senders) emptyList() else listOf("${top.key.substringBefore(' ')} mengerjakan apa saja?"), after = if (senders) null else "Hitungannya dari nama yang tertulis di laporan, jadi yang tidak ditulis tidak terhitung.", range = range, units = emptyList()
        )
    }

    private fun personName(typed: String): String = f.knowledge?.name(typed)?.takeIf { it.sure }?.person?.name?.let(BdNames::title) ?: BdNames.title(typed)

    fun person(): ChatReply? {
        val typed = q.person ?: return null
        val k = f.knowledge?.name(typed)
        val people = k?.let { listOfNotNull(it.person) + it.options }.orEmpty().distinct()
        val who = when {
            people.size == 1 -> people.first().let { "${BdNames.title(it.name)}: ${it.job}, ${it.place}" + (if (it.mechanic) "." else " (bukan mekanik).") }
            people.size > 1 -> "Ada ${people.size} orang yang cocok: " + people.take(5).joinToString("; ") { "${BdNames.title(it.name)} (${it.place})" } + "."
            else -> null
        }
        val range = q.range ?: ChatRange.ALL
        val words = typed.split(' ')
        fun mine(r: BdRecord) = f.mechanics(r).any { n -> words.all { w -> n.lowercase(Locale.ROOT).split(' ').any { it.startsWith(w) } } }
        val done = f.sure.filter(range::has).filter(::mine)
        val sent = f.sure.filter(range::has).filter { r -> words.all { w -> r.sender.lowercase(Locale.ROOT).contains(w) } }
        val name = BdNames.title(typed)
        val work = when {
            done.isNotEmpty() -> "$name tertulis mengerjakan ${done.mapNotNull { it.unit }.distinct().size} unit (${range.label}):"
            sent.isNotEmpty() -> "$name tidak tertulis sebagai mekanik (${range.label}), tetapi mengirim ${sent.size} laporan:"
            else -> {
                val ever = f.sure.count(::mine)
                (if (range === ChatRange.ALL) "$name tidak tertulis di laporan yang tersimpan." else "$name tidak tertulis di laporan ${range.label}.") + if (ever > 0) " Di semua laporan yang tersimpan ada $ever." else ""
            }
        }
        if (who == null && done.isEmpty() && sent.isEmpty() && f.sure.none(::mine)) return null
        return say(listOfNotNull(who, work).joinToString(" "), (done.ifEmpty { sent }).map(::line), listOf("Mekanik yang paling banyak mengerjakan"), range = range)
    }

    // ------------------------------------------------------------------ lama dan perbandingan

    fun average(): ChatReply {
        val range = q.range ?: ChatRange.ALL
        val closed = breakdowns.filter { !it.open && f.touching(it, range) }
        val written = closed.filter { it.startWritten && it.endWritten && it.duration(now) > 0 }
        if (q.text.has("jumlah") || q.text.matches(Regex("downtime|semua jam"))) {
            val list = breakdowns.filter { f.touching(it, range) }
            if (list.isEmpty()) return empty(range, "unit BD")
            val loose = list.count { !it.startWritten || (!it.open && !it.endWritten) }
            return say(
                "Total waktu berhenti ${span(list.sumOf { it.duration(now) })} dari ${list.size} kejadian BD (${range.label})." + (if (list.any { it.open }) " Yang belum RFU dihitung sampai sekarang." else ""), chips = listOf("Unit yang paling lama BD"),
                after = if (loose > 0) "$loose kejadian jamnya tidak lengkap, jadi dihitung dari jam kirim." else null, range = range
            )
        }
        if (written.isEmpty()) return say("Belum bisa dihitung untuk ${range.label}: tidak ada BD yang jam mulai dan jam selesainya sama-sama tertulis.", chips = listOf("Laporan yang belum lengkap"), range = range)
        val durations = written.map { it.duration(now) }.sorted()
        val fast = written.minBy { it.duration(now) }
        val slow = written.maxBy { it.duration(now) }
        return say(
            "Rata-rata ${span(durations.sum() / durations.size)} dari ${written.size} BD yang jam mulai dan selesainya tertulis (${range.label})." + (if (written.size > 1) " Tercepat ${fast.unit} ${span(fast.duration(now))}, terlama ${slow.unit} ${span(slow.duration(now))}." else ""),
            chips = listOf("Unit yang paling lama BD", "Kerusakan yang paling sering"), after = if (closed.size > written.size) "${closed.size - written.size} BD lain tidak ikut karena jamnya tidak lengkap." else null, range = range, units = listOf(fast.unit, slow.unit)
        )
    }

    fun compare(): ChatReply {
        if (q.text.matches(Regex("(hari|tanggal) (apa|berapa|mana)")) || q.text.has("tren", "grafik", "trend")) return byDay()
        val both = q.text.spelled.let { Regex("shift (?:1|satu|siang|pagi)").containsMatchIn(it) && Regex("shift (?:2|dua|malam)").containsMatchIn(it) }
        if (both) return shifts()
        val a = q.ranges.getOrNull(0)?.takeIf { q.ranges.size > 1 || it.label != "kemarin" } ?: ChatTime.find(ChatWords.read("hari ini"), now, zone).first!!
        val b = q.ranges.getOrNull(1) ?: (if (q.ranges.size == 1 && a.label != q.ranges[0].label) q.ranges[0] else a.before()) ?: return byDay()
        val x = f.sure.filter(a::has)
        val y = f.sure.filter(b::has)
        if (x.isEmpty() && y.isEmpty()) return empty(a)
        fun bd(r: ChatRange) = breakdowns.count { f.touching(it, r) }
        val (p, s) = bd(a) to bd(b)
        val move = when {
            p > s -> "naik ${p - s}"
            p < s -> "turun ${s - p}"
            else -> "sama"
        }
        val lines = BdCategory.entries.mapNotNull { c -> (x.count { it.category == c } to y.count { it.category == c }).takeIf { it.first + it.second > 0 }?.let { (n, o) -> ChatLine(c.label, "$n, sebelumnya $o", plate = false) } }
        val running = a.to != null && a.to >= zone.shiftOf(now).first
        return say(
            "BD ${a.label} $p kejadian, ${b.label} $s: $move.", lines, listOf("Hari apa yang paling banyak BD?", "Kerusakan yang paling sering"),
            after = listOfNotNull(if (running) "${a.label.replaceFirstChar { it.uppercase() }} belum selesai, jadi angkanya masih bisa bertambah." else null, since(b)).joinToString(" ").ifEmpty { null }, range = a, units = emptyList()
        )
    }

    private fun shifts(): ChatReply {
        val range = q.ranges.firstOrNull { it.shift == null } ?: ChatRange.ALL
        val list = breakdowns.filter { f.touching(it, range) }
        if (list.isEmpty()) return empty(range, "unit BD")
        val day = list.count { it.events.first().shift == BdShift.DAY }
        val night = list.size - day
        return say(
            when {
                day > night -> "Shift 1 lebih banyak: $day kejadian BD, shift 2 $night (${range.label})."
                night > day -> "Shift 2 lebih banyak: $night kejadian BD, shift 1 $day (${range.label})."
                else -> "Sama banyak, masing-masing $day kejadian BD (${range.label})."
            }, chips = listOf("Rekap shift ini", "Rekap shift sebelumnya"), range = range, units = emptyList()
        )
    }

    private fun byDay(): ChatReply {
        val range = q.range ?: ChatRange.ALL
        val list = breakdowns.filter { f.touching(it, range) }.groupBy { it.events.first().shiftDate }.entries.sortedByDescending { it.value.size }
        if (list.isEmpty()) return empty(range, "unit BD")
        val top = list.first()
        return say(
            "Paling banyak ${BdReader.dateText(top.key)}, ${top.value.size} kejadian BD.", list.sortedByDescending { it.key }.take(14).map { (d, e) -> ChatLine(ChatTime.date(d), "${e.size} kejadian BD", plate = false) },
            listOf("Kerusakan yang paling sering"), after = since(range), range = range, units = emptyList()
        )
    }

    // ------------------------------------------------------------------ komponen dan alasan

    fun component(components: BdComponents): ChatReply? {
        val unit = q.units.firstOrNull() ?: m.units.singleOrNull()?.takeIf { q.words.isEmpty() }
        val record = unit?.let { u -> f.sure.firstOrNull { it.unit == u && (it.problem != null || it.action != null) } }
        val typed = q.text.tokens.filter { it.isWord }.map { it.text }.filter { ChatWords.canonical(it) !in COMPONENT_WORDS }.joinToString(" ").trim()
        if (unit != null && record == null && typed.length < 3) return say("Belum ada laporan $unit yang problemnya tertulis. Tulis problemnya, misalnya \"komponen untuk rem blong\".", units = listOf(unit))
        val problem = record?.problem ?: typed
        if (record == null && problem.length < 3) return say("Problemnya apa? Tulis misalnya \"komponen untuk rem blong\".", chips = listOf("Komponen untuk rem blong?"))
        val a = components.advise(problem, record?.action, unit?.substringBeforeLast('-'), record?.job ?: BdJob.BREAKDOWN, record?.waiting) ?: return null
        val lines = listOfNotNull(
            ChatLine("Major", a.major, plate = false), ChatLine("Sub", a.sub, plate = false), ChatLine("Reason", a.reason, plate = false), a.code?.let { ChatLine("Code", "${it.code} (${it.label})", plate = false) }
        )
        return say(
            "Untuk ${unit?.let { "$it, " } ?: ""}${lower(problem ?: record?.action ?: "")}, saran saya:", lines, listOfNotNull(unit?.let { "$it kenapa?" }),
            after = "Yakin ${a.confidence.label.lowercase(Locale.ROOT)}. " + a.why.joinToString(" ") + (a.options.takeIf { it.isNotEmpty() && !a.ready }?.joinToString(", ", prefix = " Kemungkinan lain: ", postfix = ".") { it.major } ?: ""), units = listOfNotNull(unit)
        )
    }

    fun reasons(): ChatReply {
        val unit = q.units.firstOrNull()
        fun mentions(t: String) = unit != null && BdTokens.split(BdText.of(t), f.prefixes).any { BdFilter.unitCodeOf(it.text, f.prefixes) == unit }
        if (unit != null) {
            val dropped = f.filtered.filter { mentions(it.text) }.sortedByDescending { it.sentAt }
            if (dropped.isNotEmpty()) {
                val d = dropped.first()
                return say(
                    "Pesan $unit ini saya saring karena ${reason(d)}: \"${d.text.replace('\n', ' ').take(120)}\" (${d.sender}, ${clock(d.sentAt)} ${day(d.sentAt)}).", chips = listOf("Yang tadi itu laporan", "Apa saja yang disaring?"), units = listOf(unit)
                ).let { it.copy(memory = it.memory.about(d.text)) }
            }
            val r = f.all.firstOrNull { it.unit == unit } ?: return say("Tidak ada pesan tentang $unit dalam tiga hari terakhir, baik yang masuk maupun yang disaring.", chips = listOf("Kenapa laporan tidak masuk?"))
            return say("$unit ada di Cek laporan, dari pesan ${r.sender} ${clock(r.sentAt)} ${day(r.sentAt)}: \"${r.text.replace('\n', ' ').take(120)}\". Ketuk untuk melihat alasannya.", listOf(line(r)), units = listOf(unit))
        }
        val list = f.filtered.filter { d -> q.range == null || q.range!!.all || BdFilter.currentShift(d.sentAt, zone).let { (date, shift) -> (q.range!!.from == null || date >= q.range!!.from) && (q.range!!.to == null || date <= q.range!!.to) && (q.range!!.shift == null || shift == q.range!!.shift) } }
        val how = "Saya melihat maksud kalimatnya, bukan kode unitnya: ada kerusakan, pekerjaan mekanik, atau status seperti BD, continue, dan RFU. Info muatan, ritase, coaching, permintaan, dan obrolan saya saring. Yang meragukan saya tanyakan."
        if (list.isEmpty()) return say("$how Dalam tiga hari terakhir belum ada pesan yang disaring.", chips = listOf("Bagaimana cara mengajari kamu?"))
        val kinds = list.groupingBy { it.kind }.eachCount().entries.sortedByDescending { it.value }.take(4).joinToString(", ") { "${it.value} ${it.key}" }
        return say(
            (if (q.text.has("saring", "buang")) "" else "$how ") + "Yang disaring ${q.range?.takeIf { !it.all }?.label ?: "tiga hari terakhir"} ada ${list.size} pesan: $kinds.",
            list.sortedByDescending { it.sentAt }.take(24).map { ChatLine(clock(it.sentAt), it.text.replace('\n', ' ').take(110) + " · ${it.sender}", null, it.itemId, plate = false) }, listOf("Bagaimana cara mengajari kamu?"), units = emptyList()
        )
    }

    private fun reason(d: ChatFiltered): String = d.reasons.firstOrNull { it.isNotBlank() }?.trim('.', ' ')?.let(::lower) ?: "isinya ${d.kind}"

    companion object {
        /** "siapa yang paling rajin lapor": pengirim laporannya, bukan mekaniknya. */
        private val REPORTER = Regex("\\b(?:rajin|aktif|sering|banyak|malas|jarang|paling) (?:me)?lapor(?:kan)?\\b|\\bpelapor\\b")

        private val SENDER = Regex("\\b(?:pelapor|pengirim)", RegexOption.IGNORE_CASE)
        const val PAGE = 8
        private const val DAY = 24 * 3_600_000L

        /** Bagian yang sering ikut disebut tetapi bukan yang dimaksud: "oli transmisi bocor" = transmisi. */
        private val GENERIC = setOf("kampas", "oli", "baut", "kabel", "selang", "seal", "sensor", "tutup", "klem", "pin", "ring", "gasket", "filter", "oring", "nipple", "relay", "fuse", "soket", "part", "pipa", "piping", "tangki", "tekanan", "line", "center", "component", "bearing", "panel", "monitor", "motor", "pedal", "box")
        private val SHOWN = mapOf("selang" to "hose", "mesin" to "engine", "oli" to "oli", "aki" to "aki", "setir" to "steering", "per" to "per (spring)")
        private val COMPONENT_WORDS = setOf(
            "komponen", "major", "sub", "reason", "kode", "code", "desc", "bd", "apa", "untuk", "dari", "saran", "rekomendasi", "input", "masuk", "kemana", "ke", "mana", "yang", "kalau", "bila", "jika", "problem", "laporan", "unit", "itu", "cocok", "tepat", "benar", "sih", "iya", "saya", "mau", "tanya", "tolong", "dong", "pak",
            "isi", "sheet", "sebagai", "pakai", "biasa", "biasanya", "di", "log", "dan", "nya", "bagaimana", "beri", "tahu", "halo", "asisten", "coba", "buat"
        )
        private val DOWN = Regex("\\b(?:bd|breakdown|rusak|berhenti|down|perbaikan|continue|stop)\\b")
        private val HOW_TO = Regex("^(?:kalau|kalo|jika|bila|misal|misalnya|seandainya)\\b|\\b(?:harus|gimana|bagaimana|kenapa|mengapa|sebaiknya|apa itu|artinya|maksudnya|boleh|cara|aturan|aturannya)\\b")
        private val NUMBERS = mapOf("se" to 1, "satu" to 1, "dua" to 2, "tiga" to 3, "empat" to 4, "lima" to 5, "enam" to 6)
        private val TIMES = Regex("\\b(\\d{1,2}|dua|tiga|empat|lima) ?(?:x|kali)\\b")
        private val AGAIN = Regex("\\blebih dari (?:sekali|satu kali|1 ?(?:x|kali))\\b")
        private val LIMIT = Regex("(di ?atas|lebih dari|melebihi|melewati|lewat dari|lewat|lebih|>=?|kurang dari|di ?bawah|<=?) ?(\\d{1,3}|se|satu|dua|tiga|empat|lima|enam|setengah) ?(jam|menit|hari)\\b")
        private val BETWEEN = Regex("\\b(?:jam|pukul) ?(\\d{1,2})(?:[.:](\\d{2}))? ?(?:sampai|sampe|smpai|s/?d|hingga|ke|-|–) ?(?:jam |pukul )?(\\d{1,2})(?:[.:](\\d{2}))?\\b")
        private val ORDERED = Regex("^(?:tolong |coba |bisa |mohon |bantu |bantu saya |minta )*(?:buat|buatkan|buatin|bikin|bikinkan|susun|susunkan|siapkan|tulis|tuliskan)\\b")
        private val INCOMPLETE = listOf(
            listOf("jam", "mulai", "selesai", "waktu") to setOf("MULAI", "SELESAI"), listOf("mekanik", "mp", "nama") to setOf("MEKANIK"), listOf("lokasi", "dimana") to setOf("LOKASI"), listOf("hm", "km") to setOf("HM"),
            listOf("problem") to setOf("PROBLEM"), listOf("unit") to setOf("UNIT"), listOf("tindakan") to setOf("TINDAKAN")
        )
    }
}
