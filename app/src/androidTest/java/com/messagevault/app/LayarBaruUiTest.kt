package com.messagevault.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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

    @Test
    fun semuaLayarBaruTerbuka() {
        siapkanData()
        ActivityScenario.launch(MainActivity::class.java).use {
            tunggu("MessageVault")

            // Dashboard: ringkasan baru + tautan riwayat aktivitas & izin.
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Izin aplikasi"))
            compose.onNodeWithText("Izin aplikasi").performClick()
            tunggu("Tidak pernah diminta".uppercase())
            compose.onNodeWithContentDescription("Kembali").performClick()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Riwayat aktivitas"))
            compose.onNodeWithText("Riwayat aktivitas").performClick()
            tunggu("Kirim ulang")
            compose.onNodeWithContentDescription("Kembali").performClick()

            // Story Analytics → detail Status (grafik) → detail penonton.
            compose.onNodeWithTag("nav_status").performClick()
            tunggu("Story Analytics")
            compose.onNodeWithText("Status uji UI").performClick()
            tunggu("Penonton kumulatif sejak diunggah")
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Budi Uji"))
            compose.onNodeWithText("Budi Uji").performClick()
            tunggu("Riwayat (1 Status)".uppercase())
            compose.onNodeWithContentDescription("Kembali").performClick()
            compose.onNodeWithContentDescription("Kembali").performClick()
            compose.onNodeWithTag("status_tab_1").performClick()
            tunggu("Sari Uji")
            compose.onNodeWithContentDescription("Pengaturan pembaca Status").performClick()
            tunggu("Izin Aksesibilitas")
            compose.onNodeWithContentDescription("Kembali").performClick()

            // Media Manager: semua tab, termasuk dialog minta kirim ulang.
            compose.onNodeWithTag("nav_media").performClick()
            tunggu("Pilih folder media WhatsApp")
            compose.onNodeWithTag("media_tab_1").performClick()
            tunggu("Andi Uji")
            compose.onNodeWithTag("media_tab_2").performClick()
            tunggu("Minta kirim ulang")
            compose.onAllNodesWithText("Minta kirim ulang").onFirst().performClick()
            tunggu("Buka WhatsApp")
            compose.onNodeWithText("Batal").performClick()
            compose.onNodeWithTag("media_tab_3").performClick()
            tunggu("Cadangan lokal media")
            compose.onNodeWithContentDescription("Folder media").performClick()
            tunggu("Folder yang diizinkan".uppercase())
            compose.onNodeWithContentDescription("Kembali").performClick()

            // Pengaturan & Pesan tetap terbuka; Recovery kini lewat ikon di layar Pesan.
            compose.onNodeWithTag("nav_settings").performClick()
            tunggu("Story Analytics & Media".uppercase())
            compose.onNodeWithTag("nav_messages").performClick()
            compose.onNodeWithContentDescription("Recovery: pesan ditarik & dihapus").performClick()
            tunggu("Recovery")
        }
    }
}
