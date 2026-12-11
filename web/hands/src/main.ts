// Overhead view of the robot hands playing the piece, for the demo's corner. The
// fingering, motion and models are mechanical-pianist's (vendor/); this file only
// turns the app's score into its Score, plans it off the main thread, and draws the
// keys and hands from one fixed camera, with the finger number over each key
// being played. The app drives it through window.hands (see HandsWeb.kt).
import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { KEY_COUNT, keyOf } from '../vendor/mechanical-pianist/src/core/keyboard';
import type { Hand, Override, Performance, Score, ScoreNote } from '../vendor/mechanical-pianist/src/core/types';
import { Signal } from '../vendor/mechanical-pianist/src/core/math';
import { KeyMechanics } from '../vendor/mechanical-pianist/src/performance/KeyMechanics';
import { linkFingers } from '../vendor/mechanical-pianist/src/performance/MotionPlanner';
import { PerformanceTimeline } from '../vendor/mechanical-pianist/src/performance/PerformanceTimeline';
import { poseHand } from '../vendor/mechanical-pianist/src/performance/HandPoser';
import { HandRig } from '../vendor/mechanical-pianist/src/presentation/HandRig';
import { PianoModel } from '../vendor/mechanical-pianist/src/presentation/PianoModel';
import { Environment } from '../vendor/mechanical-pianist/src/presentation/Environment';
import { applyPalette, createPalette } from '../vendor/mechanical-pianist/src/presentation/materials';
import PlanWorker from './plan.worker?worker';

interface Android {
  onReady(): void;
  onPlanned(ok: boolean, message: string): void;
}
const android = (window as unknown as { Android?: Android }).Android;

/** A note as the app sends it: times in whole notes from the start of the piece. */
interface InNote {
  midi: number;
  start: number;
  dur: number;
  hand: Hand;
  /** printed fingering, when the score has one */
  finger?: number;
}

interface InPiece {
  /** seconds per whole note the piece is planned at (its target tempo) */
  secPerWhole: number;
  notes: InNote[];
}

const CACHE_VERSION = 1; // bump when the planner or this conversion changes

const canvas = document.getElementById('stage') as HTMLCanvasElement;
const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true });
renderer.setPixelRatio(Math.min(2, window.devicePixelRatio || 1));
renderer.outputColorSpace = THREE.SRGBColorSpace;
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = 1.05;

const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(28, 2, 0.02, 10);
const palette = createPalette();
{
  const pmrem = new THREE.PMREMGenerator(renderer);
  scene.environment = pmrem.fromScene(Environment.envScene(), 0.03).texture;
  scene.environmentIntensity = 0.7;
  pmrem.dispose();
}
scene.add(new THREE.HemisphereLight(0xfff4e8, 0x302820, 1.1));
const key = new THREE.DirectionalLight(0xfff0dc, 2.2);
key.position.set(-0.3, 1.2, 0.6);
scene.add(key);

// a dark key bed behind and under the keys, so the black keys read against something
const bed = new THREE.Mesh(new THREE.PlaneGeometry(1.4, 0.5), new THREE.MeshStandardMaterial({ color: 0x1a1512, roughness: 0.9 }));
bed.rotation.x = -Math.PI / 2;
bed.position.set(0, -0.025, -0.15);
scene.add(bed);

const piano = new PianoModel(null, palette);
scene.add(piano.root);
let hands: Record<Hand, HandRig> | null = null;

let planned: PlanData | null = null;
let piece: InPiece | null = null;
let loadId = 0;
const keys = new Float32Array(KEY_COUNT);

// the clock: robot time from whole notes; playing from `fromWhole` at wall time `startAt`
let fromWhole = 0;
let msPerWhole = 2000;
let startAt = 0;
let playing = false;
let shownWhole = 0;

