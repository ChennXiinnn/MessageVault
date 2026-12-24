package com.messagevault.app.data.repo

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.room.withTransaction
import com.messagevault.app.BuildConfig
import com.messagevault.app.core.BackupCrypto
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.Fingerprints
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.SourceType
import com.messagevault.app.core.status.StatusIdentity
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.AppSettingEntity
import com.messagevault.app.data.db.ArchivedMessageEntity
import com.messagevault.app.data.db.BackupHistoryEntity
import com.messagevault.app.data.db.BdDailyEntity
import com.messagevault.app.data.db.BdFieldLessonEntity
import com.messagevault.app.data.db.BdGroupEntity
import com.messagevault.app.data.db.BdLessonEntity
import com.messagevault.app.data.db.ContactEntity
import com.messagevault.app.data.db.ConversationEntity
import com.messagevault.app.data.db.ImportedChatEntity
import com.messagevault.app.data.db.StatusPostEntity
import com.messagevault.app.data.db.StatusViewerEntity
import com.messagevault.app.data.settings.PortableSettings
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Backup & restore arsip MessageVault ke file terenkripsi (.mvbak).
 *
 * Isi file: JSON (di-stream, hemat memori) → GZIP → AES-256-GCM dengan kunci dari password
 * (PBKDF2). File bisa dipulihkan di HP lain karena tidak bergantung pada Android Keystore.
 * Sidik jari anti-duplikat dihitung ulang dari data mentah saat dipulihkan.
 */
