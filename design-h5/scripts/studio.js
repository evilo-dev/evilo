import { iconSvg } from './icons.js';
import { prefersReducedMotion, originFromEvent } from './motion.js';

const STORE = 'evilo_ref_motion_v1';
const paces = [[50, '慢速', 'Slow'], [74, '舒缓', 'Gentle'], [100, '标准', 'Standard'], [154, '轻快', 'Quick'], [200, '极速', 'Fast']];
const effects = {
  text:   ['文字与数字', 'Text and numbers', 320, ['roll', 'fade', 'zoom', 'none']],
  icon:   ['图标切换', 'Icons', 240, ['pop', 'slide', 'fade', 'none']],
  layout: ['布局重排', 'Layout', 460, ['smooth', 'crisp', 'spring', 'linear', 'none']],
  panel:  ['面板与状态', 'Panels and states', 220, ['slide', 'fade', 'zoom', 'none']],
  page:   ['页面切换', 'Pages', 400, ['stack', 'slide', 'fade', 'rise', 'zoom', 'none']],
  theme:  ['主题切换', 'Theme', 450, ['circle', 'wipe', 'fade', 'none']],
};
const labels = {
  none: ['无动画', 'None'], fade: ['淡入淡出', 'Fade'], slide: ['滑动', 'Slide'], zoom: ['缩放', 'Zoom'],
  roll: ['上下滚动', 'Roll'], pop: ['弹出', 'Pop'], stack: ['滑动与淡入', 'Slide and fade'], rise: ['上浮', 'Rise'],
  smooth: ['平滑', 'Smooth'], crisp: ['快速停靠', 'Snappy'], spring: ['轻弹', 'Spring'], linear: ['匀速', 'Linear'],
  circle: ['圆形展开', 'Circle'], wipe: ['横向展开', 'Wipe'],
};
const curves = {
  smooth: 'cubic-bezier(.4,0,.2,1)', crisp: 'cubic-bezier(.2,0,0,1)',
  spring: 'cubic-bezier(.24,1.28,.54,1)', linear: 'linear',
};

export function motionOptions(input) {
  const speed = input?.speed;
  const result = { speed: Number.isInteger(speed) && speed >= 50 && speed <= 200 ? speed : 100 };
  for (const [key, [, , , choices]] of Object.entries(effects)) {
    result[key] = choices.includes(input?.[key]) ? input[key] : choices[0];
  }
  return result;
}

export function motionMillis(base, speed, disabled = false) {
  return disabled ? 0 : Math.round(base * 100 / speed);
}

export function bindRange(input, output, format, changed) {
  function sync() {
    const value = input.valueAsNumber;
    const text = format(value);
    input.style.setProperty('--ev-progress', (value - Number(input.min)) / (input.max - input.min));
    input.setAttribute('aria-valuetext', text);
    output.value = text;
    return value;
  }
  input.addEventListener('input', () => {
    const value = sync();
    changed?.(value);
  });
  sync();
  return sync;
}

// Only animations started by the preview may be interrupted by a new sample.
const playing = new Map();
function stop(element) {
  playing.get(element)?.cancel();
  playing.delete(element);
}
function play(element, frames, duration, easing = curves.smooth) {
  stop(element);
  if (!duration || !element.animate || prefersReducedMotion()) return;
  const animation = element.animate(frames, { duration, easing });
  playing.set(element, animation);
  const clear = () => { if (playing.get(element) === animation) playing.delete(element); };
  animation.finished.then(clear, clear);
}

let options = motionOptions();
const duration = (key) => motionMillis(effects[key][2], options.speed, options[key] === 'none' || prefersReducedMotion());

