# Arsitektur MessageVault

## Lapisan aplikasi

```
┌──────────────────────────────── UI (Jetpack Compose + Material 3) ────────────────────────────────┐
│  Dashboard · Pesan · Percakapan · Recovery · Pengaturan · Impor · Arsip manual · Backup ·           │
│  Diagnostik · Asisten Chat Privat · Panduan · Izin · Layar kunci          (ViewModel per layar)     │
└───────────────▲──────────────────────────────────────────────────────────────▲────────────────────┘
                │ Flow (Room/DataStore)                                         │ aksi pengguna
┌───────────────┴──────────────── data/repo ───────────────────────────────────┴────────────────────┐
│ ArchiveRepository · ChatImportManager · BackupRepository · AvatarStore · SettingsTableMirror        │
└──────▲───────────────────────▲───────────────────────────────▲─────────────────────────────────────┘
       │                       │                               │
┌──────┴───────┐  ┌────────────┴─────────────┐  ┌──────────────┴──────────────┐  ┌───────────────────┐
│ data/db      │  │ security                 │  │ data/settings (DataStore)   │  │ core (Kotlin murni)│
│ Room 6 tabel │  │ CryptoManager (Keystore) │  │ AppSettings, Diagnostics,   │  │ Interpreter, Parser│
│ + migrasi    │  │ PIN, AppLockManager      │  │ PortableSettings            │  │ Revocation, Crypto │
└──────────────┘  └──────────────────────────┘  └─────────────────────────────┘  └─────────▲─────────┘
                                                                                           │
┌──────────────────────────────── service ─────────────────────────────────────────────────┴─────────┐
│ WhatsAppNotificationListener → NotificationSnapshotFactory → NotificationInterpreter (core)         │
│   → RevocationDetector (core) → CaptureProcessor → ArchiveRepository                                │
│ ListenerControl · SelfTestRunner · Workers (WorkManager)                                            │
└─────────────────────────────────────────────────────────────────────────────────────────────────────┘
```

- **`core/`** berisi semua keputusan penting: menafsirkan notifikasi, mendeteksi penarikan, mengurai
  ekspor chat, sidik jari anti-duplikat, dan format backup. Isinya Kotlin murni tanpa Android, sehingga diuji
  unit test JVM dengan data simulasi.
- `AppContainer` (di `MessageVaultApp.kt`) adalah wadah dependensi sederhana tanpa framework DI. Database
  dan repositori dibuat secara *lazy*.

## Alur penangkapan pesan

1. Android memanggil `onNotificationPosted`. Notifikasi dari paket selain `com.whatsapp`/`com.whatsapp.w4b`
   (sesuai pilihan pengguna) langsung diabaikan. Satu-satunya pengecualian adalah notifikasi simulasi milik
   MessageVault sendiri (tag `mv-selftest`).
2. `NotificationSnapshotFactory` menyalin data yang **benar-benar ada** di notifikasi ke struktur data murni:
   `EXTRA_TITLE`, `EXTRA_TEXT`, `EXTRA_BIG_TEXT`, `EXTRA_CONVERSATION_TITLE`, `EXTRA_IS_GROUP_CONVERSATION`,
   `shortcutId`, dan daftar pesan dari `MessagingStyle` (dengan cadangan `EXTRA_MESSAGES` mentah).
3. Semua pemrosesan berjalan berurutan di **satu thread latar** (executor tunggal), sehingga status detektor
   konsisten dan tidak ada balapan tulis.
4. `NotificationInterpreter` memutuskan **Capture** atau **Skip**. Skip berlaku untuk ringkasan grup,
   panggilan, notifikasi berjalan, notifikasi status WhatsApp, ringkasan jumlah pesan, atau notifikasi tanpa isi.
   Untuk Capture, interpreter menentukan percakapan (pakai `shortcutId` bila ada, agar tahan ganti nama), grup
   atau pribadi, pengirim, isi, jenis pesan (teks/foto/video/voice/dokumen/stiker/…), dan waktu asli tiap pesan.
5. `RevocationDetector` membandingkan isi notifikasi dengan versi sebelumnya (lihat bagian berikut).
6. `ArchiveRepository.saveCapture` mengenkripsi nama & isi, menghitung `dedup_hash`, lalu menyimpan
   dengan `INSERT … ON CONFLICT IGNORE`. Pembaruan notifikasi yang sama (WhatsApp menampilkan ulang seluruh daftar
   pesan) tidak pernah membuat duplikat. Jika pesan dengan pengirim & waktu sama muncul dengan teks berbeda
   (pesan diedit), versi baru disimpan dan ditautkan ke versi lama (`revision_of_id`).
