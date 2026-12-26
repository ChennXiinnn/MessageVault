package com.messagevault.app.data.repo

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.AtomicFile
import com.messagevault.app.BuildConfig
import com.messagevault.app.core.BackupCrypto
import com.messagevault.app.core.Json
import com.messagevault.app.core.share.ApkPack
import com.messagevault.app.core.share.PackField
import com.messagevault.app.core.share.PackLesson
import com.messagevault.app.core.share.SkillPack
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.BdFieldLessonEntity
import com.messagevault.app.data.db.BdLessonEntity
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.data.settings.splitList
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Yang bisa ikut saat aplikasi dibagikan; semuanya hitungan sungguhan dari HP ini. */
data class ShareContents(
    val lessons: Int, val fields: Int, val phrases: Int, val replies: Int, val words: Int,
    /** Null = pengetahuan Base Control belum dimasukkan. */
    val knowledge: String?,
    val groups: List<String>, val checked: Int, val percent: Int?, val appBytes: Long
) {
    val taught: Int get() = lessons + fields + phrases + replies + words
}

/** Pilihan pengguna di halaman Bagikan aplikasi. [password] null atau kosong = tidak dikunci. */
data class ShareOptions(val taught: Boolean = true, val knowledge: Boolean = true, val groups: Boolean = true, val password: String? = null)

/** Bekal yang dibawa aplikasi ini dari HP pengirimnya. */
sealed interface SharedSkill {
    /** Dikunci pengirimnya; dibuka dengan kata sandi darinya. */
    data object Locked : SharedSkill

    /** Sudah dipakai. [groups] = grup yang disarankan pengirim dan belum dipilih di sini; [seen] = pemberitahuannya sudah ditutup. */
    data class Applied(
        val at: Long, val lessons: Int, val fields: Int,
        /** Ejaan unit dan kata masalah yang baru di sini. */
        val terms: Int,
        /** Cara bertanya dan balasan asisten yang baru di sini. */
        val talk: Int,
        val knowledge: Boolean, val groups: List<String>, val checked: Int, val right: Int, val seen: Boolean
    ) : SharedSkill {
        val taught: Int get() = lessons + fields + terms + talk
    }
}

/**
 * Membagikan aplikasi beserta yang sudah diajarkan, dalam satu berkas APK, dan menerimanya di HP lain.
 *
 * Yang dibagikan adalah berkas aplikasi yang terpasang di HP ini, dengan bekal yang dititipkan lewat [ApkPack]. Di HP penerima, bekal itu dibaca
 * saat aplikasinya dibuka, digabung dengan yang sudah ada di sana, dan diberitahukan. Laporan, arsip pesan, dan PIN tidak pernah ikut.
 */
