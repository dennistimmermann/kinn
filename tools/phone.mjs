// Draws the hero's isometric phone (true isometric: axes 30 degrees off horizontal) and prints the SVG.
// Units are the Pixel 11 Pro's own pixels: screen 1280 x 2856, Android's bar 122 tall, 3 px per dp.
// Texts and icons are read from the app, so the screen shows Kinn's real Settings: node phone.mjs [repo] [split] [flip]
// split (0 to 1, optional): Kinn only left of that point across the bar, Android's own bar right of it, like a wipe.
// flip: seen from the other side, the chin at the bottom left and the top end at the top right (the store's panorama).
import { readFileSync } from 'node:fs';
const res = (process.argv[2] || new URL('..', import.meta.url).pathname)+'/app/src/main/res/';
const split = +process.argv[3], flip = process.argv[4] == 'flip';
if(process.argv[3] && !(split > 0 && split < 1)) throw new Error('split is between 0 and 1: '+process.argv[3]);
const strings = readFileSync(res+'values/strings.xml','utf8');
const t = name => strings.match(new RegExp('name="'+name+'"[^>]*>([^<]*)<'))[1].replace('%1$s','Kinn');
const paths = name => [...readFileSync(res+'drawable/'+name+'.xml','utf8').matchAll(/pathData="([^"]*)"/g)].map(m => m[1]);

const c = Math.cos(Math.PI/6), s = .5, f = n => +n.toFixed(1);
const SW = 1280, SL = 2856, BAR = 122, DP = 3;
const RS = 137, RK = RS/2;            // the display's corner radius, and Kinn's (half of it)
const BEZEL = 64, RIM = 14, T = 166;  // glass border, frame seen from above, thickness (8.5 mm)
const SHADOW = 100;
const STATUS = RS, TOP = STATUS+64*DP;    // status bar, its row centred on the corners' middle; the collapsed app bar below it
const END = SL-BAR+26;                // the list is scrolled so the Long press row ends just inside Android's bar

const E = BEZEL+RIM, uL = -E, uR = SW+E, vT = -E, B = SL+E, R = RS+E;
// The outline as projected: flipped, the phone turns a quarter in its plane (rotate(90): u,v to -v,u), a real view from
// the other side, so the walls, shadow and box follow the turned outline while the screen stays readable.
const [oL,oR,oT,oB] = flip ? [-B,-vT,uL,uR] : [uL,uR,vT,B];
const P = (u,v,z=0) => [f(c*(u+v)), f(s*(v-u)-z)];
const plane = 'matrix('+[c,-s,c,s,0,0].map(n=>+n.toFixed(5))+')';
const slab = (inset,cls) => '<rect class="'+cls+'" x="'+(uL+inset)+'" y="'+(vT+inset)+'" width="'+(uR-uL-2*inset)+'" height="'+(B-vT-2*inset)+'" rx="'+(R-inset)+'"/>';

// The two walls that face the viewer, split where the near corner turns from one to the other.
const arc = (cu,cv,a0,a1,n=16) => Array.from({length:n+1},(_,i)=>{ const a=(a0+(a1-a0)*i/n)*Math.PI/180; return [cu+R*Math.cos(a),cv+R*Math.sin(a)] });
const wall = pts => 'M'+[...pts.map(p=>P(p[0],p[1])),...pts.slice().reverse().map(p=>P(p[0],p[1],-T))].map(p=>p.join(' ')).join('L')+'Z';
const side = wall([...arc(oL+R,oT+R,225,180),...arc(oL+R,oB-R,180,135)]);
const end = wall([...arc(oL+R,oB-R,135,90),...arc(oR-R,oB-R,90,45)]);

// Material icons are drawn in a 960 box with y from -960 to 0.
const icon = (name,x,y,size,cls) => '<path'+(cls?' class="'+cls+'"':'')+' transform="translate('+x+' '+(y+size)+') scale('+f(size/960*1e4)/1e4+')" d="'+paths('ic_'+name)[0]+'"/>';
const round = (x,y,w,h,[a,b]) => 'M'+(x+a)+' '+y+'h'+(w-2*a)+'a'+a+' '+a+' 0 0 1 '+a+' '+a+'v'+(h-a-b)+'a'+b+' '+b+' 0 0 1 '+(-b)+' '+b+'h'+(-(w-2*b))+'a'+b+' '+b+' 0 0 1 '+(-b)+' '+(-b)+'v'+(-(h-a-b))+'a'+a+' '+a+' 0 0 1 '+a+' '+(-a)+'Z';
// Material's switch, 52 x 32 dp, with Android's check or cross in its knob.
const toggle = (x,cy,on,cls) => '<g class="'+cls+'"><rect class="'+(on?'':'track')+'" x="'+(on?x:x+3)+'" y="'+(on?cy-48:cy-45)+'" width="'+(on?156:150)+'" height="'+(on?96:90)+'" rx="'+(on?48:45)+'"/>'+
  '<circle class="'+(on?'white':'dim')+'" cx="'+(on?x+108:x+48)+'" cy="'+cy+'" r="36"/>'+icon(on?'check':'close',(on?x+108:x+48)-24,cy-24,48,on?'':'page')+'</g>';

