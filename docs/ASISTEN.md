# Asisten: membaca, belajar, dan menjawab (sejak 2.0.0)

Asisten berjalan **seluruhnya di HP**. Tidak ada layanan AI di internet; obrolannya, arsip pesan, dan yang ia pelajari tidak pernah dikirim ke mana pun.
Tugasnya tiga: memisahkan laporan dari pesan lain, membaca isi laporannya ke dalam isian, dan belajar dari jawaban Anda.

## Yang dibaca dari satu pesan

| Bagian | Cara membacanya |
|---|---|
| Laporan atau bukan, dan jenisnya | Aturan panduan (format, unit, status, jam) digabung dengan jaringan saraf kecil 10 maksud. Lihat [PENYARING_BD.md](PENYARING_BD.md) |
| Unit, HM/KM, jam mulai dan selesai, status | Aturan. Hanya diisi bila tertulis; yang tidak ada ditulis "belum tertulis". Jam BD yang tidak ditulis memakai jam pesannya dikirim di grup, dengan keterangan itu (sejak 3.1.0) |
| Problem, tindakan, lokasi, mekanik, yang ditunggu, operator | Format berlabel dibaca dari labelnya. Kalimat bebas dibaca model penanda kata (rantai CRF, ±230 KB); hasilnya ditandai *dibaca asisten* dan digarisbawahi di pesan aslinya |

Satu baris berisi dua unit atau lebih ("DT 903 kopling slip, DT 906 lampu mati") dipecah per unit, masing-masing dengan status dan
problemnya sendiri.

