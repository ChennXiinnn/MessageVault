# MessageVault

Aplikasi Android untuk **mengarsipkan riwayat pesan WhatsApp milik Anda sendiri** di HP Anda sendiri:
pesan masuk disimpan dari notifikasi sebelum sempat ditarik pengirim atau terhapus, riwayat chat bisa
diimpor dari fitur *Ekspor chat* WhatsApp, dan seluruh arsip terenkripsi serta tidak pernah keluar dari perangkat.
Sejak versi 1.1.0 ada juga **Story Analytics** (siapa saja yang melihat Status Anda) dan **Media Manager**
(galeri, riwayat, dan cadangan media WhatsApp dari folder yang Anda izinkan), serta sejak 1.2.0 penyaring laporan
breakdown dari grup WhatsApp pilihan Anda, siap disalin ke alat Base Control.

**Versi 3.6.0** menjadikan **Cek laporan** satu menu untuk keadaan semua unit: BD, CONTINUE, READY, atau STANDBY, dengan patokan Google Sheet Base Control. Kejadian yang sudah RFU di sheet tidak ditulis BD
lagi, dan BD berikutnya pada unit yang sama (low power sudah RFU, lalu ban bocor) ditandai **belum diinput** beserta baris siap tempelnya. Beranda, Asisten, dan pengingat memakai hitungan yang sama dengan
websitenya. Pantauan ikut di dalamnya, dan laporan grupnya satu per satu ada di tombol **Pesan grup**.

**Versi 3.5.0** menyusun ulang **Pantauan** menurut pekerjaannya, per tanggal Base Control: yang harus dibereskan di tanggal terbaru dan kemarin, **RFU** dengan pesan grup yang mengatakannya (diketuk langsung terbuka di
arsip HP), isi laporan **UPDATE UNIT** sebelum dikirim, yang perlu diputuskan, dan pencarian satu unit di semua sumber. **Cek laporan** hanya berisi yang belum beres; yang sudah ada di sheet pindah sendiri. Istilah
yang salah ketik ("togroad") dan singkatan driver ("BB pos 8" = ban bocor) terbaca seperti di website, dan laporan ban untuk excavator atau dozer ditanyakan dulu.

**Versi 3.4.1** membetulkan pembacaan pesan satu kalimat: "ready menuju front", "siap jalan", dan "kembali produksi" untuk unit yang sedang BD dulu tidak terkirim, "tadi sudah ready, sekarang rem blong lagi" dan "sudah selesai ganti ban, lanjut ganti hose" dulu dibaca Ready, problem "low power" yang ditulis tanpa kata BD dulu kosong, "stop jam 10.40 rem blong" dulu dibaca selesai, dan
"mohon tindak lanjut" dulu dibaca CONTINUE. Semua cara menulis jam ("jm 10.40", "jam 10,40", "perjam 10.40") terbaca, dan kabar seperti "unit aman di pinggir jalan, driver Beni" tidak lagi ikut masuk problem. Tulisan "Di sheet baris ..." di Cek laporan juga diperbarui sendiri.

**Versi 3.4.0** mengganti Cek sheet menjadi **Pantauan**: chat grup, laporan, dan Google Sheet dicocokkan per kejadian. Tiap temuan membawa chat aslinya (grup, pengirim, jam) dengan tombol
**Buka grup** yang langsung ke grupnya di WhatsApp, pendingan semalam dikenali, dan yang belum bisa diinput menunggu di **Temuan awal** dengan pengingat. Cek laporan menulis laporannya sudah ada di baris berapa.

**Versi 3.3.0** menampilkan isi Google Sheet Base Control di menu **Laporan**: tanggal terbaru yang dibuat di sheet, urut dan lengkap seperti di sana, berubah sendiri, dengan tab BD, CONTINUE,
dan RFU serta saringan per kolom. Laporan dari grup WhatsApp pindah ke menu **Cek laporan**.

**Versi 3.2.0** mencocokkan laporan dengan Google Sheet Base Control yang resmi (**Cek sheet**): yang belum diinput, yang sudah Ready tetapi sheetnya masih BD, yang salah direadykan, dan yang HM atau lokasinya
masih kosong, lengkap dengan baris siap tempel yang melewati kolom rumus. Asistennya juga belajar dari baris sheet yang baru tiap hari. Sheetnya hanya dibaca, lewat website Laporan BD. **Otaknya sekarang terpisah
dari aplikasinya**: aplikasinya kecil lagi, dan otaknya dipasang sekali dari beberapa berkas, jadi boleh besar dan utuh.

