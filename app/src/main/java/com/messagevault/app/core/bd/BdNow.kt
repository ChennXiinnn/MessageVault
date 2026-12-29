package com.messagevault.app.core.bd

import java.time.Instant
import java.time.ZoneId

/**
 * "Ready per jam sekarang": jam kejadiannya adalah jam pesannya dikirim. Di lapangan ditulis macam-macam ("perjam skrg", "prjam skrng",
 * "jam ini"). Alat Base Control hanya membaca jam berangka, jadi di teks salinannya kata itu ditulis sebagai jam.
 *
 * Hanya berlaku bila kalimatnya tentang status unit. "DT 901 RNI per jam sekarang" tetap info ritase.
 */
object BdNow {
    private const val HOUR = "(?:jam|jm|pukul|pkl)"
    private const val EDGE = "(?<![\\p{L}\\d])"
    private const val END = "(?![\\p{L}\\d])"
    private const val CLOSE = "(?=\\s*(?:$|[\\n.,!]|(?:pak|bos|bang|min|ndan|komandan|gan|bu)$END))"

    /** Kelompok pertama yang terisi adalah kata "sekarang"-nya; ejaannya dinilai [isNow]. */
    private val PHRASE = Regex(
        // "per jam sekarang", "prjam skrg", "jam saat ini", "per skrg"
        "$EDGE(?:(?:per|pr|pada|pas|di|mulai|sejak|dari)\\s*)?(?:per|pr)?$HOUR\\s*(saat\\s+ini|[a-z]{3,9})(?:\\s+ini)?$END|${EDGE}per\\s?(s[a-z]{2,8})$END|" +
            // "ready sekarang", "skrg sudah ready"
            "(?<=ready|rfu)\\s(s[a-z]{2,8})$CLOSE|(?<=^|\\n)(s[a-z]{2,8})(?=\\s(?:(?:sudah|sdh|udah|dah)\\s)?(?:ready|rfu)$END)"
    )

    /** Isian "Finish : sekarang". */
    private val LABELED = Regex("^\\s*(?:(?:per|pr)\\s*)?(?:$HOUR\\s*)?(saat\\s+ini|s[a-z]{2,8})(?:\\s+ini)?\\s*[.,]*\\s*$")
    private val FINISH = Regex("\\b(?:ready|rfu|selesai|finish|stop|done|beres|kelar)\\b")
    private val START = Regex("\\b(?:mulai|start|bd|breakdown|break\\s+down|rusak|berhenti)\\b")
    private val WORD = Regex("[a-z]+")
    private val DONE = setOf("ready", "rfu", "selesai", "beres", "finish", "done")

    /** "per" di "ready per jam 08.40" adalah kata depan, bukan per (suspensi). "patah per jam 08.40" memang pegasnya. */
    private val PER = Regex("(?<!\\b(?:patah|putus|lepas|copot|retak|bengkok|ganti|pasang|daun|anak|baut|klem|las|cek)\\s)${EDGE}per(?=\\s*$HOUR$END)")

    /** "sekarang" tanpa huruf hidupnya: "skrg", "sekrg", "skarang" semuanya sama. */
    private val NOW = setOf("skrng", "skrg", "skrn", "skr", "skg", "skrngg")

    private fun isNow(m: MatchResult): Boolean = m.groupValues.drop(1).first { it.isNotEmpty() }.let { w -> w == "ini" || w.startsWith("saat") || w.filter { it !in "aiueo" } in NOW }

    /** Statusnya menurut kata di kalimatnya, termasuk yang salah ketik ("redy"). */
    private fun statusOf(text: String): BdStatus? = BdFilter.statusIn(text) ?: when {
        FINISH.containsMatchIn(text) || WORD.findAll(text).any { BdLexicon.canonical(it.value) in DONE } -> BdStatus.RFU
        START.containsMatchIn(text) -> BdStatus.BD
        else -> null
    }

    class Found(
        /** Letak kata-katanya di teks asli. */
        val range: IntRange,
        /** Letaknya di [BdText.norm]. */
        val norm: IntRange,
        /** Tulisan aslinya, "per jam sekarang". */
        val written: String,
        val status: BdStatus,
        /** Kata yang ditambahkan supaya jelas itu jam mulai atau jam selesai; kosong bila sudah tertulis di depannya. */
        internal val cue: String
    )

    fun find(text: String?): List<Found> {
        if (text.isNullOrEmpty() || !HINT.containsMatchIn(text)) return emptyList()
        return find(BdText.of(text))
    }

    private val HINT = Regex("(?i)s[a-z]?[kr]|ini")

    internal fun find(bd: BdText): List<Found> {
        val norm = bd.norm
        val out = ArrayList<Found>()
        var from = 0
        for (line in norm.split('\n')) {
            val start = from
            from += line.length + 1
            val label = BdFilter.labelOf(line)?.first?.takeIf { it == BdFilter.Field.START || it == BdFilter.Field.FINISH }
            if (label != null) {
                val at = BdFilter.separatorOf(line)!!.second
                if (LABELED.matchEntire(line.substring(at))?.let(::isNow) == true) {
                    val a = (at until line.length).first { line[it] != ' ' }
                    val b = line.trimEnd().length
                    out += Found(bd.range(start + a, start + b), start + a until start + b, bd.slice(start + a, start + b), if (label == BdFilter.Field.FINISH) BdStatus.RFU else BdStatus.BD, "")
                }
                continue
            }
            for (m in PHRASE.findAll(line)) {
                if (!isNow(m)) continue
                val a = m.range.first + m.value.indexOfFirst { it != ' ' }
                val b = m.range.last + 1
                // "per jam sekarang" yang berdiri sendiri di satu baris melanjutkan baris di atasnya.
                val alone = line.removeRange(m.range).none { it.isLetterOrDigit() }
                val about = if (alone) norm else line
                val status = statusOf(about) ?: continue
                if (status == BdStatus.RUNNING || status == BdStatus.CONTINUE) continue
                val before = line.substring(0, a)
                val cue = when {
                    status == BdStatus.RFU -> if (FINISH.containsMatchIn(before)) "" else "selesai "
                    else -> if (START.containsMatchIn(before)) "" else "mulai "
                }
                out += Found(bd.range(start + a, start + b), start + a until start + b, bd.slice(start + a, start + b), status, cue)
            }
        }
        return out
    }

    /** [text] dengan "per jam sekarang" ditulis "jam 08.45"; null bila tidak ada. */
    fun replace(text: String?, clock: String): Pair<String, List<Found>>? {
        val found = find(text)
        if (found.isEmpty()) return null
        val out = StringBuilder(text!!)
        for (f in found.asReversed()) out.replace(f.range.first, f.range.last + 1, f.cue + "jam " + clock)
        return out.toString() to found
    }

    /** Bagian yang bukan isi laporan: "per jam sekarang", dan "per" di depan jam. */
    internal fun noise(norm: String, found: List<Found>): List<IntRange> = found.map { it.norm } + PER.findAll(norm).map { it.range } + BdWriting.noise(norm)

    fun clock(at: Long, zone: ZoneId): String = Instant.ofEpochMilli(at).atZone(zone).let { "%02d.%02d".format(it.hour, it.minute) }
}
