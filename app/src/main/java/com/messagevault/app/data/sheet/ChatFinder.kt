package com.messagevault.app.data.sheet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.sheet.ChatQuote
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
        return ChatPlace(stored?.id ?: live?.id, item?.messageId, live?.conversationKey, live?.sourcePackage ?: MonitoredApps.WHATSAPP, live?.title ?: q.group)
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
}
