package com.messagevault.app.core.status

/** Pembuat pohon layar tiruan untuk menguji parser tanpa HP (data simulasi, bukan data WhatsApp asli). */
class ScreenTree(private val packageName: String = "com.whatsapp", private val capturedAt: Long) {
    private val nodes = ArrayList<ScreenNode>()

    fun add(
        parent: Int,
        cls: String,
        l: Int, t: Int, r: Int, b: Int,
        text: String? = null,
        desc: String? = null,
        id: String? = null,
        window: Int = if (parent >= 0) nodes[parent].window else 0,
        click: Boolean = false
    ): Int {
        val index = nodes.size
        val depth = if (parent < 0) 0 else nodes[parent].depth + 1
        nodes += ScreenNode(index, parent, depth, window, cls, id, text, desc, l, t, r, b, click)
        return index
    }

    fun build() = ScreenSnapshot(packageName, capturedAt, nodes.toList())

    companion object {
        const val TEXT = "android.widget.TextView"
        const val IMAGE = "android.widget.ImageView"
        const val GROUP = "android.widget.LinearLayout"
        const val FRAME = "android.widget.FrameLayout"
        const val LIST = "androidx.recyclerview.widget.RecyclerView"
    }
}
