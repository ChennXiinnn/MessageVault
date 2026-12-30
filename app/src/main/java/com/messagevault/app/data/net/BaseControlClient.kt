package com.messagevault.app.data.net

import com.messagevault.app.core.send.InboxProtocol
import com.messagevault.app.core.send.InboxReply
import com.messagevault.app.core.send.Outgoing
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.send.ServerAddress
import com.messagevault.app.core.send.SignInReply
import com.messagevault.app.core.sheet.AskedMessage
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.EarlyReply
import com.messagevault.app.core.sheet.ReadyDay
import com.messagevault.app.core.sheet.ReportDay
import com.messagevault.app.core.sheet.SearchResult
import com.messagevault.app.core.sheet.SheetCheck
import com.messagevault.app.core.sheet.SheetDay
import com.messagevault.app.core.sheet.SheetDayAnswer
import com.messagevault.app.core.sheet.SheetLessons
import com.messagevault.app.core.sheet.SheetProtocol
import com.messagevault.app.core.sheet.SheetReply
import com.messagevault.app.core.sheet.SheetSetup
import com.messagevault.app.core.sheet.SheetSnapshot
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * SATU-SATUNYA tempat di aplikasi ini yang membuka sambungan internet, dan tujuannya hanya server Base Control yang alamatnya ditulis dan disetujui
 * pengguna (NetworkGuardTest menggagalkan build bila ada berkas lain yang melakukannya).
 *
 * - selalu https; http hanya untuk komputer itu sendiri (localhost), untuk pengujian;
 * - tidak mengikuti pengalihan ke alamat lain, tidak menyimpan cookie atau cache;
 * - isi kiriman, password, dan token tidak pernah ditulis ke log.
 */
class BaseControlClient(private val app: String) {
    private class Answer(val status: Int, val body: String)

    /** Tidak sampai ke server, atau jawabannya tidak bisa dibaca. */
    private class Unreachable(val trouble: SendTrouble) : IOException(trouble.title)

    /**
     * Masuk sekali untuk mendapat token kirim yang juga boleh membuka Cek sheet. Server lama hanya memberi token kirim. Password hanya dipakai di
     * sini dan tidak disimpan.
     */
    suspend fun signIn(base: String, id: String, password: String, device: String, clock: (Long) -> String): SignInReply = try {
        val a = post(base, InboxProtocol.SIGN_IN, InboxProtocol.signIn(id, password, device), null)
        val reply = InboxProtocol.readSignIn(a.status, a.body, clock)
        if (reply is SignInReply.Ok) {
            val b = post(base, SheetProtocol.TOKEN, SheetProtocol.token(), reply.session)
            SheetProtocol.readToken(b.status, b.body)?.let { reply.copy(token = it.value, expiresAt = it.expiresAt, sheet = it.sheet) } ?: reply
        } else reply
    } catch (e: Unreachable) {
        SignInReply.Refused(
            when (e.trouble) {
                SendTrouble.OFFLINE -> "Servernya tidak bisa dihubungi. Periksa internet HP dan alamat servernya."
                SendTrouble.INSECURE -> "Sambungannya tidak aman: sertifikat servernya tidak dikenali, jadi password tidak dikirim. Periksa alamatnya, serta tanggal dan jam HP."
                else -> "Alamat ini tidak menjawab seperti server Base Control. Periksa lagi alamatnya."
            }
        )
    }

    /** Daftar kosong hanya memeriksa apakah kotak masuknya sudah siap. */
    suspend fun send(base: String, token: String, messages: List<Outgoing>): InboxReply = try {
        val a = post(base, InboxProtocol.INBOX, InboxProtocol.inbox(app, messages), token)
        InboxProtocol.readInbox(a.status, a.body)
    } catch (e: Unreachable) {
        InboxReply.Failed(e.trouble)
    }

    /** Menghapus token ini di server. Gagal pun tidak apa-apa: di HP tokennya tetap dibuang. */
    suspend fun signOut(base: String, token: String) {
        try {
            post(base, InboxProtocol.SIGN_OUT, "{}", token)
        } catch (_: Unreachable) {
        }
    }

    // ------------------------------------------------------------------ Cek sheet

    /** Website yang belum punya Pantauan dijawab dengan hasil Cek sheet-nya. */
    suspend fun check(base: String, token: String): SheetReply<SheetSnapshot> {
        val r = sheet(base, SheetProtocol.WATCH, null, token, read = SheetSnapshot::parse)
        return if (r is SheetReply.Failed && r.trouble == SendTrouble.NOT_READY) sheet(base, SheetProtocol.CHECK, null, token, read = SheetSnapshot::parse) else r
    }

    /** Semua pesan grup untuk satu unit di sekitar laporan [no]. */
    suspend fun chat(base: String, token: String, unit: String, no: String?): SheetReply<List<ChatQuote>> = sheet(base, SheetProtocol.chat(unit, no), null, token, read = ChatQuote::list)

    /** Menyimpan, mengubah, atau memutuskan Temuan awal. */
    suspend fun early(base: String, token: String, body: String): SheetReply<EarlyReply> = try {
        val a = post(base, SheetProtocol.EARLY, body, token)
        SheetProtocol.readEarly(a.status, a.body)
    } catch (e: Unreachable) {
        SheetReply.Failed(e.trouble)
    }

    suspend fun writeEarly(base: String, token: String, body: String): SheetReply<Unit> = sheet(base, SheetProtocol.EARLY_WRITE, body, token) { }

