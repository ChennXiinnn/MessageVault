# Arsitektur MessageVault

## Lapisan aplikasi

```
┌──────────────────────────────── UI (Jetpack Compose + Material 3) ────────────────────────────────┐
│  Beranda · Laporan · Asisten · Cek laporan · Lainnya (menu bawah) · Lembar laporan · Pembaca · Empat│
│  langkah · Ambil pesan lama · Percakapan · Recovery · Impor · Arsip manual · Cadangan · Diagnostik · │
│  Penonton Status · Media · Riwayat aktivitas · Izin aplikasi                                        │
└───────────────▲──────────────────────────────────────────────────────────────▲────────────────────┘
                │ Flow (Room/DataStore)                                         │ aksi pengguna
┌───────────────┴──────────────── data/repo ───────────────────────────────────┴────────────────────┐
│ ArchiveRepository · ChatImportManager · BackupRepository · AvatarStore · SettingsTableMirror ·      │
│ StatusRepository · MediaRepository (SAF) · ActivityRepository                                       │
└──────▲───────────────────────▲───────────────────────────────▲─────────────────────────────────────┘
       │                       │                               │
┌──────┴───────┐  ┌────────────┴─────────────┐  ┌──────────────┴──────────────┐  ┌───────────────────┐
│ data/db      │  │ security                 │  │ data/settings (DataStore)   │  │ core (Kotlin murni)│
│ Room 18 tabel│  │ CryptoManager (Keystore) │  │ AppSettings, Diagnostics,   │  │ Interpreter, Parser│
│ + migrasi    │  │ PIN, AppLockManager      │  │ PortableSettings            │  │ Revocation, Crypto │
└──────────────┘  └──────────────────────────┘  └─────────────────────────────┘  └─────────▲─────────┘
                                                                                           │
┌──────────────────────────────── service ─────────────────────────────────────────────────┴─────────┐
│ WhatsAppNotificationListener → NotificationSnapshotFactory → NotificationInterpreter (core)         │
│   → RevocationDetector (core) → CaptureProcessor → ArchiveRepository                                │
│ ListenerControl · SelfTestRunner · Workers (WorkManager: pemeliharaan, pindai & cadangan media)     │
│ StatusAccessibilityService → StatusScreenParser (core) → StatusRepository   (Story Analytics)       │
│ ReplyRegistry (tombol Balas notifikasi, di memori) · StatusReaderState · AccessibilityControl       │
└─────────────────────────────────────────────────────────────────────────────────────────────────────┘
```

- **`core/`** berisi semua keputusan penting: menafsirkan notifikasi, mendeteksi penarikan, mengurai
  ekspor chat, sidik jari anti-duplikat, dan format backup. Isinya Kotlin murni tanpa Android, sehingga diuji
  unit test JVM dengan data simulasi.
- **`otak/`** (3.0.0) menjalankan model bahasa di proses tersendiri `:otak` (`isolatedProcess`). `OtakClient` memuat dan melepasnya, `OtakService` hidup di proses itu, dan
  `core/otak` memutuskan kapan dipakai, menyusun soalnya, dan memeriksa tulisannya. `MessageVaultApp` tidak menyiapkan apa pun di proses itu.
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
8. (1.2.0) `BdRepository.onMessagesCaptured` menerima ID pesan baru. Bila percakapannya **bukan** grup yang dipilih
   di `bd_groups`, langsung berhenti tanpa mendekripsi apa pun. Bila dipilih, tiap pesan disaring `BdFilter`
   (Kotlin murni), digabung/ditautkan sesuai kasus khusus, lalu disimpan terenkripsi di `bd_items`. Kegagalan
   penyaring dicatat di diagnostik dan tidak pernah menggagalkan pengarsipan.
