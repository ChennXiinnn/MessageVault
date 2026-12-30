# Dokumentasi pengujian

Dokumen ini memisahkan dengan tegas **apa yang sudah benar-benar dijalankan** dan **apa yang belum**.
Sesuai permintaan proyek, tidak ada fitur yang dinyatakan "berhasil di HP" sebelum diuji di perangkat Android sungguhan.

## Ringkasan status

| Lapisan uji | Jumlah | Status (versi 3.5.0) |
|---|---|---|
| Unit test JVM, logika inti + pengaturan backup dengan data simulasi (`app/src/test`) | 467 test, termasuk **26 contoh uji bagian 9.10**, 428 soal ujian AI, 229 kalimat obrolan, BD 2x dan BD di atas 2 jam, isi sheet di menu Laporan (saringannya dibandingkan dengan hasil kode websitenya), Pantauan (chat asli, pendingan, Temuan awal, kaitan laporan dengan barisnya, pembagian per tanggal, RFU dengan pesannya, UPDATE UNIT, jawaban website lama dan baru), 977 contoh salah ketik yang hasilnya disamakan dengan alat di kantor, singkatan driver seperti "BB POS 8 NO 12", ban yang dilaporkan untuk unit track, dan yang dipelajari dari sheet, otak asisten (berkas bagiannya, kapan dipakai, faktanya, dan kalimat yang dibuang), unit yang salah ketik, balasan "Ready per jam sekarang", ribuan gabungan pesan satu kalimat (cara menulis jam, jam mulai dan selesai, kabar tambahan), belajar di HP, cerita unit, obrolan dengan asisten, posisi dan HM unit, bekal yang dititipkan di berkas aplikasi, pengetahuan Base Control, keadaan pembaca, dan kabar laporan baru | ✅ **Lulus di GitHub Actions** (`./gradlew testDebugUnitTest`, Kotlin 2.2.20) dan lokal. |
| Kompilasi asli seluruh aplikasi + APK uji (`assembleDebug`, `assembleDebugAndroidTest`) | 1 build | ✅ **Lulus** di workflow *Periksa kode*. |
| Validasi SQL Room: setiap `@Query` dijalankan ke SQLite dengan skema identik | 193 query | ✅ **Semua valid**, kolom hasil cocok dengan kelas tujuan. |
| Instrumented test di **emulator Android 14 (API 34)**: Room + Keystore asli, migrasi 1→2 sampai 4→5, penyaring dan asisten, Story Analytics, pembaca pohon Aksesibilitas, media, dan uji UI semua layar baru dalam tema gelap dan terang, termasuk **Tes baca** dan notifikasi grup dari aplikasi pengirim tiruan, pengetahuan Base Control, cadangan pelajaran asisten, grup yang dipilih sebelum notifikasinya masuk, kabar laporan baru, unit yang salah ketik, posisi dan HM unit, bekal yang ikut saat aplikasi dibagikan, kiriman ke server Base Control tiruan, isi sheet di menu Laporan (tab, saringan, baris baru, tanggal baru, sinyal putus), Pantauan dengan website lama dan baru (per tanggal, RFU dengan pesannya, UPDATE UNIT, Putuskan, Semua, pencarian, menyalin, chat asli, **Buka grup** yang membuka chat grupnya di aplikasi chat tiruan, Temuan awal sampai diputuskan, ringkasan ganti shift, pengaturannya), Cek laporan yang hanya berisi yang belum beres, serta memasang dan membagikan berkas otak | 75 test | ✅ **75 dari 75 lulus** di workflow *Periksa kode*. |
| **Uji pembaruan APK rilis** (`.github/scripts/uji_rilis.py`): v1.3.0 berisi data contoh, rilis sebelumnya, lalu rilis baru dipasang di atasnya, semuanya diperiksa lewat layar. Langkahnya ada di bagian 3 | Android 14, 15, dan 16 | ✅ **Calon rilis 3.5.0: 120 dari 120 (Android 14), 122 dari 122 (Android 15), 122 dari 122 (Android 16)**, dipasang di atas 1.3.0 lalu 3.4.1. Data, laporan, dan pengaturan 1.3.0 tetap ada. Dengan layar mati, laporan grup dikabarkan sekitar **0,25 detik** sesudah notifikasi grupnya (jam emulator) dan sampai di server tiruan sekitar **1 detik** sesudahnya, juga dalam mode Doze. Di Android 15 formulir berisi banyak angka disembunyikan Android dan aplikasinya mengatakannya; untuk menguji pembacaannya, isinya diizinkan dulu lewat adb. Kecepatan di HP dan WhatsApp sungguhan ⏳ belum diukur. Rilis sebelumnya: 3.4.1, 3.4.0, 3.3.0, dan 3.2.0 lulus 120, 122, dan 122 (semua); 3.1.0 lulus 127, 129, dan 122 dari 123; 3.0.0 lulus 126 dan 128, dan 125 dari 127 di Android 15; 2.4.0 ke bawah lulus semua atau kecuali geseran saringan yang kadang meleset. |
| **Laporan dan Pantauan dengan APK rilis** (`--sambungan`, `uji-sambung.yml`): websitenya diperbarui lebih dulu dan rilis sebelumnya tetap membaca hasilnya, lalu HP yang sudah tersambung diperbarui ke 3.5.0 tanpa dibuka; isi sheetnya tampil tanpa masuk lagi, disaring, dan berubah sendiri; Cek laporan menyembunyikan yang sudah ada di sheet dan menyebut barisnya; Pantauan dibagi per tanggal, satu baris disalin dan ditempel lagi, pesan Ready dibuka di arsip HP dan **Buka grup** membuka chat grupnya, daftar BD UPDATE UNIT disalin, satu pesan yang belum pasti dijawab, satu temuan disimpan sebagai Temuan awal dan satu dikonfirmasi BD, satu unit dicari di sheet dan chat sekaligus, asisten menjawab mana yang pendingan, dan tabnya diatur dari HP | Android 14 dan 16 | ✅ **47 dari 47**, dua-duanya, untuk 3.5.0 (di atas 3.4.1); 39 dari 39 untuk 3.4.1 dan 3.4.0. Baris yang ditulis di sheet tiruan tampil 4 detik kemudian. Baris salinannya 21 sel dengan kolom rumus kosong. Isi sheetnya karangan; mesin pencocoknya di website diuji terpisah dengan sheet yang sebenarnya. |
| **Otak asisten dari berkasnya** (`--otak`, `uji-otak.yml`): dipasang lewat pemilih berkas Android, satu bagian sengaja terpotong, dipakai mengobrol, dibagikan lagi ke folder, dan dimuat ulang | Android 14 dan 16 (emulator), Android 14 di prosesor ARM | ✅ **Android 14: 26 dari 26, Android 16: 23 dari 23, Android 14 di prosesor ARM: 26 dari 26.** Otak penuh menulis 2 sampai 3 kata per detik di emulator dan 5 kata per detik di server ARM; di HP sungguhan ⏳ belum diukur. Di ARM itu Android-nya tidak menyediakan berkas perantara, jadi membagikannya lewat jalan cadangan ikut teruji. |
| **Percobaan isi yang disembunyikan Android 15** (`.github/uji-notif`) | 3 versi Android | ✅ Di Android 15 dengan asisten notifikasi menyala, laporan format operator, greasing, dan Base Control tertutup; ketikan pendek tetap terbaca. Di Android 14 dan emulator Android 16 tidak ada yang tertutup. Belum dipastikan di HP Samsung sungguhan; *Tes baca* di aplikasi menunjukkannya. |
| Uji mandiri di aplikasi (notifikasi simulasi lewat `NotificationListenerService` sungguhan) | 7 skenario + uji layar mati | ✅ **7 dari 7** di emulator Android 14, 15, dan 16. Uji layar mati di HP ⏳ belum dijalankan. |
| Uji manual dengan WhatsApp sungguhan: arsip pesan | 12 skenario | ⏳ **Belum dijalankan.** Butuh HP + pengirim kedua. |
| Uji manual laporan & asisten dengan grup WhatsApp sungguhan | 22 skenario (bagian 6, B1–B22) | ⏳ **Belum dijalankan.** Butuh HP + grup laporan. |
| Uji manual dengan WhatsApp sungguhan: Story Analytics & Media Manager | 14 skenario | ⏳ **Belum dijalankan.** Butuh HP + penonton Status + pengirim media. |
| Build APK release (`assembleRelease`, R8, tanda tangan) | 1 build per rilis | ✅ Lihat halaman Releases (v1.0.0 sampai v3.4.1). Berkas 3.4.0 yang terbit diunduh lagi: tanda tangan dan tujuh izinnya benar, dan ujinya diulang dengan berkas itu (120, 122, dan 122 di atas 1.3.0 dan 3.3.0; sambungan dan Pantauan 39 dari 39 di Android 14 dan 16). Berkas otaknya masih yang terbit bersama 3.2.0 (versionCode 61), yang sidik 12 berkasnya sudah diperiksa. Diuji ulang dengan berkas otak dari halaman rilisnya: sambungan dan Cek sheet 24 dari 24 di Android 14 dan 16, otak 26 dari 26 di Android 14 dan 23 dari 23 di Android 16. |

