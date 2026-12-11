# John Thompson's Easiest Piano Course, Part One (小汤1)

The playable pieces of Part One as MusicXML for the 跟弹 screen:
`app/src/main/assets/scores/thompson1/*.musicxml` plus `index.json`, built from `src/*.txt` with the shared
course tools in `tools/course/` (format: docstring of `tools/course/build.py`).

## Source and license

| | |
| --- | --- |
| Edition | The Willis Music Co., Cincinnati, W.M.Co. 7259, © MCMLV (1955); the original English edition, pp. 4–39 |
| Scan | the owner's scan of a used copy (`小汤一.pdf`, 37 pages, one printed page each). Not in the repo. |
| Status | **Not public domain.** Thompson died in 1963, so the work is free in China (life + 50), but in the US a 1955 work is protected until 2050. Every entry carries `"license": "© 1955 The Willis Music Co. (private use)"`: keep the repo and its builds private. |

The scanned copy has a previous owner's pencil marks (fingering, counting, Hebrew notes, letter names in the work sheets).
Only printed marks were transcribed.

## Contents

29 index entries, `th1-01` … `th1-29`, in book order. Each has the printed title as `title`, a Chinese `label`
and a `group` named after what the section introduces (the book's sections are its new notes):

| Group | Entries |
| --- | --- |
| 中央 C | 01 Let's Play (RH), 02 Let's Play (LH), 03 Grandfather's Clock, 04 Moccasin Dance |
| 新音 D、B | 05 The Train, 06 The Seabees |
| 2/4 和 3/4 拍 | 07 March of the Gnomes, 08 Dance of the Gnomes |
| 新音 E、A | 09 Mary Had a Little Lamb, 10 The Paratrooper, 11 Marching Up and Down, 12 Rag-Time Raggles |
| 新音 G（左手） | 13 The Chimes, 14 Funny Faces, 15 Old MacDonald |
| 休止符 | 16 Blow the Man Down |
| 新音 F（右手） | 17 The Church Organ, 18 Yankee Doodle, 19 Carry Me Back to Old Virginny, 20 The Old Cotton Picker |
| 新音 G（右手） | 21 Theme from "New World" Symphony, 22 Bugles!, 23 Row, Row, 24 Nobody Knows the Trouble I've Seen |
| 新音 F（左手） | 25 In a Rickshaw, 26 The Banjo Picker, 27 Princess Waltz |
| 复习 | 28, 29: the two playing exercises of the work sheet on p. 39 |

Not included: the keyboard and theory pages (pp. 4–7), the work sheets' writing exercises (pp. 12, 15, 22, 26 and the
first line of p. 39), the "Read Aloud" note lines, and the pictures.

## Conventions

- **Staves.** Every piece is printed on a grand staff, even when only one hand plays, and the staff says the hand. The
  files keep both staves; a staff the print leaves empty is filled with invisible rests (`s:1`), printed rests are kept.
  So no entry sets `hand`.
- **Teacher part.** The small-print *Accompaniment* is the `Teacher` part, staves and clefs as printed, one bar per
  student bar. The teacher's fingering is left out; accents, staccato and dynamics are kept.
- **Accompaniments printed in fewer bars than the student part** are written out to match it: the 1st/2nd endings
  of Nos. 19 and 26 are unrolled (A1–6, 1st ending, A1–6, 2nd ending), and No. 4's accompaniment, printed as one staff
  over two lines, is one 8-bar staff.
- **Courtesy accidentals** are kept as forced accidentals (`?`).
- **Octave lines** (the *8* under the last bass note of No. 20) are written as sounding pitch.
- **`bpm`** is editorial (the book has no tempo marks): 80 for most 4/4 pieces, 88 for 2/4, 96 for 3/4, faster for the
  lively ones and slower for the hymn-like ones.
- **Not transcribed:** lyrics, the counting words under the first bars ("Count: One Two …"), the cartoon speech
  bubbles, slurs. Fingering, dynamics, accents, staccato, ties, repeats and endings are kept.

## Doubtful spots

| Entry | Bar | What is printed | Chosen |
| --- | --- | --- | --- |
| 08 (p. 17) | teacher 2 | the ♯ before `<c3 d3 a3>` is engraved on the C3 space | D♯3 (F♯°7): bar 6 and p. 8 print D♯3 for the same F → F♯°7 step, and C♯3 would clash with the student's C4 |
| 10 (p. 19) | teacher 6 | bass note just under the E2 ledger line | D♯2 (D♯°7 between Am and E7) |
| 24 (p. 35) | teacher 12 | second half note, flatted, above the top line | B♭3 (bar 4 is A3–A♭3; bar 14 has a courtesy ♮ on B3) |
| 25 (p. 36) | RH 3 | beats 1–2 hidden by the cartoon | half rest |
| 26 (p. 37) | RH 13 | a small black mark off-centre right of the stem | speck, not staccato (the same bar 5 has none) |
| 27 (p. 38) | teacher 12 | lower note of `<? ab5 d6>` | D5, centred on the line |

## Checking

Same tools as Beyer (`pip install -r tools/course/requirements.txt`):

```sh
python3 tools/course/build.py thompson1
python3 tools/course/validate.py thompson1
python3 tools/course/render.py thompson1 /tmp/th1 [ID ...]
```

Every piece was rendered and compared bar by bar with the scan, then checked again by a second reader who had not
transcribed it (that pass fixed a missing tie in 19, a wrong note in 24, a misread staccato in 26 and No. 4's
accompaniment layout). Pitches in the small-print accompaniments were cross-checked with a notehead detector
(staff-line positions → pitch), since accidentals and stacked chords are easy to misread at that size.
`CourseScoresTest` decodes and follows every entry, as for Beyer.