9. (1.3.0) `BdFilter.classify` menggabungkan tiga hal: aturan panduan (format, unit, status, jam), pendapat `BdBrain`
   (jaringan saraf kecil, bobot int8 di `resources/bd_ai/model.bin`, ciri dari `BdFeatures`/`BdLexicon`), dan `BdLessonBook`
   (koreksi pengguna yang mirip, tabel `bd_lessons`). Yang tertulis jelas (format, BD/RFU + unit) tidak pernah dibuang oleh dua
   yang terakhir. `BdRepository.upgradeEngine` menilai ulang laporan yang belum diputuskan sekali setiap `BdBrain.VERSION` naik.
   Alat melatih & menguji model: `tools/bd-ai/`.
10. (2.0.0) `BdReader` membaca isi laporan ke isian (`BdSheet`): format berlabel dari labelnya, kalimat bebas lewat `BdTagger` (rantai CRF, `isian.bin`).
    `BdStory` merangkai laporan per unit menjadi kejadian BD sampai RFU, `BdRecap` merangkum shift, dan `ChatEngine` menjawab pertanyaan. `BdLearner` melatih
    `BdSkill` (penyesuaian di atas kedua model) dari jawaban pengguna; dijalankan beberapa detik sesudah pembetulan (`AssistantRepository.learnSoon`, sejak 2.4.0) dan oleh `LearningWorker` tiap malam, dan diuji sebelum dipakai. Lihat [ASISTEN.md](ASISTEN.md).
11. (2.1.0) `KnowledgeStore` menyimpan berkas pengetahuan Base Control yang dimasukkan pengguna (gzip, AES-GCM, `files/knowledge/base-control.bin`, field
    `mv:bd_knowledge`). `BdKnowledge` mencocokkan unit, nama, dan lokasi; `BdComponents` melatih saran komponennya di HP dari kasus log di berkas itu dan
    pilihan pengguna. Lihat [PENGETAHUAN.md](PENGETAHUAN.md).
12. (2.2.0) `UnitBookStore` mencatat posisi dan HM unit dari semua pesan grup terpilih (`BdUnitNotes` membaca, `BdUnitBook` mengingat). Isinya turunan dari arsip pesan dan ada di
    `files/assistant/unit.bin` (field `mv:unit-book`); yang belum sempat ditulis dibaca ulang dari arsip saat aplikasi dibuka.
13. (2.2.0) `AssistantChat` menyiapkan fakta dari laporan, menjawab lewat `ChatEngine` (Kotlin murni, `core/chat`), lalu mengerjakan yang diminta. Obrolannya di
    `files/assistant/obrolan.bin` (field `mv:chat`).
14. (2.2.0) `SkillSharing` membuat dan menerima berkas aplikasi yang membawa pelajaran (`core/share`: `ApkPack` menitipkan bekal di *APK Signing Block*, `SkillPack` isinya).
    Catatan penerimaannya di `files/assistant/bekal.bin` (field `mv:pack`). Lihat [BAGIKAN_APLIKASI.md](BAGIKAN_APLIKASI.md).
15. (2.4.0) Obrolan biasa dijawab `ChatBank` (`resources/chat_ai/balasan.txt`, topik dengan contoh kalimat dan balasannya, dicocokkan dengan bobot kata). `ChatEdit` membaca pembetulan laporan,
    `ChatDraft` menyusun pesan dari laporan, dan `ChatTeach` balasan yang diajarkan (`bd_field_lessons`, bagian `CHAT_REPLY`). Nama dan catatan pengguna di `files/assistant/pengguna.bin` (field `mv:chat`).
    Tulisan unit yang diganti pengguna disimpan di daftar awalan unit: "exka=ex", "#904=dt-904", "dt 950=ex-950", dan "dt 950@tanda=ex-950" yang hanya pasti untuk satu pengirim
    (tandanya sidik HMAC, bukan namanya).
16. (2.3.0) `ReportSender` mengirim laporan ke kotak masuk alat Base Control, hanya sesudah disambungkan pengguna. Tidak ada antrean yang disimpan: tiap kali laporan berubah
    (`observeReportsStamp`), `SendPlan` menghitung ulang apa yang belum sampai dari laporannya sendiri dan catatan kirimannya, jadi yang gagal menyusul dengan sendirinya dan kiriman ulang aman.
    `BaseControlClient` satu-satunya kelas yang membuka sambungan. Sambungan dan catatannya di `files/kirim/` (field `mv:send-link`, `mv:send-marks`). Lihat [KIRIM_BASE_CONTROL.md](KIRIM_BASE_CONTROL.md).

