package com.messagevault.app.core.bd

import java.time.ZoneId
import java.util.Locale

/** Laporan yang dibalas satu pesan. */
data class BdReplyLink(
    val itemId: Long,
    /** Unit laporan itu; null bila laporannya sendiri belum jelas unitnya. */
    val unit: String?,
    val sender: String,
    val at: Long,
    /** Isi singkat laporan itu, ditampilkan seperti kutipan di WhatsApp. */
    val quote: String,
    /** Kenapa laporan ini yang dipilih. */
    val why: String
)

/** Kabar status tanpa nomor unit: "Ready per jam sekarang", "masih menunggu part". */
class BdNews(
    val status: BdStatus,
    /** Jelas kabar status unit. Yang bisa berarti lain ("Ready pak", "sudah jalan") ditanyakan dulu. */
    val firm: Boolean,
    /** Komponen, kerusakan, dan pekerjaan yang disebut. */
    val topics: Set<String>,
    /** Jenis unit yang disebut tanpa nomornya: "exa sudah ready". */
    val types: Set<String> = emptySet(),
    /** "otw workshop", "sudah tiba": hanya kelanjutan laporan pengirimnya sendiri, tidak pernah ditanyakan untuk laporan orang lain. */
    val move: BdMove? = null
)

/**
 * Mencari laporan yang dibalas pesan tanpa nomor unit.
 *
 * Notifikasi WhatsApp hanya memuat tulisan balasannya; pesan yang dikutip di atasnya tidak ikut. Jadi laporannya dicari di antara laporan grup itu
 * yang masih terbuka (BD atau continue, belum ada RFU-nya): yang dikirim orang yang sama, yang menyebut nama pengirimnya, atau yang isinya tentang
 * masalah yang sama. Bila satu laporan jelas paling cocok, unitnya dipakai dan laporan yang dibalas selalu ditampilkan. Bila tidak, ditanyakan.
 */
object BdReply {
    /** Laporan yang lebih lama dari ini tidak dicari. */
    const val WINDOW_MS = 7 * 24 * 3_600_000L

    /** Sesudah ini unit yang belum ada RFU-nya mungkin sudah selesai tanpa tertangkap, jadi selalu ditanyakan. */
    private const val FRESH_MS = 24 * 3_600_000L
    private const val HOUR_MS = 3_600_000L

    /** Unit yang BD-nya lebih lama dari ini mungkin sudah selesai tanpa tertangkap, jadi kabar pendek tidak dihubungkan ke sana. */
    private const val OPEN_MS = 72 * HOUR_MS

    /** "Ready" sesudah RFU-nya dilaporkan orang lain: selama ini masih kabar yang sama, bukan kejadian baru. */
    private const val REPEAT_MS = 30 * 60_000L
    private const val ENOUGH = 5.0
    private const val MARGIN = 2.5
    private const val MAX_OPTIONS = 4

    /** Satu laporan sebelum pesan itu, di grup mana pun yang dibaca. */
    class Report(
        val itemId: Long,
        /** Unit dan statusnya; kodenya null bila unitnya belum jelas. */
        val units: List<Pair<String?, BdStatus>>,
        val at: Long,
        val sender: String,
        /** Pengirimnya orang yang sama. */
        val same: Boolean,
        /** Ada di grup tempat pesan itu dikirim. Laporan di grup lain hanya dipakai untuk mengetahui unitnya sudah RFU. */
        val here: Boolean,
        /** Masih "perlu cek", jadi belum tentu laporan. */
        val check: Boolean = false,
        /** Dibaca hanya bila laporannya masih terbuka. */
        content: () -> Content
    ) {
        val content: Content by lazy(LazyThreadSafetyMode.NONE, content)
        internal val topics: Set<String> by lazy(LazyThreadSafetyMode.NONE) { topicsOf(this.content.about) }
    }

    class Content(
        /** Masalah dan pekerjaannya saja, tanpa label formulirnya. */
        val about: String,
        /** Operator, pengawas, dan mekanik yang tertulis. */
        val people: List<String> = emptyList()
    )

    class Answer(
        /** Kemungkinan laporan yang dibalas, yang paling cocok dulu. */
        val links: List<BdReplyLink>,
        /** Yang pertama jelas paling cocok. */
        val sure: Boolean,
        /** Unitnya sudah dilaporkan RFU sebelum pesan itu, jadi kabarnya hanya mengulang. */
        val repeated: Boolean = false
    )

    // ------------------------------------------------------------------ apakah ini kabar status

