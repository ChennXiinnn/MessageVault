# Story Analytics & Media Manager (versi 1.1.0)

Dua fitur ini bekerja di HP Anda sendiri, tanpa mengirim apa pun ke internet, dan hanya dengan izin yang Anda aktifkan
sendiri. Prinsipnya: **yang ditampilkan hanyalah data yang memang tersedia**. Jika WhatsApp atau Android
tidak menyediakan suatu informasi, aplikasi menulis **"Tidak tersedia"** dan tidak membuat angka perkiraan.

> **Status pengujian.** Logika pembaca layar, identitas Status, pengelompokan media, dan pencocokan pengirim
> diuji dengan unit test di JVM. Database, migrasi, dan pencatatan penonton diuji di emulator Android
> (lihat [PENGUJIAN.md](PENGUJIAN.md)). **Belum diuji di HP sungguhan dengan WhatsApp sungguhan.** Susunan
> layar "Dilihat oleh" di WhatsApp tidak didokumentasikan publik, jadi pembaca layar dibuat dari struktur
> umum aplikasi Android dan **mungkin perlu dikalibrasi** (lihat bagian Kalibrasi).

---

## 1. Story Analytics

### Cara kerja

WhatsApp tidak menyediakan API untuk data Status. Satu-satunya tempat daftar penonton terlihat adalah layar
**"Dilihat oleh"** di WhatsApp. MessageVault memakai **layanan Aksesibilitas** yang:

- hanya menerima event dari `com.whatsapp` dan `com.whatsapp.w4b` (dibatasi di `res/xml/status_reader_config.xml`);
- **hanya membaca**: tidak mengetuk, tidak menggulir, tidak mengetik (tidak ada izin gesture);
- membaca pohon layar secara utuh hanya bila judul "Dilihat oleh"/"Viewed by" atau "Status saya" terlihat;
- menyimpan hasil pengenalan (nama, waktu, tanda suka) secara terenkripsi, bukan isi layar.

Anda sendiri yang membuka daftar penonton: **WhatsApp → Pembaruan → Status saya → buka Status → ikon mata /
geser ke atas**. Gulir daftar sampai bawah agar semua penonton tercatat.

### Data yang tersedia dan yang tidak

| Informasi | Status di aplikasi | Keterangan |
|---|---|---|
| Daftar penonton | Tersedia | Hanya baris yang pernah tampil di layar "Dilihat oleh" |
| Nama penonton | Tersedia | Nama kontak Anda, atau nomor bila tidak tersimpan |
| Foto profil | Tersedia (opsional, Android 11+) | Potongan foto dari tangkapan layar sesaat ketika daftar diam; tangkapan layarnya langsung dibuang. Foto bawaan (siluet abu-abu) tidak disimpan |
| Info kontak lain (nomor, info/about) | **Tidak tersedia** | Daftar penonton hanya menampilkan nama & foto; aplikasi tidak meminta izin kontak |
| Waktu melihat | Tersedia, apa adanya | WhatsApp menampilkan satu waktu per penonton. Waktu relatif ("5 menit lalu") ditandai **±** karena hanya perkiraan menit |
| Jumlah penonton unik | Tersedia | Jumlah baris yang tercatat, ditampilkan bersama angka di judul "Dilihat oleh N" bila terbaca |
| Tanda suka (hati) | Tersedia bila terlihat | Bila tidak pernah terlihat di layar: **Tidak tersedia** (bukan "tidak suka") |
| **Jumlah pemutaran ulang** | **Tidak tersedia** | WhatsApp tidak menampilkannya. Tidak ada angka perkiraan |
| Riwayat Status | Tersedia | Setiap Status yang daftar penontonnya / daftar "Status saya" pernah terbaca |
| Grafik per Status | Tersedia | Penonton kumulatif sejak unggah (15 mnt … 24 jam) dan penonton per jam, dari waktu yang terbaca |

Pengurutan penonton: berdasarkan waktu melihat (terbaru/terlama), terakhir aktif, paling sering melihat, atau nama.

### Mengaktifkan (Samsung One UI)

1. MessageVault → tab **Status** → ikon ⚙ → **Aktifkan di pengaturan Aksesibilitas**.
2. **Aplikasi terinstal → MessageVault – Pembaca Status** → aktifkan → **Izinkan**.
3. Jika tombolnya abu-abu (**Setelan terbatas**, Android 13+ untuk APK dari luar Play Store): **Info aplikasi →
   ⋮ → Izinkan setelan terbatas**, lalu ulangi langkah 2.
4. Kembali ke MessageVault; status pembaca berubah menjadi aktif.

Mencabut: Pengaturan → Aksesibilitas → MessageVault – Pembaca Status → nonaktifkan. Perekaman juga bisa dimatikan
dari aplikasi tanpa mencabut izin.

### Kalibrasi

Bila penonton tidak tercatat, kemungkinan susunan layar WhatsApp di HP Anda berbeda dari yang dikenali.
Buka ⚙ → **Mulai kalibrasi (3 menit)** → buka "Dilihat oleh" di WhatsApp → kembali ke MessageVault →
**Simpan ke file**. Rekaman berisi susunan layar, waktu, dan angka; **semua teks lain (nama, isi) diganti
`‹teks N›`**, sehingga aman dibagikan untuk penyesuaian pembaca layar.

### Batasan