## Pemantau pembaca (2.0.0)

`ReaderMonitor` mengumpulkan fakta (izin, sambungan, grup yang dibaca, notifikasi terakhir, pesan yang disembunyikan, penghemat baterai) dan `ReaderHealth`
(Kotlin murni) menerjemahkannya menjadi satu masalah paling mendesak dan satu tombol perbaikan, atau "Membaca otomatis".

- **Isi yang disembunyikan Android 15+.** Untuk listener yang tidak dipercaya sistem, notifikasi yang dikira berisi kode OTP isinya diganti kalimat dari
  sistem. Kalimat itu dikenali dari sumber daya Android HP itu sendiri (bahasa apa pun), dicatat sebagai `REDACTED`, dan tidak disaring seolah-olah teks pesan.
- **Tes baca** (`ReadingProbe`) memposting tiga contoh laporan bergaya WhatsApp dari aplikasi ini sendiri, lalu membandingkan yang sampai di listener.
  Contohnya tidak masuk arsip maupun laporan.
- Dibuktikan di emulator dengan aplikasi pengirim tiruan (`.github/uji-notif`): di Android 15 dengan asisten notifikasi menyala, format operator,
  greasing, dan Base Control tertutup; "DT 901 BD rem blong di km 12" tetap terbaca.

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
| `status_posts` (v2) | `id`, `status_key`, `source_package`, `posted_at`, `posted_precision`, `identity`, `reported_viewers`, `label_encrypted`, `first_captured_at`, `last_captured_at`, `created_at` | `status_key` UNIK (HMAC paket + waktu unggah/sesi); `posted_at`; `last_captured_at` |
| `status_viewers` (v2) | `id`, `status_id`, `viewer_key`, `display_name_encrypted`, `viewed_at`, `viewed_text`, `viewed_precision`, `liked`, `first_captured_at`, `last_captured_at` | FK `status_id` → status_posts (CASCADE); (`status_id`, `viewer_key`) UNIK; `viewer_key`; `viewed_at`. `liked` NULL = tidak diketahui |
| `media_trees` (v2) | `id`, `tree_uri`, `source_package`, `label`, `granted_at`, `last_scan_at`, `last_scan_files`, `last_error` | `tree_uri` UNIK |
| `media_files` (v2) | `id`, `tree_id`, `document_id`, `relative_path`, `display_name`, `mime_type`, `category`, `direction`, `size_bytes`, `last_modified`, `name_date`, `first_seen_at`, `last_seen_at`, `missing`, `matched_message_id`, `match_method`, `backed_up_at`, `backup_size` | FK `tree_id` → media_trees (CASCADE), `matched_message_id` → archived_messages (SET NULL); (`tree_id`, `document_id`) UNIK; (`category`, `last_modified`) |
| `activity_events` (v2) | `id`, `type`, `occurred_at`, `summary_encrypted`, `ref_id` | `occurred_at`; (`type`, `occurred_at`). Dihapus otomatis setelah 90 hari |
| `bd_groups` (v3) | `conversation_id`, `added_at`, `excluded` (v4) | PK & FK `conversation_id` → conversations (CASCADE). Grup yang dipilih untuk Penyaring BD; `excluded` = dilepas pengguna, tidak ikut "Semua grup" |
| `bd_items` (v3) | `id`, `conversation_id`, `message_id`, `root_message_id`, `sender_key`, `message_time`, `shift_date`, `shift`, `verdict`, `user_verdict`, `status`, `job`, `payload_encrypted`, `text_hash`, `source`, `edited`, `keep_revoked`, `merged_into`, `copied_at`, `created_at`, `updated_at` | FK `conversation_id` → conversations (CASCADE), `message_id`/`root_message_id` → archived_messages (SET NULL), `merged_into` → bd_items (SET NULL); indeks waktu, teks, gabungan, shift, salin, pengirim. `verdict` = LAPORAN/CEK/OBROLAN, `user_verdict` = LAPORAN/BUKAN/HAPUS/NULL (selalu menang) |
| `bd_rules` (v3) | `id`, `sender_key`, `shape_hash`, `action`, `state`, `corrections`, `sender_encrypted`, `shape_encrypted`, `example_encrypted`, `created_at`, `updated_at` | (`sender_key`, `shape_hash`, `action`) UNIK; `state` (COUNTING/SUGGESTED/ACTIVE/DISMISSED) |
| `bd_lessons` (v4) | `id`, `text_hash`, `is_report`, `text_encrypted`, `created_at` | `text_hash` UNIK; `created_at`. Pelajaran AI dari koreksi pengguna, paling banyak 300 |
| `bd_field_lessons` (v5) | `id`, `text_hash`, `part`, `value_encrypted`, `text_encrypted`, `created_at` | (`text_hash`, `part`) UNIK; `created_at`. Isian yang dibetulkan pengguna; `part` berawalan `BK_` = pilihan untuk pengetahuan Base Control (2.1.0) |
| `bd_daily` (v5) | `day`, `read_count`, `reports`, `checked`, `right_count` | PK `day`. Hanya angka, tanpa isi pesan |
| `bd_trainings` (v5) | `id`, `created_at`, `accepted`, `active`, `own`…`fields_after`, `note`, `skill_encrypted` | `created_at`; `active`. Rapor tiap kali belajar dan kemampuan yang sedang dipakai |