**Versi 3.1.0** membaca kabar yang mengubah keadaan unit: "otw workshop" (belum BD), "sudah tiba di workshop" (BD mulai), dan "Ready DT 901" dari operatornya, yang dulu sering dianggap
info biasa. Untuk yang menyambungkannya ke Base Control, laporan yang masih perlu dicek dan yang sudah disalin sekarang ikut terkirim, dan Beranda menulis
apakah HP-nya tersambung ke website atau belum.

**Versi 3.0.0** memberi asistennya model bahasa, jadi bisa diajak mengobrol bebas, menjawab pertanyaan umum, dan menulis tanpa internet. Pertanyaan harian Base Control seperti "BD 2x hari ini" dan
"BD di atas 2 jam" dihitung dari laporannya.

**Versi 2.4.0** langsung belajar dari laporan yang Anda edit: unit yang dibetulkan, jenisnya, dan isiannya berlaku untuk pesan berikutnya saat itu juga. Asistennya membalas
sesuai pesan yang ditulis, bisa membetulkan laporan lewat obrolan, menyusunkan balasan untuk WhatsApp, dan diajari cara menjawab.

**Versi 2.3.0** bisa mengirim laporan langsung ke alat Base Control, tanpa salin-tempel. Mati sampai Anda mengisi alamat servernya, masuk, dan menyetujuinya.

**Versi 2.2.1** menyambungkan balasan "Ready per jam sekarang" dengan laporan BD yang dibalas: unitnya dari laporan itu, jamnya jam pesannya dikirim, dan bila belum
pasti ditanyakan dulu.

**Versi 2.2.0** membuat asistennya bisa diajak mengobrol biasa, mencatat posisi dan HM unit dari semua pesan grup, dan membagikan aplikasi beserta semua yang sudah diajarkan
dalam satu berkas.

**Versi 2.1.1** mengenali unit yang salah ketik ("Exa 950") atau hanya ditulis nomornya, bertanya dulu bila belum pasti, dan mengingat jawabannya.

**Versi 2.1.0** memberi asistennya pengetahuan Base Control dari berkas yang Anda masukkan sendiri: unit, nama mekanik, lokasi, dan saran komponen
dengan ejaan ketentuan.

**Versi 2.0.0** merombak tampilannya dan menjadikan laporan sebagai halaman utama: jam shift dengan unit yang belum RFU, lembar tiap
laporan, dan **Asisten** yang membaca isi laporan, menjawab pertanyaan, dan belajar dari jawaban Anda. Bila laporan tidak masuk,
aplikasi menulis penyebabnya beserta tombol perbaikannya. Membaca dan memilahnya berjalan di HP, tanpa layanan AI di internet.

