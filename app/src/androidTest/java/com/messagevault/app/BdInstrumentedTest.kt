package com.messagevault.app

import android.content.Context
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
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.DbMigrations
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.repo.ImportSources
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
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
 * Uji instrumentasi Penyaring BD (1.2.0) dengan Room + Android Keystore sungguhan:
 * migrasi 2→3, hanya grup terpilih yang disaring, salinan sesuai format 7.1, kasus khusus 9.5,
 * Cek kelengkapan dari impor, BD terbuka, dan aturan hasil belajar.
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
        detector: RevocationDetector = RevocationDetector()
    ): ArchiveRepository.CaptureOutcome {
        val capture = NotificationInterpreter.interpret(
            snapshot(chat, SnapshotMessage(if (chat.isGroup) sender else null, text, time, false)), monitored
        ) as Interpretation.Capture
        val outcome = archive.saveCapture(capture, detector.update(capture), time)
        bd.onMessagesCaptured(outcome.conversationId, outcome.insertedIds, time)
        return outcome
    }

    private suspend fun box(): List<BdItem> = bd.loadBox()

    // ------------------------------------------------------------------ migrasi

    @Test
    fun migrasi2Ke3MempertahankanArsipDanPengaturan() {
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
        val migrated = migrationHelper.runMigrationsAndValidate(name, 3, true, *DbMigrations.ALL)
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
            assertEquals(1, runBlocking { reopened.statusDao().observePosts().first() }.size)
        } finally {
            reopened.close()
        }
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
        val imported = archive.importChat(
            ArchiveRepository.ImportRequest(
                parsed = parsed, conversationTitle = "Grup Produksi Uji", targetConversationId = a, selfName = null,
                includeSystemMessages = false, isGroup = true, fileName = "ekspor.txt", fileFormat = ImportSources.EXPORT_TXT,
                fileFingerprint = "uji-bd"
            ),
            at(3, 14, 0)
        ) { _, _ -> }
        val result = bd.reconcileImport(a, imported.importedChatId, now = at(3, 14, 0))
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
        assertNull(bd.reconcileImport(kirim(lain, "X", "Pagi", at(3, 7, 0)).conversationId, imported.importedChatId, now = at(3, 14, 0)))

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
        listOf("DT 905 aman pak", "DT 906 aman pak", "DT 907 aman pak").forEachIndexed { i, text ->
            kirim(produksi, "Wawan", text, now - (15 - i) * 60_000L)
        }
        val checks = box().filter { it.sender == "Wawan" }
        assertEquals(3, checks.size)
        assertTrue(checks.all { it.verdict == BdVerdict.CEK })
        checks.forEach { bd.setUserVerdict(it.id, BdItem.USER_BUKAN) }
        val suggested = bd.observeRules().first().single()
        assertEquals("SUGGESTED", suggested.state)
        assertEquals("Wawan", suggested.sender)

        kirim(produksi, "Wawan", "DT 908 aman pak", now - 5 * 60_000L)
        assertEquals(1, box().count { it.sender == "Wawan" && it.text == "DT 908 aman pak" })

        bd.acceptRule(suggested.id)
        kirim(produksi, "Wawan", "DT 909 aman pak", now - 4 * 60_000L)
        assertTrue(box().none { it.text == "DT 909 aman pak" })
        val ignored = bd.observeFiltered().first().single { it.text == "DT 909 aman pak" }
        assertTrue(ignored.reasons.first().startsWith("aturan Anda"))
        // DT 908 yang belum diputuskan ikut disaring ulang setelah aturan disetujui.
        assertTrue(box().none { it.text == "DT 908 aman pak" })

        bd.deleteRule(suggested.id)
        assertEquals(1, box().count { it.text == "DT 909 aman pak" })
    }
}
