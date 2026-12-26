package com.messagevault.app.core.otak

import java.util.Locale

/** Singkatan pesan sehari-hari → kata lengkapnya. Model bahasa bawaan sering salah membaca singkatan ("3 hr" dibaca 3 jam), jadi diuraikan lebih dulu. */
object OtakWords {
    private val FULL: Map<String, String> = buildMap {
        fun m(to: String, vararg from: String) = from.forEach { put(it, to) }
        m("yang", "yg"); m("dengan", "dgn", "dg"); m("untuk", "utk", "u/"); m("sudah", "sdh", "udh", "sdah", "suda"); m("belum", "blm", "blom", "blum"); m("tidak", "tdk", "gak", "ga", "nggak", "ngga", "enggak", "gk", "tak"); m("juga", "jg")
        m("karena", "krn", "karna", "krna"); m("dari", "dr", "dri"); m("pada", "pd"); m("kepada", "kpd"); m("hari", "hr", "hri"); m("bulan", "bln"); m("tahun", "thn"); m("minggu", "mgg", "mg"); m("menit", "mnt"); m("jam", "jm")
        m("Jakarta", "jkt"); m("Surabaya", "sby"); m("Makassar", "mks", "mksr"); m("Balikpapan", "bpp", "bpn"); m("Samarinda", "smd"); m("Bandung", "bdg")
        m("kenapa", "knp", "knapa"); m("bagaimana", "gmn", "gimana", "gmana", "bgmn"); m("tapi", "tp", "tpi"); m("kalau", "klo", "kl", "klw", "kalo", "klau"); m("sekarang", "skrg", "skr", "skrang"); m("besok", "bsk", "bsok"); m("tadi", "td", "tdi"); m("tanggal", "tgl"); m("kemarin", "kmrn", "kmarin", "kemaren")
        m("nanti", "nnt", "nti", "ntar"); m("jangan", "jgn", "jngn"); m("harus", "hrs", "hrus"); m("bisa", "bs", "bsa"); m("banget", "bgt", "bngt"); m("orang", "org", "orng"); m("lagi", "lg", "lgi"); m("dalam", "dlm"); m("supaya", "spy", "spya")
        m("saya", "sy", "sya"); m("cepat", "cpt", "cpat"); m("lebih", "lbh", "lbih"); m("paling", "plg", "pling"); m("banyak", "byk", "bnyk", "bnyak"); m("berapa", "brp", "brapa"); m("di mana", "dmn", "dimna"); m("kirim", "krm", "krim"); m("terus", "trs", "trus")
        m("terima kasih", "trims", "mksh", "makasih", "makasi", "tks", "thx"); m("tolong", "tlg", "tlong"); m("mohon", "mhn"); m("masih", "msh", "msih"); m("masuk", "msk", "msuk"); m("keluar", "klr", "kluar"); m("mekanik", "mknk", "mknik", "mkanik")
        m("operator", "opr", "optr"); m("pengawas", "pngws", "pgws"); m("waktu", "wkt"); m("jalan", "jln"); m("semua", "smua", "smw"); m("selesai", "slsai", "slesai"); m("laporan", "lap", "lprn", "lpran"); m("tempat", "tmpt"); m("dikerjakan", "dkrjkan", "dikerjain")
        m("menunggu", "nunggu", "mnunggu", "tggu"); m("begitu", "gitu", "gtu"); m("begini", "gini", "gni"); m("seperti", "kayak", "kyk", "spt", "sprti"); m("bagus", "bgs"); m("bapak", "bpk"); m("ibu", "bu'"); m("saja", "aja", "sj", "aj"); m("sama", "sm"); m("tetap", "ttp", "tetep")
        m("kerja", "krja", "krj"); m("lembur", "lmbr"); m("malam", "mlm", "mlam"); m("pagi", "pgi"); m("siang", "siag", "sng"); m("sore", "sre"); m("baru", "br", "bru"); m("sebelum", "sblm", "seblm"); m("sesudah", "ssdh"); m("setelah", "stlh", "stelah"); m("perbaikan", "prbaikan", "perbaikn")
        m("ganti", "gnti"); m("bocor", "bcor", "bocr"); m("rusak", "rsk", "rusk"); m("spare part", "sparepart"); m("oke", "ok", "okey"); m("habis", "hbs", "abis"); m("dapat", "dpt", "dpat"); m("sampai", "smp", "smpe", "sampe"); m("ada", "ad"); m("berangkat", "brgkt", "brngkt")
    }
    private val NUMBER_NEXT = Regex("^[ -]?\\d")
    private val WORD = Regex("(?<![\\p{L}\\d'/])[\\p{L}/']+(?![\\p{L}\\d'])")

    /** Kalimat yang sama dengan singkatan yang diuraikan. Huruf besar di awal kata dipertahankan; kode unit dan angka tidak disentuh. */
    fun full(text: String): String = WORD.replace(text) { m ->
        val w = FULL[m.value.lowercase(Locale.ROOT)] ?: return@replace m.value
        // "TD 12" bisa kode unit, "unit td sudah dicek" bukan.
        if (w == "tadi" && NUMBER_NEXT.containsMatchIn(text.substring(m.range.last + 1))) return@replace m.value
        if (m.value.first().isUpperCase() && m.value.drop(1).all { it.isLowerCase() }) w.replaceFirstChar { it.uppercase(Locale.ROOT) } else w
    }
}
