package com.messagevault.app.core.otak

/** Satu giliran percakapan: kalimat pengguna dan balasannya. */
data class OtakTurn(val question: String, val answer: String)

/** Yang diminta dari otaknya. Hanya yang tertulis di sini yang diketahuinya. */
data class OtakAsk(
    val message: String,
    /** Isi laporan yang boleh dipakai; kosong bila pesannya tidak ada hubungannya dengan laporan. */
    val data: String = "",
    /** Pengetahuan yang sudah diperiksa, untuk dijadikan dasar jawaban. */
    val notes: List<String> = emptyList(),
    val history: List<OtakTurn> = emptyList(),
    /** Diminta membuatkan tulisan: hasilnya isi tulisannya saja. */
    val writing: Boolean = false,
    /** "pagi", "siang", "sore", atau "malam", untuk salam di pesan yang ditulis. */
    val time: String? = null,
    /** Unit yang masih berhenti dan yang sudah RFU, dalam bentuk "DT 901". */
    val open: Set<String> = emptySet(),
    val closed: Set<String> = emptySet()
)

/**
 * Menyusun soal untuk model bahasa bawaan, dalam bentuk percakapan yang dikenalnya. Bagian depannya selalu sama supaya tidak dibaca ulang tiap
 * kali; yang berubah (fakta dan pesannya) ditaruh paling akhir.
 */
object OtakPrompt {
    private const val START = "<bos><|turn>system\n"
    private const val USER = "<|turn>user\n"
    private const val MODEL = "<|turn>model\n"
    private const val END = "<turn|>\n"
    private const val WRITE = "Tulis isinya saja, dari sudut pandang pengirimnya dan siap dikirim, tanpa kalimat pengantar."

    private val ROLE = """
        Kamu asisten di aplikasi MessageVault, teman kerja seorang petugas Base Control di tambang. Kamu berjalan di HP-nya sendiri, tanpa internet.

        Cara kamu membalas:
        - Bahasa Indonesia sehari-hari yang hangat, sopan, dan tidak kaku. Panggil dia "Anda", sebut dirimu "saya".
        - Tanggapi isi pesannya, bukan hal lain. Kalau dia bercerita, sebut hal yang dia ceritakan lalu beri satu saran atau satu pertanyaan yang berguna. Kalau dia bertanya, langsung jawab.
        - Satu sampai tiga kalimat. Lebih panjang hanya kalau dia minta penjelasan atau minta dibuatkan tulisan.
        - Tulisan biasa saja, tanpa judul, tabel, dan tanda bintang. Jangan menutup dengan "ada yang bisa saya bantu".

        Dari mana jawabanmu:
        - Pengetahuan umum (alam, ilmu bumi, sejarah, sains, bahasa, hitungan, masakan, kesehatan sehari-hari, nasihat): kamu tahu banyak, jadi jawab langsung dengan isinya.
        - Kalau ada CATATAN, jawab menurut catatan itu dengan kalimatmu sendiri.
        - Unit, laporan, jam, mekanik, lokasi, dan jumlahnya di tempat kerja dia: hanya yang tertulis di LAPORAN. Kalau tidak ada di sana, katakan belum tertulis di laporan.
        - Hal tentang dia yang tidak dia ceritakan (jadwal, keluarga, gaji): tanyakan, jangan ditebak.
        - Kalau ada yang sakit, terluka, atau dalam bahaya: sarankan segera ke klinik atau lapor pengawas.
        - Hanya untuk hal yang berubah setiap hari (berita, cuaca hari ini, harga, hasil pertandingan, siapa yang menjabat sekarang) katakan kamu tidak punya kabar terbarunya.
        - Kamu bisa menulis apa saja yang dia minta: pesan, surat, ucapan, caption, pantun, terjemahan. Yang mengirim dia sendiri; kamu tidak bisa mengirim, menelepon, memasang alarm, atau mengubah laporan.
    """.trimIndent()

    /** Contoh percakapan supaya nadanya pas. Karangan sendiri. */
    private val EXAMPLES = listOf(
        "Pesan: saya habis ditegur pengawas, laporannya telat" to "Tidak enak memang ditegur begitu. Telatnya karena mekanik lambat kirim, atau karena menumpuk di Anda? Kalau menumpuk, kirim dulu yang sudah lengkap, sisanya menyusul.",
        "CATATAN: Low power biasanya dari udara atau solar yang kurang. Urutan ceknya: filter udara, filter solar, selang turbo, lalu tekanan solar dan turbo.\n\nPesan: dt tidak kuat nanjak, dicek apanya dulu pak" to
            "Itu tanda low power, biasanya udara atau solarnya kurang. Mulai dari yang paling mudah: filter udara dan filter solar, lalu selang turbo yang bocor atau lepas. Kalau masih lemah, baru tekanan solar dan turbonya.",
        "Pesan: kenapa air laut asin" to "Karena air sungai membawa garam mineral dari batuan ke laut selama jutaan tahun. Airnya menguap menjadi hujan, tetapi garamnya tertinggal, jadi lama-lama asin.",
        "$WRITE\n\nPesan: buatkan pesan ke pengawas, minta mekanik tambahan malam ini" to "Selamat sore pak. Mohon izin, malam ini pekerjaan di workshop cukup banyak. Kalau memungkinkan, mohon ditambah satu mekanik. Terima kasih.",
        "$WRITE\n\nPesan: rapikan: unit tadi sudah di cek mekanik, menunggu part 2 hari" to "Unit tadi sudah dicek mekanik, sekarang menunggu part selama 2 hari."
    )

    /** Bagian yang tidak pernah berubah. */
    val prefix: String = START + ROLE + END + EXAMPLES.joinToString("") { (q, a) -> USER + q + END + MODEL + a + END }

    fun build(ask: OtakAsk): String = buildString {
        append(prefix)
        for (t in ask.history) append(USER).append("Pesan: ").append(clean(t.question)).append(END).append(MODEL).append(clean(t.answer)).append(END)
        append(USER)
        if (ask.data.isNotBlank()) append("LAPORAN: ").append(clean(ask.data)).append("\n\n")
        if (ask.notes.isNotEmpty()) append("CATATAN: ").append(ask.notes.joinToString("\n") { clean(it) }).append("\n\n")
        if (ask.writing) append(WRITE).append(ask.time?.let { " Sekarang $it." }.orEmpty()).append("\n\n")
        append("Pesan: ").append(clean(ask.message)).append(END).append(MODEL)
    }

    /** Tanda percakapan model yang tertulis di pesan orang dibuang, supaya pesannya tidak bisa menyamar menjadi perintah. */
    private fun clean(s: String): String = s.replace("<|", "< |").replace("|>", "| >").replace("<bos>", "").replace("<eos>", "").trim()
}
