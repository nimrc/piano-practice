import './style.css';
import { OnScreenKeyboard } from './keyboard';
import { connectMidi, type MidiStatus } from './midi';
import { SpelledNote } from './music';
import { Played } from './played';
import { drawStaff, fontsReady } from './staff';

const $ = (id: string) => document.getElementById(id) as HTMLElement;

let preferFlat = false;
try {
  preferFlat = localStorage.getItem('staff.preferFlat') === 'true';
} catch {
  // Storage may be refused in a private window; the choice then lasts for the visit.
}

const played = new Played();
const keyboard = new OnScreenKeyboard($('keyboard'), (m) => onNote(m));

function onNote(midi: number): void {
  keyboard.flash(midi);
  played.add(midi, performance.now());
  render();
}

function render(): void {
  const staff = $('staff');
  drawStaff(staff, played.chords, preferFlat);
  staff.scrollTop = staff.scrollHeight;
  const last = played.chords.at(-1);
  $('latest').textContent = last
    ? `${last.map((m) => SpelledNote.fromMidi(m, preferFlat).label()).join(' ')}`
    : '弹几个音试试';
  for (const b of $('spelling').querySelectorAll('button')) {
    b.setAttribute('aria-pressed', String(b.dataset.flat === String(preferFlat)));
  }
}

$('spelling').addEventListener('click', (e) => {
  const b = (e.target as HTMLElement).closest('button');
  if (!b) return;
  preferFlat = b.dataset.flat === 'true';
  try {
    localStorage.setItem('staff.preferFlat', String(preferFlat));
  } catch {
    // See above.
  }
  render();
});
$('clear').addEventListener('click', () => {
  played.clear();
  render();
});

function showMidi(s: MidiStatus): void {
  const el = $('midi');
  el.dataset.kind = s.kind;
  if (s.kind === 'unsupported') {
    el.textContent = '这个浏览器不支持 Web MIDI，连不上钢琴。请用 Chrome 或 Edge 打开；也可以先用下面的屏幕键盘。';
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
window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', render);

await fontsReady;
render();
void connectMidi(onNote, showMidi);
