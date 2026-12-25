package com.messagevault.app.data.net

import com.messagevault.app.core.send.InboxProtocol
import com.messagevault.app.core.send.InboxReply
import com.messagevault.app.core.send.Outgoing
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.send.ServerAddress
import com.messagevault.app.core.send.SignInReply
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

    /** Masuk sekali untuk mendapat token kirim. Password hanya dipakai di sini dan tidak disimpan. */
    suspend fun signIn(base: String, id: String, password: String, device: String, clock: (Long) -> String): SignInReply = try {
        val a = post(base, InboxProtocol.SIGN_IN, InboxProtocol.signIn(id, password, device), null)
        InboxProtocol.readSignIn(a.status, a.body, clock)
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

    private suspend fun post(base: String, path: String, body: String, token: String?): Answer = runInterruptible(Dispatchers.IO) {
        val url = URL(base + path)
        if (url.protocol != "https" && !ServerAddress.isLocal(base)) throw Unreachable(SendTrouble.INSECURE)
        val c = url.openConnection() as HttpURLConnection
        if (url.protocol == "https" && c !is HttpsURLConnection) throw Unreachable(SendTrouble.INSECURE)
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = CONNECT_MS
            c.readTimeout = READ_MS
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", app.replace(' ', '/'))
            // Kiriman jarang, jadi sambungan lama yang mungkin sudah ditutup server tidak dipakai ulang.
            c.setRequestProperty("Connection", "close")
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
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
        const val MAX_ANSWER = 512 * 1024
    }
}
