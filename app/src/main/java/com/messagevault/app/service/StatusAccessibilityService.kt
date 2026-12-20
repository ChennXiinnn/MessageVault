package com.messagevault.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import com.messagevault.app.MessageVaultApp
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.status.CalibrationDump
import com.messagevault.app.core.status.ScreenNode
import com.messagevault.app.core.status.ScreenSnapshot
import com.messagevault.app.core.status.StatusScreenParser
import com.messagevault.app.data.repo.StatusRepository
import com.messagevault.app.data.settings.AppSettings
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Story Analytics: membaca layar "Dilihat oleh" (daftar penonton Status milik pemilik HP) di WhatsApp.
 *
 * Batasan yang dijaga:
 * - Hanya aktif untuk com.whatsapp & com.whatsapp.w4b (dibatasi juga di konfigurasi XML), hanya membaca,
 *   tidak pernah mengetuk, menggulir, atau mengetik apa pun (tidak ada gesture).
 * - Pohon layar baru dibaca utuh bila judul daftar penonton / "Status saya" terlihat (atau mode kalibrasi
 *   aktif). Layar chat tidak disimpan; yang disimpan hanya baris penonton hasil pengenalan.
 * - Data yang tidak tampil di layar tidak dikarang: jumlah pemutaran ulang tidak tersedia, tanda suka hanya
 *   dicatat bila terlihat, waktu tayang dicatat apa adanya.
 * - Foto penonton (opsional, Android 11+) diambil dari tangkapan layar sesaat ketika daftar diam; hanya potongan
 *   foto yang disimpan (terenkripsi), tangkapan layarnya langsung dibuang.
 */
