// Draws the hero's isometric phone (true isometric: axes 30 degrees off horizontal) and prints the SVG.
// Units are the Pixel 11 Pro's own pixels: screen 1280 x 2856, Android's bar 122 tall, 3 px per dp.
// Texts and icons are read from the app, so the screen shows Kinn's real pages: node phone.mjs [repo] [page] [split] (pages below)
// split (0 to 1, optional): Kinn only left of that point across the bar, Android's own bar right of it, like a wipe.
import { readFileSync } from 'node:fs';
const res = (process.argv[2] || '/Users/dennis/Documents/Projects/private/Chin')+'/app/src/main/res/';
const strings = readFileSync(res+'values/strings.xml','utf8');
const t = name => strings.match(new RegExp('name="'+name+'"[^>]*>([^<]*)<'))[1].replace('%1$s','Kinn');
const paths = name => [...readFileSync(res+'drawable/'+name+'.xml','utf8').matchAll(/pathData="([^"]*)"/g)].map(m => m[1]);

const c = Math.cos(Math.PI/6), s = .5, f = n => +n.toFixed(1);
const SW = 1280, SL = 2856, BAR = 122, DP = 3;
const RS = 137, RK = RS/2;            // the display's corner radius, and Kinn's (half of it)
const BEZEL = 64, RIM = 14, T = 166;  // glass border, frame seen from above, thickness (8.5 mm)
const SHADOW = 100;
const STATUS = RS, TOP = STATUS+64*DP;    // status bar, its row centred on the corners' middle; the collapsed app bar below it
const END = SL-BAR+26;                // the list is scrolled so the Appearance rows end just inside Android's bar

const E = BEZEL+RIM, uL = -E, uR = SW+E, vT = -E, B = SL+E, R = RS+E;
const P = (u,v,z=0) => [f(c*(u+v)), f(s*(v-u)-z)];
const plane = 'matrix('+[c,-s,c,s,0,0].map(n=>+n.toFixed(5))+')';
const slab = (inset,cls) => '<rect class="'+cls+'" x="'+(uL+inset)+'" y="'+(vT+inset)+'" width="'+(uR-uL-2*inset)+'" height="'+(B-vT-2*inset)+'" rx="'+(R-inset)+'"/>';

// The two walls that face the viewer, split where the near corner turns from one to the other.
const arc = (cu,cv,a0,a1,n=16) => Array.from({length:n+1},(_,i)=>{ const a=(a0+(a1-a0)*i/n)*Math.PI/180; return [cu+R*Math.cos(a),cv+R*Math.sin(a)] });
const wall = pts => 'M'+[...pts.map(p=>P(p[0],p[1])),...pts.slice().reverse().map(p=>P(p[0],p[1],-T))].map(p=>p.join(' ')).join('L')+'Z';
const side = wall([...arc(uL+R,vT+R,225,180),...arc(uL+R,B-R,180,135)]);
const end = wall([...arc(uL+R,B-R,135,90),...arc(uR-R,B-R,90,45)]);

// Material icons are drawn in a 960 box with y from -960 to 0.
const icon = (name,x,y,size,cls) => '<path'+(cls?' class="'+cls+'"':'')+' transform="translate('+x+' '+(y+size)+') scale('+f(size/960*1e4)/1e4+')" d="'+paths('ic_'+name)[0]+'"/>';
const round = (x,y,w,h,[a,b]) => 'M'+(x+a)+' '+y+'h'+(w-2*a)+'a'+a+' '+a+' 0 0 1 '+a+' '+a+'v'+(h-a-b)+'a'+b+' '+b+' 0 0 1 '+(-b)+' '+b+'h'+(-(w-2*b))+'a'+b+' '+b+' 0 0 1 '+(-b)+' '+(-b)+'v'+(-(h-a-b))+'a'+a+' '+a+' 0 0 1 '+a+' '+(-a)+'Z';
// Material's switch, 52 x 32 dp, with Android's check or cross in its knob.
const toggle = (x,cy,on,cls) => '<g class="'+cls+'"><rect class="'+(on?'':'track')+'" x="'+(on?x:x+3)+'" y="'+(on?cy-48:cy-45)+'" width="'+(on?156:150)+'" height="'+(on?96:90)+'" rx="'+(on?48:45)+'"/>'+
  '<circle class="'+(on?'white':'dim')+'" cx="'+(on?x+108:x+48)+'" cy="'+cy+'" r="36"/>'+icon(on?'check':'close',(on?x+108:x+48)-24,cy-24,48,on?'':'page')+'</g>';

