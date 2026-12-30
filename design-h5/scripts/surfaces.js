import { bindChoice } from './choice.js';
import { iconSvg } from './icons.js';

const materials = [
  ['frost', '磨砂', 'Satin'], ['glow', '柔光', 'Soft glow'], ['mist', '毛玻璃', 'Frosted'],
  ['liquid', '液态', 'Liquid'], ['mirror', '反射', 'Reflective'], ['blur', '模糊', 'Blurred'],
  ['mica', '云母', 'Mica'], ['acrylic', '亚克力', 'Acrylic'], ['prism', '棱镜色散', 'Prism'], ['clear', '清透水晶', 'Crystal'],
];
const STORE = 'evilo_ref_glass';
export function renderGlass(grid, zh) {
  const root = document.documentElement;
  let current = root.dataset.glass;
  if (!current) {
    try { current = localStorage.getItem(STORE); } catch { /* Session only. */ }
  }
  const apply = id => {
    root.dataset.glass = id;
    for (const button of grid.children) button.setAttribute('aria-pressed', String(button.dataset.glass === id));
  };
  grid.replaceChildren(...materials.map(([id, cn, en]) => {
    const button = document.createElement('button');
    button.type = 'button';
    button.dataset.glass = id;
    button.innerHTML = `<span class="ev-material-chip" aria-hidden="true"></span>${zh ? cn : en}${iconSvg('Check', 16)}`;
    button.onclick = () => {
      apply(id);
      try { localStorage.setItem(STORE, id); } catch { /* Session only. */ }
    };
    return button;
  }));
  apply(materials.some(([id]) => id === current) ? current : materials[0][0]);
}

export function setupScrollSample() {
  const $ = id => document.getElementById(id);
  const list = $('demo-scroll'), floating = $('demo-float'), pinned = $('demo-pinned'), prefix = $('demo-prefix');
  let last = 0, distance = 0, mode = '0';
  const pieces = [...prefix.children];
  function edges(region) {
    const top = region.scrollTop <= 1;
    const bottom = region.scrollTop + region.clientHeight >= region.scrollHeight - 1;
    region.classList.toggle('can-up', !top);
    region.classList.toggle('can-down', !bottom);
    return { top, bottom };
  }
  function update() {
    const { top, bottom } = edges(list);
    edges(pinned);
    const delta = list.scrollTop - last;
    last = list.scrollTop;
    distance = Math.sign(delta) === Math.sign(distance) ? distance + delta : delta;
    if (!top && !bottom && Math.abs(distance) < 8) return;
    floating.inert = !top && (bottom || distance > 0);
    distance = 0;
  }
  function layout(value) {
    mode = value;
    pinned.replaceChildren(...pieces.slice(0, Number(value)));
    pinned.scrollTop = 0;
    prefix.replaceChildren(...pieces.slice(Number(value)));
    list.scrollTop = 0;
    update();
  }
  const filters = [...list.querySelectorAll('input')];
  function filter() {
    const value = filters.find(input => input.checked).value;
    for (const [index, item] of [...$('demo-lines').children].entries()) {
      item.hidden = value !== 'all' && (index % 2 === 0) !== (value === 'read');
    }
    list.scrollTop = 0;
    update();
  }
  filters.forEach(input => { input.onchange = filter; });
  $('demo-lines').innerHTML = Array.from({ length: 18 }, (_, n) =>
    `<div>${String(n + 1).padStart(2, '0')}<span style="--line:${48 + n * 23 % 42}%"></span>${iconSvg(n % 2 ? 'Circle' : 'CheckCircle', 18)}</div>`).join('');
  list.addEventListener('scroll', update, { passive: true });
  pinned.addEventListener('scroll', () => edges(pinned), { passive: true });
  new ResizeObserver(update).observe(list);
  floating.onclick = () => { list.scrollTop = list.scrollHeight; list.focus({ preventScroll: true }); };
  $('demo-cover-replay').onclick = () => {
    const grid = $('pane-cover');
    const targets = grid.querySelectorAll(grid.dataset.placement === 'overlay' ? '.ev-cover-card' : '.ev-cover-art');
    for (const element of targets) {
      element.classList.remove('ev-replay-cover');
      void element.offsetWidth;
      element.classList.add('ev-replay-cover');
    }
  };
  return zh => {
    bindChoice($('demo-pin'), {
      title: zh ? '滚动范围' : 'Scroll range', value: mode, onSelect: layout,
      choices: [zh ? '整页滚动' : 'Scroll entire page', zh ? '固定封面' : 'Pin cover',
        zh ? '固定封面和标签' : 'Pin cover and tags', zh ? '固定封面、标签和简介' : 'Pin cover, tags and summary']
        .map((text, index) => [String(index), text]),
    });
    layout(mode);
  };
}