Emulator membuktikan bahwa database, enkripsi, migrasi dari 1.0.0, dan semua layar berjalan di Android
sungguhan. Emulator **tidak** membuktikan bahwa pembaca layar mengenali tampilan WhatsApp yang asli, karena
WhatsApp tidak ada di emulator CI. Itu hanya bisa dipastikan lewat skenario 13–26 di HP Anda.

Isi kolom *Hasil* pada lembar uji di bawah.

---

## 1. Unit test JVM (data simulasi)

Jalankan: `./gradlew testDebugUnitTest`. Laporan HTML ada di `app/build/reports/tests/testDebugUnitTest/index.html`.

Notifikasi WhatsApp disimulasikan dengan `SimulatedNotifications.kt`. Bentuknya meniru notifikasi asli:
`MessagingStyle` berisi daftar pesan, judul grup "Grup (3 pesan)", ringkasan grup, notifikasi panggilan,
placeholder "Pesan ini telah dihapus", chat terkunci tanpa isi, dan format lama "Pengirim @ Grup".

| Berkas | Test | Membuktikan |
|---|---|---|
| `NotificationInterpreterTest` | 19 | pesan pribadi & grup tertangkap dengan pengirim/waktu benar; akhiran "(3 pesan)" dibuang; grup dikenali tanpa flag; balasan pengguna ditandai pesan keluar; ringkasan grup, panggilan, dan notifikasi berjalan dilewati; aplikasi lain diabaikan; WhatsApp Business didukung; notifikasi tanpa isi dicatat "tidak tersedia"; placeholder penarikan dipisahkan; notifikasi lama tanpa MessagingStyle tetap ditangkap; sidik jari stabil antar-pembaruan; pesan identik beda waktu tidak dianggap duplikat; media tanpa keterangan tercatat sesuai jenis; sidik jari bisa dihitung ulang dari data tersimpan (backup antar-HP); judul berubah dengan shortcut sama tetap satu percakapan |
| `RevocationDetectorTest` | 6 | penarikan setelah diarsipkan terdeteksi **kuat**; placeholder dipasangkan lewat pengirim walau waktu beda; pesan hilang dari tengah tanpa placeholder hanya **"mungkin"**; pesan tertua yang tergeser batas notifikasi **tidak** dianggap ditarik; placeholder pertama kali tidak berpasangan; pembaruan identik tidak menghasilkan apa pun |
| `WhatsAppExportParserTest` | 11 | format Android Indonesia (multi-baris, media disembunyikan, pesan dihapus, "<Pesan ini diedit>", duplikat); Inggris AS AM/PM dengan spasi sempit U+202F; iPhone `[tanggal, jam:detik]` + lampiran; urutan tanggal ambigu bisa dipaksa; format ISO & Jerman; baris berisi angka tidak dianggap header; pesan sistem bertitik dua tidak dianggap pengirim; file bukan ekspor ditolak dengan pesan jelas; BOM & CRLF; judul dari nama file |
| `WhatsAppCopyParserTest` | 4 | pesan yang disalin dari WhatsApp dipisah per pesan; jam dan nama di depannya bukan isi laporan; teks biasa tetap utuh |
| `MessageClassifierTest` | 5 | jenis media dari emoji/kata kunci; placeholder penarikan dicocokkan utuh; isi tersembunyi & ringkasan; lampiran dari nama file; inisial & akhiran jumlah |
| `BackupCryptoTest` | 5 | enkripsi → dekripsi kembali utuh; password salah ditolak; file yang diubah 1 byte ditolak (tag GCM); file bukan backup ditolak; enkripsi dua kali menghasilkan ciphertext berbeda |
| `PortableSettingsTest` | 4 | pengaturan yang ikut backup utuh bolak-balik (termasuk 3 pengaturan baru); PIN, kunci aplikasi, biometrik, onboarding, dan folder cadangan **tidak pernah** ikut; nilai tidak valid/kunci asing diabaikan; semua pilihan di layar Pengaturan diterima |
| `TimeExpressionParserTest` | 6 | "Hari ini 10.23", "Hari ini, 10.23", "hari ini pukul 10.23", "Kemarin, pukul 22.10"; "Today, 10:05 AM" (termasuk spasi sempit U+202F), "Yesterday at 11:10 PM", 12 AM/PM; jam saja (masa depan → kemarin); "Baru saja", "5 menit yang lalu", "2 hours ago"; tanggal lengkap; teks bukan waktu ditolak |
| `StatusScreenParserTest` | 9 | daftar penonton lengkap (judul "Dilihat oleh N", nama, waktu, foto, tanda hati); tanpa tanda suka → tidak diketahui; versi Inggris; daftar chat **bukan** daftar penonton; sesi lanjutan hanya membaca jendela yang sama; jumlah di node terpisah; deskripsi gabungan sebagai cadangan; daftar "Status saya" + jumlah dilihat; rekaman kalibrasi menyamarkan nama |
| `StatusIdentityTest` | 4 | toleransi waktu unggah (jam tertulis vs relatif); kunci penonton dari nama ternormalisasi & per aplikasi; identitas per menit/sesi; nomor telepon dikenali |
| `MediaPathClassifierTest`, `SenderMatcherTest`, `StatsAndViewOnceTest` | 9 | jenis & arah dari folder/nama/MIME, folder tersembunyi dilewati, tanggal dari nama `IMG-YYYYMMDD-WA`; pengirim hanya dicocokkan bila saling satu-satunya; file terkirim & sekali lihat tidak pernah dicocokkan; histogram jam, kumulatif sejak unggah, median; label sekali lihat dikenali utuh tanpa salah tangkap kalimat biasa |
| `BdMoveTest` | 7 | menuju workshop belum BD, tiba dan ditarik berarti BD, ready dari operator langsung laporan; rekap, rencana, dan mekanik yang bergerak tetap disaring; kabar pendek hanya berarti bila unitnya sedang BD |
| `BdFilterTest`, `BdReaderTest`, `BdStoryTest` | 69 | 26 contoh panduan; info operasional disaring; isian dibaca dari kalimat bebas, format aplikasi, dan laporan yang disalin dari grup lain; START dan FINISH di satu baris; cerita unit dan rekap shift |
| `ChatSmartTest` | 13 | balasan sesuai topik pesannya (229 kalimat yang tidak ada di pengetahuannya), tidak pernah yakin tetapi salah, pertanyaan laporan tidak diambil; laporan dibetulkan lewat obrolan, dan pertanyaan tidak pernah mengubah laporan; pesan disusun dari laporan; balasan yang diajarkan; nama dan catatan pengguna |
| `ChatDailyTest` | 5 | BD 2x dihitung per tanggal shift, BD di atas atau di bawah batas jam, total jam, unit yang lebih sering, RFU tanpa BD, laporan di antara dua jam, dan bentuk yang tinggal dikirim; laporan yang menyebut angka serupa tidak tertukar |
| `ChatEngineTest`, `ChatUnitsTest` | 22 | obrolan biasa, pertanyaan lanjutan tanpa menyebut unitnya lagi, pertanyaan per jenis unit, semua laporan yang tersimpan, posisi dan HM, mengajari, menempel pesan, menghapus sesudah ditanya, dan yang tidak diketahui dikatakan tidak tahu |
| `BdUnitNotesTest` | 14 | posisi dan HM dari pesan yang bukan laporan; yang diminta atau ditanyakan tidak dicatat; HM yang turun, melonjak, atau kehilangan titiknya; catatannya tidak ganda |
| `OtakTest` | 21 | model bahasa ditemukan di dalam APK; soal memakai aplikasinya dan aturan kerja dijawab dengan yang pasti; pertanyaan tentang laporan, perintah, keadaan darurat, dan pesan yang mengkhawatirkan tidak pernah diserahkan ke model; permintaan menulis tidak tersimpan sebagai pelajaran; lanjutan singkat tetap tentang yang tadi; catatan yang sudah diperiksa didahulukan; dan kalimat model yang menyebut unit, jam, atau angka yang tidak ada dibuang |
| `SharingTest` | 6 | bekal yang dititipkan di berkas APK: isi dan tanda tangannya tidak berubah, dibagikan lagi tidak menumpuk, terkunci kata sandi, dan bekal yang rusak ditolak |
| `BdAiTest`, `BdLearnerTest` | 24 | ujian AI (428 soal), belajar di HP dengan ujian sebelum dipakai |
| `BdUnitSenseTest` | 22 | unit yang salah ketik, hanya nomor, atau nomornya tertukar: kapan langsung dibaca, kapan ditanyakan, apa yang diingat dari unit yang diganti dan untuk siapa, kapan ingatannya dilupakan, dan bagaimana teks salinannya; kata biasa yang mirip tidak dibaca sebagai unit |
| `BdKnowledgeTest` | 9 | nama, unit, lokasi, dan saran komponen dari berkas pengetahuan fiktif; ejaan ketentuan tidak pernah berubah |
| `ReaderHealthTest` | 8 | penyebab laporan tidak masuk ditulis menurut urutannya; di grup ramai, laporan yang disembunyikan Android tetap dilaporkan walaupun obrolannya terbaca; ingatan "Semua, bukan Sorotan"; grup yang menunggu notifikasi pertamanya |
| `SendTest`, `BaseControlClientTest`, `NetworkGuardTest` | 32 | alamat server yang salah tulis; bentuk kiriman; laporan yang sama tidak terkirim dua kali; pembetulan dan pembatalan; berhenti sesudah ditolak; sambungan HTTP sungguhan ke server tiruan; pengalihan tidak diikuti; hanya satu berkas yang boleh membuka internet |
| `SheetDayTest` | 15 | menu Laporan: kolom, urutan, dan isi barisnya persis seperti jawaban websitenya; BD DATE lama yang bertanggal baru ikut; TOTAL BD yang masih berjalan; hasil saringan, daftar pilihannya, dan pencarian sama dengan yang dihitung kode website; pilihan yang tersimpan; yang berubah ditandai |
| `SheetTest`, `ChatSheetTest` | 33 | temuan Cek sheet dan baris salinannya, bahan belajar dari sheet, pertanyaan tentang sheet (satu jawaban menghubungkan chat, laporan, dan barisnya; pendingan semalam; Temuan awal), dan perintah membuka menu yang benar |
| `PantauanTest` | 17 | Pantauan sejak website 30 Desember: temuan per tanggal, RFU dengan pesan aslinya (juga yang hanya ada di arsip HP), isi UPDATE UNIT dan yang akan keliru, pesan yang belum pasti, laporan satu tanggal, pencarian, dan Cek laporan yang dibagi menurut keadaannya di sheet; jawaban website sebelumnya tetap terbaca |
| `BdSpellingTest` | 8 | istilah salah ketik dibetulkan sama persis dengan mesin websitenya (977 contoh), singkatan "BB pos 8" = ban bocor, dan ban di unit yang memakai track ditanyakan |
| `WatchTest` | 14 | Pantauan: jawaban website baru dan lama sama-sama terbaca, chat asli tiap temuan, pendingan yang digabung dan bisa dipisah, Temuan awal, laporan di HP yang tahu barisnya, keputusan yang bisa diurungkan, kalimat ringkasan ganti shift dan pengingat |
| `BdAlertTest`, `ReaderSummaryTest` | 9 | kalimat kabar laporan baru, dan tanpa isi bila kunci aplikasi menyala; ringkasan pembaca tidak memuat isi pesan, nama, atau unit |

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
| `restoreGantiMembawaPengaturanPortabel` | restore mode ganti membaca & menerapkan pengaturan portabel. Nilainya berasal dari HP yang sama, jadi aman dijalankan di HP pribadi |
| `migrasi1Ke2MempertahankanPesan` | database versi 1 (MessageVault 1.0.0) berisi pesan dimigrasikan ke versi 2: pesan tetap ada, `is_view_once` = 0, tabel baru kosong; skema hasil divalidasi `MigrationTestHelper` |
| `penontonStatusTercatatTanpaAngkaKarangan` | dua bacaan daftar penonton tergabung ke Status yang sama; jam tertulis menggantikan perkiraan; tanda suka yang pernah terlihat tidak hilang; suka yang tidak diketahui tetap *null*; jumlah dari judul & riwayat aktivitas tercatat |
| `statusTanpaWaktuUnggahTidakDigabung` | tanpa waktu unggah, sesi baca berbeda = Status berbeda (tidak ditebak) |
| `mediaSekaliLihatHanyaBuktiPenerimaan` | notifikasi "📷 Foto sekali lihat" disimpan sebagai foto **tanpa isi** dengan tanda sekali lihat |
| `kueriMediaMenandaiFileHilangDanCadangan` | file yang tidak terlihat lagi ditandai hilang; antrean cadangan per jenis benar |
| `PembacaLayarInstrumentedTest.pohonViewSungguhanDikenaliSebagaiDaftarPenonton` | tampilan Android sungguhan bergaya daftar "Dilihat oleh 3" dibaca lewat UiAutomation → `AccessibilityTreeReader` → `StatusScreenParser`: 3 penonton (termasuk nomor telepon), tanda suka, posisi foto, dan waktu dikenali; rekaman kalibrasi tidak memuat nama. Susunannya tiruan, bukan WhatsApp |
| `BdInstrumentedTest.migrasi2Ke5MempertahankanArsipDanPengaturan` | database v2 (1.1.0) berisi pesan terenkripsi berstatus ditarik & favorit, pengaturan, dan Status dimigrasikan ke v5; skema divalidasi `MigrationTestHelper`; dibuka lewat Room dan isi pesan didekripsi ulang utuh |
| `BdInstrumentedTest.migrasi3Ke5MempertahankanLaporanDanPilihanGrup` | database v3 (1.2.0) berisi grup terpilih dan laporan terenkripsi dimigrasikan ke v5: grup tetap terpilih, laporan terbaca dan masuk tab Greasing |
| `BdInstrumentedTest.pengaturanKunciAplikasiTidakTersentuhDatabase` | PIN, kunci aplikasi, dan biometrik (DataStore) tidak berubah oleh pembuatan database |
| `BdInstrumentedTest.hanyaGrupTerpilihDisaringDanSalinanSesuaiFormat` | lewat jalur notifikasi → arsip → penyaring: hanya grup terpilih masuk Laporan (grup lain & chat pribadi tidak); salinan contoh 1, 2, 15 persis format 7.1; dua unit di satu pesan; contoh 7 perlu cek + saran unit DT-901 (tidak otomatis); pilih saran → "DT-901 Unit sudah ready ya pak" + penyesuaian tercatat; tandai disalin; obrolan di Disaring dengan alasan |
| `BdInstrumentedTest.kasusKhususGabungEditTarikDanCekKelengkapan` | pesan sama di 2 grup → 1 laporan "ada di 2 grup"; foto 6.5 + teks 6.4 → 1 laporan, salin teks lengkap; pesan diedit → versi terbaru + "diedit"; ditarik → tidak ikut Salin semua sampai "Tetap salin"; Cek kelengkapan: 1 laporan baru "dari impor", 1 teks dilengkapi dari ekspor; grup tak terpilih tidak dicek; melepas grup menghapus isinya, laporan gabungan di grup lain tetap muncul |
| `BdInstrumentedTest.bdTerbukaDanAturanHasilBelajar` | BD terbuka: EX-950 (DT-901 sudah RFU); 3 koreksi serupa → aturan **ditawarkan** (belum berlaku); setelah disetujui pesan serupa disaring dengan alasan "aturan Anda", pesan lama yang belum diputuskan ikut disaring ulang; aturan dihapus → kembali masuk |
| `BdInstrumentedTest.aiMemisahkanLaporanDariInfoOperasional` | lewat jalur notifikasi: 4 contoh info dari pengguna (nomor disamarkan) masuk *Disaring* dengan alasan AI; 5 laporan masuk tab BD, Continue, RFU, Service, dan Greasing tanpa ditanya |
| `BdInstrumentedTest.hapusBelajarUrungkanDanKembalikan` | "Bukan laporan" → pesan serupa yang ada dan yang berikutnya ikut disaring; Urungkan mengembalikan semuanya (juga untuk hapus banyak); laporan tertulis BD tidak ikut hilang; "Laporannya salah" tidak mengajari AI; pesan yang diperbaiki pengirim masuk lagi; pelajaran bisa dilupakan |
| `BdInstrumentedTest.semuaGrupOtomatisTanpaChatPribadi` | grup lama dan baru ikut, chat pribadi tidak pernah, grup yang dilepas tetap tidak disaring |
| `BdInstrumentedTest.riwayatImporIkutDipilahSaatGrupnyaDipilih` | riwayat chat diimpor sebelum grupnya dipilih: laporan 48 jam terakhir masuk begitu grup dipilih, info operasional disaring; mengimpor berkas yang sama lagi tidak menggandakan |
| `BdInstrumentedTest.nomorTanpaJenisUnitMendapatSaranDariPesanLain` | "920 ban bocor" → saran DT-920 dari pesan lain di grup, nomornya diganti kode itu di salinan; "DT.901" langsung dibaca DT-901, tulisan aslinya tetap terlihat |
| `BdInstrumentedTest.unitSalahKetikDitanyakanSekaliLaluDiingat` | formulir `<=>` dengan "Exa 950" → EX-950, dan nomor saja dengan HM tanpa titik → DT-904; "Merah 950" ditanyakan dan tidak ikut disalin; satu jawaban berlaku untuk "merah 904" yang sudah menunggu; Urungkan mengembalikan jawaban dan ingatannya; *Tanpa unit*; unit yang salah dibaca diganti tanpa mengubah pesan aslinya; ejaan dilupakan |
| `BdInstrumentedTest.unitYangDibetulkanLangsungDipelajari` | unit diganti sekali: laporan lama dan berikutnya dari pengirim yang sama langsung benar; dari orang lain dipakai seperti tertulis dan ditanyakan; bila unitnya memang ada, tidak diganti lagi; dikembalikan ke tulisan aslinya, ingatannya dilupakan, dan bisa dibatalkan |
| `BdInstrumentedTest.laporanLamaTerbacaBegituDaftarUnitDimasukkan` | laporan yang unitnya hanya nomor terbaca sendiri begitu daftar unitnya dimasukkan |
| `BdInstrumentedTest.kabarMenanyakanUnitYangBelumPasti` | notifikasi "Unit "Merah 950" yang mana?" dengan tombol pilihannya; sesudah dijawab, notifikasinya menjadi laporan biasa dengan tombol Salin |
| `BdInstrumentedTest.grupYangDipilihLebihDuluDibacaBegituNotifikasinyaMasuk` | grup yang dipilih lewat namanya atau lewat Ekspor chat langsung dibaca saat notifikasi pertamanya masuk dan tampil sebagai satu baris; pesan hasil impor tidak dikabarkan; grup yang dilepas tetap dilepas |
| `BdInstrumentedTest.grupLamaDisambungkanDenganNotifikasinya` | pemasangan lama yang mencatat grup yang sama dua kali (impor dan notifikasi) disambungkan sekali saat aplikasi dibuka |
| `BdInstrumentedTest.kabarLaporanBaruBisaDisalinDanDibatalkan` | hanya laporan yang dikabarkan, bukan obrolan atau RNI; beberapa laporan jadi satu notifikasi; Salin dan Batalkan dari notifikasinya; pesan kemarin yang baru terbaca tidak dikabarkan |
| `PosisiDanBagikanInstrumentedTest.posisiDanHmDicatatTanpaMasukLaporan` | lewat jalur notifikasi: "DT 901 di parkiran timur" dan "DT 905 HM 6097.5" tercatat tanpa masuk Laporan; grup yang tidak dipilih dan chat pribadi tidak pernah dibaca; berkasnya terenkripsi; yang belum sempat ditulis dibaca ulang dari arsip; grup yang dilepas catatannya dihapus |
| `PosisiDanBagikanInstrumentedTest.ejaanUnitDiajarkanLewatObrolanDanBisaDibatalkan` | "merah itu EX" membuat laporan yang menunggu terbaca EX-972; dibatalkan, pertanyaannya kembali |
| `PosisiDanBagikanInstrumentedTest.aplikasiYangDibagikanMembawaYangSudahDiajarkan` | APK yang dibuat aplikasi dibaca Android dengan paket, versi, dan tanda tangan yang sama; di basis data penerima pelajarannya bergabung tanpa menggandakan, ejaan milik HP itu tidak diganti, grup hanya disarankan, dan yang dilupakan tidak kembali |
| `PosisiDanBagikanInstrumentedTest.bekalYangDikunciBaruTerbukaDenganKataSandi` | tanpa kata sandi yang benar tidak ada yang diterima |
| `KirimBaseControlInstrumentedTest.isiSheetMengikutiTanggalTerbaru` | isi sheet datang sendiri selama halamannya terbuka, yang berubah ditandai, tanggal baru mengganti daftarnya (BD DATE lama ikut), tanggal lain bisa dilihat, tanpa sinyal isi terakhir dan saringannya masih ada, dan berkasnya terenkripsi |
| `KirimBaseControlInstrumentedTest` (selebihnya) | dengan Room, Keystore, dan HTTP sungguhan ke server tiruan di emulator: sebelum disambungkan tidak ada satu pun sambungan; hanya laporan dari grup terpilih yang terkirim; pembetulan, penghapusan, dan Urungkan ikut berubah di sana; server mati atau belum siap tidak menghilangkan laporan; sesudah 401 tidak mencoba lagi, juga sesudah aplikasinya dimulai ulang; satu laporan yang ditolak tidak menahan yang lain; token terenkripsi, password tidak tersimpan di berkas mana pun |
| `LayarBaruUiTest.a_…` sampai `e_…` | dengan data contoh, seperti pengguna mengetuknya: layar selamat datang, empat langkah, dan setelan Semua → Beranda (jam shift, unit belum RFU, pembaca menyala) → Laporan → lembar laporan (betulkan isian, ganti jenis) → hapus, Disaring, kembalikan, Salin → Asisten (mengobrol, pertanyaan lanjutan, posisi dan HM, menempel pesan lalu memasukkan dan menghapusnya, mengajari dan membatalkan, perkembangan, yang dipelajari, coba baca) → Posisi dan HM unit → Bagikan aplikasi → Pembaca (**Tes baca sungguhan**, tambah grup lewat namanya, **notifikasi dari aplikasi lain masuk sendiri dan dikabarkan**, Salin dan Batalkan dari notifikasinya, Baca semua grup, ringkasan) → Ambil pesan lama → pengingat → unit salah ketik (ditanyakan, dijawab, diingat, diganti) → pembetulan yang langsung dipelajari, dari lembar laporan maupun dari obrolan, dan balasan yang diajarkan → Lainnya (arsip, Status, izin, pengaturan, percakapan) → tema terang. Tiap layar difoto dan diperiksa satu per satu |

