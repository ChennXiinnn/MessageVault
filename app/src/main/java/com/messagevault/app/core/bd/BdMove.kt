package com.messagevault.app.core.bd

import java.util.Locale

/**
 * Kabar yang mengubah keadaan satu unit walaupun bukan laporan kerusakan: jalan ke workshop, tiba di sana, dan siap dipakai lagi.
 *
 * Aturan Base Control: temuan yang unitnya masih berjalan ke workshop belum BD, dan BD-nya mulai saat unit itu tiba. Yang lebih dulu menulis unitnya
 * sudah ready biasanya operatornya, dengan kalimat pendek. Kalimat seperti itu mirip info operasional, jadi tidak diserahkan ke pendapat AI.
 */
enum class BdMove(val label: String) {
    /** "otw workshop", "unit move ke ws": belum BD. */
    TO_WORKSHOP("menuju workshop"),

    /** "sudah tiba di workshop", "masuk ws jam 09.10": BD mulai. */
    AT_WORKSHOP("sudah di workshop"),

    /** "sudah tiba", "sudah sampai pak" tanpa nama tempatnya: berarti tiba di workshop hanya bila unitnya memang sedang menuju ke sana. */
    ARRIVED("sudah tiba"),

    /** Ditarik atau tidak bisa jalan ke sana: sudah BD di tempatnya. */
    TOWED("ditarik ke workshop"),

    /** "Ready DT 901", "DT 901 ready di parkiran". */
    READY("siap dipakai"),

    /** "estimasi ready jam 15.00", "ready besok": belum terjadi. */
    READY_LATER("baru perkiraan ready"),

    /** "lanjut produksi", "aman", "done": siap dipakai hanya bila unitnya memang sedang BD. */
    BACK("jalan lagi");

    /** Baru berarti bila unitnya sedang BD atau menuju workshop, jadi laporan sebelumnya dilihat dulu. */
    val needsOpen: Boolean get() = this == BACK || this == ARRIVED

