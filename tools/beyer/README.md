# Beyer Op. 101 scores

Ferdinand Beyer, *Vorschule im Klavierspiel* Op. 101, as MusicXML for the 跟弹 screen:
`app/src/main/assets/scores/beyer/*.musicxml` plus `index.json`.

**Coverage:** the whole of Op. 101 as printed in Peters, which is 200 index entries:

- preparatory drills (prep-01 … prep-03) and Nos. 1–109 (Nos. 1 and 2 split into one entry per theme or variation);
- scale studies `scale-01` … `scale-68`, after No. 109:
  - `scale-01` … `scale-08`: the chromatic-scale exercises I–VIII (pp. 74–75);
  - `scale-09` … `scale-42`: the appendix finger exercises (Anhang) Nos. 1–34 (pp. 77–83);
  - `scale-43` … `scale-66`: the 24 major and minor scales in Peters' order (C, c, G, g, … F♯, f♯; pp. 84–85);
  - `scale-67`, `scale-68`: A minor melodic and Phrygian (p. 86).

Not included: the key-relations chart on p. 86 (a table, not an exercise) and the publisher's catalogue on p. 87.

Teacher secondo parts (`"teacherPart": true`): Nos. 1–11, 32–34, 41–44, 63, 64, 86 and 87.

## Source and license

| | |
| --- | --- |
| Edition | Leipzig: Edition Peters No. 2721, revised by Adolf Ruthardt (plate 8033, c. 1895) |
| Scan | IMSLP #81208 (`https://imslp.org/wiki/Special:ReverseLookup/81208`), mirrored on archive.org as `imslp-im-klavierspiel-op101-beyer-ferdinand` (`PMLP31149-F_Beyer-Op101.pdf`) |
| Status | Public domain. Beyer died in 1863 and Ruthardt in 1934, so the edition, including Ruthardt's fingering, is out of copyright in China, the EU and the US. |
| License of these files | Public Domain. Every `index.json` entry has `"license": "Public Domain"` and the scan URL as `source`. |

No digital edition with a clear license exists. The LilyPond and MuseScore sets on GitHub and MuseScore.com carry no license, and clavedemi.com states none. Nothing was taken from the 人民音乐出版社 edition or any other modern edition.

## How the files were made

1. **OMR.** Every page of the scan was run through Audiveris 5.11 (300 dpi). Its MusicXML served as a draft and as an independent second reading.
2. **Transcription.** Each piece was written by hand in the compact text format in `src/*.txt` (see `tools/course/build.py`), reading the scan at 2–4× zoom.
   Fingering, tempo words, dynamics, repeats, ties and the teacher part come from the scan.
3. **Cross-check.** The pitch sequence of every staff was diffed against the OMR output with `difflib`, and durations were compared wherever the pitches lined up.
   Every disagreement was looked up in the scan. In unclear spots a notehead detector (staff-line positions → pitch) settled the pitch.
4. **Render and compare.** Every file was rendered with `tools/course/render.py` (Verovio) and the student part was compared bar by bar with the scan, fingering included.
   This found one error, now fixed: printed counting numbers had been taken for fingering in No. 1 Var. 5, bar 7.
5. **Validation.** `tools/course/validate.py` (music21) runs on every file, and so does the JVM test `CourseScoresTest`.

```sh
python3 tools/course/build.py beyer                         # src/*.txt -> assets (standard library only)
pip install -r tools/course/requirements.txt                # music21, verovio, cairosvg (needs: brew install cairo)
python3 tools/course/validate.py beyer                      # exits 1 on any problem
python3 tools/course/render.py beyer /tmp/beyer [ID ...]    # PNG per entry for proof-reading
./gradlew testDebugUnitTest                                 # CourseScoresTest: decode + follow every entry
```

`validate.py` checks each entry for:

- required `index.json` fields, Op. 101 order, and no unlisted files;
- part list: `Piano`, then `Teacher` exactly when `teacherPart` is true;
- two staves, or one staff with `hand` set;
- equal measure counts in both parts;
- every voice in every measure filling the time signature;
- all notes within A0–C8;
- the first time signature matching `time`, and `key` matching a part's key signature.

`CourseScoresTest` decodes every file with `MusicXml.decode`. It then builds follow steps the way `score.js` `extract()` does (student part only, repeats unrolled, hand from the staff or from `hand`) and plays every step through `WaitFollower`.

## Conventions and deviations from the print