> **Status jujur (versi 3.6.0)**
> - **Tes otomatis lolos di GitHub Actions**: 493 unit test (termasuk 26 contoh uji dari dokumen Base Control dan 428 soal ujian AI) dan 76 uji
>   di **emulator Android 14** (Room + Keystore asli, migrasi database, semua layar baru, dan notifikasi grup sungguhan dari aplikasi
>   pengirim tiruan).
> - **Pembaruan dari 1.3.0 lewat 3.5.0 ke 3.6.0 diuji di emulator Android 14, 15, dan 16**: data dan pengaturan lama tetap ada, dan laporan grup masuk sendiri
>   saat layar mati tanpa membuka aplikasi apa pun.
> - **Otak asisten sudah dipasang dari berkas-berkasnya** di emulator (Otak penuh: 2 sampai 3 kata per detik) dan di Android berprosesor ARM di server (Otak penuh: 5 kata per detik).
>   **Kecepatannya di HP sungguhan belum diukur**, dan untuk pengetahuan umum model sebesar ini tetap bisa keliru ([docs/OTAK_ASISTEN.md](docs/OTAK_ASISTEN.md)).
> - **Laporan dan Cek laporan diuji dengan server tiruan dan sheet karangan**, belum dengan sheet yang sungguhan dari HP: yang membacanya website Laporan BD, dan jembatannya dipasang di sana. **Buka grup** diuji dengan aplikasi chat tiruan di Android 14 dan 16, belum dengan WhatsApp yang asli ([docs/LAPORAN_SHEET.md](docs/LAPORAN_SHEET.md), [docs/PANTAUAN.md](docs/PANTAUAN.md)).
> - APK release ditandatangani dengan kunci yang sama seperti versi-versi sebelumnya, sehingga bisa dipasang sebagai update.
>   Sejak 2.3.0 ada izin INTERNET, dipakai hanya oleh *Kirim ke Base Control*; workflow rilis menolak APK yang izinnya tidak persis seperti daftar di bawah.
> - **Kirim ke Base Control diuji dengan server tiruan**, belum dengan server yang sungguhan: kotak masuknya dipasang terpisah di sana ([docs/KIRIM_BASE_CONTROL.md](docs/KIRIM_BASE_CONTROL.md)).
> - **Android 15+ bisa menyembunyikan isi notifikasi** dari aplikasi mana pun yang bukan bawaan HP. Ini terbukti di emulator Android 15; di HP Anda,
>   **Tes baca** di halaman Pembaca yang memastikannya.
> - **Belum diuji di HP sungguhan dengan grup WhatsApp sungguhan.** AI dilatih dari kalimat buatan, jadi ketepatannya di grup Anda baru diketahui
>   setelah dipakai; halaman Asisten menghitungnya dari jawaban Anda. Saran komponennya tepat 79% untuk kerusakan pada 457 kasus log yang belum pernah
>   dilihatnya ([docs/PENGETAHUAN.md](docs/PENGETAHUAN.md)). Pembaca layar "Dilihat oleh" (Story Analytics) juga belum diuji di
>   WhatsApp asli; bila penonton tidak tercatat, gunakan mode kalibrasi ([docs/STORY_ANALYTICS_DAN_MEDIA.md](docs/STORY_ANALYTICS_DAN_MEDIA.md)).
> - Uji manual yang perlu Anda jalankan ada di [docs/PENGUJIAN.md](docs/PENGUJIAN.md).

---

## Fitur

