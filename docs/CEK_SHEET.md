# Cek sheet (sejak 3.2.0)

Laporan dari grup WhatsApp dibandingkan dengan **Google Sheet Base Control**, dan yang belum beres ditulis satu per satu. Sheet itu acuannya. Aplikasi dan website **tidak pernah menulis ke
sheet**: yang kurang disalin, lalu Anda yang menempelnya.

## Yang diperiksa

| Tulisan | Artinya |
|---|---|
| **Salah Ready** | Di sheet sudah RFU, padahal sesudah jam itu grup masih mengabarkan unitnya BD atau CONTINUE. HP juga memberi notifikasi |
| **Mungkin sudah Ready** | Ada kabar siap dari driver, laporan mekaniknya belum ada |
| **Belum di-Ready-kan** | Unitnya sudah RFU menurut grup, barisnya masih BD atau CONTINUE |
| **Belum diinput** | Laporannya ada di grup, barisnya belum ada di sheet |
| **Belum dibawa ke hari ini** | Unit yang masih BD belum punya baris lanjutan di tanggal baru |
| **Jam stop kosong**, **isian kosong** | BD STOP, HM, lokasi, atau man power belum ditulis |
| **Jamnya tidak masuk akal**, **baris ganda**, **tanggal** | BD STOP sebelum BD START, dua baris untuk kejadian yang sama, tanggal yang tidak cocok dengan jamnya |

Tiap temuan menyebut alasannya, dan baris yang sudah ada menyebut nomor barisnya.

## Memakainya

1. **Lainnya → Cek sheet** (paling atas), ⋮ di halaman Laporan, atau ketuk barisnya di Beranda. Isi sheetnya sendiri ada di menu [Laporan](LAPORAN_SHEET.md).
2. **Salin baris**, lalu tempel di sel yang disebut (kolom UNIT). Sel berformula sengaja dikosongkan supaya rumusnya tidak tertimpa. Untuk Salah Ready dan isian kosong, bagian yang perlu saja yang disalin.
3. Kalau temuannya keliru: **Abaikan**, **Memang sudah Ready**, atau **Baris ini laporannya**. Jawabannya diingat, dan bisa diurungkan.

Major Component yang disarankan bisa diganti dari daftar resminya sebelum disalin. Asisten juga menjawabnya: "apa yang belum diinput?", "unit mana yang salah ready?", "DT 901 sudah diinput belum?".

## Link dan nama tab

*Cek sheet → Pengaturan*: tempel link sheet, lalu pilih **ikut bulan** (tab DESEMBER, JANUARI, dan seterusnya dicari sendiri) atau satu tab tetap. Berlaku juga di website, karena disimpan di server.

## Syaratnya

- Website laporan BD versi 26 Desember 2026 atau lebih baru, dan jembatan sheet-nya sudah dipasang di Google (petunjuknya di *Cek sheet → Pengaturan* di website).
- HP tersambung lewat *Kirim ke Base Control* dengan akun Base Control atau admin. Sambungan dari versi sebelum 3.2.0 perlu **masuk sekali lagi**, karena izinnya bertambah.

## Belajar dari sheet

Tiap setengah jam (selagi aplikasinya berjalan) dan saat dibuka, baris sheet yang baru dipelajari: unit, HM terakhir, lokasi, komponen yang dipilih untuk tiap problem, dan man power. Pesan grup yang tadinya diragukan
tetapi barisnya memang ada di sheet dianggap laporan, jadi pesan seperti itu berikutnya langsung dikenali. Sekali seminggu semuanya dibaca ulang, supaya baris yang dibetulkan di sheet ikut dibetulkan di sini.

## Keamanan

- Yang dihubungi hanya server Base Control Anda; aplikasi ini tidak pernah membuka Google Sheet sendiri. Tombol *Buka sheet* memakai aplikasi Google Sheets atau peramban HP.
- Hasil cek dan yang dipelajari berisi nama unit dan karyawan, jadi disimpan terenkripsi, tidak ikut cadangan, dan terhapus saat *Putuskan* atau *Hapus seluruh arsip*.

## Untuk pengembang

| Rute | Dipakai untuk |
|---|---|
| `GET /api/bc/sheet/cek` | hasil cek |
| `POST /api/bc/sheet/jawab` `{ id, jawab }` | `abai`, `ikut`, `sama`, atau `urung` |
| `POST /api/bc/sheet/pilih` `{ no, komponen, code }` | mengganti komponen atau CODE yang disarankan |
| `GET` dan `POST /api/bc/sheet/atur` | link dan tab |
| `POST /api/bc/sheet/ulang` | meminta sheet dibaca ulang |
| `GET /api/bc/sheet/pelajaran?sesudah=…` | bahan belajar, per halaman |

Jawaban `POST /api/bc/kotak` juga membawa ringkasannya (`sheet`), jadi HP tahu ada yang berubah tanpa bertanya terus.

Kodenya: `core/sheet` (bentuk data, salinan, belajar; tanpa Android), `data/sheet` (`SheetChecker`, `SheetTeacher`), `ui/screens/sheet`. Contoh jawaban servernya untuk tes ada di
`app/src/sharedTest/resources/sheet` (data fiktif).
