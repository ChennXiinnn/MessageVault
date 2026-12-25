# Pengetahuan Base Control (sejak 2.1.0)

Berkas yang Anda masukkan sendiri membuat asisten mengenal unit, orang, lokasi, dan ketentuan di tempat Anda bekerja. Berkas itu berisi nama karyawan
dan daftar unit, jadi **tidak ada di repositori ini** dan tidak pernah keluar dari HP.

## Memasukkan berkasnya

1. Simpan berkasnya (`.json`) di HP, mis. di Download.
2. **Asisten → Pengetahuan Base Control → Pilih berkas**.
3. Halamannya menulis isinya: jumlah unit, orang, lokasi, komponen, dan kasus log beserta tanggal terakhirnya.

Memasukkan berkas baru menggantikan yang lama; pilihan yang sudah Anda ajarkan tetap. **Hapus** menghilangkannya dari HP.

Data disimpan terenkripsi (AES-256-GCM, kunci di Android Keystore) di penyimpanan privat aplikasi, tidak ikut cadangan `.mvbak`, dan ikut terhapus oleh *Hapus
seluruh arsip*.

## Dipakai untuk apa

| Di lembar laporan | Yang dilakukan |
|---|---|
| **Unit** | Kode yang tidak ada di daftar diberi tanda beserta unit yang paling mungkin (nomor sama, jenis sekeluarga, HM terdekat). Sejak 2.1.1 daftar ini juga dipakai untuk memastikan unit yang salah ketik atau hanya ditulis nomornya: [cara menilainya](PENYARING_BD.md) |
| **Lokasi** | Tulisan baku di Base Control, mis. "ce3" → CE 3. Angkanya tidak pernah diubah |
| **Mekanik** | Nama panggilan dicocokkan ke nama resmi. Nama kembar **tidak dipilihkan**: Anda yang memilih orangnya, lalu pilihan itu diingat. Pengawas, admin, dan driver diberi tanda *bukan mekanik* dan tidak masuk baris Man Power |
| **Saran untuk Base Control** | Major Component, Sub Component, Reason, dan Code dengan ejaan ketentuan, tingkat keyakinan, alasannya, contoh kasus di log, dan kemungkinan lain |

Semuanya **saran**. Teks laporan yang disalin tetap pesan aslinya, dan tidak ada isian yang diganti diam-diam. *Salin saran* menyalin sarannya saja.

Di **Tanya asisten**: "komponen untuk rem blong?", "komponen DT 901?", "siapa Dimas?".

## Cara sarannya dibuat

1. **Yang sudah Anda tentukan** untuk laporan serupa selalu menang (dari berkasnya, dan dari pilihan Anda di aplikasi).
2. **Kasus di log.** Model kecil (regresi softmax di atas kata, potongan huruf, dan aturan yang cocok) dilatih di HP dari kasus log dan pilihan Anda, beberapa detik saat
   halamannya pertama dibuka. Tidak ada bobot yang dikirim dari mana pun.
3. **Aturan di berkasnya**: AIR CONDITIONING hanya bila laporannya cuma AC; kebanyakan penambahan cairan menjadi TOP UP; kerusakan tidak disarankan sebagai PREVENTIVE
   MAINTENANCE; Sub Component dan Reason dibaca dari bagian laporan yang membuat komponennya dipilih.

Tingkat keyakinan **Tinggi** berarti siap diinput; **Sedang** dan **Rendah** perlu Anda konfirmasi.

## Hasil uji

Dilatih dengan kasus sampai 24 November, diuji pada 593 kasus Desember yang belum pernah ada (data asli, diuji lokal, tidak disimpan di repo ini):

| | Tepat di pilihan pertama | Ada di tiga teratas |
|---|---|---|
| Major Component, kerusakan saja (457 kasus) | 79% | 90% |
| Major Component, semua | 83% | 92% |
| Code | 94% | – |

Saran berkeyakinan **Tinggi** (77% dari semua kasus) tepat 92%. Sub Component dan Reason tidak bisa diukur, karena log tidak punya kolomnya. Kode log sendiri tidak selalu
seragam untuk problem yang sama, jadi angka 100% memang tidak mungkin.

## Bentuk berkas

Sama dengan `data.json` alat Base Control (`units`, `manpower`, `locations`, `logIndex`, `days`), ditambah:

| Bagian | Isi |
|---|---|
| `ketentuan.majors`, `subs`, `groupOf`, `reasons`, `codes` | Daftar resmi dan kelompoknya |
| `ketentuan.rules`, `reasonWords`, `synonyms`, `decisions` | Aturan kata → komponen, kata → Reason, kata yang disamakan, dan komponen yang sudah ditentukan |
| `alias`, `typeSection` | Nama panggilan yang dikenal; jenis unit → regu mekaniknya |

Berkas tanpa `ketentuan` tetap bisa dipakai untuk unit, lokasi, dan nama, tanpa saran komponen. Contoh lengkap dengan data fiktif: `app/src/test/resources/pengetahuan-uji.json`.
