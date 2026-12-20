// node tools/make-og.mjs: renders tools/og.html (the phone from docs/index.html on a 1200 x 630 card) in headless
// Chrome and writes docs/share/og.jpg and docs/share/og.mp4. The clip is captured frame by frame: one paused
// timeline of --shown and --burst, set to each frame's time, so it renders the same every run.
// Needs the global @playwright/cli (its playwright-core), Chrome and ffmpeg.
import { createServer } from 'node:http';
import { execFileSync, execSync } from 'node:child_process';
import { createRequire } from 'node:module';
import { existsSync, mkdtempSync, readFileSync, rmSync, statSync } from 'node:fs';
import { extname, join, normalize } from 'node:path';
import { tmpdir } from 'node:os';

const root = new URL('..', import.meta.url).pathname;
const share = join(root, 'docs/share');
const FPS = 30;
const STILL = { shown: 1, burst: .3 };   // the card: Kinn on, the poppers just past their peak

// The clip loops: off, the slow arrival (as on load), the poppers, a hold, switched off (450 ms), a hold. Seconds.
const LENGTH = 7;
const ARRIVE = [.4, 2.2], BURST = [2.5, 5.3], LEAVE = [5.8, 6.25];

const require = createRequire(import.meta.url);
const { chromium } = require(execSync('npm root -g').toString().trim() + '/@playwright/cli/node_modules/playwright-core');

const index = readFileSync(join(root, 'docs/index.html'), 'utf8');
const phone = index.slice(index.indexOf('<svg class="iso"'), index.lastIndexOf('</svg>') + 6);
const TYPES = { '.html': 'text/html; charset=utf-8', '.css': 'text/css', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' };
const server = createServer((req, res) => {
  const file = normalize(join(root, decodeURIComponent(new URL(req.url, 'http://x').pathname)));
  if (!file.startsWith(root) || !existsSync(file)) return res.writeHead(404).end();
  let body = readFileSync(file);
  if (file.endsWith('og.html')) body = body.toString().replace('<svg></svg>', () => phone);
  res.writeHead(200, { 'content-type': TYPES[extname(file)] ?? 'application/octet-stream' }).end(body);
});
await new Promise(r => server.listen(0, '127.0.0.1', r));

const browser = await chromium.launch({ channel: 'chrome' });
const page = await browser.newPage({ viewport: { width: 1200, height: 630 } });
await page.emulateMedia({ reducedMotion: 'reduce' });   // the page's own animations off; the timeline below drives it
await page.goto(`http://127.0.0.1:${server.address().port}/tools/og.html`, { waitUntil: 'networkidle' });
await page.evaluate(() => document.fonts.ready);

// One paused animation per property over the whole loop; keyframe offsets are the cues above.
await page.evaluate(({ LENGTH, ARRIVE, BURST, LEAVE }) => {
  const at = s => s / LENGTH, ease = 'cubic-bezier(.2, 0, 0, 1)';
  const run = (el, frames) => el.animate(frames, { duration: LENGTH * 1000, fill: 'both' }).pause();
  run(document.querySelector('.iso'), [
    { offset: 0, '--shown': 0 }, { offset: at(ARRIVE[0]), '--shown': 0, easing: ease }, { offset: at(ARRIVE[1]), '--shown': 1 },
    { offset: at(LEAVE[0]), '--shown': 1, easing: ease }, { offset: at(LEAVE[1]), '--shown': 0 }, { offset: 1, '--shown': 0 },
  ]);
  run(document.querySelector('.pop'), [
    { offset: 0, '--burst': 0 }, { offset: at(BURST[0]), '--burst': 0 }, { offset: at(BURST[1]), '--burst': 1 }, { offset: 1, '--burst': 1 },
  ]);
}, { LENGTH, ARRIVE, BURST, LEAVE });

// One frame: the timeline at ms, or the still's values; the switch flips when the bar starts to move, as if clicked.
const show = (ms, still) => page.evaluate(({ ms, still, ARRIVE, LEAVE }) => {
  const s = ms / 1000;
  document.getAnimations().forEach(a => still ? a.cancel() : a.currentTime = ms);
  if (still) {
    document.querySelector('.iso').style.setProperty('--shown', still.shown);
    document.querySelector('.pop').style.setProperty('--burst', still.burst);
  }
  document.getElementById(still || s >= ARRIVE[0] && s < LEAVE[0] ? 'on' : 'off').checked = true;
}, { ms, still, ARRIVE, LEAVE });

const frames = mkdtempSync(join(tmpdir(), 'kinn-og-'));
for (let i = 0; i < LENGTH * FPS; i++) {
  await show(i * 1000 / FPS);
  await page.screenshot({ path: join(frames, `${String(i).padStart(4, '0')}.png`) });
}
await show(0, STILL);
await page.screenshot({ path: join(frames, 'still.png') });
await browser.close();
server.close();

const ffmpeg = args => execFileSync('ffmpeg', ['-y', '-loglevel', 'error', ...args]);
ffmpeg(['-i', join(frames, 'still.png'), '-q:v', '3', join(share, 'og.jpg')]);
ffmpeg(['-framerate', String(FPS), '-i', join(frames, '%04d.png'), '-c:v', 'libx264', '-preset', 'slow', '-crf', '18',
  '-pix_fmt', 'yuv420p', '-movflags', '+faststart', '-an', join(share, 'og.mp4')]);
rmSync(frames, { recursive: true });
for (const f of ['og.jpg', 'og.mp4']) console.log(f, Math.round(statSync(join(share, f)).size / 1024), 'KB');
