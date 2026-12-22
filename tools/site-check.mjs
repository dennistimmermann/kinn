// node tools/site-check.mjs [out-dir]: serves docs/ under /kinn/ (its GitHub Pages path) on
// localhost and checks every page at 1440 and 390 px wide in headless Chrome. Full-page
// screenshots go to out-dir (default: $TMPDIR/kinn-site). Exits 1 on any failure.
// Needs the global @playwright/cli (its playwright-core) and Chrome.
import { createServer } from 'node:http';
import { execSync } from 'node:child_process';
import { createRequire } from 'node:module';
import { mkdirSync, readFileSync, readdirSync, existsSync, statSync } from 'node:fs';
import { extname, join, normalize } from 'node:path';
import { tmpdir } from 'node:os';

const root = new URL('..', import.meta.url).pathname;
const docs = join(root, 'docs');
const out = process.argv[2] ?? join(tmpdir(), 'kinn-site');
const PREFIX = '/kinn/';
const WIDTHS = [1440, 390];
mkdirSync(out, { recursive: true });

const require = createRequire(import.meta.url);
const { chromium } = require(execSync('npm root -g').toString().trim() + '/@playwright/cli/node_modules/playwright-core');

// ---------------------------------------------------------------- server
const TYPES = { '.html': 'text/html; charset=utf-8', '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.jpg': 'image/jpeg', '.webp': 'image/webp', '.woff2': 'font/woff2', '.mp4': 'video/mp4', '.txt': 'text/plain' };

