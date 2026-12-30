package com.messagevault.app.core.sheet

/** Kalimat pemberitahuan Pantauan: ringkasan sebelum ganti shift dan pengingat Temuan awal. */
object WatchText {
    /** Yang dibereskan sebelum ganti shift, yang paling mendesak dulu. Salah ketik dan sejenisnya tidak ikut, karena bisa menunggu. */
    private val SHIFT = listOf(
        FindingKind.WRONG_READY to "salah Ready", FindingKind.NOT_READY to "Ready belum di-RFU-kan", FindingKind.TWICE_OPEN to "BD dobel yang lama belum RFU", FindingKind.NOT_ENTERED to "belum diinput", FindingKind.CARRY to "mungkin pendingan", FindingKind.NOT_CARRIED to "belum dibawa ke hari ini",
        FindingKind.NO_STOP to "BD STOP masih kosong", FindingKind.MAYBE_READY to "perlu dipastikan", FindingKind.MISFIT to "salah isi", FindingKind.EMPTY to "isian kosong"
    )

    /** [title] hanya jumlahnya, untuk layar kunci; [lines] menyebut unitnya. */
    data class Shift(val count: Int, val title: String, val lines: List<String>)

    /** Null = tidak ada yang perlu dibereskan. */
    fun shift(check: SheetCheck): Shift? {
        val lines = SHIFT.mapNotNull { (kind, name) -> check.at(FindingPlace.WORK, FindingPlace.DECIDE).filter { it.kind == kind && !it.waiting }.takeIf { it.isNotEmpty() }?.let { l -> l.size to "${l.size} $name: ${units(l.map { it.unit })}" } } +
            listOfNotNull(check.early.takeIf { it.isNotEmpty() }?.let { l -> l.size to "${l.size} temuan awal menunggu info: ${units(l.map { it.unit })}" })
        if (lines.isEmpty()) return null
        val n = lines.sumOf { it.first }
        return Shift(n, "Sebelum ganti shift: $n perlu dibereskan", lines.map { it.second })
    }

    private fun units(all: List<String>): String = all.distinct().let { it.take(4).joinToString(", ") + if (it.size > 4) ", dan ${it.size - 4} lagi" else "" }

    /** "Menunggu info mekanik: DT-913" dan "Lampu kabin mati, sudah 2 jam. Tanya Andi Uji". */
    fun reminder(e: EarlyFinding, now: Long): Pair<String, String> =
        (e.title.ifEmpty { "Temuan awal" } + ": ${e.unit}") to e.problem.ifEmpty { "Masalahnya belum ditulis" } + ", sudah ${waited(now - e.since)}." + if (e.asked.isEmpty()) "" else " Tanya ${e.asked}."

    /** "25 menit", "3 jam", "1 jam 20 menit". */
    fun waited(ms: Long): String {
        val m = (ms / 60_000).coerceAtLeast(0)
        return when {
            m < 60 -> "$m menit"
            m < 180 && m % 60 != 0L -> "${m / 60} jam ${m % 60} menit"
            else -> "${m / 60} jam"
        }
    }

    /** Pengingat berikutnya: jamnya, dan nomor temuan awal yang jatuh tempo saat itu. Null = tidak ada yang perlu diingatkan. */
    fun next(list: List<EarlyFinding>, now: Long): Pair<Long, List<String>>? {
        val due = list.filter { it.open && it.remindAt > 0 }.ifEmpty { return null }
        val at = maxOf(due.minOf { it.remindAt }, now)
        return at to due.filter { it.remindAt <= at + TOGETHER_MS }.map { it.no }
    }

    /** Yang jatuh temponya berdekatan diingatkan sekaligus. */
    private const val TOGETHER_MS = 5 * 60_000L
}
