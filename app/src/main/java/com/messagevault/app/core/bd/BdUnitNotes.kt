package com.messagevault.app.core.bd

import java.util.Locale

/** Satu keterangan tentang satu unit di pesan grup: tempatnya, HM-nya, atau keduanya. */
data class BdUnitNote(
    val unit: String,
    val place: String? = null,
    /** Baru menuju ke sana ("DT 901 ke quarry"), belum tentu sudah sampai. */
    val heading: Boolean = false,
    val hm: Double? = null,
    /** Tulisan aslinya bila angkanya dibaca lain: "615001" yang titiknya tidak ditulis. */
    val hmTyped: String? = null
)

/**
 * Membaca posisi dan HM unit dari pesan grup, juga yang bukan laporan kerusakan: "DT 901 parkiran timur", "Quarry: DT 901, 904", "EX 950 HM 1574.0",
 * atau daftar HM satu shift. Yang diminta ("tolong DT 901 geser ke quarry") atau ditanyakan bukan keterangan posisi, jadi tidak dicatat.
 */
object BdUnitNotes {
    private val ASKING = Regex("\\?|\\b(?:di ?mana|mana|dmn|dimna|kemana|berapa)\\b")
    private val WANTED = Regex("\\b(?:tolong|mohon|minta|tlg|jangan|jgn|harap|rencana|plan|mau|akan|nanti|besok|arahkan|suruh|pindahkan|kirim|bawa|siapkan)\\b")

    /** Yang boleh ada di antara tempat dan unit sesudahnya: "Workshop : DT 901", "di CE 3 ada DT 901". */
    private val LINK = Regex("(?:\\W|\\b(?:ada|unit|dan|yaitu|yakni|isi|untuk|utk|sekarang|skrg|terdapat|standby|stby)\\b)*")

    /** Unit-unit yang disebut sekaligus: "DT 901, 904 dan 905". */
    private val TOGETHER = Regex("(?:[\\s,&+/.-]|\\b(?:dan|sama|serta|dgn|dengan)\\b)*")
    private val HM = Regex("\\bhm(?:\\s*/\\s*km)?\\b\\s*(?:unit|awal|akhir|terakhir|sekarang|skrg|terkini|nya)?\\s*[:=<>~-]*\\s*(\\d[\\d.,]*\\d|\\d)")
    private val HM_WORD = Regex("\\bhm\\b")
    private val NUMBER = Regex("(?<![\\d.,:/])\\d[\\d.,]*\\d(?![\\d:/])")
    private val TO = setOf("ke", "menuju", "otw", "arah", "to", "tujuan")
    private val FROM = setOf("dari", "dr", "from", "eks", "ex")
    private val AT = setOf("di", "posisi", "lokasi", "area", "standby", "stby", "stanby", "parkir", "pos", "sampai", "tiba", "masuk", "at", "stay")
    private val LIST_TYPE = Regex("^\\W*(?:\\p{L}+\\W+){0,3}?(dt|adt|ex|exa|exca|dozer|grader|dump ?truck)\\b(?!\\W*\\d)[^\\d]{0,40}$")
    private val LEADING_NUMBER = Regex("^\\W*(\\d{3,5})\\b(?![.,:]\\d)")

    private class Unit(val code: String, val from: Int, val to: Int)
    private class Token(val text: String, val from: Int, val to: Int)
    private class Spot(val name: String, val heading: Boolean, val from: Int, val to: Int)

    /**
     * [units] = unit yang sudah dibaca penyaring, [lastHm] = HM terakhir yang diketahui untuk memeriksa titik yang tertinggal, dan [sheets] = lembar
     * laporannya bila pesannya laporan (isiannya lebih teliti daripada bacaan per baris).
     */
    fun read(
        text: String, extra: Collection<String> = emptyList(), knowledge: BdKnowledge? = null, places: BdPlaces? = null, sheets: List<BdSheet> = emptyList(), lastHm: (String) -> Double? = { null }
    ): List<BdUnitNote> {
        val fromReport = sheets.mapNotNull { s ->
            val code = s.unit?.code ?: return@mapNotNull null
            val place = s[BdPart.LOKASI]?.takeIf { it.sure }?.value
            note(code, place?.let { places?.name(it) ?: tidy(it) }, false, s[BdPart.HM]?.value, lastHm)
        }
        if (fromReport.isEmpty()) return written(text, extra, knowledge, places, lastHm)
        // Yang belum terbaca pasti di lembarnya dilengkapi dari kalimatnya; unit lain di kalimat itu bukan yang dilaporkan.
        val plain = if (fromReport.all { it.place != null && it.hm != null }) emptyMap() else written(text, extra, knowledge, places, lastHm).associateBy { it.unit }
        return fromReport.map { n ->
            val w = plain[n.unit] ?: return@map n
            BdUnitNote(n.unit, n.place ?: w.place, n.place == null && w.heading, n.hm ?: w.hm, if (n.hm != null) n.hmTyped else w.hmTyped)
        }.filter { it.place != null || it.hm != null }
    }

