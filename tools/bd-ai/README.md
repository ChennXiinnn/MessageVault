# AI Penyaring BD

Alat untuk melatih dan menguji model kecil yang membedakan laporan (BD, Continue, RFU, running, service, greasing) dari info
operasional, keselamatan, permintaan, dan obrolan. Modelnya ikut di aplikasi sebagai `app/src/main/resources/bd_ai/model.bin`
dan dibaca `BdBrain.kt`.

| Berkas | Isi |
|---|---|
| `buat_data.py` | Merakit kalimat latihan dari kosakata umum. **Tidak boleh berisi pesan, nama, atau nomor unit asli.** |
| `Alat.kt` | Membaca ciri pesan dengan kode yang sama persis dengan di HP (`BdFeatures`, `BdLexicon`), dan menguji penyaring lengkap |
| `latih.py` | Melatih (numpy + scipy), menyimpan bobot int8, dan menulis contoh nilai untuk tes Kotlin |
| `uji_manual.tsv` | Soal ujian tulisan tangan, terpisah dari generator. Nomor unit dan telepon fiktif |
| `buat_isian.py` | Merakit kalimat dengan tanda peran tiap potongannya (problem, tindakan, lokasi, mekanik, part yang ditunggu, operator) untuk pembaca isian `BdTagger` |
| `latih_isian.c` | Melatih pembaca isian (rantai CRF, bobot int8) → `app/src/main/resources/bd_ai/isian.bin` |
| `buat_ujian.py` | Menyiapkan soal ujian dan kalimat penahan untuk belajar di HP (`ujian.tsv`, `latihan.tsv`) |

## Melatih ulang

Butuh Python 3 (numpy, scipy), JDK 17, dan kompiler Kotlin.

```bash
kotlinc app/src/main/java/com/messagevault/app/core/bd/*.kt tools/bd-ai/Alat.kt -d /tmp/alat
ALAT="java -cp /tmp/alat:app/src/main/resources:$KOTLIN_STDLIB_JAR AlatKt"
python3 tools/bd-ai/latih.py --alat "$ALAT" --n 800000 --epoch 7   # ±10 menit
$ALAT uji tools/bd-ai/uji_manual.tsv                               # penyaring lengkap: aturan + AI
```

Pembaca isian:

```bash
python3 tools/bd-ai/buat_isian.py 120000 1 > latih.tsv && python3 tools/bd-ai/buat_isian.py 4000 2 > uji.tsv
$ALAT isian latih.tsv latih.bin && $ALAT isian uji.tsv uji.bin
gcc -O3 -march=native -ffast-math tools/bd-ai/latih_isian.c -o /tmp/latih_isian -lm
/tmp/latih_isian latih.bin uji.bin app/src/main/resources/bd_ai/isian.bin
python3 tools/bd-ai/buat_ujian.py        # ulangi bila uji_manual.tsv berubah
```

Setelah model, ciri, atau aturan gabungannya berubah:

1. naikkan `BdBrain.VERSION`, supaya laporan yang belum diputuskan dinilai ulang sekali di HP;
2. jalankan `./gradlew testDebugUnitTest`. `BdAiTest` memastikan angka di Kotlin sama dengan pelatihnya dan tidak ada laporan di
   `uji_manual.tsv` yang hilang.

Cara menambah kemampuan: tambahkan pola kalimatnya di `buat_data.py` (bukan pesan aslinya), tulis soal ujian yang berbeda di
`uji_manual.tsv`, lalu latih ulang.
