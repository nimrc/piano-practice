// Ported from app/src/main/java/com/nimrc/piano/music/{Notes,Staff}.kt.

export type Clef = 'treble' | 'bass';

const LETTERS = 'CDEFGAB';
const LETTER_SEMITONES = [0, 2, 4, 5, 7, 9, 11];
const SHARP_SPELLING: [number, number][] = [[0, 0], [0, 1], [1, 0], [1, 1], [2, 0], [3, 0], [3, 1], [4, 0], [4, 1], [5, 0], [5, 1], [6, 0]];
const FLAT_SPELLING: [number, number][] = [[0, 0], [1, -1], [1, 0], [2, -1], [2, 0], [3, 0], [4, -1], [4, 0], [5, -1], [5, 0], [6, -1], [6, 0]];

const mod = (a: number, n: number) => ((a % n) + n) % n;

/** A note spelled with a letter, so it has a definite staff position (C♯4 and D♭4 do not share one). */
export class SpelledNote {
  constructor(
    readonly letter: number,
    readonly accidental: number,
    readonly octave: number,
  ) {}

  get midi(): number {
    return (this.octave + 1) * 12 + LETTER_SEMITONES[this.letter] + this.accidental;
  }

  /** Diatonic steps from middle C: C4 = 0, D4 = 1, B3 = -1. */
  get step(): number {
    return (this.octave - 4) * 7 + this.letter;
  }

  get accidentalSymbol(): string {
    return ({ [-2]: '𝄫', [-1]: '♭', 1: '♯', 2: '𝄪' } as Record<number, string>)[this.accidental] ?? '';
  }

  label(): string {
    return `${LETTERS[this.letter]}${this.accidentalSymbol}${this.octave}`;
  }

  /** VexFlow key, e.g. "c#/4". */
  get vexKey(): string {
    const acc = ({ [-2]: 'bb', [-1]: 'b', 1: '#', 2: '##' } as Record<number, string>)[this.accidental] ?? '';
    return `${LETTERS[this.letter].toLowerCase()}${acc}/${this.octave}`;
  }

  static fromMidi(midi: number, preferFlat = false): SpelledNote {
    const [letter, acc] = (preferFlat ? FLAT_SPELLING : SHARP_SPELLING)[mod(midi, 12)];
    return new SpelledNote(letter, acc, Math.floor(midi / 12) - 1);
  }
}

export const isWhiteKey = (midi: number) => LETTER_SEMITONES.includes(mod(midi, 12));

export const midiLabel = (midi: number, preferFlat = false) => SpelledNote.fromMidi(midi, preferFlat).label();

export const autoClef = (midi: number): Clef => (midi >= 60 ? 'treble' : 'bass');

const MAJOR = [0, 2, 4, 5, 7, 9, 11];
const SHARP_LETTERS = [3, 0, 4, 1, 5, 2, 6]; // F C G D A E B
const FLAT_LETTERS = [6, 2, 5, 1, 4, 0, 3]; // B E A D G C F

export class KeySignature {
  static readonly ALL: KeySignature[] = [];
  static readonly C = new KeySignature('C', 'C 大调', 0);
  static readonly G = new KeySignature('G', 'G 大调', 1);
  static readonly D = new KeySignature('D', 'D 大调', 2);
  static readonly A = new KeySignature('A', 'A 大调', 3);
  static readonly F = new KeySignature('F', 'F 大调', -1);
  static readonly BB = new KeySignature('Bb', 'B♭ 大调', -2);
  static readonly EB = new KeySignature('Eb', 'E♭ 大调', -3);

  private constructor(
    /** VexFlow key spec and storage id. */
    readonly id: string,
    readonly zh: string,
    readonly fifths: number,
  ) {
    KeySignature.ALL.push(this);
  }

  get preferFlat(): boolean {
    return this.fifths < 0;
  }

  diatonicPitchClasses(): Set<number> {
    const tonic = mod(this.fifths * 7, 12);
    return new Set(MAJOR.map((i) => (tonic + i) % 12));
  }

  spell(midi: number): SpelledNote {
    return SpelledNote.fromMidi(midi, this.preferFlat);
  }

  /** The accidental the signature implies for [letter] (C = 0 .. B = 6). */
  accidentalForLetter(letter: number): number {
    if (this.fifths > 0 && SHARP_LETTERS.slice(0, this.fifths).includes(letter)) return 1;
    if (this.fifths < 0 && FLAT_LETTERS.slice(0, -this.fifths).includes(letter)) return -1;
    return 0;
  }

  static byId(id: string | null): KeySignature | undefined {
    return KeySignature.ALL.find((k) => k.id === id);
  }
}

/** Where a note sits, in the words a beginner uses: "高音谱表 · 第 2 线", "低音谱表 · 上加 1 线（中央 C）". */
export function describe(step: number, clef: Clef): string {
  const clefName = clef === 'treble' ? '高音谱表' : '低音谱表';
  const [bottom, top] = clef === 'treble' ? [2, 10] : [-10, -2];
  const lineOrSpace = (d: number) => (d % 2 === 0 ? '线' : '间');
  let position: string;
  if (step >= bottom && step <= top) {
    const offset = step - bottom;
    position = `第 ${Math.floor(offset / 2) + 1} ${lineOrSpace(offset)}`;
  } else if (step < bottom) {
    const below = bottom - step;
    position = `下加 ${Math.ceil(below / 2)} ${lineOrSpace(below)}`;
  } else {
    const above = step - top;
    position = `上加 ${Math.ceil(above / 2)} ${lineOrSpace(above)}`;
  }
  const anchor =
    step === 0
      ? '（中央 C）'
      : clef === 'treble' && step === 4
        ? '（高音 G 锚点）'
        : clef === 'treble' && step === 7
          ? '（高音 C 锚点）'
          : clef === 'bass' && step === -4
            ? '（低音 F 锚点）'
            : clef === 'bass' && step === -7
              ? '（低音 C 锚点）'
              : '';
  return `${clefName} · ${position}${anchor}`;
}
