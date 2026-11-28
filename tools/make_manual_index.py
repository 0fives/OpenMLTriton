"""Build a search index for manual PDFs, so the head unit does not have to read them itself.

    python tools/make_manual_index.py "ML manual pack"

Writes name.idx.gz beside every name.pdf. Needs PyMuPDF (pip install pymupdf) on the computer only.
"""
import glob
import gzip
import os
import sys

import pymupdf


def build(path):
    document = pymupdf.open(path)
    out = path[:-4] + ".idx.gz"
    count = 0
    with gzip.open(out, "wt", encoding="utf-8", newline="\n") as fh:
        fh.write(f"OMLIDX1\t{len(document)}\t{os.path.getsize(path)}\n")
        for number, page in enumerate(document):
            text = " ".join(page.get_text().split())
            if text:
                fh.write(f"{number}\t{text}\n")
                count += 1
    print(f"{os.path.basename(path)}: {count} of {len(document)} pages searchable")


if __name__ == "__main__":
    folder = sys.argv[1] if len(sys.argv) > 1 else "."
    for pdf in sorted(glob.glob(os.path.join(folder, "*.pdf"))):
        build(pdf)
