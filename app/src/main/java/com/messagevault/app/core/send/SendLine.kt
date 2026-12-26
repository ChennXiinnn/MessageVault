package com.messagevault.app.core.send

/**
 * Satu baris di Beranda tentang websitenya: tersambung atau belum, dan ada yang tertahan atau tidak. Laporan yang ada di HP tetapi tidak ada di
 * website selalu ada sebabnya, dan sebabnya harus bisa dibaca tanpa mencari menunya.
 */
data class SendLine(val kind: Kind, val title: String, val text: String, val tone: Tone, /** Boleh disembunyikan: HP-nya memang tidak dipakai bersama website itu. */ val canHide: Boolean = false) {
    enum class Kind { NOT_LINKED, PAUSED, TROUBLE, FINE }

    enum class Tone { GOOD, WAIT, BAD, OFF }

    companion object {
        /**
         * [waiting] laporan yang belum sampai, [delivered] yang sampai dalam 24 jam, [refused] yang ditolak server, [groups] grup yang dibaca, dan [clock]
         * menulis jam. Null = tidak ada yang perlu ditulis.
         */
        fun of(link: SendLink?, waiting: Int, delivered: Int, refused: Int, groups: Int, hidden: Boolean, clock: (Long) -> String): SendLine? {
            if (link == null) {
                if (groups == 0 || hidden) return null
                return SendLine(Kind.NOT_LINKED, "Belum tersambung ke website", "Laporan di HP ini belum muncul di website Laporan BD. Ketuk untuk menyambungkan, cukup sekali.", Tone.WAIT, canHide = true)
            }
            if (link.paused) return SendLine(
                Kind.PAUSED, "Kiriman ke website dijeda", if (waiting > 0) "$waiting laporan belum sampai di sana. Ketuk untuk melanjutkan." else "Laporan baru tidak dikirim sampai jedanya dimatikan.", Tone.WAIT
            )
            val last = if (link.lastOkAt > 0) clock(link.lastOkAt) else null
            val trouble = link.trouble
            // Sinyal putus sebentar itu biasa: baru ditulis sebagai masalah bila memang ada laporan yang tertahan.
            if (trouble == SendTrouble.OFFLINE && waiting == 0) return SendLine(
                Kind.FINE, "Menunggu internet", "Tidak ada laporan yang tertahan." + (last?.let { " Terakhir tersambung $it." } ?: ""), Tone.OFF
            )
            if (trouble != null) return SendLine(
                Kind.TROUBLE, "Kirim ke Base Control: ${trouble.title.replaceFirstChar { it.lowercase() }}", if (waiting > 0) "$waiting laporan belum sampai di sana" else "Belum ada laporan yang tertahan",
                if (trouble.retry == SendRetry.SIGN_IN) Tone.BAD else Tone.WAIT
            )
            val text = when {
                refused > 0 -> "$refused laporan ditolak websitenya. Ketuk untuk melihat sebabnya."
                waiting > 0 -> "$waiting laporan sedang dikirim."
                delivered > 0 -> "$delivered laporan sampai dalam 24 jam." + (last?.let { " Terakhir tersambung $it." } ?: "")
                else -> "Laporan baru langsung dikirim." + (last?.let { " Terakhir tersambung $it." } ?: "")
            }
            return SendLine(Kind.FINE, "Tersambung ke website", text, if (refused > 0) Tone.WAIT else Tone.GOOD)
        }
    }
}