## 3. Uji mandiri di aplikasi (di HP)

**Lainnya → Diagnostik.** Fitur ini memposting notifikasi bergaya WhatsApp dari MessageVault sendiri
(tag `mv-selftest`). Notifikasi itu lalu ditangkap oleh **`NotificationListenerService` yang sebenarnya**
dan diproses lewat jalur yang sama dengan notifikasi WhatsApp. Hasilnya disimpan sebagai sumber "Simulasi" yang
terpisah dari arsip asli dan bisa dihapus dengan **Hapus data simulasi**.

| Skenario (tombol *Jalankan 7 skenario uji*) | Lulus jika |
|---|---|
| Pesan pribadi | 1 pesan teks tersimpan dengan nama pengirim & waktu benar |
| Grup berisi beberapa pesan | 3 pesan dari pengirim berbeda tersimpan, percakapan dikenali sebagai grup |
| Notifikasi berulang | notifikasi identik dikirim 3× tetap tersimpan 1× |
| Pesan ditarik pengirim | pesan yang sudah tersimpan berstatus *Ditarik pengirim* setelah notifikasi berganti tanda penghapusan |
| Notifikasi tanpa isi | dicatat "isi tidak tersedia" tanpa mengarang isi |
| Pesan foto | "📷 Foto" tercatat sebagai jenis Foto (file media tidak tersedia) |
| Penyaring laporan BD (1.3.0) | grup simulasi dipilih sementara: laporan BD, RFU, dan greasing masuk; "DT 911 perdana RNI" dan "siap pak" disaring AI; pesan di grup simulasi yang **tidak** dipilih tidak masuk; grup simulasi dilepas lagi di akhir |
| *Uji pesan masuk saat layar mati* | notifikasi dijadwalkan WorkManager ±20 detik kemudian. Setelah layar dikunci, *Periksa hasil* menemukannya tersimpan |

