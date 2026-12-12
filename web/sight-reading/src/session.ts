// Ported from app/src/main/java/com/nimrc/piano/practice/SightReading.kt.
import { autoClef, type Clef, isWhiteKey, KeySignature, SpelledNote } from './music';

export type ClefChoice = 'treble' | 'bass' | 'grand';
export const CLEF_ZH: Record<ClefChoice, string> = { treble: '高音', bass: '低音', grand: '大谱表' };

export type SightMode = 'single' | 'interval' | 'triad';
export const MODE_ZH: Record<SightMode, string> = { single: '单音', interval: '双音', triad: '三和弦' };

export interface SightReadingConfig {
  clef: ClefChoice;
  lowMidi: number;
  highMidi: number;
  accidentals: boolean;
  keySignature: KeySignature;
  mode: SightMode;
}

export function defaultRange(clef: ClefChoice): [number, number] {
  return { treble: [60, 81], bass: [40, 60], grand: [43, 79] }[clef] as [number, number]; // C4–A5, E2–C4, G2–G5
}

/** The widest range offered for a clef. */
export function allowedRange(clef: ClefChoice): [number, number] {
  return { treble: [55, 88], bass: [33, 67], grand: [33, 88] }[clef] as [number, number]; // G3–E6, A1–G4
}

export interface Target {
  clef: Clef;
  notes: SpelledNote[];
}

export type Judgement =
  | { kind: 'correct'; target: Target; reactionMs: number }
  | { kind: 'partial'; target: Target; played: Set<number>; remaining: Set<number> }
  | { kind: 'wrong'; target: Target; played: number };

const QUEUE_SIZE = 4;
const midis = (t: Target) => new Set(t.notes.map((n) => n.midi));
const sameSet = (a: Set<number>, b: Set<number>) => a.size === b.size && [...a].every((x) => b.has(x));

/** The 识谱 drill: a queue of random targets; the first is the one to play. Accuracy counts every judged key. */
export class SightReadingSession {
  readonly pool: Target[];
  queue: Target[] = [];
  private played = new Set<number>();
  correct = 0;
  wrong = 0;
  streak = 0;
  bestStreak = 0;
  private shownAt: number;
  private reactions: number[] = [];

  constructor(
    readonly config: SightReadingConfig,
    private readonly random: () => number = Math.random,
    private readonly clock: () => number = () => performance.now(),
  ) {
    this.pool = buildPool(config);
    if (this.pool.length === 0) throw new Error('empty pool');
    for (let i = 0; i < QUEUE_SIZE; i++) this.queue.push(this.pick(this.queue.at(-1)));
    this.shownAt = clock();
  }

  get current(): Target {
    return this.queue[0];
  }

  get remainingMidis(): Set<number> {
    return new Set([...midis(this.current)].filter((m) => !this.played.has(m)));
  }

  get accuracy(): number | null {
    return this.correct + this.wrong === 0 ? null : this.correct / (this.correct + this.wrong);
  }

  get averageReactionMs(): number | null {
    return this.reactions.length === 0 ? null : this.reactions.reduce((a, b) => a + b, 0) / this.reactions.length;
  }

  onNote(midi: number): Judgement {
    const target = this.current;
    const expected = midis(target);
    if (!expected.has(midi)) {
      this.wrong++;
      this.streak = 0;
      return { kind: 'wrong', target, played: midi };
    }
    this.played.add(midi);
    const remaining = this.remainingMidis;
    if (remaining.size > 0) return { kind: 'partial', target, played: new Set(this.played), remaining };
    const reactionMs = Math.round(this.clock() - this.shownAt);
    this.correct++;
    this.streak++;
    this.bestStreak = Math.max(this.bestStreak, this.streak);
    this.reactions.push(reactionMs);
    if (this.reactions.length > 20) this.reactions.shift();
    this.advance();
    return { kind: 'correct', target, reactionMs };
  }

  skip(): void {
    this.streak = 0;
    this.advance();
  }

  private advance(): void {
    this.played.clear();
    this.queue.shift();
    this.queue.push(this.pick(this.queue.at(-1)));
    this.shownAt = this.clock();
  }

  private pick(avoid: Target | undefined): Target {
    if (this.pool.length === 1) return this.pool[0];
    const avoidMidis = avoid && midis(avoid);
    let t: Target;
    let tries = 0;
    do {
      t = this.pool[Math.floor(this.random() * this.pool.length)];
      tries++;
    } while (avoidMidis && sameSet(midis(t), avoidMidis) && tries < 32);
    return t;
  }
}

function clefFor(choice: ClefChoice, midi: number): Clef {
  return choice === 'grand' ? autoClef(midi) : choice;
}

function singlePool(c: SightReadingConfig): Target[] {
  const out: Target[] = [];
  if (c.keySignature === KeySignature.C) {
    for (let midi = c.lowMidi; midi <= c.highMidi; midi++) {
      const clef = clefFor(c.clef, midi);
      if (isWhiteKey(midi)) {
        out.push({ clef, notes: [SpelledNote.fromMidi(midi)] });
      } else if (c.accidentals) {
        out.push({ clef, notes: [SpelledNote.fromMidi(midi, false)] });
        out.push({ clef, notes: [SpelledNote.fromMidi(midi, true)] });
      }
    }
    return out;
  }
  const diatonic = c.keySignature.diatonicPitchClasses();
  for (let midi = c.lowMidi; midi <= c.highMidi; midi++) {
    if (diatonic.has(midi % 12) || c.accidentals) {
      out.push({ clef: clefFor(c.clef, midi), notes: [c.keySignature.spell(midi)] });
    }
  }
  return out;
}

export function buildPool(c: SightReadingConfig): Target[] {
  if (c.mode === 'single') return singlePool(c);
  const diatonic = c.keySignature.diatonicPitchClasses();
  const byClef = new Map<Clef, SpelledNote[]>();
  for (let midi = c.lowMidi; midi <= c.highMidi; midi++) {
    if (!diatonic.has(midi % 12)) continue;
    const clef = clefFor(c.clef, midi);
    if (!byClef.has(clef)) byClef.set(clef, []);
    byClef.get(clef)!.push(c.keySignature.spell(midi));
  }
  const out: Target[] = [];
  for (const [clef, notes] of byClef) {
    if (c.mode === 'interval') {
      for (let i = 0; i < notes.length; i++) {
        for (let d = 1; d <= 5; d++) if (i + d < notes.length) out.push({ clef, notes: [notes[i], notes[i + d]] });
      }
    } else {
      for (let i = 0; i + 4 < notes.length; i++) out.push({ clef, notes: [notes[i], notes[i + 2], notes[i + 4]] });
    }
  }
  return out.length > 0 ? out : singlePool(c);
}
