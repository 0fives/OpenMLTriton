"""The owner's own manual PDFs on this computer, searched with the ready-made .idx.gz files."""
from __future__ import annotations

import gzip
import os
import re


def pdfs(folders: list[str]) -> list[dict]:
    found = {}
    for folder in folders:
        if os.path.isdir(folder):
            for name in sorted(os.listdir(folder)):
                if name.lower().endswith(".pdf") and name not in found:
                    path = os.path.join(folder, name)
                    found[name] = {"name": name, "path": path, "size": os.path.getsize(path),
                                   "searchable": os.path.isfile(path[:-4] + ".idx.gz")}
    return list(found.values())


def search(folders: list[str], query: str, limit: int = 60) -> list[dict]:
    words = [w for w in re.split(r"\W+", query.lower()) if w]
    if not words or len(query.strip()) < 3:
        return []
    phrase = " ".join(words)
    hits = []
    for doc in pdfs(folders):
        if not doc["searchable"]:
            continue
        with gzip.open(doc["path"][:-4] + ".idx.gz", "rt", encoding="utf-8") as fh:
            head = fh.readline().rstrip("\n").split("\t")
            if len(head) != 3 or head[0] != "OMLIDX1" or int(head[2]) != doc["size"]:
                continue  # index belongs to a different file
            for line in fh:
                page, _, text = line.rstrip("\n").partition("\t")
                low = text.lower()
                count = low.count(phrase)
                if count:
                    at = low.find(phrase)
                    hits.append({"name": doc["name"], "page": int(page) + 1, "count": count,
                                 "snippet": text[max(at - 60, 0): at + 120]})
    return sorted(hits, key=lambda h: -h["count"])[:limit]
