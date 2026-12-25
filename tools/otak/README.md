# Otak bawaan: menyiapkan dan menanam model bahasa

Penjelasan untuk pengguna ada di [docs/OTAK_BAWAAN.md](../../docs/OTAK_BAWAAN.md). Di sini cara membuatnya lagi.

| Berkas | Untuk apa |
|---|---|
| `pakai.txt` | Model dan mesin yang dipakai rilis: nama lampiran di Release draft `otak`, sidik SHA-256, dan ukurannya |
| `ambil.py` | Mengambil keduanya menurut `pakai.txt` dan memeriksa sidiknya (dipakai *Build APK*) |
| `tanam.py` | Menanam modelnya ke APK tanpa dimampatkan dan sejajar; `--periksa` memastikan isinya utuh |
| `kosakata.py`, `rampingkan.py` | Memilih token yang dipertahankan, lalu membuang sisanya dari model |
| `soal.py`, `uji_model.py`, `bandingkan.py` | Soal berbahasa Indonesia dan perbandingan kandidat modelnya |

## Mengganti model

1. Ubah asalnya di `.github/workflows/otak.yml`, lalu push ke branch `uji/otak`. Hasilnya diuji dan disimpan di Release draft `otak`.
2. Salin baris `model ...` dari log ke `pakai.txt`. Ukurannya harus membuat APK tetap di bawah 2 GB.
3. Bila bentuk percakapannya berbeda, sesuaikan `core/otak/OtakPrompt.kt`.

## Mengganti mesin

1. Ubah `app/src/main/cpp` (versi llama.cpp ada di `CMakeLists.txt`), lalu push ke branch `uji/mesin`.
2. Salin baris `mesin ...` dari log ke `pakai.txt`.

Uji cepatnya: jalankan *Build APK* di branch itu, lalu push ke `uji/obrol1` (workflow *Uji otak bawaan*).
