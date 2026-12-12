import './style.css';
import { OnScreenKeyboard } from './keyboard';
import { connectMidi, type MidiStatus } from './midi';
import { describe, isWhiteKey, KeySignature, midiLabel, SpelledNote } from './music';
import {
  allowedRange,
  CLEF_ZH,
  type ClefChoice,
  defaultRange,
  MODE_ZH,
  SightReadingSession,
  type SightMode,
} from './session';
import { drawStaff, fontsReady, type StaffChord } from './staff';

const $ = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;

// Options persist per browser, as the app's sight_prefs do.
const store = {
  get: (k: string) => {
    try {
      return localStorage.getItem(`sight.${k}`);
    } catch {
      return null;
    }
  },
  set: (k: string, v: string) => {
    try {
      localStorage.setItem(`sight.${k}`, v);
    } catch {
      // Private windows may refuse storage; options then last for the visit.
    }
  },
};

function loadRange(clef: ClefChoice): [number, number] {
  const [dlo, dhi] = defaultRange(clef);
  const [alo, ahi] = allowedRange(clef);
  const clamp = (v: number) => Math.min(ahi, Math.max(alo, v));
  const lo = clamp(Number(store.get(`low_${clef}`) ?? dlo));
  const hi = clamp(Number(store.get(`high_${clef}`) ?? dhi));
  return hi > lo && isWhiteKey(lo) && isWhiteKey(hi) ? [lo, hi] : [dlo, dhi];
}

const oneOf = <T extends string>(v: string | null, all: readonly T[], d: T) => (all.includes(v as T) ? (v as T) : d);
const CLEFS = Object.keys(CLEF_ZH) as ClefChoice[];
const MODES = Object.keys(MODE_ZH) as SightMode[];

const state = {
  clef: oneOf(store.get('clef'), CLEFS, 'treble'),
  mode: oneOf(store.get('mode'), MODES, 'single'),
  key: KeySignature.byId(store.get('key')) ?? KeySignature.C,
  accidentals: store.get('accidentals') === 'true',
  hint: store.get('hint') === 'true',
  range: [60, 81] as [number, number],
};
state.range = loadRange(state.clef);

let session: SightReadingSession;
let wrongKey: number | undefined;
let message = '';
let mark: 'info' | 'correct' | 'wrong' = 'info';

const keyboard = new OnScreenKeyboard($('keyboard'), (m) => onNote(m));
$('keyboard').addEventListener('basechange', () => renderKeyboard());

function newSession(): void {
  session = new SightReadingSession({
    clef: state.clef,
    lowMidi: state.range[0],
    highMidi: state.range[1],
    accidentals: state.accidentals,
    keySignature: state.key,
    mode: state.mode,
  });
  wrongKey = undefined;
  message = state.mode === 'single' ? '看谱弹出第一个音' : `看谱弹出目标${MODE_ZH[state.mode]}`;
  mark = 'info';
  keyboard.base = state.clef === 'bass' ? 48 : 60;
  renderControls();
  render();
}

function onNote(midi: number): void {
  keyboard.flash(midi);
  const j = session.onNote(midi);
  if (j.kind === 'correct') {
    wrongKey = undefined;
    message = `正确！${j.target.notes.map((n) => n.label()).join(' ')} · ${j.reactionMs} ms`;
    mark = 'correct';
  } else if (j.kind === 'partial') {
    wrongKey = undefined;
    message = `已按对 ${j.played.size}/${j.target.notes.length} 个音，继续补齐`;
    mark = 'correct';
  } else {
    wrongKey = j.played;
    message = `错音：你弹的是 ${midiLabel(j.played, state.key.preferFlat)}，再试一次`;
    mark = 'wrong';
  }
  render();
}

function renderKeyboard(): void {
  const [alo, ahi] = allowedRange(state.clef);
  keyboard.render(Math.min(36, alo), Math.min(96, Math.max(84, ahi)), {
    wrong: wrongKey,
    hint: state.hint ? session.remainingMidis : undefined,
  });
}

