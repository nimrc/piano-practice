// Bridge between OpenSheetMusicDisplay and the Kotlin side (window.Android).
// Kotlin owns the practice logic; this file only renders, moves the cursor and colors notes.
"use strict";

let osmd = null;
let gnotes = []; // graphical notes per cursor step
let cur = 0;
let teacherVisible = true;
const tags = new Map(); // "kind:step" -> element
let INK = "#000000";
let CURSOR = { color: "#2f5bd3", alpha: 0.3 };

function midiOf(note) {
  const p = note && note.Pitch;
  if (!p) return null;
  // OSMD octave 1 is MusicXML octave 4; FundamentalNote is in semitones (C = 0 … B = 11).
  return (p.Octave + 4) * 12 + p.FundamentalNote + Math.round(p.AccidentalHalfTones);
}

function report(e) {
  Android.onError(String((e && e.message) || e));
}

async function loadScore() {
  try {
    const xml = Android.pendingXml();
    const container = document.getElementById("osmd");
    if (!osmd) {
      osmd = new opensheetmusicdisplay.OpenSheetMusicDisplay(container, {
        autoResize: false,
        backend: "svg",
        autoBeam: true,
        drawTitle: true,
        drawComposer: true,
        drawPartNames: false,
        followCursor: true,
        cursorsOptions: [{ type: 0, color: CURSOR.color, alpha: CURSOR.alpha, follow: true }],
        defaultColorMusic: INK,
      });
    }
    clearTags();
    await osmd.load(xml);
    osmd.zoom = Number(Android.zoom()) || 1.0;
    applyTeacherVisibility();
    osmd.render();
    osmd.cursor.show();
    Android.onLoaded(JSON.stringify(extract()));
  } catch (e) {
    report(e);
  }
}

function extract() {
  const c = osmd.cursor;
  c.reset();
  const steps = [];
  gnotes = [];
  let end = 0;
  for (let guard = 0; !c.Iterator.EndReached && guard < 50000; guard++) {
    const it = c.Iterator;
    const time = it.CurrentEnrolledTimestamp.RealValue;
    const notes = [];
    for (const n of c.NotesUnderCursor()) {
      const len = n.Length ? n.Length.RealValue : 0;
      end = Math.max(end, time + len);
      if (n.isRest() || !n.Pitch) continue;
      // Grace notes are shown and played in the demo but never required.
      const grace = !!(n.ParentVoiceEntry && n.ParentVoiceEntry.IsGrace);
      const staff = n.ParentStaffEntry.ParentStaff;
      const instrument = staff.ParentInstrument;
      // The student is the first part; any later part (Beyer's "Teacher" secondo) is accompaniment.
      const part = osmd.Sheet.Instruments.indexOf(instrument);
      const index = instrument.Staves.indexOf(staff);
      const tie = n.NoteTie && n.NoteTie.StartNote !== n;
      notes.push({ midi: midiOf(n), hand: part >= 1 ? "T" : index >= 1 ? "L" : "R", tie: !!tie, grace, dur: soundingLength(n, len), fing: fingerOf(n) });
    }
    steps.push({ measure: it.CurrentMeasureIndex, time, notes });
    gnotes.push(c.GNotesUnderCursor());
    c.next();
  }
  c.reset();
  cur = 0;
  const sm = osmd.Sheet.SourceMeasures;
  const ts = sm.length ? sm[0].ActiveTimeSignature : null;
  return {
    title: osmd.Sheet.TitleString || "",
    steps,
    end,
    measures: sm.length,
    beats: ts ? ts.Numerator : 4,
    beatType: ts ? ts.Denominator : 4,
    bpm: osmd.Sheet.DefaultStartTempoInBpm || 0,
    parts: osmd.Sheet.Instruments.length,
    sigs: sm.map((m) => {
      const t = m.ActiveTimeSignature;
      return t ? [t.Numerator, t.Denominator] : [4, 4];
    }),
  };
}

// The printed finger (1-5), 0 when there is none; "3-1" (a substitution) gives the first.
function fingerOf(n) {
  const m = n.Fingering && /[1-5]/.exec(String(n.Fingering.value));
  return m ? Number(m[0]) : 0;
}

// A tie start sounds for the whole tied length.
function soundingLength(n, len) {
  try {
    if (n.NoteTie && n.NoteTie.StartNote === n && n.NoteTie.Duration) return n.NoteTie.Duration.RealValue;
  } catch (e) { /* older OSMD */ }
  return len;
}