- Hanya Status **milik Anda** (layar "Dilihat oleh" hanya ada untuk Status sendiri).
- Penonton yang tidak pernah tampil di layar tidak tercatat; aplikasi tidak menggulir sendiri.
- Bila waktu unggah tidak terbaca, setiap sesi baca dicatat sebagai Status terpisah (tidak ditebak digabung).
- Pembaruan WhatsApp bisa mengubah susunan layar; gunakan kalibrasi.
- Android 17: bila **Perlindungan Lanjutan (Advanced Protection)** diaktifkan, Android hanya mengizinkan Aksesibilitas
  untuk alat bantu disabilitas terverifikasi. Pembaca Status bukan alat bantu disabilitas dan tidak mengaku sebagai
  alat bantu (`isAccessibilityTool=false`), jadi Story Analytics tidak bisa dipakai selama mode itu aktif.
  Fitur lain tetap berjalan.
- Sejak Android 14, aplikasi bisa menandai tampilannya sebagai data sensitif (`accessibilityDataSensitive`, juga otomatis
  untuk tampilan ber-`filterTouchesWhenObscured`). Bila WhatsApp melakukannya pada daftar penonton, Android tidak
  memberikan isinya kepada layanan Aksesibilitas yang bukan alat bantu disabilitas. Akibatnya tidak ada penonton yang
  tercatat dan rekaman kalibrasi tidak memuat baris penonton. Tidak ada data yang dikarang untuk menutupinya.

---

## 2. Media Manager

### Akses folder lewat Storage Access Framework

Tidak ada izin penyimpanan menyeluruh (`MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_*`). Anda memilih folder sendiri:
**Android → media → com.whatsapp → WhatsApp → Media** (atau `com.whatsapp.w4b` untuk WhatsApp Business), lalu
**Gunakan folder ini → Izinkan**. Folder tersembunyi seperti `.Statuses` tidak dibaca. Akses bisa dicabut di
Media → ikon folder.

### Galeri & pengelompokan

- Jenis: Foto, Video, Dokumen, Audio, Pesan suara, Stiker, GIF, Pesan video, Lainnya (dari nama subfolder WhatsApp,
  awalan nama file seperti `IMG-…-WA0001`, atau jenis MIME).
- Arah: **Diterima** / **Dikirim** (subfolder `Sent`). Pesan suara tidak dipisah per arah oleh WhatsApp, jadi arahnya
  "tidak diketahui".
- Cari nama file, filter jenis & arah, dikelompokkan per bulan. Grafik jumlah file per jenis.
- Pemindaian ulang otomatis tiap ±6 jam (bersama pemeliharaan), atau tombol pindai.

### Riwayat notifikasi media & pengirim

Riwayat diambil dari arsip notifikasi (pengirim, chat, waktu, jenis). File media di folder **tidak menyimpan nama
pengirim**, jadi pengirim sebuah file **Tidak tersedia**, kecuali bila pencocokan aktif dan hanya ada **tepat satu**
notifikasi media yang sejenis dan berdekatan waktunya (−2 s.d. +15 menit) dengan **tepat satu** file. Hasil itu
ditandai sebagai kesimpulan dari waktu notifikasi. Pencocokan bisa dimatikan di Media → Folder.

### Media sekali lihat (View Once)

- Notifikasi WhatsApp untuk media sekali lihat **tidak berisi medianya**, dan file aslinya tidak ada di folder media.
- MessageVault hanya mencatat **bukti penerimaan**: dari siapa, kapan, jenis (foto/video/pesan suara).
- Tidak ada upaya melewati pembatasan sekali lihat atau mengambil konten yang dilindungi.
- Tombol **Minta kirim ulang**: Anda mengetik/menyetujui teks permintaan, lalu
  - **Kirim sekarang** lewat tombol *Balas* pada notifikasi WhatsApp yang masih tampil (sama seperti membalas dari
    panel notifikasi; WhatsApp bisa menandai chat sebagai dibaca), atau
  - **Buka WhatsApp** dengan teks siap kirim, lalu Anda memilih chatnya sendiri.

### Cadangan lokal

File media disalin ke folder pilihan Anda (mis. kartu SD atau Dokumen) di subfolder **MessageVault Media**,
dikelompokkan per aplikasi & jenis. Berjalan bertahap di latar belakang (WorkManager) dan bisa dilanjutkan.
File yang sudah ada dengan ukuran sama dilewati. Tidak ada yang diunggah ke internet. Folder di dalam folder
WhatsApp sendiri tidak bisa dipilih sebagai tujuan.

---

## 3. Riwayat aktivitas & izin

- **Riwayat aktivitas** (Dashboard/Pengaturan): Status baru tercatat, penonton baru, media sekali lihat diterima,
  permintaan kirim ulang, pemindaian & cadangan media. Ringkasannya terenkripsi dan dihapus otomatis setelah 90 hari.
- **Izin aplikasi**: satu halaman untuk melihat & mengelola Notification Access, Aksesibilitas, folder media, folder
  cadangan, notifikasi aplikasi, optimasi baterai, dan kunci aplikasi, beserta daftar izin yang **tidak pernah diminta**.

## 4. Backup & hapus data

- Backup `.mvbak` sejak 1.1.0 ikut membawa catatan Status & penonton (nama tetap terenkripsi password backup) dan
  tanda "sekali lihat" pada pesan. Indeks media & izin folder **tidak** ikut, karena izin folder hanya berlaku di HP ini.
- **Hapus seluruh arsip** juga menghapus data Status, indeks media, riwayat aktivitas, foto penonton, dan melepas
  izin folder. File media asli & file cadangan di folder Anda tidak disentuh.
