# Kirim ke Base Control (sejak 2.3.0)

Laporan yang masuk di HP langsung muncul di alat Base Control di komputer kantor, tanpa salin-tempel. **Mati sampai Anda menyambungkannya sendiri.**

## Menyambungkan

1. **Lainnya → Kirim ke Base Control.**
2. Isi alamat server (sama dengan yang dibuka di browser untuk alatnya), ID karyawan atau nomor HP, dan password.
3. Centang persetujuannya, lalu **Sambungkan**.

Yang bisa mengirim hanya akun berperan Base Control atau admin. Laporan sejak awal shift sebelumnya langsung menyusul; yang lebih lama tidak, supaya alatnya tidak
penuh laporan shift yang sudah lewat.

## Yang dikirim

| Dikirim | Tidak pernah dikirim |
|---|---|
| Laporan dari grup yang **Anda pilih**: teks siap tempel, pesan aslinya bila berbeda, jam, nama grup, dan nama pengirim seperti di notifikasi (nomornya, bila belum ada di kontak) | Obrolan, info operasional, dan semua yang ada di *Disaring* |
| Unit, status, dan alasan bacaannya | Chat pribadi dan grup yang tidak dipilih |
| Pembatalan, bila laporannya Anda hapus atau ditarik pengirimnya | Foto, arsip pesan, pelajaran asisten, dan pengetahuan Base Control |

- Laporan yang **perlu dicek** ikut dikirim dengan tanda itu (sejak 3.1.0), dan websitenya memastikan sekali lagi. Matikan *Ikutkan yang perlu dicek* bila ingin menjawab pertanyaannya di HP dulu.
- Laporan yang **sudah Anda salin** di HP tetap dikirim (sejak 3.1.0). Yang disalin sebelum memasang versi itu tidak ikut, karena barisnya sudah ada di sheet.
- **Kabar unit** ikut dikirim: "otw workshop", "sudah tiba di workshop", dan "lanjut produksi" untuk unit yang memang sedang BD (sejak 3.1.0).
- Selama ada pesan grup yang masuk, HP menghubungi servernya paling sering sekali dalam 10 menit walaupun tidak ada laporan baru, supaya di website terlihat HP-nya masih jalan.
- Yang Anda betulkan atau hapus di HP ikut berubah di alatnya, selama tiga hari.
- Laporan yang sudah sampai bertanda **Terkirim ke Base Control** dan tidak ikut *Salin semua*. Sesudah kartunya disalin ke sheet di komputer, laporannya pindah ke *Sudah disalin*.

## Apakah sudah tersambung?

Sejak 3.1.0 keadaannya selalu tertulis di **Beranda**, di bawah *Membaca otomatis*:

| Tulisan | Artinya |
|---|---|
| **Belum tersambung ke website** | Laporan baru ada di HP ini saja. Ketuk untuk menyambungkan, cukup sekali. Silang menyembunyikannya bila HP-nya memang tidak dipakai bersama website itu. |
| **Tersambung ke website** · 12 laporan sampai dalam 24 jam | Laporan baru langsung dikirim. |
| **Kiriman ke website dijeda** | *Jeda dulu* masih menyala. |
| **Kirim ke Base Control: …** | Ada yang menahannya; sebabnya di tabel berikut. |

Sambungan dari versi sebelumnya tetap berlaku sesudah memperbarui aplikasi; tidak perlu masuk lagi.

## Bila tidak terkirim

Laporannya tidak hilang: tetap ada di HP, tetap bisa disalin, dan dikirim begitu bisa. Penyebabnya tertulis di halaman ini dan di Beranda.

| Tulisan | Artinya | Dicoba lagi |
|---|---|---|
| Menunggu internet | HP tidak tersambung | sendiri, begitu ada internet |
| Server sedang bermasalah | server menjawab galat | sendiri, dengan jeda yang makin panjang |
| Sambungannya tidak aman, atau yang menjawab bukan server Base Control | biasanya Wi-Fi yang meminta masuk dulu | sendiri |
| Server belum siap menerima | akunnya benar, kotak masuknya belum dipasang di server | saat ada laporan baru, saat aplikasi dibuka, atau tiap 6 jam |
| Perlu masuk lagi | masa berlakunya habis atau dicabut | **tidak**; tulis password sekali lagi |
| Akunnya tidak boleh mengirim | perannya bukan Base Control atau admin | **tidak**; masuk dengan akun lain |

