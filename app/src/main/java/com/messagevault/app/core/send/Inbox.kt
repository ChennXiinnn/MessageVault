package com.messagevault.app.core.send

import com.messagevault.app.core.Json
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.SheetPulse

/** Yang dikirim ke kotak masuk Base Control. Kontraknya ada di docs/KIRIM_BASE_CONTROL.md. */
sealed interface Outgoing {
    /** Tetap sama saat dikirim ulang, jadi laporan yang sama tidak pernah tercatat dua kali. */
    val id: String

    data class Report(
        override val id: String,
        val sentAt: Long,
        val sender: String,
        val group: String,
        /** Teks siap tempel, sama dengan yang disalin tombol Salin. */
        val text: String,
        /** Pesan aslinya bila berbeda dari [text]. */
        val original: String?,
        /** False = masih "perlu cek" di HP. */
        val sure: Boolean,
        val status: BdStatus,
        val units: List<String>,
        val reasons: List<String>
    ) : Outgoing

    /** Laporan yang sudah terkirim lalu dihapus di HP, atau ditarik pengirimnya. */
    data class Cancel(override val id: String) : Outgoing
}

/** Kapan dicoba lagi sesudah gagal. */
enum class SendRetry {
    /** Sendiri, begitu ada internet, dengan jeda yang makin panjang. */
    SOON,

    /** Saat ada laporan baru, saat aplikasinya dibuka, atau beberapa jam lagi: perlu ada yang berubah di server dulu. */
    LATER,

    /** Berhenti sampai pengguna masuk lagi; tidak dicoba berulang-ulang. */
    SIGN_IN
}

/** Kenapa belum terkirim, dalam kata-kata pengguna. */
enum class SendTrouble(val retry: SendRetry, val title: String, val help: String) {
    OFFLINE(SendRetry.SOON, "Menunggu internet", "Laporan dikirim sendiri begitu HP tersambung lagi."),
    SERVER(SendRetry.SOON, "Server sedang bermasalah", "Dicoba lagi sendiri. Sementara itu laporan tetap bisa disalin."),
    INSECURE(SendRetry.SOON, "Sambungannya tidak aman", "Sertifikat servernya tidak dikenali, jadi tidak ada yang dikirim. Biasanya karena Wi-Fi yang meminta masuk dulu, atau tanggal HP yang salah. Dicoba lagi sendiri."),
    NOT_SERVER(SendRetry.SOON, "Yang menjawab bukan server Base Control", "Biasanya karena Wi-Fi yang meminta masuk dulu. Bila terus begini, putuskan lalu tulis lagi alamat servernya."),
    NOT_READY(SendRetry.LATER, "Server belum siap menerima", "Akunnya sudah benar, tetapi kotak masuk laporan belum dipasang di server Base Control. Sesudah dipasang, ketuk Cek lagi. Sementara itu laporan tetap bisa disalin."),
    REJECTED(SendRetry.LATER, "Server menolak kirimannya", "Mungkin versi servernya berbeda. Laporan tetap bisa disalin."),
    EXPIRED(SendRetry.SIGN_IN, "Perlu masuk lagi", "Sambungannya sudah habis masa berlakunya. Tulis password sekali lagi; laporan yang tertunda langsung dikirim."),
    FORBIDDEN(SendRetry.SIGN_IN, "Akunnya tidak boleh mengirim", "Kotak masuk hanya untuk akun Base Control atau admin. Masuk dengan akun itu.")
}

/** Jawaban server atas permintaan masuk. */
sealed interface SignInReply {
    /**
     * [token] hanya bisa mengirim ke kotak masuk dan, bila [sheet], membuka Cek sheet; tidak bisa membuka laporan atau akun. [session] tidak
     * disimpan.
     */
    data class Ok(val token: String, val expiresAt: Long, val name: String, val role: String, val session: String, val sheet: Boolean = false) : SignInReply

    /** [session] terisi bila akunnya benar tetapi tidak boleh dipakai di sini, supaya sesinya ditutup lagi. */
    data class Refused(val message: String, val session: String? = null) : SignInReply
}

/** Jawaban server atas satu kiriman. */
sealed interface InboxReply {
    data class Ok(
        val accepted: Int, val known: Int, val updated: Int, val cancelled: Int,
        /** Id yang ditolak beserta alasannya. */
        val refused: Map<String, String>,
        /** Id yang kartunya sudah disalin ke sheet di alat Base Control. */
        val taken: Set<String>,
        /** Masa berlaku sambungan yang baru, bila server memperpanjangnya. */
        val expiresAt: Long?,
        /** Jumlah temuan Cek sheet; hanya ada bila sambungannya boleh membukanya. */
        val sheet: SheetPulse? = null
    ) : InboxReply

    data class Failed(val trouble: SendTrouble, val detail: String? = null) : InboxReply
}

/** Bentuk permintaan dan jawaban server. Tidak menyentuh jaringan, supaya bisa diuji tanpa server. */
object InboxProtocol {
    const val SIGN_IN = "/api/login"
    const val SIGN_OUT = "/api/logout"
    const val INBOX = "/api/bc/kotak"

    /** Batas server: 100 pesan sekali kirim dan 4.000 karakter per teks. */
    const val MAX_BATCH = 50
    const val MAX_TEXT = 4_000
    private const val MAX_UNITS = 20
    private const val MAX_REASONS = 8
    private const val MAX_REASON = 160
    private val ROLES = setOf("basecontrol", "admin")

