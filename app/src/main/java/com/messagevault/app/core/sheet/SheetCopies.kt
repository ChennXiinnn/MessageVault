package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json

/** Satu temuan yang barisnya sudah disalin dari HP ini. */
data class SheetCopied(
    val at: Long,
    /** Sel tempat menempelnya. */
    val cell: String,
    /** Berapa baris baru; 0 = menimpa baris yang sudah ada. */
    val rows: Int
)

/**
 * Yang sudah disalin tetapi belum terbaca lagi dari sheet. Dipakai untuk menyebut sel kosong berikutnya dengan benar: dua laporan baru yang disalin
 * berturut-turut tidak boleh ditempel di baris yang sama.
 */
class SheetCopies(val marks: Map<String, SheetCopied> = emptyMap()) {
    /** Sel tempat menempel [finding]; [before] = baris baru lain yang ditempel lebih dulu di tempelan yang sama. Null = tidak diketahui. */
    fun cell(finding: Finding, check: SheetCheck, before: Int = 0): String? {
        val s = check.source
        if (!finding.kind.newRow) return finding.row?.let { s.name(s.letter + it.row, it.tab) }
        if (s.last <= 0) return null
        // Yang disalin sesudah pembacaan terakhir dan temuannya masih ada: barisnya mungkin sudah ditempel, tetapi belum terbaca.
        val waiting = marks.entries.sumOf { (id, m) -> if (m.rows > 0 && m.at > check.setup.readAt - LATE_MS && check.findings.any { it.id == id }) m.rows else 0 }
        return s.letter + (s.last + 1 + waiting + before)
    }

    /** Sel yang sudah disebut saat [finding] disalin, supaya tidak berubah-ubah sesudahnya. */
    fun shown(finding: Finding, check: SheetCheck): String? = marks[finding.id]?.cell?.takeIf { it.isNotEmpty() } ?: cell(finding, check)

    fun with(findings: List<Finding>, check: SheetCheck, now: Long): SheetCopies {
        val next = LinkedHashMap(marks)
        var before = 0
        val cells = findings.map { f -> cell(f, check, before).also { if (f.kind.newRow) before += f.copies.size } }
        findings.forEachIndexed { i, f -> next[f.id] = SheetCopied(now, cells[i].orEmpty(), if (f.kind.newRow) f.copies.size else 0) }
        return SheetCopies(next)
    }

    /** Yang sudah lama dilupakan: kalau temuannya masih ada, berarti memang belum ditempel. */
    fun fresh(now: Long): SheetCopies = if (marks.values.all { now - it.at < KEEP_MS }) this else SheetCopies(marks.filterValues { now - it.at < KEEP_MS })

    fun encode(): String = Json.write(marks.map { (id, m) -> listOf(id, m.at, m.cell, m.rows) })

    companion object {
        private const val KEEP_MS = 3 * 3_600_000L
        private const val LATE_MS = 60_000L

        fun decode(text: String): SheetCopies = SheetCopies(
            runCatching {
                (Json.parse(text) as List<*>).mapNotNull { e ->
                    val l = e as List<*>
                    (l[0] as String) to SheetCopied((l[1] as Double).toLong(), l[2] as String, (l[3] as Double).toInt())
                }.toMap()
            }.getOrDefault(emptyMap())
        )

        /** Teks untuk ditempel sekali: tiap baris satu temuan (atau satu hari). */
        fun text(findings: List<Finding>): String = findings.flatMap { it.copies }.joinToString("\n") { it.text }

        /**
         * Laporan baru yang barisnya bisa ditempel sekaligus: lengkap, tidak meragukan, dan satu tanggal serta shift yang sama, menurut jamnya.
         * Hanya kelompok yang isinya lebih dari satu.
         */
        fun batches(check: SheetCheck, copies: SheetCopies): List<List<Finding>> {
            val needed = listOf("unit", "bd_start", "code", "komponen", "problem").filter { it in check.source.columns }
            return check.findings.filter { f ->
                f.kind == FindingKind.NOT_ENTERED && f.copies.size == 1 && f.maybe == null && f.id !in copies.marks && needed.all { f.cell(it, check.source).isNotEmpty() } &&
                    (f.report?.status != "RFU" || f.report.stop.isNotEmpty())
            }.groupBy { it.copies[0].date + "|" + it.copies[0].shift }.values.filter { it.size > 1 }.map { l -> l.sortedBy { it.since } }
        }
    }
}
