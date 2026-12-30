package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import com.messagevault.app.core.send.SendTrouble

/** Jawaban server untuk permintaan Cek sheet. */
sealed interface SheetReply<out T> {
    data class Ok<T>(val value: T) : SheetReply<T>

    /** [detail] = kata servernya, siap ditampilkan. */
    data class Failed(val trouble: SendTrouble, val detail: String? = null) : SheetReply<Nothing>
}

/** Jawaban sesudah memutuskan sebuah Temuan awal. */
sealed interface EarlyReply {
    /** [text] = kalimat keputusannya. */
    data class Done(val text: String) : EarlyReply

    /** Unitnya masih punya BD lain ([no]) dengan masalah yang sejalan: dipastikan dulu, supaya tidak ada dua BD untuk satu kejadian. */
    data class Same(val no: String, val question: String) : EarlyReply
}

/**
 * Permintaan dan jawaban server untuk Cek sheet. HP tidak pernah membuka Google Sheet sendiri; yang membacanya jembatan di akun Google Base Control,
 * dan HP hanya melihat hasilnya di server. Tidak ada yang menulis ke Google Sheet. Tidak menyentuh jaringan, supaya bisa diuji tanpa server.
 */
object SheetProtocol {
    /** Meminta token yang juga boleh membuka Cek sheet; perlu sesi yang baru saja masuk. */
    const val TOKEN = "/api/kirim-token"
    /** Pantauan: hasil cek, Temuan awal, dan kaitan laporan dengan pesannya. Website lama belum punya, jadi [CHECK] yang dipakai. */
    const val WATCH = "/api/bc/pantau?hp=1"
    const val CHECK = "/api/bc/sheet/cek"
    const val EARLY = "/api/bc/temuan"
    const val EARLY_WRITE = "/api/bc/temuan/tulis"
    const val UNDO_DECISION = "/api/bc/keputusan/urung"
    private const val CHAT = "/api/bc/chat"
    const val ANSWER = "/api/bc/sheet/jawab"
    const val SETUP = "/api/bc/sheet/atur"
    const val AGAIN = "/api/bc/sheet/ulang"
    const val PICK = "/api/bc/sheet/pilih"
    private const val LESSONS = "/api/bc/sheet/pelajaran"
    private const val DAY = "/api/bc/sheet/laporan"
    private const val READY = "/api/bc/rfu"
    private const val REPORTS = "/api/bc/semua"
    private const val SEARCH = "/api/bc/cari"

    /** Pesan grup yang belum pasti, dan jawabannya. */
    const val ASKED = "/api/bc/kotak/cek"
    const val REPLY = "/api/bc/kotak/jawab"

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

    /** Baris RFU per tanggal dengan pesan grupnya; [date] null = tanggal terbaru di sheet. */
    fun ready(date: String?): String = READY + on(date)

    /** Semua laporan grup satu tanggal shift. */
    fun reports(date: String?): String = REPORTS + on(date)

    /** Riwayat satu unit atau satu kata dari sheet dan chat grup. */
    fun search(query: String): String = SEARCH + "?q=" + java.net.URLEncoder.encode(query.trim(), "UTF-8")

    private fun on(date: String?): String = if (date.isNullOrEmpty()) "" else "?tanggal=" + java.net.URLEncoder.encode(date, "UTF-8")

    /** Keputusan satu baris RFU sesudah chatnya dibaca: 1 = memang Ready, -1 = belum Ready, 0 = dicabut. [key] = [ReadyRow.id]. */
    fun decideReady(key: String, unit: String, report: String, ready: Int): String = Json.write(mapOf("id" to key, "jawab" to "rfu", "ya" to ready, "unit" to unit, "no" to report))

    /** Menjawab satu pertanyaan dari [ASKED]. */
    fun reply(asked: AskedMessage, question: AskQuestion, answer: Map<*, *>): String = Json.write(mapOf("id" to asked.id, "versi" to asked.version, "i" to question.index, "j" to answer))

    fun unitAnswer(unit: String): Map<String, Any> = mapOf("unit" to listOf(unit))

    /** Pesan ini bukan laporan. Laporan yang dibuat dari pesan ini ikut dikeluarkan, dan bisa dimasukkan lagi dengan [again]. */
    fun drop(id: String, version: Long? = null): String = Json.write(buildMap { put("id", id); if (version != null) put("versi", version); put("bukan", true) })

    fun again(id: String, version: Long? = null): String = Json.write(buildMap { put("id", id); if (version != null) put("versi", version); put("i", 0); put("j", mapOf("ulang" to 1)) })

