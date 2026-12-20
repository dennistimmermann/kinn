// node tools/site-check.mjs [out-dir]: serves docs/ under /kinn/ (its GitHub Pages path) on
// localhost and checks every page at 1440 and 390 px wide in headless Chrome. Full-page
// screenshots go to out-dir (default: $TMPDIR/kinn-site). Exits 1 on any failure.
// Needs the global @playwright/cli (its playwright-core) and Chrome, like the hero renders.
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

// ---------------------------------------------------------------- strings.xml
// Kinn's own strings, unescaped the way Android does, with %1$s read as the app's name.
const strings = Object.fromEntries([...readFileSync(join(root, 'app/src/main/res/values/strings.xml'), 'utf8')
  .matchAll(/<string name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)]
  .map(([, name, value]) => [name, value.replace(/^"|"$/g, '').replace(/\\(['"])/g, '$1').replace(/\\n/g, ' ')
    .replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/%1\$s/g, 'Kinn')]));
const same = s => s.replace(/[‘’]/g, "'").replace(/[“”]/g, '"').replace(/\s+/g, ' ').trim();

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
        data: [...document.querySelectorAll('[data-string]')].map(e => [e.dataset.string, e.textContent]),
        links: [...document.querySelectorAll('[href],[src]')].map(e => e.href || e.src).filter(Boolean),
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

    for (const [key, text] of facts.data) {
      if (!(key in strings)) fail(name, `data-string="${key}" isn't in strings.xml`);
      else if (same(text) !== same(strings[key])) fail(name, `data-string="${key}": "${same(text)}" vs strings.xml "${same(strings[key])}"`);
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

// ---------------------------------------------------------------- the hero under reduced motion
// The still frame: Kinn and Android's bar shown, nothing tapped, no pause button.
if (pages.includes('index.html')) {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' });
  await page.goto(base + 'index.html', { waitUntil: 'networkidle' });
  const hero = await page.evaluate(() => {
    const s = document.querySelector('.stage');
    return s && { built: !!s.querySelector('.kinn'), kinn: s.querySelector('.kinn')?.style.transform,
      android: s.querySelector('.android')?.style.opacity, pause: document.querySelector('.stage + .pause')?.hidden };
  });
  if (hero && !hero.built) fail('index.html', 'hero not built');
  else if (hero && (hero.kinn !== 'translateY(0px)' || hero.android !== '1' || hero.pause !== true))
    fail('index.html', `reduced motion isn't the still: ${JSON.stringify(hero)}`);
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
