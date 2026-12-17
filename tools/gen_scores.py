#!/usr/bin/env python3
"""Generate the bundled beginner scores (public-domain / traditional tunes) as MusicXML.

Run from the repo root: python3 tools/gen_scores.py
Writes app/src/main/assets/scores/*.musicxml and index.json (entries of other tools are kept).

Token syntax per measure: "D5:q", "F#5:8", "Bb4:h.", chords "C4+E4+G4:h", rests "r:q".
Durations: w h q 8 16, a trailing "." dots the note. "-3" after the duration prints finger 3
("G4:q-3"; chords list one finger per pitch, "C3+G3:w-51"). A trailing "~" ties the note
to the next token of the same pitch ("C4:w~", then "C4:h." in the next measure).
"pickup" is the length of an upbeat first measure in quarters; the last measure is short by as much.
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
        "mark_key_accidentals": True,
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
    {
        # The chorus as sung today, not Pierpont's 1857 one. Melody checked against
        # commons.wikimedia.org/wiki/File:Jingle_Bells_refrain_vector.svg (public domain; G major, half the note values).
        "id": "jingle-bells",
        "title": "Jingle Bells (chorus)",
        "zh": "铃儿响叮当",
        "composer": "J. L. Pierpont",
        "fifths": 0,
        "time": (4, 4),
        "bpm": 100,
        "rh": [
            "E4:q-3 E4:q E4:h", "E4:q E4:q E4:h", "E4:q G4:q-5 C4:q.-1 D4:8-2", "E4:w-3",
            "F4:q-4 F4:q F4:q. F4:8", "F4:q E4:q-3 E4:q E4:8 E4:8", "E4:q D4:q-2 D4:q E4:q-3", "D4:h-2 G4:h-5",
            "E4:q-3 E4:q E4:h", "E4:q E4:q E4:h", "E4:q G4:q-5 C4:q.-1 D4:8-2", "E4:w-3",
            "F4:q-4 F4:q F4:q. F4:8", "F4:q E4:q-3 E4:q E4:8 E4:8", "G4:q-5 G4:q F4:q-4 D4:q-2", "C4:w-1",
        ],
        "lh": [
            "C3:h-5 G3:h-1", "C3:h G3:h", "C3:h G3:h", "C3:w-5",
            "F3:w-2", "C3:w-5", "D3:w-4", "G3:w-1",
            "C3:h-5 G3:h-1", "C3:h G3:h", "C3:h G3:h", "C3:w-5",
            "F3:w-2", "C3:w-5", "G3:w-1", "C3+G3:w-51",
        ],
    },
    {
        # Melody checked against commons.wikimedia.org/wiki/File:We_Wish_You_A_Merry_Christmas.mid (CC0, G major).
        # Differences, as commonly sung: bar 4 ends D D, and bar 13 is in quarters ("Good tidings for Christmas").
        "id": "we-wish-you-a-merry-christmas",
        "title": "We Wish You a Merry Christmas",
        "zh": "祝你圣诞快乐",
        "composer": "Traditional",
        "fifths": 1,
        "time": (3, 4),
        "pickup": 1,
        "bpm": 96,
        "rh": [
            "D4:q-1",
            "G4:q-3 G4:8 A4:8-4 G4:8-3 F#4:8-2", "E4:q-1 E4:q E4:q", "A4:q-4 A4:8 B4:8-5 A4:8-4 G4:8-3", "F#4:q-2 D4:q-1 D4:q",
            "B4:q-4 B4:8 C5:8-5 B4:8-4 A4:8-3", "G4:q-2 E4:q-1 D4:8-1 D4:8", "E4:q-2 A4:q-5 F#4:q-3", "G4:h-4 D4:q-1",
            "G4:q-4 G4:q G4:q", "F#4:h-3 F#4:q", "G4:q-4 F#4:q-3 E4:q-2", "D4:h-1 A4:q-3",
            "B4:q-4 A4:q-3 G4:q-2", "D5:q-5 D4:q-1 D4:8 D4:8", "E4:q-2 A4:q-5 F#4:q-3", "G4:h-4",
        ],
        "lh": [
            "r:q",
            "G2:h.-5", "C3:h.-2", "A2:h.-4", "D3:h.-1",
            "B2:h.-3", "E3:h.-1", "C3:h-2 D3:q-1", "G2:h.-5",
            "G2:h.", "D3:h.-1", "A2:h.-4", "D3:h.-1",
            "G2:h.-5", "B2:h.-3", "C3:h-2 D3:q-1", "G2+D3:h-51",
        ],
    },
    {
        # Own beginner arrangement. Melody checked bar by bar against
        # resoundschool.com/wp-content/uploads/Santa-Claus-is-Coming-to-Town-Sheet-Music.pdf
        # (C major, 4/4, 1-beat pickup); bars 1-16 (pickup + "You better watch out" and
        # "He's making a list"), without the bridge and the final repeat. The last bar drops
        # the pickup "He" of the bridge so the held C4 is 3 beats, balancing the pickup.
        "id": "santa-claus-is-comin-to-town",
        "title": "Santa Claus Is Comin' to Town",
        "zh": "圣诞老人进城",
        "composer": "J. Fred Coots",
        "rights": "© 1934 (Renewed) EMI Feist Catalog Inc.",
        "fifths": 0,
        "time": (4, 4),
        "pickup": 1,
        "bpm": 108,
        "rh": [
            "G4:q-3",
            "E4:8-1 F4:8-2 G4:q-3 G4:q. G4:8",
            "A4:8-3 B4:8-4 C5:q-5 C5:h",
            "E4:8-1 F4:8-2 G4:q-3 G4:q G4:q",
            "A4:8-4 G4:8-3 F4:q-2 F4:h",
            "E4:q-3 G4:q-5 C4:q-1 E4:q-3",
            "D4:q-2 F4:h-4 B3:q-1",
            "C4:w-1~",
            "C4:h. r:8 G4:8-5",
            "E4:8-3 F4:8-4 G4:q-5 G4:q. G4:8",
            "A4:8-3 B4:8-4 C5:q-5 C5:h",
            "E4:8-3 F4:8-4 G4:q-5 G4:q G4:q",
            "A4:8-4 G4:8-3 F4:q-2 F4:h",
            "E4:q-3 G4:q-5 C4:q-1 E4:q-3",
            "D4:q-2 F4:h-4 B3:q-1",
            "C4:w-1~",
            "C4:h.",
        ],
        "lh": [
            "r:q",
            "C3:w-5",
            "F3:w-2",
            "C3:w-5",
            "F3:w-2",
            "C3:h-5 A2:h-4",
            "D3:h-4 G2:h-5",
            "C3:w-5",
            "C3:h. r:q",
            "C3:w-5",
            "F3:w-2",
            "C3:w-5",
            "F3:w-2",
            "C3:h-5 A2:h-4",
            "D3:h-4 G2:h-5",
            "C3:w-5",
            "C3+G3:h.-51",
        ],
    },
    {
        # Own beginner arrangement. Melody checked bar by bar against
        # pianoandsynth.com/rudolph-the-red-nosed-reindeer-mastering-christmas-songs-on-the-piano-and-keyboard/
        # (lead sheet and melody MIDI, C major, 4/4). Bars 1-8, the bridge (bars 17-24 of the
        # song) and the final 8 bars: 24 bars; the second verse ("All of the other reindeer")
        # is left out.
        "id": "rudolph-the-red-nosed-reindeer",
        "title": "Rudolph the Red-Nosed Reindeer",
        "zh": "红鼻子驯鹿鲁道夫",
        "composer": "Johnny Marks",
        "rights": "© 1939 (Renewed) St. Nicholas Music Inc.",
        "fifths": 0,
        "time": (4, 4),
        "bpm": 100,
        "rh": [
            "G4:8-3 A4:q-4 G4:8-3 E4:q-1 C5:q-5",
            "A4:q-4 G4:h.-3",
            "G4:8-3 A4:8-4 G4:8-3 A4:8-4 G4:q-3 C5:q-5",
            "B4:w-5",
            "F4:8-3 G4:q-4 F4:8-3 D4:q-1 B4:q-5",
            "A4:q-4 G4:h.-3",
            "G4:8-3 A4:8-4 G4:8-3 A4:8-4 G4:q-3 A4:q-4",
            "E4:w-1",
            "A4:q-1 A4:q C5:q-3 A4:q",
            "G4:q-3 E4:8-1 G4:8-3~ G4:h",
            "F4:q-2 A4:q-4 G4:q-3 F4:q-2",
            "E4:w-1",
            "D4:q-1 E4:q-2 G4:q-3 A4:q-4",
            "B4:q-5 B4:q B4:h",
            "C5:q-5 C5:q B4:q-4 A4:q-3",
            "G4:q-3 F4:8-2 D4:8-1~ D4:h",
            "G4:8-3 A4:q-4 G4:8-3 E4:q-1 C5:q-5",
            "A4:q-4 G4:h.-3",
            "G4:8-3 A4:8-4 G4:8-3 A4:8-4 G4:q-3 C5:q-5",
            "B4:w-5",
            "F4:8-3 G4:q-4 F4:8-3 D4:q-1 B4:q-5",
            "A4:q-4 G4:h.-3",
            "G4:8-3 A4:8-4 G4:8-3 A4:8-4 G4:q-3 D5:q-5",
            "C5:w-4",
        ],
        "lh": [
            "C3:h-5 G3:h-1",
            "C3:w-5",
            "G2:h-5 D3:h-1",
            "G2:w-5",
            "G2:h-5 D3:h-1",
            "G2:w-5",
            "C3:h-5 G3:h-1",
            "C3:w-5",
            "F3:w-2",
            "C3:w-5",
            "D3:h-4 G2:h-5",
            "C3:w-5",
            "G2:h-5 D3:h-1",
            "G2:w-5",
            "D3:w-4",
            "G2:w-5",
            "C3:h-5 G3:h-1",
            "C3:w-5",
            "G2:h-5 D3:h-1",
            "G2:w-5",
            "G2:h-5 D3:h-1",
            "G2:w-5",
            "G2:h-5 D3:h-1",
            "C3+G3:w-51",
        ],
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


def key_alter(step, fifths):
    if fifths >= 0:
        return 1 if step in "FCGDAEB"[:fifths] else 0
    return -1 if step in "BEADGCF"[:-fifths] else 0


def parse_token(tok):
    tie = tok.endswith("~")
    if tie:
        tok = tok[:-1]
    pitches, dur = tok.split(":")
    dur, _, fingers = dur.partition("-")
    dotted = dur.endswith(".")
    base = dur.rstrip(".")
    length = DUR[base] * 3 // 2 if dotted else DUR[base]
    return pitches, base, dotted, length, fingers, tie


def note_xml(pitch, base, dotted, length, staff, chord, finger, accidental, tie_start=False, tie_stop=False):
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
    if tie_stop:
        out.append('        <tie type="stop"/>')
    if tie_start:
        out.append('        <tie type="start"/>')
    out.append(f"        <voice>{1 if staff == 1 else 5}</voice>")
    out.append(f"        <type>{TYPE[base]}</type>")
    if dotted:
        out.append("        <dot/>")
    if accidental:
        out.append(f"        <accidental>{'sharp' if parse_pitch(pitch)[1] > 0 else 'flat'}</accidental>")
    out.append(f"        <staff>{staff}</staff>")
    if finger and not tie_stop and not tie_start:
        place = ' placement="below"' if staff == 2 else ""
        out.append(f"        <notations><technical><fingering{place}>{finger}</fingering></technical></notations>")
    elif finger or tie_stop or tie_start:
        out.append("        <notations>")
        if tie_stop:
            out.append('          <tied type="stop"/>')
        if tie_start:
            out.append('          <tied type="start"/>')
        if finger:
            place = ' placement="below"' if staff == 2 else ""
            out.append(f"          <technical><fingering{place}>{finger}</fingering></technical>")
        out.append("        </notations>")
    out.append("      </note>")
    return out


def staff_xml(tokens, staff, piece, tied=None):
    out = []
    total = 0
    tied = set() if tied is None else tied
    for tok in tokens.split():
        pitches, base, dotted, length, fingers, tie = parse_token(tok)
        pitches = pitches.split("+")
        assert len(fingers) in (0, len(pitches)), tok
        assert tied <= set(pitches), (tok, "tie must continue on the same pitch")
        stops = tied
        tied = {p for p in pitches if tie and p != "r"}
        for i, p in enumerate(pitches):
            accidental = False
            if p != "r":
                step, alter, _ = parse_pitch(p)
                in_key = alter == key_alter(step, piece["fifths"])
                assert in_key or alter, (tok, "naturals against the key are not supported")
                accidental = alter and (not in_key or piece.get("mark_key_accidentals"))
            out += note_xml(p, base, dotted, length, staff, i > 0, fingers[i:i + 1], accidental,
                            tie_start=tie and p != "r", tie_stop=p in stops)
        total += length
    return out, total, tied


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
        f"    <rights>{escape(piece.get('rights', 'Public domain'))}</rights>",
        "  </identification>",
        "  <part-list>",
        '    <score-part id="P1"><part-name>Piano</part-name></score-part>',
        "  </part-list>",
        '  <part id="P1">',
    ]
    pickup = piece.get("pickup", 0) * DIVISIONS
    rh_tied, lh_tied = set(), set()
    for i, (rh, lh) in enumerate(zip(piece["rh"], piece["lh"])):
        if pickup:
            lines.append(f'    <measure number="{i}"' + (' implicit="yes">' if i == 0 else ">"))
        else:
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
        rh_xml, rh_len, rh_tied = staff_xml(rh, 1, piece, rh_tied)
        lh_xml, lh_len, lh_tied = staff_xml(lh, 2, piece, lh_tied)
        want = measure_len
        if pickup and i == 0:
            want = pickup
        elif pickup and i == len(piece["rh"]) - 1:
            want = measure_len - pickup
        assert rh_len == want, (piece["id"], i + 1, "rh", rh_len)
        assert lh_len == want, (piece["id"], i + 1, "lh", lh_len)
        lines += rh_xml
        lines.append(f"      <backup><duration>{rh_len}</duration></backup>")
        lines += lh_xml
        if i == len(piece["rh"]) - 1:
            lines.append('      <barline location="right"><bar-style>light-heavy</bar-style></barline>')
        lines.append("    </measure>")
    assert not rh_tied and not lh_tied, (piece["id"], "dangling tie")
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
    index_path = os.path.join(out_dir, "index.json")
    # Keep the order of what is there, with other tools' entries (The Entertainer); new pieces go last.
    with open(index_path, encoding="utf-8") as f:
        old = json.load(f)
    ours = {e["file"]: e for e in index}
    index = [ours.pop(e["file"], e) for e in old] + list(ours.values())
    with open(index_path, "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