7. Saat layanan tersambung (`onListenerConnected`), notifikasi WhatsApp yang **masih tampil** juga diproses,
   sehingga pesan yang masuk ketika layanan sempat terputus tetap terarsip selama notifikasinya belum hilang.

## Deteksi pesan ditarik: hanya status yang bisa dibuktikan

| Status (`deleted_status`) | Kapan diberikan | Kekuatan bukti |
|---|---|---|
| `NONE` | Normal. Termasuk pesan yang notifikasinya hilang karena dibaca/digeser | — |
| `REVOKED_DETECTED` (*Ditarik pengirim*) | Notifikasi berganti menjadi placeholder ("Pesan ini telah dihapus", "This message was deleted", …) **dan** pesan dari pengirim yang sama hilang pada pembaruan yang sama. Atau, placeholder memiliki waktu yang persis sama dengan pesan yang sudah diarsipkan | Kuat |
| `POSSIBLY_REVOKED` (*Mungkin ditarik*) | Pesan hilang dari **tengah** daftar `MessagingStyle` tanpa placeholder. Pesan tertua yang tergeser batas panjang notifikasi tidak dihitung | Lemah, ditandai jelas di UI |
| `USER_MARKED_DELETED` (*Dihapus*) | Hanya ditandai **manual** oleh pengguna (*Tandai dihapus*). WhatsApp tidak memberi sinyal apa pun ketika pengguna menghapus pesan di perangkatnya | Pernyataan pengguna |

- Placeholder yang tidak punya pasangan disimpan sebagai pesan berjenis `DELETED_PLACEHOLDER` dengan
  `content_available = 0`. Artinya ada pesan yang ditarik, tetapi isinya tidak pernah diterima.
- Alasan notifikasi dihapus (`onNotificationRemoved`) hanya dicatat di Diagnostik dan **tidak pernah** dipakai
  untuk mengubah status, karena "notifikasi hilang" bisa berarti dibaca, digeser, atau ditarik.

## Database (Room, `messagevault.db`)

Kolom ber-akhiran `_encrypted` berisi ciphertext AES-GCM (BLOB). Kolom `*_key`, `dedup_hash`, dan
`file_fingerprint` berisi HMAC-SHA256 (hex), bukan teks asli.

| Tabel | Kolom | Indeks / relasi |
|---|---|---|
| `conversations` | `id`, `conversation_key`, `key_source_encrypted`, `title_encrypted`, `is_group`, `source_package`, `origin`, `created_at`, `last_message_at` | `conversation_key` UNIK; `last_message_at`; `source_package` |
| `contacts` | `id`, `contact_key`, `display_name_encrypted`, `is_self`, `first_seen_at`, `last_seen_at` | `contact_key` UNIK |
| `imported_chats` | `id`, `conversation_id`, `file_name_encrypted`, `file_fingerprint`, `file_format`, `imported_at`, `parsed_count`, `inserted_count`, `duplicate_count`, `attachment_count`, `first_message_at`, `last_message_at`, `date_order`, `self_name_encrypted` | FK `conversation_id` → conversations (CASCADE); indeks `conversation_id`, `file_fingerprint`, `imported_at` |
| `archived_messages` | `id`, `conversation_id`, `contact_id`, `sender_name_encrypted`, `message_body_encrypted`, `message_type`, `source_type`, `source_package`, `is_outgoing`, `content_available`, `original_timestamp`, `captured_timestamp`, `deleted_status`, `deleted_detected_at`, `is_favorite`, `import_source`, `imported_chat_id`, `attachment_name_encrypted`, `is_edited`, `sequence_index`, `revision_of_id`, `dedup_hash`, `created_at` | FK `conversation_id` → conversations (CASCADE), `contact_id` → contacts (SET NULL), `imported_chat_id` → imported_chats (SET NULL); `dedup_hash` UNIK; (`conversation_id`, `original_timestamp`); (`deleted_status`, `original_timestamp`); (`source_type`, `original_timestamp`); `contact_id`; `imported_chat_id`; `is_favorite`; `captured_timestamp` |
| `app_settings` | `key`, `value`, `updated_at` | PK `key`. Cermin pengaturan portabel (lihat di bawah) |
| `backup_history` | `id`, `operation`, `created_at`, `file_label`, `message_count`, `size_bytes`, `status`, `error_message` | `created_at` |

### Kesesuaian dengan field minimum spesifikasi

