package com.messagevault.app.data.repo

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.room.withTransaction
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.media.MediaCategory
import com.messagevault.app.core.media.MediaDirection
import com.messagevault.app.core.media.MediaPathClassifier
import com.messagevault.app.core.media.SenderMatcher
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.MediaFileEntity
import com.messagevault.app.data.db.MediaTreeEntity
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId

data class MediaTreeItem(
    val id: Long,
    val uri: Uri,
    val sourcePackage: String?,
    val label: String,
    val grantedAt: Long,
    val lastScanAt: Long?,
    val lastScanFiles: Int?,
    val lastError: String?,
    val permissionValid: Boolean
)

data class MediaFileItem(
    val id: Long,
    val treeId: Long,
    val uri: Uri,
    val relativePath: String,
    val displayName: String,
    val mimeType: String?,
    val category: MediaCategory,
    val direction: MediaDirection,
    val sizeBytes: Long,
    val lastModified: Long,
    val nameDate: Long?,
    val sourcePackage: String?,
    val matchedMessageId: Long?,
    val backedUpAt: Long?
)

data class MediaNotificationItem(
    val messageId: Long,
    val conversationId: Long,
    val conversationKey: String,
    val conversationTitle: String,
    val isGroup: Boolean,
    val sender: String,
    val type: MessageType,
    val timestamp: Long,
    val sourcePackage: String?,
    val isViewOnce: Boolean,
    val preview: String?,
    val matchedFileId: Long?
)

data class MediaCategoryCount(val category: MediaCategory, val files: Int, val bytes: Long)

data class MediaFilter(
    val category: MediaCategory? = null,
    val direction: MediaDirection? = null,
    val query: String = "",
    val from: Long = 0L,
    val to: Long = Long.MAX_VALUE
)

data class MediaJobState(
    val scanning: Boolean = false,
    val backingUp: Boolean = false,
    val progress: String? = null,
    val lastResult: String? = null
)

/**
 * Media Manager: membaca folder media WhatsApp yang aksesnya diberikan pengguna lewat Storage Access Framework
 * (tanpa izin penyimpanan luas), mengelompokkan file, mencocokkan pengirim secara ketat, dan mencadangkan file
 * ke folder pilihan pengguna. Folder tersembunyi (mis. ".Statuses") dilewati. Media "sekali lihat" tidak pernah
 * berada di folder ini dan tidak diambil dari mana pun.
 */
