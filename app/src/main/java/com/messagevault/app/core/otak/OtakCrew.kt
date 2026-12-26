package com.messagevault.app.core.otak

/** Beberapa inti prosesor yang bekerja bersama: [threads] utas di inti-inti [cores]; kosong = Android yang memilih. */
data class OtakCrew(val threads: Int, val cores: List<Int>) {
    companion object {
        private const val MIN = 2

        /**
         * Susunan yang pantas dicoba di HP ini. Prosesor HP berisi inti kencang dan inti hemat daya; memakai semuanya kadang lebih cepat, kadang yang kencang
         * malah menunggu yang hemat daya. Tidak bisa ditebak dari namanya, jadi otaknya mencoba dan mengukur sendiri. [strength] = kekuatan tiap inti;
         * null atau 0 = tidak terbaca.
         */
        fun choices(strength: List<Int?>): List<OtakCrew> {
            val n = strength.size
            if (n <= MIN || strength.any { it == null || it <= 0 }) return listOf(OtakCrew((n - 1).coerceIn(MIN, 6), emptyList()))
            val order = strength.indices.sortedByDescending { strength[it]!! }
            val top = strength[order.first()]!!
            val out = ArrayList<OtakCrew>()
            // Batas antara dua kelompok inti: kekuatannya turun lebih dari seperlima.
            for (k in MIN..n) if (k == n || strength[order[k]]!! < strength[order[k - 1]]!! * 0.8) out += OtakCrew(k, order.take(k).sorted())
            // Bila semuanya sama kuat, satu inti disisakan untuk aplikasinya.
            if (out.size == 1 && strength.all { it!! >= top * 0.8 }) return listOf(OtakCrew(n, emptyList()), OtakCrew((n - 1).coerceAtLeast(MIN), emptyList()))
            return out.take(MAX)
        }

        private const val MAX = 3

        /** Bentuk yang dibaca mesinnya: {banyak utas, banyak inti, inti ...} berturut-turut. */
        fun encode(list: List<OtakCrew>): IntArray = list.flatMap { listOf(it.threads, it.cores.size) + it.cores }.toIntArray()
    }
}
