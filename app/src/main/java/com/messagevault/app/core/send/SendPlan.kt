package com.messagevault.app.core.send

import com.messagevault.app.core.Json
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdStatus
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId

/** Sambungan ke server Base Control yang disetujui pengguna. Password tidak pernah disimpan. */
data class SendLink(
    val address: String,
    /** Token khusus kirim. Yang bisa dibacanya di server hanya Cek sheet, dan hanya bila [sheet]. */
    val token: String,
    val expiresAt: Long,
    /** ID yang dipakai masuk, supaya tidak perlu ditulis lagi saat sambungannya habis. */
    val user: String,
    val name: String,
    val connectedAt: Long,
    /** Laporan sebelum ini tidak dikirim. */
    val since: Long,
    /** Pengguna bisa menjeda tanpa memutuskan. */
    val paused: Boolean = false,
    /** Ikut mengirim yang masih "perlu cek": websitenya memastikan sekali lagi, dan hanya bertanya bila benar-benar ragu. */
    val includeCheck: Boolean = true,
    /** Kiriman terakhir gagal karena ini; null = lancar. */
    val trouble: SendTrouble? = null,
    /** Kata servernya tentang [trouble], bila ada. */
    val detail: String? = null,
    /** Terakhir kali server menjawab dengan baik; 0 = belum pernah. */
    val lastOkAt: Long = 0,
    /** Mulai pesan ini, laporan yang sudah disalin sendiri tetap dikirim; 0 = sambungan dari versi sebelum 3.1.0 yang belum disesuaikan. */
    val allSince: Long = 0,
    /** Boleh membuka Cek sheet dan belajar dari sheet: disetujui saat masuk, sejak 3.2.0. */
    val sheet: Boolean = false,
    /** Sudah masuk dengan versi yang meminta izin Cek sheet; bila [sheet] tetap false, servernya yang belum punya. */
    val sheetAsked: Boolean = false
) {
    val host: String get() = address.substringAfter("://")

    /** Boleh mencoba mengirim tanpa pengguna berbuat apa-apa. */
    val active: Boolean get() = !paused && trouble?.retry != SendRetry.SIGN_IN

    /**
     * Sambungan dari versi lama: yang perlu dicek ikut dikirim, dan mulai sekarang yang sudah disalin juga. Yang telanjur disalin sebelumnya tidak
     * ikut, karena barisnya sudah ada di sheet.
     */
    fun upgraded(now: Long): SendLink = if (allSince > 0) this else copy(includeCheck = true, allSince = now)

    /** Masa berlakunya habis menurut jam HP; 0 = server tidak menyebutkannya. */
    fun expired(now: Long): Boolean = expiresAt in 1..now

    fun encode(): String = Json.write(
        mapOf("address" to address, "token" to token, "expiresAt" to expiresAt, "user" to user, "name" to name, "connectedAt" to connectedAt, "since" to since, "paused" to paused, "includeCheck" to includeCheck,
            "trouble" to trouble?.name, "detail" to detail, "lastOkAt" to lastOkAt, "allSince" to allSince, "sheet" to sheet, "sheetAsked" to sheetAsked)
    )

    companion object {
        fun decode(text: String): SendLink? = runCatching {
            val o = Json.parse(text) as Map<*, *>
            fun s(k: String) = o[k] as String
            fun n(k: String) = (o[k] as Double).toLong()
            SendLink(s("address"), s("token"), n("expiresAt"), s("user"), s("name"), n("connectedAt"), n("since"), o["paused"] == true, o["includeCheck"] == true,
                SendTrouble.entries.firstOrNull { it.name == o["trouble"] }, o["detail"] as? String, (o["lastOkAt"] as? Double)?.toLong() ?: 0L, (o["allSince"] as? Double)?.toLong() ?: 0L,
                o["sheet"] == true, o["sheetAsked"] == true)
        }.getOrNull()
    }
}

