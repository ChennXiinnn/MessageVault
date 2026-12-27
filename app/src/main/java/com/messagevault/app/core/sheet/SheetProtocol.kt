package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import com.messagevault.app.core.send.SendTrouble

/** Jawaban server untuk permintaan Cek sheet. */
sealed interface SheetReply<out T> {
    data class Ok<T>(val value: T) : SheetReply<T>

    /** [detail] = kata servernya, siap ditampilkan. */
    data class Failed(val trouble: SendTrouble, val detail: String? = null) : SheetReply<Nothing>
}

/**
 * Permintaan dan jawaban server untuk Cek sheet. HP tidak pernah membuka Google Sheet sendiri; yang membacanya jembatan di akun Google Base Control,
 * dan HP hanya melihat hasilnya di server. Tidak ada yang menulis ke Google Sheet. Tidak menyentuh jaringan, supaya bisa diuji tanpa server.
 */
object SheetProtocol {
    /** Meminta token yang juga boleh membuka Cek sheet; perlu sesi yang baru saja masuk. */
    const val TOKEN = "/api/kirim-token"
    const val CHECK = "/api/bc/sheet/cek"
    const val ANSWER = "/api/bc/sheet/jawab"
    const val SETUP = "/api/bc/sheet/atur"
    const val AGAIN = "/api/bc/sheet/ulang"
    const val PICK = "/api/bc/sheet/pilih"
    private const val LESSONS = "/api/bc/sheet/pelajaran"
    private const val DAY = "/api/bc/sheet/laporan"

    /** Tanggal-tanggal yang ada di sheet. */
    const val DAYS = "$DAY?daftar=1"
    private const val NO_ROUTE = "Alamat tidak dikenal"

    fun token(): String = Json.write(mapOf("sheet" to true))

    /** [sheet] false = server lama: tokennya hanya untuk mengirim. */
    data class Token(val value: String, val expiresAt: Long, val sheet: Boolean)

    /** Token barunya. Token kirim yang lama sudah tidak berlaku begitu server menjawab ini, juga di server lama. Null = tidak ada yang berubah. */
    fun readToken(status: Int, body: String): Token? {
        val o = objectOf(body)
        if (status != 200 || o == null) return null
        return (o["token"] as? String)?.takeIf { it.isNotBlank() }?.let { Token(it, (o["habis"] as? Double)?.toLong() ?: 0L, o["sheet"] == true) }
    }

    fun answer(finding: Finding, answer: SheetAnswer): String = Json.write(
        buildMap {
            put("id", finding.id)
            put("no", finding.report?.no.orEmpty())
            put("kunci", finding.maybe?.key.orEmpty())
            put("jawab", answer.key)
            if (answer.follow) put("ikut", true)
        }
    )

    /** [id] "*" = semua yang pernah dinyatakan benar. */
    fun undo(id: String): String = Json.write(mapOf("id" to id, "jawab" to SheetAnswer.UNDO.key))

    /** [tab] hanya berlaku bila [byMonth] false. */
    fun setup(link: String, byMonth: Boolean, tab: String): String =
        Json.write(buildMap {
            put("link", link.trim())
            put("mode", if (byMonth) "bulan" else "tetap")
            if (!byMonth) put("tab", tab.trim())
        })

    /** [column] "komponen" atau "code". */
    fun pick(report: String, column: String, value: String): String = Json.write(mapOf("no" to report, column to value))

    fun lessons(after: String?, peopleAt: Long): String = LESSONS + "?orang=$peopleAt" + (after?.let { "&sesudah=$it" } ?: "")

    /** Isi sheet satu tanggal; [date] null = tanggal terbaru. [version] = penanda isi yang sudah ada di HP. */
    fun day(version: String?, date: String?): String = DAY + "?v=" + version.orEmpty() + (date?.let { "&tanggal=$it" } ?: "")

    // ------------------------------------------------------------------ jawaban

    /** Yang disamakan di laporannya sesudah dijawab "ikut sheet": "RFU jam 10.15", "HM 6647". */
    fun changed(body: String): List<String> = (objectOf(body)?.get("ubah") as? List<*>).orEmpty().filterIsInstance<String>()

    /** Membaca jawaban yang bentuknya diperiksa [read]; null dari [read] berarti yang menjawab bukan server Base Control. */
    fun <T : Any> read(status: Int, body: String, read: (String) -> T?): SheetReply<T> {
        val said = objectOf(body)?.get("galat") as? String
        return when (status) {
            200 -> read(body)?.let { SheetReply.Ok(it) } ?: SheetReply.Failed(SendTrouble.NOT_SERVER)
            401 -> SheetReply.Failed(SendTrouble.EXPIRED)
            403 -> SheetReply.Failed(SendTrouble.FORBIDDEN, said)
            // Server lama belum punya halaman ini; laporan yang sudah tidak ada dijawab dengan alasannya.
            404, 405 -> if (said == null) SheetReply.Failed(SendTrouble.NOT_SERVER) else if (said == NO_ROUTE) SheetReply.Failed(SendTrouble.NOT_READY) else SheetReply.Failed(SendTrouble.REJECTED, said)
            408, 429 -> SheetReply.Failed(SendTrouble.SERVER, said)
            in 300..399 -> SheetReply.Failed(SendTrouble.NOT_SERVER)
            in 400..499 -> SheetReply.Failed(SendTrouble.REJECTED, said)
            else -> SheetReply.Failed(SendTrouble.SERVER, said)
        }
    }

    private fun objectOf(body: String): Map<*, *>? = runCatching { Json.parse(body) }.getOrNull() as? Map<*, *>
}