function enter(element, key, reverse = false) {
  const style = options[key];
  const start = { opacity: 0 };
  const sign = reverse ? -1 : 1;
  switch (style) {
    case 'roll': start.transform = `translateY(${sign * 6}px)`; break;
    case 'slide': start.transform = key === 'page' ? `translateX(${sign * 10}%)` : `translateY(${sign * 8}px)`; break;
    case 'stack': start.transform = `translateX(${sign * 14}%) scale(${reverse ? .96 : 1.04})`; break;
    case 'rise': start.transform = `translateY(${sign * 24}px)`; break;
    case 'zoom': start.transform = 'scale(.92)'; break;
    case 'pop': start.transform = 'scale(.58)'; break;
  }
  play(element, [start, { opacity: 1, transform: 'none' }], duration(key), style === 'pop' ? curves.spring : curves.smooth);
}

export function showPage(element, reverse) { enter(element, 'page', reverse); }
export function showPanel(element) { enter(element, 'panel'); }
export function replaceGlyph(element, name, size = 20) {
  element.innerHTML = iconSvg(name, size);
  enter(element.firstElementChild, 'icon');
}

function applyTiming() {
  const root = document.documentElement;
  const ms = (base) => `${motionMillis(base, options.speed)}ms`;
  const variables = {
    'dur-component': ms(220), 'dur-exit': ms(180), 'dur-icon': `${duration('icon')}ms`,
    'dur-nav': ms(380), 'dur-spatial': `${duration('layout')}ms`, 'dur-sheet': ms(400),
    'dur-selection': ms(300), 'dur-capsule': ms(260), 'dur-vt': `${duration('theme')}ms`,
    'dur-replacement': `${duration('text')}ms`, 'layout-curve': curves[options.layout] || 'linear',
  };
  for (const [key, value] of Object.entries(variables)) root.style.setProperty(`--ev-${key}`, value);
  root.dataset.themeEffect = options.theme;
  root.dataset.panelEffect = options.panel;
  if (prefersReducedMotion()) for (const element of playing.keys()) stop(element);
}