class MediaRepository(
    context: Context,
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val settings: SettingsRepository,
    private val activity: ActivityRepository
) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver
    private val dao = db.mediaDao()
    private val messages = db.messageDao()
    private val scanMutex = Mutex()
    private val backupMutex = Mutex()

    private val _jobState = MutableStateFlow(MediaJobState())
    val jobState: StateFlow<MediaJobState> = _jobState.asStateFlow()

    // =====================================================================
    // Folder (SAF)
    // =====================================================================

    /** Lokasi awal pemilih folder: Android/media/<paket>/WhatsApp[ Business]/Media. */
    fun initialFolderUri(pkg: String): Uri {
        val app = if (pkg == MonitoredApps.WHATSAPP_BUSINESS) "WhatsApp Business" else "WhatsApp"
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:Android/media/$pkg/$app/Media")
    }

    fun observeTrees(): Flow<List<MediaTreeItem>> = dao.observeTrees().map { list ->
        val granted = persistedReadUris()
        list.map { it.toItem(granted) }
    }.flowOn(Dispatchers.IO)

    sealed interface AddFolderResult {
        data class Added(val id: Long, val label: String, val looksLikeWhatsApp: Boolean) : AddFolderResult
        data class AlreadyAdded(val label: String) : AddFolderResult
        data class Failed(val reason: String) : AddFolderResult
    }

    suspend fun addTree(uri: Uri, now: Long = System.currentTimeMillis()): AddFolderResult = withContext(Dispatchers.IO) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            return@withContext AddFolderResult.Failed("Android tidak memberikan izin baca permanen untuk folder ini.")
        }
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (e: Exception) {
            return@withContext AddFolderResult.Failed("Lokasi yang dipilih bukan folder.")
        }
        if (listChildren(uri, treeDocId) == null) {
            releaseRead(uri)
            return@withContext AddFolderResult.Failed("Isi folder tidak dapat dibaca. Pilih folder Media WhatsApp di Android/media.")
        }
        val pkg = packageFromDocId(treeDocId)
        val label = labelFor(treeDocId, pkg)
        dao.findTree(uri.toString())?.let { return@withContext AddFolderResult.AlreadyAdded(it.label) }
        val id = dao.insertTree(
            MediaTreeEntity(
                treeUri = uri.toString(),
                sourcePackage = pkg,
                label = label,
                grantedAt = now,
                lastScanAt = null,
                lastScanFiles = null,
                lastError = null
            )
        )
        activity.log(ActivityType.MEDIA_FOLDER, "Akses folder diberikan: $label", refId = id, now = now)
        AddFolderResult.Added(id, label, looksLikeWhatsApp = pkg != null)
    }

    suspend fun removeTree(id: Long) = withContext(Dispatchers.IO) {
        val tree = dao.getTree(id) ?: return@withContext
        dao.deleteTree(id) // file terindeks ikut terhapus (CASCADE); file aslinya tidak disentuh
        releaseRead(Uri.parse(tree.treeUri))
        activity.log(ActivityType.MEDIA_FOLDER, "Akses folder dicabut: ${tree.label}", refId = id)
    }

    // =====================================================================
    // Pemindaian
    // =====================================================================

    data class ScanSummary(val files: Int, val added: Int, val missing: Int, val matched: Int, val complete: Boolean, val errors: List<String>)

    suspend fun scanAll(budgetMillis: Long, zone: ZoneId = ZoneId.systemDefault()): ScanSummary = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            _jobState.update { it.copy(scanning = true, progress = "Memindai folder media…") }
            try {
                val deadline = System.currentTimeMillis() + budgetMillis
                var files = 0
                var added = 0
                var missing = 0
                var complete = true
                val errors = ArrayList<String>()
                val granted = persistedReadUris()
                for (tree in dao.getTrees()) {
                    val now = System.currentTimeMillis()
                    if (Uri.parse(tree.treeUri) !in granted) {
                        val msg = "Izin folder \"${tree.label}\" sudah tidak berlaku. Pilih ulang foldernya."
                        dao.updateTreeScan(tree.id, now, tree.lastScanFiles ?: 0, msg)
                        errors += msg
                        continue
                    }
                    val r = scanTree(tree, deadline, zone)
                    files += r.files
                    added += r.added
                    missing += r.missing
                    if (!r.complete) complete = false
                    r.error?.let { errors += it }
                    dao.updateTreeScan(tree.id, System.currentTimeMillis(), r.files, r.error)
                }
                val matched = try {
                    matchSenders(System.currentTimeMillis())
                } catch (_: Exception) {
                    0
                }
                val summary = ScanSummary(files, added, missing, matched, complete, errors)
                if (added > 0 || missing > 0 || errors.isNotEmpty()) {
                    activity.log(ActivityType.MEDIA_SCAN, describe(summary))
                }
                _jobState.update { it.copy(lastResult = describe(summary)) }
                summary
            } finally {
                _jobState.update { it.copy(scanning = false, progress = null) }
            }
        }
    }

    private class TreeScan(val files: Int, val added: Int, val missing: Int, val complete: Boolean, val error: String?)

    private suspend fun scanTree(tree: MediaTreeEntity, deadline: Long, zone: ZoneId): TreeScan {
        val treeUri = Uri.parse(tree.treeUri)
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            return TreeScan(0, 0, 0, false, "Folder tidak valid")
        }
        val stamps = dao.stamps(tree.id).associateBy { it.documentId }
        val scanStartedAt = System.currentTimeMillis()
        val stack = ArrayDeque<Pair<String, String>>()
        stack.addLast(rootDocId to "")
        val pending = ArrayList<MediaFileEntity>()
        val seen = ArrayList<Long>()
        var files = 0
        var added = 0
        var complete = true
        var error: String? = null

        suspend fun flush() {
            if (pending.isEmpty()) return
            val chunk = ArrayList(pending)
            pending.clear()
            db.withTransaction { added += dao.insertFiles(chunk).count { it != -1L } }
        }

        while (stack.isNotEmpty()) {
            if (System.currentTimeMillis() > deadline) {
                complete = false
                break
            }
            val (docId, relative) = stack.removeLast()
            val children = listChildren(treeUri, docId)
            if (children == null) {
                complete = false
                if (docId == rootDocId) error = "Folder tidak dapat dibaca"
                continue
            }
            for (child in children) {
                if (MediaPathClassifier.isHidden(child.name)) continue
                val childPath = if (relative.isEmpty()) child.name else "$relative/${child.name}"
                if (child.mimeType == Document.MIME_TYPE_DIR) {
                    if (childPath.count { it == '/' } < MAX_DEPTH) stack.addLast(child.documentId to childPath)
                    continue
                }
                files++
                val stamp = stamps[child.documentId]
                when {
                    stamp == null -> pending += MediaFileEntity(
                        treeId = tree.id,
                        documentId = child.documentId,
                        relativePath = childPath,
                        displayName = child.name,
                        mimeType = child.mimeType,
                        category = MediaPathClassifier.category(childPath, child.mimeType, child.name).name,
                        direction = MediaPathClassifier.direction(childPath).name,
                        sizeBytes = child.size,
                        lastModified = child.lastModified,
                        nameDate = MediaPathClassifier.dateFromName(child.name, zone),
                        firstSeenAt = scanStartedAt,
                        lastSeenAt = scanStartedAt,
                        missing = false,
                        matchedMessageId = null,
                        matchMethod = null,
                        backedUpAt = null,
                        backupSize = null
                    )
                    stamp.sizeBytes != child.size || stamp.lastModified != child.lastModified || stamp.missing ->
                        dao.updateChanged(stamp.id, child.size, child.lastModified, child.mimeType, scanStartedAt)
                    else -> seen += stamp.id
                }
                if (pending.size >= INSERT_CHUNK) flush()
            }
            _jobState.update { it.copy(progress = "Memindai ${tree.label}: ${files} file") }
        }
        flush()
        for (chunk in seen.chunked(SQL_CHUNK)) dao.markSeen(chunk, scanStartedAt)
        val missing = if (complete) dao.markMissing(tree.id, scanStartedAt) else 0
        return TreeScan(files, added, missing, complete, error)
    }

    private class Child(val documentId: String, val name: String, val mimeType: String?, val size: Long, val lastModified: Long)

    private fun listChildren(treeUri: Uri, parentDocumentId: String): List<Child>? {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        return try {
            resolver.query(uri, CHILD_PROJECTION, null, null, null)?.use { c ->
                val out = ArrayList<Child>(c.count)
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    out += Child(
                        documentId = id,
                        name = name,
                        mimeType = c.getString(2),
                        size = if (c.isNull(3)) 0L else c.getLong(3),
                        lastModified = if (c.isNull(4)) 0L else c.getLong(4)
                    )
                }
                out
            }
        } catch (e: Exception) {
            null
        }
    }

    // =====================================================================
    // Pencocokan pengirim (kesimpulan ketat, bisa dimatikan di Pengaturan)
    // =====================================================================

    suspend fun matchSenders(now: Long): Int = withContext(Dispatchers.IO) {
        if (!settings.current().mediaSenderMatching) return@withContext 0
        val trees = dao.getTrees().associateBy { it.id }
        val files = dao.unmatchedSince(now - MATCH_LOOKBACK_MS).filter { trees[it.treeId]?.sourcePackage != null }
        if (files.isEmpty()) return@withContext 0
        val from = files.minOf { it.lastModified } - SenderMatcher.AFTER_NOTIFICATION_MS - 60_000L
        val to = files.maxOf { it.lastModified } + SenderMatcher.BEFORE_NOTIFICATION_MS + 60_000L
        val notifications = messages.mediaCandidates(MEDIA_MESSAGE_TYPES, from, to)
        if (notifications.isEmpty()) return@withContext 0
        val matches = SenderMatcher.match(
            files = files.map {
                SenderMatcher.FileCandidate(
                    id = it.id,
                    category = MediaCategory.fromName(it.category),
                    direction = MediaDirection.fromName(it.direction),
                    sourcePackage = trees.getValue(it.treeId).sourcePackage!!,
                    savedAt = it.lastModified
                )
            },
            notifications = notifications.map {
                SenderMatcher.NotificationCandidate(
                    messageId = it.id,
                    type = MessageType.fromName(it.messageType),
                    sourcePackage = it.sourcePackage,
                    timestamp = it.originalTimestamp,
                    isOutgoing = it.isOutgoing,
                    isViewOnce = it.isViewOnce
                )
            },
            alreadyMatchedMessages = dao.matchedMessageIds().toSet()
        )
        var applied = 0
        for (m in matches) applied += dao.setMatch(m.fileId, m.messageId, SenderMatcher.METHOD)
        applied
    }

    suspend fun clearMatches() = withContext(Dispatchers.IO) { dao.clearMatches() }

    // =====================================================================
    // Membaca
    // =====================================================================

    fun observeFiles(filter: MediaFilter, limit: Int = 900): Flow<List<MediaFileItem>> =
        combine(
            dao.observeFiles(
                category = filter.category?.name,
                direction = filter.direction?.name,
                query = filter.query.trim().takeIf { it.isNotEmpty() },
                from = filter.from,
                to = filter.to,
                limit = limit
            ),
            dao.observeTrees()
        ) { rows, trees ->
            val byId = trees.associateBy { it.id }
            rows.mapNotNull { r -> byId[r.treeId]?.let { r.toItem(it) } }
        }.flowOn(Dispatchers.Default)

    fun observeFile(id: Long): Flow<MediaFileItem?> =
        combine(dao.observeFile(id), dao.observeTrees()) { row, trees ->
            row?.let { r -> trees.firstOrNull { it.id == r.treeId }?.let { r.toItem(it) } }
        }

    fun observeCategoryStats(): Flow<List<MediaCategoryCount>> = dao.observeCategoryStats().map { list ->
        list.map { MediaCategoryCount(MediaCategory.fromName(it.category), it.fileCount, it.totalBytes) }
            .sortedByDescending { it.files }
    }

    fun observeFileCount(): Flow<Int> = dao.observeCount()

    /** Riwayat notifikasi media (dari arsip notifikasi), dengan file yang cocok bila ada. */
    fun observeMediaNotifications(viewOnceOnly: Boolean, limit: Int = 600): Flow<List<MediaNotificationItem>> =
        combine(messages.observeMediaNotifications(MEDIA_MESSAGE_TYPES, viewOnceOnly, limit), dao.observeMatchedPairs()) { rows, pairs ->
            val fileByMessage = pairs.associate { it.messageId to it.fileId }
            rows.map { r ->
                val m = r.message
                MediaNotificationItem(
                    messageId = m.id,
                    conversationId = m.conversationId,
                    conversationKey = r.conversationKey,
                    conversationTitle = crypto.decryptOrNull(r.conversationTitle, Field.CONVERSATION_TITLE) ?: "(tidak dapat dibaca)",
                    isGroup = r.conversationIsGroup,
                    sender = crypto.decryptOrNull(m.senderNameEncrypted, Field.SENDER_NAME) ?: "(tidak dapat dibaca)",
                    type = MessageType.fromName(m.messageType),
                    timestamp = m.originalTimestamp,
                    sourcePackage = m.sourcePackage,
                    isViewOnce = m.isViewOnce,
                    preview = crypto.decryptOrNull(m.messageBodyEncrypted, Field.MESSAGE_BODY),
                    matchedFileId = fileByMessage[m.id]
                )
            }
        }.flowOn(Dispatchers.Default)

    fun observeViewOnceCount(): Flow<Int> = messages.observeViewOnceCount()

    /** Notifikasi media yang dicocokkan dengan sebuah file (untuk layar detail). */
    fun observeMatchedNotification(messageId: Long): Flow<MediaNotificationItem?> =
        messages.observeWithConversation(messageId).map { r ->
            r?.let {
                val m = it.message
                MediaNotificationItem(
                    messageId = m.id,
                    conversationId = m.conversationId,
                    conversationKey = it.conversationKey,
                    conversationTitle = crypto.decryptOrNull(it.conversationTitle, Field.CONVERSATION_TITLE) ?: "(tidak dapat dibaca)",
                    isGroup = it.conversationIsGroup,
                    sender = crypto.decryptOrNull(m.senderNameEncrypted, Field.SENDER_NAME) ?: "(tidak dapat dibaca)",
                    type = MessageType.fromName(m.messageType),
                    timestamp = m.originalTimestamp,
                    sourcePackage = m.sourcePackage,
                    isViewOnce = m.isViewOnce,
                    preview = crypto.decryptOrNull(m.messageBodyEncrypted, Field.MESSAGE_BODY),
                    matchedFileId = null
                )
            }
        }.flowOn(Dispatchers.Default)

    // =====================================================================
    // Cadangan lokal ke folder pilihan pengguna
    // =====================================================================

    fun observeBackupCounts(): Flow<Triple<Int, Int, Long>> =
        combine(dao.observeBackedUp(), dao.observePendingBackup(), dao.observePendingBackupBytes()) { done, pending, bytes ->
            Triple(done, pending, bytes)
        }

    sealed interface SetBackupFolderResult {
        data object Ok : SetBackupFolderResult
        data class Failed(val reason: String) : SetBackupFolderResult
    }

    suspend fun setBackupFolder(uri: Uri): SetBackupFolderResult = withContext(Dispatchers.IO) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            return@withContext SetBackupFolderResult.Failed("Android tidak memberikan izin tulis permanen untuk folder ini.")
        }
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (e: Exception) {
            return@withContext SetBackupFolderResult.Failed("Lokasi yang dipilih bukan folder.")
        }
        if (treeDocId.contains("Android/media/com.whatsapp")) {
            releaseReadWrite(uri)
            return@withContext SetBackupFolderResult.Failed("Pilih folder di luar folder WhatsApp agar cadangan tidak tercampur dengan media aslinya.")
        }
        val previous = settings.current().mediaBackupTreeUri
        settings.setMediaBackupTree(uri.toString())
        if (previous != null && previous != uri.toString()) {
            releaseReadWrite(Uri.parse(previous))
            dao.resetBackupMarks() // folder baru: semua file perlu dicadangkan lagi
        }
        activity.log(ActivityType.MEDIA_BACKUP, "Folder tujuan cadangan media dipilih: ${labelFor(treeDocId, null)}")
        SetBackupFolderResult.Ok
    }

    suspend fun clearBackupFolder() = withContext(Dispatchers.IO) {
        settings.current().mediaBackupTreeUri?.let { releaseReadWrite(Uri.parse(it)) }
        settings.setMediaBackupTree(null)
        dao.resetBackupMarks()
    }

    fun backupFolderLabel(uriString: String?): String? = uriString?.let {
        try {
            labelFor(DocumentsContract.getTreeDocumentId(Uri.parse(it)), null)
        } catch (_: Exception) {
            null
        }
    }

    data class BackupRun(val copied: Int, val skippedExisting: Int, val failed: Int, val remaining: Int, val bytes: Long, val error: String?)

    /** Menyalin file yang belum dicadangkan sampai batas waktu. Aman dipanggil berulang (melanjutkan sisanya). */
    suspend fun backupBatch(categories: Set<MediaCategory>, budgetMillis: Long): BackupRun = withContext(Dispatchers.IO) {
        backupMutex.withLock {
            val target = settings.current().mediaBackupTreeUri
                ?: return@withLock BackupRun(0, 0, 0, 0, 0, "Folder tujuan cadangan belum dipilih.")
            val targetUri = Uri.parse(target)
            if (persistedUris().none { it.uri == targetUri && it.isWritePermission }) {
                return@withLock BackupRun(0, 0, 0, 0, 0, "Izin tulis folder cadangan sudah tidak berlaku. Pilih ulang foldernya.")
            }
            val names = categories.map { it.name }
            if (names.isEmpty()) return@withLock BackupRun(0, 0, 0, 0, 0, "Pilih minimal satu jenis media.")
            _jobState.update { it.copy(backingUp = true, progress = "Menyiapkan cadangan…") }
            try {
                val deadline = System.currentTimeMillis() + budgetMillis
                val rootDocId = DocumentsContract.getTreeDocumentId(targetUri)
                val trees = dao.getTrees().associateBy { it.id }
                val folders = HashMap<String, BackupFolder>()
                var copied = 0
                var skipped = 0
                var failed = 0
                var bytes = 0L
                var afterId = 0L
                var error: String? = null
                outer@ while (System.currentTimeMillis() < deadline) {
                    val batch = dao.pendingBackup(names, afterId, 40)
                    if (batch.isEmpty()) break
                    for (f in batch) {
                        afterId = f.id
                        if (System.currentTimeMillis() >= deadline) break@outer
                        val tree = trees[f.treeId] ?: continue
                        val source = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree.treeUri), f.documentId)
                        val category = MediaCategory.fromName(f.category)
                        var folder = folders[category.name]
                        if (folder == null) {
                            folder = openBackupFolder(targetUri, rootDocId, folderNameFor(category, tree.sourcePackage))
                            if (folder == null) {
                                error = "Tidak dapat membuat subfolder di folder cadangan."
                                break@outer
                            }
                            folders[category.name] = folder
                        }
                        val existingSize = folder.existing[f.displayName]
                        if (existingSize != null && existingSize == f.sizeBytes) {
                            dao.markBackedUp(f.id, System.currentTimeMillis(), f.sizeBytes)
                            skipped++
                            continue
                        }
                        val written = copyFile(source, targetUri, folder.documentId, f.displayName, f.mimeType)
                        if (written != null && (f.sizeBytes <= 0L || written == f.sizeBytes)) {
                            dao.markBackedUp(f.id, System.currentTimeMillis(), written)
                            folder.existing[f.displayName] = written
                            copied++
                            bytes += written
                        } else {
                            failed++
                        }
                        _jobState.update { it.copy(progress = "Mencadangkan: $copied file tersalin") }
                    }
                }
                val remaining = dao.countPendingBackup(names)
                val run = BackupRun(copied, skipped, failed, remaining, bytes, error)
                if (copied > 0 || failed > 0 || error != null) {
                    activity.log(ActivityType.MEDIA_BACKUP, describe(run))
                }
                _jobState.update { it.copy(lastResult = describe(run)) }
                run
            } finally {
                _jobState.update { it.copy(backingUp = false, progress = null) }
            }
        }
    }

    private class BackupFolder(val documentId: String, val existing: HashMap<String, Long>)

    private fun folderNameFor(category: MediaCategory, pkg: String?): String {
        val app = if (pkg == MonitoredApps.WHATSAPP_BUSINESS) "WhatsApp Business" else "WhatsApp"
        return "$app - ${category.label}"
    }

    /** Mencari/membuat subfolder "MessageVault Media/<nama>" di folder tujuan, beserta daftar file yang sudah ada. */
    private fun openBackupFolder(targetUri: Uri, rootDocId: String, name: String): BackupFolder? {
        val baseId = findOrCreateDir(targetUri, rootDocId, BACKUP_ROOT_NAME) ?: return null
        val dirId = findOrCreateDir(targetUri, baseId, name) ?: return null
        val existing = HashMap<String, Long>()
        listChildren(targetUri, dirId)?.forEach { if (it.mimeType != Document.MIME_TYPE_DIR) existing[it.name] = it.size }
        return BackupFolder(dirId, existing)
    }

    private fun findOrCreateDir(treeUri: Uri, parentId: String, name: String): String? {
        listChildren(treeUri, parentId)?.firstOrNull { it.name == name && it.mimeType == Document.MIME_TYPE_DIR }?.let { return it.documentId }
        return try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
            DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, name)
                ?.let { DocumentsContract.getDocumentId(it) }
        } catch (e: Exception) {
            null
        }
    }

    /** Menyalin satu file; mengembalikan jumlah byte tertulis, atau null bila gagal (salinan setengah jadi dihapus). */
    private fun copyFile(source: Uri, treeUri: Uri, dirId: String, name: String, mime: String?): Long? {
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, dirId)
        val dest = try {
            DocumentsContract.createDocument(resolver, parent, mime ?: "application/octet-stream", name)
        } catch (e: Exception) {
            null
        } ?: return null
        return try {
            var total = 0L
            resolver.openInputStream(source).use { input ->
                resolver.openOutputStream(dest, "w").use { output ->
                    if (input == null || output == null) throw IllegalStateException("stream null")
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        total += n
                    }
                    output.flush()
                }
            }
            total
        } catch (e: Exception) {
            try {
                DocumentsContract.deleteDocument(resolver, dest)
            } catch (_: Exception) {
            }
            null
        }
    }

    // =====================================================================
    // Hapus semua (bagian dari "Hapus seluruh arsip")
    // =====================================================================

    /** Melepas semua izin folder yang pernah diberikan. Data indeks ikut hilang bersama database. */
    suspend fun releaseAllPermissions() = withContext(Dispatchers.IO) {
        for (p in persistedUris()) {
            try {
                var flags = 0
                if (p.isReadPermission) flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (p.isWritePermission) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                resolver.releasePersistableUriPermission(p.uri, flags)
            } catch (_: Exception) {
            }
        }
        settings.setMediaBackupTree(null)
    }

    // =====================================================================
    // Utilitas
    // =====================================================================

    private fun persistedUris() = try {
        resolver.persistedUriPermissions
    } catch (_: Exception) {
        emptyList()
    }

    private fun persistedReadUris(): Set<Uri> = persistedUris().filter { it.isReadPermission }.map { it.uri }.toSet()

    private fun releaseRead(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
    }

    private fun releaseReadWrite(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (_: Exception) {
            releaseRead(uri)
        }
    }

    private fun packageFromDocId(docId: String): String? = when {
        docId.contains("/${MonitoredApps.WHATSAPP_BUSINESS}/") || docId.endsWith("/${MonitoredApps.WHATSAPP_BUSINESS}") ->
            MonitoredApps.WHATSAPP_BUSINESS
        docId.contains("/${MonitoredApps.WHATSAPP}/") || docId.endsWith("/${MonitoredApps.WHATSAPP}") ->
            MonitoredApps.WHATSAPP
        else -> null
    }

    private fun labelFor(docId: String, pkg: String?): String {
        val path = docId.substringAfter(':', docId).trim('/')
        val tail = path.split('/').takeLast(2).joinToString("/").ifEmpty { "Penyimpanan" }
        return when (pkg) {
            MonitoredApps.WHATSAPP -> "WhatsApp · $tail"
            MonitoredApps.WHATSAPP_BUSINESS -> "WhatsApp Business · $tail"
            else -> tail
        }
    }

    private fun MediaTreeEntity.toItem(granted: Set<Uri>): MediaTreeItem {
        val uri = Uri.parse(treeUri)
        return MediaTreeItem(id, uri, sourcePackage, label, grantedAt, lastScanAt, lastScanFiles, lastError, uri in granted)
    }

    private fun MediaFileEntity.toItem(tree: MediaTreeEntity) = MediaFileItem(
        id = id,
        treeId = treeId,
        uri = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree.treeUri), documentId),
        relativePath = relativePath,
        displayName = displayName,
        mimeType = mimeType,
        category = MediaCategory.fromName(category),
        direction = MediaDirection.fromName(direction),
        sizeBytes = sizeBytes,
        lastModified = lastModified,
        nameDate = nameDate,
        sourcePackage = tree.sourcePackage,
        matchedMessageId = matchedMessageId,
        backedUpAt = backedUpAt
    )

    private fun describe(s: ScanSummary): String = buildString {
        append("Pemindaian: ${s.files} file, ${s.added} baru")
        if (s.missing > 0) append(", ${s.missing} sudah tidak ada di folder")
        if (s.matched > 0) append(", ${s.matched} cocok dengan notifikasi")
        if (!s.complete) append(" (belum selesai, dilanjutkan nanti)")
        if (s.errors.isNotEmpty()) append(". Kendala: ").append(s.errors.joinToString("; "))
    }

    private fun describe(r: BackupRun): String = buildString {
        append("Cadangan: ${r.copied} file tersalin")
        if (r.skippedExisting > 0) append(", ${r.skippedExisting} sudah ada")
        if (r.failed > 0) append(", ${r.failed} gagal")
        append(", sisa ${r.remaining}")
        r.error?.let { append(". ").append(it) }
    }

    companion object {
        const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        const val BACKUP_ROOT_NAME = "MessageVault Media"
        private const val MAX_DEPTH = 6
        private const val INSERT_CHUNK = 400
        private const val SQL_CHUNK = 500
        private const val MATCH_LOOKBACK_MS = 30L * 24 * 60 * 60 * 1000

        val MEDIA_MESSAGE_TYPES: List<String> = MessageType.entries.filter { it.isMedia }.map { it.name }

        /** Jenis media yang dicadangkan bila pengguna tidak memilih sendiri. */
        val DEFAULT_BACKUP_CATEGORIES: Set<MediaCategory> = setOf(
            MediaCategory.IMAGE, MediaCategory.VIDEO, MediaCategory.DOCUMENT, MediaCategory.AUDIO,
            MediaCategory.VOICE, MediaCategory.VIDEO_NOTE, MediaCategory.GIF
        )

        private val CHILD_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED
        )
    }
}
