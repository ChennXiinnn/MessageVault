package com.messagevault.app.otak

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import com.messagevault.app.core.otak.OtakFile
import com.messagevault.app.core.otak.OtakModel
import com.messagevault.app.core.otak.OtakModels
import com.messagevault.app.core.otak.OtakPart
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Otak yang terpasang di HP ini. Otaknya tidak ikut di dalam aplikasi: berkas-berkasnya diunduh atau dikirim terpisah, dipilih pengguna di sini, diperiksa
 * sidiknya satu per satu, lalu disatukan di penyimpanan aplikasi. Karena itu pembaruan aplikasi tidak menyentuhnya, dan bagian yang rusak cukup
 * diunduh ulang sendiri. Berkas ini tidak membuka internet.
 */
class OtakShelf(private val context: Context, val models: List<OtakModel> = OtakModels.all, private val folder: File = File(context.noBackupFilesDir, "otak")) {
    /** [have] = bagian yang sudah masuk; [ready] = lengkap dan bisa dipakai; [used] = yang sedang dipilih untuk menjawab. */
    data class Item(val model: OtakModel, val have: Set<Int>, val ready: Boolean, val used: Boolean) {
        val missing: List<Int> get() = if (ready) emptyList() else (1..model.parts.size).filter { it !in have }
    }

    /** Pekerjaan yang sedang berjalan. */
    data class Work(val title: String, val done: Long, val total: Long) {
        val part: Float get() = if (total <= 0) 0f else (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
    }

    /** Hasil memasang. [used] = berkas yang isinya sudah disalin ke sini, jadi boleh dihapus; [problems] = yang tidak bisa dipakai, dalam kalimat. */
    data class Outcome(val added: List<Pair<OtakModel, Int>>, val completed: List<OtakModel>, val used: List<Uri>, val usedBytes: Long, val problems: List<String>)

    private class NotUsable(message: String) : IOException(message)

    private val resolver = context.contentResolver
    private val memory = context.getSharedPreferences("otak", Context.MODE_PRIVATE)
    private val busy = Mutex()
    private val _items = MutableStateFlow<List<Item>?>(null)

    /** Null selama belum diperiksa. */
    val items: StateFlow<List<Item>?> = _items.asStateFlow()
    private val _work = MutableStateFlow<Work?>(null)
    val work: StateFlow<Work?> = _work.asStateFlow()

    /** Bagian yang unduhannya sudah dibuka di peramban, "nama:nomor"; supaya terlihat mana yang belum diketuk. */
    private val _opened = MutableStateFlow(memory.getStringSet(OPENED, emptySet()).orEmpty().toSet())
    val opened: StateFlow<Set<String>> = _opened.asStateFlow()

    /** Ajakan memasang otak di halaman Asisten; hilang sesudah ditutup pengguna. */
    private val _invited = MutableStateFlow(!memory.getBoolean(DISMISSED, false))
    val invited: StateFlow<Boolean> = _invited.asStateFlow()

    fun dismissInvitation() {
        _invited.value = false
        memory.edit().putBoolean(DISMISSED, true).apply()
    }

    fun markOpened(m: OtakModel, part: Int) {
        _opened.value += "${m.id}:$part"
        memory.edit().putStringSet(OPENED, _opened.value).apply()
    }

    private fun whole(m: OtakModel) = File(folder, "${m.id}.gguf")
    private fun partial(m: OtakModel) = File(folder, "${m.id}.sebagian")
    private fun list(m: OtakModel) = File(folder, "${m.id}.bagian")

    private fun read(): List<Item> {
        val ready = models.filter { whole(it).length() == it.size }
        val chosen = memory.getString(CHOSEN, null).let { id -> ready.firstOrNull { it.id == id } } ?: ready.firstOrNull()
        return models.map { m -> if (m in ready) Item(m, (1..m.parts.size).toSet(), true, m === chosen) else Item(m, had(m), ready = false, used = false) }
    }

    private fun had(m: OtakModel): Set<Int> = if (!partial(m).exists()) emptySet() else
        runCatching { list(m).readText().split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..m.parts.size }.toSet() }.getOrDefault(emptySet())

    private fun publish(): List<Item> = read().also { _items.value = it }