- **Numbering** follows Op. 101 as printed in Peters. The preparatory drills are grouped as prep-01 (right hand 1–24), prep-02 (left hand 1–24) and prep-03 (both hands 1–24). Each drill starts a new bar with its number above it.
  The owner checked a copy of the 人民音乐出版社 edition: its numbering is the same as Op. 101 (No. 1 is a theme with 12 variations), so no concordance table is needed.
- **prep-03** is printed on one treble staff (right hand stems up, left hand stems down). It is written on two treble staves so that hand = staff.
- **prep-01/02/03:** each drill starts with a forward repeat bar line, so that its `:|` repeats only that drill. The print has a plain double bar there.
- **Left-hand-only pieces** (prep-02, No. 2) keep the printed single treble staff and set `"hand": "left"`.
- **`key`** is the printed key signature. Where the student staff has none but the teacher's has one (Nos. 2, 11, 32–34, 63, 64), `key` is the teacher's key (G) and the student part keeps its empty signature.
  Pieces in G position without any signature (e.g. Nos. 37–40) have `key: C`.
- **`bpm`** is an editorial target speed derived from the tempo word (Andante 72, Moderato 88, Comodo 92, Allegretto 100–104). The source has no metronome marks.
  The MusicXML carries the same value as a `<sound tempo>` on the tempo word.