// Kinn's pages, as groups of rows: the real sections, texts and icons. A row is icon (or radio), title, summary, switch.
const sections = [
  [t('visibility'),[['home',t('hide_home'),t('hide_home_summary'),true],['keyboard',t('hide_typing'),null,false],['grid_view',t('hide_apps'),t('none')],['contrast',t('theme_hide'),t('theme_never')]]],
  [t('behaviour'),[['touch_app',t('taps'),t('forward')],['animation',t('shift'),t('off')]]],
  [t('appearance'),[['rounded_corner',t('radius'),t('radius_half')],['brightness',t('icon_brightness'),'100%']]],
  [t('permissions'),[['shield',t('accessibility'),t('on')],['bolt',t('smooth'),t('on')]]],
  [t('about'),[['coffee',t('coffee'),t('coffee_summary')],['info',t('about_app'),t('version_summary').replace('Kinn','0.1.0-alpha')]]],
];
const GAP = 2*DP, PAD = 16*DP, OUT = 20*DP, IN = 4*DP, TEXT = 2*PAD+56*DP, LINE = 20*DP;
// shortcut: wraps by character count (about 34 of Jost at 16 dp fit a row), not by measured width.
const wrap = (s,n=34) => s.split(' ').reduce((l,w) => (l.at(-1)+' '+w).length>n ? [...l,w] : [...l.slice(0,-1),(l.at(-1)+' '+w).trim()],['']);
const lines = (list,x,y,size,cls) => list.map((l,i) => '<text'+(cls?' class="'+cls+'"':'')+' x="'+x+'" y="'+(y+i*LINE)+'" font-size="'+size+'">'+l+'</text>').join('');
const radio = (cx,cy,on) => '<circle class="'+(on?'ring':'ring idle')+'" cx="'+cx+'" cy="'+cy+'" r="'+9*DP+'"/>'+(on?'<circle cx="'+cx+'" cy="'+cy+'" r="'+5*DP+'"/>':'');
// Quick Settings tile's drawable: the mark cropped to its disc.
const tile = (x,y,size) => '<g transform="translate('+x+' '+y+') scale('+f(size/64*1e4)/1e4+') translate(-22 -22)"><path clip-path="url(#disc)" d="'+paths('mark')[1]+'"/><path d="'+paths('mark')[2]+'"/></g>';

// Groups of rows from y down, as Settings' sections; returns the drawing and the y below them.
function group(list,y,x=PAD,w=SW-2*PAD) {
  let rows = '', chips = '', marks = '', text = '';
  for(const [title,items] of list) {
    if(title) { text += '<text class="head" x="'+(x+PAD)+'" y="'+(y+31*DP)+'" font-size="'+14*DP+'">'+title+'</text>'; y += 40*DP+GAP; }
    items.forEach(([name,label,summary,on],i) => {
      const words = wrap(label), h = (summary?72:56)*DP+(words.length-1)*LINE, mid = y+h/2, cx = x+PAD+20*DP;
      rows += round(x,y,w,h,[i?IN:OUT,i==items.length-1?OUT:IN]);
      if(on=='radio' || on=='picked') marks += radio(cx,mid,on=='picked');
      else {
        chips += round(x+PAD,mid-20*DP,40*DP,40*DP,[13*DP,13*DP]);
        marks += name=='tile' ? tile(cx-11*DP,mid-11*DP,22*DP) : icon(name,cx-11*DP,mid-11*DP,22*DP);
      }
      text += lines(words,x+TEXT-PAD,summary?y+32*DP:mid+6*DP-(words.length-1)*LINE/2,16*DP);
      if(summary) text += lines([summary],x+TEXT-PAD,y+53*DP+(words.length-1)*LINE,14*DP,'dim');
      if(typeof on=='boolean') marks += toggle(x+w-PAD-52*DP,mid,on,'');
      y += h+GAP;
    });
    y += 12*DP-GAP;
  }
  return { svg: '<path class="row" d="'+rows+'"/><path class="chip" d="'+chips+'"/>'+marks+text, y };
}