    fun signIn(id: String, password: String, device: String): String = Json.write(mapOf("id" to id.trim(), "password" to password, "perangkat" to device))

    fun inbox(app: String, messages: List<Outgoing>): String = Json.write(mapOf("versi" to 1, "aplikasi" to app, "pesan" to messages.map(::encode)))

    private fun encode(m: Outgoing): Map<String, Any?> = when (m) {
        is Outgoing.Cancel -> mapOf("id" to m.id, "hasil" to "batal")
        is Outgoing.Report -> buildMap {
            put("id", m.id)
            put("waktu", m.sentAt)
            put("pengirim", m.sender)
            put("grup", m.group)
            put("teks", m.text)
            if (m.original != null && m.original != m.text) put("asli", m.original)
            put("hasil", if (m.sure) "laporan" else "cek")
            put("status", if (m.status == BdStatus.BELUM_TERTULIS) "" else m.status.name)
            put("unit", m.units.take(MAX_UNITS))
            put("alasan", m.reasons.take(MAX_REASONS).map { it.take(MAX_REASON) })
        }
    }

    // ------------------------------------------------------------------ jawaban

    private fun objectOf(body: String): Map<*, *>? = runCatching { Json.parse(body) }.getOrNull() as? Map<*, *>
    private fun Map<*, *>.text(key: String): String? = (this[key] as? String)?.takeIf { it.isNotBlank() }
    private fun Map<*, *>.number(key: String): Long? = (this[key] as? Double)?.takeIf { it.isFinite() }?.toLong()
    private fun Map<*, *>.count(key: String): Int = number(key)?.toInt() ?: 0

    /** [clock] menulis jam untuk "terkunci sampai 14.35". */
    fun readSignIn(status: Int, body: String, clock: (Long) -> String): SignInReply {
        val o = objectOf(body)
        val said = o?.text("galat")
        if (status == 200 && o != null) {
            val session = o.text("token") ?: return notServer()
            val account = o["akun"] as? Map<*, *>
            val name = account?.text("nama") ?: ""
            val role = account?.text("peran") ?: ""
            val send = o["kirim"] as? Map<*, *>
            return when {
                o["wajib_ganti"] == true -> SignInReply.Refused("Akun ini harus membuat password baru dulu di aplikasi laporan BD. Sesudah itu masuk lagi di sini.", session)
                role !in ROLES -> SignInReply.Refused("Akun ${name.ifEmpty { "ini" }} berperan ${role.ifEmpty { "lain" }}. Yang bisa mengirim hanya akun Base Control atau admin.", session)
                send?.text("token") == null -> SignInReply.Refused("Server ini belum mendukung pengiriman dari HP. Pasang dulu versi server yang baru.", session)
                else -> SignInReply.Ok(send.text("token")!!, send.number("habis") ?: 0L, name, role, session)
            }
        }
        return SignInReply.Refused(
            when (status) {
                400, 401 -> (said ?: "ID atau password salah") + "." + (o?.number("sisa")?.let { left -> if (left > 0) " Sisa $left kali mencoba sebelum akunnya terkunci." else "" }).orEmpty()
                423 -> "Akunnya terkunci karena beberapa kali salah password." + (o?.number("sampai")?.let { " Coba lagi sesudah ${clock(it)}." } ?: " Coba lagi 15 menit lagi.")
                403 -> (said ?: "Akun ini tidak boleh masuk") + "."
                429 -> "Terlalu sering mencoba. Tunggu beberapa menit, lalu coba lagi."
                in 500..599 -> "Server sedang bermasalah ($status). Coba lagi nanti."
                else -> return notServer()
            }
        )
    }

    private fun notServer() = SignInReply.Refused("Alamat ini tidak menjawab seperti server Base Control. Periksa lagi alamatnya.")

    fun readInbox(status: Int, body: String): InboxReply {
        val o = objectOf(body)
        val said = o?.text("galat")
        return when (status) {
            200 -> {
                if (o == null || o["diterima"] !is Double) return InboxReply.Failed(SendTrouble.NOT_SERVER)
                InboxReply.Ok(
                    accepted = o.count("diterima"), known = o.count("sudah_ada"), updated = o.count("diperbarui"), cancelled = o.count("dibatalkan"),
                    refused = (o["ditolak"] as? List<*>).orEmpty().mapNotNull { r -> (r as? Map<*, *>)?.let { m -> m.text("id")?.let { it to (m.text("galat") ?: "ditolak server") } } }.toMap(),
                    taken = (o["diambil"] as? List<*>).orEmpty().filterIsInstance<String>().toSet(), expiresAt = o.number("habis"), sheet = SheetPulse.of(o["sheet"])
                )
            }
            401 -> InboxReply.Failed(SendTrouble.EXPIRED)
            403 -> InboxReply.Failed(SendTrouble.FORBIDDEN, said)
            // Server lama menjawab rute yang tidak ada dengan 404 berbentuk JSON; situs lain menjawab dengan halaman.
            404, 405 -> InboxReply.Failed(if (o != null) SendTrouble.NOT_READY else SendTrouble.NOT_SERVER)
            408, 429 -> InboxReply.Failed(SendTrouble.SERVER, said)
            in 300..399 -> InboxReply.Failed(SendTrouble.NOT_SERVER)
            in 400..499 -> InboxReply.Failed(SendTrouble.REJECTED, said)
            else -> InboxReply.Failed(SendTrouble.SERVER, said)
        }
    }
}