/** Yang diketahui tentang satu laporan yang pernah dikirim. */
data class SentMark(
    val itemId: Long,
    val messageAt: Long,
    val sendId: String,
    /** Sidik isi yang terakhir diterima server: teksnya, lalu sisanya. */
    val content: String,
    val sentAt: Long,
    /** Sudah dibatalkan di server. */
    val cancelled: Boolean = false,
    /** Kartunya sudah disalin ke sheet di alat Base Control. */
    val taken: Boolean = false,
    /** Alasan server menolaknya; dicoba lagi hanya bila isinya berubah. */
    val refused: String? = null
) {
    /** Ada di kotak masuk Base Control sekarang. */
    val delivered: Boolean get() = !cancelled && refused == null

    companion object {
        fun encode(marks: Collection<SentMark>): String = Json.write(
            marks.map { m ->
                buildMap {
                    put("i", m.itemId); put("t", m.messageAt); put("id", m.sendId); put("c", m.content); put("s", m.sentAt)
                    if (m.cancelled) put("x", true)
                    if (m.taken) put("d", true)
                    m.refused?.let { put("r", it) }
                }
            }
        )

        fun decode(text: String): List<SentMark> = runCatching {
            (Json.parse(text) as List<*>).map { e ->
                val o = e as Map<*, *>
                SentMark((o["i"] as Double).toLong(), (o["t"] as Double).toLong(), o["id"] as String, o["c"] as String, (o["s"] as Double).toLong(), o["x"] == true, o["d"] == true, o["r"] as? String)
            }
        }.getOrDefault(emptyList())
    }
}

/** Satu laporan di HP, seperti yang dilihat pengirim. */
class SendItem(
    val itemId: Long,
    val messageAt: Long,
    val group: String,
    val sender: String,
    /** Teks salinannya. */
    val text: String,
    /** Pesan aslinya. */
    val original: String,
    val status: BdStatus,
    val units: List<String>,
    val reasons: List<String>,
    val state: State,
    /** Sudah disalin sendiri oleh pengguna. */
    val copied: Boolean = false
) {
    enum class State {
        READY,

        /** Perlu cek: hanya dikirim bila pengguna memintanya. */
        CHECK,

        /** Dihapus pengguna, ditarik pengirimnya, atau ternyata bukan laporan. */
        DROPPED,

        /** Digabung ke laporan lain, yang dikirim sendiri. */
        MERGED
    }
}

/** Satu kiriman beserta catatan yang berlaku bila server menerimanya. */
class SendStep(val out: Outgoing, val mark: SentMark)

/**
 * Menentukan apa yang perlu dikirim: laporan baru, laporan yang isinya berubah, dan pembatalan. Yang sudah diterima server tidak dikirim lagi.
 */
object SendPlan {
    private const val HOUR = 3_600_000L

    /** Catatan laporan yang lebih lama dari ini dibuang; laporannya sendiri sudah dibersihkan dari HP. */
    const val KEEP_MS = 45 * 24 * HOUR

    /** Laporan yang lebih lama dari ini tidak dikirim lagi: shiftnya sudah lewat, dan kiriman yang menumpuk hanya mengganggu di alatnya. */
    const val MAX_AGE_MS = 48 * HOUR

    /** Selama ini laporan yang sudah terkirim masih diperbarui atau dibatalkan bila berubah di HP. */
    const val FOLLOW_MS = 72 * HOUR

    /** Yang dikirim sesudah tersambung pada [now]: mulai awal shift sebelumnya (07.00 atau 19.00). */
    fun firstSince(now: Long, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        val today = t.toLocalDate()
        val shift = when {
            t.hour >= 19 -> today.atTime(19, 0)
            t.hour >= 7 -> today.atTime(7, 0)
            else -> today.minusDays(1).atTime(19, 0)
        }
        return shift.minusHours(12).atZone(zone).toInstant().toEpochMilli()
    }

    /** Laporan baru yang boleh dikirim: sejak tersambung, dan tidak lebih lama dari [MAX_AGE_MS]. */
    fun from(link: SendLink, now: Long): Long = maxOf(link.since, now - MAX_AGE_MS)

    /** Nomor laporan yang sudah ada di sana dan masih diikuti perubahannya. */
    fun followed(marks: Map<Long, SentMark>, now: Long): List<Long> = marks.values.filter { it.delivered && now - it.messageAt <= FOLLOW_MS }.map { it.itemId }