function render(): void {
  const target = session.current;
  const slots: (StaffChord | null)[] = [
    {
      notes: target.notes,
      clef: target.clef,
      kind: 'target',
      label: state.hint ? target.notes.map((n) => n.label()).join(' ') : undefined,
    },
    wrongKey === undefined
      ? null
      : { notes: [SpelledNote.fromMidi(wrongKey, state.key.preferFlat)], clef: target.clef, kind: 'wrong' },
    ...session.queue.slice(1).map((t): StaffChord => ({ notes: t.notes, clef: t.clef, kind: 'queue' })),
  ];
  const staves = state.clef === 'grand' ? (['treble', 'bass'] as const) : [state.clef];
  drawStaff($('staff'), slots, [...staves], state.key);

  const fb = $('feedback');
  fb.textContent = `${{ info: '', correct: '✓ ', wrong: '✗ ' }[mark]}${message}`;
  fb.dataset.mark = mark;
  const acc = session.accuracy;
  const avg = session.averageReactionMs;
  const stats: [string, string][] = [
    ['✓ 正确', String(session.correct)],
    ['✗ 错误', String(session.wrong)],
    ['正确率', acc === null ? '--' : `${Math.round(acc * 100)}%`],
    ['连对', String(session.streak)],
    ['平均反应', avg === null ? '--' : `${(avg / 1000).toFixed(1)}s`],
  ];
  $('stats').replaceChildren(
    ...stats.flatMap(([k, v]) => {
      const div = document.createElement('div');
      div.append(Object.assign(document.createElement('dt'), { textContent: k }), Object.assign(document.createElement('dd'), { textContent: v }));
      return [div];
    }),
  );
  $('describe').textContent = state.hint ? target.notes.map((n) => describe(n.step, target.clef)).join(' · ') : '';
  renderKeyboard();
}

function segments<T extends string>(root: HTMLElement, items: [T, string][], current: T, pick: (v: T) => void): void {
  root.replaceChildren(
    ...items.map(([v, text]) => {
      const b = Object.assign(document.createElement('button'), { type: 'button', textContent: text });
      b.setAttribute('aria-pressed', String(v === current));
      b.addEventListener('click', () => pick(v));
      return b;
    }),
  );
}

function renderControls(): void {
  segments($('clef'), CLEFS.map((c) => [c, CLEF_ZH[c]]), state.clef, (c) => {
    state.clef = c;
    state.range = loadRange(c);
    store.set('clef', c);
    newSession();
  });
  segments($('mode'), MODES.map((m) => [m, MODE_ZH[m]]), state.mode, (m) => {
    state.mode = m;
    store.set('mode', m);
    newSession();
  });
  segments($('key'), KeySignature.ALL.map((k) => [k.id, k.zh]), state.key.id, (id) => {
    state.key = KeySignature.byId(id)!;
    store.set('key', id);
    newSession();
  });
  $('hint').setAttribute('aria-pressed', String(state.hint));
  $('accidentals').setAttribute('aria-pressed', String(state.accidentals));

  const [alo, ahi] = allowedRange(state.clef);
  const whites: number[] = [];
  for (let m = alo; m <= ahi; m++) if (isWhiteKey(m)) whites.push(m);
  for (const [id, value] of [['low', state.range[0]], ['high', state.range[1]]] as const) {
    const sel = $<HTMLSelectElement>(id);
    sel.replaceChildren(...whites.map((m) => new Option(midiLabel(m), String(m), false, m === value)));
  }
}

function setRange(): void {
  const lo = Number($<HTMLSelectElement>('low').value);
  const hi = Number($<HTMLSelectElement>('high').value);
  if (hi <= lo) {
    renderControls();
    return;
  }
  state.range = [lo, hi];
  store.set(`low_${state.clef}`, String(lo));
  store.set(`high_${state.clef}`, String(hi));
  newSession();
}
$('low').addEventListener('change', setRange);
$('high').addEventListener('change', setRange);

$('hint').addEventListener('click', () => {
  state.hint = !state.hint;
  store.set('hint', String(state.hint));
  renderControls();
  render();
});
$('accidentals').addEventListener('click', () => {
  state.accidentals = !state.accidentals;
  store.set('accidentals', String(state.accidentals));
  newSession();
});
$('skip').addEventListener('click', () => {
  session.skip();
  wrongKey = undefined;
  render();
});
$('options-toggle').addEventListener('click', () => {
  const panel = $('options');
  panel.hidden = !panel.hidden;
  $('options-toggle').setAttribute('aria-pressed', String(!panel.hidden));
});

function showMidi(s: MidiStatus): void {
  const el = $('midi');
  el.dataset.kind = s.kind;
  if (s.kind === 'unsupported') {
    el.textContent = '这个浏览器不支持 Web MIDI，连不上钢琴。请用 Chrome 或 Edge 打开；也可以先用下面的屏幕键盘练。';
  } else if (s.kind === 'denied') {
    el.textContent = `没有拿到 MIDI 权限（${s.error}）。在地址栏的站点设置里允许 MIDI 设备后刷新；屏幕键盘仍可用。`;
  } else if (s.inputs.length === 0) {
    el.textContent = 'MIDI：没有找到输入设备。插上钢琴的 USB 线后会自动连接。';
  } else {
    el.textContent = `MIDI 已连接：${s.inputs.join('、')}`;
  }
}

let resizeTimer: number | undefined;
window.addEventListener('resize', () => {
  clearTimeout(resizeTimer);
  resizeTimer = window.setTimeout(render, 100);
});
window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => render());

await fontsReady;
newSession();
void connectMidi(onNote, showMidi);
