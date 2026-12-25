/* After someone starts the free app download, show a small, dismissible card:
   the download continues in a new tab, and the card points to ARVIO Web for
   their other screens (and, when enabled, a one-time tip). No cookies; only
   sessionStorage to avoid showing it twice in one visit. */
(function () {
  'use strict';
  // One-time tips on Ko-fi. Empty = tip button hidden.
  var TIP_URL = '';
  var DOWNLOAD = /^https:\/\/(github\.com\/ProdigyV21\/ARVIO\/releases|play\.google\.com\/store\/apps\/details\?id=com\.arvio\.tv)/i;

  var COPY = {
    en: ['Your download is opening in a new tab.', 'ARVIO is free, open source and has no ads.', 'Also want ARVIO on an iPhone, iPad or laptop? Same profiles and progress, in your browser.', 'See ARVIO Web', 'Leave a one-time tip', 'Close'],
    nl: ['Je download opent in een nieuw tabblad.', 'ARVIO is gratis, open source en zonder reclame.', 'Wil je ARVIO ook op een iPhone, iPad of laptop? Dezelfde profielen en voortgang, in je browser.', 'Bekijk ARVIO Web', 'Geef een eenmalige fooi', 'Sluiten'],
    de: ['Dein Download öffnet sich in einem neuen Tab.', 'ARVIO ist kostenlos, Open Source und werbefrei.', 'ARVIO auch auf iPhone, iPad oder Laptop? Gleiche Profile und gleicher Fortschritt, im Browser.', 'ARVIO Web ansehen', 'Einmalig Trinkgeld geben', 'Schließen'],
    fr: ['Votre téléchargement s’ouvre dans un nouvel onglet.', 'ARVIO est gratuit, open source et sans publicité.', 'ARVIO aussi sur iPhone, iPad ou ordinateur ? Mêmes profils et même progression, dans votre navigateur.', 'Découvrir ARVIO Web', 'Laisser un pourboire unique', 'Fermer'],
    es: ['Tu descarga se abre en una pestaña nueva.', 'ARVIO es gratis, de código abierto y sin anuncios.', '¿También quieres ARVIO en un iPhone, iPad o portátil? Los mismos perfiles y progreso, en tu navegador.', 'Ver ARVIO Web', 'Dejar una propina única', 'Cerrar'],
    pt: ['Seu download abre em uma nova aba.', 'O ARVIO é gratuito, de código aberto e sem anúncios.', 'Quer o ARVIO também no iPhone, iPad ou notebook? Os mesmos perfis e progresso, no navegador.', 'Ver o ARVIO Web', 'Deixar uma gorjeta única', 'Fechar'],
    it: ['Il download si apre in una nuova scheda.', 'ARVIO è gratuito, open source e senza pubblicità.', 'Vuoi ARVIO anche su iPhone, iPad o laptop? Stessi profili e stessi progressi, nel browser.', 'Scopri ARVIO Web', 'Lascia una mancia una tantum', 'Chiudi'],
    da: ['Din download åbner i en ny fane.', 'ARVIO er gratis, open source og uden reklamer.', 'Vil du også have ARVIO på iPhone, iPad eller laptop? Samme profiler og fremskridt, i browseren.', 'Se ARVIO Web', 'Giv et engangsdrikkepenge', 'Luk'],
    sv: ['Din nedladdning öppnas i en ny flik.', 'ARVIO är gratis, öppen källkod och reklamfritt.', 'Vill du ha ARVIO på iPhone, iPad eller laptop också? Samma profiler och framsteg, i webbläsaren.', 'Se ARVIO Web', 'Ge ett engångsbidrag', 'Stäng'],
    nb: ['Nedlastingen åpnes i en ny fane.', 'ARVIO er gratis, åpen kildekode og uten reklame.', 'Vil du ha ARVIO på iPhone, iPad eller laptop også? Samme profiler og fremdrift, i nettleseren.', 'Se ARVIO Web', 'Gi et engangsbidrag', 'Lukk'],
    fi: ['Lataus avautuu uudessa välilehdessä.', 'ARVIO on ilmainen, avointa lähdekoodia ja mainokseton.', 'Haluatko ARVIOn myös iPhoneen, iPadiin tai läppäriin? Samat profiilit ja edistyminen, selaimessa.', 'Katso ARVIO Web', 'Anna kertaluonteinen tippi', 'Sulje'],
    he: ['ההורדה נפתחת בכרטיסייה חדשה.', 'ARVIO חינמית, בקוד פתוח וללא פרסומות.', 'רוצים את ARVIO גם באייפון, אייפד או מחשב נייד? אותם פרופילים ואותה התקדמות, בדפדפן.', 'ל-ARVIO Web', 'השאירו טיפ חד-פעמי', 'סגירה'],
    ar: ['يتم فتح التنزيل في علامة تبويب جديدة.', 'ARVIO مجاني ومفتوح المصدر وبدون إعلانات.', 'هل تريد ARVIO أيضًا على iPhone أو iPad أو حاسوب محمول؟ نفس الملفات الشخصية ونفس التقدم، في المتصفح.', 'تعرّف على ARVIO Web', 'قدّم إكرامية لمرة واحدة', 'إغلاق'],
    ur: ['آپ کا ڈاؤن لوڈ نئے ٹیب میں کھل رہا ہے۔', 'ARVIO مفت، اوپن سورس اور اشتہارات سے پاک ہے۔', 'کیا آپ ARVIO کو iPhone، iPad یا لیپ ٹاپ پر بھی چاہتے ہیں؟ وہی پروفائلز اور پیش رفت، براؤزر میں۔', 'ARVIO Web دیکھیں', 'ایک بار ٹپ دیں', 'بند کریں'],
    hi: ['आपका डाउनलोड नए टैब में खुल रहा है।', 'ARVIO मुफ़्त, ओपन सोर्स और बिना विज्ञापन है।', 'क्या आप ARVIO को iPhone, iPad या लैपटॉप पर भी चाहते हैं? वही प्रोफ़ाइल और प्रगति, ब्राउज़र में।', 'ARVIO Web देखें', 'एक बार टिप दें', 'बंद करें'],
    bn: ['আপনার ডাউনলোড নতুন ট্যাবে খুলছে।', 'ARVIO বিনামূল্যে, ওপেন সোর্স এবং বিজ্ঞাপনমুক্ত।', 'iPhone, iPad বা ল্যাপটপেও ARVIO চান? একই প্রোফাইল ও অগ্রগতি, ব্রাউজারে।', 'ARVIO Web দেখুন', 'একবার টিপ দিন', 'বন্ধ করুন'],
    ru: ['Загрузка открывается в новой вкладке.', 'ARVIO бесплатен, с открытым кодом и без рекламы.', 'Хотите ARVIO и на iPhone, iPad или ноутбуке? Те же профили и прогресс, прямо в браузере.', 'Смотреть ARVIO Web', 'Оставить разовые чаевые', 'Закрыть'],
    id: ['Unduhan Anda terbuka di tab baru.', 'ARVIO gratis, open source, dan tanpa iklan.', 'Mau ARVIO juga di iPhone, iPad, atau laptop? Profil dan progres yang sama, di browser.', 'Lihat ARVIO Web', 'Beri tip sekali', 'Tutup'],
    zh: ['下载将在新标签页中打开。', 'ARVIO 免费、开源且无广告。', '也想在 iPhone、iPad 或笔记本电脑上使用 ARVIO 吗？相同的个人资料和观看进度，直接在浏览器中使用。', '了解 ARVIO Web', '一次性打赏', '关闭'],
  };
  var PREMIUM = { pt: '/pt-br/premium/', no: '/no/premium/', nb: '/no/premium/' };

  var lang = (document.documentElement.lang || 'en').toLowerCase();
  var base = lang.split('-')[0];
  if (base === 'no') base = 'nb';
  var t = COPY[base] || COPY.en;
  var premiumHref = PREMIUM[base] || (COPY[base] && base !== 'en' ? '/' + base + '/premium/' : '/premium/');

  function seen() { try { return sessionStorage.getItem('arvio-support-nudge') === '1'; } catch (e) { return false; } }
  function remember() { try { sessionStorage.setItem('arvio-support-nudge', '1'); } catch (e) {} }

  function el(tag, attrs, text) {
    var node = document.createElement(tag);
    for (var k in attrs) node.setAttribute(k, attrs[k]);
    if (text) node.textContent = text;
    return node;
  }

  function show() {
    if (document.querySelector('.support-nudge')) return;
    var card = el('aside', { class: 'support-nudge', role: 'status', 'aria-live': 'polite' });
    var close = el('button', { type: 'button', class: 'support-nudge-close', 'aria-label': t[5] }, '×');
    close.addEventListener('click', function () { card.remove(); });
    card.appendChild(close);
    card.appendChild(el('p', { class: 'support-nudge-title' }, '✓ ' + t[0]));
    card.appendChild(el('p', { class: 'support-nudge-text' }, t[1] + ' ' + t[2]));
    var actions = el('div', { class: 'support-nudge-actions' });
    actions.appendChild(el('a', { class: 'support-nudge-primary', href: premiumHref, 'data-premium-placement': 'download-nudge' }, t[3] + ' →'));
    if (TIP_URL) actions.appendChild(el('a', { class: 'support-nudge-tip', href: TIP_URL, target: '_blank', rel: 'noopener' }, t[4]));
    card.appendChild(actions);
    document.body.appendChild(card);
  }

  var css = '.support-nudge{position:fixed;z-index:9999;inset-inline-end:16px;bottom:16px;max-width:380px;box-sizing:border-box;padding:18px 20px 16px;border-radius:18px;background:#101418;color:#f4f6f8;border:1px solid rgba(255,255,255,.14);box-shadow:0 18px 50px rgba(0,0,0,.45);font:15px/1.45 inherit;font-family:inherit;animation:support-nudge-in .25s ease-out}' +
    '@media (max-width:480px){.support-nudge{inset-inline:12px;bottom:12px;max-width:none}}' +
    '@keyframes support-nudge-in{from{opacity:0;transform:translateY(12px)}to{opacity:1;transform:none}}' +
    '@media (prefers-reduced-motion:reduce){.support-nudge{animation:none}}' +
    '.support-nudge-title{margin:0 28px 6px 0;font-weight:700;font-size:16px}' +
    '.support-nudge-text{margin:0 0 14px;color:#c4ccd4}' +
    '.support-nudge-actions{display:flex;flex-wrap:wrap;gap:10px;align-items:center}' +
    '.support-nudge-primary{display:inline-block;padding:9px 16px;border-radius:999px;background:#f4f6f8;color:#0b0d10;font-weight:700;text-decoration:none}' +
    '.support-nudge-tip{color:#7ee7c6;font-weight:600}' +
    '.support-nudge-close{position:absolute;top:8px;inset-inline-end:10px;width:32px;height:32px;border:0;border-radius:50%;background:transparent;color:#c4ccd4;font-size:22px;line-height:1;cursor:pointer}' +
    '.support-nudge-close:hover,.support-nudge-close:focus-visible{background:rgba(255,255,255,.1);color:#fff}';

  document.addEventListener('click', function (event) {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    var link = event.target && event.target.closest && event.target.closest('a[href]');
    if (!link || !(DOWNLOAD.test(link.href) || (link.origin === location.origin && /^\/apk\/?$/.test(link.pathname)))) return;
    // Keep this page open so the card can be seen; the download continues in a new tab.
    link.setAttribute('target', '_blank');
    link.setAttribute('rel', 'noopener');
    if (seen()) return;
    remember();
    if (!document.getElementById('support-nudge-css')) {
      var style = el('style', { id: 'support-nudge-css' });
      style.textContent = css;
      document.head.appendChild(style);
    }
    window.setTimeout(show, 400);
  }, true);
})();
