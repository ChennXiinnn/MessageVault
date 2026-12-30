package com.messagevault.app.data.sheet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.sheet.ArchiveLine
import com.messagevault.app.core.sheet.ChatQuote
import com.messagevault.app.core.sheet.ReadyTalk
import com.messagevault.app.data.db.BdDao
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.send.SendStore
import com.messagevault.app.service.ChatOpener
import com.messagevault.app.service.ListenerControl

/** Tempat sebuah pesan grup di HP ini. */
data class ChatPlace(
    /** Percakapan dan pesannya di arsip; null = tidak ada di HP ini. */
    val conversationId: Long?, val messageId: Long?,
    /** Kunci percakapan notifikasinya; null = grup ini belum pernah masuk lewat notifikasi. */
    val key: String?, val app: String, val title: String
)

/** Yang terjadi sesudah menekan "Buka grup". */
enum class ChatDoor {
    /** Chatnya langsung terbuka di WhatsApp. */
    CHAT,

    /** Hanya WhatsApp-nya yang terbuka; nama grupnya sudah disalin untuk ditempel di kolom carinya. */
    APP,
    NONE
}

/**
 * Dari pesan yang dikutip website kembali ke asalnya di HP ini. Pengenal pesan di website dibuat di HP ini saat laporannya dikirim, jadi bisa dicari
 * balik; laporan dari HP lain dicari dari nama grupnya.
 */
class ChatFinder(private val app: Context, private val archive: ArchiveRepository, private val dao: BdDao, private val send: SendStore, private val leaving: () -> Unit) {
    suspend fun find(q: ChatQuote): ChatPlace {
        send.load()
        val item = send.marks.value.values.firstOrNull { it.sendId == q.id }?.let { dao.item(it.itemId) }
        val stored = item?.let { archive.conversation(it.conversationId) }
        val live = stored?.takeIf { MonitoredApps.isLive(it.sourcePackage) } ?: archive.liveGroup(q.group)
        // Dikirim dari HP lain, atau tertulis di jawaban website tanpa pengenalnya: pesannya dicari dari grup, jam, dan bunyinya.
        val message = item?.messageId ?: if (stored == null && live != null && q.at > 0) archive.lines(setOf(live.id), (q.at - NEAR_MS)..(q.at + NEAR_MS)) { _, t -> same(t, q.text) }.firstOrNull()?.messageId else null
        return ChatPlace(stored?.id ?: live?.id, message, live?.conversationKey, live?.sourcePackage ?: MonitoredApps.WHATSAPP, live?.title ?: q.group)
    }

    private fun same(a: String, b: String): Boolean = letters(a).let { x -> letters(b).let { y -> x.isNotEmpty() && (x.startsWith(y) || y.startsWith(x)) } }

    private fun letters(t: String): String = t.filter { it.isLetterOrDigit() }.take(80).lowercase()

    /** Grup yang dipilih untuk laporan BD. Chat pribadi dan grup lain tidak pernah dibaca Pantauan. */
    private suspend fun groups(): Set<Long> = dao.allGroups().filter { !it.excluded }.map { it.conversationId }.toSet()

    /** Pesan grup di arsip HP ini pada [window]; tetap di HP. */
    suspend fun lines(window: LongRange): List<ArchiveLine> = archive.lines(groups(), window) { _, _ -> true }

    /** Riwayat satu unit atau satu kata di arsip HP ini, terbaru dulu; tetap di HP. */
    suspend fun search(query: String, units: List<String>): List<ArchiveLine> {
        val words = TextTools.normalizeKey(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return archive.lines(groups(), limit = MAX_FOUND) { sender, text -> if (units.isNotEmpty()) units.any { ReadyTalk.mentions(text, it) } else TextTools.normalizeKey("$sender $text").let { b -> words.all { it in b } } }
    }

    /** Grup asal laporan yang sudah ada di HP ini. */
    suspend fun of(conversationId: Long, messageId: Long?, group: String): ChatPlace {
        val stored = archive.conversation(conversationId)
        val live = stored?.takeIf { MonitoredApps.isLive(it.sourcePackage) } ?: archive.liveGroup(group)
        return ChatPlace(conversationId, messageId, live?.conversationKey, live?.sourcePackage ?: MonitoredApps.WHATSAPP, live?.title ?: group)
    }

    /** Dipanggil hanya saat pengguna menekan tombolnya. */
    fun open(context: Context, place: ChatPlace): ChatDoor {
        leaving()
        if (place.key != null && ChatOpener.open(context, place.key)) return ChatDoor.CHAT
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Nama grup", place.title))
        if (!ListenerControl.openApp(context, place.app)) return ChatDoor.NONE
        Toast.makeText(app, "Nama grupnya sudah disalin. Tempel di kolom cari WhatsApp.", Toast.LENGTH_LONG).show()
        return ChatDoor.APP
    }

    private companion object {
        const val NEAR_MS = 120_000L
        const val MAX_FOUND = 120
    }
}
