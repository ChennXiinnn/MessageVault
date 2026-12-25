#!/usr/bin/env python3
"""Memilih token yang dipertahankan saat model bahasa dirampingkan.

Kosakata Gemma 4 berisi 262.144 potongan kata dari ratusan bahasa. Asisten hanya memakai bahasa Indonesia, sedikit Melayu, dan Inggris,
sedangkan tiap potongan kata memakan sekitar 6 KB di dalam model. Yang dipertahankan: semua token khusus dan token bait, tanda baca, angka,
emoji, serta setiap potongan (termasuk langkah antaranya) yang dipakai untuk menulis kata-kata umum, istilah alat berat, dan teks aplikasi ini.
Karena langkah antaranya ikut, kata-kata itu tetap dipecah persis seperti di model aslinya.

Pemakaian: kosakata.py <model.gguf> <hasil.txt> [berkas teks proyek ...]
Hasilnya satu nomor token per baris, urut.
"""
import heapq
import sys
import unicodedata

import gguf
import wordfreq

# Banyaknya kata Inggris yang diikutkan; kata Indonesia dan Melayu semuanya.
ENGLISH = 30000
ENGLISH_UPPER = 12000


class Bpe:
    """Pemecah kata yang sama dengan llama.cpp untuk Gemma 4: gabungan dengan urutan terkecil dikerjakan dulu, dari kiri."""

    def __init__(self, merges):
        self.rank = {}
        for i, m in enumerate(merges):
            cut = m.index(" ", 1)
            self.rank.setdefault((m[:cut], m[cut + 1:]), i)

    def split(self, text, steps=None):
        s = list(text)
        if len(s) < 2:
            return s
        prev = list(range(-1, len(s) - 1))
        nxt = list(range(1, len(s))) + [-1]
        heap = []

        def push(a, b):
            if a < 0 or b < 0:
                return
            r = self.rank.get((s[a], s[b]))
            if r is not None:
                heapq.heappush(heap, (r, a, b, len(s[a]) + len(s[b])))

        for i in range(len(s) - 1):
            push(i, i + 1)
        while heap:
            _, a, b, size = heapq.heappop(heap)
            if not s[a] or not s[b] or len(s[a]) + len(s[b]) != size:
                continue
            s[a] += s[b]
            s[b] = ""
            if steps is not None:
                steps.add(s[a])
            nxt[a] = nxt[b]
            if nxt[b] >= 0:
                prev[nxt[b]] = a
            push(prev[a], a)
            push(a, nxt[a])
        return [x for x in s if x]


def writable(ch):
    """Huruf Latin, angka, tanda baca, lambang, dan emoji."""
    if ord(ch) < 0x250 or ch == "▁":
        return True
    kind = unicodedata.category(ch)
    if kind[0] in "PSZN":
        return ord(ch) < 0x3000 or ord(ch) >= 0x1F000
    return ord(ch) in (0x200D, 0xFE0F) or 0x1F000 <= ord(ch) < 0x1FB00


def choose(tokens, types, merges, texts):
    bpe = Bpe(merges)
    index = {t: i for i, t in enumerate(tokens)}
    keep = {i for i, y in enumerate(types) if y != 1}
    # Tanda baca, angka, spasi beruntun, dan satu huruf Latin.
    for i, t in enumerate(tokens):
        if types[i] != 1 or t.startswith("<unused") or not all(map(writable, t)):
            continue
        letters = sum(c.isalpha() for c in t)
        if len(t) == 1 or letters == 0 and (len(t) <= 6 or len(set(t)) == 1):
            keep.add(i)
    used = set()

    def write(word):
        for lead in ("▁", ""):
            used.update(bpe.split(lead + word, used))

    def forms(word, upper):
        write(word)
        write(word[:1].upper() + word[1:])
        if upper:
            write(word.upper())

    english = wordfreq.top_n_list("en", ENGLISH, wordlist="large")
    lists = [
        (wordfreq.top_n_list("id", 10**6, wordlist="small"), 10**6), (wordfreq.top_n_list("ms", 10**6, wordlist="small"), 0), (english, ENGLISH_UPPER)
    ]
    for words, upper in lists:
        for n, w in enumerate(words):
            if all(map(writable, w)):
                forms(w, n < upper)
    for text in texts:
        for line in text.replace("\\n", "\n").splitlines():
            line = line.strip()
            if not line:
                continue
            used.update(bpe.split(line.replace(" ", "▁"), used))
            for w in line.split():
                w = w.strip(".,;:!?()\"'|=+?")
                if w and all(map(writable, w)):
                    forms(w, True)
    keep.update(index[t] for t in used if t in index)
    return sorted(keep)


def main():
    source, target, *files = sys.argv[1:]
    reader = gguf.GGUFReader(source)
    tokens, types, merges = (reader.fields["tokenizer.ggml." + k].contents() for k in ("tokens", "token_type", "merges"))
    keep = choose(tokens, types, merges, [open(f, encoding="utf-8").read() for f in files])
    with open(target, "w") as out:
        out.writelines(f"{i}\n" for i in keep)
    print(f"{len(keep)} dari {len(tokens)} token dipertahankan")


if __name__ == "__main__":
    main()
