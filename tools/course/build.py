#!/usr/bin/env python3
"""Build a course book's scores from its text sources in tools/<book>/src/.

Run from the repo root: python3 tools/course/build.py [BOOK ...]   (all books in books.py by default)
Writes app/src/main/assets/scores/<book>/*.musicxml and index.json. Standard library only.

Source format (one file per index entry, `%` starts a comment):

    id: beyer-003            header lines, `key: value`, until the first [section]
    number: 3                printed number (Beyer Op. 101); omit when the book has none
    label: 第3条
    title: The Train         optional printed title, shown next to the label
    group: 中央 C            optional heading on the course page; consecutive entries share it
    composer: Anton Dvorak   optional; the book's author when omitted
    key: C                   C G D F ... (major) or a e d ... (minor)
    time: 4/4
    bpm: 88                  target speed in quarter notes per minute
    tempo: Moderato          printed tempo word (optional)
    clefs: G G               student staves; one clef per staff
    tclefs: F F              teacher (secondo) staves; omit when there is no teacher part
    skey: C / tkey: G        printed key of the student / teacher part when it differs from key
    hand: left               optional; every student note belongs to this hand
    fingering: above         optional; where the student fingering is printed (default: right hand
                             above, left hand below)
    pickup: yes              first measure is an upbeat
    pages: 19                scan pages, for the README
    focus: ...               optional, one sentence
    [S1] [S2] [T1] [T2]      staff contents: S = student, T = teacher

Staff contents are measures separated by bar lines: `|` normal, `||` double, `|.` final,
`:|` end repeat, `|:` start repeat (written before the measure), `:|:` both.
Bar lines, time/key changes and drill numbers are taken from S1 only.

Events: `c4` `f#5` `bb3` `en4` (natural) with `:4` (1 2 4 8 16 32, dots `.`); the
duration carries over to the next event. `<c4 e4 g4>:2` chord, `r:4` rest, `R` whole-measure
rest, `s:4` invisible rest. Suffixes: `-3` fingering (inside chords per pitch: `<c4-1 g4-5>`),
`~` tie, `'` staccato, `>` accent, `@` fermata, `?` force accidental, `(` `)` slur start/stop
(one slur open per voice; `)(` ends one and starts the next; `(*` … `)*` is a slur that
runs into the other staff or voice, one open at a time). `^d5:8` grace note.
`3[ c5:8 d5 e5 ]` triplet. `&&` separates two voices of one staff in a measure.
Directions before an event: `{p}` `{mf}` ... dynamics, `{<}` `{>}` `{!}` hairpin start/stop,
`{w:text}` words above, `{wb:text}` words below, `{T:Moderato}` tempo word, `{8va}` … `{8va!}` octave line (pitches stay as sounding),
`{n:7}` drill number, `{time:3/4}` `{key:G}` `{clef:F}` (at the start of a staff's measure, or
before any event for a mid-measure change), `{ending:1}` volta (on each bar it covers) and
`{short}` an intentionally incomplete bar (both in S1).
"""
import json
import math
import os
import re
import sys
from fractions import Fraction
from xml.sax.saxutils import escape

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from books import BOOKS  # noqa: E402

BOOK = None  # the books.BOOKS entry being built

DIV = 24  # divisions per quarter: covers 32nds and triplet 8ths/16ths
TYPES = {1: "whole", 2: "half", 4: "quarter", 8: "eighth", 16: "16th", 32: "32nd"}
DYNAMICS = {"pp", "p", "mp", "mf", "f", "ff", "sf", "sfz", "fp"}
MAJOR = {"Cb": -7, "Gb": -6, "Db": -5, "Ab": -4, "Eb": -3, "Bb": -2, "F": -1, "C": 0, "G": 1, "D": 2,
         "A": 3, "E": 4, "B": 5, "F#": 6, "C#": 7}
MINOR = {"ab": -7, "eb": -6, "bb": -5, "f": -4, "c": -3, "g": -2, "d": -1, "a": 0, "e": 1, "b": 2,
         "f#": 3, "c#": 4, "g#": 5, "d#": 6, "a#": 7}