    private val DONE = setOf("selesai", "beres", "finish", "done")
    private val MOVING = setOf("running", "jalan", "bisa_jalan", "bisa_operasi", "nyala", "on", "pakai", "dipakai")
    private val READY = setOf("ready", "rfu", "siap_operasi", "siap_pakai", "siap_kerja", "siap_jalan", "normal", "sudah_normal", "kembali_normal")
    private val WORKING = setOf("continue", "w/p", "wp", "tunggu_part", "pending", "proses", "kerja", "perbaiki")
    private val LABOUR = setOf("cek", "kerja", "proses", "tindakan", "tes", "test", "problem", "rusak", "alarm")
    private val FILLER = setOf(
        "sudah", "unit", "ini", "itu", "per", "perjam", "jam", "sekarang", "saat", "tadi", "baru", "barusan", "kembali", "lagi", "bisa", "ya", "iya", "kondisi", "status", "mulai", "dan", "di", "nya", "yang", "saja", "dulu",
        "masih", "menunggu", "belum", "tidak", "untuk", "dari", "dengan", "shift", "malam", "pagi", "siang", "sore", "#j", "#d", "#n", "#nl", "#org", "#tgl", "+"
    )
    /** "kalau ready", "hampir ready", "tunggu ready": belum terjadi. */
    private val NOT_YET = setOf("kalau", "jika", "bila", "apabila", "semoga", "insya", "insyaallah", "insyallah", "hampir", "sebentar", "bentar", "sampai", "supaya", "biar", "agar", "menunggu", "mau", "harus", "belum")
    private val PERIOD = setOf("hari", "jam", "sekarang", "tanggal", "shift", "pagi", "siang", "sore", "malam", "menit", "#j", "#d", "#n", "#q", "#tgl")
    private val OTHERS = setOf("semua", "pengganti", "cadangan", "lain", "part")
    private val ELSEWHERE = setOf(BdLexicon.Group.ANGKUT, BdLexicon.Group.TUJUAN, BdLexicon.Group.KANTOR, BdLexicon.Group.K3, BdLexicon.Group.MATERIAL)

    /** Kabar status di pesan yang unitnya tidak tertulis; null bila isinya hal lain. [result] = bacaan penyaring atas pesan itu. */
    fun newsOf(text: String?, result: BdResult, sentAt: Long, zone: ZoneId, prefixes: Collection<String> = emptyList()): BdNews? {
        val news = read(text, result, sentAt, zone, prefixes) ?: return null
        return when {
            // Kalimat yang sama pernah dijawab "laporan": berikutnya tidak ditanyakan lagi.
            result.taught == true -> BdNews(news.status, true, news.topics, news.types, news.move)
            // Pernah dihapus: "Ready pak" tidak muncul lagi, tetapi "Ready per jam sekarang" tetap ditanyakan, karena yang dihapus mungkin hanya salah unit.
            result.taught == false || result.verdict == BdVerdict.OBROLAN && result.lessonUsed ->
                news.takeIf { it.firm && (result.finish != null || result.start != null) }?.let { BdNews(it.status, false, it.topics, it.types) }
            else -> news
        }
    }

