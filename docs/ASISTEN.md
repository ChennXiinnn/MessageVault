# Asisten: membaca, belajar, dan menjawab (sejak 2.0.0)

Asisten berjalan **seluruhnya di HP**. Tidak ada layanan AI di internet, dan aplikasi ini tidak punya izin INTERNET.
Tugasnya tiga: memisahkan laporan dari pesan lain, membaca isi laporannya ke dalam isian, dan belajar dari jawaban Anda.

## Yang dibaca dari satu pesan

| Bagian | Cara membacanya |
|---|---|
| Laporan atau bukan, dan jenisnya | Aturan panduan (format, unit, status, jam) digabung dengan jaringan saraf kecil 10 maksud. Lihat [PENYARING_BD.md](PENYARING_BD.md) |
| Unit, HM/KM, jam mulai dan selesai, status | Aturan. Hanya diisi bila tertulis; yang tidak ada ditulis "belum tertulis" |
| Problem, tindakan, lokasi, mekanik, yang ditunggu, operator | Format berlabel dibaca dari labelnya. Kalimat bebas dibaca model penanda kata (rantai CRF, ±230 KB); hasilnya ditandai *dibaca asisten* dan digarisbawahi di pesan aslinya |

Satu baris berisi dua unit atau lebih ("DT 903 kopling slip, DT 906 lampu mati") dipecah per unit, masing-masing dengan status dan
problemnya sendiri.

**Yang disalin tetap pesan aslinya.** Isian yang Anda betulkan dipakai untuk tampilan, rekap, dan pelajaran asisten; teks yang ditempel ke alat Base
Control tidak berubah, kecuali kode unit yang salah ketik dan pemisah label berhias ([rinciannya](PENYARING_BD.md#teks-salinan-bagian-71--97)). Perubahannya selalu ditulis
di lembar laporannya.

## Cara asisten belajar

1. **Dari jawaban Anda.** *Ya, laporan* / *Bukan* pada pesan yang ia ragukan, *Hapus → Bukan laporan*, *Ini laporan* di Disaring, dan ganti jenis.
2. **Dari pembetulan isian.** Ketuk isian yang salah di lembar laporan, lalu ketik atau ketuk katanya di pesan.
3. **Dari unit yang ia tanyakan** (sejak 2.1.1). Jawaban "Merah 950 itu EX-950" membuat kata *merah* dibaca EX untuk nomor lain juga.
4. **Langsung berlaku** untuk pesan yang mirip (nomor unit dan jam boleh berbeda).
5. **Tiap malam, sekitar pukul 02.30,** semua jawaban dilatih menjadi penyesuaian kecil di atas model bawaan. Perlu sedikitnya 5 jawaban atau 5 pembetulan.

Hasil belajar **diuji dulu sebelum dipakai**:

- pada jawaban Anda sendiri, dengan cara menyisihkan sebagian yang tidak ikut dilatih;
- pada 428 soal bawaan. Bila nilainya turun, hasilnya dibuang dan kemampuan lama tetap dipakai.

Riwayatnya tampil di *Asisten → Yang sudah dipelajari*, termasuk yang ditolak. *Batalkan terakhir* mengembalikan kemampuan sebelumnya, tiap
pelajaran bisa dilupakan satu per satu, dan *Lupakan semua* mengembalikannya ke kemampuan bawaan. Belajar malam bisa dimatikan.

Yang tidak berubah walaupun ia belajar: laporan yang jelas tertulis BD/RFU atau berformat tidak pernah hilang karena pelajaran.

## Angka ketepatan dan tingkatannya

Ketepatan dihitung hanya dari **laporan yang sudah Anda periksa** dalam 14 hari: yang disalin tanpa diubah dihitung tepat, yang dihapus sebagai *Bukan
laporan* atau diambil dari *Disaring* dihitung meleset. Tidak ada angka perkiraan; selama belum ada yang diperiksa, tertulis "Belum ada".

| Tingkat | Laporan yang diperiksa (14 hari) | Ketepatan |
|---|---|---|
| Baru | – | – |
| Belajar | 20 | – |
| Terampil | 40 | 90% |
| Mahir | 80 | 95% |
| Ahli | 150 | 98% |

## Pertanyaan yang bisa dijawab

Dijawab dari laporan yang tersimpan, tanpa menebak: unit yang belum RFU, cerita satu unit ("DT 901 kenapa?"), rekap shift, siapa mekaniknya, berapa lama BD,
unit yang paling sering BD, laporan yang belum lengkap, dan pencarian kata ("yang ada kata hose minggu ini"). Bila pertanyaannya tidak dikenali, ia
mengatakannya dan memberi contoh.

*Belum RFU* dihitung dari dua shift terakhir. RFU yang dikirim sesudahnya menutup unitnya; laporan greasing dan inspeksi tidak, karena sering
dikerjakan sambil unitnya BD. Bila jam mulai atau selesai tidak tertulis, lamanya dihitung dari jam kirim dan itu disebutkan.

Dengan [pengetahuan Base Control](PENGETAHUAN.md) dimasukkan, ia juga menjawab "komponen untuk rem blong?" dan "siapa Dimas?".

## Penyimpanan

Tabel database versi 5: `bd_field_lessons` (isian yang dibetulkan), `bd_trainings` (riwayat dan hasil belajar), `bd_daily` (ketepatan harian).
Teks, nilai, dan kemampuannya terenkripsi AES-256-GCM dengan kunci di Android Keystore. *Hapus seluruh arsip* ikut menghapusnya.

## Hasil uji

| Uji | Hasil |
|---|---|
| Soal tulisan tangan: laporan | 181 dari 184 langsung masuk, 3 *Perlu cek*, 0 hilang |
| Soal tulisan tangan: bukan laporan | 243 dari 245 disaring, 1 *Perlu cek*, 1 salah masuk |
| Belajar dari 22 koreksi buatan | dari 11 menjadi 20 yang benar pada contoh yang tidak dilatih; nilai soal bawaan tetap |
| Koreksi yang sengaja salah | hasil belajarnya ditolak ujian |

Soal dan data latihnya buatan (tidak ada pesan, nama, atau nomor unit asli), jadi angka ini belum tentu sama di grup Anda. Angka yang berlaku untuk grup Anda
adalah yang tampil di halaman Asisten.

## Melatih ulang

Lihat [tools/bd-ai/README.md](../tools/bd-ai/README.md).
