package com.messagevault.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.sheet.SheetAnswer
import com.messagevault.app.core.sheet.SheetField
import com.messagevault.app.core.sheet.SheetLogRow
import com.messagevault.app.core.sheet.SheetPick
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.net.BaseControlClient
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.send.ReportSender
import com.messagevault.app.data.send.SendStore
import com.messagevault.app.data.settings.DiagnosticsRepository
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.data.sheet.SheetBook
import com.messagevault.app.data.sheet.SheetChecker
import com.messagevault.app.data.sheet.SheetState
import com.messagevault.app.data.sheet.SheetTeacher
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.send.KotakTiruan
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Kirim ke Base Control dengan Room, Keystore, dan sambungan HTTP sungguhan ke server tiruan di emulator yang sama. Semua datanya fiktif.
 */
@RunWith(AndroidJUnit4::class)
class KirimBaseControlInstrumentedTest {
    private lateinit var context: Context
    private lateinit var crypto: CryptoManager
    private lateinit var settings: SettingsRepository
    private lateinit var db: AppDatabase
    private lateinit var archive: ArchiveRepository
    private lateinit var bd: BdRepository
    private lateinit var store: SendStore
    private lateinit var sender: ReportSender
    private val server = KotakTiruan()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val berhenti = ArrayList<SendTrouble>()
    private var sampai = 0
    private var nanti = 0
    private val mulai = System.currentTimeMillis()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        crypto = CryptoManager(context)
        crypto.ensureReady()
        settings = SettingsRepository(context)
        runBlocking {
            settings.setBdAllGroups(false)
            // Pengaturannya milik aplikasi, jadi unit yang dibetulkan di satu tes tidak boleh terbawa ke tes berikutnya.
            settings.setBdExtraUnitPrefixes("")
        }
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        archive = ArchiveRepository(db, crypto)
        File(context.filesDir, FOLDER).deleteRecursively()
        store = SendStore(context, crypto, FOLDER)
        bd = BdRepository(db, crypto, settings).apply { deliveries = store.marks }
        sender = pengirim(store)
    }

    private fun pengirim(store: SendStore) = ReportSender(context, bd, store, BaseControlClient("MessageVault uji"), DiagnosticsRepository(context), scope).apply {
        onStopped = { berhenti += it }
        onDelivered = { sampai++ }
        retryLater = { nanti++ }
    }

    @After
    fun tearDown() {
        runBlocking { settings.setBdExtraUnitPrefixes("") }
        scope.cancel()
        server.close()
        db.close()
        File(context.filesDir, FOLDER).deleteRecursively()
    }

    private suspend fun masuk(grup: String, pengirim: String, teks: String, menitLalu: Int, isGroup: Boolean = true): Long {
        val jam = mulai - menitLalu * 60_000L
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

    private suspend fun laporan(unit: String): BdItem = bd.loadBox().first { i -> i.effectiveUnits.any { it.code == unit } }

    @Test
    fun hanyaLaporanGrupTerpilihYangDikirim() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi semua", 30)
        bd.setGroupSelected(grup, true, mulai)
        masuk(GRUP, "Tono Uji", "DT 901 BD rem blong", 20)
        masuk(GRUP, "Tono Uji", "Ready per jam sekarang", 15)
        masuk(GRUP, "Budi Uji", "Dt 902 RNI per jam sekarang", 14)
        masuk(GRUP, "Budi Uji", "siap pak terima kasih", 13)
        masuk("Grup Lain Uji", "Rudi Uji", "DT 903 BD ban bocor", 12)
        masuk("Rudi Uji", "Rudi Uji", "DT 904 BD ban bocor", 11, isGroup = false)
        masuk(GRUP, "Wira Uji", "Exa 950 BD hose bocor", 10)

        // Belum disambungkan: tidak ada satu pun sambungan.
        assertNull(sender.send(check = true))
        assertTrue(server.permintaan.isEmpty())

        assertTrue("password salah" in sender.connect(server.alamat, "BC01", "bukan ini")!!)
        assertNull(store.link.value)
        assertNull(sender.connect(server.alamat, " BC01 ", KotakTiruan.SANDI))
        val jam = BdFilterClock.of(mulai - 15 * 60_000L)
        assertEquals(listOf("DT 901 BD rem blong", "DT-901 Ready jam $jam", "EX-950 BD hose bocor"), server.teks())
        assertEquals(1, sampai)
        val exa = server.isi.values.last()
        assertEquals("Exa 950 BD hose bocor" to "Wira Uji", exa["asli"] to exa["pengirim"])
        assertEquals("BD" to GRUP, exa["status"] to exa["grup"])
        // Angkanya saja tidak dicari: "904" bisa kebetulan ada di id pesannya, yang berupa kode acak.
        for (kata in listOf("RNI", "terima kasih", "selamat", "ban bocor", "DT 903", "DT-903", "DT 904", "DT-904", "Grup Lain")) assertFalse(kata, server.permintaan.any { kata in it.isi })

        // Di HP: tidak perlu disalin lagi.
        val box = bd.observeBox().first { it.loaded }
        assertEquals(0, box.pendingCount)
        assertEquals("tetap terlihat di daftar", 3, box.groups.sumOf { it.pending.size })
        assertTrue(bd.loadBox().all { it.delivered })
        assertEquals(0, bd.buildCopy().count)
        assertEquals("masih bisa disalin sendiri", 1, bd.buildCopy(listOf(laporan("EX-950").id)).count)

        // Tidak ada yang baru: tidak ada kiriman lagi.
        val sebelum = server.permintaan.size
        assertNull(sender.send())
        assertEquals(sebelum, server.permintaan.size)
    }

    /** Menuju workshop belum BD, tiba di sana BD, dan kabar pendek operatornya hanya berarti bila unitnya memang sedang BD. */
    @Test
    fun kabarUnitIkutSampai() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 60)
        bd.setGroupSelected(grup, true, mulai)
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        masuk(GRUP, "Tono Uji", "DT 901 rem kurang pakem, unit otw workshop", 50)
        masuk(GRUP, "Budi Uji", "DT 905 lanjut produksi", 45)
        masuk(GRUP, "Budi Uji", "otw workshop pak", 44)
        masuk(GRUP, "Tono Uji", "sudah tiba di workshop", 40)
        masuk(GRUP, "Wira Uji", "DT 901 aman lanjut jalan", 10)
        masuk(GRUP, "Wira Uji", "Ready DT 906", 9)
        assertNull(sender.send())
        val isi = server.isi.values.toList()
        assertEquals(isi.joinToString { it["teks"].toString() }, listOf("RUNNING", "BD", "RFU", "RFU"), isi.map { it["status"] })
        assertTrue("unit balasannya ditulis", "DT-901" in isi[1]["teks"].toString())
        assertTrue("semuanya yakin, jadi tidak ditanyakan", isi.all { it["hasil"] == "laporan" })
        assertTrue(server.permintaan.none { "905" in it.isi && "produksi" in it.isi })
        assertTrue(laporan("DT-901").let { i -> i.effectiveUnits.isNotEmpty() })
    }

    @Test
    fun yangSudahDisalinDiHpTetapSampai() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 30)
        bd.setGroupSelected(grup, true, mulai)
        masuk(GRUP, "Tono Uji", "DT 901 BD rem blong", 20)
        bd.markCopied(listOf(laporan("DT-901").id), mulai)
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        assertTrue("disalin sebelum tersambung: barisnya sudah ada di sheet", server.teks().isEmpty())
        masuk(GRUP, "Tono Uji", "DT 905 BD kopling slip", -1)
        bd.markCopied(listOf(laporan("DT-905").id), mulai + 60_000L)
        assertNull(sender.send())
        assertEquals(listOf("DT 905 BD kopling slip"), server.teks())
    }

    /** HP yang sudah tersambung dengan 3.0.0 lalu diperbarui: tidak perlu masuk lagi, dan yang perlu dicek serta yang disalin sesudahnya ikut terkirim. */
    @Test
    fun sambunganDariVersiLamaLangsungMengirimSemuanya() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 60)
        bd.setGroupSelected(grup, true, mulai)
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        // Seperti yang ditulis 3.0.0: tanpa tanggal mulainya, dan "Ikutkan yang perlu dicek" masih mati.
        store.update(store.link.value!!) { it.copy(includeCheck = false, allSince = 0) }
        masuk(GRUP, "Tono Uji", "DT 901 BD rem blong", 20)
        bd.markCopied(listOf(laporan("DT-901").id), mulai)
        val masuknya = server.permintaan.count { it.jalur == "/api/login" }

        val sesudah = pengirim(SendStore(context, crypto, FOLDER))
        assertNull(sesudah.send())
        assertTrue("yang disalin sebelum diperbarui sudah ada di sheet", server.teks().isEmpty())
        masuk(GRUP, "Tono Uji", "DT 905 BD kopling slip", -1)
        masuk(GRUP, "Wira Uji", "Merah 950 hose bocor", -1)
        bd.markCopied(listOf(laporan("DT-905").id), mulai + 60_000L)
        assertNull(sesudah.send())
        assertEquals(listOf("DT 905 BD kopling slip" to "laporan", "Merah 950 hose bocor" to "cek"), server.isi.values.map { it["teks"].toString() to it["hasil"].toString() }.sortedBy { it.first })
        assertEquals("tidak masuk lagi", masuknya, server.permintaan.count { it.jalur == "/api/login" })
    }

    @Test
    fun pembetulanPenghapusanDanUrungkanIkutBerubah() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 30)
        bd.setGroupSelected(grup, true, mulai)
        masuk(GRUP, "Tono Uji", "DT 901 BD rem blong", 20)
        masuk(GRUP, "Tono Uji", "DT 905 BD kopling slip", 19)
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        val id = server.isi.keys.first()

        bd.chooseUnit(laporan("DT-901").id, "DT 911", mulai)
        assertNull(sender.send())
        assertEquals("pengenalnya sama, isinya diganti", "DT-911 BD rem blong", server.isi.getValue(id)["teks"])
        assertEquals(2, server.isi.size)

        val undo = bd.delete(listOf(laporan("DT-911").id), wrongReport = true, now = mulai)
        assertNull(sender.send())
        assertEquals(listOf("DT 905 BD kopling slip"), server.teks())
        bd.undo(undo, mulai + 1)
        assertNull(sender.send())
        assertEquals(setOf("DT-911 BD rem blong", "DT 905 BD kopling slip"), server.teks().toSet())

        // Kartunya disalin ke sheet di komputer: di HP laporannya selesai.
        server.diambil += id
        assertNull(sender.send(check = true))
        assertTrue(laporan("DT-911").closed)
        assertNotNull("sama dengan disalin dari HP", laporan("DT-911").copiedAt)
        assertFalse(laporan("DT-905").closed)
        assertEquals(listOf(1, 1), bd.observeBox().first { it.loaded }.let { b -> listOf(b.groups.sumOf { it.pending.size }, b.groups.sumOf { it.copied.size }) })
    }

    @Test
    fun gagalTidakHilangDanTidakMencobaTerus() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 30)
        bd.setGroupSelected(grup, true, mulai)
        server.terpasang = false
        assertNull("akunnya benar", sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        assertEquals(SendTrouble.NOT_READY, store.link.value?.trouble)

        masuk(GRUP, "Tono Uji", "DT 901 BD rem blong", 20)
        assertEquals(SendTrouble.NOT_READY, sender.send())
        assertEquals("tetap bisa disalin", 1, bd.buildCopy().count)
        assertEquals(1, sender.state.first { it.loaded }.waiting)

        // Rutenya sudah dipasang.
        server.terpasang = true
        assertNull(sender.send(check = true))
        assertEquals(listOf("DT 901 BD rem blong"), server.teks())
        assertNull(store.link.value?.trouble)

        // Server sedang bermasalah: dicoba lagi nanti, laporannya menunggu.
        server.paksa = { 503 to "aduh" }
        masuk(GRUP, "Tono Uji", "DT 905 BD kopling slip", 10)
        assertEquals(SendTrouble.SERVER, sender.send())
        assertEquals(1, nanti)
        server.paksa = null

        // Token dicabut: sekali 401, lalu berhenti sampai pengguna masuk lagi.
        server.token.clear()
        assertEquals(SendTrouble.EXPIRED, sender.send())
        val sebelum = server.permintaan.size
        repeat(5) { assertEquals(SendTrouble.EXPIRED, sender.send(check = true)) }
        assertEquals("tidak mencoba berulang-ulang", sebelum, server.permintaan.size)
        assertEquals("dikabarkan sekali saja", listOf(SendTrouble.EXPIRED), berhenti)

        // Aplikasinya dihentikan dan dimulai lagi: keadaannya masih diingat, dan tetap tidak mencoba.
        val ulang = SendStore(context, crypto, FOLDER)
        val lagi = pengirim(ulang)
        ulang.load()
        assertEquals(SendTrouble.EXPIRED, lagi.send(check = true))
        assertEquals(sebelum, server.permintaan.size)

        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        assertEquals(setOf("DT 901 BD rem blong", "DT 905 BD kopling slip"), server.teks().toSet())
        assertEquals("yang sudah sampai tidak tercatat dua kali", 2, server.isi.size)
    }

    @Test
    fun satuLaporanDitolakTidakMenahanYangLain() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 30)
        bd.setGroupSelected(grup, true, mulai)
        // Yang bermasalah justru yang paling lama, jadi berada di depan antreannya.
        masuk(GRUP, "Tono Uji", "DT 905 BD kopling slip", 21)
        masuk(GRUP, "Tono Uji", "DT 901 BD rem blong", 20)
        masuk(GRUP, "Tono Uji", "EX 950 BD hose bocor", 18)
        server.paksa = { p -> if (p.jalur == "/api/bc/kotak" && "905" in p.isi) 400 to """{"galat":"isian tidak dikenal"}""" else null }
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        assertNull(store.link.value?.trouble)
        assertEquals(listOf("DT 901 BD rem blong", "EX 950 BD hose bocor"), server.teks())
        val ditolak = laporan("DT-905")
        assertEquals("isian tidak dikenal", ditolak.sent?.refused)
        assertTrue("masih harus disalin", ditolak.toCopy)
        val sebelum = server.permintaan.size
        assertNull(sender.send())
        assertEquals("yang ditolak tidak diulang", sebelum, server.permintaan.size)
    }

    @Test
    fun serverYangMenolakSemuanyaTidakDibanjiri() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 30)
        bd.setGroupSelected(grup, true, mulai)
        for (i in 1..6) masuk(GRUP, "Tono Uji", "DT 91$i BD rem blong", 20 - i)
        server.paksa = { p -> if (p.jalur == "/api/bc/kotak") 400 to """{"galat":"versi tidak dikenal"}""" else null }
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        assertEquals(SendTrouble.REJECTED to "versi tidak dikenal", store.link.value?.let { it.trouble to it.detail })
        assertEquals("sekali bersama, lalu tiga kali satu per satu", 4, server.permintaan.count { it.jalur == "/api/bc/kotak" })
        assertEquals("semuanya tetap bisa disalin", 6, bd.buildCopy().count)
        server.paksa = null
        assertNull(sender.send(check = true))
        assertEquals(6, server.isi.size)
    }

    @Test
    fun terkirimSendiriBegituLaporannyaMasuk() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi", 30)
        bd.setGroupSelected(grup, true, mulai)
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        sender.start()
        masuk(GRUP, "Tono Uji", "DT 901 BD rem blong", 1)
        val masukAt = System.currentTimeMillis()
        withTimeout(15_000) { store.marks.first { m -> m.values.any { it.delivered } } }
        assertTrue("dalam beberapa detik", System.currentTimeMillis() - masukAt < 10_000)
        assertEquals(listOf("DT 901 BD rem blong"), server.teks())

        // Dijeda: tidak ada yang berjalan. Dilanjutkan: yang tertunda menyusul.
        sender.pause(true)
        masuk(GRUP, "Tono Uji", "DT 905 BD kopling slip", 0)
        kotlinx.coroutines.delay(2_500)
        assertEquals(1, server.teks().size)
        sender.pause(false)
        withTimeout(15_000) { store.marks.first { it.size == 2 } }
        assertEquals(2, server.teks().size)
    }

    @Test
    fun sambungannyaTerenkripsiDanHilangSaatDiputuskan() = runBlocking {
        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        val link = store.link.value!!
        val file = File(context.filesDir, "$FOLDER/sambungan.bin")
        val polos = file.readBytes().toString(Charsets.ISO_8859_1)
        for (kata in listOf(link.token, "127.0.0.1", "BC01", KotakTiruan.SANDI)) assertFalse(kata, kata in polos)
        val semua = context.filesDir.walk().filter { it.isFile && it.length() < 1_000_000 }.toList()
        assertTrue("password tidak tersimpan di berkas mana pun", semua.none { KotakTiruan.SANDI in it.readBytes().toString(Charsets.ISO_8859_1) })
        val perangkat = store.device()
        assertTrue(perangkat.matches(Regex("[0-9a-f]{32}")))

        val dibuka = SendStore(context, crypto, FOLDER)
        dibuka.load()
        assertEquals(link, dibuka.link.value)
        assertEquals(perangkat, dibuka.device())

        sender.disconnect()
        assertNull(store.link.value)
        assertTrue("tokennya dihapus di server", server.token.isEmpty())
        SendStore(context, crypto, FOLDER).let {
            it.load()
            assertNull(it.link.value)
            assertEquals("pemasangan yang sama", perangkat, it.device())
        }
        sender.connect(server.alamat, "BC01", KotakTiruan.SANDI)
        assertNotNull(store.link.value)
        sender.clear()
        assertFalse(file.exists())
        assertNull(store.link.value)
    }

    @Test
    fun akunLainDanSambunganTanpaHttpsDitolak() = runBlocking {
        server.peran = "mekanik"
        val alasan = sender.connect(server.alamat, "BC01", KotakTiruan.SANDI)
        assertTrue(alasan, "Base Control atau admin" in alasan!!)
        assertNull(store.link.value)
        assertEquals("sesinya ditutup lagi", "/api/logout", server.permintaan.last().jalur)
        assertTrue("https" in sender.connect("192.168.1.5:8787", "BC01", "x")!!)
        // Android sendiri juga menolak http ke alamat lain (res/xml/jaringan.xml).
        assertFalse(android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("server.contoh.dev"))
        assertTrue(android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("127.0.0.1"))
    }

    // ------------------------------------------------------------------ Cek sheet

    private fun sheetChecker(knowledge: KnowledgeStore, store: SendStore = this.store) = SheetChecker(context, store, BaseControlClient("MessageVault uji"), knowledge, crypto, scope, folder = FOLDER)

    @Test
    fun cekSheetTersimpanDanBisaDijawab() = runBlocking {
        val knowledge = KnowledgeStore(context, db, crypto, scope)
        val salah = ArrayList<String>()
        val checker = sheetChecker(knowledge).apply { onWrongReady = { l -> salah += l.map { it.unit } } }
        try {
            // Belum tersambung: tidak ada permintaan apa pun.
            assertFalse(checker.refresh())
            assertEquals(SheetState.Access.NOT_LINKED, checker.state.first { it.access != SheetState.Access.LOADING }.access)
            assertTrue(server.permintaan.isEmpty())

            assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
            assertTrue(store.link.value!!.sheet)
            assertTrue(checker.refresh())
            val state = checker.state.first { it.check != null }
            assertEquals(server.temuan.size, state.check!!.findings.size)
            // Salah Ready diberitahukan sekali saja.
            checker.refresh()
            assertEquals(listOf("DT-903"), salah)

            // Dijawab, lalu diurungkan.
            val belum = state.check!!.findings.first { it.unit == "DT-910" }
            val jawab = checker.answer(belum, SheetAnswer.DISMISS)
            assertTrue(jawab.text, jawab.ok && jawab.undo == belum.id)
            assertTrue(checker.state.first { s -> s.check!!.findings.none { it.id == belum.id } }.check!!.findings.isNotEmpty())
            assertTrue(checker.undo(jawab.undo!!).ok)
            assertTrue(checker.state.first().check!!.findings.any { it.id == belum.id })

            // Komponen dipilih: salinannya ikut berubah saat itu juga.
            assertNull(checker.pick(belum, "komponen", "ENGINE"))
            assertEquals("ENGINE", checker.state.first().check!!.let { c -> c.findings.first { it.id == belum.id }.cell("komponen", c.source) })
            checker.copied(listOf(belum))
            assertEquals("D14", checker.state.first().copies.marks[belum.id]!!.cell)
            assertTrue("Link Google Sheet tidak dikenal" in checker.save("https://contoh.com", true, "")!!)
            assertNull(checker.save("https://docs.google.com/spreadsheets/d/abc/edit", false, "LOG UJI"))
            assertEquals("LOG UJI", checker.state.first().check!!.setup.tab)

            // Tanpa sinyal, dan sesudah aplikasinya dibuka ulang: hasil terakhir tetap bisa dilihat.
            server.close()
            val lain = sheetChecker(knowledge, SendStore(context, crypto, FOLDER))
            assertFalse(lain.refresh())
            val tersimpan = lain.state.first { it.check != null }
            assertEquals(SendTrouble.OFFLINE, tersimpan.trouble)
            assertTrue(tersimpan.check!!.findings.isNotEmpty() && tersimpan.checkedAt > 0)
            assertEquals("D14", tersimpan.copies.marks[belum.id]!!.cell)
            // Berkasnya terenkripsi.
            val isi = File(File(context.filesDir, FOLDER), "cek_sheet.bin").readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("DT-910" in isi || "docs.google" in isi)
        } finally {
            knowledge.remove()
        }
    }

    private fun sheetBook(store: SendStore = this.store) = SheetBook(context, store, BaseControlClient("MessageVault uji"), crypto, folder = FOLDER)

    /** Menu Laporan: isi sheet untuk tanggal terbaru, berganti sendiri, dan tetap terbaca tanpa sinyal. */
    @Test
    fun isiSheetMengikutiTanggalTerbaru() = runBlocking {
        val book = sheetBook()
        assertFalse(book.refresh())
        assertEquals(SheetState.Access.NOT_LINKED, book.state.first { it.access != SheetState.Access.LOADING }.access)
        assertTrue("belum tersambung: tidak ada permintaan apa pun", server.permintaan.isEmpty())

        assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
        val menonton = scope.launch { book.watch() }
        val awal = withTimeout(15_000) { book.state.first { it.day != null } }.day!!
        assertEquals("27/12/2026" to listOf(14, 15, 16, 17, 18, 20, 21), awal.date to awal.entries.map { it.row })

        // Diketik di sheet: berubah sendiri di HP, dan yang berubah ditandai.
        server.tulis(16, "bd_stop" to "11:20", "status" to "RFU")
        server.tulis(22, "unit" to "DT-915", "bd_start" to "10:00", "status" to "CONTINUE", "problem" to "Lampu mati")
        val berubah = withTimeout(15_000) { book.state.first { it.day!!.entries.size == 8 } }
        assertEquals("RFU", berubah.day!!.entries.first { it.row == 16 }.status)
        assertEquals(setOf(SheetField.STOP, SheetField.STATUS), berubah.fresh.rows[16])
        assertTrue("baris baru", 22 in berubah.fresh.rows && berubah.fresh.rows[22] == null)

        // Tanggal baru dibuat di sheet: hanya baris bertanggal itu yang tampil, BD DATE-nya boleh lama.
        server.tulis(23, "tanggal" to "28/12/2026", "bd_date" to "25/12/2026", "unit" to "DT-902", "bd_start" to "7:00", "bd_stop" to "7:00", "status" to "BD")
        val baru = withTimeout(15_000) { book.state.first { it.day!!.date == "28/12/2026" } }
        assertEquals(listOf("DT-902" to "25/12/2026"), baru.day!!.entries.map { it.unit to it[SheetField.BD_DATE] })
        assertTrue(baru.turnedAt > 0)

        // Tanggal lain dilihat, lalu kembali ke yang terbaru.
        assertEquals(listOf("28/12/2026" to 1, "27/12/2026" to 8), book.days())
        book.ask("27/12/2026")
        assertEquals(8, book.state.first { it.day?.date == "27/12/2026" }.day!!.entries.size)
        book.ask(null)
        assertEquals("28/12/2026", book.state.first { it.asked == null && it.day != null }.day!!.date)
        book.setView { it.pick(SheetField.PLACE, SheetPick(false, setOf("Workshop"))).copy(table = true) }
        menonton.cancel()

        // Tanpa sinyal, dan sesudah aplikasinya dibuka ulang: isi terakhir dan saringannya masih ada.
        server.close()
        val lain = sheetBook(SendStore(context, crypto, FOLDER))
        assertFalse(lain.refresh())
        val tersimpan = lain.state.first { it.day != null }
        assertEquals(SendTrouble.OFFLINE, tersimpan.trouble)
        assertEquals("28/12/2026" to listOf(23), tersimpan.day!!.date to tersimpan.day!!.entries.map { it.row })
        assertTrue(tersimpan.checkedAt > 0 && tersimpan.view.table && tersimpan.view.picks[SheetField.PLACE] == SheetPick(false, setOf("Workshop")))
        val berkas = File(File(context.filesDir, FOLDER), "isi_sheet.bin")
        assertFalse("berkasnya terenkripsi", berkas.readBytes().toString(Charsets.ISO_8859_1).let { "DT-902" in it || "docs.google" in it })
        lain.clear()
        assertFalse(berkas.exists())
        assertNull(lain.state.first().day)
    }

    @Test
    fun sambunganLamaPerluMasukSekaliLagi() = runBlocking {
        val knowledge = KnowledgeStore(context, db, crypto, scope)
        val checker = sheetChecker(knowledge)
        try {
            server.adaSheet = false
            assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
            assertNull("server lama tetap menerima laporan", sender.send(check = true))
            assertEquals(SheetState.Access.NOT_SUPPORTED, checker.state.first { it.access != SheetState.Access.LOADING }.access)
            // Sambungan yang dibuat versi sebelum 3.2.0.
            store.update(store.link.value!!) { it.copy(sheetAsked = false) }
            assertEquals(SheetState.Access.NOT_ALLOWED, checker.state.first { it.access != SheetState.Access.NOT_SUPPORTED }.access)
            assertFalse(checker.refresh())
            assertTrue(server.permintaan.none { "/sheet/" in it.jalur })
            server.adaSheet = true
            assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
            assertTrue(checker.refresh())
        } finally {
            knowledge.remove()
        }
    }

    @Test
    fun belajarDariSheet() = runBlocking {
        val knowledge = KnowledgeStore(context, db, crypto, scope)
        val baru = ArrayList<SheetLogRow>()
        val checker = sheetChecker(knowledge).apply { onNewRows = { baru += it } }
        try {
            assertNull(knowledge.current())
            assertNull(sender.connect(server.alamat, "BC01", KotakTiruan.SANDI))
            assertEquals(10, checker.learn())
            val k = knowledge.current()!!
            assertTrue(k.checkUnit("DT-908").known)
            assertEquals(6647, k.units["DT-908"]!!.hm)
            assertEquals(3, k.people.size)
            assertEquals(10, (knowledge.state.value as KnowledgeStore.State.Ready).sheet!!.rows)
            assertTrue("pertama kali: bukan kabar baru", baru.isEmpty())
            // Belum setengah jam: tidak bertanya lagi, kecuali diminta.
            val sebelum = server.permintaan.size
            assertNull(checker.learn())
            assertEquals(sebelum, server.permintaan.size)
            assertEquals(0, checker.learn(force = true))
            assertTrue("hanya yang sesudahnya", "sesudah=" in server.permintaan.last().jalur)
            // Tetap ada sesudah aplikasinya dibuka ulang, dan terenkripsi.
            val lagi = KnowledgeStore(context, db, crypto, scope)
            assertEquals(k.units.keys, lagi.current()!!.units.keys)
            assertFalse("DT-908" in File(File(context.filesDir, "knowledge"), "sheet.bin").readBytes().toString(Charsets.ISO_8859_1))
        } finally {
            knowledge.remove()
        }
    }

    @Test
    fun pesanYangTerbuktiDiSheetJadiLaporan() = runBlocking {
        val grup = masuk(GRUP, "Sari Uji", "selamat pagi semua", 50)
        bd.setGroupSelected(grup, true, mulai)
        // Tidak menulis BD maupun kata kerusakan yang pasti, jadi masih ditanyakan.
        masuk(GRUP, "Tono Uji", "DT 916 kabin berdebu sekali", 40)
        masuk(GRUP, "Budi Uji", "DT 917 muatan penuh ke stockpile", 38)
        fun laporan() = runBlocking { bd.loadBox() }.filter { it.effective == com.messagevault.app.core.bd.BdVerdict.LAPORAN }.flatMap { i -> i.effectiveUnits.map { it.code } }
        assertFalse("DT-916" in laporan())
        val zone = java.time.ZoneId.systemDefault()
        val jam = java.time.Instant.ofEpochMilli(mulai - 42 * 60_000L).atZone(zone)
        val tanggal = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy").format(jam.minusHours(7))
        val start = "%d:%02d".format(jam.hour, jam.minute)
        fun baris(unit: String, masalah: String) = SheetLogRow("x/UJI", unit.hashCode(), tanggal, unit, "", start, "", "B0", "", masalah, "CABIN", "", "")
        // BD jam 7.00 tepat dianggap lanjutan kemarin; pada menit itu tes ini tidak membuktikan apa-apa.
        if (start == "7:00") return@runBlocking
        val teacher = SheetTeacher(bd)
        assertEquals(1, teacher.learn(listOf(baris("DT-916", "Kabin berdebu, filter AC kotor"), baris("DT-917", "Lampu mati")), null))
        assertTrue("DT-916" in laporan())
        assertFalse("DT-917" in laporan())
        assertEquals("sudah diputuskan", 0, teacher.learn(listOf(baris("DT-916", "Kabin berdebu, filter AC kotor")), null))
    }

    private object BdFilterClock {
        fun of(at: Long): String = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).let { "%02d.%02d".format(it.hour, it.minute) }
    }

    private companion object {
        const val FOLDER = "kirim-uji"
        const val GRUP = "Grup BD Uji"
    }
}
