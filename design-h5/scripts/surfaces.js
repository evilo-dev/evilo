import { bindChoice } from './choice.js';
import { HISTORY_CHIP_PALETTES, historyChipRole } from './components.js';
import { iconSvg } from './icons.js';
import { PALETTE_PRESETS, intToRgb, rgbToHex } from './palettes.js';
import { afterExit, prefersReducedMotion } from './motion.js';
import { replaceGlyph } from './studio.js';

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

const $ = id => document.getElementById(id);

export function setupSearchSample(showToast) {
  const input = $('demo-search-input'), clear = $('demo-search-clear'), reset = $('demo-history-clear');
  const heading = $('demo-history-heading'), host = $('demo-history-chips'), count = $('demo-count');
  let history = ['星海漂流', '群山以北', '科幻', '已完结'];
  let sort = 'recent', locale, palette;
  const sample = $('demo-search-results'), panel = $('demo-history-panel');
  let last = 0, distance = 0;
  sample.addEventListener('scroll', () => {
    const delta = sample.scrollTop - last;
    last = sample.scrollTop;
    if (!delta) return;
    distance = distance * delta < 0 ? delta : distance + delta;
    if (last > 0 && Math.abs(distance) < 8) return;
    const hide = distance > 0 && last > 0;
    panel.inert = hide;
    panel.classList.toggle('is-collapsed', hide);
    if (!hide && history.length) heading.hidden = host.hidden = false;
    distance = 0;
  }, { passive: true });

  function sync() {
    clear.disabled = !input.value;
    clear.classList.toggle('is-visible', !clear.disabled);
    count.textContent = String(history.length);
    reset.disabled = !history.length;
    heading.hidden = host.hidden = !host.childElementCount || Boolean(input.value.trim());
  }
  function record(term) {
    const key = term.toLowerCase();
    history = [term, ...history.filter(t => t.toLowerCase() !== key)].slice(0, 8);
    render();
  }
  function fill(value) {
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.focus();
  }
  function render() {
    const terms = [...history];
    if (sort === 'oldest') terms.reverse();
    if (sort === 'title') terms.sort((a, b) => a.localeCompare(b, locale));
    host.replaceChildren(...terms.map(term => {
      const [bg, fg] = palette[historyChipRole(term)];
      const chip = document.createElement('span');
      chip.className = 'ev-history-chip';
      chip.style.setProperty('--chip-bg', bg);
      chip.style.setProperty('--chip-fg', fg);
      const pick = document.createElement('button');
      pick.className = 'ev-history-chip-pick';
      pick.type = 'button';
      const label = document.createElement('span');
      label.textContent = term;
      pick.append(label);
      pick.onclick = () => {
        if (chip.inert) return;
        fill(term);
        record(term);
        showToast(`${locale === 'zh' ? '已填入搜索词' : 'Selected query'}: ${term}`);
      };
      const remove = document.createElement('button');
      remove.className = 'ev-history-chip-remove';
      remove.type = 'button';
      remove.setAttribute('aria-label', `${locale === 'zh' ? '移除' : 'Remove'} ${term}`);
      remove.innerHTML = iconSvg('Close', 13);
      remove.onclick = () => {
        if (chip.inert) return;
        history = history.filter(t => t !== term);
        chip.inert = true;
        chip.classList.add('is-leaving');
        sync();
        // A new submission may already have replaced this chip, even for the same term.
        afterExit(chip, () => {
          if (chip.parentElement !== host) return;
          chip.remove();
          sync();
        });
      };
      chip.append(pick, remove);
      return chip;
    }));
    sync();
  }

  clear.onclick = () => fill('');
  reset.onclick = () => {
    history = [];
    render();
    input.focus();
  };
  input.addEventListener('input', () => {
    panel.inert = false;
    panel.classList.remove('is-collapsed');
    sync();
  });
  input.addEventListener('keydown', e => {
    if (e.key !== 'Enter' || e.repeat || e.isComposing || e.keyCode === 229) return;
    const term = input.value.trim();
    if (!term || term.length > 160 || /[\u0000-\u001f\u007f-\u009f]/.test(term)) return;
    record(term);
    showToast(`${locale === 'zh' ? '已记录搜索词' : 'Saved query'}: ${term}`);
  });
  return (language, tone) => {
    if (locale !== language) {
      locale = language;
      const zh = locale === 'zh';
      input.placeholder = zh ? '搜索关键词' : 'Search keywords';
      input.setAttribute('aria-label', input.placeholder);
      clear.setAttribute('aria-label', zh ? '清除输入' : 'Clear input');
      reset.setAttribute('aria-label', zh ? '清空搜索历史' : 'Clear search history');
      bindChoice($('demo-sort'), {
        title: zh ? '排序方式' : 'Sort order', icon: 'Tune', iconOnly: true, value: sort,
        choices: [['recent', zh ? '最近在前' : 'Newest first'], ['oldest', zh ? '最早在前' : 'Oldest first'], ['title', zh ? '标题' : 'Title']],
        onSelect: value => { sort = value; render(); },
      });
    }
    palette = HISTORY_CHIP_PALETTES[tone] || HISTORY_CHIP_PALETTES.light;
    render();
  };
}