SHARP_ORDER = "FCGDAEB"
STEP_SEMI = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
CLEFS = {"G": ("G", 2), "F": ("F", 4), "C": ("C", 3)}

class SrcError(Exception):
    pass


def key_fifths(key):
    if key in MAJOR:
        return MAJOR[key], "major"
    if key in MINOR:
        return MINOR[key], "minor"
    raise SrcError(f"unknown key {key!r}")


def key_alters(fifths):
    alters = {s: 0 for s in "CDEFGAB"}
    if fifths > 0:
        for s in SHARP_ORDER[:fifths]:
            alters[s] = 1
    for s in SHARP_ORDER[::-1][: -fifths if fifths < 0 else 0]:
        alters[s] = -1
    return alters


PITCH_RE = re.compile(r"^([a-g])(##|#|bb|b|n)?(\d)$")


def parse_pitch(text):
    m = PITCH_RE.match(text)
    if not m:
        raise SrcError(f"bad pitch {text!r}")
    step = m.group(1).upper()
    acc = m.group(2)
    alter = {None: None, "n": 0, "#": 1, "##": 2, "b": -1, "bb": -2}[acc]
    return step, alter, int(m.group(3))


class Note:
    def __init__(self):
        self.pitches = []  # (step, alter or None, octave, fingering, tie, force)
        self.rest = False
        self.invisible = False
        self.measure_rest = False
        self.dur = None  # Fraction of a whole note, before tuplet scaling
        self.base = 4
        self.dots = 0
        self.tuplet = None  # "start" / "stop" / "mid"
        self.in_tuplet = False
        self.grace = False
        self.staccato = False
        self.accent = False
        self.fermata = False
        self.slur = ""  # "(" start, ")" stop, ")(" both
        self.cross = set()  # marks of self.slur that belong to the cross-staff slur
        self.directions = []

    def length(self):
        if self.grace:
            return Fraction(0)
        d = Fraction(1, self.base) * (2 - Fraction(1, 2 ** self.dots))
        if self.in_tuplet:
            d = d * Fraction(2, 3)
        return d


EVENT_RE = re.compile(
    r"^(\^)?(<[^>]*>|[a-g](?:##|#|bb|b|n)?\d|r|s|R)(?::(\d+)(\.*))?([-\d~'>@?()*]*)$"
)


def parse_voice(tokens, state, where):
    """tokens of one voice in one measure -> list of Note"""
    notes = []
    pending_dirs = []
    in_tuplet = False
    tuplet_first = False
    for tok in tokens:
        if tok.startswith("{"):
            pending_dirs.append(tok[1:-1])
            continue
        if tok == "3[":
            in_tuplet, tuplet_first = True, True
            continue
        if tok == "]":
            if not notes or not in_tuplet:
                raise SrcError(f"{where}: stray ]")
            notes[-1].tuplet = "stop"
            in_tuplet = False
            continue
        m = EVENT_RE.match(tok)
        if not m:
            raise SrcError(f"{where}: cannot parse {tok!r}")
        n = Note()
        n.grace = bool(m.group(1))
        body = m.group(2)
        if m.group(3):
            base = int(m.group(3))
            if base not in TYPES:
                raise SrcError(f"{where}: bad duration in {tok!r}")
            if not n.grace:
                state["base"], state["dots"] = base, len(m.group(4))
            n.base, n.dots = base, len(m.group(4))
        else:
            n.base, n.dots = (8, 0) if n.grace else (state["base"], state["dots"])
        mods = m.group(5)
        n.staccato = "'" in mods
        n.accent = ">" in mods
        n.fermata = "@" in mods
        marks = re.findall(r"[()]\*?", mods)
        n.slur = "".join(k[0] for k in marks)
        n.cross = {k[0] for k in marks if k.endswith("*")}
        if n.slur not in ("", "(", ")", ")(") or mods.count("*") != len(n.cross):
            raise SrcError(f"{where}: bad slur marks in {tok!r}")
        if body == "R":
            n.rest = n.measure_rest = True
        elif body == "r":
            n.rest = True
        elif body == "s":
            n.rest = n.invisible = True
        elif body.startswith("<"):
            for pt in body[1:-1].split():
                pm = re.match(r"^([a-g](?:##|#|bb|b|n)?\d)((?:-\d)*)(~?)(\??)$", pt)
                if not pm:
                    raise SrcError(f"{where}: bad chord pitch {pt!r}")
                step, alter, octave = parse_pitch(pm.group(1))
                fing = pm.group(2)[1:] if pm.group(2) else None
                n.pitches.append([step, alter, octave, fing, bool(pm.group(3)), bool(pm.group(4))])
            if "~" in mods:
                for p in n.pitches:
                    p[4] = True
        else:
            step, alter, octave = parse_pitch(body)
            fm = re.findall(r"-(\d)", mods)
            n.pitches.append([step, alter, octave, "-".join(fm) or None, "~" in mods, "?" in mods])
        if in_tuplet:
            n.in_tuplet = True
            if tuplet_first:
                n.tuplet = "start"
                tuplet_first = False
        n.directions = pending_dirs
        pending_dirs = []
        notes.append(n)
    if in_tuplet:
        raise SrcError(f"{where}: unclosed tuplet")
    if pending_dirs:
        n = Note()
        n.rest = n.invisible = True
        n.base, n.dots = 4, 0
        n.directions = pending_dirs
        n.zero = True
        notes.append(n)
    return notes


