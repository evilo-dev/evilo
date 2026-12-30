import { iconSvg } from './icons.js';
import { bindChoice, closeChoice } from './choice.js';
import { prefersReducedMotion } from './motion.js';

const STORE = 'evilo_ref_motion_v1';
const paces = [[50, '慢速', 'Slow'], [74, '舒缓', 'Gentle'], [100, '标准', 'Standard'], [154, '轻快', 'Quick'], [200, '极速', 'Fast']];
const effects = {
  text:   ['文字与数字', 'Text and numbers', 320, ['roll', 'wipe', 'matrix', 'blur', 'decode', 'wave', 'flip', 'elastic', 'glitch', 'fade', 'zoom', 'none']],
  icon:   ['图标切换', 'Icons', 240, ['bounce', 'pop', 'rotate', 'flip', 'blur', 'slide', 'fade', 'none']],
  layout: ['布局重排', 'Layout', 460, ['smooth', 'crisp', 'spring', 'glide', 'linear', 'none']],
  panel:  ['面板与状态', 'Panels and states', 220, ['slide', 'fade', 'zoom', 'blurRise', 'none']],
  page:   ['页面切换', 'Pages', 400, ['stack', 'short', 'offset', 'slide', 'fade', 'rise', 'zoom', 'blur', 'flip', 'wipe', 'none']],
  theme:  ['主题切换', 'Theme', 450, ['circle', 'diamond', 'wipe', 'diagonal', 'dissolve', 'fade', 'none']],
};
const labels = {
  none: ['无动画', 'None'], fade: ['淡入淡出', 'Fade'], slide: ['滑动', 'Slide'], zoom: ['缩放', 'Zoom'],
  roll: ['上下滚动', 'Roll'], pop: ['弹出', 'Pop'], stack: ['滑动与淡入', 'Slide and fade'], rise: ['上浮', 'Rise'],
  smooth: ['平滑', 'Smooth'], crisp: ['快速停靠', 'Snappy'], spring: ['轻弹', 'Spring'], linear: ['匀速', 'Linear'],
  circle: ['圆形展开', 'Circle'], wipe: ['横向展开', 'Wipe'], diamond: ['菱形展开', 'Diamond'],
  diagonal: ['斜向扫过', 'Diagonal sweep'], dissolve: ['模糊溶解', 'Blur dissolve'],
  short: ['经典短滑', 'Classic short slide'], offset: ['错位滑动', 'Offset slide'],
  bounce: ['弹性跃动', 'Bounce'], rotate: ['旋转缩放', 'Rotate and scale'], flip: ['立体翻转', 'Flip'],
  blur: ['模糊切换', 'Blur'], blurRise: ['模糊上浮', 'Blur and rise'], glide: ['滑行', 'Glide'],
  elastic: ['弹性缩放', 'Elastic pop'], wave: ['波浪', 'Wave'], decode: ['逐字解码', 'Decode'],
  matrix: ['点阵', 'Dot matrix'], glitch: ['错频', 'Glitch shift'],
};
const curves = {
  smooth: 'cubic-bezier(.4,0,.2,1)', crisp: 'cubic-bezier(.2,0,0,1)',
  spring: 'cubic-bezier(.24,1.28,.54,1)', glide: 'cubic-bezier(.16,1,.3,1)', linear: 'linear',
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
  return animation;
}

let options = motionOptions();
function duration(key) {
  const pageTime = { short: 460, offset: 380, stack: 500 }[options.page];
  const base = (key === 'page' && pageTime) || effects[key][2];
  return motionMillis(base, options.speed, options[key] === 'none' || prefersReducedMotion());
}

