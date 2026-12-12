import { describe, expect, it } from 'vitest';
import { parseNoteOn } from './midi';
import { SpelledNote } from './music';
import { CHORD_WINDOW_MS, KEEP, Played } from './played';

describe('Played', () => {
  it('keeps notes in the order played and groups near-simultaneous keys into one chord', () => {
    const p = new Played();
    p.add(60, 0);
    p.add(67, 300);
    p.add(64, 300 + 12);
    p.add(60, 300 + 30);
    p.add(72, 300 + CHORD_WINDOW_MS + 1);
    expect(p.chords).toEqual([[60], [60, 64, 67], [72]]);
  });

  it('times the window from the first key of a group, so legato does not grow a chord', () => {
    const p = new Played();
    [0, 40, 80, 120].forEach((t, i) => p.add(60 + i, t));
    expect(p.chords).toEqual([[60, 61], [62, 63]]);
  });

  it('clears, and drops the oldest past the limit', () => {
    const p = new Played();
    for (let i = 0; i < KEEP + 5; i++) p.add(60, i * 1000);
    expect(p.chords.length).toBe(KEEP);
    p.clear();
    p.add(62, 0);
    expect(p.chords).toEqual([[62]]);
  });
});

describe('spelling', () => {
  it('spells black keys with sharps or flats', () => {
    expect(SpelledNote.fromMidi(61).label()).toBe('C♯4');
    expect(SpelledNote.fromMidi(61, true).label()).toBe('D♭4');
    expect(SpelledNote.fromMidi(70, true).vexKey).toBe('bb/4');
    expect(SpelledNote.fromMidi(21).label()).toBe('A0');
  });
});

describe('parseNoteOn', () => {
  it('reads Note On on any channel and ignores releases and Active Sensing', () => {
    expect(parseNoteOn(new Uint8Array([0x90, 60, 64]))).toBe(60);
    expect(parseNoteOn(new Uint8Array([0x93, 72, 21]))).toBe(72);
    expect(parseNoteOn(new Uint8Array([0x90, 60, 0]))).toBeNull();
    expect(parseNoteOn(new Uint8Array([0x80, 60, 40]))).toBeNull();
    expect(parseNoteOn(new Uint8Array([0xfe]))).toBeNull();
  });
});
