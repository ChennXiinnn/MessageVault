package com.messagevault.app.service

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.messagevault.app.core.status.ScreenNode

/**
 * Mengubah pohon AccessibilityNodeInfo menjadi daftar [ScreenNode] (urutan pre-order, indeks induk, kedalaman,
 * letak di layar). Dipisah dari layanan agar bisa diuji di emulator dengan pohon tampilan sungguhan.
 * Semua node yang diambil dilepas (recycle) setelah dibaca.
 */
object AccessibilityTreeReader {

    private class Pending(val node: AccessibilityNodeInfo, val parent: Int, val depth: Int)

    fun read(root: AccessibilityNodeInfo, window: Int, out: MutableList<ScreenNode>, maxNodes: Int = 2500, maxDepth: Int = 60) {
        val stack = ArrayDeque<Pending>()
        stack.addLast(Pending(root, -1, 0))
        val rect = Rect()
        while (stack.isNotEmpty()) {
            val item = stack.removeLast()
            val node = item.node
            try {
                if (out.size >= maxNodes) continue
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
                if (item.depth < maxDepth) {
                    // Anak dimasukkan terbalik agar diproses berurutan (pre-order).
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
}

/** recycle() hanya berarti di bawah Android 13; setelahnya no-op dan usang. */
@Suppress("DEPRECATION")
internal fun AccessibilityNodeInfo.recycleCompat() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        try {
            recycle()
        } catch (_: Exception) {
        }
    }
}
