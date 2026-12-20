package com.messagevault.app.core.status

import java.time.ZoneId
import java.util.Locale

/** Satu elemen layar hasil pembacaan Aksesibilitas (tanpa API Android, agar bisa diuji di JVM). */
data class ScreenNode(
    val index: Int,
    val parent: Int,
    val depth: Int,
    val window: Int,
    val className: String?,
    val viewId: String?,
    val text: String?,
    val description: String?,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val clickable: Boolean
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isImage: Boolean get() = className?.contains("Image", ignoreCase = true) == true
    val textOrNull: String? get() = text?.takeIf { it.isNotBlank() }
    val descriptionOrNull: String? get() = description?.takeIf { it.isNotBlank() }
}

data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

data class ScreenSnapshot(val packageName: String, val capturedAt: Long, val nodes: List<ScreenNode>) {
    val childrenOf: Map<Int, List<Int>> by lazy {
        nodes.filter { it.parent >= 0 }.groupBy({ it.parent }, { it.index })
    }

    fun node(index: Int): ScreenNode? = nodes.getOrNull(index)?.takeIf { it.index == index } ?: nodes.firstOrNull { it.index == index }

    /** Struktur (kelas, id, letak) tanpa teks; dipakai untuk mengenali perubahan layar. */
    fun structureHash(): Int = nodes.fold(17) { acc, n ->
        31 * acc + (n.className?.hashCode() ?: 0) * 7 + (n.viewId?.hashCode() ?: 0) + n.depth
    }

    /** Seperti [structureHash] ditambah letak & teks: sama hanya bila layar benar-benar diam (tidak bergulir). */
    fun layoutHash(): Int = nodes.fold(structureHash()) { acc, n ->
        var h = 31 * acc + n.left
        h = 31 * h + n.top
        h = 31 * h + n.right
        h = 31 * h + n.bottom
        31 * h + (n.text?.hashCode() ?: 0) + (n.description?.hashCode() ?: 0)
    }
}

/**
 * Mengenali dan membaca layar "Dilihat oleh" (daftar penonton Status milik pengguna) dari pohon Aksesibilitas.
 *
 * Prinsip:
 * - Hanya layar yang memiliki judul "Dilihat oleh"/"Viewed by" (atau kelanjutan sesi yang sama) yang dibaca.
 * - Baris penonton = wadah yang berisi tepat satu teks waktu dan satu nama, di bawah judul, di jendela yang sama.
 * - Yang tidak terbaca dibiarkan kosong (null), bukan ditebak.
 */
object StatusScreenParser {

    sealed interface Result {
        data class ViewerList(
            val headerFound: Boolean,
            val headerWindow: Int?,
            val reportedTotal: Int?,
            val postedText: String?,
            val postedAt: Long?,
            val postedPrecision: TimeExpressionParser.Precision?,
            val viewers: List<ViewerRow>,
            /** true jika setidaknya satu tanda "suka" (hati) terbaca di layar ini. */
            val likeSignalSeen: Boolean
        ) : Result

        data class MyStatusList(val items: List<MyStatusItem>) : Result

        data object NotStatusScreen : Result
    }

    data class ViewerRow(
        val name: String,
        val timeText: String,
        val viewedAt: Long?,
        val precision: TimeExpressionParser.Precision?,
        /** true = tanda suka terbaca; false = layar menampilkan tanda suka untuk orang lain tetapi tidak untuk baris ini; null = tidak diketahui. */
        val liked: Boolean?,
        val avatar: Bounds?
    )

    data class MyStatusItem(val postedText: String, val postedAt: Long?, val views: Int?)

    private val HEADER = Regex(
        """^(dilihat oleh|viewed by|visto por|vu par|gesehen von|visualizzato da|visualizado por|görüntüleyen|просмотрено)\s*[:：]?\s*\(?\s*(\d{1,5})?\s*\)?$"""
    )
    private val VIEWS = Regex("""^(\d{1,5})\s*(?:views?|kali dilihat|dilihat|tayangan|visualizaciones|visualizações|aufrufe|vues|visualizzazioni)$""")
    private val VIEWS_PREFIX = Regex("""^(?:dilihat|views?)\s*:?\s*(\d{1,5})$""")
    private val DIGITS = Regex("""^\d{1,5}$""")
    private val LIKED = Regex("""(disukai|menyukai|\bsuka\b|\bliked\b|likes? this|me gusta|curtiu|gefällt|aime|piace|❤|♥|💚)""")
    private val PROFILE_PREFIX = Regex("""^(foto profil|profile photo|profile picture|foto de perfil)\s*(dari|of|de)?\s*""")

