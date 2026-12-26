#!/usr/bin/env python3
"""
Menjalankan soal.jsonl pada satu model dan menilai jawabannya dengan ujian.tsv.

  banding.py <llama-server> <model.gguf> <keluaran.jsonl> [benih ...]

Soalnya persis seperti yang disusun aplikasinya (OtakPrompt), dengan laporan karangan; baris pertama berkasnya awalan yang selalu sama.
"""
import json, pathlib, re, subprocess, sys, time, urllib.request

URL = "http://127.0.0.1:8077"
server, model, keluaran, *benih = sys.argv[1:]
benih = [int(b) for b in benih] or [11]
sini = pathlib.Path(__file__).resolve().parent
awalan, *soal = [json.loads(l) for l in open(sini / "soal.jsonl", encoding="utf-8")]
for x in soal:
    x["soal"] = awalan["awalan"] + x["soal"]
ujian = [l.rstrip("\n").split("\t") for l in open(sini / "ujian.tsv", encoding="utf-8") if l.strip() and not l.startswith("#")]


def post(jalur, isi, batas=900):
    return json.load(urllib.request.urlopen(urllib.request.Request(URL + jalur, json.dumps(isi).encode(), {"Content-Type": "application/json"}), timeout=batas))


def benar(i, teks):
    c = ujian[i] + [""] * 4
    harus = [p.strip() for p in c[2].split("&&")] if c[2].strip() else []
    if not harus and not c[3].strip():
        return None
    return all(re.search(p, teks, re.S) for p in harus) and not (c[3].strip() and re.search(c[3].strip(), teks, re.S))


p = subprocess.Popen([server, "-m", model, "--port", "8077", "-c", "4096", "-np", "1", "-t", "4", "--no-warmup"], stdout=open(keluaran + ".server.log", "w"), stderr=subprocess.STDOUT)
try:
    t0 = time.time()
    while True:
        try:
            urllib.request.urlopen(URL + "/health", timeout=2); break
        except Exception:
            if p.poll() is not None or time.time() - t0 > 900: raise SystemExit("server tidak menyala")
            time.sleep(0.5)
    print(f"menyala {time.time() - t0:.1f} dtk", flush=True)
    dua = post("/tokenize", {"content": "<bos><|turn>system\n", "add_special": True, "parse_special": True})["tokens"]
    print("awal", dua[:4])
    buang = dua[:1] == dua[1:2]
    hasil, nilai, laju = open(keluaran, "w", encoding="utf-8"), {}, [0, 0, 0, 0]
    for b in benih:
        for s in soal:
            teks = s["soal"][5:] if buang else s["soal"]
            r = post("/completion", {"prompt": teks, "n_predict": s["batas"], "temperature": s["suhu"], "top_p": 0.92, "top_k": 64, "min_p": 0, "repeat_penalty": 1.0, "seed": b, "cache_prompt": True, "stop": ["<turn|>"]})
            isi = r["content"].strip()
            t = r.get("timings", {})
            for k, n in enumerate(("prompt_n", "prompt_ms", "predicted_n", "predicted_ms")): laju[k] += t.get(n, 0)
            ok = benar(s["id"], isi)
            if ok is not None:
                n = nilai.setdefault(s["jenis"], [0, 0]); n[1] += 1; n[0] += ok
            hasil.write(json.dumps({"benih": b, "id": s["id"], "jenis": s["jenis"], "pesan": s["pesan"], "jawab": isi, "benar": ok, "token": t.get("predicted_n")}, ensure_ascii=False) + "\n"); hasil.flush()
    a = [sum(v[0] for v in nilai.values()), sum(v[1] for v in nilai.values())]
    print("NILAI", {k: f"{v[0]}/{v[1]}" for k, v in nilai.items()}, f"jumlah {a[0]}/{a[1]}")
    print(f"LAJU membaca {laju[0] / max(laju[1], 1) * 1000:.1f} t/d, menulis {laju[2] / max(laju[3], 1) * 1000:.1f} t/d, rata-rata {laju[2] / len(soal) / len(benih):.0f} token")
    for l in open(f"/proc/{p.pid}/status"):
        if l.startswith(("VmHWM", "VmRSS", "RssAnon", "RssFile")): print(l.strip())
finally:
    p.kill(); p.wait(60)
