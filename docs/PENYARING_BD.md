# Penyaring BD (Kotak Laporan BD) — MessageVault 1.2.0

Fitur ini adalah **Tahap 1** dari dokumen *Panduan Integrasi Aplikasi Base Control (Laporan BD)* (bagian 9 dan 12):
laporan breakdown dari grup WhatsApp yang Anda pilih dikumpulkan di satu layar, lalu disalin sekaligus ke
alat Base Control. Semua penyaringan berjalan di HP memakai aturan tetap, **tanpa internet dan tanpa AI**.
MessageVault tetap tidak memiliki izin INTERNET.

> Google Spreadsheet Base Control tetap data resmi. MessageVault tidak mengisi Major Component, Sub Component,
> Reason, atau CODE, dan tidak menulis ke spreadsheet. Ia hanya menyiapkan teks untuk ditempel di alat Base Control.

## Cara memakai

1. Pastikan pengarsipan aktif (Dashboard → *Pengarsipan aktif*) dan notifikasi grup laporan **tidak dibisukan** di WhatsApp.
2. Buka tab **Laporan BD** → ikon pengaturan (*Pengaturan Penyaring BD*) → nyalakan grup laporan BD.
   Pesan notifikasi 24 jam terakhir dari grup itu langsung ikut disaring.
3. Di akhir shift buka **Laporan BD** → **Salin semua (n)** → tempel di alat Base Control.
   Setelah disalin, laporan pindah ke *Sudah disalin* dengan jam salinnya. Tombol **Urungkan** di bawah layar
   membatalkan tanda "disalin" (isi papan klip tidak dihapus).
4. Bila ada pesan di bagian **Perlu cek**, putuskan dengan **Ini laporan** atau **Bukan laporan**.

Pengaturan aplikasi kini dibuka dari ikon roda gigi di kanan atas Dashboard (menu bawah: Dashboard · Pesan ·
Laporan BD · Status · Media).

## Yang disaring

- Hanya pesan dari **grup yang dipilih**. Chat pribadi dan grup lain tidak pernah dibaca oleh penyaring,
  tidak tampil di Kotak, dan tidak dikirim ke mana pun. Hanya percakapan grup yang bisa dipilih.
- Pesan teks dan media yang punya keterangan. Foto tanpa keterangan dianggap obrolan.
- Pesan hasil impor Ekspor chat ke grup terpilih (lihat *Cek kelengkapan*).

## Aturan penyaringan (bagian 9.3)

Teks dirapikan dulu (NFKC, karakter tak terlihat & spasi khusus, emoji, `*`, `_`, `~` dibuang) **hanya untuk
dicocokkan**; teks aslinya tetap disimpan. Aturan dicoba berurutan, berhenti di aturan pertama yang cocok:

| No | Syarat | Hasil |
|---|---|---|
| 1 | kosong, pesan sistem WhatsApp, media tanpa keterangan, satu baris "Laporan … sudah/diterima" tanpa kode unit | obrolan |
| 2 | baris pertama berupa judul laporan (JUDUL atau JUDUL APLIKASI) | laporan |
| 3 | minimal dua label dikenali, termasuk unit, dan salah satu problem/tindakan/status/jam mulai/jam selesai | laporan |
| 4 | diakhiri `?` dan kurang dari 80 karakter | obrolan; tetapi **perlu cek** bila ada unit + kata masalah atau jam |
| 5 | tanpa unit & tanpa kata status, diawali sapaan (siap, ok, noted, …), kurang dari 40 karakter | obrolan |
| 6 | unit + kata status (termasuk RUNNING), atau unit + pekerjaan terjadwal + kata selesai/jam | laporan |
| 7 | unit + kata masalah | laporan |
| 8 | memuat `@`, atau diawali tolong/mohon/minta | obrolan |
| 9 | kata status tanpa kode unit | perlu cek, "unit tidak tertulis" |
| 10 | kode unit saja, atau kata masalah + jam tanpa kode unit | perlu cek |
| 11 | selain itu | obrolan |

Setiap kartu menampilkan **alasan** (mis. *unit DT-901 · kata status "ready"*). Kata masalah dan awalan kode unit
tambahan bisa diisi di pengaturan; setelah disimpan, laporan 48 jam terakhir yang belum diputuskan disaring ulang.

