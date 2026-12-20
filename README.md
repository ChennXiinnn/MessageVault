# MessageVault

Aplikasi Android untuk **mengarsipkan riwayat pesan WhatsApp milik Anda sendiri** di HP Anda sendiri:
pesan masuk disimpan dari notifikasi sebelum sempat ditarik pengirim atau terhapus, riwayat chat bisa
diimpor dari fitur *Ekspor chat* WhatsApp, dan seluruh arsip terenkripsi serta tidak pernah keluar dari perangkat.

> **Status jujur (versi 1.0.0)**
> - **APK release sudah berhasil dibangun** oleh GitHub Actions dan terbit di halaman
>   [Releases](https://github.com/ChennXiinnn/MessageVault/releases). Kompilasi asli lolos, dan 46 unit test lolos lewat Gradle.
>   APK ditandatangani dan lolos `apksigner verify`. Manifest finalnya tidak memuat izin INTERNET.
> - Kode sumber lengkap. Unit test **46/46 lulus** (dijalankan di JVM): logika inti dan pengaturan yang ikut backup.
> - Seluruh kode (termasuk semua layar UI) lolos pemeriksaan tipe Kotlin. Pemeriksaannya memakai tiruan (stub) API
>   Android/Compose, bukan pustaka aslinya. Ke-46 query Room juga sudah dijalankan ke SQLite sungguhan dengan skema yang sama.
> - **Aplikasi belum diuji di HP Android sungguhan.** Pasang APK dari Releases, lalu jalankan uji mandiri dan
>   12 skenario di [docs/PENGUJIAN.md](docs/PENGUJIAN.md).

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
| **Diagnostik** | Status layanan, statistik penangkapan, uji mandiri 6 skenario lewat notifikasi simulasi, uji saat layar mati, sambung ulang layanan, panduan baterai. |
| **Tampilan** | Jetpack Compose + Material 3, tema gelap (bawaan) & terang, navy + cyan, navigasi bawah: Dashboard · Pesan · Recovery · Pengaturan. |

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
- Tidak memakai Accessibility, root, WhatsApp modifikasi, bypass PIN, pencurian token, atau pembongkaran enkripsi.

## Mulai cepat

1. **Bangun APK**: lewat GitHub Actions (APK muncul di halaman *Releases*, cukup 1 secret password), atau
   Android Studio → *Build → Generate Signed App Bundle / APK → APK*. Detail: [docs/INSTALASI.md](docs/INSTALASI.md).
2. **Pasang** APK di HP (Android 10 ke atas).
3. **Aktifkan pengarsipan**: Dashboard → *Aktifkan Pengarsipan* → baca penjelasannya → beri izin
   *Notification Access*. Di Android 13+ untuk APK di luar Play Store, mungkin perlu *Izinkan setelan terbatas*
   lebih dulu. Detail: [docs/IZIN_NOTIFICATION_ACCESS.md](docs/IZIN_NOTIFICATION_ACCESS.md).
4. **Uji di HP**: Pengaturan → *Diagnostik layanan* → *Jalankan 6 skenario uji*, lalu *Uji pesan masuk saat
   layar mati*. Setelah itu lakukan uji nyata dengan WhatsApp ([docs/PENGUJIAN.md](docs/PENGUJIAN.md)).

## Izin aplikasi

| Izin | Untuk apa | Cara diberikan |
|---|---|---|
| Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`) | Membaca notifikasi WhatsApp untuk diarsipkan | **Manual** oleh pemilik HP di Pengaturan Android, setelah penjelasan di aplikasi |
| `USE_BIOMETRIC` (+ `USE_FINGERPRINT` dari library biometric untuk Android lama) | Membuka kunci aplikasi dengan sidik jari | Otomatis (normal) |
| `POST_NOTIFICATIONS` | Hanya untuk notifikasi simulasi fitur *Uji mandiri* | Dialog Android, diminta saat fitur itu dipakai |
| `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `ACCESS_NETWORK_STATE` | Dibawa library WorkManager (penjadwal pemeliharaan 6 jam) | Otomatis (normal). `ACCESS_NETWORK_STATE` hanya untuk *membaca status* jaringan, bukan akses internet |

**Tidak ada izin `INTERNET`.** Tidak ada `READ_SMS`, `MANAGE_EXTERNAL_STORAGE`, Accessibility, akun Google,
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
│       │   │   ├── service/                    # NotificationListenerService & pendukung
│       │   │   │   ├── WhatsAppNotificationListener.kt, CaptureProcessor.kt
│       │   │   │   ├── NotificationSnapshotFactory.kt, ListenerControl.kt
│       │   │   │   └── SelfTestRunner.kt, Workers.kt
│       │   │   ├── security/                   # CryptoManager (Keystore + AES-GCM), PIN, kunci app
│       │   │   ├── data/db/                    # Room: Entities, Daos, AppDatabase, migrasi
│       │   │   ├── data/repo/                  # Arsip, impor, backup, avatar
│       │   │   ├── data/settings/              # DataStore: pengaturan & diagnostik
│       │   │   └── ui/                         # Compose: tema, komponen, navigasi, 15+ layar
│       │   └── res/
│       ├── test/          # Unit test JVM (46 test, data simulasi)
│       └── androidTest/   # Instrumented test (Room + Keystore asli)
├── docs/                  # Instalasi, izin, pengujian, arsitektur
├── .github/workflows/     # Build APK → GitHub Releases (keystore otomatis)
├── gradle/libs.versions.toml
└── gradlew, gradlew.bat, settings.gradle.kts, build.gradle.kts
```

## Teknologi

Kotlin 2.2.20 · Android Gradle Plugin 8.13.2 · Gradle 8.14.3 · Jetpack Compose (BOM 2025.08.00) + Material 3 ·
Room 2.7.2 (KSP) · DataStore · WorkManager · AndroidX Biometric · Android Keystore + AES-GCM ·
minSdk 29 · targetSdk 36.
Alasan memakai target 36, bukan Android 17 (API 37), ada di [docs/ARSITEKTUR.md](docs/ARSITEKTUR.md#target-sdk).

## Dokumentasi

- [docs/INSTALASI.md](docs/INSTALASI.md): membangun APK release (Android Studio, command line, GitHub Actions) dan memasangnya
- [docs/IZIN_NOTIFICATION_ACCESS.md](docs/IZIN_NOTIFICATION_ACCESS.md): memberi izin, setelan terbatas, baterai, dan pengaturan WhatsApp
- [docs/PENGUJIAN.md](docs/PENGUJIAN.md): 12 skenario uji, test otomatis, uji mandiri, dan hasil yang sudah/belum dijalankan
- [docs/ARSITEKTUR.md](docs/ARSITEKTUR.md): arsitektur, skema database & migrasi, enkripsi, format backup, dan batasan

## Penggunaan yang bertanggung jawab

MessageVault dibuat untuk mengarsipkan percakapan **di HP Anda sendiri**. Jangan memasangnya di HP orang lain
tanpa sepengetahuan dan persetujuan pemiliknya. Izin Notification Access harus diberikan secara sadar oleh
pemilik perangkat, dan aplikasi menjelaskan dampaknya sebelum izin diminta.
