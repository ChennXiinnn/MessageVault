# Laporan: isi Google Sheet (sejak 3.3.0)

Menu **Laporan** menampilkan isi **Google Sheet Base Control** untuk tanggal terbaru, urut dan lengkap seperti di sheet, dan berubah sendiri. Hanya untuk dilihat: aplikasi dan website
**tidak pernah menulis ke sheet**.

Untuk keadaan tiap unit dan yang belum diinput, buka **Cek laporan** di sebelah kanan Asisten ([PANTAUAN.md](PANTAUAN.md)); laporan grupnya satu per satu ada di tombol **Pesan grup** di sana
([PENYARING_BD.md](PENYARING_BD.md)). *Pesan* (arsip) ada di **Lainnya**, paling atas, dan di gambar balon di Beranda.

## Yang tampil

- Hanya baris yang kolom **TANGGAL**-nya tanggal terbaru yang dibuat di sheet. Bukan mengikuti jam: selama belum ada unit di tanggal baru, tanggal sebelumnya tetap tampil, dan begitu
  tanggal baru ditulis, hanya baris itu yang tampil.
- Unit yang **BD DATE**-nya lama ikut tampil bila barisnya bertanggal baru. BD kemarin yang belum ditulis lagi di tanggal baru tidak tampil di sini; itu ditunjukkan [Cek laporan](PANTAUAN.md).
- Urutannya nomor baris di sheet, dan tidak bisa diubah.
- **TOTAL BD** unit yang masih CONTINUE dihitung di HP, karena rumus di sheet menjadi minus sesudah tengah malam. Kolom lainnya apa adanya.
- Baris di antaranya yang tidak ikut tampil karena TANGGAL atau UNIT-nya salah ketik disebut di atas daftarnya.

## Memakainya

1. Tab **Semua · BD · CONTINUE · RFU**, dengan jumlahnya masing-masing.
2. **Saring** (gambar corong), atau ketuk judul kolom di tabel: isi tiap kolom dicentang seperti filter di sheet. Yang dimatikan tetap mati, dan nilai yang baru muncul tetap tampil;
   *Kosongkan* lalu centang beberapa = hanya itu. MAN POWER dipilih per nama, TOTAL BD per rentang jam. Gambar mata menyembunyikan kolomnya. Pilihannya diingat.
3. **Tabel** seperti di sheet (nomor baris dan UNIT tetap terlihat saat digeser) atau **kartu**. Ketuk barisnya untuk semua isiannya dan tombol ke baris itu di Google Sheet.
4. Ketuk **tanggalnya** untuk melihat tanggal sebelumnya, sampai 31 hari.

Yang baru berubah menyala beberapa detik. Tanpa sinyal, isi terakhirnya tetap tampil dengan jam terakhir terbaca.

## Secepat apa

Selama halamannya terbuka, HP bertanya ke website tiap 5 detik; jawabannya pendek bila tidak ada yang berubah. Websitenya sendiri menerima isi sheet dari jembatan di akun Google Base
Control, biasanya kurang dari satu menit sesudah diketik. Halaman yang tidak terbuka tidak bertanya apa-apa.

## Syaratnya

- Website laporan BD versi 28 Desember 2026 atau lebih baru, dengan jembatan sheet yang sudah *Tersambung* (sama dengan Cek laporan).
- HP tersambung lewat *Kirim ke Base Control*. Sambungan yang sudah boleh membuka Cek laporan (dulu Pantauan atau Cek sheet) tidak perlu masuk lagi.

## Keamanan

Yang dihubungi hanya server Base Control Anda. Isi terakhirnya berisi nama unit dan karyawan, jadi disimpan terenkripsi, tidak ikut cadangan, dan terhapus saat *Putuskan* atau *Hapus
seluruh arsip*.

## Untuk pengembang

`GET /api/bc/sheet/laporan?v=…&tanggal=dd/mm/yyyy` (tanggal kosong = terbaru):

| Isi | Artinya |
|---|---|
| `v` | penanda isi; dikirim lagi di permintaan berikutnya |
| `sama: true`, `atur` | tidak ada yang berubah sejak `v` |
| `tanggal`, `baru` | tanggal yang ditampilkan dan tanggal terbaru di sheet |
| `kolom`, `baris: [[nomor, isi kolom A, [23 sel]]]` | seperti di sheet, urut nomornya |
| `jalan: { nomor: [mulai di baris itu, mulai BD-nya] }` | yang belum RFU, dalam milidetik |
| `lain`, `tolak` | baris di antaranya yang TANGGAL-nya lain atau UNIT-nya bukan kode unit |

`?daftar=1` menjawab `{ hari: [[tanggal, jumlah baris]] }`.

Kodenya: `core/sheet/SheetDay.kt` (bentuk data dan saringan; tanpa Android), `data/sheet/SheetBook.kt` (mengambil dan menyimpan), `ui/screens/sheet/SheetBookScreen.kt` dan
`SheetBookSheets.kt`. `app/src/sharedTest/resources/sheet/laporan-saring.json` berisi hasil saringan yang dihitung kode websitenya; `SheetDayTest` memastikan HP memberi hasil yang sama.