Yang ditampilkan per laporan: unit (TIPE-NOMOR), jenis pekerjaan, status, jam mulai/selesai bila tertulis,
pengirim, grup, jam kirim, tanggal shift, dan shift (DAY 07.00–18.59, NIGHT 19.00–06.59; sebelum 07.00 masuk
shift malam tanggal sebelumnya). Pesan berisi beberapa unit dihitung per unit, memakai jam kirim untuk tanggal shift.

## Teks salinan (bagian 7.1 & 9.7)

```
[JJ.MM, H/B/TTTT] Nama: teks asli
```

Satu pesan per blok, urut jam kirim, tanpa baris tambahan. Nama: titik dua dihapus, maksimal 40 karakter,
kosong menjadi "Tanpa Nama". *Perlu cek* dan pesan yang ditarik tidak ikut, kecuali sudah Anda konfirmasi.

Penyesuaian otomatis agar terbaca alat Base Control versi sekarang (selalu tertulis di kartu sebagai
*Saat disalin: …*, dan hasilnya bisa dilihat dengan mengetuk kartu):

- tanda `@` dihapus, namanya tetap;
- judul + kode unit di baris pertama ("Laporan BD DT 901 rem blong") → teks mulai kode unit pindah ke baris baru;
- tanda tanya di akhir dihapus bila Anda sudah mengonfirmasi pesan itu laporan;
- kode unit dari saran yang Anda pilih ditambahkan di depan teks.

Teks asli di arsip pesan tidak pernah diubah.

## Kasus khusus (bagian 9.5)

| Kasus | Perilaku |
|---|---|
| Foto berjudul + "Rincian laporan di pesan berikutnya" (6.5), lalu teks lengkap (6.4) dari pengirim yang sama dalam 10 menit | satu laporan; yang disalin hanya teks lengkapnya |
| Pesan sama di beberapa grup terpilih / dikirim ulang | satu laporan dengan keterangan "Ada di 2 grup" / "Dikirim 2×". Teks panjang (≥ 40 huruf+angka) digabung dalam 24 jam; teks pendek (mis. "DT 901 ready") hanya dalam 2 jam, karena bisa memang kejadian lain. Tombol **Pisahkan** memisahkan lagi |
| Pesan diedit | memakai versi terakhir, tanda "Diedit", versi sebelumnya terlihat saat kartu dibuka. Bila sudah disalin, kembali ke *Belum disalin* |
| Pesan ditarik pengirim (bukti kuat) | tampil dengan tanda "Ditarik pengirim" di *Perlu cek*, tidak ikut Salin semua sampai Anda pilih **Tetap salin** |
| Hilang dari notifikasi (bukti lemah) | hanya catatan "Mungkin ditarik"; tetap ikut disalin |
| Tanpa kode unit | saran unit terakhir dari pengirim yang sama di grup itu (12 jam). Tidak diisi otomatis; tombol **Pakai DT-…** menambah kode di depan teks salinan dan menandainya laporan |
| Pesan tidak tertangkap | **Cek kelengkapan** (di bawah) |

## Cek kelengkapan

Pesan yang tidak pernah muncul sebagai notifikasi tidak bisa disaring: grup dibisukan, chat sedang dibuka di
HP, notifikasi WhatsApp dimatikan, dan — menurut banyak laporan pengguna — saat WhatsApp Web/Desktop sedang aktif
dipakai. Untuk menutup celah itu:

1. Di WhatsApp: buka grup → ⋮ → *Lainnya* → *Ekspor chat* → **Tanpa media** → bagikan ke **MessageVault**.
2. Di layar impor pilih **Gabungkan ke percakapan yang sudah ada…** → grup tersebut → *Impor*.
3. Pesan 48 jam terakhir dibandingkan dengan isi Kotak (pengirim sama, selisih jam ≤ 2 menit, teks sama).
   Laporan yang belum ada ditambahkan dengan tanda **Dari impor**. Bila teks ekspor lebih panjang dari teks
   notifikasi, teks ekspor yang dipakai (tanda *teks lengkap dari impor*). Ringkasannya tampil setelah impor.

## Disaring & BD terbuka

- **Disaring**: obrolan dari grup terpilih (3 hari terakhir) beserta alasannya; tombol **Ini laporan** bila salah.
- **BD terbuka**: unit dengan laporan BD/CONTINUE tanpa RFU sesudahnya, dalam shift berjalan dan shift sebelumnya.

## Belajar dari koreksi (bagian 9.9)

