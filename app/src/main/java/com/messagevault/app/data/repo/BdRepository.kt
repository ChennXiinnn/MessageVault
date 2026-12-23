package com.messagevault.app.data.repo

import androidx.room.withTransaction
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.SourceType
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.bd.BdCopy
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdMerge
import com.messagevault.app.core.bd.BdResult
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdUnit
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.ArchivedMessageEntity
import com.messagevault.app.data.db.BdGroupEntity
import com.messagevault.app.data.db.BdItemEntity
import com.messagevault.app.data.db.BdItemRow
import com.messagevault.app.data.db.BdMergedRow
import com.messagevault.app.data.db.BdRuleEntity
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

// =====================================================================
// Model siap tampil (sudah didekripsi, hanya di memori)
// =====================================================================

data class BdGroupChoice(
    val conversationId: Long,
    val title: String,
    val sourcePackage: String,
    val lastMessageAt: Long,
    val selected: Boolean
)

data class BdItem(
    val id: Long,
    val conversationId: Long,
    val messageId: Long?,
    val group: String,
    val sender: String,
    /** Teks pesan (versi terbaru) apa adanya. */
    val text: String,
    val sentAt: Long,
    val shiftDate: LocalDate,
    val shift: BdShift,
    val verdict: BdVerdict,
    /** LAPORAN / BUKAN / null — keputusan pengguna selalu menang. */
    val userVerdict: String?,
    val status: BdStatus,
    val job: BdJob,
    val units: List<BdUnit>,
    val start: String?,
    val finish: String?,
    val rule: Int,
    val reasons: List<String>,
    val flags: List<String>,
    val notes: List<String>,
    val edited: Boolean,
    val previousText: String?,
    val fromImport: Boolean,
    val textFromImport: Boolean,
    val isMedia: Boolean,
    /** Pesan aslinya ditarik pengirim (bukti kuat dari WhatsApp). */
    val revoked: Boolean,
    /** Hilang dari notifikasi; bukan bukti penarikan, hanya catatan. */
    val possiblyRevoked: Boolean,
    val keepRevoked: Boolean,
    val copiedAt: Long?,
    /** Grup lain tempat pesan yang sama juga dikirim (9.5), dengan jamnya. */
    val alsoIn: List<Pair<String, Long>>,
    /** Pesan yang sama dikirim ulang di grup yang sama. */
    val resentTimes: List<Long>,
    /** Foto berjudul (6.5) yang digabung ke laporan ini. */
    val absorbedPhotos: Int,
    val suggestedUnit: String?,
    val suggestedAt: Long?,
    val chosenUnit: String?,
    val copyPreview: BdCopy.Adjusted,
    val decryptFailed: Boolean
) {
    val effective: BdVerdict
        get() = when (userVerdict) {
            USER_LAPORAN -> BdVerdict.LAPORAN
            USER_BUKAN -> BdVerdict.OBROLAN
            else -> verdict
        }

    /** Ditarik dan pengguna belum memutuskan tetap disalin. */
    val revokedUnconfirmed: Boolean get() = revoked && !keepRevoked

    /** Tampil di bagian "Perlu cek". */
    val needsCheck: Boolean
        get() = copiedAt == null &&
            (decryptFailed || effective == BdVerdict.CEK || (effective == BdVerdict.LAPORAN && revokedUnconfirmed))

    /** Ikut "Salin semua". */
    val readyToCopy: Boolean get() = effective == BdVerdict.LAPORAN && !revokedUnconfirmed && !decryptFailed

    /** Unit yang dipakai untuk "BD terbuka": unit tertulis, atau unit saran yang dipilih pengguna. */
    val effectiveUnits: List<BdUnit>
        get() = units.ifEmpty {
            chosenUnit?.let { listOf(BdUnit(it, it, status, start, finish)) } ?: emptyList()
        }

    companion object {
        const val USER_LAPORAN = "LAPORAN"
        const val USER_BUKAN = "BUKAN"
    }
}

data class BdShiftGroup(
    val date: LocalDate,
    val shift: BdShift,
    val check: List<BdItem>,
    val pending: List<BdItem>,
    val copied: List<BdItem>
)

data class BdRuleView(
    val id: Long,
    val sender: String,
    val shape: String,
    val example: String,
    /** LAPORAN = selalu laporan; BUKAN = abaikan. */
    val action: String,
    /** SUGGESTED / ACTIVE */
    val state: String,
    val corrections: Int
)

data class BdOpenUnit(
    val unit: String,
    val status: BdStatus,
    /** Laporan BD/CONTINUE pertama yang belum ditutup RFU. */
    val since: Long,
    val lastAt: Long,
    val sender: String,
    val group: String,
    val text: String,
    val itemId: Long
)

data class BdBox(
    val groups: List<BdShiftGroup> = emptyList(),
    val pendingCount: Int = 0,
    val checkCount: Int = 0,
    val selectedGroups: Int = 0,
    val openUnits: List<BdOpenUnit> = emptyList(),
    val suggestions: List<BdRuleView> = emptyList(),
    val loaded: Boolean = false
)

data class BdCopyBatch(val text: String, val ids: List<Long>, val count: Int, val adjusted: Int)

data class BdReconcileResult(
    val checked: Int,
    val alreadyThere: Int,
    val addedReports: Int,
    val addedOther: Int,
    val completedTexts: Int,
    val windowHours: Int
)

data class BdReminderCounts(val pending: Int, val check: Int, val openUnits: Int)

/**
 * Penyaring laporan BD (Tahap 1, sepenuhnya di HP, tanpa internet).
 *
 * Hanya pesan dari grup yang DIPILIH pengguna yang disaring; pesan lain tidak pernah dibaca oleh kelas ini.
 * Isi, nama, unit, alasan, dan tanda disimpan terenkripsi (CryptoManager, AES-GCM) di tabel bd_items.
 * Teks asli di arsip tidak pernah diubah; penyesuaian salinan dihitung saat ditampilkan dan selalu terlihat.
 */