Versi 2 juga menambah kolom `archived_messages.is_view_once` (default 0): media sekali lihat yang hanya dicatat
penerimaannya. Versi 3 (1.2.0) hanya menambah tabel Penyaring BD; isi `bd_items` (teks, pengirim, grup, unit, jam,
alasan, tanda) ada di `payload_encrypted` (JSON, AES-GCM, field `mv:bd_payload`), kolom polosnya hanya waktu, kategori,
dan HMAC. Rinciannya di [PENYARING_BD.md](PENYARING_BD.md). Indeks media (nama file & lokasi) **tidak** dienkripsi karena berasal dari folder yang memang bisa dibuka
aplikasi lain; nama penonton, label Status, dan ringkasan aktivitas dienkripsi.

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

- Skema diekspor otomatis ke `app/schemas/` saat build (KSP `room.schemaLocation`). `1.json` disimpan di git
  sebagai acuan migrasi.
- **Tidak ada** `fallbackToDestructiveMigration`. Jika suatu saat migrasi tidak ditemukan, aplikasi menolak
  membuka database alih-alih menghapus arsip.
- Sebelum Room membuka database yang versinya lebih lama, `DatabaseSafety.backupBeforeUpgrade` menyalin file
  database (+ `-wal`/`-shm`) ke `files/db-backups/` (3 salinan terakhir disimpan).
- Versi 2 (1.1.0) memakai `AutoMigration(from = 1, to = 2)`: Room membandingkan `1.json` dengan entity terbaru dan
  membuat SQL migrasinya (kolom baru ber-default + tabel baru, tanpa menyentuh data lama). Diuji
  `AnalyticsInstrumentedTest.migrasi1Ke2MempertahankanPesan` dengan `MigrationTestHelper` di emulator.
- Versi 3 (1.2.0) memakai `AutoMigration(from = 2, to = 3)` (tiga tabel baru, data lama tidak disentuh). Diuji
  `BdInstrumentedTest.migrasi2Ke5MempertahankanArsipDanPengaturan`: database v2 berisi pesan terenkripsi, status
  ditarik, favorit, pengaturan, dan Status dimigrasikan, divalidasi `MigrationTestHelper`, lalu dibuka lewat Room dan
  didekripsi ulang. Kunci aplikasi (PIN/biometrik) disimpan di DataStore, bukan di database.
- Versi 4 (1.3.0) memakai `AutoMigration(from = 3, to = 4)` (satu kolom ber-default dan satu tabel baru). Diuji
  `BdInstrumentedTest.migrasi3Ke5MempertahankanLaporanDanPilihanGrup`: grup terpilih dan laporan 1.2.0 yang terenkripsi tetap terbaca.
