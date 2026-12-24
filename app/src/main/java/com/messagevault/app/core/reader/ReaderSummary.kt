package com.messagevault.app.core.reader

/** Angka satu grup untuk [ReaderSummary]. Namanya sengaja tidak ikut. */
data class SummaryGroup(val selected: Boolean, val waiting: Boolean, val read: Int, val hidden: Int, val senders: Int, val strangers: Int, val lastAt: Long)

/**
 * Ringkasan keadaan pembaca untuk disalin dan dikirim ke orang yang membantu: angka dan ya/tidak saja. Tidak ada isi pesan, nama orang, nama
 * grup, atau kode unit di dalamnya.
 */
object ReaderSummary {
    private const val MAX_GROUPS = 12

    fun text(device: String, f: ReaderFacts, groups: List<SummaryGroup>, verdicts: Map<String, Int>, testAt: Long, skipped: String?, errors: Long, lastError: String?): String = buildString {
        fun yes(value: Boolean) = if (value) "ya" else "tidak"
        fun time(at: Long) = if (at <= 0) "belum pernah" else ReaderHealth.ago(f.now - at)
        appendLine(device)
        val problems = ReaderHealth.problems(f)
        appendLine("Masalah: " + if (problems.isEmpty()) "tidak ada" else problems.joinToString("; ") { it.title })
        appendLine("Izin baca: ${yes(f.permission)}, pembaca menyala: ${yes(f.archiving)}, tersambung: ${f.connected?.let(::yes) ?: "belum pasti"}, bebas penghemat baterai: ${yes(f.batteryUnrestricted)}, boleh mengabari: ${yes(!f.alertsBlocked)}")
        appendLine("Grup dikenali: ${f.groupsKnown}, dipilih: ${f.groupsSelected}, menunggu: ${f.groupsWaiting}, semua grup: ${yes(f.allGroups)}, disetel Semua: ${yes(f.groupsSetToAll)}")
        appendLine("Notifikasi WhatsApp terakhir: ${time(f.lastNotificationAt)}, pesan grup pilihan terakhir: ${time(f.lastReadAt)}")
        appendLine("24 jam: terbaca ${f.read24h}, disembunyikan ${f.hidden24h} (sesudahnya terbaca ${f.readSinceHidden}), laporan ${verdicts["LAPORAN"] ?: 0}, perlu cek ${verdicts["CEK"] ?: 0}, bukan laporan ${verdicts["OBROLAN"] ?: 0}")
        val sorted = groups.sortedWith(compareByDescending<SummaryGroup> { it.selected }.thenByDescending { it.lastAt })
        sorted.take(MAX_GROUPS).forEachIndexed { i, g ->
            val state = if (g.waiting) "menunggu" else if (g.selected) "dibaca" else "tidak dibaca"
            appendLine("Grup ${i + 1} ($state): ${g.read} pesan dari ${g.senders} orang (${g.strangers} bukan kontak), ${g.hidden} disembunyikan, terakhir ${time(g.lastAt)}")
        }
        if (sorted.size > MAX_GROUPS) appendLine("dan ${sorted.size - MAX_GROUPS} grup lain")
        appendLine("Tes baca: " + if (testAt <= 0) "belum pernah" else "${time(testAt)}, ${if (f.testHidden) "ada yang disembunyikan" else "tidak ada yang disembunyikan"}")
        skipped?.let { appendLine("Terakhir dilewati: $it") }
        append("Error: $errors")
        lastError?.let { append(", terakhir: ${it.replace(DETAIL, "$1")}") }
    }

    /** Keterangan kesalahan dari sistem bisa mengutip teks yang gagal diolah, jadi yang ditulis hanya jenisnya. */
    private val DETAIL = Regex("""^(\w+(?:Exception|Error)): .*""", RegexOption.DOT_MATCHES_ALL)
}