    private fun read(text: String?, result: BdResult, sentAt: Long, zone: ZoneId, prefixes: Collection<String>): BdNews? {
        if (result.units.isNotEmpty() || result.unitAsk != null || result.numberOnly != null || result.looseUnit != null || result.detailFollows || result.titleUnit != null) return null
        val tidied = BdWriting.tidy(text)?.text ?: text
        val body = BdNow.replace(tidied, BdNow.clock(sentAt, zone))?.first ?: tidied
        val p = BdFeatures.prepare(body, prefixes)
        // "per hari ini", "per 08.40": kata depan, bukan per (suspensi).
        val words = p.tokens.filterIndexed { i, w -> w != "per" || p.tokens.getOrNull(i + 1) !in PERIOD }
        if (words.isEmpty() || p.question || words.any { it == "?" || BdLexicon.Group.TANYA in BdLexicon.groupsOf(it) }) return null
        val lower = BdFilter.normalize(body).lowercase(Locale.ROOT)
        // "otw workshop pak", "sudah tiba di workshop": kelanjutan laporan pengirimnya sendiri.
        val move = if (lower.length <= 80) BdMove.of(lower, lower) else null
        if (move == BdMove.TO_WORKSHOP) return BdNews(BdStatus.RUNNING, true, emptySet(), move = move)
        if (move == BdMove.AT_WORKSHOP || move == BdMove.TOWED || move == BdMove.ARRIVED) return BdNews(BdStatus.BD, true, emptySet(), move = move)
        val written = BdFilter.statusIn(lower)
        val at = words.indexOfFirst { it in READY || it in DONE }
        val before = if (at < 0) emptyList() else words.subList(maxOf(0, at - 3), at)
        if (written == BdStatus.RFU || written == null) {
            // "part sudah ready", "driver ready", "semua unit ready", "estimasi ready jam 10": bukan kabar satu unit yang selesai.
            if (before.any { it in OTHERS || it in NOT_YET || BdLexicon.Group.ORANG in BdLexicon.groupsOf(it) } || "semua" in words || words.last() == "belum") return null
            if (words.indices.any { i -> BdLexicon.Group.RENCANA in BdLexicon.groupsOf(words[i]) && (at < 0 || i <= at + 2) }) return null
            if (words.indices.any { i -> words[i] == "#q" && words.getOrNull(i + 1) in setOf("unit", "buah") }) return null
        }
        val topics = words.filterTo(LinkedHashSet()) { w -> w !in LABOUR && w !in READY && w !in DONE && w !in MOVING && weight(w) > 0 }
        val elsewhere = words.any { w -> w !in topics && BdLexicon.groupsOf(w).let { g -> g.isNotEmpty() && g.any { it in ELSEWHERE } } }
        val strange = words.count { w ->
            w !in topics && w !in FILLER && w !in READY && w !in DONE && w !in MOVING && w !in LABOUR &&
                BdLexicon.groupsOf(w).none { it == BdLexicon.Group.SAPA || it == BdLexicon.Group.LANJUT || it == BdLexicon.Group.BD || it == BdLexicon.Group.KERJA || it == BdLexicon.Group.JADWAL || it == BdLexicon.Group.ORANG || it == BdLexicon.Group.REKAP }
        }
        val timed = result.finish != null || result.start != null
        val plain = !elsewhere && strange <= 3
        val types = p.surface.flatMapTo(LinkedHashSet()) { w -> w.takeIf { it.length >= 2 && it.all(Char::isLetter) }?.let { BdUnitSense.typesNamed(it, prefixes) }.orEmpty() }
        // "ban sudah ready": bisa jadi barangnya yang sudah ada, bukan unitnya yang selesai.
        val goods = before.any(::isPart) && words.none { BdLexicon.Group.KERJA in BdLexicon.groupsOf(it) || BdLexicon.Group.JADWAL in BdLexicon.groupsOf(it) }
        fun news(status: BdStatus, firm: Boolean) = BdNews(status, firm, topics, types)
        return when (written) {
            BdStatus.RFU -> news(
                BdStatus.RFU,
                !goods && "tinggal" !in words && (timed && strange <= 5 || plain && (topics.isNotEmpty() || types.isNotEmpty() || "rfu" in words || "sudah" in words || "unit" in words || words.any { it.startsWith("siap_") || it.endsWith("_normal") }))
            )
            BdStatus.CONTINUE -> {
                // "Siap pak, lanjut" bukan kabar pekerjaannya.
                val only = words.any { it == "lanjut" } && words.none { it != "lanjut" && BdLexicon.Group.LANJUT in BdLexicon.groupsOf(it) }
                val told = timed || topics.isNotEmpty() || words.any { it in WORKING }
                if (only && topics.isEmpty() && "shift" !in words) null else news(BdStatus.CONTINUE, "tunggu_part" in words || plain && !only && told)
            }
            BdStatus.BD -> news(BdStatus.BD, plain && (timed || topics.isNotEmpty()))
            BdStatus.RUNNING -> news(BdStatus.RUNNING, false)
            else -> when {
                !plain || words.size > 9 -> null
                // "redy per jam sekrg"
                words.any { it in READY } -> news(BdStatus.RFU, !goods && (timed || "sudah" in words || "unit" in words))
                words.any { it in DONE } -> news(BdStatus.RFU, timed || result.job.isScheduled)
                "masih" in words && words.any { it in WORKING } -> news(BdStatus.CONTINUE, true)
                // "sudah di greasing"
                "sudah" in words && words.any { BdLexicon.Group.JADWAL in BdLexicon.groupsOf(it) } -> news(BdStatus.RFU, false)
                words.any { it in MOVING } && (words.size <= 2 || "sudah" in words || "unit" in words || "kembali" in words || "bisa_jalan" in words) -> news(BdStatus.RFU, false)
                else -> null
            }
        }
    }