// Kinn's pages, as groups of rows: the real sections, texts and icons. A row is icon (or radio), title, summary, switch
// (or 'out': open_in_new, a row that leaves Kinn).
// The main screen at its defaults (Settings.kt).
const sections = [
  [t('appearance'),[['rounded_corner',t('radius'),t('radius_half')],['palette',t('colours'),t('standard')],['brightness',t('icon_brightness'),'80%']]],
  [t('behaviour'),[['visibility_off',t('hide_kinn'),t('short_home')],['battery_saver',t('saver_off'),null,false],['alt_route',t('taps'),t('handled_android')],['animation',t('shift'),t('off')],['mobile',t('navigation_mode'),t('button_navigation'),'out']]],
  [t('gestures'),[['touch_long',t('long_press'),t('off')],['swipe',t('swipe'),t('off')]]],
  [t('extras'),[['dock_to_bottom',t('dock'),t('off')]]],
  [t('permissions'),[['shield',t('accessibility'),t('on')],['bolt',t('smooth'),t('on')],['dock_to_bottom',t('recent_apps'),t('on')]]],
  [t('about'),[['coffee',t('coffee'),t('coffee_summary')],['info',t('about_app'),t('version_summary').replace('Kinn','1.0.4')]]],
];
const GAP = 2*DP, PAD = 16*DP, OUT = 20*DP, IN = 4*DP, TEXT = 2*PAD+56*DP, LINE = 20*DP;
// shortcut: wraps by character count (about 34 of Jost at 16 dp fit a row), not by measured width.
const wrap = (s,n=34) => s.split(' ').reduce((l,w) => (l.at(-1)+' '+w).length>n ? [...l,w] : [...l.slice(0,-1),(l.at(-1)+' '+w).trim()],['']);
const lines = (list,x,y,size,cls) => list.map((l,i) => '<text'+(cls?' class="'+cls+'"':'')+' x="'+x+'" y="'+(y+i*LINE)+'" font-size="'+size+'">'+l+'</text>').join('');

// Groups of rows from y down, as Settings' sections; returns the drawing and the y below them.
function group(list,y,x=PAD,w=SW-2*PAD) {
  let rows = '', chips = '', marks = '', text = '';
  for(const [title,items] of list) {
    if(title) { text += '<text class="head" x="'+(x+PAD)+'" y="'+(y+31*DP)+'" font-size="'+14*DP+'">'+title+'</text>'; y += 40*DP+GAP; }
    items.forEach(([name,label,summary,on],i) => {
      const words = wrap(label), h = (summary?72:56)*DP+(words.length-1)*LINE, mid = y+h/2, cx = x+PAD+20*DP;
      rows += round(x,y,w,h,[i?IN:OUT,i==items.length-1?OUT:IN]);
      chips += round(x+PAD,mid-20*DP,40*DP,40*DP,[13*DP,13*DP]);
      marks += icon(name,cx-11*DP,mid-11*DP,22*DP);
      text += lines(words,x+TEXT-PAD,summary?y+32*DP:mid+6*DP-(words.length-1)*LINE/2,16*DP);
      if(summary) text += lines([summary],x+TEXT-PAD,y+53*DP+(words.length-1)*LINE,14*DP,'dim');
      if(typeof on=='boolean') marks += toggle(x+w-PAD-52*DP,mid,on,'');
      if(on=='out') marks += icon('open_in_new',x+w-PAD-20*DP,mid-10*DP,20*DP,'dim');
      y += h+GAP;
    });
    y += 12*DP-GAP;
  }
  return { svg: '<path class="row" d="'+rows+'"/><path class="chip" d="'+chips+'"/>'+marks+text, y };
}

// The status bar and the camera; below them the collapsed app bar with Settings' logo and wordmark.
const [disc,rays,base] = paths('mark'), LOGO = 40*DP, mid = STATUS+32*DP;
const status =
  '<text class="clock" x="88" y="'+(STATUS/2+15)+'" font-size="42">10:04</text>'+
  '<path transform="translate(0 '+(STATUS/2-76)+')" d="M1034 96l-28-28a40 40 0 0 1 56 0ZM1082 96h40v-40ZM1140 57h54a9 9 0 0 1 9 9v20a9 9 0 0 1-9 9h-54a9 9 0 0 1-9-9v-20a9 9 0 0 1 9-9Z"/>'+
  '<circle cx="'+SW/2+'" cy="'+STATUS/2+'" r="34"/>';
