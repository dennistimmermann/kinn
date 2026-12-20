// The phone: a reader app on a Pixel-shaped screen, Android's 3-button bar and Kinn's bar
// over it. build() makes the DOM once; the function it returns applies one story.js state,
// writing only what changed. Sizes are a 360 px wide screen (the Pixel 11 Pro's 1280 px at
// 0.28125), so the bar is 34 px (Android's 122 px) and Kinn's corners 16.5 px (23 dp).

const BOOK = [
  "It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife.",
  "However little known the feelings or views of such a man may be on his first entering a neighbourhood, this truth is so well fixed in the minds of the surrounding families, that he is considered the rightful property of some one or other of their daughters.",
  "“My dear Mr. Bennet,” said his lady to him one day, “have you heard that Netherfield Park is let at last?”",
  "Mr. Bennet replied that he had not.",
  "“But it is,” returned she; “for Mrs. Long has just been here, and she told me all about it.”",
  "Mr. Bennet made no answer.",
  "“Do you not want to know who has taken it?” cried his wife impatiently.",
  "“You want to tell me, and I have no objection to hearing it.”",
  "This was invitation enough.",
  "“Why, my dear, you must know, Mrs. Long says that Netherfield is taken by a young man of large fortune from the north of England; that he came down on Monday in a chaise and four to see the place, and was so much delighted with it, that he agreed with Mr. Morris immediately.”",
  "“What is his name?”",
  "“Bingley.”",
  "“Is he married or single?”",
  "“Oh! Single, my dear, to be sure! A single man of large fortune; four or five thousand a year. What a fine thing for our girls!”",
  "“How so? How can it affect them?”",
  "“My dear Mr. Bennet,” replied his wife, “how can you be so tiresome! You must know that I am thinking of his marrying one of them.”"
];

const BAR = 34, RADIUS = 16.5;

// Android's own key shapes, white on Kinn, grey on Android's bar.
const KEYS = `<svg class="keys" viewBox="0 0 360 34" aria-hidden="true">
  <path d="M93.5 11 L82.5 17 L93.5 23 Z" stroke-linejoin="round"/>
  <circle cx="180" cy="17" r="5.4"/>
  <rect x="268.6" y="12.6" width="8.8" height="8.8" rx="1.6"/>
</svg>`;

// Hatching like the mark's: lines at 60 degrees that thicken towards the chin.
function hatch(w, h, gap = 7, thin = 0.7, thick = 3.4) {
  const run = h / Math.tan(Math.PI / 3);
  let d = '';
  for (let x = -run; x < w + gap; x += gap) {
    const top = x + run;
    d += `M${(top - thin / 2).toFixed(1)} 0H${(top + thin / 2).toFixed(1)}L${(x + thick / 2).toFixed(1)} ${h}H${(x - thick / 2).toFixed(1)}Z`;
  }
  return d;
}

export function build(root) {
  root.innerHTML = `<div class="phone-stage">
    <svg class="shade" viewBox="0 0 378 821" aria-hidden="true"><defs><clipPath id="phone-shape">
      <rect width="378" height="821" rx="44"/></clipPath></defs>
      <path clip-path="url(#phone-shape)" d="${hatch(378, 821)}"/></svg>
    <div class="phone">
      <div class="screen">
        <article class="page"><div class="title">Chapter 1</div>${BOOK.map(p => `<p>${p}</p>`).join('')}</article>
        <div class="chrome">
          <div class="status"><span>9:41</span><i class="sys"></i></div>
          <div class="appbar"><svg class="arrow" viewBox="0 0 24 24" aria-hidden="true"><path d="M19 12H5M11 6L5 12L11 18"/></svg><span>Pride and Prejudice</span><span class="aa">Aa</span></div>
        </div>
        <div class="android">${KEYS}</div>
        <div class="kinn"><div class="corners"></div><div class="bar">${KEYS}</div></div>
        <div class="tap"></div>
      </div>
    </div></div>`;

  const $ = s => root.querySelector(s);
  const els = { page: $('.page'), chrome: $('.chrome'), android: $('.android'), kinn: $('.kinn'), tap: $('.tap') };
  const last = new Map();
  const put = (el, name, value) => {
    value = typeof value === 'number' ? String(+value.toFixed(3)) : value;
    const key = el.className + name;
    if (last.get(key) === value) return;
    last.set(key, value);
    el.style.setProperty(name, value);
  };

  return ({ chrome, android, kinn, tap }) => {
    put(els.chrome, 'opacity', chrome);
    put(els.chrome, 'transform', `translateY(${(chrome - 1) * 24}px)`);
    put(els.android, 'opacity', android);
    put(els.android, 'transform', `translateY(${(1 - android) * BAR}px)`);
    put(els.kinn, 'transform', `translateY(${(1 - kinn) * (BAR + RADIUS)}px)`);
    // The app's space ends at the top of Android's bar; fullscreen, at the screen's edge.
    put(els.page, 'clip-path', `inset(0 0 ${android * BAR}px 0)`);
    put(els.tap, 'opacity', tap ? 1 - tap.p : 0);
    if (tap) {
      put(els.tap, 'left', `${tap.x * 100}%`);
      put(els.tap, 'top', `${tap.y * 100}%`);
      put(els.tap, 'transform', `translate(-50%, -50%) scale(${0.6 + 0.5 * tap.p})`);
    }
  };
}
