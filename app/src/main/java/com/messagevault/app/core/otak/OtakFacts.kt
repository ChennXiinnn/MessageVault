package com.messagevault.app.core.otak

import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.chat.ChatFacts
import com.messagevault.app.core.chat.ChatTime
import java.time.Instant
import java.util.Locale

/** Isi laporan yang diperlihatkan ke model bahasa: ringkas, dengan kalimat biasa, dan tidak lebih dari yang tertulis. */
object OtakFacts {
    private const val OPEN = 12
    private const val CLOSED = 8

    /** Satu baris: hari, jam, dan keadaan shift. Cukup untuk obrolan biasa. */
    fun short(f: ChatFacts): String {
        val t = Instant.ofEpochMilli(f.now).atZone(f.zone)
        val end = if (t.hour in 7..18) t.toLocalDate().atTime(19, 0) else if (t.hour >= 19) t.toLocalDate().plusDays(1).atTime(7, 0) else t.toLocalDate().atTime(7, 0)
        val left = java.time.Duration.between(t.toLocalDateTime(), end).toMillis()
        val open = f.open.size
        return "Sekarang ${com.messagevault.app.core.bd.BdReader.dateText(t.toLocalDate())} jam ${BdStory.clock(f.now, f.zone)}, shift ${if (t.hour in 7..18) 1 else 2}, tinggal ${span(left)}. " +
            (if (f.all.isEmpty()) "Belum ada laporan yang tersimpan." else if (open == 0) "Tidak ada unit yang tercatat BD." else "$open unit belum RFU.") + (f.me.name?.let { " Nama pengguna: $it." } ?: "")
    }

    /** Keadaan unit selengkapnya, ditambah laporan unit yang disebut di pesannya ([units]). */
    fun full(f: ChatFacts, units: List<String> = emptyList()): String {
        if (f.all.isEmpty()) return short(f)
        val now = ChatTime.shiftNow(f.now, f.zone)
        val here = f.sure.filter(now::has)
        val out = StringBuilder(short(f))
        out.append("\nShift ini ada ${here.size} laporan" + here.groupingBy { it.category.label }.eachCount().entries.joinToString(", ", ": ") { "${it.value} ${it.key}" }.takeIf { here.isNotEmpty() }.orEmpty() + ".")
        val open = f.open
        if (open.isNotEmpty()) out.append("\nBelum RFU (${open.size} unit):").append(open.take(OPEN).joinToString("") { "\n" + line(it, f) })
        val closed = f.episodes.filter { !it.open && f.touching(it, now) }.distinctBy { it.unit }.filter { e -> open.none { it.unit == e.unit } }
        if (closed.isNotEmpty()) out.append("\nSudah RFU shift ini (${closed.size} unit):").append(closed.take(CLOSED).joinToString("") { "\n" + line(it, f) })
        val shown = (open.take(OPEN) + closed.take(CLOSED)).map { it.unit }.toSet()
        for (u in units.distinct().take(4)) {
            val own = f.sure.filter { it.unit == u }
            if (own.isEmpty()) out.append("\n${name(u)}: tidak ada laporannya.")
            else if (u !in shown) out.append("\n" + (f.episodes.firstOrNull { it.unit == u }?.let { line(it, f) } ?: "${name(u)}, terakhir ${own.first().category.label} jam ${BdStory.clock(own.first().sentAt, f.zone)} ${day(own.first().sentAt, f)}."))
        }
        val often = f.episodes.groupBy { it.unit }.filter { it.value.size > 1 }.entries.sortedByDescending { it.value.size }.take(3)
        if (often.isNotEmpty()) out.append("\nPaling sering BD: " + often.joinToString(", ") { "${name(it.key)} ${it.value.size} kali" } + ".")
        val waiting = f.sure.count { !it.copied }
        if (waiting > 0) out.append("\nBelum disalin $waiting laporan.")
        return out.toString()
    }

    private fun line(e: BdEpisode, f: ChatFacts): String {
        val last = e.last
        val parts = ArrayList<String>()
        if (e.open) parts += "${if (e.status == BdStatus.CONTINUE) "Continue" else "BD"} sejak ${BdStory.clock(e.startedAt, f.zone)} ${day(e.startedAt, f)} (${span(e.duration(f.now))})"
        else parts += "RFU jam ${BdStory.clock(e.endedAt!!, f.zone)} ${day(e.endedAt, f)}, BD ${span(e.duration(f.now))}"
        parts += e.problem?.let(::low) ?: "problem belum tertulis"
        e.action?.let { parts += "tindakan ${low(it)}" }
        if (e.open) e.waiting?.let { parts += "menunggu ${low(it)}" }
        parts += e.mechanic?.let { "mekanik ${it.replace('\n', ' ')}" } ?: "mekanik belum tertulis"
        e.events.asReversed().firstNotNullOfOrNull(BdRecord::location)?.let { parts += "di ${it.replace('\n', ' ')}" }
        last.hm?.let { parts += "HM $it" }
        return "${name(e.unit)}, ${parts.joinToString(", ")}."
    }

    private fun name(unit: String) = unit.replace('-', ' ')
    private fun low(s: String) = s.replace('\n', ' ').trim().replaceFirstChar { if (s.length > 1 && s[1].isUpperCase()) it else it.lowercaseChar() }

    private fun day(ms: Long, f: ChatFacts): String {
        val today = Instant.ofEpochMilli(f.now).atZone(f.zone).toLocalDate()
        return when (val d = Instant.ofEpochMilli(ms).atZone(f.zone).toLocalDate()) {
            today -> "hari ini"
            today.minusDays(1) -> "kemarin"
            else -> ChatTime.date(d)
        }
    }

    /** "5 jam 55 menit". */
    internal fun span(ms: Long): String {
        val minutes = ms / 60_000
        val days = minutes / 1440
        val hours = minutes / 60 % 24
        val rest = minutes % 60
        return listOfNotNull("$days hari".takeIf { days > 0 }, "$hours jam".takeIf { hours > 0 }, "$rest menit".takeIf { rest > 0 && days == 0L || minutes == 0L }).joinToString(" ").lowercase(Locale.ROOT)
    }
}