**Yang disalin tetap pesan aslinya.** Isian yang Anda betulkan dipakai untuk tampilan, rekap, dan pelajaran asisten; teks yang ditempel ke alat Base
Control tidak berubah, kecuali kode unit yang salah ketik dan pemisah label berhias ([rinciannya](PENYARING_BD.md#teks-salinan-bagian-71--97)). Perubahannya selalu ditulis
di lembar laporannya.

## Cara asisten belajar

1. **Dari jawaban Anda.** *Ya, laporan* / *Bukan* pada pesan yang ia ragukan, *Hapus → Bukan laporan*, *Ini laporan* di Disaring, dan ganti jenis.
2. **Dari pembetulan isian.** Ketuk isian yang salah di lembar laporan, lalu ketik atau ketuk katanya di pesan. Atau tulis di obrolan: "lokasi DT 901 harusnya workshop".
3. **Dari unit yang ia tanyakan atau yang Anda ganti** (diganti: sejak 2.4.0):
   - "Merah 950 itu EX-950" membuat kata *merah* dibaca EX untuk nomor lain juga, dan "904 itu DT-904" membuat nomor itu diingat.
   - Kode yang ditulis baku tetapi salah ("DT 950" padahal EX-950) diingat hanya bila DT-950 memang tidak ada. Yang memang ada tidak pernah selalu diganti.
   - Tanpa daftar unit Base Control, penggantian itu pasti hanya untuk **pengirim yang sama**. Orang lain yang menulisnya sama ditanyakan dulu; bila jawabannya sama, berlaku untuk
     semua orang, dan bila ternyata unitnya memang ada, penggantiannya dilupakan.
4. **Langsung berlaku** untuk pesan yang mirip (nomor unit dan jam boleh berbeda), yang sudah maupun yang akan masuk. Jumlah laporan lain yang ikut dibetulkan ditulis, dan semuanya
   bisa diurungkan.
5. **Beberapa detik sesudah pembetulan** (sejak 2.4.0), dan sekali lagi sekitar pukul 02.30, semua jawaban dilatih menjadi penyesuaian kecil di atas model bawaan, supaya cara menulis
   yang baru juga dikenali di kalimat lain. Cukup satu pembetulan isian, atau 5 jawaban laporan atau bukan.

Hasil belajar **diuji dulu sebelum dipakai**:

- pada jawaban Anda sendiri, dengan cara menyisihkan sebagian yang tidak ikut dilatih;
- pada 428 soal bawaan. Bila nilainya turun, hasilnya dibuang dan kemampuan lama tetap dipakai.

Riwayatnya tampil di *Asisten → Yang sudah dipelajari*, termasuk yang ditolak. *Batalkan terakhir* mengembalikan kemampuan sebelumnya, tiap
pelajaran bisa dilupakan satu per satu, dan *Lupakan semua* mengembalikannya ke kemampuan bawaan. Belajar sendiri bisa dimatikan.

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

## Mengobrol dengan asisten (sejak 2.2.0)

Halaman *Asisten* adalah obrolan biasa. Kalimatnya bebas, boleh disingkat atau salah ketik, dan pertanyaan lanjutannya tidak perlu mengulang unit atau harinya:

| Contoh | Yang terjadi |
|---|---|
| "unit apa yang masih BD?" lalu "yang paling lama kenapa?" | Dijawab dari laporan yang tersimpan; ketuk satu baris untuk membuka laporannya |
| "DT 901 kenapa?", "siapa mekaniknya?", "sudah berapa lama?" | Unit yang sedang dibahas diingat |
| "berapa BD kemarin?", "kalau minggu ini?", "yang RFU?" | Waktu dan jenis dari pertanyaan sebelumnya diingat |
| "exa yang masih BD?", "kalau dozer?", "rekap DT tadi malam" | Hanya jenis unit itu; sebutan yang Anda ajarkan ikut dimengerti |
| "siapa yang lapor DT 901?", "jam berapa rusaknya?", "yakin?" | Pengirim dan jamnya, dan dari mana jawabannya |
| "semua laporan yang tersimpan" | Ringkasan semuanya, dan pertanyaan berikutnya dijawab dari semuanya juga |
| "rekap tadi malam", "bandingkan dengan kemarin", "kerusakan yang paling sering", "rata-rata lama perbaikan" | Dihitung dari laporan, dengan keterangan bila jamnya tidak tertulis |
| "DT 901 di mana?", "unit apa saja di workshop?", "HM DT 901 berapa?" | Dari [posisi dan HM](#posisi-dan-hm-unit-sejak-220) di pesan grup |
| "apa itu midlife", "low power cek apa dulu", "250 dibagi 8", "dari 19.20 sampai 04.15 berapa lama" | Istilah, penyebab umum, dan hitungan sederhana |
| "halo", "capek banget hari ini", "saya dimarahi atasan", "cerita lucu dong", "selamat natal" | Obrolan biasa: dibalas sesuai isi pesannya (sejak 2.4.0, sekitar 215 topik) |
| "cara balikin laporan yang terhapus", "kenapa ada tanda perlu cek", "aplikasi ini bisa di iPhone?" | Soal memakai aplikasinya dijawab dengan letak menunya yang sebenarnya (sejak 3.0.0) |
| "kalau unit kehabisan solar itu BD bukan", "bagaimana menghitung PA", "cara jump start aki" | Aturan kerja dan pengetahuan bengkel yang sudah diperiksa (sejak 3.0.0) |
| "unit yang BD 2x hari ini", "BD di atas 2 jam", "total jam BD DT 901", "laporan jam 8 sampai jam 10", "RFU tapi tidak ada BD-nya" | Dihitung dari laporannya (sejak 3.0.0). BD 2x = BD dua kali atau lebih pada tanggal shift yang sama, dan semua kejadiannya ditulis; yang belum RFU dihitung sampai sekarang |
| "buatkan laporan BD 2x", "buatkan laporan BD di atas 2 jam" | Daftarnya disusun menjadi pesan yang tinggal disalin (sejak 3.0.0) |
| "kirim laporan ke atasan", "buatkan laporan DT 907 ke pengawas" | Disusunkan dari laporannya, tinggal disalin; yang mengirim tetap Anda (sejak 3.0.0) |
| "DT 901 seharusnya DT 910", "ubah DT 901 jadi RFU", "problem DT 901 harusnya rem blong" | Laporannya dibetulkan, ditunjukkan hasilnya, dan langsung dipelajari (sejak 2.4.0) |
| "balas pesan ini: pak DT 901 sudah ready?", "buatkan pesan minta laporan dilengkapi" | Disusunkan dari laporannya, tinggal disalin ke WhatsApp (sejak 2.4.0) |
| "kalau saya tulis oke gas jawab siap komandan" | Balasannya diingat (sejak 2.4.0). Pertanyaan tentang unit tetap dijawab dari laporannya |
| "nama saya Budi", "ingat: besok ada audit", "apa yang kamu ingat tentang saya?" | Diingat di HP ini saja; tidak ikut dibagikan atau dicadangkan (sejak 2.4.0) |
| Pesan grup yang ditempel | Dinilai laporan atau bukan, lalu ditanyakan apakah dimasukkan |
| "bukan laporan: DT 911 perdana RNI", "exka itu EX" | Diajari; langsung berlaku untuk pesan yang mirip |
| "hapus laporan DT 901" | Ditunjukkan dulu yang mana, baru dihapus |
| "DT 901 sudah diinput belum?", "yang belum diinput apa saja", "cek sheet" | Dari hasil [Cek laporan](PANTAUAN.md), beserta tombol membukanya (sejak 3.2.0). Sejak 3.4.0 satu jawaban menghubungkan chat grup, laporan, dan baris sheetnya |
| "unit apa yang masih BD?", "DT 901 sudah ready?", "apa saja yang RFU", "berapa unit continue" | Dari keadaan semua unit dengan patokan sheet, angkanya sama dengan di Cek laporan dan Beranda (sejak 3.6.0). Unit yang sudah RFU di sheet tidak disebut BD lagi, dan yang belum diinput disebut begitu |
| "DT 901 ini pendingan tadi malam atau bukan?", "temuan awal apa saja?" | Dari Cek laporan (sejak 3.4.0) |
| "ayo latihan" | Ia menunjukkan pesan yang ia ragukan satu per satu |

Yang terakhir dikerjakan (belajar, membetulkan, memasukkan, menghapus, menyalin) selalu bisa dibatalkan dengan *Batalkan yang tadi*.

**Sejak 3.0.0** obrolan bebas, pertanyaan umum, dan permintaan menulis dikerjakan model bahasa; sejak 3.2.0 modelnya dipasang terpisah sebagai [otak asisten](OTAK_ASISTEN.md). Yang di bawah ini berlaku
untuk semua jawaban tentang laporan, dan untuk seluruh obrolan bila otaknya belum dipasang atau HP-nya tidak kuat menjalankannya.

**Batasnya.** Ini bukan AI besar seperti Claude atau ChatGPT: ia tidak memakai layanan apa pun di internet, jadi pertanyaan Anda dan isi arsipnya tidak pernah keluar dari HP. Maksud
kalimat dikenali jaringan saraf kecil (0,8 MB) yang dilatih dari kalimat buatan, dan angkanya selalu dihitung dari laporan. Yang tidak ia ketahui ia katakan tidak tahu;
yang belum ia mengerti ia tanyakan balik dengan pilihan, dan pilihan Anda diingat (*Yang sudah dipelajari → Cara Anda bertanya*). Jawaban yang tidak pas bisa dibetulkan saat itu juga
dengan *Ajari jawabannya*. Balasan obrolan biasa dipilih dari kalimat yang sudah disiapkan (`chat_ai/balasan.txt`), bukan dikarang.

*Belum RFU* dihitung dari dua shift terakhir. RFU yang dikirim sesudahnya menutup unitnya; laporan greasing dan inspeksi tidak, karena sering
dikerjakan sambil unitnya BD. Bila jam mulai atau selesai tidak tertulis, lamanya dihitung dari jam kirim dan itu disebutkan.

Sejak 3.1.0 laporannya dirangkai menurut kebiasaan di grup, sama seperti di website Laporan BD:

- Operatornya menulis ready lebih dulu dan laporan mekaniknya menyusul (sampai 36 jam) = **satu kejadian**, bukan BD 2x. Jam selesainya memakai jam yang ditulis mekanik.
- START mekanik yang lebih lambat dari laporan pertama tidak menggeser jam BD-nya; yang lebih awal menggesernya.
- Temuan yang unitnya masih jalan ke workshop belum BD. Saat "sudah tiba", BD mulai, dan masalahnya diambil dari temuan itu.

Dengan [pengetahuan Base Control](PENGETAHUAN.md) dimasukkan, ia juga menjawab "komponen untuk rem blong?" dan "siapa Dimas?".

## Posisi dan HM unit (sejak 2.2.0)

Dari **semua pesan di grup yang dipilih**, laporan atau bukan, asisten mencatat tempat dan HM unit yang disebut: "DT 901 di parkiran timur", "Quarry: DT 901, 904",
daftar HM satu shift, atau isian di laporan. Tiap catatan membawa jam dan pengirimnya.

- Pesan yang bukan laporan **tetap tidak masuk ke Cek laporan**. Catatannya ada di *Lainnya → Posisi dan HM unit* dan bisa ditanyakan di obrolan.
- Yang diminta ("tolong DT 901 geser ke quarry") atau ditanyakan bukan posisi. "Menuju CE 3" ditulis sebagai menuju, bukan sudah di sana.
- HM terbaru dipakai untuk mengenali unit yang hanya ditulis nomornya, dan untuk menandai HM yang **turun**, **naik lebih cepat daripada waktunya**, atau **kehilangan titiknya**
  ("615001" padahal terakhir 6.097).
- Pertama kali, 30 hari terakhir dibaca dari arsip pesan. Sesudah itu tiap pesan dibaca saat masuk. Disimpan terenkripsi, paling lama 60 hari; yang terakhir dari tiap unit tetap ada.
  Grup yang dilepas catatannya ikut dihapus.

## Membagikan aplikasi beserta yang sudah diajarkan (sejak 2.2.0)

*Lainnya → Bagikan aplikasi*: satu berkas APK berisi aplikasinya dan semua pelajarannya. Penerima cukup memasangnya; tidak ada ekspor atau impor. Rinciannya di
[BAGIKAN_APLIKASI.md](BAGIKAN_APLIKASI.md).

## Penyimpanan

Tabel database versi 5: `bd_field_lessons` (isian yang dibetulkan), `bd_trainings` (riwayat dan hasil belajar), `bd_daily` (ketepatan harian).
Obrolan (120 gelembung terakhir), posisi dan HM unit, serta catatan bekal yang diterima ada di berkas privat aplikasi.
Semuanya terenkripsi AES-256-GCM dengan kunci di Android Keystore. *Hapus seluruh arsip* ikut menghapusnya.

## Hasil uji

| Uji | Hasil |
|---|---|
| Soal tulisan tangan: laporan | 181 dari 184 langsung masuk, 3 *Perlu cek*, 0 hilang |
| Soal tulisan tangan: bukan laporan | 243 dari 245 disaring, 1 *Perlu cek*, 1 salah masuk |
| Maksud kalimat di obrolan (323 kalimat uji buatan, tidak ikut dilatih) | 322 dikenali; kalimat Anda bisa lebih beragam, dan yang meragukan ditanyakan balik |
| Balasan obrolan biasa (198 kalimat uji buatan yang tidak ada di pengetahuannya) | 170 tepat dan yakin, 25 tepat tetapi ragu, 3 meleset tetapi ragu, 0 yakin tetapi salah |
| Belajar dari 22 koreksi buatan | dari 11 menjadi 20 yang benar pada contoh yang tidak dilatih; nilai soal bawaan tetap |
| Koreksi yang sengaja salah | hasil belajarnya ditolak ujian |

Soal dan data latihnya buatan (tidak ada pesan, nama, atau nomor unit asli), jadi angka ini belum tentu sama di grup Anda. Angka yang berlaku untuk grup Anda
adalah yang tampil di halaman Asisten.

## Melatih ulang

Lihat [tools/bd-ai/README.md](../tools/bd-ai/README.md).
