#!/usr/bin/env python3
"""
Menanam model bahasa ke dalam APK sebagai assets/otak.gguf, tanpa dimampatkan dan sejajar 16 KB supaya bisa dipetakan langsung dari berkas APK
(tidak ada salinan kedua di penyimpanan HP). Berkas lain di APK disalin apa adanya. Tanda tangan lamanya dilepas; APK hasilnya harus
ditandatangani lagi dengan apksigner (--alignment-preserved true).

  tanam.py masuk.apk otak.gguf keluar.apk
  tanam.py --periksa jadi.apk otak.gguf      (letak dan isinya sesudah ditandatangani)
"""
import os
import struct
import sys
import zlib

NAMA = b"assets/otak.gguf"
SEJAJAR = 16384
POTONG = 1 << 22
BATAS = 2 * 1024**3 - 1024 * 1024  # satu lampiran rilis GitHub dan satu dokumen WhatsApp paling besar 2 GB


def akhir(f):
    """(letak EOCD, jumlah isi, ukuran daftar, letak daftar)"""
    f.seek(0, 2)
    n = f.tell()
    ekor = min(n, 22 + 0xFFFF)
    f.seek(n - ekor)
    b = f.read(ekor)
    i = b.rfind(b"PK\x05\x06")
    jumlah, ukuran, letak = struct.unpack("<HII", b[i + 10 : i + 20])
    return n - ekor + i, jumlah, ukuran, letak


def isi(f):
    """[(nama, metode, crc, ukuran mampat, ukuran, letak kepala, bita daftarnya)]"""
    _, jumlah, ukuran, letak = akhir(f)
    f.seek(letak)
    b = f.read(ukuran)
    i, hasil = 0, []
    for _ in range(jumlah):
        assert b[i : i + 4] == b"PK\x01\x02"
        metode, _, _, crc, mampat, asli, n, e, k = struct.unpack("<HHHIIIHHH", b[i + 10 : i + 34])
        kepala = struct.unpack("<I", b[i + 42 : i + 46])[0]
        hasil.append((b[i + 46 : i + 46 + n], metode, crc, mampat, asli, kepala, b[i : i + 46 + n + e + k]))
        i += 46 + n + e + k
    return hasil


def letak_isi(f, kepala):
    f.seek(kepala)
    b = f.read(30)
    assert b[:4] == b"PK\x03\x04"
    n, e = struct.unpack("<HH", b[26:30])
    return kepala + 30 + n + e


def salin(dari, ke, jumlah):
    while jumlah:
        b = dari.read(min(POTONG, jumlah))
        if not b:
            raise EOFError
        ke.write(b)
        jumlah -= len(b)


def tanam(masuk, model, keluar):
    crc, ukuran = 0, os.path.getsize(model)
    with open(model, "rb") as f:
        assert f.read(4) == b"GGUF", "bukan berkas GGUF"
        f.seek(0)
        while b := f.read(POTONG):
            crc = zlib.crc32(b, crc)
    with open(masuk, "rb") as a, open(keluar, "wb") as k:
        daftar = isi(a)
        assert all(d[0] != NAMA for d in daftar), "modelnya sudah ada"
        # Sampai akhir isi terakhir; blok tanda tangan yang lama ada sesudahnya.
        ujung = 0
        for _, metode, _, mampat, _, kepala, baris in daftar:
            habis = letak_isi(a, kepala) + mampat
            if struct.unpack("<H", baris[8:10])[0] & 8:  # ukuran ditulis lagi sesudah isinya
                a.seek(habis)
                habis += 16 if a.read(4) == b"PK\x07\x08" else 12
            ujung = max(ujung, habis)
        a.seek(0)
        salin(a, k, ujung)
        # Pengisi supaya isinya sejajar, dalam bentuk yang dikenal zipalign dan apksigner: 0xD935, panjang, kelipatan, lalu nol.
        awal = ujung + 30 + len(NAMA) + 6
        ekstra = struct.pack("<HHH", 0xD935, 2 + (-awal) % SEJAJAR, SEJAJAR) + bytes((-awal) % SEJAJAR)
        waktu = struct.pack("<HH", 0, (46 << 9) | (1 << 5) | 1)  # 1 Januari 2026, supaya hasilnya selalu sama
        k.write(b"PK\x03\x04" + struct.pack("<HHH", 10, 0, 0) + waktu + struct.pack("<IIIHH", crc, ukuran, ukuran, len(NAMA), len(ekstra)) + NAMA + ekstra)
        assert k.tell() % SEJAJAR == 0
        with open(model, "rb") as f:
            salin(f, k, ukuran)
        letak = k.tell()
        for d in daftar:
            k.write(d[6])
        k.write(b"PK\x01\x02" + struct.pack("<HHHH", 20, 10, 0, 0) + waktu + struct.pack("<IIIHHHHHII", crc, ukuran, ukuran, len(NAMA), 0, 0, 0, 0, 0, ujung) + NAMA)
        n = k.tell() - letak
        k.write(b"PK\x05\x06" + struct.pack("<HHHHIIH", 0, 0, len(daftar) + 1, len(daftar) + 1, n, letak, 0))
    print(f"{keluar}: {os.path.getsize(keluar):,} bita, modelnya di {ujung + 30 + len(NAMA) + len(ekstra):,}")


def periksa(apk, model):
    ukuran = os.path.getsize(apk)
    if ukuran > BATAS:
        sys.exit(f"APK-nya {ukuran:,} bita, melewati batas 2 GB")
    with open(apk, "rb") as f:
        d = next((d for d in isi(f) if d[0] == NAMA), None)
        if d is None:
            sys.exit("modelnya tidak ada di APK")
        letak = letak_isi(f, d[5])
        if d[1] != 0 or letak % 4096:
            sys.exit(f"modelnya tidak bisa dipetakan langsung: metode {d[1]}, letak {letak}")
        f.seek(letak)
        with open(model, "rb") as m:
            while b := m.read(POTONG):
                if f.read(len(b)) != b:
                    sys.exit("isi modelnya berubah")
            if m.tell() != d[4]:
                sys.exit("ukuran modelnya berubah")
    print(f"{apk}: {ukuran:,} bita, model utuh di {letak:,} (sejajar {letak & -letak:,})")


if __name__ == "__main__":
    if sys.argv[1] == "--periksa":
        periksa(sys.argv[2], sys.argv[3])
    else:
        tanam(*sys.argv[1:4])
