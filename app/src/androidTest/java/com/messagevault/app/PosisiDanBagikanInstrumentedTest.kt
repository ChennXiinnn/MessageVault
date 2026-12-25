package com.messagevault.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.messagevault.app.core.BackupCrypto
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.share.ApkPack
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.AssistantRepository
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.repo.ShareOptions
import com.messagevault.app.data.repo.SharedSkill
import com.messagevault.app.data.repo.SkillSharing
import com.messagevault.app.data.repo.SkillStore
import com.messagevault.app.data.repo.UnitBookStore
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Versi 2.2.0 dengan Room dan Android Keystore sungguhan: posisi dan HM unit dicatat dari semua pesan grup yang dipilih tanpa masuk ke Laporan,
 * dan aplikasi yang dibagikan membawa yang sudah diajarkan ke HP lain. Semua datanya fiktif.
 */
@RunWith(AndroidJUnit4::class)
class PosisiDanBagikanInstrumentedTest {
    private lateinit var context: Context
    private lateinit var crypto: CryptoManager
    private lateinit var settings: SettingsRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val databases = ArrayList<AppDatabase>()

    /** Satu HP: basis data, laporan, dan asistennya sendiri. */
    private inner class Hp {
        val db: AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().also { databases += it }
        val archive = ArchiveRepository(db, crypto)
        val skills = SkillStore(db, crypto)
        val bd = BdRepository(db, crypto, settings, skills)
        val assistant = AssistantRepository(db, crypto, settings, bd, skills)
        val knowledge = KnowledgeStore(context, db, crypto, scope)
        var retrained = 0
        fun sharing(installed: File) = SkillSharing(context, db, crypto, settings, bd, assistant, knowledge, installed) { retrained++ }

        suspend fun kirim(grup: String, pengirim: String, teks: String, jam: Long, isGroup: Boolean = true): Long {
            val snapshot = NotificationSnapshot(
                packageName = MonitoredApps.WHATSAPP, notificationKey = "0|com.whatsapp|1|$grup|1", postTime = jam, whenTime = jam, title = grup, text = teks, bigText = null, subText = null,
                conversationTitle = grup.takeIf { isGroup }, shortcutId = "$grup@uji", isGroupConversation = isGroup, isGroupSummary = false, isOngoing = false, category = "msg", selfDisplayName = "Anda",
                messages = listOf(SnapshotMessage(pengirim.takeIf { isGroup }, teks, jam, false))
            )
            val capture = NotificationInterpreter.interpret(snapshot, setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
            val outcome = archive.saveCapture(capture, RevocationDetector().update(capture), jam)
            bd.onMessagesCaptured(outcome.conversationId, outcome.insertedIds, jam)
            return outcome.conversationId
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        crypto = CryptoManager(context)
        crypto.ensureReady()
        settings = SettingsRepository(context)
        // Tes lain bisa meninggalkannya menyala; di sini yang diuji grup yang dipilih satu per satu.
        runBlocking { settings.setBdAllGroups(false) }
    }

    @After
    fun tearDown() = runBlocking {
        databases.forEach { it.close() }
        scope.cancel()
        settings.setBdExtraUnitPrefixes("")
        settings.setBdExtraProblemWords("")
        File(context.filesDir, "assistant/unit-uji.bin").delete()
        File(context.filesDir, "assistant/bekal.bin").delete()
        Unit
    }

    @Test
    fun posisiDanHmDicatatTanpaMasukLaporan() = runBlocking {
        val hp = Hp()
        val store = UnitBookStore(context, crypto, scope, "unit-uji.bin")
        store.clear()
        hp.bd.unitBook = store
        val now = System.currentTimeMillis()
        val grup = hp.kirim("Grup Produksi Uji", "Sari Uji", "selamat pagi", now - 9 * 60_000)
        val lain = hp.kirim("Grup Lain Uji", "Rudi Uji", "DT 902 di workshop", now - 8 * 60_000)
        hp.kirim("Budi Uji", "Budi Uji", "DT 903 di workshop", now - 8 * 60_000, isGroup = false)
        hp.bd.setGroupSelected(grup, true, now)

        hp.kirim("Grup Produksi Uji", "Sari Uji", "DT 901 di parkiran timur", now - 7 * 60_000)
        hp.kirim("Grup Produksi Uji", "Budi Uji", "DT 905 HM 6097.5", now - 6 * 60_000)
        hp.kirim("Grup Produksi Uji", "Tono Uji", "tolong DT 906 geser ke quarry", now - 5 * 60_000)
        hp.kirim("Grup Produksi Uji", "Tono Uji", "NO UNIT : DT 907\nHM : 5210\nLOKASI : km 12\nPROBLEM : rem blong", now - 4 * 60_000)
        val book = store.current()
        assertEquals("Parkiran Timur" to "Sari Uji", book.page("DT-901")?.place?.let { it.text to it.sender })
        assertEquals(6097.5, book.lastHm("DT-905")!!, 0.0)
        assertNull("yang baru diminta bukan posisi", book.page("DT-906"))
        assertEquals("laporan juga dicatat", "KM 12" to "5.210", book.page("DT-907")?.let { it.place?.text to it.hm?.text })
        assertNull("grup yang tidak dipilih tidak pernah dibaca", book.page("DT-902"))
        assertNull("chat pribadi tidak pernah dibaca", book.page("DT-903"))
        assertEquals("hanya laporannya yang masuk Laporan", listOf("DT-907"), hp.bd.loadBox().flatMap { it.units }.map { it.code })

        // Tersimpan terenkripsi, dan terbaca lagi sesudah aplikasinya dimulai ulang.
        store.flush()
        val file = File(context.filesDir, "assistant/unit-uji.bin")
        assertFalse("isinya tidak polos", file.readBytes().toString(Charsets.ISO_8859_1).contains("Parkiran"))
        assertEquals("Parkiran Timur", UnitBookStore(context, crypto, scope, "unit-uji.bin").current().page("DT-901")?.place?.text)

        // Hilang (misalnya aplikasinya dihentikan sebelum sempat menulis): dibaca ulang dari arsip pesan.
        store.clear()
        hp.bd.fillUnitBook(now)
        assertEquals("Parkiran Timur" to "KM 12", store.current().page("DT-901")?.place?.text to store.current().page("DT-907")?.place?.text)
        val seen = store.current().page("DT-901")?.seen
        hp.bd.fillUnitBook(now)
        assertEquals("tidak dicatat dua kali", seen, store.current().page("DT-901")?.seen)

        // Grup yang baru dipilih ikut dibaca pesan lamanya; grup yang dilepas catatannya dihapus.
        hp.bd.setGroupSelected(lain, true, now)
        assertEquals("Workshop", store.current().page("DT-902")?.place?.text)
        hp.bd.setGroupSelected(grup, false, now)
        assertNull(store.current().page("DT-901"))
        assertNotNull(store.current().page("DT-902"))
    }

    @Test
    fun ejaanUnitDiajarkanLewatObrolanDanBisaDibatalkan() = runBlocking {
        settings.setBdExtraUnitPrefixes("")
        val hp = Hp()
        val now = System.currentTimeMillis()
        val grup = hp.kirim("Grup Produksi Uji", "Sari Uji", "selamat pagi", now - 9 * 60_000)
        hp.bd.setGroupSelected(grup, true, now)
        hp.kirim("Grup Produksi Uji", "Seno Uji", "NO UNIT <=> merah 972\nPROBLEM <=> rem blong", now - 60_000)
        assertTrue(hp.bd.loadBox().single().asksUnit)
        val taught = hp.bd.learnSpelling("merah=ex", now)
        assertEquals("merah=ex" to 1, taught.entry to taught.reread)
        assertEquals("EX-972", hp.bd.loadBox().single().units.single().code)
        hp.bd.restoreSpellings(taught.before, now)
        assertTrue(hp.bd.loadBox().single().asksUnit)
    }

    @Test
    fun aplikasiYangDibagikanMembawaYangSudahDiajarkan() = runBlocking {
        settings.setBdExtraUnitPrefixes("merah=ex, kuning=dt")
        settings.setBdExtraProblemWords("ngadat")
        val now = System.currentTimeMillis()
        val pengirim = Hp()
        val grup = pengirim.kirim("Grup Produksi Uji", "Sari Uji", "selamat pagi", now - 60_000)
        pengirim.bd.setGroupSelected(grup, true, now)
        pengirim.bd.teach("DT 911 perdana RNI", false, now)
        pengirim.bd.teach("unit 903 minta tolong dijemput mekanik", true, now)
        val isi = InstrumentationRegistry.getInstrumentation().context.assets.open("pengetahuan-uji.json").use { it.readBytes() }
        pengirim.knowledge.import(isi)
        val asli = File(context.applicationInfo.sourceDir)
        val berbagi = pengirim.sharing(asli)
        val ringkas = berbagi.contents()
        assertEquals(listOf(2, 0, listOf("Grup Produksi Uji")), listOf(ringkas.lessons, ringkas.fields, ringkas.groups))
        val berkas = File(context.cacheDir, "uji-bagikan.apk")
        berbagi.build(ShareOptions()).copyTo(berkas, overwrite = true)

        // Android menerima berkasnya sebagai aplikasi yang sama: tanda tangannya tetap sah.
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val terpasang = context.packageManager.getPackageInfo(context.packageName, flags)
        val dibagikan = context.packageManager.getPackageArchiveInfo(berkas.path, flags)
        assertEquals(terpasang.packageName to terpasang.longVersionCode, dibagikan?.packageName to dibagikan?.longVersionCode)
        if (Build.VERSION.SDK_INT >= 30) assertArrayEquals(
            terpasang.signingInfo!!.apkContentsSigners.map { it.toCharsString() }.toTypedArray(), dibagikan!!.signingInfo!!.apkContentsSigners.map { it.toCharsString() }.toTypedArray()
        )
        assertNull("aplikasi biasa tidak membawa apa-apa", ApkPack.read(asli))

        // HP penerima: sudah punya satu pelajaran dan satu ejaan sendiri, belum punya pengetahuan.
        pengirim.knowledge.remove()
        settings.setBdExtraUnitPrefixes("merah=ex/dt")
        settings.setBdExtraProblemWords("")
        val penerima = Hp()
        penerima.bd.teach("DT 911 perdana RNI", false, now)
        val terima = penerima.sharing(berkas)
        terima.receive(now)
        val hasil = terima.received.value as SharedSkill.Applied
        assertEquals("yang sudah ada tidak digandakan", 1 to 2, hasil.lessons to penerima.db.bdDao().lessons().size)
        assertEquals("grup hanya disarankan", listOf("Grup Produksi Uji"), hasil.groups)
        assertTrue(penerima.bd.observeGroupChoices().first().none { it.selected })
        assertEquals("ejaan HP ini tidak diganti artinya", listOf("merah=ex/dt", "kuning=dt"), settings.current().bdUnitSpellings())
        assertTrue("ngadat" in settings.current().bdProblemWords())
        assertEquals("yang baru di sini disebutkan: kuning dan ngadat", 2, hasil.terms)
        assertTrue(hasil.knowledge)
        assertEquals(BdKnowledge.parse(isi.toString(Charsets.UTF_8)).units.keys, (penerima.knowledge.state.first { it is KnowledgeStore.State.Ready } as KnowledgeStore.State.Ready).knowledge.units.keys)
        assertEquals(1, penerima.retrained)

        // Dibuka lagi: tidak diterima dua kali. Pelajaran yang dilupakan di sini juga tidak kembali sendiri.
        for (l in penerima.db.bdDao().lessons()) penerima.bd.forgetLesson(l.id)
        val lagi = penerima.sharing(berkas)
        lagi.receive(now)
        assertEquals(0 to 1, penerima.db.bdDao().lessons().size to penerima.retrained)
        assertEquals(listOf("Grup Produksi Uji"), (lagi.received.value as SharedSkill.Applied).groups)
        lagi.chose("Grup Produksi Uji")
        lagi.close()
        assertTrue((lagi.received.value as SharedSkill.Applied).let { it.seen && it.groups.isEmpty() })
        penerima.knowledge.remove()
        berkas.delete()
        Unit
    }

    @Test
    fun bekalYangDikunciBaruTerbukaDenganKataSandi() = runBlocking {
        val now = System.currentTimeMillis()
        val pengirim = Hp()
        pengirim.bd.teach("DT 911 perdana RNI", false, now)
        val berkas = File(context.cacheDir, "uji-kunci.apk")
        pengirim.sharing(File(context.applicationInfo.sourceDir)).build(ShareOptions(password = "sandi-uji-1")).copyTo(berkas, overwrite = true)
        val penerima = Hp()
        val terima = penerima.sharing(berkas)
        terima.receive(now)
        assertEquals(SharedSkill.Locked, terima.received.value)
        assertTrue(penerima.db.bdDao().lessons().isEmpty())
        val salah = runCatching { terima.unlock("sandi-lain-9", now) }
        assertTrue(salah.exceptionOrNull() is BackupCrypto.WrongPasswordException)
        terima.unlock("sandi-uji-1", now)
        assertEquals(1, (terima.received.value as SharedSkill.Applied).lessons)
        assertEquals(1, penerima.db.bdDao().lessons().size)
        berkas.delete()
        Unit
    }

    // ------------------------------------------------------------------ balasan "Ready per jam sekarang" (2.2.1)

    @Test
    fun readyPerJamSekarangDisambungkanKeLaporanYangDibalas() = runBlocking {
        val hp = Hp()
        val now = System.currentTimeMillis()
        fun jam(menitLalu: Int) = com.messagevault.app.ui.common.Format.time(now - menitLalu * 60_000L)
        val grup = hp.kirim("Grup Operator Uji", "Sari Uji", "selamat pagi", now - 90 * 60_000)
        val lain = hp.kirim("Grup Lain Uji", "Sari Uji", "selamat pagi", now - 90 * 60_000)
        hp.bd.setGroupSelected(grup, true, now)
        hp.bd.setGroupSelected(lain, true, now)
        suspend fun g(pengirim: String, teks: String, menitLalu: Int, nama: String = "Grup Operator Uji") = hp.kirim(nama, pengirim, teks, now - menitLalu * 60_000L)
        // Selalu dibaca lewat repositori baru: isinya harus benar sesudah disandikan dan disimpan, bukan hanya di memori.
        suspend fun box() = BdRepository(hp.db, crypto, settings, hp.skills).loadBox(now)
        suspend fun dari(pengirim: String, awal: String) = box().single { it.sender == pengirim && it.text.startsWith(awal) }

        g("Tono Uji", "LAPORAN KERUSAKAN UNIT\nNO UNIT : DT 901\nPROBLEM : greasing inspeksi, tayer no 5 keluar kawat", 60)
        g("Budi Uji", "EX 950 BD radio tidak bisa melempar", 50)
        g("Tono Uji", "Ready per jam sekarang", 30)
        val bd = dari("Tono Uji", "LAPORAN")
        val rfu = dari("Tono Uji", "Ready")
        assertEquals(listOf("DT-901"), rfu.effectiveUnits.map { it.code })
        assertEquals(com.messagevault.app.core.bd.BdStatus.RFU, rfu.status)
        assertEquals(jam(30), rfu.finish)
        assertEquals("laporan yang dibalas", bd.id to "Tono Uji", rfu.reply?.let { it.itemId to it.sender })
        assertTrue("langsung siap disalin", rfu.readyToCopy && !rfu.needsCheck)
        assertEquals("DT-901 Ready jam ${jam(30)}", rfu.copyPreview.text)
        assertEquals("DT-901 sudah tidak BD", listOf("EX-950"), hp.bd.openUnits(box(), now).map { it.unit })

        // Kalimat yang sama dari orang lain: bukan pesan yang sama, dan unitnya ditanyakan.
        g("Rudi Uji", "Ready per jam sekarang", 25)
        val tanya = dari("Rudi Uji", "Ready")
        assertTrue(tanya.asksUnit && !tanya.readyToCopy)
        assertEquals(listOf("EX-950"), tanya.unitOptions)
        assertEquals("EX-950" to "Budi Uji", tanya.replyOptions.single().let { it.unit to it.sender })
        val pilihan = hp.bd.chooseUnit(tanya.id, "EX-950", now)!!
        assertNull("tidak ada ejaan yang diingat", pilihan.lesson)
        dari("Rudi Uji", "Ready").let {
            assertTrue(it.readyToCopy)
            assertEquals("Budi Uji", it.reply?.sender)
            assertEquals(listOf("EX-950"), it.effectiveUnits.map { u -> u.code })
        }
        assertTrue(hp.bd.openUnits(box(), now).isEmpty())
        hp.bd.undo(pilihan, now)
        assertTrue(dari("Rudi Uji", "Ready").asksUnit)

        // Grup lain: laporan di grup sebelah bukan yang dibalas.
        g("Tono Uji", "Unit sudah ready per jam sekarang", 20, nama = "Grup Lain Uji")
        assertNull(dari("Tono Uji", "Unit sudah").reply)

        // Laporan BD-nya sendiri belum jelas unitnya: begitu dijawab, balasannya ikut terisi.
        g("Sari Uji", "LAPORAN KERUSAKAN UNIT\nNO UNIT : Merah 975\nPROBLEM : lampu depan mati", 15)
        g("Sari Uji", "Sudah ready per jam sekarang", 10)
        val asal = dari("Sari Uji", "LAPORAN")
        assertTrue(asal.asksUnit)
        dari("Sari Uji", "Sudah ready").let { assertEquals(asal.id to null, it.reply!!.itemId to it.reply!!.unit) }
        hp.bd.chooseUnit(asal.id, "EX 975", now)
        dari("Sari Uji", "Sudah ready").let {
            assertEquals(listOf("EX-975"), it.effectiveUnits.map { u -> u.code })
            assertTrue(it.readyToCopy)
        }

        // Laporan BD-nya dihapus karena salah: balasannya tidak lagi memakai unit itu.
        hp.bd.delete(listOf(asal.id), wrongReport = true, now = now)
        assertFalse(dari("Sari Uji", "Sudah ready").effectiveUnits.any { it.code == "EX-975" })

        // Menilai ulang (seperti sesudah pembaruan aplikasi) tidak mengubah yang sudah benar.
        hp.bd.reclassifyRecent(now)
        assertEquals(listOf("DT-901"), dari("Tono Uji", "Ready per").effectiveUnits.map { it.code })
        settings.setBdExtraUnitPrefixes("")
    }
}
