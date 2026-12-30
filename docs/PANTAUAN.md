# Pantauan (sejak 3.4.0, disusun ulang di 3.5.0; dulu bernama Cek sheet)

Chat grup, laporan, dan **Google Sheet Base Control** saling dicocokkan per kejadian: unitnya, BD DATE, jam BD, HM, CODE, posisi, dan arti masalahnya, bukan kemiripan tulisannya. Yang tampil hanya yang
perlu dilihat orang. Sheet itu acuannya; aplikasi dan website **tidak pernah menulis ke sheet**: yang kurang disalin, lalu Anda yang menempelnya.

## Lima bagian, menurut pekerjaannya (sejak 3.5.0)

| Bagian | Isinya |
|---|---|
| **Kerjakan** | Yang harus dibereskan di **TANGGAL terbaru sheet dan sehari sebelumnya**, satu kartu per unit. Yang lebih lama tidak ditagih, tetapi tetap ada di Semua |
| **RFU** | Tiap baris RFU per tanggal dengan pesan grup yang mengatakannya, supaya bisa dipastikan sebelum dipercaya |
| **UPDATE UNIT** | Isi laporan itu bila halamannya disegarkan sekarang, unit yang akan keliru terbaca, dan daftar BD yang siap disalin ke WhatsApp |
| **Putuskan** | Yang butuh jawaban Anda: pesan yang belum pasti, unit STANDBY, pendingan atau kejadian baru, dan Temuan awal |
| **Semua** | Semua laporan grup per tanggal beserta barisnya di sheet, pesan yang Anda nyatakan bukan laporan, dan temuan dari tanggal yang lebih lama |

Gambar kaca pembesar mencari riwayat satu unit, masalah, atau nama ("217", "torque rod") dari sheet, dari chat di website, dan dari arsip HP ini sekaligus, terbaru di atas.

### Kerjakan

Angka tiap jenis sekaligus saringannya. Tiap kartu menulis apa yang kurang dalam satu kalimat, pesan grup yang jadi buktinya, dan tombol **Salin baris**; alasannya dan isi barisnya di **Rincian**.

| Tulisan | Artinya |
|---|---|
| **BD dobel, yang lama belum RFU** | Baris yang baru sudah RFU, baris lamanya belum. UPDATE UNIT tetap membaca unitnya BD |
| **Salah Ready** | Di sheet sudah RFU, padahal sesudah jam itu grup masih mengabarkan unitnya BD atau CONTINUE. HP juga memberi notifikasi |
| **Ready, belum di-RFU-kan** | Unitnya sudah Ready menurut grup, barisnya masih BD atau CONTINUE |
| **Belum diinput** | Laporannya ada di grup, barisnya belum ada di sheet |
| **Belum dibawa ke hari ini** | Unit yang masih BD belum punya baris lanjutan di tanggal baru |
| **Salah isi** | KOMPONENT, CODE, atau posisi yang tidak cocok dengan problemnya; salah ketik yang membuat komponennya salah ("Baut TogRoad" di WHEEL & HUB); ban di unit yang memakai track |
| **Isian kosong**, **BD STOP masih kosong** | HM, lokasi, tindakan, man power, atau jam stop belum ditulis |
| **Tanggal, jam, atau HM janggal**, **jam berbeda**, **baris kembar** | Perlu dilihat, tidak perlu buru-buru |

Unit yang di UPDATE UNIT sedang **STANDBY** dipisah: Anda yang memutuskan masuk BD atau tidak. **Salah ketik biasa** (komponennya tetap benar) dilipat. Kabar "ready" untuk unit yang barisnya memang sudah
RFU tidak menjadi temuan.

### RFU

- **Pesannya diketuk langsung terbuka di arsip HP ini**, tepat di pesan itu dengan pesan sebelumnya, jadi terlihat siapa yang bilang, jam berapa, di grup mana, dan menjawab apa.
- "Ada chatnya" = jamnya dekat dengan BD STOP. "Jamnya berbeda" = baca pesannya dulu. "Tanpa chat" = kabarnya mungkin lewat radio atau kertas.
- Untuk yang tanpa chat, arsip HP ini ikut dicari: obrolan seperti "918 sudah jalan ya pak" tidak pernah dikirim ke website, tetapi tetap bisa jadi bukti di sini.
- **Benar Ready** atau **Belum Ready** menyimpan keputusannya, dan bisa diurungkan. "Belum Ready" memunculkan barisnya di Kerjakan.
- Di atasnya: unit yang di grup sudah Ready tetapi belum ada baris RFU-nya. **Bukan laporan** bila ternyata cuma obrolan; bisa dimasukkan lagi dari Semua.

### UPDATE UNIT

Dihitung dari sheet Base Control dengan rumus yang sama dengan laporannya. **Akan keliru terbaca** menyebut unit yang perlu dibereskan dulu, dan TANGGAL yang lebih maju dari hari ini (selama ada, unit
lain terbaca RFU). Unit STANDBY dan pembagian laporannya baru terbaca bila jembatan di Google sudah versi 3; caranya ditulis di website, Pantauan, Pengaturan.