- Versi 5 (2.0.0) memakai `AutoMigration(from = 4, to = 5)` (tiga tabel baru untuk asisten: `bd_field_lessons`, `bd_trainings`, `bd_daily`; kolom baru
  ber-default). Data 1.3.0 tidak disentuh.
- Versi berikutnya: naikkan `version`, tambahkan AutoMigration (perubahan aditif) atau `Migration` manual di
  `DbMigrations.ALL` (templat ada di file tersebut), lalu uji dengan `MigrationTestHelper`.

Dari halaman, yang harus tersimpan dijalankan di `AppContainer.saveScope`, bukan `viewModelScope`: jawaban yang diketuk sesaat sebelum tombol Kembali tetap tersimpan.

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
- Isi: percakapan, kontak, riwayat impor, semua pesan (status, favorit, revisi, lampiran), Status, `app_settings`, dan sejak 2.1.0 grup yang dibaca,
  pelajaran asisten, serta ketepatan hariannya. Versi yang lebih lama melewati bagian yang tidak dikenalnya. Setelah dipulihkan, asisten dilatih ulang dari
  pelajarannya; kemampuan (bobot) dan berkas pengetahuan tidak ikut.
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

## Story Analytics (pembaca layar Status)

- `StatusAccessibilityService` hanya menerima event `com.whatsapp`/`com.whatsapp.w4b`, tanpa izin gesture.
  Event di-*debounce* 350 ms di thread latar. Pemeriksaan murah `findAccessibilityNodeInfosByText("Dilihat oleh" …)`
  dilakukan dulu; pohon layar baru dibaca utuh bila judulnya ada (atau sesi daftar penonton masih berjalan).
- `StatusScreenParser` (core, diuji JVM) memilih judul "Dilihat oleh N", mengumpulkan baris yang berisi satu teks
  waktu + satu nama, membaca tanda hati, posisi foto, dan waktu unggah di dekat "Status saya". Waktu diurai
  `TimeExpressionParser` (Hari ini/Kemarin/jam/tanggal/"x menit lalu", ID/EN + beberapa bahasa).
- Identitas Status = waktu unggah (toleransi 1 menit untuk jam tertulis, 2 menit untuk "x menit lalu"); bila tidak
  terbaca, per sesi baca. Penonton dikunci dengan HMAC (paket + nama ternormalisasi). Bacaan berikutnya hanya
  memperbaiki: jam tertulis menggantikan perkiraan, tanda suka yang pernah terlihat tidak dihapus.
- Foto penonton (Android 11+, opsional): `takeScreenshot` hanya bila susunan layar identik sebelum & sesudah
  tangkapan (tidak sedang bergulir), dipotong per foto, foto bawaan abu-abu ditolak, disimpan terenkripsi.
- Mode kalibrasi merekam struktur layar dengan teks pribadi disamarkan (`CalibrationDump`).

## Media Manager (SAF)

- Folder dipilih pengguna lewat `ACTION_OPEN_DOCUMENT_TREE` dengan lokasi awal
  `primary:Android/media/<paket>/WhatsApp[ Business]/Media`; izin dibuat permanen (`takePersistableUriPermission`).
- Pemindaian menelusuri folder lewat `DocumentsContract` (maks. kedalaman 6, folder berawalan titik dilewati),
  membandingkan dengan indeks (ukuran & waktu ubah), menandai file yang hilang hanya bila penelusuran selesai.
  Berjalan di WorkManager dengan batas waktu dan bisa dilanjutkan.
- `SenderMatcher` (core) mengaitkan file dengan notifikasi media hanya bila keduanya saling satu-satunya kandidat.
- Cadangan menyalin file ke `MessageVault Media/<aplikasi> - <jenis>/` di folder tujuan pilihan pengguna, melewati
  file bernama & berukuran sama, dan menghapus salinan setengah jadi bila gagal.
- Gambar & bingkai video dimuat Coil 3 (tanpa modul jaringan, tanpa cache disk).