    private val SELF_ANCHORS = setOf(
        "status saya", "my status", "anda", "you", "mi estado", "meu status", "mein status", "mon statut", "il mio stato"
    )

    /** Label antarmuka umum yang tidak boleh dianggap nama penonton. */
    private val UI_WORDS = setOf(
        "balas", "reply", "teruskan", "forward", "hapus", "delete", "bagikan", "share", "suka", "like", "lainnya", "more",
        "info", "edit", "kirim", "send", "kembali", "back", "tutup", "close", "status", "pembaruan", "updates",
        "privasi status", "status privacy", "sembunyikan", "hide", "unduh", "download", "simpan", "save", "salin", "copy",
        "lihat semua", "see all", "teruskan ke", "forward to", "sebut", "mention", "bisukan", "mute", "laporkan", "report",
        "opsi lainnya", "more options", "navigasi naik", "navigate up", "cari", "search", "kamera", "camera"
    ) + SELF_ANCHORS

    fun normalized(text: String?): String = TimeExpressionParser.normalize(text.orEmpty())

    fun isHeader(text: String?): Boolean = text != null && HEADER.matches(normalized(text))

    fun isViewsText(text: String?): Boolean {
        val t = normalized(text)
        return VIEWS.matches(t) || VIEWS_PREFIX.matches(t)
    }

    /** Teks yang aman ditampilkan apa adanya di rekaman kalibrasi (bukan data pribadi). */
    fun isNonPersonal(text: String?): Boolean {
        if (text.isNullOrBlank()) return true
        val t = normalized(text)
        return isHeader(t) || isViewsText(t) || TimeExpressionParser.isTimeLike(t) || DIGITS.matches(t) || t in UI_WORDS ||
            t.all { !it.isLetterOrDigit() }
    }

    private fun isNameCandidate(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = normalized(text)
        if (t.length > 80) return false
        if (TimeExpressionParser.isTimeLike(t) || isHeader(t) || isViewsText(t) || DIGITS.matches(t)) return false
        if (t in UI_WORDS) return false
        return t.any { it.isLetterOrDigit() }
    }

    /**
     * @param continuingWindow jika sesi "Dilihat oleh" sedang berlangsung tetapi judulnya sudah tergulir keluar layar,
     *   indeks jendela yang sama; baris dibaca hanya dari jendela itu.
     */
    fun parse(snapshot: ScreenSnapshot, zone: ZoneId, continuingWindow: Int? = null): Result {
        val nodes = snapshot.nodes
        if (nodes.isEmpty()) return Result.NotStatusScreen
        val now = snapshot.capturedAt

        // Judul bisa muncul dua kali (ikon mata di layar Status + judul lembar daftar); pilih yang memiliki
        // paling banyak teks waktu di bawahnya, lalu utamakan teks dibanding deskripsi.
        val header = nodes.filter { isHeader(it.textOrNull) || isHeader(it.descriptionOrNull) }
            .maxWithOrNull(
                compareBy<ScreenNode>({ h ->
                    nodes.count { n -> n.window == h.window && n.top >= h.bottom - 2 && TimeExpressionParser.isTimeLike(n.textOrNull ?: n.descriptionOrNull) }
                }, { h -> if (isHeader(h.textOrNull)) 1 else 0 })
            )
        val window = header?.window ?: continuingWindow
        if (window == null) {
            val mine = parseMyStatusList(snapshot, zone)
            return if (mine.isNotEmpty()) Result.MyStatusList(mine) else Result.NotStatusScreen
        }

        val reported = header?.let { reportedCount(snapshot, it) }
        val headerBottom = if (header != null) header.bottom - 2 else Int.MIN_VALUE
        val headerTop = header?.top ?: Int.MIN_VALUE

        val rows = LinkedHashMap<String, ViewerRow>()
        val usedTimeNodes = HashSet<Int>()
        val timeNodes = nodes.filter { n ->
            n.window == window && n.top >= headerBottom && TimeExpressionParser.isTimeLike(n.textOrNull ?: n.descriptionOrNull)
        }
        var likeSeen = false
        val pending = ArrayList<Pair<ViewerRow, Boolean>>()
        for (timeNode in timeNodes) {
            val row = rowFor(snapshot, timeNode, header) ?: continue
            usedTimeNodes += timeNode.index
            val timeText = (timeNode.textOrNull ?: timeNode.descriptionOrNull).orEmpty().trim()
            val parsed = TimeExpressionParser.parse(timeText, now, zone)
            val liked = row.likeNode
            if (liked) likeSeen = true
            pending += ViewerRow(
                name = row.name,
                timeText = timeText,
                viewedAt = parsed?.epochMillis,
                precision = parsed?.precision,
                liked = if (liked) true else null,
                avatar = row.avatar
            ) to liked
        }
        // Cadangan: baris yang nama & waktunya digabung dalam satu deskripsi ("Budi, Hari ini 10.23").
        if (pending.isEmpty()) {
            for (n in nodes) {
                if (n.window != window || n.top < headerBottom) continue
                val combined = n.descriptionOrNull ?: continue
                val cut = combined.lastIndexOf(',')
                if (cut <= 0) continue
                val name = combined.substring(0, cut).trim()
                val timeText = combined.substring(cut + 1).trim()
                if (!TimeExpressionParser.isTimeLike(timeText) || !isNameCandidate(name)) continue
                val parsed = TimeExpressionParser.parse(timeText, now, zone)
                pending += ViewerRow(name, timeText, parsed?.epochMillis, parsed?.precision, null, null) to false
            }
        }
        for ((row, likedSignal) in pending) {
            val key = normalized(row.name)
            if (key in rows) continue
            // Jika layar menampilkan tanda suka untuk sebagian orang, baris tanpa tanda = tidak menyukai.
            rows[key] = if (likeSeen && !likedSignal) row.copy(liked = false) else row
        }

        val posted = findPostedTime(snapshot, window, headerTop, usedTimeNodes, zone)
        return Result.ViewerList(
            headerFound = header != null,
            headerWindow = window,
            reportedTotal = reported,
            postedText = posted?.first,
            postedAt = posted?.second?.epochMillis,
            postedPrecision = posted?.second?.precision,
            viewers = rows.values.toList(),
            likeSignalSeen = likeSeen
        )
    }