function enter(element, key, reverse = false, leaving = false) {
  const style = options[key];
  stop(element);
  if (!duration(key)) return;
  const start = { opacity: 0 };
  const sign = reverse !== leaving ? -1 : 1;
  const behind = reverse !== leaving;
  let easing = curves.smooth;
  let frames;
  switch (style) {
    case 'roll': start.transform = `translateY(${sign * 6}px)`; break;
    case 'slide':
      if (key === 'page') {
        start.opacity = 1;
        start.transform = `translateX(${sign * 100}%)`;
      } else start.transform = `translateY(${sign * 8}px)`;
      break;
    case 'short': start.transform = `translateX(${sign * 20}px)`; break;
    case 'offset': {
      const tx = `translateX(${sign * (behind ? 28 : 56)}px)`;
      frames = [{ transform: tx, opacity: 0 }, { opacity: 0, offset: leaving ? 182 / 380 : 32 / 380 },
        { opacity: 1, offset: leaving ? 332 / 380 : 232 / 380 }, { opacity: 1, transform: 'none' }];
      easing = 'cubic-bezier(.48,.19,.1,1)'; break;
    }
    case 'stack': {
      const scale = behind ? .95 : leaving ? 1.06 : 1.15;
      start.transform = `translateX(${sign * (behind ? 18 : 100)}%) scale(${scale})`;
      start.opacity = behind ? .68 : 0;
      // Exit frames are reversed below. Hold the foreground through the first 100 ms of a pop.
      frames = leaving && !behind
        ? [start, { opacity: 0, offset: .2 }, { transform: 'none', opacity: 1, offset: .8 }, { transform: 'none', opacity: 1 }]
        : [start, { opacity: 1, offset: .6 }, { transform: 'translateX(0) scale(1.005)', offset: .8 }, { transform: 'none', opacity: 1 }];
      easing = 'cubic-bezier(.48,.19,.05,1.03)'; break;
    }
    case 'rise': start.transform = `translateY(${sign * 24}px)`; break;
    case 'zoom': start.transform = 'scale(.92)'; break;
    case 'pop': start.transform = 'scale(.58)'; break;
    case 'rotate': start.transform = 'rotate(-135deg) scale(.55)'; break;
    case 'flip': start.transform = `perspective(720px) rotateY(${sign * 78}deg)`; break;
    case 'blurRise': start.transform = 'translateY(12px)'; start.filter = 'blur(7px)'; break;
    case 'blur': start.filter = 'blur(8px)'; break;
    case 'wipe':
      // Page wipes mask only the foreground. Hold the other page until the wipe finishes.
      if (key === 'page' && behind) frames = [{ opacity: 1 }, { opacity: 1 }];
      else start.clipPath = sign > 0 ? 'inset(0 100% 0 0)' : 'inset(0 0 0 100%)';
      break;
    case 'bounce': case 'elastic':
      frames = [{ opacity: 0, transform: 'translateY(15%) scale(.56)' },
        { opacity: 1, transform: 'translateY(-8%) scale(1.14)', offset: .55 },
        { transform: 'translateY(2%) scale(.96)', offset: .82 }, { transform: 'none' }]; break;
    case 'glitch': frames = [-9, 6, -4, 2, 0].map((x, i) => ({ transform: `translateX(${x}px)`, opacity: .2 + i * .2 })); break;
    case 'matrix': frames = [{ opacity: 0, maskSize: '8px 8px' }, { opacity: 1, maskSize: '2px 2px' }]
      .map(frame => ({ ...frame, maskImage: 'radial-gradient(black 1.5px, transparent 2px)' })); break;
    case 'wave': case 'decode': {
      // Keep the accessible string intact; only the paint of each character changes.
      const chars = Array.from(element.textContent);
      const line = document.createElement('span');
      element.replaceChildren(line);
      line.replaceChildren(...chars.map((char, i) => {
        const span = document.createElement('span');
        span.textContent = char;
        span.style.whiteSpace = 'pre';
        span.style.display = 'inline-block';
        const offset = i / chars.length * .65;
        const begin = { opacity: 0, transform: style === 'wave' ? 'translateY(55%)' : 'scaleX(.25)' };
        play(span, [begin, { ...begin, offset }, { opacity: 1, transform: 'none', offset: offset + .35 }],
          duration(key), style === 'decode' ? 'steps(5)' : 'linear');
        return span;
      }));
      return;
    }
  }
  const end = { opacity: 1, transform: 'none' };
  if (start.filter) end.filter = 'blur(0)';
  if (start.clipPath) end.clipPath = 'inset(0)';
  frames ??= [start, end];
  if (leaving) frames = frames.reverse().map(f => f.offset == null ? f : { ...f, offset: 1 - f.offset });
  return play(element, frames, duration(key), easing);
}