class StatusAccessibilityService : AccessibilityService() {

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            Log.w(TAG, "Gagal mencatat penonton Status: ${e.javaClass.simpleName}")
        }
    )
    private var settingsJob: Job? = null

    @Volatile
    private var prefs: AppSettings? = null

    // Hanya diakses dari thread [handler].
    private var session: Session? = null
    private var lastScreenshotAt = 0L
    private var screenshotInFlight = false

    private class Session(val window: Int, val startedAt: Long, val pkg: String, var postedAt: Long?) {
        @Volatile var statusId: Long? = null
        var lastSeenAt: Long = startedAt
    }

    private val container get() = (application as MessageVaultApp).container
    private val zone: ZoneId get() = ZoneId.systemDefault()

    override fun onServiceConnected() {
        super.onServiceConnected()
        val t = HandlerThread("mv-status-reader").also { it.start() }
        thread = t
        handler = Handler(t.looper)
        settingsJob = scope.launch { container.settings.settings.collect { prefs = it } }
        StatusReaderState.setConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        val pkg = e.packageName?.toString() ?: return
        if (pkg != MonitoredApps.WHATSAPP && pkg != MonitoredApps.WHATSAPP_BUSINESS) return
        val settings = prefs ?: return
        val calibrating = StatusReaderState.isCalibrating()
        if (!calibrating && (!settings.statusRecordingEnabled || pkg !in settings.monitoredPackages())) return
        val h = handler ?: return
        val windowId = e.windowId
        h.removeCallbacksAndMessages(DEBOUNCE_TOKEN)
        h.postAtTime({ safeProcess(pkg, windowId) }, DEBOUNCE_TOKEN, SystemClock.uptimeMillis() + DEBOUNCE_MS)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        StatusReaderState.setConnected(false)
        settingsJob?.cancel()
        scope.cancel()
        handler?.removeCallbacksAndMessages(null)
        thread?.quitSafely()
        thread = null
        handler = null
        super.onDestroy()
    }

    // =====================================================================
    // Thread pembaca
    // =====================================================================

    private fun safeProcess(pkg: String, eventWindow: Int) {
        try {
            process(pkg, eventWindow)
        } catch (e: Exception) {
            Log.w(TAG, "Pembacaan layar dilewati: ${e.javaClass.simpleName}")
        }
    }

    private fun process(pkg: String, eventWindow: Int) {
        val now = System.currentTimeMillis()
        val calibrating = StatusReaderState.isCalibrating(now)
        if (!calibrating && !gatePasses(pkg, eventWindow, now)) return
        val snapshot = takeSnapshot(pkg, now) ?: return
        if (calibrating) {
            val parsed = StatusScreenParser.parse(snapshot, zone)
            StatusReaderState.addCalibration(
                StatusReaderState.CalibrationEntry(
                    capturedAt = now,
                    layoutHash = snapshot.structureHash(),
                    recognized = CalibrationDump.describe(parsed),
                    text = CalibrationDump.render(snapshot, zone, "kalibrasi")
                )
            )
        }
        val settings = prefs ?: return
        if (!settings.statusRecordingEnabled || pkg !in settings.monitoredPackages()) return
        val active = session?.takeIf { it.pkg == pkg && now - it.lastSeenAt < SESSION_GAP_MS }
        when (val result = StatusScreenParser.parse(snapshot, zone, continuingWindow = active?.window)) {
            is StatusScreenParser.Result.ViewerList -> handleViewerList(pkg, snapshot, result, now, settings)
            is StatusScreenParser.Result.MyStatusList -> {
                val items = result.items
                scope.launch { container.status.recordMyStatusList(pkg, items, now, zone) }
            }
            StatusScreenParser.Result.NotStatusScreen -> Unit
        }
    }

    /** Pemeriksaan murah sebelum membaca seluruh layar: judul daftar penonton / "Status saya" harus terlihat. */
    private fun gatePasses(pkg: String, eventWindow: Int, now: Long): Boolean {
        val s = session
        if (s != null && s.pkg == pkg && s.window == eventWindow && now - s.lastSeenAt < SESSION_GAP_MS) return true
        val roots = collectRoots(pkg)
        try {
            for ((_, root) in roots) {
                for (term in GATE_TERMS) {
                    val found = try {
                        root.findAccessibilityNodeInfosByText(term)
                    } catch (_: Exception) {
                        null
                    } ?: continue
                    if (found.isNotEmpty()) {
                        found.forEach { it.recycleCompat() }
                        return true
                    }
                }
            }
        } finally {
            roots.forEach { it.second.recycleCompat() }
        }
        return false
    }

    private fun handleViewerList(
        pkg: String,
        snapshot: ScreenSnapshot,
        list: StatusScreenParser.Result.ViewerList,
        now: Long,
        settings: AppSettings
    ) {
        val window = list.headerWindow ?: session?.window ?: return
        var s = session
        val postedChanged = s?.postedAt != null && list.postedAt != null && abs(list.postedAt - s.postedAt!!) > POSTED_SHIFT_MS
        if (s == null || s.window != window || s.pkg != pkg || now - s.lastSeenAt > SESSION_GAP_MS || postedChanged) {
            s = Session(window, now, pkg, list.postedAt)
            session = s
        }
        s.lastSeenAt = now
        if (s.postedAt == null && list.postedAt != null) s.postedAt = list.postedAt
        if (list.viewers.isEmpty() && list.reportedTotal == null) return

        val wantAvatars = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && settings.statusAvatarCapture
        val layoutHash = snapshot.layoutHash()
        val current = s
        scope.launch {
            val statusId = current.statusId ?: container.status.resolvePost(pkg, list, current.startedAt, now).also { current.statusId = it }
            val result = container.status.recordViewers(statusId, pkg, list, now, wantAvatars)
            StatusReaderState.reportCapture(
                StatusReaderState.LastCapture(now, statusId, result.totalCaptured, result.reportedTotal, result.newViewers)
            )
            if (wantAvatars && result.avatarRequests.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                handler?.post { maybeCaptureAvatars(pkg, result.avatarRequests, layoutHash) }
            }
        }
    }

    // =====================================================================
    // Membaca pohon layar
    // =====================================================================

    private fun collectRoots(pkg: String): List<Pair<Int, AccessibilityNodeInfo>> {
        val roots = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        try {
            for (w in windows) {
                val root = w.root ?: continue
                if (root.packageName?.toString() == pkg) roots += w.id to root else root.recycleCompat()
            }
        } catch (_: Exception) {
        }
        if (roots.isEmpty()) {
            val root = rootInActiveWindow ?: return roots
            if (root.packageName?.toString() == pkg) roots += root.windowId to root else root.recycleCompat()
        }
        return roots
    }

    private fun takeSnapshot(pkg: String, now: Long): ScreenSnapshot? {
        val roots = collectRoots(pkg)
        if (roots.isEmpty()) return null
        val nodes = ArrayList<ScreenNode>(256)
        for ((windowId, root) in roots) traverse(root, windowId, nodes)
        return ScreenSnapshot(pkg, now, nodes)
    }

    private class Pending(val node: AccessibilityNodeInfo, val parent: Int, val depth: Int)

    private fun traverse(root: AccessibilityNodeInfo, window: Int, out: MutableList<ScreenNode>) {
        val stack = ArrayDeque<Pending>()
        stack.addLast(Pending(root, -1, 0))
        val rect = Rect()
        while (stack.isNotEmpty()) {
            val item = stack.removeLast()
            val node = item.node
            try {
                if (out.size >= MAX_NODES) continue
                node.getBoundsInScreen(rect)
                val index = out.size
                out += ScreenNode(
                    index = index,
                    parent = item.parent,
                    depth = item.depth,
                    window = window,
                    className = node.className?.toString(),
                    viewId = node.viewIdResourceName,
                    text = node.text?.toString(),
                    description = node.contentDescription?.toString(),
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                    clickable = node.isClickable
                )
                if (item.depth < MAX_DEPTH) {
                    for (i in node.childCount - 1 downTo 0) {
                        val child = try {
                            node.getChild(i)
                        } catch (_: Exception) {
                            null
                        } ?: continue
                        stack.addLast(Pending(child, index, item.depth + 1))
                    }
                }
            } finally {
                node.recycleCompat()
            }
        }
    }

    // =====================================================================
    // Foto penonton (Android 11+)
    // =====================================================================

    @RequiresApi(Build.VERSION_CODES.R)
    private fun maybeCaptureAvatars(pkg: String, requests: List<StatusRepository.AvatarRequest>, expectedLayout: Int) {
        if (screenshotInFlight) return
        val uptime = SystemClock.uptimeMillis()
        if (uptime - lastScreenshotAt < SCREENSHOT_INTERVAL_MS) return
        // Layar harus masih persis sama (tidak bergulir), agar potongan foto jatuh pada orang yang benar.
        val before = takeSnapshot(pkg, System.currentTimeMillis()) ?: return
        if (before.layoutHash() != expectedLayout) return
        val h = handler ?: return
        screenshotInFlight = true
        lastScreenshotAt = uptime
        val executor = Executor { runnable -> h.post(runnable) }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, executor, object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val buffer = screenshot.hardwareBuffer
                    try {
                        val after = takeSnapshot(pkg, System.currentTimeMillis())
                        if (after == null || after.layoutHash() != expectedLayout) return
                        val wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) ?: return
                        val bitmap = wrapped.copy(Bitmap.Config.ARGB_8888, false)
                        wrapped.recycle()
                        if (bitmap == null) return
                        try {
                            for (r in requests) saveCrop(bitmap, r)
                        } finally {
                            bitmap.recycle()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Foto penonton dilewati: ${e.javaClass.simpleName}")
                    } finally {
                        buffer.close()
                        screenshotInFlight = false
                    }
                }

                override fun onFailure(errorCode: Int) {
                    screenshotInFlight = false
                }
            })
        } catch (e: Exception) {
            screenshotInFlight = false
        }
    }

    private fun saveCrop(screen: Bitmap, request: StatusRepository.AvatarRequest) {
        val b = request.bounds
        val left = max(0, b.left)
        val top = max(0, b.top)
        val right = min(screen.width, b.right)
        val bottom = min(screen.height, b.bottom)
        val side = min(right - left, bottom - top)
        if (side < MIN_AVATAR_PX) return
        val x = left + (right - left - side) / 2
        val y = top + (bottom - top - side) / 2
        val crop = Bitmap.createBitmap(screen, x, y, side, side)
        try {
            if (looksLikePlaceholder(crop)) return
            container.avatars.saveBitmap(StatusRepository.avatarKey(request.viewerKey), crop)
        } finally {
            if (crop !== screen) crop.recycle()
        }
    }

    /** Foto bawaan WhatsApp (siluet abu-abu) atau area kosong tidak disimpan sebagai foto profil. */
    private fun looksLikePlaceholder(bitmap: Bitmap): Boolean {
        val small = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
        var sumL = 0.0
        var sumL2 = 0.0
        var sumS = 0.0
        for (yy in 0 until 16) {
            for (xx in 0 until 16) {
                val c = small.getPixel(xx, yy)
                val r = Color.red(c) / 255.0
                val g = Color.green(c) / 255.0
                val bl = Color.blue(c) / 255.0
                val hi = maxOf(r, g, bl)
                val lo = minOf(r, g, bl)
                val l = 0.299 * r + 0.587 * g + 0.114 * bl
                sumL += l
                sumL2 += l * l
                sumS += if (hi <= 0.0) 0.0 else (hi - lo) / hi
            }
        }
        if (small !== bitmap) small.recycle()
        val n = 256.0
        val mean = sumL / n
        val sd = sqrt(max(0.0, sumL2 / n - mean * mean)) * 255.0
        val saturation = sumS / n
        return sd < 10.0 || (saturation < 0.06 && sd < 40.0)
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.recycleCompat() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            try {
                recycle()
            } catch (_: Exception) {
            }
        }
    }

    private companion object {
        const val TAG = "StatusReader"
        val DEBOUNCE_TOKEN = Any()
        const val DEBOUNCE_MS = 350L
        const val SESSION_GAP_MS = 20_000L
        const val POSTED_SHIFT_MS = 3 * 60_000L
        const val MAX_NODES = 2500
        const val MAX_DEPTH = 60
        const val SCREENSHOT_INTERVAL_MS = 1500L
        const val MIN_AVATAR_PX = 24

        /** Teks yang menandakan layar daftar penonton atau daftar Status milik sendiri (dicari "mengandung", tanpa huruf besar/kecil). */
        val GATE_TERMS = listOf(
            "Dilihat oleh", "Viewed by", "Visto por", "Vu par", "Gesehen von", "Visualizzato da", "Visualizado por",
            "Status saya", "My status", "Mi estado", "Meu status", "Mon statut", "Mein Status", "Il mio stato"
        )
    }
}
