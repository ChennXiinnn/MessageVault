package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.EarlyFinding
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.FindingPlace
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.Trust
import com.messagevault.app.core.sheet.WatchText
import java.time.Instant
import java.time.ZoneId

/**
 * Pertanyaan tentang Google Sheet Base Control dan hasil Cek laporan: "apa yang belum diinput?", "DT 901 sudah di-Ready-kan di sheet belum?", "DT 901 ini pendingan
 * tadi malam bukan?", "temuan awal apa saja?". Dijawab dari hasil yang sama dengan halamannya (chat grup, laporan, dan sheet yang saling dicocokkan),
 * tidak pernah dikira-kira.
 */
class ChatSheet internal constructor(private val f: ChatFacts, typed: String, private val q: ChatQuery, private val m: ChatMemory) {
    private val lower = typed.lowercase().replace('-', ' ')

    fun answer(): ChatReply? {
        val sheet = SHEET.containsMatchIn(lower)
        // "menu cek sheet di mana?": yang dicari letaknya, bukan hasil ceknya.
        if (MENU.containsMatchIn(lower)) return null
        val waiting = q.units.isEmpty() && EARLY.containsMatchIn(lower)
        val kinds = when {
            waiting -> null
            WRONG.containsMatchIn(lower) -> setOf(FindingKind.WRONG_READY, FindingKind.MAYBE_READY)
            NOT_ENTERED.containsMatchIn(lower) -> setOf(FindingKind.NOT_ENTERED)
            NOT_READY.containsMatchIn(lower) && sheet -> setOf(FindingKind.NOT_READY)
            MISFIT.containsMatchIn(lower) -> setOf(FindingKind.MISFIT)
            EMPTY.containsMatchIn(lower) && sheet -> setOf(FindingKind.EMPTY)
            CARRY.containsMatchIn(lower) -> setOf(FindingKind.CARRY, FindingKind.NOT_CARRIED)
            ENTERED.containsMatchIn(lower) && q.units.isNotEmpty() -> null
            q.units.isNotEmpty() && EARLY.containsMatchIn(lower) -> null
            // Menyebut sheet untuk hal lain ("salin ke sheet"): bukan pertanyaan tentang hasil ceknya.
            sheet && (CHECK.containsMatchIn(lower) || q.units.isNotEmpty() && lower.split(' ').size <= 9) -> null
            else -> return null
        }
        val check = f.sheet ?: return ChatReply(
            "Saya belum bisa melihat Google Sheet Base Control. Ketuk Buka Cek sheet, di sana tertulis apa yang perlu disambungkan.", chips = listOf(LINK), memory = m
        )
        if (check.setup.readAt == 0L) return ChatReply("Google Sheet-nya belum pernah terbaca. ${check.setup.error.ifEmpty { "Jembatannya belum dipasang di website" }}.", chips = listOf(OPEN), memory = m)
        val read = "Sheet terakhir terbaca ${clock(check.setup.readAt)}."
        if (q.units.isNotEmpty()) return units(check, read)
        if (waiting) return early(check)
        val found = check.at(FindingPlace.WORK, FindingPlace.DECIDE).filter { kinds == null || it.kind in kinds || FindingKind.NOT_READY in kinds && it.notClosed }
        if (found.isEmpty()) return ChatReply(
            when (kinds) {
                null -> "Semua laporan sudah cocok dengan sheet." + if (check.early.isEmpty()) "" else " Masih ada ${check.early.size} temuan awal yang menunggu info."
                setOf(FindingKind.NOT_ENTERED) -> "Tidak ada yang belum diinput. Semua laporan sudah punya baris di sheet."
                setOf(FindingKind.NOT_READY) -> "Tidak ada. Semua unit yang sudah Ready di grup juga sudah RFU di sheet."
                setOf(FindingKind.EMPTY) -> "Tidak ada isian yang kosong di sheet."
                setOf(FindingKind.MISFIT) -> "Tidak ada komponen atau CODE yang janggal di sheet."
                setOf(FindingKind.CARRY, FindingKind.NOT_CARRIED) -> "Tidak ada pendingan yang perlu dibereskan: semua BD semalam sudah dibawa ke hari ini atau sudah RFU."
                else -> "Tidak ada yang salah di-Ready-kan."
            } + " $read", chips = listOf(OPEN), memory = m
        )
        val text = if (kinds == null) "Ada ${found.size} yang perlu dibereskan di sheet: " + FindingKind.entries.mapNotNull { k -> found.count { it.kind == k }.takeIf { it > 0 }?.let { "$it ${k.phrase}" } }.joinToString(", ") + "." +
            if (check.early.isEmpty()) "" else " Ada juga ${check.early.size} temuan awal yang menunggu info."
        else if (FindingKind.CARRY in kinds) "Ada ${found.size} pendingan yang perlu dilihat."
        else "Ada ${found.size} yang ${kinds.first().phrase}."
        return ChatReply("$text $read", lines = found.take(SHOWN).map(::line), chips = listOf(OPEN), memory = m.copy(rest = found.drop(SHOWN).map(::line)), after = if (found.size > SHOWN) "Masih ada ${found.size - SHOWN} lagi." else null)
    }

