#!/usr/bin/env python3
"""从 ifb_en_freq.tsv 生成 data/lua/ifb_en_rank.lua（常用英文词按使用频率排，给候选补全排序用）。"""
import os, re
here = os.path.dirname(os.path.abspath(__file__))
by = {}
for line in open(os.path.join(here, "data", "ifb_en_freq.tsv"), encoding="utf-8"):
    if line.startswith("#"): continue
    w, _, f = line.rstrip("\n").partition("\t")
    w = w.lower()
    if re.fullmatch(r"[a-z][a-z']{2,}", w): by[w] = max(by.get(w, 0), int(f))
top = sorted(by.items(), key=lambda x: (-x[1], x[0]))[:12000]
groups = {}
for w, f in top: groups.setdefault(w[:2], []).append(f"{w}={f}")
with open(os.path.join(here, "data", "lua", "ifb_en_rank.lua"), "w", encoding="utf-8", newline="\n") as o:
    o.write("-- Ifboard: 常用英文词的使用频率（0~255，对数刻度），由 ifboard/gen-en-rank.py 生成，不要手改。\n"
            "-- 每行是前两个字母相同的词，常用的在前。\n"
            "-- Derived from AOSP LatinIME en_US word list (Apache License 2.0, Copyright (c) 2008, The Android Open Source Project).\n"
            "return [[\n")
    for h in sorted(groups): o.write(f"{h}: {' '.join(groups[h])}\n")
    o.write("]]\n")
print(len(top), top[-1], "最长一行", max(len(' '.join(v)) for v in groups.values()))
