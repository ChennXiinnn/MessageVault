package com.messagevault.app

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.status.StatusScreenParser
import com.messagevault.app.core.status.TimeExpressionParser
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.DbMigrations
import com.messagevault.app.data.db.MediaFileEntity
import com.messagevault.app.data.db.MediaTreeEntity
import com.messagevault.app.data.repo.ActivityRepository
import com.messagevault.app.data.repo.ActivityType
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.AvatarStore
import com.messagevault.app.data.repo.StatusRepository
import com.messagevault.app.security.CryptoManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uji instrumentasi fitur 1.1.0: migrasi database, Story Analytics, media sekali lihat, & kueri media. */
@RunWith(AndroidJUnit4::class)
class AnalyticsInstrumentedTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var activity: ActivityRepository
    private lateinit var status: StatusRepository
    private val t0 = 1_766_208_000_000L

    @get:Rule
    val migrationHelper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        crypto = CryptoManager(context)
        crypto.ensureReady()
        activity = ActivityRepository(db, crypto)
        status = StatusRepository(db, crypto, AvatarStore(context, crypto), activity)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun migrasi1Ke2MempertahankanPesan() {
        val name = "migrasi-uji.db"
        migrationHelper.createDatabase(name, 1).apply {
            execSQL(
                "INSERT INTO conversations (id, conversation_key, key_source_encrypted, title_encrypted, is_group, source_package, origin, created_at, last_message_at) " +
                    "VALUES (1, 'k1', x'00', x'00', 0, 'com.whatsapp', 'NOTIFICATION', 1, 1)"
            )
            execSQL(
                "INSERT INTO archived_messages (id, conversation_id, contact_id, sender_name_encrypted, message_body_encrypted, message_type, source_type, " +
                    "source_package, is_outgoing, content_available, original_timestamp, captured_timestamp, deleted_status, deleted_detected_at, is_favorite, " +
                    "import_source, imported_chat_id, attachment_name_encrypted, is_edited, sequence_index, revision_of_id, dedup_hash, created_at) " +
                    "VALUES (1, 1, NULL, x'00', NULL, 'IMAGE', 'NOTIFICATION', 'com.whatsapp', 0, 0, 5, 5, 'NONE', NULL, 0, 'notification', NULL, NULL, 0, 0, NULL, 'h1', 5)"
            )
            close()
        }
        val migrated = migrationHelper.runMigrationsAndValidate(name, 2, true, *DbMigrations.ALL)
        migrated.query("SELECT is_view_once FROM archived_messages WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        migrated.query("SELECT COUNT(*) FROM status_posts").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        migrated.close()
    }

    private fun viewerList(
        posted: Long?,
        precision: TimeExpressionParser.Precision?,
        reported: Int?,
        likeSeen: Boolean,
        vararg rows: StatusScreenParser.ViewerRow
    ) = StatusScreenParser.Result.ViewerList(
        headerFound = true,
        headerWindow = 7,
        reportedTotal = reported,
        postedText = null,
        postedAt = posted,
        postedPrecision = precision,
        viewers = rows.toList(),
        likeSignalSeen = likeSeen
    )

    private fun row(name: String, at: Long?, precision: TimeExpressionParser.Precision?, liked: Boolean?) =
        StatusScreenParser.ViewerRow(name = name, timeText = "uji", viewedAt = at, precision = precision, liked = liked, avatar = null)

    @Test
    fun penontonStatusTercatatTanpaAngkaKarangan() = runBlocking<Unit> {
        val pkg = MonitoredApps.WHATSAPP
        val posted = t0
        val first = viewerList(
            posted, TimeExpressionParser.Precision.RELATIVE, 3, true,
            row("Budi", t0 + 5 * 60_000, TimeExpressionParser.Precision.RELATIVE, true),
            row("Sari", t0 + 9 * 60_000, TimeExpressionParser.Precision.RELATIVE, false)
        )
        val id = status.resolvePost(pkg, first, t0 + 10 * 60_000, t0 + 10 * 60_000)
        val r1 = status.recordViewers(id, pkg, first, t0 + 10 * 60_000, wantAvatars = false)
        assertEquals(2, r1.newViewers)
        assertEquals(2, r1.totalCaptured)

        // Bacaan kedua (sudah bergulir): jam tertulis menggantikan perkiraan, satu penonton baru.
        val second = viewerList(
            posted + 30_000, TimeExpressionParser.Precision.CLOCK, 3, false,
            row("budi ", t0 + 4 * 60_000, TimeExpressionParser.Precision.CLOCK, null),
            row("Andi", null, null, null)
        )
        val sameId = status.resolvePost(pkg, second, t0 + 15 * 60_000, t0 + 15 * 60_000)
        assertEquals(id, sameId)
        val r2 = status.recordViewers(id, pkg, second, t0 + 15 * 60_000, wantAvatars = false)
        assertEquals(1, r2.newViewers)
        assertEquals(3, r2.totalCaptured)

        val viewers = status.observeViewers(id).first().associateBy { it.name.trim().lowercase() }
        assertEquals(t0 + 4 * 60_000, viewers.getValue("budi").viewedAt)
        assertEquals(TimeExpressionParser.Precision.CLOCK, viewers.getValue("budi").viewedPrecision)
        assertEquals(true, viewers.getValue("budi").liked) // tanda suka yang pernah terlihat tidak hilang
        assertEquals(false, viewers.getValue("sari").liked)
        assertNull(viewers.getValue("andi").liked) // tidak diketahui → tetap null, bukan "tidak suka"
        assertNull(viewers.getValue("andi").viewedAt)

        val post = status.observePost(id).first()!!
        assertEquals(3, post.reportedViewers)
        assertEquals(3, post.capturedViewers)
        assertEquals(1, post.likedCount)

        val log = activity.observe(null).first()
        assertTrue(log.any { it.type == ActivityType.STATUS_NEW })
        assertTrue(log.any { it.type == ActivityType.STATUS_VIEWERS && it.summary.startsWith("3 penonton") })
    }

    @Test
    fun statusTanpaWaktuUnggahTidakDigabung() = runBlocking<Unit> {
        val pkg = MonitoredApps.WHATSAPP
        val list = viewerList(null, null, null, false, row("Budi", null, null, null))
        val a = status.resolvePost(pkg, list, t0, t0)
        val aAgain = status.resolvePost(pkg, list, t0, t0 + 1_000)
        val b = status.resolvePost(pkg, list, t0 + 60_000, t0 + 60_000)
        assertEquals(a, aAgain)
        assertTrue(a != b)
        assertEquals(2, status.observeSummary().first().posts)
    }

    @Test
    fun mediaSekaliLihatHanyaBuktiPenerimaan() = runBlocking<Unit> {
        val archive = ArchiveRepository(db, crypto)
        val snapshot = NotificationSnapshot(
            packageName = MonitoredApps.WHATSAPP,
            notificationKey = "0|com.whatsapp|1|uji|10002",
            postTime = t0,
            whenTime = t0,
            title = "Budi",
            text = "📷 Foto sekali lihat",
            bigText = null,
            subText = null,
            conversationTitle = null,
            shortcutId = "6281111111111@s.whatsapp.net",
            isGroupConversation = false,
            isGroupSummary = false,
            isOngoing = false,
            category = "msg",
            selfDisplayName = "Anda",
            messages = listOf(SnapshotMessage("Budi", "📷 Foto sekali lihat", t0, false))
        )
        val capture = NotificationInterpreter.interpret(snapshot, setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
        val outcome = archive.saveCapture(capture, RevocationDetector().update(capture), t0)
        assertEquals(1, outcome.viewOnceReceived)
        val message = archive.messagesOf(outcome.conversationId).single()
        assertTrue(message.isViewOnce)
        assertFalse(message.contentAvailable)
        assertEquals("", message.body)
        assertEquals(MessageType.IMAGE, message.type)
    }

    @Test
    fun kueriMediaMenandaiFileHilangDanCadangan() = runBlocking<Unit> {
        val dao = db.mediaDao()
        val treeId = dao.insertTree(
            MediaTreeEntity(treeUri = "content://uji/tree/1", sourcePackage = MonitoredApps.WHATSAPP, label = "Uji", grantedAt = t0, lastScanAt = null, lastScanFiles = null, lastError = null)
        )
        fun file(doc: String, category: String, seen: Long) = MediaFileEntity(
            treeId = treeId, documentId = doc, relativePath = "WhatsApp Images/$doc", displayName = doc, mimeType = "image/jpeg",
            category = category, direction = "RECEIVED", sizeBytes = 10, lastModified = t0, nameDate = null, firstSeenAt = seen,
            lastSeenAt = seen, missing = false, matchedMessageId = null, matchMethod = null, backedUpAt = null, backupSize = null
        )
        val ids = dao.insertFiles(listOf(file("a.jpg", "IMAGE", t0), file("b.jpg", "IMAGE", t0), file("c.pdf", "DOCUMENT", t0)))
        assertEquals(3, ids.count { it != -1L })
        // Pemindaian berikutnya hanya melihat a.jpg & c.pdf → b.jpg ditandai hilang.
        dao.markSeen(listOf(ids[0], ids[2]), t0 + 1_000)
        assertEquals(1, dao.markMissing(treeId, t0 + 1_000))
        assertEquals(2, dao.observeCount().first())
        assertEquals(1, dao.countPendingBackup(listOf("IMAGE")))
        dao.markBackedUp(ids[0], t0 + 2_000, 10)
        assertEquals(0, dao.countPendingBackup(listOf("IMAGE")))
        assertEquals(1, dao.countPendingBackup(listOf("IMAGE", "DOCUMENT")))
    }
}