// The status bar and the camera; below them the collapsed app bar: Settings' logo and wordmark, or a sub-page's back button and title.
const [disc,rays,base] = paths('mark'), LOGO = 40*DP, mid = STATUS+32*DP;
const status =
  '<text class="clock" x="88" y="'+(STATUS/2+15)+'" font-size="42">10:04</text>'+
  '<path transform="translate(0 '+(STATUS/2-76)+')" d="M1034 96l-28-28a40 40 0 0 1 56 0ZM1082 96h40v-40ZM1140 57h54a9 9 0 0 1 9 9v20a9 9 0 0 1-9 9h-54a9 9 0 0 1-9-9v-20a9 9 0 0 1 9-9Z"/>'+
  '<circle cx="'+SW/2+'" cy="'+STATUS/2+'" r="34"/>';
const lockup =
  '<g transform="translate('+24*DP+' '+(mid-LOGO/2)+') scale('+f(LOGO/108*1e4)/1e4+')"><circle cx="54" cy="54" r="54"/><g class="coral"><path clip-path="url(#disc)" d="'+rays+'"/><path d="'+base+'"/></g></g>'+
  '<text class="wordmark" x="'+(24*DP+LOGO*1.29)+'" y="'+(mid+10*DP)+'" font-size="'+29*DP+'">Kinn</text>';
const back = title =>
  '<circle class="raised" cx="'+44*DP+'" cy="'+mid+'" r="'+20*DP+'"/>'+icon('arrow_back',32*DP,mid-12*DP,24*DP)+
  '<text class="title" x="'+84*DP+'" y="'+(mid+8*DP)+'" font-size="'+22*DP+'">'+title+'</text>';
const bar = head => '<rect class="page" width="'+SW+'" height="'+TOP+'"/>'+head+status;

// The app's Preview (Art and phone() in Ui.kt): one small phone with Kinn's bar at Half radius, in 300 units of 1 dp, centred at y.
function preview(y) {
  const k = 160/116, left = 70, w = 160, inner = w-12*k, r = RK/SW*inner, x = left+w/2, ky = 231;
  const foot = (l,rt,b,rr) => 'M'+l+' 0H'+rt+'V'+f(b-rr)+'A'+f(rr)+' '+f(rr)+' 0 0 1 '+f(rt-rr)+' '+b+'H'+f(l+rr)+'A'+f(rr)+' '+f(rr)+' 0 0 1 '+l+' '+f(b-rr)+'Z';
  return '<g transform="translate('+(SW-300*DP)/2+' '+y+') scale('+DP+')"><clipPath id="art"><rect y="20" width="300" height="260" rx="40"/></clipPath><g clip-path="url(#art)">'+
    '<rect class="raised" y="20" width="300" height="260"/><path d="'+foot(left,left+w,250,26*k)+'"/>'+
    '<path class="coral" d="'+foot(f(left+6*k),f(left+w-6*k),218,r)+'"/>'+
    [[56,46],[110,30],[148,30]].map(([cy,h]) => '<rect class="row" x="'+f(left+10*k)+'" y="'+cy+'" width="'+f(w-20*k)+'" height="'+h+'" rx="10"/>').join('')+
    '<g class="white"><path d="M'+f(x-32.5*k)+' '+ky+'L'+f(x-24.4*k)+' '+f(ky-4.68*k)+'V'+f(ky+4.68*k)+'Z"/><circle cx="'+x+'" cy="'+ky+'" r="'+f(4.95*k)+'"/>'+
    '<rect x="'+f(x+23.5*k)+'" y="'+f(ky-4.5*k)+'" width="'+f(9*k)+'" height="'+f(9*k)+'" rx="'+f(1.62*k)+'"/></g></g></g>';
}
// A filled button across the page (Material's 56 dp), and a status card (Notice in Ui.kt).
const button = (y,label,cls) => '<rect class="'+cls+'" x="'+PAD+'" y="'+y+'" width="'+(SW-2*PAD)+'" height="'+56*DP+'" rx="'+28*DP+'"/>'+
  '<text class="'+cls+'-text" x="'+SW/2+'" y="'+(y+33*DP)+'" font-size="'+14*DP+'" text-anchor="middle">'+label+'</text>';
