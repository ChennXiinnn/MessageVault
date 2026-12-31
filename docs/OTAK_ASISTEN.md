# Otak asisten: model bahasa yang berkasnya terpisah (sejak 3.2.0)

Dengan **otak**, asistennya bisa mengobrol bebas, menjawab pertanyaan umum, dan menulis, sepenuhnya di HP: tanpa internet, dan obrolan Anda tidak dikirim ke mana pun. Di versi 3.0 dan
3.1 otaknya ditanam di dalam aplikasi. Sejak 3.2.0 **otaknya terpisah**:

- Aplikasinya kecil lagi (sekitar 24 MB), jadi tiap pembaruan juga kecil.
- Otaknya **dipasang sekali** dari beberapa berkas. Pembaruan aplikasi tidak menghapusnya.
- Otaknya boleh besar dan utuh, karena tidak lagi dibatasi 2 GB untuk satu berkas aplikasi.
- Tanpa otak, aplikasinya tetap lengkap untuk laporan; yang belum bisa hanya obrolan bebas dan menulis.

## Pilihannya

| Otak | Seluruhnya | Untuk | Nilai uji |
|---|---|---|---|
| **Otak penuh** | 4,2 GB, 8 berkas | HP dengan RAM 8 GB ke atas. Paling pintar dan paling luwes berbahasa Indonesia | 210 dari 236 |
| **Otak ringan** | 1,6 GB, 4 berkas | HP dengan RAM 6 GB, atau bila Otak penuh terasa lambat. Sama dengan otak bawaan versi 3.0 dan 3.1 | 199 dari 236 |

Keduanya boleh terpasang bersamaan; yang dipakai diganti dengan satu ketukan. Nilai ujinya dari 118 soal berbahasa Indonesia yang jawabannya bisa diperiksa (bengkel, pengetahuan umum, hitungan,
menulis, menuruti perintah, dan laporan), masing-masing dua kali. Nilai Otak ringan diukur sebelum kosakatanya dikurangi; bahasa Indonesianya sama.

## Memasangnya

1. *Lainnya → Otak asisten*. Ketuk tiap nomor bagian; berkasnya diunduh oleh **peramban HP** dari halaman Releases, bukan oleh aplikasi ini. Pakai Wi-Fi. Boleh satu per satu dan boleh dicicil.
2. *Pasang dari berkas*, tekan lama satu berkas, ketuk yang lain, lalu *Pilih*. Tiap bagian diperiksa sidiknya; yang rusak atau belum selesai diunduh disebut nomornya, dan yang lain tetap masuk.
3. *Hapus berkas unduhannya* mengosongkan ruang yang dipakai unduhan. Selama memasang, ruang yang diperlukan dua kali ukuran otaknya.

**Masih menyimpan berkas APK 3.0 atau 3.1?** Pilih berkas itu di langkah 2. Otak ringan diambil dari sana, tanpa mengunduh lagi.

Pertama kali dipakai, otaknya **disiapkan sekali**: petunjuk tetapnya dibaca, lalu dicoba susunan inti prosesor mana yang paling kencang di HP itu. Di HP yang lambat bisa beberapa menit; hasilnya disimpan,
jadi berikutnya tinggal dimuat.

## Membagikannya

*Lainnya → Bagikan aplikasi* mengirim aplikasinya (satu berkas kecil, beserta pelajarannya) dan otaknya (beberapa berkas) secara terpisah. Bagian otaknya bisa dikirim semua sekaligus, satu per satu, atau disimpan ke
folder, misalnya di kartu memori. Berkasnya disusun saat dikirim, jadi tidak memakan ruang tambahan, dan isinya persis sama dengan yang diterbitkan. Penerima memasangnya dengan cara yang sama, atau
membagikan berkas-berkas itu ke MessageVault dari aplikasi pengelola berkasnya.

## Yang dikerjakan model, dan yang tidak

| Pesan Anda | Yang menjawab |
|---|---|
| "unit apa yang masih BD?", "DT 901 kenapa?", rekap, hitungan, posisi, HM, Cek laporan | **Tetap dihitung dari laporan dan sheet.** Model tidak pernah menulis jawaban ini |
| "ubah DT 901 jadi RFU", "bukan laporan: ...", "salin semua laporan", "hapus laporan ..." | **Tetap perintah pasti**. Model tidak bisa mengubah, menghapus, atau mengirim apa pun |
| Istilah, penyebab umum, dan sekitar 170 catatan bengkel, tambang, dan kantor yang sudah diperiksa | Dijawab dari catatannya; bila pertanyaannya agak lain, catatannya menjadi dasar jawaban model |
| Keadaan darurat ("teman saya terjepit") dan pesan yang mengkhawatirkan | **Selalu** kalimat yang sudah disiapkan, tidak pernah model |
| "apa bedanya hidrolik dan pneumatik", "resep nasi goreng", "saya dimarahi atasan, harus bilang apa" | Model bahasa |
| "rapikan: ...", "terjemahkan ke bahasa Inggris: ...", "buatkan pesan izin telat", "lebih sopan" | Model bahasa; hasilnya tinggal disalin |

Tiap kalimat yang ditulis model diperiksa sebelum terlihat (`OtakGuard`). Kalimat dibuang bila menyebut unit atau jam yang tidak ada di laporan, menyebut unit yang masih BD sudah
selesai (atau sebaliknya), memunculkan angka yang tidak ada di kalimat yang sedang dirapikan, atau menjanjikan hal yang tidak bisa dikerjakan ("nanti saya ingatkan"). Bila tidak ada yang
layak, jawaban cara lama yang dipakai.