| Spesifikasi | Kolom | Catatan |
|---|---|---|
| `id`, `conversation_id`, `message_type`, `source_type`, `original_timestamp`, `captured_timestamp`, `deleted_status`, `is_favorite`, `import_source`, `created_at` | sama persis | |
| `message_body_encrypted` | `message_body_encrypted` | `NULL` bila isi tidak tersedia (`content_available = 0`) |
| `sender_name` | `sender_name_encrypted` | **Sengaja dienkripsi.** Nama kontak termasuk data pribadi. Teks polosnya hanya ada di memori saat ditampilkan |

### Apa yang terlihat jika file database disalin?

Isi pesan, nama pengirim, judul chat, nama lampiran, nama file impor, dan foto profil (`files/avatars`)
terenkripsi. Metadata yang dibutuhkan untuk pengurutan & filter **tidak** terenkripsi: waktu, jenis pesan,
status, favorit, grup/pribadi, dan jumlah pesan per percakapan. File database juga hanya bisa dibaca aplikasi
ini (penyimpanan privat), dan `allowBackup=false` mencegahnya ikut backup Google/ADB.

### Migrasi yang aman

- Skema versi **1** diekspor otomatis ke `app/schemas/` saat build (KSP `room.schemaLocation`). Simpan folder
  ini di git sebagai acuan migrasi.
- **Tidak ada** `fallbackToDestructiveMigration`. Jika suatu saat migrasi tidak ditemukan, aplikasi menolak
  membuka database alih-alih menghapus arsip.
- Sebelum Room membuka database yang versinya lebih lama, `DatabaseSafety.backupBeforeUpgrade` menyalin file
  database (+ `-wal`/`-shm`) ke `files/db-backups/` (3 salinan terakhir disimpan).
- Menambah versi 2: naikkan `version` di `@Database`, tulis `Migration(1, 2)` di `DbMigrations.ALL` (templat ada
  di file tersebut), lalu uji dengan `MigrationTestHelper` dan skema JSON yang diekspor.

## Enkripsi

```
Android Keystore (perangkat keras bila tersedia)
  └─ master key AES-256-GCM  "messagevault_master_v1"  (tidak pernah keluar dari Keystore)
       └─ membungkus DEK acak 256-bit → files/keys/dek_v1.bin (AtomicFile)
            ├─ AES-256-GCM per kolom: [0x01][IV 12 byte][ciphertext + tag 16 byte]
            │     AAD per jenis kolom (mv:message_body, mv:sender_name, mv:conversation_title, …)
            │     → ciphertext tidak bisa dipindah ke kolom lain tanpa gagal didekripsi
            └─ kunci HMAC = HMAC-SHA256(DEK, "messagevault-fingerprint-v1")
                  → dedup_hash, conversation_key, contact_key, file_fingerprint
```

- **Kunci tidak diikat ke autentikasi pengguna.** Ini disengaja: layanan notifikasi harus bisa mengarsipkan
  saat HP terkunci dan aplikasi belum dibuka. Kunci aplikasi (PIN/sidik jari) melindungi **tampilan**,
  sedangkan enkripsi melindungi **data di penyimpanan**.
- **Hapus seluruh arsip** mengosongkan database, menghapus avatar, lalu **menghancurkan master key + DEK**
  dan membuat kunci baru. Salinan sisa (mis. di blok flash) tidak bisa didekripsi lagi.
- Jika kunci Keystore rusak/hilang (mis. setelah reset kunci layar di beberapa HP), aplikasi menampilkan
  layar khusus. Isi lama tidak dapat dibuka, tetapi bisa dipulihkan dari backup `.mvbak`.

## Format backup `.mvbak`

```
"MVBK" | versi (1 byte) | iterasi PBKDF2 (4 byte, big-endian) | salt (16) | IV (12) | AES-256-GCM( gzip(JSON) ) + tag
```

- Kunci = PBKDF2-HMAC-SHA256(password, salt, **310.000** iterasi, 256 bit). Header dipakai sebagai AAD,
  jadi mengubah 1 byte mana pun membuat file ditolak. Password minimal 8 karakter.
- JSON berisi data **terdekripsi** (dibungkus enkripsi password), agar bisa dipulihkan di HP lain yang kunci
  Keystore-nya berbeda. Saat restore, sidik jari dihitung ulang dengan kunci HP tujuan, sehingga restore berulang
  tidak menghasilkan duplikat. Penulisan & pembacaan bersifat *streaming*.
