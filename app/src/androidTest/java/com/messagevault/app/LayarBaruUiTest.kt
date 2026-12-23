package com.messagevault.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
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
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.status.StatusScreenParser
import com.messagevault.app.core.status.TimeExpressionParser
import com.messagevault.app.data.settings.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Uji asap UI di emulator: semua layar baru 1.1.0 & 1.2.0 bisa dibuka (tanpa crash) dengan data contoh,
 * termasuk grafik, daftar penonton, media sekali lihat, riwayat aktivitas, halaman izin, dan Kotak Laporan BD.
 */
@RunWith(AndroidJUnit4::class)
class LayarBaruUiTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: MessageVaultApp get() = ApplicationProvider.getApplicationContext()

    private fun siapkanData() = runBlocking {
        val c = app.container
        c.settings.setOnboardingDone(true)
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

        // Grup laporan BD: enam laporan (satu per tab), satu perlu cek, dua info, dan satu obrolan; grupnya dipilih untuk disaring.
        val sent = now - 5 * 60_000L
        val group = NotificationSnapshot(
            packageName = MonitoredApps.WHATSAPP, notificationKey = "0|com.whatsapp|1|bd|1", postTime = sent, whenTime = sent,
            title = "Grup BD Uji UI", text = "siap pak", bigText = null, subText = null, conversationTitle = "Grup BD Uji UI",
            shortcutId = "120363999999999999@g.us", isGroupConversation = true, isGroupSummary = false, isOngoing = false,
            category = "msg", selfDisplayName = "Anda",
            messages = listOf(
                SnapshotMessage("Tono Uji", "DT 901 BD rem blong", sent - 60_000L, false),
                SnapshotMessage("Tono Uji", "DT 903 menunggu part kampas kopling", sent - 58_000L, false),
                SnapshotMessage("Dedi Uji", "DT 904 service PS 3 selesai 09.30", sent - 56_000L, false),
                SnapshotMessage("Dedi Uji", "EX 960 masih running, bunyi di swing", sent - 54_000L, false),
                SnapshotMessage("Budi Uji", "920 ban bocor di km 14", sent - 52_000L, false),
                SnapshotMessage("Budi Uji", "Tolong di coaching DT 941 terkait overspeed malam ini", sent - 51_000L, false),
                SnapshotMessage("Tono Uji", "DT 905 RFU 10.40 ganti lampu", sent - 50_000L, false),
                SnapshotMessage("Rudi Uji", "EX 950 greasing selesai 10.20", sent - 40_000L, false),
                SnapshotMessage("Rudi Uji", "DT 911 perdana RNI", sent - 30_000L, false),
                SnapshotMessage("Dedi Uji", "siap pak", sent, false)
            )
        )
        val groupCapture = NotificationInterpreter.interpret(group, setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
        val outcome = c.archive.saveCapture(groupCapture, RevocationDetector().update(groupCapture), sent)
        c.bd.setGroupSelected(outcome.conversationId, true)
    }

    /** Tangkapan layar untuk pemeriksaan tampilan; diambil CI dari folder keluaran tes. */
    private fun foto(name: String) {
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        compose.waitForIdle()
        Thread.sleep(600)
        runCatching {
            val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
            File(dir, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private fun tunggu(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tungguSebagian(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tungguDeskripsi(description: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Menggulir daftar laporan BD (di layar ini baris tab juga bisa digulir, jadi daftarnya dicari lewat tag). */
    private fun gulirBd(text: String) {
        compose.waitUntil(15_000) {
            runCatching { compose.onNodeWithTag("bd_list").performScrollToNode(hasText(text)) }.isSuccess
        }
    }

    /** Menggulir daftar utama layar (daftar terluar) sampai teks terlihat. */
    private fun gulirKe(text: String) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
    }

    @Test
    fun semuaLayarBaruTerbuka() {
        siapkanData()
        ActivityScenario.launch(MainActivity::class.java).use {
            tunggu("MessageVault")

            // Dashboard: tautan halaman izin & riwayat aktivitas.
            gulirKe("Izin aplikasi")
            compose.onNodeWithText("Izin aplikasi").performClick()
            tunggu("Semua izin diberikan sendiri oleh pemilik HP")
            gulirKe("TIDAK PERNAH DIMINTA")
            compose.onNodeWithContentDescription("Kembali").performClick()
            tunggu("MessageVault")
            gulirKe("Riwayat aktivitas")
            compose.onNodeWithText("Riwayat aktivitas").performClick()
            tunggu("Disimpan 90 hari, terenkripsi")
            compose.onNodeWithContentDescription("Kembali").performClick()

            // Story Analytics → detail Status (grafik) → detail penonton.
            compose.onNodeWithTag("nav_status").performClick()
            tunggu("Story Analytics")
            gulirKe("Status uji UI")
            compose.onNodeWithText("Status uji UI").performClick()
            tungguDeskripsi("Beri nama")
            gulirKe("Penonton kumulatif sejak diunggah")
            gulirKe("Penonton per jam")
            gulirKe("Budi Uji")
            compose.onNodeWithText("Budi Uji").performClick()
            tunggu("Aktivitas melihat Status Anda")
            gulirKe("RIWAYAT (1 STATUS)")
            compose.onNodeWithContentDescription("Kembali").performClick()
            tungguDeskripsi("Beri nama")
            compose.onNodeWithContentDescription("Kembali").performClick()
            tunggu("Story Analytics")
            compose.onNodeWithTag("status_tab_1").performClick()
            tunggu("Terakhir aktif")
            gulirKe("Sari Uji")
            compose.onNodeWithContentDescription("Pengaturan pembaca Status").performClick()
            tunggu("Izin Aksesibilitas")
            gulirKe("KALIBRASI PEMBACA")
            compose.onNodeWithContentDescription("Kembali").performClick()

            // Media Manager: semua tab, termasuk dialog minta kirim ulang.
            compose.onNodeWithTag("nav_media").performClick()
            tunggu("Pilih folder media WhatsApp")
            compose.onNodeWithTag("media_tab_1").performClick()
            tungguSebagian("Riwayat notifikasi media yang masuk")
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
            compose.onNodeWithContentDescription("Kembali").performClick()

            // Kotak Laporan BD: AI memisahkan laporan ke tabnya; info ritase tidak ikut masuk.
            compose.onNodeWithTag("nav_bd").performClick()
            tunggu("Kotak Laporan BD")
            tungguSebagian("Semua · 7")
            tungguSebagian("2 unit BD belum ada RFU")
            compose.onAllNodesWithText("DT 911 perdana RNI").assertCountEquals(0)
            foto("bd-1-semua")
            compose.onNodeWithTag("bd_tab_GREASING").performScrollTo().performClick()
            gulirBd("EX 950 greasing selesai 10.20")
            compose.onAllNodesWithText("DT 901 BD rem blong").assertCountEquals(0)
            foto("bd-2-greasing")
            compose.onNodeWithTag("bd_tab_CEK").performScrollTo().performClick()
            gulirBd("920 ban bocor di km 14")
            foto("bd-3-perlu-cek")
            compose.onNodeWithTag("bd_tab_RFU").performScrollTo().performClick()
            gulirBd("DT 905 RFU 10.40 ganti lampu")
            compose.onAllNodesWithText("EX 950 greasing selesai 10.20").assertCountEquals(0)

            // Hapus laporan yang salah → pindah ke Disaring, lalu dikembalikan.
            gulirBd("Hapus")
            compose.onAllNodesWithText("Hapus").onFirst().performClick()
            tunggu("Hapus laporan ini?")
            foto("bd-4-hapus")
            compose.onNodeWithTag("bd_delete_wrong").performClick()
            tungguSebagian("1 laporan dihapus.")
            tungguSebagian("Belum ada laporan RFU")
            compose.onNodeWithTag("bd_tab_SEMUA").performScrollTo().performClick()
            tungguSebagian("Semua · 6")
            gulirBd("Disaring")
            compose.onAllNodesWithText("Disaring").onFirst().performClick()
            tungguSebagian("Bukan laporan · 3 hari terakhir")
            compose.onNodeWithTag("bd_kind_INFO").performClick()
            tunggu("DT 911 perdana RNI")
            compose.onAllNodesWithText("siap pak").assertCountEquals(0)
            foto("bd-5-disaring")
            compose.onNodeWithTag("bd_kind_DIHAPUS").performScrollTo().performClick()
            tunggu("DT 905 RFU 10.40 ganti lampu")
            compose.onNodeWithText("Kembalikan").performClick()
            compose.onNodeWithContentDescription("Kembali").performClick()
            tungguSebagian("Semua · 7")

            compose.onNodeWithTag("bd_copy_all").performClick()
            tungguSebagian("6 laporan disalin")
            compose.onNodeWithTag("bd_open_units").performClick()
            tunggu("DT-901")
            compose.onNodeWithContentDescription("Kembali").performClick()
            compose.onNodeWithContentDescription("Pengaturan Penyaring BD").performClick()
            tunggu("Grup BD Uji UI")
            compose.onNodeWithTag("bd_all_groups").assertExists()
            foto("bd-6-pengaturan")
            gulirKe("Nilai pesan ini")
            compose.onNodeWithTag("bd_try_text").performTextInput("DT 912 perdana RNI")
            gulirKe("Nilai pesan ini")
            compose.onNodeWithTag("bd_try_run").performClick()
            gulirKe("Disaring: bukan laporan")
            foto("bd-7-coba-ai")
            tunggu("Disaring: bukan laporan")
            gulirKe("PRIVASI")

            // Pengingat diketuk saat pengaturan masih terbuka: yang tampil daftar laporannya, dan menu Dashboard tetap berfungsi.
            app.container.pendingRoute.value = "bd"
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("bd_list").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("nav_dashboard").performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("open_settings").fetchSemanticsNodes().isNotEmpty() }

            // Pengaturan kini dibuka dari ikon roda gigi di Dashboard; Recovery lewat ikon di layar Pesan.
            compose.onNodeWithTag("open_settings").performClick()
            tunggu("PENGARSIPAN")
            gulirKe("STORY ANALYTICS & MEDIA")
            compose.onNodeWithContentDescription("Kembali").performClick()
            compose.onNodeWithTag("nav_messages").performClick()
            tungguDeskripsi("Recovery: pesan ditarik & dihapus")
            compose.onNodeWithContentDescription("Recovery: pesan ditarik & dihapus").performClick()
            tunggu("Pesan ditarik, dihapus, impor, & arsip pribadi")
            compose.onNodeWithContentDescription("Kembali").performClick()

            // Tema terang: kartu dan tab tetap terbaca.
            runBlocking { app.container.settings.setThemeMode(ThemeMode.LIGHT) }
            compose.onNodeWithTag("nav_bd").performClick()
            tungguSebagian("Sudah disalin (")
            foto("bd-8-terang")
            compose.onNodeWithTag("nav_dashboard").performClick()
            tunggu("MessageVault")
            foto("bd-9-dashboard")
        }
    }
}
