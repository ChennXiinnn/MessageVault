package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json

/** Laporan yang belum dihitung BD, jadi memang belum ada di sheet. */
enum class NotYetDown(val key: String, val label: String) {
    EARLY("AWAL", "temuan awal"), ON_THE_WAY("MENUJU", "menuju workshop"), DONE("SELESAI", "selesai tanpa BD"), RUNNING("RUNNING", "masih running");

    companion object {
        fun of(key: String?): NotYetDown? = entries.firstOrNull { it.key == key }
    }
}

/** Satu laporan grup dan tempatnya di sheet. */
data class GroupReport(
    val no: String, val unit: String,
    /** BD, CONTINUE, atau RFU; kosong bila [notDown]. */
    val status: String, val notDown: NotYetDown?, val start: String, val stop: String,
    /** Dari laporannya; bila tidak ditulis, dari baris sheet-nya ([fromSheet]). */
    val problem: String, val fromSheet: Boolean, val place: String, val code: String, val major: String, val hm: String,
    /** 0 = belum ada di sheet. */
    val row: Int, val quote: ChatQuote,
    /** Pesan Ready-nya, bila berbeda dari pesan laporannya. */
    val ready: ChatQuote?, val messages: Int
) {
    val line: String
        get() = listOf(listOf(start, stop).filter { it.isNotEmpty() }.joinToString("–").replace(':', '.'), place, if (hm.isEmpty()) "" else "HM $hm", code, major).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Pesan yang dinyatakan bukan laporan, dan masih bisa dimasukkan lagi. */
data class DroppedMessage(val id: String, val version: Long, val quote: ChatQuote, val units: List<String>)

/** Semua laporan grup satu tanggal shift. Laporan tidak pernah dihapus dari sini, jadi tanggal lama tetap bisa dibaca. */
data class ReportDay(val date: String, val days: List<Pair<String, Int>>, val reports: List<GroupReport>, val dropped: List<DroppedMessage>) {
    companion object {
        /** Null = bukan jawaban semua laporan. */
        fun parse(text: String): ReportDay? {
            val o = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull()?.takeIf { it["laporan"] is List<*> && it["bukan"] is List<*> } ?: return null
            return ReportDay(
                o.text("tanggal"), ReadyDay.days(o["hari"]),
                o.list("laporan").mapNotNull { x ->
                    val l = x as? Map<*, *> ?: return@mapNotNull null
                    val state = l.text("st")
                    val said = l.text("t").ifEmpty { l.text("p") }
                    val own = l.text("p")
                    val ready = ChatQuote.of(l["siap"])
                    GroupReport(
                        l.text("no").ifEmpty { return@mapNotNull null }, l.text("u"), if (NotYetDown.of(state) == null) state else "", NotYetDown.of(state), l.text("m"), l.text("s"), own.ifEmpty { l.text("ps") }, own.isEmpty() && l.text("ps").isNotEmpty(), l.text("l"), l.text("c"),
                        l.text("k"), l.text("hm"), l.long("b").toInt(), ChatQuote("", l.long("w"), l.text("n"), l.text("g"), if (NotYetDown.of(state) == null) state else "", said), ready?.takeIf { it.text != said }, l.long("banyak").toInt()
                    )
                },
                o.list("bukan").mapNotNull { x -> (x as? Map<*, *>)?.let { p -> ChatQuote.of(p)?.let { DroppedMessage(p.text("id"), p.long("versi"), it, p.list("u").filterIsInstance<String>()) } } }
            )
        }
    }
}

enum class ReportFilter(val label: String) {
    ALL("Semua"), MISSING("Belum di sheet"), ENTERED("Sudah di sheet"), NOT_DOWN("Belum BD");

    fun shows(r: GroupReport): Boolean = when (this) {
        ALL -> true
        MISSING -> r.row == 0 && r.notDown == null
        ENTERED -> r.row > 0
        NOT_DOWN -> r.notDown != null
    }
}

/** Satu hasil pencarian, dari sheet atau dari grup. */
sealed interface Found {
    val at: Long

    data class InSheet(
        override val at: Long, val unit: String, val row: Int, val date: String, val since: String, val start: String, val stop: String, val status: String, val problem: String, val action: String, val place: String, val major: String, val code: String, val people: String,
        /** Tab barisnya: hasil pencarian bisa dari bulan lalu. */
        val tab: String = "", val gone: Boolean = false
    ) : Found {
        val line: String
            get() = listOf(
                listOf(start, stop).filter { it.isNotEmpty() }.joinToString("–").replace(':', '.'), if (since.isEmpty()) "" else "BD DATE ${since.take(5)}", place, code, major, if (action.isEmpty() || action == problem) "" else "Tindakan: ${UnitUpdate.short(action, 90)}",
                if (people.isEmpty()) "" else "MP ${UnitUpdate.short(people, 50)}"
            ).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /** [state] "cek" = menunggu jawaban, "bukan" = dinyatakan bukan laporan. */
    data class InChat(val quote: ChatQuote, val units: List<String>, val state: String, /** Hanya ada di arsip HP ini, tidak pernah dikirim ke website. */ val onlyHere: Boolean = false) : Found {
        override val at: Long get() = quote.at
    }
}

/** Riwayat satu unit atau satu kata dari sheet dan chat grup, yang terbaru dulu. */
data class SearchResult(val query: String, val units: List<String>, val found: List<Found>, /** Yang lebih lama tidak ikut. */ val cut: Boolean) {
    companion object {
        fun parse(text: String): SearchResult? {
            val o = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull()?.takeIf { it["hasil"] is List<*> } ?: return null
            return SearchResult(
                o.text("q"), o.list("unit").filterIsInstance<String>(),
                o.list("hasil").mapNotNull { x ->
                    val h = x as? Map<*, *> ?: return@mapNotNull null
                    if (h["j"] == "chat") ChatQuote.of(mapOf("id" to h["id"], "w" to h["w"], "g" to h["g"], "p" to h["p"], "t" to h["t"], "s" to h["st"]))?.let { Found.InChat(it, h.list("u").filterIsInstance<String>(), h.text("tempat")) }
                    else Found.InSheet(h.long("w"), h.text("u"), h.long("b").toInt(), h.text("tgl"), h.text("bd"), h.text("m"), h.text("s"), h.text("st"), h.text("p"), h.text("tin"), h.text("l"), h.text("k"), h.text("c"), h.text("mp"), h.text("tab").substringAfterLast('/'), h.long("h") > 0)
                }, o["penuh"] == true
            )
        }
    }
}