    /** "DT 901 di workshop", "DT 905 HM 6097": hanya posisi atau HM, tanpa kata lain yang membuatnya laporan. */
    internal fun onlyPosition(lower: String, units: List<IntRange>): Boolean {
        val taken = units + HM.findAll(lower).map { it.range }
        val words = TOKEN.findAll(lower).filter { m -> taken.none { m.range.first in it } }.map { it.value }.toList()
        val place = words.any { it in PLACE_WORDS }
        return (place || taken.size > units.size) && words.withIndex().all { (i, w) -> w in PLACE_WORDS || w in SIDES || w in QUIET || w.first().isDigit() && words.getOrNull(i - 1)?.let { it in PLACE_WORDS } == true }
    }

    private fun written(text: String, extra: Collection<String>, knowledge: BdKnowledge?, places: BdPlaces?, lastHm: (String) -> Double?): List<BdUnitNote> {
        val lower = BdFilter.normalize(text).lowercase(Locale.ROOT)
        if (lower.none(Char::isDigit)) return emptyList()
        val lines = lower.split('\n').filter { it.isNotBlank() }
        val labels = lines.mapNotNull { BdFilter.labelOf(it) }
        fun label(f: BdFilter.Field) = labels.firstOrNull { it.first == f }?.second?.takeIf { v -> v.any(Char::isLetterOrDigit) }
        val sure = BdUnitSense.find(lower, extra, knowledge, label(BdFilter.Field.UNIT), BdUnitSense.hmOf(label(BdFilter.Field.HM)), label(BdFilter.Field.LOCATION)).filter { it.sure }.map { it.entry }
        val pattern = BdFilter.unitPattern(extra.filterNot(BdUnitSense::isSpelling) + sure)
        // Isian berlabel tentang satu unit: unit, HM, dan tempatnya ada di baris masing-masing.
        label(BdFilter.Field.UNIT)?.let { v -> BdFilter.unitSpans(v, pattern).singleOrNull()?.first }?.let { code ->
            val place = label(BdFilter.Field.LOCATION)?.takeIf { !ASKING.containsMatchIn(it) }
            return listOf(note(code, place?.let { places?.name(it) ?: tidy(it) }, false, label(BdFilter.Field.HM), lastHm)).filter { it.place != null || it.hm != null }
        }
        val out = LinkedHashMap<String, BdUnitNote>()
        fun add(n: BdUnitNote?) {
            if (n == null || n.place == null && n.hm == null) return
            val old = out[n.unit]
            out[n.unit] = if (old == null) n else BdUnitNote(n.unit, n.place ?: old.place, if (n.place != null) n.heading else old.heading, n.hm ?: old.hm, if (n.hm != null) n.hmTyped else old.hmTyped)
        }

        var headPlace: Spot? = null
        var headType: String? = null
        val listsHm = lines.first().let { HM_WORD.containsMatchIn(it) && !HM.containsMatchIn(it) }
        // Unit yang barisnya belum punya tempat; tempatnya bisa menyusul di baris berikutnya.
        var waiting = emptyList<String>()
        for (line in lines) {
            val asking = ASKING.containsMatchIn(line)
            var units = BdFilter.unitSpans(line, pattern).map { (code, r) -> Unit(code, r.first, r.last + 1) }
            if (units.isEmpty() && headType != null) LEADING_NUMBER.find(line)?.let { m -> units = listOf(Unit("$headType-${m.groupValues[1].trimStart('0')}", m.groups[1]!!.range.first, m.groups[1]!!.range.last + 1)) }
            val found = placesIn(line, units, places)
            if (units.isEmpty()) {
                LIST_TYPE.find(line)?.let { m -> headType = BdFilter.unitCodeOf("${m.groupValues[1]} 1", extra)?.substringBefore('-') ?: BdUnitSense.find("${m.groupValues[1]} 1", extra, null).firstOrNull()?.code?.substringBefore('-') }
                val here = found.lastOrNull()?.takeIf { !asking && !WANTED.containsMatchIn(line) }
                if (here != null) {
                    if (waiting.isNotEmpty() && headPlace == null) waiting.forEach { add(BdUnitNote(it, here.name, here.heading)) }
                    // Judul pendek seperti "Quarry:" berlaku untuk unit-unit di bawahnya; kalimat panjang tidak.
                    if (line.split(' ').size <= 6) headPlace = here
                }
                waiting = emptyList()
                continue
            }
            val wanted = asking || WANTED.containsMatchIn(line)
            val hms = hmsIn(line, units, listsHm)
            val spots = if (wanted) emptyList() else found
            var last: Spot? = null
            for ((i, u) in units.withIndex()) {
                // Unit yang disebut sekaligus berbagi tempat yang ditulis sesudahnya; tempat di depan hanya bila langsung diikuti unitnya.
                var end = i
                while (end + 1 < units.size && TOGETHER.matches(line.substring(units[end].to, units[end + 1].from))) end++
                val until = units.getOrNull(end + 1)?.from ?: line.length
                val own = spots.firstOrNull { it.from in units[end].to until until }
                    ?: last?.takeIf { i > 0 && TOGETHER.matches(line.substring(units[i - 1].to, u.from)) }
                    ?: spots.lastOrNull { it.to <= u.from && LINK.matches(line.substring(it.to, u.from)) }
                    ?: spots.firstOrNull()?.takeIf { THERE.containsMatchIn(line.substring(u.to, until)) }
                last = own
                val place = own ?: headPlace.takeIf { !wanted }
                add(note(u.code, place?.name, place?.heading == true, hms[i], lastHm))
            }
            waiting = if (spots.isEmpty() && headPlace == null && !wanted) waiting + units.map { it.code } else emptyList()
        }
        return out.values.toList()
    }

