package com.messagevault.app.data.repo

import android.content.Context
import android.util.AtomicFile
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdPlaces
import com.messagevault.app.core.bd.BdUnitBook
import com.messagevault.app.core.bd.BdUnitNote
import com.messagevault.app.core.bd.BkPlace
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Tempat menyimpan [BdUnitBook]: posisi dan HM terakhir tiap unit menurut pesan grup yang dibaca. Terenkripsi di penyimpanan privat aplikasi dan
 * ikut terhapus bersama seluruh arsip. Isinya turunan dari arsip pesan, jadi yang belum sempat ditulis saat aplikasinya dihentikan Android dibaca
 * ulang dari sana ([BdRepository.fillUnitBook]).
 */
class UnitBookStore(context: Context, private val crypto: CryptoManager, private val scope: CoroutineScope, name: String = "unit.bin") {
    private val file = AtomicFile(File(File(context.filesDir, "assistant").apply { mkdirs() }, name))
    private val mutex = Mutex()
    private val _book = MutableStateFlow<BdUnitBook?>(null)
    private var saving: Job? = null

    /** Null selama berkasnya masih dibuka. */
    val book: StateFlow<BdUnitBook?> = _book.asStateFlow()

    @Volatile
    private var improved: Triple<BdKnowledge, BdUnitBook, BdKnowledge>? = null

    @Volatile
    private var spots: Triple<BdKnowledge?, Int, BdPlaces>? = null

    @Volatile
    private var named: Triple<BdPlaces, Set<String>, BdPlaces>? = null

    suspend fun current(): BdUnitBook = _book.value ?: mutex.withLock { load() }

    private suspend fun load(): BdUnitBook = _book.value ?: withContext(Dispatchers.IO) {
        try {
            if (!file.baseFile.exists()) BdUnitBook.EMPTY
            else {
                crypto.ensureReady()
                BdUnitBook.decode(crypto.decryptBytes(file.readFully(), Field.UNIT_BOOK).toString(Charsets.UTF_8))
            }
        } catch (_: Exception) {
            // Kunci enkripsinya berganti atau berkasnya rusak: diisi ulang dari arsip pesan.
            BdUnitBook.EMPTY
        }
    }.also { _book.value = it }

    /** Mencatat isi satu pesan; [notes] kosong menghapus catatan pesan itu (isinya diedit pengirimnya). */
    suspend fun record(notes: List<BdUnitNote>, at: Long, sender: String, group: String, groupId: Long, messageId: Long) = change { it.with(notes, at, sender, group, groupId, messageId) }

    suspend fun forgetGroup(groupId: Long) = change { it.withoutGroup(groupId) }

    suspend fun trim(before: Long) = change { it.trimmed(before) }

    private suspend fun change(edit: (BdUnitBook) -> BdUnitBook) = mutex.withLock {
        val old = load()
        val new = edit(old)
        if (new === old) return@withLock
        _book.value = new
        // Beberapa pesan yang datang berdekatan cukup ditulis sekali.
        if (saving?.isActive != true) saving = scope.launch {
            delay(SAVE_DELAY_MS)
            mutex.withLock { save() }
        }
    }

    /** Menulis sekarang juga, tanpa menunggu. */
    suspend fun flush() = mutex.withLock {
        saving?.cancel()
        save()
    }

    private suspend fun save() = withContext(Dispatchers.IO) {
        val book = _book.value ?: return@withContext
        val bytes = crypto.encryptBytes(book.encode().toByteArray(), Field.UNIT_BOOK)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (_: IOException) {
            // Penyimpanan penuh: tetap dipakai dari memori, dan diisi ulang dari arsip saat aplikasinya dibuka lagi.
            file.failWrite(stream)
        }
    }

    suspend fun clear() = mutex.withLock {
        saving?.cancel()
        withContext(Dispatchers.IO) { file.delete() }
        _book.value = BdUnitBook.EMPTY
        improved = null
        spots = null
        named = null
    }

    /** Pengetahuan Base Control dengan HM dan posisi terbaru dari pesan grup. */
    suspend fun improve(knowledge: BdKnowledge?): BdKnowledge? {
        if (knowledge == null) return null
        val book = current()
        improved?.let { (k, b, result) -> if (k === knowledge && b === book) return result }
        return withContext(Dispatchers.Default) { book.improve(knowledge) }?.also { improved = Triple(knowledge, book, it) }
    }

    /** Nama tempat yang dikenal; dibuat ulang hanya bila daftar tempatnya berganti. */
    fun places(knowledge: BdKnowledge?): BdPlaces {
        val size = knowledge?.places?.size ?: 0
        spots?.let { (k, n, result) -> if (n == size && k?.places === knowledge?.places) return result }
        return BdPlaces(knowledge?.places.orEmpty()).also { spots = Triple(knowledge, size, it) }
    }

    /** Ditambah tempat yang hanya pernah disebut di grup, supaya "unit apa saja di sana" juga mengenalnya. */
    fun allPlaces(knowledge: BdKnowledge?, book: BdUnitBook): BdPlaces {
        val base = places(knowledge)
        val extra = book.units.flatMap { it.places }.map { it.text }.filterTo(HashSet()) { base.name(it) == null }
        if (extra.isEmpty()) return base
        named?.let { (b, names, result) -> if (b === base && names == extra) return result }
        return BdPlaces(knowledge?.places.orEmpty() + extra.map { BkPlace(it, 2, BdKnowledge.placeKey(it)) }).also { named = Triple(base, extra, it) }
    }

    private companion object {
        const val SAVE_DELAY_MS = 4_000L
    }
}