// The outgoing view remains painted, but never receives focus or pointer events.
let finishExit;
export function showPage(element, reverse, old, scroll = 0) {
  finishExit?.();
  if (old) stop(old);
  if (old && old !== element && duration('page')) {
    old.inert = true;
    old.style.setProperty('--exit-top', `${-scroll}px`);
    old.classList.add('is-leaving');
    old.classList.toggle('is-front', reverse);
    const finish = () => {
      if (finishExit !== finish) return;
      finishExit = undefined;
      stop(old);
      old.classList.remove('is-leaving', 'is-front');
      old.style.removeProperty('--exit-top');
    };
    finishExit = finish;
    const exit = enter(old, 'page', reverse, true);
    if (exit) exit.finished.then(finish, finish); else finish();
  }
  enter(element, 'page', reverse);
}
export function showPanel(element) { enter(element, 'panel'); }
export function showIcon(element) { enter(element, 'icon'); }
export function showText(element) { enter(element, 'text'); }
export function replaceGlyph(element, name, size = 20) {
  element.innerHTML = iconSvg(name, size);
  enter(element.firstElementChild, 'icon');
}

function applyTiming() {
  const root = document.documentElement;
  const ms = base => `${motionMillis(base, options.speed)}ms`;
  const panel = duration('panel');
  const variables = {
    'dur-component': `${panel}ms`, 'dur-exit': panel ? ms(180) : '0ms', 'dur-panel': `${panel}ms`,
    'dur-icon': `${duration('icon')}ms`, 'dur-spin': ms(900),
    'dur-nav': ms(380), 'dur-spatial': `${duration('layout')}ms`, 'dur-sheet': panel ? ms(400) : '0ms',
    'dur-selection': ms(300), 'dur-capsule': ms(260), 'dur-vt': `${duration('theme')}ms`, 'dur-disc': ms(640),
    'dur-replacement': `${duration('text')}ms`, 'layout-curve': curves[options.layout] || 'linear',
  };
  for (const [key, value] of Object.entries(variables)) root.style.setProperty(`--ev-${key}`, value);
  root.dataset.themeEffect = options.theme;
  root.dataset.panelEffect = options.panel;
  root.dataset.iconEffect = options.icon;
  if (prefersReducedMotion()) for (const element of playing.keys()) stop(element);
}

// A sample has its own pair of layers, never the shell's route or theme state.
function swapSample(stage, key, next, html, animate) {
  const previous = stage.lastElementChild;
  for (const child of stage.children) stop(child);
  const current = document.createElement('div');
  current.className = 'ev-sample';
  current.dataset.next = String(next);
  current.innerHTML = html;
  if (!animate || !previous || !duration(key)) {
    stage.replaceChildren(current);
    return;
  }
  previous.inert = true;
  // Keep at most one outgoing layer, even if a replay interrupts the previous one.
  stage.replaceChildren(previous, current);
  let animation;
  if (key === 'page') {
    if (!next) previous.style.zIndex = '1';
    animation = enter(previous, key, !next, true);
    enter(current, key, !next);
  } else {
    // Reuse the real reveal masks. On a light-mode return the old dark layer contracts.
    const contract = options.theme === 'circle' && !next;
    const layer = contract ? previous : current;
    const reveal = options.theme === 'circle' ? (contract ? 'contract' : 'expand') : options.theme;
    previous.removeAttribute('data-reveal');
    previous.style.removeProperty('animation-name');
    if (options.theme === 'circle') {
      const radius = Math.hypot(stage.clientWidth, stage.clientHeight) / 2;
      layer.style.setProperty('--ev-vt-cover', `${radius / .6}px`);
    }
    layer.dataset.reveal = reveal;
    layer.style.animationName = `ev-vt-${reveal}`;
    animation = layer.getAnimations?.()[0];
  }
  const finish = () => {
    previous.remove();
    if (!current.inert) {
      current.removeAttribute('data-reveal');
      current.style.removeProperty('animation-name');
    }
  };
  if (animation) animation.finished.then(finish, finish); else finish();
}