    /** Seberapa khas satu kata untuk menunjuk laporannya. */
    private fun weight(word: String): Double {
        val g = BdLexicon.groupsOf(word)
        return when {
            BdLexicon.Group.KOMPONEN in g || BdLexicon.Group.JADWAL in g -> 1.0
            BdLexicon.Group.RUSAK in g -> 0.7
            BdLexicon.Group.KERJA in g -> 0.4
            else -> 0.0
        }
    }

    private fun isPart(word: String): Boolean = BdLexicon.Group.KOMPONEN in BdLexicon.groupsOf(word)

    private fun topicsOf(about: String): Set<String> = BdFeatures.prepare(about).tokens.filterTo(LinkedHashSet()) { it !in LABOUR && weight(it) > 0 }

    // ------------------------------------------------------------------ laporan mana yang dibalas

    /** Satu kejadian: semua laporan satu unit sejak BD-nya; [closed] = laporan RFU-nya. */
    private class Case(val unit: String?, val events: ArrayList<Report>, var status: BdStatus, var closed: Report? = null)

    private fun casesAt(at: Long, reports: List<Report>, everywhere: Boolean = false): List<Case> {
        val last = LinkedHashMap<String, Case>()
        for (r in reports.filter { it.at <= at && at - it.at <= WINDOW_MS }.sortedWith(compareBy({ it.at }, { it.itemId }))) for ((unit, status) in r.units) {
            val key = unit ?: "#${r.itemId}"
            val case = last[key]
            when {
                status == BdStatus.BELUM_TERTULIS -> Unit
                status == BdStatus.RFU -> if (case != null && unit != null && case.closed == null) case.closed = r
                case == null || case.closed != null -> last[key] = Case(unit, arrayListOf(r), status)
                else -> {
                    case.events += r
                    case.status = status
                }
            }
        }
        return if (everywhere) last.values.toList() else last.values.filter { c -> c.events.any { it.here } }
    }

    /** Laporan terakhir [unit] yang belum ditutup RFU, paling lama [OPEN_MS] yang lalu, di grup mana pun; null bila unitnya tidak sedang BD. */
    fun openCase(unit: String, at: Long, reports: List<Report>): Pair<BdStatus, Long>? {
        val case = casesAt(at, reports, everywhere = true).lastOrNull { it.unit == unit && it.closed == null } ?: return null
        val last = case.events.last()
        return if (at - last.at <= OPEN_MS) case.status to last.at else null
    }

    /**
     * Kabar satu unit yang baru berarti bila unitnya sedang BD atau menuju workshop: "lanjut produksi", "aman", "sudah tiba", dan status yang
     * diragukan AI. [open] = keadaan unit itu menurut laporan sebelumnya. Null bila bacaannya tidak berubah.
     */
    fun afterOpen(result: BdResult, verdict: BdVerdict, open: Pair<BdStatus, Long>?, clock: (Long) -> String): BdResult? {
        // "operasi lagi", "running normal" dibaca unit yang masih jalan; bila unitnya tercatat BD, artinya sudah bekerja lagi.
        val working = result.move == BdMove.BACK && result.status == BdStatus.RUNNING
        if (open == null || verdict == BdVerdict.LAPORAN && !(working && (open.first == BdStatus.BD || open.first == BdStatus.CONTINUE))) return null
        val status = when {
            result.move == BdMove.BACK -> BdStatus.RFU
            result.move == BdMove.ARRIVED -> if (open.first == BdStatus.RUNNING) BdStatus.BD else return null
            // "belum bisa jalan", "mekanik sudah merapat": AI ragu, tetapi unitnya memang sedang BD.
            verdict == BdVerdict.CEK && result.status == BdStatus.CONTINUE -> BdStatus.CONTINUE
            else -> return null
        }
        val told = result.move?.label ?: "masih dikerjakan"
        return result.copy(
            verdict = BdVerdict.LAPORAN, status = status, rule = RULE, units = result.units.map { it.copy(status = status, finish = if (status == BdStatus.RFU) it.finish ?: it.start else it.finish, start = if (status == BdStatus.RFU) null else it.start) },
            reasons = listOf("$told; ${result.units.first().code} masih tercatat ${open.first.label} dari laporan ${clock(open.second)}") + result.reasons.filterNot { it.startsWith("AI") || it.contains("bukan laporan mekanik") }
        )
    }

    private class Scored(val case: Case, val report: Report, val score: Double, val why: String, val fresh: Boolean, val related: Boolean)

