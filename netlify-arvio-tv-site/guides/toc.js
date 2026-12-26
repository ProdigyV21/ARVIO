// Marks the section you are reading in the list beside a guide.
(() => {
  const links = [...document.querySelectorAll('.guide-jump a[href^="#"]')].map((link) => ({ link, section: document.getElementById(link.hash.slice(1)) })).filter((entry) => entry.section);
  if (!links.length) return;
  let waiting = false;
  const mark = () => {
    waiting = false;
    const current = links.filter(({ section }) => section.getBoundingClientRect().top < innerHeight * .35).pop();
    for (const entry of links) entry === current ? entry.link.setAttribute('aria-current', 'true') : entry.link.removeAttribute('aria-current');
  };
  addEventListener('scroll', () => { if (!waiting) { waiting = true; requestAnimationFrame(mark); } }, { passive: true });
  mark();
})();
