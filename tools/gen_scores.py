#!/usr/bin/env python3
"""Generate the bundled beginner scores (public-domain / traditional tunes) as MusicXML.

Run from the repo root: python3 tools/gen_scores.py
Writes app/src/main/assets/scores/*.musicxml and index.json.

Token syntax per measure: "D5:q", "F#5:8", "Bb4:h.", chords "C4+E4+G4:h", rests "r:q".
Durations: w h q 8 16, a trailing "." dots the note.
"""
import json
import os
from xml.sax.saxutils import escape

DIVISIONS = 4
DUR = {"w": 16, "h": 8, "q": 4, "8": 2, "16": 1}
TYPE = {"w": "whole", "h": "half", "q": "quarter", "8": "eighth", "16": "16th"}

PIECES = [
    {
        "id": "twinkle",
        "title": "Twinkle, Twinkle, Little Star",
        "zh": "小星星",
        "composer": "Traditional",
        "fifths": 0,
        "time": (4, 4),
        "bpm": 90,
        "rh": [
            "C4:q C4:q G4:q G4:q", "A4:q A4:q G4:h", "F4:q F4:q E4:q E4:q", "D4:q D4:q C4:h",
            "G4:q G4:q F4:q F4:q", "E4:q E4:q D4:h", "G4:q G4:q F4:q F4:q", "E4:q E4:q D4:h",
            "C4:q C4:q G4:q G4:q", "A4:q A4:q G4:h", "F4:q F4:q E4:q E4:q", "D4:q D4:q C4:h",
        ],
        "lh": [
            "C3:w", "F3:h C3:h", "G2:h C3:h", "G2:h C3:h",
            "C3:h G2:h", "C3:h G2:h", "C3:h G2:h", "C3:h G2:h",
            "C3:w", "F3:h C3:h", "G2:h C3:h", "G2:h C3:h",
        ],
    },
    {
        "id": "mary",
        "title": "Mary Had a Little Lamb",
        "zh": "玛丽有只小羊羔",
        "composer": "Traditional",
        "fifths": 0,
        "time": (4, 4),
        "bpm": 96,
        "rh": [
            "E4:q D4:q C4:q D4:q", "E4:q E4:q E4:h", "D4:q D4:q D4:h", "E4:q G4:q G4:h",
            "E4:q D4:q C4:q D4:q", "E4:q E4:q E4:q E4:q", "D4:q D4:q E4:q D4:q", "C4:w",
        ],
        "lh": ["C3:w", "C3:w", "G2:w", "C3:w", "C3:w", "C3:w", "G2:w", "C3:w"],
    },
    {
        "id": "ode-to-joy",
        "title": "Ode to Joy",
        "zh": "欢乐颂",
        "composer": "L. v. Beethoven",
        "fifths": 0,
        "time": (4, 4),
        "bpm": 100,
        "rh": [
            "E4:q E4:q F4:q G4:q", "G4:q F4:q E4:q D4:q", "C4:q C4:q D4:q E4:q", "E4:q. D4:8 D4:h",
            "E4:q E4:q F4:q G4:q", "G4:q F4:q E4:q D4:q", "C4:q C4:q D4:q E4:q", "D4:q. C4:8 C4:h",
        ],
        "lh": ["C3:w", "G2:w", "C3:w", "G2:w", "C3:w", "G2:w", "C3:w", "G2:h C3:h"],
    },
    {
        "id": "minuet-in-g",
        "title": "Minuet in G (BWV Anh. 114, simplified left hand)",
        "zh": "G 大调小步舞曲（简化左手）",
        "composer": "C. Petzold",
        "fifths": 1,
        "time": (3, 4),
        "bpm": 80,
        "rh": [
            "D5:q G4:8 A4:8 B4:8 C5:8", "D5:q G4:q G4:q", "E5:q C5:8 D5:8 E5:8 F#5:8", "G5:q G4:q G4:q",
            "C5:q D5:8 C5:8 B4:8 A4:8", "B4:q C5:8 B4:8 A4:8 G4:8", "F#4:q G4:8 A4:8 B4:8 G4:8", "A4:h.",
        ],
        "lh": ["G3+B3:h.", "B3:h.", "C4:h.", "B3:h.", "A3:h.", "G3:h.", "D4:h B3:q", "D3:h."],
    },
    {
        "id": "c-major-warmup",
        "title": "C Major Scale & Chords",
        "zh": "C 大调音阶与和弦",
        "composer": "Exercise",
        "fifths": 0,
        "time": (4, 4),
        "bpm": 72,
        "rh": [
            "C4:q D4:q E4:q F4:q", "G4:q A4:q B4:q C5:q", "C4+E4+G4:h F4+A4+C5:h", "G4+B4+D5:h C4+E4+G4:h",
        ],
        "lh": ["C3:q D3:q E3:q F3:q", "G3:q A3:q B3:q C4:q", "C3:h F2:h", "G2:h C3:h"],
    },
]

