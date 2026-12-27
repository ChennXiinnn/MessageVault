#!/usr/bin/env python3
"""
Berkas otak untuk rilis. Tiap otak punya satu halaman unduhan ("halaman" di otak.json), yaitu rilis aplikasi yang pertama kali memakainya. Sebelum itu
bagian-bagiannya disimpan di Release draft ("draf") oleh workflow Siapkan otak.

  terbit.py --periksa [--rilis TAG]            semua bagian di daftar.txt bisa diunduh; yang halamannya TAG harus sudah lengkap di draftnya
  terbit.py --ambil FOLDER [--rilis TAG] [--otak NAMA]
                                               mengambil bagiannya (dari halamannya, atau dari draftnya bila belum terbit) dan mencocokkan sidiknya
  terbit.py --tulis                            daftar untuk catatan rilis, dengan tautan tiap bagian

Halaman yang sudah terbit dibuka tanpa token: persis yang dilihat orang yang mengunduh. Draftnya memerlukan GH_TOKEN.
"""
import argparse
import json
import os
import pathlib
import re
import subprocess
import sys

import potong

SINI = pathlib.Path(__file__).resolve().parent


class Otak:
    def __init__(self, nama):
        self.id, self.bagian, self.isi = nama, [], {}

    def siapkan(self):
        self.repo, self.tag = re.fullmatch(r"https://github\.com/([^/]+/[^/]+)/releases/tag/(.+)", self.isi["halaman"]).groups()
        self.draf = next(o["draf"] for o in json.loads((SINI / "otak.json").read_text(encoding="utf-8")) if o["id"] == self.id)
        n, satu, ukuran = len(self.bagian), int(self.isi["bagian_ukuran"]), int(self.isi["ukuran"])
        self.berkas = {f"MessageVault-otak-{self.id}-{i + 1}-dari-{n}.otak": min(satu, ukuran - i * satu) + potong.KEPALA for i in range(n)}
        return self


def baca():
    hasil = []
    for baris in potong.DAFTAR.read_text(encoding="utf-8").splitlines():
        baris = baris.strip()
        if baris.startswith("["):
            hasil.append(Otak(baris.strip("[]")))
        elif "=" in baris and not baris.startswith("#"):
            k, v = (x.strip() for x in baris.split("=", 1))
            if k == "bagian":
                hasil[-1].bagian.append(v)
            else:
                hasil[-1].isi[k] = v
    return [o.siapkan() for o in hasil if o.isi.get("halaman")]


def curl(alamat, *tambahan, token=False):
    kunci = ["-H", f"Authorization: Bearer {os.environ['GH_TOKEN']}"] if token else []
    return subprocess.run(["curl", "-fsSL", "--retry", "4", *kunci, *tambahan, alamat], check=True, capture_output=True).stdout


def terbit(o):
    """{nama: ukuran} di halaman publiknya; None bila halamannya belum ada."""
    try:
        return {a["name"]: a["size"] for a in json.loads(curl(f"https://api.github.com/repos/{o.repo}/releases/tags/{o.tag}"))["assets"]}
    except subprocess.CalledProcessError:
        return None


def simpanan(o):
    """{nama: (ukuran, nomor lampiran)} di draft penyimpanannya."""
    rilis = [r for r in json.loads(curl(f"https://api.github.com/repos/{o.repo}/releases?per_page=100", token=True)) if r["draft"] and r["tag_name"] == o.draf]
    return {a["name"]: (a["size"], a["id"]) for r in rilis for a in json.loads(curl(f"https://api.github.com/repos/{o.repo}/releases/{r['id']}/assets?per_page=100", token=True))}


def periksa(rilis):
    kurang = []
    for o in baca():
        ada = {n: u for n, (u, _) in simpanan(o).items()} if o.tag == rilis else terbit(o)
        tempat = f"draft {o.draf}" if o.tag == rilis else o.isi["halaman"]
        if ada is None:
            kurang.append(f"{o.id}: {tempat} belum ada")
            continue
        kurang += [f"{tempat}: {nama} {ada.get(nama, 'tidak ada')}, seharusnya {ukuran}" for nama, ukuran in o.berkas.items() if ada.get(nama) != ukuran]
        if o.tag != rilis and not kurang:
            print(f"{o.isi['judul']}: {len(o.berkas)} berkas sudah terbit di {tempat}")
    if kurang:
        sys.exit("\n".join(kurang))
    print("Semua bagian otak bisa diunduh sesudah rilis ini.")


def ambil(folder, rilis, nama):
    folder = pathlib.Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    diambil = []
    for o in baca():
        if (rilis and o.tag != rilis) or (nama and o.id != nama):
            continue
        umum = terbit(o)
        isi = simpanan(o) if umum is None else None
        for n in o.berkas:
            tujuan = folder / n
            if isi is None:
                curl(f"https://github.com/{o.repo}/releases/download/{o.tag}/{n}", "-o", str(tujuan))
            else:
                curl(f"https://api.github.com/repos/{o.repo}/releases/assets/{isi[n][1]}", "-H", "Accept: application/octet-stream", "-o", str(tujuan), token=True)
            diambil.append(str(tujuan))
        print(f"{o.isi['judul']}: {len(o.berkas)} berkas dari {'draft ' + o.draf if isi is not None else o.isi['halaman']}")
    if diambil:
        potong.periksa(diambil)


def tulis():
    for o in baca():
        besar = f"{int(o.isi['ukuran']) / 1e9:.1f}".replace(".", ",")
        unduh = " · ".join(f"[{i + 1}](https://github.com/{o.repo}/releases/download/{o.tag}/{n})" for i, n in enumerate(o.berkas))
        print(f"- **{o.isi['judul']}**, {besar} GB, {len(o.berkas)} bagian: {unduh}\n  {o.isi['untuk']}")


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--periksa", action="store_true")
    p.add_argument("--ambil", metavar="FOLDER")
    p.add_argument("--tulis", action="store_true")
    p.add_argument("--rilis", metavar="TAG", help="rilis yang sedang dibuat")
    p.add_argument("--otak", metavar="NAMA")
    a = p.parse_args()
    if a.periksa:
        periksa(a.rilis)
    elif a.ambil:
        ambil(a.ambil, a.rilis, a.otak)
    elif a.tulis:
        tulis()
    else:
        p.error("pilih --periksa, --ambil, atau --tulis")
