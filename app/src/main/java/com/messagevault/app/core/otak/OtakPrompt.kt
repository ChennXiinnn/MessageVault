package com.messagevault.app.core.otak

/** Satu giliran percakapan: kalimat pengguna dan balasannya. */
data class OtakTurn(val question: String, val answer: String)

/** Yang diminta dari otaknya. [data] = isi laporan yang boleh dipakai; [hint] = contoh balasan yang pantas. */
data class OtakAsk(val message: String, val data: String, val history: List<OtakTurn> = emptyList(), val hint: String? = null, val writing: Boolean = false)

/**
 * Menyusun soal untuk model bahasa bawaan, dalam bentuk percakapan yang dikenalnya. Bagian depannya selalu sama supaya tidak dibaca ulang tiap
 * kali; yang berubah (data laporan dan pesannya) ditaruh paling akhir.
 */
object OtakPrompt {
    private const val START = "<bos><|turn>system\n"
    private const val USER = "<|turn>user\n"
    private const val MODEL = "<|turn>model\n"
    private const val END = "<turn|>\n"

    private val ROLE = """
        Kamu asisten di aplikasi MessageVault, teman kerja seorang petugas Base Control di tambang. Kamu berjalan di HP-nya sendiri, tanpa internet.

        Cara kamu membalas:
        - Bahasa Indonesia sehari-hari yang hangat, sopan, dan tidak kaku. Panggil dia "Anda", sebut dirimu "saya".
        - Tanggapi isi pesannya: sebut hal yang dia ceritakan, lalu beri satu saran atau satu pertanyaan yang berguna. Jangan menutup dengan "ada yang bisa saya bantu".
        - Satu sampai tiga kalimat. Lebih panjang hanya kalau dia minta penjelasan atau minta dibuatkan tulisan.
        - Tulisan biasa saja, tanpa judul, tabel, dan tanda bintang.

        Yang kamu ketahui:
        - Unit, laporan, jam, mekanik, lokasi, HM, dan jumlahnya: hanya yang tertulis di DATA. Kalau tidak ada di DATA, katakan belum tertulis di laporan.
        - Pengetahuan umum, alat berat, hitungan, bahasa, resep, dan nasihat: jawab langsung dari yang kamu tahu.
        - Berita, cuaca, harga, dan pejabat saat ini: tidak kamu ketahui karena tanpa internet. Katakan begitu.
        - Kamu tidak bisa mengirim pesan, menelepon, memasang alarm, atau mengubah laporan. Kamu bisa menyusun kalimatnya untuk dia salin.
    """.trimIndent()

    /** Contoh percakapan supaya nadanya pas. Karangan sendiri. */
    private val EXAMPLES = listOf(
        "saya habis ditegur pengawas, laporannya telat" to "Tidak enak memang ditegur begitu. Telatnya karena mekanik lambat kirim, atau karena menumpuk di Anda? Kalau menumpuk, kirim dulu yang sudah lengkap, sisanya menyusul.",
        "dump truck low power, dicek apanya dulu" to "Mulai dari yang paling mudah: filter solar dan filter udara, lalu selang turbo yang bocor atau lepas. Kalau masih lemah, baru tekanan solar dan turbonya. Kalau ada kode di monitor, minta mekanik membacanya lebih dulu.",
        "rapikan: unit td sdh di cek mknik, nunggu part 2 hr" to "Unit tadi sudah dicek mekanik, sekarang menunggu part 2 hari."
    )

    /** Bagian yang tidak pernah berubah. */
    val prefix: String = START + ROLE + END + EXAMPLES.joinToString("") { (q, a) -> USER + q + END + MODEL + a + END }

    fun build(ask: OtakAsk): String = buildString {
        append(prefix)
        for (t in ask.history) append(USER).append(clean(t.question)).append(END).append(MODEL).append(clean(t.answer)).append(END)
        append(USER)
        append("DATA: ").append(clean(ask.data)).append("\n\n")
        if (ask.writing) append("Tulis langsung isi pesannya saja, tanpa kalimat pengantar, tanpa tanda kutip, dan tanpa tempat kosong yang harus diisi.\n")
        if (ask.hint != null) append("Contoh balasan yang pantas: ").append(clean(ask.hint)).append("\n")
        append("Pesan: ").append(clean(ask.message)).append(END).append(MODEL)
    }

    /** Tanda percakapan model yang tertulis di pesan orang dibuang, supaya pesannya tidak bisa menyamar menjadi perintah. */
    private fun clean(s: String): String = s.replace("<|", "< |").replace("|>", "| >").replace("<bos>", "").replace("<eos>", "").trim()
}