class BdRepository(
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val settings: SettingsRepository,
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() }
) {
    private val dao = db.bdDao()
    private val conversations = db.conversationDao()
    private val mutex = Mutex()
    private val payloadCache = ConcurrentHashMap<Long, Pair<Long, BdPayload>>()

    private val zone: ZoneId get() = zoneProvider()

    // =====================================================================
    // Grup terpilih
    // =====================================================================

    fun observeGroupChoices(): Flow<List<BdGroupChoice>> = dao.observeGroupChoices().map { rows ->
        crypto.ensureReady()
        rows.filter { it.sourcePackage != MonitoredApps.SIMULATION || it.selected }.map {
            BdGroupChoice(
                conversationId = it.id,
                title = crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) ?: ArchiveRepository.UNREADABLE,
                sourcePackage = it.sourcePackage,
                lastMessageAt = it.lastMessageAt,
                selected = it.selected
            )
        }
    }.flowOn(Dispatchers.Default)

    fun observeGroupCount(): Flow<Int> = dao.observeGroupCount()

    suspend fun isGroupSelected(conversationId: Long): Boolean = withContext(Dispatchers.IO) { dao.isGroupSelected(conversationId) }

    /**
     * Memilih/melepas grup. Saat dipilih, pesan notifikasi 24 jam terakhir grup itu ikut disaring.
     * Saat dilepas, seluruh isi Kotak dari grup itu dihapus (arsip pesannya tetap utuh).
     * Hanya percakapan grup yang bisa dipilih.
     */
    suspend fun setGroupSelected(conversationId: Long, selected: Boolean, now: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) {
            crypto.ensureReady()
            mutex.withLock {
                if (selected) {
                    val conversation = conversations.getById(conversationId) ?: return@withLock 0
                    require(conversation.isGroup) { "Hanya grup yang bisa dipilih untuk Penyaring BD." }
                    dao.insertGroup(BdGroupEntity(conversationId, now))
                    backfillLocked(conversationId, now - BACKFILL_MS, now, prefsOf(settings.current()))
                } else {
                    db.withTransaction {
                        dao.deleteGroup(conversationId)
                        dao.deleteForConversation(conversationId)
                    }
                    0
                }
            }
        }

    // =====================================================================
    // Menyaring pesan baru
    // =====================================================================

    /** Dipanggil setelah notifikasi diarsipkan. Grup yang tidak dipilih langsung dilewati tanpa membaca isinya. */
    suspend fun onMessagesCaptured(conversationId: Long, messageIds: List<Long>, now: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) {
            if (messageIds.isEmpty() || !dao.isGroupSelected(conversationId)) return@withContext 0
            crypto.ensureReady()
            mutex.withLock {
                val prefs = prefsOf(settings.current())
                val title = groupTitle(conversationId)
                var made = 0
                for (m in dao.messages(messageIds)) {
                    if (m.conversationId != conversationId) continue
                    val src = sourceOf(m) ?: continue
                    if (processLocked(src, title, prefs, now, fromImport = false) != null) made++
                }
                made
            }
        }

    /** Menyaring ulang pesan notifikasi grup terpilih sejak [from] yang belum pernah disaring. */
    suspend fun backfill(conversationId: Long, from: Long, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        if (!dao.isGroupSelected(conversationId)) return@withContext 0
        crypto.ensureReady()
        mutex.withLock { backfillLocked(conversationId, from, now, prefsOf(settings.current())) }
    }

    private suspend fun backfillLocked(conversationId: Long, from: Long, now: Long, prefs: Prefs): Int {
        val title = groupTitle(conversationId)
        var made = 0
        for (m in dao.messagesSince(conversationId, from)) {
            if (m.sourceType != SourceType.NOTIFICATION.name) continue
            val src = sourceOf(m) ?: continue
            if (processLocked(src, title, prefs, now, fromImport = false) != null) made++
        }
        return made
    }

    /**
     * "Cek kelengkapan" (9.5): pesan hasil impor Ekspor chat (48 jam terakhir) dibandingkan dengan isi Kotak.
     * Pesan yang belum pernah tertangkap notifikasi ditambahkan dengan tanda "dari impor"; teks yang terpotong
     * di notifikasi dilengkapi dari ekspor bila lebih panjang. Null bila grupnya tidak dipilih.
     */
    suspend fun reconcileImport(conversationId: Long, importedChatId: Long, now: Long = System.currentTimeMillis()): BdReconcileResult? =
        withContext(Dispatchers.IO) {
            if (!dao.isGroupSelected(conversationId)) return@withContext null
            crypto.ensureReady()
            mutex.withLock {
                val prefs = prefsOf(settings.current())
                val from = now - IMPORT_WINDOW_MS
                // Pastikan semua pesan notifikasi di rentang ini sudah disaring dulu.
                backfillLocked(conversationId, from - MATCH_TOLERANCE_MS, now, prefs)
                val title = groupTitle(conversationId)
                val existing = dao.itemsInRange(conversationId, from - 2 * MATCH_TOLERANCE_MS, now + MATCH_TOLERANCE_MS)
                    .map { it to payloadOf(it) }
                    .toMutableList()
                var checked = 0
                var already = 0
                var addedReports = 0
                var addedOther = 0
                var completed = 0
                for (m in dao.importedSince(importedChatId, from)) {
                    if (m.conversationId != conversationId) continue
                    val src = sourceOf(m) ?: continue
                    checked++
                    if (dao.itemForMessage(m.id) != null) {
                        already++
                        continue
                    }
                    val key = BdFilter.matchKey(src.text)
                    val senderKey = senderKeyOf(src.sender)
                    val match = existing.firstOrNull { (item, payload) ->
                        item.senderKey == senderKey && kotlin.math.abs(item.messageTime - m.originalTimestamp) <= MATCH_TOLERANCE_MS &&
                            (sameOrPrefix(BdFilter.matchKey(payload.text), key) ||
                                // Ekspor "tanpa media" membuang keterangan foto: cocokkan dengan media dari notifikasi.
                                (key.isEmpty() && src.isMedia && payload.isMedia))
                    }
                    if (match != null) {
                        already++
                        val (item, payload) = match
                        val oldKey = BdFilter.matchKey(payload.text)
                        if (key.length > oldKey.length && !src.text.isNullOrBlank()) {
                            completeFromImport(item, payload, src, prefs, now)
                            completed++
                        }
                        continue
                    }
                    val made = processLocked(src, title, prefs, now, fromImport = true) ?: continue
                    existing += made to payloadOf(made)
                    when {
                        made.mergedInto != null -> already++
                        made.verdict == BdVerdict.OBROLAN.name -> addedOther++
                        else -> addedReports++
                    }
                }
                BdReconcileResult(checked, already, addedReports, addedOther, completed, (IMPORT_WINDOW_MS / 3_600_000L).toInt())
            }
        }

    private fun sameOrPrefix(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return a == b
        if (a == b) return true
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return short.length >= 20 && long.startsWith(short)
    }

    private suspend fun completeFromImport(item: BdItemEntity, payload: BdPayload, src: Source, prefs: Prefs, now: Long) {
        val result = classify(src.text, item.messageTime, src.isMedia, prefs)
        val decided = decide(result, item.senderKey, src.text, payload.sender, prefs)
        val flags = (result.flags + "teks lengkap dari impor (notifikasi terpotong)" +
            listOfNotNull("teks dilengkapi sesudah disalin — salin lagi".takeIf { item.copiedAt != null })).distinct()
        val updated = payload.copy(
            text = src.text.orEmpty(),
            units = result.units, start = result.start, finish = result.finish,
            reasons = decided.reasons, flags = flags, rule = decided.rule, writtenDate = result.writtenDate?.toString(),
            detailFollows = result.detailFollows, titleUnit = result.titleUnit, titleKind = result.titleKind,
            textFromImport = true, previousText = payload.text
        )
        updateItem(
            item.copy(
                verdict = decided.verdict.name, status = result.status.name, job = result.job.name,
                shiftDate = result.shiftDate.toString(), shift = result.shift.name,
                payloadEncrypted = encryptPayload(updated), textHash = textHashOf(src.text),
                copiedAt = null, updatedAt = now
            )
        )
    }

    private data class Prefs(val words: List<String>, val prefixes: List<String>)

    private fun prefsOf(s: AppSettings) = Prefs(s.bdProblemWords(), s.bdUnitPrefixes())

    private class Source(val entity: ArchivedMessageEntity, val sender: String, val text: String?, val isMedia: Boolean)

    private fun sourceOf(m: ArchivedMessageEntity): Source? {
        val type = MessageType.fromName(m.messageType)
        if (type == MessageType.HIDDEN || type == MessageType.DELETED_PLACEHOLDER || type == MessageType.SYSTEM) return null
        val sender = crypto.decryptOrNull(m.senderNameEncrypted, Field.SENDER_NAME) ?: return null
        val body = crypto.decryptOrNull(m.messageBodyEncrypted, Field.MESSAGE_BODY)
        if (m.messageBodyEncrypted != null && body == null) return null
        val raw = BdFilter.stripMediaPlaceholder(body)
        val text = if (type.isMedia || type == MessageType.MEDIA_OMITTED) BdFilter.mediaCaption(raw) else raw
        return Source(m, sender, text, type.isMedia)
    }

    private fun classify(text: String?, sentAt: Long, isMedia: Boolean, prefs: Prefs): BdResult =
        BdFilter.classify(BdInput(text, sentAt, zone, isMedia = isMedia, extraProblemWords = prefs.words, extraUnitPrefixes = prefs.prefixes))

    private data class Decision(val verdict: BdVerdict, val reasons: List<String>, val rule: Int)

    /** Hasil penyaring + aturan hasil belajar yang sudah disetujui pengguna (alasannya selalu ditulis). */
    private suspend fun decide(result: BdResult, senderKey: String, text: String?, sender: String, prefs: Prefs): Decision {
        val shapeHash = shapeHashOf(BdFilter.shape(text, prefs.prefixes))
        val rule = dao.activeRule(senderKey, shapeHash) ?: return Decision(result.verdict, result.reasons, result.rule)
        return if (rule.action == BdItem.USER_BUKAN) {
            Decision(BdVerdict.OBROLAN, listOf("aturan Anda: pesan seperti ini dari $sender diabaikan") + result.reasons.map { "penyaring: $it" }, 0)
        } else {
            Decision(BdVerdict.LAPORAN, listOf("aturan Anda: pesan seperti ini dari $sender selalu laporan") + result.reasons.map { "penyaring: $it" }, 0)
        }
    }

    /** Menyaring satu pesan; null bila sudah pernah disaring atau hanya memperbarui laporan lama (pesan diedit). */
    private suspend fun processLocked(src: Source, groupTitle: String, prefs: Prefs, now: Long, fromImport: Boolean): BdItemEntity? {
        val m = src.entity
        if (dao.itemForMessage(m.id) != null) return null
        val conversationId = m.conversationId
        val t = m.originalTimestamp

        // Versi suntingan: perbarui laporan dari pesan pertamanya.
        val rootId = m.revisionOfId
        if (rootId != null) {
            val existing = dao.itemForMessage(rootId)
            if (existing != null) {
                applyEdit(existing, src, prefs, now)
                return null
            }
        }

        val result = classify(src.text, t, src.isMedia, prefs)
        val senderKey = senderKeyOf(src.sender)
        val decided = decide(result, senderKey, src.text, src.sender, prefs)
        val key = BdFilter.matchKey(src.text)
        val notes = ArrayList<String>()
        val flags = ArrayList(result.flags)
        if (fromImport) flags += "dari impor (tidak tertangkap notifikasi)"

        var mergedInto: Long? = null
        var absorbed: List<BdItemEntity> = emptyList()
        if (decided.verdict != BdVerdict.OBROLAN && key.isNotEmpty()) {
            val window = BdMerge.windowFor(key)
            mergedInto = dao.sameTextItem(textHashOf(src.text), t - window, t + window)?.id
            if (mergedInto == null && result.detailFollows) {
                mergedInto = dao.senderItems(conversationId, senderKey, t, t + BdMerge.FOLLOW_UP_WINDOW_MS, -1)
                    .firstOrNull { cand -> payloadOf(cand).let { !it.detailFollows && it.titleUnit == result.titleUnit && it.titleKind == result.titleKind } }
                    ?.id
            }
            if (mergedInto == null && !result.detailFollows && result.titleUnit != null) {
                absorbed = dao.senderItems(conversationId, senderKey, t - BdMerge.FOLLOW_UP_WINDOW_MS, t, -1).filter { cand ->
                    cand.copiedAt == null && payloadOf(cand).let { it.detailFollows && it.titleUnit == result.titleUnit && it.titleKind == result.titleKind }
                }
                for (photo in absorbed) {
                    notes += "foto berjudul sama (${clock(photo.messageTime)}) digabung — yang disalin hanya teks lengkap ini"
                }
            }
        }

        // Tanpa kode unit: saran unit terakhir dari pengirim yang sama di grup ini (12 jam), tidak diisi otomatis.
        var suggested: String? = null
        var suggestedAt: Long? = null
        if (decided.verdict == BdVerdict.CEK && result.units.isEmpty()) {
            for (cand in dao.senderItems(conversationId, senderKey, t - SUGGEST_WINDOW_MS, t, -1)) {
                val unit = payloadOf(cand).units.firstOrNull() ?: continue
                suggested = unit.code
                suggestedAt = cand.messageTime
                break
            }
        }

        val payload = BdPayload(
            text = src.text.orEmpty(),
            sender = src.sender,
            group = groupTitle,
            units = result.units,
            start = result.start,
            finish = result.finish,
            reasons = decided.reasons,
            flags = flags.distinct(),
            notes = notes,
            rule = decided.rule,
            writtenDate = result.writtenDate?.toString(),
            detailFollows = result.detailFollows,
            titleUnit = result.titleUnit,
            titleKind = result.titleKind,
            isMedia = src.isMedia,
            suggestedUnit = suggested,
            suggestedAt = suggestedAt,
            fromImport = fromImport
        )
        val entity = BdItemEntity(
            conversationId = conversationId,
            messageId = m.id,
            rootMessageId = m.revisionOfId ?: m.id,
            senderKey = senderKey,
            messageTime = t,
            shiftDate = result.shiftDate.toString(),
            shift = result.shift.name,
            verdict = decided.verdict.name,
            userVerdict = null,
            status = result.status.name,
            job = result.job.name,
            payloadEncrypted = encryptPayload(payload),
            textHash = textHashOf(src.text),
            source = if (fromImport) SourceType.IMPORT.name else SourceType.NOTIFICATION.name,
            edited = m.revisionOfId != null || m.isEdited,
            mergedInto = mergedInto,
            createdAt = now,
            updatedAt = now
        )
        val id = dao.insertItem(entity)
        for (photo in absorbed) dao.setMergedInto(photo.id, id, now)
        return entity.copy(id = id)
    }

    /** Pesan diedit (9.5): laporan memakai versi terbaru, ditandai "diedit"; versi lama tetap terlihat. */
    private suspend fun applyEdit(existing: BdItemEntity, src: Source, prefs: Prefs, now: Long) {
        val old = payloadOf(existing)
        val newText = src.text.orEmpty()
        if (BdFilter.matchKey(newText) == BdFilter.matchKey(old.text)) {
            updateItem(existing.copy(messageId = src.entity.id, edited = true, updatedAt = now))
            return
        }
        val result = classify(newText, existing.messageTime, src.isMedia, prefs)
        val decided = decide(result, existing.senderKey, newText, old.sender, prefs)
        val flags = (result.flags + listOfNotNull(
            "dari impor (tidak tertangkap notifikasi)".takeIf { old.fromImport },
            "diedit sesudah disalin — salin lagi versi baru".takeIf { existing.copiedAt != null }
        )).distinct()
        val updated = old.copy(
            text = newText, units = result.units, start = result.start, finish = result.finish,
            reasons = decided.reasons, flags = flags, rule = decided.rule, writtenDate = result.writtenDate?.toString(),
            detailFollows = result.detailFollows, titleUnit = result.titleUnit, titleKind = result.titleKind,
            previousText = old.text, isMedia = src.isMedia
        )
        updateItem(
            existing.copy(
                messageId = src.entity.id,
                verdict = decided.verdict.name, status = result.status.name, job = result.job.name,
                shiftDate = result.shiftDate.toString(), shift = result.shift.name,
                payloadEncrypted = encryptPayload(updated), textHash = textHashOf(newText),
                edited = true, copiedAt = null, updatedAt = now
            )
        )
    }

    /** Menyaring ulang laporan yang belum diputuskan & belum disalin (setelah kata/awalan/aturan berubah). */
    suspend fun reclassifyRecent(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val prefs = prefsOf(settings.current())
            var changed = 0
            for (item in dao.reclassifiable(now - RECLASSIFY_MS)) {
                val old = payloadOf(item)
                if (old.decryptFailed) continue
                val result = classify(old.text, item.messageTime, old.isMedia, prefs)
                val decided = decide(result, item.senderKey, old.text, old.sender, prefs)
                val keep = old.flags.filter { it.startsWith("dari impor") || it.startsWith("teks lengkap") }
                val updated = old.copy(
                    units = result.units, start = result.start, finish = result.finish, reasons = decided.reasons,
                    flags = (result.flags + keep).distinct(), rule = decided.rule, writtenDate = result.writtenDate?.toString(),
                    detailFollows = result.detailFollows, titleUnit = result.titleUnit, titleKind = result.titleKind
                )
                if (updated == old && decided.verdict.name == item.verdict) continue
                updateItem(
                    item.copy(
                        verdict = decided.verdict.name, status = result.status.name, job = result.job.name,
                        shiftDate = result.shiftDate.toString(), shift = result.shift.name,
                        payloadEncrypted = encryptPayload(updated), updatedAt = now
                    )
                )
                changed++
            }
            changed
        }
    }

    // =====================================================================
    // Keputusan pengguna & aturan hasil belajar (9.9)
    // =====================================================================

    /**
     * "Ini laporan" (LAPORAN), "Bukan laporan" (BUKAN), atau null (kembalikan ke hasil penyaring).
     * Setiap koreksi dicatat; setelah 3 koreksi serupa dari pengirim yang sama, aturan DITAWARKAN (tidak langsung berlaku).
     */
    suspend fun setUserVerdict(itemId: Long, verdict: String?, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        require(verdict == null || verdict == BdItem.USER_LAPORAN || verdict == BdItem.USER_BUKAN)
        crypto.ensureReady()
        mutex.withLock {
            val item = dao.item(itemId) ?: return@withLock
            dao.setUserVerdict(itemId, verdict, now)
            if (verdict == null) return@withLock
            val isCorrection = (verdict == BdItem.USER_LAPORAN && item.verdict != BdVerdict.LAPORAN.name) ||
                (verdict == BdItem.USER_BUKAN && item.verdict != BdVerdict.OBROLAN.name)
            if (!isCorrection) return@withLock
            val payload = payloadOf(item)
            if (payload.decryptFailed) return@withLock
            val shape = BdFilter.shape(payload.text, prefsOf(settings.current()).prefixes)
            if (shape.isBlank()) return@withLock
            val shapeHash = shapeHashOf(shape)
            val existing = dao.rule(item.senderKey, shapeHash, verdict)
            if (existing == null) {
                dao.insertRule(
                    BdRuleEntity(
                        senderKey = item.senderKey, shapeHash = shapeHash, action = verdict, state = RULE_COUNTING, corrections = 1,
                        senderEncrypted = crypto.encrypt(payload.sender, Field.BD_RULE),
                        shapeEncrypted = crypto.encrypt(shape, Field.BD_RULE),
                        exampleEncrypted = crypto.encrypt(payload.text.take(300), Field.BD_RULE),
                        createdAt = now, updatedAt = now
                    )
                )
            } else {
                val count = existing.corrections + 1
                val state = if (existing.state == RULE_COUNTING && count >= RULE_THRESHOLD) RULE_SUGGESTED else existing.state
                dao.updateRule(
                    existing.copy(
                        corrections = count, state = state,
                        exampleEncrypted = crypto.encrypt(payload.text.take(300), Field.BD_RULE), updatedAt = now
                    )
                )
            }
        }
    }

    suspend fun acceptRule(ruleId: Long, now: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) { dao.setRuleState(ruleId, RULE_ACTIVE, now) }
        reclassifyRecent(now)
    }

    suspend fun dismissRule(ruleId: Long, now: Long = System.currentTimeMillis()): Unit =
        withContext(Dispatchers.IO) { dao.setRuleState(ruleId, RULE_DISMISSED, now) }

    suspend fun deleteRule(ruleId: Long, now: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) { dao.deleteRule(ruleId) }
        reclassifyRecent(now)
    }

    fun observeRules(): Flow<List<BdRuleView>> = dao.observeRules().map { rows ->
        crypto.ensureReady()
        rows.map { it.toView() }
    }.flowOn(Dispatchers.Default)

    private fun BdRuleEntity.toView() = BdRuleView(
        id = id,
        sender = crypto.decryptOrNull(senderEncrypted, Field.BD_RULE) ?: ArchiveRepository.UNREADABLE,
        shape = crypto.decryptOrNull(shapeEncrypted, Field.BD_RULE).orEmpty(),
        example = crypto.decryptOrNull(exampleEncrypted, Field.BD_RULE).orEmpty(),
        action = action,
        state = state,
        corrections = corrections
    )

    suspend fun setKeepRevoked(itemId: Long, keep: Boolean, now: Long = System.currentTimeMillis()): Unit =
        withContext(Dispatchers.IO) { dao.setKeepRevoked(itemId, keep, now) }

    /** Memakai unit saran (ditambahkan di depan teks salinan) dan sekaligus menandai sebagai laporan. */
    suspend fun chooseSuggestedUnit(itemId: Long, now: Long = System.currentTimeMillis()) {
        val chosen = withContext(Dispatchers.IO) {
            crypto.ensureReady()
            mutex.withLock {
                val item = dao.item(itemId) ?: return@withLock false
                val payload = payloadOf(item)
                val unit = payload.suggestedUnit ?: return@withLock false
                updateItem(item.copy(payloadEncrypted = encryptPayload(payload.copy(chosenUnit = unit)), updatedAt = now))
                true
            }
        }
        if (chosen) setUserVerdict(itemId, BdItem.USER_LAPORAN, now)
    }

    /** Memisahkan pesan yang digabung ke laporan ini (bila ternyata kejadian berbeda). */
    suspend fun unmerge(itemId: Long, now: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) { mutex.withLock { dao.unmergeChildren(itemId, now) } }

    // =====================================================================
    // Salin
    // =====================================================================

    /** Teks salinan untuk [ids] (atau semua yang siap bila null), urut waktu kirim (7.1 & 9.7). */
    suspend fun buildCopy(ids: Collection<Long>? = null, now: Long = System.currentTimeMillis()): BdCopyBatch = withContext(Dispatchers.Default) {
        crypto.ensureReady()
        val items = loadBox(now).filter { item ->
            if (ids == null) item.readyToCopy && item.copiedAt == null else item.id in ids && item.readyToCopy
        }.sortedBy { it.sentAt }
        val text = BdCopy.join(items.map { BdCopy.Block(it.sentAt, it.sender, it.copyPreview.text) }, zone)
        BdCopyBatch(text, items.map { it.id }, items.size, items.count { it.copyPreview.adjustments.isNotEmpty() })
    }

    suspend fun markCopied(ids: List<Long>, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        if (ids.isNotEmpty()) dao.setCopied(ids, now, now)
    }

    suspend fun unmarkCopied(ids: List<Long>, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        if (ids.isNotEmpty()) dao.setCopied(ids, null, now)
    }

    // =====================================================================
    // Tampilan
    // =====================================================================

    fun observeBox(now: Long = System.currentTimeMillis()): Flow<BdBox> = combine(
        dao.observeBox(now - BOX_COPIED_WINDOW_MS),
        dao.observeMerged(now - MERGED_WINDOW_MS),
        dao.observeRules(),
        dao.observeGroupCount(),
        settings.settings.map { it.bdUnitPrefixes() }.distinctUntilChanged()
    ) { rows, merged, rules, groups, prefixes ->
        crypto.ensureReady()
        val items = toItems(rows, merged, prefixes)
        buildBox(items, rules.filter { it.state == RULE_SUGGESTED }.map { it.toView() }, groups, System.currentTimeMillis())
    }.flowOn(Dispatchers.Default)

    fun observeFiltered(now: Long = System.currentTimeMillis()): Flow<List<BdItem>> = combine(
        dao.observeFiltered(now - CHAT_KEEP_MS, FILTERED_LIMIT),
        dao.observeMerged(now - MERGED_WINDOW_MS),
        settings.settings.map { it.bdUnitPrefixes() }.distinctUntilChanged()
    ) { rows, merged, prefixes ->
        crypto.ensureReady()
        toItems(rows, merged, prefixes)
    }.flowOn(Dispatchers.Default)

    /** Isi Kotak saat ini (untuk salin & pengingat). */
    suspend fun loadBox(now: Long = System.currentTimeMillis()): List<BdItem> = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        toItems(dao.box(now - BOX_COPIED_WINDOW_MS), dao.merged(now - MERGED_WINDOW_MS), settings.current().bdUnitPrefixes())
    }

    suspend fun reminderCounts(now: Long = System.currentTimeMillis()): BdReminderCounts {
        val items = loadBox(now)
        return BdReminderCounts(
            pending = items.count { it.readyToCopy && it.copiedAt == null },
            check = items.count { it.needsCheck },
            openUnits = openUnits(items, now).size
        )
    }

    private fun toItems(rows: List<BdItemRow>, merged: List<BdMergedRow>, prefixes: List<String>): List<BdItem> {
        val children = merged.groupBy { it.mergedInto }
        return rows.map { row -> toItem(row, children[row.item.id].orEmpty(), prefixes) }
    }

    private fun toItem(row: BdItemRow, children: List<BdMergedRow>, prefixes: List<String>): BdItem {
        val e = row.item
        val p = payloadOf(e)
        val groupTitle = crypto.decryptOrNull(row.groupTitleEncrypted, Field.CONVERSATION_TITLE) ?: p.group
        val revoked = row.messageDeletedStatus == DeletedStatus.REVOKED_DETECTED.name ||
            row.rootDeletedStatus == DeletedStatus.REVOKED_DETECTED.name
        val possibly = !revoked && (row.messageDeletedStatus == DeletedStatus.POSSIBLY_REVOKED.name ||
            row.rootDeletedStatus == DeletedStatus.POSSIBLY_REVOKED.name)
        // Anak gabungan: teks sama (grup lain / dikirim ulang) atau foto berjudul (teks berbeda).
        // Salinan dari impor untuk pesan yang sama (selisih <= 2 menit) bukan "dikirim ulang".
        val sameText = children.filter { it.textHash == e.textHash }
            .filterNot { it.source == SourceType.IMPORT.name && kotlin.math.abs(it.messageTime - e.messageTime) <= MATCH_TOLERANCE_MS }
        val otherGroups = sameText.filter { it.conversationId != e.conversationId }
            .map { (crypto.decryptOrNull(it.groupTitleEncrypted, Field.CONVERSATION_TITLE) ?: ArchiveRepository.UNREADABLE) to it.messageTime }
        val resent = sameText.filter { it.conversationId == e.conversationId }.map { it.messageTime }
        val photos = children.count { it.textHash != e.textHash }
        val userVerdict = e.userVerdict
        val copy = if (p.decryptFailed) BdCopy.Adjusted("", emptyList()) else BdCopy.adjust(
            p.text,
            confirmedReport = userVerdict == BdItem.USER_LAPORAN,
            prefixUnit = p.chosenUnit.takeIf { p.units.isEmpty() },
            extraUnitPrefixes = prefixes
        )
        return BdItem(
            id = e.id,
            conversationId = e.conversationId,
            messageId = e.messageId,
            group = groupTitle,
            sender = p.sender,
            text = p.text,
            sentAt = e.messageTime,
            shiftDate = runCatching { LocalDate.parse(e.shiftDate) }.getOrElse { Instant.ofEpochMilli(e.messageTime).atZone(zone).toLocalDate() },
            shift = BdShift.fromName(e.shift),
            verdict = BdVerdict.entries.firstOrNull { it.name == e.verdict } ?: BdVerdict.CEK,
            userVerdict = userVerdict,
            status = BdStatus.fromName(e.status) ?: BdStatus.BELUM_TERTULIS,
            job = BdJob.fromName(e.job),
            units = p.units,
            start = p.start,
            finish = p.finish,
            rule = p.rule,
            reasons = p.reasons,
            flags = p.flags,
            notes = p.notes,
            edited = e.edited,
            previousText = p.previousText,
            fromImport = p.fromImport,
            textFromImport = p.textFromImport,
            isMedia = p.isMedia,
            revoked = revoked,
            possiblyRevoked = possibly,
            keepRevoked = e.keepRevoked,
            copiedAt = e.copiedAt,
            alsoIn = otherGroups,
            resentTimes = resent,
            absorbedPhotos = photos,
            suggestedUnit = p.suggestedUnit,
            suggestedAt = p.suggestedAt,
            chosenUnit = p.chosenUnit,
            copyPreview = copy,
            decryptFailed = p.decryptFailed
        )
    }

    private fun buildBox(items: List<BdItem>, suggestions: List<BdRuleView>, groups: Int, now: Long): BdBox {
        val byShift = items.groupBy { it.shiftDate to it.shift }
        val shiftGroups = byShift.entries
            .sortedByDescending { (k, _) -> k.first.toEpochDay() * 2 + if (k.second == BdShift.NIGHT) 1 else 0 }
            .map { (k, list) ->
                BdShiftGroup(
                    date = k.first,
                    shift = k.second,
                    check = list.filter { it.needsCheck },
                    pending = list.filter { it.copiedAt == null && it.readyToCopy },
                    copied = list.filter { it.copiedAt != null }
                )
            }
            .filter { it.check.isNotEmpty() || it.pending.isNotEmpty() || it.copied.isNotEmpty() }
        return BdBox(
            groups = shiftGroups,
            pendingCount = items.count { it.copiedAt == null && it.readyToCopy },
            checkCount = items.count { it.needsCheck },
            selectedGroups = groups,
            openUnits = openUnits(items, now),
            suggestions = suggestions,
            loaded = true
        )
    }

    /** Unit dengan laporan BD/CONTINUE tanpa RFU sesudahnya, dalam shift berjalan dan shift sebelumnya (9.6). */
    fun openUnits(items: List<BdItem>, now: Long): List<BdOpenUnit> {
        val current = BdFilter.currentShift(now, zone)
        val previous = BdFilter.previousShift(current.first, current.second)
        val shifts = setOf(current, previous)
        val relevant = items
            .filter { it.effective == BdVerdict.LAPORAN && !it.revokedUnconfirmed && (it.shiftDate to it.shift) in shifts }
            .sortedBy { it.sentAt }
        val open = LinkedHashMap<String, BdOpenUnit>()
        for (item in relevant) {
            for (u in item.effectiveUnits) {
                when (u.status) {
                    BdStatus.BD, BdStatus.CONTINUE -> {
                        val since = open[u.code]?.since ?: item.sentAt
                        open[u.code] = BdOpenUnit(u.code, u.status, since, item.sentAt, item.sender, item.group, item.text, item.id)
                    }
                    BdStatus.RFU -> open.remove(u.code)
                    BdStatus.RUNNING, BdStatus.BELUM_TERTULIS -> Unit
                }
            }
        }
        return open.values.sortedBy { it.since }
    }

    // =====================================================================
    // Pembersihan
    // =====================================================================

    /**
     * Obrolan disimpan 3 hari (layar "Disaring"), laporan yang sudah disalin N hari (bawaan 14),
     * laporan yang tidak pernah disalin 30 hari. Baris gabungan ikut terhapus bersama laporan utamanya.
     */
    suspend fun prune(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val copiedDays = settings.current().bdCopiedRetentionDays.coerceIn(1, 365)
        mutex.withLock {
            db.withTransaction {
                var n = dao.deleteChatChildrenBefore(now - CHAT_KEEP_MS)
                n += dao.deleteChatBefore(now - CHAT_KEEP_MS)
                n += dao.deleteCopiedChildrenBefore(now - copiedDays * DAY_MS)
                n += dao.deleteCopiedBefore(now - copiedDays * DAY_MS)
                n += dao.deleteOldChildrenBefore(now - UNCOPIED_KEEP_MS)
                n += dao.deleteOldBefore(now - UNCOPIED_KEEP_MS)
                n
            }
        }.also { if (payloadCache.size > 4_000) payloadCache.clear() }
    }

    // =====================================================================
    // Sandi & sidik jari
    // =====================================================================

    private fun senderKeyOf(sender: String): String = crypto.fingerprint("bd-sender|" + TextTools.normalizeKey(sender))

    private fun textHashOf(text: String?): String = crypto.fingerprint("bd-text|" + BdFilter.matchKey(text))

    private fun shapeHashOf(shape: String): String = crypto.fingerprint("bd-shape|$shape")

    private fun clock(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).let { "%02d.%02d".format(it.hour, it.minute) }

    private suspend fun groupTitle(conversationId: Long): String =
        conversations.getById(conversationId)?.let { crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) }
            ?: ArchiveRepository.UNREADABLE

    /** Semua perubahan isi laporan lewat sini agar salinan dekripsi di memori ikut diperbarui. */
    private suspend fun updateItem(entity: BdItemEntity) {
        payloadCache.remove(entity.id)
        dao.updateItem(entity)
    }

    private fun encryptPayload(payload: BdPayload): ByteArray = crypto.encrypt(BdPayloadCodec.encode(payload), Field.BD_PAYLOAD)

    private fun payloadOf(entity: BdItemEntity): BdPayload {
        payloadCache[entity.id]?.let { (stamp, p) -> if (stamp == entity.updatedAt) return p }
        val json = crypto.decryptOrNull(entity.payloadEncrypted, Field.BD_PAYLOAD)
        val payload = json?.let { runCatching { BdPayloadCodec.decode(it) }.getOrNull() } ?: BdPayload.unreadable()
        if (entity.id != 0L && !payload.decryptFailed) payloadCache[entity.id] = entity.updatedAt to payload
        return payload
    }

    companion object {
        const val DAY_MS = 86_400_000L
        const val BACKFILL_MS = DAY_MS
        const val IMPORT_WINDOW_MS = 2 * DAY_MS
        const val MATCH_TOLERANCE_MS = 2 * 60_000L
        const val SUGGEST_WINDOW_MS = 12 * 60 * 60_000L
        const val RECLASSIFY_MS = 2 * DAY_MS
        const val BOX_COPIED_WINDOW_MS = 2 * DAY_MS
        const val MERGED_WINDOW_MS = 32 * DAY_MS
        const val CHAT_KEEP_MS = 3 * DAY_MS
        const val UNCOPIED_KEEP_MS = 30 * DAY_MS
        const val FILTERED_LIMIT = 400
        const val RULE_THRESHOLD = 3
        const val RULE_COUNTING = "COUNTING"
        const val RULE_SUGGESTED = "SUGGESTED"
        const val RULE_ACTIVE = "ACTIVE"
        const val RULE_DISMISSED = "DISMISSED"
    }
}

