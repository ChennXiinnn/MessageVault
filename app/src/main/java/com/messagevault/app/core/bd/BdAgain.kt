package com.messagevault.app.core.bd

/**
 * Ready yang sudah lewat, lalu unitnya rusak lagi: "tadi sudah ready, sekarang rem blong lagi", "baru ready sudah BD lagi", "masih low power
 * setelah ready". Kata Ready di kalimat seperti itu bukan keadaan unitnya sekarang. Aturannya sama dengan alat Base Control dan website.
 */
internal object BdAgain {
    private const val L = "(?<![\\p{L}\\d])"
    private const val R = "(?![\\p{L}\\d])"
    private const val DID = "(?:sudah|sdh|udah|dah|telah)"
    private const val WORKING = "(?:jalan|operasi|beroperasi|running|produksi|berproduksi)"
    private const val BROKEN = "(?:bd|b/d|breakdown|break\\sdown|rusak|trouble|bermasalah)"
    private const val JOIN = "(?:(?:dan|terus|trus|lalu|tapi|tetapi|namun)\\s)?"

    private val FIT = Regex(
        "$L(?:rfu|ready|siap\\s(?:operasi|pakai|kerja|jalan|produksi)|$DID\\s(?:kembali\\s)?normal|normal\\s(?:kembali|lagi)|$DID\\s(?:bisa\\s)?(?:kembali\\s)?$WORKING(?:\\s(?:lagi|kembali|normal))?|$DID\\sselesai|selesai\\s(?:di\\s?)?perbaik\\p{L}*)$R"
    )
    private val NOT = Regex("$L(?:belum|blm|blum|belom|blom|tidak|tdk|gak|gk|ga|nggak|ngga|tak|batal)\\s(?:bisa\\s)?$")
    private val SINCE = Regex("$L(?:setelah|sesudah|sehabis|habis|abis|sejak|semenjak|selepas)\\s(?:(?:$DID|unit|unitnya|di)\\s)*$")
    private val PAST = Regex("$L(?:tadi|td|baru|barusan|belum\\slama|sempat|kemarin|semalam)$R")
    private val BROKEN_AGAIN = Regex("$L$BROKEN\\s(?:lagi|kembali)$R|$L(?:kembali|lagi|sekarang|skrg|malah)\\s(?:$DID\\s)?$BROKEN$R")
    private val PLANNED = Regex("$L(?:besok|bsk|lusa|nanti|akan|mau|rencana|jadwal\\p{L}*|untuk|utk)$R")
    private val TURNED = Regex("^[\\s,.;:-]*$JOIN(?:malah|ternyata|muncul|kambuh)$R")

    /** "ready, sekarang rem blong". Pada "ready sekarang, bd jam 08.15 rem blong" kata sekarangnya milik Ready. */
    private val NOW = Regex("^([\\s,.;:-]*)$JOIN(?:sekarang|skrg)\\s(?=\\p{L})")
    private val BUT = Regex("^[\\s,.;:-]*(?:tapi|tetapi|namun|cuma|hanya)$R")
    private val AGAIN = Regex("$L(?:lagi|kambuh)[^\\p{L}\\d]*$")
    private val ITS_TIME = Regex("^[\\s,]*(?:(?:pada|per|mulai|sejak|tadi)\\s)*(?:(?:jam|pukul|pkl)\\s?)?\\d{1,2}[.:]\\d{2}(?!\\d)(?:\\s?(?:wita|wib)$R)?")
    private val LEAD = Regex("^(?:[\\s,.;:-]+|$L(?:dan|terus|trus|lalu|tapi|tetapi|namun|sekarang|skrg|malah|ternyata|muncul|kambuh|kembali|lagi|$DID|unit|unitnya|bd|b/d|breakdown|break\\sdown)$R)+")
    private val SPACES = Regex("\\s+")

    /** Kalimat [lower] (huruf kecil) tanpa Ready yang sudah lewat itu; null bila tidak ada. Jam Ready yang lewat ikut dilepas. */
    fun rest(lower: String): String? {
        val s = lower.replace(SPACES, " ")
        val fit = FIT.findAll(s).lastOrNull { !NOT.containsMatchIn(s.substring(0, it.range.first)) } ?: return null
        val before = s.substring(0, fit.range.first)
        val after = ITS_TIME.replace(s.substring(fit.range.last + 1), " ")
        if (SINCE.containsMatchIn(before)) {
            val old = SINCE.replace(before, " ")
            return if (broken(old) || broken(after)) join(old, LEAD.replace(after, " ")) else null
        }
        val again = BROKEN_AGAIN.find(after)?.let { !PLANNED.containsMatchIn(after.substring(0, minOf(after.length, it.range.last + 13))) } == true
        val now = NOW.find(after)
        val turned = (TURNED.containsMatchIn(after) || now != null && (now.groupValues[1].any { it in ",.;:-" } || PAST.containsMatchIn(before))) && broken(after)
        val last = after.split(',', ';').last()
        // "RFU, hose bocor lagi" tanpa "tadi" atau "baru" bisa dua arti: dibaca Ready, dan websitenya yang menanyakan.
        val back = !BUT.containsMatchIn(after) && PAST.containsMatchIn(before) && broken(after) && BdTimes.damaged(last) && AGAIN.containsMatchIn(last)
        return if (again || turned || back) join("", LEAD.replace(BROKEN_AGAIN.replace(after) { m -> if (m.value.contains("bd") || m.value.contains("b/d") || m.value.contains("break")) " " else m.value }, " ")) else null
    }

    private fun broken(text: String): Boolean = BdTimes.damaged(text) && !BdTimes.worked(text) && !PLANNED.containsMatchIn(text)
    private fun join(a: String, b: String): String = "$a $b".replace(SPACES, " ").trim(' ', ',', '.', ';')
}
