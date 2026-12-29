package com.messagevault.app.core.bd

/**
 * Pekerjaan yang baru sebagian selesai, atau yang ready bukan unitnya: "sudah selesai ganti ban, lanjut ganti hose", "AC sudah normal tinggal
 * ganti belt", "lampu sudah normal, rem masih blong", "part sudah ready, besok dipasang", "test drive dulu baru ready". Kata selesai di kalimat
 * seperti itu tidak menutup BD-nya. Aturannya sama dengan alat Base Control dan website.
 */
internal object BdPartial {
    private const val L = "(?<![\\p{L}\\d])"
    private const val R = "(?![\\p{L}\\d])"
    private const val DID = "(?:sudah|sdh|udah|dah|telah)"
    private const val WAIT = "(?:tunggu|menunggu|nunggu|tggu)"
    private const val CREW = "(?:operator|driver|opr|op|sopir|supir|jemputan|arahan|instruksi|laporan|info|muatan|giliran|antrian)"

    /** Kata yang biasanya berarti Ready. Grup 1 = kata pekerjaan ("selesai", "normal"), yang masih bisa berarti sebagian saja. */
    private val DONE = Regex("$L(?:rfu|ready|siap\\s(?:operasi|pakai|kerja|jalan|produksi)|(?:$DID\\s)?((?:kembali\\s)?normal|selesai|beres|kelar|$DID\\s(?:di\\s?)?perbaik\\p{L}*))$R")
    private val NOT = Regex("$L(?:belum|blm|blum|belom|blom|tidak|tdk|gak|gk|ga|nggak|ngga|tak)\\s(?:bisa\\s)?$")

    private val OTHER_READY = Regex(
        "$L(?:parts?|spare\\s?parts?|barang|material|komponen|mekanik\\p{L}*|teknisi|tim|team|operator|opr|driver|sopir|supir|tyre\\s?man|tyreman|welder|alat|tools?|crane|trado|dongkrak|jack)(?:nya)?\\s" +
            "(?:(?:tyre|elektrik|electric|ban|dt|adt|ex|dz|gd|[a-z]{1,4}[\\s-]?\\d{1,4})\\s)*(?:(?:$DID|juga|semua)\\s)*$"
    )
    private val ALMOST = Regex("$L(?:hampir|(?:sedikit|dikit|sebentar|bentar)\\slagi|calon)\\s(?:(?:unit|bisa)\\s)*$")
    private val AFTER_THAT = Regex("$L(?:tinggal|sisa)$R[^.;\\n]*$L(?:lalu|baru|kemudian|terus|trus|langsung)\\s(?:(?:unit|bisa)\\s)*$|$L(?:dulu|dl|dlu)$R[\\s,]*(?:baru|lalu|kemudian|terus|trus)\\s(?:(?:unit|bisa)\\s)*$")
    private val LEFT = Regex(
        "$L(?:tinggal|sisa(?:nya)?|menyisakan)\\s(?!(?:(?:me)?nunggu|tunggu)\\s$CREW|(?:di\\s?)?(?:bawa|ambil|jemput|pakai|pake|gunakan|jalan(?:kan)?|operasi(?:kan)?|produksi|berangkat|lapor\\p{L}*|input|catat|kerja)$R|$CREW|hm$R)\\p{L}"
    )
    private val NEXT_JOB = Regex(
        "${L}lanjut(?:kan)?\\s(?:(?:lagi|ke|untuk|utk|dengan|dgn)\\s)*(?:(?:di\\s?)?(?:ganti|replace|repair|perbaik\\p{L}*|pasang|install?|tambal|las|welding|bleeding|cleaning|bersihkan|adjust|setel|stel|cek|pengecekan|kerjakan|bongkar|rakit|overhaul)|service|servis|greasing|inspeksi)$R"
    )
    private val WAITING = Regex("$L$WAIT\\s(?:mekanik\\p{L}*|tyre\\s?man|tyreman|elektrik|electric|welder|tim|team|dingin|kering|lem|las|pengecekan|perbaikan|di\\s?cek|test|tes|alat|crane)$R")
    private val STILL = Regex("$L(?:masih|msh|msih)$R")
    private val SPARE = Regex("$L(?:ban|tyre|tire|velg|rim|hose|oli|filter|battery|aki|accu)(?:nya)?\\s(?:baru\\s)?(?:$DID\\s)?$")
    private val SOME_DONE = Regex("$L(?:$DID|selesai|beres|kelar)$R")
    private val SPACES = Regex("\\s+")

    /** [lower] huruf kecil. Benar bila masih ada pekerjaan yang ditulis, atau yang ready bukan unitnya. */
    fun unfinished(lower: String): Boolean {
        val s = lower.replace(SPACES, " ")
        val hits = DONE.findAll(s).filter { !NOT.containsMatchIn(s.substring(0, it.range.first)) }.toList()
        if (hits.isEmpty()) return SOME_DONE.containsMatchIn(s) && BdTimes.worked(s) && !STILL.containsMatchIn(s) && (LEFT.containsMatchIn(s) || NEXT_JOB.containsMatchIn(s))
        return hits.all { partial(s, it) }
    }

    private fun partial(s: String, m: MatchResult): Boolean {
        val before = s.substring(0, m.range.first)
        val after = s.substring(m.range.last + 1)
        if (OTHER_READY.containsMatchIn(before) || ALMOST.containsMatchIn(before) || AFTER_THAT.containsMatchIn(before)) return true
        if (m.groupValues[1].isNotEmpty()) {
            val still = STILL.find(after)
            return LEFT.containsMatchIn(after) || NEXT_JOB.containsMatchIn(after) || WAITING.containsMatchIn(after) || still != null && BdTimes.damaged(after.substring(still.range.first))
        }
        return SPARE.containsMatchIn(before) && (WAITING.containsMatchIn(after) || LEFT.containsMatchIn(after))
    }
}