    fun of(items: List<SendItem>, marks: Map<Long, SentMark>, link: SendLink, now: Long): List<SendStep> {
        val used = marks.values.mapTo(HashSet()) { it.sendId }
        val out = ArrayList<SendStep>()
        for (item in items.sortedWith(compareBy({ it.messageAt }, { it.itemId }))) {
            // Nomor laporan bisa dipakai ulang sesudah arsip dihapus atau dipulihkan: jam pesannya harus sama.
            val mark = marks[item.itemId]?.takeIf { it.messageAt == item.messageAt }
            when (item.state) {
                SendItem.State.DROPPED -> if (mark?.delivered == true) out += SendStep(Outgoing.Cancel(mark.sendId), mark.copy(cancelled = true, sentAt = now))
                SendItem.State.MERGED -> if (mark?.delivered == true && !mark.taken) out += SendStep(Outgoing.Cancel(mark.sendId), mark.copy(cancelled = true, sentAt = now))
                // Yang sudah ada di sana lalu menjadi ragu (diedit pengirimnya) tetap diperbarui, dengan tanda "perlu dicek".
                SendItem.State.CHECK -> if (link.includeCheck || mark?.delivered == true) step(item, mark, used, link, now)?.let { out += it }
                SendItem.State.READY -> step(item, mark, used, link, now)?.let { out += it }
            }
        }
        return out
    }

    private fun step(item: SendItem, mark: SentMark?, used: MutableSet<String>, link: SendLink, now: Long): SendStep? {
        val content = contentOf(item)
        if (mark == null || mark.cancelled) {
            if (item.messageAt < from(link, now)) return null
            // Laporan yang ditempel di alat dan yang dikirim dari sini digabung di sana, jadi menyalin tidak lagi membuatnya hilang dari BD aktif.
            if (item.copied && (link.allSince == 0L || item.messageAt < link.allSince)) return null
        } else {
            if (mark.content == content) return null
            // Sesudah disalin ke sheet, hanya perubahan teks yang masih penting.
            if (mark.taken && mark.content.substringBefore('.') == content.substringBefore('.')) return null
        }
        val id = mark?.sendId ?: idOf(item, used).also { used += it }
        if (item.text.length > InboxProtocol.MAX_TEXT) return null
        val report = Outgoing.Report(id, item.messageAt, item.sender, item.group, item.text, item.original.takeIf { it != item.text }, item.state == SendItem.State.READY, item.status, item.units, item.reasons)
        return SendStep(report, SentMark(item.itemId, item.messageAt, id, content, now))
    }

    /** Laporan yang seharusnya dikirim tetapi belum: untuk "3 laporan menunggu terkirim". */
    fun waiting(items: List<SendItem>, marks: Map<Long, SentMark>, link: SendLink, now: Long): Set<Long> =
        of(items, marks, link, now).filter { it.out is Outgoing.Report }.mapTo(HashSet()) { it.mark.itemId }

    /** Catatan sesudah satu kiriman dijawab server. */
    fun applied(marks: Map<Long, SentMark>, steps: List<SendStep>, reply: InboxReply.Ok, now: Long): Map<Long, SentMark> {
        val out = LinkedHashMap(marks)
        for (s in steps) {
            val why = reply.refused[s.out.id]
            // Pembatalan yang ditolak berarti server tidak mengenalnya: tidak ada yang perlu dibatalkan.
            out[s.mark.itemId] = if (why != null && s.out is Outgoing.Report) s.mark.copy(refused = why) else s.mark
        }
        if (reply.taken.isNotEmpty()) for ((k, m) in out) if (!m.taken && m.sendId in reply.taken) out[k] = m.copy(taken = true)
        return out.filterValues { now - it.messageAt <= KEEP_MS }
    }

    // ------------------------------------------------------------------ sidik isi

    private fun hex(text: String, chars: Int): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(chars)

    private fun contentOf(i: SendItem): String = hex(i.text, 16) + "." + hex(listOf(i.sender, i.state.name, i.status.name, i.units.joinToString(",")).joinToString("\u0000"), 8)

    /**
     * Pengenal kiriman, dibuat dari pesannya: HP lain yang membaca pesan yang sama menghasilkan pengenal yang sama. Sekali dipakai, pengenal itu
     * tetap dipakai laporan ini walaupun isinya dibetulkan.
     */
    private fun idOf(i: SendItem, used: Set<String>): String {
        val base = listOf("kotak1", TextTools.normalizeKey(i.group), TextTools.normalizeKey(i.sender), (i.messageAt / 60_000).toString(), BdFilter.matchKey(i.original)).joinToString("\n")
        var n = 0
        while (true) {
            val id = "mv-" + hex(if (n == 0) base else "$base\n$n", 32)
            if (id !in used) return id
            n++
        }
    }
}
