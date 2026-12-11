// Planning off the main thread: the app's piece as a Score in, the planned
// performance out as plain data (main.ts revives its classes).
import type { Override, Score } from '../vendor/mechanical-pianist/src/core/types';
import { unlinkPlan } from '../vendor/mechanical-pianist/src/performance/MotionPlanner';
import { planChecked } from '../vendor/mechanical-pianist/src/app/plan';

self.onmessage = (e: MessageEvent<{ score: Score; overrides: [number, Override][] }>) => {
  try {
    const res = planChecked(e.data.score, new Map(e.data.overrides));
    unlinkPlan(res.timeline.plan);
    self.postMessage({ type: 'done', perf: res.perf, timeline: res.timeline });
  } catch (err) {
    self.postMessage({ type: 'error', message: err instanceof Error ? err.message : String(err) });
  }
};