class SkillSharing(
    context: Context,
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val settings: SettingsRepository,
    private val bd: BdRepository,
    private val assistant: AssistantRepository,
    private val knowledge: KnowledgeStore,
    /** Berkas aplikasi yang terpasang; diganti hanya untuk pengujian. */
    private val installed: File = File(context.applicationInfo.sourceDir),
    /** Pelajaran di basis data bertambah dari luar: dibaca ulang dan dilatih. */
    private val onReceived: suspend () -> Unit
) {
    private val folder = File(context.cacheDir, "bagikan")
    private val file = AtomicFile(File(File(context.filesDir, "assistant").apply { mkdirs() }, "bekal.bin"))
    private val resolver = context.contentResolver

    /** Kemajuan membuat berkasnya, 0 sampai 1; null = tidak sedang membuat. Dengan otak bawaan, aplikasinya lebih dari 1,5 GB. */
    private val _progress = MutableStateFlow<Float?>(null)
    val progress: StateFlow<Float?> = _progress.asStateFlow()
    private val split = !context.applicationInfo.splitSourceDirs.isNullOrEmpty()
    private val mutex = Mutex()
    private val _received = MutableStateFlow<SharedSkill?>(null)
    val received: StateFlow<SharedSkill?> = _received.asStateFlow()

    // =====================================================================
    // Membagikan
    // =====================================================================

    suspend fun contents(): ShareContents = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        val fields = db.assistantDao().fieldLessons()
        val s = settings.current()
        val p = assistant.observeProgress().first()
        knowledge.prepare(advice = false)
        val known = (knowledge.state.first { it != KnowledgeStore.State.Loading } as? KnowledgeStore.State.Ready)?.knowledge
        ShareContents(
            lessons = db.bdDao().lessons().size, fields = fields.count { it.part != AssistantRepository.PHRASE && it.part != AssistantRepository.REPLY }, phrases = fields.count { it.part == AssistantRepository.PHRASE },
            replies = fields.count { it.part == AssistantRepository.REPLY },
            words = s.bdProblemWords().size + s.bdUnitPrefixes().size,
            knowledge = known?.let { "${it.units.size} unit, ${it.people.size} nama, ${it.cases.size} kasus dari log" },
            groups = chosenGroups(), checked = p.checked, percent = p.percent, appBytes = installed.length()
        )
    }

    private suspend fun chosenGroups(): List<String> = bd.observeGroupChoices().first().filter { it.selected }.map { it.title }.filter { it != ArchiveRepository.UNREADABLE }.distinct()

    private suspend fun pack(o: ShareOptions, now: Long): SkillPack {
        val s = settings.current()
        val p = assistant.observeProgress().first()
        return SkillPack(
            createdAt = now, appVersion = BuildConfig.VERSION_NAME,
            lessons = if (!o.taught) emptyList() else db.bdDao().lessons().mapNotNull { l -> crypto.decryptOrNull(l.textEncrypted, Field.BD_LESSON)?.let { PackLesson(it, l.isReport, l.intent, l.createdAt) } },
            fields = if (!o.taught) emptyList() else db.assistantDao().fieldLessons().mapNotNull { f ->
                val text = crypto.decryptOrNull(f.textEncrypted, Field.BD_LESSON) ?: return@mapNotNull null
                PackField(f.part, text, crypto.decryptOrNull(f.valueEncrypted, Field.BD_LESSON) ?: return@mapNotNull null, f.createdAt)
            },
            words = if (o.taught) s.bdExtraProblemWords else "", prefixes = if (o.taught) s.bdExtraUnitPrefixes else "",
            groups = if (o.groups) chosenGroups() else emptyList(), checked = p.checked, right = p.right,
            knowledge = if (o.knowledge) knowledge.raw() else null
        )
    }

    private suspend fun write(o: ShareOptions, now: Long, out: OutputStream) {
        val pack = pack(o, now)
        val payload = if (pack.isEmpty) null else pack.encode(o.password?.takeIf { it.isNotEmpty() }?.toCharArray())
        val total = installed.length().coerceAtLeast(1)
        val job = currentCoroutineContext()
        _progress.value = 0f
        try {
            ApkPack.write(installed, payload, out) { done ->
                job.ensureActive()
                _progress.value = (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
            }
        } finally {
            _progress.value = null
        }
    }

    private fun checkWhole() {
        if (split) throw IOException("Aplikasi ini dipasang dalam beberapa bagian, jadi tidak bisa dibagikan sebagai satu berkas.")
    }

    /** Membuat berkas aplikasinya di penyimpanan sementara, siap dibagikan. */
    suspend fun build(o: ShareOptions, now: Long = System.currentTimeMillis()): File = withContext(Dispatchers.IO) {
        checkWhole()
        crypto.ensureReady()
        mutex.withLock {
            folder.deleteRecursively()
            folder.mkdirs()
            val missing = installed.length() + SPARE - folder.usableSpace
            if (missing > 0) throw IOException("ruang HP kurang ${(missing + MB - 1) / MB} MB. Kosongkan dulu, lalu coba lagi.")
            val out = File(folder, "MessageVault-${BuildConfig.VERSION_NAME}-lengkap.apk")
            try {
                out.outputStream().use { write(o, now, it) }
            } catch (e: Throwable) {
                out.delete()
                throw e
            }
            out
        }
    }

    /** Langsung ditulis ke tempat yang dipilih pengguna, supaya ruang yang dipakai hanya sebesar satu berkas. Hasilnya nama berkasnya di sana. */
    suspend fun saveTo(uri: Uri, o: ShareOptions, now: Long = System.currentTimeMillis()): String? = withContext(Dispatchers.IO) {
        checkWhole()
        crypto.ensureReady()
        mutex.withLock {
            try {
                resolver.openOutputStream(uri, "wt")?.use { write(o, now, it) } ?: throw IOException("Tempat menyimpannya tidak bisa dibuka.")
            } catch (e: Throwable) {
                // Berkas yang terpotong tidak ditinggalkan: tidak bisa dipasang dan membingungkan.
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                throw e
            }
        }
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    /** Berkas sementara berisi pelajaran tanpa enkripsi, jadi tidak ditinggalkan lama. Yang baru saja dibagikan mungkin masih dibaca aplikasi lain. */
    fun clean(now: Long = System.currentTimeMillis()) {
        folder.listFiles()?.filter { now - it.lastModified() > KEEP_MS }?.forEach { it.delete() }
    }

    // =====================================================================
    // Menerima
    // =====================================================================

    private class Saved(val seen: String, val locked: Boolean, val applied: SharedSkill.Applied?, val knowledge: String?)

    private fun load(): Saved? = try {
        if (!file.baseFile.exists()) null
        else {
            val o = Json.parse(crypto.decryptBytes(file.readFully(), Field.PACK).toString(Charsets.UTF_8)) as Map<*, *>
            fun number(key: String) = (o[key] as? Double)?.toLong() ?: 0L
            Saved(
                o["seen"] as String, o["locked"] == true,
                if (number("at") == 0L) null else SharedSkill.Applied(
                    number("at"), number("lessons").toInt(), number("fields").toInt(), number("terms").toInt(), number("talk").toInt(), o["withKnowledge"] == true, (o["groups"] as? List<*>).orEmpty().filterIsInstance<String>(), number("checked").toInt(), number("right").toInt(), o["closed"] == true
                ),
                o["knowledge"] as? String
            )
        }
    } catch (_: Exception) {
        null
    }

    private fun save(s: Saved) {
        val a = s.applied
        val json = Json.write(
            mapOf(
                "seen" to s.seen, "locked" to s.locked, "knowledge" to s.knowledge, "at" to (a?.at ?: 0L), "lessons" to (a?.lessons ?: 0), "fields" to (a?.fields ?: 0), "terms" to (a?.terms ?: 0), "talk" to (a?.talk ?: 0),
                "withKnowledge" to (a?.knowledge == true),
                "groups" to a?.groups.orEmpty(), "checked" to (a?.checked ?: 0), "right" to (a?.right ?: 0), "closed" to (a?.seen == true)
            )
        )
        val bytes = crypto.encryptBytes(json.toByteArray(), Field.PACK)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
    }

    private fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Dipanggil saat aplikasi dibuka: bekal yang belum pernah diterima langsung dipakai. */
    suspend fun receive(now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            crypto.ensureReady()
            val saved = load()
            val payload = try {
                ApkPack.read(installed)
            } catch (_: IOException) {
                null
            }
            if (payload == null || hash(payload) == saved?.seen) {
                _received.value = saved?.let { if (it.locked) SharedSkill.Locked else it.applied }
                return@withLock
            }
            if (SkillPack.isLocked(payload)) {
                save(Saved(hash(payload), locked = true, applied = null, knowledge = saved?.knowledge))
                _received.value = SharedSkill.Locked
            } else apply(SkillPack.decode(payload), hash(payload), saved?.knowledge, now)
        }
    }

    /** Membuka bekal yang dikunci. Melempar [BackupCrypto.WrongPasswordException] bila kata sandinya salah. */
    suspend fun unlock(password: String, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            crypto.ensureReady()
            val payload = ApkPack.read(installed) ?: return@withLock
            apply(SkillPack.decode(payload, password.toCharArray()), hash(payload), load()?.knowledge, now)
        }
    }

    /** Digabung dengan yang sudah ada di HP ini; bila bertentangan, pelajaran HP ini yang dipakai. */
    private suspend fun apply(pack: SkillPack, seen: String, knowledgeBefore: String?, now: Long) {
        val bdDao = db.bdDao()
        val dao = db.assistantDao()
        var lessons = 0
        val known = bdDao.lessons().map { it.textHash }.toHashSet()
        for (l in pack.lessons) {
            val hash = BdRepository.textHash(crypto, l.text)
            if (!known.add(hash)) continue
            bdDao.putLesson(BdLessonEntity(textHash = hash, isReport = l.report, textEncrypted = crypto.encrypt(l.text, Field.BD_LESSON), createdAt = l.at.coerceIn(1, now), intent = l.intent))
            lessons++
        }
        if (lessons > 0) bdDao.trimLessons(BdRepository.MAX_LESSONS)
        var fields = 0
        var talk = 0
        val knownFields = dao.fieldLessons().map { it.textHash to it.part }.toHashSet()
        for (f in pack.fields) {
            val hash = if (f.part.startsWith(KnowledgeStore.PREFIX)) KnowledgeStore.textHash(crypto, f.text) else BdRepository.textHash(crypto, f.text)
            if (!knownFields.add(hash to f.part)) continue
            dao.putFieldLesson(BdFieldLessonEntity(textHash = hash, part = f.part, valueEncrypted = crypto.encrypt(f.value, Field.BD_LESSON), textEncrypted = crypto.encrypt(f.text, Field.BD_LESSON), createdAt = f.at.coerceIn(1, now)))
            if (f.part == AssistantRepository.PHRASE || f.part == AssistantRepository.REPLY) talk++ else fields++
        }
        val s = settings.current()
        val ownUnits = s.bdUnitPrefixes().map { it.substringBefore('=') }
        val terms = splitList(pack.words).count { it !in s.bdProblemWords() } + splitList(pack.prefixes).count { it.substringBefore('=') !in ownUnits }
        if (pack.words.isNotBlank()) settings.setBdExtraProblemWords(s.bdExtraProblemWords + ", " + pack.words)
        // Ejaan unit yang sudah diajarkan di HP ini tidak diganti artinya.
        if (pack.prefixes.isNotBlank()) settings.setBdExtraUnitPrefixes(splitList(pack.prefixes).fold(s.bdUnitPrefixes()) { own, e -> if (own.any { it.substringBefore('=') == e.substringBefore('=') }) own else own + e }.joinToString(", "))
        // Pengetahuan yang dimasukkan sendiri di HP ini tidak diganti; yang dulu datang dari pengirim diperbarui.
        var from = knowledgeBefore
        val own = knowledge.raw()
        val replace = pack.knowledge != null && (own == null || hash(own) == knowledgeBefore)
        if (replace) try {
            knowledge.import(pack.knowledge!!)
            from = hash(pack.knowledge)
        } catch (_: Exception) {
            // Pengetahuannya rusak: pelajarannya tetap dipakai.
        }
        val chosen = chosenGroups().toSet()
        val applied = SharedSkill.Applied(now, lessons, fields, terms, talk, replace && from != knowledgeBefore, pack.groups.filter { it !in chosen }, pack.checked, pack.right, seen = false)
        save(Saved(seen, locked = false, applied = applied, knowledge = from))
        _received.value = applied
        if (applied.taught > 0) onReceived()
    }

    /** Pemberitahuannya sudah dibaca. */
    suspend fun close(): Unit = change { it.copy(seen = true) }

    /** Grup yang disarankan sudah dipilih. */
    suspend fun chose(name: String): Unit = change { it.copy(groups = it.groups - name) }

    private suspend fun change(edit: (SharedSkill.Applied) -> SharedSkill.Applied) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saved = load() ?: return@withLock
            val applied = saved.applied?.let(edit) ?: return@withLock
            save(Saved(saved.seen, saved.locked, applied, saved.knowledge))
            _received.value = applied
        }
    }

    /** Ikut "Hapus seluruh arsip". Bekal yang sama tidak diterima lagi, supaya yang dihapus tidak kembali sendiri. */
    suspend fun forget(): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            folder.deleteRecursively()
            file.delete()
            val payload = runCatching { ApkPack.read(installed) }.getOrNull()
            if (payload != null) save(Saved(hash(payload), locked = false, applied = null, knowledge = null))
            _received.value = null
        }
    }

    companion object {
        const val MIME = "application/vnd.android.package-archive"
        private const val KEEP_MS = 3_600_000L
        private const val MB = 1024L * 1024
        private const val SPARE = 100 * MB
    }
}
