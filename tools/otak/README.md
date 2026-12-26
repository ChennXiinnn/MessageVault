# Otak asisten: menyiapkan modelnya

Penjelasan untuk pengguna ada di [docs/OTAK_ASISTEN.md](../../docs/OTAK_ASISTEN.md). Di sini cara membuatnya lagi.

| Berkas | Untuk apa |
|---|---|
| `otak.json` | Otak yang dibagikan: nama, keterangan, kebutuhan memori, halaman unduhan, sumber model, dan sidiknya |
| `potong.py` | Memotong model menjadi berkas `.otak` dan menulis bloknya untuk `app/src/main/resources/otak/daftar.txt`; `--periksa` mencocokkan berkas yang sudah jadi |
| `terbit.py` | Memastikan semua bagian di `daftar.txt` sudah terbit di halaman unduhannya (dipakai *Build APK* sebelum merilis) |
| `rilis.md` | Tulisan di halaman unduhan otaknya |
| `pakai.txt`, `ambil.py` | Mesin (llama.cpp) yang dipakai rilis, dan cara mengambil serta memeriksanya |
| `soal.jsonl`, `ujian.tsv`, `banding.py` | Soal persis seperti yang disusun aplikasinya, jawaban yang diterima, dan penilainya |
| `kosakata.py`, `rampingkan.py` | Membuat Otak ringan: memilih token yang dipertahankan, lalu membuang sisanya dari model |
| `soal.py`, `uji_model.py`, `bandingkan.py` | Uji lama: obrolan bebas untuk dibaca sendiri, dan perbandingan model sebelum dan sesudah dirampingkan |

## Mengganti atau menambah otak

1. Tambahkan bloknya di `otak.json`. Bila isinya berubah, pakai halaman unduhan baru (`otak-2`), karena versi aplikasi yang lama masih menunjuk ke yang lama.
2. Push ke branch `uji/otak`. Modelnya diambil, sidiknya dicocokkan, dipotong, dan ditaruh di rilis **draft**. Dengan `[uji]` di pesan commit, jawabannya juga dinilai.
3. Salin blok dari catatannya (`otak-<sha>-daftar-*.txt` di rilis `ci-log`) ke `daftar.txt`.
4. Bila bentuk percakapannya berbeda, sesuaikan `core/otak/OtakPrompt.kt`.
5. Terbitkan rilis otaknya, baru push ke `main`. *Build APK* menolak merilis bila ada bagian yang belum terbit.

## Mengganti mesin

1. Ubah `app/src/main/cpp` (versi llama.cpp ada di `CMakeLists.txt`), lalu push ke branch `uji/mesin`.
2. Salin baris `mesin ...` dari log ke `pakai.txt`.

Uji cepatnya: jalankan *Build APK* di branch itu, lalu push ke `uji/obrol1` (workflow *Uji otak asisten*).