HP yang menghemat baterai bisa menunda kiriman saat layar mati. Setel baterai MessageVault ke **Tanpa batasan**, seperti untuk membaca notifikasinya.

## Keamanan

- Selalu `https` dengan sertifikat yang dikenal Android; pengalihan ke alamat lain tidak diikuti. `http` hanya untuk HP itu sendiri (server tiruan saat pengujian).
- Password dipakai sekali untuk masuk dan tidak disimpan. Yang disimpan (terenkripsi, AES-GCM dan Android Keystore) hanya token khusus HP ini. Token itu bisa **mengirim laporan** dan, sejak 3.2.0, membuka
  [Cek laporan](PANTAUAN.md); tidak bisa membuka laporan orang lain, akun, atau bagian lain di server. Persetujuannya ditulis di halaman sambungannya sebelum masuk.
- Alamat, token, dan catatan kirimannya tidak ikut cadangan `.mvbak` maupun aplikasi yang dibagikan.
- **Putuskan** menghapus token itu di HP dan di server. **Hapus seluruh arsip** juga memutuskannya.
- Satu-satunya berkas yang membuka sambungan adalah `data/net/BaseControlClient.kt`. `NetworkGuardTest` menggagalkan build bila ada berkas lain yang melakukannya, dan rilis dibatalkan bila daftar
  izin APK-nya tidak persis seperti yang tertulis di [README](../README.md#izin-aplikasi).

## Kontrak dengan server

| Rute | Dipakai untuk |
|---|---|
| `POST /api/login` `{ id, password, perangkat }` | masuk sekali; sesinya hanya dipakai untuk meminta token HP ini |
| `POST /api/kirim-token` `{ sheet: true }` | token HP ini, untuk mengirim, menu Laporan, dan Cek laporan. Server lama menjawab tanpa `sheet`: tokennya hanya bisa mengirim |
| `POST /api/bc/kotak` (`Authorization: Bearer <token kirim>`) | mengirim laporan; `pesan` kosong hanya memeriksa kesiapannya |
| `POST /api/logout` | saat *Putuskan* |

Rute yang hanya membaca atau menjawab temuan (`/api/bc/pantau`, `/api/bc/rfu`, `/api/bc/semua`, `/api/bc/cari`, `/api/bc/kotak/cek`, `/api/bc/kotak/jawab`, `/api/bc/sheet/…`) ada di [PANTAUAN.md](PANTAUAN.md)
dan [LAPORAN_SHEET.md](LAPORAN_SHEET.md). Semuanya memakai token yang sama, dan hanya bila tokennya juga boleh membaca sheet.

```json
{
  "versi": 1,
  "aplikasi": "MessageVault 2.3.0",
  "pesan": [
    { "id": "mv-<32 heks>", "waktu": 1796257200000, "pengirim": "Tono", "grup": "Grup BD Contoh", "teks": "EX-950 BD radio mati", "asli": "Exa 950 BD radio mati",
      "hasil": "laporan", "status": "BD", "unit": ["EX-950"], "alasan": ["unit EX-950"] },
    { "id": "mv-<32 heks>", "hasil": "batal" }
  ]
}
```

- `id` dihitung dari grup, pengirim, menit kirim, dan isi pesannya, jadi tetap sama saat dikirim ulang. HP lain yang membaca pesan yang sama menghasilkan `id` yang sama bila nama pengirim dan grupnya
  tampil sama di sana.
- `hasil`: `laporan`, `cek` (perlu dicek), atau `batal`. `asli` hanya ada bila berbeda dari `teks`. Paling banyak 50 pesan sekali kirim (server menerima sampai 100) dan 4.000 karakter per teks.
- Jawaban 200: `{ "diterima", "sudah_ada", "diperbarui", "dibatalkan", "ditolak": [{ "id", "galat" }], "diambil": ["mv-…"], "habis" }`. `diambil` = kartunya sudah disalin ke sheet (dan isinya tidak berubah lagi sesudah itu); `habis` (boleh tidak
  ada) = masa berlaku token yang diperpanjang.
- 401 dan 403 menghentikan kiriman sampai pengguna masuk lagi. 404 berbentuk JSON berarti rutenya belum dipasang.

Kodenya: `core/send` (bentuk kiriman dan penentuan apa yang perlu dikirim, tanpa Android), `data/net` (sambungan), `data/send` (penyimpanan terenkripsi dan pengirim), `ui/screens/send`.
Server tiruannya untuk tes: `app/src/sharedTest/…/KotakTiruan.kt`.
