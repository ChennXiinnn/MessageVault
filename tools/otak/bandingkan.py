#!/usr/bin/env python3
"""Memastikan model yang dirampingkan menjawab sama persis dengan aslinya (tanpa acak) untuk kalimat Indonesia dan Inggris.

Pemakaian: bandingkan.py <llama-server> <asli.gguf> <ramping.gguf>
"""
import subprocess
import sys
import time
import urllib.request

import uji_model
from soal import DATA, PERAN, SOAL

PILIH = ["natal", "marah", "bd", "kenapa", "atasan", "rekap", "balas", "rapikan", "diesel", "pa", "excel", "resep", "inggris", "filosofi"]


def answers(server, model):
    proc = subprocess.Popen([server, "-m", model, "--port", "8077", "-c", "4096", "-np", "1", "-t", "4", "--no-warmup"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        for _ in range(1200):
            try:
                urllib.request.urlopen(uji_model.URL + "/health", timeout=2)
                break
            except Exception:
                time.sleep(0.5)
        out = {}
        for name, history, message, _, _ in SOAL:
            if name in PILIH:
                r = uji_model.chat([{"role": "system", "content": PERAN + "\n\n" + DATA}, {"role": "user", "content": message}], temperature=0, max_tokens=160)
                out[name] = (r["usage"]["prompt_tokens"], r["choices"][0]["message"]["content"])
        return out
    finally:
        proc.kill()
        proc.wait(60)


def main():
    server, before, after = sys.argv[1:4]
    a, b = answers(server, before), answers(server, after)
    same = sum(a[k] == b[k] for k in a)
    print(f"sama persis {same} dari {len(a)}")
    for k in a:
        if a[k] != b[k]:
            print(f"--- {k}: token soal {a[k][0]} / {b[k][0]}\nASLI: {a[k][1]}\nRAMPING: {b[k][1]}")


if __name__ == "__main__":
    main()
