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
import com.messagevault.app.core.sheet.SheetLessons
import com.messagevault.app.core.sheet.SheetLog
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

/** Yang sudah dipelajari dari Google Sheet Base Control lewat server. */
data class SheetLearned(val rows: Int, val units: Int, val people: Int, val at: Long)

/**
 * Pengetahuan Base Control: daftar unit, man power, lokasi, ketentuan, dan kasus log dari berkas yang dipilih pengguna, ditambah yang dipelajari
 * tiap hari dari Google Sheet lewat server (hanya bila pengguna menyambungkannya).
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
            val knowledge: BdKnowledge, val components: BdComponents?,
            /** 0 = belum ada berkas yang dimasukkan, semuanya dari Google Sheet. */
            val importedAt: Long,
            /** Nama panggilan yang orangnya dipilih pengguna sendiri: "dimas" → nama lengkapnya. */
            val nicknames: Map<String, String> = emptyMap(),
            val sheet: SheetLearned? = null
        ) : State {
            fun names(sheet: BdSheet): List<BkName> = sheet.value(BdPart.MEKANIK)?.let { knowledge.names(it, sheet.unit?.type, nicknames) }.orEmpty()
        }
    }

    private val folder = File(context.filesDir, "knowledge").apply { mkdirs() }
    private val file = AtomicFile(File(folder, "base-control.bin"))
    private val sheetFile = AtomicFile(File(folder, "sheet.bin"))

    /** Isi berkas yang diimpor, tanpa yang dari sheet. */
    private var imported: BdKnowledge? = null
    private var log = SheetLog()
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
        log = try {
            if (!sheetFile.baseFile.exists()) SheetLog() else SheetLog.decode(unpacked(sheetFile, Field.SHEET_LOG).toString(Charsets.UTF_8)) ?: SheetLog()
        } catch (_: Exception) {
            // Tidak terbaca (kunci berganti): dipelajari lagi dari awal.
            SheetLog()
        }
        val unreadable = try {
            imported = if (!file.baseFile.exists()) null else BdKnowledge.parse(unpacked(file, Field.BD_KNOWLEDGE).toString(Charsets.UTF_8))
            false
        } catch (_: Exception) {
            imported = null
            true
        }
        _state.value = merged(null) ?: if (unreadable) State.Unreadable else State.Empty
    }

    /** Berkas yang diimpor digabung dengan yang dari sheet; null bila keduanya belum ada. */
    private suspend fun merged(components: BdComponents?): State.Ready? {
        val knowledge = log.improve(imported) ?: return null
        val learned = if (log.isEmpty) null else SheetLearned(log.rows.size, log.units.size, log.people.size, sheetFile.baseFile.lastModified())
        return State.Ready(knowledge, components, if (imported == null) 0 else file.baseFile.lastModified(), own().nicknames, learned)
    }

    private suspend fun unpacked(from: AtomicFile, field: Field): ByteArray = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        GZIPInputStream(ByteArrayInputStream(crypto.decryptBytes(from.readFully(), field))).use { it.readBytes() }
    }

    private suspend fun write(to: AtomicFile, bytes: ByteArray, field: Field) = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        val packed = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(bytes) } }.toByteArray()
        val sealed = crypto.encryptBytes(packed, field)
        val stream = to.startWrite()
        try {
            stream.write(sealed)
            to.finishWrite(stream)
        } catch (e: IOException) {
            to.failWrite(stream)
            throw e
        }
    }

    // ------------------------------------------------------------------ belajar dari Google Sheet

    /** Yang sudah dipelajari, untuk meminta yang baru saja. */
    suspend fun sheetLog(): SheetLog = mutex.withLock {
        if (_state.value == State.Loading) load()
        log
    }

    /**
     * Menambahkan bahan belajar dari sheet. Unit, lokasi, dan karyawan baru langsung dikenali; saran komponennya dilatih lagi bila sudah pernah
     * disiapkan. [afresh] = yang lama dibuang dulu (servernya berganti, atau diperiksa ulang). Mengembalikan berapa baris yang tersimpan.
     */
    suspend fun learn(pages: List<SheetLessons>, afresh: Boolean = false): Int = withContext(Dispatchers.Default) {
        val news = mutex.withLock {
            if (_state.value == State.Loading) load()
            val before = (_state.value as? State.Ready)?.knowledge?.units?.keys.orEmpty()
            val next = pages.fold(if (afresh) SheetLog() else log) { l, p -> l.plus(p) }
            write(sheetFile, next.encode().toByteArray(Charsets.UTF_8), Field.SHEET_LOG)
            val changed = pages.any { it.rows.isNotEmpty() || it.people != null } || next.units != log.units || next.rows.size != log.rows.size || afresh
            log = next
            if (!changed) return@withLock false
            val old = _state.value as? State.Ready
            val ready = merged(old?.components) ?: return@withLock false
            _state.value = ready
            if (old?.components != null) train(ready)
            ready.knowledge.units.keys.any { it !in before }
        }
        // Laporan yang unitnya tadi belum dikenal dibaca lagi.
        if (news) scope.launch { onImported() }
        log.rows.size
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
                unpacked(file, Field.BD_KNOWLEDGE)
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun import(bytes: ByteArray): BdKnowledge = withContext(Dispatchers.Default) {
        val knowledge = BdKnowledge.parse(bytes.toString(Charsets.UTF_8))
        mutex.withLock {
            if (_state.value == State.Loading) load()
            write(file, bytes, Field.BD_KNOWLEDGE)
            imported = knowledge
            // Datanya langsung bisa dipakai; saran komponennya menyusul begitu modelnya selesai dilatih.
            val ready = merged(null)!!
            _state.value = ready
            scope.launch { onImported() }
            train(ready)
        }
        knowledge
    }

    /** Berkas yang diimpor dan yang dipelajari dari sheet. */
    suspend fun remove() = mutex.withLock {
        withContext(Dispatchers.IO) {
            file.delete()
            sheetFile.delete()
        }
        imported = null
        log = SheetLog()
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