const server = createServer((req, res) => {
  const path = decodeURIComponent(new URL(req.url, 'http://x').pathname);
  let file = path.startsWith(PREFIX) ? normalize(join(docs, path.slice(PREFIX.length))) : null;
  if (file && existsSync(file) && statSync(file).isDirectory()) file = join(file, 'index.html');
  const found = file?.startsWith(docs) && existsSync(file);
  const body = found ? readFileSync(file) : existsSync(join(docs, '404.html')) ? readFileSync(join(docs, '404.html')) : 'not found';
  res.writeHead(found ? 200 : 404, { 'content-type': TYPES[found ? extname(file) : '.html'] ?? 'application/octet-stream' });
  res.end(body);
});
await new Promise(r => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}${PREFIX}`;

// ---------------------------------------------------------------- pages
const failures = [];
const fail = (page, what) => failures.push(`${page}: ${what}`);
const external = new Set();
const pages = readdirSync(docs).filter(f => f.endsWith('.html')).sort();
if (!pages.includes('index.html')) fail('docs', 'no index.html');
const browser = await chromium.launch({ channel: 'chrome' });
const status = new Map();

for (const name of pages) {
  for (const width of WIDTHS) {
    const page = await browser.newPage({ viewport: { width, height: 900 } });
    const tag = `${name} @${width}`;

    await page.route('**/*', route => {
      const url = new URL(route.request().url());
      if (url.hostname === '127.0.0.1' || url.hostname === 'localhost') return route.continue();
      fail(tag, `request to ${url.origin}`);
      return route.abort();
    });
    page.on('console', m => m.type() === 'error' && fail(tag, `console error: ${m.text()}`));
    page.on('pageerror', e => fail(tag, `page error: ${e.message}`));
    page.on('response', r => r.status() >= 400 && new URL(r.url()).pathname !== PREFIX + name && fail(tag, `${r.status()} ${r.url()}`));

    await page.goto(base + name, { waitUntil: 'networkidle' });
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: join(out, `${name.replace('.html', '')}-${width}.png`), fullPage: true });

    const facts = await page.evaluate(() => {
      const visible = el => !!el.offsetParent || getComputedStyle(el).position === 'fixed';
      return {
        scroll: document.documentElement.scrollWidth - innerWidth,
        lang: document.documentElement.lang,
        h1: document.querySelectorAll('h1').length,
        levels: [...document.querySelectorAll('h1,h2,h3,h4,h5,h6')].map(h => +h.tagName[1]),
        noAlt: [...document.images].filter(i => !i.hasAttribute('alt')).map(i => i.src),
        unnamed: [...document.querySelectorAll('button')].filter(b => visible(b) && !(b.getAttribute('aria-label') || b.textContent.trim())).length,
        headings: [...document.querySelectorAll('h2,h3')].map(h => h.textContent.trim()),
        text: document.body.innerText,
        links: [...document.querySelectorAll(':is([href],[src]):not(use)')].map(e => e.href || e.src).filter(Boolean),
      };
    });

    if (width === 390 && facts.scroll > 0) fail(tag, `scrolls sideways by ${facts.scroll}px`);
    if (width !== WIDTHS[0]) { await page.close(); continue; }   // the rest doesn't depend on width

    if (!facts.lang) fail(name, 'no lang');
    if (facts.h1 !== 1) fail(name, `${facts.h1} h1`);
    facts.levels.forEach((l, i) => i && l > facts.levels[i - 1] + 1 && fail(name, `heading skips from h${facts.levels[i - 1]} to h${l}`));
    facts.noAlt.forEach(src => fail(name, `img without alt: ${src}`));
    if (facts.unnamed) fail(name, `${facts.unnamed} button(s) without a name`);

    // Copy lint: only the tells that are never literal. Everything else is for reading.
    if (facts.text.includes('—')) fail(name, 'em dash in the copy');
    for (const m of facts.text.match(/[^.\n]*\b(not just|it[’']s not\b[^.\n]*\bit[’']s)\b[^.\n]*/gi) ?? []) fail(name, `"${m.trim()}"`);
    for (const h of facts.headings) {
      const words = h.split(/\s+/).slice(1).filter(w => /^[\p{L}’']{4,}/u.test(w));
      if (words.length >= 2 && words.every(w => /^\p{Lu}/u.test(w))) fail(name, `Title Case heading: "${h}"`);
    }

    for (const link of facts.links) {
      const url = new URL(link);
      if (!url.protocol.startsWith('http')) continue;
      if (url.host !== new URL(base).host) { external.add(url.origin + url.pathname); continue; }
      url.hash = '';
      if (!status.has(url.href)) status.set(url.href, (await fetch(url)).status);
      if (status.get(url.href) !== 200) fail(name, `${status.get(url.href)} ${url.pathname}`);
    }
    await page.close();
  }
}

// ---------------------------------------------------------------- the phone's switches
// CSS only (:has() on radios), checked under reduced motion, where every change is instant.
if (pages.includes('index.html')) {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' });
  await page.goto(base + 'index.html', { waitUntil: 'networkidle' });

  // Kinn's bar: in place (not moved) or slid down out of the screen.
  const shown = () => page.evaluate(() => new DOMMatrix(getComputedStyle(document.querySelector('.kinn')).transform).f === 0);
  const pick = id => page.locator(`label:has(#${id})`).click();
  const expect = async (what, want) => { const got = await shown(); if (got !== want) fail('index.html', `${what}: Kinn shown ${got}, expected ${want}`); };

  await expect('on load', true);
  await pick('kinn');
  await expect('Kinn off', false);
  await pick('kinn');
  await expect('back on', true);

  // Navigation mode and the Dock: the Dock raises the 3-button bar by --rise; gesture navigation swaps the drawing and hides the Dock.
  const look = () => page.evaluate(() => ({
    lift: -new DOMMatrix(getComputedStyle(document.querySelector('.buttons .kinn')).transform).f,
    rise: parseFloat(getComputedStyle(document.querySelector('.iso')).getPropertyValue('--rise')),
    gestures: getComputedStyle(document.querySelector('.iso .gestures')).display !== 'none',
    dock: getComputedStyle(document.querySelector('.dock')).visibility === 'visible',
  }));
  const want = async (what, wanted) => { const got = await look(); for (const k in wanted) if ((k == 'lift' ? got.lift == got.rise : got[k]) !== wanted[k]) fail('index.html', `${what}: ${k} ${JSON.stringify(got)}`); };
  await want('3-button', { gestures: false, dock: true });
  await pick('dock');
  await want('Dock open', { lift: true });
  await pick('gestures');
  await want('gesture navigation', { gestures: true, dock: false });
  await pick('buttons');
  await want('back to 3-button', { gestures: false, dock: true, lift: true });
  await pick('dock');
  await want('Dock closed', { lift: false });

  // The pills read on or off, keep their width when they do, and are named Kinn and Dock for screen readers.
  const pills = () => page.evaluate(() => ['.use', '.controls .dock'].map(s => {
    const el = document.querySelector(s);
    return { text: el.innerText.trim(), width: el.getBoundingClientRect().width };
  }));
  const before = await pills();
  if (before.map(p => p.text).join() !== 'Kinn on,Dock off') fail('index.html', `pills read ${before.map(p => p.text)}`);
  await pick('kinn');
  await pick('kinn');
  await pick('dock');
  const after = await pills();
  if (after.map(p => p.text).join() !== 'Kinn on,Dock on') fail('index.html', `pills read ${after.map(p => p.text)}`);
  if (after.some((p, i) => p.width !== before[i].width)) fail('index.html', 'a pill changes width');
  await pick('kinn');
  if (await page.locator('.use').innerText() !== 'Kinn off') fail('index.html', 'Kinn pill does not read Kinn off');
  await pick('kinn');
  await pick('dock');
  for (const name of ['Kinn', 'Dock']) if (await page.getByRole('switch', { name, exact: true }).count() !== 1) fail('index.html', `no switch named ${name}`);

  // The row: navigation mode left, Kinn and the Dock right; on a phone navigation mode above them, both centred.
  for (const width of [1440, 800, 390]) {
    await page.setViewportSize({ width, height: 900 });
    const [kinn, nav, dock, row] = await page.evaluate(() => ['.use', '.nav', '.controls .dock', '.controls']
      .map(s => document.querySelector(s).getBoundingClientRect().toJSON()));
    const mid = r => r.x + r.width / 2;
    const ok = width > 400
      ? nav.left === row.left && nav.right < kinn.left && kinn.right < dock.left && dock.right === row.right && kinn.top === nav.top
      : kinn.top === dock.top && kinn.top >= nav.bottom && Math.abs(mid(nav) - mid(row)) < 2 && Math.abs((kinn.left + dock.right) / 2 - mid(row)) < 2;
    if (!ok) fail('index.html', `switches out of place @${width}`);
  }
  await page.close();
}

await browser.close();
server.close();

console.log(`${pages.length} pages, screenshots in ${out}`);
console.log(`external links, not fetched:\n  ${[...external].sort().join('\n  ')}`);
if (failures.length) {
  console.log(`\n${failures.length} failure(s):\n  ${[...new Set(failures)].join('\n  ')}`);
  process.exit(1);
}
console.log('site ok');