- **Slurs** are transcribed from the Peters scan for the student part of Nos. 1–109 except Nos. 47, 67, 92, 105, 108 and 109, and for the appendix finger exercises (`scale-09` … `scale-42`); the chromatic exercises and the scales have none in the scan. Where the scan writes *simile* after the first slurs (appendix No. 34, left hand), only the printed slurs are kept. In Nos. 47, 67 and 92 the scan ties a note across a bar line that is repeated here (No. 47 left hand c, bars 10–11; No. 67 left hand c, bars 15–16; No. 92 right hand e″, bars 22–23); in Nos. 105, 108 and 109 slurs start on grace notes that are not in the score here (No. 105 bars 9, 13 and 21; No. 108 bar 16, left hand; No. 109 bar 48, left hand), and No. 109 also has slurs that run from one staff to the other (No. 2 was checked against the owner's printed copy). A slur running from the last bar before a repeat into the second-ending bar is left out (No. 46). A slur that runs across a system break into the first note of the next phrase is kept that way, so a note can end one slur and start the next. Grace notes keep their slur to the main note (Nos. 80 and 100). A slur that runs from one voice of a staff into the other is left out (No. 93 bar 13, lower voice; No. 97 bars 16–17, left hand; No. 102 bars 15–16, left hand). In No. 101 bars 9–12 the arcs over the tied right-hand chords are read as the ties. The arcs from the left-hand c into the last chord of No. 107 (bars 23–24) are left out because they could be a tie or a slur. Teacher parts are not slurred. Slurs are visual only; the follow steps ignore them.
- **Not transcribed:** counting aids printed under the staff ("1 2 3 4"), song titles and lyrics lines, hand-position diagrams, the portato marks (dots under a slur) in No. 15 bar 4 (LH), No. 23 bar 11 (LH), No. 100 bar 26 and No. 102 bar 8, tenuto lines, and most accents and hairpins (a few are kept). Portato (dot plus line, No. 79) is written as staccato.
  Fingering, tempo words, dynamics, *legato*/*leggiero*/*staccato*/*dolce* words, staccato dots, ties, fermatas, repeats and grace notes are kept.
- **Scale studies** have ids `scale-NN`, `number: null` and Chinese labels (半音阶 I（右手）, 手指练习 1（右手）, 音阶 C 大调); they sort after the numbered pieces in `index.json`, and `validate.py` checks that order.
  The 24 scales are printed as one line each (up and back, `:|`, final tonic); the minor ones are harmonic minor, as printed. One-hand exercises set `"hand"`.
- **Unnumbered exercises inside the course are not included.** Peters prints a few short exercises between the numbered pieces: the eighth-note exercise before No. 45, the treble/bass clef comparison on p. 40, the C major scale and double-note exercises on pp. 48–49, and the scales with their short exercises in G (p. 50), D (p. 53), A (p. 55), E (p. 57, including the unnumbered Allegretto), A minor (p. 64) and F (p. 66, including the unnumbered Allegro moderato). Only numbered pieces have index entries.
- **Repeats.** First and second endings are written as voltas over the bars they cover (two bars for the first ending of No. 100). Where a repeat sign falls inside a bar (Nos. 64, 67, 82, 90 and 103), the bar is split into two short bars marked `implicit`, as MusicXML does for pickups.
- **Octave lines** (*8va*, Nos. 44 and 62) are written as `octave-shift` directions; the pitches are stored as sounding, so the follow steps ask for the right keys.
- **Clef changes** are kept as printed, including mid-bar changes (e.g. No. 83 left hand, No. 87 Seconda) and the right hand moving to the bass clef (Nos. 80 and 100).
- **Four-hand pieces Nos. 86 and 87:** the Prima (student) is printed on two treble staves, both hands in unison an octave apart with an *8va* line over the right hand; the pitches are stored as sounding.
- **Fingering placement** follows the hand (right hand above, left hand below), except No. 2, which prints left-hand fingering above.

## Doubtful spots (存疑)

Student parts. These are the notes the student is asked to play, and they agree with both the scan and the OMR reading except as listed:

1. **prep-03 drills 1–12:** the hands sit on b′–f″ (right) and b–f′ (left), not on c″/g′. This is what Peters prints; it was confirmed by OMR and by measuring notehead positions. It looks unusual, so it is worth checking against another edition.
2. **No. 22, last bar, left hand:** printed fingering "1 3 5" on e′ g′ c′. It is kept as printed, but "3 1 5" is probably meant.

Teacher parts (accompaniment played by the App, not followed). They were transcribed from the scan with the OMR as a draft. Dense spots were reconstructed and may differ from the print in voicing:

3. **No. 1 Var. 6 and Var. 11, bars 7–8:** inner-voice layout (half-note C/D against A–A♭, final bar voicing).
4. **No. 1 Var. 12, bar 4:** the rhythm of the inner voice (C–B–A run) is approximated.
5. **No. 1 Var. 9, bar 7:** chord spelling A♭/F, G/E, F/D taken as printed but partly unclear.
6. **No. 2 Var. 7:** the pitches of the three grace notes before each bass note are assumed to be the chord arpeggio (G–B–D, D–F♯–A).
7. **No. 2 Var. 3/4/6:** bass octave doublings were normalised (OMR and scan disagree in a few bars).
8. **Nos. 32–34 Seconda:** the doubled stems in the eighth-note figures are written as one voice; in No. 34 the held C in bars 2/4 is a separate voice. In No. 33 the OMR reads an extra A in the bass chords; the scan shows G–D–G.
9. **Nos. 41–44, 63 and 64 Seconda:** transcribed from the scan with the OMR as a draft, like the earlier teacher parts; dense chords may differ in voicing.

More student-part notes, kept as printed but worth a second look:

10. **No. 71, bar 7, right hand:** d″ quarter followed by d″ half (the slur then runs to f♯′). It reads like a repeated note rather than a tie.
11. **No. 72, bar 11, left hand:** the second F has no accidental, so the F♯ from earlier in the bar carries over, against an F♮ in the right hand.
12. **No. 97:** Peters prints a forward repeat sign at bar 9 but no closing repeat, so nothing is repeated. It is kept as printed.
13. **Nos. 97 and 98 (p. 68):** Audiveris produced no output for this page, so these two pieces have no OMR cross-check. They were read from the scan and checked with the notehead detector.
14. **Nos. 86 and 87 Seconda:** transcribed with the OMR as a draft. In No. 86, bar 20, the lowest bass note is read as G₁ (two ledger lines below the bass staff).
15. **No. 100:** the pitches of the grace notes follow the print; the long run of right-hand clef changes in bars 9–25 was checked bar by bar.
16. **No. 104, bar 14, and No. 105, bars 5–6:** inner voices are written as two voices; their exact rhythm is simplified where the print is crowded. A small grace note in No. 105, bar 21, is left out.
17. **No. 107 (Susani):** the right hand is written as two voices following the OMR reading; where the print shares stems the voice split is an editorial choice.
18. **No. 108, bar 13, left hand:** the chord is read as c′–e′; the print is faint there.
19. **No. 109, bar 28:** the split of the run between the hands follows the stem direction, which is ambiguous in the scan.
20. **Scale studies:** fingering is transcribed only where Peters prints it (mostly the first notes and the thumb crossings); the chromatic-scale fingering was read from the scan, which is small and crowded on pp. 74–75.
21. **Appendix exercises (scale-09 … scale-42):** they are strict sequences, so each was written as a pattern plus its transpositions and diffed against the OMR; the only mismatches were OMR misses on triplets and misread clefs, which the scan resolves.