## Build & tanda tangan di GitHub Actions

- Workflow `Build APK` (`.github/workflows/build-apk.yml`) berjalan saat ada push ke `main` (kecuali perubahan dokumen),
  saat tag `v*` di-push, atau lewat *Run workflow*.
  Urutannya: unit test → siapkan keystore → ambil mesin otak → `assembleRelease` → `apksigner verify` → GitHub Release berisi APK, beserta berkas otak yang `halaman`-nya rilis itu (yang lain harus sudah terbit).
  Modelnya tidak ada di APK; rinciannya di [OTAK_ASISTEN.md](OTAK_ASISTEN.md#cara-dibuatnya).
- Keystore dibuat otomatis pada build pertama: PKCS12, RSA 4096, berlaku 10.000 hari, terenkripsi dengan
  password dari secret `MV_KEYSTORE_PASSWORD`. Keystore disimpan sebagai lampiran draft release `signing-key`
  (draft hanya terlihat oleh pemilik repo, juga pada repo publik), bukan di-commit ke repositori.
  Password tidak pernah ditulis ke repositori atau log (GitHub menyamarkan nilai secret), dan file keystore
  dihapus dari runner di akhir job.
- `versionCode` = nomor run workflow (selalu naik). `versionName` = file `VERSION`, atau nama tag tanpa `v`.
  Jika versi itu sudah dirilis, akhirannya menjadi `-build.N` sebagai prerelease.
- Job berjalan antre (`concurrency`), sehingga keystore tidak mungkin dibuat dua kali secara bersamaan.
- Workflow `Periksa kode` (`check.yml`) berjalan untuk branch selain `main`: kompilasi + unit test, lalu uji
  instrumentasi di emulator Android API 34 (KVM). Log lengkap disimpan di draft release `ci-log`.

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
5. Arsip pesan tidak menyimpan file media; Media Manager membaca file yang sudah tersimpan WhatsApp di folder yang
   Anda izinkan. Media sekali lihat tidak pernah tersedia, hanya bukti penerimaannya.
6. Teks placeholder penarikan dikenali untuk bahasa Indonesia, Inggris, Spanyol, Portugis, Jerman, Prancis, dan
   Italia. Dengan
   bahasa WhatsApp lain, pesan tetap terarsip tetapi penarikan mungkin tidak terdeteksi.
7. Pembaruan WhatsApp bisa mengubah bentuk notifikasi. Halaman Diagnostik menampilkan alasan notifikasi
   dilewati sebagai petunjuk penyesuaian.
8. Nama pengirim mengikuti yang tampil di notifikasi (nama kontak di HP atau nomor). Jika nama kontak diubah,
   pengirim baru bisa tercatat terpisah. Percakapan tetap satu berkat `shortcutId`.
9. Tidak ada sinkronisasi cloud. Pemindahan antar-HP dilakukan lewat file `.mvbak`. Internet hanya dipakai untuk mengirim laporan ke alat Base Control ([KIRIM_BASE_CONTROL.md](KIRIM_BASE_CONTROL.md)).
10. Uji mandiri memakai notifikasi tiruan buatan MessageVault. Bentuknya mendekati notifikasi WhatsApp, tetapi
    tetap perlu dikonfirmasi dengan WhatsApp sungguhan.
11. Story Analytics bergantung pada susunan layar "Dilihat oleh" WhatsApp yang tidak didokumentasikan. Pembaca dibuat
    dari pola umum dan belum dicocokkan dengan WhatsApp sungguhan; gunakan mode kalibrasi bila penonton tidak tercatat.
12. Jumlah pemutaran ulang Status, info kontak penonton selain nama/foto, dan isi media sekali lihat tidak tersedia.
13. Android 17 dengan *Advanced Protection* aktif memblokir Aksesibilitas untuk aplikasi yang bukan alat bantu disabilitas,
    dan sejak Android 14 tampilan yang ditandai `accessibilityDataSensitive` tidak terbaca oleh layanan seperti ini.
    Dalam kedua kasus Story Analytics tidak bisa membaca daftar penonton.
