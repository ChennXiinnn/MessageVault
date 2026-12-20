# Memberi izin Notification Access

MessageVault hanya bisa mengarsipkan pesan WhatsApp jika **pemilik HP** memberinya izin
**Akses Notifikasi** (*Notification Access* / *Notification read, reply & control*). Izin ini **tidak bisa**
diberikan otomatis oleh aplikasi mana pun. Anda harus menyalakannya sendiri di Pengaturan Android.

## Apa arti izin ini?

Peringatan dari Android saat izin dinyalakan memang benar: aplikasi yang memiliki izin ini **dapat membaca
semua notifikasi** di HP, termasuk nama kontak dan isi pesan, serta dapat menutup notifikasi.

Yang dilakukan MessageVault dengan izin itu:

| Dilakukan | Tidak dilakukan |
|---|---|
| Membaca notifikasi dari `com.whatsapp` dan `com.whatsapp.w4b` (sesuai pilihan di Pengaturan) | Membaca notifikasi aplikasi lain (langsung diabaikan tanpa disimpan) |
| Menyimpan pengirim, isi, waktu, jenis pesan, dan status grup ke database terenkripsi di HP | Mengirim data ke internet (aplikasi **tidak punya izin INTERNET**) |
| Mencatat "isi tidak tersedia" jika WhatsApp menyembunyikan isi | Menebak/mengarang isi yang disembunyikan |
| | Menutup, membalas, atau menekan tombol notifikasi WhatsApp |
| | Membaca chat di dalam aplikasi WhatsApp, database WhatsApp, atau backup WhatsApp |

## Langkah memberi izin

1. Buka **MessageVault** → **Dashboard** → **Aktifkan Pengarsipan**. Bisa juga lewat **Pengaturan → Izin Notification Access**.
2. Baca layar **Izin Akses Notifikasi**, lalu ketuk **Buka pengaturan akses notifikasi**.
   - Di Android 11+, halaman yang terbuka langsung berisi sakelar milik MessageVault.
   - Di Android 10 atau ROM tertentu, akan terbuka daftar aplikasi. Cari **MessageVault**.
3. Nyalakan sakelar **MessageVault**. Pada dialog konfirmasi Android pilih **Izinkan**.
4. Kembali ke MessageVault. Status di Dashboard berubah menjadi **aktif**. Uji dengan langkah di bagian *Memastikan izin bekerja*.

Jika tombol tidak membuka halaman yang benar, cari **"akses notifikasi"** (atau *notification access*) di kolom
pencarian aplikasi **Pengaturan** HP Anda.

### Android 13 ke atas: "Setelan terbatas" (Restricted setting)

APK yang dipasang di luar Play Store (dari File Manager, browser, Telegram, dsb.) diberi pembatasan
**Setelan terbatas**. Gejalanya: sakelar abu-abu, atau muncul dialog *"Untuk keamanan Anda, setelan ini
saat ini tidak tersedia"*.

Cara membukanya (hanya perlu sekali):

1. Coba nyalakan sakelar MessageVault satu kali sampai dialog *Setelan terbatas* muncul, lalu tutup dialognya.
   Di banyak HP, menu pada langkah 3 baru muncul setelah percobaan ini.
2. Di MessageVault, pada layar izin ketuk **Buka Info aplikasi MessageVault**. Bisa juga lewat
   Pengaturan → Aplikasi → MessageVault.
3. Ketuk menu **⋮** (pojok kanan atas) → **Izinkan setelan terbatas** (*Allow restricted settings*) →
   verifikasi dengan PIN/sidik jari HP.
4. Kembali ke halaman akses notifikasi, lalu nyalakan sakelar MessageVault.

Catatan:
- Aplikasi yang dipasang dari Android Studio lewat kabel (Run ▶ / ADB) biasanya tidak terkena pembatasan ini.
- Jika **Perlindungan Lanjutan** (*Advanced Protection*) Android 16 aktif, pemasangan APK dari luar Play Store
  diblokir sepenuhnya. Fitur itu harus dimatikan dulu, dan itu keputusan Anda sebagai pemilik HP.

## Agar tetap bekerja di background

MessageVault **tidak** memakai foreground service atau notifikasi permanen. Layanan notifikasi dijalankan dan
dipulihkan oleh Android sendiri. Beberapa merek HP mematikan aplikasi di background secara agresif, jadi
lakukan pengaturan berikut. Di aplikasi: **Pengaturan → Panduan baterai**.

| Merek / sistem | Yang perlu diatur |
|---|---|
| Semua | Pengaturan → Aplikasi → MessageVault → **Baterai → Tidak dibatasi** (*Unrestricted*). Jangan **Paksa berhenti**. |
| Samsung (One UI) | Baterai → **Tidak dibatasi**. Pastikan MessageVault **tidak** ada di *Aplikasi tidur / tidur nyenyak*. |
| Xiaomi / Redmi / POCO (MIUI, HyperOS) | **Mulai otomatis** (*Autostart*) → aktif. Penghemat baterai → **Tanpa batasan**. Kunci aplikasi di Recent Apps (tarik ke bawah / ikon gembok). |
| OPPO / realme (ColorOS, realme UI) | **Izinkan aktivitas latar belakang** / *Auto launch* → aktif. Optimalisasi baterai → jangan optimalkan. |
| vivo / iQOO (Funtouch, OriginOS) | **Konsumsi daya latar belakang tinggi** → izinkan. *Autostart* → aktif. |
| Infinix / Tecno / itel (XOS, HiOS) | **Manajemen Autostart** → aktif. *Power Marathon/Penghemat* → kecualikan MessageVault. |
| Huawei (EMUI) | Peluncuran aplikasi → kelola manual: Mulai otomatis, Mulai sekunder, Jalankan di latar belakang → semua aktif. |

