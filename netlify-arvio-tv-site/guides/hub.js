// Search on the guides page. Without this script every guide is still listed.
(() => {
  const input = document.getElementById('guide-search');
  if (!input) return;
  const plain = (text) => text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
  const items = [...document.querySelectorAll('.hub-topics li')].map((row) => {
    const link = row.querySelector('a');
    return { row, link, text: plain(`${link.textContent} ${link.dataset.search}`) };
  });
  const groups = [...document.querySelectorAll('.hub-topics .topic')];
  const around = document.querySelectorAll('.hub-devices, .hub-answers');
  const empty = document.querySelector('.hub-empty');
  const find = () => {
    const words = plain(input.value).split(/\s+/).filter(Boolean);
    for (const { row, text } of items) row.hidden = words.length ? !words.every((word) => text.includes(word)) : row.hasAttribute('data-search-only');
    for (const group of groups) group.hidden = !group.querySelector('li:not([hidden])');
    for (const section of around) section.hidden = words.length > 0;
    empty.hidden = groups.some((group) => !group.hidden);
  };
  input.addEventListener('input', find);
  input.form.addEventListener('submit', (event) => {
    event.preventDefault();
    const first = items.find(({ row }) => !row.hidden);
    if (input.value.trim() && first) location.href = first.link.href;
  });
  if (input.value) find(); // the browser put the search back after "back"
})();