const lockup =
  '<g transform="translate('+24*DP+' '+(mid-LOGO/2)+') scale('+f(LOGO/108*1e4)/1e4+')"><circle cx="54" cy="54" r="54"/><g class="coral"><path clip-path="url(#disc)" d="'+rays+'"/><path d="'+base+'"/></g></g>'+
  '<text class="wordmark" x="'+(24*DP+LOGO*1.29)+'" y="'+(mid+10*DP)+'" font-size="'+29*DP+'">Kinn</text>';
const bar = head => '<rect class="page" width="'+SW+'" height="'+TOP+'"/>'+head+status;

// Settings, scrolled so the Long press row ends just inside Android's bar and the Use Kinn card sits right below the app bar;
// with the Use Kinn switch both ways (style.css picks one).
function settings() {
  const card = 0, use = card+40*DP, top = 80*DP+12*DP;
  const anchor = group([...sections.slice(0,2),[sections[2][0],sections[2][1].slice(0,1)]],top).y-12*DP, list = group(sections,top).svg+
    '<rect class="card" x="'+PAD+'" y="'+card+'" width="'+(SW-2*PAD)+'" height="'+80*DP+'" rx="'+28*DP+'"/>'+
    '<text class="use-kinn" x="'+(PAD+20*DP)+'" y="'+(use+8*DP)+'" font-size="'+22*DP+'">'+t('use')+'</text>'+
    toggle(SW-PAD-20*DP-52*DP,use,true,'on')+toggle(SW-PAD-20*DP-52*DP,use,false,'off');
  return '<g transform="translate(0 '+(END-anchor)+')">'+list+'</g>\n      '+bar(lockup);
}

const key = (id,x) => '<use href="#'+id+'" x="'+(x*SW-10*DP)+'" y="'+(SL-BAR/2-10*DP)+'" width="'+20*DP+'" height="'+20*DP+'"/>';
const nav = n => '<symbol id="'+n+'" viewBox="0 0 20 20"><path d="'+paths('nav_'+(n=='recents'?'recent':n))[0]+'"/></symbol>';
// Kinn's layer: the bar and its two round corners above. The bar slides inside the glass, black over the black
// bezel and a little wider than the screen, so no seam of the app shows at the screen's edge. Each corner is drawn
// with the screen's radius around its foot (0 0), placed by style.css from --at and scaled down to Kinn's there (as pin() in Bar.kt does);
// the corners reach 4 px into the bar so no hairline shows where they meet it.
const OVER = 20, corner = (x,d) => '<path class="kinn corner" style="--at:'+x+'px,'+(SL-BAR)+'px" d="M'+d*OVER+' '+(-RS)+'H0'+
  'a'+RS+' '+RS+' 0 0 '+(d<0?0:1)+' '+(-d*RS)+' '+RS+'v4H'+d*OVER+'Z"/>';
const kinn = '<path class="kinn" d="M'+(-OVER)+' '+(SL-BAR)+'H'+(SW+OVER)+'V'+(SL+OVER)+'H'+(-OVER)+'Z"/>'+corner(0,-1)+corner(SW,1);

// The walls' own planes (length along the edge, depth down) for the port, the slots and the antenna seams.
// Flipped, the chin's end faces left (the side wall) and a long edge right (the end wall).
const endPlane = 'matrix('+[c,-s,0,1,f(c*oB),f(s*oB)]+')', sidePlane = 'matrix('+[c,s,0,1,f(c*oL),f(-s*oL)]+')';
const [chinPlane,edgePlane] = flip ? [sidePlane,endPlane] : [endPlane,sidePlane];
const seams = (a,b,d) => 'M'+(a+R+d)+' 0v'+T+'M'+(b-R-d)+' 0v'+T;
const pill = (cx,w,h) => '<rect x="'+(cx-w/2)+'" y="'+(T/2-h/2)+'" width="'+w+'" height="'+h+'" rx="'+h/2+'"/>';