/** Isi terenkripsi satu laporan (JSON). */
data class BdPayload(
    val text: String,
    val sender: String,
    val group: String,
    val units: List<BdUnit>,
    val start: String?,
    val finish: String?,
    val reasons: List<String>,
    val flags: List<String>,
    val notes: List<String>,
    val rule: Int,
    val writtenDate: String?,
    val detailFollows: Boolean,
    val titleUnit: String?,
    val titleKind: String?,
    val isMedia: Boolean,
    val suggestedUnit: String? = null,
    val suggestedAt: Long? = null,
    val chosenUnit: String? = null,
    val fromImport: Boolean = false,
    val textFromImport: Boolean = false,
    val previousText: String? = null,
    val decryptFailed: Boolean = false
) {
    companion object {
        fun unreadable() = BdPayload(
            text = "", sender = ArchiveRepository.UNREADABLE, group = "", units = emptyList(), start = null, finish = null,
            reasons = listOf("isi laporan tidak dapat dibuka"), flags = emptyList(), notes = emptyList(), rule = -1,
            writtenDate = null, detailFollows = false, titleUnit = null, titleKind = null, isMedia = false, decryptFailed = true
        )
    }
}

object BdPayloadCodec {
    fun encode(p: BdPayload): String = JSONObject().apply {
        put("v", 1)
        put("text", p.text)
        put("sender", p.sender)
        put("group", p.group)
        put("units", JSONArray().apply {
            p.units.forEach { u ->
                put(JSONObject().apply {
                    put("code", u.code)
                    put("raw", u.raw)
                    put("status", u.status.name)
                    putOpt("start", u.start)
                    putOpt("finish", u.finish)
                })
            }
        })
        putOpt("start", p.start)
        putOpt("finish", p.finish)
        put("reasons", JSONArray(p.reasons))
        put("flags", JSONArray(p.flags))
        put("notes", JSONArray(p.notes))
        put("rule", p.rule)
        putOpt("writtenDate", p.writtenDate)
        put("detailFollows", p.detailFollows)
        putOpt("titleUnit", p.titleUnit)
        putOpt("titleKind", p.titleKind)
        put("isMedia", p.isMedia)
        putOpt("suggestedUnit", p.suggestedUnit)
        putOpt("suggestedAt", p.suggestedAt)
        putOpt("chosenUnit", p.chosenUnit)
        put("fromImport", p.fromImport)
        put("textFromImport", p.textFromImport)
        putOpt("previousText", p.previousText)
    }.toString()