export function setupStudio({ locale }) {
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
  const pickers = new Map();
  const states = new Set();

  function sample(key, next, animate = false) {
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
    if (key === 'theme' || key === 'page') {
      const html = key === 'theme'
        ? iconSvg(next ? 'Moon' : 'Sun', 28) + local(next ? ['夜间', 'Dark'] : ['日间', 'Light'])
        : iconSvg(next ? 'Book' : 'Browse') + local(next ? ['作品详情', 'Work details'] : ['浏览', 'Browse']);
      swapSample(stage, key, next, html, animate);
      return;
    }
    const content = stage.firstElementChild;
    if (key === 'icon') {
      content.innerHTML = iconSvg(next ? 'BookmarkChecked' : 'Bookmark', 44);
      content.append(local(next ? ['已保存书签', 'Bookmarked'] : ['添加书签', 'Add bookmark']));
      content.dataset.saved = String(next);
      if (animate) enter(content.firstElementChild, key);
      return;
    }
    if (key === 'text') content.textContent = local(next ? ['第 13 章 · 日出', 'Chapter 13 · Sunrise'] : ['第 12 章 · 星夜', 'Chapter 12 · Starlight']);
    if (key === 'panel') content.innerHTML = iconSvg(next ? 'CheckCircle' : 'Download') + local(next ? ['已下载 3 章', '3 chapters downloaded'] : ['等待下载', 'Waiting to download']);
    if (animate) enter(content, key, !next);
  }

  function replay(key) {
    const next = !states.has(key);
    if (next) states.add(key); else states.delete(key);
    sample(key, next, true);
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
      pickers.get(key)(options[key]);
      $(`time-${key}`).textContent = `${duration(key)} ms`;
    }
    if (save) {
      try { localStorage.setItem(STORE, JSON.stringify(options)); } catch { /* The examples still work without storage. */ }
    }
  }

  function render() {
    closeChoice();
    pickers.clear();
    presets.replaceChildren();
    for (const [value, zh, en] of paces) {
      const button = document.createElement('button');
      button.type = 'button';
      button.value = value;
      button.innerHTML = `<span>${local([zh, en])}<small>${value / 100}×</small></span>${iconSvg('Check', 15)}`;
      button.addEventListener('click', () => { options.speed = value; sync(true); replay('text'); });
      presets.append(button);
    }
    studio.replaceChildren();
    samples.clear();
    states.clear();
    for (const [key, [zh, en, , choices]] of Object.entries(effects)) {
      const section = document.createElement('section');
      section.className = 'ev-effect';
      const title = local([zh, en]);
      const action = local(['预览', 'Preview']);
      section.innerHTML = `
        <div class="ev-effect-header">
          <h2 class="ev-section-title"><label for="effect-${key}">${title}</label><span class="ev-row-sub" id="time-${key}"></span></h2>
          <button class="ev-btn ev-btn-sm" type="button" aria-label="${action} ${title}">${iconSvg(key === 'theme' ? 'Sun' : 'Play', 17)}${action}</button>
        </div>
        <button type="button" id="effect-${key}"></button>
        <div class="ev-stage" data-channel="${key}"><div class="ev-sample"></div></div>`;
      const stage = section.querySelector('.ev-stage');
      samples.set(key, stage);
      if (key === 'layout') stage.innerHTML = '<span>01</span><span>02</span><span>03</span>';
      else sample(key, false);
      section.querySelector('button').addEventListener('click', () => replay(key));
      pickers.set(key, bindChoice(section.querySelector(`#effect-${key}`), {
        title, choices: choices.map(id => [id, local(labels[id])]), value: options[key],
        onSelect(value) {
          options[key] = value;
          sync(true);
          replay(key);
        },
      }));
      studio.append(section);
    }
    sync();
  }
  speed.addEventListener('change', () => { sync(true); replay('text'); });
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