Jika layanan sempat terputus (Diagnostik menampilkan **tidak terhubung**), buka MessageVault. Aplikasi akan
meminta Android menyambungkan ulang layanan. Bisa juga lewat **Pengaturan → Diagnostik layanan → Sambungkan ulang**.
WorkManager juga memeriksa dan meminta sambung ulang setiap ±6 jam.

**Setelah HP restart**, Android menyambungkan kembali layanan notifikasi dengan sendirinya. MessageVault tidak
perlu dibuka, kecuali di HP yang memblokir *Autostart* (lihat tabel di atas).

## Pengaturan WhatsApp yang memengaruhi hasil

MessageVault hanya bisa menyimpan apa yang **benar-benar muncul sebagai notifikasi** di HP:

| Kondisi | Hasil di MessageVault |
|---|---|
| Notifikasi WhatsApp normal (berisi pratinjau) | Tersimpan lengkap |
| Notifikasi WhatsApp diatur **Senyap** di Android | Tetap tersimpan (notifikasi senyap tetap diterbitkan) |
| Mode **Jangan Ganggu** aktif | Tetap tersimpan |
| Kategori notifikasi WhatsApp **dimatikan/diblokir** di Android | **Tidak tersimpan** (tidak ada notifikasi) |
| Chat **dibisukan** (*mute*) atau diarsipkan dengan "Tetap arsipkan" | **Tidak tersimpan** (WhatsApp tidak memunculkan notifikasi) |
| Chat sedang Anda buka di WhatsApp | **Tidak tersimpan** (WhatsApp tidak memunculkan notifikasi) |
| WhatsApp Web/Desktop sedang aktif dan HP tidak menampilkan notifikasi | **Tidak tersimpan** |
| **Chat terkunci**, atau notifikasi hanya "1 pesan baru" | Dicatat sebagai *"Chat terkunci / tersembunyi — isi pesan tidak tersedia"* (bisa dimatikan: Pengaturan → *Catat notifikasi tanpa isi*) |
| Foto/video/voice note/dokumen | Jenis dan keterangannya (caption) tersimpan. **File medianya tidak** |

Tips: di WhatsApp → Setelan → Notifikasi, aktifkan **Gunakan notifikasi prioritas tinggi** bila tersedia.

## Memastikan izin bekerja

1. **Pengaturan → Diagnostik layanan.** Pastikan izin **diberikan** dan layanan **terhubung**.
2. Ketuk **Jalankan 6 skenario uji**. MessageVault mengirim notifikasi *simulasi* bergaya WhatsApp dari dirinya
   sendiri, lalu memeriksa hasilnya: pesan pribadi, grup, duplikat, pesan ditarik, notifikasi tanpa isi, dan foto.
   Android 13+ akan meminta izin notifikasi untuk MessageVault. Izin itu hanya dipakai fitur ini.
3. Ketuk **Uji pesan masuk saat layar mati → Kirim dalam 20 detik**, **kunci layar HP**, tunggu ±1 menit,
   buka lagi, lalu **Periksa hasil**.
4. Hapus data uji dengan **Hapus data simulasi**. Data simulasi tidak bercampur dengan arsip WhatsApp asli.
5. Uji dengan WhatsApp sungguhan. Minta seseorang mengirim pesan, lalu cek tab **Pesan**. Skenario lengkapnya ada di
   [PENGUJIAN.md](PENGUJIAN.md).

## Mencabut izin

Matikan sakelar MessageVault di halaman akses notifikasi yang sama. Pengarsipan berhenti seketika, dan arsip yang
sudah tersimpan **tetap ada**. Untuk menghapus arsip: **Pengaturan → Hapus seluruh arsip**. Penghapusan ini
permanen, dan kunci enkripsi ikut diganti.

## Izin lain sejak versi 1.1.0

| Izin | Untuk | Cara memberi | Cara mencabut |
|---|---|---|---|
| **Aksesibilitas** (*MessageVault – Pembaca Status*) | Story Analytics: membaca layar "Dilihat oleh" di WhatsApp | Tab Status → ⚙ → *Aktifkan di pengaturan Aksesibilitas* (Android 13+: mungkin perlu *Izinkan setelan terbatas* dulu) | Pengaturan → Aksesibilitas → nonaktifkan |
| **Folder media** (Storage Access Framework) | Media Manager: membaca folder Android/media/com.whatsapp/WhatsApp/Media | Tab Media → *Pilih folder WhatsApp* → *Gunakan folder ini* → *Izinkan* | Media → ikon folder → hapus folder |
| **Folder cadangan** (Storage Access Framework, baca & tulis) | Menyalin media ke folder pilihan Anda | Media → Cadangan → *Pilih folder tujuan* | Ganti folder atau *Hapus seluruh arsip* |

Ketiganya opsional: arsip pesan tetap berjalan tanpa izin-izin ini. Penjelasan lengkap apa yang dibaca dan
disimpan ada di [STORY_ANALYTICS_DAN_MEDIA.md](STORY_ANALYTICS_DAN_MEDIA.md). Ringkasan semua izin bisa dilihat di
aplikasi: **Dashboard → Izin aplikasi**.
