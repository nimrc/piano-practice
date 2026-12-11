# /// script
# requires-python = ">=3.10"
# dependencies = ["music21==9.9.1"]
# ///
"""Regenerates app/src/main/assets/scores/the-entertainer.musicxml from the_entertainer.mid.

    uv run tools/entertainer/convert.py

music21 parses the MIDI and does the notation (measures, ties, rests, MusicXML). The
source's tracks are already "Right Hand" and "Left Hand", so each becomes one staff.
Notation choices, for a beginner:
- One MIDI quarter is written as an eighth in 2/4: the left hand's bass and chord then fall
  on beats 1 and 2 and the melody's syncopations stay inside the bar. The MIDI's 200 bpm per
  MIDI quarter is therefore quarter = 100: the same speed in seconds.
- Onsets are already on the MIDI-quarter grid. Durations are snapped to eighth, quarter,
  dotted quarter, half or dotted half and never run into the next note of the same hand.
- The left hand's short (staccato) notes are written as quarters up to the next left-hand
  note, so the oom-pah reads as plain quarters instead of sixteenths and rests.
"""
from pathlib import Path

from music21 import chord, clef, converter, key, layout, metadata, meter, note, pitch, stream, tempo

HERE = Path(__file__).resolve().parent
SRC = HERE / "the_entertainer.mid"
OUT = HERE.parents[1] / "app/src/main/assets/scores/the-entertainer.musicxml"

# Allowed lengths in MIDI quarters (written: eighth, quarter, dotted quarter, half, dotted half).
LENGTHS = [1, 2, 3, 4, 6]
SCALE = 0.5  # MIDI quarter -> written eighth

# Black keys as the piece spells them: the chromatic D#–E pickup, F# in D7, B-flat in C7, A-flat in F minor.
SPELLING = {1: "C#", 3: "D#", 6: "F#", 8: "A-", 10: "B-"}


def spelled(midi):
    """A pitch with no explicit accidental on naturals, so makeNotation adds only the needed ones."""
    name = SPELLING.get(midi % 12)
    p = pitch.Pitch(midi=midi)
    if name:
        p = pitch.Pitch(name + str(midi // 12 - 1))
    elif p.accidental is not None and p.accidental.name == "natural":
        p.accidental = None
    return p


def events(part):
    """(onset, length, midi pitches) per note or chord, onsets on the MIDI-quarter grid."""
    out = {}
    for n in part.stripTies().flatten().notes:
        onset = round(float(n.offset))
        pitches = [p.midi for p in (n.pitches if isinstance(n, chord.Chord) else [n.pitch])]
        length = float(n.quarterLength)
        prev = out.get(onset)
        out[onset] = (max(length, prev[0]) if prev else length, sorted(set(pitches + (prev[1] if prev else []))))
    return sorted((o, l, p) for o, (l, p) in out.items())


def snap(evs, left_hand):
    result = []
    for i, (onset, length, pitches) in enumerate(evs):
        gap = evs[i + 1][0] - onset if i + 1 < len(evs) else max(LENGTHS)
        if left_hand and length < 1:
            want = min(2, gap)
        else:
            want = min(LENGTHS, key=lambda d: abs(d - length))
        fits = [d for d in LENGTHS if d <= min(want, gap)] or [1]
        result.append((onset, max(fits), pitches))
    return result


def staff(evs, name, clef_obj):
    s = stream.PartStaff(id=name)
    s.partName = "Piano"
    s.insert(0, clef_obj)
    s.insert(0, key.KeySignature(0))
    s.insert(0, meter.TimeSignature("2/4"))
    for onset, length, pitches in evs:
        ps = [spelled(m) for m in pitches]
        el = note.Note(ps[0]) if len(ps) == 1 else chord.Chord(ps)
        el.quarterLength = length * SCALE
        s.insert(onset * SCALE, el)
    return s


def main():
    src = converter.parse(SRC, quantizePost=True, quarterLengthDivisors=(4,))
    parts = {p.partName or "": p for p in src.parts}
    rh = snap(events(parts["Right Hand"]), left_hand=False)
    lh = snap(events(parts["Left Hand"]), left_hand=True)

    score = stream.Score()
    # One title line: OSMD shows work-title and movement-title separately.
    score.metadata = metadata.Metadata(composer="Scott Joplin")
    score.metadata.movementName = "The Entertainer (simplified)"
    upper = staff(rh, "RH", clef.TrebleClef())
    lower = staff(lh, "LH", clef.BassClef())
    upper.insert(0, tempo.MetronomeMark(number=100, referent=note.Note(type="quarter")))
    # Both staves end together.
    end = max(upper.highestTime, lower.highestTime)
    for s in (upper, lower):
        if s.highestTime < end:
            s.insert(s.highestTime, note.Rest(quarterLength=end - s.highestTime))
    score.insert(0, upper)
    score.insert(0, lower)
    score.insert(0, layout.StaffGroup([upper, lower], symbol="brace", barTogether=True, name="Piano"))
    score.makeNotation(inPlace=True)
    OUT.write_bytes(score.write("musicxml").read_bytes())
    print(f"wrote {OUT.relative_to(HERE.parents[1])}: {len(rh)} right-hand and {len(lh)} left-hand events")


if __name__ == "__main__":
    main()
