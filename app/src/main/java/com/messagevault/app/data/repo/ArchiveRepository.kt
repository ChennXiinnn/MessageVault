package com.messagevault.app.data.repo

import androidx.room.withTransaction
import com.messagevault.app.core.ConversationRef
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.Fingerprints
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MessagePreview
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.ParsedChat
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SourceType
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.sheet.ArchiveLine
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.ArchiveStats
import com.messagevault.app.data.db.ArchivedMessageEntity
import com.messagevault.app.data.db.ContactEntity
import com.messagevault.app.data.db.ConversationEntity
import com.messagevault.app.data.db.ImportedChatEntity
import com.messagevault.app.data.db.MessageWithConversation
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pintu utama ke arsip: menulis (notifikasi, impor, manual) dan membaca (sudah didekripsi).
 * Semua enkripsi/dekripsi terjadi di sini sehingga UI tidak pernah menyentuh ciphertext.
 */
class ArchiveRepository(
    private val db: AppDatabase,
    private val crypto: CryptoManager
) {
    private val conversations = db.conversationDao()
    private val contacts = db.contactDao()
    private val messages = db.messageDao()
    private val importedChats = db.importedChatDao()

    // =====================================================================
    // Menulis: hasil tangkapan notifikasi
    // =====================================================================

    data class CaptureOutcome(
        val conversationId: Long,
        val conversationKey: String,
        val inserted: Int,
        val duplicates: Int,
        val revoked: Int,
        val possiblyRevoked: Int,
        val placeholdersStored: Int,
        /** Pesan "sekali lihat" baru yang dicatat (hanya bukti penerimaan, isi memang tidak ada di notifikasi). */
        val viewOnceReceived: Int = 0,
        /** ID baris pesan baru (dipakai untuk mencocokkan file media dan mendaftarkan tombol balas). */
        val insertedIds: List<Long> = emptyList()
    )

    suspend fun saveCapture(
        capture: Interpretation.Capture,
        detection: RevocationDetector.Result,
        now: Long
    ): CaptureOutcome = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        db.withTransaction {
            val latest = (capture.messages.map { it.originalTimestamp } + capture.placeholders.map { it.timestamp })
                .maxOrNull() ?: now
            val conversation = upsertConversation(capture.conversation, SourceType.NOTIFICATION, latest, now)
            val pkg = capture.conversation.sourcePackage

            var inserted = 0
            var duplicates = 0
            var viewOnceReceived = 0
            val insertedIds = ArrayList<Long>()
            for (m in capture.messages) {
                val contactId = when {
                    m.type.isUnreadable -> null
                    else -> upsertContact(m.senderName, m.originalTimestamp, m.isOutgoing)
                }
                val rowId = messages.insert(
                    ArchivedMessageEntity(
                        conversationId = conversation.id,
                        contactId = contactId,
                        senderNameEncrypted = crypto.encrypt(m.senderName, Field.SENDER_NAME),
                        messageBodyEncrypted = if (m.contentAvailable && m.body.isNotEmpty()) {
                            crypto.encrypt(m.body, Field.MESSAGE_BODY)
                        } else null,
                        messageType = m.type.name,
                        sourceType = SourceType.NOTIFICATION.name,
                        sourcePackage = pkg,
                        isOutgoing = m.isOutgoing,
                        contentAvailable = m.contentAvailable,
                        originalTimestamp = m.originalTimestamp,
                        capturedTimestamp = now,
                        deletedStatus = DeletedStatus.NONE.name,
                        deletedDetectedAt = null,
                        importSource = ImportSources.NOTIFICATION,
                        importedChatId = null,
                        attachmentNameEncrypted = null,
                        dedupHash = crypto.fingerprint(m.fingerprintSource),
                        createdAt = now,
                        isViewOnce = m.isViewOnce
                    )
                )
                if (rowId == -1L) {
                    duplicates++
                } else {
                    inserted++
                    insertedIds += rowId
                    if (m.isViewOnce) viewOnceReceived++
                    if (!m.type.isUnreadable) linkRevision(conversation.id, rowId, m.originalTimestamp, m.senderKey)
                }
            }

            // --- Penarikan pesan: bukti kuat (placeholder) ---
            var revoked = 0
            var placeholdersStored = 0
            val handled = HashSet<String>()
            for ((placeholder, original) in detection.paired) {
                val changed = messages.updateStatusByHashes(
                    hashes = listOf(crypto.fingerprint(original.fingerprintSource)),
                    status = DeletedStatus.REVOKED_DETECTED.name,
                    detectedAt = now,
                    fromStatuses = listOf(DeletedStatus.NONE.name, DeletedStatus.POSSIBLY_REVOKED.name)
                )
                if (changed > 0) {
                    revoked += changed
                    handled += placeholder.fingerprintSource
                }
            }
            for (placeholder in capture.placeholders) {
                if (placeholder.fingerprintSource in handled) continue
                // Cocokkan dengan pesan arsip yang waktunya sama persis (bertahan walau proses sempat mati).
                val candidate = messages.findAtTimestamp(conversation.id, placeholder.timestamp)
                    .firstOrNull { senderKeyOf(it) == placeholder.senderKey }
                if (candidate != null) {
                    if (candidate.deletedStatus != DeletedStatus.REVOKED_DETECTED.name) {
                        messages.updateStatusByIds(listOf(candidate.id), DeletedStatus.REVOKED_DETECTED.name, now)
                        revoked++
                    }
                } else {
                    // Isi asli tidak pernah tertangkap: catat kejadiannya saja, tanpa mengarang isi.
                    val rowId = messages.insert(
                        ArchivedMessageEntity(
                            conversationId = conversation.id,
                            contactId = upsertContact(placeholder.senderName, placeholder.timestamp, placeholder.isOutgoing),
                            senderNameEncrypted = crypto.encrypt(placeholder.senderName, Field.SENDER_NAME),
                            messageBodyEncrypted = null,
                            messageType = MessageType.DELETED_PLACEHOLDER.name,
                            sourceType = SourceType.NOTIFICATION.name,
                            sourcePackage = pkg,
                            isOutgoing = placeholder.isOutgoing,
                            contentAvailable = false,
                            originalTimestamp = placeholder.timestamp,
                            capturedTimestamp = now,
                            deletedStatus = DeletedStatus.REVOKED_DETECTED.name,
                            deletedDetectedAt = now,
                            importSource = ImportSources.NOTIFICATION,
                            importedChatId = null,
                            attachmentNameEncrypted = null,
                            dedupHash = crypto.fingerprint(placeholder.fingerprintSource),
                            createdAt = now
                        )
                    )
                    if (rowId != -1L) placeholdersStored++
                }
            }

            // --- Bukti lemah: pesan hilang dari tengah notifikasi ---
            val possibly = if (detection.vanished.isEmpty()) 0 else messages.updateStatusByHashes(
                hashes = detection.vanished.map { crypto.fingerprint(it.fingerprintSource) },
                status = DeletedStatus.POSSIBLY_REVOKED.name,
                detectedAt = now,
                fromStatuses = listOf(DeletedStatus.NONE.name)
            )

            CaptureOutcome(
                conversationId = conversation.id,
                conversationKey = conversation.conversationKey,
                inserted = inserted,
                duplicates = duplicates,
                revoked = revoked,
                possiblyRevoked = possibly,
                placeholdersStored = placeholdersStored,
                viewOnceReceived = viewOnceReceived,
                insertedIds = insertedIds
            )
        }
    }

    /** Pesan dengan waktu & pengirim sama tetapi isi berbeda = versi suntingan (diedit). */
    private suspend fun linkRevision(conversationId: Long, newId: Long, timestamp: Long, senderKey: String) {
        val original = messages.findAtTimestamp(conversationId, timestamp)
            .filter { it.id != newId && it.sourceType == SourceType.NOTIFICATION.name }
            .firstOrNull { senderKeyOf(it) == senderKey }
            ?: return
        messages.setRevisionOf(newId, original.revisionOfId ?: original.id)
    }

    private fun senderKeyOf(entity: ArchivedMessageEntity): String =
        Fingerprints.senderKey(crypto.decryptOrNull(entity.senderNameEncrypted, Field.SENDER_NAME).orEmpty(), entity.isOutgoing)

    internal suspend fun upsertConversation(
        ref: ConversationRef,
        origin: SourceType,
        lastTimestamp: Long,
        now: Long
    ): ConversationEntity {
        val key = crypto.fingerprint(ref.keySource)
        val existing = conversations.findByKey(key)
        if (existing != null) {
            val currentTitle = crypto.decryptOrNull(existing.titleEncrypted, Field.CONVERSATION_TITLE)
            if (ref.title.isNotBlank() && ref.title != currentTitle &&
                ref.title != NotificationInterpreter.HIDDEN_CONVERSATION_TITLE
            ) {
                conversations.updateTitle(existing.id, crypto.encrypt(ref.title, Field.CONVERSATION_TITLE))
            }
            if (ref.isGroup && !existing.isGroup) conversations.markGroup(existing.id)
            conversations.touch(existing.id, lastTimestamp)
            return existing
        }
        val entity = ConversationEntity(
            conversationKey = key,
            keySourceEncrypted = crypto.encrypt(ref.keySource, Field.CONVERSATION_KEY_SOURCE),
            titleEncrypted = crypto.encrypt(ref.title.ifBlank { "Tanpa nama" }, Field.CONVERSATION_TITLE),
            isGroup = ref.isGroup,
            sourcePackage = ref.sourcePackage,
            origin = origin.name,
            createdAt = now,
            lastMessageAt = lastTimestamp
        )
        val id = conversations.insert(entity)
        return if (id == -1L) conversations.findByKey(key)!! else entity.copy(id = id)
    }

    internal suspend fun upsertContact(name: String, timestamp: Long, isSelf: Boolean): Long {
        val key = crypto.fingerprint(Fingerprints.contact(if (isSelf) Fingerprints.SELF_KEY else name))
        contacts.findByKey(key)?.let {
            contacts.touch(it.id, timestamp)
            return it.id
        }
        val id = contacts.insert(
            ContactEntity(
                contactKey = key,
                displayNameEncrypted = crypto.encrypt(if (isSelf) SELF_DISPLAY_NAME else name, Field.CONTACT_NAME),
                isSelf = isSelf,
                firstSeenAt = timestamp,
                lastSeenAt = timestamp
            )
        )
        return if (id == -1L) contacts.findByKey(key)!!.id else id
    }

    // =====================================================================
    // Menulis: impor Export Chat
    // =====================================================================

    data class ImportRequest(
        val parsed: ParsedChat,
        val conversationTitle: String,
        val targetConversationId: Long?,
        val selfName: String?,
        val includeSystemMessages: Boolean,
        val isGroup: Boolean,
        val fileName: String?,
        val fileFormat: String,
        val fileFingerprint: String
    )

    data class ImportResult(
        val conversationId: Long,
        val importedChatId: Long,
        val inserted: Int,
        val duplicates: Int,
        val skippedSystem: Int
    )

    suspend fun findPreviousImport(fileFingerprint: String): ImportedChatEntity? =
        withContext(Dispatchers.IO) { importedChats.findByFingerprint(fileFingerprint) }

    suspend fun importChat(
        request: ImportRequest,
        now: Long,
        onProgress: (done: Int, total: Int) -> Unit
    ): ImportResult = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        val parsed = request.parsed
        val title = request.conversationTitle.trim().ifBlank { "Chat impor" }

        val (conversation, keySource) = db.withTransaction {
            val targetId = request.targetConversationId
            if (targetId != null) {
                val existing = conversations.getById(targetId)
                    ?: throw IllegalStateException("Percakapan tujuan tidak ditemukan.")
                val source = crypto.decryptOrNull(existing.keySourceEncrypted, Field.CONVERSATION_KEY_SOURCE)
                    ?: throw IllegalStateException("Kunci percakapan tujuan tidak dapat dibuka.")
                existing to source
            } else {
                val ref = ConversationRef(
                    keySource = Fingerprints.importConversation(title),
                    title = title,
                    isGroup = request.isGroup,
                    sourcePackage = MonitoredApps.IMPORT
                )
                upsertConversation(ref, SourceType.IMPORT, parsed.lastTimestamp ?: now, now) to ref.keySource
            }
        }

        val importedChatId = importedChats.insert(
            ImportedChatEntity(
                conversationId = conversation.id,
                fileNameEncrypted = request.fileName?.let { crypto.encrypt(it, Field.FILE_NAME) },
                fileFingerprint = request.fileFingerprint,
                fileFormat = request.fileFormat,
                importedAt = now,
                parsedCount = parsed.messages.size,
                insertedCount = 0,
                duplicateCount = 0,
                attachmentCount = parsed.attachmentCount,
                firstMessageAt = parsed.firstTimestamp,
                lastMessageAt = parsed.lastTimestamp,
                dateOrder = parsed.dateOrder.name,
                selfNameEncrypted = request.selfName?.let { crypto.encrypt(it, Field.CONTACT_NAME) }
            )
        )

        val selfKey = request.selfName?.let { TextTools.normalizeKey(it) }
        val toInsert = parsed.messages.filter { request.includeSystemMessages || !it.isSystem }
        val skippedSystem = parsed.messages.size - toInsert.size
        val contactCache = HashMap<String, Long>()
        var inserted = 0
        var duplicates = 0
        var done = 0

        for (chunk in toInsert.chunked(400)) {
            db.withTransaction {
                for (pm in chunk) {
                    val sender = pm.sender ?: SYSTEM_SENDER_NAME
                    val outgoing = !pm.isSystem && selfKey != null && TextTools.normalizeKey(pm.sender) == selfKey
                    val contactId = if (pm.isSystem) null else {
                        val cacheKey = if (outgoing) Fingerprints.SELF_KEY else TextTools.normalizeKey(sender)
                        contactCache[cacheKey] ?: upsertContact(sender, pm.timestamp, outgoing).also { contactCache[cacheKey] = it }
                    }
                    val body = pm.body.ifEmpty { null }
                    val fingerprintSource = Fingerprints.forStored(
                        conversationKeySource = keySource,
                        sourceType = SourceType.IMPORT,
                        type = pm.type,
                        senderName = sender,
                        isOutgoing = outgoing,
                        body = body,
                        attachmentName = pm.attachmentName,
                        sequence = pm.sequenceIndex,
                        timestamp = pm.timestamp
                    )
                    val rowId = messages.insert(
                        ArchivedMessageEntity(
                            conversationId = conversation.id,
                            contactId = contactId,
                            senderNameEncrypted = crypto.encrypt(sender, Field.SENDER_NAME),
                            messageBodyEncrypted = body?.let { crypto.encrypt(it, Field.MESSAGE_BODY) },
                            messageType = pm.type.name,
                            sourceType = SourceType.IMPORT.name,
                            sourcePackage = MonitoredApps.IMPORT,
                            isOutgoing = outgoing,
                            contentAvailable = pm.type != MessageType.DELETED_PLACEHOLDER,
                            originalTimestamp = pm.timestamp,
                            capturedTimestamp = now,
                            deletedStatus = DeletedStatus.NONE.name,
                            deletedDetectedAt = null,
                            importSource = request.fileFormat,
                            importedChatId = importedChatId,
                            attachmentNameEncrypted = pm.attachmentName?.let { crypto.encrypt(it, Field.ATTACHMENT_NAME) },
                            isEdited = pm.isEdited,
                            sequenceIndex = pm.sequenceIndex,
                            dedupHash = crypto.fingerprint(fingerprintSource),
                            createdAt = now
                        )
                    )
                    if (rowId == -1L) duplicates++ else inserted++
                }
            }
            done += chunk.size
            onProgress(done, toInsert.size)
        }

        importedChats.updateCounts(importedChatId, inserted, duplicates)
        parsed.lastTimestamp?.let { conversations.touch(conversation.id, it) }
        ImportResult(conversation.id, importedChatId, inserted, duplicates, skippedSystem)
    }

    // =====================================================================
    // Menulis: arsip manual
    // =====================================================================

    suspend fun addManualMessage(
        existingConversationId: Long?,
        newConversationTitle: String?,
        senderName: String,
        isOutgoing: Boolean,
        body: String,
        type: MessageType,
        timestamp: Long
    ): Boolean = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        val now = System.currentTimeMillis()
        db.withTransaction {
            val (conversation, keySource) = if (existingConversationId != null) {
                val existing = conversations.getById(existingConversationId)
                    ?: throw IllegalStateException("Percakapan tidak ditemukan.")
                existing to (crypto.decryptOrNull(existing.keySourceEncrypted, Field.CONVERSATION_KEY_SOURCE)
                    ?: throw IllegalStateException("Kunci percakapan tidak dapat dibuka."))
            } else {
                val title = newConversationTitle?.trim().orEmpty().ifBlank { "Arsip pribadi" }
                val ref = ConversationRef(Fingerprints.manualConversation(title), title, false, MonitoredApps.MANUAL)
                upsertConversation(ref, SourceType.MANUAL, timestamp, now) to ref.keySource
            }
            val sender = if (isOutgoing) senderName.ifBlank { SELF_DISPLAY_NAME } else senderName.ifBlank { "Tidak dikenal" }
            val cleanBody = body.trim()
            val rowId = messages.insert(
                ArchivedMessageEntity(
                    conversationId = conversation.id,
                    contactId = upsertContact(sender, timestamp, isOutgoing),
                    senderNameEncrypted = crypto.encrypt(sender, Field.SENDER_NAME),
                    messageBodyEncrypted = cleanBody.ifEmpty { null }?.let { crypto.encrypt(it, Field.MESSAGE_BODY) },
                    messageType = type.name,
                    sourceType = SourceType.MANUAL.name,
                    sourcePackage = MonitoredApps.MANUAL,
                    isOutgoing = isOutgoing,
                    contentAvailable = true,
                    originalTimestamp = timestamp,
                    capturedTimestamp = now,
                    deletedStatus = DeletedStatus.NONE.name,
                    deletedDetectedAt = null,
                    importSource = ImportSources.MANUAL,
                    importedChatId = null,
                    attachmentNameEncrypted = null,
                    dedupHash = crypto.fingerprint(
                        Fingerprints.forStored(
                            keySource, SourceType.MANUAL, type, sender, isOutgoing,
                            cleanBody.ifEmpty { null }, null, 0, timestamp
                        )
                    ),
                    createdAt = now
                )
            )
            conversations.touch(conversation.id, timestamp)
            rowId != -1L
        }
    }

    // =====================================================================
    // Membaca
    // =====================================================================

    fun observeStats(): Flow<ArchiveStats> = messages.observeStats()

    /** Jumlah pesan masuk (notifikasi) per hari untuk [days] hari terakhir, termasuk hari ini. */
    fun observeDailyIncoming(days: Int, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Flow<List<Pair<java.time.LocalDate, Int>>> {
        val now = System.currentTimeMillis()
        val start = java.time.LocalDate.now(zone).minusDays((days - 1).toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        return messages.observeIncomingTimestampsSince(start)
            .map { com.messagevault.app.core.stats.StatsMath.dailyCounts(it, zone, days, maxOf(now, System.currentTimeMillis())) }
            .flowOn(Dispatchers.Default)
    }

    fun observeConversationSummaries(): Flow<List<ConversationSummary>> =
        conversations.observeSummaries()
            .map { rows ->
                rows.map { row ->
                    val c = row.conversation
                    val title = crypto.decryptOrNull(c.titleEncrypted, Field.CONVERSATION_TITLE)
                    val type = MessageType.fromName(row.lastType)
                    val body = crypto.decryptOrNull(row.lastBody, Field.MESSAGE_BODY)
                    ConversationSummary(
                        id = c.id,
                        conversationKey = c.conversationKey,
                        title = title ?: UNREADABLE,
                        isGroup = c.isGroup,
                        sourcePackage = c.sourcePackage,
                        origin = SourceType.fromName(c.origin),
                        messageCount = row.messageCount,
                        lastPreview = if (row.lastTimestamp == null) "Belum ada pesan"
                        else MessagePreview.text(type, body, row.lastContentAvailable ?: true),
                        lastSender = crypto.decryptOrNull(row.lastSender, Field.SENDER_NAME),
                        lastOutgoing = row.lastOutgoing ?: false,
                        lastTimestamp = row.lastTimestamp ?: c.lastMessageAt,
                        decryptFailed = title == null
                    )
                }
            }
            .flowOn(Dispatchers.Default)

    fun observeConversationHeader(id: Long): Flow<ConversationHeader?> =
        conversations.observeById(id)
            .map { c ->
                c?.let {
                    ConversationHeader(
                        id = it.id,
                        conversationKey = it.conversationKey,
                        title = crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) ?: UNREADABLE,
                        isGroup = it.isGroup,
                        sourcePackage = it.sourcePackage,
                        origin = SourceType.fromName(it.origin)
                    )
                }
            }
            .flowOn(Dispatchers.Default)

    /** Percakapan di arsip beserta kuncinya; null bila sudah dihapus. */
    suspend fun conversation(id: Long): ConversationHeader? = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        conversations.getById(id)?.let(::headerOf)
    }

    /** Grup WhatsApp yang namanya [title], dari notifikasi sungguhan dan bukan dari berkas ekspor; yang terakhir ramai bila ada beberapa. */
    suspend fun liveGroup(title: String): ConversationHeader? = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        val live = conversations.getAll().filter { it.isGroup && MonitoredApps.isLive(it.sourcePackage) }.map { it to (crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) ?: "") }
        TextTools.sameTitle(title, live) { it.second }.maxByOrNull { it.first.lastMessageAt }?.first?.let(::headerOf)
    }

    private fun headerOf(c: ConversationEntity) = ConversationHeader(
        id = c.id, conversationKey = c.conversationKey, title = crypto.decryptOrNull(c.titleEncrypted, Field.CONVERSATION_TITLE) ?: UNREADABLE, isGroup = c.isGroup, sourcePackage = c.sourcePackage,
        origin = SourceType.fromName(c.origin)
    )

    fun observeMessages(conversationId: Long): Flow<List<MessageItem>> =
        messages.observeByConversation(conversationId)
            .map { list -> list.map { it.toItem(null, false) } }
            .flowOn(Dispatchers.Default)

    fun observeRecovery(category: RecoveryCategory, filter: RecoveryFilter, limit: Int = 500): Flow<List<MessageItem>> {
        val source: Flow<List<MessageWithConversation>> = when (category) {
            RecoveryCategory.REVOKED -> messages.observeByStatuses(
                listOf(DeletedStatus.REVOKED_DETECTED.name, DeletedStatus.POSSIBLY_REVOKED.name),
                filter.from, filter.to, filter.contactId, limit
            )
            RecoveryCategory.DELETED -> messages.observeByStatuses(
                listOf(DeletedStatus.USER_MARKED_DELETED.name), filter.from, filter.to, filter.contactId, limit
            )
            RecoveryCategory.IMPORTED -> messages.observeBySource(
                SourceType.IMPORT.name, filter.from, filter.to, filter.contactId, limit
            )
            RecoveryCategory.PERSONAL -> messages.observeOwnArchive(filter.from, filter.to, filter.contactId, limit)
            RecoveryCategory.FAVORITES -> messages.observeFavorites(limit)
        }
        return source
            .map { rows ->
                rows.map { row ->
                    row.message.toItem(
                        conversationTitle = crypto.decryptOrNull(row.conversationTitle, Field.CONVERSATION_TITLE) ?: UNREADABLE,
                        conversationIsGroup = row.conversationIsGroup
                    )
                }
            }
            .flowOn(Dispatchers.Default)
    }

    fun observeContacts(): Flow<List<ContactItem>> =
        contacts.observeOthers()
            .map { list ->
                list.mapNotNull { c ->
                    crypto.decryptOrNull(c.displayNameEncrypted, Field.CONTACT_NAME)?.let { ContactItem(c.id, it) }
                }.sortedBy { it.name.lowercase(Locale.getDefault()) }
            }
            .flowOn(Dispatchers.Default)

    fun observeImportedChats(): Flow<List<ImportedChatItem>> =
        importedChats.observeWithTitles()
            .map { rows ->
                rows.map { r ->
                    ImportedChatItem(
                        id = r.chat.id,
                        conversationId = r.chat.conversationId,
                        conversationTitle = crypto.decryptOrNull(r.conversationTitle, Field.CONVERSATION_TITLE) ?: UNREADABLE,
                        fileName = crypto.decryptOrNull(r.chat.fileNameEncrypted, Field.FILE_NAME),
                        fileFormat = r.chat.fileFormat,
                        importedAt = r.chat.importedAt,
                        parsedCount = r.chat.parsedCount,
                        insertedCount = r.chat.insertedCount,
                        duplicateCount = r.chat.duplicateCount,
                        attachmentCount = r.chat.attachmentCount,
                        firstMessageAt = r.chat.firstMessageAt,
                        lastMessageAt = r.chat.lastMessageAt
                    )
                }
            }
            .flowOn(Dispatchers.Default)

    suspend fun conversationChoices(): List<Pair<Long, String>> = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        conversations.getAll().map { it.id to (crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) ?: UNREADABLE) }
    }

    private fun ArchivedMessageEntity.toItem(conversationTitle: String?, conversationIsGroup: Boolean): MessageItem {
        val sender = crypto.decryptOrNull(senderNameEncrypted, Field.SENDER_NAME)
        val body = crypto.decryptOrNull(messageBodyEncrypted, Field.MESSAGE_BODY)
        val bodyFailed = messageBodyEncrypted != null && body == null
        return MessageItem(
            id = id,
            conversationId = conversationId,
            sender = sender ?: UNREADABLE,
            body = body.orEmpty(),
            type = MessageType.fromName(messageType),
            source = SourceType.fromName(sourceType),
            sourcePackage = sourcePackage,
            isOutgoing = isOutgoing,
            contentAvailable = contentAvailable,
            originalTimestamp = originalTimestamp,
            capturedTimestamp = capturedTimestamp,
            deletedStatus = DeletedStatus.fromName(deletedStatus),
            deletedDetectedAt = deletedDetectedAt,
            isFavorite = isFavorite,
            importSource = importSource,
            attachmentName = crypto.decryptOrNull(attachmentNameEncrypted, Field.ATTACHMENT_NAME),
            isEdited = isEdited,
            isRevision = revisionOfId != null,
            decryptFailed = sender == null || bodyFailed,
            conversationTitle = conversationTitle,
            conversationIsGroup = conversationIsGroup,
            isViewOnce = isViewOnce
        )
    }

    // =====================================================================
    // Pencarian (isi terenkripsi → dicari di memori setelah didekripsi)
    // =====================================================================

    private class CachedRow(
        val id: Long,
        val conversationId: Long,
        val sender: String,
        val body: String,
        val senderNorm: String,
        val bodyNorm: String,
        val type: MessageType,
        val timestamp: Long
    )

    private val searchMutex = Mutex()
    private val searchCache = HashMap<Long, CachedRow>()
    private var searchCacheMaxId = 0L

    suspend fun search(query: String, limit: Int = 300): List<SearchHit> = withContext(Dispatchers.Default) {
        val q = TextTools.normalizeKey(query)
        if (q.length < 2) return@withContext emptyList()
        crypto.ensureReady()
        searchMutex.withLock {
            refreshSearchCache()
            val titles = conversations.getAll().associate {
                it.id to (crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) ?: UNREADABLE)
            }
            searchCache.values.asSequence()
                .filter { it.bodyNorm.contains(q) || it.senderNorm.contains(q) }
                .sortedByDescending { it.timestamp }
                .take(limit)
                .map { row ->
                    SearchHit(
                        messageId = row.id,
                        conversationId = row.conversationId,
                        conversationTitle = titles[row.conversationId] ?: UNREADABLE,
                        sender = row.sender,
                        body = row.body,
                        type = row.type,
                        timestamp = row.timestamp
                    )
                }
                .toList()
        }
    }

    /**
     * Pesan di percakapan [ids] yang isinya lolos [keep], yang terbaru dulu. Dipakai Pantauan untuk memeriksa sendiri kabar di grup; hasilnya tidak pernah
     * keluar dari HP.
     */
    suspend fun lines(ids: Set<Long>, window: LongRange? = null, limit: Int = 4_000, keep: (sender: String, text: String) -> Boolean): List<ArchiveLine> = withContext(Dispatchers.Default) {
        if (ids.isEmpty()) return@withContext emptyList()
        crypto.ensureReady()
        searchMutex.withLock {
            refreshSearchCache()
            val titles = conversations.getAll().filter { it.id in ids }.associate { it.id to (crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) ?: UNREADABLE) }
            searchCache.values.asSequence()
                .filter { it.conversationId in titles && (window == null || it.timestamp in window) && it.body.isNotBlank() && keep(it.sender, it.body) }
                .sortedByDescending { it.timestamp }
                .take(limit)
                .map { ArchiveLine(it.id, it.conversationId, titles.getValue(it.conversationId), it.sender, it.body, it.timestamp) }
                .toList()
        }
    }

    private suspend fun refreshSearchCache() {
        val ids = messages.allIds().toHashSet()
        searchCache.keys.retainAll(ids)
        while (true) {
            val batch = messages.searchRowsAfter(searchCacheMaxId, 2000)
            if (batch.isEmpty()) break
            for (r in batch) {
                val sender = crypto.decryptOrNull(r.senderNameEncrypted, Field.SENDER_NAME).orEmpty()
                val body = crypto.decryptOrNull(r.messageBodyEncrypted, Field.MESSAGE_BODY).orEmpty()
                searchCache[r.id] = CachedRow(
                    id = r.id,
                    conversationId = r.conversationId,
                    sender = sender,
                    body = body,
                    senderNorm = TextTools.normalizeKey(sender),
                    bodyNorm = TextTools.normalizeKey(body),
                    type = MessageType.fromName(r.messageType),
                    timestamp = r.originalTimestamp
                )
                if (r.id > searchCacheMaxId) searchCacheMaxId = r.id
            }
        }
    }

    /** Dipanggil saat aplikasi terkunci/dihapus agar teks terdekripsi tidak tertinggal di memori. */
    suspend fun clearSearchCache() {
        searchMutex.withLock {
            searchCache.clear()
            searchCacheMaxId = 0L
        }
    }

    // =====================================================================
    // Aksi pengguna
    // =====================================================================

    suspend fun setFavorite(messageId: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        messages.setFavorite(messageId, favorite)
    }

    /** Menandai pesan sudah dihapus di WhatsApp oleh pengguna (aplikasi tidak bisa mendeteksinya sendiri). */
    suspend fun setUserDeleted(messageId: Long, deleted: Boolean) = withContext(Dispatchers.IO) {
        val current = messages.getById(messageId) ?: return@withContext
        val status = DeletedStatus.fromName(current.deletedStatus)
        if (deleted && status == DeletedStatus.NONE) {
            messages.updateStatusByIds(listOf(messageId), DeletedStatus.USER_MARKED_DELETED.name, System.currentTimeMillis())
        } else if (!deleted && status == DeletedStatus.USER_MARKED_DELETED) {
            messages.updateStatusByIds(listOf(messageId), DeletedStatus.NONE.name, null)
        }
    }

    suspend fun markConversationUserDeleted(conversationId: Long): Int = withContext(Dispatchers.IO) {
        messages.markConversationStatus(conversationId, DeletedStatus.USER_MARKED_DELETED.name, System.currentTimeMillis())
    }

    suspend fun deleteMessage(messageId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            messages.deleteById(messageId)
            conversations.deleteEmpty()
            contacts.deleteUnused()
        }
    }

    suspend fun deleteConversation(conversationId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            conversations.deleteById(conversationId)
            contacts.deleteUnused()
        }
    }

    suspend fun deleteSimulationData(): Int = withContext(Dispatchers.IO) {
        db.withTransaction {
            val removed = conversations.deleteByPackage(MonitoredApps.SIMULATION)
            contacts.deleteUnused()
            removed
        }
    }

    suspend fun applyRetention(days: Int, keepDeleted: Boolean, now: Long): Int = withContext(Dispatchers.IO) {
        if (days <= 0) return@withContext 0
        val cutoff = now - days * 86_400_000L
        db.withTransaction {
            val removed = messages.deleteOlderThan(cutoff, keepDeleted)
            if (removed > 0) {
                conversations.deleteEmpty()
                contacts.deleteUnused()
            }
            removed
        }
    }

    /** Menghapus seluruh isi database (dipakai oleh "Hapus seluruh arsip"). */
    suspend fun wipeDatabase() = withContext(Dispatchers.IO) {
        db.clearAllTables()
        clearSearchCache()
    }

    // =====================================================================
    // Uji mandiri & ekspor teks
    // =====================================================================

    suspend fun findConversationIdByKeySource(keySource: String): Long? = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        conversations.findByKey(crypto.fingerprint(keySource))?.id
    }

    suspend fun conversationIsGroup(keySource: String): Boolean? = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        conversations.findByKey(crypto.fingerprint(keySource))?.isGroup
    }

    suspend fun messagesOf(conversationId: Long): List<MessageItem> = withContext(Dispatchers.IO) {
        messages.getByConversation(conversationId).map { it.toItem(null, false) }
    }

    /** Membuat teks ekspor percakapan (tidak terenkripsi — pengguna diberi peringatan di UI). */
    suspend fun buildConversationText(conversationId: Long): Pair<String, String> = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        val conversation = conversations.getById(conversationId) ?: throw IllegalStateException("Percakapan tidak ditemukan.")
        val title = crypto.decryptOrNull(conversation.titleEncrypted, Field.CONVERSATION_TITLE) ?: UNREADABLE
        val list = messages.getByConversation(conversationId).map { it.toItem(title, conversation.isGroup) }
        val time = SimpleDateFormat("dd/MM/yyyy HH.mm", Locale.forLanguageTag("id-ID"))
        val text = buildString {
            appendLine("MessageVault — Ekspor percakapan")
            appendLine("Percakapan : $title${if (conversation.isGroup) " (grup)" else ""}")
            appendLine("Sumber     : ${MonitoredApps.label(conversation.sourcePackage)}")
            appendLine("Diekspor   : ${time.format(Date())}")
            appendLine("Jumlah     : ${list.size} pesan")
            appendLine("PERINGATAN : file ini TIDAK terenkripsi. Simpan di tempat yang aman.")
            appendLine("-".repeat(60))
            for (m in list) {
                val content = MessagePreview.text(m.type, m.body, m.contentAvailable, m.attachmentName)
                val notes = buildList {
                    if (m.deletedStatus != DeletedStatus.NONE) add(m.deletedStatus.label.uppercase(Locale.getDefault()))
                    if (m.isEdited || m.isRevision) add("diedit")
                    if (m.isFavorite) add("favorit")
                    add(m.source.label.lowercase(Locale.getDefault()))
                }.joinToString(", ")
                appendLine("${time.format(Date(m.originalTimestamp))} - ${m.sender}: $content  [$notes]")
            }
        }
        val safeTitle = title.replace(Regex("[^\\p{L}\\p{N} _.-]"), "").trim().take(40).ifBlank { "percakapan" }
        "MessageVault - $safeTitle.txt" to text
    }

    companion object {
        const val SELF_DISPLAY_NAME = "Saya"
        const val SYSTEM_SENDER_NAME = "Sistem WhatsApp"
        const val UNREADABLE = "[tidak dapat dibuka]"
    }
}