### Uji pembaruan APK rilis (otomatis, di emulator)

Tes instrumentasi memakai APK debug. Workflow *Uji APK rilis* memakai **APK yang sama dengan yang dipasang pengguna** (diperkecil R8,
ditandatangani) di Android 14, 15, dan 16, tanpa kode uji di dalamnya: skripnya mengetuk layar seperti pemilik HP.

1. v1.3.0 dipasang, contoh Ekspor chat berisi 11 pesan fiktif diimpor, dan grupnya dipilih.
2. APK baru dipasang di atasnya: tanda tangan sama, nomor versi naik, tidak ada crash, laporan dan pengaturan tetap ada, dan Beranda menulis bahwa
   izin pembacanya belum menyala.
3. Isi tiap saringan di Cek laporan dan Disaring, lembar laporan, Hapus → Urungkan, tanya asisten, serta **Salin** yang ditempel lagi untuk dibandingkan dengan
   teks aslinya.
4. **Baca langsung** (sejak 2.1.0): MessageVault di latar belakang dan **layar dimatikan**, lalu aplikasi pengirim tiruan (paket `com.whatsapp`, hanya di emulator) mengirim
   tiga laporan ke grup yang di v1.3.0 dipilih dari Ekspor chat. HP harus mengabari tiap laporan; jeda dari notifikasi grup sampai kabarnya diukur dengan jam HP yang
   sama. Info RNI tidak boleh dikabarkan. Lalu **Salin** ditekan di notifikasinya, dan isinya ditempel untuk dibandingkan dengan teks aslinya. Sesudah itu *Baca semua
   grup* dinyalakan dan grup baru harus ikut masuk sendiri saat layar mati.
