package com.messagevault.app.data.sheet

import android.content.Context
import android.util.AtomicFile
import com.messagevault.app.core.Json
import com.messagevault.app.core.send.SendLink
import com.messagevault.app.core.send.SendRetry
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.sheet.SheetDay
import com.messagevault.app.core.sheet.SheetDayAnswer
import com.messagevault.app.core.sheet.SheetEntry
import com.messagevault.app.core.sheet.SheetField
import com.messagevault.app.core.sheet.SheetReply
import com.messagevault.app.core.sheet.SheetView
import com.messagevault.app.data.net.BaseControlClient
import com.messagevault.app.data.send.SendStore
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Yang berubah di pembaruan terakhir: nomor baris → kolomnya, atau null bila barisnya baru. */
data class SheetFresh(val rows: Map<Int, Set<SheetField>?> = emptyMap(), val at: Long = 0)

/** Keadaan menu Laporan untuk ditampilkan. */
data class SheetBookState(
    val access: SheetState.Access = SheetState.Access.LOADING,
    val day: SheetDay? = null,
    /** Tanggal yang diminta pengguna; null = selalu yang terbaru di sheet. */
    val asked: String? = null,
    /** Kapan isinya terakhir dipastikan ke server; 0 = belum pernah. */
    val checkedAt: Long = 0,
    /** Permintaan terakhir gagal karena ini; [day] tetap isi sebelumnya. */
    val trouble: SendTrouble? = null, val detail: String? = null,
    val fresh: SheetFresh = SheetFresh(),
    /** Terakhir kali tanggalnya berganti karena ada tanggal baru di sheet; 0 = belum pernah selama aplikasi terbuka. */
    val turnedAt: Long = 0,
    val view: SheetView = SheetView()
)

/**
 * Menu Laporan: isi Google Sheet Base Control untuk tanggal terbaru yang dibuat di sana, diambil dari server yang disetujui pengguna. Hanya dilihat; HP tidak
 * membuka Google Sheet sendiri dan tidak pernah menulis ke sana. Isi terakhirnya disimpan terenkripsi, jadi tetap terbaca tanpa sinyal.
 */