    /** Membaca ulang isi foldernya. */
    suspend fun look(): List<Item> = withContext(Dispatchers.IO) { publish() }

    /** Otak yang dipakai menjawab, atau null bila belum ada yang lengkap. */
    suspend fun current(): Pair<OtakModel, File>? = look().firstOrNull { it.used }?.let { it.model to whole(it.model) }

    /** Berkas otak yang lengkap, untuk dibagikan lagi. */
    fun file(id: String): Pair<OtakModel, File>? = models.firstOrNull { it.id == id }?.let { m -> whole(m).takeIf { it.length() == m.size }?.let { m to it } }

    /** Tempat ingatan awal model ini, supaya soal yang selalu sama tidak dibaca ulang setiap kali dimuat. Isinya hanya petunjuk tetap, bukan obrolan. */
    fun state(m: OtakModel): File = File(folder, "${m.id}.awal")

    suspend fun choose(m: OtakModel): Unit = withContext(Dispatchers.IO) {
        memory.edit().putString(CHOSEN, m.id).apply()
        publish()
    }

    suspend fun remove(m: OtakModel): Unit = busy.withLock {
        withContext(Dispatchers.IO) {
            for (f in listOf(whole(m), partial(m), list(m), state(m))) f.delete()
            publish()
        }
    }

    /** Memori HP ini, dalam bita. */
    val totalMemory: Long by lazy { ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem }

    fun fits(m: OtakModel): Boolean = totalMemory >= m.memory && !context.getSystemService(ActivityManager::class.java).isLowRamDevice

    // =====================================================================
    // Memasang
    // =====================================================================

    /** Satu bagian yang ditemukan di dalam berkas pilihan pengguna: [skip] bita pertama bukan isinya. */
    private class Found(val model: OtakModel, val part: Int, val uri: Uri, val skip: Long)

    /**
     * Memasang dari berkas yang dipilih: bagian-bagian otak, berkas model yang utuh, atau aplikasi versi 3.0 dan 3.1 yang masih membawa otaknya di dalam.
     * Bagian yang sudah ada dilewati, jadi boleh dicicil.
     */
    suspend fun install(uris: List<Uri>): Outcome = busy.withLock {
        withContext(Dispatchers.IO) {
            val problems = ArrayList<String>()
            val found = ArrayList<Found>()
            _work.value = Work("Memeriksa berkasnya", 0, 1)
            try {
                for (u in uris.distinct()) try {
                    found += recognise(u)
                } catch (e: IOException) {
                    problems += "${name(u)}: ${e.message ?: "tidak bisa dibaca"}"
                } catch (_: SecurityException) {
                    problems += "${name(u)}: izinnya sudah berakhir, pilih lagi berkasnya"
                }
                write(found, problems)
            } finally {
                _work.value = null
                publish()
            }
        }
    }

    private suspend fun write(found: List<Found>, problems: MutableList<String>): Outcome {
        folder.mkdirs()
        val before = read().associateBy { it.model.id }
        val todo = found.filter { f -> before.getValue(f.model.id).let { !it.ready && f.part !in it.have } }.distinctBy { it.model.id to it.part }
        val need = todo.sumOf { it.model.length(it.part) } + if (todo.isEmpty()) 0 else SPARE
        val short = need - folder.usableSpace
        if (short > 0) throw IOException("Ruang HP kurang ${size(short)}. Kosongkan dulu, lalu pilih berkasnya lagi.")
        val total = todo.sumOf { it.model.length(it.part) }.coerceAtLeast(1)
        var done = 0L
        val added = ArrayList<Pair<OtakModel, Int>>()
        val failed = HashSet<Uri>()
        for (f in todo) {
            val label = "Memasang ${f.model.title}, bagian ${f.part} dari ${f.model.parts.size}"
            _work.value = Work(label, done, total)
            try {
                store(f) { n -> _work.value = Work(label, done + n, total) }
                added += f.model to f.part
            } catch (e: IOException) {
                failed += f.uri
                problems += "${name(f.uri)}: ${e.message ?: "tidak bisa dibaca"}"
            } catch (_: SecurityException) {
                failed += f.uri
                problems += "${name(f.uri)}: izinnya sudah berakhir, pilih lagi berkasnya"
            }
            done += f.model.length(f.part)
        }
        val completed = todo.map { it.model }.distinct().filter { finish(it) }
        completed.lastOrNull()?.let { memory.edit().putString(CHOSEN, it.id).apply() }
        val used = found.map { it.uri }.distinct().filter { it !in failed }
        return Outcome(added, completed, used, used.sumOf { info(it).second ?: 0L }, problems)
    }

