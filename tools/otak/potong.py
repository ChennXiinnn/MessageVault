#!/usr/bin/env python3
"""
Memotong satu model menjadi berkas-berkas bagian otak (.otak) yang diterima aplikasinya, dan menulis bloknya untuk
app/src/main/resources/otak/daftar.txt.

  potong.py <nama di otak.json> <model.gguf> <folder>    memotong; folder "-" = hanya menghitung sidiknya
  potong.py --periksa <berkas .otak> ...                 menyatukan lagi di ingatan dan mencocokkan sidiknya dengan daftar.txt

Bentuk tiap berkas: kepala 4096 bita berupa tulisan biasa (OtakPart.kt), lalu isinya apa adanya. Berkas yang dibagikan dari HP persis sama dengan
yang diterbitkan.
"""
import hashlib
import json
import os
import pathlib
import sys

SINI = pathlib.Path(__file__).resolve().parent
DAFTAR = SINI.parent.parent / "app/src/main/resources/otak/daftar.txt"
KEPALA = 4096
BAGIAN = 512 * 1024 * 1024


def kepala(o, ke, dari, ukuran, sidik):
    teks = (
        f"MVOTAK1\notak={o['id']}\nbagian={ke}\ndari={dari}\nukuran={ukuran}\nsidik={sidik}\n\n"
        f"Bagian {ke} dari {dari} untuk {o['judul']}, otak asisten MessageVault.\n"
        f"Buka MessageVault > Lainnya > Otak asisten > Pasang dari berkas, lalu pilih semua bagiannya.\n{o['asal']}\n"
    )
    b = teks.encode()
    if len(b) > KEPALA:
        sys.exit("kepalanya terlalu panjang")
    return b + b"\0" * (KEPALA - len(b))


def potongan(f, mulai, panjang):
    f.seek(mulai)
    while panjang > 0:
        b = f.read(min(1 << 22, panjang))
        if not b:
            sys.exit("berkasnya terpotong")
        panjang -= len(b)
        yield b


def potong(nama, model, folder):
    o = next(x for x in json.loads((SINI / "otak.json").read_text(encoding="utf-8")) if x["id"] == nama)
    ukuran = os.path.getsize(model)
    dari = -(-ukuran // BAGIAN)
    sidik = []
    with open(model, "rb") as f:
        if f.read(4) != b"GGUF":
            sys.exit("bukan model GGUF")
        for ke in range(1, dari + 1):
            h = hashlib.sha256()
            for b in potongan(f, (ke - 1) * BAGIAN, min(BAGIAN, ukuran - (ke - 1) * BAGIAN)):
                h.update(b)
            sidik.append(h.hexdigest())
        if folder != "-":
            keluar = pathlib.Path(folder)
            keluar.mkdir(parents=True, exist_ok=True)
            for ke in range(1, dari + 1):
                with open(keluar / f"MessageVault-otak-{nama}-{ke}-dari-{dari}.otak", "wb") as t:
                    t.write(kepala(o, ke, dari, ukuran, sidik[ke - 1]))
                    for b in potongan(f, (ke - 1) * BAGIAN, min(BAGIAN, ukuran - (ke - 1) * BAGIAN)):
                        t.write(b)
    print(f"[{nama}]")
    for kunci in ("judul", "untuk", "asal", "memori", "kerja", "lancar", "halaman"):
        print(f"{kunci} = {o.get(kunci, '')}".rstrip())
    print(f"ukuran = {ukuran}\nbagian_ukuran = {BAGIAN}")
    for s in sidik:
        print(f"bagian = {s}")


def periksa(berkas):
    daftar = {}
    for baris in DAFTAR.read_text(encoding="utf-8").splitlines():
        if baris.startswith("["):
            ini = daftar.setdefault(baris.strip("[] "), [])
        elif baris.startswith("bagian ="):
            ini.append(baris.split("=")[1].strip())
    ada = {}
    for b in berkas:
        with open(b, "rb") as f:
            isi = dict(x.split("=", 1) for x in f.read(KEPALA).split(b"\n\n")[0].decode().splitlines()[1:])
            h = hashlib.sha256()
            while x := f.read(1 << 22):
                h.update(x)
        nama, ke, dari = isi["otak"], int(isi["bagian"]), int(isi["dari"])
        if dari != len(daftar[nama]) or h.hexdigest() != daftar[nama][ke - 1]:
            sys.exit(f"{b}: isinya tidak sama dengan daftar.txt")
        ada.setdefault(nama, set()).add(ke)
    for nama, bagian in ada.items():
        if len(bagian) != len(daftar[nama]):
            sys.exit(f"{nama}: baru {len(bagian)} dari {len(daftar[nama])} bagian")
        print(f"{nama}: {len(bagian)} bagian lengkap, sidiknya cocok")


if __name__ == "__main__":
    if sys.argv[1] == "--periksa":
        periksa(sys.argv[2:])
    else:
        potong(*sys.argv[1:4])