## Batasnya

- Ini **model kecil** dibanding Claude atau ChatGPT. Untuk pengetahuan umum ia **tetap bisa keliru**, jadi periksa dulu hal yang penting.
- Ia tidak tahu berita, cuaca, harga, dan siapa yang menjabat sekarang.
- Ia tidak bertambah pintar sendiri dari obrolan. Yang belajar dari Anda dan dari sheet tetap bagian laporannya, dan balasan yang Anda ajarkan selalu didahulukan.
- Memori yang harus sedang kosong: Otak penuh 2,6 GB (3,7 GB supaya paling kencang), Otak ringan 1,3 GB (2,2 GB). Bila kurang, otaknya tidak dipaksakan: halamannya menulis sebabnya, dan asistennya menjawab tanpa otak.

## Pemakaian di HP

- Dimuat saat halaman *Asisten* dibuka, dan dilepas lagi satu setengah menit sesudah aplikasinya ditinggalkan atau 4 menit tidak dipakai.
- *Lainnya → Otak asisten* menampilkan keadaannya, kecepatannya di HP itu, dan sakelar untuk mematikannya.
- Tombol berhenti menghentikan tulisan di tengah jalan; kalimat yang sudah utuh tetap dipakai.
- Bila berhenti sendiri dua kali selagi dipakai, ia tidak dimuat lagi sampai Anda menekan *Coba lagi*.

## Keamanan

- Aplikasinya tidak mengunduh apa pun sendiri, dan izinnya tidak bertambah. Berkas yang diterima hanya yang sidik SHA-256-nya sama dengan daftar di dalam aplikasi (`resources/otak/daftar.txt`).
- Modelnya berjalan di **proses terkurung** (`android:isolatedProcess`): tanpa izin apa pun, tanpa internet, dan tidak bisa membaca arsip pesan. Yang diterimanya hanya berkas otaknya, tempat menyimpan ingatan awalnya, dan
  teks soalnya: pertanyaan Anda, beberapa giliran obrolan terakhir, dan ringkasan laporan bila pertanyaannya tentang itu.
- Ingatan awal yang disimpan hanya berisi petunjuk tetap dari aplikasinya, bukan obrolan Anda.
- Tanda percakapan yang ditulis di pesan orang dibuang, jadi pesan yang ditempel tidak bisa menyamar menjadi perintah untuk model.

## Cara dibuatnya

| Bagian | Asal |
|---|---|
| Otak penuh | Gemma 4 E4B dari Google DeepMind (lisensi Apache 2.0, dikemas Unsloth), versi 4-bit yang memang dilatih untuk itu (QAT). Utuh, tidak ada yang dikurangi |
| Otak ringan | Gemma 4 E2B, sama seperti di atas, dengan kosakata dikurangi dari 262.144 menjadi 94.901 token (bahasa yang tidak dipakai dibuang) |
| Mesin | llama.cpp `b13710` (lisensi MIT), dibangun untuk `arm64-v8a` dalam empat versi menurut generasi prosesornya; yang paling cocok dipilih saat dimuat. Mesinnya tetap ikut di APK |
| Jembatan | `app/src/main/cpp/otak.cpp` dan `com.messagevault.app.otak` |

Bentuk satu berkas `.otak`: kepala 4096 bita berupa tulisan biasa (nama otak, nomor bagian, sidik), lalu potongan modelnya apa adanya. Bagian dikenali dari kepalanya, bukan dari nama berkasnya. Alatnya
`tools/otak/potong.py`, daftarnya `tools/otak/otak.json`, dan dikerjakan workflow *Siapkan otak*; *Build APK* menaruhnya di rilis aplikasi yang pertama kali memakainya.

## Yang sudah diukur

Beberapa model dicoba di server berprosesor ARMv9 (Neoverse N2, 4 utas) dengan soal yang disusun aplikasinya. "Prosesor lama" = dibangun tanpa perintah hitung baru (dotprod), seperti Snapdragon 680:

| Model | Ukuran | Nilai | Membaca / menulis, prosesor baru | Membaca / menulis, prosesor lama |
|---|---|---|---|---|
| Gemma 4 E2B QAT (dasar **Otak ringan**) | 2,6 GB | 199 | 435 / 27 token per detik | 126 / 19 |
| SEA-LION v5 E2B 8-bit | 5,0 GB | 208 | 140 / 21 | 79 / 16 |
| **Gemma 4 E4B QAT (Otak penuh)** | 4,2 GB | 210 | 122 / 14 | 32 / 10 |
| SEA-LION v5 E4B 4-bit | 5,3 GB | 214 | 42 / 10 | 15 / 7 |
| SEA-LION v5 E4B 8-bit | 8,0 GB | 215 | 53 / 11 | 24 / 8 |

Selisih beberapa angka di nilai itu tidak berarti: dua kali menguji model yang sama pun bisa berbeda. Gemma 4 E4B dipilih karena nilainya setara model 8 GB, balasannya paling luwes, dan jauh lebih cepat di HP lama.

**Kecepatannya di HP sungguhan belum diukur.** Inti prosesor HP jauh lebih lambat daripada server itu, jadi angkanya akan lebih kecil; yang sebenarnya tampil di *Otak asisten* sesudah dipakai.