## Chat aslinya

Tiap temuan membawa pesan yang paling menentukan: nama grup, pengirim, jam, dan isinya. Diketuk, pesannya terbuka di arsip HP ini; bila tidak ada di sini, semua chat unitnya ditampilkan dari website.

- **Buka grup** langsung ke grup itu di WhatsApp. Jalannya sama dengan mengetuk notifikasi grup itu, yang diingat HP selama aplikasinya berjalan. Bila belum ada (HP baru dinyalakan dan grupnya belum
  ada pesan baru, atau grupnya tidak ada di HP ini), WhatsApp-nya yang terbuka dan nama grupnya sudah disalin, tinggal ditempel di kolom cari. WhatsApp tidak menyediakan cara lain untuk membuka grup dari luar.
- **Semua chat** menampilkan semua pesan yang menyebut unit itu dari semua grup, 14 hari terakhir. Yang bergaris kuning dipakai di laporannya.
- **Rincian** menulis yang mendukung (✓), yang berbeda (≠), dan yang sebaiknya ditanyakan (?), beserta seberapa yakin kesimpulannya.

## Temuan awal

Untuk laporan awal shift yang belum bisa diinput karena masih menunggu info mekanik atau GL. Tekan **Temuan awal, tunggu info** di temuan "Belum diinput", atau **Tulis temuan awal** untuk kabar lewat radio.
Pilih yang ditunggu, siapa yang ditanya, dan jarak pengingatnya.

- Tidak dihitung BD aktif, tidak masuk Rekap, dan tidak ikut baris salin. Tidak hilang saat ganti shift.
- **Konfirmasi BD**: laporan yang sama menjadi BD dengan jam kejadian aslinya, jadi tidak ada BD kedua. Bila unitnya masih punya BD yang sejalan, ditanyakan dulu apakah kejadian yang sama.
- **Unit aman**, **Bukan BD**, atau **Selesai, sudah ada di sheet** menutupnya. Semua keputusan bisa diurungkan.

## Pemberitahuan

- **06.30 dan 18.30**: ringkasan sebelum ganti shift, menyebut unit dan yang perlu dibereskan. Bisa dimatikan di pengaturan Pantauan.
- Pengingat Temuan awal menurut jarak yang dipilih.
- Salah Ready begitu ketahuan. Di layar kunci hanya jumlahnya yang terlihat.

## Memakainya

1. **Lainnya → Pantauan** (paling atas), ⋮ di halaman Laporan, atau ketuk barisnya di Beranda. Isi sheetnya sendiri ada di menu [Laporan](LAPORAN_SHEET.md).
2. **Salin baris**, lalu tempel di sel yang disebut (kolom UNIT). Sel berformula sengaja dikosongkan supaya rumusnya tidak tertimpa.
3. Kalau temuannya keliru, jawab di kartunya. Jawabannya diingat dan bisa diurungkan.

### Cek laporan hanya berisi yang belum beres (sejak 3.5.0)

Laporan yang barisnya sudah benar di sheet pindah sendiri, jadi tidak perlu diperiksa lagi:

- **Belum beres**: belum ada di sheet, belum di-RFU-kan, atau menunggu jawaban Anda. Hanya dari tanggal terbaru di sheet dan sehari sebelumnya; yang lebih lama ada di tombol di bawahnya. **Bereskan**
  membuka baris siap tempelnya di Pantauan.
- **Menunggu**: Temuan awal, menuju workshop, atau masih running.
- **Sudah beres**: "Di sheet baris 2138", tidak perlu diinput, atau dinyatakan bukan laporan.
- **Semua**: semuanya, dengan saringan jenisnya seperti dulu. Mencari selalu di semuanya.

Pembagian ini perlu website versi 30 Desember. Dengan website sebelumnya halamannya tetap seperti dulu, dan tiap laporan tetap menulis keadaannya. Keadaannya diperbarui sendiri tiap menit selama halamannya
terbuka. Lembar laporannya punya tombol ke Pantauan dan **Buka grup**.

Asisten menghubungkan ketiganya dalam satu jawaban: "DT 901 di sheet sudah ready belum?", "DT 901 ini pendingan tadi malam atau bukan?", "temuan awal apa saja?".

## Link dan nama tab

*Pantauan → Pengaturan*: tempel link sheet, lalu pilih **ikut bulan** (tab DESEMBER, JANUARI, dan seterusnya dicari sendiri) atau satu tab tetap. Link file UPDATE UNIT juga bisa diganti di sana (sejak
3.5.0). Berlaku juga di website, karena disimpan di server.

## Syaratnya

- Website laporan BD versi **30 Desember (v300702)** atau lebih baru untuk RFU per tanggal, UPDATE UNIT, Putuskan, Semua, pencarian, dan Cek laporan yang dibagi. Website v291127 sampai v292251 tetap jalan
  dengan Kerjakan, chat asli, dan Temuan awal; v271818 tanpa chat asli dan Temuan awal.