export function setupProgressSample(schedule = setTimeout) {
  const start = $('sim-refresh-btn'), banner = $('sim-status-reveal'), dismiss = $('sim-banner-dismiss');
  const progress = $('sim-progress-fill'), label = $('sim-progress-label');
  banner.inert = true;
  function update(count) {
    progress.value = count;
    progress.classList.toggle('is-complete', count === progress.max);
    label.textContent = `${count} / ${progress.max}`;
    dismiss.disabled = count < progress.max;
    start.classList.toggle('is-spinning', dismiss.disabled);
  }
  start.onclick = () => {
    if (dismiss.disabled) return;
    update(0);
    banner.inert = false;
    banner.classList.add('is-open');
    [1, 3, 5, progress.max].forEach((count, i) => schedule(() => update(count), (i + 1) * 280));
  };
  dismiss.onclick = () => {
    if (dismiss.disabled) return;
    if (document.activeElement === dismiss) (start.inert ? $('sim-subpage-btn') : start).focus({ preventScroll: true });
    banner.inert = true;
    banner.classList.remove('is-open');
  };
}

// Artwork is inline and independent of the application palette. No images are fetched.
export function setupCoverStyles() {
  const grid = $('pane-cover'), style = $('demo-art-style'), palette = $('demo-art-palette');
  const color = $('demo-art-color'), motion = $('demo-art-motion');
  const cards = [...grid.querySelectorAll('.ev-cover-art')];
  const drawings = cards.map(card => card.firstElementChild.cloneNode(true));
  const colors = PALETTE_PRESETS.map(p => [rgbToHex(intToRgb(p.seeds[0])), p.zh, p.en]);
  color.value = colors[0][0];
  for (const [value, zh, en] of [['', '跟随主题', 'Use theme'], ...colors, ['custom', '自定义', 'Custom']]) {
    const option = document.createElement('option');
    option.value = value;
    option.dataset.zh = zh;
    option.dataset.en = en;
    option.textContent = zh;
    palette.append(option);
  }
  const paint = () => {
    const custom = palette.value === 'custom';
    $('demo-art-custom').hidden = !custom;
    grid.style.setProperty('--art-color', custom ? color.value : palette.value);
    grid.toggleAttribute('data-still', !motion.checked || motion.disabled);
  };
  const update = () => {
    const disabled = grid.dataset.placement === 'coverless';
    for (const input of [style, palette, color]) input.disabled = disabled;
    motion.disabled = disabled || style.value === 'solid';
    cards.forEach((card, index) => {
      const art = style.value === 'pair' ? ['peaks', 'orbit'][index] : style.value;
      card.classList.remove('ev-peaks', 'ev-orbit', 'ev-wash', 'ev-solid');
      card.classList.add(`ev-${art}`);
      card.replaceChildren();
      if (art === 'peaks' || art === 'orbit') card.append(drawings[art === 'peaks' ? 0 : 1].cloneNode(true));
      if (art === 'wash') {
        const sheen = document.createElement('span');
        sheen.className = 'ev-sheen';
        card.append(sheen);
      }
    });
    paint();
  };
  palette.onchange = color.oninput = motion.onchange = paint;
  style.onchange = update;
  update();
  return update;
}

// Use the same measured 12px side insets as the native group selector. A long
// name must still leave room for a hint of the next group in a narrow viewport.
export function setupGroupTrack(track) {
  const labels = [...track.querySelectorAll('button span')];
  const update = () => {
    if (!track.clientWidth) return;
    const widest = Math.max(...labels.map(label => label.scrollWidth));
    track.classList.toggle('has-overflow', Math.max(48, widest + 24) * labels.length > track.clientWidth);
  };
  const observer = new ResizeObserver(update);
  observer.observe(track);
  labels.forEach(label => observer.observe(label));
  track.addEventListener('click', event => event.target.closest('button')?.scrollIntoView({ block: 'nearest', inline: 'nearest' }));
  update();
}