    private class RowMatch(val name: String, val avatar: Bounds?, val likeNode: Boolean)

    private fun rowFor(snapshot: ScreenSnapshot, timeNode: ScreenNode, header: ScreenNode?): RowMatch? {
        var current = timeNode.parent
        var climbed = 0
        while (current >= 0 && climbed < 5) {
            val subNodes = subtree(snapshot, current).mapNotNull { snapshot.node(it) }
            if (header != null && subNodes.any { it.index == header.index }) return null
            val timeCount = subNodes.count { TimeExpressionParser.isTimeLike(it.textOrNull ?: it.descriptionOrNull) }
            if (timeCount > 1) return null
            val names = subNodes.filter { it.index != timeNode.index && isNameCandidate(it.textOrNull) }
            val nameNode = names.minWithOrNull(compareBy<ScreenNode>({ it.top }, { it.left }))
            val name = nameNode?.textOrNull?.trim()
                ?: subNodes.firstOrNull { it.index != timeNode.index && isNameCandidate(stripProfilePrefix(it.descriptionOrNull)) }
                    ?.let { stripProfilePrefix(it.descriptionOrNull)?.trim() }
            if (!name.isNullOrBlank()) {
                // Perluas ke wadah baris penuh (foto profil & ikon suka biasanya bersaudara dengan blok teks),
                // selama wadah itu masih berisi tepat satu waktu dan tidak menelan baris lain.
                var rowRoot = current
                var up = snapshot.node(current)?.parent ?: -1
                var extra = 0
                while (up >= 0 && extra < 2) {
                    val wider = subtree(snapshot, up).mapNotNull { snapshot.node(it) }
                    if (header != null && wider.any { it.index == header.index }) break
                    if (wider.count { TimeExpressionParser.isTimeLike(it.textOrNull ?: it.descriptionOrNull) } != 1) break
                    if (wider.count { it.index != timeNode.index && isNameCandidate(it.textOrNull) } > names.size) break
                    rowRoot = up
                    up = snapshot.node(up)?.parent ?: -1
                    extra++
                }
                val rowNodes = subtree(snapshot, rowRoot).mapNotNull { snapshot.node(it) }
                val anchorLeft = nameNode?.left ?: timeNode.left
                val avatar = rowNodes.firstOrNull { n ->
                    n.isImage && n.width in 24..480 && n.height in 24..480 && n.right <= anchorLeft + 8 &&
                        kotlin.math.abs(n.width - n.height) <= maxOf(n.width, n.height) * 0.3
                }?.let { Bounds(it.left, it.top, it.right, it.bottom) }
                val like = rowNodes.any { n ->
                    val shortText = n.textOrNull
                    n.index != timeNode.index && n.index != nameNode?.index &&
                        (LIKED.containsMatchIn(normalized(n.descriptionOrNull)) ||
                            (shortText != null && shortText.length <= 3 && LIKED.containsMatchIn(normalized(shortText))))
                }
                return RowMatch(name, avatar, like)
            }
            current = snapshot.node(current)?.parent ?: -1
            climbed++
        }
        return null
    }