5. **Unit salah ketik** (sejak 2.1.1), dengan layar mati: formulir `NO UNIT <=> Exa 971` harus dikabarkan sebagai EX-971; "Merah 972" harus ditanyakan di notifikasi dan di
   Cek laporan; sesudah dijawab EX 972, "merah 973" harus langsung dikabarkan sebagai EX-973.
6. **Balasan ready** (sejak 2.2.1), dengan layar mati: tiga laporan BD, lalu "Ready per jam sekarang" dari salah satu pelapornya harus dikabarkan sebagai RFU unitnya; "Ready prjam skrg greasing
   inspeksi tayer blm di ganti" dari orang lain dikenali dari isinya; dan "Unit sudah ready per jam sekarang" dari orang lain lagi harus ditanyakan. Teks salinannya harus memuat unit dan jamnya.
7. **Posisi dan HM** (sejak 2.2.0), dengan layar mati: "DT 935 di parkiran timur" dan "DT 936 HM 6097.5" harus terjawab di obrolan dan tampil di *Posisi dan HM unit*, tetapi tidak masuk Cek laporan.
8. **Belajar langsung** (sejak 2.4.0): unit satu laporan dibetulkan di lembarnya, lalu pesan berikutnya dari pengirim itu dengan tulisan yang sama harus langsung dikabarkan dengan unit yang benar, dan dari
   orang lain harus ditanyakan. Di obrolan: isian dibetulkan dan dibatalkan, balasan untuk WhatsApp disusun dari laporannya, kalimat biasa dibalas sesuai topiknya, dan balasan yang diajarkan dipakai.
