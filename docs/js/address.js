// Draws [data-c] lines (reversed, base64) on a canvas so the HTML never carries them as text.
for (const el of document.querySelectorAll('[data-c]')) {
  const lines = atob(el.dataset.c).split('').reverse().join('').split('\n');
  const canvas = document.createElement('canvas');
  canvas.style.display = 'block';
  el.prepend(canvas);

  const draw = () => {
    const s = getComputedStyle(el);
    const lh = parseFloat(s.lineHeight) || parseFloat(s.fontSize) * 1.2;
    const font = `${s.fontStyle} ${s.fontWeight} ${s.fontSize} ${s.fontFamily}`;
    const ctx = canvas.getContext('2d');
    ctx.font = font;
    const w = Math.ceil(Math.max(...lines.map(l => ctx.measureText(l).width)));
    const h = Math.ceil(lh * lines.length);
    const r = devicePixelRatio;

    canvas.width = w * r;
    canvas.height = h * r;
    canvas.style.width = `${w}px`;
    canvas.style.height = `${h}px`;

    ctx.scale(r, r);
    ctx.font = font;
    ctx.letterSpacing = s.letterSpacing;
    ctx.fillStyle = s.color;
    ctx.textBaseline = 'middle';
    lines.forEach((l, i) => ctx.fillText(l, 0, lh * (i + 0.5)));
  };

  document.fonts.ready.then(draw);
  matchMedia('(prefers-color-scheme: dark)').addEventListener('change', draw);
}
