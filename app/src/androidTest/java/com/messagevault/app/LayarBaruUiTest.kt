package com.messagevault.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.messagevault.app.core.Interpretation
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.NotificationSnapshot
import com.messagevault.app.core.RevocationDetector
import com.messagevault.app.core.SnapshotMessage
import com.messagevault.app.core.status.StatusScreenParser
import com.messagevault.app.core.status.TimeExpressionParser
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Uji asap UI di emulator: semua layar baru 1.1.0 bisa dibuka (tanpa crash) dengan data contoh,
 * termasuk grafik, daftar penonton, media sekali lihat, riwayat aktivitas, dan halaman izin.
 */
@RunWith(AndroidJUnit4::class)
class LayarBaruUiTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: MessageVaultApp get() = ApplicationProvider.getApplicationContext()

    private fun siapkanData() = runBlocking {
        val c = app.container
        c.settings.setOnboardingDone(true)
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

            // Pengaturan & Pesan; Recovery kini lewat ikon di layar Pesan.
            compose.onNodeWithTag("nav_settings").performClick()
            tunggu("Pengaturan")
            gulirKe("STORY ANALYTICS & MEDIA")
            compose.onNodeWithTag("nav_messages").performClick()
            tungguDeskripsi("Recovery: pesan ditarik & dihapus")
            compose.onNodeWithContentDescription("Recovery: pesan ditarik & dihapus").performClick()
            tunggu("Pesan ditarik, dihapus, impor, & arsip pribadi")
        }
    }
}
