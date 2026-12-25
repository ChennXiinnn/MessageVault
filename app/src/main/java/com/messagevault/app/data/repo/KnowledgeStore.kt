package com.messagevault.app.data.repo

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import com.messagevault.app.core.Json
import com.messagevault.app.core.bd.BdComponents
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BkAdvice
import com.messagevault.app.core.bd.BkLesson
import com.messagevault.app.core.bd.BkName
import com.messagevault.app.core.bd.BkPart
import com.messagevault.app.core.bd.BkPerson
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.BdFieldLessonEntity
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pengetahuan Base Control: daftar unit, man power, lokasi, ketentuan, dan kasus log dari berkas yang dipilih pengguna.
 * Berisi nama karyawan, jadi hanya disimpan terenkripsi di penyimpanan privat aplikasi dan tidak ikut cadangan.
 */
class KnowledgeStore(private val context: Context, private val db: AppDatabase, private val crypto: CryptoManager, private val scope: CoroutineScope) {
    sealed interface State {
        data object Loading : State

        /** Belum ada berkas yang dimasukkan. */
        data object Empty : State

        /** Berkasnya tersimpan tetapi tidak bisa dibuka (kunci enkripsi berganti): perlu dimasukkan lagi. */
        data object Unreadable : State

        /** [components] null selama saran komponennya belum disiapkan; pelatihannya beberapa detik, jadi baru dijalankan saat layarnya dibuka. */
        data class Ready(
            val knowledge: BdKnowledge, val components: BdComponents?, val importedAt: Long,
            /** Nama panggilan yang orangnya dipilih pengguna sendiri: "dimas" → nama lengkapnya. */
            val nicknames: Map<String, String> = emptyMap()
        ) : State {
            fun names(sheet: BdSheet): List<BkName> = sheet.value(BdPart.MEKANIK)?.let { knowledge.names(it, sheet.unit?.type, nicknames) }.orEmpty()
        }
    }

    private val file = AtomicFile(File(File(context.filesDir, "knowledge").apply { mkdirs() }, "base-control.bin"))
    private val mutex = Mutex()
    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Daftar unitnya baru dimasukkan: laporan yang unitnya belum pasti dibaca lagi. */
    var onImported: suspend () -> Unit = {}

    /** Pengetahuannya bila sudah dimasukkan; menunggu sebentar bila berkasnya masih dibuka. */
    suspend fun current(): BdKnowledge? {
        if (_state.value == State.Loading) {
            prepare(advice = false)
            withTimeoutOrNull(4_000) { _state.first { it != State.Loading } }
        }
        return (_state.value as? State.Ready)?.knowledge
    }

    /** Membuka datanya; dengan [advice] saran komponennya ikut disiapkan. Aman dipanggil berkali-kali. */
    fun prepare(advice: Boolean = true) {
        scope.launch {
            mutex.withLock {
                if (_state.value == State.Loading) load()
                val ready = _state.value as? State.Ready
                if (advice && ready != null && ready.components == null) train(ready)
            }
        }
    }

    private suspend fun train(ready: State.Ready) = withContext(Dispatchers.Default) {
        val own = own()
        _state.value = ready.copy(components = if (ready.knowledge.hasRules) BdComponents.train(ready.knowledge, own.lessons) else null, nicknames = own.nicknames)
    }

