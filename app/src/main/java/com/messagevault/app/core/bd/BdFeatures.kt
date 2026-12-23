package com.messagevault.app.core.bd

import java.util.Locale

/**
 * Mengubah satu pesan menjadi ciri-ciri untuk AI ([BdBrain]). Kelas ini dipakai apa adanya saat model dilatih
 * (tools/bd-ai) dan saat berjalan di HP, sehingga ciri-cirinya selalu sama.
 *
 * Nomor unit, jam, tanggal, nama yang disebut (@), dan nomor telepon diganti penanda umum lebih dulu:
 * AI menilai bentuk kalimatnya, bukan unit atau orangnya.
 */
object BdFeatures {
    const val DIM = 1 shl 15
    private const val MAX_TOKENS = 170

    class Prepared(
        /** Kata baku & penanda (#u unit, #j jam, #org sebutan, …). */
        val tokens: List<String>,
        /** Potongan teks asli untuk tiap token (untuk menjelaskan keputusan). */
        val surface: List<String>,
        val units: Int,
        val times: Int,
        val lines: Int,
        val question: Boolean,
        val labels: List<BdFilter.Field>
    ) {
        /** Isi pesan tanpa batas baris, untuk mengukur kemiripan dengan koreksi pengguna. */
        val content: List<String> get() = tokens.filter { it != NEW_LINE }

        /** Pesan yang sama tanpa kata ke-[index] (untuk mencari kata penentu). */
        fun without(index: Int) = Prepared(
            tokens.filterIndexed { i, _ -> i != index }, surface.filterIndexed { i, _ -> i != index }, units, times, lines, question, labels
        )
    }

    const val NEW_LINE = "#nl"

    /** Penanda sementara untuk sebutan "@nama" yang diapit tanda isolat (karakter pakai-sendiri Unicode). */
    private const val MARK = "\uE000"

    private val MENTION_ISOLATED = Regex("@[\\u2066-\\u2068][^\\u2069\\n]*\\u2069")
    private val MENTION = Regex("@\\s?~?\\s?(\\+?\\d[\\d\\s-]{6,}\\d|[\\p{L}\\d_.]+)")
    /** P2H = pemeriksaan harian oleh operator, P5M = pembicaraan lima menit: istilah berangka, bukan laporan mekanik. */
    private val P2H = Regex("\\bp\\s?2\\s?h\\b")
    private val P5M = Regex("\\bp\\s?5\\s?m\\b")
    private val URL = Regex("(https?://|www\\.)\\S+")
    private val SPEED = Regex("\\b\\d{1,3}([.,]\\d+)?\\s*(km\\s*/\\s*(jam|h|j)\\b|km\\s+(per\\s*)?jam\\b|kpj\\b|kph\\b|kmh\\b|kmj\\b)")
    private val PHONE = Regex("(?<!\\d)(\\+?62|0)\\s?8\\d[\\d\\s-]{6,12}\\d(?!\\d)")
    private val TIME_RANGE = Regex("(?<![\\d.:/,])([01]?\\d|2[0-4])\\s?[.:]\\s?[0-5]\\d\\s*(-|–|s/d|sd|sampai|sampe|to)\\s*([01]?\\d|2[0-4])\\s?[.:]\\s?[0-5]\\d(?!\\d)")
    private val DATE_NUM = Regex("(?<!\\d)\\d{1,2}\\s*[-/.,]\\s*\\d{1,2}\\s*[-/.,]\\s*(20)?\\d{2}(?!\\d)")
    private val DATE_TXT = Regex("(?<!\\d)\\d{1,2}\\s+(jan|feb|peb|mar|apr|mei|may|jun|jul|agu|agt|aug|sep|okt|oct|nov|nop|des|dec)[a-z]*\\.?,?(\\s+(20)?\\d{2}(?!\\d))?")
    private val TIME = Regex("(?<![\\d.:/,])([01]?\\d|2[0-4])\\s?[.:;]\\s?([0-5]\\d)(?![\\d]|[.:/]\\d)")
    private val KM_POST = Regex("\\bkm\\s*[.:]?\\s*\\d{1,2}([.,]\\d)?\\b(?!\\s*/)")
    private val HOUR_METER = Regex("\\b(hm|hour\\s*meter|hourmeter|odo|odometer)\\b(\\s*(awal|akhir|km))?[\\s:/=]*\\d{3,6}([.,]\\d+)?")
    private val MEASURE = Regex(
        "(?<![\\d#])\\d+([.,]\\d+)?\\s*(ton|liter|ltr|lt|l|pcs|pc|psi|bar|volt|v|cm|mm|meter|mtr|m|menit|mnt|jam|hari|orang|org|unit|rit|ret|ritase|trip|persen|%|x|kali|buah)(?![a-z])"
    )
    private val NUMBER = Regex("(?<![#\\w])\\d+([.,]\\d+)*")
    private val TOKEN = Regex("#[a-z]+|[a-z]+(?:['/-][a-z]+)*|\\?|\\+")
    private val LETTER_DIGIT = Regex("(?<=[a-z])(?=\\d)|(?<=\\d)(?=[a-z])")