    private fun note(code: String, place: String?, heading: Boolean, typed: String?, lastHm: (String) -> Double?): BdUnitNote {
        val value = typed?.let(::hmValue)
        val fixed = value?.let { v -> lastHm(code)?.let { last -> BdKnowledge.missingPoint(v.toInt(), last.toInt()) } }?.toDoubleOrNull()
        return BdUnitNote(code, place, heading, fixed ?: value, typed?.takeIf { fixed != null })
    }

    /** "1574.0" → 1574.0, "14.023" → 14023.0, "7.004,5" → 7004.5; null bila bukan HM. */
    fun hmValue(raw: String): Double? {
        val s = Regex("\\d[\\d.,]*").find(raw)?.value?.trimEnd('.', ',') ?: return null
        val thousands = Regex("(\\d{1,3}(?:[.,]\\d{3})+)(?:[.,](\\d{1,2}))?").matchEntire(s)
        val text = if (thousands != null) thousands.groupValues[1].filter { it.isDigit() } + "." + thousands.groupValues[2].ifEmpty { "0" }
        else s.replace(',', '.').let { t -> if (t.count { it == '.' } > 1) return null else t }
        return text.toDoubleOrNull()?.takeIf { it in 1.0..9_999_999.0 }
    }

    /** HM tiap unit di satu baris. Tanpa kata "HM", angka hanya dianggap HM bila judul pesannya daftar HM. */
    private fun hmsIn(line: String, units: List<Unit>, listed: Boolean): List<String?> {
        val written = HM.findAll(line).map { it.groupValues[1] to it.range.first }.toList()
        val numbers = if (written.isNotEmpty() || !listed) emptyList() else NUMBER.findAll(line).filter { m -> units.none { m.range.first in it.from until it.to } && (hmValue(m.value) ?: 0.0) >= 100 }.map { it.value to it.range.first }.toList()
        val all = written + numbers
        if (all.isEmpty()) return units.map { null }
        // "HM 1574 EX 950": angkanya di depan unitnya.
        val before = all.all { (_, at) -> at < units.first().from }
        return units.mapIndexed { i, u ->
            val until = units.getOrNull(i + 1)?.from ?: line.length
            if (before) all.getOrNull(i)?.first?.takeIf { units.size == all.size } else all.firstOrNull { (_, at) -> at in u.to until until }?.first
        }
    }