9. **Kirim ke Base Control** (sejak 2.3.0) ke server tiruan di komputer CI: tanpa persetujuan tidak ada yang tersambung; password salah dan server yang belum siap dijelaskan; laporan baru harus sampai
   dengan layar mati (waktunya diukur), juga dalam mode Doze; yang tertunda saat servernya tidak terjangkau harus menyusul sendiri; sesudah tokennya dicabut tidak boleh mencoba berulang-ulang; yang dihapus di
   HP harus hilang di sana; obrolan dan info operasional tidak boleh ikut.
10. Di Android 15 dengan asisten notifikasi menyala, laporan format greasing dikirim: bila isinya disembunyikan Android, Beranda dan *Tes baca* harus mengatakannya.
11. Diagnostik → uji mandiri 7 skenario.
12. **Tanpa otak** (sejak 3.2.0): sesudah diperbarui dari versi yang membawa otaknya, asistennya memberi tahu bahwa otaknya belum dipasang, tetap menjawab dari laporan, dan tahu cara memasangnya.
13. Berkas pengetahuan fiktif dipilih lewat pemilih berkas Android, lalu lembar laporannya harus menyarankan komponen dengan ejaan ketentuan (sejak 2.1.0).
14. **Bagikan aplikasi** (sejak 2.2.0): berkasnya disimpan lewat aplikasinya, tanda tangannya diperiksa dengan `apksigner`, dipasang di atas yang ada, lalu aplikasinya dihapus dan berkas itu
    dipasang seperti di HP lain. Beranda harus memberi tahu bekalnya, grup pengirim disarankan, contoh pesan, ejaan, dan balasan yang diajarkan ada dan langsung dipakai.
15. Aplikasi dihapus, versi baru dipasang dari awal: empat langkah, lalu Ekspor chat dibagikan dan masuk lewat satu tombol.

**Otak asisten** punya ujinya sendiri (`uji-otak.yml`): otaknya diambil dari berkas APK 3.1, lalu Otak penuh dipasang dari delapan berkasnya. Satu bagian sengaja terpotong dan harus disebut nomornya. Sesudah disiapkan,
asistennya menjawab pertanyaan umum dan lanjutannya, merapikan kalimat yang lalu disalin, dan dihentikan di tengah jalan; "DT 901 kenapa?" harus tetap dijawab dari laporannya. Berkas yang disimpan dari HP harus sama
persis dengan yang diterbitkan, memorinya harus kembali sesudah aplikasinya ditinggalkan, dan pemuatan berikutnya tidak boleh menyiapkan ulang.

