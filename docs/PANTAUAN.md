# Pantauan (sejak 3.4.0; sebelumnya bernama Cek sheet, 3.2.0)

Chat grup, laporan, dan **Google Sheet Base Control** saling dicocokkan per kejadian: unitnya, BD DATE, jam BD, HM, CODE, posisi, dan arti masalahnya, bukan kemiripan tulisannya. Yang tampil hanya yang
perlu dilihat orang. Sheet itu acuannya; aplikasi dan website **tidak pernah menulis ke sheet**: yang kurang disalin, lalu Anda yang menempelnya.

## Yang tampil

Angka di atas sekaligus saringannya: **Total temuan, Belum diinput, Temuan awal, Salah Ready, Data kosong, Perlu konfirmasi**. Tombol kecil di bawahnya untuk yang lain.

| Tulisan | Artinya |
|---|---|
| **Salah Ready** | Di sheet sudah RFU, padahal sesudah jam itu grup masih mengabarkan unitnya BD atau CONTINUE. HP juga memberi notifikasi |
| **Belum di-Ready-kan** | Unitnya sudah Ready menurut grup, barisnya masih BD atau CONTINUE |
| **Pendingan atau kejadian baru?** | BD semalam belum pernah Ready, lalu paginya ada laporan lain untuk unit yang sama. Yang masalahnya sejalan sudah digabung dan bisa dipisah lagi |
| **BD yang sama?** | Unitnya sudah RFU di sheet, tetapi masalah yang ditulis berbeda |
| **Belum diinput** | Laporannya ada di grup, barisnya belum ada di sheet |
| **Belum dibawa ke hari ini** | Unit yang masih BD belum punya baris lanjutan di tanggal baru |
| **Salah isi** | KOMPONENT, CODE, atau posisi yang tidak cocok dengan problemnya, misalnya "Low power" dengan TYRE |
| **Isian kosong**, **BD STOP masih kosong** | HM, lokasi, tindakan, man power, atau jam stop belum ditulis |
| **Jam berbeda**, **baris kembar**, **salah ketik**, **belum dapat dipastikan** | Perlu dilihat, tidak perlu buru-buru |

Kabar "ready" untuk unit yang barisnya memang sudah RFU tidak menjadi temuan.

## Chat aslinya

Tiap temuan membawa pesan yang paling menentukan: nama grup, pengirim, jam, dan isinya.

- **Buka grup** langsung ke grup itu di WhatsApp. Jalannya sama dengan mengetuk notifikasi grup itu, yang diingat HP selama aplikasinya berjalan. Bila belum ada (HP baru dinyalakan dan grupnya belum
  ada pesan baru, atau grupnya tidak ada di HP ini), WhatsApp-nya yang terbuka dan nama grupnya sudah disalin, tinggal ditempel di kolom cari. WhatsApp tidak menyediakan cara lain untuk membuka grup dari luar.
- **Semua chat** menampilkan semua pesan yang menyebut unit itu dari semua grup, 14 hari terakhir. Yang bergaris kuning dipakai di laporannya.
- **Mengapa begitu?** menulis yang mendukung (✓), yang berbeda (≠), dan yang sebaiknya ditanyakan (?), beserta seberapa yakin kesimpulannya.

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

Di **Cek laporan** tiap laporan menulis keadaannya: "Di sheet baris 2138", "Belum ada di sheet", atau "Temuan awal, tunggu info GL". Lembar laporannya punya tombol ke Pantauan dan **Buka grup**. Keadaannya
diperbarui sendiri tiap menit selama halamannya terbuka (sejak 3.4.1; di 3.4.0 kadang baru muncul sesudah Pantauan dibuka).
Asisten menghubungkan ketiganya dalam satu jawaban: "DT 901 di sheet sudah ready belum?", "DT 901 ini pendingan tadi malam atau bukan?", "temuan awal apa saja?".

## Link dan nama tab

*Pantauan → Pengaturan*: tempel link sheet, lalu pilih **ikut bulan** (tab DESEMBER, JANUARI, dan seterusnya dicari sendiri) atau satu tab tetap. Berlaku juga di website, karena disimpan di server.

## Syaratnya

- Website laporan BD versi **v291127** atau lebih baru, dengan jembatan sheet yang sudah dipasang di Google. Website v271818 tetap bisa dipakai, tanpa chat asli dan Temuan awal.
- HP tersambung lewat *Kirim ke Base Control* dengan akun Base Control atau admin. Sambungan dari versi sebelum 3.2.0 perlu **masuk sekali lagi**, karena izinnya bertambah.

## Belajar dari sheet

Tiap setengah jam (selagi aplikasinya berjalan) dan saat dibuka, baris sheet yang baru dipelajari: unit, HM terakhir, lokasi, komponen yang dipilih untuk tiap problem, dan man power. Pesan grup yang tadinya diragukan
tetapi barisnya memang ada di sheet dianggap laporan, jadi pesan seperti itu berikutnya langsung dikenali. Sekali seminggu semuanya dibaca ulang, supaya baris yang dibetulkan di sheet ikut dibetulkan di sini.
Pasangan tulisan yang dianggap sama artinya ("ban bocor" dan "tyre leak") dipelajari website dari keputusan Anda, dan baru dipakai sesudah disetujui di sana.

## Keamanan

- Yang dihubungi hanya server Base Control Anda; aplikasi ini tidak pernah membuka Google Sheet sendiri. Tombol *Buka sheet* memakai aplikasi Google Sheets atau peramban HP.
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
| `POST /api/bc/sheet/jawab` `{ id, jawab }` | `abai`, `ikut`, `sama`, `ya`, `pisah`, `awal`, atau `urung` |
| `POST /api/bc/sheet/pilih` `{ no, komponen, code }` | mengganti komponen atau CODE yang disarankan |
| `GET` dan `POST /api/bc/sheet/atur` | link dan tab |
| `POST /api/bc/sheet/ulang` | meminta sheet dibaca ulang |
| `GET /api/bc/sheet/pelajaran?sesudah=…` | bahan belajar, per halaman |

Jawaban `POST /api/bc/kotak` juga membawa ringkasannya (`sheet`), jadi HP tahu ada yang berubah tanpa bertanya terus.

Kodenya: `core/sheet` (bentuk data, salinan, belajar, kalimat pemberitahuan; tanpa Android), `data/sheet` (`SheetChecker`, `ChatFinder`, `SheetTeacher`), `service/ChatOpener` dan `service/WatchNotice`, `ui/screens/sheet`.
Contoh jawaban servernya untuk tes ada di `app/src/sharedTest/resources/sheet` (data fiktif): `pantau.json` dari website v291127, `cek.json` dari website v271818.
