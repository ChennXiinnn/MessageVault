package com.messagevault.app.core.bd

/**
 * Jam mulai dan jam selesai di kalimat bebas. "selesai 16.15" = jam selesai, "mulai 08.15" = jam mulai, "08.15 s/d 10.40" = keduanya, dan
 * "stop jam 08.15 rem blong" = unitnya berhenti, jadi BD mulai. Aturannya sama dengan alat Base Control dan website.
 */
internal object BdTimes {
    /** [done] = jam selesainya ditulis dengan kata selesai ("selesai jam 10.40"), jadi pekerjaannya sudah selesai. */
    class Roles(val start: String?, val finish: String?, val done: Boolean)

    private val HIT = Regex(
        "(?:\\b(belum\\s+)?(mulai|start|dari|sejak|berhenti|brenti|selesai|finish|finis|stop|beres|kelar|done|sampai|sampe|hingga|s\\s*/\\s*d|sd|bd|breakdown|ready|rfu)\\b[\\s:.,=]*|([-–])\\s*)?" +
            "(?:\\b(?:jam|pukul|pkl)\\b[\\s:.]*|@\\s*)?(?<![\\d.:/])\\b([01]?\\d|2[0-3])[.:;]([0-5]\\d)\\b(?![.:/]\\d)(?:\\s*(?:wita|wib|wit)\\b)?"
    )
    private val STARTS = setOf("mulai", "start", "dari", "sejak", "bd", "breakdown", "berhenti", "brenti")
    private val ENDS = setOf("selesai", "finish", "finis", "beres", "kelar", "done", "ready", "rfu")
    private val DONE = setOf("selesai", "finish", "finis", "beres", "kelar", "done")
    private val UNTIL = setOf("sampai", "sampe", "hingga", "s/d", "sd")
    private val NEAR = Regex("^\\W*(?:(?:sudah|sdh|udah|telah|unit(?:nya)?|baru)\\s+)*(?:ready|rfu|selesai|finish|beres|kelar|done|siap|normal)\\b")
    private val END_WORD = Regex("\\b(?:selesai|finish|finis|beres|kelar|done|ready|rfu)\\b")

    /** "lampu stop jam 22.23": stop di sini nama lampunya. */
    private val LAMP = Regex("\\b(?:lampu|lamp|light|emergency|emergensi|switch|tombol)\\s*$")

    /** "tyre pos 9.10", "add oli 2.50 liter": angka biasa, bukan jam. */
    private val NUMBER_BEFORE = Regex("\\b(?:pos|posisi|position|no|nomor|nomer|ban|tyre|tire|spring|per)\\s*\\.?\\s*$")
    private val NUMBER_AFTER = Regex("^\\s*(?:v|volt|bar|psi|l|ltr|liter|lt|mm|cm|mtr|meter|kg|ton|pcs|%)(?![a-z])")
    private val HOUR = Regex("jam|pukul|pkl|@")
    private val COMMA_END = Regex("[,;.!]\\s*$")
    private val COMMA_START = Regex("^\\s*[,;.!]")
    private val WORDS = Regex("[a-z]{2,}(?:'[a-z]+)?")

    private class Hit(val from: Int, val to: Int, val notYet: Boolean, val word: String, val dash: Boolean, val hour: Int, val minute: Int) {
        /** 's' = mulai, 'f' = selesai, null = belum tahu, ' ' = tidak dipakai. */
        var role: Char? = null
        val text get() = "%02d.%02d".format(hour, minute)
    }

    /** Letak kerusakan pertama: "blong", dan yang baru jelas bila dua kata digabung ("low power", "tidak bisa"). */
    private fun damageAt(text: String): Int? {
        val words = WORDS.findAll(text).toList()
        val keys = words.map { BdLexicon.canonical(it.value) }
        for (i in words.indices) {
            val joined = keys.getOrNull(i + 1)?.let { BdLexicon.pair(keys[i], it) }
            if (BdLexicon.Group.RUSAK in BdLexicon.groupsOf(keys[i]) || joined != null && BdLexicon.Group.RUSAK in BdLexicon.groupsOf(joined)) return words[i].range.first
        }
        return null
    }

    internal fun damaged(text: String): Boolean = damageAt(text) != null || BdWriting.weak(text)

    /** Ada pekerjaan atau kata selesai: "ganti hose", "sudah nyala". */
    internal fun worked(text: String): Boolean = END_WORD.containsMatchIn(text) || WORDS.findAll(text).any { m -> BdLexicon.canonical(m.value).let { it == "sudah" || BdLexicon.Group.KERJA in BdLexicon.groupsOf(it) } }
    private fun ready(text: String): Boolean = END_WORD.containsMatchIn(text) || BdFilter.statusIn(text) == BdStatus.RFU

