#!/usr/bin/env python3
"""Render a course book's MusicXML files to PNG with Verovio, for proof-reading against the scan.

    pip install -r tools/course/requirements.txt
    python3 tools/course/render.py BOOK OUT_DIR [ID ...]     # all entries when no id is given

Writes OUT_DIR/<id>-<page>.png. cairosvg needs the cairo library (brew install cairo).
"""
import json
import os
import sys

import cairosvg
import verovio

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SCORES = os.path.join(ROOT, "app", "src", "main", "assets", "scores")


def render(path, out_prefix, width=2100):
    tk = verovio.toolkit()
    tk.setOptions({
        "pageWidth": width,
        "pageHeight": 2970,
        "scale": 45,
        "adjustPageHeight": True,
        "footer": "none",
        "breaks": "auto",
    })
    if not tk.loadFile(path):
        raise RuntimeError(f"verovio cannot load {path}")
    pages = []
    for page in range(1, tk.getPageCount() + 1):
        out = f"{out_prefix}-{page}.png"
        cairosvg.svg2png(bytestring=tk.renderToSVG(page).encode(), write_to=out, background_color="white")
        pages.append(out)
    return pages


def main():
    book, out_dir = sys.argv[1], sys.argv[2]
    wanted = set(sys.argv[3:])
    os.makedirs(out_dir, exist_ok=True)
    with open(os.path.join(SCORES, book, "index.json"), encoding="utf-8") as f:
        index = json.load(f)
    for e in index:
        if wanted and e["id"] not in wanted:
            continue
        for p in render(os.path.join(SCORES, e["file"]), os.path.join(out_dir, e["id"])):
            print(p)


if __name__ == "__main__":
    main()
