# Membagikan aplikasi beserta yang sudah diajarkan (sejak 2.2.0)

*Lainnya → Bagikan aplikasi* membuat **satu berkas APK** yang bisa dikirim lewat WhatsApp (sebagai dokumen) atau disimpan ke HP dulu. Di HP penerima, berkas itu dipasang
seperti biasa, dan asistennya langsung memakai yang sudah Anda ajarkan. Tidak ada langkah ekspor atau impor.

## Yang ikut dan yang tidak

| Ikut (masing-masing bisa dimatikan) | Tidak pernah ikut |
|---|---|
| Contoh laporan dan bukan laporan, isian yang dibetulkan, komponen dan nama yang dipilih, cara Anda bertanya | Laporan dan arsip pesan |
| Istilah lapangan dan ejaan unit yang diajarkan ("merah = EX") | PIN, sidik jari, dan kunci enkripsi |
| Pengetahuan Base Control (unit, man power, ketentuan, kasus log) | Aturan per pengirim, karena nama kontak di HP lain bisa berbeda |
| Nama grup yang dibaca, hanya sebagai saran | Izin membaca notifikasi; Android mengharuskan pemilik HP menyalakannya sendiri |

Contohnya potongan pesan grup, dan pengetahuannya berisi nama karyawan. Tanpa kata sandi, siapa pun yang memegang berkasnya bisa membuka bekalnya, jadi kirim hanya ke yang
berhak. Dengan *Kunci dengan kata sandi* (AES-256-GCM, PBKDF2), bekalnya baru terbuka sesudah penerima menulis kata sandinya.

Berkas aplikasinya sekitar 27 MB. Kirim sebagai **dokumen** di WhatsApp, atau *Simpan ke HP dulu*.

## Otaknya dibagikan terpisah (sejak 3.2.0)

Bila [otak asisten](OTAK_ASISTEN.md) terpasang, halaman yang sama punya bagian *Otak asisten*: semua berkasnya sekaligus, satu per satu, atau disimpan ke folder (misalnya kartu memori). Tiap berkas paling besar
512 MB, jadi bisa dikirim lewat WhatsApp sebagai dokumen atau Quick Share, dan bila satu gagal cukup satu itu yang diulang. Penerima yang punya internet cepat bisa mengunduhnya sendiri dari halaman
unduhannya; isinya sama persis.

## Di HP penerima

1. Berkasnya dipasang. Bila MessageVault sudah ada, dipasang di atasnya; data di sana tidak hilang.
2. Saat dibuka, bekalnya **digabung** dengan yang sudah ada. Bila bertentangan, pelajaran di HP itu yang dipakai. Pengetahuan yang dimasukkan sendiri di sana tidak diganti.
3. Beranda memberi tahu apa saja yang diterima. Bekal yang sama tidak diterima dua kali, dan pelajaran yang dilupakan di sana tidak kembali sendiri.

Bekalnya ikut terbawa bila penerima membagikan lagi aplikasinya. Memperbarui aplikasi tidak menghapus pelajaran di HP mana pun, karena pelajaran disimpan di data aplikasi.

## Cara kerjanya

Tanda tangan APK disimpan di *APK Signing Block*, sebelum daftar isi ZIP. Blok itu berisi pasangan nomor dan isi, dan Android mengabaikan nomor yang tidak dikenalnya
([dokumentasi skema v2](https://source.android.com/docs/security/features/apksigning/v2)). Bekalnya dititipkan sebagai satu pasangan tambahan, jadi isi dan tanda tangan aplikasinya tidak
berubah dan berkasnya tetap bisa dipasang di atas versi sebelumnya. Karena titipan itu di luar yang ditandatangani, isinya diperlakukan sebagai data dari luar: dibaca sebagai pelajaran
dengan batas ukuran, dan tidak pernah dijalankan.
