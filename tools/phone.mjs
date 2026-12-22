// Draws the hero's isometric phone (true isometric: axes 30 degrees off horizontal) and prints the SVG.
// Units are the Pixel 11 Pro's own pixels: screen 1280 x 2856, Android's bar 122 tall, 3 px per dp.
// Texts and icons are read from the app, so the screen shows Kinn's real Settings: node phone.mjs [repo] [split] [flip] [dock|gesture|radius]
// split (0 to 1, optional): Kinn only left of that point across the bar, Android's own bar right of it, like a wipe.
// flip: seen from the other side, the chin at the bottom left and the top end at the top right (the store's panoramas).
// Without dock, gesture or radius it draws both navigation modes and the Dock for the site's switches: style.css shows
// .buttons or .gestures and slides the Dock in from --dock (0 to 1).
// dock: the Dock open below the risen keys, the screen on the Long press page. gesture: gesture navigation only, Kinn's bar at
// its thinner inset with its own handle, and Settings without the rows that need 3 buttons. radius: Settings scrolled to the
// Corner radius row instead. Both are the store's cut chins: the phone sliced off across its length (flipped only).
import { readFileSync } from 'node:fs';
const app = (process.argv[2] || new URL('..', import.meta.url).pathname)+'/app/', res = app+'src/main/res/';
const split = +process.argv[3], [flip,dock,gesture,radius] = ['flip','dock','gesture','radius'].map(o => process.argv.slice(4).includes(o));
if(process.argv[3] && !(split > 0 && split < 1)) throw new Error('split is between 0 and 1: '+process.argv[3]);
const strings = readFileSync(res+'values/strings.xml','utf8');
const t = name => strings.match(new RegExp('name="'+name+'"[^>]*>([^<]*)<'))[1].replace('%1$s','Kinn');
const version = readFileSync(app+'build.gradle.kts','utf8').match(/versionName = "([^"]+)"/)[1];
const paths = name => [...readFileSync(res+'drawable/'+name+'.xml','utf8').matchAll(/pathData="([^"]*)"/g)].map(m => m[1]);

const c = Math.cos(Math.PI/6), s = .5, f = n => +n.toFixed(1);
const SW = 1280, SL = 2856, BAR = 122, DP = 3;
const RS = 137, RK = RS/2;            // the display's corner radius, and Kinn's (half of it)
const BEZEL = 64, RIM = 14, T = 166;  // glass border, frame seen from above, thickness (8.5 mm)
const SHADOW = 100;
// Gesture navigation's inset (24 dp) and Kinn's handle (Handle in Keys.kt, 108 x 4 dp) as measured on the Pixel 11 Pro, whose
// real density (2.54) is below the drawing's 3 px per dp.
const inset = g => g ? 61 : BAR, HANDLE = [274,10];
const LIFT = (76+8)*DP;                // the open Dock's row (Dock.size + Dock.pad), which Kinn's sheet rises by (style.css: --rise)
const modes = gesture ? [true] : radius || dock ? [false] : [false,true];
const STATUS = RS, TOP = STATUS+64*DP;    // status bar, its row centred on the corners' middle; the collapsed app bar below it
const ROOM = 64*DP;
// The store's cut chins scroll Navigation mode (gesture) or Corner radius (radius) to end ROOM above the bar, so they show
// clear of it (Dennis, 2026-12-22).
const cut = radius || gesture, END = SL-inset(gesture)-ROOM;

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
const glyph = (d,x,y,size,cls) => '<path'+(cls?' class="'+cls+'"':'')+' transform="translate('+x+' '+(y+size)+') scale('+f(size/960*1e4)/1e4+')" d="'+d+'"/>';
const icon = (name,x,y,size,cls) => glyph(paths('ic_'+name)[0],x,y,size,cls);
// Back, Home and Recents (#back, #home, #recents in the defs), size across, centred on x, y.
const key = (id,x,y,size=20*DP) => '<use href="#'+id+'" x="'+(x-size/2)+'" y="'+(y-size/2)+'" width="'+size+'" height="'+size+'"/>';
const round = (x,y,w,h,[a,b]) => 'M'+(x+a)+' '+y+'h'+(w-2*a)+'a'+a+' '+a+' 0 0 1 '+a+' '+a+'v'+(h-a-b)+'a'+b+' '+b+' 0 0 1 '+(-b)+' '+b+'h'+(-(w-2*b))+'a'+b+' '+b+' 0 0 1 '+(-b)+' '+(-b)+'v'+(-(h-a-b))+'a'+a+' '+a+' 0 0 1 '+a+' '+(-a)+'Z';
// Material's switch, 52 x 32 dp, with Android's check or cross in its knob.
const toggle = (x,cy,on,cls) => '<g class="'+cls+'"><rect class="'+(on?'':'track')+'" x="'+(on?x:x+3)+'" y="'+(on?cy-48:cy-45)+'" width="'+(on?156:150)+'" height="'+(on?96:90)+'" rx="'+(on?48:45)+'"/>'+
  '<circle class="'+(on?'white':'dim')+'" cx="'+(on?x+108:x+48)+'" cy="'+cy+'" r="36"/>'+icon(on?'check':'close',(on?x+108:x+48)-24,cy-24,48,on?'':'page')+'</g>';