class BackupRepository(
    context: Context,
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val archive: ArchiveRepository,
    private val settings: SettingsRepository,
    private val settingsMirror: SettingsTableMirror,
    /** Dipanggil sesudah pelajaran asisten dipulihkan, supaya kemampuannya dilatih ulang. */
    private val onLearningRestored: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val history = db.backupHistoryDao()

    data class ExportResult(val conversations: Int, val messages: Int, val skippedUnreadable: Int, val sizeBytes: Long)

    data class BackupHeader(
        val createdAt: Long,
        val appVersion: String,
        val conversations: Int,
        val contacts: Int,
        val importedChats: Int,
        val messages: Int
    )

    /** Backup yang sudah berhasil didekripsi dan siap dipulihkan. */
    class OpenedBackup internal constructor(
        val header: BackupHeader,
        val label: String?,
        internal val gzippedJson: ByteArray
    )

    data class RestoreResult(
        val inserted: Int,
        val duplicates: Int,
        val conversationsCreated: Int,
        val replaced: Boolean,
        /** Jumlah pengaturan portabel yang diterapkan (hanya mode ganti; mode gabung selalu 0). */
        val settingsRestored: Int = 0
    )

    fun observeHistory(limit: Int = 20): Flow<List<BackupHistoryEntity>> = history.observeRecent(limit)

    fun observeLastExport(): Flow<BackupHistoryEntity?> = history.observeLastExport()

    fun localDatabaseSizeBytes(): Long {
        val dbFile = appContext.getDatabasePath(AppDatabase.NAME)
        var total = 0L
        for (suffix in listOf("", "-wal", "-shm")) {
            val f = java.io.File(dbFile.path + suffix)
            if (f.exists()) total += f.length()
        }
        return total
    }

    // =====================================================================
    // Ekspor
    // =====================================================================

    suspend fun export(uri: Uri, password: CharArray, label: String?): ExportResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        try {
            crypto.ensureReady()
            // Pastikan tabel app_settings memuat pengaturan terbaru sebelum ikut diekspor.
            settingsMirror.sync(PortableSettings.encode(settings.current()), now)
            val (gzipped, counts) = buildPayload(now)
            val encrypted = BackupCrypto.encrypt(gzipped, password)
            val out = appContext.contentResolver.openOutputStream(uri, "w")
                ?: throw IOException("Lokasi penyimpanan tidak dapat ditulisi.")
            out.use { it.write(encrypted) }
            val result = ExportResult(counts.first, counts.second, counts.third, encrypted.size.toLong())
            history.insert(
                BackupHistoryEntity(
                    operation = OP_EXPORT, createdAt = now, fileLabel = label, messageCount = result.messages,
                    sizeBytes = result.sizeBytes, status = STATUS_SUCCESS, errorMessage = null
                )
            )
            result
        } catch (e: Exception) {
            history.insert(
                BackupHistoryEntity(
                    operation = OP_EXPORT, createdAt = now, fileLabel = label, messageCount = 0,
                    sizeBytes = null, status = STATUS_FAILED, errorMessage = e.message?.take(200)
                )
            )
            throw e
        } finally {
            password.fill('\u0000')
        }
    }

    /** @return (gzip JSON, Triple(jumlah percakapan, jumlah pesan, pesan yang tak terbaca)) */
    private suspend fun buildPayload(now: Long): Pair<ByteArray, Triple<Int, Int, Int>> {
        val conversations = db.conversationDao().getAll()
        val contacts = db.contactDao().getAll()
        val imported = db.importedChatDao().getAll()
        val settings = db.appSettingDao().getAll()
        val messageDao = db.messageDao()
        val messageTotal = messageDao.count()

        var written = 0
        var skipped = 0
        val bytes = ByteArrayOutputStream()
        JsonWriter(OutputStreamWriter(GZIPOutputStream(bytes), Charsets.UTF_8)).use { w ->
            w.beginObject()
            w.name("format").value(FORMAT)
            w.name("version").value(FORMAT_VERSION.toLong())
            w.name("app_version").value(BuildConfig.VERSION_NAME)
            w.name("created_at").value(now)
            w.name("counts").beginObject()
                .name("conversations").value(conversations.size.toLong())
                .name("contacts").value(contacts.size.toLong())
                .name("imported_chats").value(imported.size.toLong())
                .name("messages").value(messageTotal.toLong())
                .endObject()

            w.name("app_settings").beginArray()
            for (s in settings) {
                w.beginObject().name("key").value(s.key).name("value").value(s.value).name("updated_at").value(s.updatedAt).endObject()
            }
            w.endArray()

            w.name("conversations").beginArray()
            for (c in conversations) {
                val keySource = crypto.decryptOrNull(c.keySourceEncrypted, Field.CONVERSATION_KEY_SOURCE) ?: continue
                w.beginObject()
                w.name("id").value(c.id)
                w.name("key_source").value(keySource)
                w.name("title").value(crypto.decryptOrNull(c.titleEncrypted, Field.CONVERSATION_TITLE) ?: "Tanpa nama")
                w.name("is_group").value(c.isGroup)
                w.name("source_package").value(c.sourcePackage)
                w.name("origin").value(c.origin)
                w.name("created_at").value(c.createdAt)
                w.name("last_message_at").value(c.lastMessageAt)
                w.endObject()
            }
            w.endArray()

            w.name("contacts").beginArray()
            for (c in contacts) {
                val name = crypto.decryptOrNull(c.displayNameEncrypted, Field.CONTACT_NAME) ?: continue
                w.beginObject()
                w.name("id").value(c.id)
                w.name("name").value(name)
                w.name("is_self").value(c.isSelf)
                w.name("first_seen_at").value(c.firstSeenAt)
                w.name("last_seen_at").value(c.lastSeenAt)
                w.endObject()
            }
            w.endArray()

            w.name("imported_chats").beginArray()
            for (i in imported) {
                w.beginObject()
                w.name("id").value(i.id)
                w.name("conversation_id").value(i.conversationId)
                w.nullableString("file_name", crypto.decryptOrNull(i.fileNameEncrypted, Field.FILE_NAME))
                w.name("file_fingerprint").value(i.fileFingerprint)
                w.name("file_format").value(i.fileFormat)
                w.name("imported_at").value(i.importedAt)
                w.name("parsed_count").value(i.parsedCount.toLong())
                w.name("inserted_count").value(i.insertedCount.toLong())
                w.name("duplicate_count").value(i.duplicateCount.toLong())
                w.name("attachment_count").value(i.attachmentCount.toLong())
                w.nullableLong("first_message_at", i.firstMessageAt)
                w.nullableLong("last_message_at", i.lastMessageAt)
                w.name("date_order").value(i.dateOrder)
                w.nullableString("self_name", crypto.decryptOrNull(i.selfNameEncrypted, Field.CONTACT_NAME))
                w.endObject()
            }
            w.endArray()

            w.name("messages").beginArray()
            var offset = 0
            while (true) {
                val page = messageDao.page(PAGE_SIZE, offset)
                if (page.isEmpty()) break
                offset += page.size
                for (m in page) {
                    val sender = crypto.decryptOrNull(m.senderNameEncrypted, Field.SENDER_NAME)
                    val body = crypto.decryptOrNull(m.messageBodyEncrypted, Field.MESSAGE_BODY)
                    if (sender == null || (m.messageBodyEncrypted != null && body == null)) {
                        skipped++
                        continue
                    }
                    w.beginObject()
                    w.name("id").value(m.id)
                    w.name("conversation_id").value(m.conversationId)
                    w.nullableLong("contact_id", m.contactId)
                    w.name("sender").value(sender)
                    w.nullableString("body", body)
                    w.name("message_type").value(m.messageType)
                    w.name("source_type").value(m.sourceType)
                    w.nullableString("source_package", m.sourcePackage)
                    w.name("is_outgoing").value(m.isOutgoing)
                    w.name("content_available").value(m.contentAvailable)
                    w.name("original_timestamp").value(m.originalTimestamp)
                    w.name("captured_timestamp").value(m.capturedTimestamp)
                    w.name("deleted_status").value(m.deletedStatus)
                    w.nullableLong("deleted_detected_at", m.deletedDetectedAt)
                    w.name("is_favorite").value(m.isFavorite)
                    w.nullableString("import_source", m.importSource)
                    w.nullableLong("imported_chat_id", m.importedChatId)
                    w.nullableString("attachment_name", crypto.decryptOrNull(m.attachmentNameEncrypted, Field.ATTACHMENT_NAME))
                    w.name("is_edited").value(m.isEdited)
                    w.name("sequence_index").value(m.sequenceIndex.toLong())
                    w.nullableLong("revision_of_id", m.revisionOfId)
                    w.name("created_at").value(m.createdAt)
                    w.name("is_view_once").value(m.isViewOnce)
                    w.endObject()
                    written++
                }
            }
            w.endArray()

            // Story Analytics (sejak 1.1.0). Versi lama melewati bagian yang tidak dikenalnya.
            val statusDao = db.statusDao()
            w.name("status_posts").beginArray()
            for (p in statusDao.getAllPosts()) {
                w.beginObject()
                w.name("id").value(p.id)
                w.name("source_package").value(p.sourcePackage)
                w.nullableLong("posted_at", p.postedAt)
                w.nullableString("posted_precision", p.postedPrecision)
                w.name("identity").value(p.identity)
                w.nullableLong("reported_viewers", p.reportedViewers?.toLong())
                w.nullableString("label", crypto.decryptOrNull(p.labelEncrypted, Field.STATUS_LABEL))
                w.name("first_captured_at").value(p.firstCapturedAt)
                w.name("last_captured_at").value(p.lastCapturedAt)
                w.name("created_at").value(p.createdAt)
                w.endObject()
            }
            w.endArray()
            w.name("status_viewers").beginArray()
            for (v in statusDao.getAllViewers()) {
                val name = crypto.decryptOrNull(v.displayNameEncrypted, Field.VIEWER_NAME) ?: continue
                w.beginObject()
                w.name("status_id").value(v.statusId)
                w.name("name").value(name)
                w.nullableLong("viewed_at", v.viewedAt)
                w.nullableString("viewed_text", v.viewedText)
                w.nullableString("viewed_precision", v.viewedPrecision)
                w.name("liked")
                val liked = v.liked
                if (liked == null) w.nullValue() else w.value(liked)
                w.name("first_captured_at").value(v.firstCapturedAt)
                w.name("last_captured_at").value(v.lastCapturedAt)
                w.endObject()
            }
            w.endArray()
            writeLearning(w)
            w.endObject()
        }
        return bytes.toByteArray() to Triple(conversations.size, written, skipped)
    }

    /**
     * Yang diajarkan ke asisten dan grup yang dibaca (sejak 2.1.0), supaya tidak mulai dari nol di HP baru. Laporan yang sudah disaring dan
     * pengetahuan Base Control tidak ikut: laporannya bisa disaring ulang dari pesannya, dan berkas pengetahuannya dimasukkan sendiri.
     */
    private suspend fun writeLearning(w: JsonWriter) {
        w.name("bd_groups").beginArray()
        for (g in db.bdDao().allGroups()) {
            w.beginObject().name("conversation_id").value(g.conversationId).name("excluded").value(g.excluded).name("added_at").value(g.addedAt).endObject()
        }
        w.endArray()
        w.name("bd_lessons").beginArray()
        for (l in db.bdDao().lessons()) {
            val text = crypto.decryptOrNull(l.textEncrypted, Field.BD_LESSON) ?: continue
            w.beginObject().name("text").value(text).name("is_report").value(l.isReport)
            w.nullableString("intent", l.intent)
            w.name("created_at").value(l.createdAt).endObject()
        }
        w.endArray()
        w.name("bd_field_lessons").beginArray()
        for (l in db.assistantDao().fieldLessons()) {
            val text = crypto.decryptOrNull(l.textEncrypted, Field.BD_LESSON) ?: continue
            val value = crypto.decryptOrNull(l.valueEncrypted, Field.BD_LESSON) ?: continue
            w.beginObject().name("part").value(l.part).name("text").value(text).name("value").value(value).name("created_at").value(l.createdAt).endObject()
        }
        w.endArray()
        w.name("bd_daily").beginArray()
        for (d in db.assistantDao().allDaily()) {
            w.beginObject().name("day").value(d.day).name("read").value(d.read.toLong()).name("reports").value(d.reports.toLong())
                .name("checked").value(d.checked.toLong()).name("right").value(d.right.toLong()).endObject()
        }
        w.endArray()
    }

    // =====================================================================
    // Membuka & memulihkan
    // =====================================================================

    suspend fun open(uri: Uri, password: CharArray, label: String?): OpenedBackup = withContext(Dispatchers.IO) {
        try {
            val raw = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IOException("File backup tidak dapat dibuka.")
            val gzipped = BackupCrypto.decrypt(raw, password)
            OpenedBackup(readHeader(gzipped), label, gzipped)
        } finally {
            password.fill('\u0000')
        }
    }

    private fun readHeader(gzipped: ByteArray): BackupHeader {
        jsonReader(gzipped).use { r ->
            var format: String? = null
            var createdAt = 0L
            var appVersion = "?"
            var counts: Map<String, Any?> = emptyMap()
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "format" -> format = r.nextString()
                    "version" -> {
                        val v = r.nextInt()
                        if (v > FORMAT_VERSION) throw BackupCrypto.InvalidBackupException("Backup dibuat oleh versi MessageVault yang lebih baru.")
                    }
                    "app_version" -> appVersion = r.nextString()
                    "created_at" -> createdAt = r.nextLong()
                    "counts" -> {
                        counts = r.readFlatObject()
                        break
                    }
                    else -> r.skipValue()
                }
            }
            if (format != FORMAT) throw BackupCrypto.InvalidBackupException("Isi file bukan arsip MessageVault.")
            return BackupHeader(
                createdAt = createdAt,
                appVersion = appVersion,
                conversations = counts.int("conversations") ?: 0,
                contacts = counts.int("contacts") ?: 0,
                importedChats = counts.int("imported_chats") ?: 0,
                messages = counts.int("messages") ?: 0
            )
        }
    }

    /**
     * Memulihkan backup dalam SATU transaksi database: jika gagal di tengah jalan,
     * semua perubahan dibatalkan dan arsip lama tetap utuh.
     * @param replace true = kosongkan arsip lalu pulihkan; false = gabungkan (lewati duplikat).
     */
    suspend fun restore(
        opened: OpenedBackup,
        replace: Boolean,
        onProgress: (done: Int, total: Int) -> Unit
    ): RestoreResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val operation = if (replace) OP_RESTORE_REPLACE else OP_IMPORT_MERGE
        try {
            crypto.ensureReady()
            val restoredSettings = LinkedHashMap<String, String>()
            val committed = db.withTransaction { restoreInTransaction(opened, replace, onProgress, restoredSettings) }
            // Pengaturan baru diterapkan SETELAH transaksi berhasil, agar restore yang gagal tidak
            // meninggalkan pengaturan setengah jadi. Mode gabung tidak mengubah pengaturan sama sekali.
            val result = if (replace) {
                val update = PortableSettings.decode(restoredSettings)
                if (update.count > 0) settings.applyPortable(update)
                committed.copy(settingsRestored = update.count)
            } else {
                committed
            }
            try {
                settingsMirror.sync(PortableSettings.encode(settings.current()))
            } catch (_: Exception) {
                // Cermin akan diperbarui lagi pada perubahan pengaturan berikutnya / saat ekspor.
            }
            history.insert(
                BackupHistoryEntity(
                    operation = operation, createdAt = now, fileLabel = opened.label, messageCount = result.inserted,
                    sizeBytes = null, status = STATUS_SUCCESS, errorMessage = null
                )
            )
            archive.clearSearchCache()
            onLearningRestored()
            result
        } catch (e: Exception) {
            history.insert(
                BackupHistoryEntity(
                    operation = operation, createdAt = now, fileLabel = opened.label, messageCount = 0,
                    sizeBytes = null, status = STATUS_FAILED, errorMessage = e.message?.take(200)
                )
            )
            throw e
        }
    }

    private suspend fun restoreInTransaction(
        opened: OpenedBackup,
        replace: Boolean,
        onProgress: (Int, Int) -> Unit,
        settingsOut: MutableMap<String, String>
    ): RestoreResult {
        val conversationDao = db.conversationDao()
        val contactDao = db.contactDao()
        val importedDao = db.importedChatDao()
        val messageDao = db.messageDao()
        val settingDao = db.appSettingDao()

        if (replace) {
            db.openHelper.writableDatabase.apply {
                execSQL("DELETE FROM status_viewers")
                execSQL("DELETE FROM status_posts")
                execSQL("DELETE FROM archived_messages")
                execSQL("DELETE FROM imported_chats")
                execSQL("DELETE FROM conversations")
                execSQL("DELETE FROM contacts")
                execSQL("DELETE FROM app_settings")
            }
        }

        val statusDao = db.statusDao()
        val statusMap = HashMap<Long, Pair<Long, String>>() // id Status lama -> (id baru, paket)
        val conversationMap = HashMap<Long, Pair<Long, String>>() // id lama -> (id baru, bahan kunci)
        val contactMap = HashMap<Long, Long>()
        val importedMap = HashMap<Long, Long>()
        val messageMap = HashMap<Long, Long>()
        val revisionLinks = ArrayList<Pair<Long, Long>>() // (id baru, revision_of id lama)
        var conversationsCreated = 0
        var inserted = 0
        var duplicates = 0
        var processed = 0
        val total = opened.header.messages

        jsonReader(opened.gzippedJson).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "app_settings" -> r.forEachObject { o ->
                        // Mode gabung: pengaturan di HP ini dipertahankan, isi backup dilewati.
                        if (!replace) return@forEachObject
                        val key = o.str("key") ?: return@forEachObject
                        val value = o.str("value").orEmpty()
                        settingDao.upsert(AppSettingEntity(key, value, o.long("updated_at") ?: 0L))
                        settingsOut[key] = value
                    }

                    "conversations" -> r.forEachObject { o ->
                        val oldId = o.long("id") ?: return@forEachObject
                        val keySource = o.str("key_source") ?: return@forEachObject
                        val key = crypto.fingerprint(keySource)
                        val existing = conversationDao.findByKey(key)
                        val newId = if (existing != null) {
                            conversationDao.touch(existing.id, o.long("last_message_at") ?: 0L)
                            existing.id
                        } else {
                            conversationsCreated++
                            conversationDao.insert(
                                ConversationEntity(
                                    conversationKey = key,
                                    keySourceEncrypted = crypto.encrypt(keySource, Field.CONVERSATION_KEY_SOURCE),
                                    titleEncrypted = crypto.encrypt(o.str("title") ?: "Tanpa nama", Field.CONVERSATION_TITLE),
                                    isGroup = o.bool("is_group"),
                                    sourcePackage = o.str("source_package") ?: "import",
                                    origin = o.str("origin") ?: SourceType.NOTIFICATION.name,
                                    createdAt = o.long("created_at") ?: System.currentTimeMillis(),
                                    lastMessageAt = o.long("last_message_at") ?: 0L
                                )
                            )
                        }
                        conversationMap[oldId] = newId to keySource
                    }

                    "contacts" -> r.forEachObject { o ->
                        val oldId = o.long("id") ?: return@forEachObject
                        val name = o.str("name") ?: return@forEachObject
                        val isSelf = o.bool("is_self")
                        val key = crypto.fingerprint(Fingerprints.contact(if (isSelf) Fingerprints.SELF_KEY else name))
                        val existing = contactDao.findByKey(key)
                        contactMap[oldId] = existing?.id ?: contactDao.insert(
                            ContactEntity(
                                contactKey = key,
                                displayNameEncrypted = crypto.encrypt(name, Field.CONTACT_NAME),
                                isSelf = isSelf,
                                firstSeenAt = o.long("first_seen_at") ?: 0L,
                                lastSeenAt = o.long("last_seen_at") ?: 0L
                            )
                        )
                    }

                    "imported_chats" -> r.forEachObject { o ->
                        val oldId = o.long("id") ?: return@forEachObject
                        val conversationId = conversationMap[o.long("conversation_id") ?: -1L]?.first ?: return@forEachObject
                        val importedAt = o.long("imported_at") ?: 0L
                        val parsedCount = o.int("parsed_count") ?: 0
                        val existing = importedDao.findSame(conversationId, importedAt, parsedCount)
                        importedMap[oldId] = existing?.id ?: importedDao.insert(
                            ImportedChatEntity(
                                conversationId = conversationId,
                                fileNameEncrypted = o.str("file_name")?.let { crypto.encrypt(it, Field.FILE_NAME) },
                                fileFingerprint = o.str("file_fingerprint") ?: "restored-$oldId",
                                fileFormat = o.str("file_format") ?: ImportSources.EXPORT_TXT,
                                importedAt = importedAt,
                                parsedCount = parsedCount,
                                insertedCount = o.int("inserted_count") ?: 0,
                                duplicateCount = o.int("duplicate_count") ?: 0,
                                attachmentCount = o.int("attachment_count") ?: 0,
                                firstMessageAt = o.long("first_message_at"),
                                lastMessageAt = o.long("last_message_at"),
                                dateOrder = o.str("date_order") ?: "DAY_FIRST",
                                selfNameEncrypted = o.str("self_name")?.let { crypto.encrypt(it, Field.CONTACT_NAME) }
                            )
                        )
                    }

                    "messages" -> r.forEachObject { o ->
                        processed++
                        if (processed % 500 == 0) onProgress(processed, total)
                        val oldId = o.long("id") ?: return@forEachObject
                        val (conversationId, keySource) = conversationMap[o.long("conversation_id") ?: -1L] ?: return@forEachObject
                        val sender = o.str("sender") ?: return@forEachObject
                        val body = o.str("body")
                        val type = MessageType.fromName(o.str("message_type"))
                        val source = SourceType.fromName(o.str("source_type"))
                        val outgoing = o.bool("is_outgoing")
                        val attachment = o.str("attachment_name")
                        val sequence = o.int("sequence_index") ?: 0
                        val timestamp = o.long("original_timestamp") ?: return@forEachObject
                        val status = DeletedStatus.fromName(o.str("deleted_status"))
                        val dedup = crypto.fingerprint(
                            Fingerprints.forStored(keySource, source, type, sender, outgoing, body, attachment, sequence, timestamp)
                        )
                        val rowId = messageDao.insert(
                            ArchivedMessageEntity(
                                conversationId = conversationId,
                                contactId = o.long("contact_id")?.let { contactMap[it] },
                                senderNameEncrypted = crypto.encrypt(sender, Field.SENDER_NAME),
                                messageBodyEncrypted = body?.let { crypto.encrypt(it, Field.MESSAGE_BODY) },
                                messageType = type.name,
                                sourceType = source.name,
                                sourcePackage = o.str("source_package"),
                                isOutgoing = outgoing,
                                contentAvailable = o.bool("content_available", default = true),
                                originalTimestamp = timestamp,
                                capturedTimestamp = o.long("captured_timestamp") ?: timestamp,
                                deletedStatus = status.name,
                                deletedDetectedAt = o.long("deleted_detected_at"),
                                isFavorite = o.bool("is_favorite"),
                                importSource = o.str("import_source"),
                                importedChatId = o.long("imported_chat_id")?.let { importedMap[it] },
                                attachmentNameEncrypted = attachment?.let { crypto.encrypt(it, Field.ATTACHMENT_NAME) },
                                isEdited = o.bool("is_edited"),
                                sequenceIndex = sequence,
                                revisionOfId = null,
                                dedupHash = dedup,
                                createdAt = o.long("created_at") ?: timestamp,
                                isViewOnce = o.bool("is_view_once")
                            )
                        )
                        if (rowId == -1L) {
                            duplicates++
                            // Pesan sudah ada: ambil status penghapusan dari backup bila lebih informatif.
                            if (status != DeletedStatus.NONE) {
                                messageDao.updateStatusByHashes(
                                    listOf(dedup), status.name, o.long("deleted_detected_at"), listOf(DeletedStatus.NONE.name)
                                )
                            }
                        } else {
                            inserted++
                            messageMap[oldId] = rowId
                            o.long("revision_of_id")?.let { revisionLinks += rowId to it }
                        }
                    }

                    "status_posts" -> r.forEachObject { o ->
                        val oldId = o.long("id") ?: return@forEachObject
                        val pkg = o.str("source_package") ?: return@forEachObject
                        val identity = o.str("identity") ?: return@forEachObject
                        val key = crypto.fingerprint(StatusIdentity.statusKeySource(pkg, identity))
                        val existing = statusDao.findPostByKey(key)
                        val newId = if (existing != null) {
                            statusDao.touchPost(existing.id, maxOf(existing.lastCapturedAt, o.long("last_captured_at") ?: 0L), o.int("reported_viewers"))
                            existing.id
                        } else {
                            val firstCaptured = o.long("first_captured_at") ?: System.currentTimeMillis()
                            statusDao.insertPost(
                                StatusPostEntity(
                                    statusKey = key,
                                    sourcePackage = pkg,
                                    postedAt = o.long("posted_at"),
                                    postedPrecision = o.str("posted_precision"),
                                    identity = identity,
                                    reportedViewers = o.int("reported_viewers"),
                                    labelEncrypted = o.str("label")?.let { crypto.encrypt(it, Field.STATUS_LABEL) },
                                    firstCapturedAt = firstCaptured,
                                    lastCapturedAt = o.long("last_captured_at") ?: firstCaptured,
                                    createdAt = o.long("created_at") ?: firstCaptured
                                )
                            ).takeIf { it != -1L } ?: return@forEachObject
                        }
                        statusMap[oldId] = newId to pkg
                    }

                    "status_viewers" -> r.forEachObject { o ->
                        val (statusId, pkg) = statusMap[o.long("status_id") ?: -1L] ?: return@forEachObject
                        val name = o.str("name") ?: return@forEachObject
                        val viewerKey = crypto.fingerprint(StatusIdentity.viewerKeySource(pkg, name))
                        val liked = o["liked"] as? Boolean
                        val existing = statusDao.findViewer(statusId, viewerKey)
                        if (existing != null) {
                            statusDao.touchViewer(
                                existing.id, existing.lastCapturedAt, o.long("viewed_at"), o.str("viewed_text"), o.str("viewed_precision"), liked
                            )
                        } else {
                            val firstCaptured = o.long("first_captured_at") ?: System.currentTimeMillis()
                            statusDao.insertViewer(
                                StatusViewerEntity(
                                    statusId = statusId,
                                    viewerKey = viewerKey,
                                    displayNameEncrypted = crypto.encrypt(name, Field.VIEWER_NAME),
                                    viewedAt = o.long("viewed_at"),
                                    viewedText = o.str("viewed_text"),
                                    viewedPrecision = o.str("viewed_precision"),
                                    liked = liked,
                                    firstCapturedAt = firstCaptured,
                                    lastCapturedAt = o.long("last_captured_at") ?: firstCaptured
                                )
                            )
                        }
                    }

                    // Pelajaran asisten. Mode ganti: yang ada di HP diganti; mode gabung: yang sudah ada di HP dipertahankan.
                    "bd_groups" -> r.forEachObject { o ->
                        val id = conversationMap[o.long("conversation_id") ?: -1L]?.first ?: return@forEachObject
                        if (replace || db.bdDao().group(id) == null) {
                            db.bdDao().putGroup(BdGroupEntity(id, o.long("added_at") ?: System.currentTimeMillis(), o.bool("excluded")))
                        }
                    }

                    "bd_lessons" -> {
                        if (replace) db.bdDao().deleteAllLessons()
                        val known = db.bdDao().lessons().map { it.textHash }.toSet()
                        r.forEachObject { o ->
                            val text = o.str("text") ?: return@forEachObject
                            val hash = BdRepository.textHash(crypto, text)
                            if (hash !in known) db.bdDao().putLesson(
                                BdLessonEntity(
                                    textHash = hash, isReport = o.bool("is_report"), textEncrypted = crypto.encrypt(text, Field.BD_LESSON),
                                    createdAt = o.long("created_at") ?: System.currentTimeMillis(), intent = o.str("intent")
                                )
                            )
                        }
                    }

                    "bd_field_lessons" -> {
                        if (replace) db.assistantDao().deleteAllFieldLessons()
                        val known = db.assistantDao().fieldLessons().map { it.textHash to it.part }.toSet()
                        r.forEachObject { o ->
                            val part = o.str("part") ?: return@forEachObject
                            val text = o.str("text") ?: return@forEachObject
                            val value = o.str("value") ?: return@forEachObject
                            val hash = if (part.startsWith(KnowledgeStore.PREFIX)) KnowledgeStore.textHash(crypto, text) else BdRepository.textHash(crypto, text)
                            if (hash to part !in known) db.assistantDao().putFieldLesson(
                                BdFieldLessonEntity(
                                    textHash = hash, part = part, valueEncrypted = crypto.encrypt(value, Field.BD_LESSON), textEncrypted = crypto.encrypt(text, Field.BD_LESSON),
                                    createdAt = o.long("created_at") ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }

                    "bd_daily" -> {
                        val known = if (replace) emptySet() else db.assistantDao().allDaily().map { it.day }.toSet()
                        val rows = ArrayList<BdDailyEntity>()
                        r.forEachObject { o ->
                            val day = o.str("day")?.takeIf { it !in known } ?: return@forEachObject
                            rows += BdDailyEntity(day, o.int("read") ?: 0, o.int("reports") ?: 0, o.int("checked") ?: 0, o.int("right") ?: 0)
                        }
                        db.assistantDao().putDaily(rows)
                    }

                    else -> r.skipValue()
                }
            }
            r.endObject()
        }

        for ((newId, oldOriginal) in revisionLinks) {
            messageMap[oldOriginal]?.let { messageDao.setRevisionOf(newId, it) }
        }
        onProgress(total, total)
        return RestoreResult(inserted, duplicates, conversationsCreated, replace)
    }

    // =====================================================================
    // Utilitas JSON
    // =====================================================================

    private fun jsonReader(gzipped: ByteArray): JsonReader =
        JsonReader(InputStreamReader(GZIPInputStream(ByteArrayInputStream(gzipped)), Charsets.UTF_8))

    private inline fun JsonReader.forEachObject(action: (Map<String, Any?>) -> Unit) {
        beginArray()
        while (hasNext()) action(readFlatObject())
        endArray()
    }

    private fun JsonReader.readFlatObject(): Map<String, Any?> {
        val map = HashMap<String, Any?>()
        beginObject()
        while (hasNext()) {
            val name = nextName()
            map[name] = when (peek()) {
                JsonToken.NULL -> {
                    nextNull()
                    null
                }
                JsonToken.BOOLEAN -> nextBoolean()
                JsonToken.NUMBER -> nextLong()
                JsonToken.STRING -> nextString()
                else -> {
                    skipValue()
                    null
                }
            }
        }
        endObject()
        return map
    }

    private fun Map<String, Any?>.str(key: String): String? = this[key] as? String
    private fun Map<String, Any?>.long(key: String): Long? = this[key] as? Long
    private fun Map<String, Any?>.int(key: String): Int? = (this[key] as? Long)?.toInt()
    private fun Map<String, Any?>.bool(key: String, default: Boolean = false): Boolean = this[key] as? Boolean ?: default

    private fun JsonWriter.nullableString(name: String, value: String?) {
        name(name)
        if (value == null) nullValue() else value(value)
    }

    private fun JsonWriter.nullableLong(name: String, value: Long?) {
        name(name)
        if (value == null) nullValue() else value(value)
    }

    companion object {
        const val FORMAT = "messagevault-backup"
        const val FORMAT_VERSION = 1
        const val FILE_EXTENSION = "mvbak"
        const val MIME_TYPE = "application/octet-stream"
        const val OP_EXPORT = "EXPORT"
        const val OP_IMPORT_MERGE = "IMPORT_MERGE"
        const val OP_RESTORE_REPLACE = "RESTORE_REPLACE"
        const val STATUS_SUCCESS = "SUCCESS"
        const val STATUS_FAILED = "FAILED"
        private const val PAGE_SIZE = 1000
    }
}