    suspend fun undoDecision(base: String, token: String, id: Long): SheetReply<Unit> = sheet(base, SheetProtocol.UNDO_DECISION, SheetProtocol.undoDecision(id), token) { }

    /** Jawaban satu temuan; hasilnya yang disamakan di laporannya. */
    suspend fun answer(base: String, token: String, body: String): SheetReply<List<String>> = sheet(base, SheetProtocol.ANSWER, body, token, read = SheetProtocol::changed)

    suspend fun setup(base: String, token: String, body: String): SheetReply<SheetSetup> = sheet(base, SheetProtocol.SETUP, body, token, read = SheetCheck::parseSetup)

    /** Meminta jembatannya membaca sheet lagi. */
    suspend fun readAgain(base: String, token: String): SheetReply<Unit> = sheet(base, SheetProtocol.AGAIN, "{}", token) { }

    /** Komponen atau CODE yang dipilih untuk satu laporan. */
    suspend fun pick(base: String, token: String, body: String): SheetReply<Unit> = sheet(base, SheetProtocol.PICK, body, token) { }

    /** Baris sheet yang berubah sejak [after], untuk dipelajari asisten. */
    suspend fun lessons(base: String, token: String, after: String?, peopleAt: Long): SheetReply<SheetLessons> = sheet(base, SheetProtocol.lessons(after, peopleAt), null, token, read = SheetLessons::parse)

    // ------------------------------------------------------------------ Pantauan per tanggal

    /** Baris RFU satu tanggal dengan pesan grup yang mengatakannya; [date] null = tanggal terbaru di sheet. */
    suspend fun ready(base: String, token: String, date: String?): SheetReply<ReadyDay> = sheet(base, SheetProtocol.ready(date), null, token, read = ReadyDay::parse)

    suspend fun reports(base: String, token: String, date: String?): SheetReply<ReportDay> = sheet(base, SheetProtocol.reports(date), null, token, read = ReportDay::parse)

    suspend fun search(base: String, token: String, query: String): SheetReply<SearchResult> = sheet(base, SheetProtocol.search(query), null, token, read = SearchResult::parse)

    /** Pesan grup yang belum pasti, jadi menunggu jawaban pengguna. */
    suspend fun asked(base: String, token: String): SheetReply<List<AskedMessage>> = sheet(base, SheetProtocol.ASKED, null, token, read = AskedMessage::list)

    /** Jawaban apa adanya, supaya pertanyaan berikutnya bisa dibaca. */
    suspend fun reply(base: String, token: String, body: String): SheetReply<String> = sheet(base, SheetProtocol.REPLY, body, token) { it }

    // ------------------------------------------------------------------ menu Laporan: isi sheet

    /** [version] = penanda isi yang sudah ada di HP. [date] null = tanggal terbaru di sheet. Ditanyakan terus selama layarnya terbuka, jadi sambungannya dipakai ulang. */
    suspend fun day(base: String, token: String, version: String?, date: String?): SheetReply<SheetDayAnswer> = sheet(base, SheetProtocol.day(version, date), null, token, keep = true, read = SheetDayAnswer::parse)

    suspend fun days(base: String, token: String): SheetReply<List<Pair<String, Int>>> = sheet(base, SheetProtocol.DAYS, null, token, read = SheetDay::days)

    private suspend fun <T : Any> sheet(base: String, path: String, body: String?, token: String, keep: Boolean = false, read: (String) -> T?): SheetReply<T> = try {
        val a = post(base, path, body, token, keep)
        withContext(Dispatchers.Default) { SheetProtocol.read(a.status, a.body, read) }
    } catch (e: Unreachable) {
        SheetReply.Failed(e.trouble)
    }

    /** [body] null = hanya membaca (GET). */
    private suspend fun post(base: String, path: String, body: String?, token: String?, keep: Boolean = false): Answer = runInterruptible(Dispatchers.IO) {
        val url = URL(base + path)
        if (url.protocol != "https" && !ServerAddress.isLocal(base)) throw Unreachable(SendTrouble.INSECURE)
        val c = url.openConnection() as HttpURLConnection
        if (url.protocol == "https" && c !is HttpsURLConnection) throw Unreachable(SendTrouble.INSECURE)
        try {
            c.requestMethod = if (body == null) "GET" else "POST"
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = CONNECT_MS
            c.readTimeout = READ_MS
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", app.replace(' ', '/'))
            // Kiriman jarang, jadi sambungan lama yang mungkin sudah ditutup server tidak dipakai ulang.
            if (!keep) c.setRequestProperty("Connection", "close")
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = c.responseCode
            Answer(status, (if (status >= 400) c.errorStream else c.inputStream)?.use(::limited).orEmpty())
        } catch (e: Unreachable) {
            throw e
        } catch (e: IOException) {
            throw Unreachable(if (untrusted(e)) SendTrouble.INSECURE else SendTrouble.OFFLINE)
        } finally {
            c.disconnect()
        }
    }

    private fun limited(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toString("UTF-8")
            if (out.size() + n > MAX_ANSWER) throw Unreachable(SendTrouble.NOT_SERVER)
            out.write(buffer, 0, n)
        }
    }

    /** Sertifikatnya memang ditolak, bukan sekadar sambungan yang putus di tengah jalan. */
    private fun untrusted(e: Throwable): Boolean =
        e is SSLPeerUnverifiedException || e is SSLHandshakeException && generateSequence<Throwable>(e) { it.cause }.take(8).any { it is CertificateException || it is CertPathValidatorException }

    private companion object {
        const val CONNECT_MS = 10_000
        const val READ_MS = 20_000
        const val MAX_ANSWER = 1024 * 1024
    }
}