- Isi: percakapan, kontak, riwayat impor, semua pesan (status, favorit, revisi, lampiran), dan `app_settings`.
- **Restore = satu transaksi database.** Jika gagal di tengah jalan, semua perubahan dibatalkan.
  Mode **gabung** melewati duplikat dan tidak mengubah pengaturan. Mode **ganti** mengosongkan arsip lalu
  memulihkan, termasuk pengaturan portabel.

### Pengaturan portabel (`app_settings`)

Sumber utama pengaturan adalah DataStore, karena cepat dan langsung mengalir ke UI. `SettingsTableMirror` menjaga
tabel `app_settings` selalu berisi salinan 9 pengaturan portabel: pengarsipan aktif, WhatsApp, WhatsApp
Business, catat notifikasi tanpa isi, tema, waktu kunci otomatis, lindungi layar, retensi, dan simpan pesan
ditarik saat retensi. Tabel itu ikut diekspor ke backup. Pada restore mode ganti, nilainya divalidasi
(`PortableSettings.decode`) lalu diterapkan **setelah** transaksi berhasil. PIN, status kunci aplikasi,
biometrik, dan status onboarding **tidak pernah** ikut backup.

## Kunci aplikasi

- PIN 4–12 digit disimpan sebagai PBKDF2-HMAC-SHA256 (120.000 iterasi, salt 16 byte). PIN tidak pernah
  disimpan dalam bentuk asli.
- 5 kali salah → jeda 30 detik, lalu berlipat ganda (maks. 16 menit). Status jeda disimpan, sehingga tidak bisa
  diakali dengan menutup aplikasi.
- Sidik jari lewat `BiometricPrompt` (kelas *weak*, dengan tombol *Gunakan PIN*).
- Terkunci otomatis setelah aplikasi berada di latar selama waktu yang dipilih (langsung/30 dtk/1 mnt/5 mnt).
  Ada jeda khusus saat pengguna sedang memilih file (SAF) atau membuka Pengaturan Android.
- **Lindungi layar** (`FLAG_SECURE`, aktif bawaan) memblokir screenshot dan pratinjau di Recent Apps.
- Lupa PIN: satu-satunya jalan adalah menghapus arsip (ketik `RESET`). Tidak ada pintu belakang.

## Pencarian

Isi terenkripsi tidak bisa dicari dengan SQL `LIKE`. Saat pencarian pertama, pesan didekripsi bertahap ke
*cache* di memori (tidak pernah ditulis ke disk). Pencarian berikutnya hanya memuat pesan baru. Cache dihapus
saat aplikasi terkunci. Konsekuensinya, pencarian pertama pada arsip sangat besar butuh beberapa detik.

## Impor *Export Chat*

- Sumber: pemilih file (SAF) atau menu **Bagikan** WhatsApp (`text/plain`, `application/zip`). Untuk ZIP,
  file `.txt` percakapan diambil dari dalam arsip. Batas ukuran: file 300 MB, teks 80 MB.
- Parser mengenali format Android & iPhone, urutan tanggal hari/bulan, bulan/hari, atau tahun-bulan-hari
  (dideteksi otomatis, bisa dipaksa pengguna), jam
  12/24 (termasuk spasi sempit U+202F), pesan multi-baris, pesan sistem, `<Media tidak disertakan>`, lampiran,
  dan penanda pesan diedit.
- Pengguna memilih **namanya sendiri** dari daftar peserta, sehingga pesannya ditandai sebagai pesan keluar.
- Lampiran hanya dicatat namanya dan **tidak diklaim berhasil dipulihkan**.
- Anti-duplikat per pesan. Pesan identik pada menit yang sama dibedakan berdasarkan urutannya. Mengimpor ulang
  file yang sama atau ekspor yang lebih baru dari chat yang sama hanya menambah pesan yang belum ada.

## Background & keandalan

- **Tanpa foreground service.** `NotificationListenerService` diikat (*bind*) dan dihidupkan ulang oleh Android
  sendiri, termasuk setelah restart HP dan setelah proses aplikasi dimatikan sistem.
- Jika terputus, layanan meminta `requestRebind`. `MaintenanceWorker` (WorkManager, tiap ±6 jam) memeriksa izin &
  sambungan, meminta sambung ulang bila perlu, lalu menjalankan kebijakan retensi.
- Retensi menghapus pesan yang lebih tua dari batas, **kecuali** favorit, dan secara bawaan juga kecuali pesan
  berstatus ditarik/dihapus.
- Hemat baterai: tidak ada polling atau wake lock milik aplikasi. Pekerjaan hanya terjadi saat ada notifikasi.
  Avatar kontak diperbarui paling sering tiap 6 jam per kontak.

## Build & tanda tangan di GitHub Actions

