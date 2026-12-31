package com.messagevault.app

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.messagevault.app.core.DateOrder
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.WhatsAppExportParser
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.ReadyTalk
import com.messagevault.app.core.status.StatusScreenParser
import com.messagevault.app.core.status.TimeExpressionParser
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.ImportSources
import com.messagevault.app.data.settings.ThemeMode
import com.messagevault.app.send.KotakTiruan
import com.messagevault.app.service.ReportAlerts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Uji asap tampilan 2.0 di emulator dengan data contoh (semuanya fiktif): menu bawah, Beranda, Laporan (isi sheet), Cek laporan, lembar laporan, Asisten,
 * Pembaca dengan tes baca sungguhan lewat notifikasi, ambil dari chat, dan semua fitur lama yang kini ada di Lainnya.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class LayarBaruUiTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: MessageVaultApp get() = ApplicationProvider.getApplicationContext()

    companion object {
        private var siap = false
    }

    @Before
    fun siapkanData() = runBlocking<Unit> {
        if (siap) return@runBlocking
        siap = true
        val c = app.container
        c.settings.setOnboardingDone(true)
        c.settings.setBdExtraUnitPrefixes("")
        // Hanya di emulator uji: supaya tangkapan layar untuk pemeriksaan tampilan tidak hitam (datanya fiktif).
        c.settings.setSecureScreen(false)
        c.crypto.ensureReady()
        val now = System.currentTimeMillis()
        val posted = now - 3 * 60 * 60_000L
        val list = StatusScreenParser.Result.ViewerList(
            headerFound = true, headerWindow = 3, reportedTotal = 3, postedText = null,
            postedAt = posted, postedPrecision = TimeExpressionParser.Precision.CLOCK,
            viewers = listOf(
                StatusScreenParser.ViewerRow("Budi Uji", "10.20", posted + 10 * 60_000L, TimeExpressionParser.Precision.CLOCK, true, null),
                StatusScreenParser.ViewerRow("Sari Uji", "11.05", posted + 55 * 60_000L, TimeExpressionParser.Precision.CLOCK, false, null)
            ),
            likeSignalSeen = true
        )
        val id = c.status.resolvePost(MonitoredApps.WHATSAPP, list, now, now)
        c.status.recordViewers(id, MonitoredApps.WHATSAPP, list, now, wantAvatars = false)
        c.status.rename(id, "Status uji UI")

        val snapshot = NotificationSnapshot(
            packageName = MonitoredApps.WHATSAPP, notificationKey = "0|com.whatsapp|1|ui|1", postTime = now, whenTime = now,
            title = "Andi Uji", text = "📷 Foto sekali lihat", bigText = null, subText = null, conversationTitle = null,
            shortcutId = "6282222222222@s.whatsapp.net", isGroupConversation = false, isGroupSummary = false, isOngoing = false,
            category = "msg", selfDisplayName = "Anda", messages = listOf(SnapshotMessage("Andi Uji", "📷 Foto sekali lihat", now, false))
        )
        val capture = NotificationInterpreter.interpret(snapshot, setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
        c.archive.saveCapture(capture, RevocationDetector().update(capture), now)

        // Grup laporan: sepuluh laporan dengan berbagai jenis, satu yang meragukan, dan pesan yang bukan laporan.
        fun m(minutesAgo: Int, sender: String, text: String) = SnapshotMessage(sender, text, now - minutesAgo * 60_000L, false)
        fun jam(minutesAgo: Int) = com.messagevault.app.ui.common.Format.time(now - minutesAgo * 60_000L)
        val sent = now - 5 * 60_000L
        val group = NotificationSnapshot(
            packageName = MonitoredApps.WHATSAPP, notificationKey = "0|com.whatsapp|1|bd|1", postTime = sent, whenTime = sent,
            title = "Grup BD Uji UI", text = "siap pak", bigText = null, subText = null, conversationTitle = "Grup BD Uji UI",
            shortcutId = "120363999999999999@g.us", isGroupConversation = true, isGroupSummary = false, isOngoing = false,
            category = "msg", selfDisplayName = "Anda",
            messages = listOf(
                m(200, "Tono Uji", "DT 905 BD retarder tidak berfungsi di km 7"),
                m(170, "Tono Uji", "DT 901 BD rem blong di km 12, HM 14023, operator Andi"),
                m(150, "Rudi Uji", "EX 950 BD hose boom bocor di pit selatan"),
                m(120, "Dedi Uji", "DT 905 RFU ganti relay retarder di workshop. mp dedi, yoga"),
                m(110, "Rudi Uji", "EX 950 menunggu part seal kit"),
                m(95, "Dedi Uji", "DT 904 service PS 3 selesai ${jam(100)}"),
                m(80, "Dedi Uji", "EX 960 masih running, bunyi di swing"),
                m(60, "Budi Uji", "920 ban bocor di km 14"),
                m(55, "Budi Uji", "Tolong di coaching DT 941 terkait overspeed malam ini"),
                m(40, "Rudi Uji", "*Shift: 1 (day)*\n\nCode Unit : ST 90\nHM/KM : 12314\nSTART : \nFINISH : ${jam(45)}\nLocation : Workshop\nProblem : Schedule greasing\nAction : Greasing, Inspeksi\nStatus : RFU\nMP : Dedi, Yoga"),
                m(30, "Rudi Uji", "DT 911 perdana RNI"),
                m(20, "Tono Uji", "DT 903 BD kopling slip, DT 906 BD lampu mati"),
                m(6, "Dedi Uji", "siap pak")
            )
        )
        val groupCapture = NotificationInterpreter.interpret(group, setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
        val outcome = c.archive.saveCapture(groupCapture, RevocationDetector().update(groupCapture), sent)
        c.bd.setGroupSelected(outcome.conversationId, true)
    }

    private fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { fd ->
        java.io.FileInputStream(fd.fileDescriptor).use { it.readBytes().decodeToString() }
    }

    /** Izin yang di HP sungguhan dinyalakan sendiri oleh pemiliknya. */
    private fun izinkanPembaca() {
        shell("cmd notification allow_listener ${app.packageName}/com.messagevault.app.service.WhatsAppNotificationListener")
        shell("cmd deviceidle whitelist +${app.packageName}")
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        app.container.reader.refresh()
    }

    /** Notifikasi grup sungguhan dari aplikasi pengirim uji (paket com.whatsapp di emulator CI, lihat .github/uji-notif). */
    private fun kirimNotifikasi(chat: String, judul: String, nama: String, teks: String) {
        fun b64(s: String) = android.util.Base64.encodeToString(s.toByteArray(), android.util.Base64.NO_WRAP)
        shell("am broadcast -f 32 -n com.whatsapp/.Kirim --es chat $chat --es judul64 ${b64(judul)} --es nama64 ${b64(nama)} --es teks64 ${b64(teks)}")
    }

    /** Tangkapan layar untuk pemeriksaan tampilan; diambil CI dari folder keluaran tes. */
    private fun foto(name: String) {
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        compose.waitForIdle()
        Thread.sleep(900)
        runCatching {
            val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
            File(dir, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private fun ada(text: String, sebagian: Boolean = false) = compose.onAllNodesWithText(text, substring = sebagian).fetchSemanticsNodes().isNotEmpty()

    private fun tunggu(text: String, sebagian: Boolean = false) {
        try {
            compose.waitUntil(15_000) { ada(text, sebagian) }
        } catch (e: Throwable) {
            foto("gagal-${text.filter { it.isLetterOrDigit() }.take(24)}")
            throw AssertionError("Tidak muncul: \"$text\"", e)
        }
    }

    /** Membuka lembar laporan lewat aksi kartunya, bukan titik di layar: tombol Salin yang mengambang bisa menutupi kartu paling bawah. */
    private fun bukaLembar(text: String, sebagian: Boolean = false) {
        compose.onAllNodes(hasText(text, substring = sebagian) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        tungguTag("lembar")
    }

    /** Papan ketik yang sedang naik menggeser tombolnya, jadi ketukannya bisa meleset: diulang sampai [tujuan] tampil. */
    private fun ketukSampai(tag: String, tujuan: String) {
        repeat(4) {
            if (ada(tujuan)) return
            runCatching { compose.onNodeWithTag(tag).performScrollTo().performClick() }
            runCatching { compose.waitUntil(5_000) { ada(tujuan) } }
        }
        tunggu(tujuan)
    }

    private fun tungguTag(tag: String) {
        try {
            compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            foto("gagal-$tag")
            throw AssertionError("Tidak muncul: tag $tag", e)
        }
    }

    private fun tungguDeskripsi(description: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
    }

    /** True bila sudah tergulir ke sana. Selain "belum ada", kesalahannya diteruskan: yang tertelan di sini muncul lagi sebagai crash yang sebabnya hilang. */
    private fun coba(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: AssertionError) {
        false
    } catch (e: IllegalStateException) {
        if ("No compose hierarchies" !in e.message.orEmpty()) throw e
        false
    }

    /** Menggulir daftar bertanda [daftar] sampai [text] terlihat. */
    private fun gulir(daftar: String, text: String, sebagian: Boolean = false) {
        try {
            compose.waitUntil(15_000) { coba { compose.onNodeWithTag(daftar).performScrollToNode(hasText(text, substring = sebagian)) } }
        } catch (e: ComposeTimeoutException) {
            foto("gagal-gulir-${text.filter { it.isLetterOrDigit() }.take(20)}")
            throw AssertionError("Tidak ada di $daftar: \"$text\"", e)
        }
    }

    private fun gulirTag(daftar: String, tag: String) {
        try {
            compose.waitUntil(15_000) { coba { compose.onNodeWithTag(daftar).performScrollToNode(hasTestTag(tag)) } }
        } catch (e: ComposeTimeoutException) {
            foto("gagal-gulir-$tag")
            throw AssertionError("Tidak ada di $daftar: tag $tag", e)
        }
    }

    /** Menggulir daftar utama layar (daftar terluar) sampai teks terlihat. */
    private fun gulirKe(text: String) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
    }

    /** Menulis di obrolan asisten, lalu menunggu [jawaban] muncul. */
    private fun tanya(text: String, jawaban: String) {
        tungguTag("tanya")
        compose.onNodeWithTag("tanya").performTextInput(text)
        compose.onNodeWithTag("tanya_kirim").performClick()
        // Papan ketik yang baru naik bisa menggeser tombolnya tepat saat diketuk; kalimatnya lalu masih di kotak tulis, dan tombolnya diketuk sekali lagi.
        runCatching { compose.waitUntil(4_000) { compose.onAllNodes(hasTestTag("tanya") and hasText(text)).fetchSemanticsNodes().isEmpty() } }
            .onFailure { compose.onNodeWithTag("tanya_kirim").performClick() }
        tunggu(jawaban, sebagian = true)
    }

    /** Yang paling bawah: di obrolan, kalimat yang sama bisa sudah ada di atasnya sebagai pertanyaan sebelumnya. */
    private fun ketukTeks(text: String) {
        tunggu(text)
        // Urutan simpul di LazyColumn tidak selalu sama dengan urutan di layar, jadi yang dipilih menurut letaknya.
        val semua = compose.onAllNodesWithText(text)
        semua[semua.fetchSemanticsNodes().withIndex().maxBy { it.value.boundsInRoot.top }.index].performClick()
    }

    private fun pilihMenuAsisten(label: String) {
        tungguTag("menu_asisten")
        compose.onNodeWithTag("menu_asisten").performClick()
        ketukTeks(label)
    }

    private fun kembali() = compose.onNodeWithContentDescription("Kembali").performClick()

    /** Menu bawahnya sembunyi selama papan ketik masih tampil, jadi ditunggu dulu. */
    private fun menu(route: String) {
        tungguTag("nav_$route")
        compose.waitForIdle()
        compose.onNodeWithTag("nav_$route").performClick()
    }

    private fun laporan(awal: String) = runBlocking { app.container.bd.loadBox() }.firstOrNull { it.text.startsWith(awal) }

    /** Notifikasi "laporan baru" milik aplikasi ini. */
    private fun kabar(): Notification? = app.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.id == ReportAlerts.NOTIFICATION_ID }?.notification

    private fun judulKabar(): String = kabar()?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

    private fun tungguKabar(judul: String) {
        try {
            compose.waitUntil(20_000) { judul in judulKabar() }
        } catch (e: Throwable) {
            foto("gagal-kabar-${judul.filter { it.isLetterOrDigit() }}")
            throw AssertionError("Kabar \"$judul\" tidak muncul; yang ada: \"${judulKabar()}\"", e)
        }
    }

    private fun tungguIsiKabar(isi: String) {
        fun teks() = kabar()?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        try {
            compose.waitUntil(20_000) { isi in teks().orEmpty() }
        } catch (e: Throwable) {
            throw AssertionError("Kabarnya tidak memuat \"$isi\"; yang ada: \"${teks()}\"", e)
        }
    }

    private fun tekanKabar(tombol: String) = kabar()!!.actions.first { it.title.startsWith(tombol) }.actionIntent.send()

    private fun jumlahLaporan(): Int = runBlocking { app.container.bd.observeBox().first { it.loaded } }.let { it.pendingCount }

    @Test
    fun a_selamatDatangDanEmpatLangkah() {
        runBlocking { app.container.settings.setOnboardingDone(false) }
        ActivityScenario.launch(MainActivity::class.java).use {
            tunggu("Siapkan, empat langkah")
            foto("01-selamat-datang")
            compose.onNodeWithTag("mulai_siapkan").performClick()
            tunggu("Izinkan membaca notifikasi")
            foto("02-empat-langkah")
            compose.onNodeWithTag("siapkan_izin").performClick()
            tunggu("Izin Akses Notifikasi")
            kembali()
            tungguTag("siapkan")
            gulirTag("siapkan", "siapkan_semua")
            foto("02b-empat-langkah-bawah")
            compose.onNodeWithTag("siapkan_semua").performClick()
            tungguTag("setel_semua")
            tunggu("pilih Semua, bukan Sorotan", sebagian = true)
            foto("02c-setel-semua")
            kembali()
            tungguTag("siapkan")
            kembali()
            // Izinnya belum menyala: Beranda mengajak menyiapkan, bukan diam saja.
            tungguTag("kartu_siapkan")
            foto("03-beranda-belum-siap")
        }
    }

    @Test
    fun b_berandaLaporanDanLembar() {
        izinkanPembaca()
        ActivityScenario.launch(MainActivity::class.java).use {
            tungguTag("jam_shift")
            // Grupnya baru dipilih: diingatkan sekali untuk menyetelnya ke Semua di WhatsApp, lalu keadaannya ditulis baik.
            tunggu("Setel grup laporannya ke Semua")
            foto("04b-ingatkan-semua")
            compose.onNodeWithTag("perbaiki_NOTIFY_ALL").performClick()
            tungguTag("sudah_semua")
            compose.onNodeWithTag("sudah_semua").performClick()
            tunggu("Membaca otomatis")
            tunggu("Salin ${jumlahLaporan()} laporan")
            // Belum tersambung ke website: ditulis di sini, karena itu sebabnya laporannya tidak ada di sana. Boleh disembunyikan.
            tungguTag("kirim_belum")
            foto("04-beranda")
            compose.onNodeWithTag("kirim_sembunyikan").performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("kirim_belum").fetchSemanticsNodes().isEmpty() }
            runBlocking { app.container.settings.setSendHintHidden(false) }
            tungguTag("kirim_belum")
            gulir("beranda", "Unit belum RFU")
            gulirTag("beranda", "belum_rfu_DT-901")
            compose.onAllNodesWithTag("belum_rfu_DT-905").assertCountEquals(0)
            foto("05-beranda-bawah")

            // Angka di Beranda membuka Cek laporan dengan saringannya.
            gulirTag("beranda", "jumlah_RFU")
            compose.onNodeWithTag("jumlah_RFU").performClick()
            tungguTag("daftar_laporan")
            gulir("daftar_laporan", "Ganti relay retarder")
            compose.onAllNodesWithText("Rem blong").assertCountEquals(0)
            compose.onNodeWithTag("saring_SEMUA").performScrollTo().performClick()
            // Dari daftar yang sudah tergulir pun, saringan baru dibuka dari paling atas: pertanyaannya dan laporan shift terbaru.
            tunggu("Ini laporan?")
            tunggu("“920 ban bocor di km 14”")
            foto("06-laporan")
            gulir("daftar_laporan", "Rem blong")
            foto("07-laporan-kartu")
            compose.onAllNodesWithText("DT 911 perdana RNI", substring = true).assertCountEquals(0)

            // Lembar laporan: susunannya, pesan aslinya, cerita unitnya, dan pembetulan isian.
            gulir("daftar_laporan", "Ganti relay retarder")
            compose.onNodeWithText("Ganti relay retarder").performClick()
            tungguTag("lembar")
            tunggu("Lembar laporan")
            foto("08-lembar")
            gulir("lembar", "Cerita unit")
            gulir("lembar", "Selesai dalam", sebagian = true)
            foto("09-lembar-cerita")
            gulirTag("lembar", "isian_LOKASI")
            compose.onNodeWithTag("isian_LOKASI").performClick()
            tungguTag("isi_nilai")
            compose.onNodeWithTag("kata_1").performClick()
            foto("10-betulkan-isian")
            compose.onNodeWithTag("isi_nilai").performTextClearance()
            compose.onNodeWithTag("isi_nilai").performTextInput("workshop")
            compose.onNodeWithTag("isi_simpan").performScrollTo().performClick()
            tunggu("Anda isi")
            compose.onNodeWithTag("isian_STATUS").performScrollTo().performClick()
            tunggu("Ini laporan apa?")
            foto("11-ganti-jenis")
            compose.onNodeWithTag("jenis_laporan_RFU").performClick()
            kembali()
            tungguTag("daftar_laporan")

            // Menjawab pertanyaan, menghapus yang salah, lalu mengurungkannya.
            val sebelum = jumlahLaporan()
            compose.waitUntil(15_000) { coba { compose.onNodeWithTag("daftar_laporan").performScrollToNode(hasText("Ini laporan?")) } }
            compose.onNodeWithText("Ya, laporan").performClick()
            tunggu("Masuk ke Cek laporan.", sebagian = true)
            compose.waitUntil(15_000) { jumlahLaporan() == sebelum + 1 }
            gulir("daftar_laporan", "Rem blong")
            val hapus = runBlocking { app.container.bd.observeBox().first { it.loaded } }.groups.flatMap { it.pending }.first { it.text.startsWith("DT 901") }.id
            gulirTag("daftar_laporan", "laporan_$hapus")
            // Lewat aksinya, bukan titik di layar: kartu paling bawah bisa tertutup tombol Salin yang mengambang.
            compose.onNodeWithTag("hapus_$hapus").performSemanticsAction(SemanticsActions.OnClick)
            tunggu("Hapus laporan ini?")
            foto("12-hapus")
            compose.onNodeWithTag("hapus_salah").performClick()
            tunggu("1 laporan dihapus.", sebagian = true)
            compose.onNodeWithTag("saring_DISARING").performScrollTo().performClick()
            tunggu("Bukan laporan, 3 hari terakhir")
            compose.onNodeWithTag("jenis_INFO").performScrollTo().performClick()
            tunggu("DT 911 perdana RNI")
            foto("13-disaring")
            compose.onNodeWithTag("jenis_DIHAPUS").performScrollTo().performClick()
            tungguTag("kembalikan_$hapus")
            compose.onNodeWithTag("kembalikan_$hapus").performClick()
            compose.waitUntil(15_000) { jumlahLaporan() == sebelum + 1 }
            kembali()

            // Pencarian dan unit yang belum RFU.
            compose.onNodeWithContentDescription("Cari laporan").performClick()
            compose.onNodeWithTag("cari_laporan").performTextInput("901")
            gulir("daftar_laporan", "Rem blong")
            compose.waitUntil(15_000) { !ada("Ganti relay retarder") }
            compose.onNodeWithContentDescription("Tutup pencarian").performClick()
            compose.onNodeWithTag("menu_laporan").performClick()
            compose.onNodeWithText("Unit belum RFU").performClick()
            tunggu("menurut dua shift terakhir", sebagian = true)
            foto("14-belum-rfu")
            kembali()

            // Salin semua: yang disalin pindah ke "Sudah disalin".
            tungguTag("salin_semua")
            compose.onNodeWithTag("salin_semua").performClick()
            tunggu("${sebelum + 1} laporan disalin.", sebagian = true)
            gulir("daftar_laporan", "Sudah disalin")
            foto("15-sudah-disalin")
        }
    }

    @Test
    fun c_asistenPembacaDanAmbil() {
        izinkanPembaca()
        ActivityScenario.launch(MainActivity::class.java).use {
            tungguTag("nav_asisten")
            menu("asisten")
            tunggu("Saya asisten Anda", sebagian = true)
            foto("16-asisten")
            tanya("unit apa yang masih BD?", "Yang paling lama")
            tanya("DT 905 kenapa?", "DT-905 sudah RFU")
            // Lanjutannya tanpa menyebut unitnya lagi; posisi dan HM dari pesan grup, laporan atau bukan.
            tanya("siapa mekaniknya?", "DT-905 dikerjakan")
            foto("16b-obrolan")
            tanya("DT 901 di mana?", "DT-901 terakhir di KM 12, menurut Tono Uji")
            tanya("HM-nya berapa?", "HM DT-901 terakhir 14.023")
            tanya("kamu siapa?", "Saya asisten di MessageVault")

            // Pesan yang ditempel dinilai dulu, masuk sesudah disetujui, dan bisa dihapus lagi dari sini.
            tanya("DT 978 BD kampas rem habis di km 5", "Masukkan ke Cek laporan?")
            foto("16c-tempel-pesan")
            ketukTeks("Ya, masukkan")
            tunggu("1 laporan masuk ke Cek laporan", sebagian = true)
            compose.waitUntil(15_000) { laporan("DT 978") != null }
            tanya("hapus laporan DT 978", "Hapus laporan ini?")
            ketukTeks("Ya, hapus")
            tunggu("Laporannya dihapus.")
            compose.waitUntil(15_000) { laporan("DT 978") == null }

            // Diajari lewat obrolan, dan yang terakhir selalu bisa dibatalkan.
            tanya("bukan laporan: DT 979 parkir manis di mess", "Saya ingat, pesan seperti itu bukan laporan.")
            ketukTeks("Batalkan yang tadi")
            tunggu("Pelajaran itu dibatalkan.")
            tanya("exka itu EX", "Saya ingat: \"exka\" berarti EX.")
            compose.waitUntil(15_000) { runBlocking { app.container.settings.current().bdUnitSpellings() } == listOf("exka=ex") }
            ketukTeks("Batalkan yang tadi")
            tunggu("Ejaan unit itu dibatalkan.")
            shell("input keyevent KEYCODE_BACK") // menutup papan ketik
            tungguTag("nav_asisten")
            foto("17-tanya-asisten")
            compose.onNodeWithTag("baris_ketepatan").performClick()
            tungguTag("ketepatan")
            tungguTag("baris_pengetahuan")
            foto("17b-perkembangan")
            kembali()

            // Posisi dan HM terakhir tiap unit, dari semua pesan grup.
            pilihMenuAsisten("Posisi dan HM unit")
            tungguTag("daftar_unit")
            compose.onNodeWithTag("cari_unit").performTextInput("km 12")
            tungguTag("unit_DT-901")
            compose.onAllNodesWithTag("unit_EX-950").assertCountEquals(0)
            compose.onNodeWithTag("cari_unit").performTextClearance()
            shell("input keyevent KEYCODE_BACK")
            gulirTag("daftar_unit", "unit_DT-901")
            compose.onAllNodesWithText("KM 12").onFirst().performClick()
            tunggu("14.023, Tono Uji", sebagian = true)
            foto("17c-posisi-unit")
            kembali()
            tungguTag("menu_asisten")
            pilihMenuAsisten("Yang sudah dipelajari")
            tunggu("Belajar sendiri")
            foto("18-dipelajari")
            gulir("pelajaran", "Riwayat belajar")
            kembali()
            pilihMenuAsisten("Coba baca pesan")
            tungguTag("coba_teks")
            compose.onNodeWithTag("coba_teks").performTextInput("EX 977 BD hose bucket pecah di pit utara, menunggu part")
            tunggu("Masuk ke Cek laporan")
            tunggu("pit utara", sebagian = true)
            shell("input keyevent KEYCODE_BACK")
            foto("19-coba-baca")
            compose.onNodeWithTag("coba_teks").performTextClearance()
            compose.onNodeWithTag("coba_teks").performTextInput("DT 912 perdana RNI")
            tunggu("Disaring, bukan laporan")
            // Yang disalin dari WhatsApp dibaca per pesan, tanpa jam dan nama di depannya.
            compose.onNodeWithTag("coba_teks").performTextClearance()
            compose.onNodeWithTag("coba_teks").performTextInput("[10.15, 24/12/2026] Tono Uji: DT 921 BD rem blong\n[10.20, 24/12/2026] Budi Uji: siap pak")
            tunggu("Tono Uji, 10.15: DT 921 BD rem blong")
            tunggu("Masuk ke Cek laporan")
            assertTrue("jam dan nama bukan isi laporan", !ada("24/12/2026] (perlu cek)", sebagian = true))
            kembali()

            // Pembaca: tes baca sungguhan, lewat notifikasi dan layanan pembaca di emulator ini.
            menu("beranda")
            tungguTag("pembaca")
            compose.onNodeWithTag("pembaca").performClick()
            tungguTag("halaman_pembaca")
            compose.waitUntil(20_000) { app.container.reader.let { com.messagevault.app.service.ListenerStatus.connected.value } }
            gulirTag("halaman_pembaca", "tes_baca")
            compose.onNodeWithTag("tes_baca").performClick()
            compose.waitUntil(30_000) { compose.onAllNodesWithTag("hasil_tes").fetchSemanticsNodes().isNotEmpty() }
            tunggu("Semua contoh terbaca. Laporan di grup juga akan terbaca.")
            tunggu("Dibaca: DT-901", sebagian = true)
            foto("20-pembaca")
            gulir("halaman_pembaca", "Grup BD Uji UI")
            foto("21-pembaca-grup")

            // Jalur sungguhan: grup yang baru ditulis namanya langsung dibaca begitu notifikasi pertamanya masuk dari aplikasi lain, dan HP mengabari.
            gulirTag("halaman_pembaca", "tambah_grup")
            compose.onNodeWithTag("tambah_grup").performClick()
            tungguTag("nama_grup")
            compose.onNodeWithTag("nama_grup").performTextInput("grup nyata uji")
            foto("21b-tulis-nama-grup")
            ketukSampai("tambah_grup_ok", "Dibaca begitu ada pesan pertamanya. Namanya harus sama dengan di WhatsApp.")
            kirimNotifikasi("nyata", "Grup Nyata Uji", "Wawan Uji", "DT 931 BD oli transmisi rembes di km 8")
            compose.waitUntil(30_000) { laporan("DT 931") != null }
            tungguKabar("DT-931 BD")
            foto("21c-kabar-laporan")
            // Tombol di notifikasinya menyalin tanpa membuka apa pun, dan bisa dibatalkan.
            tekanKabar("Salin")
            tungguKabar("disalin")
            assertTrue("DT 931 ditandai sudah disalin", laporan("DT 931")?.copiedAt != null)
            tekanKabar("Batalkan")
            tungguKabar("DT-931 BD")
            assertTrue("DT 931 kembali menunggu disalin", laporan("DT 931")?.copiedAt == null)
            tunggu("Grup Nyata Uji")

            compose.onNodeWithTag("halaman_pembaca").performScrollToNode(hasTestTag("semua_grup"))
            compose.onNodeWithTag("semua_grup").performClick()
            tunggu("Baca semua grup?")
            compose.onNodeWithText("Baca semua").performClick()
            tunggu("Semua grup dibaca", sebagian = true)
            kirimNotifikasi("lain", "Grup Lain Uji", "Seno Uji", "EX 932 BD track putus di pit selatan")
            compose.waitUntil(30_000) { laporan("EX 932") != null }

            // Ringkasan untuk yang membantu: angka saja, tanpa nama grup, nama orang, atau unit.
            gulirTag("halaman_pembaca", "salin_ringkasan")
            foto("21d-pembaca-bawah")
            val ringkasan = runBlocking { app.container.reader.summary(app.container.bd.observeReaderGroups().first()) }
            assertTrue(ringkasan, ringkasan.contains("Grup 1 (dibaca)") && ringkasan.contains("Izin baca: ya"))
            for (kata in listOf("Uji", "Wawan", "931", "rembes")) assertTrue("\"$kata\" tidak boleh ada di ringkasan:\n$ringkasan", !ringkasan.substringAfter('\n').contains(kata))

            // Pesan lama: pesan yang ditempel langsung dipilah, yang sudah ada tidak digandakan.
            // Pesan singkat di bawah layar menutupi tombol paling bawah selama beberapa detik.
            compose.waitUntil(20_000) { !ada("Semua grup dibaca", sebagian = true) }
            gulir("halaman_pembaca", "Ambil pesan lama")
            compose.onNodeWithText("Ambil pesan lama").performClick()
            tungguTag("ambil")
            foto("22-ambil")
            gulirTag("ambil", "tempel_teks")
            val jam = java.time.LocalDateTime.now().minusMinutes(3)
            val cap = "%02d.%02d, %d/%d/%d".format(jam.hour, jam.minute, jam.dayOfMonth, jam.monthValue, jam.year)
            compose.onNodeWithTag("tempel_teks").performTextInput("[$cap] Tono Uji: DT 921 BD ban pecah di km 3\n[$cap] Budi Uji: siap pak\n[$cap] Dedi Uji: DT 922 BD wiper mati")
            // Grupnya dikenali dari pengirimnya, tanpa dipilih lagi.
            ketukSampai("tempel_baca", "Masukkan 3 pesan")
            foto("23-ambil-siap")
            compose.onNodeWithTag("masukkan").performScrollTo().performClick()
            tunggu("laporan baru dari Grup BD Uji UI")
            tunggu("2")
            foto("24-ambil-selesai")
            compose.onNodeWithText("Buka Cek laporan").performClick()
            tungguTag("daftar_laporan")
            gulir("daftar_laporan", "Ban pecah")
            gulir("daftar_laporan", "Oli transmisi rembes")

            // Pengingat diketuk saat halaman lain terbuka: yang tampil daftar laporannya, dan Beranda tetap berfungsi.
            compose.onNodeWithTag("menu_laporan").performClick()
            compose.onNodeWithText("Pengaturan laporan").performClick()
            tunggu("Kabari tiap laporan baru")
            tunggu("Pengingat 06.30 dan 18.30")
            foto("25-pengaturan-laporan")
            app.container.alerts.cancel()
            app.container.pendingRoute.value = "bd"
            tungguTag("daftar_laporan")
            menu("beranda")
            tungguTag("jam_shift")
        }
    }

    /** Pengetahuan Base Control (data fiktif): dimasukkan, dipakai di lembar laporan, dipilih ulang, dan ditanyakan. */
    @Test
    fun cc_pengetahuanDanSaranKomponen() {
        val isi = InstrumentationRegistry.getInstrumentation().context.assets.open("pengetahuan-uji.json").use { it.readBytes() }
        val berkas = File(app.cacheDir, "pengetahuan-uji.json").apply { writeBytes(isi) }
        ActivityScenario.launch(MainActivity::class.java).use {
            tungguTag("nav_asisten")
            menu("asisten")
            pilihMenuAsisten("Pengetahuan Base Control")
            tunggu("Belum ada pengetahuan")
            foto("32-pengetahuan-kosong")
            runBlocking { app.container.knowledge.import(android.net.Uri.fromFile(berkas)) }
            tungguTag("isi_pengetahuan")
            tunggu("kasus dari log sampai 02/12/2026")
            foto("33-pengetahuan")
            kembali()

            // Tanya jawab dari pengetahuannya.
            tanya("komponen untuk stel rem?", "BRAKE")
            shell("input keyevent KEYCODE_BACK")
            foto("34-tanya-komponen")

            // Saran di lembar laporan: ejaan ketentuan, bisa diganti, dan pilihannya diingat.
            menu("bd")
            tungguTag("daftar_laporan")
            gulir("daftar_laporan", "DT-901")
            bukaLembar("DT-901")
            gulirTag("lembar", "saran_bc")
            tunggu("BRAKE", sebagian = true)
            foto("35-saran")
            compose.onNodeWithTag("saran_SUB").performClick()
            tungguTag("daftar_pilihan")
            foto("36-pilih-sub")
            compose.onNodeWithTag("pilih_LINING BRAKE").performClick()
            tunggu("pilihan Anda")
            foto("37-saran-diganti")
            kembali()

            // Nama panggilan dicocokkan ke daftar man power; yang kembar dipilih pengguna.
            tungguTag("daftar_laporan")
            compose.onNodeWithTag("daftar_laporan").performScrollToNode(hasText("Ganti relay retarder", substring = true))
            bukaLembar("Ganti relay retarder", sebagian = true)
            gulirTag("lembar", "nama_dedi")
            tunggu("Dedi Kurnia Uji", sebagian = true)
            foto("38-nama-mekanik")
            kembali()
        }
        runBlocking { app.container.knowledge.remove() }
    }

    /** Unit salah ketik: yang pasti langsung terbaca, yang belum dikenal ditanyakan sekali, lalu jawabannya berlaku untuk pesan berikutnya. */
    @Test
    fun cd_unitYangBelumDikenalDitanyakan() {
        izinkanPembaca()
        runBlocking { app.container.settings.setBdAllGroups(true) }
        fun form(unit: String, problem: String) = "LAPORAN KERUSAKAN UNIT\nNO UNIT <=> $unit\nHOUR METER (HM) <=> 1574.0\nLOKASI / POSISI <=> pit utara\nPROBLEM / KENDALA <=> $problem"
        fun berisi(teks: String) = runBlocking { app.container.bd.loadBox() }.firstOrNull { teks in it.text }
        ActivityScenario.launch(MainActivity::class.java).use {
            tungguTag("nav_bd")
            menu("bd")
            tungguTag("daftar_laporan")
            kirimNotifikasi("lain", "Grup Lain Uji", "Seno Uji", form("Exa 971", "radio tidak bisa melempar"))
            compose.waitUntil(30_000) { berisi("Exa 971")?.units?.singleOrNull()?.code == "EX-971" }
            gulir("daftar_laporan", "Ditulis \"Exa 971\"")
            foto("39-unit-salah-ketik")

            // Belum dikenal: ditanyakan di notifikasi dan di Cek laporan, dan tidak ikut disalin dulu.
            kirimNotifikasi("lain", "Grup Lain Uji", "Seno Uji", form("Merah 972", "tidak bisa start"))
            compose.waitUntil(30_000) { berisi("Merah 972")?.asksUnit == true }
            tungguKabar("Unit \"Merah 972\" yang mana?")
            gulir("daftar_laporan", "Unitnya yang mana?")
            tunggu("Unitnya tertulis \"Merah 972\", belum dikenal", sebagian = true)
            foto("39b-tanya-unit")
            compose.onNodeWithTag("unit_lain").performClick()
            tungguTag("isi_nilai")
            compose.onNodeWithTag("isi_nilai").performTextInput("EX 972")
            foto("39c-tulis-unit")
            ketukSampai("isi_simpan", "Unitnya EX-972. Diingat: \"merah\" berarti EX.")
            foto("39d-unit-diingat")
            assertTrue("sekarang ikut disalin", berisi("Merah 972")?.let { it.readyToCopy && "NO UNIT : EX-972 (Merah 972)" in it.copyPreview.text } == true)

            // Salah ketik yang sama tidak ditanyakan lagi, walaupun nomornya lain.
            kirimNotifikasi("lain", "Grup Lain Uji", "Seno Uji", form("merah 973", "lampu depan mati"))
            compose.waitUntil(30_000) { berisi("merah 973")?.units?.singleOrNull()?.code == "EX-973" }

            // Unit yang salah dibaca bisa diganti dari lembarnya, dan pesan aslinya tidak berubah.
            gulir("daftar_laporan", "Lampu depan mati")
            bukaLembar("Lampu depan mati")
            compose.onNodeWithTag("isian_UNIT").performScrollTo().performClick()
            tungguTag("isi_nilai")
            compose.onNodeWithTag("isi_nilai").performTextClearance()
            compose.onNodeWithTag("isi_nilai").performTextInput("DT 973")
            ketukSampai("isi_simpan", "Unitnya DT-973. Diingat: \"merah\" berarti DT.")
            compose.waitUntil(15_000) { berisi("merah 973")?.units?.singleOrNull()?.code == "DT-973" }
            foto("39e-unit-diganti")
            kembali()

            // Yang diingat terlihat dan bisa dilupakan.
            menu("asisten")
            pilihMenuAsisten("Yang sudah dipelajari")
            gulir("pelajaran", "merah = EX", sebagian = true)
            foto("39f-ejaan-unit")
            kembali()
        }
        app.container.alerts.cancel()
        runBlocking { app.container.settings.setBdExtraUnitPrefixes("") }
    }

    @Test
    fun ce_balasanReadyDisambungkanKeLaporannya() {
        izinkanPembaca()
        runBlocking { app.container.settings.setBdAllGroups(true) }
        fun dari(pengirim: String, awal: String) = runBlocking { app.container.bd.loadBox() }.firstOrNull { it.sender == pengirim && it.text.startsWith(awal) }
        ActivityScenario.launch(MainActivity::class.java).use {
            tungguTag("nav_bd")
            menu("bd")
            tungguTag("daftar_laporan")
            kirimNotifikasi("balas", "Grup Balasan Uji", "Raka Uji", "LAPORAN KERUSAKAN UNIT\nNO UNIT <=> DT 981\nPROBLEM / KENDALA <=> radio tidak bisa melempar")
            compose.waitUntil(30_000) { dari("Raka Uji", "LAPORAN") != null }
            kirimNotifikasi("balas", "Grup Balasan Uji", "Wira Uji", "EX 982 BD hose arm bocor")
            compose.waitUntil(30_000) { dari("Wira Uji", "EX 982") != null }

            // Pelapornya sendiri membalas: langsung RFU, dan laporan yang dibalas tampil di kartunya.
            kirimNotifikasi("balas", "Grup Balasan Uji", "Raka Uji", "Ready per jam sekarang")
            compose.waitUntil(30_000) { dari("Raka Uji", "Ready")?.effectiveUnits?.singleOrNull()?.code == "DT-981" }
            tungguKabar("DT-981 RFU")
            gulir("daftar_laporan", "Membalas Raka Uji", sebagian = true)
            foto("39g-balasan-ready")
            bukaLembar("Ready per jam sekarang")
            tunggu("Laporan yang dibalas")
            tunggu("dikirim orang yang sama", sebagian = true)
            foto("39h-lembar-balasan")
            kembali()

            // Orang lain: aplikasi bertanya, dengan masalah tiap laporan supaya mudah dikenali.
            kirimNotifikasi("balas", "Grup Balasan Uji", "Joni Uji", "EX 983 BD swing berat")
            compose.waitUntil(30_000) { dari("Joni Uji", "EX 983") != null }
            kirimNotifikasi("balas", "Grup Balasan Uji", "Vino Uji", "Unit sudah ready per jam sekarang")
            compose.waitUntil(30_000) { dari("Vino Uji", "Unit sudah")?.asksUnit == true }
            tungguKabar("untuk unit yang mana?")
            gulir("daftar_laporan", "Ready: untuk unit yang mana?")
            tungguTag("unit_EX-982")
            foto("39i-tanya-balasan")
            compose.onNodeWithTag("unit_EX-982").performClick()
            compose.waitUntil(15_000) { dari("Vino Uji", "Unit sudah")?.let { it.readyToCopy && it.reply?.sender == "Wira Uji" } == true }
            assertTrue(dari("Vino Uji", "Unit sudah")!!.copyPreview.text.startsWith("EX-982 Unit sudah ready jam "))
            gulir("daftar_laporan", "Membalas Wira Uji", sebagian = true)
            foto("39j-balasan-dipilih")
        }
        app.container.alerts.cancel()
    }

    /** Laporan yang dibetulkan, dari obrolan maupun dari lembarnya, langsung dipelajari; balasan yang diajarkan langsung dipakai. */
    @Test
    fun cg_pembetulanLangsungDipelajari() {
        izinkanPembaca()
        val chat = app.container.chat
        fun tanya(kalimat: String): String = runBlocking {
            chat.ask(kalimat)
            chat.entries.value!!.last().reply!!.text
        }
        fun dari(pengirim: String, isi: String) = runBlocking { app.container.bd.loadBox() }.firstOrNull { it.sender == pengirim && isi in it.text }
        fun unit(pengirim: String, isi: String) = dari(pengirim, isi)?.effectiveUnits?.singleOrNull()?.code
        fun kirim(pengirim: String, teks: String) {
            kirimNotifikasi("edit", "Grup Edit Uji", pengirim, teks)
            compose.waitUntil(30_000) { dari(pengirim, teks) != null }
        }
        runBlocking { app.container.settings.setBdAllGroups(true) }
        try {
            // Unitnya dibetulkan sekali: laporan lama dan yang baru masuk dengan tulisan yang sama ikut benar, dan bisa dibatalkan.
            kirim("Nilo Uji", "DT 984 BD rem blong jam 08.10")
            kirim("Nilo Uji", "DT 984 menunggu kampas rem")
            assertEquals("DT-984", unit("Nilo Uji", "rem blong"))
            assertTrue(tanya("DT 984 BD seharusnya DT 985").let { it.startsWith("Unitnya DT-985. Diingat: \"DT 984\"") && "berarti DT-985." in it && "1 laporan lain ikut dibetulkan" in it })
            assertEquals(listOf("DT-985", "DT-985"), listOf(unit("Nilo Uji", "rem blong"), unit("Nilo Uji", "menunggu kampas")))
            kirim("Nilo Uji", "DT 984 RFU jam 10.05 ganti kampas rem")
            assertEquals("yang baru masuk langsung benar", "DT-985", unit("Nilo Uji", "RFU jam 10.05"))
            assertEquals("Penggantian unit dibatalkan.", tanya("batalkan yang tadi"))
            assertEquals("DT-984", unit("Nilo Uji", "rem blong"))

            // Jenis dan isian lewat obrolan; dibatalkan kembali seperti semula.
            kirim("Oka Uji", "DT 986 BD tidak bisa start di pit selatan")
            assertTrue(tanya("ubah DT 986 jadi Continue").startsWith("DT-986 sekarang Continue"))
            assertEquals(BdStatus.CONTINUE, dari("Oka Uji", "tidak bisa start")!!.sheets.single().status)
            tanya("batalkan yang tadi")
            assertTrue(dari("Oka Uji", "tidak bisa start")!!.sheets.single().status != BdStatus.CONTINUE)
            val lokasi = dari("Oka Uji", "tidak bisa start")!!.sheets.single().value(BdPart.LOKASI)
            assertTrue(tanya("lokasi DT 986 harusnya workshop timur").startsWith("Lokasi DT-986 sekarang workshop timur."))
            assertEquals("workshop timur", dari("Oka Uji", "tidak bisa start")!!.sheets.single().value(BdPart.LOKASI))
            tanya("batalkan yang tadi")
            assertEquals(lokasi, dari("Oka Uji", "tidak bisa start")!!.sheets.single().value(BdPart.LOKASI))

            // Isian yang dikutip dari pesannya dilatih beberapa detik kemudian, dan kabarnya sampai ke layar.
            val kabar = java.util.concurrent.CopyOnWriteArrayList<String>()
            val dengar = CoroutineScope(Dispatchers.Default)
            dengar.launch { app.container.assistant.news.collect { kabar += it } }
            kirim("Oka Uji", "DT 987 BD kopling slip udin jaya jam 09.15")
            runBlocking { app.container.bd.editField(dari("Oka Uji", "udin jaya")!!.id, null, BdPart.MEKANIK, "udin jaya") }
            // Kabar pertamanya bisa milik pembetulan yang sebelumnya; yang ditunggu pelajaran isian ini.
            fun terbaca() = runBlocking { app.container.bd.reader(System.currentTimeMillis())("DT 988 BD hose bocor udin jaya jam 09.40").second.singleOrNull()?.value(BdPart.MEKANIK) } == "udin jaya"
            compose.waitUntil(90_000) { kabar.any { it.startsWith("Pembetulan Anda sudah dipelajari.") } && terbaca() }
            dengar.cancel()
            kirim("Oka Uji", "DT 988 BD hose bocor udin jaya jam 09.40")
            assertEquals("udin jaya", dari("Oka Uji", "DT 988")!!.sheets.single().value(BdPart.MEKANIK))

            // Balasan yang diajarkan, dan nama pengguna.
            assertEquals("Siap, saya ingat. Kalau Anda tulis \"oke gas\", saya jawab \"siap komandan\".", tanya("kalau saya tulis oke gas jawab siap komandan"))
            assertEquals("siap komandan", tanya("oke gas"))
            tanya("nama saya Raka")
            assertEquals("Nama Anda Raka.", tanya("siapa nama saya"))
            assertTrue(tanya("balas pesan ini: \"pak DT 984 sudah ready?\"").contains("Izin info pak, DT 984 sudah RFU jam 10.05"))
            assertEquals("Sudah disalin, tinggal ditempel di WhatsApp.", tanya("Salin balasannya"))

            ActivityScenario.launch(MainActivity::class.java).use {
                tungguTag("nav_bd")
                menu("asisten")
                pilihMenuAsisten("Yang sudah dipelajari")
                gulir("pelajaran", "Balasan yang diajarkan", sebagian = true)
                foto("39k-balasan-diajarkan")
            }
        } finally {
            runBlocking {
                app.container.assistant.forgetReply("oke gas")
                app.container.assistant.forgetEverything()
                app.container.settings.setBdExtraUnitPrefixes("")
            }
            app.container.chat.clear()
            app.container.alerts.cancel()
        }
    }

    @Test
    fun cf_kirimKeBaseControl() {
        izinkanPembaca()
        runBlocking { app.container.settings.setBdAllGroups(true) }
        val server = KotakTiruan()
        fun ketik(tag: String, teks: String) = compose.onNodeWithTag(tag).performTextInput(teks)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                tungguTag("nav_lainnya")
                menu("lainnya")
                gulirTag("lainnya", "buka_kirim")
                compose.onNodeWithTag("buka_kirim").performClick()
                tungguTag("kirim_isi")
                foto("45-kirim-penjelasan")
                gulirTag("kirim", "kirim_masuk")
                ketik("kirim_alamat", server.alamat.removePrefix("http://"))
                ketik("kirim_id", "BC01")
                ketik("kirim_password", "bukan ini")
                compose.onNodeWithTag("kirim_sambung").assertIsNotEnabled()
                compose.onNodeWithTag("kirim_setuju").performSemanticsAction(SemanticsActions.OnClick)
                compose.onNodeWithTag("kirim_sambung").performSemanticsAction(SemanticsActions.OnClick)
                tungguTag("kirim_galat")
                foto("45b-kirim-password-salah")
                assertTrue("belum ada yang dikirim", server.permintaan.none { it.jalur != "/api/login" })

                // Akunnya benar, tetapi kotak masuknya belum dipasang di server.
                server.terpasang = false
                ketik("kirim_password", KotakTiruan.SANDI)
                compose.onNodeWithTag("kirim_sambung").performSemanticsAction(SemanticsActions.OnClick)
                tunggu("Server belum siap menerima")
                foto("45c-kirim-belum-siap")
                server.terpasang = true
                compose.onNodeWithTag("kirim_sekarang").performClick()
                tunggu("Tersambung")
                compose.waitUntil(15_000) { server.isi.isNotEmpty() }
                foto("45d-kirim-tersambung")
                kembali()

                // Laporan baru sampai sendiri; obrolan di grup yang sama tidak.
                kirimNotifikasi("kirim", "Grup Kirim Uji", "Raka Uji", "siap pak terima kasih")
                kirimNotifikasi("kirim", "Grup Kirim Uji", "Raka Uji", "DT 987 BD radiator bocor")
                compose.waitUntil(30_000) { "DT 987 BD radiator bocor" in server.teks() }
                tungguIsiKabar("Sudah terkirim ke Base Control")
                assertTrue("tombol Salin tidak perlu lagi", kabar()!!.actions.none { it.title.startsWith("Salin") })
                menu("bd")
                gulir("daftar_laporan", "Radiator bocor")
                tunggu("Terkirim ke Base Control", sebagian = true)
                foto("45e-laporan-terkirim")
                assertTrue(server.permintaan.none { "terima kasih" in it.isi })
                menu("beranda")
                tungguTag("kirim_lancar")
                tunggu("Tersambung ke website")
                foto("45e2-beranda-tersambung")

                // Sambungannya habis: berhenti, memberi tahu di Beranda, dan cukup menulis password lagi.
                server.token.clear()
                kirimNotifikasi("kirim", "Grup Kirim Uji", "Raka Uji", "EX 988 BD track kendor")
                menu("beranda")
                tungguTag("kirim_masalah")
                foto("45f-beranda-perlu-masuk")
                compose.onNodeWithTag("kirim_masalah").performClick()
                tungguTag("kirim_masuk")
                foto("45g-masuk-lagi")
                ketik("kirim_password", KotakTiruan.SANDI)
                compose.onNodeWithTag("kirim_sambung").performSemanticsAction(SemanticsActions.OnClick)
                compose.waitUntil(30_000) { "EX 988 BD track kendor" in server.teks() }
                tunggu("Tersambung")
                gulirTag("kirim", "kirim_putus")
                foto("45h-kirim-bawah")
                compose.onNodeWithTag("kirim_putus").performClick()
                tunggu("Putuskan dari Base Control?")
                // Tombol di dialognya, bukan tombol bernama sama di halaman di belakangnya.
                compose.onNode(hasText("Putuskan") and hasAnyAncestor(isDialog())).performClick()
                tungguTag("kirim_masuk")
                // Layarnya berganti seketika; servernya diberi tahu sesudah itu.
                compose.waitUntil(15_000) { server.token.isEmpty() }
            }
        } finally {
            runBlocking { app.container.sender.clear() }
            server.close()
        }
        app.container.alerts.cancel()
    }

    /** Menu Laporan: isi sheet untuk tanggal terbaru, dengan tab, saringan per kolom, dan pembaruan sendiri. */
    @Test
    fun cg_laporanSheet() {
        izinkanPembaca()
        val server = KotakTiruan()
        fun ketik(tag: String, teks: String) = compose.onNodeWithTag(tag).performTextInput(teks)
        fun ketuk(tag: String) {
            tungguTag(tag)
            compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        }
        val barisSheet = SemanticsMatcher("baris sheet") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("lembar_baris_") == true }
        /** Nomor baris yang tampil, urut dari atas. */
        fun baris() = compose.onAllNodes(barisSheet).fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }.map { it.config[SemanticsProperties.TestTag].substringAfterLast('_').toInt() }
        fun tungguBaris(vararg nomor: Int) = try {
            compose.waitUntil(20_000) { baris() == nomor.toList() }
        } catch (e: Throwable) {
            foto("gagal-baris-${nomor.joinToString("-")}")
            throw AssertionError("Yang tampil baris ${baris()}, seharusnya ${nomor.toList()}", e)
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                tungguTag("nav_laporan_sheet")
                menu("laporan_sheet")
                tungguTag("lembar_belum")
                tunggu("Sambungkan dulu ke website")
                foto("50-laporan-belum-tersambung")
                ketuk("lembar_masuk")
                gulirTag("kirim", "kirim_masuk")
                foto("50b-laporan-izin")
                ketik("kirim_alamat", server.alamat.removePrefix("http://"))
                ketik("kirim_id", "BC01")
                ketik("kirim_password", KotakTiruan.SANDI)
                compose.onNodeWithTag("kirim_setuju").performSemanticsAction(SemanticsActions.OnClick)
                ketuk("kirim_sambung")

                // Sesudah tersambung kembali ke Laporan, dan isinya langsung ada: urut seperti di sheet.
                tungguTag("lembar_kartu")
                tunggu("Minggu, 27/12/2026")
                compose.waitUntil(15_000) { baris().take(2) == listOf(14, 15) }
                tunggu("BD sejak 25/12/2026 20.00", sebagian = true)
                foto("51-laporan-kartu")
                gulirTag("lembar_kartu", "lembar_baris_18")
                foto("51b-laporan-kartu-bawah")
                ketuk("lembar_Tabel")
                tungguBaris(14, 15, 16, 17, 18, 20, 21)
                foto("52-laporan-tabel")
                // Digeser sampai kolom terakhir: UNIT tetap menempel di kiri, dan kolom yang sudah lewat tidak lagi disusun.
                compose.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag("lembar_kolom_shift"))).performSemanticsAction(SemanticsActions.ScrollBy) { it(20_000f, 0f) }
                tungguTag("lembar_kolom_man_power")
                tunggu("Andi Uji, Budi Uji")
                compose.onNodeWithTag("lembar_kolom_unit").assertExists()
                compose.onAllNodesWithTag("lembar_kolom_shift").assertCountEquals(0)
                foto("52a-laporan-tabel-kanan")
                compose.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag("lembar_kolom_man_power"))).performSemanticsAction(SemanticsActions.ScrollBy) { it(-20_000f, 0f) }
                tungguTag("lembar_kolom_shift")

                // Tab status, lalu kembali ke semua.
                ketuk("lembar_tab_BD")
                tungguBaris(14, 15)
                ketuk("lembar_tab_CONTINUE")
                tungguBaris(16, 20)
                ketuk("lembar_tab_RFU")
                tungguBaris(17, 18, 21)
                foto("52b-laporan-rfu")
                ketuk("lembar_tab_SEMUA")
                tungguBaris(14, 15, 16, 17, 18, 20, 21)

                // Saringan per kolom seperti filter di sheet: Workshop tidak ditampilkan.
                ketuk("lembar_saring")
                foto("53-saring-kolom")
                gulirTag("saring_kolom", "saring_kolom_posisi")
                ketuk("saring_kolom_posisi")
                tungguTag("saring_isi")
                foto("53b-saring-isi")
                ketuk("saring_nilai_Workshop")
                ketuk("saring_selesai")
                tungguBaris(15, 16, 17, 20)
                tunggu("4 dari 7 baris")
                foto("53c-laporan-tersaring")
                // Saringannya tetap ada sesudah pindah menu, dan jumlah di tabnya mengikuti.
                menu("beranda")
                tungguTag("jam_shift")
                menu("laporan_sheet")
                tungguBaris(15, 16, 17, 20)
                ketuk("lembar_hapus_saringan")
                tungguBaris(14, 15, 16, 17, 18, 20, 21)

                // Pencarian.
                ketuk("lembar_cari")
                tungguTag("lembar_kata")
                ketik("lembar_kata", "budi rem")
                tungguBaris(18)
                compose.onNodeWithContentDescription("Tutup pencarian").performClick()
                tungguBaris(14, 15, 16, 17, 18, 20, 21)

                // Isi lengkap satu baris.
                ketuk("lembar_baris_18")
                tungguTag("lembar_lengkap")
                tunggu("Replace \"brake lining\" Bleeding rem")
                foto("54-baris-lengkap")
                shell("input keyevent KEYCODE_BACK")
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("lembar_lengkap").fetchSemanticsNodes().isEmpty() }

                // Diketik di sheet: barisnya berubah dan bertambah sendiri.
                server.tulis(16, "bd_stop" to "11:20", "status" to "RFU")
                server.tulis(22, "unit" to "DT-915", "bd_start" to "10:00", "status" to "CONTINUE", "posisi" to "CE 5", "problem" to "Lampu mati")
                tungguBaris(14, 15, 16, 17, 18, 20, 21, 22)
                foto("55-laporan-baris-baru")
                ketuk("lembar_tab_RFU")
                tungguBaris(16, 17, 18, 21)
                ketuk("lembar_tab_SEMUA")

                // Tanggal baru dibuat di sheet: yang tampil hanya baris bertanggal itu, walaupun BD DATE-nya lama.
                server.tulis(23, "tanggal" to "28/12/2026", "bd_date" to "25/12/2026", "hours" to "20:00", "unit" to "DT-902", "bd_start" to "7:00", "bd_stop" to "7:00", "total" to "24,0", "status" to "BD", "problem" to "Oli bocor")
                tunggu("Tanggal baru di sheet: 28/12/2026")
                tunggu("Senin, 28/12/2026")
                tungguBaris(23)
                foto("56-tanggal-baru")

                // Tanggal sebelumnya tetap bisa dilihat.
                ketuk("lembar_tanggal")
                ketuk("lembar_tanggal_27/12/2026")
                tungguBaris(14, 15, 16, 17, 18, 20, 21, 22)
                foto("57-tanggal-lama")
                ketuk("lembar_terbaru")
                tungguBaris(23)

                // Sinyal putus: isi terakhirnya tetap tampil dan ditulis jamnya.
                server.paksa = { 500 to "{}" }
                tungguTag("lembar_kabar")
                tungguBaris(23)
                foto("58-laporan-tanpa-sinyal")
                server.paksa = null
                compose.waitUntil(20_000) { compose.onAllNodesWithTag("lembar_kabar").fetchSemanticsNodes().isEmpty() }

                // Pesan dan Cek sheet tidak hilang: keduanya paling atas di Lainnya, dan Pesan satu ketukan dari Beranda.
                menu("lainnya")
                ketuk("buka_sheet")
                tungguTag("cek_sheet")
                kembali()
                ketuk("buka_pesan")
                tunggu("Andi Uji")
                foto("59-pesan")
                kembali()
                menu("beranda")
                ketuk("beranda_pesan")
                tunggu("Andi Uji")
                kembali()
                tungguTag("jam_shift")
            }
        } finally {
            runBlocking {
                app.container.book.clear()
                app.container.sheet.clear()
                app.container.sender.clear()
                app.container.knowledge.remove()
            }
            server.close()
        }
    }

    /** Dengan website versi sebelumnya, yang hanya punya Cek sheet. */
    @Test
    fun ch_cekSheet() {
        izinkanPembaca()
        val server = KotakTiruan()
        fun ketik(tag: String, teks: String) = compose.onNodeWithTag(tag).performTextInput(teks)
        fun ketuk(tag: String) = compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        fun hilang(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
        fun papan(): String {
            var isi = ""
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                isi = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            }
            return isi
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                tungguTag("nav_lainnya")
                menu("lainnya")
                gulirTag("lainnya", "buka_sheet")
                compose.onNodeWithTag("buka_sheet").performClick()
                tungguTag("sheet_belum")
                tunggu("Sambungkan dulu ke website")
                foto("46-sheet-belum-tersambung")

                // Sambungan dari versi lama: cukup masuk sekali lagi, dan izinnya dijelaskan dulu.
                server.adaSheet = false
                assertEquals(null, runBlocking { app.container.sender.connect(server.alamat, "BC01", KotakTiruan.SANDI) })
                runBlocking { app.container.send.link.value!!.let { l -> app.container.send.update(l) { it.copy(sheetAsked = false) } } }
                server.adaSheet = true
                tunggu("Masuk sekali lagi")
                ketuk("sheet_masuk")
                gulirTag("kirim", "kirim_untuk_sheet")
                foto("46b-sheet-izin")
                ketik("kirim_password", KotakTiruan.SANDI)
                ketuk("kirim_sambung")
                compose.waitUntil(15_000) { app.container.send.link.value?.sheet == true }
                // Sesudah boleh, halamannya langsung terbuka dengan hasilnya. Website ini belum punya Pantauan: hasilnya tetap tampil, dan sebabnya ditulis.
                tungguTag("bagian_WORK")
                tunggu("Sheet terbaca", sebagian = true)
                tungguTag("sheet_website_lama")
                foto("46c-sheet-hasil")
                gulirTag("cek_sheet", "temuan_salah_DT-903")
                compose.onAllNodesWithTag("grup_DT-903").assertCountEquals(0)
                // Baris disalin: 21 sel mulai kolom UNIT, sel rumus kosong, dan sel tujuannya tertulis.
                gulirTag("cek_sheet", "salin_DT-910")
                foto("46d-sheet-belum-diinput")
                ketuk("salin_DT-910")
                tunggu("DT-910 disalin. Tempel di sel D14.")
                val sel = papan().split('\t')
                assertEquals(21, sel.size)
                assertEquals("DT-910" to "KM 24", sel[0] to sel[11])
                for (i in listOf(6, 7, 9, 10, 15, 16, 17, 18, 19)) assertEquals("kolom rumus ke-$i", "", sel[i])
                foto("46e-sheet-disalin")

                // Dijawab lalu diurungkan.
                gulirTag("cek_sheet", "jenis_salah_")
                ketuk("jenis_salah_")
                hilang("temuan_ready_DT-908")
                gulirTag("cek_sheet", "jawab_DT-903_FOLLOW")
                ketuk("jawab_DT-903_FOLLOW")
                tunggu("DT-903 mengikuti sheet", sebagian = true)
                compose.waitUntil(15_000) { server.temuan.values.none { it["k"] == "salah" } }
                // Jenis yang disaring sudah habis: yang lain tampil lagi, bukan halaman kosong.
                gulirTag("cek_sheet", "jawab_DT-904_DISMISS")
                ketuk("jawab_DT-904_DISMISS")
                tunggu("DT-904 tidak ditampilkan lagi.")
                compose.onNodeWithText("Urungkan").performClick()
                gulirTag("cek_sheet", "jawab_DT-904_DISMISS")

                // Komponen lain dipilih dari daftar resmi. Yang komponennya sudah terisi menyimpannya di Rincian.
                gulirTag("cek_sheet", "rinci_DT-911")
                ketuk("rinci_DT-911")
                gulirTag("cek_sheet", "komponen_DT-911_lain")
                ketuk("komponen_DT-911_lain")
                tungguTag("daftar_komponen")
                foto("46f-sheet-komponen")
                compose.onAllNodes(hasText("ENGINE") and hasClickAction()).onFirst().performClick()
                compose.waitUntil(15_000) { server.permintaan.any { it.jalur.endsWith("/pilih") && "ENGINE" in it.isi } }

                // Pengaturan link dan tab.
                ketuk("sheet_atur")
                tungguTag("atur_link")
                foto("46g-sheet-pengaturan")
                ketuk("atur_tetap")
                tungguTag("atur_pilih_tab")
                ketuk("atur_pilih_tab")
                tungguTag("tab_DESEMBER")
                ketuk("tab_DESEMBER")
                gulirTag("atur_sheet", "atur_simpan")
                ketuk("atur_simpan")
                tunggu("Tersimpan. Berlaku juga di website.")
                compose.waitUntil(15_000) { server.permintaan.any { it.jalur.endsWith("/atur") && "tetap" in it.isi } }
                gulirTag("atur_sheet", "atur_pelajari")
                compose.waitUntil(20_000) { runBlocking { app.container.knowledge.sheetLog() }.rows.size == 10 }
                tunggu("10 baris", sebagian = true)
                foto("46h-sheet-belajar")
                kembali()
                kembali()

                menu("beranda")
                gulirTag("beranda", "beranda_sheet")
                foto("46i-beranda-sheet")
                menu("asisten")
                tanya("DT 910 sudah diinput belum?", "DT-910 di sheet: belum diinput")
                foto("46j-asisten-sheet")
            }
        } finally {
            runBlocking {
                app.container.sheet.clear()
                app.container.book.clear()
                app.container.sender.clear()
                app.container.knowledge.remove()
            }
            server.close()
        }
    }

    /** Pantauan: chat asli di tiap temuan, grupnya terbuka langsung di WhatsApp, Temuan awal sampai diputuskan, dan Cek laporan yang tahu barisnya. */
    @Test
    fun chb_pantauan() {
        izinkanPembaca()
        runBlocking { app.container.settings.setBdAllGroups(true) }
        val server = KotakTiruan().apply { adaPantau = true }
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun ketik(tag: String, teks: String) = compose.onNodeWithTag(tag).performTextInput(teks)
        // Satu unit bisa punya beberapa temuan, jadi yang diketuk yang teratas.
        fun ketuk(tag: String) {
            tungguTag(tag)
            compose.onAllNodesWithTag(tag).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        }
        fun hilang(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
        // Selama aplikasi lain yang tampil, layar aplikasi ini tidak boleh ditanya: yang ditunggu catatan dari aplikasi chat ujinya.
        fun tungguTerbuka(judul: String) {
            val batas = System.currentTimeMillis() + 15_000
            while ("BUKA|$judul" !in shell("logcat -d -s UJI")) {
                assertTrue("\"$judul\" tidak terbuka di aplikasi chatnya", System.currentTimeMillis() < batas)
                Thread.sleep(250)
            }
        }
        fun kembaliDariWhatsApp() {
            Thread.sleep(800)
            ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            tungguTag("cek_sheet")
        }
        try {
            assertEquals(null, runBlocking { app.container.sender.connect(server.alamat, "BC01", KotakTiruan.SANDI) })
            // Grup yang dikutip di temuannya juga masuk lewat notifikasi di HP ini, jadi jalan ke sana sudah dikenal.
            kirimNotifikasi("raja", "Raja Hauling Uji", "Sari Uji", "DT 908 sudah ready pak")
            compose.waitUntil(30_000) { runBlocking { app.container.archive.liveGroup("Raja Hauling Uji") } != null }
            compose.waitUntil(30_000) { "DT 908 sudah ready pak" in server.teks() }
            server.diBaris["DT-908"] = 8
            ActivityScenario.launch(MainActivity::class.java).use {
                tungguTag("nav_lainnya")
                menu("lainnya")
                gulirTag("lainnya", "buka_sheet")
                compose.onNodeWithTag("buka_sheet").performClick()
                tungguTag("bagian_WORK")
                tunggu("Sheet terbaca", sebagian = true)
                foto("48-pantauan")

                // Chat aslinya langsung di kartunya: grup mana dan siapa yang menulis. Alasannya di rinciannya.
                ketuk("jenis_ready_")
                gulirTag("cek_sheet", "pesan_DT-908")
                tunggu("DT 908 sudah ready pak")
                tunggu("Raja Hauling Uji")
                tunggu("Sari Uji · ", sebagian = true)
                foto("48b-pantauan-chat-asli")
                gulirTag("cek_sheet", "rinci_DT-908")
                ketuk("rinci_DT-908")
                gulir("cek_sheet", "laporan mekaniknya belum ada", sebagian = true)
                foto("48c-pantauan-alasan")

                // "Buka grup" membuka grup itu di aplikasi chatnya, bukan hanya aplikasinya.
                shell("logcat -c")
                gulirTag("cek_sheet", "grup_DT-908")
                ketuk("grup_DT-908")
                tungguTerbuka("Raja Hauling Uji")
                foto("48d-grup-terbuka")
                kembaliDariWhatsApp()

                // Grup yang belum pernah masuk ke HP ini: WhatsApp-nya terbuka, dan nama grupnya tinggal ditempel di kolom cari.
                gulirTag("cek_sheet", "jenis_ready_")
                ketuk("jenis_ready_")
                gulirTag("cek_sheet", "temuan_salah_DT-903")
                gulirTag("cek_sheet", "rinci_DT-903")
                ketuk("rinci_DT-903")
                gulirTag("cek_sheet", "grup_DT-903")
                ketuk("grup_DT-903")
                tungguTerbuka("daftar")
                kembaliDariWhatsApp()
                var papan = ""
                InstrumentationRegistry.getInstrumentation().runOnMainSync { papan = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }
                assertEquals("Grup Workshop Uji", papan)

                // Pendingan semalam: kejadian pertama dan kabar terakhirnya, serta semua chatnya dari dua grup.
                ketuk("bagian_DECIDE")
                gulirTag("cek_sheet", "temuan_lanjut_DT-901")
                foto("48e-pantauan-pendingan")
                gulirTag("cek_sheet", "rinci_DT-901")
                ketuk("rinci_DT-901")
                gulirTag("cek_sheet", "chat_DT-901")
                ketuk("chat_DT-901")
                tungguTag("daftar_chat")
                tunggu("DT 901 tidak bisa start di KM 24")
                compose.onAllNodesWithText("DT 901 aki tidak mau mengisi, unit sudah di workshop").onFirst().assertExists()
                foto("48f-semua-chat")
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                hilang("daftar_chat")
                gulirTag("cek_sheet", "jawab_DT-901_YES")
                ketuk("jawab_DT-901_YES")
                tunggu("DT-901 dianggap kejadian yang sama.")

                // Belum bisa diinput: disimpan sebagai Temuan awal, lalu diurungkan.
                ketuk("bagian_WORK")
                gulirTag("cek_sheet", "tunda_DT-910")
                ketuk("tunda_DT-910")
                tungguTag("form_awal")
                ketuk("tunggu_GL")
                ketik("awal_tanya", "Dodi Uji")
                ketuk("ingat_120")
                foto("48g-temuan-awal-form")
                ketuk("awal_simpan")
                tunggu("DT-910 disimpan di Temuan awal.")
                compose.waitUntil(15_000) { server.awal.values.any { it["unit"] == "DT-910" && it["status"] == "GL" && it["ditanya"] == "Dodi Uji" && it["ingat"] == 120.0 } }
                compose.onNodeWithText("Urungkan").performClick()
                compose.waitUntil(15_000) { server.awal.values.none { it["unit"] == "DT-910" } && server.temuan.values.any { it["unit"] == "DT-910" } }

                // Dikonfirmasi BD; unitnya masih punya BD yang sejalan, jadi ditanyakan dulu.
                ketuk("bagian_DECIDE")
                gulirTag("cek_sheet", "awal_DT-913")
                tunggu("Menunggu info mekanik")
                foto("48h-temuan-awal")
                server.kembar = "WA-20261227-HP-90"
                gulirTag("cek_sheet", "putus_DT-913_BD")
                ketuk("putus_DT-913_BD")
                tungguTag("awal_jam")
                foto("48i-jam-bd")
                ketuk("awal_jadi_bd")
                tunggu("Kejadian yang sama?")
                foto("48j-kejadian-sama")
                ketuk("sama_gabung")
                compose.waitUntil(15_000) { server.awal.values.none { it["unit"] == "DT-913" } }
                assertTrue(server.permintaan.any { it.jalur == "/api/bc/temuan" && "\"ADA\"" in it.isi && "HP-90" in it.isi })
                tunggu("Sama dengan laporan", sebagian = true)

                // Kabar lewat radio.
                gulirTag("cek_sheet", "sheet_tulis")
                ketuk("sheet_tulis")
                tungguTag("tulis_awal")
                ketik("tulis_unit", "dt 920")
                ketik("tulis_masalah", "Asap hitam dari knalpot")
                foto("48k-tulis-temuan-awal")
                ketuk("tulis_simpan")
                hilang("tulis_awal")
                compose.waitUntil(15_000) { server.awal.values.any { it["unit"] == "DT-920" && it["problem"] == "Asap hitam dari knalpot" } }
                gulirTag("cek_sheet", "awal_DT-920")
                kembali()

                // Laporannya di Cek laporan menulis sudah ada di baris berapa, dan membuka Pantauan untuk unit itu saja.
                val id = laporan("DT 908 sudah ready")!!.id
                menu("bd")
                gulirTag("daftar_laporan", "laporan_$id")
                tunggu("Di sheet baris 8")
                foto("48l-cek-laporan-baris")
                compose.onNodeWithTag("laporan_$id").performSemanticsAction(SemanticsActions.OnClick)
                tungguTag("lembar")
                gulirTag("lembar", "lembar_pantauan")
                foto("48m-lembar-pantauan")
                shell("logcat -c")
                gulirTag("lembar", "lembar_grup")
                ketuk("lembar_grup")
                tungguTerbuka("Raja Hauling Uji")
                Thread.sleep(800)
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                tungguTag("lembar")
                gulirTag("lembar", "pantau_DT-908")
                ketuk("pantau_DT-908")
                tungguTag("saring_unit")
                gulirTag("cek_sheet", "temuan_ready_DT-908")
                compose.onAllNodesWithTag("temuan_salah_DT-903").assertCountEquals(0)
                foto("48n-pantauan-satu-unit")
                kembali()
                tungguTag("lembar")
                kembali()

                // Asisten menghubungkan chat, laporan, dan baris sheet dalam satu jawaban.
                menu("asisten")
                tanya("DT 908 di sheet sudah ready belum?", "Sari Uji di Raja Hauling Uji jam")
                foto("48o-asisten-tiga-sumber")
                ketukTeks("Buka Cek laporan DT-908")
                tungguTag("saring_unit")
                kembali()
            }

            // Ringkasan sebelum ganti shift: di layar kunci hanya jumlahnya.
            val cek = runBlocking { app.container.sheet.latest(fresh = true) }!!
            com.messagevault.app.service.WatchNotice.shift(app, com.messagevault.app.core.sheet.WatchText.shift(cek)!!)
            fun ringkasan() = app.getSystemService(NotificationManager::class.java).activeNotifications.map { it.notification }.firstOrNull { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.startsWith("Sebelum ganti shift") == true }
            compose.waitUntil(10_000) { ringkasan() != null }
            val n = ringkasan()!!
            assertTrue(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().let { "salah Ready: DT-903" in it && "temuan awal menunggu info" in it })
            assertTrue(n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString().let { "perlu dibereskan" in it && "DT-" !in it })
        } finally {
            com.messagevault.app.service.WatchNotice.cancel(app)
            runBlocking {
                app.container.sheet.clear()
                app.container.sender.clear()
                app.container.knowledge.remove()
            }
            server.close()
            app.container.alerts.cancel()
        }
    }

    /** Pesan lama di grup yang sudah dikenal, seperti chat yang diekspor lalu dimasukkan. */
    private fun masukkanLama(grup: String, vararg pesan: Triple<Long, String, String>) = runBlocking {
        val zona = ZoneId.systemDefault()
        val jam = DateTimeFormatter.ofPattern("dd/MM/yy HH.mm").withZone(zona)
        val ekspor = pesan.sortedBy { it.first }.joinToString("\n") { (w, nama, teks) -> "${jam.format(Instant.ofEpochMilli(w))} - $nama: $teks" }
        app.container.archive.importChat(
            ArchiveRepository.ImportRequest(
                parsed = WhatsAppExportParser.parse(ekspor, "Chat WhatsApp dengan $grup.txt", DateOrder.DAY_FIRST, zona), conversationTitle = grup, targetConversationId = app.container.archive.liveGroup(grup)!!.id, selfName = null,
                includeSystemMessages = false, isGroup = true, fileName = "ekspor.txt", fileFormat = ImportSources.EXPORT_TXT, fileFingerprint = "uji-$grup"
            ),
            System.currentTimeMillis()
        ) { _, _ -> }
    }

    /**
     * Website 30 Desember: yang dikerjakan hanya tanggal terbaru di sheet dan kemarinnya, tiap RFU dengan pesan aslinya langsung di arsip HP, isi UPDATE
     * UNIT sebelum dikirim, pesan yang belum pasti dijawab dari HP, pencarian, dan Cek laporan yang hanya berisi yang belum beres.
     */
    @Test
    fun chc_pantauanPerTanggal() {
        izinkanPembaca()
        runBlocking { app.container.settings.setBdAllGroups(true) }
        val server = KotakTiruan().apply { adaPerTanggal = true }
        fun ketuk(tag: String) {
            tungguTag(tag)
            compose.onAllNodesWithTag(tag).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        }
        fun hilang(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
        /** Pesannya terbuka di arsip HP ini, tepat di pesan yang diketuk; lalu kembali ke tempat semula. */
        fun bukaPesan(tag: String, isi: String, gambar: String) {
            gulirTag("cek_sheet", tag)
            ketuk(tag)
            tungguTag("pesan_dituju")
            compose.onAllNodes(hasTestTag("pesan_dituju") and hasAnyDescendant(hasText(isi, substring = true)), useUnmergedTree = true).onFirst().assertExists()
            foto(gambar)
            kembali()
            tungguTag("cek_sheet")
        }
        try {
            assertEquals(null, runBlocking { app.container.sender.connect(server.alamat, "BC01", KotakTiruan.SANDI) })
            kirimNotifikasi("raja", "Raja Hauling Uji", "Sari Uji", "DT 921 BD rem blong di KM 9")
            compose.waitUntil(30_000) { runBlocking { app.container.archive.liveGroup("Raja Hauling Uji") } != null }
            compose.waitUntil(30_000) { "DT 921 BD rem blong di KM 9" in server.teks() }
            kirimNotifikasi("raja", "Raja Hauling Uji", "Bayu Uji", "DT 922 BD lampu mati di KM 9")
            compose.waitUntil(30_000) { "DT 922 BD lampu mati di KM 9" in server.teks() }
            server.belumDiinput("DT-921")
            server.diBaris["DT-922"] = 21
            // Pesan yang dikutip website, dan satu yang terbaca sebagai obrolan sehingga tidak pernah dikirim: hanya ada di arsip HP ini.
            masukkanLama(
                "Raja Hauling Uji", Triple(1_798_339_200_000L, "Sari Uji", "DT 908 sudah ready pak"), Triple(1_798_333_800_000L, "Sari Uji", "DT 919 ready"),
                Triple(ReadyTalk.at("27/12/2026", "9:45", ZoneId.systemDefault())!!, "Bayu Uji", "918 sudah jalan ya pak")
            )
            ActivityScenario.launch(MainActivity::class.java).use {
                tungguTag("nav_lainnya")
                menu("lainnya")
                gulirTag("lainnya", "buka_sheet")
                compose.onNodeWithTag("buka_sheet").performClick()

                // Kerjakan: per tanggal, terbaru dulu, dan yang sudah beres ditulis beres.
                tungguTag("tanggal_27/12")
                tunggu("terbaru di Base Control")
                foto("49-kerjakan")
                gulirTag("cek_sheet", "temuan_ganda_DT-918")
                foto("49b-bd-dobel")
                gulirTag("cek_sheet", "temuan_isi_DT-907")
                gulirTag("cek_sheet", "rinci_DT-907")
                ketuk("rinci_DT-907")
                gulirTag("cek_sheet", "baris_DT-907")
                tunggu("Baut Torque Rod Kiri Longgar", sebagian = true)
                foto("49c-salah-ketik")
                gulir("cek_sheet", "tidak punya ban", sebagian = true)
                foto("49d-ban-di-excavator")
                gulirTag("cek_sheet", "beres_26/12")
                gulirTag("cek_sheet", "jawab_DT-906_OPERATING")
                foto("49e-standby")
                gulirTag("cek_sheet", "lipat_ejaan")
                ketuk("lipat_ejaan")
                gulirTag("cek_sheet", "temuan_ejaan_DT-909")

                // RFU: siapa yang bilang Ready, jam berapa, di grup mana, dan pesannya terbuka di arsip HP ini.
                ketuk("bagian_READY")
                gulirTag("cek_sheet", "rfu_ringkas")
                gulirTag("cek_sheet", "siap_DT-908")
                foto("50-rfu")
                bukaPesan("siap_pesan_DT-908", "DT 908 sudah ready pak", "50b-pesan-aslinya")
                gulirTag("cek_sheet", "rfu_DT-919")
                tunggu("Di grup", sebagian = true)
                foto("50c-rfu-jam-berbeda")
                bukaPesan("rfu_pesan_DT-919", "DT 919 ready", "50d-pesan-aslinya")
                gulirTag("cek_sheet", "rfu_benar_DT-919")
                ketuk("rfu_benar_DT-919")
                tunggu("DT-919 dipastikan Ready.")
                gulirTag("cek_sheet", "rfu_urung_DT-919")
                assertEquals(listOf(1), server.yakin.values.toList())
                // Obrolan "918 sudah jalan ya pak" ditemukan di arsip HP, walau tidak ada di website.
                bukaPesan("rfu_arsip_DT-918", "918 sudah jalan ya pak", "50e-pesan-di-arsip")
                gulirTag("cek_sheet", "rfu_DT-918")
                foto("50f-rfu-arsip")
                // Ternyata cuma obrolan: keluar dari daftar, dan bisa dimasukkan lagi dari Semua.
                gulirTag("cek_sheet", "siap_bukan_DT-908")
                ketuk("siap_bukan_DT-908")
                tunggu("Dinyatakan bukan laporan.", sebagian = true)
                hilang("siap_DT-908")

                // UPDATE UNIT: yang akan terbaca BD, yang keliru, dan daftarnya bisa disalin.
                ketuk("bagian_UPDATE")
                gulirTag("cek_sheet", "uu_keliru_DT-918")
                foto("51-update-unit")
                gulirTag("cek_sheet", "uu_salin")
                ketuk("uu_salin")
                var papan = ""
                InstrumentationRegistry.getInstrumentation().runOnMainSync { papan = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }
                assertTrue(papan, "DT-918" in papan && "EX-914" in papan)
                gulirTag("cek_sheet", "uu_keliru_DT-918")
                ketuk("uu_keliru_DT-918")
                tungguTag("saring_unit")
                gulirTag("cek_sheet", "temuan_ganda_DT-918")
                ketuk("saring_unit")

                // Putuskan: "EX 914 ban bocor" dijawab DT-914 dari HP.
                ketuk("bagian_DECIDE")
                gulirTag("cek_sheet", "tanya_EX-914")
                foto("52-putuskan")
                gulirTag("cek_sheet", "tanya_EX-914_0")
                ketuk("tanya_EX-914_0")
                compose.waitUntil(15_000) { server.permintaan.any { it.jalur == "/api/bc/kotak/jawab" && "DT-914" in it.isi } }
                hilang("tanya_EX-914")

                // Semua: laporan satu tanggal, yang dinyatakan bukan laporan, dan temuan dari tanggal lama.
                ketuk("bagian_ALL")
                gulirTag("cek_sheet", "lap_DT-919")
                foto("53-semua")
                gulirTag("cek_sheet", "lipat_bukan")
                ketuk("lipat_bukan")
                gulirTag("cek_sheet", "masukkan_lagi")
                ketuk("masukkan_lagi")
                tunggu("Dimasukkan lagi sebagai laporan.")
                gulirTag("cek_sheet", "lipat_lama")
                ketuk("lipat_lama")
                gulirTag("cek_sheet", "temuan_gantung_DT-920")

                // Cari: riwayat satu unit dari sheet dan chat sekaligus.
                ketuk("sheet_cari")
                tungguTag("cari_pantauan")
                compose.onNodeWithTag("cari_pantauan").performTextInput("902")
                tungguTag("cari_sheet")
                tungguTag("cari_chat")
                tunggu("DT-902:", sebagian = true)
                foto("54-cari")
                compose.onNodeWithContentDescription("Tutup pencarian").performClick()
                hilang("cari_pantauan")
                kembali()

                // Cek laporan: yang sudah ada di sheet pindah sendiri, jadi tidak perlu diperiksa lagi.
                val belum = laporan("DT 921 BD rem blong")!!.id
                val sudah = laporan("DT 922 BD lampu mati")!!.id
                menu("bd")
                tungguTag("bagian_OPEN")
                gulirTag("daftar_laporan", "laporan_$belum")
                tunggu("Belum ada di sheet")
                foto("55-cek-laporan-belum-beres")
                compose.onAllNodesWithTag("laporan_$sudah").assertCountEquals(0)
                ketuk("bagian_DONE")
                gulirTag("daftar_laporan", "laporan_$sudah")
                tunggu("Di sheet baris 21")
                compose.onAllNodesWithTag("laporan_$belum").assertCountEquals(0)
                foto("55b-cek-laporan-sudah-beres")
                // Bereskan: baris siap tempelnya ada di Pantauan unit itu.
                ketuk("bagian_OPEN")
                gulirTag("daftar_laporan", "bereskan_$belum")
                ketuk("bereskan_$belum")
                tungguTag("saring_unit")
                gulirTag("cek_sheet", "salin_DT-921")
                foto("55c-bereskan")
                kembali()
                tungguTag("daftar_laporan")
                // Barisnya sudah diinput di sheet: laporannya keluar sendiri dari Belum beres.
                server.bereskan("belum|WA-UJI-DT-921|BD")
                server.diBaris["DT-921"] = 22
                runBlocking { app.container.sheet.refresh() }
                hilang("laporan_$belum")
                ketuk("bagian_DONE")
                gulirTag("daftar_laporan", "laporan_$belum")
                tunggu("Di sheet baris 22")
            }
        } finally {
            runBlocking {
                app.container.sheet.clear()
                app.container.sender.clear()
                app.container.knowledge.remove()
            }
            server.close()
            app.container.alerts.cancel()
        }
    }

    /**
     * "buatkan satu menu untuk cek seluruh laporan unit … biar cepat mengetahui kalau unit itu sudah ready atau belum, dan disesuaikan juga laporan di
     * sheet base control": Cek laporan berisi keadaan semua unit dengan patokan sheet, dan Beranda serta asisten memakai angka yang sama.
     */
    @Test
    fun chd_semuaUnit() {
        izinkanPembaca()
        runBlocking { app.container.settings.setBdAllGroups(true) }
        val server = KotakTiruan().apply { adaUnit = true }
        fun ketuk(tag: String) {
            tungguTag(tag)
            compose.onAllNodesWithTag(tag).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        }
        fun hilang(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
        /** Tulisan itu ada di dalam yang bertanda [tag]. */
        fun berisi(tag: String, isi: String) {
            try {
                compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag(tag) and (hasText(isi, substring = true) or hasAnyDescendant(hasText(isi, substring = true))), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            } catch (e: Throwable) {
                foto("gagal-$tag")
                throw AssertionError("$tag tidak berisi \"$isi\"", e)
            }
        }
        fun papan(): String {
            var isi = ""
            InstrumentationRegistry.getInstrumentation().runOnMainSync { isi = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }
            return isi
        }
        fun segarkan() = runBlocking { app.container.sheet.refresh() }
        try {
            assertEquals(null, runBlocking { app.container.sender.connect(server.alamat, "BC01", KotakTiruan.SANDI) })
            // Grup menulis BD, sedangkan barisnya di sheet sudah RFU.
            server.diBaris["DT-922"] = 11
            server.diSheet["DT-922"] = "RFU" to 1_798_333_200_000L
            kirimNotifikasi("raja", "Raja Hauling Uji", "Sari Uji", "DT 922 BD lampu mati di KM 9")
            compose.waitUntil(30_000) { runBlocking { app.container.archive.liveGroup("Raja Hauling Uji") } != null }
            compose.waitUntil(30_000) { "DT 922 BD lampu mati di KM 9" in server.teks() }
            segarkan()
            ActivityScenario.launch(MainActivity::class.java).use {
                // Beranda: angkanya sama dengan Cek laporan, dan yang harus dikerjakan paling atas.
                gulirTag("beranda", "beranda_angka")
                berisi("unit_saring_belum", "2")
                berisi("unit_saring_bd", "4")
                berisi("unit_saring_cont", "5")
                berisi("unit_saring_rfu", "4")
                compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("9 unit belum RFU", substring = true).fetchSemanticsNodes().isNotEmpty() }
                foto("60-beranda-angka-unit")
                gulirTag("beranda", "belum_rfu_DT-920")
                compose.onAllNodesWithTag("belum_rfu_DT-922").assertCountEquals(0)
                foto("60b-beranda-belum-rfu")
                // Pesan BD yang barisnya sudah RFU: daftar laporan terbaru menulis keadaan di sheet, bukan status pesannya.
                val sudah = laporan("DT 922 BD lampu mati")!!.id
                gulirTag("beranda", "terbaru_$sudah")
                berisi("terbaru_$sudah", "READY 9.00 di sheet, baris 11")
                foto("60e-laporan-terbaru")
                gulirTag("beranda", "unit_saring_belum")
                ketuk("unit_saring_belum")

                // Langsung yang belum diinput: DT-920 sudah READY di sheet, lalu BD lagi dengan masalah lain.
                tungguTag("cek_sheet")
                gulirTag("cek_sheet", "unit_DT-920")
                berisi("unit_DT-920", "belum diinput")
                berisi("unit_DT-920", "Tyre Pos 5 Leak")
                berisi("unit_sebelum_DT-920", "Low power, 7.00–9.00, READY di baris 9")
                compose.onAllNodesWithTag("unit_DT-922").assertCountEquals(0)
                foto("60c-belum-diinput")
                gulirTag("cek_sheet", "unit_salin_DT-920")
                ketuk("unit_salin_DT-920")
                compose.waitUntil(10_000) { papan().startsWith("DT-920\t") && "Tyre Pos 5 Leak" in papan() }
                berisi("unit_sel_DT-920", "Disalin")
                foto("60d-disalin")

                // Semua unit: yang harus dikerjakan, lalu CONTINUE, BD, BD lama, dan READY.
                gulirTag("cek_sheet", "unit_semua")
                ketuk("unit_semua")
                gulirTag("cek_sheet", "unit_angka_tiap_keadaan")
                foto("61-semua-unit")
                gulirTag("cek_sheet", "unit_DT-921")
                berisi("unit_DT-921", "CONTINUE")
                berisi("unit_kenapa_DT-921", "di sheet belum RFU")
                gulirTag("cek_sheet", "unit_DT-931")
                berisi("unit_DT-931", "STANDBY")
                berisi("unit_kenapa_DT-931", "Anda yang memutuskan")
                foto("61b-tinggal-dirfukan-dan-standby")
                gulirTag("cek_sheet", "unit_DT-924")
                gulirTag("cek_sheet", "unit_lama")
                compose.onAllNodesWithTag("unit_DT-923").assertCountEquals(0)
                ketuk("unit_lama")
                gulirTag("cek_sheet", "unit_DT-923")
                berisi("unit_DT-923", "BD sejak 21/12 11.00")
                gulirTag("cek_sheet", "unit_DT-922")
                berisi("unit_DT-922", "READY")
                berisi("unit_baris_DT-922", "Ready 9.00, BD 8.00")
                foto("61c-bd-lama-dan-ready")

                // Mencari satu unit: jawabannya langsung selagi diketik.
                gulirTag("cek_sheet", "unit_cari")
                ketuk("unit_cari")
                tungguTag("cari_pantauan")
                compose.onNodeWithTag("cari_pantauan").performTextInput("922")
                tungguTag("unit_DT-922")
                berisi("unit_DT-922", "READY")
                foto("62-cari-unit")
                compose.onNodeWithTag("cari_pantauan").performTextReplacement("935")
                tungguTag("unit_tidak_ada")
                berisi("unit_tidak_ada", "tidak tercatat BD")
                foto("62b-unit-tidak-bd")
                compose.onNodeWithContentDescription("Tutup pencarian").performClick()
                hilang("cari_pantauan")

                // Rinciannya: semua kejadian unit itu, temuannya, dan tombolnya.
                gulirTag("cek_sheet", "unit_rinci_DT-920")
                ketuk("unit_rinci_DT-920")
                gulirTag("cek_sheet", "unit_kejadian_DT-920")
                berisi("unit_kejadian_DT-920", "baris 9")
                foto("63-rincian-unit")
                gulirTag("cek_sheet", "temuan_belum_DT-920")
                gulirTag("cek_sheet", "unit_riwayat_DT-920")
                ketuk("unit_riwayat_DT-920")
                // Rinciannya terlipat, jadi chatnya langsung di bawah kartu unitnya.
                tungguTag("cari_pantauan")
                hilang("unit_kejadian_DT-920")
                gulirTag("cek_sheet", "cari_chat")
                foto("63b-riwayat-unit")
                compose.onNodeWithContentDescription("Tutup pencarian").performClick()
                hilang("cari_pantauan")

                // Pesan yang belum pasti dijawab di unitnya; "BD lagi" menjadikan kejadian baru yang belum diinput.
                gulirTag("cek_sheet", "unit_jawab_DT-926")
                ketuk("unit_jawab_DT-926")
                gulirTag("cek_sheet", "tanya_DT-926_1")
                foto("64-pesan-belum-pasti")
                ketuk("tanya_DT-926_1")
                compose.waitUntil(15_000) { server.permintaan.any { it.jalur == "/api/bc/kotak/jawab" } }
                hilang("tanya_DT-926")
                gulirTag("cek_sheet", "unit_rinci_DT-925")
                berisi("unit_kenapa_DT-925", "grup menulis BD lagi")
                ketuk("unit_rinci_DT-925")
                gulirTag("cek_sheet", "jawab_DT-925_AGAIN")
                ketuk("jawab_DT-925_AGAIN")
                compose.waitUntil(15_000) { server.permintaan.any { it.jalur.startsWith("/api/bc/sheet/jawab") && "lagi" in it.isi } }
                segarkan()
                gulirTag("cek_sheet", "temuan_belum_DT-925")
                foto("64b-bd-lagi")

                // Base Control mengetik yang kurang di sheet: daftarnya mengikuti sendiri.
                server.sudahDiketik = true
                segarkan()
                gulirTag("cek_sheet", "unit_DT-921")
                berisi("unit_DT-921", "READY")
                gulirTag("cek_sheet", "unit_saring_cont")
                ketuk("unit_saring_cont")
                gulirTag("cek_sheet", "unit_DT-920")
                berisi("unit_DT-920", "CONTINUE")
                compose.onAllNodesWithTag("unit_salin_DT-920").assertCountEquals(0)
                foto("65-sesudah-diketik")

                // Daftar pesan grup satu ketukan dari sana, dan pesannya menulis keadaan di sheet, bukan status pesannya.
                compose.onNodeWithTag("bagian_PESAN").performScrollTo().performClick()
                tungguTag("daftar_laporan")
                ketuk("bagian_DONE")
                val pesan = laporan("DT 922 BD lampu mati")!!.id
                gulirTag("daftar_laporan", "laporan_$pesan")
                tunggu("di sheet, baris 11", sebagian = true)
                foto("66-pesan-grup")
                ketuk("ke_semua_unit")
                tungguTag("cek_sheet")

                // Asisten: patokannya sama.
                menu("asisten")
                tanya("DT 922 sudah ready belum?", "Sudah. DT-922 sudah RFU jam 9.00 di sheet (baris 11)")
                foto("67-asisten-status-unit")
                ketukTeks("Buka Cek laporan DT-922")
                tungguTag("unit_kejadian_DT-922")
                foto("67b-satu-unit")
                kembali()

                // Pagi pertama bulan baru: BD semalam yang di grup sudah Ready tinggal disalin, dan baris bulan lalu disebut dengan tabnya.
                server.pagiBulanBaru = true
                segarkan()
                menu("beranda")
                gulirTag("beranda", "unit_saring_siap")
                ketuk("unit_saring_siap")
                gulirTag("cek_sheet", "unit_DT-935")
                berisi("unit_kenapa_DT-935", "baris hari ini belum ada")
                berisi("unit_baris_DT-935", "baris 4 tab DESEMBER")
                compose.onAllNodesWithTag("unit_DT-937").assertCountEquals(0)
                gulirTag("cek_sheet", "unit_salin_DT-935")
                ketuk("unit_salin_DT-935")
                compose.waitUntil(10_000) { papan().startsWith("DT-935\t") && "7:40" in papan() }
                berisi("unit_sel_DT-935", "D5")
                foto("68-pagi-bulan-baru")

                // Lainnya: tidak ada lagi menu kedua untuk hal yang sama.
                menu("lainnya")
                tungguTag("lainnya")
                gulirTag("lainnya", "buka_kirim")
                compose.onAllNodesWithTag("buka_sheet").assertCountEquals(0)
            }
        } finally {
            runBlocking {
                app.container.sheet.clear()
                app.container.sender.clear()
                app.container.knowledge.remove()
            }
            app.container.showGroupMessages.value = false
            server.close()
            app.container.alerts.cancel()
        }
    }

    /** Otaknya terpisah dari aplikasi: tanpa otak semuanya tetap jalan, dan caranya memasang mudah ditemukan. */
    @Test
    fun ci_otakAsisten() {
        izinkanPembaca()
        val otak = com.messagevault.app.core.otak.OtakModels.all.first { it.page != null }
        val asing = File(app.cacheDir, "foto-uji.jpg").apply { writeBytes(ByteArray(9000) { 7 }) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                tungguTag("nav_asisten")
                menu("asisten")
                tungguTag("ajakan_otak")
                foto("47-asisten-tanpa-otak")
                compose.onNodeWithTag("ajakan_otak").performClick()
                tungguTag("otak")
                tunggu("Belum dipasang")
                foto("47b-otak-belum-dipasang")
                gulirTag("otak", "otak_${otak.id}_bagian_1")
                assertTrue(compose.onAllNodesWithTag("otak_${otak.id}_bagian_${otak.parts.size}").fetchSemanticsNodes().isNotEmpty())
                foto("47c-otak-bagian")
                // Berkas yang bukan otak ditolak dengan alasannya.
                app.container.otakJobs.install(listOf(android.net.Uri.fromFile(asing)))
                gulirTag("otak", "otak_hasil")
                tunggu("bukan berkas otak", sebagian = true)
                foto("47d-otak-bukan-berkasnya")
                kembali()
                compose.onNodeWithContentDescription("Tutup ajakan").performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithTag("ajakan_otak").fetchSemanticsNodes().isEmpty() }
                // Obrolan tentang laporan tetap jalan tanpa otak.
                tanya("cara memasang otak asisten", "Pasang dari berkas")

                shell("input keyevent KEYCODE_BACK")
                menu("lainnya")
                gulirTag("lainnya", "buka_otak")
                foto("47e-lainnya-otak")
                compose.onNodeWithTag("buka_bagikan").performClick()
                gulirTag("bagikan", "bagikan_otak")
                tunggu("Belum ada otak yang terpasang", sebagian = true)
                foto("47f-bagikan-tanpa-otak")
            }
        } finally {
            asing.delete()
            app.getSharedPreferences("otak", 0).edit().clear().commit()
        }
    }

    @Test
    fun d_fiturLamaDiLainnya() {
        ActivityScenario.launch(MainActivity::class.java).use {
            tungguTag("nav_lainnya")
            menu("lainnya")
            tungguTag("lainnya")
            foto("26-lainnya")
            gulirTag("lainnya", "buka_bagikan")
            compose.onNodeWithTag("buka_bagikan").performClick()
            tungguTag("bagikan_isi")
            tunggu("Di HP penerima hanya disarankan.", sebagian = true)
            foto("26b-bagikan")
            kembali()
            gulir("lainnya", "Izin aplikasi")
            compose.onNodeWithText("Izin aplikasi").performClick()
            tunggu("Semua izin diberikan sendiri oleh pemilik HP")
            gulirKe("Tidak pernah diminta")
            kembali()
            gulir("lainnya", "Riwayat aktivitas")
            compose.onNodeWithText("Riwayat aktivitas").performClick()
            tunggu("Disimpan 90 hari, terenkripsi")
            kembali()
            gulir("lainnya", "Ringkasan arsip")
            compose.onNodeWithText("Ringkasan arsip").performClick()
            tunggu("Semua pesan WhatsApp yang tersimpan")
            gulirKe("Pesan masuk 7 hari terakhir")
            foto("27-ringkasan-arsip")
            kembali()

            // Penonton Status → detail (grafik) → detail penonton.
            gulirTag("lainnya", "buka_status")
            compose.onNodeWithTag("buka_status").performClick()
            tunggu("Status WhatsApp milik Anda sendiri")
            gulirKe("Status uji UI")
            compose.onNodeWithText("Status uji UI").performClick()
            tungguDeskripsi("Beri nama")
            gulirKe("Penonton kumulatif sejak diunggah")
            foto("28-status")
            gulirKe("Penonton per jam")
            gulirKe("Budi Uji")
            compose.onNodeWithText("Budi Uji").performClick()
            tunggu("Aktivitas melihat Status Anda")
            gulirKe("Riwayat (1 Status)")
            kembali()
            tungguDeskripsi("Beri nama")
            kembali()
            tunggu("Status WhatsApp milik Anda sendiri")
            compose.onNodeWithTag("status_tab_1").performClick()
            tunggu("Terakhir aktif")
            gulirKe("Sari Uji")
            compose.onNodeWithContentDescription("Pengaturan pembaca Status").performClick()
            tunggu("Izin Aksesibilitas")
            gulirKe("Kalibrasi pembaca")
            kembali()
            kembali()

            // Media: semua tab, termasuk dialog minta kirim ulang.
            gulirTag("lainnya", "buka_media")
            compose.onNodeWithTag("buka_media").performClick()
            tunggu("Pilih folder media WhatsApp")
            compose.onNodeWithTag("media_tab_1").performClick()
            tunggu("Riwayat notifikasi media yang masuk", sebagian = true)
            gulirKe("Andi Uji")
            compose.onNodeWithTag("media_tab_2").performClick()
            tunggu("Media sekali lihat tidak disimpan")
            gulirKe("Minta kirim ulang")
            compose.onAllNodesWithText("Minta kirim ulang").onFirst().performClick()
            tunggu("Buka WhatsApp")
            compose.onNodeWithText("Batal").performClick()
            compose.onNodeWithTag("media_tab_3").performClick()
            tunggu("Cadangan lokal media")
            compose.onNodeWithContentDescription("Folder media").performClick()
            tunggu("Tambah folder WhatsApp")
            kembali()
            kembali()

            gulirTag("lainnya", "open_settings")
            compose.onNodeWithTag("open_settings").performClick()
            tunggu("Pengarsipan otomatis")
            foto("29-pengaturan")
            gulirKe("Keamanan")
            kembali()
            gulirTag("lainnya", "buka_pesan")
            compose.onNodeWithTag("buka_pesan").performClick()
            tungguDeskripsi("Recovery: pesan ditarik & dihapus")
            foto("30-pesan")
            compose.onNodeWithText("Grup BD Uji UI").performClick()
            tunggu("siap pak")
            foto("31-percakapan")
            kembali()
            compose.onNodeWithContentDescription("Recovery: pesan ditarik & dihapus").performClick()
            tunggu("Pesan ditarik, dihapus, impor, & arsip pribadi")
            kembali()
        }
    }

    @Test
    fun e_temaTerang() {
        // "Baca semua grup" di tes sebelumnya menanyakan setelan Semua lagi; di sini yang difoto keadaan baiknya.
        runBlocking { app.container.settings.setGroupsSetToAll(true) }
        izinkanPembaca()
        runBlocking { app.container.settings.setThemeMode(ThemeMode.LIGHT) }
        ActivityScenario.launch(MainActivity::class.java).use {
            tungguTag("jam_shift")
            tunggu("Membaca otomatis")
            foto("40-terang-beranda")
            menu("bd")
            tungguTag("daftar_laporan")
            foto("41-terang-laporan")
            gulir("daftar_laporan", "DT-901")
            bukaLembar("DT-901")
            foto("42-terang-lembar")
            kembali()
            menu("asisten")
            tungguTag("baris_ketepatan")
            foto("43-terang-asisten")
            menu("lainnya")
            tungguTag("lainnya")
            foto("44-terang-lainnya")
        }
        runBlocking { app.container.settings.setThemeMode(ThemeMode.DARK) }
    }
}
