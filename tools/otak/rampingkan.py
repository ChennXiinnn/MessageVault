#!/usr/bin/env python3
"""Merampingkan model GGUF Gemma 4: baris tabel kata yang tidak dipakai dibuang, bagian lain disalin apa adanya tanpa dihitung ulang.

Pemakaian: rampingkan.py <asli.gguf> <token.txt> <hasil.gguf>
"""
import sys

import gguf
import numpy as np

# Tabel yang satu barisnya milik satu token.
TABLES = {"token_embd.weight", "per_layer_token_embd.weight", "output.weight"}
LISTS = {"tokenizer.ggml.tokens", "tokenizer.ggml.scores", "tokenizer.ggml.token_type"}


def main():
    source, wanted, target = sys.argv[1:4]
    reader = gguf.GGUFReader(source)
    keep = [int(x) for x in open(wanted)]
    place = {old: new for new, old in enumerate(keep)}
    tokens = reader.fields["tokenizer.ggml.tokens"].contents()
    kept = {tokens[i] for i in keep}
    writer = gguf.GGUFWriter(target, reader.fields["general.architecture"].contents())
    for name, field in reader.fields.items():
        if name.startswith("GGUF.") or name == "general.architecture":
            continue
        value = field.contents()
        kind = field.types[0]
        sub = field.types[-1] if kind == gguf.GGUFValueType.ARRAY else None
        if name in LISTS:
            value = [value[i] for i in keep]
        elif name == "tokenizer.ggml.merges":
            before = len(value)

            def alive(m):
                cut = m.index(" ", 1)
                a, b = m[:cut], m[cut + 1:]
                return a + b in kept and a in kept and b in kept

            value = [m for m in value if alive(m)]
            print(f"gabungan kata: {before} -> {len(value)}")
        elif name.endswith("_token_id") or name.endswith("_token_ids"):
            value = [place[v] for v in value if v in place] if isinstance(value, list) else place[value]
        elif name.endswith(".vocab_size"):
            value = len(keep)
        writer.add_key_value(name, value, kind, sub)
    rows = np.array(keep)
    plan = []
    for t in reader.tensors:
        data = t.data
        if t.name in TABLES:
            assert data.shape[0] == len(tokens), (t.name, data.shape)
            plan.append((t, rows))
            shape = (len(keep),) + data.shape[1:]
        else:
            plan.append((t, None))
            shape = data.shape
        size = int(np.prod(shape)) * data.dtype.itemsize
        writer.add_tensor_info(t.name, shape, data.dtype, size, raw_dtype=t.tensor_type)
    writer.write_header_to_file()
    writer.write_kv_data_to_file()
    writer.write_ti_data_to_file()
    for t, pick in plan:
        if pick is None:
            writer.write_tensor_data(t.data)
        else:
            out = np.empty((len(pick),) + t.data.shape[1:], t.data.dtype)
            for at in range(0, len(pick), 4096):
                out[at:at + 4096] = t.data[pick[at:at + 4096]]
            writer.write_tensor_data(out)
            print(f"{t.name}: {t.data.nbytes / 1e6:.0f} MB -> {out.nbytes / 1e6:.0f} MB")
    writer.close()
    print(f"{len(tokens)} -> {len(keep)} token")


if __name__ == "__main__":
    main()