- Workflow `Build APK` (`.github/workflows/build-apk.yml`) berjalan saat ada push ke `main` (kecuali perubahan dokumen),
  saat tag `v*` di-push, atau lewat *Run workflow*.
  Urutannya: unit test → siapkan keystore → `assembleRelease` → `apksigner verify` → GitHub Release berisi APK.
- Keystore dibuat otomatis pada build pertama: PKCS12, RSA 4096, berlaku 10.000 hari, terenkripsi dengan
  password dari secret `MV_KEYSTORE_PASSWORD`. Keystore disimpan sebagai lampiran draft release `signing-key`
  (draft hanya terlihat oleh pemilik repo, juga pada repo publik), bukan di-commit ke repositori.
  Password tidak pernah ditulis ke repositori atau log (GitHub menyamarkan nilai secret), dan file keystore
  dihapus dari runner di akhir job.
- `versionCode` = nomor run workflow (selalu naik). `versionName` = file `VERSION`, atau nama tag tanpa `v`.
  Jika versi itu sudah dirilis, akhirannya menjadi `-build.N` sebagai prerelease.
- Job berjalan antre (`concurrency`), sehingga keystore tidak mungkin dibuat dua kali secara bersamaan.

## Target SDK

- `compileSdk`/`targetSdk` = **36 (Android 16)**, `minSdk` = **29 (Android 10)**.
- Android 17 (API 37) sudah rilis stabil. Namun untuk menargetkannya dibutuhkan **AGP 9.1.1+, Gradle 9.x,
  dan Android Studio Panda 3 (2025.3.3 Patch 1)+**. Proyek ini dibuat di lingkungan tanpa Android SDK dan
  internet, sehingga build tidak bisa dijalankan untuk memverifikasi lompatan toolchain sebesar itu. Karena itu
  dipilih toolchain stabil yang kompatibilitasnya bisa dipastikan: AGP 8.13.2 + Gradle 8.14.3 + Kotlin 2.2.20.
- `targetSdk` **tidak membatasi** HP yang bisa memasang aplikasi. APK tetap berjalan di Android 17. Yang
  berbeda hanya perubahan perilaku khusus aplikasi yang menargetkan API 37.
- Untuk naik ke API 37: Android Studio Panda 3+ → **Tools → AGP Upgrade Assistant** (ke 9.1.1+), ubah
  `compileSdk`/`targetSdk` = 37, sesuaikan peringatan build, lalu ulangi seluruh skenario di
  [PENGUJIAN.md](PENGUJIAN.md).

## Batasan yang diketahui

1. Hanya pesan yang **muncul sebagai notifikasi** di HP yang bisa diarsipkan. Chat dibisukan, chat yang sedang
   dibuka, kategori notifikasi yang dimatikan, dan pesan sebelum aplikasi dipasang tidak tertangkap. Untuk
   riwayat lama, gunakan impor *Export Chat*.
2. Isi yang disembunyikan WhatsApp (chat terkunci, "1 pesan baru") tidak bisa dipulihkan dan dicatat
   "tidak tersedia".
3. Pesan keluar tidak tertangkap otomatis. Sesekali balasan lewat notifikasi ikut tercatat. Sisanya lewat
   impor/arsip manual.
4. Deteksi penarikan bergantung pada notifikasi yang **masih tampil** saat pengirim menarik pesan.
5. File media (foto, video, voice note, dokumen) tidak disimpan. Yang tersimpan hanya jenis & keterangannya.
6. Teks placeholder penarikan dikenali untuk bahasa Indonesia, Inggris, Spanyol, Portugis, Jerman, Prancis, dan
   Italia. Dengan
   bahasa WhatsApp lain, pesan tetap terarsip tetapi penarikan mungkin tidak terdeteksi.
7. Pembaruan WhatsApp bisa mengubah bentuk notifikasi. Halaman Diagnostik menampilkan alasan notifikasi
   dilewati sebagai petunjuk penyesuaian.
8. Nama pengirim mengikuti yang tampil di notifikasi (nama kontak di HP atau nomor). Jika nama kontak diubah,
   pengirim baru bisa tercatat terpisah. Percakapan tetap satu berkat `shortcutId`.
9. Tidak ada sinkronisasi cloud. Pemindahan antar-HP dilakukan lewat file `.mvbak` (sengaja, karena tanpa internet).
10. Uji mandiri memakai notifikasi tiruan buatan MessageVault. Bentuknya mendekati notifikasi WhatsApp, tetapi
    tetap perlu dikonfirmasi dengan WhatsApp sungguhan.
