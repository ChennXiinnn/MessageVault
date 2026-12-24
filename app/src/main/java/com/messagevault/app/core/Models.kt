package com.messagevault.app.core

/**
 * Model inti yang dipakai lintas lapisan. File ini sengaja tidak memakai API Android
 * agar bisa diuji langsung di JVM (unit test dengan data simulasi).
 */

/** Jenis pesan yang dikenali dari teks notifikasi atau dari file Export Chat. */
enum class MessageType(val label: String) {
    TEXT("Teks"),
    IMAGE("Foto"),
    VIDEO("Video"),
    VOICE("Pesan suara"),
    AUDIO("Audio"),
    DOCUMENT("Dokumen"),
    STICKER("Stiker"),
    GIF("GIF"),
    CONTACT("Kontak"),
    LOCATION("Lokasi"),
    POLL("Polling"),
    MEDIA_OMITTED("Media tidak disertakan"),
    DELETED_PLACEHOLDER("Pesan ditarik"),
    HIDDEN("Isi tidak tersedia"),

    /** Android (bukan WhatsApp) mengganti isinya, biasanya karena laporan berangka dikira kode rahasia. */
    REDACTED("Disembunyikan Android"),
    SYSTEM("Info sistem"),
    UNKNOWN("Lainnya");

    val isMedia: Boolean
        get() = this == IMAGE || this == VIDEO || this == VOICE || this == AUDIO ||
            this == DOCUMENT || this == STICKER || this == GIF || this == MEDIA_OMITTED

    /** Hanya bukti bahwa ada pesan masuk; isinya tidak pernah diterima aplikasi ini. */
    val isUnreadable: Boolean get() = this == HIDDEN || this == REDACTED

    companion object {
        fun fromName(name: String?): MessageType = entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

/** Dari mana sebuah pesan masuk ke arsip. */
enum class SourceType(val label: String) {
    NOTIFICATION("Arsip notifikasi"),
    IMPORT("Impor Export Chat"),
    MANUAL("Arsip manual");

    companion object {
        fun fromName(name: String?): SourceType = entries.firstOrNull { it.name == name } ?: NOTIFICATION
    }
}

/**
 * Status penghapusan yang BISA DIBUKTIKAN dari data yang tersedia.
 * Aplikasi tidak pernah menganggap pesan yang sekadar hilang sebagai "pasti ditarik".
 */
enum class DeletedStatus(val label: String, val description: String) {
    NONE(
        "Tersimpan",
        "Pesan tersimpan normal di arsip."
    ),
    REVOKED_DETECTED(
        "Ditarik pengirim",
        "WhatsApp mengganti pesan ini dengan tanda \"pesan dihapus\" di notifikasi setelah MessageVault menyimpannya."
    ),
    POSSIBLY_REVOKED(
        "Kemungkinan ditarik",
        "Pesan hilang dari pembaruan notifikasi sementara pesan lain tetap ada. Ini indikasi, bukan bukti."
    ),
    USER_MARKED_DELETED(
        "Ditandai dihapus",
        "Anda menandai pesan ini sudah dihapus di WhatsApp. Salinan di arsip tetap aman."
    );

    companion object {
        fun fromName(name: String?): DeletedStatus = entries.firstOrNull { it.name == name } ?: NONE
    }
}

/** Paket aplikasi yang boleh dipantau. Notifikasi aplikasi lain langsung diabaikan. */
object MonitoredApps {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    /** Paket virtual untuk notifikasi simulasi dari fitur Uji Mandiri. */
    const val SIMULATION = "messagevault.simulation"

    const val IMPORT = "import"
    const val MANUAL = "manual"

    /** Percakapan dari notifikasi WhatsApp sungguhan, bukan dari berkas ekspor, tulisan tangan, atau simulasi. */
    fun isLive(pkg: String): Boolean = pkg == WHATSAPP || pkg == WHATSAPP_BUSINESS

    fun label(pkg: String?): String = when (pkg) {
        WHATSAPP -> "WhatsApp"
        WHATSAPP_BUSINESS -> "WhatsApp Business"
        SIMULATION -> "Simulasi"
        IMPORT -> "Impor"
        MANUAL -> "Manual"
        null -> "-"
        else -> pkg
    }
}