    private fun score(case: Case, news: BdNews, sender: String, at: Long, only: Boolean): Scored {
        val here = case.events.filter { it.here }
        val shared = here.flatMapTo(LinkedHashSet()) { it.topics intersect news.topics }
        val own = here.lastOrNull { it.same }
        val named = here.firstOrNull { e -> e.content.people.any { sameName(it, sender) } }
        val age = at - here.last().at
        var score = if (own != null) 5.0 else if (named != null) 4.5 else 0.0
        score += minOf(shared.sumOf(::weight) * 2, 6.0)
        // "ganti ban" untuk laporan radio: kemungkinan unit lain.
        if (news.topics.any(::isPart) && shared.none(::isPart) && here.any { e -> e.topics.any(::isPart) }) score -= 3.0
        if (news.types.isNotEmpty() && case.unit != null) score += 2.5
        score += if (age <= 3 * HOUR_MS) 1.0 else if (age <= 12 * HOUR_MS) 0.5 else 0.0
        if (only) score += 1.0
        if (here.all { it.check }) score -= 1.0
        val target = own ?: here.filter { e -> e.topics.any { it in shared } }.maxByOrNull { e -> e.topics.filter { it in shared }.sumOf(::weight) } ?: named ?: here.first()
        val why = when {
            own != null -> "dikirim orang yang sama"
            shared.isNotEmpty() -> "sama-sama tentang ${shared.take(3).joinToString(", ") { it.replace('_', ' ') }}"
            named != null -> "nama pengirimnya tertulis di laporan itu"
            only -> "hanya laporan itu yang belum RFU di grup ini"
            else -> "belum RFU di grup ini"
        }
        return Scored(case, target, score, why, at - target.at <= FRESH_MS, own != null || named != null || shared.sumOf(::weight) >= 1.4)
    }

    private fun link(s: Scored) = BdReplyLink(s.report.itemId, s.case.unit, s.report.sender, s.report.at, s.report.content.about.replace('\n', ' ').trim().take(160), s.why)

    /** Laporan yang dibalas, dicari di [reports] (urutannya bebas). Null bila tidak ada laporan yang cocok di grup itu. */
    fun find(news: BdNews, sender: String, at: Long, reports: List<Report>): Answer? {
        val cases = casesAt(at, reports)
        // Yang masih running belum berhenti, jadi tidak ada BD yang bisa selesai; tetapi bisa menjadi BD.
        fun typed(c: Case) = news.types.isEmpty() || c.unit == null || c.unit.substringBeforeLast('-') in news.types
        val open = cases.filter { typed(it) && it.closed == null && (it.status != BdStatus.RUNNING || news.status == BdStatus.BD || news.status == BdStatus.RUNNING) }
        val scored = open.map { score(it, news, sender, at, open.size == 1) }
            // Kabar BD tanpa unit bisa juga kerusakan baru, jadi hanya disambungkan ke laporan yang memang ada kaitannya.
            .filter { s -> if (news.move != null) s.case.events.any { it.here && it.same } && (news.move != BdMove.ARRIVED || s.case.status == BdStatus.RUNNING) else news.status != BdStatus.BD || s.related }
            .sortedWith(compareByDescending<Scored> { it.score }.thenByDescending { it.report.at })
        if (news.status == BdStatus.RFU && scored.none { it.related }) {
            val done = cases.filter { c -> c.closed?.let { at - it.at <= REPEAT_MS } == true }.map { score(it, news, sender, at, false) }.filter { it.score >= ENOUGH }.maxByOrNull { it.case.closed!!.at }
            if (done != null) {
                val rfu = done.case.closed!!
                return Answer(listOf(BdReplyLink(rfu.itemId, done.case.unit, rfu.sender, rfu.at, "", done.why)), sure = true, repeated = true)
            }
        }
        // Unit pengirimnya sendiri sudah RFU, dan yang masih terbuka milik orang lain: unitnya disarankan seperti pesan tanpa unit biasa (9.5).
        if (scored.none { it.related } && cases.any { c -> c.closed != null && c.events.any { it.here && it.same && at - it.at <= 12 * HOUR_MS } }) return null
        val best = scored.firstOrNull() ?: return null
        val second = scored.getOrNull(1)
        val sure = best.score >= ENOUGH && best.fresh && (second == null || best.score - second.score >= MARGIN) && !best.report.check
        return Answer(scored.take(MAX_OPTIONS).map(::link), sure)
    }

