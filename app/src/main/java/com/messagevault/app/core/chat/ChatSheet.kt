package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.Finding
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.SheetCheck
import java.time.Instant

/**
 * Pertanyaan tentang Google Sheet Base Control: "apa yang belum diinput?", "DT 901 sudah di-Ready-kan di sheet belum?". Dijawab dari hasil Cek sheet
 * yang sama dengan halamannya, tidak pernah dikira-kira.
 */
class ChatSheet internal constructor(private val f: ChatFacts, typed: String, private val q: ChatQuery, private val m: ChatMemory) {
    private val lower = typed.lowercase().replace('-', ' ')

    fun answer(): ChatReply? {
        val sheet = SHEET.containsMatchIn(lower)
        // "menu cek sheet di mana?": yang dicari letaknya, bukan hasil ceknya.
        if (sheet && MENU.containsMatchIn(lower)) return null
        val kinds = when {
            WRONG.containsMatchIn(lower) -> setOf(FindingKind.WRONG_READY, FindingKind.MAYBE_READY)
            NOT_ENTERED.containsMatchIn(lower) -> setOf(FindingKind.NOT_ENTERED)
            NOT_READY.containsMatchIn(lower) && sheet -> setOf(FindingKind.NOT_READY)
            EMPTY.containsMatchIn(lower) && sheet -> setOf(FindingKind.EMPTY)
            ENTERED.containsMatchIn(lower) && q.units.isNotEmpty() -> null
            // Menyebut sheet untuk hal lain ("salin ke sheet"): bukan pertanyaan tentang hasil ceknya.
            sheet && (CHECK.containsMatchIn(lower) || q.units.isNotEmpty() && lower.split(' ').size <= 9) -> null
            else -> return null
        }
        val check = f.sheet ?: return ChatReply(
            "Saya belum bisa melihat Google Sheet Base Control. Buka Cek sheet dulu, nanti di sana tertulis apa yang perlu disambungkan.", chips = listOf(OPEN), memory = m
        )
        if (check.setup.readAt == 0L) return ChatReply("Google Sheet-nya belum pernah terbaca. ${check.setup.error.ifEmpty { "Jembatannya belum dipasang di website" }}.", chips = listOf(OPEN), memory = m)
        val read = "Sheet terakhir terbaca ${clock(check.setup.readAt)}."
        if (q.units.isNotEmpty()) return units(check, read)
        val found = check.findings.filter { kinds == null || it.kind in kinds }
        if (found.isEmpty()) return ChatReply(
            when (kinds) {
                null -> "Semua laporan sudah cocok dengan sheet."
                setOf(FindingKind.NOT_ENTERED) -> "Tidak ada yang belum diinput. Semua laporan sudah punya baris di sheet."
                setOf(FindingKind.NOT_READY) -> "Tidak ada. Semua unit yang sudah Ready di grup juga sudah RFU di sheet."
                setOf(FindingKind.EMPTY) -> "Tidak ada isian yang kosong di sheet."
                else -> "Tidak ada yang salah di-Ready-kan."
            } + " $read", chips = listOf(OPEN), memory = m
        )
        val text = if (kinds == null) "Ada ${found.size} yang perlu dibereskan di sheet: " + FindingKind.entries.mapNotNull { k -> found.count { it.kind == k }.takeIf { it > 0 }?.let { "$it ${k.title.replaceFirstChar(Char::lowercase)}" } }.joinToString(", ") + "."
        else "Ada ${found.size} yang ${kinds.first().title.replaceFirstChar(Char::lowercase)}."
        return ChatReply("$text $read", lines = found.take(SHOWN).map(::line), chips = listOf(OPEN), memory = m.copy(rest = found.drop(SHOWN).map(::line)), after = if (found.size > SHOWN) "Masih ada ${found.size - SHOWN} lagi." else null)
    }

    private fun units(check: SheetCheck, read: String): ChatReply {
        val found = check.findings.filter { it.unit in q.units }
        val name = q.units.joinToString(" dan ")
        val still = check.still.filter { it.unit in q.units }
        return when {
            found.isNotEmpty() -> ChatReply("$name di sheet: ${found.joinToString("; ") { said(it) }}. $read", lines = found.take(SHOWN).map(::line), chips = listOf(OPEN), memory = m.copy(units = q.units))
            still.isNotEmpty() -> ChatReply("$name masih BD di sheet, baris ${still.joinToString(", ") { it.row.toString() }}: ${still.first().problem}. $read", chips = listOf(OPEN), memory = m.copy(units = q.units))
            f.sure.any { it.unit in q.units } -> ChatReply("$name tidak ada masalah di sheet: laporannya sudah cocok. $read", chips = listOf(OPEN), memory = m.copy(units = q.units))
            else -> ChatReply("Tidak ada catatan tentang $name, di laporan maupun di hasil cek sheet. $read", chips = listOf(OPEN), memory = m.copy(units = q.units))
        }
    }

    private fun said(x: Finding): String = x.kind.title.replaceFirstChar(Char::lowercase) + (x.row?.let { ", baris ${it.row}" } ?: "")

    private fun line(x: Finding) = ChatLine(
        x.unit, listOf(x.kind.title, x.problem, x.row?.let { "baris ${it.row}" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), BdStatus.entries.firstOrNull { it.name == x.status }, plate = true
    )

    private fun clock(at: Long): String = Instant.ofEpochMilli(at).atZone(f.zone).let { "%02d.%02d".format(it.hour, it.minute) }

    companion object {
        /** Pertanyaannya mungkin tentang sheet, jadi hasil ceknya perlu yang terbaru. */
        fun about(typed: String): Boolean = typed.lowercase().replace('-', ' ').let { t -> listOf(SHEET, NOT_ENTERED, ENTERED, WRONG).any { it.containsMatchIn(t) } }

        private const val OPEN = "Buka Cek sheet"
        private const val SHOWN = 6

        /** Termasuk tulisan yang sering keliru: "speedsheet", "spredsheet", "sprehed". */
        private val SHEET = Regex("\\b(g?sheets?|spr?e+a?d ?she+ts?|sprehe?a?d|spreadshet|speed ?sheets?|excel|exel)\\b")
        private val MENU = Regex("\\b(menu|halaman)\\b.*\\b((di ?|ke ?)?mana|hilang|pindah)\\b|\\b(di ?|ke ?)?mana\\b.*\\b(menu|halaman)\\b")
        private const val NOT = "(belum|blm|blum|belom|tidak|tdk|gak|ga|nggak|enggak|kurang)"
        private val NOT_ENTERED = Regex("\\b$NOT (di ?|ter ?|ke ?)?(input|inputkan|entri|entry)\\b")
        private val NOT_READY = Regex("\\b$NOT (di ?|me ?)?ready ?(kan|in)?\\b|\\b$NOT (di ?)?rfu( ?kan)?\\b")
        private val WRONG = Regex("\\bsalah (me ?|di ?)?ready ?(kan|in)?\\b|\\bsalah (di ?)?rfu( ?kan)?\\b")
        private val EMPTY = Regex("\\bkosong\\b|\\b$NOT (di ?|ter ?)?(isi|tulis)\\b")
        private val ENTERED = Regex("\\b(sudah|sdh|udah|dah) (di ?|ter ?|ke ?)?(input|inputkan|entri|entry)\\b")
        private val CHECK = Regex("\\b(cek|check|periksa|cocok|cocokkan|cocokan|sama|beda|bandingkan|sesuai|salah|perlu|apa|berapa|bagaimana|gimana|masalah)\\b")
    }
}
