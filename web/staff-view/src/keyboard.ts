import { isWhiteKey } from './music';

// Two rows of a computer keyboard laid out like piano keys: a s d f … for white, w e t y … for black.
const COMPUTER_KEYS = ['a', 'w', 's', 'e', 'd', 'f', 't', 'g', 'y', 'h', 'u', 'j', 'k', 'o', 'l', 'p', ';', "'"];

/** An 88-key on-screen piano, played with the mouse or the computer keyboard. */
export class OnScreenKeyboard {
  private keys = new Map<number, HTMLElement>();
  /** MIDI note the "a" key plays. */
  private base = 60;

  constructor(
    private readonly root: HTMLElement,
    private readonly onNote: (midi: number) => void,
    private readonly low = 21,
    private readonly high = 108,
  ) {
    window.addEventListener('keydown', (e) => {
      if (e.metaKey || e.ctrlKey || e.altKey || e.repeat) return;
      const k = e.key.toLowerCase();
      if (k === 'z' || k === 'x') {
        this.base = Math.max(24, Math.min(96, this.base + (k === 'z' ? -12 : 12)));
        this.render();
        return;
      }
      const i = COMPUTER_KEYS.indexOf(k);
      if (i >= 0) {
        e.preventDefault();
        this.onNote(this.base + i);
      }
    });
    this.render();
  }

  private render(): void {
    this.root.replaceChildren();
    this.keys.clear();
    const whites: number[] = [];
    for (let m = this.low; m <= this.high; m++) if (isWhiteKey(m)) whites.push(m);
    const w = 100 / whites.length;
    for (let m = this.low; m <= this.high; m++) {
      const el = document.createElement('button');
      el.type = 'button';
      el.dataset.midi = String(m);
      el.tabIndex = -1;
      if (isWhiteKey(m)) {
        el.className = 'key white';
        el.style.left = `${whites.indexOf(m) * w}%`;
        el.style.width = `${w}%`;
        if (m % 12 === 0) el.append(Object.assign(document.createElement('span'), { className: 'oct', textContent: `C${m / 12 - 1}` }));
      } else {
        el.className = 'key black';
        el.style.left = `${(whites.indexOf(m - 1) + 1) * w - w * 0.3}%`;
        el.style.width = `${w * 0.6}%`;
      }
      const ci = m - this.base;
      if (ci >= 0 && ci < COMPUTER_KEYS.length) {
        el.append(Object.assign(document.createElement('span'), { className: 'ck', textContent: COMPUTER_KEYS[ci].toUpperCase() }));
      }
      el.addEventListener('pointerdown', (e) => {
        e.preventDefault();
        this.onNote(m);
      });
      this.root.append(el);
      this.keys.set(m, el);
    }
  }

  /** Lights a key briefly, for presses from any source. */
  flash(midi: number): void {
    const el = this.keys.get(midi);
    if (!el) return;
    el.classList.add('down');
    setTimeout(() => el.classList.remove('down'), 160);
  }
}
