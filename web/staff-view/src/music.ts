// Spelling ported from app/src/main/java/com/nimrc/piano/music/Notes.kt.

const LETTERS = 'CDEFGAB';
const LETTER_SEMITONES = [0, 2, 4, 5, 7, 9, 11];
const SHARP_SPELLING: [number, number][] = [[0, 0], [0, 1], [1, 0], [1, 1], [2, 0], [3, 0], [3, 1], [4, 0], [4, 1], [5, 0], [5, 1], [6, 0]];
const FLAT_SPELLING: [number, number][] = [[0, 0], [1, -1], [1, 0], [2, -1], [2, 0], [3, 0], [4, -1], [4, 0], [5, -1], [5, 0], [6, -1], [6, 0]];

const mod = (a: number, n: number) => ((a % n) + n) % n;

/** A key spelled with a letter, so it has a staff position: C♯4 and D♭4 are one key on two lines. */
export class SpelledNote {
  constructor(
    readonly letter: number,
    readonly accidental: number,
    readonly octave: number,
  ) {}

  label(): string {
    return `${LETTERS[this.letter]}${this.accidental === 1 ? '♯' : this.accidental === -1 ? '♭' : ''}${this.octave}`;
  }

  /** VexFlow key, e.g. "c#/4". */
  get vexKey(): string {
    return `${LETTERS[this.letter].toLowerCase()}${this.accidental === 1 ? '#' : this.accidental === -1 ? 'b' : ''}/${this.octave}`;
  }

  static fromMidi(midi: number, preferFlat = false): SpelledNote {
    const [letter, acc] = (preferFlat ? FLAT_SPELLING : SHARP_SPELLING)[mod(midi, 12)];
    return new SpelledNote(letter, acc, Math.floor(midi / 12) - 1);
  }
}

export const isWhiteKey = (midi: number) => LETTER_SEMITONES.includes(mod(midi, 12));

/** Middle C and up go on the treble staff, the rest on the bass staff. */
export const onTreble = (midi: number) => midi >= 60;