    /** "ready per jam 10.40", "bd per 08.15": kata depan. */
    private val PER = Regex("\\bper\\s+(?=(?:jam|pukul|pkl)\\b|\\d{1,2}[.:;]\\d{2}\\b)")

    /** [written] huruf kecil. [fit] = status kalimatnya sudah Ready. [sent] = menit pesannya dikirim (0–1439). */
    fun of(written: String, fit: Boolean, sent: Int?): Roles {
        val text = PER.replace(written, "")
        val hits = ArrayList<Hit>()
        for (m in HIT.findAll(text)) {
            val word = m.groupValues[2]
            if (word.isEmpty() && !HOUR.containsMatchIn(m.value) && (NUMBER_BEFORE.containsMatchIn(text.substring(0, m.range.first)) || NUMBER_AFTER.containsMatchIn(text.substring(m.range.last + 1)))) continue
            val lamp = word == "stop" && LAMP.containsMatchIn(text.substring(0, m.range.first))
            // "sudah ready, jam 08.15 rem blong": jamnya ikut kerusakan di belakangnya, bukan kata ready di depan koma.
            val loose = m.groupValues[1].isEmpty() && (word == "ready" || word == "rfu") && ',' in m.value && damaged(text.substring(m.range.last + 1))
            hits += Hit(
                m.range.first + if (loose) word.length else 0, m.range.last + 1, m.groupValues[1].isNotEmpty(), if (lamp || loose) "" else word.filterNot { it == ' ' },
                m.groupValues[3].isNotEmpty(), m.groupValues[4].toInt(), m.groupValues[5].toInt()
            )
        }
        if (hits.isEmpty()) return Roles(null, null, false)
        hits.forEachIndexed { k, x ->
            val y = hits.getOrNull(k + 1)
            val between = y?.let { text.substring(x.to, maxOf(x.to, it.from)).trim() }
            // "rfu 08.15 - 10.40", "08.15 s/d 10.40", "08.15 ke 10.40"
            if (!x.notYet && y != null && !y.notYet && x.role == null && (between!!.isEmpty() && (y.dash || y.word in UNTIL) || between == "ke" && y.word.isEmpty())) {
                x.role = 's'
                y.role = 'f'
            }
            if (x.role != null) return@forEachIndexed
            val before = text.substring(0, x.from)
            val after = text.substring(x.to)
            val late = sent?.let { Math.floorMod(it - (x.hour * 60 + x.minute), 1440) }
            val long = late != null && late > SOON && late < 1200
            val begun = hits.take(k).any { it.role == 's' }
            val ended = hits.any { it !== x && (it.role == 'f' || it.word in ENDS) }
            x.role = when {
                x.word in STARTS -> 's'
                x.word == "stop" -> if (begun || fit && !ended && (if (ready(before)) !(long && damaged(after)) else !ready(after))) 'f' else 's'
                x.word.isNotEmpty() || x.dash && k > 0 && text.substring(hits[k - 1].to, x.from).isBlank() -> 'f'
                !fit -> if (begun) ' ' else 's'
                begun || hits.any { it.role == 's' } -> 'f'
                // Jam selesainya sudah disebut di tempat lain: "rem blong jam 08.15, ready jam 10.40".
                ended -> 's'
                y != null -> if (NEAR.containsMatchIn(after)) 'f' else 's'
                ready(before) -> if (long && damaged(after)) 's' else 'f'
                else -> if (ready(after) && ofDamage(before, after, late, long)) 's' else 'f'
            }
        }
        val start = hits.firstOrNull { !it.notYet && it.role == 's' }
        val finish = hits.firstOrNull { !it.notYet && it.role == 'f' }
        return Roles(start?.text, finish?.text, finish != null && finish.word in DONE)
    }

    /** Kabar siap biasanya dikirim tidak lama sesudah unitnya siap. */
    private const val SOON = 30

    /**
     * Satu jam saja di kabar siap. "rem blong jam 08.15, sudah ready" dan "jam 08.15 rem blong, sudah ready": jamnya ikut kerusakannya.
     * "rem blong, jam 10.40 sudah ready": jam siapnya. Yang masih bisa dua arti dilihat dari jam pesannya.
     */
    private fun ofDamage(before: String, after: String, late: Int?, long: Boolean): Boolean {
        if (damaged(before)) {
            val a = COMMA_END.containsMatchIn(before)
            val b = COMMA_START.containsMatchIn(after)
            return if (a != b) b else long
        }
        val at = damageAt(after) ?: return false
        return BdFilter.statusIn(after.substring(0, at)) != BdStatus.RFU && (late == null || long)
    }
}