function applyTeacherVisibility() {
  const parts = osmd.Sheet.Instruments;
  for (let i = 1; i < parts.length; i++) parts[i].Visible = teacherVisible;
  // Name the parts only when there is more than one, so "Teacher" is labelled.
  osmd.setOptions({ drawPartNames: parts.length > 1 && teacherVisible });
}

function setTeacherVisible(v) {
  teacherVisible = !!v;
  if (!osmd || !osmd.Sheet) return;
  applyTeacherVisibility();
  rerender();
}

function rerender() {
  const keep = cur;
  clearTags();
  osmd.render();
  osmd.cursor.show();
  extract();
  gotoStep(keep);
}

function gotoStep(i) {
  if (!osmd) return;
  const c = osmd.cursor;
  if (i === cur) return;
  if (i === cur + 1) {
    c.next();
  } else {
    c.reset();
    for (let k = 0; k < i; k++) c.next();
  }
  cur = i;
}

function isStudent(note) {
  try {
    return osmd.Sheet.Instruments.indexOf(note.ParentStaffEntry.ParentStaff.ParentInstrument) === 0;
  } catch (e) {
    return true;
  }
}

function colorNotes(step, midis, color) {
  for (const g of gnotes[step] || []) {
    // An empty list resets every note; otherwise only the student's part is marked.
    if (midis.length === 0 || (midis.includes(midiOf(g.sourceNote)) && isStudent(g.sourceNote))) {
      try { g.setColor(color, { applyToNoteheads: true, applyToStem: true, applyToModifiers: true }); } catch (e) { /* rest or unsupported */ }
    }
  }
}

// Top and bottom of a step's notes, relative to the wrapper.
function anchor(step) {
  const wrap = document.getElementById("wrap").getBoundingClientRect();
  let top = null;
  let bottom = null;
  for (const g of gnotes[step] || []) {
    if (!isStudent(g.sourceNote)) continue;
    const el = g.getSVGGElement && g.getSVGGElement();
    if (!el) continue;
    const r = el.getBoundingClientRect();
    if (!top || r.top < top.top) top = r;
    if (!bottom || r.bottom > bottom.bottom) bottom = r;
  }
  if (!top && step === cur && osmd.cursor.cursorElement) top = bottom = osmd.cursor.cursorElement.getBoundingClientRect();
  if (!top) return null;
  return { x: top.left - wrap.left + top.width / 2, top: top.top - wrap.top, bottom: bottom.bottom - wrap.top };
}

// Adds text above a step; repeated calls for the same step and kind append.
function tag(step, kind, text) {
  const key = kind + ":" + step;
  let el = tags.get(key);
  if (!el) {
    const a = anchor(step);
    if (!a) return;
    el = document.createElement("div");
    el.className = "tag " + kind;
    el.style.left = a.x + "px";
    // Wrong keys above the notes, missed ones below, so they do not overlap.
    el.style.top = (kind === "missed" ? a.bottom + 4 : Math.max(0, a.top - 22)) + "px";
    document.getElementById("wrap").appendChild(el);
    tags.set(key, el);
    el.textContent = text;
  } else if (!el.textContent.split(" ").includes(text)) {
    el.textContent += " " + text;
  }
}

function clearTags() {
  for (const el of tags.values()) el.remove();
  tags.clear();
}

function clearMarks() {
  clearTags();
  gnotes.forEach((_, i) => colorNotes(i, [], INK));
}

// Paper, music ink and cursor from the app theme; re-renders a loaded score, which drops marks.
function setTheme(t) {
  const root = document.documentElement.style;
  root.setProperty("--paper", t.paper);
  root.setProperty("--wrong", t.wrong);
  root.setProperty("--missed", t.missed);
  root.setProperty("--tag-bg", t.tagBg);
  const changed = INK !== t.ink || CURSOR.color !== t.cursor;
  INK = t.ink;
  CURSOR = { color: t.cursor, alpha: t.cursorAlpha };
  if (!osmd || !changed) return;
  osmd.setOptions({ defaultColorMusic: INK, cursorsOptions: [{ type: 0, color: CURSOR.color, alpha: CURSOR.alpha, follow: true }] });
  if (osmd.Sheet) rerender();
}

let resizeTimer = null;
window.addEventListener("resize", () => {
  clearTimeout(resizeTimer);
  resizeTimer = setTimeout(() => {
    if (!osmd || !osmd.Sheet) return;
    rerender();
  }, 250);
});

Android.onReady();
