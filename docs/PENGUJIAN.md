# Dokumentasi pengujian

Dokumen ini memisahkan dengan tegas **apa yang sudah benar-benar dijalankan** dan **apa yang belum**.
Sesuai permintaan proyek, tidak ada fitur yang dinyatakan "berhasil di HP" sebelum diuji di perangkat Android sungguhan.

## Ringkasan status

| Lapisan uji | Jumlah | Status saat proyek diserahkan |
|---|---|---|
| Unit test JVM, logika inti + pengaturan backup dengan data simulasi (`app/src/test`) | 46 test | ✅ **Dijalankan: 46/46 lulus**. Dijalankan dengan kompiler Kotlin 2.0.21 + JUnit 4.13.2 tanpa Android SDK. Gradle proyek memakai Kotlin 2.2.20, jadi jalankan ulang dengan `./gradlew testDebugUnitTest`. |
| Pemeriksaan tipe seluruh kode aplikasi (53 file Kotlin di `app/src/main`, termasuk semua layar UI, ditambah instrumented test) | 1 kompilasi | ✅ **0 error, 0 peringatan**, tetapi terhadap **stub** (tiruan) API Android/AndroidX/Compose yang ditulis tangan. Ini membuktikan konsistensi antar-kelas, bukan kecocokan 100% dengan pustaka asli. |
| Validasi SQL Room: setiap `@Query` dijalankan ke SQLite dengan skema identik | 46 query | ✅ **Semua valid**. Kolom hasil cocok dengan kelas tujuan. Pemeriksa juga terbukti menangkap kesalahan yang sengaja disisipkan. |
| Instrumented test: Room + Android Keystore asli (`app/src/androidTest`) | 6 test | ⏳ **Belum dijalankan.** Butuh emulator/HP. |
| Uji mandiri di aplikasi (notifikasi simulasi lewat `NotificationListenerService` sungguhan) | 6 skenario + uji layar mati | ⏳ **Belum dijalankan.** Butuh HP. |
| Uji manual dengan WhatsApp sungguhan | 12 skenario | ⏳ **Belum dijalankan.** Butuh HP + pengirim kedua. |
| Build APK (`assembleRelease`) di GitHub Actions | run #2 | ✅ **Berhasil.** Kompilasi asli (Kotlin 2.2.20, KSP Room, Compose, R8) lolos, `testDebugUnitTest` lolos, dan APK release ditandatangani serta lolos `apksigner verify`. Manifest final: tanpa INTERNET dan tanpa FOREGROUND_SERVICE. APK: Release v1.0.0. |

Langkah berikutnya: **pasang APK v1.0.0 → uji mandiri di HP → uji manual WhatsApp**. Instrumented test bisa dijalankan
kapan saja dengan HP yang tersambung ke PC.
Isi kolom *Hasil* pada lembar uji di bawah.

---

## 1. Unit test JVM (data simulasi)

Jalankan: `./gradlew testDebugUnitTest`. Laporan HTML ada di `app/build/reports/tests/testDebugUnitTest/index.html`.

Notifikasi WhatsApp disimulasikan dengan `SimulatedNotifications.kt`. Bentuknya meniru notifikasi asli:
`MessagingStyle` berisi daftar pesan, judul grup "Grup (3 pesan)", ringkasan grup, notifikasi panggilan,
placeholder "Pesan ini telah dihapus", chat terkunci tanpa isi, dan format lama "Pengirim @ Grup".

