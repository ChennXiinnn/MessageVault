package com.messagevault.app.core.bd

/** Satu laporan yang belum disalin, untuk isi notifikasi "laporan baru". */
data class BdAlertItem(val unit: String?, val label: String, val headline: String?, val sender: String, val sentAt: Long)

/** Isi notifikasinya. [copy] null = tanpa tombol Salin. */
data class BdAlertText(val title: String, val text: String, val lines: List<String>, val copy: String?)

/**
 * Kalimat notifikasi "laporan baru". Terpisah dari Android supaya bisa diuji. Satu notifikasi mewakili semua laporan yang belum disalin; yang
 * terbaru ditulis di judulnya.
 */
object BdAlert {
    private const val MAX_LINES = 6

    /** Laporan yang lebih lama dari ini tidak ikut dikabarkan: itu tunggakan shift lain, dan tetap ada di halaman Laporan. */
    const val WINDOW_MS = 12 * 3_600_000L

    /** [locked] = kunci aplikasi menyala, jadi isinya tidak ditampilkan di luar aplikasi. */
    fun text(items: List<BdAlertItem>, locked: Boolean): BdAlertText? {
        if (items.isEmpty()) return null
        val sorted = items.sortedByDescending { it.sentAt }
        val n = sorted.size
        val waiting = if (n == 1) "1 laporan belum disalin" else "$n laporan belum disalin"
        if (locked) return BdAlertText("Laporan baru", waiting, emptyList(), null)
        val newest = sorted.first()
        val detail = newest.headline ?: "problem tidak tertulis"
        val lines = if (n == 1) emptyList() else sorted.take(MAX_LINES).map { "${head(it)}: ${it.headline ?: "problem tidak tertulis"}" } +
            if (n > MAX_LINES) listOf("dan ${n - MAX_LINES} lagi") else emptyList()
        return BdAlertText(head(newest), if (n == 1) "$detail, dari ${newest.sender}" else "$detail. $waiting", lines, if (n == 1) "Salin" else "Salin $n laporan")
    }

    private fun head(item: BdAlertItem): String = listOfNotNull(item.unit ?: "Unit belum jelas", item.label).joinToString(" ")
}
