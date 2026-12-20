package com.messagevault.app.core.status

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Rekaman struktur layar untuk kalibrasi pembaca Status.
 *
 * Yang ditulis: kelas elemen, id tampilan, letak, dan teks NON-pribadi (judul "Dilihat oleh", waktu, angka,
 * label tombol umum). Teks lain, termasuk nama kontak, isi Status, dan pesan, diganti "‹teks N›"
 * (N = jumlah karakter), sehingga rekaman aman dikirim untuk penyesuaian tanpa membocorkan data pribadi.
 */
object CalibrationDump {

    private val stampFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun mask(text: String?): String? {
        if (text.isNullOrBlank()) return null
        return if (StatusScreenParser.isNonPersonal(text)) text.trim() else "‹teks ${text.trim().length}›"
    }

    fun render(snapshot: ScreenSnapshot, zone: ZoneId, note: String): String {
        val sb = StringBuilder()
        val stamp = stampFormat.format(Instant.ofEpochMilli(snapshot.capturedAt).atZone(zone))
        sb.append("## Layar ").append(stamp).append(" | paket ").append(snapshot.packageName)
            .append(" | elemen ").append(snapshot.nodes.size).append(" | ").append(note).append('\n')
        val parsed = StatusScreenParser.parse(snapshot, zone)
        sb.append("# Hasil pengenalan: ").append(describe(parsed)).append('\n')
        for (n in snapshot.nodes) {
            sb.append("  ".repeat(n.depth.coerceAtMost(30)))
            sb.append("[w").append(n.window).append("] ")
            sb.append(n.className?.substringAfterLast('.') ?: "?")
            n.viewId?.let { sb.append(" id=").append(it.substringAfter(":id/")) }
            mask(n.text)?.let { sb.append(" t=\"").append(it).append('"') }
            mask(n.description)?.let { sb.append(" d=\"").append(it).append('"') }
            sb.append(" [").append(n.left).append(',').append(n.top).append(',').append(n.right).append(',').append(n.bottom).append(']')
            if (n.clickable) sb.append(" klik")
            sb.append('\n')
        }
        return sb.toString()
    }

    fun describe(result: StatusScreenParser.Result): String = when (result) {
        is StatusScreenParser.Result.ViewerList ->
            "daftar penonton (judul=${result.headerFound}, total=${result.reportedTotal ?: "-"}, " +
                "baris=${result.viewers.size}, waktu unggah=${result.postedText?.let { "\"$it\"" } ?: "-"}, suka=${result.likeSignalSeen})"
        is StatusScreenParser.Result.MyStatusList -> "daftar Status saya (${result.items.size} item)"
        StatusScreenParser.Result.NotStatusScreen -> "bukan layar Status"
    }
}