    private suspend fun load() = withContext(Dispatchers.Default) {
        if (!file.baseFile.exists()) {
            _state.value = State.Empty
            return@withContext
        }
        val knowledge = try {
            crypto.ensureReady()
            val bytes = crypto.decryptBytes(withContext(Dispatchers.IO) { file.readFully() }, Field.BD_KNOWLEDGE)
            BdKnowledge.parse(GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            _state.value = State.Unreadable
            return@withContext
        }
        _state.value = State.Ready(knowledge, null, file.baseFile.lastModified(), own().nicknames)
    }

    /** Memasukkan berkas. Melempar [IOException] atau [Json.Invalid] dengan pesan yang bisa ditampilkan. */
    suspend fun import(uri: Uri): BdKnowledge = import(
        withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_BYTES) throw IOException("Berkasnya terlalu besar. Pilih berkas pengetahuan Base Control (.json).")
                }
                out.toByteArray()
            } ?: throw IOException("Berkasnya tidak bisa dibuka.")
        }
    )

    /** Isi berkas yang tersimpan apa adanya, untuk ikut dibagikan bersama aplikasinya; null bila belum ada. */
    suspend fun raw(): ByteArray? = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!file.baseFile.exists()) return@withContext null
            crypto.ensureReady()
            try {
                GZIPInputStream(ByteArrayInputStream(crypto.decryptBytes(file.readFully(), Field.BD_KNOWLEDGE))).use { it.readBytes() }
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun import(bytes: ByteArray): BdKnowledge = withContext(Dispatchers.Default) {
        val knowledge = BdKnowledge.parse(bytes.toString(Charsets.UTF_8))
        crypto.ensureReady()
        val packed = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(bytes) } }.toByteArray()
        val sealed = crypto.encryptBytes(packed, Field.BD_KNOWLEDGE)
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val stream = file.startWrite()
                try {
                    stream.write(sealed)
                    file.finishWrite(stream)
                } catch (e: IOException) {
                    file.failWrite(stream)
                    throw e
                }
            }
            // Datanya langsung bisa dipakai; saran komponennya menyusul begitu modelnya selesai dilatih.
            val ready = State.Ready(knowledge, null, System.currentTimeMillis(), own().nicknames)
            _state.value = ready
            scope.launch { onImported() }
            train(ready)
        }
        knowledge
    }

    suspend fun remove() = mutex.withLock {
        withContext(Dispatchers.IO) { file.delete() }
        _state.value = State.Empty
    }

    // ------------------------------------------------------------------ belajar dari pilihan pengguna

    private class Own(val lessons: List<BkLesson>, val nicknames: Map<String, String>)

    private suspend fun own(): Own = withContext(Dispatchers.IO) {
        val lessons = ArrayList<BkLesson>()
        val nicknames = HashMap<String, String>()
        for (e in db.assistantDao().fieldLessons().sortedBy { it.createdAt }) {
            if (!e.part.startsWith(PREFIX)) continue
            val fields = crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON)?.split(SEPARATOR) ?: continue
            val value = crypto.decryptOrNull(e.valueEncrypted, Field.BD_LESSON) ?: continue
            if (e.part == NAME) nicknames[fields[0]] = value
            else partOf(e.part)?.let { lessons += BkLesson(fields[0], fields.getOrNull(1).orEmpty(), fields.getOrNull(2).orEmpty(), it, value, e.createdAt) }
        }
        Own(lessons, nicknames)
    }

    private suspend fun keep(part: String, text: String, value: String, now: Long) = withContext(Dispatchers.IO) {
        db.assistantDao().putFieldLesson(
            BdFieldLessonEntity(
                textHash = textHash(crypto, text), part = part, valueEncrypted = crypto.encrypt(value, Field.BD_LESSON),
                textEncrypted = crypto.encrypt(text, Field.BD_LESSON), createdAt = now
            )
        )
    }

    /** Komponen yang dipilih pengguna untuk laporan ini. Langsung berlaku untuk laporan serupa. */
    suspend fun choose(sheet: BdSheet, problem: String?, part: BkPart, value: String, now: Long = System.currentTimeMillis()) {
        keep(PREFIX + part.name, listOf(problem.orEmpty(), sheet.value(BdPart.TINDAKAN).orEmpty(), sheet.unit?.type.orEmpty()).joinToString(SEPARATOR), value, now)
        retrain()
    }

    /** Orang yang dimaksud nama panggilan itu, dipilih pengguna; dipakai lagi untuk laporan berikutnya. */
    suspend fun chooseName(typed: String, person: BkPerson, now: Long = System.currentTimeMillis()) {
        keep(NAME, BdKnowledge.nameKey(typed).ifEmpty { return }, person.name, now)
        mutex.withLock { (_state.value as? State.Ready)?.let { _state.value = it.copy(nicknames = own().nicknames) } }
    }

    /** Melatih ulang saran komponennya dari log dan semua pilihan pengguna. */
    suspend fun retrain() = mutex.withLock {
        (_state.value as? State.Ready)?.let { train(it) }
        Unit
    }

    companion object {
        /** Awalan nama isian di tabel pelajaran, supaya tidak tercampur dengan isian laporan (BdPart). */
        const val PREFIX = "BK_"
        const val NAME = "BK_NAMA"
        const val SEPARATOR = "\u0001"
        private const val MAX_BYTES = 8 * 1024 * 1024

        internal fun textHash(crypto: CryptoManager, text: String): String = crypto.fingerprint("bk|$text")

        fun partOf(name: String): BkPart? = if (!name.startsWith(PREFIX)) null else BkPart.entries.firstOrNull { it.name == name.removePrefix(PREFIX) }

        /** Saran untuk satu lembar laporan; [problem] dari laporan ini, atau dari laporan BD unitnya bila yang ini RFU. */
        fun advise(components: BdComponents, sheet: BdSheet, problem: String?): BkAdvice? =
            components.advise(problem, sheet.value(BdPart.TINDAKAN), sheet.unit?.type, sheet.job, sheet.value(BdPart.TUNGGU))
    }
}
