# Otak bawaan: model bahasa di dalam aplikasi (sejak 3.0.0)

Sejak 3.0.0 asistennya bisa mengobrol bebas, menjawab pertanyaan umum, dan menulis, dengan **model bahasa yang sudah ada di dalam berkas aplikasinya**. Tidak ada unduhan kedua,
tidak ada internet, dan obrolan Anda tidak dikirim ke mana pun. Karena itu berkasnya besar, sekitar **1,65 GB**, dan setiap pembaruan juga sebesar itu.

## Yang dikerjakan model, dan yang tidak

| Pesan Anda | Yang menjawab |
|---|---|
| "unit apa yang masih BD?", "DT 901 kenapa?", rekap, hitungan, posisi, HM | **Tetap dihitung dari laporan**, seperti versi sebelumnya. Model tidak pernah menulis jawaban ini |
| "ubah DT 901 jadi RFU", "bukan laporan: ...", "salin semua laporan", "hapus laporan ..." | **Tetap perintah pasti**. Model tidak bisa mengubah, menghapus, atau mengirim apa pun |
| Istilah, penyebab umum, dan sekitar 160 catatan bengkel, tambang, dan kantor yang sudah diperiksa | Dijawab dari catatannya; bila pertanyaannya agak lain, catatannya menjadi dasar jawaban model |
| Keadaan darurat ("teman saya terjepit") dan pesan yang mengkhawatirkan | **Selalu** kalimat yang sudah disiapkan, tidak pernah model |
| "apa bedanya hidrolik dan pneumatik", "resep nasi goreng", "saya dimarahi atasan, harus bilang apa" | Model bahasa |
| "rapikan: ...", "terjemahkan ke bahasa Inggris: ...", "buatkan pesan izin telat", "lebih sopan" | Model bahasa; hasilnya tinggal disalin |

Tiap kalimat yang ditulis model diperiksa sebelum terlihat (`OtakGuard`). Kalimat dibuang bila menyebut unit atau jam yang tidak ada di laporan, menyebut unit yang masih BD sudah
selesai (atau sebaliknya), memunculkan angka yang tidak ada di kalimat yang sedang dirapikan, atau menjanjikan hal yang tidak bisa dikerjakan ("nanti saya ingatkan"). Bila tidak ada yang
layak, jawaban cara lama yang dipakai.

## Batasnya

- Ini **model kecil** (sekelas 2 miliar parameter), tidak sepintar Claude atau ChatGPT. Untuk pengetahuan umum ia **tetap bisa keliru**, jadi periksa dulu hal yang penting.
- Ia tidak tahu berita, cuaca, harga, dan siapa yang menjabat sekarang.
- Ia tidak bertambah pintar sendiri dari obrolan. Yang belajar dari Anda tetap bagian laporannya, dan balasan yang Anda ajarkan selalu didahulukan.
- Perlu HP dengan RAM sedikitnya 6 GB (S25 FE: 8 GB). Di HP lain, asistennya bekerja seperti versi 2.4.0.

## Pemakaian di HP

- Dimuat saat halaman *Asisten* dibuka, dan dilepas lagi 45 detik sesudah aplikasinya ditinggalkan atau 4 menit tidak dipakai. Selama dimuat memakai sekitar 1 sampai 2 GB RAM.
- *Asisten → ⋮ → Otak bawaan* menampilkan keadaannya, kecepatannya di HP itu, dan saklar untuk mematikannya.
- Tombol berhenti menghentikan tulisan di tengah jalan; kalimat yang sudah utuh tetap dipakai.
- Bila berhenti sendiri dua kali, ia tidak dipakai lagi sampai Anda menekan *Coba lagi*.

## Keamanan

- Modelnya berjalan di **proses terkurung** (`android:isolatedProcess`): tanpa izin apa pun, tanpa internet, dan tidak bisa membaca arsip pesan. Yang diterimanya hanya berkas APK ini dan
  teks soalnya: pertanyaan Anda, beberapa giliran obrolan terakhir, dan ringkasan laporan bila pertanyaannya tentang itu.
- Tanda percakapan yang ditulis di pesan orang dibuang, jadi pesan yang ditempel tidak bisa menyamar menjadi perintah untuk model.
- Izin aplikasinya tidak bertambah.

## Cara dibuatnya

| Bagian | Asal |
|---|---|
| Model | Gemma 4 E2B dari Google DeepMind (lisensi Apache 2.0, berkas 4-bit dikemas Unsloth), versi 4-bit yang memang dilatih untuk itu (QAT). Kosakatanya dikurangi dari 262.144 menjadi 94.901 token (bahasa yang tidak dipakai dibuang) supaya muat di bawah batas 2 GB per berkas milik GitHub dan WhatsApp |
| Mesin | llama.cpp `b13710` (lisensi MIT), dibangun untuk `arm64-v8a` dalam empat versi menurut generasi prosesornya; yang paling cocok dipilih saat dimuat. Versi ARMv9 sengaja tidak ikut: di prosesor yang sama ia membaca soal 3,5 kali lebih lambat |
| Jembatan | `app/src/main/cpp/otak.cpp` dan `com.messagevault.app.otak` |

Modelnya ditaruh **tanpa dimampatkan** di `assets/otak.gguf` dan sejajar 64 KB, jadi dipetakan langsung dari berkas APK yang terpasang (`mmap`). Ia tidak disalin ke penyimpanan, dan ruang
yang terpakai hanya sebesar aplikasinya. Langkahnya di workflow *Build APK*: Gradle membangun APK biasa, `tools/otak/tanam.py` menanam modelnya, lalu APK-nya ditandatangani lagi dengan
kunci yang sama. Modelnya disiapkan workflow *Siapkan otak*, mesinnya *Siapkan mesin otak*; keduanya disimpan di Release draft `otak`, dan sidik SHA-256-nya dikunci di
`tools/otak/pakai.txt`. APK debug tidak membawa model, jadi di sana asistennya bekerja cara lama.

## Yang sudah diukur

| Ukuran | Hasil |
|---|---|
| Emulator Android 14 (4 inti, tanpa AVX2), dari APK rilis | dimuat 3 detik; menulis 3 sampai 4 kata per detik, membaca 16 sampai 20 kata per detik; memori proses 1,4 GB |
| Mesin dari APK-nya, di lingkungan Android pada server ARMv9 (Neoverse N2, 4 utas) | dimuat 0,6 detik; menulis 23 token (sekitar 14 kata) per detik, membaca 375 token per detik; 10 dari 12 jawabannya persis sama dengan di komputer, dua lainnya hanya beda kalimat |
| HP sungguhan | **belum diukur**; angkanya tampil di *Otak bawaan* sesudah dipakai |