- Jembatan sheet yang sudah dipasang di Google. Untuk unit STANDBY kodenya diperbarui sekali ke versi 3.
- HP tersambung lewat *Kirim ke Base Control* dengan akun Base Control atau admin. Sambungan dari versi sebelum 3.2.0 perlu **masuk sekali lagi**, karena izinnya bertambah.

## Belajar dari sheet

Tiap setengah jam (selagi aplikasinya berjalan) dan saat dibuka, baris sheet yang baru dipelajari: unit, HM terakhir, lokasi, komponen yang dipilih untuk tiap problem, dan man power. Pesan grup yang tadinya diragukan
tetapi barisnya memang ada di sheet dianggap laporan, jadi pesan seperti itu berikutnya langsung dikenali. Sekali seminggu semuanya dibaca ulang, supaya baris yang dibetulkan di sheet ikut dibetulkan di sini.
Pasangan tulisan yang dianggap sama artinya ("ban bocor" dan "tyre leak") dipelajari website dari keputusan Anda, dan baru dipakai sesudah disetujui di sana.

## Keamanan

- Yang dihubungi hanya server Base Control Anda; aplikasi ini tidak pernah membuka Google Sheet sendiri. Tombol *Buka sheet* memakai aplikasi Google Sheets atau peramban HP.
- Yang ditemukan di arsip HP ini (bukti RFU dan hasil pencarian) dibaca dan ditampilkan di HP saja, hanya dari grup yang dipilih, dan **tidak pernah dikirim** ke website.
- Hasilnya berisi chat, nama unit, dan karyawan, jadi disimpan terenkripsi, tidak ikut cadangan, dan terhapus saat *Putuskan* atau *Hapus seluruh arsip*.
- Jalan ke grup WhatsApp hanya di memori, tidak pernah disimpan, dan hanya dipakai saat tombolnya ditekan. Tidak ada izin baru.

## Untuk pengembang

| Rute | Dipakai untuk |
|---|---|
| `GET /api/bc/pantau?hp=1` | hasil cek (`cek`), Temuan awal (`awal`), keputusan, dan kaitan laporan dengan pesannya (`laporan`). Website lama menjawab 404; yang dipakai lalu `GET /api/bc/sheet/cek` |
| `GET /api/bc/chat?unit=…&no=…` | semua pesan grup untuk satu unit |
| `POST /api/bc/temuan` `{ no, jadi, ditanya, alasan, ingat, jam, ke, paksa }` | menyimpan, mengubah, atau memutuskan Temuan awal. 409 dengan `ada` = unitnya masih punya BD yang sejalan |
| `POST /api/bc/temuan/tulis` | Temuan awal yang ditulis sendiri |
| `POST /api/bc/keputusan/urung` `{ id }` | mengurungkan satu keputusan |
| `POST /api/bc/sheet/jawab` `{ id, jawab }` | `abai`, `ikut`, `sama`, `ya`, `pisah`, `awal`, `operasi` (unit STANDBY yang memang BD), `rfu` dengan `ya` 1, -1, atau 0, atau `urung` |
| `GET /api/bc/rfu?tanggal=…` | baris RFU satu tanggal dengan pesan grupnya (sejak v300702) |
| `GET /api/bc/semua?tanggal=…` | semua laporan grup satu tanggal shift (sejak v300702) |
| `GET /api/bc/cari?q=…` | riwayat satu unit atau satu kata dari sheet dan chat (sejak v300702) |
| `GET /api/bc/kotak/cek`, `POST /api/bc/kotak/jawab` | pesan yang belum pasti dan jawabannya; `bukan` mengeluarkan pesan yang ternyata bukan laporan, `ulang` memasukkannya lagi |
| `POST /api/bc/sheet/pilih` `{ no, komponen, code }` | mengganti komponen atau CODE yang disarankan |
| `GET` dan `POST /api/bc/sheet/atur` | link dan tab |
| `POST /api/bc/sheet/ulang` | meminta sheet dibaca ulang |
| `GET /api/bc/sheet/pelajaran?sesudah=…` | bahan belajar, per halaman |

Jawaban `POST /api/bc/kotak` juga membawa ringkasannya (`sheet`), jadi HP tahu ada yang berubah tanpa bertanya terus.

Kodenya: `core/sheet` (bentuk data, salinan, belajar, kalimat pemberitahuan; tanpa Android), `data/sheet` (`SheetChecker`, `ChatFinder`, `SheetTeacher`), `service/ChatOpener` dan `service/WatchNotice`, `ui/screens/sheet`.
Contoh jawaban servernya untuk tes ada di `app/src/sharedTest/resources/sheet` (data fiktif): `pantauan.json`, `rfu.json`, `semua.json`, `cari.json`, dan `tanya.json` dari website 30 Desember, `pantau.json` dari website v291127, `cek.json` dari website v271818.
