#!/usr/bin/env python3
"""
Mengambil model bahasa dan mesinnya menurut pakai.txt dari Release draft "otak", dan memeriksa sidiknya.

  ambil.py mesin          -> app/src/main/jniLibs/<abi>/*.so
  ambil.py model berkas   -> berkas

Memerlukan GH_TOKEN dan GITHUB_REPOSITORY (tersedia di GitHub Actions). Di komputer sendiri: `gh auth token` dan "pemilik/repo".
"""
import hashlib
import json
import os
import pathlib
import re
import subprocess
import sys
import zipfile

# Versi ARMv9 (SVE2 dan SME) tidak ikut. Skornya paling tinggi, jadi HP baru akan memilihnya, padahal di prosesor ARMv9 yang sama ia membaca soal
# 106 token per detik sedangkan versi ARMv8.6 370, dengan kecepatan menulis dan jawaban yang sama (diukur dengan berkas dari APK, 26 Desember 2026).
LEWATI = re.compile(r"libggml-cpu-android_armv9")

SINI = pathlib.Path(__file__).resolve().parent
AKAR = SINI.parent.parent


def daftar():
    hasil = {}
    for baris in (SINI / "pakai.txt").read_text(encoding="utf-8").splitlines():
        if baris.strip() and not baris.startswith("#"):
            jenis, nama, sidik, ukuran = baris.split()
            hasil[jenis] = (nama, sidik, int(ukuran))
    return hasil


def api(jalur, *tambahan):
    return subprocess.run(["curl", "-fsSL", "--retry", "4", "-H", f"Authorization: Bearer {os.environ['GH_TOKEN']}", *tambahan, f"https://api.github.com/repos/{os.environ['GITHUB_REPOSITORY']}/{jalur}"], check=True, capture_output=True).stdout


def ambil(jenis, tujuan):
    nama, sidik, ukuran = daftar()[jenis]
    rilis = [r for r in json.loads(api("releases?per_page=100")) if r["draft"] and r["name"] == "otak"]
    lampiran = [a for r in rilis for a in json.loads(api(f"releases/{r['id']}/assets?per_page=100")) if a["name"] == nama]
    if not lampiran:
        sys.exit(f"{nama} tidak ada di draft release \"otak\". Jalankan workflow Siapkan otak (model) atau Siapkan mesin otak (mesin), lalu sesuaikan tools/otak/pakai.txt.")
    api(f"releases/assets/{lampiran[0]['id']}", "-H", "Accept: application/octet-stream", "-o", str(tujuan))
    h = hashlib.sha256()
    with open(tujuan, "rb") as f:
        while potong := f.read(1 << 22):
            h.update(potong)
    if h.hexdigest() != sidik or os.path.getsize(tujuan) != ukuran:
        sys.exit(f"{nama}: sidiknya tidak sama dengan pakai.txt ({h.hexdigest()})")
    print(f"{nama}: {ukuran:,} bita, sidik cocok")


def main():
    if sys.argv[1] == "model":
        ambil("model", pathlib.Path(sys.argv[2]))
        return
    arsip = pathlib.Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "mesin.zip"
    ambil("mesin", arsip)
    tujuan = AKAR / "app/src/main/jniLibs"
    with zipfile.ZipFile(arsip) as z:
        for n in z.namelist():
            if not n.endswith(".so") or ".." in n or n.startswith("/"):
                sys.exit(f"isi yang tidak dikenal: {n}")
        pakai = [n for n in z.namelist() if not LEWATI.search(n)]
        z.extractall(tujuan, pakai)
        print(f"{len(pakai)} pustaka ke {tujuan.relative_to(AKAR)}, dilewati: {', '.join(sorted(pathlib.Path(n).name for n in set(z.namelist()) - set(pakai))) or 'tidak ada'}")


if __name__ == "__main__":
    main()