    private fun early(check: SheetCheck): ChatReply {
        val list = check.early
        if (check.watch == null) return ChatReply("Temuan awal baru ada di website versi baru. Pasang dulu versinya, nanti saya bisa membacanya.", chips = listOf(OPEN), memory = m)
        if (list.isEmpty()) return ChatReply("Tidak ada temuan awal yang sedang menunggu info.", chips = listOf(OPEN), memory = m)
        return ChatReply(
            "Ada ${list.size} temuan awal yang masih menunggu info, belum dihitung BD.",
            lines = list.take(SHOWN).map { e -> ChatLine(e.unit, listOf(e.title, e.problem, "sudah ${WatchText.waited(f.now - e.since)}", e.asked.takeIf { it.isNotEmpty() }?.let { "ditanyakan ke $it" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), null, plate = true) },
            chips = listOf(OPEN), memory = m
        )
    }

    private fun units(check: SheetCheck, read: String): ChatReply {
        val found = check.findings.filter { it.unit in q.units }
        val name = q.units.joinToString(" dan ")
        val still = check.still.filter { it.unit in q.units }
        val waits = check.early.filter { it.unit in q.units }
        val chips = listOf(if (q.units.size == 1 && (found.isNotEmpty() || waits.isNotEmpty())) "$OPEN ${q.units.first()}" else OPEN)
        val memory = m.copy(units = q.units)
        val marks = check.watch?.marks?.values.orEmpty().flatten().filter { it.unit in q.units && it.row > 0 }.distinctBy { it.no }
        val asked = CARRY.containsMatchIn(lower)
        return when {
            found.isNotEmpty() -> {
                val told = found.take(2).mapNotNull { tell(it) }
                ChatReply(
                    "$name di sheet: ${found.joinToString("; ") { said(it) }}." + told.joinToString("") { " $it" } + waits.joinToString("") { " ${told(it)}" } + " $read", lines = if (told.isEmpty()) found.take(SHOWN).map(::line) else emptyList(), chips = chips,
                    memory = memory
                )
            }
            waits.isNotEmpty() -> ChatReply(waits.joinToString(" ") { told(it) }, chips = chips, memory = memory)
            // Keadaan unitnya, sama dengan menu Cek laporan.
            !asked && q.units.all { check.units?.of(it)?.case != null } -> ChatReply(q.units.joinToString(" ") { u -> ChatBoard.tell(check.units!!.of(u)!!, check.units, f.now, f.zone) } + " $read", chips = listOf(if (q.units.size == 1) "$OPEN ${q.units.first()}" else OPEN), memory = memory)
            still.isNotEmpty() -> ChatReply("$name masih BD di sheet, baris ${still.joinToString(", ") { it.row.toString() }}: ${still.first().problem}.${if (asked) " Mulainya ${still.first().since.take(5)}, jadi memang pendingan." else ""} $read", chips = chips, memory = memory)
            marks.isNotEmpty() -> ChatReply(
                "$name sudah cocok: laporannya ada di sheet baris ${marks.joinToString(", ") { it.row.toString() }}, ${marks.joinToString(", ") { if (it.status == "RFU") "sudah RFU" else "masih ${it.status}" }}.${if (asked) " Tidak ada pendingan yang belum dibereskan." else ""} $read", chips = chips, memory = memory
            )
            f.sure.any { it.unit in q.units } -> ChatReply("$name tidak ada masalah di sheet: laporannya sudah cocok. $read", chips = chips, memory = memory)
            else -> ChatReply("Tidak ada catatan tentang $name, di laporan maupun di sheet. $read", chips = chips, memory = memory)
        }
    }

    private fun said(x: Finding): String = x.phrase + (x.row?.let { ", baris ${it.row}" } ?: "")

    /** Chat, laporan, dan sheet dalam satu kalimat. Null = website lama yang belum mengirim chat dan alasannya. */
    private fun tell(x: Finding): String? {
        val l = x.report
        val r = x.row
        val q = x.quotes.firstOrNull()
        val sure = if (x.trust == null || x.trust == Trust.HIGH) "" else " Ini belum pasti, jadi baca chat aslinya dulu."
        return when (x.kind) {
            FindingKind.WRONG_READY -> if (q == null || r == null) null else "Di sheet sudah RFU jam ${dots(r.stop)}, tetapi ${wrote(q)}.$sure"
            FindingKind.NOT_READY -> if (q == null || r == null) null else "${wrote(q).replaceFirstChar(Char::uppercase)}, sedangkan barisnya masih ${r.status}.$sure"
            FindingKind.CARRY -> {
                val news = l?.latest
                if (l != null && news != null) "Kemungkinan masih pendingan: BD-nya mulai ${l.date.take(5)} jam ${dots(l.start)}${if (l.place.isEmpty()) "" else " di ${l.place}"} (\"${l.problem}\") dan belum pernah Ready, lalu kabar terakhirnya ${clock(news.at)}" +
                    (if (news.place.isEmpty()) "" else " di ${news.place}") + (if (news.problem.isEmpty()) "" else " \"${news.problem}\"") + "." + (x.why.ask.firstOrNull()?.let { " $it." } ?: "") + sure
                else x.notes.firstOrNull()?.let { "$it.$sure" }
            }
            FindingKind.NOT_ENTERED -> if (l == null || x.trust == null) null else "Laporan \"${l.problem}\"${if (l.start.isEmpty()) "" else " mulai ${dots(l.start)}"}${q?.let { " dari ${it.sender} di ${it.group}" } ?: ""} belum punya baris." + (x.maybe?.let { " Mungkin sama dengan baris ${it.row}, \"${it.problem}\"." } ?: "") + sure
            else -> if (x.trust == null && x.quotes.isEmpty() && x.why.isEmpty) null else x.notes.joinToString(". ").ifEmpty { null }?.let { "$it." }
        }
    }

    private fun wrote(q: ChatQuote): String = "${q.sender.ifEmpty { "seseorang" }} di ${q.group.ifEmpty { "grup" }} jam ${clock(q.at)} menulis \"${q.text.replace('\n', ' ').trim().let { if (it.length > 90) it.take(88).trimEnd() + "…" else it }}\""

    private fun told(e: EarlyFinding): String = "${e.unit} ada di Temuan awal, belum dihitung BD: ${e.title.replaceFirstChar(Char::lowercase)} sejak ${clock(e.since)}, \"${e.problem}\"." + if (e.asked.isEmpty()) "" else " Sudah ditanyakan ke ${e.asked}."

    private fun line(x: Finding) = ChatLine(
        x.unit, listOf(x.kind.title, x.problem, x.row?.let { "baris ${it.row}" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), BdStatus.entries.firstOrNull { it.name == x.status }, plate = true
    )

    private fun clock(at: Long): String = clock(at, f.now, f.zone)

    private fun dots(t: String): String = t.replace(':', '.')

    companion object {
        /** Pertanyaannya mungkin tentang sheet, jadi hasil ceknya perlu yang terbaru. */
        fun about(typed: String): Boolean = typed.lowercase().replace('-', ' ').let { t -> listOf(SHEET, NOT_ENTERED, ENTERED, WRONG, CARRY, EARLY, MISFIT).any { it.containsMatchIn(t) } }

        /**
         * Jawaban tentang satu unit dari laporan grup ditambah keadaannya di sheet bila keduanya tidak cocok, supaya tidak perlu ditanyakan dua kali. Null =
         * tidak ada yang perlu disebut.
         */
        internal fun aside(unit: String, f: ChatFacts): String? {
            val check = f.sheet?.takeIf { it.setup.readAt > 0 } ?: return null
            check.early.firstOrNull { it.unit == unit }?.let { return "Di Cek laporan: temuan awal, ${it.title.replaceFirstChar(Char::lowercase)} sejak ${clock(it.since, f.now, f.zone)}." }
            val found = check.findings.filter { it.unit == unit && !it.waiting }.ifEmpty { return null }
            return "Di Cek laporan: " + found.take(2).joinToString("; ") { x -> x.phrase + (x.row?.let { ", baris ${it.row}" } ?: "") } + "."
        }

        private fun clock(at: Long, now: Long, zone: ZoneId): String {
            val t = Instant.ofEpochMilli(at).atZone(zone)
            val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return (if (t.toLocalDate() == day) "" else "%02d/%02d ".format(t.dayOfMonth, t.monthValue)) + "%02d.%02d".format(t.hour, t.minute)
        }

        internal const val OPEN = "Buka Cek laporan"

        /** HP ini belum tersambung ke website: halamannya berisi cara menyambungkannya. */
        internal const val LINK = "Buka Cek sheet"

        /** "Buka Cek laporan DT-903": langsung ke unit itu. */
        internal val OPEN_UNIT = Regex("buka (?:cek laporan|pantauan) ([a-z]+(?:-[a-z]+)*-\\d+)")
        private const val SHOWN = 6

        /** Termasuk tulisan yang sering keliru: "speedsheet", "spredsheet", "sprehed". */
        private val SHEET = Regex("\\b(g?sheets?|spr?e+a?d ?she+ts?|sprehe?a?d|spreadshet|speed ?sheets?|excel|exel|pantauan)\\b")
        private val MENU = Regex("\\b(menu|halaman)\\b.*\\b((di ?|ke ?)?mana|hilang|pindah)\\b|\\b(di ?|ke ?)?mana\\b.*\\b(menu|halaman)\\b|\\b(cek sheet|pantauan)\\b.*\\b(di ?mana|pindah|hilang)\\b")
        private const val NOT = "(belum|blm|blum|belom|tidak|tdk|gak|ga|nggak|enggak|kurang)"
        private val NOT_ENTERED = Regex("\\b$NOT (di ?|ter ?|ke ?)?(input|inputkan|entri|entry)\\b")
        private val NOT_READY = Regex("\\b$NOT (di ?|me ?)?ready ?(kan|in)?\\b|\\b$NOT (di ?)?rfu( ?kan)?\\b")
        private val WRONG = Regex("\\bsalah (me ?|di ?)?ready ?(kan|in)?\\b|\\bsalah (di ?)?rfu( ?kan)?\\b")
        private val EMPTY = Regex("\\bkosong\\b|\\b$NOT (di ?|ter ?)?(isi|tulis)\\b")
        private val ENTERED = Regex("\\b(sudah|sdh|udah|dah) (di ?|ter ?|ke ?)?(input|inputkan|entri|entry)\\b")
        private val MISFIT = Regex("\\bsalah (isi|pilih|input) (komponen|komponent|code|kode)\\b|\\b(komponen|komponent|code|kode)(nya)? (yang )?(salah|janggal|tidak cocok)\\b.*\\bsheet\\b")
        private val CARRY = Regex("\\b(pendingan|pendingannya|pending an)\\b|\\bpending (tadi malam|semalam|kemarin)\\b")
        private val EARLY = Regex("\\btemuan awal\\b|\\b(tunggu|menunggu|nunggu) (info|kabar|konfirmasi|jawaban) (dari )?(mekanik|mekaniknya|gl|gl nya|group leader)\\b")
        private val CHECK = Regex("\\b(cek|check|periksa|cocok|cocokkan|cocokan|sama|beda|bandingkan|sesuai|salah|perlu|apa|berapa|bagaimana|gimana|masalah)\\b")
    }
}
