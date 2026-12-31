package com.messagevault.app.core.sheet

/** Hasil mencocokkan laporan dengan sheet dalam satu baris, untuk Beranda dan menu Lainnya. */
data class SheetLine(val title: String, val text: String, val tone: Tone) {
    enum class Tone { GOOD, WAIT, BAD, OFF }

    companion object {
        /** Sesudah selama ini tidak terbaca, isinya mungkin sudah tidak sesuai. */
        const val STALE_MS = 30 * 60_000L

        /** Awal [title] bila ada yang perlu dibereskan. */
        const val PREFIX = "Cek laporan: "

        private val SHORT = listOf(
            FindingKind.WRONG_READY to "salah Ready", FindingKind.CARRY to "mungkin pendingan", FindingKind.MAYBE_READY to "perlu dipastikan", FindingKind.NOT_READY to "Ready belum di-RFU-kan", FindingKind.TWICE_OPEN to "BD dobel",
            FindingKind.NOT_ENTERED to "belum diinput", FindingKind.NOT_CARRIED to "belum dibawa ke hari ini", FindingKind.EMPTY to "isian kosong"
        )

        /** [clock] menulis jam: "14.35" atau "kemarin 14.35". Null = belum pernah terbaca, jadi belum ada yang bisa dikatakan. */
        fun of(counts: Map<FindingKind, Int>?, tab: String, readAt: Long, error: String, now: Long, early: Int = 0, clock: (Long) -> String): SheetLine? {
            if (error.isNotEmpty()) return SheetLine("Sheet tidak terbaca", "$error." + if (readAt > 0) " Terakhir ${clock(readAt)}." else "", Tone.WAIT)
            if (readAt <= 0) return null
            val read = (if (tab.isEmpty()) "Terbaca " else "Tab $tab terbaca ") + clock(readAt)
            if (now - readAt > STALE_MS) return SheetLine("Sheet belum terbaca lagi", "$read. Cek jembatannya di website.", Tone.WAIT)
            if (counts == null) return null
            val said = SHORT.mapNotNull { (k, name) -> counts[k]?.takeIf { it > 0 }?.let { "$it $name" } }
            val other = counts.filterKeys { k -> SHORT.none { it.first == k } }.values.sum()
            val all = said + listOfNotNull(if (other > 0) "$other lainnya" else null, if (early > 0) "$early temuan awal" else null)
            if (all.isEmpty()) return SheetLine("Sheet sudah cocok", "$read.", Tone.GOOD)
            return SheetLine(PREFIX + all.take(2).joinToString(", ") + if (all.size > 2) ", dan ${counts.values.sum() + early - counted(all.take(2))} lagi" else "", "$read.", if ((counts[FindingKind.WRONG_READY] ?: 0) > 0) Tone.BAD else Tone.WAIT)
        }

        private fun counted(parts: List<String>): Int = parts.sumOf { it.substringBefore(' ').toInt() }
    }
}