TOKEN_RE = re.compile(r"\{[^}]*\}|\^?<[^>]*>\S*|\S+")
BAR_TOKENS = {"|", "||", "|.", ":|", "|:", ":|:"}


def split_measures(text):
    """-> list of (tokens, left_repeat, right_bar)"""
    toks = TOKEN_RE.findall(text)
    measures = []
    cur = []
    left = False
    next_left = False
    for t in toks:
        if t in BAR_TOKENS:
            if t == "|:":
                if cur:
                    raise SrcError("|: must follow a bar line")
                next_left = True
                left = True
                continue
            if not cur:
                raise SrcError(f"empty measure before {t}")
            measures.append((cur, left, t))
            cur = []
            left = t == ":|:"
            continue
        cur.append(t)
    if cur:
        measures.append((cur, left, "|"))
    return measures


def read_source(path):
    header = {}
    sections = {}
    current = None
    with open(path, encoding="utf-8") as f:
        for raw in f:
            line = raw.split("%", 1)[0].rstrip()
            if not line.strip():
                continue
            m = re.match(r"^\[(S1|S2|T1|T2)\]\s*$", line.strip())
            if m:
                current = m.group(1)
                sections[current] = []
                continue
            if current is None:
                k, _, v = line.partition(":")
                header[k.strip()] = v.strip()
            else:
                sections[current].append(line)
    return header, {k: " ".join(v) for k, v in sections.items()}


def fmt_dur(frac):
    v = frac * 4 * DIV
    if v.denominator != 1:
        raise SrcError(f"duration {frac} not representable")
    return int(v)


def time_xml(time):
    # Peters prints 4/4 as C and 2/2 as alla breve
    symbols = {(4, 4): ' symbol="common"', (2, 2): ' symbol="cut"'} if BOOK["common_time"] else {}
    symbol = symbols.get(tuple(time), "")
    return f"<time{symbol}><beats>{time[0]}</beats><beat-type>{time[1]}</beat-type></time>"


def measure_len(time):
    b, t = time
    return Fraction(b, t)


