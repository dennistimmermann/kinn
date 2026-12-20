// The hero: story.js played on phone.js's phone inside the page's .stage. Without this
// script the stage shows hero.css's still image; with it, the same frame drawn live.

import { LOOP, STILL, state } from './story.js';
import { build } from './phone.js';

const stage = document.querySelector('.stage');
const apply = build(stage);
const phone = stage.firstElementChild;

// phone.css draws at 398 px wide and scales by --scale, a number.
new ResizeObserver(([e]) => phone.style.setProperty('--scale', e.contentRect.width / 398)).observe(phone);

// A sibling, not a child: the stage is role="img", which hides its children from assistive tech.
const pause = document.createElement('button');
pause.type = 'button';
pause.className = 'pause';
pause.setAttribute('aria-label', 'Pause the animation');
stage.after(pause);

// ---------------------------------------------------------------- the clock
// Plays only while someone can see it: on screen, in a visible tab, not paused, and
// motion welcome. It opens on the still, which is also all reduced motion ever shows.
// ?t=<seconds> holds one moment instead, for checking a frame by eye.
const pinned = new URLSearchParams(location.search).get('t');
const held = pinned !== null && Number.isFinite(+pinned);
const still = matchMedia('(prefers-reduced-motion: reduce)');
let t = held ? +pinned : STILL, last = null, frame = 0, seen = false, paused = false;

function tick(now) {
  // A long gap (a stalled tab, a debugger) resumes where it was rather than jumping.
  if (last !== null) t = (t + Math.min(now - last, 100) / 1000) % LOOP;
  last = now;
  apply(state(t));
  frame = requestAnimationFrame(tick);
}

function sync() {
  const play = seen && !document.hidden && !paused && !still.matches && !held;

  if (play && !frame) {
    last = null;
    frame = requestAnimationFrame(tick);
  }
  if (!play && frame) {
    cancelAnimationFrame(frame);
    frame = 0;
  }

  // No control for an animation that can't play.
  pause.hidden = still.matches || held;
  if (still.matches && !held) {
    t = STILL;
    apply(state(t));
  }
}

pause.addEventListener('click', () => {
  paused = !paused;
  pause.classList.toggle('paused', paused);
  pause.setAttribute('aria-label', paused ? 'Play the animation' : 'Pause the animation');
  sync();
});

apply(state(t));
new IntersectionObserver(([e]) => { seen = e.isIntersecting; sync(); }).observe(stage);
document.addEventListener('visibilitychange', sync);
still.addEventListener('change', sync);
