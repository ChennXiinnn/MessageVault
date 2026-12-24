#!/usr/bin/env python3
"""Menyiapkan soal untuk belajar di HP (BdLearner):
  bd_ai/ujian.tsv   : soal ujian bawaan (dari uji_manual.tsv); hasil belajar yang menurunkan nilainya dibuang
  bd_ai/latihan.tsv : kalimat penahan dari generator, supaya kemampuan lama tidak bergeser saat belajar
Pemakaian: python3 buat_ujian.py   (jalankan ulang bila uji_manual.tsv berubah)
"""
import os

import buat_data as B

DI = os.path.dirname(os.path.abspath(__file__))
KE = os.path.join(DI, "../../app/src/main/resources/bd_ai")
LAPORAN = {"BD", "CONT", "RFU", "RUN", "SERV", "GREAS"}

soal = []
for baris in open(os.path.join(DI, "uji_manual.tsv"), encoding="utf-8"):
    baris = baris.rstrip("\n")
    if not baris or baris.startswith("# "):
        continue
    _, jawab, teks = baris.split("\t", 2)
    nilai = {j in LAPORAN for j in jawab.split("/")}
    if len(nilai) == 1:
        soal.append(("1" if nilai.pop() else "0") + "\t" + teks)
with open(os.path.join(KE, "ujian.tsv"), "w", encoding="utf-8") as f:
    f.write("# Soal ujian bawaan: 1 = laporan, 0 = bukan. Fiktif; dibuat buat_ujian.py\n" + "\n".join(soal) + "\n")

B.R.seed(2026)
penahan, lihat = [], set()
porsi = {"BD": 45, "CONT": 35, "RFU": 40, "RUN": 20, "SERV": 25, "GREAS": 25, "INFO": 60, "HSE": 30, "TUGAS": 45, "OBROLAN": 45}
for kelas, n in porsi.items():
    while n:
        t = B.bungkus(B.gangguan(B.isi(B.pilih(B.TEMPLAT[kelas])), 1), kelas).strip()
        if len(t) > 110 or t.lower() in lihat or "\t" in t:
            continue
        lihat.add(t.lower())
        penahan.append(t.replace("\n", "\\n"))
        n -= 1
B.R.shuffle(penahan)
with open(os.path.join(KE, "latihan.tsv"), "w", encoding="utf-8") as f:
    f.write("# Kalimat penahan saat belajar di HP. Fiktif; dibuat buat_ujian.py\n" + "\n".join(penahan) + "\n")
print(len(soal), "soal ujian,", len(penahan), "kalimat penahan")
