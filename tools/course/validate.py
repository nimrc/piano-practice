#!/usr/bin/env python3
"""Check each course book's scores against its index.json and the shared conventions.

    pip install -r tools/course/requirements.txt
    python3 tools/course/validate.py [BOOK ...]      # all books in books.py by default

For every index entry: required fields; the file parses (music21); part layout (Piano, then
Teacher when teacherPart); hand vs staff count; every voice of every measure fills the time
signature (an implicit pickup measure and the matching last measure excepted); all notes on
the 88 keys; key and time of the first measure match the entry. Exits 1 on any problem.
"""
import json
import os
import sys
import xml.etree.ElementTree as ET

import music21

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from books import BOOKS  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SCORES = os.path.join(ROOT, "app", "src", "main", "assets", "scores")
REQUIRED = {"id": str, "label": str, "file": str, "key": str, "time": str, "bpm": int,
            "teacherPart": bool, "source": str, "license": str}
PIANO_MIDI = range(21, 109)


def check_entry(book, e, problems):
    def bad(msg):
        problems.append(f"{e.get('id', '?')}: {msg}")

    for k, t in REQUIRED.items():
        if not isinstance(e.get(k), t):
            bad(f"field {k} missing or not {t.__name__}")
    if "number" not in e or not (e["number"] is None or isinstance(e["number"], int)):
        bad("number must be an int or null")
    if e.get("hand") not in (None, "left", "right"):
        bad("hand must be left or right")
    if e.get("license") != BOOKS[book]["license"]:
        bad(f"license {e.get('license')!r} is not the book's")
    path = os.path.join(SCORES, e.get("file", ""))
    if not os.path.isfile(path):
        bad(f"missing file {e.get('file')}")
        return

    root = ET.parse(path).getroot()
    parts = root.findall("part-list/score-part")
    names = [p.findtext("part-name") for p in parts]
    want = ["Piano", "Teacher"] if e["teacherPart"] else ["Piano"]
    if names != want:
        bad(f"parts {names}, expected {want}")
    xml_parts = root.findall("part")
    staves = int(xml_parts[0].findtext("measure/attributes/staves") or 1)
    if e.get("hand") and staves != 1:
        bad("hand is set but the student part has more than one staff")
    if not e.get("hand") and staves != 2:
        bad("a student part without hand needs two staves (right, left)")
    counts = {len(p.findall("measure")) for p in xml_parts}
    if len(counts) != 1:
        bad(f"parts have different measure counts {sorted(counts)}")
    pickup = xml_parts[0].find("measure").get("implicit") == "yes"
    # implicit bars after the first are split by a repeat and may be short
    split_bars = {m.get("number") for m in xml_parts[0].findall("measure")[1:] if m.get("implicit") == "yes"}

    score = music21.converter.parse(path)
    first_ts = score.recurse().getElementsByClass(music21.meter.TimeSignature).first()
    if first_ts is None or first_ts.ratioString != e["time"]:
        bad(f"time {first_ts.ratioString if first_ts else None} != index {e['time']}")
    # the piece key must be the printed key of one of the parts (No. 2 prints none for the student)
    names = []
    for part in score.parts:
        ks = part.recurse().getElementsByClass(music21.key.KeySignature).first()
        if ks is None:
            continue
        k = ks if isinstance(ks, music21.key.Key) else ks.asKey("major")
        name = k.tonic.name.replace("-", "b")
        names.append(name if k.mode == "major" else name.lower())
    if e["key"] not in names:
        bad(f"key {names} != index {e['key']}")

    for part in score.parts:
        measures = list(part.getElementsByClass(music21.stream.Measure))
        ts = None
        for i, m in enumerate(measures):
            ts = m.timeSignature or ts
            bar = ts.barDuration.quarterLength
            voices = list(m.voices) or [m]
            for vi, v in enumerate(voices, 1):
                # invisible spacer rests count; grace notes have no duration
                length = sum(n.quarterLength for n in v.notesAndRests)
                if any(r.fullMeasure in (True, "always") for r in v.getElementsByClass(music21.note.Rest)):
                    length = bar
                edge = (pickup and (i == 0 or i == len(measures) - 1)) or str(m.number) in split_bars
                # triplets sum to floats like 4.000000000000001
                if abs(length - bar) > 1e-6 and not (edge and length < bar):
                    bad(f"{part.partName or part.id} m{m.number}: voice {vi} lasts {length}, bar is {bar}")
            for n in m.recurse().notes:
                for p in n.pitches:
                    if p.midi not in PIANO_MIDI:
                        bad(f"m{m.number}: {p.nameWithOctave} is outside the piano")


def check_book(book, problems):
    with open(os.path.join(SCORES, book, "index.json"), encoding="utf-8") as f:
        index = json.load(f)
    ids = [e.get("id") for e in index]
    if len(set(ids)) != len(ids):
        problems.append("duplicate ids")
    numbers = [e["number"] for e in index if e.get("number") is not None]
    if numbers != sorted(numbers):
        problems.append(f"{book}: numbered entries are not in order")
    if book == "beyer":
        # preparatory drills (prep-*) come first and the scale appendix (scale-*) last
        groups = [0 if e["id"].startswith("prep-") else 2 if e["id"].startswith("scale-") else 1 for e in index]
        if groups != sorted(groups):
            problems.append("entries are not ordered prep-*, numbered pieces, scale-*")
        for e, g in zip(index, groups):
            if (g == 1) != (e.get("number") is not None):
                problems.append(f"{e['id']}: only numbered pieces may have a number")
    elif ids != sorted(ids):
        problems.append(f"{book}: entries are not in id order")
    listed = {e["file"] for e in index}
    for fn in os.listdir(os.path.join(SCORES, book)):
        if fn.endswith(".musicxml") and f"{book}/{fn}" not in listed:
            problems.append(f"{book}/{fn} is not in index.json")
    for e in index:
        check_entry(book, e, problems)
    return len(index)


def main():
    problems = []
    for book in sys.argv[1:] or list(BOOKS):
        n = check_book(book, problems)
        print(f"{book}: {n} entries")
    for p in problems:
        print(p)
    print(f"{len(problems)} problems")
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