| Area | Yang dilakukan |
|---|---|
| **Pengarsipan otomatis** | `NotificationListenerService` membaca notifikasi **WhatsApp** (`com.whatsapp`) dan **WhatsApp Business** (`com.whatsapp.w4b`) saja, termasuk `MessagingStyle`, `EXTRA_MESSAGES`, `EXTRA_TEXT`/`EXTRA_BIG_TEXT`. Setiap pesan disimpan sekali (anti-duplikat berbasis sidik jari HMAC), lengkap dengan pengirim, grup/pribadi, waktu asli, dan waktu ditangkap. |
| **Pesan ditarik** | Bila notifikasi berganti menjadi "Pesan ini telah dihapus", pesan yang sudah diarsipkan diberi status **Ditarik pengirim** (bukti kuat). Pesan yang hanya menghilang dari daftar notifikasi diberi status **Mungkin ditarik**. Pesan yang hilang begitu saja tidak otomatis dianggap ditarik. |
| **Recovery** | Tab *Pesan Ditarik*, *Pesan Dihapus*, *Riwayat Chat Impor*, *Arsip Pribadi* (+ Favorit), dengan filter tanggal & pengirim. |
| **Arsip pesan sendiri** | Impor file *Ekspor chat* (.txt atau .zip; format Android & iPhone, berbagai format tanggal, multi-baris, lampiran ditandai *tidak tersedia*), bisa juga lewat menu **Bagikan** WhatsApp → MessageVault. Ada juga arsip manual dan panduan backup. |
| **Percakapan** | Tampilan gelembung ala WhatsApp yang membedakan pesan orang lain / Anda / hasil impor / tangkapan notifikasi. Bisa salin, cari di percakapan, favorit, ekspor .txt, tandai dihapus, dan hapus. |
| **Backup & Restore** | Ekspor arsip ke file `.mvbak` terenkripsi password (AES-256-GCM + PBKDF2) lewat Storage Access Framework, lalu impor (gabung) atau restore (ganti). Restore berjalan dalam satu transaksi database. Restore mode ganti juga membawa pengaturan tema, pengarsipan, dan retensi, tetapi tidak membawa PIN. |
| **Asisten Chat Privat** | Panduan resmi untuk chat diarsipkan, chat terkunci, kode rahasia, autentikasi chat, ekspor chat, serta cek & restore backup WhatsApp, lengkap dengan peringatan risiko. |
| **Keamanan** | Isi pesan, nama pengirim, judul chat, dan nama file dienkripsi AES-256-GCM. Kuncinya dibungkus Android Keystore. Tersedia kunci aplikasi (PIN + sidik jari), blokir screenshot, dan tombol hapus permanen (kunci enkripsi ikut diganti). |
| **Pembaca** (2.0.0) | Keadaan pembaca dalam satu kartu: bekerja, atau penyebab laporan tidak masuk dan satu tombol perbaikannya (izin, grup, terputus, dibisukan, disetel *Sorotan*, baterai, isi yang **disembunyikan Android 15+**). *Tes baca* mengirim tiga contoh laporan lewat notifikasi dan memeriksa apakah isinya sampai. |
| **Baca langsung** (2.1.0) | Tiap pesan grup dibaca saat itu juga dari notifikasinya, tanpa membuka WhatsApp atau grupnya dan tanpa Ekspor chat. **Kabar laporan baru** muncul di HP dengan tombol *Salin*; obrolan tidak dikabarkan. Grup bisa dipilih lewat namanya sebelum ada notifikasinya. |
| **Asisten** (2.0.0, obrolan 2.2.0, balasan 2.4.0) | Membaca problem, tindakan, lokasi, dan mekanik dari kalimat bebas; belajar dari jawaban dan pembetulan Anda saat itu juga, dengan ujian sebelum dipakai; diajak mengobrol biasa dengan pertanyaan lanjutan ("DT 901 kenapa?", "siapa mekaniknya?"), membetulkan laporan lewat obrolan, menyusunkan pesan WhatsApp, diajari menjawab, dan ditempeli pesan grup. Detail: [docs/ASISTEN.md](docs/ASISTEN.md). |
| **Laporan** (3.3.0) | Isi Google Sheet Base Control untuk tanggal terbaru yang dibuat di sana, urut dan lengkap seperti di sheet, hanya untuk dilihat. Berubah sendiri; tab BD, CONTINUE, RFU; saringan per kolom seperti filter di sheet; tabel atau kartu. Detail: [docs/LAPORAN_SHEET.md](docs/LAPORAN_SHEET.md). |
| **Cek laporan** (3.6.0; dulu Pantauan, 3.4.0) | **Semua unit** dengan keadaannya sekarang (BD, CONTINUE, READY, STANDBY) menurut Google Sheet Base Control, dan yang belum diinput dengan baris siap tempelnya; satu hitungan untuk Beranda, Asisten, dan pengingat. Chat grup, laporan, dan sheetnya dicocokkan lewat website; bagian lainnya Kerjakan, RFU, UPDATE UNIT, Putuskan, dan Semua laporan: belum diinput, belum di-RFU-kan, BD dobel, salah ready, salah isi, isian kosong, dan pendingan semalam, beserta chat asli, alasannya, dan tombol ke grupnya di WhatsApp. **Temuan awal** untuk yang masih menunggu info mekanik atau GL. Ringkasan sebelum ganti shift. Barisnya siap tempel tanpa menyentuh kolom rumus; sheetnya tidak pernah ditulis. Link dan nama tab diatur di HP atau di website, dan bisa mengikuti nama bulan. Detail: [docs/PANTAUAN.md](docs/PANTAUAN.md). |
| **Otak asisten** (3.0.0, terpisah sejak 3.2.0) | Model bahasa (Gemma 4 lewat llama.cpp) yang dipasang dari beberapa berkas dan berjalan di proses terkurung tanpa internet: obrolan bebas, pertanyaan umum, merapikan kalimat, terjemahan, dan pesan. Pilihannya Otak penuh (4,2 GB, RAM 8 GB) atau Otak ringan (1,6 GB, RAM 6 GB). Angka dan keadaan unit tetap dihitung dari laporan; kalimat model yang menyebut unit atau jam yang tidak ada dibuang. Detail: [docs/OTAK_ASISTEN.md](docs/OTAK_ASISTEN.md). |
| **Posisi dan HM unit** (2.2.0) | Tempat dan HM terakhir tiap unit dari semua pesan grup yang dipilih, laporan atau bukan, dengan jam dan pengirimnya. HM yang turun, melonjak, atau kehilangan titiknya ditandai. Tidak masuk ke daftar laporan. Detail: [docs/ASISTEN.md](docs/ASISTEN.md#posisi-dan-hm-unit-sejak-220). |
| **Bagikan aplikasi** (2.2.0) | Satu berkas APK berisi aplikasi dan semua yang sudah diajarkan; penerima cukup memasangnya. Bisa dikunci kata sandi. Otaknya dibagikan terpisah, dalam beberapa berkas. Laporan, arsip pesan, dan PIN tidak ikut. Detail: [docs/BAGIKAN_APLIKASI.md](docs/BAGIKAN_APLIKASI.md). |
| **Kirim ke Base Control** (2.3.0) | Laporan dari grup yang dipilih langsung muncul di alat Base Control di komputer. Mati sampai disambungkan dan disetujui; obrolan, chat pribadi, dan arsip tidak pernah dikirim. Yang gagal menunggu dan dicoba lagi. Detail: [docs/KIRIM_BASE_CONTROL.md](docs/KIRIM_BASE_CONTROL.md). |
| **Balasan ready** (2.2.1) | "Ready per jam sekarang" tanpa nomor unit disambungkan dengan laporan BD yang dibalas, dari pengirim, nama, dan isinya; laporannya tampil seperti kutipan. Yang belum pasti ditanyakan, juga lewat notifikasi. Detail: [docs/PENYARING_BD.md](docs/PENYARING_BD.md#balasan-ready-per-jam-sekarang-sejak-221). |
| **Unit salah ketik** (2.1.1) | "Exa 950", "dumtruk 901", "DT.901", atau hanya "904" dibaca menjadi kode bakunya dari ejaannya, HM terakhir, tempat, dan isi laporannya. Yang belum pasti ditanyakan (juga lewat notifikasi), lalu jawabannya diingat untuk nomor lain. Sejak 2.4.0 unit yang Anda ganti di laporannya juga langsung diingat, kecuali unit yang tertulis memang ada. Tulisan aslinya selalu terlihat. Detail: [docs/PENYARING_BD.md](docs/PENYARING_BD.md). |
| **Pengetahuan Base Control** (2.1.0) | Berkas milik pengguna (unit, man power, lokasi, ketentuan, kasus log) dipakai asisten untuk mengenali nama dan unit serta menyarankan Major Component, Sub Component, Reason, dan Code. Tersimpan terenkripsi, tidak ada di repo ini. Detail: [docs/PENGETAHUAN.md](docs/PENGETAHUAN.md). |
| **Diagnostik** | Status layanan, statistik penangkapan, uji mandiri 7 skenario lewat notifikasi simulasi (termasuk Penyaring BD), uji saat layar mati, sambung ulang layanan, panduan baterai. |
| **Story Analytics** (1.1.0) | Daftar penonton Status milik Anda dari layar "Dilihat oleh" (layanan Aksesibilitas, hanya membaca, hanya WhatsApp): nama, foto profil (opsional), waktu melihat, tanda suka bila terlihat, jumlah penonton unik vs angka di judul, riwayat Status, grafik kumulatif & per jam, peringkat penonton, profil tiap penonton. **Jumlah pemutaran ulang: Tidak tersedia** (tidak ditampilkan WhatsApp, tidak ada angka perkiraan). |
| **Media Manager** (1.1.0) | Folder media WhatsApp dipilih sendiri lewat Storage Access Framework. Galeri foto/video, dokumen, audio, pesan suara, stiker; filter jenis & arah, pencarian, per bulan; riwayat notifikasi media; pengirim file hanya bila pasti cocok dengan notifikasi; cadangan lokal ke folder pilihan Anda. **Sekali lihat**: hanya bukti penerimaan + tombol *Minta kirim ulang*, tanpa melewati pembatasan. |
| **Pesan grup** (1.2.0, tampilan baru 2.0.0; di menu Cek laporan) | Hanya grup yang Anda pilih (atau *Baca semua grup*). AI kecil di HP + aturan panduan memisahkan laporan menurut jenisnya: **BD · Continue · RFU · Service · Greasing · Running**, yang meragukan ke **Perlu cek**, dan sisanya (info ritase, keselamatan, permintaan, obrolan) ke **Disaring**, lengkap dengan alasannya. **Hapus** dengan dua pilihan (*Bukan laporan* = AI belajar, *Laporannya salah* = hanya dihapus), Urungkan, pelajaran yang bisa dilihat & dilupakan. Sejak 3.5.0 dibagi menjadi Belum beres, Menunggu, dan Sudah beres menurut Google Sheet. **Salin** semuanya dalam format `[JJ.MM, H/B/TTTT] Nama: teks` dengan teks asli apa adanya. Unit belum RFU, foto + rincian digabung, pesan sama di 2 grup, diedit, ditarik, saran unit, **Ambil pesan lama** untuk pesan yang terlewat, pengingat (opsional). Detail: [docs/PENYARING_BD.md](docs/PENYARING_BD.md). |
| **Riwayat & izin** (1.1.0) | Riwayat aktivitas (90 hari, terenkripsi) dan halaman *Izin aplikasi* untuk melihat/mencabut semua izin. |
| **Tampilan** | Jetpack Compose + Material 3, tema gelap (bawaan) & terang bergaya panel alat berat, huruf Barlow. Menu bawah: Beranda · Laporan · Asisten · Cek laporan · Lainnya (Pesan, arsip, Status, media, cadangan, pengaturan). |

## Yang **tidak** dilakukan (dan alasannya)

- **Tidak membaca pesan yang tidak pernah muncul sebagai notifikasi.** Contohnya chat yang dibisukan,
  chat yang sedang Anda buka di WhatsApp, pesan saat notifikasi WhatsApp dimatikan, atau pesan sebelum
  MessageVault dipasang. Untuk riwayat lama, gunakan Impor Export Chat.
- **Tidak bisa memulihkan isi yang disembunyikan WhatsApp.** Chat terkunci atau notifikasi tanpa pratinjau
  dicatat sebagai *"isi pesan tidak tersedia"*, tanpa mengarang isi.
- **Tidak menangkap pesan keluar secara otomatis.** Android tidak menyediakan jalur resmi untuk itu. Balasan yang
  dikirim lewat notifikasi kadang ikut tercatat. Sisanya bisa diarsipkan lewat impor atau arsip manual.
- **Tidak ada tombol "Restore ke WhatsApp".** Tidak ada cara resmi untuk menyuntikkan pesan ke WhatsApp.
- **Tidak mendekripsi backup WhatsApp** (Google Drive/lokal). Yang tersedia hanya panduan fitur resmi WhatsApp.
- **Tidak menghitung pemutaran ulang Status** dan tidak menebak penonton yang tidak tampil di layar.
- **Tidak mengambil isi media sekali lihat** dan tidak melewati pembatasannya. Yang ada hanya bukti penerimaan.
- Aksesibilitas hanya dipakai Story Analytics (opsional, diaktifkan manual, hanya membaca layar WhatsApp, tanpa
  gesture). Tidak memakai root, WhatsApp modifikasi, bypass PIN, pencurian token, atau pembongkaran enkripsi.

## Mulai cepat

1. **Bangun APK**: lewat GitHub Actions (APK muncul di halaman *Releases*, cukup 1 secret password), atau
   Android Studio → *Build → Generate Signed App Bundle / APK → APK*. Detail: [docs/INSTALASI.md](docs/INSTALASI.md).
2. **Pasang** APK di HP (Android 10 ke atas).
3. **Siapkan pembaca**: ikuti empat langkah di layar pertama. Baca penjelasannya, beri izin
   *Notification Access*, pilih grup, setel notifikasi grupnya di WhatsApp ke *Semua* (bukan *Sorotan*), lalu jalankan *Tes baca*. Di Android 13+ untuk APK di luar Play Store, mungkin perlu *Izinkan setelan terbatas*
   lebih dulu. Detail: [docs/IZIN_NOTIFICATION_ACCESS.md](docs/IZIN_NOTIFICATION_ACCESS.md).
4. **Uji di HP**: Lainnya → *Diagnostik* → *Jalankan 7 skenario uji*, lalu *Uji pesan masuk saat
   layar mati*. Setelah itu lakukan uji nyata dengan WhatsApp ([docs/PENGUJIAN.md](docs/PENGUJIAN.md)).

## Izin aplikasi

| Izin | Untuk apa | Cara diberikan |
|---|---|---|
| Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`) | Membaca notifikasi WhatsApp untuk diarsipkan | **Manual** oleh pemilik HP di Pengaturan Android, setelah penjelasan di aplikasi |
| `USE_BIOMETRIC` (+ `USE_FINGERPRINT` dari library biometric untuk Android lama) | Membuka kunci aplikasi dengan sidik jari | Otomatis (normal) |
| `POST_NOTIFICATIONS` | Kabar laporan baru, pengingat, *Tes baca*, dan *Uji mandiri* | Dialog Android, diminta saat fitur itu dipakai |
| `INTERNET` (sejak 2.3.0) | Hanya *Kirim ke Base Control*, *Laporan*, dan *Cek laporan*, ke alamat yang Anda isi sendiri. Selama belum disambungkan, tidak ada sambungan apa pun | Otomatis (normal), tetapi tidak dipakai sebelum Anda menyetujuinya di aplikasi |
| `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `ACCESS_NETWORK_STATE` | Library WorkManager: pemeliharaan 6 jam, dan mengirim laporan yang tertunda begitu ada jaringan. `WAKE_LOCK` juga menjaga satu kiriman selesai saat layar mati | Otomatis (normal) |
| Aksesibilitas (`BIND_ACCESSIBILITY_SERVICE`) — opsional | Story Analytics: membaca layar "Dilihat oleh" di WhatsApp | **Manual** di Pengaturan → Aksesibilitas, setelah penjelasan di aplikasi |
| Folder via Storage Access Framework — opsional | Media Manager: membaca folder media WhatsApp & menulis cadangan ke folder pilihan | Pemilih folder Android, per folder, bisa dicabut kapan saja |

Tidak ada `READ_SMS`, `READ_CONTACTS`, `MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_*`, akun Google,
atau kredensial WhatsApp. Izin `FOREGROUND_SERVICE` bawaan WorkManager dibuang lewat `tools:node="remove"`.

## Struktur proyek

```
MessageVault/
├── app/
│   ├── build.gradle.kts            # minSdk 29 (Android 10), target/compileSdk 36 (Android 16)
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/messagevault/app/
│       │   │   ├── MessageVaultApp.kt          # Application + wadah dependensi
│       │   │   ├── MainActivity.kt             # Compose host, FLAG_SECURE, terima "Bagikan"
│       │   │   ├── core/                       # Logika murni Kotlin (diuji unit test)
│       │   │   │   ├── NotificationInterpreter.kt, RevocationDetector.kt
│       │   │   │   ├── WhatsAppExportParser.kt, MessageClassifier.kt
│       │   │   │   ├── Fingerprints.kt, BackupCrypto.kt, TextTools.kt, ...
│       │   │   │   ├── status/ (StatusScreenParser, TimeExpressionParser, StatusIdentity, CalibrationDump)
│       │   │   │   ├── media/ (MediaPathClassifier, SenderMatcher) · stats/ (StatsMath)
│       │   │   │   ├── bd/ (BdFilter, BdBrain, BdLearner, BdStory, BdUnitSense, BdUnitBook — laporan & unit, tanpa Android)
│       │   │   │   ├── chat/ (ChatEngine, ChatBrain, ChatBank, ChatAnswers, ChatUnits, ChatEdit, ChatDraft — obrolan asisten) · share/ (ApkPack, SkillPack — bekal yang ikut dibagikan)
│       │   │   ├── service/                    # NotificationListenerService & pendukung
│       │   │   │   ├── WhatsAppNotificationListener.kt, CaptureProcessor.kt
│       │   │   │   ├── NotificationSnapshotFactory.kt, ListenerControl.kt
│       │   │   │   ├── SelfTestRunner.kt, Workers.kt (pemeliharaan, pindai & cadangan media), BdReminder.kt
│       │   │   │   └── StatusAccessibilityService.kt, StatusReaderState.kt, ReplyRegistry.kt
│       │   │   ├── otak/                       # Model bahasa: rak berkasnya, proses terkurung, pintunya, dan jembatan ke cpp/otak.cpp
│       │   │   ├── security/                   # CryptoManager (Keystore + AES-GCM), PIN, kunci app
│       │   │   ├── data/db/                    # Room: Entities, Daos, AppDatabase, migrasi
│       │   │   ├── data/repo/                  # Arsip, impor, backup, avatar, Status, media, aktivitas, Penyaring BD
│       │   │   ├── data/settings/              # DataStore: pengaturan & diagnostik
│       │   │   ├── data/send/, data/net/       # Kirim ke Base Control; data/net satu-satunya yang membuka sambungan
│       │   │   └── ui/                         # Compose: tema, komponen, grafik, navigasi, 25+ layar
│       │   └── res/
│       ├── test/          # Unit test JVM (data simulasi)
│       ├── sharedTest/    # Server Base Control tiruan untuk kedua jenis tes
│       └── androidTest/   # Instrumented test (Room + Keystore asli, migrasi, uji UI)
├── docs/                  # Instalasi, izin, pengujian, arsitektur
├── .github/workflows/     # Build APK → Releases (keystore otomatis); Periksa kode (emulator) untuk branch
├── tools/                 # bd-ai & obrolan (melatih AI kecil), otak (menyiapkan dan memotong model bahasa)
├── gradle/libs.versions.toml
└── gradlew, gradlew.bat, settings.gradle.kts, build.gradle.kts
```

## Teknologi

Kotlin 2.2.20 · Android Gradle Plugin 8.13.2 · Gradle 8.14.3 · Jetpack Compose (BOM 2025.08.00) + Material 3 ·
Room 2.7.2 (KSP) · DataStore · WorkManager · AndroidX Biometric · Android Keystore + AES-GCM · Coil 3.1 (tanpa jaringan) ·
minSdk 29 · targetSdk 36.
Alasan memakai target 36, bukan Android 17 (API 37), ada di [docs/ARSITEKTUR.md](docs/ARSITEKTUR.md#target-sdk).

## Dokumentasi

- [docs/INSTALASI.md](docs/INSTALASI.md): membangun APK release (Android Studio, command line, GitHub Actions) dan memasangnya
- [docs/IZIN_NOTIFICATION_ACCESS.md](docs/IZIN_NOTIFICATION_ACCESS.md): memberi izin, setelan terbatas, baterai, dan pengaturan WhatsApp
- [docs/PENGUJIAN.md](docs/PENGUJIAN.md): skenario uji, test otomatis, uji mandiri, dan hasil yang sudah/belum dijalankan
- [docs/ARSITEKTUR.md](docs/ARSITEKTUR.md): arsitektur, skema database & migrasi, enkripsi, format backup, dan batasan
- [docs/STORY_ANALYTICS_DAN_MEDIA.md](docs/STORY_ANALYTICS_DAN_MEDIA.md): data yang tersedia/tidak tersedia, cara mengaktifkan, kalibrasi, media sekali lihat, cadangan
- [docs/PENYARING_BD.md](docs/PENYARING_BD.md): halaman Pesan grup di Cek laporan — cara memakai, penyebab laporan tidak masuk, aturan saring, format salinan, kasus khusus, Ambil pesan lama, batasan
- [docs/KIRIM_BASE_CONTROL.md](docs/KIRIM_BASE_CONTROL.md): mengirim laporan ke alat Base Control — cara menyambungkan, yang dikirim, keamanan, dan kontraknya
- [docs/PENGETAHUAN.md](docs/PENGETAHUAN.md): berkas pengetahuan Base Control, saran komponen, cara dan hasil ujinya
- [docs/LAPORAN_SHEET.md](docs/LAPORAN_SHEET.md): menu Laporan — isi Google Sheet untuk tanggal terbaru, saringannya, dan rute yang dipakai
- [docs/PANTAUAN.md](docs/PANTAUAN.md): menu Cek laporan — keadaan semua unit dengan patokan Google Sheet Base Control, yang diperiksa, chat asli, Temuan awal, baris siap tempel, dan yang dipelajari
- [docs/OTAK_ASISTEN.md](docs/OTAK_ASISTEN.md): model bahasa asistennya — cara memasang dan membagikan, kapan dipakai, batasnya, keamanannya, dan cara dibuatnya
- [docs/ASISTEN.md](docs/ASISTEN.md): cara asisten membaca isian, belajar dari pembetulan, menghitung ketepatannya, dan mengobrol

## Penggunaan yang bertanggung jawab

MessageVault dibuat untuk mengarsipkan percakapan **di HP Anda sendiri**. Jangan memasangnya di HP orang lain
tanpa sepengetahuan dan persetujuan pemiliknya. Izin Notification Access harus diberikan secara sadar oleh
pemilik perangkat, dan aplikasi menjelaskan dampaknya sebelum izin diminta.