    companion object {
        private const val WS = "(?:work\\s?shop|wokshop|worksop|w\\s?/\\s?s|ws|bengkel|pit\\s?stop)(?![\\p{L}\\d])"

        /** Paling banyak tiga kata di antaranya, supaya "mau" di awal kalimat panjang tidak dihubungkan ke workshop di ujungnya. */
        private const val GAP = "(?:[^\\s,.;]+\\s){0,3}?"

        /** Yang bergerak mekaniknya, bukan unitnya. */
        private val CREW = Regex("\\b(?:mekanik\\p{L}*|teknisi|team|tim|tyreman)\\s$GAP(?:otw|menuju|meluncur|merapat|ke|arah)\\b")
        private val LEAVING = Regex("\\b(?:(?:balik|kembali|keluar)\\s(?:dari\\s)?|dari\\s)$WS")
        private val PULLED = Regex("\\b(?:towing|ditarik|tarik|diderek|derek|digandeng|gandeng|cant\\srun\\p{L}*|can'?t\\srun\\p{L}*|(?:tidak|tdk|gak|ga|nggak|tak)\\sbisa\\sjalan|mogok)\\b")
        private val WILL = Regex("\\b(?:mau|izin|ijin|akan|harus|perlu|segera|siap)\\s$GAP$WS")

        /** Rencana, perintah, dan patokan tempat: unitnya belum tentu bergerak. */
        private val NOT_MOVING = Regex(
            "\\b(?:besok|bsk|lusa|jadwal\\p{L}*|nanti|kalau|kalo|klo|jika|bila|habis|setelah|sesudah|tolong|mohon|minta(?!\\s(?:izin|ijin))|rencana|diarahkan|arahkan|suruh|disuruh|singgah|dekat|belum|blm)\\b"
        )

        /** "BD 21", "RFU : 34" = jumlah di rekap. */
        private val COUNT = Regex("\\b(?:bd|b/d|breakdown|rfu|ready|cont|continue)\\s?[:=]?\\s?\\d{1,3}\\b(?![.:;]\\d|\\s?(?:jam|hari|menit|x)\\b)")
        private val ASKING = Regex("\\b(?:ready|rfu|siap|tiba|sampai|sampe|selesai)\\s(?:belum|blm|kah)\\b|\\b(?:apakah|kapan|gimana|bagaimana|berapa|dimana)\\b")
        private val GOING = Regex("\\b(?:otw|o\\.t\\.w\\.?|on\\sthe\\sway|menuju|nuju|arah|kearah|move|moving|geser|gser|merapat|meluncur|mobilisasi|reposisi|pindah|pulang|dibawa|bawa|jalan|ke)\\s$GAP$WS")
        private val THERE = Regex("\\b(?:tiba|sampai|sampe|smpai|nyampe|nyampai|masuk|parkir|standby|antri|antre)\\s(?:(?:di|d|ke|area|dalam)\\s){0,2}$WS|\\b(?:sudah|sdh|udah|telah|posisi\\ssudah)\\s(?:(?:unit|ada|di|d|area|dalam)\\s){1,3}$WS")

        private val REACHED = Regex("\\b(?:tiba|sampai|sampe|nyampe)\\s(?:(?:jam|pukul|pkl)\\s)?\\d{1,2}[.:]\\d{2}\\b")

        private const val SOON =
            "estimasi|est|target|perkiraan|kemungkinan|kira-kira|kira2|rencana|insya\\s?allah|insyaallah|insyallah|semoga|nanti|besok|bsk|lusa|hampir|sebentar|bentar|tunggu|menunggu|nunggu|harus|mau|akan|kalau|kalo|jika|bila|supaya|agar|batal|cancel"
        private const val FIT = "(?:ready|rfu|siap\\s(?:operasi|pakai|kerja))"
        private val DONE_WORD = Regex("\\b(?:sudah|sdh|udah|telah)\\s(?:\\S+\\s)?$FIT\\b")
        private val LATER = Regex("\\b(?:$SOON)\\s(?:[^\\s,;]+\\s){0,3}?$FIT\\b|\\b$FIT\\s(?:nanti|besok|bsk|lusa|batal|cancel|sore\\sini|malam\\sini)\\b")

        /** Barang atau orang yang siap, bukan unitnya; dan unit yang siap dimuati. */
        private val OTHER_READY = Regex("\\b(?:part|parts|sparepart|barang|material|driver|operator|opr|mekanik|alat|tools?)\\s(?:nya\\s)?(?:sudah\\s|sdh\\s|udah\\s)?(?:ready|siap)\\b")
        private val LOADING = Regex("\\b(?:muat|muatan|loading|dumping|hauling|ritase|rit|rni|antri|antrian|kosongan|bermuatan|front|(?:menunggu|tunggu|nunggu)\\s(?:ex|exa|exca|dt|adt|unit|giliran))\\b")

        /** Kata untuk unit yang bekerja lagi. "sudah muat" saja kabar produksi, jadi kata muatan hanya ikut di belakang "bisa" atau di depan "lagi". */
        private const val WORKING = "(?:jalan|operasi|beroperasi|running|produksi|berproduksi)"
        private const val WORKING_ANY = "(?:jalan|operasi|beroperasi|running|produksi|berproduksi|kerja|bekerja|hauling|loading|muat)"
        private const val DID = "(?:sudah|sdh|udah|dah|telah)"
        private val CAN_LOAD = Regex("\\b$DID\\s(?:bisa|dapat|boleh)\\s(?:hauling|loading|muat)\\b|\\b(?:hauling|loading|muat)\\s(?:lagi|kembali)\\b")
        private val GOING_ON = Regex(
            "\\blanjut\\s(?:produksi|jalan|operasi|beroperasi|hauling|kerja)\\b|\\bsiap\\s(?:jalan|hauling|produksi|muat|loading|(?:di\\s?)?(?:pakai|gunakan|operasikan|jalankan))\\b|" +
                "\\b$DID\\s(?:(?:bisa|dapat|boleh)\\s)?(?:di\\s?)?(?:$WORKING|pakai|gunakan|bawa|ambil|jalankan|operasikan)\\b|\\b$DID\\s(?:bisa|dapat|boleh)\\s$WORKING_ANY\\b|" +
                "\\bkembali\\s(?:$WORKING|normal)\\b|\\b$WORKING_ANY\\s(?:lagi|kembali|normal)\\b|\\baman\\s(?:$DID\\s)?bisa\\s$WORKING_ANY\\b|\\bbisa\\s(?:di\\s?)?(?:pakai|gunakan|operasikan|jalankan)\\b"
        )

        /** "belum bisa jalan lagi", "tidak kembali normal", "nanti jalan lagi": unitnya belum bekerja. */
        private val NOT_BACK = Regex(
            "\\b(?:belum|blm|blum|belom|blom|tidak|tdk|gak|gk|ga|nggak|ngga|tak|jangan|mau|akan|nanti|besok|kalau|kalo|jika|bila|tunggu|menunggu|supaya|agar)\\s(?:[^\\s,;]+\\s){0,2}?(?:$WORKING_ANY|siap|normal|kembali|dipakai|digunakan)\\b"
        )
        private val SHORT_DONE = Regex("^(?:(?:sudah|sdh|udah|unit|info|all|kondisi|status)\\s)*(?:aman|ok|oke|okey|done|clear|beres|kelar|tuntas|finish|normal|baik|bagus)(?:\\s(?:pak|pk|bang|bos|mas|ya|semua|jalan|lagi|kembali))*$")
        private val SHORT_THERE = Regex("^(?:(?:unit|unitnya|info|posisi)\\s)*(?:(?:sudah|sdh|udah|telah|baru|barusan)\\s)*(?:tiba|sampai|sampe|smpai|nyampe|nyampai)(?:\\s(?:pak|pk|bang|bos|mas|ya|tadi|jam|pukul|di\\slokasi|disana|di\\ssana))*$")
        private val SPACE = Regex("\\s+")

        /** Kabar pendek bahwa unitnya tiba di workshop. */
        fun arrives(text: String): Boolean = text.length <= 120 && of(text.lowercase(Locale.ROOT), "").let { it == AT_WORKSHOP || it == ARRIVED }

        /**
         * Kabar di [lower] (huruf kecil, sudah dinormalkan). [rest] = teks itu tanpa kode unit dan jamnya. Null bila tidak ada, bila berupa
         * pertanyaan, atau bila yang bergerak mekaniknya.
         */
        fun of(lower: String, rest: String): BdMove? {
            val s = lower.replace(SPACE, " ").trim()
            if (s.endsWith("?") || ASKING.containsMatchIn(s) || COUNT.containsMatchIn(s) || BdAgain.rest(s) != null || BdPartial.unfinished(s)) return null
            val fit = BdFilter.statusIn(s) == BdStatus.RFU
            if (LATER.containsMatchIn(s) && !DONE_WORD.containsMatchIn(s)) return READY_LATER
            // "ready menuju front", "ready muat": kabar siap bila unitnya memang sedang BD, dan info produksi bila tidak.
            if (fit) return if (OTHER_READY.containsMatchIn(s)) null else if (LOADING.containsMatchIn(s)) BACK else READY
            if (LEAVING.containsMatchIn(s)) return BACK
            if (!CREW.containsMatchIn(s) && !NOT_MOVING.containsMatchIn(s)) {
                val going = GOING.containsMatchIn(s) || WILL.containsMatchIn(s)
                val there = !WILL.containsMatchIn(s) && THERE.containsMatchIn(s)
                if ((going || there) && PULLED.containsMatchIn(s)) return TOWED
                // "otw workshop jam 08.15, tiba jam 08.40"
                if (there || going && REACHED.containsMatchIn(s)) return AT_WORKSHOP
                if (going) return TO_WORKSHOP
            }
            if (LOADING.containsMatchIn(s) && !s.contains("lanjut hauling") && !CAN_LOAD.containsMatchIn(s)) return null
            val short = rest.replace(SPACE, " ").trim(' ', ',', '.', '!', ':', '-')
            if (GOING_ON.containsMatchIn(s) && !NOT_BACK.containsMatchIn(s) && short.count { it == ' ' } <= 6) return BACK
            if (SHORT_THERE.matches(short)) return ARRIVED
            return if (SHORT_DONE.matches(short)) BACK else null
        }
    }
}
