package com.messagevault.app.data.repo

import android.net.Uri
import com.messagevault.app.core.ExportParseException
import com.messagevault.app.core.Fingerprints
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.ParsedChat
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.WhatsAppCopyParser
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.security.CryptoManager
import java.security.MessageDigest
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * "Ambil laporan" dari luar notifikasi: hasil Ekspor chat WhatsApp yang dibagikan ke aplikasi ini, atau pesan yang disalin
 * lalu ditempel. Pesannya digabung ke grupnya dan langsung disaring; yang sudah pernah terbaca tidak digandakan.
 *
 * Ini jalan keluar bila notifikasinya tidak lengkap: grup dibisukan, pesan sudah dibaca di WhatsApp Web, atau isinya
 * disembunyikan Android.
 */
class ReportIntake(
    private val db: AppDatabase,
    private val archive: ArchiveRepository,
    private val importer: ChatImportManager,
    private val bd: BdRepository,
    private val crypto: CryptoManager
) {

    /** Bahan yang siap dimasukkan; [group] = grup tujuan yang dikenali (null = perlu dipilih atau dibuat). */
    class Draft(
        val chat: ParsedChat,
        val title: String?,
        val group: BdGroupChoice?,
        val groups: List<BdGroupChoice>,
        internal val format: String,
        internal val fileName: String?,
        internal val fingerprint: String
    ) {
        fun messagesSince(from: Long): Int = chat.messages.count { !it.isSystem && it.timestamp >= from }
    }

    /** [read] pesan diperiksa; [reports] laporan baru yang belum pernah terbaca. */
    data class Result(val conversationId: Long, val group: String, val read: Int, val reports: Int)

    private suspend fun groups(): List<BdGroupChoice> = bd.observeGroupChoices().first()

    /** Grup dengan nama yang sama; bila ada beberapa, yang sudah dibaca (percakapan notifikasinya dulu) atau yang terakhir ramai. */
    private fun match(title: String?, groups: List<BdGroupChoice>): BdGroupChoice? {
        val same = TextTools.sameTitle(title, groups) { it.title }
        return same.filter { it.selected }.maxByOrNull { MonitoredApps.isLive(it.sourcePackage) } ?: same.maxByOrNull { it.lastMessageAt }
    }

    /** Grup tempat para pengirimnya biasa menulis; null bila tidak ada, atau dua grup sama kuatnya. */
    private suspend fun bySenders(chat: ParsedChat, groups: List<BdGroupChoice>): BdGroupChoice? {
        val names = chat.messages.mapNotNull { it.sender }.filter { it != WhatsAppCopyParser.UNKNOWN_SENDER }.distinct().take(60)
        if (names.isEmpty()) return null
        val found = db.assistantDao().groupsOfSenders(names.map { crypto.fingerprint(Fingerprints.contact(it)) })
        val best = found.firstOrNull()?.takeIf { it.senders > (found.getOrNull(1)?.senders ?: 0) } ?: return null
        return groups.firstOrNull { it.conversationId == best.id }
    }

    suspend fun fromExport(uri: Uri): Draft {
        val file = importer.load(uri)
        val chat = importer.parse(file, null)
        val groups = groups()
        // Nama dari WhatsApp yang belum dikenal berarti grup baru. Anggotanya bisa sama dengan grup lain, jadi grupnya hanya dikenali dari
        // pengirimnya bila nama berkasnya sudah diganti orang.
        val group = match(chat.suggestedTitle, groups) ?: if (chat.titleCertain) null else bySenders(chat, groups)
        return Draft(chat, chat.suggestedTitle, group, groups, file.fileFormat, file.innerFileName ?: file.displayName, importer.fileFingerprint(file))
    }

    suspend fun fromCopiedText(text: String, now: Long = System.currentTimeMillis()): Draft = withContext(Dispatchers.Default) {
        val chat = WhatsAppCopyParser.parse(text, now, ZoneId.systemDefault()) ?: throw ExportParseException("Belum ada teks yang ditempel.")
        val groups = groups()
        val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        Draft(chat, null, bySenders(chat, groups) ?: groups.singleOrNull { it.selected }, groups, ImportSources.PASTED, null, crypto.fingerprint("tempel|$hash|$now"))
    }

    /**
     * Memasukkan pesan sejak [windowMs] terakhir ke grupnya lalu menyaringnya. [group] null = dibuat grup baru bernama [newTitle].
     * Grup tujuannya ikut dibaca mulai sekarang, karena pengguna memang memasukkan laporannya.
     */
    suspend fun accept(draft: Draft, group: BdGroupChoice?, newTitle: String?, windowMs: Long, now: Long = System.currentTimeMillis()): Result = withContext(Dispatchers.IO) {
        val chat = draft.chat.copy(messages = draft.chat.messages.filter { !it.isSystem && it.timestamp >= now - windowMs })
        if (chat.messages.isEmpty()) throw ExportParseException("Tidak ada pesan dalam rentang waktu itu.")
        val before = group?.let { db.assistantDao().countReports(it.conversationId) } ?: 0
        val title = group?.title ?: newTitle?.trim()?.ifBlank { null } ?: draft.title ?: "Grup laporan"
        val imported = archive.importChat(
            ArchiveRepository.ImportRequest(
                parsed = chat, conversationTitle = title, targetConversationId = group?.conversationId, selfName = null, includeSystemMessages = false,
                isGroup = true, fileName = draft.fileName, fileFormat = draft.format, fileFingerprint = draft.fingerprint
            ),
            now
        ) { _, _ -> }
        if (group?.selected != true) bd.setGroupSelected(imported.conversationId, true, now)
        bd.reconcileImport(imported.conversationId, now, windowMs)
        Result(imported.conversationId, title, chat.messages.size, (db.assistantDao().countReports(imported.conversationId) - before).coerceAtLeast(0))
    }
}