export function setupStudio({ locale, toggleTheme }) {
  const $ = (id) => document.getElementById(id);
  const local = (pair) => pair[locale() === 'zh' ? 0 : 1];
  const root = document.documentElement;
  const media = window.matchMedia('(prefers-reduced-motion: reduce)');
  const reduced = $('motion-reduced-switch');
  const speed = $('motion-speed');
  const reset = $('motion-reset');
  const presets = $('motion-paces');
  const studio = $('motion-studio');
  try { options = motionOptions(JSON.parse(localStorage.getItem(STORE))); } catch { /* Session only. */ }
  const syncSpeed = bindRange(speed, $('motion-speed-value'), value => `${(value / 100).toFixed(2)}×`, value => {
    options.speed = value;
    sync();
  });
  const samples = new Map();
  const states = new Set();

  function sample(key, next, origin) {
    const stage = samples.get(key);
    if (key === 'layout') {
      const first = [...stage.children].map(el => [el, el.getBoundingClientRect().left]);
      if (next) stage.prepend(stage.lastElementChild);
      else stage.append(stage.firstElementChild);
      for (const [el] of first) stop(el);
      for (const [el, x] of first) {
        const delta = x - el.getBoundingClientRect().left;
        play(el, [{ transform: `translateX(${delta}px)` }, { transform: 'none' }], duration(key), curves[options.layout]);
      }
      return;
    }
    if (key === 'theme') {
      toggleTheme(origin);
      return;
    }
    const content = stage.firstElementChild;
    if (key === 'icon') {
      replaceGlyph(content, next ? 'BookmarkChecked' : 'Bookmark', 44);
      content.append(local(next ? ['已保存书签', 'Bookmarked'] : ['添加书签', 'Add bookmark']));
      content.dataset.saved = String(next);
      return;
    }
    if (key === 'text') content.textContent = local(next ? ['第 13 章 · 日出', 'Chapter 13 · Sunrise'] : ['第 12 章 · 星夜', 'Chapter 12 · Starlight']);
    if (key === 'page') content.innerHTML = iconSvg(next ? 'Book' : 'Browse') + local(next ? ['作品详情', 'Work details'] : ['浏览', 'Browse']);
    if (key === 'panel') content.innerHTML = iconSvg(next ? 'CheckCircle' : 'Download') + local(next ? ['已下载 3 章', '3 chapters downloaded'] : ['等待下载', 'Waiting to download']);
    if (origin) enter(content, key, !next);
  }

  function replay(key, event) {
    const next = !states.has(key);
    if (next) states.add(key); else states.delete(key);
    sample(key, next, originFromEvent(event));
  }
  function sync(save = false) {
    applyTiming();
    speed.value = options.speed;
    syncSpeed();
    const isReduced = root.dataset.reducedMotion === 'true';
    reduced.classList.toggle('is-on', isReduced);
    reduced.setAttribute('aria-checked', String(isReduced));
    $('motion-status').textContent = local(media.matches ? ['系统已减少动态效果', 'Reduced by system settings'] : isReduced
      ? ['直接显示最终状态', 'Showing final states immediately'] : ['速度越快，过渡时间越短。', 'Higher speed shortens the transition.']);
    for (const button of presets.children) button.setAttribute('aria-pressed', String(Number(button.value) === options.speed));
    for (const key of samples.keys()) {
      $(`effect-${key}`).value = options[key];
      $(`time-${key}`).textContent = `${duration(key)} ms`;
    }
    if (save) {
      try { localStorage.setItem(STORE, JSON.stringify(options)); } catch { /* The examples still work without storage. */ }
    }
  }

  function render() {
    presets.replaceChildren();
    for (const [value, zh, en] of paces) {
      const button = document.createElement('button');
      button.type = 'button';
      button.value = value;
      button.innerHTML = `<span>${local([zh, en])}<small>${value / 100}×</small></span>${iconSvg('Check', 15)}`;
      button.addEventListener('click', e => { options.speed = value; sync(true); replay('text', e); });
      presets.append(button);
    }
    studio.replaceChildren();
    samples.clear();
    states.clear();
    for (const [key, [zh, en, , choices]] of Object.entries(effects)) {
      const section = document.createElement('section');
      section.className = 'ev-effect';
      const title = local([zh, en]);
      const action = local(key === 'theme' ? ['切换', 'Switch'] : ['预览', 'Preview']);
      section.innerHTML = `
        <div class="ev-effect-header">
          <h2 class="ev-section-title"><label for="effect-${key}">${title}</label><span class="ev-row-sub" id="time-${key}"></span></h2>
          <button class="ev-btn ev-btn-sm" type="button" aria-label="${action} ${title}">${iconSvg(key === 'theme' ? 'Sun' : 'Play', 17)}${action}</button>
        </div>
        <select id="effect-${key}">${choices.map(id => `<option value="${id}">${local(labels[id])}</option>`).join('')}</select>
        <div class="ev-stage" data-channel="${key}"><div class="ev-sample"></div></div>`;
      const stage = section.querySelector('.ev-stage');
      samples.set(key, stage);
      if (key === 'layout') stage.innerHTML = '<span>01</span><span>02</span><span>03</span>';
      else if (key === 'theme') stage.innerHTML = `<div class="ev-sample">${iconSvg('Palette')}${local(['日间与夜间', 'Light and dark'])}</div>`;
      else sample(key, false);
      section.querySelector('button').addEventListener('click', e => replay(key, e));
      section.querySelector('select').addEventListener('change', e => {
        options[key] = e.target.value;
        sync(true);
        if (key !== 'theme') replay(key, e);
      });
      studio.append(section);
    }
    sync();
  }
  speed.addEventListener('change', e => { sync(true); replay('text', e); });
  media.addEventListener('change', () => sync());
  reduced.addEventListener('click', () => {
    root.dataset.reducedMotion = String(root.dataset.reducedMotion !== 'true');
    sync();
  });
  reset.addEventListener('click', () => {
    options = motionOptions();
    delete root.dataset.reducedMotion;
    render();
    sync(true);
  });
  return render;
}
