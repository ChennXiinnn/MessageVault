#!/usr/bin/env python3
"""Melatih AI Penyaring BD: jaringan saraf kecil di atas ciri dari BdFeatures (Kotlin).

    python3 latih.py --alat "java -cp <kelas>:<kotlin-stdlib> AlatKt" [--n 200000] [--epoch 8] [--keluar model.bin]

Langkah: buat_data.py merakit pesan → Alat.kt membaca cirinya (kode yang sama dengan di HP) → latih → simpan int8.
Arsitektur: jumlah vektor ciri / sqrt(n) → tanh → lapisan 32 (ReLU) → 10 kelas (softmax).
"""
import argparse
import os
import shlex
import struct
import subprocess
import sys

import numpy as np
from scipy import sparse

KELAS = ["BD", "CONT", "RFU", "RUN", "SERV", "GREAS", "INFO", "HSE", "TUGAS", "OBROLAN"]
LAPORAN = 6  # enam kelas pertama = laporan
DIM = 1 << 15
SINI = os.path.dirname(os.path.abspath(__file__))


def ciri(alat, tsv, keluar):
    subprocess.run(shlex.split(alat) + ["ciri", tsv, keluar], check=True, stderr=subprocess.DEVNULL)
    a = np.fromfile(keluar, dtype=">i4")
    n, i, indptr, idx = a[0], 1, [0], []
    for _ in range(n):
        k = a[i]
        idx.append(a[i + 1:i + 1 + k])
        indptr.append(indptr[-1] + k)
        i += 1 + k
    idx = np.concatenate(idx).astype(np.int32)
    return sparse.csr_matrix((np.ones(len(idx), np.float32), idx, np.array(indptr)), shape=(n, DIM))


def label(tsv):
    ys = []
    for line in open(tsv, encoding="utf-8"):
        if not line.strip() or line.startswith("# "):
            continue
        y = np.zeros(len(KELAS), np.float32)
        for p in line.split("\t")[-2].split(","):
            k, _, v = p.partition(":")
            y[KELAS.index(k)] = float(v or 1)
        ys.append(y / y.sum())
    return np.array(ys)


def skala(X):
    n = np.maximum(np.asarray(X.sum(axis=1)).ravel(), 1)
    return sparse.diags((1 / np.sqrt(n)).astype(np.float32)) @ X


class Jaringan:
    def __init__(self, k, h, rng):
        self.E = rng.normal(0, 0.05, (DIM, k)).astype(np.float32)
        self.b0 = np.zeros(k, np.float32)
        self.W1 = rng.normal(0, 1 / np.sqrt(k), (k, h)).astype(np.float32)
        self.b1 = np.zeros(h, np.float32)
        self.W2 = rng.normal(0, 1 / np.sqrt(h), (h, len(KELAS))).astype(np.float32)
        self.b2 = np.zeros(len(KELAS), np.float32)
        self.p = ["E", "b0", "W1", "b1", "W2", "b2"]

    def maju(self, X):
        a = X @ self.E + self.b0
        z = np.tanh(a)
        s = z @ self.W1 + self.b1
        r = np.maximum(s, 0)
        return z, s, r, r @ self.W2 + self.b2

    def prob(self, X):
        o = self.maju(X)[3]
        o = o - o.max(1, keepdims=True)
        e = np.exp(o)
        return e / e.sum(1, keepdims=True)


