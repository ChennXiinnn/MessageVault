package com.messagevault.app.core.bd

/**
 * Satu laporan yang belum disalin, untuk isi notifikasi "laporan baru". [ask] = tulisan unitnya yang belum pasti, dengan pilihannya di [options];
 * kosong bila unitnya memang tidak ditulis ("Ready per jam sekarang").
 */
data class BdAlertItem(
    val unit: String?, val label: String, val headline: String?, val sender: String, val sentAt: Long, val ask: String? = null, val options: List<String> = emptyList(), val id: Long = 0,
    /** Sudah sampai di alat Base Control, jadi tidak perlu disalin. */
    val sent: Boolean = false
)

/** Isi notifikasinya. [copy] null = tanpa tombol Salin; [ask] = laporan yang unitnya ditanyakan, dengan satu tombol per pilihan. */
data class BdAlertText(val title: String, val text: String, val lines: List<String>, val copy: String?, val ask: BdAlertItem? = null)

/**
 * Kalimat notifikasi "laporan baru". Terpisah dari Android supaya bisa diuji. Satu notifikasi mewakili semua laporan yang belum disalin; yang
 * terbaru ditulis di judulnya.
 */
object BdAlert {
    private const val MAX_LINES = 6

    /** Laporan yang lebih lama dari ini tidak ikut dikabarkan: itu tunggakan shift lain, dan tetap ada di halaman Cek laporan. */
    const val WINDOW_MS = 12 * 3_600_000L

    /** [locked] = kunci aplikasi menyala, jadi isinya tidak ditampilkan di luar aplikasi. */
    fun text(items: List<BdAlertItem>, locked: Boolean): BdAlertText? {
        if (items.isEmpty()) return null
        val sorted = items.sortedByDescending { it.sentAt }
        val n = sorted.size
        val newest = sorted.first()
        val left = sorted.count { !it.sent }
        val waiting = when {
            left == 0 -> "Sudah terkirim ke Base Control"
            newest.sent -> "Sudah terkirim ke Base Control, $left laporan lain belum"
            left == 1 -> "1 laporan belum disalin"
            else -> "$left laporan belum disalin"
        }
        if (locked) return BdAlertText("Laporan baru", waiting, emptyList(), null)
        val ready = sorted.count { it.ask == null && !it.sent }
        val detail = (if (newest.ask != null) "${newest.label}: " else "") + (newest.headline ?: "problem tidak tertulis")
        val lines = if (n == 1) emptyList() else sorted.take(MAX_LINES).map { "${head(it)}: ${it.headline ?: "problem tidak tertulis"}" } +
            if (n > MAX_LINES) listOf("dan ${n - MAX_LINES} lagi") else emptyList()
        return BdAlertText(
            title = if (newest.ask == null) head(newest) else if (newest.ask.isBlank()) "${newest.label} untuk unit yang mana?" else "Unit \"${newest.ask}\" yang mana?",
            text = if (n == 1) "$detail, dari ${newest.sender}" + (if (left == 0) ". $waiting" else "") else "$detail. $waiting",
            lines = lines,
            // Yang unitnya masih ditanyakan tidak ikut disalin.
            copy = if (ready == 0) null else if (ready == 1) "Salin" else "Salin $ready laporan",
            ask = newest.takeIf { it.ask != null }
        )
    }

    private fun head(item: BdAlertItem): String = listOfNotNull(item.unit ?: item.ask?.takeIf { it.isNotBlank() }?.let { "\"$it\" (unit?)" } ?: "Unit belum jelas", item.label).joinToString(" ")
}