// Kinn's pages, as groups of rows: the real sections, texts and icons. A row is icon (or radio), title, summary, switch
// (or 'out': open_in_new, a row that leaves Kinn).
// The main screen at its defaults (Settings.kt); in gesture navigation without Tap handling, Gestures, Extras and Recent apps.
const sections = g => { const three = rows => g ? [] : rows; return [
  [t('appearance'),[['rounded_corner',t('radius'),t('radius_half')],['palette',t('colours'),t('standard')],['brightness',t('icon_brightness'),'80%']]],
  [t('behaviour'),[['visibility_off',t('hide_kinn'),t('short_home')],['battery_saver',t('saver_off'),null,false],...three([['alt_route',t('taps'),t('handled_android')]]),['animation',t('shift'),t('off')],['mobile',t('navigation_mode'),t(g ? 'gesture_navigation' : 'button_navigation'),'out']]],
  ...three([[t('gestures'),[['touch_long',t('long_press'),t('off')],['swipe',t('swipe'),t('off')]]],[t('extras'),[['dock_to_bottom',t('dock'),t('off')]]]]),
  [t('permissions'),[['shield',t('accessibility'),t('on')],['bolt',t('smooth'),t('on')],...three([['dock_to_bottom',t('recent_apps'),t('on')]])]],
  [t('about'),[['coffee',t('coffee'),t('coffee_summary')],['info',t('about_app'),t('version_summary').replace('Kinn',version)]]],
].slice(0, cut && g ? 2 : undefined) };   // gesture's cut chin ends the list at Navigation mode, so the gap above the bar stays clear
const GAP = 2*DP, PAD = 16*DP, OUT = 20*DP, IN = 4*DP, TEXT = 2*PAD+56*DP, LINE = 20*DP;
// shortcut: wraps by character count (about 34 of Jost at 16 dp fit a row), not by measured width.
const wrap = (s,n=34) => s.split(' ').reduce((l,w) => (l.at(-1)+' '+w).length>n ? [...l,w] : [...l.slice(0,-1),(l.at(-1)+' '+w).trim()],['']);
const lines = (list,x,y,size,cls) => list.map((l,i) => '<text'+(cls?' class="'+cls+'"':'')+' x="'+x+'" y="'+(y+i*LINE)+'" font-size="'+size+'">'+l+'</text>').join('');

