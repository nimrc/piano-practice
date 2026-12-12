import VexFlow, { Accidental, Formatter, GhostNote, Renderer, Stave, StaveConnector, StaveNote, Voice, VoiceMode } from 'vexflow/bravura';
import { onTreble, SpelledNote } from './music';

export const fontsReady = VexFlow.loadFonts('Bravura', 'Academico');

const SCALE = 1.4;
/** Logical width each chord takes on a line. */
const CHORD_WIDTH = 46;
/** Height of one grand-staff line, with room for ledger lines above, between and below. */
const SYSTEM_HEIGHT = 235;
const LEFT = 30;

function css(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

/** How many chords fit on one line of a staff [width] CSS pixels wide. */
export function chordsPerLine(width: number): number {
  return Math.max(4, Math.floor((width / SCALE - LEFT - 10 - 90) / CHORD_WIDTH));
}

/**
 * Draws [chords] (MIDI numbers, oldest first) as whole notes on grand staves, wrapping onto a new
 * line when one fills. Pitch and order only: there is no tempo, so no rhythm is notated.
 */
export function drawStaff(root: HTMLElement, chords: number[][], preferFlat: boolean): void {
  root.replaceChildren();
  const width = Math.max(360, root.clientWidth);
  const perLine = chordsPerLine(width);
  const lines: number[][][] = [];
  for (let i = 0; i < chords.length; i += perLine) lines.push(chords.slice(i, i + perLine));
  if (lines.length === 0) lines.push([]);

  const renderer = new Renderer(root as HTMLDivElement, Renderer.Backends.SVG);
  renderer.resize(width, lines.length * SYSTEM_HEIGHT * SCALE);
  const ctx = renderer.getContext();
  ctx.scale(SCALE, SCALE);
  const music = css('--music');
  const latest = css('--accent');
  ctx.setFillStyle(music);
  ctx.setStrokeStyle(music);
  const w = width / SCALE - LEFT - 10;

  lines.forEach((line, li) => {
    const y = li * SYSTEM_HEIGHT + 20;
    const treble = new Stave(LEFT, y, w).addClef('treble');
    const bass = new Stave(LEFT, y + 100, w).addClef('bass');
    for (const s of [treble, bass]) s.setStyle({ fillStyle: music, strokeStyle: music }).setContext(ctx).draw();
    for (const type of ['brace', 'singleLeft', 'singleRight'] as const) {
      new StaveConnector(treble, bass).setType(type).setStyle({ fillStyle: music, strokeStyle: music }).setContext(ctx).draw();
    }
    const start = Math.max(treble.getNoteStartX(), bass.getNoteStartX()) + 16;
    treble.setNoteStartX(start);
    bass.setNoteStartX(start);

    const isLatest = (i: number) => li === lines.length - 1 && i === line.length - 1;
    const voiceFor = (clef: 'treble' | 'bass') => {
      const tickables = [];
      for (let i = 0; i < perLine; i++) {
        const keys = (line[i] ?? []).filter((m) => onTreble(m) === (clef === 'treble'));
        if (keys.length === 0) {
          tickables.push(new GhostNote('w'));
          continue;
        }
        const spelled = keys.map((m) => SpelledNote.fromMidi(m, preferFlat));
        const note = new StaveNote({ keys: spelled.map((n) => n.vexKey), duration: 'w', clef });
        spelled.forEach((n, j) => {
          if (n.accidental !== 0) note.addModifier(new Accidental(n.accidental > 0 ? '#' : 'b'), j);
        });
        const color = isLatest(i) ? latest : music;
        note.setStyle({ fillStyle: color, strokeStyle: color });
        note.setLedgerLineStyle({ fillStyle: music, strokeStyle: music });
        tickables.push(note);
      }
      return new Voice({ numBeats: 4, beatValue: 4 }).setMode(VoiceMode.SOFT).addTickables(tickables);
    };
    const voices = [voiceFor('treble'), voiceFor('bass')];
    new Formatter().format(voices, w - (start - LEFT) - 20);
    voices[0].draw(ctx, treble);
    voices[1].draw(ctx, bass);
  });
}
