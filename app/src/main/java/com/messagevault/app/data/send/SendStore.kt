package com.messagevault.app.data.send

import android.content.Context
import android.util.AtomicFile
import com.messagevault.app.core.Json
import com.messagevault.app.core.send.SendLink
import com.messagevault.app.core.send.SentMark
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Sambungan ke server Base Control dan catatan laporan yang sudah sampai di sana. Terenkripsi di penyimpanan privat aplikasi; tidak pernah ikut
 * cadangan arsip maupun aplikasi yang dibagikan. Password tidak disimpan, yang ada hanya token yang khusus untuk mengirim.
 */
class SendStore(context: Context, private val crypto: CryptoManager, folder: String = "kirim") {
    private val dir = File(context.filesDir, folder)
    private val linkFile = AtomicFile(File(dir, "sambungan.bin"))
    private val marksFile = AtomicFile(File(dir, "terkirim.bin"))
    private val mutex = Mutex()
    private var device: String? = null

    /** Catatannya hanya berlaku untuk server ini. */
    private var marksAddress: String? = null

    private val _loaded = MutableStateFlow(false)
    private val _link = MutableStateFlow<SendLink?>(null)
    private val _marks = MutableStateFlow<Map<Long, SentMark>>(emptyMap())

    /** False selama berkasnya belum dibuka. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** Null = belum tersambung. */
    val link: StateFlow<SendLink?> = _link.asStateFlow()

    /** Laporan yang pernah dikirim, per nomor laporan. Tetap ada sesudah sambungannya diputuskan. */
    val marks: StateFlow<Map<Long, SentMark>> = _marks.asStateFlow()

    suspend fun load() = locked { }

    /** Pengenal pemasangan ini, dibuat acak; bukan nomor HP maupun nomor seri. */
    suspend fun device(): String = locked { device ?: newDevice() }

    suspend fun connect(link: SendLink) = locked {
        if (marksAddress != link.address) {
            marksAddress = link.address
            _marks.value = emptyMap()
            saveMarks()
        }
        _link.value = link
        saveLink()
    }

    /** Mengubah keadaan sambungannya; tidak berbuat apa-apa bila sudah diputuskan, atau sudah tersambung ke server lain. */
    suspend fun update(of: SendLink, edit: (SendLink) -> SendLink) = locked {
        val old = _link.value?.takeIf { it.address == of.address && it.token == of.token } ?: return@locked
        val new = edit(old)
        if (new == old) return@locked
        _link.value = new
        saveLink()
    }

    /** Hanya bila catatannya masih untuk server [of]: sesudah semuanya dihapus, jawaban yang terlambat datang tidak menulis apa-apa. */
    suspend fun putMarks(of: SendLink, marks: Map<Long, SentMark>) = locked {
        if (marksAddress != of.address || marks == _marks.value) return@locked
        _marks.value = marks
        saveMarks()
    }

    suspend fun disconnect() = locked {
        _link.value = null
        saveLink()
    }

    /** Hapus seluruh arsip: sambungan, catatan, dan pengenal pemasangannya ikut hilang. */
    suspend fun clear() = locked {
        withContext(Dispatchers.IO) {
            linkFile.delete()
            marksFile.delete()
        }
        device = null
        marksAddress = null
        _link.value = null
        _marks.value = emptyMap()
    }

    private suspend fun <T> locked(block: suspend () -> T): T = mutex.withLock {
        if (!_loaded.value) read()
        block()
    }

    private suspend fun read() = withContext(Dispatchers.IO) {
        text(linkFile, Field.SEND_LINK)?.let { t ->
            val o = runCatching { Json.parse(t) as? Map<*, *> }.getOrNull()
            device = o?.get("device") as? String
            _link.value = (o?.get("link") as? String)?.let(SendLink::decode)
        }
        text(marksFile, Field.SEND_MARKS)?.let { t ->
            marksAddress = t.substringBefore('\n')
            _marks.value = SentMark.decode(t.substringAfter('\n')).associateBy { it.itemId }
        }
        _loaded.value = true
    }

    /** Null bila belum ada, rusak, atau kunci enkripsinya sudah berganti: dianggap belum tersambung. */
    private fun text(file: AtomicFile, field: Field): String? = try {
        if (!file.baseFile.exists()) null
        else {
            crypto.ensureReady()
            crypto.decrypt(file.readFully(), field)
        }
    } catch (_: Exception) {
        null
    }

    private fun newDevice(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }.also { device = it }

    private suspend fun saveLink() = write(linkFile, Field.SEND_LINK, Json.write(mapOf("device" to (device ?: newDevice()), "link" to _link.value?.encode())))

    private suspend fun saveMarks() = write(marksFile, Field.SEND_MARKS, marksAddress.orEmpty() + "\n" + SentMark.encode(_marks.value.values))

    private suspend fun write(file: AtomicFile, field: Field, text: String) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val bytes = crypto.encrypt(text, field)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (_: IOException) {
            // Penyimpanan penuh: tetap berlaku di memori. Laporan yang terkirim dua kali tetap dikenali server dari pengenalnya.
            file.failWrite(stream)
        }
    }
}