    /** [label] = tulisan di tombolnya. Kesimpulan sistem saat itu ikut dicatat website bersama keputusannya. */
    fun answer(finding: Finding, answer: SheetAnswer, label: String = "", form: EarlyForm? = null): String = if (answer == SheetAnswer.READY_AFTER_ALL) decideReady(finding.rfuKey.orEmpty(), finding.unit, "", 1) else Json.write(
        buildMap {
            put("id", finding.id)
            put("no", finding.report?.no.orEmpty())
            put("kunci", finding.maybe?.key.orEmpty())
            put("jawab", answer.key)
            if (answer.follow) put("ikut", true)
            put("unit", finding.unit)
            put("usul", concluded(finding))
            put("masalah", finding.report?.problem.orEmpty())
            put("masalahSheet", finding.row?.problem.orEmpty())
            if (label.isNotEmpty()) put("kata", label)
            if (form != null) putForm(form)
        }
    )

    private fun concluded(f: Finding): String = listOfNotNull(f.kind.title, f.trust?.key).joinToString(" · ") + (f.notes.firstOrNull()?.let { ": $it" } ?: "")

    private fun MutableMap<String, Any>.putForm(form: EarlyForm) {
        put("jadi", form.wait.key)
        put("ditanya", form.asked.trim())
        put("alasan", form.note.trim())
        put("ingat", form.remind)
    }

    /** Mengubah yang ditunggu sebuah Temuan awal. */
    fun wait(no: String, form: EarlyForm): String = Json.write(buildMap { put("no", no); putForm(form) })

    /**
     * Memutuskan sebuah Temuan awal, atau menyatakan sebuah laporan bukan BD. [start] hanya untuk [EarlyEnd.BD]; kosong = jam kejadian aslinya. [into] =
     * nomor BD yang sama. [force] = tetap BD kedua walau unitnya masih punya BD lain.
     */
    fun end(no: String, end: EarlyEnd, start: String = "", into: String = "", force: Boolean = false, finding: Finding? = null): String = Json.write(
        buildMap {
            put("no", no)
            put("jadi", end.key)
            if (start.isNotEmpty()) put("jam", start)
            if (into.isNotEmpty()) put("ke", into)
            if (force) put("paksa", true)
            if (finding != null) {
                put("temuan", finding.id)
                put("k", finding.kind.key)
                put("usul", concluded(finding))
            }
        }
    )

    /** Kabar lewat radio atau telepon, yang tidak ada pesannya di grup. */
    fun write(unit: String, problem: String, place: String, start: String, form: EarlyForm): String = Json.write(
        buildMap { put("unit", unit.trim()); put("problem", problem.trim()); put("posisi", place.trim()); put("jam", start.trim()); putForm(form) }
    )

    fun undoDecision(id: Long): String = Json.write(mapOf("id" to id))

    /** Semua pesan grup untuk satu unit di sekitar laporan [no], dari semua grup. */
    fun chat(unit: String, no: String?): String = CHAT + "?unit=" + java.net.URLEncoder.encode(unit, "UTF-8") + (no?.takeIf { it.isNotEmpty() }?.let { "&no=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: "")

    /** [id] "*" = semua yang pernah dinyatakan benar. */
    fun undo(id: String): String = Json.write(mapOf("id" to id, "jawab" to SheetAnswer.UNDO.key))

    /** [tab] hanya berlaku bila [byMonth] false. [units] = link file UPDATE UNIT; null = tidak diubah. */
    fun setup(link: String, byMonth: Boolean, tab: String, units: String? = null): String =
        Json.write(buildMap {
            put("link", link.trim())
            if (units != null) put("uu", units.trim())
            put("mode", if (byMonth) "bulan" else "tetap")
            if (!byMonth) put("tab", tab.trim())
        })

    /** [column] "komponen" atau "code". */
    fun pick(report: String, column: String, value: String): String = Json.write(mapOf("no" to report, column to value))

    fun lessons(after: String?, peopleAt: Long): String = LESSONS + "?orang=$peopleAt" + (after?.let { "&sesudah=$it" } ?: "")

    /** Isi sheet satu tanggal; [date] null = tanggal terbaru. [version] = penanda isi yang sudah ada di HP. */
    fun day(version: String?, date: String?): String = DAY + "?v=" + version.orEmpty() + (date?.let { "&tanggal=$it" } ?: "")

    // ------------------------------------------------------------------ jawaban

    fun readEarly(status: Int, body: String): SheetReply<EarlyReply> {
        val o = objectOf(body)
        val other = (o?.get("ada") as? Map<*, *>)?.get("no") as? String
        if (status == 409 && other != null) return SheetReply.Ok(EarlyReply.Same(other, o["galat"] as? String ?: "Kejadian yang sama?"))
        return read(status, body) { EarlyReply.Done((objectOf(it)?.get("teks") as? String).orEmpty()) }
    }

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