const BIG = 2.5;   // the streamers, larger than the app's so they read at page size
// The app's two party poppers (Poppers.kt): the same 40 streamers from Kotlin's Random(7), in the phone's pixels.
// They fly upright in the page, like a real popper held over the phone lying flat: up is up, and inward is along the
// bar's edge. style.css moves them from --burst (0 to 1) with the app's curve.
function kotlinRandom(seed) {   // Kotlin's XorWowRandom, so the streamers are the app's own
  let x = seed, y = seed>>31, z = 0, w = 0, v = ~seed, add = (seed<<10)^(y>>>4);
  const next = () => { let t = x^(x>>>2); x = y; y = z; z = w; w = v; t = t^(t<<1)^v^(v<<4); v = t; add = add+362437|0; return t+add|0 };
  for(let i = 0; i < 64; i++) next();
  return () => (next()>>>8)/(1<<24);
}
const rnd = kotlinRandom(7), between = (a,b) => a+(b-a)*rnd(), EDGE = 14*DP;
const colors = ['#F5532E','#415F91','#E8B400','#8E4A63','#FFFFFF'];
const bits = [[],[]];
for(let i = 0; i < 40; i++) {
  const left = i%2==0, x = 30*DP+between(0,1)*170*DP, y = 120*DP+between(0,1)*200*DP, spin = between(180,900), w = between(6,9)*DP*BIG, h = between(12,18)*DP*BIG;
  bits[left?0:1].push('<rect style="--x:'+f(left?x:-x)+';--y:'+f(y)+';--spin:'+f(spin)+'" x="'+f(-w/2)+'" y="'+f(-h/2)+'" width="'+f(w)+'" height="'+f(h)+'" rx="'+f(w/2)+'" fill="'+colors[i%5]+'"/>');
}
const popper = (u,list) => '<g transform="translate('+(flip ? P(BAR-SL,u) : P(u,SL-BAR)).join(' ')+')">'+list.join('')+'</g>';

// The box is the phone's own, so it centres; the shadow is counted below it but hangs out on the left (flipped: the right,
// as if lit from the mirrored side).
const K = R*(2-Math.SQRT2), x0 = c*(oL+oT+K), x1 = c*(oR+oB-K), y0 = s*(oT-oR+K), y1 = s*(oB-oL-K)+T+s*SHADOW;
const box = [Math.floor(x0)-2, Math.floor(y0)-2, Math.ceil(x1-x0)+4, Math.ceil(y1-y0)+4];

console.log(
'<svg class="iso" viewBox="'+box.join(' ')+'" aria-hidden="true">\n'+
'  <defs>\n'+
'    <clipPath id="screen"><rect width="'+SW+'" height="'+SL+'" rx="'+RS+'"/></clipPath>\n'+
'    <clipPath id="reveal">'+kinn+'</clipPath>\n'+
'    <clipPath id="glass">'+slab(RIM,'')+'</clipPath>\n'+
'    <clipPath id="disc"><path d="'+disc+'"/></clipPath>\n'+
'    '+nav('back')+nav('home')+nav('recents')+'\n'+
'  </defs>\n'+
'  <g transform="translate(0 '+T+') '+plane+'"><rect class="shadow" x="'+(flip ? oL : oL-SHADOW)+'" y="'+(flip ? oT+SHADOW : oT)+'" width="'+(oR-oL)+'" height="'+(oB-oT)+'" rx="'+R+'"/></g>\n'+
'  <path class="side" d="'+side+'"/><path class="end" d="'+end+'"/>\n'+
'  <g class="holes" transform="'+chinPlane+'">'+pill(SW/2,172,54)+pill(SW/2+330,230,22)+pill(SW/2-330,230,22)+'</g>\n'+
'  <g class="seam"><path transform="'+chinPlane+'" d="'+seams(uL,uR,40)+'"/><path transform="'+edgePlane+'" d="'+(flip ? seams(-B,-vT,260) : seams(vT,B,260))+'"/></g>\n'+
'  <g transform="'+plane+(flip ? ' rotate(90)' : '')+'">\n'+
'    '+slab(0,'rim')+slab(RIM,'front')+'\n'+
'    <g clip-path="url(#screen)">\n'+
'      <rect class="page" width="'+SW+'" height="'+SL+'"/>\n'+
'      '+settings()+'\n'+
'      <g class="native">'+key('back',.24)+key('home',.5)+key('recents',.76)+'</g>\n'+
'    </g>\n'+
(split ? '    <clipPath id="wipe"><rect x="'+uL+'" y="'+vT+'" width="'+(split*SW-uL)+'" height="'+(B-vT)+'"/></clipPath><g clip-path="url(#wipe)">\n' : '')+
'    <g clip-path="url(#glass)">'+kinn+'</g>\n'+
'    <g clip-path="url(#reveal)"><g class="white">'+key('back',.24)+key('home',.5)+key('recents',.76)+'</g></g>\n'+
(split ? '    </g><path class="wipe" d="M'+split*SW+' '+(SL-BAR-RS)+'V'+SL+'"/>\n' : '')+
'  </g>\n'+
'  <g class="pop">'+popper(EDGE,bits[0])+popper(SW-EDGE,bits[1])+'</g>\n'+
'</svg>');
