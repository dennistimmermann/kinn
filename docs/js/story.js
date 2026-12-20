// Kinn's hero loop as a pure function of time: one clock, no timers, so any moment can be
// asked for directly (?t=seconds freezes one, the launch video renders it frame by frame).
//
// The story: a reader app with Kinn's black bar over Android's own. A tap on the page goes
// fullscreen: the app hides Android's bar and Kinn slides away with it, so the page reaches
// the bottom edge. A second tap brings the bars back: Android's first, then Kinn arriving
// over it, the order it happens on the phone.

export const B = 0.6;             // one beat at the video's 100 BPM
export const LOOP = 16 * B;       // 9.6 s
export const STILL = 1.5;         // settled, Kinn shown: the reduced-motion frame and the poster

export const OUT = 5 * B;         // tap: go fullscreen
const IN = 11 * B;                // tap: leave it
const LAG = 0.1;                  // app reacting to the tap
const CHROME = 0.3;               // status bar and app bar fading
const ANDROID = 0.18;             // Android's bar sliding
const HIDE = 0.35;                // Kinn sliding out after Android's bar is gone
const WAIT = 0.4;                 // Android's bar on its own before Kinn covers it. Slowed down
                                  // so it reads: on the phone Kinn catches up within 80 ms
const SHOW = 0.5;                 // Kinn sliding in
const TAP = 0.45;

export const TAPS = [{ at: OUT, x: 0.55, y: 0.52 }, { at: IN, x: 0.42, y: 0.6 }];

const clamp = x => Math.min(1, Math.max(0, x));

// Material's standard curve, cubic-bezier(0.2, 0, 0, 1), as Kinn's slides use it.
export function standard(x) {
  x = clamp(x);
  let u = x;
  for (let i = 0; i < 8; i++) {
    const bx = 0.6 * u * (1 - u) ** 2 + u ** 3;
    const dx = 0.6 * (1 - u) ** 2 - 1.2 * u * (1 - u) + 3 * u * u;
    u = clamp(u - (bx - x) / dx);
  }
  return 3 * (1 - u) * u * u + u ** 3;
}
const accelerate = x => clamp(x) ** 2;

// 1 shown, 0 hidden: hidden from `off`, shown again from `on`.
const leg = (t, off, offDur, on, onDur, inCurve = standard) =>
  t < on ? 1 - accelerate((t - off) / offDur) : inCurve((t - on) / onDur);

export function state(t) {
  t = ((t % LOOP) + LOOP) % LOOP;

  const chrome = leg(t, OUT + LAG, CHROME, IN + LAG, CHROME);
  const android = leg(t, OUT + LAG, ANDROID, IN + LAG, ANDROID);
  const kinn = leg(t, OUT + LAG + 0.05, HIDE, IN + LAG + ANDROID + WAIT, SHOW);
  const tap = TAPS.map(p => ({ ...p, p: (t - p.at) / TAP })).find(p => p.p >= 0 && p.p < 1) ?? null;

  return { chrome, android, kinn, tap };
}

