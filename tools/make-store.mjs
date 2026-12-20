// node tools/make-store.mjs: renders Kinn's Google Play images into store/ (icon, feature graphic, phone screenshots)
// from HTML pages in headless Chrome, in the website's style: docs/assets/style.css, the fonts, and the isometric phone
// from tools/phone.mjs. Needs the global @playwright/cli (its playwright-core), Chrome and ffmpeg.
import { execFileSync, execSync } from 'node:child_process';
import { createRequire } from 'node:module';
import { mkdirSync, readFileSync, statSync, mkdtempSync, rmSync } from 'node:fs';
import { extname, join } from 'node:path';
import { tmpdir } from 'node:os';

const root = new URL('..', import.meta.url).pathname;
const store = join(root, 'store');
mkdirSync(store, { recursive: true });
const require = createRequire(import.meta.url);
const { chromium } = require(execSync('npm root -g').toString().trim() + '/@playwright/cli/node_modules/playwright-core');

// Each phone gets its own ids, so two on one page don't share clip paths (the reveal moves with its own --shown).
let count = 0;
const phone = (page, style = '') => {
  const n = ++count, svg = execFileSync('node', [join(root, 'tools/phone.mjs'), root, page]).toString();
  return svg.replace(/id="([\w-]+)"/g, 'id="$1-' + n + '"').replace(/(url\(#|href="#)([\w-]+)/g, '$1$2-' + n)
    .replace('<svg class="iso"', '<svg class="iso" style="' + style + '"');
};
const mark = readFileSync(join(root, 'docs/assets/mark.svg'), 'utf8');

// What style.css leaves to the site's switch, plus the colours of the parts only the store draws (sub-pages, buttons, radios).
const css = `
html, body { margin: 0; padding: 0; overflow: hidden; }
.iso .off, .iso.out .on { display: none; } .iso.out .off { display: inline; }
.iso.out { --shown: 0; }
.iso .raised { fill: #FFC6BB; }
.iso .ring { fill: none; stroke: #000; stroke-width: 6; } .iso .ring.idle { stroke: rgb(0 0 0 / .62); }
.iso .title { font-weight: 500; } .iso .primary-text { fill: #fff; } .iso .primary-text, .iso .raised-text { font-weight: 600; }
.cap { font: 700 104px/1 Jost, sans-serif; letter-spacing: -.028em; margin: 0; max-width: 9em; text-wrap: balance; }
.lockup { gap: 22px; } .lockup svg { width: 86px; height: 86px; } .name { font-size: 64px; }
.shot { width: 1080px; height: 1920px; display: flex; flex-direction: column; justify-content: center; gap: 110px; padding: 0 80px; }
.shot > div { margin: 0 -80px; }
.label { font-weight: 700; font-size: 44px; margin: 0 0 0 80px; }
.chin { position: relative; height: 640px; overflow: hidden; } .chin .iso { position: absolute; width: 1500px; right: -40px; bottom: 0; }
`;
const html = body => '<!doctype html><html lang="en-GB"><head><meta charset="utf-8"><link rel="stylesheet" href="/docs/assets/style.css"><style>' + css + '</style></head><body>' + body + '</body></html>';
const lockup = '<div class="lockup">' + mark + '<span class="name">Kinn</span></div>';

// A 9:16 screenshot: the caption above the phone, the two centred together; the phone across the whole width.
const shot = (caption, phones) => html('<div class="shot"><p class="cap">' + caption + '</p><div>' + phones + '</div></div>');
// Before and after: the chin ends of two phones, closer.
const chins = (...pairs) => pairs.map(([label, svg]) => '<p class="label">' + label + '</p><div class="chin">' + svg + '</div>').join('<div style="height:60px"></div>');

// Captions are proposals (LLM), see store/listing.md.
const images = [
  ['icon-512', 512, 512, 'rgba', html('<svg viewBox="18 18 72 72" width="512" height="512" style="display:block;background:#000">' +
    readFileSync(join(root, 'docs/favicon.svg'), 'utf8').replace(/^<svg[^>]*>/, '').replace(/<rect[^>]*\/>/, '') )],
  ['feature-graphic', 1024, 500, 'rgb24', html('<div style="width:1024px;height:500px;position:relative;overflow:hidden">' +
    '<div style="position:absolute;left:96px;top:208px">' + lockup + '</div>' +
    '<div style="position:absolute;left:380px;top:50px;width:600px">' + phone('settings') + '</div></div>')],
  ['screenshot-1', 1080, 1920, 'rgb24', shot('A chin for your phone', phone('settings', '--burst:.4'))],
  ['screenshot-2', 1080, 1920, 'rgb24', shot('Blends into the bezel', chins(['Without Kinn', phone('settings').replace('class="iso"', 'class="iso out"')], ['With Kinn', phone('settings')]))],
  ['screenshot-3', 1080, 1920, 'rgb24', shot('Round corners above the bar', phone('radius'))],
  ['screenshot-4', 1080, 1920, 'rgb24', shot('Never reads your screen', phone('access'))],
  ['screenshot-5', 1080, 1920, 'rgb24', shot('On and off from Quick Settings', phone('ready'))],
];

const TYPES = { '.css': 'text/css', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' };
const browser = await chromium.launch({ channel: 'chrome' });
const temp = mkdtempSync(join(tmpdir(), 'kinn-store-'));
for (const [name, width, height, format, page] of images) {
  // Screenshots at twice the size: 2160 x 3840, Play's largest side.
  const scale = width == 1080 ? 2 : 1;
  const tab = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: scale, reducedMotion: 'reduce' });
  await tab.route('http://store.local/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (path == '/') return route.fulfill({ contentType: 'text/html', body: page });
    route.fulfill({ contentType: TYPES[extname(path)] ?? 'application/octet-stream', body: readFileSync(join(root, path)) });
  });
  await tab.goto('http://store.local/');
  await tab.evaluate(() => document.fonts.ready);
  const raw = join(temp, name + '.png'), out = join(store, name + '.png');
  await tab.screenshot({ path: raw });
  await tab.close();
  // Play: the icon is a 32-bit PNG, the feature graphic a 24-bit PNG without alpha; screenshots any PNG.
  execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', raw, '-pix_fmt', format, out]);

  // Play's limits: sizes as asked, sides 320 to 3840 px, the icon up to 1024 KB, screenshots up to 8 MB.
  const [w, h, pix] = execFileSync('ffprobe', ['-v', 'error', '-show_entries', 'stream=width,height,pix_fmt', '-of', 'csv=p=0', out]).toString().trim().split(',');
  const size = statSync(out).size, limit = name == 'icon-512' ? 1024 * 1024 : 8 * 1024 * 1024;
  if (+w != width * scale || +h != height * scale || pix != format || Math.max(w, h) > 3840 || Math.min(w, h) < 320 || size > limit)
    throw new Error(name + ': ' + w + 'x' + h + ' ' + pix + ' ' + size + ' bytes is outside Play\'s limits');
  console.log(name, w + 'x' + h, pix, Math.round(size / 1024) + ' KB');
}
await browser.close();
rmSync(temp, { recursive: true });