    private val TITLES = setOf("pak", "bapak", "bang", "bos", "mas", "om", "bu", "ibu", "muh", "muhammad", "muhamad", "mohammad", "mohamad", "moh", "mhd", "abd", "abdul", "nur", "dan", "gl", "spv")

    private fun namesIn(s: String): List<String> = s.lowercase(Locale.ROOT).split(Regex("[^\\p{L}]+")).filter { it.length >= 3 && it !in TITLES }

    private fun sameName(written: String, sender: String): Boolean {
        val b = namesIn(sender)
        return namesIn(written).any { a -> b.any { it == a || a.length >= 5 && it.length >= 5 && BdLexicon.withinOneEdit(a, it) } }
    }

    // ------------------------------------------------------------------ hasilnya untuk penyaring

    /** Bacaan pesan itu sesudah laporan yang dibalas ditemukan. */
    class Outcome(
        val result: BdResult,
        /** Laporan yang dibalas; null bila masih ditanyakan. */
        val link: BdReplyLink?,
        /** Kemungkinan lain, untuk ditanyakan atau diganti pengguna. */
        val options: List<BdReplyLink>
    )

    /** Menggabungkan bacaan penyaring dengan laporan yang dibalas. */
    fun outcome(result: BdResult, news: BdNews, answer: Answer?, clock: (Long) -> String): Outcome? {
        val job = if (news.status == BdStatus.RFU || news.status == BdStatus.CONTINUE || news.status == BdStatus.BD) result.job else BdJob.BREAKDOWN
        val status = if (result.status == BdStatus.BELUM_TERTULIS || news.status != BdStatus.RFU) news.status else result.status
        val read = result.reasons.filterNot { it.startsWith("AI") || it.startsWith("kata status") }
        if (answer == null) {
            // Kabar yang jelas tetapi laporannya tidak ada di HP: jangan hilang ke Disaring.
            if (!news.firm || result.verdict != BdVerdict.OBROLAN || result.finish == null && result.start == null) return null
            return Outcome(result.copy(verdict = BdVerdict.CEK, status = status, rule = RULE, reasons = listOf("kabar ${status.label} tanpa kode unit; laporan BD-nya tidak ada di grup ini") + read, flags = listOf("unit tidak tertulis")), null, emptyList())
        }
        val best = answer.links.first()
        if (answer.repeated) return Outcome(result.copy(verdict = BdVerdict.OBROLAN, status = status, rule = RULE, reasons = listOf("${best.unit} sudah dilaporkan RFU ${clock(best.at)} oleh ${best.sender}"), flags = emptyList()), null, emptyList())
        val flags = result.flags.filterNot { it == "unit tidak tertulis" }
        fun reason(l: BdReplyLink) = "membalas laporan ${l.unit ?: "yang unitnya belum jelas"} dari ${l.sender} ${clock(l.at)}: ${l.why}"
        return when {
            answer.sure -> Outcome(
                result.copy(
                    verdict = if (news.firm) BdVerdict.LAPORAN else BdVerdict.CEK, status = status, job = job, rule = RULE,
                    reasons = listOf(reason(best)) + read, flags = flags + listOfNotNull("unit tidak tertulis; mungkin ${best.unit}".takeIf { !news.firm && best.unit != null }),
                    unitAsk = if (best.unit == null) ask(answer.links.mapNotNull { it.unit }.distinct(), "laporan yang dibalas belum jelas unitnya") else null
                ), best.takeIf { news.firm }, answer.links
            )
            news.firm || result.verdict != BdVerdict.OBROLAN -> Outcome(
                result.copy(
                    verdict = if (news.firm) BdVerdict.LAPORAN else BdVerdict.CEK, status = status, job = job, rule = RULE,
                    reasons = listOf("kabar ${status.label} tanpa kode unit, dan ada ${answer.links.size} laporan yang mungkin dibalas".replace("ada 1 laporan yang mungkin dibalas", "laporan yang dibalas belum pasti")) + read,
                    flags = flags, unitAsk = ask(answer.links.mapNotNull { it.unit }.distinct(), "unitnya tidak tertulis; mungkin membalas salah satu laporan ini")
                ), null, answer.links
            )
            else -> null
        }
    }

    /** Pertanyaan "untuk unit yang mana?"; tidak ada tulisan unitnya yang bisa diingat. */
    private fun ask(options: List<String>, note: String) = BdUnitGuess("", "", 0, false, options, emptyList(), "", note)

    /** Nomor "aturan" untuk keputusan yang diambil dari laporan yang dibalas. */
    const val RULE = 14
}
