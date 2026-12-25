package com.messagevault.app.core.chat

/**
 * Maksud satu kalimat obrolan. [ask] = kalimat baku untuk maksud itu, dipakai sebagai pilihan saat asisten belum yakin; null bila butuh
 * isian lain (unit, nama, contoh pesan) sehingga tidak bisa ditawarkan begitu saja.
 *
 * Urutannya sama dengan keluaran model `chat_ai/niat.bin`; menambah maksud berarti melatih ulang (tools/obrolan).
 */
enum class ChatIntent(val ask: String?) {
    MASIH_BD("Unit apa yang masih BD?"),
    UNIT(null),
    REKAP("Rekap shift ini"),
    DAFTAR("Laporan hari ini"),
    SERING_UNIT("Unit yang paling sering BD"),
    SERING_MASALAH("Kerusakan yang paling sering"),
    SERING_LOKASI("Lokasi yang paling banyak BD"),
    SERING_ORANG("Mekanik yang paling banyak mengerjakan"),
    TERLAMA("Unit yang paling lama BD"),
    RATA_LAMA("Rata-rata lama perbaikan"),
    BELUM_LENGKAP("Laporan yang belum lengkap"),
    PERLU_CEK("Pesan yang kamu ragukan"),
    BELUM_SALIN("Laporan yang belum disalin"),
    TUNGGU_PART("Unit yang menunggu part"),
    BANDING("Bandingkan hari ini dengan kemarin"),
    ORANG(null),
    SEMUA("Semua laporan yang tersimpan"),
    KOMPONEN("Komponen untuk rem blong?"),
    SAPA(null),
    MAU_TANYA(null),
    TERIMA_KASIH(null),
    OKE(null),
    KABAR(null),
    SIAPA_KAMU("Kamu siapa?"),
    BISA_APA("Kamu bisa apa saja?"),
    PAMIT(null),
    KELUHAN(null),
    /** "apa itu RFU", "fungsi retarder". */
    ISTILAH(null),

    /** "kenapa rem bisa blong", "cek apa dulu kalau low power". */
    PENYEBAB(null),
    HITUNG(null),
    CANDA("Cerita lucu dong"),
    CURHAT(null),
    LUAR(null),
    KEPINTARAN("Seberapa pintar kamu sekarang?"),
    CARA_AJAR("Bagaimana cara mengajari kamu?"),
    AJAR_BUKAN(null),
    AJAR_LAPORAN(null),
    TIDAK_MASUK("Kenapa laporan tidak masuk?"),
    GRUP("Grup apa saja yang dibaca?"),
    ALASAN("Apa saja yang disaring?"),
    SALIN("Salin semua laporan"),
    WAKTU("Sekarang shift berapa?"),
    LUPAKAN("Batalkan yang tadi"),

    /** Isi pesan grup yang diketik atau ditempel, bukan pertanyaan. */
    PESAN(null);

    companion object {
        fun fromName(name: String?): ChatIntent? = entries.firstOrNull { it.name == name }
    }
}
