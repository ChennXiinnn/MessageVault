#!/usr/bin/env python3
"""Menjalankan soal.py pada satu model lewat llama-server dan mencatat jawaban serta kecepatannya.

Pemakaian: uji_model.py <llama-server> <model.gguf> <hasil.txt> [--maksud uji_obrolan.tsv] [argumen server ...]
"""
import json
import re
import subprocess
import sys
import time
import urllib.request

from soal import DATA, PERAN, PILIHAN, SOAL

URL = "http://127.0.0.1:8077"


def post(path, body, timeout=600):
    req = urllib.request.Request(URL + path, json.dumps(body).encode(), {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(req, timeout=timeout))


def chat(messages, **more):
    body = {"messages": messages, "max_tokens": 320, "temperature": 0.7, "top_p": 0.95, "top_k": 64, "seed": 7, "cache_prompt": True, "chat_template_kwargs": {"enable_thinking": False}}
    return post("/v1/chat/completions", body | more)


def main():
    server, model, target, *rest = sys.argv[1:]
    maksud = None
    if rest[:1] == ["--maksud"]:
        maksud, rest = rest[1], rest[2:]
    proc = subprocess.Popen([server, "-m", model, "--port", "8077", "-c", "4096", "-np", "1", "-t", "4", "--no-warmup", *rest], stdout=open(target + ".server.log", "w"), stderr=subprocess.STDOUT)
    out = open(target, "w")

    def say(s=""):
        print(s, file=out, flush=True)

    try:
        t0 = time.time()
        while True:
            try:
                urllib.request.urlopen(URL + "/health", timeout=2)
                break
            except Exception:
                if proc.poll() is not None or time.time() - t0 > 600:
                    raise SystemExit("server tidak menyala")
                time.sleep(0.5)
        say(f"menyala {time.time() - t0:.1f} dtk")
        units = set(re.findall(r"\b[A-Z]{2} \d{3}\b", DATA))
        speeds, bad = [], []
        for name, history, message, must, never in SOAL:
            messages = [{"role": "system", "content": PERAN + "\n\n" + DATA}] + [{"role": r, "content": c} for r, c in history] + [{"role": "user", "content": message}]
            r = chat(messages)
            text = (r["choices"][0]["message"].get("content") or "").strip()
            t = r.get("timings", {})
            speeds.append((t.get("prompt_n", 0), t.get("prompt_ms", 0), t.get("predicted_n", 0), t.get("predicted_ms", 0)))
            notes = [f"harus {p}" for p in must if not re.search(p, text)] + [f"terlarang {p}" for p in never if re.search(p, text)]
            for u in re.findall(r"\b([A-Za-z]{2})[ -]?(\d{3,4})\b", text):
                code = f"{u[0].upper()} {u[1]}"
                if code not in units and code.lower() not in message.lower() and u[0].isupper():
                    notes.append(f"unit karangan {code}")
            if notes:
                bad.append(name)
            say(f"\n[{name}] {message}\n>> {text}" + (f"\n!! {'; '.join(notes)}" if notes else ""))
        pn, pm, gn, gm = (sum(x[i] for x in speeds) for i in range(4))
        say(f"\n==== {len(SOAL)} soal, bermasalah {len(bad)}: {', '.join(bad)}")
        say(f"==== membaca {pn / max(pm, 1) * 1000:.1f} token/dtk, menulis {gn / max(gm, 1) * 1000:.1f} token/dtk, rata-rata jawaban {gn / len(SOAL):.0f} token, {gm / len(SOAL) / 1000:.1f} dtk")
        if maksud:
            letters = "".join(k for k, _ in PILIHAN)
            head = "Tentukan maksud pesan petugas Base Control. Jawab satu huruf saja.\n" + "\n".join(f"{k} = {v}" for k, v in PILIHAN)
            rows = [l.rstrip("\n").split("\t") for l in open(maksud, encoding="utf-8") if l.strip() and not l.startswith("#")]
            say(f"\n==== maksud, {len(rows)} kalimat")
            t1 = time.time()
            for row in rows:
                r = post("/v1/chat/completions", {
                    "messages": [{"role": "system", "content": head}, {"role": "user", "content": row[-1]}], "max_tokens": 1, "temperature": 0, "cache_prompt": True, "logprobs": True, "top_logprobs": 5,
                    "chat_template_kwargs": {"enable_thinking": False}, "grammar": f"root ::= [{letters}]"
                })
                c = r["choices"][0]
                say(f"{c['message'].get('content')}\t{row[0]}\t{row[-1]}")
            say(f"==== {(time.time() - t1) / len(rows):.2f} dtk per kalimat")
    finally:
        proc.kill()
        proc.wait(60)


if __name__ == "__main__":
    main()
