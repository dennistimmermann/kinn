// node tools/make-store.mjs: renders Kinn's Google Play images into store/ (icon, feature graphic, two phone screenshots)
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

const phone = (...args) => execFileSync('node', [join(root, 'tools/phone.mjs'), root, ...args]).toString();
const mark = readFileSync(join(root, 'docs/assets/mark.svg'), 'utf8');

// What style.css leaves to the site's switch.
const css = `
html, body { margin: 0; padding: 0; overflow: hidden; }
.iso .off, .iso.out .on { display: none; } .iso.out .off { display: inline; }
.iso.out { --shown: 0; }
.cap { font: 700 104px/1 Jost, sans-serif; letter-spacing: -.028em; margin: 0; max-width: 9em; text-wrap: balance; }
.lockup { gap: 22px; } .lockup svg { width: 86px; height: 86px; } .name { font-size: 64px; }
.iso .wipe { stroke: var(--coral); stroke-width: 10; }
.pano { position: relative; width: 2160px; height: 1920px; overflow: hidden; } .pano > * { position: absolute; }
`;
const html = body => '<!doctype html><html lang="en-GB"><head><meta charset="utf-8"><link rel="stylesheet" href="/docs/assets/style.css"><style>' + css + '</style></head><body>' + body + '</body></html>';
const lockup = '<div class="lockup">' + mark + '<span class="name">Kinn</span></div>';

// The screenshots: one panorama of two 9:16 panels, cut apart after rendering so side by side they continue each other.
// One phone, flipped (the chin bottom left, the top end top right), split in half across them. Its diagonal leaves the top
// left of panel 1 and the bottom right of panel 2 free for the captions; the chin and its wipe stay inside panel 1, the Use
// Kinn switch inside panel 2. Positions in CSS px of the 2160 x 1920 page.
const PANO = { phone: 'left:200px;top:330px;width:1780px', caps: [[100,120],[1180,1480]], lockup: 'right:100px;top:120px' };
const pano = captions => html('<div class="pano"><div style="' + PANO.phone + '">' + phone(.63, 'flip') + '</div>' +
  captions.map((cap, i) => '<p class="cap" style="left:' + PANO.caps[i][0] + 'px;top:' + PANO.caps[i][1] + 'px">' + cap + '</p>').join('') +
  '<div style="' + PANO.lockup + '">' + lockup + '</div></div>');

// Captions: see store/listing.md.
const images = [
  ['icon-512', 512, 512, 'rgba', html('<svg viewBox="18 18 72 72" width="512" height="512" style="display:block;background:#000">' +
    readFileSync(join(root, 'docs/favicon.svg'), 'utf8').replace(/^<svg[^>]*>/, '').replace(/<rect[^>]*\/>/, '') )],
  ['feature-graphic', 1024, 500, 'rgb24', html('<div style="width:1024px;height:500px;position:relative;overflow:hidden">' +
    '<div style="position:absolute;left:80px;top:150px">' + lockup + '<p class="cap" style="font-size:54px;margin-top:36px;max-width:7em">Gives your phone a chin</p></div>' +
    '<div style="position:absolute;left:480px;top:70px;width:470px">' + phone() + '</div></div>')],
  ['screenshot', 2160, 1920, 'rgb24', pano(['Makes the navigation bar blend into the bezel', 'Sensible customisation options and defaults'])],
];

const TYPES = { '.css': 'text/css', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' };
const browser = await chromium.launch({ channel: 'chrome' });
const temp = mkdtempSync(join(tmpdir(), 'kinn-store-'));
for (const [name, width, height, format, page] of images) {
  // The panorama at twice the size, so each panel is 2160 x 3840, Play's largest side.
  const scale = name == 'screenshot' ? 2 : 1, panels = scale == 2 ? 2 : 1, part = width * scale / panels;
  const tab = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: scale, reducedMotion: 'reduce' });
  await tab.route('http://store.local/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (path == '/') return route.fulfill({ contentType: 'text/html', body: page });
    route.fulfill({ contentType: TYPES[extname(path)] ?? 'application/octet-stream', body: readFileSync(join(root, path)) });
  });
  await tab.goto('http://store.local/');
  await tab.evaluate(() => document.fonts.ready);
  const raw = join(temp, name + '.png');
  await tab.screenshot({ path: raw });
  await tab.close();
  for (let i = 0; i < panels; i++) {
    const out = join(store, name + (panels > 1 ? '-' + (i + 1) : '') + '.png');
    // Play: the icon is a 32-bit PNG, the feature graphic a 24-bit PNG without alpha; screenshots any PNG.
    execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', raw, '-vf', 'crop=' + part + ':ih:' + part * i + ':0', '-pix_fmt', format, out]);

    // Play's limits: sizes as asked, sides 320 to 3840 px, the icon up to 1024 KB, screenshots up to 8 MB.
    const [w, h, pix] = execFileSync('ffprobe', ['-v', 'error', '-show_entries', 'stream=width,height,pix_fmt', '-of', 'csv=p=0', out]).toString().trim().split(',');
    const size = statSync(out).size, limit = name == 'icon-512' ? 1024 * 1024 : 8 * 1024 * 1024;
    if (+w != part || +h != height * scale || pix != format || Math.max(w, h) > 3840 || Math.min(w, h) < 320 || size > limit)
      throw new Error(out + ': ' + w + 'x' + h + ' ' + pix + ' ' + size + ' bytes is outside Play\'s limits');
    console.log(out.slice(store.length + 1), w + 'x' + h, pix, Math.round(size / 1024) + ' KB');
  }
}
await browser.close();
rmSync(temp, { recursive: true });