def latih(X, Y, k, h, epoch, benih, lr=2e-3, l2=2e-5, buang=0.18, log=print, uji=None):
    rng = np.random.default_rng(benih)
    m = Jaringan(k, h, rng)
    mo = {p: np.zeros_like(getattr(m, p)) for p in m.p}
    ve = {p: np.zeros_like(getattr(m, p)) for p in m.p}
    n, B, t = X.shape[0], 256, 0
    total = epoch * (n // B)
    for ep in range(epoch):
        urut = rng.permutation(n)
        rugi = 0.0
        for s0 in range(0, n - B + 1, B):
            ix = urut[s0:s0 + B]
            xb = X[ix].copy()
            xb.data *= (rng.random(len(xb.data)) > buang)  # sebagian ciri disembunyikan supaya tidak bergantung satu kata
            xb = skala(xb).tocsr()
            z, s, r, o = m.maju(xb)
            mask = rng.random(r.shape) > 0.1
            r = r * mask / 0.9
            o = r @ m.W2 + m.b2
            o = o - o.max(1, keepdims=True)
            e = np.exp(o)
            q = e / e.sum(1, keepdims=True)
            y = Y[ix] * 0.985 + 0.015 / len(KELAS)
            rugi -= float((y * np.log(q + 1e-9)).sum())
            d2 = (q - y) / B
            g = {"W2": r.T @ d2, "b2": d2.sum(0)}
            d1 = (d2 @ m.W2.T) * (s > 0) * mask / 0.9
            g["W1"], g["b1"] = z.T @ d1, d1.sum(0)
            d0 = (d1 @ m.W1.T) * (1 - z * z)
            g["b0"] = d0.sum(0)
            g["E"] = np.asarray(xb.T @ d0)
            t += 1
            lt = lr * min(1, t / 300) * (0.5 * (1 + np.cos(np.pi * t / total)) * 0.97 + 0.03)
            for p in m.p:
                w = getattr(m, p)
                gp = g[p] + (l2 * w if p[0] in "EW" else 0)
                mo[p] = 0.9 * mo[p] + 0.1 * gp
                ve[p] = 0.999 * ve[p] + 0.001 * gp * gp
                w -= (lt * (mo[p] / (1 - 0.9 ** t)) / (np.sqrt(ve[p] / (1 - 0.999 ** t)) + 1e-8)).astype(np.float32)
        log(f"epoch {ep + 1}/{epoch}: rugi {rugi / (n // B * B):.4f}" + (f"  {uji(m)}" if uji else ""))
    return m


def simpan(m, path):
    """Format: 'BDAI' | versi | DIM | k | h | kelas | skala E | E int8 | b0 | W1 | b1 | W2 | b2 (float32, big-endian)."""
    sk = float(np.abs(m.E).max()) / 127
    with open(path, "wb") as f:
        f.write(b"BDAI" + struct.pack(">iiiii", 1, DIM, m.E.shape[1], m.W1.shape[1], len(KELAS)) + struct.pack(">f", sk))
        f.write(np.clip(np.round(m.E / sk), -127, 127).astype(np.int8).tobytes())
        for a in (m.b0, m.W1, m.b1, m.W2, m.b2):
            f.write(a.astype(">f4").tobytes())
    m.E = (np.clip(np.round(m.E / sk), -127, 127) * sk).astype(np.float32)


def muat(path):
    """Membaca model.bin kembali (bobot yang sama persis dengan yang dipakai aplikasi)."""
    b = open(path, "rb").read()
    assert b[:4] == b"BDAI"
    _, dim, k, h, c = struct.unpack(">iiiii", b[4:24])
    sk, i = struct.unpack(">f", b[24:28])[0], 28
    m = Jaringan.__new__(Jaringan)
    m.E = np.frombuffer(b, np.int8, dim * k, i).reshape(dim, k).astype(np.float32) * sk
    i += dim * k
    for nama, bentuk in (("b0", (k,)), ("W1", (k, h)), ("b1", (h,)), ("W2", (h, c)), ("b2", (c,))):
        n = int(np.prod(bentuk))
        setattr(m, nama, np.frombuffer(b, ">f4", n, i).reshape(bentuk).astype(np.float32))
        i += 4 * n
    return m


def tulis_cek(m, alat, tmp):
    """Contoh nilai untuk tes Kotlin: BdBrain di HP harus menghasilkan angka yang sama dengan pelatihnya."""
    tsv = os.path.join(SINI, "uji_manual.tsv")
    P = m.prob(skala(ciri(alat, tsv, os.path.join(tmp, "manual.bin"))))
    baris = [l.rstrip("\n").split("\t") for l in open(tsv, encoding="utf-8") if l.strip() and not l.startswith("# ")]
    keluar = os.path.join(SINI, "../../app/src/test/resources/bd_ai/cek_model.tsv")
    os.makedirs(os.path.dirname(keluar), exist_ok=True)
    with open(keluar, "w", encoding="utf-8") as f:
        f.write("# Dibuat latih.py --cek. Kolom: peluang laporan, maksud teratas, peluangnya, pesan (\\n = baris baru)\n")
        for (_, _, teks), p in list(zip(baris, P))[::4]:
            f.write(f"{p[:LAPORAN].sum():.4f}\t{KELAS[int(p.argmax())]}\t{p.max():.4f}\t{teks}\n")
    print("contoh nilai:", keluar)


def nilai_manual(m, alat, tmp, kelompok=("pengguna", "dev"), rinci=True):
    tsv = os.path.join(SINI, "uji_manual.tsv")
    X = skala(ciri(alat, tsv, os.path.join(tmp, "manual.bin")))
    baris = [l.rstrip("\n").split("\t") for l in open(tsv, encoding="utf-8") if l.strip() and not l.startswith("# ")]
    P = m.prob(X)
    salah_lap = salah_kelas = n = 0
    for (g, jawab, teks), p in zip(baris, P):
        if g not in kelompok:
            continue
        n += 1
        ok = jawab.split("/")
        lap, seharusnya = p[:LAPORAN].sum(), any(KELAS.index(k) < LAPORAN for k in ok)
        kel = KELAS[int(p.argmax())]
        sl = (lap >= 0.5) != seharusnya
        salah_lap += sl
        salah_kelas += kel not in ok
        if rinci and (sl or kel not in ok or (seharusnya and lap < 0.7) or (not seharusnya and lap > 0.3)):
            print(f"  {'SALAH' if sl else 'kelas' if kel not in ok else 'ragu '} p={lap:.2f} {kel:8s} harusnya {jawab:9s} | {teks[:110]}")
    return f"laporan benar {n - salah_lap}/{n}, kelas benar {n - salah_kelas}/{n}"


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--alat", required=True)
    a.add_argument("--n", type=int, default=200000)
    a.add_argument("--epoch", type=int, default=8)
    a.add_argument("--k", type=int, default=24)
    a.add_argument("--h", type=int, default=32)
    a.add_argument("--benih", type=int, default=7)
    a.add_argument("--tmp", default="/tmp/bd-ai")
    a.add_argument("--keluar", default=os.path.join(SINI, "../../app/src/main/resources/bd_ai/model.bin"))
    a.add_argument("--cek", action="store_true", help="hanya menulis ulang contoh nilai untuk tes dari model yang ada")
    o = a.parse_args()
    os.makedirs(o.tmp, exist_ok=True)
    if o.cek:
        return tulis_cek(muat(o.keluar), o.alat, o.tmp)
    for nama, n, benih in (("latih", o.n, o.benih), ("validasi", 12000, o.benih + 1000)):
        with open(f"{o.tmp}/{nama}.tsv", "w") as f:
            subprocess.run([sys.executable, "-I", os.path.join(SINI, "buat_data.py"), str(n), str(benih)], stdout=f, check=True)
    X, Y = ciri(o.alat, f"{o.tmp}/latih.tsv", f"{o.tmp}/latih.bin"), label(f"{o.tmp}/latih.tsv")
    Xv, Yv = skala(ciri(o.alat, f"{o.tmp}/validasi.tsv", f"{o.tmp}/validasi.bin")), label(f"{o.tmp}/validasi.tsv")

    def uji(m):
        P = m.prob(Xv)
        jelas = Yv.max(1) > 0.9
        lap = (P[:, :LAPORAN].sum(1) >= 0.5) == (Yv[:, :LAPORAN].sum(1) >= 0.5)
        return f"validasi laporan {lap[jelas].mean():.4f} kelas {(P.argmax(1) == Yv.argmax(1))[jelas].mean():.4f}"

    print(f"data {X.shape}, ciri rata-rata {X.nnz / X.shape[0]:.0f}")
    m = latih(X, Y, o.k, o.h, o.epoch, o.benih, uji=uji)
    os.makedirs(os.path.dirname(os.path.abspath(o.keluar)), exist_ok=True)
    simpan(m, o.keluar)
    print("sesudah int8:", uji(m), "| berkas", os.path.getsize(o.keluar), "bita")
    print("contoh pengguna + dev:", nilai_manual(m, o.alat, o.tmp))
    tulis_cek(m, o.alat, o.tmp)


if __name__ == "__main__":
    main()