class Builder:
    def __init__(self, header, sections, name):
        self.h = header
        self.name = name
        self.sec = sections
        self.student_staves = header["clefs"].split()
        self.teacher_staves = header.get("tclefs", "").split()
        for i in range(len(self.student_staves)):
            if f"S{i+1}" not in sections:
                raise SrcError(f"{name}: missing [S{i+1}]")
        for i in range(len(self.teacher_staves)):
            if f"T{i+1}" not in sections:
                raise SrcError(f"{name}: missing [T{i+1}]")
        self.fifths, self.mode = key_fifths(header["key"])
        # the printed signature of a part can differ from the piece key (No. 2: student staff has none)
        self.part_keys = {p: key_fifths(header[f"{p.lower()}key"]) for p in ("S", "T") if header.get(f"{p.lower()}key")}
        b, t = header["time"].split("/")
        self.time = (int(b), int(t))
        self.bpm = int(header["bpm"])
        self.pickup = header.get("pickup", "no") == "yes"

    def staff_measures(self, sec):
        return split_measures(self.sec[sec])

    def build(self):
        s1 = self.staff_measures("S1")
        count = len(s1)
        staves = {}
        for prefix, clefs in (("S", self.student_staves), ("T", self.teacher_staves)):
            for i in range(len(clefs)):
                ms = self.staff_measures(f"{prefix}{i+1}")
                if len(ms) != count:
                    raise SrcError(f"{self.name}: {prefix}{i+1} has {len(ms)} measures, S1 has {count}")
                staves[f"{prefix}{i+1}"] = ms
        # global per-measure attributes from S1 directions
        time = self.time
        fifths = self.fifths
        self.measure_info = []
        for mi, (toks, left, right) in enumerate(s1):
            info = {"time": None, "key": None, "left": left, "right": right, "drill": None, "ending": None, "short": False}
            for t in toks:
                if t.startswith("{time:"):
                    b, tt = t[6:-1].split("/")
                    time = (int(b), int(tt))
                    info["time"] = time
                elif t.startswith("{key:"):
                    fifths = key_fifths(t[5:-1])
                    info["key"] = fifths
                elif t.startswith("{n:"):
                    info["drill"] = t[3:-1]
                elif t.startswith("{ending:"):
                    info["ending"] = t[8:-1]
                elif t == "{short}":
                    info["short"] = True
            info["cur_time"] = time
            self.measure_info.append(info)
        # consecutive bars with the same {ending:N} form one volta bracket
        for a, b in zip(self.measure_info, self.measure_info[1:]):
            if a["ending"] and a["ending"] == b["ending"] and a["right"] not in (":|", ":|:"):
                a["ending_open"] = b["ending_cont"] = True
        if self.measure_info[-1]["right"] == "|":
            self.measure_info[-1]["right"] = "|."
        parts = [("P1", "Piano", "S", self.student_staves)]
        if self.teacher_staves:
            parts.append(("P2", "Teacher", "T", self.teacher_staves))
        body = []
        for pid, pname, prefix, clefs in parts:
            body.append(self.part_xml(pid, prefix, clefs, staves, count))
        return self.wrap(parts, "\n".join(body))

    def wrap(self, parts, body):
        h = self.h
        title = f"{BOOK['short']} {h['label']}"
        plist = "\n".join(
            f'    <score-part id="{pid}"><part-name>{name}</part-name></score-part>' for pid, name, _, _ in parts
        )
        pages = h.get("pages", "")
        return f"""<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 3.1 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">
<score-partwise version="3.1">
  <work><work-title>{escape(title)}</work-title></work>
  <identification>
    <creator type="composer">{escape(h.get("composer") or BOOK["composer"])}</creator>
    <rights>{escape(BOOK["license"])}</rights>
    <encoding><software>tools/course/build.py</software></encoding>
    <source>{escape(BOOK["source"])} — {escape(BOOK["edition"])}, p. {escape(pages)}</source>
  </identification>
  <part-list>
{plist}
  </part-list>
{body}
</score-partwise>
"""

    def part_xml(self, pid, prefix, clefs, staves, count):
        nst = len(clefs)
        self._prefix = prefix
        out = [f'  <part id="{pid}">']
        fifths, mode = self.part_keys.get(prefix, (self.fifths, self.mode))
        key_alt = key_alters(fifths)
        ties = set()
        self._slurs = {}  # voice -> (staff, number) of its open slur
        cur_clefs = list(clefs)
        for mi in range(count):
            info = self.measure_info[mi]
            mtime = info["cur_time"]
            mlen = measure_len(mtime)
            number = mi if self.pickup else mi + 1
            # an incomplete bar inside the piece (a repeat that splits a bar) is implicit too
            implicit = ' implicit="yes"' if (self.pickup and mi == 0) or info["short"] else ""
            out.append(f'    <measure number="{number}"{implicit}>')
            if info["left"]:
                out.append('      <barline location="left"><bar-style>heavy-light</bar-style><repeat direction="forward"/></barline>')
            if info["ending"] and not info.get("ending_cont"):
                out.append(f'      <barline location="left"><ending number="{info["ending"]}" type="start">{info["ending"]}.</ending></barline>')
            attrs = []
            if mi == 0:
                attrs.append(f"<divisions>{DIV}</divisions>")
                attrs.append(f"<key><fifths>{fifths}</fifths><mode>{mode}</mode></key>")
                attrs.append(time_xml(self.time))
                if nst > 1:
                    attrs.append(f"<staves>{nst}</staves>")
                for i, c in enumerate(clefs):
                    sign, line = CLEFS[c]
                    attrs.append(f'<clef number="{i+1}"><sign>{sign}</sign><line>{line}</line></clef>')
            else:
                if info["key"]:
                    attrs.append(f"<key><fifths>{info['key'][0]}</fifths><mode>{info['key'][1]}</mode></key>")
                if info["time"]:
                    attrs.append(time_xml(info["time"]))
            if info["key"]:
                key_alt = key_alters(info["key"][0])
            # clef changes at measure start
            for si in range(nst):
                toks = staves[f"{prefix}{si+1}"][mi][0]
                for t in toks:
                    if not t.startswith("{"):
                        break  # a later {clef:} is a mid-measure change, emitted with its note
                    if t.startswith("{clef:"):
                        c = t[6:-1]
                        if mi > 0 or c != cur_clefs[si]:
                            sign, line = CLEFS[c]
                            attrs.append(f'<clef number="{si+1}"><sign>{sign}</sign><line>{line}</line></clef>')
                        cur_clefs[si] = c
                        break
            if attrs:
                out.append("      <attributes>" + "".join(attrs) + "</attributes>")
            if prefix == "S" and info["drill"]:
                out.append(f'      <direction placement="above"><direction-type><words font-weight="bold" font-size="12">{escape(info["drill"])}.</words></direction-type><staff>1</staff></direction>')
            first = True
            for si in range(nst):
                raw = staves[f"{prefix}{si+1}"][mi][0]
                lead = next((k for k, t in enumerate(raw) if not t.startswith("{")), len(raw))
                toks = [t for k, t in enumerate(raw)
                        if not re.match(r"^\{(time|key|n|ending):", t) and t != "{short}"
                        and not (k < lead and t.startswith("{clef:"))]
                voices = [[]]
                for t in toks:
                    if t == "&&":
                        voices.append([])
                    else:
                        voices[-1].append(t)
                acc_state = {}
                for vi, vt in enumerate(voices):
                    where = f"{self.name} {prefix}{si+1} m{mi+1} v{vi+1}"
                    notes = parse_voice(vt, self.state_for(prefix, si, vi), where)
                    if not first:
                        out.append(f"      <backup><duration>{fmt_dur(mlen)}</duration></backup>")
                    first = False
                    total = self.emit_voice(out, notes, si + 1, vi + 1 + si * 4, mlen, mtime, key_alt, acc_state, ties, where)
                    if total != mlen:
                        short_ok = (self.pickup and (mi == 0 or mi == count - 1)) or info["short"]
                        if total > mlen or not short_ok:
                            raise SrcError(f"{where}: voice lasts {total}, measure is {mlen}")
                        out.append(f"      <forward><duration>{fmt_dur(mlen - total)}</duration></forward>")
            right = info["right"]
            style = {"||": "light-light", "|.": "light-heavy", ":|": "light-heavy", ":|:": "light-heavy"}.get(right)
            closes = info["ending"] and not info.get("ending_open")
            if style or closes:
                rep = '<repeat direction="backward"/>' if right in (":|", ":|:") else ""
                end = f'<ending number="{info["ending"]}" type="stop"/>' if closes else ""
                bar = f"<bar-style>{style}</bar-style>" if style else ""
                out.append(f'      <barline location="right">{bar}{end}{rep}</barline>')
            out.append("    </measure>")
        if self._slurs:
            raise SrcError(f"{self.name}: {prefix} slur not closed")
        out.append("  </part>")
        return "\n".join(out)

    def state_for(self, prefix, si, vi):
        key = (prefix, si, vi)
        if not hasattr(self, "_states"):
            self._states = {}
        return self._states.setdefault(key, {"base": 4, "dots": 0})

    def beam_groups(self, notes, mtime):
        """per note: number of beams and group id, for eighths and shorter within a beat"""
        b, t = mtime
        if t == 8 and b % 3 == 0:
            beat = Fraction(3, 8)
        elif t == 2:
            beat = Fraction(1, 2)
        else:
            beat = Fraction(1, 4)
        info = []
        pos = Fraction(0)
        for n in notes:
            beams = 0
            if not n.rest and not n.grace and n.base >= 8:
                beams = int(math.log2(n.base)) - 2
            grp = int(pos // beat) if beams else None
            info.append((beams, grp))
            pos += n.length()
        result = [[] for _ in notes]
        i = 0
        while i < len(notes):
            beams, grp = info[i]
            if not beams:
                i += 1
                continue
            j = i
            while j + 1 < len(notes) and info[j + 1][0] and info[j + 1][1] == grp:
                j += 1
            if j > i:
                for k in range(i, j + 1):
                    nb = info[k][0]
                    for level in range(1, nb + 1):
                        prev = k > i and info[k - 1][0] >= level
                        nxt = k < j and info[k + 1][0] >= level
                        if prev and nxt:
                            v = "continue"
                        elif prev:
                            v = "end"
                        elif nxt:
                            v = "begin"
                        else:
                            v = "backward hook" if k == j else "forward hook"
                        result[k].append((level, v))
            i = j + 1
        return result

    def emit_voice(self, out, notes, staff, voice, mlen, mtime, key_alt, acc_state, ties, where):
        beams = self.beam_groups(notes, mtime)
        total = Fraction(0)
        for n, nb in zip(notes, beams):
            for d in n.directions:
                if d.startswith("clef:"):
                    sign, line = CLEFS[d[5:]]
                    out.append(f'      <attributes><clef number="{staff}"><sign>{sign}</sign><line>{line}</line></clef></attributes>')
                else:
                    out.append(self.direction(d, staff))
            if getattr(n, "zero", False):
                continue
            n.slur_xml = ""
            if n.slur.startswith(")"):
                key = "cross" if ")" in n.cross else voice
                if key not in self._slurs:
                    raise SrcError(f"{where}: slur stop without start")
                num = self._slurs.pop(key)[1]
                n.slur_xml += f'<slur type="stop" number="{num}"/>'
            if n.slur.endswith("("):
                key = "cross" if "(" in n.cross else voice
                if key in self._slurs:
                    raise SrcError(f"{where}: slur start inside an open slur")
                # other open slurs on this staff, or one across staves (staff 0), need their own number
                used = {num for st, num in self._slurs.values() if key == "cross" or st in (staff, 0)}
                num = min(set(range(1, 7)) - used)
                self._slurs[key] = (0 if key == "cross" else staff, num)
                n.slur_xml += f'<slur type="start" number="{num}"/>'
            length = mlen if n.measure_rest else n.length()
            total += length
            if n.rest:
                pobj = ' print-object="no"' if n.invisible else ""
                rest = '<rest measure="yes"/>' if n.measure_rest else "<rest/>"
                typ = "" if n.measure_rest else f"<type>{TYPES[n.base]}</type>" + "<dot/>" * n.dots
                tm = self.time_mod(n)
                out.append(f"      <note{pobj}>{rest}<duration>{fmt_dur(length)}</duration><voice>{voice}</voice>{typ}{tm}<staff>{staff}</staff>{self.notations(n, None)}</note>")
                continue
            for pi, (step, alter, octave, fing, tie, force) in enumerate(n.pitches):
                eff = key_alt[step] if alter is None else alter
                # an unmarked note keeps an accidental set earlier in the measure
                if alter is None and (step, octave) in acc_state:
                    eff = acc_state[(step, octave)]
                current = acc_state.get((step, octave), key_alt[step])
                midi = (octave + 1) * 12 + STEP_SEMI[step] + eff
                tie_stop = (staff, midi) in ties
                acc = ""
                if alter is not None and (alter != current or force) and not tie_stop:
                    acc = "<accidental>" + {0: "natural", 1: "sharp", -1: "flat", 2: "double-sharp", -2: "flat-flat"}[alter] + "</accidental>"
                if alter is not None:
                    acc_state[(step, octave)] = alter
                ties.discard((staff, midi))
                alt_xml = f"<alter>{eff}</alter>" if eff else ""
                chord = "<chord/>" if pi > 0 else ""
                grace = '<grace slash="yes"/>' if n.grace else ""
                dur = "" if n.grace else f"<duration>{fmt_dur(length)}</duration>"
                tie_xml = ""
                tied = []
                if tie_stop:
                    tie_xml += '<tie type="stop"/>'
                    tied.append("stop")
                if tie:
                    tie_xml += '<tie type="start"/>'
                    tied.append("start")
                    ties.add((staff, midi))
                typ = f"<type>{TYPES[n.base]}</type>" + "<dot/>" * n.dots
                beam_xml = "" if pi > 0 else "".join(f'<beam number="{lv}">{v}</beam>' for lv, v in nb)
                out.append(
                    f"      <note>{grace}{chord}<pitch><step>{step}</step>{alt_xml}<octave>{octave}</octave></pitch>{dur}{tie_xml}"
                    f"<voice>{voice}</voice>{typ}{acc}{self.time_mod(n)}<staff>{staff}</staff>{beam_xml}"
                    f"{self.notations(n, (fing, tied, pi == 0), self.fingering_below(staff))}</note>"
                )
        return total

    def fingering_below(self, staff):
        if self.h.get("fingering") in ("above", "below"):
            return self.h["fingering"] == "below" and self._prefix == "S"
        return self._prefix == "S" and (staff == 2 or self.h.get("hand") == "left")

    @staticmethod
    def time_mod(n):
        if not n.in_tuplet:
            return ""
        return "<time-modification><actual-notes>3</actual-notes><normal-notes>2</normal-notes></time-modification>"

    @staticmethod
    def notations(n, extra, below=False):
        parts = []
        first = extra is None or extra[2]
        if extra:
            fing, tied, _ = extra
            for t in tied:
                parts.append(f'<tied type="{t}"/>')
        if first:
            parts.append(n.slur_xml)
        if first and n.tuplet in ("start", "stop"):
            parts.append(f'<tuplet type="{n.tuplet}"/>')
        if first and n.fermata:
            parts.append('<fermata type="upright"/>')
        arts = []
        if first and n.staccato:
            arts.append("<staccato/>")
        if first and n.accent:
            arts.append("<accent/>")
        if arts:
            parts.append("<articulations>" + "".join(arts) + "</articulations>")
        if extra and extra[0]:
            # left-hand fingering is printed under the notes
            place = ' placement="below"' if below else ""
            fings = "".join(f"<fingering{place}>{f}</fingering>" for f in extra[0].split("-"))
            parts.append(f"<technical>{fings}</technical>")
        body = "".join(parts)
        return f"<notations>{body}</notations>" if body else ""

    def direction(self, d, staff):
        if d in DYNAMICS:
            return f'      <direction placement="below"><direction-type><dynamics><{d}/></dynamics></direction-type><staff>{staff}</staff></direction>'
        if d in ("<", ">"):
            kind = "crescendo" if d == "<" else "diminuendo"
            return f'      <direction placement="below"><direction-type><wedge type="{kind}"/></direction-type><staff>{staff}</staff></direction>'
        if d == "!":
            return f'      <direction placement="below"><direction-type><wedge type="stop"/></direction-type><staff>{staff}</staff></direction>'
        if d in ("8va", "8va!"):
            # pitches are written as sounding; this only changes how they are printed
            kind = 'type="down" size="8"' if d == "8va" else 'type="stop" size="8"'
            return f'      <direction placement="above"><direction-type><octave-shift {kind}/></direction-type><staff>{staff}</staff></direction>'
        if d.startswith("T:"):
            return (f'      <direction placement="above"><direction-type><words font-weight="bold">{escape(d[2:])}</words></direction-type>'
                    f'<staff>{staff}</staff><sound tempo="{self.bpm}"/></direction>')
        if d.startswith("w:"):
            return f'      <direction placement="above"><direction-type><words font-style="italic">{escape(d[2:])}</words></direction-type><staff>{staff}</staff></direction>'
        if d.startswith("wb:"):
            return f'      <direction placement="below"><direction-type><words font-style="italic">{escape(d[3:])}</words></direction-type><staff>{staff}</staff></direction>'
        if d in ("cresc.", "dim.", "decresc.", "rit.", "rall.", "a tempo", "legato", "dolce", "staccato", "leggiero"):
            return f'      <direction placement="below"><direction-type><words font-style="italic">{escape(d)}</words></direction-type><staff>{staff}</staff></direction>'
        raise SrcError(f"{self.name}: unknown direction {{{d}}}")


def sort_key(entry_id):
    """Beyer: preparatory drills, then the numbered pieces, then the scale appendix; other books: by id"""
    if entry_id.startswith("prep-"):
        return (0, entry_id)
    if entry_id.startswith("scale-"):
        return (2, entry_id)
    return (1, entry_id)


def build_book(name):
    global BOOK
    BOOK = BOOKS[name]
    SRC = os.path.join(ROOT, "tools", name, "src")
    if not os.path.isdir(SRC):
        print(f"{name}: no sources in tools/{name}/src, skip")
        return
    OUT = os.path.join(ROOT, "app", "src", "main", "assets", "scores", name)
    os.makedirs(OUT, exist_ok=True)
    entries = []
    errors = []
    names = sorted(f for f in os.listdir(SRC) if f.endswith(".txt"))
    written = set()
    for fn in names:
        path = os.path.join(SRC, fn)
        try:
            header, sections = read_source(path)
            b = Builder(header, sections, fn)
            xml = b.build()
        except (SrcError, KeyError, ValueError) as e:
            errors.append(f"{fn}: {e}")
            continue
        stem = fn[:-4]
        out_name = f"{stem}.musicxml"
        with open(os.path.join(OUT, out_name), "w", encoding="utf-8") as f:
            f.write(xml)
        written.add(out_name)
        e = {
            "id": header["id"],
            "number": int(header["number"]) if header.get("number") else None,
            "label": header["label"],
            "file": f"{name}/{out_name}",
            "key": header["key"],
            "time": header["time"],
            "bpm": int(header["bpm"]),
            "teacherPart": bool(b.teacher_staves),
        }
        for k in ("title", "group", "hand"):
            if header.get(k):
                e[k] = header[k]
        if header.get("focus"):
            e["focus"] = header["focus"]
        e["source"] = BOOK["source"]
        e["license"] = BOOK["license"]
        entries.append(e)
    if errors:
        print("\n".join(errors), file=sys.stderr)
        sys.exit(1)
    for stale in os.listdir(OUT):
        if stale.endswith(".musicxml") and stale not in written:
            os.remove(os.path.join(OUT, stale))
    entries.sort(key=lambda e: sort_key(e["id"]))
    with open(os.path.join(OUT, "index.json"), "w", encoding="utf-8") as f:
        json.dump(entries, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"wrote {len(entries)} scores to {os.path.relpath(OUT, ROOT)}")


def main():
    for name in sys.argv[1:] or list(BOOKS):
        build_book(name)


if __name__ == "__main__":
    main()
