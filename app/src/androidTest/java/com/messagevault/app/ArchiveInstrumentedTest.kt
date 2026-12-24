package com.messagevault.app

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.WhatsAppExportParser
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.BdDailyEntity
import com.messagevault.app.data.db.BdFieldLessonEntity
import com.messagevault.app.data.db.BdGroupEntity
import com.messagevault.app.data.db.BdLessonEntity
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.BackupRepository
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.repo.ImportSources
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.repo.SettingsTableMirror
import com.messagevault.app.data.settings.PortableSettings
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Uji di perangkat/emulator (Android Keystore + Room sungguhan) dengan data simulasi.
 * Jalankan: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class ArchiveInstrumentedTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var archive: ArchiveRepository
    private val monitored = setOf(MonitoredApps.WHATSAPP)
    private val t0 = 1_766_208_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        crypto = CryptoManager(context)
        crypto.ensureReady()
        archive = ArchiveRepository(db, crypto)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun snapshot(vararg messages: SnapshotMessage) = NotificationSnapshot(
        packageName = MonitoredApps.WHATSAPP,
        notificationKey = "0|com.whatsapp|1|test|10001",
        postTime = t0,
        whenTime = t0,
        title = "Budi",
        text = messages.last().text,
        bigText = null,
        subText = null,
        conversationTitle = null,
        shortcutId = "6281111111111@s.whatsapp.net",
        isGroupConversation = false,
        isGroupSummary = false,
        isOngoing = false,
        category = "msg",
        selfDisplayName = "Anda",
        messages = messages.toList()
    )

    private fun capture(s: NotificationSnapshot) = NotificationInterpreter.interpret(s, monitored) as Interpretation.Capture

    @Test
    fun enkripsiTidakMenyimpanTeksPolos() {
        val blob = crypto.encrypt("rahasia sekali", CryptoManager.Field.MESSAGE_BODY)
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("rahasia"))
        assertEquals("rahasia sekali", crypto.decrypt(blob, CryptoManager.Field.MESSAGE_BODY))
        // Ciphertext tidak boleh bisa dibuka sebagai field lain (AAD berbeda).
        assertEquals(null, crypto.decryptOrNull(blob, CryptoManager.Field.SENDER_NAME))
    }

    @Test
    fun pesanNotifikasiTersimpanDanTidakDobel() = runBlocking<Unit> {
        val detector = RevocationDetector()
        val first = capture(snapshot(SnapshotMessage("Budi", "Halo", t0, false)))
        val r1 = archive.saveCapture(first, detector.update(first), t0)
        assertEquals(1, r1.inserted)

        val second = capture(snapshot(SnapshotMessage("Budi", "Halo", t0, false), SnapshotMessage("Budi", "Apa kabar?", t0 + 5_000, false)))
        val r2 = archive.saveCapture(second, detector.update(second), t0 + 5_000)
        assertEquals(1, r2.inserted)
        assertEquals(1, r2.duplicates)

        val items = archive.messagesOf(r2.conversationId)
        assertEquals(listOf("Halo", "Apa kabar?"), items.map { it.body })
    }

    @Test
    fun pesanDitarikTetapTersimpanDenganStatus() = runBlocking<Unit> {
        val detector = RevocationDetector()
        val before = capture(snapshot(SnapshotMessage("Budi", "Transfer ke rekening ini", t0, false)))
        val saved = archive.saveCapture(before, detector.update(before), t0)
        val after = capture(snapshot(SnapshotMessage("Budi", "Pesan ini telah dihapus", t0, false)))
        val outcome = archive.saveCapture(after, detector.update(after), t0 + 60_000)
        assertEquals(1, outcome.revoked)
        val message = archive.messagesOf(saved.conversationId).single()
        assertEquals("Transfer ke rekening ini", message.body)
        assertEquals(DeletedStatus.REVOKED_DETECTED, message.deletedStatus)
    }

    @Test
    fun imporUlangFileSamaTidakMenambahDuplikat() = runBlocking<Unit> {
        val txt = "20/12/26 13.24 - Budi: Halo\n20/12/26 13.25 - Ani: Hai\nbaris kedua"
        val parsed = WhatsAppExportParser.parse(txt, "Chat WhatsApp dengan Budi.txt")
        fun request() = ArchiveRepository.ImportRequest(
            parsed = parsed, conversationTitle = "Budi", targetConversationId = null, selfName = "Ani",
            includeSystemMessages = false, isGroup = false, fileName = "Chat WhatsApp dengan Budi.txt",
            fileFormat = ImportSources.EXPORT_TXT, fileFingerprint = "uji"
        )
        val first = archive.importChat(request(), t0) { _, _ -> }
        assertEquals(2, first.inserted)
        val second = archive.importChat(request(), t0 + 1) { _, _ -> }
        assertEquals(0, second.inserted)
        assertEquals(2, second.duplicates)
        val items = archive.messagesOf(first.conversationId)
        assertTrue(items.single { it.sender == "Ani" }.isOutgoing)
        assertEquals("Hai\nbaris kedua", items.single { it.sender == "Ani" }.body)
    }

    @Test
    fun backupLaluRestoreKeDatabaseBaru() = runBlocking<Unit> {
        val detector = RevocationDetector()
        val c = capture(snapshot(SnapshotMessage("Budi", "Pesan untuk backup", t0, false)))
        archive.saveCapture(c, detector.update(c), t0)

        val file = File(context.cacheDir, "uji-backup.mvbak").apply { delete() }
        val settings = SettingsRepository(context)
        val backup = BackupRepository(context, db, crypto, archive, settings, SettingsTableMirror(db))
        val exported = backup.export(Uri.fromFile(file), "rahasia-123".toCharArray(), "uji")
        assertEquals(1, exported.messages)
        assertTrue(file.length() > 0)
        // Sebelum diekspor, pengaturan portabel dicerminkan ke tabel app_settings.
        val expected = PortableSettings.encode(settings.current())
        assertEquals(expected, db.appSettingDao().getAll().associate { it.key to it.value }.filterKeys { it in expected.keys })

        val db2 = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val archive2 = ArchiveRepository(db2, crypto)
            val backup2 = BackupRepository(context, db2, crypto, archive2, settings, SettingsTableMirror(db2))
            val opened = backup2.open(Uri.fromFile(file), "rahasia-123".toCharArray(), "uji")
            assertEquals(1, opened.header.messages)
            val restored = backup2.restore(opened, replace = false) { _, _ -> }
            assertEquals(1, restored.inserted)
            // Mode gabung tidak pernah mengubah pengaturan di HP ini.
            assertEquals(0, restored.settingsRestored)
            // Restore kedua kali: semua duplikat.
            val again = backup2.restore(backup2.open(Uri.fromFile(file), "rahasia-123".toCharArray(), "uji"), replace = false) { _, _ -> }
            assertEquals(0, again.inserted)
            assertEquals(1, again.duplicates)
        } finally {
            db2.close()
            file.delete()
        }
    }

    /** Pelajaran asisten, grup yang dibaca, dan ketepatan harian ikut cadangan; mode gabung tidak menimpa yang sudah ada di HP. */
    @Test
    fun cadanganMembawaPelajaranAsisten() = runBlocking<Unit> {
        val id = archive.importChat(
            ArchiveRepository.ImportRequest(
                parsed = WhatsAppExportParser.parse("20/12/26 13.24 - Budi: DT 901 BD rem blong", "Chat WhatsApp dengan Grup Uji.txt"), conversationTitle = "Grup Uji",
                targetConversationId = null, selfName = null, includeSystemMessages = false, isGroup = true, fileName = "uji.txt", fileFormat = ImportSources.EXPORT_TXT, fileFingerprint = "uji"
            ),
            t0
        ) { _, _ -> }.conversationId
        fun lesson(text: String, report: Boolean) = BdLessonEntity(
            textHash = BdRepository.textHash(crypto, text), isReport = report, textEncrypted = crypto.encrypt(text, CryptoManager.Field.BD_LESSON), createdAt = t0
        )
        db.bdDao().putGroup(BdGroupEntity(id, t0))
        db.bdDao().putLesson(lesson("info muatan 901", false))
        db.bdDao().putLesson(lesson("dt 902 ngadat", true))
        db.assistantDao().putFieldLesson(
            BdFieldLessonEntity(
                textHash = KnowledgeStore.textHash(crypto, "rotary mati\u0001\u0001DT"), part = "BK_MAJOR", valueEncrypted = crypto.encrypt("ELECTRICAL SYSTEM", CryptoManager.Field.BD_LESSON),
                textEncrypted = crypto.encrypt("rotary mati\u0001\u0001DT", CryptoManager.Field.BD_LESSON), createdAt = t0
            )
        )
        db.assistantDao().putDaily(listOf(BdDailyEntity("2026-12-20", 30, 9, 8, 7)))

        val file = File(context.cacheDir, "uji-pelajaran.mvbak").apply { delete() }
        val settings = SettingsRepository(context)
        BackupRepository(context, db, crypto, archive, settings, SettingsTableMirror(db)).export(Uri.fromFile(file), "rahasia-123".toCharArray(), "uji")
        val db2 = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            // HP tujuan sudah pernah menjawab salah satunya dengan cara lain: jawaban di HP itu yang dipertahankan.
            db2.bdDao().putLesson(lesson("info muatan 901", true))
            var learned = 0
            val backup2 = BackupRepository(context, db2, crypto, ArchiveRepository(db2, crypto), settings, SettingsTableMirror(db2)) { learned++ }
            backup2.restore(backup2.open(Uri.fromFile(file), "rahasia-123".toCharArray(), "uji"), replace = false) { _, _ -> }
            assertEquals(1, learned)
            assertEquals(1, db2.bdDao().allGroups().size)
            assertEquals(mapOf("info muatan 901" to true, "dt 902 ngadat" to true), db2.bdDao().lessons().associate { crypto.decryptOrNull(it.textEncrypted, CryptoManager.Field.BD_LESSON) to it.isReport })
            assertEquals("ELECTRICAL SYSTEM", crypto.decryptOrNull(db2.assistantDao().fieldLessons().single().valueEncrypted, CryptoManager.Field.BD_LESSON))
            assertEquals(7, db2.assistantDao().allDaily().single().right)
        } finally {
            db2.close()
            file.delete()
        }
    }

    @Test
    fun restoreGantiMembawaPengaturanPortabel() = runBlocking<Unit> {
        val settings = SettingsRepository(context)
        val before = settings.current()
        val file = File(context.cacheDir, "uji-pengaturan.mvbak").apply { delete() }
        BackupRepository(context, db, crypto, archive, settings, SettingsTableMirror(db))
            .export(Uri.fromFile(file), "rahasia-123".toCharArray(), "uji")

        val db3 = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val backup3 = BackupRepository(context, db3, crypto, ArchiveRepository(db3, crypto), settings, SettingsTableMirror(db3))
            val opened = backup3.open(Uri.fromFile(file), "rahasia-123".toCharArray(), "uji")
            val result = backup3.restore(opened, replace = true) { _, _ -> }
            // Semua pengaturan portabel terbaca & diterapkan. Nilainya berasal dari HP ini sendiri,
            // sehingga pengaturan yang berlaku tidak berubah (uji ini aman dijalankan di HP pribadi).
            val expected = PortableSettings.encode(before)
            assertEquals(expected.size, result.settingsRestored)
            assertEquals(before, settings.current())
            assertEquals(expected, db3.appSettingDao().getAll().associate { it.key to it.value }.filterKeys { it in expected.keys })
        } finally {
            db3.close()
            file.delete()
        }
    }
}
