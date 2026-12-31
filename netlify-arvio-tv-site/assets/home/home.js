{
const $=(s,e=document)=>e.querySelector(s),$$=(s,e=document)=>[...e.querySelectorAll(s)];
const still=matchMedia('(prefers-reduced-motion:reduce)').matches;
const root=document.documentElement,body=document.body;

// Each device: the app screens under the opening (its Home screen is in the opening), its text and its links.
// The words come from the page itself, so every language has its own (scripts/generate-localized-homepages.mjs).
const PLAY='https://play.google.com/store/apps/details?id=com.arvio.tv',WEB='https://web.arvio.tv/',IMG='/assets/home/img/';
const say=JSON.parse($('#home-copy').textContent),visitor=root.dataset.device,ios=/^(iphone|ipad)$/.test(visitor);
// The browser of a Samsung TV: Google Play and the Downloader code are no use there, the Samsung guide is.
const samsung=/Tizen/i.test(navigator.userAgent);
// On an iPhone, iPad or computer the TV tab links to Premium instead of the Downloader code, which only helps on the TV itself.
const DEVICES={
  tv:{set:'tv',screens:['title','tv','sport'],where:say.whereTv,main:samsung?[say.samsungGo,$('.also a').href]:[say.play,PLAY],alt:!samsung&&/^(android|tv)$/.test(visitor)?[say.code,'/apk']:[say.seePremium,'#premium']},
  mobile:{set:'ph',screens:['tv','library','music'],
    ...(ios?{where:say.whereIos,main:[say.openWeb,WEB],alt:[say.seePremium,'#premium']}
      :{where:say.whereAndroid,main:[say.play,PLAY],alt:[say.iphone,WEB]})},
  browser:{set:'web',screens:['title','tv','music'],where:say.whereBrowser,main:[say.openWeb,WEB],alt:[say.seePremium,'#premium']}
};
const src=(d,k)=>`${IMG}${d.set}-${k}.webp`,behavior=still?'auto':'smooth';
const hero=$('.hero'),tour=$('.tour'),reel=$('.reel'),stops=$('.stops'),figs=$$('.fig'),picks=$$('.pick button');
let shots=[],btns=[];

// The device someone picks decides the picture, the words and buttons beside it, and the app screens below.
function choose(t){
  const d=DEVICES[t];
  body.dataset.themeName=t;tour.dataset.set=d.set;
  figs.forEach(f=>{const on=f.dataset.t===t,scr=$('.scr',f);f.classList.toggle('on',on);if(on&&!scr.src)scr.src=src(d,'home')});
  picks.forEach(b=>b.setAttribute('aria-pressed',b.dataset.t===t));
  $('#where').innerHTML=d.where;
  for(const [id,[text,url]] of [['#go-main',d.main],['#go-alt',d.alt]]){$(id).textContent=text;$(id).href=url;$(id).removeAttribute('target')}
  shots=d.screens.map(k=>{
    const f=document.createElement('figure'),im=new Image(),c=document.createElement('figcaption'),h=document.createElement('strong');
    [im.width,im.height]=d.set==='ph'?[900,2000]:[1920,1080];im.loading='lazy';im.alt='';im.src=src(d,k);
    h.textContent=say[k];c.append(h,say[k+'Text']);f.append(im,c);return f});
  btns=d.screens.map((k,i)=>{const b=document.createElement('button');b.type='button';b.textContent=say[k];b.addEventListener('click',()=>show(i));return b});
  reel.replaceChildren(...shots);stops.replaceChildren(...btns);reel.scrollLeft=0;mark();
}
// The row of app screens: swipe it, or use the buttons under it. Where all screens fit, the buttons go away.
const show=i=>reel.scrollTo({left:shots[i].offsetLeft-shots[0].offsetLeft,behavior});
function mark(){
  const room=reel.scrollWidth-reel.clientWidth,at=Math.abs(reel.scrollLeft),steps=shots.map(f=>Math.min(room,Math.abs(f.offsetLeft-shots[0].offsetLeft)));
  let now=0;steps.forEach((x,i)=>{if(Math.abs(x-at)<Math.abs(steps[now]-at))now=i});
  stops.hidden=room<8;reel.tabIndex=room<8?-1:0;
  btns.forEach((b,i)=>b.setAttribute('aria-current',i===now));
}
picks.forEach(b=>b.addEventListener('click',()=>choose(b.dataset.t)));
reel.addEventListener('scroll',mark,{passive:true});addEventListener('resize',mark);
// Everyone starts with the TV.
choose('tv');

// The menu bar turns solid once you scroll, steps aside on the way down and returns on the way up.
let last=scrollY;
const bar=()=>{const n=scrollY;body.classList.toggle('past',n>24);if(Math.abs(n-last)<6)return;body.classList.toggle('down',n>last&&n>hero.offsetHeight*.8);last=n};
addEventListener('scroll',bar,{passive:true});bar();
const menu=$('.menu');
addEventListener('click',e=>{if(menu.open&&(!menu.contains(e.target)||e.target.closest('a')))menu.open=false});
addEventListener('keydown',e=>{if(e.key==='Escape'&&menu.open){menu.open=false;$('summary',menu).focus()}});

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

// Phones keep one button in view (the free app on Android, Premium elsewhere), except where the plans or the last buttons already are.
{const busy=new Set(),io=new IntersectionObserver(es=>{es.forEach(e=>e.isIntersecting?busy.add(e.target):busy.delete(e.target));body.classList.toggle('no-stick',busy.size>0)});
[hero,$('#premium'),$('.start'),$('footer')].forEach(e=>io.observe(e))}
}
