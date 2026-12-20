package com.messagevault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.messagevault.app.core.status.CalibrationDump
import com.messagevault.app.core.status.ScreenNode
import com.messagevault.app.core.status.ScreenSnapshot
import com.messagevault.app.core.status.StatusScreenParser
import com.messagevault.app.service.AccessibilityTreeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/**
 * Pohon Aksesibilitas SUNGGUHAN (View Android di emulator, dibaca lewat UiAutomation) → [AccessibilityTreeReader]
 * → [StatusScreenParser]. Susunan tampilannya tiruan (bukan WhatsApp), jadi tes ini membuktikan jalur pembacaan
 * pohon, letak, dan pengenalan; kecocokan dengan WhatsApp asli tetap harus diuji di HP (lihat docs/PENGUJIAN.md).
 */
@RunWith(AndroidJUnit4::class)
class PembacaLayarInstrumentedTest {

    private fun viewerSheet(a: Activity): View {
        val d = a.resources.displayMetrics.density
        fun px(dp: Int) = (dp * d).toInt()
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(48), px(16), px(16))
            setBackgroundColor(Color.WHITE)
        }
        root.addView(TextView(a).apply {
            text = "Dilihat oleh 3"
            textSize = 18f
            setTextColor(Color.BLACK)
        })
        fun row(name: String, time: String, liked: Boolean) = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setPadding(0, px(8), 0, px(8))
            addView(ImageView(a).apply { setImageDrawable(ColorDrawable(Color.rgb(200, 80, 40))) }, LinearLayout.LayoutParams(px(48), px(48)))
            addView(LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(12), 0, 0, 0)
                addView(TextView(a).apply { text = name; textSize = 16f; setTextColor(Color.BLACK) })
                addView(TextView(a).apply { text = time; textSize = 13f; setTextColor(Color.DKGRAY) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (liked) {
                addView(
                    ImageView(a).apply {
                        setImageDrawable(ColorDrawable(Color.RED))
                        contentDescription = "Disukai"
                    },
                    LinearLayout.LayoutParams(px(24), px(24))
                )
            }
        }
        root.addView(row("Budi Santoso", "Hari ini 10.15", liked = true))
        root.addView(row("Sari", "Hari ini 09.58", liked = false))
        root.addView(row("+62 812-3456-7890", "Kemarin 22.10", liked = false))
        return root
    }

    @Test
    fun pohonViewSungguhanDikenaliSebagaiDaftarPenonton() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.serviceInfo = ui.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContentView(viewerSheet(it)) }
            var snapshot: ScreenSnapshot? = null
            repeat(40) {
                if (snapshot != null) return@repeat
                try {
                    ui.waitForIdle(200, 2_000)
                } catch (_: java.util.concurrent.TimeoutException) {
                }
                val root = ui.rootInActiveWindow
                if (root != null) {
                    val nodes = ArrayList<ScreenNode>()
                    AccessibilityTreeReader.read(root, root.windowId, nodes)
                    if (nodes.any { it.text == "Dilihat oleh 3" } && nodes.any { it.text == "Kemarin 22.10" }) {
                        snapshot = ScreenSnapshot("com.whatsapp", System.currentTimeMillis(), nodes)
                    }
                }
                if (snapshot == null) Thread.sleep(250)
            }
            val s = snapshot
            assertNotNull("Pohon aksesibilitas tidak terbaca", s)
            s!!
            // Struktur pre-order: induk selalu sebelum anak, letak terisi.
            assertTrue(s.nodes.all { it.parent < it.index })
            assertTrue(s.nodes.filter { it.text != null }.all { it.right > it.left && it.bottom > it.top })

            val result = StatusScreenParser.parse(s, ZoneId.systemDefault())
            val dump = CalibrationDump.render(s, ZoneId.systemDefault(), "uji")
            assertTrue("Bukan daftar penonton:\n$dump", result is StatusScreenParser.Result.ViewerList)
            result as StatusScreenParser.Result.ViewerList
            assertEquals(3, result.reportedTotal)
            assertEquals(listOf("Budi Santoso", "Sari", "+62 812-3456-7890"), result.viewers.map { it.name })
            assertTrue(result.likeSignalSeen)
            assertEquals(listOf(true, false, false), result.viewers.map { it.liked })
            assertTrue("Foto tidak ditemukan:\n$dump", result.viewers.all { it.avatar != null })
            assertTrue(result.viewers.all { it.viewedAt != null })
            // Rekaman kalibrasi tidak memuat nama asli.
            assertFalse(dump.contains("Budi Santoso"))
            assertFalse(dump.contains("812-3456"))
        }
    }
}
