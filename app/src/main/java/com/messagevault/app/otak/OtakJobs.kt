package com.messagevault.app.otak

import android.net.Uri
import com.messagevault.app.core.otak.OtakModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Pekerjaan panjang di halaman Otak asisten. Berjalan terus walau halamannya ditutup, dan kabarnya tetap tertulis di sana saat dibuka lagi. */
class OtakJobs(private val scope: CoroutineScope, private val shelf: OtakShelf, private val client: OtakClient) {
    /** [used] = berkas unduhan yang isinya sudah dipasang dan boleh dihapus, sebesar [bytes]. */
    data class Note(val text: String, val ok: Boolean, val used: List<Uri> = emptyList(), val bytes: Long = 0)

    private var job: Job? = null
    private val _note = MutableStateFlow<Note?>(null)
    val note: StateFlow<Note?> = _note.asStateFlow()

    private fun run(failure: String, block: suspend () -> Note?) {
        if (job?.isActive == true) return
        _note.value = null
        job = scope.launch {
            _note.value = try {
                block()
            } catch (e: CancellationException) {
                _note.value = Note("Dihentikan. Yang sudah selesai tetap tersimpan.", ok = true)
                throw e
            } catch (e: Exception) {
                Note("$failure: ${e.message ?: e.javaClass.simpleName}", ok = false)
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun install(uris: List<Uri>) {
        if (uris.isEmpty()) return
        run("Belum terpasang") {
            val o = shelf.install(uris)
            if (o.completed.isNotEmpty()) {
                client.changed()
                // Langsung disiapkan, supaya obrolan pertamanya tidak menunggu.
                client.warm()
            }
            Note(sentence(o), o.problems.isEmpty(), o.used, o.usedBytes)
        }
    }

    private fun sentence(o: OtakShelf.Outcome): String {
        val lines = ArrayList<String>()
        for (m in o.completed) lines += "${m.title} terpasang dan langsung dipakai."
        for (m in o.added.map { it.first }.distinct().filter { it !in o.completed }) {
            val missing = shelf.items.value?.firstOrNull { it.model === m }?.missing.orEmpty()
            lines += "${o.added.count { it.first === m }} bagian ${m.title} masuk. Masih kurang bagian ${numbers(missing)}."
        }
        if (o.added.isEmpty() && o.problems.isEmpty()) lines += "Semua bagian itu sudah ada di sini."
        return (lines + o.problems).joinToString("\n")
    }

    fun export(m: OtakModel, tree: Uri) = run("Gagal menyimpan") {
        val n = shelf.export(m, tree)
        Note(if (n == 0) "Semua bagiannya sudah ada di folder itu." else "$n berkas ${m.title} tersimpan di folder itu. Kirim semuanya; satu bagian saja tidak cukup.", ok = true)
    }

    fun choose(m: OtakModel) = run("Gagal mengganti") {
        shelf.choose(m)
        client.changed()
        client.warm()
        null
    }

    fun remove(m: OtakModel) = run("Gagal menghapus") {
        client.rest()
        shelf.remove(m)
        client.changed()
        Note("${m.title} dihapus dari HP ini.", ok = true)
    }

    fun deleteDownloads() {
        val n = _note.value ?: return
        run("Gagal menghapus") {
            val left = shelf.deleteDownloads(n.used)
            if (left == 0) Note("Berkas unduhannya sudah dihapus.", ok = true) else Note("$left berkas tidak bisa dihapus dari sini. Hapus lewat aplikasi File Saya, folder Unduhan.", ok = false)
        }
    }

    companion object {
        /** "2, 4, dan 5". */
        fun numbers(list: List<Int>): String = if (list.size < 2) list.joinToString("") else list.dropLast(1).joinToString(", ") + (if (list.size > 2) "," else "") + " dan ${list.last()}"
    }
}