    fun prepare(text: String?, extraUnitPrefixes: Collection<String> = emptyList()): Prepared {
        val raw = (text ?: "").replace(MENTION_ISOLATED, " $MARK ")
        val norm = BdFilter.normalize(raw).lowercase(Locale.ROOT)
        val labels = norm.split('\n').mapNotNull { BdFilter.labelOf(it) }.filter { it.second.isNotBlank() }.map { it.first }
        val question = norm.trimEnd().endsWith("?")
        var t = norm.replace("#", " ").replace('\u2019', '\'').replace('\u2018', '\'').replace(MARK, " #org ")
        var units = 0
        var times = 0
        t = P2H.replace(t, " cekharian ")
        t = P5M.replace(t, " briefing ")
        t = MENTION.replace(t, " #org ")
        t = URL.replace(t, " #tautan ")
        t = SPEED.replace(t, " #laju ")
        t = PHONE.replace(t, " #tlp ")
        t = HOUR_METER.replace(t, " #hm ")
        t = BdFilter.unitPatternFor(extraUnitPrefixes).replace(t) { units++; " #u " }
        t = TIME_RANGE.replace(t) { times += 2; " #j sampai #j " }
        t = DATE_NUM.replace(t, " #tgl ")
        t = DATE_TXT.replace(t, " #tgl ")
        t = TIME.replace(t) { times++; " #j " }
        t = KM_POST.replace(t, " #km ")
        t = MEASURE.replace(t) { m -> " #q " + m.groupValues[2] + " " }
        t = NUMBER.replace(t) { m -> if (m.value.length == 1) " #d " else " #n " }
        t = t.replace("%", " persen ")

        val tokens = ArrayList<String>()
        val surface = ArrayList<String>()
        var lines = 0
        for (line in t.split('\n')) {
            if (line.isBlank()) continue
            if (lines++ > 0) {
                tokens += NEW_LINE
                surface += ""
            }
            val words = ArrayList<Pair<String, String>>()
            for (m in TOKEN.findAll(line.replace(LETTER_DIGIT, " "))) {
                val w = m.value
                if (w.startsWith("#") || w == "?" || w == "+") {
                    words += w to w
                    continue
                }
                val canon = BdLexicon.canonical(w)
                if ((w.contains('/') || w.contains('-')) && !BdLexicon.isKnown(canon)) {
                    w.split('/', '-').filter { it.isNotEmpty() }.forEach { part -> words += BdLexicon.canonical(part) to part }
                } else {
                    words += canon to w
                }
            }
            var i = 0
            while (i < words.size) {
                val (a, sa) = words[i]
                val joined = if (i + 1 < words.size) BdLexicon.pair(a, words[i + 1].first) else null
                if (joined != null) {
                    // "over" + "heat" + … : hasil gabungan boleh digabung lagi dengan kata sesudahnya.
                    words[i + 1] = joined to (sa + " " + words[i + 1].second)
                } else {
                    tokens += a
                    surface += sa
                }
                i++
            }
            if (tokens.size >= MAX_TOKENS) break
        }
        return Prepared(tokens.take(MAX_TOKENS), surface.take(MAX_TOKENS), units, times, lines, question, labels)
    }

    /** Nomor ciri (0 until [DIM]), tanpa duplikat, terurut. */
    fun features(p: Prepared): IntArray {
        val out = HashSet<Int>()
        fun f(s: String) { out += hash(s) }

        val tokens = p.tokens
        val seq = ArrayList<String>(tokens.size + 2).apply { add("<s>"); addAll(tokens); add("</s>") }
        for (i in tokens.indices) {
            val w = tokens[i]
            f("w:$w")
            if (!w.startsWith("#") && w.length > 1 && !BdLexicon.isKnown(w) && '_' !in w) {
                // Kata di luar kosakata: potongan 3–4 huruf, supaya kata serumpun tetap terasa mirip.
                f("oov")
                val b = "^$w$"
                for (n in 3..4) for (k in 0..b.length - n) f("c:" + b.substring(k, k + n))
            }
        }
        for (i in 0 until seq.size - 1) f("b:${seq[i]} ${seq[i + 1]}")
        for (i in 0 until seq.size - 2) f("s:${seq[i]} ${seq[i + 2]}")
        tokens.firstOrNull()?.let { f("f:$it") }

        // Urutan makna: "#u ANGKUT TUJUAN" (DT … perdana RNI) berbeda dengan "#u KOMPONEN RUSAK" (DT … rem blong).
        val tags = ArrayList<String>()
        val counts = HashMap<BdLexicon.Group, Int>()
        for (w in tokens) {
            if (w == NEW_LINE) continue
            val groups = BdLexicon.groupsOf(w)
            groups.forEach { counts.merge(it, 1, Int::plus) }
            if (groups.isNotEmpty()) tags += groups.first().name else if (w.startsWith("#") || w == "?") tags += w
        }
        for (i in 0 until tags.size - 1) f("q:${tags[i]}>${tags[i + 1]}")
        for (i in 0 until tags.size - 2) f("t:${tags[i]}>${tags[i + 1]}>${tags[i + 2]}")
        tags.firstOrNull()?.let { f("qf:$it") }
        tags.lastOrNull()?.let { f("ql:$it") }
        val present = counts.keys.sorted()
        for ((g, n) in counts) {
            f("g:${g.name}")
            f("gc:${g.name}:${minOf(n, 3)}")
        }
        for (i in present.indices) for (j in i + 1 until present.size) f("gg:${present[i].name}&${present[j].name}")

        f("nu:${minOf(p.units, 3)}")
        f("nj:${minOf(p.times, 3)}")
        f("nl:" + bucket(p.lines, 1, 2, 4, 8))
        f("nw:" + bucket(tokens.size, 2, 4, 8, 15, 30))
        if (p.question) f("tanya")
        f("lb:" + minOf(p.labels.distinct().size, 5))
        p.labels.distinct().forEach { f("l:${it.name}") }
        return out.toIntArray().also { it.sort() }
    }

    private fun bucket(n: Int, vararg edges: Int): Int = edges.count { n > it }

    /** FNV-1a 32 bit, dilipat ke [DIM]. */
    private fun hash(s: String): Int {
        var h = -0x7ee3623b
        for (c in s) {
            h = h xor c.code
            h *= 0x01000193
        }
        h = h xor (h ushr 15)
        return h and (DIM - 1)
    }
}