class SheetBook(
    context: Context, private val send: SendStore, private val client: BaseControlClient, private val crypto: CryptoManager,
    private val now: () -> Long = System::currentTimeMillis, folder: String = "kirim"
) {
    /** Tokennya ditolak server: pengirim laporan yang menanganinya, seperti saat mengirim. */
    var onExpired: suspend () -> Unit = {}

    private data class Kept(val address: String = "", val at: Long = 0, val text: String = "", val view: SheetView = SheetView())

    private data class Live(
        val newest: SheetDay? = null, val other: SheetDay? = null, val asked: String? = null, val checkedAt: Long = 0, val trouble: SendTrouble? = null, val detail: String? = null,
        val fresh: SheetFresh = SheetFresh(), val turnedAt: Long = 0
    ) {
        val shown: SheetDay? get() = if (asked == null) newest else other?.takeIf { it.date == asked }
    }

    private val file = AtomicFile(File(File(context.filesDir, folder), "isi_sheet.bin"))
    private val fileMutex = Mutex()
    private val asking = Mutex()
    private var opened = false
    private val kept = MutableStateFlow(Kept())
    private val live = MutableStateFlow(Live())

    val state: Flow<SheetBookState> = combine(send.loaded, send.link, kept, live) { loaded, link, k, l ->
        val access = SheetState.Access.of(loaded, link)
        if (access != SheetState.Access.READY) SheetBookState(access, view = k.view)
        else SheetBookState(access, l.shown, l.asked, l.checkedAt, l.trouble ?: link?.trouble?.takeIf { it.retry == SendRetry.SIGN_IN }, l.detail, l.fresh, l.turnedAt, k.view)
    }.distinctUntilChanged()

    private suspend fun ready(): SendLink? {
        send.load()
        open()
        val link = send.link.value?.takeIf { it.sheet && it.trouble?.retry != SendRetry.SIGN_IN } ?: return null
        if (kept.value.address != link.address) {
            live.update { Live(asked = it.asked) }
            keep { Kept(link.address, view = it.view) }
        }
        return link
    }

    private suspend fun open() = fileMutex.withLock {
        if (opened) return@withLock
        val k = withContext(Dispatchers.IO) {
            try {
                if (!file.baseFile.exists()) null
                else {
                    crypto.ensureReady()
                    val o = Json.parse(crypto.decrypt(file.readFully(), Field.SHEET_DAY)) as Map<*, *>
                    Kept(o["address"] as? String ?: "", (o["at"] as? Double)?.toLong() ?: 0L, o["text"] as? String ?: "", SheetView.decode(o["view"]))
                }
            } catch (_: Exception) {
                null
            }
        }
        if (k != null) {
            val day = withContext(Dispatchers.Default) { SheetDay.parse(k.text) }
            kept.value = k
            if (day != null) live.update { if (it.newest == null) it.copy(newest = day, checkedAt = k.at) else it }
        }
        opened = true
    }

    private suspend fun keep(edit: (Kept) -> Kept) = fileMutex.withLock {
        val k = edit(kept.value)
        if (k == kept.value) return@withLock
        kept.value = k
        withContext(Dispatchers.IO) {
            file.baseFile.parentFile?.mkdirs()
            val bytes = crypto.encrypt(Json.write(mapOf("address" to k.address, "at" to k.at, "text" to k.text, "view" to k.view.encode())), Field.SHEET_DAY)
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                file.finishWrite(stream)
            } catch (_: IOException) {
                // Penyimpanan penuh: tetap berlaku di memori.
                file.failWrite(stream)
            }
        }
    }

    /** Mengambil isi terbaru untuk tanggal yang sedang dilihat. Mengembalikan false bila gagal; alasannya ada di [state]. */
    suspend fun refresh(): Boolean {
        val link = ready() ?: return false
        return asking.withLock {
            val asked = live.value.asked
            val old = live.value.shown
            when (val r = client.day(link.address, link.token, old?.version, asked)) {
                is SheetReply.Failed -> {
                    live.update { it.copy(trouble = r.trouble, detail = r.detail) }
                    if (r.trouble == SendTrouble.EXPIRED) onExpired()
                    false
                }
                is SheetReply.Ok -> {
                    when (val a = r.value) {
                        is SheetDayAnswer.Same -> live.update { l -> if (l.asked != asked) l else l.put(asked, old?.with(a.setup)).copy(checkedAt = now(), trouble = null, detail = null) }
                        is SheetDayAnswer.Full -> take(asked, old, a)
                    }
                    true
                }
            }
        }
    }

    private suspend fun take(asked: String?, old: SheetDay?, a: SheetDayAnswer.Full) {
        val turned = asked == null && old != null && old.date.isNotEmpty() && old.date != a.day.date
        val changed = if (old == null || old.date != a.day.date) emptyMap() else withContext(Dispatchers.Default) { SheetEntry.changes(old.entries, a.day.entries) }
        live.update { l ->
            if (l.asked != asked) return@update l
            l.put(asked, a.day).copy(
                checkedAt = now(), trouble = null, detail = null, turnedAt = if (turned) now() else l.turnedAt,
                fresh = if (changed.isNotEmpty()) SheetFresh(changed, now()) else if (turned) SheetFresh() else l.fresh
            )
        }
        if (asked == null) keep { it.copy(at = now(), text = a.text) }
    }

    private fun Live.put(asked: String?, day: SheetDay?): Live = if (asked == null) copy(newest = day) else copy(other = day)

    /** Selama dikumpulkan (layarnya terbuka), isinya diperbarui sendiri. */
    suspend fun watch() {
        while (true) delay(if (refresh()) REFRESH_MS else RETRY_MS)
    }

    /** Null = kembali ke tanggal terbaru, dan ikut berganti begitu ada tanggal baru di sheet. */
    suspend fun ask(date: String?) {
        live.update { if (it.asked == date) it else it.copy(asked = date, other = null, fresh = SheetFresh()) }
        refresh()
    }

    /** Tanggal-tanggal yang ada di sheet beserta jumlah barisnya; null bila gagal. */
    suspend fun days(): List<Pair<String, Int>>? = ready()?.let { link -> (client.days(link.address, link.token) as? SheetReply.Ok)?.value }

    suspend fun setView(edit: (SheetView) -> SheetView) {
        open()
        keep { it.copy(view = edit(it.view)) }
    }

    /** Meminta sheetnya dibaca lagi. Null = diterima. */
    suspend fun readAgain(): String? {
        val link = ready() ?: return "Belum tersambung ke website."
        return when (val r = client.readAgain(link.address, link.token)) {
            is SheetReply.Ok -> null
            is SheetReply.Failed -> r.detail?.let { "$it." } ?: "${r.trouble.title}."
        }
    }

    /** Hapus seluruh arsip, atau sambungannya diputuskan. */
    suspend fun clear() = fileMutex.withLock {
        withContext(Dispatchers.IO) { file.delete() }
        kept.value = Kept()
        live.value = Live()
        opened = true
    }

    private companion object {
        /** Jembatannya sendiri membawa isi yang baru paling cepat tiap 40 detik, jadi lebih rapat dari ini tidak ada gunanya. */
        const val REFRESH_MS = 5_000L
        const val RETRY_MS = 10_000L
    }
}
