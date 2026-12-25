package com.messagevault.app.core.send

import java.util.Locale

/**
 * Alamat server Base Control yang diketik pengguna. Yang ditempel dari browser ("https://…/kantor/") atau ditulis tanpa https tetap diterima, tetapi
 * sambungannya selalu https. Perkecualian: komputer itu sendiri (localhost), untuk pengujian.
 */
object ServerAddress {
    sealed interface Result {
        /** [base] siap dipakai: "https://nama-server.contoh.dev", tanpa garis miring di akhir. */
        data class Ok(val base: String) : Result {
            /** Nama servernya saja, untuk ditampilkan. */
            val host: String get() = base.substringAfter("://")
        }

        data class Bad(val why: String) : Result
    }

    private val PATTERN = Regex("^(?:([a-z][a-z0-9+.-]*)://)?([^/?#\\s]+)(?:[/?#].*)?$")
    private val HOST = Regex("^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,61}[a-z0-9]$")
    private val LOCAL = setOf("localhost", "127.0.0.1")

    fun parse(typed: String): Result {
        // Spasi dan huruf tak terlihat yang ikut tersalin.
        val text = typed.filter { !it.isWhitespace() && it.code !in 0x200B..0x200F && it.code != 0xFEFF && it.code != 0x00A0 }.lowercase(Locale.ROOT)
        if (text.isEmpty()) return Result.Bad("Tulis dulu alamat servernya.")
        val m = PATTERN.find(text) ?: return Result.Bad(EXAMPLE)
        val scheme = m.groupValues[1]
        if (scheme.isNotEmpty() && scheme != "https" && scheme != "http") return Result.Bad(EXAMPLE)
        val (host, port) = m.groupValues[2].let { it.substringBefore(':') to it.substringAfter(':', "") }
        if (port.isNotEmpty() && port.toIntOrNull()?.let { it in 1..65535 } != true) return Result.Bad(EXAMPLE)
        val tail = if (port.isEmpty()) "" else ":$port"
        if (host in LOCAL) return Result.Ok("http://$host$tail")
        if (host.matches(Regex("[\\d.]+"))) return Result.Bad("Alamat angka tidak bisa dipakai, karena sambungannya harus https. $EXAMPLE")
        if (!HOST.matches(host)) return Result.Bad(EXAMPLE)
        return Result.Ok("https://$host$tail")
    }

    /** Hanya komputer itu sendiri yang boleh tanpa https; isinya tidak pernah keluar dari HP. */
    fun isLocal(base: String): Boolean = base.startsWith("http://") && base.substringAfter("://").substringBefore(':') in LOCAL

    private const val EXAMPLE = "Contoh alamat: https://nama-server.workers.dev"
}
