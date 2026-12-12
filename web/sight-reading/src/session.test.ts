import { describe as group, expect, it } from 'vitest';
import { parseNoteOn } from './midi';
import { describe, KeySignature, SpelledNote } from './music';
import { buildPool, SightReadingSession, type SightReadingConfig } from './session';

const base: SightReadingConfig = {
  clef: 'treble',
  lowMidi: 60,
  highMidi: 81,
  accidentals: false,
  keySignature: KeySignature.C,
  mode: 'single',
};

group('SightReadingSession', () => {
  it('judges a right key, moves on, and counts a wrong key', () => {
    let now = 0;
    const s = new SightReadingSession(base, Math.random, () => now);
    const target = s.current.notes[0].midi;
    const second = s.queue[1];
    expect(s.onNote(target + 1).kind).toBe('wrong');
    expect(s.current.notes[0].midi).toBe(target);
    now = 850;
    const j = s.onNote(target);
    expect(j).toMatchObject({ kind: 'correct', reactionMs: 850 });
    expect(s.current).toBe(second);
    expect([s.correct, s.wrong, s.streak, s.accuracy]).toEqual([1, 1, 1, 0.5]);
  });

  it('needs every key of a triad, in any order', () => {
    const s = new SightReadingSession({ ...base, mode: 'triad' });
    const [a, b, c] = s.current.notes.map((n) => n.midi);
    expect(s.onNote(c).kind).toBe('partial');
    expect(s.onNote(a).kind).toBe('partial');
    expect(s.onNote(b).kind).toBe('correct');
  });

  it('never repeats the same target twice in a row', () => {
    const s = new SightReadingSession(base);
    for (let i = 0; i < 200; i++) {
      expect(s.queue[1].notes[0].midi).not.toBe(s.queue[0].notes[0].midi);
      s.skip();
    }
  });
});

group('buildPool', () => {
  it('uses white keys only in C without accidentals', () => {
    expect(buildPool(base).map((t) => t.notes[0].label())).toEqual(
      'C4 D4 E4 F4 G4 A4 B4 C5 D5 E5 F5 G5 A5'.split(' '),
    );
  });

  it('spells both ways when accidentals are on in C', () => {
    const labels = buildPool({ ...base, lowMidi: 60, highMidi: 62, accidentals: true }).map((t) => t.notes[0].label());
    expect(labels).toEqual(['C4', 'C♯4', 'D♭4', 'D4']);
  });

  it('follows the key signature', () => {
    const labels = buildPool({ ...base, keySignature: KeySignature.BB, lowMidi: 58, highMidi: 70 }).map((t) => t.notes[0].label());
    expect(labels).toEqual('B♭3 C4 D4 E♭4 F4 G4 A4 B♭4'.split(' '));
  });

  it('puts middle C and up on the treble staff of the grand staff', () => {
    const pool = buildPool({ ...base, clef: 'grand', lowMidi: 57, highMidi: 62 });
    expect(pool.map((t) => `${t.notes[0].label()}:${t.clef}`)).toEqual(['A3:bass', 'B3:bass', 'C4:treble', 'D4:treble']);
  });
});

group('music', () => {
  it('describes staff positions', () => {
    expect(describe(SpelledNote.fromMidi(60).step, 'treble')).toBe('高音谱表 · 下加 1 线（中央 C）');
    expect(describe(SpelledNote.fromMidi(64).step, 'treble')).toBe('高音谱表 · 第 1 线');
    expect(describe(SpelledNote.fromMidi(53).step, 'bass')).toBe('低音谱表 · 第 4 线（低音 F 锚点）');
  });

  it('knows the accidentals a key signature implies', () => {
    expect(KeySignature.D.accidentalForLetter(3)).toBe(1); // F♯
    expect(KeySignature.EB.accidentalForLetter(5)).toBe(-1); // A♭
    expect(KeySignature.G.accidentalForLetter(0)).toBe(0);
  });
});

group('parseNoteOn', () => {
  it('reads Note On on any channel and ignores releases and Active Sensing', () => {
    expect(parseNoteOn(new Uint8Array([0x90, 60, 64]))).toBe(60);
    expect(parseNoteOn(new Uint8Array([0x93, 72, 21]))).toBe(72);
    expect(parseNoteOn(new Uint8Array([0x90, 60, 0]))).toBeNull();
    expect(parseNoteOn(new Uint8Array([0x80, 60, 40]))).toBeNull();
    expect(parseNoteOn(new Uint8Array([0xfe]))).toBeNull();
  });
});