| Berkas | Test | Membuktikan |
|---|---|---|
| `NotificationInterpreterTest` | 16 | pesan pribadi & grup tertangkap dengan pengirim/waktu benar; akhiran "(3 pesan)" dibuang; grup dikenali tanpa flag; balasan pengguna ditandai pesan keluar; ringkasan grup, panggilan, dan notifikasi berjalan dilewati; aplikasi lain diabaikan; WhatsApp Business didukung; notifikasi tanpa isi dicatat "tidak tersedia"; placeholder penarikan dipisahkan; notifikasi lama tanpa MessagingStyle tetap ditangkap; sidik jari stabil antar-pembaruan; pesan identik beda waktu tidak dianggap duplikat; media tanpa keterangan tercatat sesuai jenis; sidik jari bisa dihitung ulang dari data tersimpan (backup antar-HP); judul berubah dengan shortcut sama tetap satu percakapan |
| `RevocationDetectorTest` | 6 | penarikan setelah diarsipkan terdeteksi **kuat**; placeholder dipasangkan lewat pengirim walau waktu beda; pesan hilang dari tengah tanpa placeholder hanya **"mungkin"**; pesan tertua yang tergeser batas notifikasi **tidak** dianggap ditarik; placeholder pertama kali tidak berpasangan; pembaruan identik tidak menghasilkan apa pun |
| `WhatsAppExportParserTest` | 10 | format Android Indonesia (multi-baris, media disembunyikan, pesan dihapus, "<Pesan ini diedit>", duplikat); Inggris AS AM/PM dengan spasi sempit U+202F; iPhone `[tanggal, jam:detik]` + lampiran; urutan tanggal ambigu bisa dipaksa; format ISO & Jerman; baris berisi angka tidak dianggap header; pesan sistem bertitik dua tidak dianggap pengirim; file bukan ekspor ditolak dengan pesan jelas; BOM & CRLF; judul dari nama file |
| `MessageClassifierTest` | 5 | jenis media dari emoji/kata kunci; placeholder penarikan dicocokkan utuh; isi tersembunyi & ringkasan; lampiran dari nama file; inisial & akhiran jumlah |
| `BackupCryptoTest` | 5 | enkripsi → dekripsi kembali utuh; password salah ditolak; file yang diubah 1 byte ditolak (tag GCM); file bukan backup ditolak; enkripsi dua kali menghasilkan ciphertext berbeda |
| `PortableSettingsTest` | 4 | pengaturan yang ikut backup utuh bolak-balik; PIN, kunci aplikasi, biometrik, dan onboarding **tidak pernah** ikut; nilai tidak valid/kunci asing diabaikan; semua pilihan di layar Pengaturan diterima |

## 2. Instrumented test (Room + Keystore asli)

Jalankan dengan HP (USB debugging aktif) atau emulator Android 10+:
`./gradlew connectedDebugAndroidTest`. Laporan ada di `app/build/reports/androidTests/connected/`.

| Test | Membuktikan |
|---|---|
| `enkripsiTidakMenyimpanTeksPolos` | isi pesan & nama pengirim di database berupa ciphertext (tidak ada teks polos), dan bisa didekripsi kembali |
| `pesanNotifikasiTersimpanDanTidakDobel` | tangkapan yang sama berkali-kali hanya tersimpan sekali |
| `pesanDitarikTetapTersimpanDenganStatus` | setelah penarikan terdeteksi, pesan **tetap ada** dan berstatus *Ditarik pengirim* |
| `imporUlangFileSamaTidakMenambahDuplikat` | mengimpor file ekspor yang sama dua kali tidak menambah pesan |
| `backupLaluRestoreKeDatabaseBaru` | ekspor `.mvbak` → restore ke database kosong → jumlah & isi pesan sama; pengaturan dicerminkan ke tabel `app_settings` sebelum ekspor; mode gabung tidak mengubah pengaturan |
| `restoreGantiMembawaPengaturanPortabel` | restore mode ganti membaca & menerapkan ke-9 pengaturan portabel. Nilainya berasal dari HP yang sama, jadi aman dijalankan di HP pribadi |

## 3. Uji mandiri di aplikasi (di HP)

**Pengaturan → Diagnostik layanan.** Fitur ini memposting notifikasi bergaya WhatsApp dari MessageVault sendiri
(tag `mv-selftest`). Notifikasi itu lalu ditangkap oleh **`NotificationListenerService` yang sebenarnya**
dan diproses lewat jalur yang sama dengan notifikasi WhatsApp. Hasilnya disimpan sebagai sumber "Simulasi" yang
terpisah dari arsip asli dan bisa dihapus dengan **Hapus data simulasi**.