const notice = (y,title,text) => '<rect class="card" x="'+PAD+'" y="'+y+'" width="'+(SW-2*PAD)+'" height="'+92*DP+'" rx="'+28*DP+'"/>'+
  '<text class="use-kinn" x="'+(PAD+20*DP)+'" y="'+(y+40*DP)+'" font-size="'+22*DP+'">'+title+'</text>'+lines([text],PAD+20*DP,y+68*DP,14*DP);

// The pages to draw: node phone.mjs [repo] [settings|radius|access|ready]
const pages = {
  // Settings, scrolled so the Appearance rows end just inside Android's bar; with the Use Kinn switch both ways (style.css picks one).
  settings() {
    const card = 0, use = card+40*DP, top = 80*DP+12*DP;
    const anchor = group(sections.slice(0,3),top).y-12*DP, list = group(sections,top).svg+
      '<rect class="card" x="'+PAD+'" y="'+card+'" width="'+(SW-2*PAD)+'" height="'+80*DP+'" rx="'+28*DP+'"/>'+
      '<text class="use-kinn" x="'+(PAD+20*DP)+'" y="'+(use+8*DP)+'" font-size="'+22*DP+'">'+t('use')+'</text>'+
      toggle(SW-PAD-20*DP-52*DP,use,true,'on')+toggle(SW-PAD-20*DP-52*DP,use,false,'off');
    return '<g transform="translate(0 '+(END-anchor)+')">'+list+'</g>\n      '+bar(lockup);
  },
  // Corner radius (RadiusPage): the preview and the four choices, Half picked.
  radius: () => preview(TOP+12*DP)+group([[null,[[0,t('match'),t('match_summary'),'radio'],[0,t('half'),t('half_summary'),'picked'],
    [0,t('custom'),t('custom_summary'),'radio'],[0,t('square'),t('square_summary'),'radio']]]],TOP+12*DP+300*DP+12*DP).svg+bar(back(t('radius'))),
  // The accessibility permission page (PermissionPage, Uses): on, what Kinn uses it for and what it never does.
  access() {
    const y = TOP+92*DP+12*DP, g = group([[t('uses'),[['layers',t('draw')],['touch_app',t('act')],['web_asset',t('fullscreen')],['select_window',t('windows')]]],
      [t('never'),[['visibility_off',t('content')],['cloud_off',t('offline')]]]],y);
    return notice(TOP,t('on'),t('bar_on'))+g.svg+button(g.y,t('open_accessibility'),'raised')+bar(back(t('accessibility')));
  },
  // "Kinn is ready", the end of onboarding (Ready in Onboarding.kt); the list scrolls under the Done button.
  ready() {
    const P = 20*DP, y = STATUS+24*DP+8*DP, head = y+316*DP+12*DP, done = SL-BAR-20*DP-56*DP;
    const g = group([[t('good_to_know'),[['touch_app',t('tap_hint')],['tile',t('tile_add'),t('tile_summary')]]],
      [t('permissions'),[['shield',t('accessibility'),t('on')],['bolt',t('smooth'),t('on')]]]],head+60*DP,P,SW-2*P);
    return '<clipPath id="flow"><rect width="'+SW+'" height="'+(done-12*DP)+'"/></clipPath><g clip-path="url(#flow)">'+preview(y)+
      '<text class="title" x="'+(P+4*DP)+'" y="'+(head+38*DP)+'" font-size="'+36*DP+'">'+t('ready')+'</text>'+g.svg+'</g>'+
      button(done,t('done'),'primary')+status;
  },
};
const page = pages[process.argv[3] || 'settings'], split = +process.argv[4];
if(!page) throw new Error('unknown page: '+process.argv[3]);
if(process.argv[4] && !(split > 0 && split < 1)) throw new Error('split is between 0 and 1: '+process.argv[4]);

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
const endPlane = 'matrix('+[c,-s,0,1,f(c*B),f(s*B)]+')', sidePlane = 'matrix('+[c,s,0,1,f(c*uL),f(-s*uL)]+')';
const pill = (cx,w,h) => '<rect x="'+(cx-w/2)+'" y="'+(T/2-h/2)+'" width="'+w+'" height="'+h+'" rx="'+h/2+'"/>';

