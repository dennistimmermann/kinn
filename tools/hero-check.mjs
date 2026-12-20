// node tools/hero-check.mjs: docs/js/story.js's loop seam, its fullscreen stretch and its still frame.
import assert from 'node:assert/strict';
import { LOOP, OUT, STILL, state } from '../docs/js/story.js';

const frames = Array.from({ length: Math.round(LOOP * 100) }, (_, i) => ({ t: i / 100, ...state(i / 100) }));

// The seam: the last moment of the loop is its first.
assert.deepEqual(state(LOOP - 1e-9), state(0));
assert.deepEqual(state(LOOP), state(0));

// The still (reduced motion, no JS, ?t= default) is settled: everything shown, no tap.
assert.deepEqual(state(STILL), { chrome: 1, android: 1, kinn: 1, tap: null });

// Fullscreen: the app, Android's bar and Kinn all hidden for a while.
const full = frames.filter(s => s.chrome === 0 && s.android === 0 && s.kinn === 0);
assert.ok(full.length > 100, 'fullscreen holds for at least a second');
assert.ok(full.every(s => s.t > OUT), 'fullscreen comes after the first tap');

// Coming back, Android's bar shows alone for a moment, then Kinn follows and never leads.
const back = frames.filter(s => s.t > full.at(-1).t);
assert.ok(back.some(s => s.android > 0.99 && s.kinn < 0.01), 'Android shows alone before Kinn covers it');
assert.ok(back.every(s => s.kinn <= s.android + 1e-9), 'Kinn never arrives ahead of Android');

console.log('hero ok');
