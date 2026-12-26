#!/usr/bin/env python3
"""
Memeriksa bahwa semua bagian otak di daftar.txt sudah terbit di halaman unduhannya, dengan nama dan ukuran yang benar. --tulis = daftar untuk catatan rilis.

Yang diperiksa halaman publiknya, tanpa token: persis yang dilihat orang yang mengunduh.
"""
import json
import pathlib
import re
import sys
import urllib.request

DAFTAR = pathlib.Path(__file__).resolve().parent.parent.parent / "app/src/main/resources/otak/daftar.txt"


def baca():
    hasil = []
    for baris in DAFTAR.read_text(encoding="utf-8").splitlines():
        baris = baris.strip()
        if baris.startswith("["):
            hasil.append({"id": baris.strip("[]"), "bagian": []})
        elif "=" in baris and not baris.startswith("#"):
            k, v = (x.strip() for x in baris.split("=", 1))
            hasil[-1]["bagian"].append(v) if k == "bagian" else hasil[-1].__setitem__(k, v)
    return [o for o in hasil if o.get("halaman")]


def main():
    if sys.argv[1:] == ["--tulis"]:
        for o in baca():
            besar = f"{int(o['ukuran']) / 1e9:.1f}".replace(".", ",")
            print(f"- [{o['judul']}]({o['halaman']}): {len(o['bagian'])} berkas, seluruhnya {besar} GB. {o['untuk']}")
        return
    kurang = []
    for o in baca():
        repo, tag = re.fullmatch(r"https://github\.com/([^/]+/[^/]+)/releases/tag/(.+)", o["halaman"]).groups()
        try:
            rilis = json.load(urllib.request.urlopen(f"https://api.github.com/repos/{repo}/releases/tags/{tag}", timeout=60))
        except Exception as e:
            kurang.append(f"{o['id']}: {o['halaman']} tidak bisa dibuka ({e})")
            continue
        ada = {a["name"]: a["size"] for a in rilis["assets"]}
        for i in range(len(o["bagian"])):
            nama = f"MessageVault-otak-{o['id']}-{i + 1}-dari-{len(o['bagian'])}.otak"
            panjang = min(int(o["bagian_ukuran"]), int(o["ukuran"]) - i * int(o["bagian_ukuran"])) + 4096
            if ada.get(nama) != panjang:
                kurang.append(f"{nama}: {ada.get(nama, 'tidak ada')}, seharusnya {panjang}")
    for k in kurang:
        print(k)
    if kurang:
        sys.exit(1)
    print("Semua bagian otak sudah terbit.")


if __name__ == "__main__":
    main()