    /** Menyalin satu bagian ke letaknya sambil menghitung sidiknya; baru dicatat sesudah cocok dan benar-benar tertulis. */
    private suspend fun store(f: Found, tick: (Long) -> Unit) {
        val m = f.model
        val length = m.length(f.part)
        val digest = MessageDigest.getInstance("SHA-256")
        val job = coroutineContext
        open(f.uri).use { input ->
            input.skipFully(f.skip)
            RandomAccessFile(partial(m), "rw").use { out ->
                out.seek(m.offset(f.part))
                val buffer = ByteArray(BUFFER)
                var at = 0L
                while (at < length) {
                    job.ensureActive()
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - at).toInt())
                    if (n < 0) throw NotUsable("belum selesai diunduh. Unduh lagi bagian ${f.part}.")
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                    at += n
                    tick(at)
                }
                if (digest.digest().joinToString("") { "%02x".format(it) } != m.parts[f.part - 1]) throw NotUsable("isinya rusak. Unduh lagi bagian ${f.part}.")
                out.fd.sync()
            }
        }
        val list = list(m)
        val fresh = File(folder, "${list.name}.baru")
        fresh.writeText((had(m) + f.part).sorted().joinToString(","))
        if (!fresh.renameTo(list)) throw IOException("tidak bisa dicatat")
    }

    private fun finish(m: OtakModel): Boolean {
        if (had(m).size != m.parts.size) return false
        val from = partial(m)
        if (from.length() != m.size || !from.renameTo(whole(m))) return false
        list(m).delete()
        state(m).delete()
        return true
    }

    private fun recognise(uri: Uri): List<Found> {
        val start = open(uri).use { it.readUpTo(OtakPart.HEAD) }
        OtakPart.read(start)?.let { h ->
            val m = models.firstOrNull { it.id == h.id && it.size == h.size && it.parts.size == h.of && h.part in 1..h.of }
                ?: throw NotUsable("otak ini untuk versi MessageVault yang lebih baru. Perbarui aplikasinya dulu.")
            return listOf(Found(m, h.part, uri, OtakPart.HEAD.toLong()))
        }
        val apk = start.size > 4 && start[0] == 'P'.code.toByte() && start[1] == 'K'.code.toByte()
        val gguf = start.size > 4 && String(start, 0, 4, Charsets.US_ASCII) == "GGUF"
        if (!apk && !gguf) throw NotUsable("bukan berkas otak MessageVault.")
        return resolver.openFileDescriptor(uri, "r")?.use { d ->
            if (!seekable(d)) throw NotUsable("simpan dulu berkasnya di HP, lalu pilih dari sana.")
            FileInputStream(d.fileDescriptor).channel.let { c ->
                val place = if (gguf) OtakFile.Place(0, c.size()) else OtakFile.find(c) ?: throw NotUsable("aplikasi ini tidak membawa otak. Yang membawa hanya versi 3.0 dan 3.1.")
                val m = models.firstOrNull { it.size == place.size } ?: throw NotUsable("otak di dalamnya tidak dikenal.")
                (1..m.parts.size).map { Found(m, it, uri, place.offset + m.offset(it)) }
            }
        } ?: throw NotUsable("tidak bisa dibuka.")
    }

    private fun seekable(d: ParcelFileDescriptor): Boolean = try {
        Os.lseek(d.fileDescriptor, 0, OsConstants.SEEK_CUR) >= 0
    } catch (_: android.system.ErrnoException) {
        false
    }

    private fun open(uri: Uri): InputStream = resolver.openInputStream(uri) ?: throw NotUsable("tidak bisa dibuka.")

    private fun InputStream.readUpTo(n: Int): ByteArray {
        val b = ByteArray(n)
        var at = 0
        while (at < n) {
            val r = read(b, at, n - at)
            if (r < 0) break
            at += r
        }
        return b.copyOf(at)
    }

    private fun InputStream.skipFully(n: Long) {
        // Kepala satu bagian dibaca saja: kiriman lewat pipa dari aplikasi lain tidak bisa dilompati.
        if (n <= OtakPart.HEAD) {
            if (readUpTo(n.toInt()).size < n) throw EOFException("berkasnya terpotong.")
            return
        }
        var left = n
        while (left > 0) {
            val s = skip(left)
            if (s > 0) left -= s else if (read() < 0) throw EOFException("berkasnya terpotong.") else left--
        }
    }

    private fun info(uri: Uri): Pair<String?, Long?> = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) to (if (c.isNull(1)) null else c.getLong(1)) else null }
    }.getOrNull() ?: (null to null)

    private fun name(uri: Uri): String = info(uri).first ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Berkasnya"

    /** Menghapus berkas unduhan yang isinya sudah dipasang. Hasilnya banyaknya yang tidak bisa dihapus dari sini. */
    suspend fun deleteDownloads(uris: List<Uri>): Int = withContext(Dispatchers.IO) { uris.count { u -> !runCatching { DocumentsContract.deleteDocument(resolver, u) }.getOrDefault(false) } }

    // =====================================================================
    // Membagikan
    // =====================================================================

    /** Menulis satu bagian, dengan kepalanya, dari otak yang terpasang. */
    private suspend fun part(m: OtakModel, part: Int, from: RandomAccessFile, out: OutputStream, tick: (Long) -> Unit) {
        out.write(OtakPart.head(m, part))
        from.seek(m.offset(part))
        val buffer = ByteArray(BUFFER)
        var left = m.length(part)
        while (left > 0) {
            coroutineContext.ensureActive()
            val n = from.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw EOFException("otaknya terpotong; pasang ulang.")
            out.write(buffer, 0, n)
            left -= n
            tick(m.length(part) - left)
        }
    }

    /** Menyimpan semua bagiannya ke folder pilihan pengguna, misalnya di kartu memori. Yang sudah ada di sana dilewati. Hasilnya banyaknya yang ditulis. */
    suspend fun export(m: OtakModel, tree: Uri): Int = busy.withLock {
        withContext(Dispatchers.IO) {
            val source = file(m.id)?.second ?: throw IOException("Otaknya belum terpasang.")
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val there = HashMap<String, Long>()
            resolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_SIZE), null, null, null
            )?.use { c -> while (c.moveToNext()) there[c.getString(0)] = c.getLong(1) }
            val todo = (1..m.parts.size).filter { there[m.fileName(it)] != m.length(it) + OtakPart.HEAD }
            val total = todo.sumOf { m.length(it) }.coerceAtLeast(1)
            var done = 0L
            try {
                RandomAccessFile(source, "r").use { from ->
                    for (p in todo) {
                        val label = "Menyimpan bagian $p dari ${m.parts.size}"
                        _work.value = Work(label, done, total)
                        val uri = DocumentsContract.createDocument(resolver, root, OtakPart.MIME, m.fileName(p)) ?: throw IOException("Foldernya tidak bisa ditulisi.")
                        try {
                            (resolver.openOutputStream(uri, "w") ?: throw IOException("Foldernya tidak bisa ditulisi.")).use { out -> part(m, p, from, out) { n -> _work.value = Work(label, done + n, total) } }
                        } catch (e: Throwable) {
                            // Berkas yang terpotong tidak ditinggalkan.
                            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                            throw e
                        }
                        done += m.length(p)
                    }
                }
            } finally {
                _work.value = null
            }
            todo.size
        }
    }

    companion object {
        private const val CHOSEN = "dipakai"
        private const val OPENED = "dibuka"
        private const val DISMISSED = "ajakan_ditutup"
        private const val BUFFER = 1 shl 20
        private const val SPARE = 300L * 1000 * 1000

        /** "2,6 GB" atau "350 MB". */
        fun size(bytes: Long): String = if (bytes >= 1_000_000_000) "%.1f GB".format(java.util.Locale.ROOT, bytes / 1e9).replace('.', ',') else "${(bytes + 999_999) / 1_000_000} MB"
    }
}
