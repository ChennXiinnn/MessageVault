package com.messagevault.app

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.messagevault.app.core.DateOrder
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.WhatsAppExportParser
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.bd.EjaanBersama
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.DbMigrations
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.repo.ChatImportManager
import com.messagevault.app.data.repo.ImportSources
import com.messagevault.app.data.repo.ReportIntake
import com.messagevault.app.data.settings.DiagnosticsRepository
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.service.ReportAlerts
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Uji instrumentasi Penyaring BD dengan Room + Android Keystore sungguhan:
 * migrasi 2→4 dan 3→4, hanya grup terpilih yang disaring, salinan apa adanya (7.1 & 9.7), kasus khusus 9.5,
 * Cek kelengkapan dari impor, BD terbuka, aturan per pengirim, dan (1.3.0) AI: info operasional disaring,
 * tab per jenis, hapus/urungkan, belajar dari koreksi, semua grup, serta saran unit dari nomor.
 */
@RunWith(AndroidJUnit4::class)
class BdInstrumentedTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var archive: ArchiveRepository
    private lateinit var bd: BdRepository
    private val wita: ZoneId = ZoneId.of("Asia/Makassar")
    private val monitored = setOf(MonitoredApps.WHATSAPP)

    @get:Rule
    val migrationHelper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        crypto = CryptoManager(context)
        crypto.ensureReady()
        archive = ArchiveRepository(db, crypto)
        bd = BdRepository(db, crypto, SettingsRepository(context)) { wita }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun at(day: Int, hour: Int, minute: Int): Long = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, wita).toInstant().toEpochMilli()

    private data class Chat(val title: String, val jid: String, val isGroup: Boolean = true)

    private val produksi = Chat("Grup Produksi Uji", "120363000000000001@g.us")
    private val maintenance = Chat("Grup Maintenance Uji", "120363000000000002@g.us")
    private val lain = Chat("Grup Lain Uji", "120363000000000003@g.us")
    private val pribadi = Chat("Budi Uji", "6281111111111@s.whatsapp.net", isGroup = false)

    private fun snapshot(chat: Chat, vararg messages: SnapshotMessage) = NotificationSnapshot(
        packageName = MonitoredApps.WHATSAPP,
        notificationKey = "0|com.whatsapp|1|${chat.jid}|1",
        postTime = messages.last().timestamp,
        whenTime = messages.last().timestamp,
        title = chat.title,
        text = messages.last().text,
        bigText = null,
        subText = null,
        conversationTitle = if (chat.isGroup) chat.title else null,
        shortcutId = chat.jid,
        isGroupConversation = chat.isGroup,
        isGroupSummary = false,
        isOngoing = false,
        category = "msg",
        selfDisplayName = "Anda",
        messages = messages.toList()
    )

    /** Satu notifikasi = satu pesan, lalu diteruskan ke penyaring seperti CaptureProcessor. */
    private suspend fun kirim(
        chat: Chat,
        sender: String,
        text: String,
        time: Long,
        detector: RevocationDetector = RevocationDetector(),
        /** False = baru tersimpan di arsip, belum dinilai penyaring. */
        filtered: Boolean = true
    ): ArchiveRepository.CaptureOutcome {
        val capture = NotificationInterpreter.interpret(
            snapshot(chat, SnapshotMessage(if (chat.isGroup) sender else null, text, time, false)), monitored
        ) as Interpretation.Capture
        val outcome = archive.saveCapture(capture, detector.update(capture), time)
        if (filtered) bd.onMessagesCaptured(outcome.conversationId, outcome.insertedIds, time)
        return outcome
    }

    private suspend fun box(): List<BdItem> = bd.loadBox()

    // ------------------------------------------------------------------ ambil dari chat

    /** Mekanik yang sama menulis di beberapa grup: chat yang dibagikan tidak boleh masuk ke grup lain hanya karena pengirimnya dikenal. */
    @Test
    fun chatYangDibagikanMasukKeGrupnyaSendiri() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        val lain = kirim(produksi, "Rudi Uji", "DT 901 BD rem blong", now - 60_000).conversationId
        kirim(maintenance, "Seno Uji", "selamat pagi", now - 50_000)
        bd.setGroupSelected(lain, true, now)
        val intake = ReportIntake(db, archive, ChatImportManager(context, archive, crypto), bd, crypto)
        val stamp = SimpleDateFormat("dd/MM/yy HH.mm", Locale.ROOT).format(Date(now - 120_000))
        fun file(name: String) = File(context.cacheDir, name).apply { writeText("$stamp - Rudi Uji: DT 905 BD ban bocor\n$stamp - Rudi Uji: siap pak") }

        // Nama berkas yang sudah diganti orang tidak menyebut grupnya, jadi pengirimnya yang memberi petunjuk.
        val diganti = file("laporan.txt")
        assertEquals(lain, intake.fromExport(Uri.fromFile(diganti)).group?.conversationId)

        // Nama dari WhatsApp yang belum dikenal: grup baru, bukan grup lain yang pengirimnya sama.
        val asing = file("Chat WhatsApp dengan Grup Baru Uji.txt")
        val draft = intake.fromExport(Uri.fromFile(asing))
        assertNull(draft.group)
        assertEquals("Grup Baru Uji", draft.title)
        val hasil = intake.accept(draft, draft.group, draft.title, 86_400_000L, now)
        assertEquals("Grup Baru Uji" to 1, hasil.group to hasil.reports)
        assertTrue(hasil.conversationId != lain)
        // Dibagikan lagi: sekarang grupnya dikenal, dan tidak ada yang digandakan.
        val lagi = intake.fromExport(Uri.fromFile(asing))
        assertEquals(hasil.conversationId, lagi.group?.conversationId)
        assertEquals(0, intake.accept(lagi, lagi.group, null, 86_400_000L, now).reports)

        // Pengirimnya sekarang ada di dua grup: tidak ditebak, pengguna yang memilih.
        assertNull(intake.fromExport(Uri.fromFile(diganti)).group)
        asing.delete()
        diganti.delete()
    }

    // ------------------------------------------------------------------ baca langsung

    /** Grup bisa dipilih sebelum notifikasi pertamanya masuk: lewat namanya, atau karena chatnya pernah diambil. */
    @Test
    fun grupYangDipilihLebihDuluDibacaBegituNotifikasinyaMasuk() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        val dikabarkan = ArrayList<Long>()
        bd.onNewReports = { dikabarkan += it }

        // Lewat nama. Huruf besar dan spasinya tidak harus sama persis.
        assertFalse(bd.addGroupByName(" grup produksi  uji ", now - 600_000))
        assertTrue(bd.observeReaderGroups(now).first().single().let { it.selected && it.waiting })
        val produksiId = kirim(produksi, "Tono", "DT 901 BD rem blong", now - 500_000).conversationId
        kirim(lain, "Sari", "DT 904 BD ban bocor", now - 490_000)
        assertEquals(listOf("DT 901 BD rem blong"), box().map { it.text })
        assertEquals(1, dikabarkan.size)
        val baris = bd.observeReaderGroups(now).first().filter { it.title == "Grup Produksi Uji" }.single()
        assertTrue(baris.selected && !baris.waiting && baris.conversationId == produksiId && baris.senders == 1)
        assertEquals(1, baris.twins.size)

        // Lewat Ekspor chat: yang diambil tidak dikabarkan, pesan berikutnya dibaca langsung dari notifikasinya.
        val intake = ReportIntake(db, archive, ChatImportManager(context, archive, crypto), bd, crypto)
        val stamp = SimpleDateFormat("dd/MM/yy HH.mm", Locale.ROOT).format(Date(now - 400_000))
        val file = File(context.cacheDir, "Chat WhatsApp dengan Grup Maintenance Uji.txt").apply { writeText("$stamp - Rudi Uji: DT 905 BD ban bocor") }
        val draft = intake.fromExport(Uri.fromFile(file))
        val diambil = intake.accept(draft, draft.group, draft.title, 86_400_000L, now)
        file.delete()
        assertEquals(1, diambil.reports)
        assertEquals(1, dikabarkan.size)
        val maintenanceId = kirim(maintenance, "Wawan", "DT 903 BD lampu mati", now).conversationId
        assertTrue(maintenanceId != diambil.conversationId && bd.isGroupSelected(maintenanceId))
        assertEquals(2, dikabarkan.size)

        // Grup yang dilepas tetap dilepas, walaupun namanya sama dengan yang pernah dipilih.
        val grup = bd.observeReaderGroups(now).first().single { it.conversationId == maintenanceId }
        assertEquals(listOf(diambil.conversationId), grup.twins)
        (grup.twins + grup.conversationId).forEach { bd.setGroupSelected(it, false, now) }
        kirim(maintenance, "Wawan", "DT 906 BD kopling slip", now + 1_000)
        assertEquals(2, dikabarkan.size)
        assertEquals(listOf("DT 901 BD rem blong"), box().map { it.text })
    }

    /** Pemasangan lama: chatnya pernah diambil, tetapi notifikasi grup yang sama tercatat sebagai grup lain yang belum dipilih. */
    @Test
    fun grupLamaDisambungkanDenganNotifikasinya() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        kirim(lain, "Sari", "DT 904 BD ban bocor", now - 60_000)
        kirim(pribadi, "Budi Uji", "DT 907 BD rem blong", now - 50_000)
        val intake = ReportIntake(db, archive, ChatImportManager(context, archive, crypto), bd, crypto)
        val stamp = SimpleDateFormat("dd/MM/yy HH.mm", Locale.ROOT).format(Date(now - 120_000))
        val file = File(context.cacheDir, "Chat WhatsApp dengan Grup Lain Uji.txt").apply { writeText("$stamp - Rudi Uji: DT 905 BD rem blong") }
        intake.accept(intake.fromExport(Uri.fromFile(file)), null, "Grup Lain Uji", 86_400_000L, now)
        file.delete()
        assertEquals(listOf("DT 905 BD rem blong"), box().map { it.text })
        assertEquals(1, bd.linkChosenGroups(now))
        assertEquals(setOf("DT 905 BD rem blong", "DT 904 BD ban bocor"), box().map { it.text }.toSet())
        assertEquals("sudah tersambung, jadi tidak diulang", 0, bd.linkChosenGroups(now))
    }

    private fun kabar(): Notification? = context.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.id == ReportAlerts.NOTIFICATION_ID }?.notification
    private fun judul(): String? = kabar()?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private fun tungguJudul(expected: String?) {
        val until = System.currentTimeMillis() + 10_000
        while (judul() != expected && System.currentTimeMillis() < until) Thread.sleep(50)
        assertEquals(expected, judul())
    }

    @Test
    fun kabarLaporanBaruBisaDisalinDanDibatalkan() = runBlocking<Unit> {
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val now = System.currentTimeMillis()
        val alerts = ReportAlerts(context, SettingsRepository(context), bd, DiagnosticsRepository(context))
        bd.onNewReports = { alerts.onNewReports(it) }
        try {
            bd.setGroupSelected(kirim(produksi, "Tono", "selamat pagi", now - 60_000).conversationId, true, now)
            kirim(produksi, "Tono", "siap pak", now - 50_000)
            kirim(produksi, "Tono", "DT 911 perdana RNI", now - 45_000)
            assertNull("obrolan dan info tidak dikabarkan", judul())

            kirim(produksi, "Tono", "DT 901 BD rem blong", now - 40_000)
            tungguJudul("DT-901 BD")
            assertEquals("Rem blong, dari Tono", kabar()!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertEquals(listOf("Salin", "Buka"), kabar()!!.actions.map { it.title.toString() })
            kirim(produksi, "Tono", "DT 905 RFU ganti relay retarder", now - 30_000)
            tungguJudul("DT-905 RFU")
            assertEquals("Salin 2 laporan", kabar()!!.actions.first().title.toString())

            alerts.copyAll(now)
            tungguJudul("2 laporan disalin")
            assertTrue(box().all { it.copiedAt != null })
            alerts.undoCopy(box().map { it.id }, now)
            tungguJudul("DT-905 RFU")
            assertTrue(box().none { it.copiedAt != null })

            // Pesan yang baru terbaca padahal dikirim kemarin tetap masuk, tetapi tidak dikabarkan.
            alerts.cancel()
            tungguJudul(null)
            kirim(produksi, "Tono", "DT 908 BD lampu mati", now - 20 * 3_600_000L)
            Thread.sleep(500)
            assertNull(judul())
            assertEquals(3, box().size)
        } finally {
            alerts.cancel()
        }
    }

    /** Unit yang belum dikenal ditanyakan di notifikasinya, dan bisa dijawab dari sana. */
    @Test
    fun kabarMenanyakanUnitYangBelumPasti() = runBlocking<Unit> {
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val now = System.currentTimeMillis()
        val settings = SettingsRepository(context)
        val sebelum = settings.current().bdExtraUnitPrefixes
        val alerts = ReportAlerts(context, settings, bd, DiagnosticsRepository(context))
        bd.knowledge = { daftar }
        bd.onNewReports = { alerts.onNewReports(it) }
        try {
            settings.setBdExtraUnitPrefixes("")
            bd.setGroupSelected(kirim(produksi, "Tono", "selamat pagi", now - 60_000).conversationId, true, now)
            kirim(produksi, "Tono", "LAPORAN BD\nNO UNIT : Merah 950\nPROBLEM : tidak bisa start", now - 40_000)
            tungguJudul("Unit \"Merah 950\" yang mana?")
            assertEquals("BD: Tidak bisa start, dari Tono", kabar()!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertEquals(listOf("EX-950", "DT-950", "Buka"), kabar()!!.actions.map { it.title.toString() })
            alerts.chooseUnit(box().single().id, "EX-950", now)
            tungguJudul("EX-950 BD")
            assertEquals(listOf("Salin", "Buka"), kabar()!!.actions.map { it.title.toString() })
            assertEquals(listOf("merah=ex"), settings.current().bdUnitSpellings())
        } finally {
            alerts.cancel()
            settings.setBdExtraUnitPrefixes(sebelum)
        }
    }

    // ------------------------------------------------------------------ migrasi

    @Test
    fun migrasi2Ke5MempertahankanArsipDanPengaturan() {
        val name = "migrasi-bd-uji.db"
        val sender = crypto.encrypt("Tono", CryptoManager.Field.SENDER_NAME)
        val body = crypto.encrypt("DT 901 BD rem blong jam 08.15", CryptoManager.Field.MESSAGE_BODY)
        val title = crypto.encrypt("Grup Produksi", CryptoManager.Field.CONVERSATION_TITLE)
        migrationHelper.createDatabase(name, 2).apply {
            execSQL(
                "INSERT INTO conversations (id, conversation_key, key_source_encrypted, title_encrypted, is_group, source_package, origin, created_at, last_message_at) " +
                    "VALUES (1, 'k1', x'00', ?, 1, 'com.whatsapp', 'NOTIFICATION', 1, 1)",
                arrayOf<Any>(title)
            )
            execSQL(
                "INSERT INTO archived_messages (id, conversation_id, contact_id, sender_name_encrypted, message_body_encrypted, message_type, source_type, " +
                    "source_package, is_outgoing, content_available, original_timestamp, captured_timestamp, deleted_status, deleted_detected_at, is_favorite, " +
                    "import_source, imported_chat_id, attachment_name_encrypted, is_edited, sequence_index, revision_of_id, dedup_hash, created_at, is_view_once) " +
                    "VALUES (1, 1, NULL, ?, ?, 'TEXT', 'NOTIFICATION', 'com.whatsapp', 0, 1, 5, 5, 'REVOKED_DETECTED', 6, 1, 'notification', NULL, NULL, 0, 0, NULL, 'h1', 5, 0)",
                arrayOf<Any>(sender, body)
            )
            execSQL("INSERT INTO app_settings (key, value, updated_at) VALUES ('retention_days', '90', 1)")
            execSQL(
                "INSERT INTO status_posts (id, status_key, source_package, posted_at, posted_precision, identity, reported_viewers, label_encrypted, " +
                    "first_captured_at, last_captured_at, created_at) VALUES (1, 's1', 'com.whatsapp', 10, 'CLOCK', 'posted:1', 3, NULL, 10, 10, 10)"
            )
            close()
        }
        val migrated = migrationHelper.runMigrationsAndValidate(name, AppDatabase.VERSION, true, *DbMigrations.ALL)
        migrated.query("SELECT COUNT(*) FROM bd_items").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        migrated.close()

        // Buka lewat Room seperti aplikasi: arsip lama tetap bisa didekripsi, status & pengaturan utuh.
        val reopened = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*DbMigrations.ALL).allowMainThreadQueries().build()
        try {
            val repo = ArchiveRepository(reopened, crypto)
            val message = runBlocking { repo.messagesOf(1) }.single()
            assertEquals("DT 901 BD rem blong jam 08.15", message.body)
            assertEquals("Tono", message.sender)
            assertEquals(DeletedStatus.REVOKED_DETECTED, message.deletedStatus)
            assertTrue(message.isFavorite)
            assertEquals("90", runBlocking { reopened.appSettingDao().get("retention_days") }?.value)
            assertEquals(1, runBlocking { reopened.statusDao().getAllPosts() }.size)
        } finally {
            reopened.close()
        }
    }

    /** Pembaruan dari 1.2.0: grup terpilih dan laporan (termasuk isinya yang terenkripsi) tetap ada. */
    @Test
    fun migrasi3Ke5MempertahankanLaporanDanPilihanGrup() {
        val name = "migrasi-bd-v5-uji.db"
        val title = crypto.encrypt("Grup Produksi", CryptoManager.Field.CONVERSATION_TITLE)
        // Isi laporan persis bentuk 1.2.0: unit belum menyimpan jenis pekerjaannya, belum ada penilaian AI.
        val payload = crypto.encrypt(
            "{\"v\":1,\"text\":\"EX 950 greasing selesai 10.20\",\"sender\":\"Tono\",\"group\":\"Grup Produksi\",\"units\":[{\"code\":\"EX-950\"," +
                "\"raw\":\"ex 950\",\"status\":\"RFU\",\"finish\":\"10.20\"}],\"reasons\":[\"unit EX-950\"],\"flags\":[],\"notes\":[],\"rule\":6," +
                "\"detailFollows\":false,\"isMedia\":false,\"fromImport\":false,\"textFromImport\":false}",
            CryptoManager.Field.BD_PAYLOAD
        )
        val now = System.currentTimeMillis()
        migrationHelper.createDatabase(name, 3).apply {
            execSQL(
                "INSERT INTO conversations (id, conversation_key, key_source_encrypted, title_encrypted, is_group, source_package, origin, created_at, last_message_at) " +
                    "VALUES (1, 'k1', x'00', ?, 1, 'com.whatsapp', 'NOTIFICATION', 1, 1)",
                arrayOf<Any>(title)
            )
            execSQL("INSERT INTO bd_groups (conversation_id, added_at) VALUES (1, 5)")
            execSQL(
                "INSERT INTO bd_items (id, conversation_id, message_id, root_message_id, sender_key, message_time, shift_date, shift, verdict, user_verdict, " +
                    "status, job, payload_encrypted, text_hash, source, edited, merged_into, copied_at, keep_revoked, created_at, updated_at) " +
                    "VALUES (7, 1, NULL, NULL, 's', $now, '2026-12-23', 'DAY', 'LAPORAN', NULL, 'RFU', 'GREASING', ?, 'h', 'NOTIFICATION', 0, NULL, NULL, 0, 5, 5)",
                arrayOf<Any>(payload)
            )
            close()
        }
        migrationHelper.runMigrationsAndValidate(name, AppDatabase.VERSION, true, *DbMigrations.ALL).close()
        val reopened = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*DbMigrations.ALL).allowMainThreadQueries().build()
        try {
            val repo = BdRepository(reopened, crypto, SettingsRepository(context)) { wita }
            runBlocking {
                assertTrue(repo.isGroupSelected(1))
                val item = repo.loadBox().single()
                assertEquals("EX 950 greasing selesai 10.20", item.text)
                assertEquals(setOf(BdCategory.GREASING), item.categories)
                assertNull(item.intent)
                assertTrue(repo.observeLessons().first().isEmpty())
                assertEquals(1, repo.buildCopy().count)
            }
        } finally {
            reopened.close()
        }
    }

    /** Riwayat chat diimpor lebih dulu, grupnya baru dipilih belakangan; berkas yang sama diimpor lagi tidak menggandakan laporan. */
    @Test
    fun riwayatImporIkutDipilahSaatGrupnyaDipilih() = runBlocking<Unit> {
        val export = """
            01/12/26 09.00 - Tono: DT 999 BD laporan lama di luar 48 jam
            03/12/26 09.00 - Tono: DT 901 BD rem blong
            03/12/26 09.10 - Rudi: DT 912 perdana RNI
            03/12/26 09.20 - Budi: EX 950 greasing selesai 09.15
        """.trimIndent()
        val parsed = WhatsAppExportParser.parse(export, "Chat WhatsApp dengan Grup Impor Uji.txt", DateOrder.DAY_FIRST, wita)
        suspend fun impor(target: Long?, now: Long) = archive.importChat(
            ArchiveRepository.ImportRequest(
                parsed = parsed, conversationTitle = "Grup Impor Uji", targetConversationId = target, selfName = null,
                includeSystemMessages = false, isGroup = true, fileName = "ekspor.txt", fileFormat = ImportSources.EXPORT_TXT,
                fileFingerprint = "uji-impor"
            ),
            now
        ) { _, _ -> }

        val id = impor(null, at(3, 10, 0)).conversationId
        assertNull("grup belum dipilih", bd.reconcileImport(id, now = at(3, 10, 0)))
        assertEquals(3, bd.setGroupSelected(id, true, now = at(3, 10, 5)))
        val items = box()
        assertEquals(setOf("DT 901 BD rem blong", "EX 950 greasing selesai 09.15"), items.map { it.text }.toSet())
        assertTrue(items.all { it.fromImport })
        assertEquals(setOf(BdCategory.GREASING), items.single { it.text.startsWith("EX") }.categories)

        impor(id, at(3, 10, 30))
        val again = bd.reconcileImport(id, now = at(3, 10, 30))!!
        assertEquals(listOf(3, 3, 0, 0), listOf(again.checked, again.alreadyThere, again.addedReports, again.addedOther))
        assertEquals(2, box().size)
    }

    @Test
    fun pengaturanKunciAplikasiTidakTersentuhDatabase() = runBlocking<Unit> {
        // Kunci aplikasi (PIN) ada di DataStore, bukan di database; membangun ulang database tidak menyentuhnya.
        val settings = SettingsRepository(context)
        val before = settings.current()
        val fresh = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        fresh.close()
        val after = settings.current()
        assertEquals(before.pinHash, after.pinHash)
        assertEquals(before.appLockEnabled, after.appLockEnabled)
        assertEquals(before.biometricEnabled, after.biometricEnabled)
    }

    // ------------------------------------------------------------------ alur utama

    @Test
    fun hanyaGrupTerpilihDisaringDanSalinanSesuaiFormat() = runBlocking<Unit> {
        val first = kirim(produksi, "Tono", "Selamat pagi semua", at(3, 7, 50))
        bd.setGroupSelected(first.conversationId, true, now = at(3, 8, 0))

        kirim(produksi, "Tono", "DT 901 BD rem blong jam 08.15", at(3, 8, 20))
        kirim(produksi, "Dedi", "DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga", at(3, 10, 42))
        kirim(produksi, "Rudi", "DT 901 RFU 10.40 ganti relay\nEX 950 BD hose bocor jam 09.30", at(3, 10, 45))
        kirim(produksi, "Tono", "Unit sudah ready ya pak", at(3, 12, 1))
        kirim(produksi, "Dedi", "siap pak", at(3, 12, 6))

        // Grup lain & chat pribadi tidak pernah disaring.
        val other = kirim(lain, "Sari", "EX 960 BD hose bocor jam 09.30", at(3, 9, 35))
        val private = kirim(pribadi, "Budi Uji", "DT 905 BD rem blong", at(3, 9, 40))
        assertFalse(bd.isGroupSelected(other.conversationId))
        assertFalse(bd.isGroupSelected(private.conversationId))

        val items = box()
        assertTrue(items.all { it.conversationId == first.conversationId })
        assertTrue(items.none { it.text.contains("EX 960") || it.text.contains("DT 905") })
        assertTrue(items.none { it.text == "siap pak" || it.text == "Selamat pagi semua" })

        val copy = bd.buildCopy()
        assertEquals(3, copy.count)
        assertEquals(
            "[08.20, 3/12/2026] Tono: DT 901 BD rem blong jam 08.15\n" +
                "[10.42, 3/12/2026] Dedi: DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga\n" +
                "[10.45, 3/12/2026] Rudi: DT 901 RFU 10.40 ganti relay\nEX 950 BD hose bocor jam 09.30",
            copy.text
        )

        val multi = items.single { it.sender == "Rudi" }
        assertEquals(listOf("DT-901", "EX-950"), multi.units.map { it.code })
        assertEquals(listOf(BdStatus.RFU, BdStatus.BD), multi.units.map { it.status })

        // Contoh 7: perlu cek, dengan saran unit dari laporan terakhir Tono di grup ini (tidak diisi otomatis).
        val check = items.single { it.text == "Unit sudah ready ya pak" }
        assertEquals(BdVerdict.CEK, check.verdict)
        assertTrue(check.needsCheck)
        assertEquals("DT-901", check.suggestedUnit)
        assertNull(check.chosenUnit)

        bd.chooseSuggestedUnit(check.id)
        val chosen = box().single { it.id == check.id }
        assertEquals("DT-901", chosen.chosenUnit)
        assertTrue(chosen.readyToCopy)
        assertEquals("DT-901 Unit sudah ready ya pak", chosen.copyPreview.text)
        assertTrue(chosen.copyPreview.adjustments.isNotEmpty())

        val all = bd.buildCopy()
        assertEquals(4, all.count)
        bd.markCopied(all.ids)
        assertEquals(0, bd.buildCopy().count)
        assertEquals(4, box().count { it.copiedAt != null })

        // Obrolan tampil di layar "Disaring" dengan alasannya.
        val filtered = bd.observeFiltered(now = at(3, 14, 0)).first()
        val greeting = filtered.single { it.text == "siap pak" }
        assertTrue(greeting.reasons.any { it.contains("sapaan") })
    }

    @Test
    fun kasusKhususGabungEditTarikDanCekKelengkapan() = runBlocking<Unit> {
        val a = kirim(produksi, "Tono", "Pagi", at(3, 7, 30)).conversationId
        val c = kirim(maintenance, "Wawan", "Pagi", at(3, 7, 31)).conversationId
        bd.setGroupSelected(a, true, now = at(3, 7, 40))
        bd.setGroupSelected(c, true, now = at(3, 7, 40))

        // 9.5: pesan sama di dua grup terpilih → satu laporan "ada di 2 grup".
        kirim(produksi, "Wawan", "DT 905 BD hose bocor jam 09.30", at(3, 9, 35))
        kirim(maintenance, "Wawan", "DT 905 BD hose bocor jam 09.30", at(3, 9, 36))
        val dup = box().filter { it.text == "DT 905 BD hose bocor jam 09.30" }
        assertEquals(1, dup.size)
        assertEquals(listOf("Grup Maintenance Uji"), dup.single().alsoIn.map { it.first })

        // 6.5 + 6.4: foto berjudul lalu teks lengkap dari pengirim yang sama → satu laporan, yang disalin hanya teksnya.
        val f65 = "🔴 *DT-901 · BREAKDOWN*\nKAMIS, 3 DESEMBER 2026\nSHIFT 1 (DAY)\n\n_Rincian laporan di pesan berikutnya._"
        val f64 = "🔴 *DT-901 · BREAKDOWN*\nKAMIS, 3 DESEMBER 2026\nSHIFT 1 (DAY)\n\n*CODE UNIT:* DT-901\n*HM/KM:* 6430\n*START:* 08:15\n" +
            "*LOCATION:* Jalan hauling km 5\n*PROBLEM:* Retarder tidak berfungsi\n*STATUS:* BD\n\n*OPERATOR:* Tono\n*PENGAWAS:* Surya"
        kirim(produksi, "Surya", "📷 $f65", at(3, 8, 20))
        kirim(produksi, "Surya", f64, at(3, 8, 21))
        val fromSurya = box().filter { it.sender == "Surya" }
        assertEquals(1, fromSurya.size)
        assertEquals(f64, fromSurya.single().text)
        assertEquals(1, fromSurya.single().absorbedPhotos)
        assertEquals(BdVerdict.LAPORAN, fromSurya.single().verdict)

        // Pesan diedit: laporan memakai versi terbaru dan ditandai diedit.
        kirim(produksi, "Dedi", "DT 777 BD ban bocor", at(3, 13, 0))
        kirim(produksi, "Dedi", "DT 777 BD ban bocor jam 12.50", at(3, 13, 0))
        val edited = box().filter { it.sender == "Dedi" }
        assertEquals(1, edited.size)
        assertEquals("DT 777 BD ban bocor jam 12.50", edited.single().text)
        assertTrue(edited.single().edited)
        assertEquals("12.50", edited.single().start)

        // Ditarik pengirim: tampil "ditarik", tidak ikut "Salin semua" sampai dikonfirmasi.
        val detector = RevocationDetector()
        kirim(produksi, "Rudi", "DT 888 BD lampu mati jam 13.10", at(3, 13, 15), detector)
        kirim(produksi, "Rudi", "Pesan ini telah dihapus", at(3, 13, 15), detector)
        val revoked = box().single { it.sender == "Rudi" }
        assertTrue(revoked.revoked)
        assertTrue(revoked.needsCheck)
        assertFalse(bd.buildCopy().ids.contains(revoked.id))
        bd.setKeepRevoked(revoked.id, true)
        assertTrue(bd.buildCopy().ids.contains(revoked.id))

        // Notifikasi terpotong: teks lengkap dari ekspor dipakai bila lebih panjang.
        kirim(produksi, "Sari", "DT 950 BD hose bocor jam 09.30 di jalan", at(3, 9, 40))

        // Cek kelengkapan: impor Ekspor chat grup ke percakapan yang sama.
        val export = """
            03/12/26 08.20 - Surya: <Media tidak disertakan>
            03/12/26 09.00 - Rudi: DT 777 BD ban kempes jam 08.50
            03/12/26 09.35 - Wawan: DT 905 BD hose bocor jam 09.30
            03/12/26 09.40 - Sari: DT 950 BD hose bocor jam 09.30 di jalan hauling km 7, tunggu mekanik
            03/12/26 12.30 - Tono: oke
        """.trimIndent()
        val parsed = WhatsAppExportParser.parse(export, "Chat WhatsApp dengan Grup Produksi Uji.txt", DateOrder.DAY_FIRST, wita)
        archive.importChat(
            ArchiveRepository.ImportRequest(
                parsed = parsed, conversationTitle = "Grup Produksi Uji", targetConversationId = a, selfName = null,
                includeSystemMessages = false, isGroup = true, fileName = "ekspor.txt", fileFormat = ImportSources.EXPORT_TXT,
                fileFingerprint = "uji-bd"
            ),
            at(3, 14, 0)
        ) { _, _ -> }
        val result = bd.reconcileImport(a, now = at(3, 14, 0))
        assertNotNull(result)
        assertEquals(1, result!!.addedReports)
        assertEquals(1, result.completedTexts)
        val items = box()
        val fromImport = items.single { it.text == "DT 777 BD ban kempes jam 08.50" }
        assertTrue(fromImport.fromImport)
        assertTrue(fromImport.flags.any { it.startsWith("dari impor") })
        val completed = items.single { it.sender == "Sari" }
        assertEquals("DT 950 BD hose bocor jam 09.30 di jalan hauling km 7, tunggu mekanik", completed.text)
        assertTrue(completed.textFromImport)

        // Grup yang tidak dipilih tidak dicek.
        assertNull(bd.reconcileImport(kirim(lain, "X", "Pagi", at(3, 7, 0)).conversationId, now = at(3, 14, 0)))

        // Melepas grup menghapus isinya dari Kotak; laporan yang digabung di grup lain tetap muncul sendiri.
        bd.setGroupSelected(a, false)
        val left = box()
        assertTrue(left.none { it.conversationId == a })
        assertEquals(1, left.count { it.text == "DT 905 BD hose bocor jam 09.30" && it.conversationId == c })
    }

    @Test
    fun bdTerbukaDanAturanHasilBelajar() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        val a = kirim(produksi, "Tono", "Pagi", now - 60 * 60_000L).conversationId
        bd.setGroupSelected(a, true, now = now - 50 * 60_000L)
        kirim(produksi, "Tono", "DT 901 BD rem blong", now - 40 * 60_000L)
        kirim(produksi, "Tono", "EX 950 BD hose bocor", now - 39 * 60_000L)
        kirim(produksi, "Dedi", "DT 901 ready, ganti kampas", now - 20 * 60_000L)
        val open = bd.openUnits(box(), System.currentTimeMillis())
        assertEquals(listOf("EX-950"), open.map { it.unit })

        // Tiga koreksi serupa dari pengirim yang sama → aturan DITAWARKAN, belum berlaku.
        // Pesannya jelas tertulis BD, jadi pelajaran AI saja tidak pernah menyembunyikannya.
        listOf("DT 905 BD latihan", "DT 906 BD latihan", "DT 907 BD latihan").forEachIndexed { i, text ->
            kirim(produksi, "Wawan", text, now - (15 - i) * 60_000L)
        }
        val checks = box().filter { it.sender == "Wawan" }
        assertEquals(3, checks.size)
        assertTrue(checks.all { it.verdict == BdVerdict.LAPORAN })
        checks.forEach { bd.setUserVerdict(it.id, BdItem.USER_BUKAN) }
        val suggested = bd.observeRules().first().single()
        assertEquals("SUGGESTED", suggested.state)
        assertEquals("Wawan", suggested.sender)

        kirim(produksi, "Wawan", "DT 908 BD latihan", now - 5 * 60_000L)
        assertEquals(1, box().count { it.sender == "Wawan" && it.text == "DT 908 BD latihan" })

        bd.acceptRule(suggested.id)
        kirim(produksi, "Wawan", "DT 909 BD latihan", now - 4 * 60_000L)
        assertTrue(box().none { it.text == "DT 909 BD latihan" })
        val ignored = bd.observeFiltered().first().single { it.text == "DT 909 BD latihan" }
        assertTrue(ignored.reasons.first().startsWith("aturan Anda"))
        // DT 908 yang belum diputuskan ikut disaring ulang setelah aturan disetujui.
        assertTrue(box().none { it.text == "DT 908 BD latihan" })

        bd.deleteRule(suggested.id)
        assertEquals(1, box().count { it.text == "DT 909 BD latihan" })
    }

    // ------------------------------------------------------------------ AI (1.3.0)

    private suspend fun disaring(now: Long): List<BdItem> = bd.observeFiltered(now).first()

    @Test
    fun aiMemisahkanLaporanDariInfoOperasional() = runBlocking<Unit> {
        val a = kirim(produksi, "Tono", "Pagi", at(3, 7, 30)).conversationId
        bd.setGroupSelected(a, true, now = at(3, 7, 40))
        val info = listOf(
            "Pak pengawas @+6281200000001 Tolong di coaching DT 941 terkait overspeed malam ini dengan keadaan sedang ada muatan. terimakasih...",
            "Dt 965 RNI per jam sekarang @~mus", "Info muatan 920", "DT 911 perdana RNI"
        )
        info.forEachIndexed { i, text -> kirim(produksi, "Rudi", text, at(3, 8, i)) }
        kirim(produksi, "Tono", "DT 901 rem blong di km 5", at(3, 8, 10))
        kirim(produksi, "Tono", "DT 902 menunggu part kampas kopling", at(3, 8, 11))
        kirim(produksi, "Dedi", "DT 903 RFU 08.05 ganti lampu", at(3, 8, 12))
        kirim(produksi, "Dedi", "DT 904 service PS 3 selesai 08.10", at(3, 8, 13))
        kirim(produksi, "Dedi", "EX 950 greasing selesai 08.12", at(3, 8, 14))

        val items = box()
        assertEquals(5, items.size)
        assertTrue(items.all { it.verdict == BdVerdict.LAPORAN && !it.needsCheck })
        assertEquals(
            listOf(BdCategory.BD, BdCategory.CONTINUE, BdCategory.RFU, BdCategory.SERVICE, BdCategory.GREASING),
            items.sortedBy { it.sentAt }.map { it.categories.single() }
        )
        val view = bd.observeBox(now = at(3, 9, 0)).first()
        assertEquals(5, view.pendingCount)
        assertEquals(0, view.checkCount)
        assertEquals(1, view.counts[BdCategory.GREASING])

        // Info operasional tidak hilang: ada di Disaring, lengkap dengan alasan dan keyakinan AI.
        val filtered = disaring(at(3, 9, 0)).filter { it.sender == "Rudi" }
        assertEquals(info.toSet(), filtered.map { it.text }.toSet())
        assertTrue(filtered.all { it.intent != null && !it.intent!!.isReport && it.confidence!! >= 80 })
        assertTrue(filtered.first { it.text.contains("perdana") }.reasons.any { it.contains("AI:") })
    }

    @Test
    fun hapusBelajarUrungkanDanKembalikan() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        val a = kirim(produksi, "Tono", "Pagi", now - 60 * 60_000L).conversationId
        bd.setGroupSelected(a, true, now = now - 59 * 60_000L)
        kirim(produksi, "Tono", "DT 911 tambah angin pos 4 di CE 3", now - 50 * 60_000L)
        kirim(produksi, "Rudi", "Dt 912 tambah angin pos 2 di CE 5", now - 49 * 60_000L)
        kirim(produksi, "Tono", "DT 901 BD rem blong", now - 48 * 60_000L)
        kirim(produksi, "Tono", "DT 902 BD rem blong", now - 47 * 60_000L)
        assertEquals(4, box().size)

        // "Bukan laporan": AI belajar, pesan serupa ikut disaring, dan pesan serupa berikutnya tidak masuk lagi.
        val first = box().single { it.text.startsWith("DT 911") }
        val undo = bd.delete(listOf(first.id), wrongReport = false)
        assertEquals(1, undo.alsoHidden)
        assertEquals(listOf("DT 901 BD rem blong", "DT 902 BD rem blong"), box().sortedBy { it.sentAt }.map { it.text })
        assertEquals(1, bd.observeLessons().first().size)
        kirim(produksi, "Dedi", "dt 918 tambah angin pos 7 di CE 1", now - 40 * 60_000L)
        assertTrue(box().none { it.text.contains("tambah angin") })
        assertTrue(disaring(now).single { it.text.startsWith("dt 918") }.reasons.first().contains("Anda hapus"))

        // Urungkan: semuanya kembali dan pelajarannya hilang.
        bd.undo(undo)
        assertEquals(3, box().count { it.text.contains("tambah angin") })
        assertTrue(bd.observeLessons().first().isEmpty())

        // Beberapa pesan serupa dihapus sekaligus, lalu diurungkan: tidak ada yang tertinggal tersembunyi.
        val many = box().filter { it.text.contains("tambah angin") }.map { it.id }
        val undoMany = bd.delete(many, wrongReport = false)
        assertEquals(0, undoMany.alsoHidden)
        assertTrue(box().none { it.text.contains("tambah angin") })
        bd.undo(undoMany)
        assertEquals(3, box().count { it.text.contains("tambah angin") })

        // Laporan yang jelas tertulis BD tidak pernah hilang karena pelajaran dari laporan lain.
        bd.delete(listOf(box().single { it.text == "DT 901 BD rem blong" }.id), wrongReport = false)
        assertEquals(1, box().count { it.text == "DT 902 BD rem blong" })

        // "Laporannya salah": hanya dihapus, AI tidak belajar; bisa dikembalikan dari Disaring.
        val lessonsBefore = bd.observeLessons().first().size
        val wrong = box().single { it.text == "DT 902 BD rem blong" }
        bd.delete(listOf(wrong.id), wrongReport = true)
        assertEquals(lessonsBefore, bd.observeLessons().first().size)
        assertTrue(box().none { it.id == wrong.id })
        assertTrue(disaring(now).single { it.id == wrong.id }.deletedByUser)
        bd.setUserVerdict(wrong.id, null)
        assertTrue(box().any { it.id == wrong.id })

        // Dihapus karena salah, lalu pengirim memperbaiki pesannya: laporan versi baru masuk lagi.
        kirim(produksi, "Sari", "DT 777 BD ban bocor", now - 30 * 60_000L)
        bd.delete(listOf(box().single { it.sender == "Sari" }.id), wrongReport = true)
        kirim(produksi, "Sari", "DT 778 BD ban bocor", now - 30 * 60_000L)
        assertEquals("DT 778 BD ban bocor", box().single { it.sender == "Sari" }.text)

        // Info yang dikembalikan pengguna membuat pesan serupanya masuk juga, sampai pelajarannya dilupakan.
        kirim(produksi, "Budi", "DT 911 perdana RNI", now - 20 * 60_000L)
        bd.setUserVerdict(disaring(now).single { it.sender == "Budi" }.id, BdItem.USER_LAPORAN)
        kirim(produksi, "Budi", "DT 912 perdana RNI", now - 19 * 60_000L)
        assertEquals(2, box().count { it.sender == "Budi" })
        bd.forgetLesson(null)
        assertEquals(1, box().count { it.sender == "Budi" })
    }

    @Test
    fun semuaGrupOtomatisTanpaChatPribadi() = runBlocking<Unit> {
        val settings = SettingsRepository(context)
        try {
            val a = kirim(produksi, "Tono", "DT 901 BD rem blong", at(3, 8, 0)).conversationId
            val c = kirim(maintenance, "Wawan", "DT 902 BD ban bocor", at(3, 8, 1)).conversationId
            assertTrue(box().isEmpty())
            assertEquals(2, bd.setAllGroups(true, now = at(3, 8, 5)))
            assertEquals(2, box().size)

            // Grup baru ikut otomatis; chat pribadi tidak pernah.
            val baru = kirim(lain, "Sari", "EX 950 BD hose bocor", at(3, 8, 10)).conversationId
            val private = kirim(pribadi, "Budi Uji", "DT 905 BD rem blong", at(3, 8, 11)).conversationId
            assertTrue(bd.isGroupSelected(baru))
            assertFalse(bd.isGroupSelected(private))
            assertTrue(box().none { it.text.contains("DT 905") })

            // Laporan yang sudah tersimpan selagi pesan pertama grup barunya masih dinilai tetap dikabarkan, sekali.
            val dikabarkan = ArrayList<Long>()
            bd.onNewReports = { dikabarkan += it }
            val bersamaan = Chat("Grup Bersamaan Uji", "120363000000000009@g.us")
            val pertama = kirim(bersamaan, "Raka", "siap pak", at(3, 8, 12), filtered = false)
            val kedua = kirim(bersamaan, "Raka", "DT 987 BD radiator bocor", at(3, 8, 12) + 200, filtered = false)
            bd.onMessagesCaptured(pertama.conversationId, pertama.insertedIds, at(3, 8, 12) + 300)
            bd.onMessagesCaptured(kedua.conversationId, kedua.insertedIds, at(3, 8, 12) + 400)
            assertEquals(listOf("DT-987"), box().filter { it.id in dikabarkan }.flatMap { it.units }.map { it.code })
            assertEquals(1, dikabarkan.size)
            bd.setGroupSelected(pertama.conversationId, false, now = at(3, 8, 13))

            // Grup yang dilepas pengguna tidak ikut lagi walaupun "Semua grup" menyala.
            bd.setGroupSelected(c, false, now = at(3, 8, 20))
            kirim(maintenance, "Wawan", "DT 903 BD lampu mati", at(3, 8, 21))
            assertFalse(bd.isGroupSelected(c))
            assertEquals(setOf(a, baru), box().map { it.conversationId }.toSet())
        } finally {
            settings.setBdAllGroups(false)
        }
    }

    @Test
    fun nomorTanpaJenisUnitMendapatSaranDariPesanLain() = runBlocking<Unit> {
        val a = kirim(produksi, "Tono", "Pagi", at(3, 7, 0)).conversationId
        bd.setGroupSelected(a, true, now = at(3, 7, 1))
        kirim(produksi, "Rudi", "DT 920 perdana RNI", at(3, 7, 30))
        kirim(produksi, "Tono", "920 ban bocor di km 14", at(3, 8, 0))
        kirim(produksi, "Dedi", "DT.901 BD rem blong jam 08.15", at(3, 8, 20))

        val number = box().single { it.sender == "Tono" }
        assertTrue(number.needsCheck)
        assertEquals("DT-920", number.suggestedUnit)
        assertEquals(BdItem.SUGGEST_NUMBER, number.suggestedFrom)
        // Kode yang ditulis longgar langsung terbaca, tetap terlihat tulisan aslinya, dan disalin dengan kode bakunya.
        val loose = box().single { it.sender == "Dedi" }
        assertEquals("DT-901", loose.units.single().code)
        assertEquals(listOf("DT.901"), loose.rewritten)
        assertTrue(loose.readyToCopy)
        assertEquals("DT.901 BD rem blong jam 08.15", loose.text)
        assertEquals("DT-901 BD rem blong jam 08.15", loose.copyPreview.text)

        bd.chooseSuggestedUnit(number.id)
        val chosen = box().single { it.id == number.id }
        assertEquals("DT-920 ban bocor di km 14", chosen.copyPreview.text)
        assertEquals(setOf(BdCategory.BD), chosen.categories)
    }

    /** Daftar unit fiktif: nomor 904 milik tiga jenis, 950 milik dua jenis, 905 hanya satu. */
    private val daftar = BdKnowledge.parse(
        """{"units": {"DT-904": {"hm": 6097, "pos": ["Parkiran Timur"], "n": 14}, "EX-904": {"hm": 1400, "pos": ["Quarry"], "n": 9}, "D-904": {"hm": 10100, "pos": [], "n": 4},
            "DT-905": {"hm": 6902, "pos": [], "n": 12}, "EX-950": {"hm": 1560, "pos": ["Quarry"], "n": 12}, "DT-950": {"hm": 8800, "pos": [], "n": 6}},
            "manpower": [["Tono Uji", "REGU", "M1", "Mekanik", true]]}"""
    )

    /** Unit yang salah ketik: yang pasti langsung terbaca, yang belum dikenal ditanyakan sekali, lalu jawabannya berlaku untuk pesan lain. */
    @Test
    fun unitSalahKetikDitanyakanSekaliLaluDiingat() = runBlocking<Unit> {
        val settings = SettingsRepository(context)
        val sebelum = settings.current().bdExtraUnitPrefixes
        try {
            settings.setBdExtraUnitPrefixes("xkz")
            bd.knowledge = { daftar }
            val dikabarkan = ArrayList<Long>()
            bd.onNewReports = { dikabarkan += it }
            val now = System.currentTimeMillis()
            val a = kirim(produksi, "Tono", "Pagi", now - 3_600_000).conversationId
            bd.setGroupSelected(a, true, now - 3_500_000)
            fun form(unit: String, hm: String, place: String, problem: String) =
                "🚨 LAPORAN KERUSAKAN UNIT 🚨\n🚜 NO UNIT <=> $unit\n⏱️ HOUR METER (HM) <=> $hm\n📍 LOKASI / POSISI <=> $place\n❌ PROBLEM / KENDALA <=> $problem"
            kirim(produksi, "Exa", form("Exa 950", "1574.0", "kuwari", "radio tdk bisa melempar"), now - 3_000_000)
            kirim(produksi, "Nomor", form("904", "615001", "parkiran timor", "tayer no 5 keluar kawat"), now - 2_900_000)
            kirim(produksi, "Merah", form("Merah 950", "-", "km 12", "tidak bisa start"), now - 2_800_000)
            kirim(produksi, "Lagi", form("merah 904", "-", "km 12", "tidak bisa start"), now - 2_700_000)
            assertEquals("yang unitnya belum pasti tetap dikabarkan, sebagai pertanyaan", 4, dikabarkan.size)

            fun dari(items: List<BdItem>, sender: String) = items.single { it.sender == sender }
            var items = box()
            val exa = dari(items, "Exa")
            assertEquals("EX-950", exa.units.single().code)
            assertEquals(listOf("Exa 950"), exa.rewritten)
            assertTrue(exa.copyPreview.text, "🚜 NO UNIT : EX-950 (Exa 950)" in exa.copyPreview.text && "<=>" !in exa.copyPreview.text)
            assertTrue("pesan aslinya tidak berubah", "NO UNIT <=> Exa 950" in exa.text)
            assertEquals("DT-904", dari(items, "Nomor").units.single().code)

            // Yang belum dikenal: pasti laporan, tetapi menunggu jawaban dan tidak ikut disalin dulu.
            val merah = dari(items, "Merah")
            assertTrue(merah.asksUnit && merah.needsCheck && !merah.readyToCopy)
            assertEquals(setOf("EX-950", "DT-950"), merah.unitOptions.toSet())
            assertEquals("Merah 950", merah.unitAsk?.written)
            assertEquals(2, bd.buildCopy().count)

            // Dijawab sekali: kata "merah" diingat, dan pesan lain dengan kata itu langsung terbaca.
            val pilihan = bd.chooseUnit(merah.id, "EX-950")!!
            assertEquals("merah=ex", pilihan.lesson)
            assertEquals(listOf("xkz", "merah=ex"), settings.current().bdUnitPrefixes())
            items = box()
            assertTrue(dari(items, "Merah").readyToCopy)
            assertTrue("NO UNIT : EX-950 (Merah 950)" in dari(items, "Merah").copyPreview.text)
            assertEquals("EX-904", dari(items, "Lagi").units.single().code)
            assertTrue("NO UNIT : EX-904 (merah 904)" in dari(items, "Lagi").copyPreview.text)
            assertEquals(4, bd.buildCopy().count)

            // Dibatalkan: jawabannya dan ingatannya dikembalikan.
            bd.undo(pilihan)
            assertEquals(listOf("xkz"), settings.current().bdUnitPrefixes())
            items = box()
            assertTrue(dari(items, "Merah").asksUnit)
            assertTrue(dari(items, "Lagi").asksUnit)

            // Tanpa unit: pertanyaannya selesai, laporannya tetap bisa disalin apa adanya.
            bd.skipUnit(dari(items, "Lagi").id)
            assertTrue(dari(box(), "Lagi").readyToCopy)

            // Unit yang sudah terbaca tetapi salah bisa diganti; pesan aslinya tidak berubah.
            assertNull("bukan kode unit", bd.chooseUnit(exa.id, "entah"))
            bd.chooseUnit(exa.id, "DT 950")
            val ganti = dari(box(), "Exa")
            assertEquals("DT-950", ganti.units.single().code)
            assertEquals("DT-950", ganti.sheets.single().value(BdPart.UNIT))
            assertTrue(ganti.copyPreview.text, "NO UNIT : DT-950 (Exa 950)" in ganti.copyPreview.text)
            assertTrue("NO UNIT <=> Exa 950" in ganti.text)

            // Ejaan yang dilupakan ditanyakan lagi.
            bd.chooseUnit(merah.id, "EX-950")
            bd.forgetSpelling("merah=ex")
            assertTrue(settings.current().bdUnitSpellings().none { it.startsWith("merah") })
        } finally {
            settings.setBdExtraUnitPrefixes(sebelum)
        }
    }

    /** Mesin pola Android berbeda dengan yang di JVM: hasil pembetulan ejaannya harus tetap sama dengan website. */
    @Test
    fun ejaanSamaDenganWebsite() {
        val wrong = EjaanBersama.wrong()
        assertTrue(wrong.take(10).joinToString("\n") + " (${wrong.size} berbeda)", wrong.isEmpty())
    }

    /** "BB" dari driver berarti ban bocor, istilah yang salah ketik dibetulkan, dan ban di excavator ditanyakan dulu sebelum masuk. */
    @Test
    fun banBocorSingkatanDanUnitTanpaBan() = runBlocking<Unit> {
        val settings = SettingsRepository(context)
        val sebelum = settings.current().bdExtraUnitPrefixes
        try {
            settings.setBdExtraUnitPrefixes("")
            bd.knowledge = { daftar }
            val now = System.currentTimeMillis()
            val a = kirim(produksi, "Tono", "Pagi", now - 3_600_000).conversationId
            bd.setGroupSelected(a, true, now - 3_500_000)
            val form = "🚨 LAPORAN KERUSAKAN UNIT / BREAKDOWN REPORT 🚨\n\n👷‍♂️OPERATOR :Surya Uji\n🚜 Unit No. :904\n⏱️ Hour Meter (HM): 6100.2\n📍 Lokasi / Posis: KAWASAN\n👨‍💼 Pengawas Lapangan: pak UJI\n❌ PROBLEM / KENDA: BB POS 8 NO 12"
            kirim(produksi, "Surya", form, now - 3_000_000)
            kirim(produksi, "Rudi", "EX 904 ban bocor pos 5", now - 2_900_000)
            kirim(produksi, "Dedi", "DT 905 baut togroad kiri longgar", now - 2_800_000)
            fun dari(items: List<BdItem>, sender: String) = items.single { it.sender == sender }
            val items = box()

            // Hanya nomornya yang ditulis: bannya bocor dan HM-nya cocok, jadi DT-904.
            val ban = dari(items, "Surya")
            assertEquals(listOf("DT-904"), ban.units.map { it.code })
            val problem = ban.sheets.single()[BdPart.PROBLEM]!!
            assertEquals("Tyre Pos 8 No 12 Leak", problem.value)
            assertEquals("BB POS 8 NO 12", ban.text.substring(problem.range!!))
            assertTrue(problem.note!!, "BB artinya ban bocor" in problem.note!!)
            assertTrue(ban.readyToCopy)
            assertEquals("baut torque rod kiri longgar", dari(items, "Dedi").sheets.single().value(BdPart.PROBLEM))

            // Excavator memakai track: ditanyakan, dan jawabannya hanya untuk laporan ini.
            val ex = dari(items, "Rudi")
            assertTrue(ex.asksUnit && !ex.readyToCopy)
            assertEquals(listOf("DT-904", "EX-904"), ex.unitOptions)
            assertTrue(ex.unitAsk!!.note, "tidak punya ban" in ex.unitAsk!!.note)
            bd.chooseUnit(ex.id, "DT-904")
            val dijawab = dari(box(), "Rudi")
            assertTrue(dijawab.readyToCopy)
            assertEquals("DT-904", dijawab.effectiveUnits.single().code)
            assertEquals("DT-904 ban bocor pos 5", dijawab.copyPreview.text)
            assertEquals(emptyList<String>(), settings.current().bdUnitPrefixes())
        } finally {
            settings.setBdExtraUnitPrefixes(sebelum)
        }
    }

    /** Unit yang dibetulkan langsung dipelajari: laporan pengirimnya ikut benar, dari orang lain ditanyakan dulu, dan yang keliru diingat dilupakan. */
    @Test
    fun unitYangDibetulkanLangsungDipelajari() = runBlocking<Unit> {
        val settings = SettingsRepository(context)
        val sebelum = settings.current().bdExtraUnitPrefixes
        try {
            settings.setBdExtraUnitPrefixes("")
            val now = System.currentTimeMillis()
            val a = kirim(produksi, "Tono", "Pagi", now - 3_600_000).conversationId
            bd.setGroupSelected(a, true, now - 3_500_000)
            suspend fun dari(sender: String, isi: String) = box().single { it.sender == sender && isi in it.text }
            suspend fun unit(sender: String, isi: String) = dari(sender, isi).effectiveUnits.single().code
            kirim(produksi, "Nilo", "DT 984 BD rem blong jam 08.10", now - 3_000_000)
            kirim(produksi, "Nilo", "DT 984 menunggu kampas rem", now - 2_900_000)

            val pilihan = bd.chooseUnit(dari("Nilo", "rem blong").id, "DT 985")!!
            assertEquals("Unitnya DT-985. Diingat: \"DT 984\" dari pengirim ini berarti DT-985. 1 laporan lain ikut dibetulkan.", pilihan.message)
            assertEquals("DT-985", unit("Nilo", "menunggu kampas"))
            kirim(produksi, "Nilo", "DT 984 RFU jam 10.05 ganti kampas rem", now - 2_000_000)
            assertEquals("DT-985", unit("Nilo", "RFU jam 10.05"))

            // Orang lain menulis DT 984: dipakai seperti tertulis, sambil ditanyakan. Ternyata memang ada: tidak ditanyakan lagi, dan yang sudah dibetulkan tidak berubah.
            kirim(produksi, "Seno", "DT 984 BD ban pecah jam 09.00", now - 1_900_000)
            assertEquals("DT-984", unit("Seno", "ban pecah"))
            assertTrue(dari("Seno", "ban pecah").asksUnit)
            assertEquals(listOf("DT-985", "DT-984"), dari("Seno", "ban pecah").unitOptions)
            assertTrue(bd.chooseUnit(dari("Seno", "ban pecah").id, "DT-984")!!.message.contains("DT-984 memang ada"))
            assertFalse(dari("Seno", "ban pecah").asksUnit)
            kirim(produksi, "Wawan", "DT 984 BD kopling slip jam 11.00", now - 1_000_000)
            assertEquals("DT-984" to false, unit("Wawan", "kopling slip") to dari("Wawan", "kopling slip").asksUnit)
            assertEquals(listOf("DT-985", "DT-985"), listOf(unit("Nilo", "rem blong"), unit("Nilo", "RFU jam 10.05")))

            // Pembetulan yang ternyata keliru: laporan yang sama dikembalikan ke tulisan aslinya, dan ingatannya dilupakan.
            settings.setBdExtraUnitPrefixes("")
            kirim(produksi, "Wira", "DT 987 BD radio mati jam 08.20", now - 900_000)
            bd.chooseUnit(dari("Wira", "radio mati").id, "DT 988")
            kirim(produksi, "Wira", "DT 987 BD lampu mati jam 08.50", now - 800_000)
            assertEquals("DT-988", unit("Wira", "lampu mati"))
            val kembali = bd.chooseUnit(dari("Wira", "lampu mati").id, "DT 987")!!
            assertEquals("Unitnya DT-987. \"DT 987\" tidak lagi dibaca DT-988.", kembali.message)
            assertEquals(emptyList<String>(), settings.current().bdUnitPrefixes())
            bd.undo(kembali)
            assertEquals("dibatalkan: ingatannya kembali", 1, settings.current().bdUnitPrefixes().size)
            assertEquals("DT-988", unit("Wira", "lampu mati"))
        } finally {
            settings.setBdExtraUnitPrefixes(sebelum)
        }
    }

    /** Laporan yang unitnya belum pasti karena daftar unitnya belum dimasukkan terbaca sendiri begitu daftarnya ada. */
    @Test
    fun laporanLamaTerbacaBegituDaftarUnitDimasukkan() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        val a = kirim(produksi, "Tono", "Pagi", now - 3_600_000).conversationId
        bd.setGroupSelected(a, true, now - 3_500_000)
        kirim(produksi, "Budi", "LAPORAN BD\nNO UNIT : 905\nPROBLEM : tidak bisa start", now - 3_000_000)
        assertTrue(box().single().asksUnit)
        assertTrue(box().single().unitOptions.isEmpty())
        bd.knowledge = { daftar }
        bd.reclassifyRecent(now)
        assertEquals("DT-905", box().single().units.single().code)
        assertTrue(box().single().readyToCopy)
    }
}