// Groups of rows from y down, as Settings' sections; returns the drawing, the y below them and each row's bottom by title.
// An icon starting with # is one of the defs' symbols.
function group(list,y,x=PAD,w=SW-2*PAD) {
  let rows = '', chips = '', marks = '', text = '';
  const ends = {};
  for(const [title,items] of list) {
    if(title) { text += '<text class="head" x="'+(x+PAD)+'" y="'+(y+31*DP)+'" font-size="'+14*DP+'">'+title+'</text>'; y += 40*DP+GAP; }
    items.forEach(([name,label,summary,on],i) => {
      const words = wrap(label), h = (summary?72:56)*DP+(words.length-1)*LINE, mid = y+h/2, cx = x+PAD+20*DP;
      rows += round(x,y,w,h,[i?IN:OUT,i==items.length-1?OUT:IN]);
      chips += round(x+PAD,mid-20*DP,40*DP,40*DP,[13*DP,13*DP]);
      marks += name[0]=='#' ? key(name.slice(1),cx,mid,22*DP) : icon(name,cx-11*DP,mid-11*DP,22*DP);
      text += lines(words,x+TEXT-PAD,summary?y+32*DP:mid+6*DP-(words.length-1)*LINE/2,16*DP);
      if(summary) text += lines([summary],x+TEXT-PAD,y+53*DP+(words.length-1)*LINE,14*DP,'dim');
      if(typeof on=='boolean') marks += toggle(x+w-PAD-52*DP,mid,on,'');
      if(on=='out') marks += icon('open_in_new',x+w-PAD-20*DP,mid-10*DP,20*DP,'dim');
      ends[label] = y+h;
      y += h+GAP;
    });
    y += 12*DP-GAP;
  }
  return { svg: '<path class="row" d="'+rows+'"/><path class="chip" d="'+chips+'"/>'+marks+text, y, ends };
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

// A page's main switch (MainSwitch, Kinn's own on Settings), 80 dp tall from y, with the given knobs.
const main = (y,title,knobs) => '<rect class="card" x="'+PAD+'" y="'+y+'" width="'+(SW-2*PAD)+'" height="'+80*DP+'" rx="'+28*DP+'"/>'+
  '<text class="use-kinn" x="'+(PAD+20*DP)+'" y="'+(y+48*DP)+'" font-size="'+22*DP+'">'+title+'</text>'+knobs(SW-PAD-20*DP-52*DP,y+40*DP);

// Settings, scrolled to the top: the Use Kinn card right below the app bar, with its switch both ways (style.css picks one).
// The cut chins scroll Corner radius (radius) or Navigation mode (gesture) to END instead.
function settings(g) {
  const { svg, ends } = group(sections(g),92*DP), y = cut ? END-ends[t(radius ? 'radius' : 'navigation_mode')] : TOP;
  return '<g transform="translate(0 '+y+')">'+svg+main(0,t('use'),(x,cy) => toggle(x,cy,true,'on')+toggle(x,cy,false,'off'))+'</g>';
}

// The Long press page (KindPage) switched on, with Back: Screenshot, Home: System action, Recents: Previous app. Its header
// picture is LongPresses (Graphics.kt) held still on Back: a 300 dp Art square in 300 units, the phone of Preview (left 70,
// 160 wide, its content to 218, keys at 231) and Back's press pill and ring.
function longPress() {
  const k = 160/116, x = 150, y = 231, inner = 160-12*k, hold = x-28.5*k;
  const foot = (l,r,b,rad) => round(l,0,r-l,b,[0,rad]);
  const art =
    '<g transform="translate('+(SW-300*DP)/2+' '+TOP+') scale('+DP+')"><clipPath id="art"><rect y="20" width="300" height="260" rx="40"/></clipPath><g clip-path="url(#art)">'+
    '<rect class="row" width="300" height="300"/><path d="'+foot(70,230,250,RS/SW*inner+6*k)+'"/>'+
    '<path class="card" d="'+foot(70+6*k,230-6*k,218,RK/SW*inner)+'"/>'+
    [[56,46],[110,30],[148,30]].map(([top,h]) => '<rect class="row" x="'+(70+10*k)+'" y="'+top+'" width="'+(160-20*k)+'" height="'+h+'" rx="10"/>').join('')+
    '<g class="white"><path stroke="#fff" stroke-width="'+1.44*k+'" stroke-linejoin="round" d="M'+(x-32.5*k)+' '+y+'L'+(x-24.4*k)+' '+(y-4.68*k)+'V'+(y+4.68*k)+'Z"/>'+
    '<circle cx="'+x+'" cy="'+y+'" r="'+4.95*k+'"/><rect x="'+(x+23.5*k)+'" y="'+(y-4.5*k)+'" width="'+9*k+'" height="'+9*k+'" rx="'+1.62*k+'"/>'+
    '<rect opacity=".3" x="'+(hold-12.5*k)+'" y="'+(y-6*k)+'" width="'+25*k+'" height="'+12*k+'" rx="'+6*k+'"/></g>'+
    '<circle cx="'+hold+'" cy="'+y+'" r="'+10*k+'" fill="none" stroke="#fff" stroke-opacity=".55" stroke-width="'+k+'"/></g></g>';
  const card = TOP+312*DP, rows = group([[null,[['#back',t('back'),t('screenshot')],['#home',t('home'),t('system_action')],['#recents',t('recents'),t('previous_app')]]]],card+92*DP);
  const head = '<circle class="row" cx="'+36*DP+'" cy="'+mid+'" r="'+20*DP+'"/>'+icon('arrow_back',24*DP,mid-12*DP,24*DP)+
    '<text x="'+72*DP+'" y="'+(mid+8*DP)+'" font-size="'+22*DP+'">'+t('long_press')+'</text>';
  return art+main(card,t('use_long_press'),(x,cy) => toggle(x,cy,true,''))+rows.svg+lines(wrap(t('long_press_note'),50),2*PAD,rows.y+15*DP,14*DP,'dim')+'\n      '+bar(head);
}

// Back, Home and Recents across the bar, or in gesture navigation the handle.
const keys = g => g ? '<rect x="'+(SW-HANDLE[0])/2+'" y="'+(SL-inset(g)/2-HANDLE[1]/2)+'" width="'+HANDLE[0]+'" height="'+HANDLE[1]+'" rx="'+HANDLE[1]/2+'"/>' :
  [['back',.24],['home',.5],['recents',.76]].map(([id,x]) => key(id,x*SW,SL-BAR/2)).join('');
// The open Dock's apps, neutral placeholders in Material's themed-icon style: a tonal circle (Dock.icon, 52 dp) with a
// Material Symbols glyph (Apache 2.0: mail, photo_camera, music_note, chat_bubble, map), in equal gaps of Dock.slot (64 dp)
// slots across the screen, centred in the row above Dock.pad, drawn below the screen's edge where the closed sheet holds them.
const APPS = [
  ['#D3E3FD','#0842A0','M160-160q-33 0-56.5-23.5T80-240v-480q0-33 23.5-56.5T160-800h640q33 0 56.5 23.5T880-720v480q0 33-23.5 56.5T800-160H160Zm320-287q5 0 10.5-1.5T501-453l283-177q8-5 12-12.5t4-16.5q0-20-17-30t-35 1L480-520 212-688q-18-11-35-.5T160-659q0 10 4 17.5t12 11.5l283 177q5 3 10.5 4.5T480-447Z'],
  ['#C4EED0','#0F5223','M480-260q75 0 127.5-52.5T660-440q0-75-52.5-127.5T480-620q-75 0-127.5 52.5T300-440q0 75 52.5 127.5T480-260Zm0-80q-42 0-71-29t-29-71q0-42 29-71t71-29q42 0 71 29t29 71q0 42-29 71t-71 29ZM160-120q-33 0-56.5-23.5T80-200v-480q0-33 23.5-56.5T160-760h126l50-54q11-12 26.5-19t32.5-7h170q17 0 32.5 7t26.5 19l50 54h126q33 0 56.5 23.5T880-680v480q0 33-23.5 56.5T800-120H160Z'],
  ['#FFE08A','#5C4300','M400-120q-66 0-113-47t-47-113q0-66 47-113t113-47q23 0 42.5 5.5T480-418v-382q0-17 11.5-28.5T520-840h160q17 0 28.5 11.5T720-800v80q0 17-11.5 28.5T680-680H560v400q0 66-47 113t-113 47Z'],
  ['#FFD8E4','#7D2949','m240-240-92 92q-19 19-43.5 8.5T80-177v-623q0-33 23.5-56.5T160-880h640q33 0 56.5 23.5T880-800v480q0 33-23.5 56.5T800-240H240Z'],
  ['#E9DDFF','#4F378A','m574-129-214-75-186 72q-10 4-19.5 2.5T137-136q-8-5-12.5-13.5T120-169v-561q0-13 7.5-23t20.5-15l186-63q6-2 12.5-3t13.5-1q7 0 13.5 1t12.5 3l214 75 186-72q10-4 19.5-2.5T823-824q8 5 12.5 13.5T840-791v561q0 13-7.5 23T812-192l-186 63q-6 2-12.5 3t-13.5 1q-7 0-13.5-1t-12.5-3Zm-14-89v-468l-160-56v468l160 56Z'],
];
const gap = (SW-APPS.length*64*DP)/(APPS.length+1), row = SL-(8+38)*DP+LIFT;
const apps = () => APPS.map(([bg,fg,d],i) => { const x = f(gap*(i+1)+64*DP*i+32*DP);
  return '<circle cx="'+x+'" cy="'+row+'" r="'+26*DP+'" fill="'+bg+'"/>'+glyph(d,f(x-13*DP),row-13*DP,26*DP).replace('<path','<path fill="'+fg+'"') }).join('');
const nav = n => '<symbol id="'+n+'" viewBox="0 0 20 20"><path d="'+paths('nav_'+(n=='recents'?'recent':n))[0]+'"/></symbol>';
// One bar corner of radius r, the bar's edge inset px from the screen's edge: [high,a,b,wide], a cubic from (0,high) down the
// side to (wide,0) along the edge with handles a and b, y up. A copy of corner() in Keys.kt, so the drawings show the app's shape:
// a quarter circle while bar plus r reach the screen's corner, else a cubic from where that corner starts, ending with r.
const CIRCLE = .5523;
function shape(r,inset,screen) {
  if(inset+r >= screen) return [r,CIRCLE*r,CIRCLE*r,r];
  if(inset <= 0 || r <= 0) return [0,0,0,0];
  const high = screen-inset, a = CIRCLE*high, b = CIRCLE*Math.sqrt(high*r);
  const fits = wide => wide > b && Array.from({length:23},(_,i) => (i+1)/24).every(t => {
    const u = 1-t, x = 3*u*t*t*(wide-b)+t*t*t*wide, y = inset+u*u*u*high+3*u*u*t*(high-a);
    return x >= screen || y >= screen || Math.hypot(screen-x,screen-y) <= screen+.25;
  });
  if(fits(r)) return [high,a,b,r];
  let lo = r, hi = 2*screen;
  for(let i = 0; i < 30; i++) { const m = (lo+hi)/2; if(fits(m)) hi = m; else lo = m; }
  return [high,a,b,hi];
}
// Kinn's layer: the bar and its two corners above. The bar slides inside the glass, black over the black bezel and a little
// wider than the screen, so no seam of the app shows at the screen's edge. Each corner is drawn around its foot (0 0) at
// RS/RK times Kinn's shape, placed by style.css from --at and scaled by RK/RS there, so at rest it is shape() exactly and
// while sliding it blends from the screen's radius (as pin() in Bar.kt does; a quarter circle all the way, at the 3-button
// bar it is one at rest). The corners reach 4 px into the bar so no hairline shows where they meet it.
// The bar reaches LIFT further down, below the screen, for the Dock to rise with it.
const OVER = 20;
function kinn(g) {
  const top = SL-inset(g), [high,a,b,wide] = shape(RK,inset(g),RS).map(n => f(n*RS/RK));
  // A quarter circle as an arc, exact as before.
  const corner = (x,d) => '<path class="kinn corner" style="--at:'+x+'px,'+top+'px" d="M'+d*OVER+' '+(-high)+'H0'+
    (high == wide ? 'a'+high+' '+high+' 0 0 '+(d<0?0:1)+' ' : 'C0 '+(a-high)+' '+(-d*(wide-b))+' 0 ')+(-d*wide)+' '+(high == wide ? high : 0)+'v4H'+d*OVER+'Z"/>';
  return '<path class="kinn" d="M'+(-OVER)+' '+top+'H'+(SW+OVER)+'V'+(SL+OVER+LIFT)+'H'+(-OVER)+'Z"/>'+corner(0,-1)+corner(SW,1);
}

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
const popper = (u,list,g) => '<g transform="translate('+(flip ? P(inset(g)-SL,u) : P(u,SL-inset(g))).join(' ')+')">'+list.join('')+'</g>';

// The box is the phone's own, so it centres; the shadow is counted below it but hangs out on the left (flipped: the right,
// as if lit from the mirrored side).
const K = R*(2-Math.SQRT2), x0 = c*(oL+oT+K), x1 = c*(oR+oB-K), y0 = s*(oT-oR+K), y1 = s*(oB-oL-K)+T+s*SHADOW;
const box = [Math.floor(x0)-2, Math.floor(y0)-2, Math.ceil(x1-x0)+4, Math.ceil(y1-y0)+4];

// The cut chins: a plane across the phone in the gap two rows above the anchor row's end. It shows as a line parallel to the
// bar on the screen, a vertical drop down the long edge and the same line again across the shadow on the floor.
const u0 = -(END-2*72*DP-1.5*GAP), FAR = 1e4;
const [A,D] = [P(u0,oT-FAR), P(u0,oB+FAR,-T)];
const slice = 'M'+[A,P(u0,oB),P(u0,oB,-T),D,[D[0]-c*FAR,D[1]+s*FAR],[A[0]-c*FAR,A[1]+s*FAR]].map(p=>p.join(' ')).join('L')+'Z';

// The parts that differ by navigation mode, each mode in its own group when both are drawn.
const each = draw => modes.map(g => modes.length > 1 ? '<g class="'+(g ? 'gestures' : 'buttons')+'">'+draw(g)+'</g>' : draw(g)).join('');
const id = g => 'reveal'+(g ? '-g' : '');

console.log(
'<svg class="iso" viewBox="'+box.join(' ')+'" style="--rise:'+LIFT+'px'+(dock ? ';--dock:1' : '')+'" aria-hidden="true">\n'+
'  <defs>\n'+
'    <clipPath id="screen"><rect width="'+SW+'" height="'+SL+'" rx="'+RS+'"/></clipPath>\n'+
modes.map(g => '    <clipPath id="'+id(g)+'" clip-path="url(#screen)">'+kinn(g)+'</clipPath>\n').join('')+
'    <clipPath id="glass">'+slab(RIM,'')+'</clipPath>\n'+
'    <clipPath id="disc"><path d="'+disc+'"/></clipPath>\n'+
'    '+nav('back')+nav('home')+nav('recents')+'\n'+
(cut ? '    <clipPath id="cut"><path d="'+slice+'"/></clipPath>\n' : '')+
'  </defs>\n'+(cut ? '<g clip-path="url(#cut)">\n' : '')+
'  <g transform="translate(0 '+T+') '+plane+'"><rect class="shadow" x="'+(flip ? oL : oL-SHADOW)+'" y="'+(flip ? oT+SHADOW : oT)+'" width="'+(oR-oL)+'" height="'+(oB-oT)+'" rx="'+R+'"/></g>\n'+
'  <path class="side" d="'+side+'"/><path class="end" d="'+end+'"/>\n'+
'  <g class="holes" transform="'+chinPlane+'">'+pill(SW/2,172,54)+pill(SW/2+330,230,22)+pill(SW/2-330,230,22)+'</g>\n'+
'  <g class="seam"><path transform="'+chinPlane+'" d="'+seams(uL,uR,40)+'"/><path transform="'+edgePlane+'" d="'+(flip ? seams(-B,-vT,260) : seams(vT,B,260))+'"/></g>\n'+
'  <g transform="'+plane+(flip ? ' rotate(90)' : '')+'">\n'+
'    '+slab(0,'rim')+slab(RIM,'front')+'\n'+
'    <g clip-path="url(#screen)">\n'+
'      <rect class="page" width="'+SW+'" height="'+SL+'"/>\n'+
'      '+(dock ? longPress() : each(settings)+'\n      '+bar(lockup))+'\n'+
'      <g class="native">'+each(keys)+'</g>\n'+
'    </g>\n'+
(split ? '    <clipPath id="wipe"><rect x="'+uL+'" y="'+vT+'" width="'+(split*SW-uL)+'" height="'+(B-vT)+'"/></clipPath><g clip-path="url(#wipe)">\n' : '')+
'    '+each(g => '<g clip-path="url(#glass)">'+kinn(g)+'</g>\n    '+
  '<g clip-path="url(#'+id(g)+')"><g class="sheet"><g class="white">'+keys(g)+'</g>'+(g ? '' : '<g class="apps">'+apps()+'</g>')+'</g></g>')+'\n'+
(split ? '    </g><path class="wipe" d="M'+split*SW+' '+(SL-BAR-RS)+'V'+SL+'"/>\n' : '')+
'  </g>\n'+
'  <g class="pop">'+each(g => popper(EDGE,bits[0],g)+popper(SW-EDGE,bits[1],g))+'</g>\n'+
(cut ? '</g>\n' : '')+'</svg>');
