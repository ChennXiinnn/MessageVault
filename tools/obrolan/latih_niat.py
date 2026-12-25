#!/usr/bin/env python3
"""
Melatih pengenal maksud obrolan (ChatBrain) dengan pelatih yang sama seperti AI penyaring (../bd-ai/latih.py).

    python3 latih_niat.py --alat "java -cp <kelas>:<kotlin-stdlib> AlatObrolanKt" [--n 5000] [--epoch 8]
"""
import argparse
import os
import re
import subprocess
import sys

import numpy as np

SINI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(SINI, "../bd-ai"))
import latih as L  # noqa: E402

KT = os.path.join(SINI, "../../app/src/main/java/com/messagevault/app/core/chat/ChatIntent.kt")
isi = open(KT, encoding="utf-8").read().split("enum class ChatIntent")[1].split("companion object")[0]
L.KELAS = re.findall(r"^    ([A-Z_]+)\(", isi, re.M)


def label(tsv):
    nomor = {k: i for i, k in enumerate(L.KELAS)}
    y = [nomor[b.split("\t")[0]] for b in open(tsv, encoding="utf-8") if b.strip()]
    return np.eye(len(L.KELAS), dtype=np.float32)[y]


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--alat", required=True)
    a.add_argument("--n", type=int, default=5000)
    a.add_argument("--epoch", type=int, default=8)
    a.add_argument("--k", type=int, default=24)
    a.add_argument("--h", type=int, default=48)
    a.add_argument("--benih", type=int, default=5)
    a.add_argument("--tmp", default="/tmp/obrolan")
    a.add_argument("--keluar", default=os.path.join(SINI, "../../app/src/main/resources/chat_ai/niat.bin"))
    o = a.parse_args()
    os.makedirs(o.tmp, exist_ok=True)
    for nama, n, benih in (("latih", o.n, o.benih), ("validasi", 120, o.benih + 1000)):
        with open(f"{o.tmp}/{nama}.tsv", "w", encoding="utf-8") as f:
            subprocess.run([sys.executable, "-I", os.path.join(SINI, "buat_niat.py"), str(n), str(benih)], stdout=f, check=True)
    X, Y = L.ciri(o.alat, f"{o.tmp}/latih.tsv", f"{o.tmp}/latih.bin"), label(f"{o.tmp}/latih.tsv")
    Xv, Yv = L.skala(L.ciri(o.alat, f"{o.tmp}/validasi.tsv", f"{o.tmp}/validasi.bin")), label(f"{o.tmp}/validasi.tsv")
    print(f"{len(L.KELAS)} maksud, data {X.shape}, ciri rata-rata {X.nnz / X.shape[0]:.0f}", flush=True)

    def uji(m):
        return f"validasi {(m.prob(Xv).argmax(1) == Yv.argmax(1)).mean():.4f}"

    m = L.latih(X, Y, o.k, o.h, o.epoch, o.benih, buang=0.25, uji=uji, log=lambda s: print(s, flush=True))
    os.makedirs(os.path.dirname(os.path.abspath(o.keluar)), exist_ok=True)
    L.simpan(m, o.keluar)
    print("sesudah int8:", uji(m), "| berkas", os.path.getsize(o.keluar), "bita")


if __name__ == "__main__":
    main()