    /** Tempat di satu baris: namanya, apakah baru menuju ke sana, dan letaknya. "dari X" bukan posisi sekarang. */
    private fun placesIn(line: String, units: List<Unit>, places: BdPlaces?): List<Spot> {
        val taken = units.map { it.from until it.to } + HM.findAll(line).map { it.range }
        val tokens = TOKEN.findAll(line).filter { m -> taken.none { m.range.first in it } }.map { Token(it.value, it.range.first, it.range.last + 1) }.toList()
        val out = ArrayList<Spot>()
        val hits = places?.find(tokens.map { it.text }).orEmpty()
        for (h in hits) {
            // Kata yang berjauhan bukan satu nama: "pit, stop dulu".
            if ((h.first until h.last).any { i -> line.substring(tokens[i].to, tokens[i + 1].from).any { it !in " .,-/" } }) continue
            val cue = tokens.getOrNull(h.first - 1)?.text
            if (cue in FROM) continue
            val alone = tokens.size == h.last - h.first + 1
            if (!h.strong && cue !in AT && cue !in TO && !alone) continue
            // "tanjakan utara" atau "pit 3" yang belum pernah ditulis tidak diringkas menjadi "Tanjakan" atau "Pit".
            val more = tokens.getOrNull(h.last + 1)?.takeIf { t ->
                val named = t.text in SIDES || t.text.length >= 4 && t.text !in NOT_PLACE && !BdLexicon.isKnown(t.text)
                val numbered = t.text.length <= 2 && t.text.first().isDigit() && tokens.getOrNull(h.last + 2)?.text !in COUNTED
                !h.strong && (named || numbered) && line.substring(tokens[h.last].to, t.from).isBlank()
            }
            out += Spot(if (more != null) tidy(line.substring(tokens[h.first].from, more.to)) else h.name, cue in TO, tokens[h.first].from, (more ?: tokens[h.last]).to)
        }
        // Tempat yang belum pernah ditulis di Base Control: diawali kata tempat ("pit rantau", "parkiran baru"), atau sesudah label yang jelas.
        for ((i, t) in tokens.withIndex()) {
            if (out.isNotEmpty() || t.text !in PLACE_WORDS || tokens.getOrNull(i - 1)?.text in FROM) continue
            var last = i
            while (last - i < 2) {
                val next = tokens.getOrNull(last + 1) ?: break
                val numbered = next.text.first().isDigit()
                if (line.substring(tokens[last].to, next.from).any { it != ' ' } || next.text in NOT_PLACE || next.text in AT || next.text in TO || !numbered && (next.text.length < 3 || BdLexicon.isKnown(next.text) && next.text !in SIDES)) break
                last++
            }
            val cue = tokens.getOrNull(i - 1)?.text
            // "pit" atau "km" saja terlalu umum tanpa petunjuk.
            if (last > i || cue in AT || cue in TO) out += Spot(tidy(line.substring(t.from, tokens[last].to)), cue in TO, t.from, tokens[last].to)
        }
        if (out.isEmpty()) LABELED.find(line)?.let { m ->
            val value = m.groupValues[1].trim(' ', ',', '.', '-')
            if (value.length >= 2 && value.split(' ').first() !in NOT_PLACE && taken.none { m.groups[1]!!.range.first in it }) out += Spot(tidy(value), false, m.groups[1]!!.range.first, m.groups[1]!!.range.last + 1)
        }
        return out
    }

    private val TOKEN = Regex("[a-z]+|\\d+")
    private val PLACE_WORDS = setOf(
        "pit", "quarry", "quary", "kuari", "quari", "kuary", "parkiran", "parkir", "km", "crusher", "krusher", "disposal", "dispo", "jetty", "workshop", "bengkel", "ws", "simpang", "tanjakan", "turunan", "jembatan", "stockpile", "stok", "port", "mess", "camp",
        "gudang", "timbangan", "rom", "eto", "efo", "front", "loadingan", "dumpingan", "pencucian", "area", "kawasan", "pos", "ce", "cw", "sp", "setpond", "blok", "tambang"
    )
    private val SIDES = setOf("utara", "selatan", "timur", "barat", "tengah", "atas", "bawah", "depan", "belakang", "baru", "lama", "besar", "kecil")
    private val COUNTED = setOf("menit", "jam", "unit", "orang", "kali", "ton", "hari", "ritase", "rit", "meter", "km")
    private val QUIET = setOf("di", "posisi", "lokasi", "area", "standby", "stby", "stanby", "ada", "unit", "masih", "sekarang", "skrg", "saat", "ini", "pak", "bang", "bos", "ya", "hm", "dan", "ke", "menuju", "otw")
    private val THERE = Regex("\\b(?:sana|situ|sama)\\b")
    private val LABELED = Regex("\\b(?:posisi|lokasi|parkir di|standby di|stby di|stay di)\\b\\s*[:=-]?\\s*(?:di\\s+)?([a-z][a-z0-9 ]{1,28}?)(?=$|[,.;(\\n]|\\s+(?:hm|jam|pukul|karena|krn|utk|untuk|dan|sama|tadi|sejak|bd|rfu|ready|unit|menunggu|tunggu)\\b)")
    private val NOT_PLACE = setOf("unit", "dt", "ex", "exa", "alat", "semua", "terakhir", "terkini", "sekarang", "update", "masing", "shift", "di", "mana", "sini", "situ", "sana", "aman", "ready", "kerja", "bd", "belum", "sudah", "tidak", "tdk", "hm", "jam", "karena", "krn", "ada", "licin", "macet", "hujan", "rfu", "masih", "standby", "stby", "antri", "operator", "driver")

    private fun tidy(s: String): String = s.trim().replace(Regex("\\s+"), " ").split(' ').joinToString(" ") { w -> if (w.length <= 2 || w.none { it in "aiueo" }) w.uppercase(Locale.ROOT) else w.replaceFirstChar { it.titlecase(Locale.ROOT) } }
}