// ---- finger numbers ----
const labels = document.createElement('canvas');
Object.assign(labels.style, { position: 'absolute', inset: '0', width: '100%', height: '100%', pointerEvents: 'none' });
document.body.appendChild(labels);
const lc = labels.getContext('2d')!;
const HAND_COLOR: Record<Hand, string> = { L: '#5ab0ff', R: '#ff9a4a' };

function drawLabels(t: number) {
  const w = labels.width;
  const h = labels.height;
  lc.clearRect(0, 0, w, h);
  if (!planned) return;
  const px = renderer.getPixelRatio();
  const size = Math.round(15 * px);
  lc.font = `700 ${size}px sans-serif`;
  lc.textAlign = 'center';
  lc.textBaseline = 'middle';
  const v = new THREE.Vector3();
  for (const n of planned.timeline.sounding(t)) {
    if (t > n.keyEnd) continue;
    const k = keyOf(n.midi);
    // at the back of the key, clear of the fingers; a white key's back is its tail between the black keys
    v.set(k.black ? k.x : (k.tailLeft + k.tailRight) / 2, 0.02, k.black ? -0.1 : -0.14).project(camera);
    const x = ((v.x + 1) / 2) * w;
    const y = ((1 - v.y) / 2) * h;
    const r = size * 0.72;
    lc.fillStyle = HAND_COLOR[n.hand];
    lc.beginPath();
    lc.arc(x, y, r, 0, Math.PI * 2);
    lc.fill();
    lc.fillStyle = '#111';
    lc.fillText(String(n.finger), x, y + px);
  }
}

// ---- drawing ----

function robotTime(whole: number) {
  return whole * (piece?.secPerWhole ?? 2);
}

function draw(whole: number) {
  shownWhole = whole;
  if (hands) hands.L.root.visible = hands.R.root.visible = !!planned;
  if (planned && hands) {
    const tl = planned.timeline;
    const t = robotTime(whole);
    tl.keys.evaluate(t, keys);
    piano.setKeys(keys);
    hands.L.apply(poseHand(tl.plan.hands.L, tl.keys, t));
    hands.R.apply(poseHand(tl.plan.hands.R, tl.keys, t));
    hands.L.setGlow(1.6, tl.effort('L', t));
    hands.R.setGlow(1.6, tl.effort('R', t));
    renderer.render(scene, camera);
    drawLabels(t);
  } else {
    keys.fill(0);
    piano.setKeys(keys);
    renderer.render(scene, camera);
    drawLabels(0);
  }
}

function frame() {
  if (!playing) return;
  const now = performance.now();
  draw(fromWhole + Math.max(0, now - startAt) / msPerWhole);
  requestAnimationFrame(frame);
}

/** Frames the keys the piece uses (at least two octaves) and the hands in front of them, seen from above the player. */
function frameCamera() {
  const ms = piece?.notes.map((n) => n.midi) ?? [];
  let lo = ms.length ? Math.min(...ms) - 2 : 48;
  let hi = ms.length ? Math.max(...ms) + 2 : 72;
  while (hi - lo < 24) {
    lo--;
    hi++;
  }
  lo = Math.max(21, lo);
  hi = Math.min(108, hi);
  const x0 = keyOf(lo).x - 0.02;
  const x1 = keyOf(hi).x + 0.02;
  const cx = (x0 + x1) / 2;
  const width = x1 - x0;
  const depth = 0.3; // from behind the keys to the forearms
  const zc = -0.04;
  const vfov = THREE.MathUtils.degToRad(camera.fov);
  const hfov = 2 * Math.atan(Math.tan(vfov / 2) * camera.aspect);
  const dist = Math.max(width / 2 / Math.tan(hfov / 2), depth / 2 / Math.tan(vfov / 2)) * 1.04;
  const tilt = THREE.MathUtils.degToRad(18); // from straight down, toward the player
  camera.position.set(cx, Math.cos(tilt) * dist, zc + Math.sin(tilt) * dist);
  camera.lookAt(cx, 0, zc);
  camera.updateProjectionMatrix();
}

