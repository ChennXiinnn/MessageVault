package com.messagevault.app.core.status

import java.util.Locale

/**
 * Aturan identitas Status & penonton (logika murni, diuji unit).
 *
 * Satu Status dikenali dari waktu unggahnya. Waktu relatif ("5 menit lalu") hanya perkiraan menit dan bergeser
 * antar bacaan, sehingga dicocokkan dengan toleransi. Bila waktu unggah tidak terbaca sama sekali, setiap sesi
 * baca dicatat sebagai Status terpisah (tidak ditebak-tebak digabungkan).
 */
object StatusIdentity {

    const val SESSION_PREFIX = "session:"
    const val POSTED_PREFIX = "posted:"

    fun postedIdentity(postedAt: Long): String = POSTED_PREFIX + Math.floorDiv(postedAt, 60_000L)

    fun sessionIdentity(sessionStartedAt: Long): String = SESSION_PREFIX + sessionStartedAt

    fun isSession(identity: String): Boolean = identity.startsWith(SESSION_PREFIX)

    /** Selisih waktu maksimum agar dua bacaan dianggap Status yang sama. */
    fun tolerance(precision: TimeExpressionParser.Precision?, postedAt: Long, capturedAt: Long): Long = when (precision) {
        TimeExpressionParser.Precision.CLOCK -> 60_000L
        TimeExpressionParser.Precision.RELATIVE ->
            if (capturedAt - postedAt >= 60 * 60_000L) 30 * 60_000L else 2 * 60_000L
        null -> 0L
    }

    /** Nama yang dinormalisasi untuk kunci penonton: spasi dirapikan, huruf kecil, tanda arah teks dibuang. */
    fun normalizeName(name: String): String =
        name.replace(Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]"), "")
            .trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)

    /** Bahan HMAC kunci penonton (paket + nama). */
    fun viewerKeySource(sourcePackage: String, name: String): String = "viewer|$sourcePackage|${normalizeName(name)}"

    /** Bahan HMAC kunci Status. */
    fun statusKeySource(sourcePackage: String, identity: String): String = "status|$sourcePackage|$identity"

    /** Nama berupa nomor telepon (kontak tidak tersimpan di buku alamat pemilik). */
    fun looksLikePhoneNumber(name: String): Boolean {
        val cleaned = normalizeName(name).replace(Regex("[\\s()\\-.]"), "")
        return cleaned.matches(Regex("^\\+?\\d{7,16}$"))
    }
}