    fun decode(json: String): BdPayload {
        val o = JSONObject(json)
        fun str(name: String): String? = if (o.has(name) && !o.isNull(name)) o.getString(name) else null
        fun list(name: String): List<String> {
            val a = o.optJSONArray(name) ?: return emptyList()
            return (0 until a.length()).map { a.getString(it) }
        }
        val unitsArray = o.optJSONArray("units") ?: JSONArray()
        val units = (0 until unitsArray.length()).map { i ->
            val u = unitsArray.getJSONObject(i)
            BdUnit(
                code = u.getString("code"),
                raw = u.optString("raw", u.getString("code")),
                status = BdStatus.fromName(u.optString("status")) ?: BdStatus.BELUM_TERTULIS,
                start = if (u.has("start") && !u.isNull("start")) u.getString("start") else null,
                finish = if (u.has("finish") && !u.isNull("finish")) u.getString("finish") else null
            )
        }
        return BdPayload(
            text = o.optString("text"),
            sender = o.optString("sender"),
            group = o.optString("group"),
            units = units,
            start = str("start"),
            finish = str("finish"),
            reasons = list("reasons"),
            flags = list("flags"),
            notes = list("notes"),
            rule = o.optInt("rule", -1),
            writtenDate = str("writtenDate"),
            detailFollows = o.optBoolean("detailFollows"),
            titleUnit = str("titleUnit"),
            titleKind = str("titleKind"),
            isMedia = o.optBoolean("isMedia"),
            suggestedUnit = str("suggestedUnit"),
            suggestedAt = if (o.has("suggestedAt") && !o.isNull("suggestedAt")) o.getLong("suggestedAt") else null,
            chosenUnit = str("chosenUnit"),
            fromImport = o.optBoolean("fromImport"),
            textFromImport = o.optBoolean("textFromImport"),
            previousText = str("previousText")
        )
    }
}