const BIG = 2.5;   // the streamers, larger than the app's so they read at page size
// The app's two party poppers (Poppers in Bar.kt): the same 40 streamers from Kotlin's Random(7), in the phone's pixels.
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
const popper = (u,list) => '<g transform="translate('+P(u,SL-BAR).join(' ')+')">'+list.join('')+'</g>';

// The box is the phone's own, so it centres; the shadow is counted below it but hangs out on the left.
const K = R*(2-Math.SQRT2), x0 = c*(uL+vT+K), x1 = c*(uR+B-K), y0 = s*(vT-uR+K), y1 = s*(B-uL-K)+T+s*SHADOW;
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
'  <g transform="translate(0 '+T+') '+plane+'"><rect class="shadow" x="'+(uL-SHADOW)+'" y="'+vT+'" width="'+(uR-uL)+'" height="'+(B-vT)+'" rx="'+R+'"/></g>\n'+
'  <path class="side" d="'+side+'"/><path class="end" d="'+end+'"/>\n'+
'  <g class="holes" transform="'+endPlane+'">'+pill(SW/2,172,54)+pill(SW/2+330,230,22)+pill(SW/2-330,230,22)+'</g>\n'+
'  <g class="seam"><path transform="'+endPlane+'" d="M'+(uL+R+40)+' 0v'+T+'M'+(uR-R-40)+' 0v'+T+'"/><path transform="'+sidePlane+'" d="M'+(vT+R+260)+' 0v'+T+'M'+(B-R-260)+' 0v'+T+'"/></g>\n'+
'  <g transform="'+plane+'">\n'+
'    '+slab(0,'rim')+slab(RIM,'front')+'\n'+
'    <g clip-path="url(#screen)">\n'+
'      <rect class="page" width="'+SW+'" height="'+SL+'"/>\n'+
'      '+page()+'\n'+
'      <g class="native">'+key('back',.24)+key('home',.5)+key('recents',.76)+'</g>\n'+
'    </g>\n'+
(split ? '    <clipPath id="wipe"><rect x="'+uL+'" y="'+vT+'" width="'+(split*SW-uL)+'" height="'+(B-vT)+'"/></clipPath><g clip-path="url(#wipe)">\n' : '')+
'    <g clip-path="url(#glass)">'+kinn+'</g>\n'+
'    <g clip-path="url(#reveal)"><g class="white">'+key('back',.24)+key('home',.5)+key('recents',.76)+'</g></g>\n'+
(split ? '    </g><path class="wipe" d="M'+split*SW+' '+(SL-BAR-RS)+'V'+SL+'"/>\n' : '')+
'  </g>\n'+
'  <g class="pop">'+popper(EDGE,bits[0])+popper(SW-EDGE,bits[1])+'</g>\n'+
'</svg>');