    private fun stripProfilePrefix(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val lower = text.lowercase(Locale.ROOT)
        val m = PROFILE_PREFIX.find(lower) ?: return text
        return if (m.range.first == 0) text.substring(m.range.last + 1).trim().ifEmpty { null } else text
    }

    private fun subtree(snapshot: ScreenSnapshot, root: Int, limit: Int = 200): List<Int> {
        val out = ArrayList<Int>()
        val stack = ArrayDeque<Int>()
        stack.addLast(root)
        while (stack.isNotEmpty() && out.size < limit) {
            val i = stack.removeLast()
            out += i
            snapshot.childrenOf[i]?.let { kids -> for (k in kids.asReversed()) stack.addLast(k) }
        }
        return out
    }

    private fun reportedCount(snapshot: ScreenSnapshot, header: ScreenNode): Int? {
        val label = header.textOrNull ?: header.descriptionOrNull
        HEADER.matchEntire(normalized(label))?.groupValues?.getOrNull(2)?.toIntOrNull()?.let { return it }
        // Angka terpisah di baris yang sama dengan judul.
        return snapshot.nodes.firstOrNull { n ->
            n.index != header.index && n.window == header.window && DIGITS.matches(normalized(n.textOrNull)) &&
                n.top < header.bottom && n.bottom > header.top
        }?.textOrNull?.trim()?.toIntOrNull()
    }

    private fun findPostedTime(
        snapshot: ScreenSnapshot,
        listWindow: Int,
        headerTop: Int,
        used: Set<Int>,
        zone: ZoneId
    ): Pair<String, TimeExpressionParser.Parsed>? {
        val candidates = snapshot.nodes.filter { n ->
            n.index !in used &&
                (n.window != listWindow || n.bottom <= headerTop) &&
                TimeExpressionParser.isTimeLike(n.textOrNull ?: n.descriptionOrNull)
        }
        if (candidates.isEmpty()) return null
        val anchors = snapshot.nodes.filter { normalized(it.textOrNull ?: it.descriptionOrNull) in SELF_ANCHORS }
        val chosen = if (anchors.isNotEmpty()) {
            candidates.minByOrNull { c ->
                anchors.filter { it.window == c.window }.minOfOrNull { a -> kotlin.math.abs(a.top - c.top) + kotlin.math.abs(a.left - c.left) / 4 }
                    ?: Int.MAX_VALUE
            }
        } else {
            candidates.minByOrNull { it.top }
        } ?: return null
        val text = (chosen.textOrNull ?: chosen.descriptionOrNull).orEmpty().trim()
        val parsed = TimeExpressionParser.parse(text, snapshot.capturedAt, zone) ?: return null
        return text to parsed
    }

    /** Daftar "Status saya": baris berisi waktu unggah + jumlah dilihat. */
    private fun parseMyStatusList(snapshot: ScreenSnapshot, zone: ZoneId): List<MyStatusItem> {
        val items = ArrayList<MyStatusItem>()
        val viewsNodes = snapshot.nodes.filter { isViewsText(it.textOrNull ?: it.descriptionOrNull) }
        for (v in viewsNodes) {
            var current = v.parent
            var climbed = 0
            while (current >= 0 && climbed < 4) {
                val sub = subtree(snapshot, current).mapNotNull { snapshot.node(it) }
                val times = sub.filter { TimeExpressionParser.isTimeLike(it.textOrNull ?: it.descriptionOrNull) }
                if (times.size == 1) {
                    val timeText = (times[0].textOrNull ?: times[0].descriptionOrNull).orEmpty().trim()
                    val viewsLabel = normalized(v.textOrNull ?: v.descriptionOrNull)
                    val count = (VIEWS.matchEntire(viewsLabel) ?: VIEWS_PREFIX.matchEntire(viewsLabel))?.groupValues?.get(1)?.toIntOrNull()
                    items += MyStatusItem(timeText, TimeExpressionParser.parse(timeText, snapshot.capturedAt, zone)?.epochMillis, count)
                    break
                }
                if (times.size > 1) break
                current = snapshot.node(current)?.parent ?: -1
                climbed++
            }
        }
        return items.distinctBy { it.postedText }
    }
}
