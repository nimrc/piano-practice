import VexFlow, {
  Accidental,
  Annotation,
  AnnotationVerticalJustify,
  Formatter,
  GhostNote,
  Renderer,
  Stave,
  StaveConnector,
  StaveNote,
  Voice,
  VoiceMode,
} from 'vexflow/bravura';
import type { Clef, KeySignature, SpelledNote } from './music';

export const fontsReady = VexFlow.loadFonts('Bravura', 'Academico');

export type NoteKind = 'target' | 'wrong' | 'queue';

export interface StaffChord {
  notes: SpelledNote[];
  clef: Clef;
  kind: NoteKind;
  label?: string;
}

const ACC: Record<number, string> = { [-2]: 'bb', [-1]: 'b', 0: 'n', 1: '#', 2: '##' };
const SCALE = 1.5;

function css(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

/**
 * Draws the drill with VexFlow: the target, a slot for the wrong key and the queued targets,
 * each a whole note at a fixed slot so nothing moves when a wrong key appears.
 */
export function drawStaff(root: HTMLElement, slots: (StaffChord | null)[], staves: Clef[], key: KeySignature): void {
  root.replaceChildren();
  const width = Math.max(320, root.clientWidth);
  const grand = staves.length === 2;
  const height = (grand ? 290 : 170) * SCALE;
  const renderer = new Renderer(root as HTMLDivElement, Renderer.Backends.SVG);
  renderer.resize(width, height);
  const ctx = renderer.getContext();
  ctx.scale(SCALE, SCALE);
  const music = css('--music');
  ctx.setFillStyle(music);
  ctx.setStrokeStyle(music);
  const colors: Record<NoteKind, string> = { target: css('--accent'), wrong: css('--wrong'), queue: css('--queue') };

  // Room on the left for the grand staff's brace.
  const x = 30;
  const w = width / SCALE - x - 10;
  const built = staves.map((clef, i) => {
    const stave = new Stave(x, 15 + i * 120, w).addClef(clef).addKeySignature(key.id);
    stave.setStyle({ fillStyle: music, strokeStyle: music });
    stave.setContext(ctx).draw();
    const tickables = slots.map((chord) => {
      if (!chord || chord.clef !== clef) return new GhostNote('w');
      const note = new StaveNote({ keys: chord.notes.map((n) => n.vexKey), duration: 'w', clef });
      chord.notes.forEach((n, j) => {
        if (n.accidental !== key.accidentalForLetter(n.letter)) note.addModifier(new Accidental(ACC[n.accidental]), j);
      });
      if (chord.label) {
        note.addModifier(
          new Annotation(chord.label).setVerticalJustification(AnnotationVerticalJustify.BOTTOM).setFont('Academico', 13),
        );
      }
      const style = { fillStyle: colors[chord.kind], strokeStyle: colors[chord.kind] };
      note.setStyle(style);
      note.setLedgerLineStyle(style);
      return note;
    });
    const voice = new Voice({ numBeats: 4, beatValue: 4 }).setMode(VoiceMode.SOFT).addTickables(tickables);
    return { stave, voice };
  });
  if (grand) {
    const [top, bottom] = built.map((b) => b.stave);
    for (const type of ['brace', 'singleLeft', 'singleRight'] as const) {
      new StaveConnector(top, bottom).setType(type).setStyle({ fillStyle: music, strokeStyle: music }).setContext(ctx).draw();
    }
  }
  // A gap after the key signature, so the target does not crowd the clef.
  const start = Math.max(...built.map((b) => b.stave.getNoteStartX())) + 24;
  built.forEach((b) => b.stave.setNoteStartX(start));
  new Formatter().format(
    built.map((b) => b.voice),
    w - (start - x) - 30,
  );
  built.forEach((b) => b.voice.draw(ctx, b.stave));
}