Setiap "Ini laporan"/"Bukan laporan" yang berbeda dari hasil penyaring dicatat per pengirim dan **bentuk pesan**
(4 kata pertama, kode unit/jam/angka disamakan; mis. "DT 905 aman pak" dan "DT 906 aman pak" berbentuk sama).
Setelah 3 koreksi serupa, Kotak **menawarkan** aturan ("Abaikan pesan seperti ini dari Tono?"). Aturan baru berlaku
setelah Anda setujui, alasannya tertulis di setiap kartu ("aturan Anda: …"), dan bisa dihapus kapan saja di pengaturan.

## Pengingat

Opsional (bawaan mati): pukul 06.30 dan 18.30, mis. *"5 laporan belum disalin, 2 unit BD belum ada RFU"*.
Notifikasi hanya berisi jumlah — tanpa isi pesan, nama, atau unit — dan membuka Kotak di balik kunci aplikasi.
Dijadwalkan dengan WorkManager, jadi bisa terlambat beberapa menit saat HP hemat daya (alarm tepat waktu butuh izin
tambahan yang sengaja tidak diminta, karena daftar izin harus sama dengan versi 1.1.0).

## Penyimpanan & keamanan

- Tabel baru (migrasi Room resmi 2 → 3, data 1.1.0 tidak disentuh): `bd_groups` (grup terpilih), `bd_items`
  (hasil saring), `bd_rules` (koreksi & aturan). Teks, nama, unit, alasan, dan tanda disimpan dalam JSON terenkripsi
  AES-256-GCM (kunci Android Keystore) seperti arsip pesan; kolom polos hanya waktu, kategori, dan sidik jari HMAC.
- Kotak ikut terkunci oleh kunci aplikasi, dan ikut terlindungi *Blokir screenshot* bila setelan itu aktif (bawaan aktif).
- Obrolan disimpan 3 hari, laporan yang sudah disalin 14 hari (bisa 7/14/30), laporan yang belum pernah disalin 30
  hari. Penghapusan otomatis pesan arsip tidak mengosongkan Kotak.
- Melepas grup menghapus isi Kotak dari grup itu (arsip pesannya tetap ada).
- Pilihan grup dan isi Kotak **tidak ikut file backup** `.mvbak`; setelah restore di HP lain, pilih ulang grupnya.
- Tidak ada data yang dikirim ke server. `data.json`, `bc-core.js`, dan berkas rahasia server tidak dibutuhkan.

## Uji mandiri

Diagnostik → *Uji mandiri* kini punya skenario **Penyaring laporan BD**: grup simulasi dipilih sementara, laporan
BD & RFU harus masuk Kotak, sapaan harus disaring, dan grup simulasi kedua (tidak dipilih) tidak boleh masuk.
Di akhir uji, grup simulasi dilepas lagi sehingga tidak ada laporan simulasi yang tertinggal di Kotak.

## Batasan jujur

- Hanya pesan yang muncul sebagai notifikasi (atau diimpor) yang bisa disaring.
- Penyaring memakai aturan tetap; pesan berbentuk tidak biasa bisa masuk *Perlu cek* atau *Disaring*. Periksa
  *Disaring* sesekali, terutama di minggu-minggu pertama.
- Nama pengirim mengikuti nama kontak di HP (atau nomor/nama profil untuk non-kontak), sama seperti di WhatsApp.
- Belum diuji di HP sungguhan dengan grup WhatsApp sungguhan; tes otomatis memakai notifikasi simulasi & emulator.
- Tahap 2 (kirim ke kotak masuk server) dan Tahap 3 (mesin `bc-core.js` di HP) belum dikerjakan.

## Permintaan untuk alat Base Control (terpisah dari MessageVault)

Keterbatasan alat versi sekarang (dokumen bagian 7.10) tidak diubah dari MessageVault:

1. "EX 950 masih running, bunyi di swing" dibaca BD. Penyaring memberi status RUNNING dan tanda di kartu; perbaikan
   pembacaan RUNNING/OPERASI perlu dilakukan di `bc-core.js`.
2. "ST 90 greasing selesai 16.15" dibaca BD mulai 16.15. Penyaring memberi status RFU dan jam selesai; alat perlu
   membaca jam sesudah "selesai" sebagai jam selesai untuk pekerjaan terjadwal.
3. Bila alat nanti tidak lagi membuang pesan ber-`@`, judul+unit satu baris, dan pesan pendek bertanda tanya,
   penyesuaian salinan di MessageVault bisa dimatikan pada versi berikutnya.