STEP_ALTER = {"#": 1, "b": -1, "": 0}


def parse_pitch(p):
    step = p[0]
    rest = p[1:]
    alter = ""
    if rest and rest[0] in "#b":
        alter, rest = rest[0], rest[1:]
    return step, STEP_ALTER[alter], int(rest)


def parse_token(tok):
    pitches, dur = tok.split(":")
    dotted = dur.endswith(".")
    base = dur.rstrip(".")
    length = DUR[base] * 3 // 2 if dotted else DUR[base]
    return pitches, base, dotted, length


def note_xml(pitch, base, dotted, length, staff, chord):
    out = ["      <note>"]
    if chord:
        out.append("        <chord/>")
    if pitch == "r":
        out.append("        <rest/>")
    else:
        step, alter, octave = parse_pitch(pitch)
        out.append("        <pitch>")
        out.append(f"          <step>{step}</step>")
        if alter:
            out.append(f"          <alter>{alter}</alter>")
        out.append(f"          <octave>{octave}</octave>")
        out.append("        </pitch>")
    out.append(f"        <duration>{length}</duration>")
    out.append(f"        <voice>{1 if staff == 1 else 5}</voice>")
    out.append(f"        <type>{TYPE[base]}</type>")
    if dotted:
        out.append("        <dot/>")
    if pitch != "r" and parse_pitch(pitch)[1]:
        out.append(f"        <accidental>{'sharp' if parse_pitch(pitch)[1] > 0 else 'flat'}</accidental>")
    out.append(f"        <staff>{staff}</staff>")
    out.append("      </note>")
    return out


def staff_xml(tokens, staff):
    out = []
    total = 0
    for tok in tokens.split():
        pitches, base, dotted, length = parse_token(tok)
        for i, p in enumerate(pitches.split("+")):
            out += note_xml(p, base, dotted, length, staff, chord=i > 0)
        total += length
    return out, total


def build(piece):
    beats, beat_type = piece["time"]
    measure_len = DIVISIONS * 4 * beats // beat_type
    lines = [
        '<?xml version="1.0" encoding="UTF-8" standalone="no"?>',
        '<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 3.1 Partwise//EN" '
        '"http://www.musicxml.org/dtds/partwise.dtd">',
        '<score-partwise version="3.1">',
        f"  <work><work-title>{escape(piece['title'])}</work-title></work>",
        "  <identification>",
        f"    <creator type=\"composer\">{escape(piece['composer'])}</creator>",
        "    <rights>Public domain</rights>",
        "  </identification>",
        "  <part-list>",
        '    <score-part id="P1"><part-name>Piano</part-name></score-part>',
        "  </part-list>",
        '  <part id="P1">',
    ]
    for i, (rh, lh) in enumerate(zip(piece["rh"], piece["lh"])):
        lines.append(f'    <measure number="{i + 1}">')
        if i == 0:
            lines += [
                "      <attributes>",
                f"        <divisions>{DIVISIONS}</divisions>",
                f"        <key><fifths>{piece['fifths']}</fifths></key>",
                f"        <time><beats>{beats}</beats><beat-type>{beat_type}</beat-type></time>",
                "        <staves>2</staves>",
                "        <clef number=\"1\"><sign>G</sign><line>2</line></clef>",
                "        <clef number=\"2\"><sign>F</sign><line>4</line></clef>",
                "      </attributes>",
                '      <direction placement="above"><direction-type>'
                f'<metronome><beat-unit>quarter</beat-unit><per-minute>{piece["bpm"]}</per-minute></metronome>'
                f'</direction-type><sound tempo="{piece["bpm"]}"/></direction>',
            ]
        rh_xml, rh_len = staff_xml(rh, 1)
        lh_xml, lh_len = staff_xml(lh, 2)
        assert rh_len == measure_len, (piece["id"], i + 1, "rh", rh_len)
        assert lh_len == measure_len, (piece["id"], i + 1, "lh", lh_len)
        lines += rh_xml
        lines.append(f"      <backup><duration>{rh_len}</duration></backup>")
        lines += lh_xml
        if i == len(piece["rh"]) - 1:
            lines.append('      <barline location="right"><bar-style>light-heavy</bar-style></barline>')
        lines.append("    </measure>")
    lines += ["  </part>", "</score-partwise>", ""]
    return "\n".join(lines)


def main():
    out_dir = os.path.join("app", "src", "main", "assets", "scores")
    os.makedirs(out_dir, exist_ok=True)
    index = []
    for piece in PIECES:
        assert len(piece["rh"]) == len(piece["lh"]), piece["id"]
        name = f"{piece['id']}.musicxml"
        with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
            f.write(build(piece))
        index.append({"file": name, "title": piece["title"], "zh": piece["zh"], "bpm": piece["bpm"]})
    with open(os.path.join(out_dir, "index.json"), "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