| Skenario (tombol *Jalankan 6 skenario uji*) | Lulus jika |
|---|---|
| Pesan pribadi | 1 pesan teks tersimpan dengan nama pengirim & waktu benar |
| Grup berisi beberapa pesan | 3 pesan dari pengirim berbeda tersimpan, percakapan dikenali sebagai grup |
| Notifikasi berulang | notifikasi identik dikirim 3× tetap tersimpan 1× |
| Pesan ditarik pengirim | pesan yang sudah tersimpan berstatus *Ditarik pengirim* setelah notifikasi berganti tanda penghapusan |
| Notifikasi tanpa isi | dicatat "isi tidak tersedia" tanpa mengarang isi |
| Pesan foto | "📷 Foto" tercatat sebagai jenis Foto (file media tidak tersedia) |
| *Uji pesan masuk saat layar mati* | notifikasi dijadwalkan WorkManager ±20 detik kemudian. Setelah layar dikunci, *Periksa hasil* menemukannya tersimpan |

Jika ada yang gagal, lihat kartu **Kesehatan layanan pengarsipan** di halaman yang sama. Isinya: izin, status
terhubung, waktu notifikasi/tangkapan terakhir, jumlah notifikasi dilihat/disimpan/duplikat/dilewati,
alasan lewati terakhir, dan error terakhir. Catat angka-angka ini saat melaporkan masalah.

## 4. Lembar uji manual: 12 skenario dengan WhatsApp sungguhan

Persiapan: MessageVault release terpasang, izin Notification Access aktif, baterai *Tidak dibatasi*,
dan ada **orang/HP kedua** (pengirim). Gunakan chat yang **tidak dibisukan**.

| No | Skenario | Langkah | Hasil yang diharapkan | Cakupan otomatis | Hasil |
|---|---|---|---|---|---|
| 1 | Pesan masuk saat aplikasi aktif | Buka MessageVault (tab Pesan). Pengirim mengirim teks. | Dalam beberapa detik muncul di daftar dengan nama, pratinjau, dan waktu yang benar | Unit: `pesanPribadiTunggal_…`; Mandiri: *Pesan pribadi* | ☐ |
| 2 | Pesan masuk saat aplikasi di background | Tekan Home, atau buang MessageVault dari Recent Apps. Pengirim mengirim pesan. Buka MessageVault. | Pesan tersimpan. Layanan berjalan terpisah dari layar aplikasi | Mandiri: *Uji layar mati* (tekan Home, bukan kunci layar) | ☐ |
| 3 | Pesan masuk saat layar mati | Kunci layar. Pengirim mengirim 2–3 pesan. Tunggu 1–5 menit, buka kunci. | Semua pesan tersimpan dengan **waktu asli** (bukan waktu membuka HP) | Mandiri: *Uji pesan masuk saat layar mati* | ☐ |
| 4 | Pengirim menarik pesan setelah diarsipkan | Pengirim mengirim pesan, **jangan buka/geser notifikasinya**. Pastikan tersimpan, lalu pengirim memilih *Hapus untuk semua orang*. | Pesan tetap terbaca di MessageVault, berstatus **Ditarik pengirim**, muncul di Recovery → *Pesan Ditarik* | Unit: `pengirimMenarikPesanSetelahDiarsipkan_…`; Instr.: `pesanDitarikTetapTersimpanDenganStatus`; Mandiri: *Pesan ditarik* | ☐ |
| 5 | Pengguna menghapus pesan di WhatsApp setelah diarsipkan | Setelah pesan tersimpan, hapus pesan itu di WhatsApp (*Hapus untuk saya*). | Pesan **tetap ada** di MessageVault. WhatsApp tidak memberi sinyal apa pun untuk penghapusan lokal, jadi statusnya tidak berubah otomatis. Tandai sendiri lewat *Tandai dihapus*, lalu pesan muncul di Recovery → *Pesan Dihapus* | Instr.: `pesanNotifikasiTersimpanDanTidakDobel` (data tidak hilang) | ☐ |
| 6 | Notifikasi tanpa isi | Kunci sebuah chat di WhatsApp (*Kunci chat*), minta pengirim mengirim ke chat itu. | Tercatat di percakapan "Chat terkunci / tersembunyi" dengan keterangan **isi pesan tidak tersedia**. Tidak ada isi karangan | Unit: `notifikasiTanpaIsi_…`; Mandiri: *Notifikasi tanpa isi* | ☐ |
| 7 | Notifikasi grup berisi beberapa pesan | Di grup, 2–3 anggota mengirim beberapa pesan beruntun saat notifikasi belum dibuka. | Semua pesan tersimpan sekali, dengan pengirim masing-masing, dalam satu percakapan grup | Unit: `grupDenganBeberapaPesan_…`, `grupTerdeteksi…`; Mandiri: *Grup* | ☐ |
| 8 | Impor TXT Export Chat | WhatsApp → chat → ⋮ → Lainnya → **Ekspor chat** → *Tanpa media* → bagikan ke **MessageVault** (atau simpan file lalu MessageVault → Impor). Periksa pratinjau, pilih nama Anda, impor. Ulangi impor file yang sama. | Jumlah pesan sesuai, urutan & multi-baris benar, lampiran bertanda tidak tersedia. Impor ulang = **0 pesan baru** | Unit: 10 test parser; Instr.: `imporUlangFileSamaTidakMenambahDuplikat` | ☐ |
| 9 | Ekspor & impor backup MessageVault | Ganti tema ke Terang, lalu Backup & Restore → Ekspor (password ≥ 8 karakter) → simpan. Ubah tema ke Gelap, hapus seluruh arsip → **Ganti seluruh arsip** dengan file tadi. Coba juga password salah. | Arsip kembali utuh (jumlah sama) dan tema kembali Terang. PIN tidak ikut berubah. Password salah ditolak tanpa merusak arsip | Unit: `BackupCryptoTest` (5), `PortableSettingsTest` (4); Instr.: `backupLaluRestoreKeDatabaseBaru`, `restoreGantiMembawaPengaturanPortabel` | ☐ |
| 10 | Aplikasi dibuka setelah HP restart | Catat jumlah pesan di Dashboard → restart HP → **jangan buka** MessageVault → pengirim mengirim pesan → buka MessageVault. | Jumlah lama utuh + pesan baru tersimpan. Diagnostik: layanan terhubung. Kunci PIN (jika aktif) diminta | — (hanya bisa di perangkat) | ☐ |
| 11 | Izin Notification Access dinonaktifkan | Matikan izin → pengirim mengirim pesan → buka MessageVault → aktifkan lagi → kirim pesan lagi. | Saat nonaktif: Dashboard/Diagnostik menampilkan peringatan izin dan pesan **tidak** tersimpan. Arsip lama tetap ada. Setelah aktif: pesan baru tersimpan lagi | — (hanya bisa di perangkat) | ☐ |
| 12 | Database tidak kehilangan pesan | Setelah semua skenario: catat total pesan → paksa tutup aplikasi → buka lagi → restart HP → buka lagi. Pasang ulang APK versi sama (update) → buka lagi. | Total pesan identik di setiap langkah. Tidak ada pesan dobel | Instr.: `pesanNotifikasiTersimpanDanTidakDobel`; desain: indeks unik `dedup_hash`, tanpa *destructive migration*, salinan DB otomatis sebelum upgrade skema | ☐ |

