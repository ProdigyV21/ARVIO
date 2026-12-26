{
const $=(s,e=document)=>e.querySelector(s),$$=(s,e=document)=>[...e.querySelectorAll(s)];
const clamp=(v,a=0,b=1)=>Math.min(b,Math.max(a,v)),seg=(v,a,b)=>clamp((v-a)/(b-a)),mix=(a,b,t)=>a+(b-a)*t;
const smooth=t=>t*t*(3-2*t);
const still=matchMedia('(prefers-reduced-motion:reduce)').matches;
const root=document.documentElement,body=document.body;

// Each device: its picture's shape, where the screen sits in it (shares of the picture), its app screens and its links.
// The words come from the page itself, so every language has its own (scripts/generate-localized-homepages.mjs).
const PLAY='https://play.google.com/store/apps/details?id=com.arvio.tv',WEB='https://web.arvio.tv/',IMG='/assets/home/img/';
const say=JSON.parse($('#home-copy').textContent),ios=/^(iphone|ipad)$/.test(root.dataset.device);
const DEVICES={
  tv:{pic:{ar:1.7200,x:0.08140,y:0.02500,w:0.83721,h:0.81000,r:0.00208},shape:16/9,set:'tv',top:.25,screens:['home','title','tv','library','calendar'],
    where:say.whereTv,main:[say.play,PLAY],alt:[say.code,'/apk']},
  mobile:{pic:{ar:0.6667,x:0.21542,y:0.07840,w:0.56917,h:0.84321,r:0.12592},shape:9/20,set:'ph',top:.12,screens:['home','tv','sport','library','music'],
    ...(ios?{where:say.whereIos,main:[say.openWeb,WEB],alt:[say.seePremium,'#premium']}
      :{where:say.whereAndroid,main:[say.play,PLAY],alt:[say.iphone,WEB]})},
  browser:{pic:{ar:1.2914,x:0.11538,y:0.14859,w:0.76923,h:0.55877,r:0.00000},shape:16/9,set:'web',top:.2,screens:['home','title','search','library','rows'],
    where:say.whereBrowser,main:[say.openWeb,WEB],alt:[say.seePremium,'#premium']}
};
const STEP=360/7; // angle between two cards in the ring

const dive=$('.dive'),pin=$('.pin'),word=$('.word'),figs=$$('.fig'),ring=$('.ring'),wheel=$('.wheel'),intro=$('.intro'),proof=$('.proof'),pick=$('.pick'),cap=$('.cap'),glow=$('.glow'),stops=$('.stops');
// Everyone starts with their own device: the app on Android and TV, the web app everywhere else.
let device=root.dataset.screen||'browser',D=DEVICES[device],N=0,phone=false,W=0,H=0,cw=0,ch=0,rr=14,R=0,cards=[],btns=[],cur=-1;

const src=(d,k)=>`${IMG}${d.set}-${k}.webp`;
function build(){
  D=DEVICES[device];N=D.screens.length;T.end=T.ring+T.step*(N-1)+.15;
  wheel.innerHTML='';stops.innerHTML='';
  cards=D.screens.map(k=>{const d=document.createElement('div'),im=new Image();im.src=src(D,k);im.alt='';d.append(im);wheel.append(d);return d});
  btns=D.screens.map((k,i)=>{const b=document.createElement('button');b.type='button';b.textContent=say[k];b.addEventListener('click',()=>scrollTo({top:dive.offsetTop+(T.ring+(i+.02)*T.step)*H,behavior:'smooth'}));stops.append(b);return b});
  cur=-1;
  $('#where').innerHTML=D.where;
  for(const [id,[text,url]] of [['#go-main',D.main],['#go-alt',D.alt]]){$(id).textContent=text;$(id).href=url;$(id).removeAttribute('target')}
}
// Scroll timeline, in screen heights.
const T={zoom:.7,hold:.85,shrink:1.3,ring:1.35,step:.34,end:0};

// Puts one device between the wordmark and the buttons, and works out how far its screen grows.
function place(f){
  const d=DEVICES[f.dataset.t],p=d.pic,wordEnd=word.offsetTop+word.offsetHeight;
  const introTop=W<=1080?proof.offsetTop:intro.offsetTop+pick.offsetTop;
  const b=introTop-(phone?14:20),a=phone?wordEnd-(d.shape<1?30:0):Math.min(H*d.top,wordEnd);
  const h=Math.min(b-a,W*(phone?.98:W>1080?(d.set==="web"?.5:.66):.84)/p.ar),w=h*p.ar,x=(W-w)/2,y0=a+(b-a-h)*(phone?.45:.6);
  const fits=Math.max(W/H/d.shape,d.shape/(W/H))<1.5; // same shape as this window: fill it, otherwise show it whole
  const tw=fits?Math.max(W,H*d.shape):d.shape<1?H*.9*d.shape:W*.97;
  const full=tw/p.w; // width of the whole picture once the screen has grown
  const g={d,p,w,x,y:y0,tw,full,s:full/w};
  f.style.width=full+'px';f.style.height=full/p.ar+'px';
  const sc=$('.scr',f).style;sc.left=p.x*100+'%';sc.top=p.y*100+'%';sc.width=p.w*100+'%';sc.height=p.h*100+'%';sc.borderRadius=p.r*tw+'px';
  f.style.transform=`translate3d(${x}px,${y0}px,0) scale(${1/g.s})`;
  return g;
}
let G={},fig=figs[0];
function size(){
  W=pin.clientWidth;phone=W<=760;
  if(!cards.length)build();
  dive.style.height=still?'':(T.end+1)*100+'vh';
  H=still?innerHeight:pin.clientHeight;
  proof.style.top=W<=1080?intro.offsetTop+pick.offsetTop-proof.offsetHeight-(phone?14:24)+'px':'';
  figs.forEach(f=>{const g=place(f);if(f.dataset.t===device){G=g;fig=f}});
  const ar=D.shape;
  cw=ar<1?Math.min(W*.58,H*.6*ar):phone?W*.76:Math.min(W*.6,H*.62*ar);ch=cw/ar;
  R=cw/2/Math.tan(Math.PI/7)*(ar<1?(phone?1.22:1.75):1.12);
  rr=ar<1?G.p.r*cw:phone?10:14;
  root.style.setProperty('--r',rr+'px');
  cards.forEach((c,i)=>{c.style.cssText=still?`width:${cw}px;height:${ch}px`:`width:${cw}px;height:${ch}px;left:${-cw/2}px;top:${-ch/2}px;transform:rotateY(${i*STEP}deg) translateZ(${R}px)`});
  draw();
}

let y=0,target=0,busy=false;
function draw(){
  if(still)return;
  const {p}=G,z=seg(y,0,T.zoom),e=smooth(z),sh=smooth(seg(y,T.hold,T.shrink));
  // The device comes closer until its screen fills the view, then that screen becomes the front card of the ring.
  const inRing=y>=T.shrink,k=y<T.hold?Math.pow(G.s,e-1):Math.pow(cw/G.tw,sh);
  const mx=(p.x+p.w/2)*G.full,my=(p.y+p.h/2)*G.full/p.ar; // middle of the screen inside the picture
  const cx=mix(G.x+mx/G.s,W/2,e),cy=y<T.hold?mix(G.y+my/G.s,H/2,e):mix(H/2,H*(phone?.41:.44),sh);
  fig.style.transform=`translate3d(${cx-mx*k}px,${cy-my*k}px,0) scale(${k})`;
  fig.style.visibility=inRing?'hidden':'visible';
  fig.firstElementChild.firstElementChild.style.opacity=1-seg(sh,0,.3);
  $('.scr',fig).style.borderRadius=(sh>0?mix(p.r*G.tw,rr/k,sh):p.r*G.tw)+'px';
  figs.forEach(f=>{if(f!==fig)f.style.visibility=y>.02?'hidden':'visible'});
  word.style.transform=`translate3d(0,${-z*H*.1}px,0) scale(${1+e*.35})`;
  word.style.opacity=1-seg(z,.15,.6);
  word.style.visibility=z>.6?'hidden':'visible';
  const io=1-seg(z,0,.25);intro.style.opacity=io;intro.style.visibility=io?'visible':'hidden';intro.style.transform=`translate3d(0,${(1-io)*40}px,0)`;
  proof.style.opacity=io;proof.style.visibility=io?'visible':'hidden';
  body.classList.toggle('past',y>T.end);body.classList.toggle('in',y>.25);body.classList.toggle('full',y>T.zoom*.6&&y<T.shrink-.3);
  glow.style.opacity=mix(.85,.6,sh);

  const showRing=y>T.hold;
  ring.style.visibility=showRing?'visible':'hidden';
  const pos=clamp((y-T.ring)/T.step,0,N-1),base=Math.floor(pos),fr=pos-base,turn=base+smooth(seg(fr,.25,.75)),idx=Math.round(turn);
  if(showRing){
    const tilt=(phone?-4:-7)*smooth(seg(y,T.hold,T.ring+.1)),lift=R*Math.sin(tilt*Math.PI/180);
    wheel.style.transform=`translate3d(0,${lift}px,${-R}px) rotateX(${tilt}deg) rotateY(${-turn*STEP}deg)`;
    cards.forEach((c,i)=>{const a=Math.cos((i-turn)*STEP*Math.PI/180),d=clamp((a+1)/2);
      c.style.opacity=(i===0&&!inRing)?0:sh*mix(.1,1,d*d*d);});
  }
  const co=smooth(seg(y,T.shrink-.3,T.shrink));
  cap.style.opacity=co;cap.style.visibility=co?'visible':'hidden';
  if(idx!==cur){cur=idx;const k=D.screens[idx];$('#cap-t').textContent=say[k];$('#cap-d').textContent=say[k+'Text'];btns.forEach((b,i)=>b.setAttribute('aria-current',i===idx))}
}
function tick(){
  const d=target-y;y=Math.abs(d)<.0008?target:y+d*.14;draw();
  if(y!==target)requestAnimationFrame(tick);else busy=false;
}
function onScroll(){target=clamp((scrollY-dive.offsetTop)/H,0,T.end+1);if(!busy){busy=true;requestAnimationFrame(tick)}}

// Below the opening the menu steps aside while you scroll down and returns when you scroll up.
let last=scrollY;
addEventListener('scroll',()=>{const n=scrollY;if(Math.abs(n-last)<6)return;body.classList.toggle('down',n>last&&n>dive.offsetTop+dive.offsetHeight-H*.6);last=n},{passive:true});

function choose(t){
  device=t;body.dataset.themeName=t;
  figs.forEach(f=>f.classList.toggle('on',f.dataset.t===t));
  $$('.pick button').forEach(b=>b.setAttribute('aria-pressed',b.dataset.t===t));
  build();size();
}
figs.forEach(f=>{const d=DEVICES[f.dataset.t];$('.scr',f).src=src(d,d.screens[0])});
$$('.pick button').forEach(b=>b.addEventListener('click',()=>choose(b.dataset.t)));

if(still){root.classList.add('still')}
choose(device);document.fonts?.ready.then(size);
addEventListener('resize',size);addEventListener('scroll',onScroll,{passive:true});
if(!still){onScroll();y=target;draw()}

// The assistant film plays without sound while it is on screen. Turning the sound on starts it again from the beginning.
{const film=$('#film'),play=$('#f-play'),snd=$('#f-snd');let wants=!still;
const load=()=>{if(!film.src)film.src=film.dataset.src+(innerWidth<760?'-m':'')+'.mp4'};
const start=()=>{load();film.play().catch(()=>{})};
new IntersectionObserver(e=>{if(e[0].isIntersecting){if(wants)start()}else film.pause()},{threshold:.35}).observe(film);
film.addEventListener('play',()=>play.textContent=say.filmPause);film.addEventListener('pause',()=>play.textContent=say.filmPlay);
const toggle=()=>{wants=film.paused;wants?start():film.pause()};play.addEventListener('click',toggle);film.addEventListener('click',toggle);
snd.addEventListener('click',()=>{load();film.muted=!film.muted;snd.textContent=film.muted?say.soundOn:say.soundOff;snd.setAttribute('aria-pressed',!film.muted);if(!film.muted){film.currentTime=0;wants=true;start()}})}

// Premium: the same line in one language after the other, or in the language someone picks.
{const LINES={nl:'We hadden een uur geleden weg moeten gaan.',es:'Deberíamos habernos ido hace una hora.',de:'Wir hätten vor einer Stunde gehen sollen.',ar:'كان يجب أن نغادر قبل ساعة.',fr:'On aurait dû partir il y a une heure.'},line=$('#sub-t'),langs=$$('.langs button');
let n=0,seen=false,timer=0;
const pick=i=>{n=i;line.classList.add('swap');setTimeout(()=>{line.textContent=LINES[langs[i].lang];line.lang=langs[i].lang;langs.forEach((b,k)=>b.setAttribute('aria-pressed',k===i));line.classList.remove('swap')},still?0:220)};
langs.forEach((b,i)=>b.addEventListener('click',()=>{clearInterval(timer);pick(i)}));
if(!still){new IntersectionObserver(e=>{seen=e[0].isIntersecting}).observe($('.cine'));timer=setInterval(()=>{if(seen&&!document.hidden)pick((n+1)%langs.length)},2800)}}

// One episode moves from screen to screen: it plays, pauses, and goes on at the same second somewhere else.
{const stage=$('.stage'),order=['tv','phone','laptop'],all=$$('[data-s]',$('.everywhere'));let at=0,sec=2467,left=5,seen=false;
const show=paused=>{all.forEach(e=>{e.classList.toggle('now',e.dataset.s===order[at]);e.classList.toggle('paused',e.dataset.s===order[at]&&paused)});
  $$('time',stage).forEach(t=>t.textContent=Math.floor(sec/60)+':'+String(sec%60).padStart(2,'0'));stage.style.setProperty('--p',sec/3180)};
if(still){$('.everywhere').classList.add('all');show(false)}
else{show(false);new IntersectionObserver(e=>{seen=e[0].isIntersecting},{threshold:.25}).observe(stage);
  setInterval(()=>{if(!seen||document.hidden)return;left--;if(left>1){sec++;show(false)}else if(left===1)show(true);else{at=(at+1)%3;left=6;show(false)}},900)}}

// Phones keep one Premium button in view, except where the plans or the last buttons already are.
{const busy=new Set(),io=new IntersectionObserver(es=>{es.forEach(e=>e.isIntersecting?busy.add(e.target):busy.delete(e.target));body.classList.toggle('no-stick',busy.size>0)});
[dive,$('#premium'),$('.start'),$('footer')].forEach(e=>io.observe(e))}
}
