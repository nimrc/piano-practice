/**
 * Keys whose Note Ons land within this many ms of a group's first key are one chord, as in the
 * app's `midi/Onsets.kt`: block chords spread ~10–40 ms, the quickest legato is ~125 ms apart.
 */
export const CHORD_WINDOW_MS = 50;

/** Oldest chords are dropped past this, to keep redrawing cheap. */
export const KEEP = 240;

/** What was played, in order, grouped into chords by onset only. Each chord is sorted low to high. */
export class Played {
  chords: number[][] = [];
  private groupStart = -Infinity;

  add(midi: number, timeMs: number): void {
    const last = this.chords.at(-1);
    if (last && timeMs - this.groupStart <= CHORD_WINDOW_MS) {
      if (!last.includes(midi)) {
        last.push(midi);
        last.sort((a, b) => a - b);
      }
      return;
    }
    this.chords.push([midi]);
    this.groupStart = timeMs;
    if (this.chords.length > KEEP) this.chords.splice(0, this.chords.length - KEEP);
  }

  clear(): void {
    this.chords = [];
    this.groupStart = -Infinity;
  }
}