### Catatan penting untuk skenario 4

WhatsApp hanya memperbarui notifikasi menjadi "Pesan ini telah dihapus" **jika notifikasinya masih tampil**.
Jika notifikasi sudah dibuka atau digeser, tidak ada sinyal penarikan yang bisa dibaca aplikasi mana pun.
Pesannya tetap aman di arsip (prioritas utama), tetapi statusnya tetap *normal*. MessageVault tidak pernah
menandai pesan sebagai ditarik tanpa bukti.

## 5. Pemeriksaan statis yang sudah dilakukan saat pembuatan

- **Tidak ada izin INTERNET** dan tidak ada kode jaringan (`HttpURLConnection`, `Socket`, `URL(...)`, OkHttp/Retrofit tidak dipakai).
- Tidak ada `MANAGE_EXTERNAL_STORAGE`, `READ_SMS`, Accessibility service, atau foreground service.
- Tidak ada `TODO()`, `NotImplementedError`, atau fungsi utama kosong di kode aplikasi.
- Log aplikasi tidak pernah memuat isi pesan. Yang dicatat hanya nama kelas error dan alasan notifikasi dihapus. `Log.d`/`Log.v` juga dibuang di build release (ProGuard).

## Melaporkan hasil

Untuk setiap skenario yang gagal, catat: merek & versi Android HP, versi WhatsApp, langkah yang dilakukan,
hasil yang terlihat, dan isi kartu **Kesehatan layanan pengarsipan** di halaman Diagnostik.