export function setupSheetEdges(viewport) {
  const edge = px => `${Math.min(16, Math.max(0, px))}px`;
  const refresh = () => {
    const remaining = viewport.scrollHeight - viewport.clientHeight - viewport.scrollTop;
    viewport.style.setProperty('--top', edge(viewport.scrollTop));
    viewport.style.setProperty('--bottom', edge(remaining));
  };
  viewport.addEventListener('scroll', refresh, { passive: true });
  const observer = new ResizeObserver(refresh);
  observer.observe(viewport);
  for (const element of viewport.children) observer.observe(element);
  refresh();
  return () => { viewport.scrollTop = 0; refresh(); };
}

export function setupScrollSample() {
  const list = $('demo-scroll'), floating = $('demo-float'), pinned = $('demo-pinned'), prefix = $('demo-prefix');
  const topButton = $('demo-jump-top'), bottomButton = $('demo-jump-bottom'), backButton = $('demo-jump-back');
  let saved = null;
  function jump(to) {
    if (to === 'back') {
      if (saved === null) return;
      list.scrollTop = saved;
      saved = null;
    } else {
      saved ??= list.scrollTop;
      list.scrollTop = to === 'top' ? 0 : Math.max(0, list.scrollHeight - list.clientHeight);
    }
    update();
  }
  topButton.onclick = () => jump('top');
  backButton.onclick = () => jump('back');
  bottomButton.onclick = () => jump('bottom');
  const compact = $('demo-compact');
  compact.onclick = () => {
    const enabled = compact.getAttribute('aria-pressed') !== 'true';
    compact.setAttribute('aria-pressed', String(enabled));
    document.querySelector('.ev-pin-stage').classList.toggle('is-compact', enabled);
  };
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
    topButton.disabled = top;
    bottomButton.disabled = bottom;
    backButton.disabled = saved === null;
    edges(pinned);
    const delta = list.scrollTop - last;
    last = list.scrollTop;
    if (!top && !bottom) {
      if (!delta) return; // The viewport can resize partway through a gesture.
      distance = Math.sign(delta) === Math.sign(distance) ? distance + delta : delta;
      if (Math.abs(distance) < 8) return;
    }
    floating.inert = !top && (bottom || distance > 0);
    distance = 0;
  }
  function layout(value) {
    saved = null;
    mode = value;
    pinned.replaceChildren(...pieces.slice(0, Number(value)));
    pinned.scrollTop = 0;
    prefix.replaceChildren(...pieces.slice(Number(value)));
    list.scrollTop = 0;
    update();
  }
  const filters = [...list.querySelectorAll('input[type="radio"]')];
  const query = $('demo-line-search'), order = $('demo-line-order');
  function filter() {
    saved = null;
    const value = filters.find(input => input.checked).value;
    let count = 0;
    for (const [index, item] of [...$('demo-lines').children].entries()) {
      item.hidden = !String(index + 1).padStart(2, '0').includes(query.value.trim()) ||
        (value !== 'all' && (index % 2 === 0) !== (value === 'read'));
      if (!item.hidden) count++;
    }
    $('demo-chapters-count').textContent = String(count);
    update();
  }
  filters.forEach(input => { input.onchange = () => { list.scrollTop = 0; filter(); }; });
  query.oninput = filter;
  order.onclick = () => {
    saved = null; update();
    const reversed = order.getAttribute('aria-pressed') !== 'true';
    order.setAttribute('aria-pressed', String(reversed));
    $('demo-lines').classList.toggle('is-reversed', reversed);
  };
  $('demo-lines').innerHTML = Array.from({ length: 18 }, (_, n) =>
    `<div>${String(n + 1).padStart(2, '0')}<span style="--line:${48 + n * 23 % 42}%"></span>${iconSvg(n % 2 ? 'Circle' : 'CheckCircle', 18)}</div>`).join('');
  list.addEventListener('scroll', update, { passive: true });
  list.addEventListener('scrollend', () => { distance = 0; });
  pinned.addEventListener('scroll', () => edges(pinned), { passive: true });
  const regions = new ResizeObserver(update);
  regions.observe(list);
  regions.observe(pinned);
  new ResizeObserver(() => {
    if (floating.offsetHeight) list.parentElement.style.setProperty('--action-space', `${floating.offsetHeight + 28}px`);
  }).observe(floating);
  const favorite = $('demo-favorite');
  favorite.onclick = () => {
    const saved = favorite.getAttribute('aria-pressed') !== 'true';
    favorite.setAttribute('aria-pressed', String(saved));
    favorite.classList.toggle('ev-btn-outlined', !saved);
    favorite.classList.toggle('ev-btn-accent', saved);
    replaceGlyph(favorite.firstElementChild, saved ? 'FavoriteFilled' : 'Favorite', 24);
    $('demo-categories').hidden = !saved;
  };
  $('demo-read').onclick = () => { list.scrollTop = list.scrollHeight; list.focus({ preventScroll: true }); };
  let replayTargets = [];
  function stopReplay() {
    for (const element of replayTargets) element.classList.remove('ev-replay-cover');
    replayTargets = [];
  }
  $('demo-cover-sync').onchange = stopReplay;
  $('demo-cover-replay').onclick = () => {
    // Never compound the card and artwork fades when switching timing mid-replay.
    stopReplay();
    if (prefersReducedMotion() || document.documentElement.dataset.panelEffect === 'none') return;
    const grid = $('pane-cover');
    const targets = grid.querySelectorAll($('demo-cover-sync').checked ? '.ev-cover-card' : '.ev-cover-art');
    replayTargets = targets;
    void grid.offsetWidth;
    for (const element of targets) {
      element.classList.add('ev-replay-cover');
      afterExit(element, () => {
        if (replayTargets === targets) element.classList.remove('ev-replay-cover');
      });
    }
  };
  return zh => {
    topButton.setAttribute('aria-label', zh ? '回到顶部' : 'Go to top');
    bottomButton.setAttribute('aria-label', zh ? '跳到底部' : 'Go to bottom');
    backButton.setAttribute('aria-label', zh ? '回到原位' : 'Return to saved position');
    list.setAttribute('aria-label', zh ? '滚动示例' : 'Scroll sample');
    query.placeholder = zh ? '搜索章节编号' : 'Find chapter number';
    query.setAttribute('aria-label', query.placeholder);
    order.setAttribute('aria-label', zh ? '倒序排列' : 'Newest first');
    $('sheet-close-btn').setAttribute('aria-label', zh ? '关闭' : 'Close');
    favorite.setAttribute('aria-label', zh ? '收藏' : 'Favorite');
    $('demo-categories').setAttribute('aria-label', zh ? '设置分类' : 'Assign categories');
    bindChoice($('demo-pin'), {
      title: zh ? '滚动范围' : 'Scroll range', value: mode, onSelect: layout,
      choices: [zh ? '整页滚动' : 'Scroll entire page', zh ? '固定封面' : 'Pin cover',
        zh ? '固定封面和标签' : 'Pin cover and tags', zh ? '固定封面、标签和简介' : 'Pin cover, tags and summary']
        .map((text, index) => [String(index), text]),
    });
    update();
  };
}