function resize() {
  // the window's size, not the canvas's: CSS percentages can resolve to 0 in a WebView
  const w = Math.max(1, window.innerWidth);
  const h = Math.max(1, window.innerHeight);
  renderer.setSize(w, h);
  const px = renderer.getPixelRatio();
  labels.width = Math.round(w * px);
  labels.height = Math.round(h * px);
  labels.style.width = `${w}px`;
  labels.style.height = `${h}px`;
  camera.aspect = w / h;
  frameCamera();
  if (!playing) draw(shownWhole);
}
window.addEventListener('resize', resize);

// ---- planning ----

function toScore(p: InPiece): { score: Score; overrides: [number, Override][] } {
  const spw = p.secPerWhole;
  const raw = p.notes
    .map((n) => ({ ...n, s: n.start * spw, e: (n.start + Math.max(n.dur, 0.01)) * spw }))
    .sort((a, b) => a.s - b.s || a.midi - b.midi);
  // the same key struck again: release it first (as mechanical-pianist's MIDI reader does)
  const last = new Map<number, (typeof raw)[number]>();
  const kept: typeof raw = [];
  for (const n of raw) {
    const prev = last.get(n.midi);
    if (prev && n.s - prev.s < 0.01) continue;
    if (prev && prev.e > n.s - 0.004) prev.e = Math.max(prev.s + 0.02, n.s - 0.004);
    last.set(n.midi, n);
    kept.push(n);
  }
  const notes: ScoreNote[] = kept.map((n, id) => ({ id, midi: n.midi, start: n.s, end: n.e, velocity: 0.6, track: n.hand === 'L' ? 1 : 0 }));
  // the staff decides the hand; a printed fingering is kept
  const overrides: [number, Override][] = kept.map((n, id) => [
    id,
    n.finger && n.finger >= 1 && n.finger <= 5 ? { hand: n.hand, finger: n.finger as Override['finger'] } : { hand: n.hand },
  ]);
  const track = (index: number, name: string) => ({ index, name, instrument: 'acoustic grand piano', noteCount: 0, minMidi: 21, maxMidi: 108, isPiano: true, channel: 0 });
  const end = notes.reduce((m, n) => Math.max(m, n.end), 0);
  const score: Score = {
    name: 'piece',
    notes,
    pedal: [],
    tempos: [{ time: 0, bpm: 240 / spw }],
    tracks: [track(0, 'Right hand'), track(1, 'Left hand')],
    selectedTracks: [0, 1],
    duration: end + 1.5,
    outOfRange: 0,
  };
  return { score, overrides };
}

type PlanData = { perf: Performance; timeline: PerformanceTimeline };

/** Gives the plain data from the worker or the cache its classes back (as mechanical-pianist's planner.ts does). */
function revive(data: PlanData): PlanData {
  const tl = data.timeline;
  Object.setPrototypeOf(tl, PerformanceTimeline.prototype);
  Object.setPrototypeOf(tl.keys, KeyMechanics.prototype);
  const seen = new Set<object>();
  const walk = (o: unknown) => {
    if (!o || typeof o !== 'object' || seen.has(o) || ArrayBuffer.isView(o)) return;
    seen.add(o);
    const r = o as Record<string, unknown>;
    if (r.data instanceof Float32Array && typeof r.t0 === 'number' && typeof r.rate === 'number') Object.setPrototypeOf(o, Signal.prototype);
    if (o instanceof Map) {
      for (const v of o.values()) walk(v);
      return;
    }
    for (const k of Object.keys(r)) walk(r[k]);
  };
  walk(tl.plan);
  for (const track of Object.values(tl.plan.hands)) linkFingers(track.fingers);
  return data;
}