Terpisah dari itu (`uji-sambung.yml`, sejak 3.1.0): rilis sebelumnya dipasang dan disambungkan ke server tiruan, lalu APK baru dipasang di atasnya **tanpa dibuka**. Dengan layar mati, "otw workshop",
"sudah tiba di workshop", "Ready DT 973", dan pesan yang perlu dicek harus sampai di server tanpa masuk lagi, dan yang dulu tertahan harus menyusul. Sejak 3.2.0 dilanjutkan dengan **Cek sheet**, yang sejak 3.4.0 menjadi **Pantauan**: rilis sebelumnya harus tetap membaca hasil dari website yang sudah diperbarui; sesudah APK baru terpasang, satu baris disalin dan selnya diperiksa, asisten ditanya, chat aslinya tampil, **Buka grup** harus membuka chat grup itu di aplikasi chat uji (bukan hanya aplikasinya), satu temuan disimpan sebagai Temuan awal, satu lagi dikonfirmasi BD, dan tabnya diatur. Sejak 3.5.0 isinya per tanggal Base Control: yang belum diinput, Ready yang belum di-RFU-kan, dan BD dobel di Kerjakan; pesan Ready yang diketuk harus terbuka di arsip HP; daftar BD di UPDATE UNIT disalin; pesan yang belum pasti dijawab dari Putuskan; dan satu unit dicari di sheet dan chat sekaligus. Cek laporan tidak boleh menampilkan yang sudah diinput di Belum beres. Sejak 3.3.0 didahului **menu Laporan**: urutan menu bawah, isi sheet tanpa masuk
lagi, urutan barisnya, saringan lokasi, baris baru, lalu tanggal baru yang harus mengganti daftarnya. Bila rilis sebelumnya sudah boleh membaca sheet, Pantauan dibuka lewat rute pemberitahuannya.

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
| 8 | Impor TXT Export Chat | WhatsApp → chat → ⋮ → Lainnya → **Ekspor chat** → *Tanpa media* → bagikan ke **MessageVault** (atau simpan file lalu MessageVault → Impor). Periksa pratinjau, pilih nama Anda, impor. Ulangi impor file yang sama. | Jumlah pesan sesuai, urutan & multi-baris benar, lampiran bertanda tidak tersedia. Impor ulang = **0 pesan baru** | Unit: 11 test parser; Instr.: `imporUlangFileSamaTidakMenambahDuplikat` | ☐ |
| 9 | Ekspor & impor backup MessageVault | Ganti tema ke Terang, lalu Backup & Restore → Ekspor (password ≥ 8 karakter) → simpan. Ubah tema ke Gelap, hapus seluruh arsip → **Ganti seluruh arsip** dengan file tadi. Coba juga password salah. | Arsip kembali utuh (jumlah sama) dan tema kembali Terang. PIN tidak ikut berubah. Password salah ditolak tanpa merusak arsip | Unit: `BackupCryptoTest` (5), `PortableSettingsTest` (4); Instr.: `backupLaluRestoreKeDatabaseBaru`, `restoreGantiMembawaPengaturanPortabel` | ☐ |
| 10 | Aplikasi dibuka setelah HP restart | Catat jumlah pesan di Lainnya → restart HP → **jangan buka** MessageVault → pengirim mengirim pesan → buka MessageVault. | Jumlah lama utuh + pesan baru tersimpan. Diagnostik: layanan terhubung. Kunci PIN (jika aktif) diminta | — (hanya bisa di perangkat) | ☐ |
| 11 | Izin Notification Access dinonaktifkan | Matikan izin → pengirim mengirim pesan → buka MessageVault → aktifkan lagi → kirim pesan lagi. | Saat nonaktif: Beranda/Diagnostik menampilkan peringatan izin dan pesan **tidak** tersimpan. Arsip lama tetap ada. Setelah aktif: pesan baru tersimpan lagi | — (hanya bisa di perangkat) | ☐ |
| 12 | Database tidak kehilangan pesan | Setelah semua skenario: catat total pesan → paksa tutup aplikasi → buka lagi → restart HP → buka lagi. Pasang ulang APK versi sama (update) → buka lagi. | Total pesan identik di setiap langkah. Tidak ada pesan dobel | Instr.: `pesanNotifikasiTersimpanDanTidakDobel`; desain: indeks unik `dedup_hash`, tanpa *destructive migration*, salinan DB otomatis sebelum upgrade skema | ☐ |

### Skenario 13–26: Story Analytics & Media Manager (versi 1.1.0)

Persiapan: Status WhatsApp milik Anda dengan **≥ 3 penonton** (sebaiknya satu menyukai), pengirim kedua untuk foto
biasa & foto **sekali lihat**, dan versi Android 11+ untuk foto profil penonton.

| No | Skenario | Langkah | Hasil yang diharapkan | Hasil |
|---|---|---|---|---|
| 13 | Mengaktifkan pembaca Status | Tab Status → ⚙ → aktifkan di Aksesibilitas (izinkan setelan terbatas bila perlu) | *Izin Aksesibilitas* ✓ dan *Layanan pembaca tersambung* ✓ | ☐ |
| 14 | Daftar penonton tercatat | Buka Status Anda → "Dilihat oleh" → gulir sampai bawah → kembali ke MessageVault | Status muncul; "N dari N penonton tercatat" sama dengan angka di WhatsApp; nama sesuai | ☐ |
| 15 | Waktu melihat | Bandingkan waktu tiap penonton dengan WhatsApp | Sama (yang relatif ditandai ±) | ☐ |
| 16 | Tanda suka | Penonton yang menyukai Status | Ikon hati penuh; yang lain hati kosong. Bila tak ada yang suka: "Tidak tersedia" | ☐ |
| 17 | Data yang tidak tersedia | Buka detail Status & detail penonton | *Pemutaran ulang: Tidak tersedia*; info kontak lain tidak tersedia; tidak ada angka perkiraan | ☐ |
| 18 | Foto profil penonton (Android 11+) | Biarkan daftar diam ±2 detik saat membuka "Dilihat oleh" | Foto penonton tampil benar (orang yang tepat); foto bawaan abu-abu tidak dipakai | ☐ |
| 19 | Tidak dobel | Buka lagi "Dilihat oleh" Status yang sama, lalu Status kedua | Penonton Status pertama tidak bertambah dobel; Status kedua tercatat terpisah | ☐ |
| 20 | Kalibrasi | ⚙ → Mulai kalibrasi → buka "Dilihat oleh" → kembali → Simpan ke file | File berisi susunan layar; nama asli **tidak** ada (diganti ‹teks N›) | ☐ |
| 21 | Folder & galeri media | Tab Media → Pilih folder WhatsApp → izinkan → tunggu pemindaian | Galeri terisi; filter jenis/arah/cari bekerja; Buka & Bagikan file bekerja; `.Statuses` tidak ikut | ☐ |
| 22 | Pengirim media | Saat notifikasi aktif, pengirim mengirim 1 foto biasa → tunggu unduhan → Media → pindai ulang | Di Riwayat ada "File cocok"; detail file menunjukkan pengirim + keterangan "dicocokkan dari notifikasi" | ☐ |
| 23 | Media sekali lihat | Pengirim mengirim foto **sekali lihat** | Tab Sekali lihat: tercatat dengan pengirim & waktu, isi "Tidak tersedia"; tidak ada file di galeri | ☐ |
| 24 | Minta kirim ulang | Pada item sekali lihat → Minta kirim ulang → Kirim sekarang (notifikasi masih ada) / Buka WhatsApp | Pesan permintaan terkirim ke chat yang benar; tercatat di Riwayat aktivitas | ☐ |
| 25 | Cadangan media | Media → Cadangan → pilih folder (mis. Documents) → Cadangkan sekarang; ulangi | File tersalin ke `MessageVault Media/...`; percobaan kedua tidak menggandakan file | ☐ |
| 26 | Backup, hapus, restore | Backup `.mvbak` → Hapus seluruh arsip → Restore (ganti) | Data Status & penonton kembali; izin folder perlu dipilih ulang (sengaja) | ☐ |

## 6. Lembar uji manual laporan & asisten (grup WhatsApp sungguhan)

Siapkan satu grup uji (atau grup laporan yang sebenarnya) yang disetel **Semua** dan **tidak dibisukan**, lalu pilih grup itu di
**Lainnya → Pembaca**. Jalankan **Tes baca** dulu. Kirim pesan dari HP lain.