// Local strings only; the reference never sends text or asks for a credential.
export function setupReadingSample() {
  const buttons = $('demo-script').querySelectorAll('button');
  const sample = $('demo-passage'), translate = $('demo-translate');
  const previous = $('demo-reading-prev'), next = $('demo-reading-next');
  const passages = [
    [sample.textContent, '书架上的故事，随风翻开了下一页。', '書架上的故事，隨風翻開了下一頁。', 'A breeze turned the next page of the story on the shelf.'],
    ['书頁之间，夾着一张旧车票。', '书页之间，夹着一张旧车票。', '書頁之間，夾着一張舊車票。', 'An old train ticket was tucked between the pages.'],
  ];
  let selected = 0, translated = false, page = 0;
  function display() {
    sample.lang = translated ? 'en' : ['zh', 'zh-Hans', 'zh-Hant'][selected];
    sample.textContent = passages[page][translated ? 3 : selected];
    translate.setAttribute('aria-pressed', String(translated));
    previous.disabled = page === 0;
    next.disabled = page === passages.length - 1;
  }
  buttons.forEach((button, i) => button.addEventListener('click', () => { selected = i; display(); }));
  translate.addEventListener('click', () => { translated = !translated; display(); });
  previous.addEventListener('click', () => { if (page > 0) { page--; translated = false; display(); } });
  next.addEventListener('click', () => { if (!next.disabled) { page++; translated = false; display(); } });
  display();
}