// Plans are kept in IndexedDB, so a piece opened before is ready at once.
let dbp: Promise<IDBDatabase | null> | null = null;
function db(): Promise<IDBDatabase | null> {
  return (dbp ??= new Promise((resolve) => {
    try {
      const req = indexedDB.open('hands', 1);
      req.onupgradeneeded = () => req.result.createObjectStore('plans');
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    } catch {
      resolve(null);
    }
  }));
}

async function idb<T>(mode: IDBTransactionMode, fn: (s: IDBObjectStore) => IDBRequest): Promise<T | undefined> {
  const d = await db();
  if (!d) return undefined;
  return new Promise((resolve) => {
    try {
      const r = fn(d.transaction('plans', mode).objectStore('plans'));
      r.onsuccess = () => resolve(r.result as T);
      r.onerror = () => resolve(undefined);
    } catch {
      resolve(undefined);
    }
  });
}

async function cacheKey(input: unknown): Promise<string> {
  const bytes = new TextEncoder().encode(`${CACHE_VERSION}|${JSON.stringify(input)}`);
  const h = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
  return 'pp-' + Array.from(h, (b) => b.toString(16).padStart(2, '0')).join('');
}

function planInWorker(score: Score, overrides: [number, Override][]): Promise<PlanData> {
  return new Promise((resolve, reject) => {
    const w = new PlanWorker();
    w.onmessage = (e) => {
      const m = e.data;
      if (m.type === 'done') {
        w.terminate();
        resolve({ perf: m.perf, timeline: m.timeline });
      } else if (m.type === 'error') {
        w.terminate();
        reject(new Error(m.message));
      }
    };
    w.onerror = (e) => {
      w.terminate();
      reject(new Error(e.message));
    };
    w.postMessage({ score, overrides });
  });
}

async function load(p: InPiece) {
  const id = ++loadId;
  piece = p;
  planned = null;
  playing = false;
  frameCamera();
  draw(0);
  if (!p.notes.length) {
    android?.onPlanned(false, 'no notes');
    return;
  }
  const t0 = performance.now();
  try {
    const { score, overrides } = toScore(p);
    const k = await cacheKey({ score, overrides });
    let data = await idb<PlanData>('readonly', (s) => s.get(k));
    const hit = !!data;
    if (!data) {
      data = await planInWorker(score, overrides);
      const fresh = data;
      void idb('readwrite', (s) => s.put(fresh, k));
    }
    if (id !== loadId) return;
    planned = revive(data);
    if (!playing) draw(shownWhole);
    android?.onPlanned(true, `${hit ? 'cached' : 'planned'} in ${Math.round(performance.now() - t0)} ms`);
  } catch (err) {
    if (id !== loadId) return;
    console.error(err);
    android?.onPlanned(false, err instanceof Error ? err.message : String(err));
  }
}

// ---- the app's API ----

const api = {
  load(json: string) {
    void load(JSON.parse(json) as InPiece);
  },
  /** Plays from [from] (whole notes), heard [delayMs] from now, at [mpw] ms per whole note. */
  play(from: number, mpw: number, delayMs: number) {
    fromWhole = from;
    msPerWhole = mpw;
    startAt = performance.now() + delayMs;
    if (!playing) {
      playing = true;
      requestAnimationFrame(frame);
    }
  },
  stop() {
    playing = false;
  },
  seek(whole: number) {
    playing = false;
    draw(whole);
  },
};
(window as unknown as { hands: typeof api }).hands = api;

async function init() {
  const loader = new GLTFLoader();
  const gltf = await loader.loadAsync('./assets/robot_hand.glb');
  applyPalette(gltf.scene, palette);
  hands = { L: new HandRig(gltf.scene, 'L', palette.glow), R: new HandRig(gltf.scene, 'R', palette.glow) };
  scene.add(hands.L.root, hands.R.root);
  resize();
  android?.onReady();
}

init().catch((err) => {
  console.error(err);
  android?.onPlanned(false, `init: ${err instanceof Error ? err.message : String(err)}`);
});