| No | Skenario | Langkah | Hasil yang diharapkan | Hasil |
|---|---|---|---|---|
| B1 | Laporan teks | Kirim "DT 901 BD rem blong jam 08.15" | Masuk *Belum disalin*, DT-901 · BD, mulai 08.15, alasan tertulis | ☐ |
| B2 | Bukan laporan | Kirim "siap pak", "@Dedi tolong cek DT 901", "DT 901 sudah ready?", "DT 901 perdana RNI", "Info muatan 901" | Tidak di Cek laporan; tampil di *Disaring* pada jenis yang sesuai, dengan alasannya | ☐ |
| B3 | Perlu cek | Kirim "Unit sudah ready ya pak" | Di *Perlu cek*, "unit tidak tertulis", saran unit dari laporan terakhir pengirim yang sama | ☐ |
| B4 | Grup lain & pribadi | Kirim laporan yang sama di grup yang **tidak** dipilih dan lewat chat pribadi | Tidak pernah muncul di Cek laporan maupun Disaring | ☐ |
| B5 | Salin & tempel | Salin semua → tempel di alat Base Control | Format `[JJ.MM, H/B/TTTT] Nama: teks`; alat membaca semua laporan; kartu pindah ke *Sudah disalin* | ☐ |
| B6 | Format aplikasi | Kirim pesan format 6.2/6.3/6.4 dari aplikasi laporan BD | Laporan dengan unit, status, jam mulai/selesai sesuai | ☐ |
| B7 | Foto + rincian | Kirim foto dengan keterangan 6.5, lalu teks 6.4 | Satu laporan; yang disalin hanya teks lengkap | ☐ |
| B8 | Edit & tarik | Edit laporan; tarik laporan lain (hapus untuk semua orang) saat notifikasinya masih tampil | Versi terbaru + "Diedit"; yang ditarik masuk *Perlu cek* dengan "Ditarik pengirim" | ☐ |
| B9 | Ambil pesan lama | Bisukan grup sebentar, kirim laporan, lalu Ekspor chat (tanpa media) → MessageVault → pilih grupnya → Masukkan | Ringkasannya menulis laporan baru; yang sudah ada tidak ganda | ☐ |
| B10 | Pengingat | Nyalakan pengingat, biarkan ada laporan belum disalin sampai 06.30/18.30 | Notifikasi berisi jumlah saja; ketuk → halaman Cek laporan terbuka di balik kunci aplikasi | ☐ |
| B11 | Terpilah otomatis | Kirim satu laporan BD, Continue ("menunggu part"), RFU, service, dan greasing | Masing-masing masuk ke saringannya sendiri tanpa ditanya | ☐ |
| B12 | Hapus & belajar | Hapus satu laporan yang salah masuk → *Bukan laporan*; kirim pesan serupa dengan nomor unit lain | Pesan berikutnya langsung ke *Disaring* dengan alasan "mirip pesan yang pernah Anda hapus" | ☐ |
| B13 | Laporannya salah | Hapus satu laporan → *Laporannya salah* → Urungkan | Laporan hilang lalu kembali; tidak ada pelajaran baru di Asisten | ☐ |
| B14 | Satu shift penuh | Biarkan satu shift, lalu bandingkan *Cek laporan* dan *Disaring* dengan isi grup | Catat laporan yang tersaring dan info yang masuk; kirim contohnya (samarkan nama & nomor) untuk melatih AI berikutnya | ☐ |
| B15 | Baca langsung | Grup disetel *Semua* dan tidak dibisukan, WhatsApp dan MessageVault ditutup, layar mati. Orang yang **bukan kontak** Anda mengirim laporan | HP mengabari dalam beberapa detik dengan unit dan problemnya; ketuk **Salin** di notifikasinya, tempel di alat Base Control | ☐ |
| B16 | WhatsApp Web terbuka | Ulangi B15 saat WhatsApp Web terbuka di komputer, sekali dengan grupnya terbuka dan sekali tidak | Catat apakah HP tetap mendapat notifikasinya; ini hanya bisa dipastikan dengan WhatsApp sungguhan | ☐ |
| B17 | Mengobrol dengan asisten | Tanya "unit apa yang masih BD?", "yang paling lama kenapa?", "halo", dan satu pertanyaan dengan cara Anda sendiri | Jawabannya sesuai laporan; yang tidak dimengerti ditanyakan balik, lalu pilihan Anda diingat | ☐ |
| B18 | Posisi dan HM | Kirim "DT 901 di parkiran" dan "DT 901 HM 14023" ke grup | Terjawab di obrolan dan ada di Lainnya → Posisi dan HM unit; tidak masuk Cek laporan | ☐ |
| B19 | Bagikan aplikasi | Lainnya → Bagikan aplikasi → kirim lewat WhatsApp sebagai dokumen → pasang di HP lain | Terpasang; Beranda di sana memberi tahu bekalnya, dan yang Anda ajarkan langsung dipakai | ☐ |
| B20 | Balasan ready | Minta pelapornya **membalas** laporan BD-nya di grup dengan "Ready per jam sekarang" | Masuk saringan RFU dengan unit laporan yang dibalas dan tulisan *Membalas …*; bila asisten tidak yakin, ia bertanya laporan yang mana | ☐ |
| B21 | Kirim ke Base Control | Sesudah kotak masuknya dipasang di server: Lainnya → Kirim ke Base Control → sambungkan; matikan layar, lalu minta satu laporan BD dikirim ke grup | Kartunya muncul di alat di komputer tanpa ditempel; di HP bertanda "Terkirim ke Base Control" | ☐ |
| B22 | Dibetulkan dan dihapus | Ganti unit satu laporan yang sudah terkirim, lalu hapus laporan lain | Di alatnya unitnya ikut berganti dan kartu yang dihapus hilang | ☐ |

### Catatan penting untuk skenario 4

WhatsApp hanya memperbarui notifikasi menjadi "Pesan ini telah dihapus" **jika notifikasinya masih tampil**.
Jika notifikasi sudah dibuka atau digeser, tidak ada sinyal penarikan yang bisa dibaca aplikasi mana pun.
Pesannya tetap aman di arsip (prioritas utama), tetapi statusnya tetap *normal*. MessageVault tidak pernah
menandai pesan sebagai ditarik tanpa bukti.

## 5. Pemeriksaan statis yang sudah dilakukan saat pembuatan

- **Izin INTERNET** (sejak 2.3.0) hanya untuk *Kirim ke Base Control*. `NetworkGuardTest` memeriksa tiap build: hanya `BaseControlClient.kt` yang boleh membuka sambungan, dan izin di manifest persis tiga.
  Workflow rilis membandingkan daftar izin APK jadinya dengan yang dijanjikan.
- Tidak ada `MANAGE_EXTERNAL_STORAGE`, `READ_SMS`, `READ_CONTACTS`, `READ_MEDIA_*`, atau foreground service. Layanan
  Aksesibilitas (1.1.0) dibatasi ke paket WhatsApp, tanpa izin gesture.
- Tidak ada `TODO()`, `NotImplementedError`, atau fungsi utama kosong di kode aplikasi.
- Log aplikasi tidak pernah memuat isi pesan. Yang dicatat hanya nama kelas error dan alasan notifikasi dihapus. `Log.d`/`Log.v` juga dibuang di build release (ProGuard).

## Melaporkan hasil

Untuk setiap skenario yang gagal, catat: merek & versi Android HP, versi WhatsApp, langkah yang dilakukan,
hasil yang terlihat, dan isi kartu **Kesehatan layanan pengarsipan** di halaman Diagnostik.
