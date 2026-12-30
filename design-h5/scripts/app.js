/* ==========================================================================
   evilo Design System Reference — Interactive Shell & Primitives Controller
   ========================================================================== */

import {
  PALETTE_PRESETS,
  DEFAULT_CUSTOM_SEEDS,
  TYPE_SCALE,
  SCHEME_TO_CSS_VAR,
  computeEviloScheme,
  applySchemeToRoot,
  hexToRgb,
  themeForeground,
} from './palettes.js';
import { EVILO_ICONS, iconSvg } from './icons.js';
import { createToastController } from './toast.js';
import { bindRange, replaceGlyph, setupStudio, showPage, showPanel, showIcon, showText } from './studio.js';
import { bindChoice, closeChoice } from './choice.js';
import { renderGlass, setupScrollSample } from './surfaces.js';
import {
  MOTION_SPECS,
  prefersReducedMotion,
  originFromEvent,
  runThemeReveal,
  capsuleMagneticPosition,
  capsuleOverscroll,
  syncSlidingIndicator,
} from './motion.js';
import {
  NAV_VIEWS,
  SURFACE_TIERS,
  RADIUS_SCALE,
  BREAKPOINT_SPECS,
  HISTORY_CHIP_PALETTES,
  historyChipRole,
} from './components.js';

const STORAGE = {
  palette: 'evilo_ref_palette',
  tone: 'evilo_ref_tone',
  locale: 'evilo_ref_locale',
  view: 'evilo_ref_view',
  collapsed: 'evilo_ref_sidebar_collapsed',
  seeds: 'evilo_ref_seeds',
};

const state = {
  palette: 'monochrome',
  tone: 'light',
  locale: 'zh',
  view: 'foundations',
  customSeeds: [...DEFAULT_CUSTOM_SEEDS],
  iconPx: 24,
  iconGrid: false,
  historyTerms: ['星海漂流', '群山以北', '科幻', '已完结'],
  capsuleKind: 'manga',
  capsuleMenu: null,
};

const $ = (id) => document.getElementById(id);

/* ==========================================================================
   Toast (EviloToast — 5s auto-dismiss with smooth countdown bar)
   ========================================================================== */
const toastController = createToastController({
  toast: $('ev-toast'), text: $('ev-toast-text'),
  bar: $('ev-toast-bar'), close: $('ev-toast-close'),
});

function showToast(message) {
  return toastController.show(message);
}

async function copyText(value) {
  try {
    await navigator.clipboard.writeText(value);
  } catch (_) {
    const ta = document.createElement('textarea');
    ta.value = value;
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    document.execCommand('copy');
    ta.remove();
  }
  showToast(state.locale === 'zh' ? `已复制：${value}` : `Copied: ${value}`);
}

/* ==========================================================================
   Inline SVG Icon Hydration
   ========================================================================== */
function hydrateStaticIcons(root = document) {
  root.querySelectorAll('[data-ev-icon]').forEach((slot) => {
    const name = slot.dataset.evIcon;
    const size = Number(slot.dataset.evSize || 20);
    slot.innerHTML = iconSvg(name, size);
  });
}

/* ==========================================================================
   Bilingual (zh / en) Synchronizer
   ========================================================================== */
function syncAdaptiveChoices() {
  document.querySelectorAll('[data-adaptive-choice]').forEach((group) => {
    const options = group.querySelector('.ev-choice-options');
    const labels = [...group.querySelectorAll('[data-choice-label]')];
    const width = options.getBoundingClientRect().width;
    if (width <= 0 || labels.length === 0) return;
    // Measure unconstrained text; stacked labels may already have wrapped.
    const measure = document.createElement('span');
    measure.className = 'ev-choice-measure';
    measure.setAttribute('aria-hidden', 'true');
    group.append(measure);
    let widest = 0;
    labels.forEach((label) => {
      measure.style.font = getComputedStyle(label).font;
      measure.textContent = label.textContent;
      widest = Math.max(widest, measure.getBoundingClientRect().width);
    });
    measure.remove();
    options.style.setProperty('--ev-choice-count', labels.length);
    options.classList.toggle('is-stacked', widest + 26 > width / labels.length);
  });
}

let renderStudio, renderScrollSample, renderSimBar;
let sort = 'recent';
function applyLocale() {
  closeChoice();
  const zh = state.locale === 'zh';
  bindChoice($('demo-sort'), {
    title: zh ? '排序方式' : 'Sort order', icon: 'Tune', iconOnly: true, value: sort,
    choices: [['recent', zh ? '最近在前' : 'Newest first'], ['oldest', zh ? '最早在前' : 'Oldest first'], ['title', zh ? '标题' : 'Title']],
    onSelect: value => { sort = value; renderHistoryChips(); },
  });
  renderGlass($('glass-styles'), zh);
  renderScrollSample(zh);
  renderSimBar();
  document.documentElement.lang = state.locale === 'zh' ? 'zh-CN' : 'en';
  document.querySelectorAll('[data-zh][data-en]').forEach((el) => {
    el.textContent = state.locale === 'zh' ? el.dataset.zh : el.dataset.en;
  });
  $('topbar-locale-label').textContent = state.locale === 'zh' ? '中' : 'EN';
  updateBreadcrumb();
  renderTypeScale();
  renderSurfacesAndRadii();
  renderMotionTable();
  renderStudio();
  $('demo-search-input').placeholder = state.locale === 'zh' ? '搜索关键词' : 'Search keywords';
  $('demo-bookmark').setAttribute('aria-label', state.locale === 'zh' ? '书签' : 'Bookmark');
  updateBreakpointMeta();
  syncAppearanceUI();
  try { localStorage.setItem(STORAGE.locale, state.locale); } catch (_) {}
  syncAdaptiveChoices();
}

/* ==========================================================================
   Navigation Shell (Collapsible Glass Sidebar + Sliding Indicator + Views)
   ========================================================================== */
function updateBreadcrumb() {
  const meta = NAV_VIEWS.find((v) => v.id === state.view) || NAV_VIEWS[0];
  replaceGlyph($('bc-icon'), meta.icon, 16);
  $('bc-group').textContent = state.locale === 'zh' ? meta.groupZh : meta.groupEn;
  $('bc-current').textContent = state.locale === 'zh' ? meta.zh : meta.en;
}

function setActiveView(viewId, updateHash = true) {
  const valid = NAV_VIEWS.some((v) => v.id === viewId) ? viewId : 'foundations';
  const previous = state.view;
  const index = id => NAV_VIEWS.findIndex(view => view.id === id);
  closeChoice();
  state.view = valid;
  const old = document.querySelector('[data-view].is-active');
  const oldScroll = window.scrollY;
  document.querySelectorAll('[data-view]').forEach((pane) => {
    pane.inert = pane.dataset.view !== valid;
    pane.classList.toggle('is-active', !pane.inert);
  });
  if (previous !== valid) showPage(document.querySelector('[data-view].is-active'), index(valid) < index(previous), old, oldScroll);
  document.querySelectorAll('[data-nav-view]').forEach((link) => {
    const active = link.dataset.navView === valid;
    link.classList.toggle('is-active', active);
    if (active) link.setAttribute('aria-current', 'page');
    else link.removeAttribute('aria-current');
  });
  updateBreadcrumb();
  requestAnimationFrame(() => syncSlidingIndicator($('sidebar-nav'), $('sidebar-indicator'), '.ev-nav-item.is-active'));
  closeMobileDrawer();
  if (previous !== valid) window.scrollTo({ top: 0, behavior: 'instant' });
  if (updateHash && location.hash !== `#${valid}`) {
    history.replaceState(null, '', `#${valid}`);
  }
  try { localStorage.setItem(STORAGE.view, valid); } catch (_) {}
}

function openMobileDrawer() {
  $('ev-sidebar').classList.add('is-drawer-open');
  $('ev-sidebar-backdrop').classList.add('is-open');
  $('mobile-menu-btn').setAttribute('aria-expanded', 'true');
}

function closeMobileDrawer() {
  $('ev-sidebar').classList.remove('is-drawer-open');
  $('ev-sidebar-backdrop').classList.remove('is-open');
  $('mobile-menu-btn').setAttribute('aria-expanded', 'false');
}

/* ==========================================================================
   Theme, Palettes & Live MD3 Token Sync
   ========================================================================== */
function paletteLabel(id) {
  if (id === 'custom') return state.locale === 'zh' ? '自定义 RGB' : 'Custom RGB';
  const p = PALETTE_PRESETS.find((x) => x.id === id) || PALETTE_PRESETS[0];
  return state.locale === 'zh' ? p.zh : p.en;
}

function syncAppearanceUI() {
  const dark = state.tone === 'dark';
  const scheme = computeEviloScheme(state.palette, dark, state.customSeeds);
  const lightScheme = computeEviloScheme(state.palette, false, state.customSeeds);
  const darkScheme = computeEviloScheme(state.palette, true, state.customSeeds);

  document.documentElement.dataset.palette = state.palette;
  document.documentElement.dataset.tone = state.tone;
  applySchemeToRoot(scheme);
  const studio = $('motion-studio');
  for (const [tone, preview] of [['light', lightScheme], ['dark', darkScheme]]) {
    studio.style.setProperty(`--preview-${tone}-surface`, preview.surface);
    studio.style.setProperty(`--preview-${tone}-ink`, preview.onSurface);
    studio.style.setProperty(`--preview-${tone}-accent`, preview.primary);
  }

  $('topbar-palette-label').textContent = paletteLabel(state.palette);
  const dots = $('topbar-palette-dots').querySelectorAll('span');
  [lightScheme.primary, lightScheme.tertiary, darkScheme.primary].forEach((c, idx) => {
    if (dots[idx]) dots[idx].style.background = c;
  });

  document.querySelectorAll('[data-tone-pick]').forEach((btn) => {
    btn.classList.toggle('is-active', btn.dataset.tonePick === state.tone);
    btn.setAttribute('aria-pressed', String(btn.dataset.tonePick === state.tone));
  });

  renderPaletteGrid();
  renderPalettePopover();
  renderSwatches(scheme, dark);
  renderTokenTable(scheme);
  renderHistoryChips();

  try {
    localStorage.setItem(STORAGE.palette, state.palette);
    localStorage.setItem(STORAGE.tone, state.tone);
    localStorage.setItem(STORAGE.seeds, JSON.stringify(state.customSeeds));
  } catch (_) {}
}

function setAppearance(nextPalette, nextTone, origin, announce = true) {
  const resolvedTone = nextTone === 'dark' ? 'dark' : 'light';
  if (nextPalette === state.palette && resolvedTone === state.tone) return;
  const paletteChanged = nextPalette !== state.palette;
  const direction = paletteChanged ? 'expand' : (resolvedTone === 'dark' ? 'expand' : 'contract');
  runThemeReveal(() => {
    state.palette = nextPalette;
    state.tone = resolvedTone;
    syncAppearanceUI();
  }, origin, direction);
  if (announce) {
    const toneName = state.locale === 'zh'
      ? (resolvedTone === 'dark' ? '夜间' : '日间')
      : (resolvedTone === 'dark' ? 'Dark' : 'Light');
    showToast(state.locale === 'zh'
      ? `已切换主题：${paletteLabel(nextPalette)} · ${toneName}`
      : `Theme applied: ${paletteLabel(nextPalette)} · ${toneName}`);
  }
}

function renderPaletteGrid() {
  const grid = $('palette-grid');
  const focused = grid.contains(document.activeElement) && document.activeElement.dataset.palettePick;
  grid.innerHTML = PALETTE_PRESETS.map(preset => {
    const colors = computeEviloScheme(preset.id, state.tone === 'dark');
    const active = state.palette === preset.id;
    const name = paletteLabel(preset.id);
    return `
      <button class="ev-palette-card${active ? ' is-active' : ''}" type="button" data-palette-pick="${preset.id}"
        style="--ev-sample:${colors.primary}" aria-pressed="${active}" title="${name} · ${colors.primary}">
        <span class="ev-palette-dots" aria-hidden="true">${[colors.primary, colors.tertiary, colors.secondary]
          .map(color => `<span style="background:${color}"></span>`).join('')}</span>
        <span class="ev-row-title">${name} <small>${colors.primary}</small></span>
        ${active ? iconSvg('Check', 20) : ''}
      </button>`;
  }).join('');
  if (focused) grid.querySelector(`[data-palette-pick="${focused}"]`)?.focus({ preventScroll: true });
  grid.querySelectorAll('[data-palette-pick]').forEach((btn) => {
    btn.addEventListener('click', (e) => {
      setAppearance(btn.dataset.palettePick, state.tone, originFromEvent(e, btn), true);
    });
  });
}

function renderPalettePopover() {
  const pop = $('topbar-palette-popover');
  const items = [...PALETTE_PRESETS, { id: 'custom', zh: '自定义 RGB', en: 'Custom RGB' }];
  pop.innerHTML = `
    <div class="ev-popover-header">${state.locale === 'zh' ? '主题配色 · Theme Palette' : 'Theme Palette'}</div>
    ${items.map((item) => {
      const active = item.id === state.palette;
      const preview = computeEviloScheme(item.id, state.tone === 'dark', state.customSeeds);
      return `
        <button class="ev-palette-option${active ? ' is-active' : ''}" type="button" role="menuitemradio" aria-checked="${active}" data-pop-palette="${item.id}">
          <span style="display:inline-flex;align-items:center;gap:8px;">
            <span class="ev-palette-swatch-dot" style="background:${preview.primary}"></span>
            <span>${paletteLabel(item.id)}</span>
          </span>
          ${active ? iconSvg('Check', 15) : ''}
        </button>`;
    }).join('')}`;
  pop.querySelectorAll('[data-pop-palette]').forEach((btn) => {
    btn.addEventListener('click', (e) => {
      const origin = originFromEvent(e, btn);
      closePalettePopover();
      setAppearance(btn.dataset.popPalette, state.tone, origin, true);
    });
  });
}

function renderSwatches(scheme, dark) {
  const entries = [
    ['primary', scheme.primary, scheme.onPrimary],
    ['primaryContainer', scheme.primaryContainer, scheme.onPrimaryContainer],
    ['secondary', scheme.secondary, scheme.onSecondary],
    ['secondaryContainer', scheme.secondaryContainer, scheme.onSecondaryContainer],
    ['tertiary', scheme.tertiary, scheme.onTertiary],
    ['tertiaryContainer', scheme.tertiaryContainer, scheme.onTertiaryContainer],
    ['background', scheme.background, scheme.onBackground],
    ['surface', scheme.surface, scheme.onSurface],
    ['surfaceContainerLow', scheme.surfaceContainerLow, scheme.onSurface],
    ['surfaceContainer', scheme.surfaceContainer, scheme.onSurface],
    ['surfaceContainerHigh', scheme.surfaceContainerHigh, scheme.onSurface],
    ['surfaceContainerHighest', scheme.surfaceContainerHighest, scheme.onSurface],
    ['outline', scheme.outline, themeForeground(hexToRgb(scheme.outline))],
    ['outlineVariant', scheme.outlineVariant, scheme.onSurface],
    ['successContainer', dark ? '#143925' : '#D7F2E2', dark ? '#9DE8BA' : '#13532E'],
    ['warningContainer', dark ? '#46330A' : '#FAECCD', dark ? '#FCD98B' : '#664200'],
    ['infoContainer', dark ? '#1A3362' : '#DCE6FF', dark ? '#C6DAFF' : '#123280'],
    ['installedContainer', dark ? '#143925' : '#D7F2E2', dark ? '#9DE8BA' : '#13532E'],
    ['errorContainer', scheme.errorContainer, scheme.onErrorContainer],
  ];
  const grid = $('color-swatch-grid');
  grid.innerHTML = entries.map(([name, hex, ink]) => `
    <button class="ev-swatch-card" type="button" data-copy-val="${hex}">
      <div class="ev-swatch-chip" style="background:${hex};color:${ink}">
        <span>Aa</span>
        <span style="font-size:11px;opacity:0.8">${state.locale === 'zh' ? '复制' : 'Copy'}</span>
      </div>
      <div class="ev-swatch-meta">
        <span class="ev-swatch-name">${name}</span>
        <span class="ev-swatch-hex">${hex}</span>
      </div>
    </button>`).join('');
  grid.querySelectorAll('[data-copy-val]').forEach((card) => {
    card.addEventListener('click', () => copyText(card.dataset.copyVal));
  });
}

function renderTokenTable(scheme) {
  const tbody = $('token-tbody');
  tbody.innerHTML = Object.entries(SCHEME_TO_CSS_VAR).map(([key, cssVar]) => `
    <tr>
      <td><code>${cssVar}</code></td>
      <td><code>MaterialTheme.colorScheme.${key}</code></td>
      <td><span style="display:inline-flex;align-items:center;gap:8px;"><span class="ev-palette-swatch-dot" style="background:${scheme[key]}"></span><code>${scheme[key]}</code></span></td>
    </tr>`).join('');
}

/* ==========================================================================
   Foundations: Type Scale, Surface Tiers & Radius Scale
   ========================================================================== */
function renderTypeScale() {
  $('type-scale-list').innerHTML = TYPE_SCALE.map((row) => `
    <div class="ev-type-row">
      <span class="ev-type-role">${row.role}</span>
      <span class="ev-type-spec">${row.size}sp / ${row.lh}sp</span>
      <span style="font-size:${row.size}px;line-height:${row.lh}px">${state.locale === 'zh' ? row.zh : row.en}</span>
    </div>`).join('');
}

function renderSurfacesAndRadii() {
  $('surface-tier-grid').innerHTML = SURFACE_TIERS.map((tier) => `
    <div class="${tier.cls}" style="padding:16px;display:flex;flex-direction:column;gap:6px;">
      <div class="ev-row-title">${tier.name}</div>
      <div><code>${tier.compose}</code></div>
      <div class="ev-row-sub">${state.locale === 'zh' ? tier.zh : tier.en}</div>
    </div>`).join('');

  $('radius-scale-grid').innerHTML = RADIUS_SCALE.map((item) => `
    <div class="ev-sim-tile" style="border-radius:var(${item.css});align-items:flex-start;">
      <span class="ev-badge ev-badge-primary">${item.px}</span>
      <div class="ev-row-title">${item.token}</div>
      <div class="ev-row-sub">${state.locale === 'zh' ? item.zh : item.en}</div>
    </div>`).join('');
}

/* ==========================================================================
   Motion Table & Interactive Labs
   ========================================================================== */
function renderMotionTable() {
  $('motion-table-body').innerHTML = MOTION_SPECS.map((spec) => `
    <tr>
      <td>${spec.role}</td>
      <td><code>${spec.duration}</code></td>
      <td><code>${spec.curve}</code></td>
      <td class="ev-row-sub">${spec.detail}</td>
    </tr>`).join('');
}

/* ==========================================================================
   Icon Gallery (1:1 EviloIcons.kt)
   ========================================================================== */
function renderIconGallery() {
  const grid = $('icon-gallery-grid');
  grid.innerHTML = EVILO_ICONS.map((entry) => `
    <button class="ev-icon-cell${state.iconGrid ? ' show-grid' : ''}" type="button" data-icon-copy="${entry.name}" title="Copy EviloIcons.${entry.name}">
      ${iconSvg(entry.name, state.iconPx)}
      <span>${entry.gear ? `${entry.name} (2.1)` : entry.name}</span>
    </button>`).join('');
  grid.querySelectorAll('[data-icon-copy]').forEach((btn) => {
    btn.addEventListener('click', () => copyText(`EviloIcons.${btn.dataset.iconCopy}`));
  });
}

/* ==========================================================================
   MD3 Expressive Sliders (pointer capture, smooth thumb morph)
   ========================================================================== */
function bindMd3Slider(el, formatValue, onUpdate) {
  if (!el) return;
  const block = el.closest('.ev-slider-block');
  const bubble = el.querySelector('.ev-md3-slider-bubble');
  const min = Number(el.dataset.min || 0);
  const max = Number(el.dataset.max || 100);
  const step = Number(el.dataset.step || 1);
  let val = Number(el.dataset.value || min);

  function render(next) {
    val = Math.min(max, Math.max(min, Math.round((next - min) / step) * step + min));
    const pct = max > min ? ((val - min) / (max - min)) * 100 : 0;
    el.style.setProperty('--pct', `${pct}%`);
    el.setAttribute('aria-valuenow', String(val));
    const label = formatValue(val);
    el.setAttribute('aria-valuetext', label);
    if (bubble) bubble.textContent = label;
    if (onUpdate) onUpdate(val, label);
  }

  function fromX(clientX) {
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0) return;
    const ratio = Math.min(1, Math.max(0, (clientX - rect.left) / rect.width));
    render(min + ratio * (max - min));
  }

  el.addEventListener('pointerdown', (e) => {
    el.setPointerCapture(e.pointerId);
    el.classList.add('is-dragging');
    if (block) block.classList.add('is-dragging');
    fromX(e.clientX);
  });
  el.addEventListener('pointermove', (e) => {
    if (el.classList.contains('is-dragging')) fromX(e.clientX);
  });
  const end = () => {
    el.classList.remove('is-dragging');
    if (block) block.classList.remove('is-dragging');
  };
  el.addEventListener('pointerup', end);
  el.addEventListener('pointercancel', end);
  el.addEventListener('lostpointercapture', end);
  el.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowRight' || e.key === 'ArrowUp') { e.preventDefault(); render(val + step); }
    if (e.key === 'ArrowLeft' || e.key === 'ArrowDown') { e.preventDefault(); render(val - step); }
  });
  render(val);
}

/* ==========================================================================
   Search Field & Colorful History Capsules
   ========================================================================== */
function renderHistoryChips() {
  const host = $('demo-history-chips');
  const palette = HISTORY_CHIP_PALETTES[state.tone] || HISTORY_CHIP_PALETTES.light;
  host.replaceChildren();
  $('demo-count').textContent = String(state.historyTerms.length);
  const terms = [...state.historyTerms];
  if (sort === 'oldest') terms.reverse();
  if (sort === 'title') terms.sort((a, b) => a.localeCompare(b, state.locale));
  for (const term of terms) {
    const [bg, fg] = palette[historyChipRole(term)];
    const chip = document.createElement('span');
    chip.className = 'ev-history-chip';
    chip.style.setProperty('--chip-bg', bg);
    chip.style.setProperty('--chip-fg', fg);
    const pick = document.createElement('button');
    pick.className = 'ev-history-chip-pick';
    pick.type = 'button';
    pick.dataset.pickTerm = term;
    const label = document.createElement('span');
    label.textContent = term;
    pick.append(label);
    const remove = document.createElement('button');
    remove.className = 'ev-history-chip-remove';
    remove.type = 'button';
    remove.dataset.rmTerm = term;
    remove.setAttribute('aria-label', `${state.locale === 'zh' ? '移除' : 'Remove'} ${term}`);
    remove.innerHTML = iconSvg('Close', 13);
    chip.append(pick, remove);
    host.append(chip);
  }

  host.querySelectorAll('[data-pick-term]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const input = $('demo-search-input');
      input.value = btn.dataset.pickTerm;
      input.dispatchEvent(new Event('input'));
      showToast(`${state.locale === 'zh' ? '已填入搜索词' : 'Selected query'}: ${btn.dataset.pickTerm}`);
    });
  });

  host.querySelectorAll('[data-rm-term]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const chip = btn.closest('.ev-history-chip');
      const term = btn.dataset.rmTerm;
      chip.classList.add('is-leaving');
      setTimeout(() => {
        state.historyTerms = state.historyTerms.filter((t) => t !== term);
        renderHistoryChips();
      }, 170);
    });
  });
}

/* ==========================================================================
   Breakpoint & AppBar Simulator
   ========================================================================== */
let currentSimMode = 'expanded';

function updateBreakpointMeta() {
  const cfg = BREAKPOINT_SPECS[currentSimMode] || BREAKPOINT_SPECS.expanded;
  $('sim-meta').textContent = state.locale === 'zh' ? cfg.zh : cfg.en;
}

/* ==========================================================================
   Popover & Modal Helpers
   ========================================================================== */
function openPalettePopover() {
  $('topbar-palette-popover').inert = false;
  $('topbar-palette-popover').classList.add('is-open');
  $('topbar-palette-popover').setAttribute('aria-hidden', 'false');
  $('topbar-palette-trigger').setAttribute('aria-expanded', 'true');
}

function closePalettePopover() {
  $('topbar-palette-popover').inert = true;
  $('topbar-palette-popover').classList.remove('is-open');
  $('topbar-palette-popover').setAttribute('aria-hidden', 'true');
  $('topbar-palette-trigger').setAttribute('aria-expanded', 'false');
}

function setBackdropOpen(el, open) {
  el.inert = !open;
  el.classList.toggle('is-open', open);
  el.setAttribute('aria-hidden', String(!open));
}

/* ==========================================================================
   Bootstrap
   ========================================================================== */
function init() {
  try {
    const p = localStorage.getItem(STORAGE.palette);
    const t = localStorage.getItem(STORAGE.tone);
    const l = localStorage.getItem(STORAGE.locale);
    const v = localStorage.getItem(STORAGE.view);
    const c = localStorage.getItem(STORAGE.collapsed);
    if (p && (p === 'custom' || PALETTE_PRESETS.some((x) => x.id === p))) state.palette = p;
    if (t === 'dark' || t === 'light') state.tone = t;
    if (l === 'zh' || l === 'en') state.locale = l;
    if (v && NAV_VIEWS.some((x) => x.id === v)) state.view = v;
    if (c === 'true') $('ev-shell').classList.add('is-collapsed');
    const seeds = JSON.parse(localStorage.getItem(STORAGE.seeds));
    if (Array.isArray(seeds) && seeds.length === 3 && seeds.every(n => Number.isInteger(n) && n >= 0 && n <= 0xffffff)) {
      state.customSeeds = seeds;
    }
  } catch (_) {}

  const hashView = location.hash.replace(/^#/, '');
  if (NAV_VIEWS.some((v) => v.id === hashView)) state.view = hashView;

  hydrateStaticIcons();
  // Stacking the choices resizes the observed group. Let the current resize delivery finish first.
  const choiceObserver = new ResizeObserver(() => requestAnimationFrame(syncAdaptiveChoices));
  document.querySelectorAll('[data-adaptive-choice]').forEach((group) => choiceObserver.observe(group));

  // Navigation items
  document.querySelectorAll('[data-nav-view]').forEach((link) => {
    link.addEventListener('click', (e) => {
      e.preventDefault();
      setActiveView(link.dataset.navView);
    });
  });

  // Sidebar collapse & mobile drawer
  $('sidebar-toggle').addEventListener('click', () => {
    const collapsed = $('ev-shell').classList.toggle('is-collapsed');
    $('sidebar-toggle').setAttribute('aria-expanded', String(!collapsed));
    try { localStorage.setItem(STORAGE.collapsed, String(collapsed)); } catch (_) {}
  });
  $('mobile-menu-btn').addEventListener('click', openMobileDrawer);
  $('mobile-drawer-close').addEventListener('click', closeMobileDrawer);
  $('ev-sidebar-backdrop').addEventListener('click', closeMobileDrawer);

  // Topbar controls
  $('topbar-locale-btn').addEventListener('click', () => {
    state.locale = state.locale === 'zh' ? 'en' : 'zh';
    applyLocale();
  });
  $('topbar-palette-trigger').addEventListener('click', (e) => {
    e.stopPropagation();
    if ($('topbar-palette-popover').classList.contains('is-open')) closePalettePopover();
    else openPalettePopover();
  });
  $('topbar-tone-btn').addEventListener('click', (e) => {
    setAppearance(state.palette, state.tone === 'dark' ? 'light' : 'dark', originFromEvent(e, e.currentTarget), true);
  });

  document.querySelectorAll('[data-tone-pick]').forEach((btn) => {
    btn.addEventListener('click', (e) => {
      setAppearance(state.palette, btn.dataset.tonePick, originFromEvent(e, btn), true);
    });
  });

  // Custom 3-seed RGB
  const seedInputs = [0, 1, 2].map((i) => $(`custom-seed-${i}`));
  const seedLabels = [0, 1, 2].map((i) => $(`custom-seed-hex-${i}`));
  seedInputs.forEach((input, idx) => {
    input.value = `#${state.customSeeds[idx].toString(16).padStart(6, '0')}`;
    seedLabels[idx].textContent = input.value.toUpperCase();
    input.addEventListener('input', () => {
      seedLabels[idx].textContent = input.value.toUpperCase();
      state.customSeeds[idx] = parseInt(input.value.slice(1), 16);
      if (state.palette === 'custom') syncAppearanceUI();
    });
  });
  $('custom-apply-btn').addEventListener('click', (e) => {
    state.customSeeds = seedInputs.map((inp) => parseInt(inp.value.slice(1), 16));
    const origin = originFromEvent(e, e.currentTarget);
    if (state.palette === 'custom') {
      runThemeReveal(() => syncAppearanceUI(), origin, 'expand');
      showToast(state.locale === 'zh' ? '已更新自定义 RGB 配色' : 'Custom RGB updated');
    } else {
      setAppearance('custom', state.tone, origin, true);
    }
  });
  $('custom-reset-btn').addEventListener('click', () => {
    const defs = ['#006A6B', '#4B6462', '#795A30'];
    defs.forEach((hex, idx) => {
      seedInputs[idx].value = hex;
      seedLabels[idx].textContent = hex;
    });
    state.customSeeds = [...DEFAULT_CUSTOM_SEEDS];
    if (state.palette === 'custom') syncAppearanceUI();
  });

  // Typography controls
  document.querySelectorAll('[data-font-stack]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const stack = btn.dataset.fontStack;
      const map = { system: 'var(--ev-font-system)', rounded: 'var(--ev-font-rounded)', serif: 'var(--ev-font-serif)' };
      document.documentElement.style.setProperty('--ev-font-active', map[stack] || map.system);
      document.querySelectorAll('[data-font-stack]').forEach((b) => b.classList.toggle('is-active', b === btn));
    });
  });
  document.querySelectorAll('[data-font-weight]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.documentElement.style.setProperty('--ev-font-weight', btn.dataset.fontWeight);
      document.querySelectorAll('[data-font-weight]').forEach((b) => b.classList.toggle('is-active', b === btn));
    });
  });

  // Live token disclosure (0fr <-> 1fr)
  $('token-table-toggle').addEventListener('click', () => {
    const open = $('token-table-reveal').classList.toggle('is-open');
    $('token-table-toggle').setAttribute('aria-expanded', String(open));
  });

  renderStudio = setupStudio({ locale: () => state.locale });

  const bookmark = $('demo-bookmark');
  bookmark.addEventListener('click', () => {
    const selected = bookmark.getAttribute('aria-pressed') !== 'true';
    bookmark.setAttribute('aria-pressed', String(selected));
    replaceGlyph(bookmark.firstElementChild, selected ? 'BookmarkChecked' : 'Bookmark');
  });

  // Actions & Inputs: Switches, Filter chips, Segmented demos, Sliders, Search
  document.querySelectorAll('[data-ev-switch]').forEach((sw) => {
    sw.addEventListener('click', () => {
      const next = !sw.classList.contains('is-on');
      sw.classList.toggle('is-on', next);
      sw.setAttribute('aria-checked', String(next));
    });
  });
  document.querySelectorAll('[data-ev-chip]').forEach((chip) => {
    chip.setAttribute('aria-pressed', String(chip.classList.contains('is-active')));
    chip.addEventListener('click', () => chip.setAttribute('aria-pressed', String(chip.classList.toggle('is-active'))));
  });
  document.querySelectorAll('.ev-seg').forEach(group => {
    const syncSelection = () => group.querySelectorAll('button').forEach(button => {
      button.setAttribute('aria-pressed', String(button.classList.contains('is-active')));
    });
    syncSelection();
    group.addEventListener('click', syncSelection);
  });
  document.querySelectorAll('[data-ev-seg] .ev-seg-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      btn.parentElement.querySelectorAll('.ev-seg-btn').forEach((b) => b.classList.toggle('is-active', b === btn));
    });
  });
  document.querySelectorAll('[data-toast-demo]').forEach((btn) => {
    btn.addEventListener('click', () => showToast(btn.dataset.toastDemo));
  });

  const cacheLabels = ['16 MiB', '32 MiB', '64 MiB'];
  bindMd3Slider($('demo-cache-slider'), (v) => cacheLabels[v] || '32 MiB', (_, label) => {
    $('demo-cache-val').textContent = label;
  });
  bindMd3Slider($('demo-hue-slider'), (v) => `${Math.round(v)}°`, (_, label) => {
    $('demo-hue-val').textContent = label;
  });
  bindRange($('demo-reader-slider'), $('demo-reader-val'), v => `${v} / 48`);
  bindRange($('demo-radius'), $('demo-radius-value'), v => `${v} dp`, v => {
    $('pane-cover').style.setProperty('--ev-cover-radius', `${v}px`);
  });

  const searchInput = $('demo-search-input');
  const searchClear = $('demo-search-clear');
  searchInput.addEventListener('input', () => {
    searchClear.disabled = !searchInput.value;
    searchClear.classList.toggle('is-visible', !searchClear.disabled);
  });
  searchInput.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && searchInput.value.trim()) {
      const term = searchInput.value.trim();
      state.historyTerms = [term, ...state.historyTerms.filter((t) => t !== term)].slice(0, 8);
      renderHistoryChips();
      showToast(`${state.locale === 'zh' ? '已记录搜索胶囊' : 'Recorded search chip'}: ${term}`);
    }
  });
  searchClear.addEventListener('click', () => {
    searchInput.value = '';
    searchInput.dispatchEvent(new Event('input'));
    searchInput.focus();
  });

  // Navigation & Surfaces: Breakpoint simulator, AppBar simulator, Floating Capsule, Expandable Banner
  document.querySelectorAll('[data-sim-mode]').forEach((btn) => {
    btn.addEventListener('click', () => {
      currentSimMode = btn.dataset.simMode;
      const cfg = BREAKPOINT_SPECS[currentSimMode] || BREAKPOINT_SPECS.expanded;
      $('sim-frame').style.setProperty('--sim-max-w', cfg.maxW);
      $('sim-frame').style.setProperty('--sim-pad', cfg.pad);
      $('sim-frame').style.setProperty('--sim-cols', String(cfg.cols));
      updateBreakpointMeta();
      document.querySelectorAll('[data-sim-mode]').forEach((b) => b.classList.toggle('is-active', b === btn));
    });
  });

  renderScrollSample = setupScrollSample();
  let simSubpage = false;
  renderSimBar = () => {
    for (const [id, visible] of [['sim-back-btn', simSubpage], ['sim-refresh-btn', !simSubpage]]) {
      const button = $(id);
      if (!visible && document.activeElement === button) $('sim-subpage-btn').focus({ preventScroll: true });
      button.inert = !visible;
      button.classList.toggle('is-hidden', !visible);
    }
    $('sim-subtitle').classList.toggle('is-hidden', !simSubpage);
    $('sim-subtitle').setAttribute('aria-hidden', String(!simSubpage));
    $('sim-subtitle').textContent = state.locale === 'zh' ? '设置 / 外观与主题' : 'Settings / Appearance';
    $('sim-title').textContent = simSubpage
      ? (state.locale === 'zh' ? '外观与主题' : 'Appearance')
      : (state.locale === 'zh' ? '作品更新' : 'Updates');
  };
  const setSimSubpage = next => {
    simSubpage = next;
    renderSimBar();
    showIcon($(next ? 'sim-back-btn' : 'sim-refresh-btn').firstElementChild);
    showText($('sim-title'));
  };
  $('sim-subpage-btn').addEventListener('click', () => setSimSubpage(!simSubpage));
  $('sim-back-btn').addEventListener('click', () => setSimSubpage(false));

  let simBannerRunning = false;
  const runBannerDemo = () => {
    if (simBannerRunning) return;
    simBannerRunning = true;
    $('sim-refresh-btn').classList.add('is-spinning');
    $('sim-status-reveal').classList.add('is-open');
    const steps = [
      [20, '1 / 6'],
      [45, '3 / 6'],
      [75, '5 / 6'],
      [100, '6 / 6 · Done'],
    ];
    steps.forEach(([pct, label], i) => {
      setTimeout(() => {
        $('sim-progress-fill').style.setProperty('--prog', `${pct}%`);
        $('sim-progress-label').textContent = label;
        if (i === steps.length - 1) {
          $('sim-refresh-btn').classList.remove('is-spinning');
          simBannerRunning = false;
        }
      }, (i + 1) * 280);
    });
  };
  $('sim-refresh-btn').addEventListener('click', runBannerDemo);
  $('sim-banner-dismiss').addEventListener('click', () => {
    if (!simBannerRunning) $('sim-status-reveal').classList.remove('is-open');
  });

  // Floating Navigation Capsule + Liquid-Glass Drag, Magnetic Snap & Jelly Bounce
  const capPill = $('capsule-pill');
  const capTabsEl = $('demo-capsule').querySelector('.ev-capsule-tabs');
  const capBtns = Array.from(capTabsEl.querySelectorAll('[data-cap-idx]'));
  const CAP_SLOT_PX = 52;
  const CAP_GAP_PX = 4;
  const CAP_STRIDE_PX = CAP_SLOT_PX + CAP_GAP_PX;
  const CAP_PILL_WIDTH = 48;
  const CAP_EDGE_FADE_PX = 16;
  const CAP_OVERSCROLL_FADE_RANGE = 0.32;
  const CAP_OVERFLOW_FADE_RANGE_PX = 2;
  const CAP_HOLD_LIFT_MS = 140;
  const CAP_MAX_INDEX = Math.max(0, capBtns.length - 1);

  capPill.classList.add('is-liquid');

  const capPhysics = {
    index: 0,
    dragging: false,
    dragTarget: 0,
    overscroll: 0,
    lead: 0,
    leadVel: 0,
    follow: 0,
    followVel: 0,
    lift: 0,
    liftVel: 0,
    squish: 0,
    squishVel: 0,
    rafId: 0,
    lastTime: 0,
    squishTimer: 0,
  };
  let capLeftFadeTimer = 0;

  const stepSpring = (val, vel, target, dampingRatio, stiffness, dt) => {
    const damping = 2 * dampingRatio * Math.sqrt(stiffness);
    const acc = (target - val) * stiffness - vel * damping;
    const nextVel = vel + acc * dt;
    return [val + nextVel * dt, nextVel];
  };

  const setCapsuleHighlight = (activeIdx) => {
    capBtns.forEach((b, idx) => b.classList.toggle('is-active', idx === activeIdx));
  };

  const paintCapsulePill = () => {
    const separation = Math.abs(capPhysics.lead - capPhysics.follow) * CAP_STRIDE_PX;
    const travelStretch = Math.min(0.30, separation / CAP_PILL_WIDTH);
    const edgeStretch = capPhysics.dragging ? Math.min(0.14, Math.abs(capPhysics.overscroll) * 0.28) : 0;
    const stretch = Math.min(0.32, travelStretch + edgeStretch);
    const liftScale = 1 + capPhysics.lift * 0.12;
    const jelly = Math.max(-0.14, Math.min(0.16, capPhysics.squish));
    const tx = (capPhysics.lead + capPhysics.follow) * 0.5 * CAP_STRIDE_PX;
    const sx = (1 + stretch + jelly) * liftScale;
    const sy = (1 - stretch * 0.27 - jelly * 0.72) * liftScale;
    capPill.style.transform = `translate3d(${tx.toFixed(2)}px, 0, 0) scale(${sx.toFixed(4)}, ${sy.toFixed(4)})`;
    capPill.style.setProperty('--ev-cap-lift', Math.max(0, Math.min(1, capPhysics.lift)).toFixed(3));
    const overscroll = capPhysics.dragging ? capPhysics.overscroll : 0;
    const edgeFade = Math.min(CAP_EDGE_FADE_PX,
      Math.abs(overscroll) / CAP_OVERSCROLL_FADE_RANGE * CAP_EDGE_FADE_PX);
    const pillLeft = 2 + tx - capTabsEl.scrollLeft + CAP_PILL_WIDTH / 2 - CAP_PILL_WIDTH * sx / 2;
    const pillRight = 2 + tx - capTabsEl.scrollLeft + CAP_PILL_WIDTH / 2 + CAP_PILL_WIDTH * sx / 2;
    const tabsWidth = capTabsEl.clientWidth;
    const overflowFade = (overflow) => tabsWidth > 0
      ? Math.min(CAP_EDGE_FADE_PX, overflow / CAP_OVERFLOW_FADE_RANGE_PX * CAP_EDGE_FADE_PX)
      : 0;
    const leftFade = Math.min(CAP_EDGE_FADE_PX, Math.max(
      overscroll < 0 ? edgeFade : 0, overflowFade(Math.max(0, -pillLeft))));
    const rightFade = Math.min(CAP_EDGE_FADE_PX, Math.max(
      overscroll > 0 ? edgeFade : 0, overflowFade(Math.max(0, pillRight - tabsWidth))));
    capTabsEl.style.setProperty('--ev-cap-fade-left', `${leftFade}px`);
    capTabsEl.style.setProperty('--ev-cap-fade-right', `${rightFade}px`);
    if (leftFade > 0) {
      clearTimeout(capLeftFadeTimer);
      capLeftFadeTimer = 0;
      capTabsEl.classList.add('is-left-fade');
    } else if (capTabsEl.classList.contains('is-left-fade') && !capLeftFadeTimer) {
      // Keep the capsule-shaped mask while the fade width transitions back to zero.
      capLeftFadeTimer = setTimeout(() => {
        capLeftFadeTimer = 0;
        capTabsEl.classList.remove('is-left-fade');
      }, 240);
    }
  };

  const snapCapsuleImmediate = (targetIdx) => {
    clearTimeout(capPhysics.squishTimer);
    cancelAnimationFrame(capPhysics.rafId);
    capPhysics.rafId = 0;
    capPhysics.lead = targetIdx;
    capPhysics.leadVel = 0;
    capPhysics.follow = targetIdx;
    capPhysics.followVel = 0;
    capPhysics.lift = capPhysics.dragging ? 1 : 0;
    capPhysics.liftVel = 0;
    capPhysics.squish = 0;
    capPhysics.squishVel = 0;
    paintCapsulePill();
  };

  const startCapsuleLoop = () => {
    if (capPhysics.rafId) return;
    capPhysics.lastTime = performance.now();
    const tick = (now) => {
      const dt = Math.max(0.001, Math.min(0.032, (now - capPhysics.lastTime) / 1000));
      capPhysics.lastTime = now;

      if (capPhysics.dragging) {
        const leadAlpha = 1 - Math.exp(-45 * dt);
        capPhysics.lead += (capPhysics.dragTarget - capPhysics.lead) * leadAlpha;
        capPhysics.leadVel = 0;
        const acc = (capPhysics.lead - capPhysics.follow) * 620 - capPhysics.followVel * 32;
        capPhysics.followVel += acc * dt;
        capPhysics.follow += capPhysics.followVel * dt;
      } else {
        [capPhysics.lead, capPhysics.leadVel] = stepSpring(capPhysics.lead, capPhysics.leadVel, capPhysics.index, 0.56, 460, dt);
        [capPhysics.follow, capPhysics.followVel] = stepSpring(capPhysics.follow, capPhysics.followVel, capPhysics.index, 0.64, 290, dt);
      }

      const liftTarget = capPhysics.dragging ? 1 : 0;
      [capPhysics.lift, capPhysics.liftVel] = stepSpring(capPhysics.lift, capPhysics.liftVel, liftTarget, 0.50, 520, dt);
      [capPhysics.squish, capPhysics.squishVel] = stepSpring(capPhysics.squish, capPhysics.squishVel, 0, 0.36, 520, dt);
      paintCapsulePill();

      const settled = !capPhysics.dragging
        && Math.abs(capPhysics.lead - capPhysics.index) < 0.001
        && Math.abs(capPhysics.follow - capPhysics.index) < 0.001
        && Math.abs(capPhysics.leadVel) < 0.01
        && Math.abs(capPhysics.followVel) < 0.01
        && Math.abs(capPhysics.lift) < 0.001
        && Math.abs(capPhysics.liftVel) < 0.01
        && Math.abs(capPhysics.squish) < 0.001
        && Math.abs(capPhysics.squishVel) < 0.01;
      if (settled) {
        snapCapsuleImmediate(capPhysics.index);
      } else {
        capPhysics.rafId = requestAnimationFrame(tick);
      }
    };
    capPhysics.rafId = requestAnimationFrame(tick);
  };

  const animateCapsuleTo = (targetIdx, fromRelease = false, velocityTabs = 0) => {
    const clamped = Math.max(0, Math.min(CAP_MAX_INDEX, targetIdx));
    const changed = clamped !== capPhysics.index;
    const distance = Math.abs(clamped - capPhysics.lead);
    capPhysics.index = clamped;
    capPhysics.dragging = false;
    capPhysics.overscroll = 0;
    setCapsuleHighlight(clamped);
    capBtns[clamped].scrollIntoView({ inline: 'nearest', block: 'nearest', behavior: prefersReducedMotion() ? 'instant' : 'smooth' });
    closeCapsulePop();

    if (prefersReducedMotion()) {
      snapCapsuleImmediate(clamped);
      return;
    }
    const initVel = fromRelease ? Math.max(-18, Math.min(18, velocityTabs)) : 0;
    capPhysics.leadVel = initVel;
    capPhysics.followVel = initVel * 0.65;
    clearTimeout(capPhysics.squishTimer);
    if (fromRelease || changed) {
      const impulse = fromRelease
        ? -(1.5 + Math.min(1.8, Math.abs(initVel) * 0.14 + distance * 0.55))
        : -(1.3 + Math.min(1.6, distance * 0.50));
      if (!fromRelease && distance > 0.75) {
        capPhysics.squishTimer = setTimeout(() => {
          capPhysics.squishVel += impulse;
          startCapsuleLoop();
        }, 80);
      } else {
        capPhysics.squishVel += impulse;
      }
    }
    startCapsuleLoop();
  };

  const menuPanel = $('capsule-popover');
  function syncMenuButtons() {
    for (const key of ['more', 'kind']) {
      const trigger = $(`cap-${key}-btn`);
      const active = state.capsuleMenu === key;
      trigger.classList.toggle('is-edge-open', active);
      trigger.setAttribute('aria-expanded', String(active));
    }
    menuPanel.inert = !state.capsuleMenu;
  }
  const closeCapsulePop = () => {
    if (!state.capsuleMenu) return;
    if (menuPanel.contains(document.activeElement)) $(`cap-${state.capsuleMenu}-btn`).focus({ preventScroll: true });
    state.capsuleMenu = null;
    $('capsule-popover').classList.remove('is-open');
    syncMenuButtons();
  };

  const KIND_LIST = [
    { id: 'manga', icon: 'Book', label: '漫画 · Manga', count: 4 },
    { id: 'novel', icon: 'Novel', label: '小说 · Novel', count: 2 },
    { id: 'anime', icon: 'Anime', label: '番剧 · Anime', count: 1 },
  ];

  const openCapsulePop = (which) => {
    // Ignore repeat triggers until the real panel transition finishes. Dismissal is independent.
    if (!prefersReducedMotion() && menuPanel.getAnimations().some(a => a.playState === 'running')) return;
    const swap = state.capsuleMenu != null;
    if (state.capsuleMenu === which) { closeCapsulePop(); return; }
    state.capsuleMenu = which;
    syncMenuButtons();
    const pop = menuPanel;
    if (which === 'more') {
      pop.innerHTML = [
        ['Settings', '设置 · Settings'],
        ['Link', '插件管理 · Plugins'],
        ['Refresh', '插件更新 · Updates'],
        ['Download', '离线下载 · Downloads'],
      ].map(([ic, label]) => `
        <button class="ev-capsule-menu-row" type="button" data-cap-act="${label}">
          <span class="ev-capsule-menu-lead">${iconSvg(ic, 18)}<span>${label}</span></span>
        </button>`).join('');
      pop.querySelectorAll('[data-cap-act]').forEach((b) => {
        b.addEventListener('click', () => { showToast(b.dataset.capAct); closeCapsulePop(); });
      });
    } else {
      pop.innerHTML = KIND_LIST.map((k) => {
        const sel = k.id === state.capsuleKind;
        return `
          <button class="ev-capsule-menu-row${sel ? ' is-selected' : ''}" type="button" data-cap-kind="${k.id}">
            <span class="ev-capsule-menu-lead">${iconSvg(k.icon, 18)}<span>${k.label}</span></span>
            <span>${sel ? iconSvg('Check', 16) : k.count}</span>
          </button>`;
      }).join('');
      pop.querySelectorAll('[data-cap-kind]').forEach((b) => {
        b.addEventListener('click', () => {
          state.capsuleKind = b.dataset.capKind;
          const matched = KIND_LIST.find((x) => x.id === state.capsuleKind);
          if (matched) replaceGlyph($('cap-kind-btn'), matched.icon, 24);
          showToast(matched.label);
          closeCapsulePop();
        });
      });
    }
    pop.classList.add('is-open');
    if (swap) showPanel(pop);
  };

  // Pointer drag + 140ms hold-lift + magnetic snap + rubber-band overscroll
  let activePointerId = null;
  let pointerStartX = 0;
  let pointerStartY = 0;
  let pointerLastX = 0;
  let pointerLastTime = 0;
  let pointerVelPx = 0;
  let capHoldTimer = 0;
  let suppressNextClick = false;

  const rawPosFromClientX = (clientX) => {
    const rect = capTabsEl.getBoundingClientRect();
    const localX = clientX - rect.left + capTabsEl.scrollLeft;
    return (localX - CAP_SLOT_PX * 0.5) / CAP_STRIDE_PX;
  };

  const enterDragMode = (clientX) => {
    if (capPhysics.dragging) return;
    capPhysics.dragging = true;
    clearTimeout(capLeftFadeTimer);
    capLeftFadeTimer = 0;
    if (activePointerId !== null) {
      try { capTabsEl.setPointerCapture(activePointerId); } catch (_) {}
    }
    closeCapsulePop();
    const raw = rawPosFromClientX(clientX);
    capPhysics.dragTarget = capsuleMagneticPosition(raw, CAP_MAX_INDEX);
    capPhysics.overscroll = capsuleOverscroll(raw, CAP_MAX_INDEX);
    setCapsuleHighlight(Math.max(0, Math.min(CAP_MAX_INDEX, Math.round(raw))));
    if (prefersReducedMotion()) {
      snapCapsuleImmediate(capPhysics.dragTarget);
    } else {
      startCapsuleLoop();
    }
  };

  capTabsEl.addEventListener('scroll', paintCapsulePill);
  capTabsEl.addEventListener('pointerdown', (e) => {
    if (e.button !== 0 || CAP_MAX_INDEX <= 0) return;
    activePointerId = e.pointerId;
    pointerStartX = e.clientX;
    pointerStartY = e.clientY;
    pointerLastX = e.clientX;
    pointerLastTime = performance.now();
    pointerVelPx = 0;
    suppressNextClick = false;
    clearTimeout(capHoldTimer);
    capHoldTimer = setTimeout(() => {
      if (activePointerId === e.pointerId) enterDragMode(pointerLastX);
    }, CAP_HOLD_LIFT_MS);
  });

  capTabsEl.addEventListener('pointermove', (e) => {
    if (e.pointerId !== activePointerId) return;
    const now = performance.now();
    const dt = Math.max(1, now - pointerLastTime);
    const dxStep = e.clientX - pointerLastX;
    pointerVelPx = pointerVelPx * 0.4 + (dxStep / dt) * 1000 * 0.6;
    pointerLastX = e.clientX;
    pointerLastTime = now;

    if (!capPhysics.dragging) {
      const dx = e.clientX - pointerStartX;
      const dy = e.clientY - pointerStartY;
      if (Math.abs(dy) > 10 && Math.abs(dy) > Math.abs(dx)) {
        clearTimeout(capHoldTimer);
        activePointerId = null;
        return;
      }
      if (Math.abs(dx) > 4 && Math.abs(dx) >= Math.abs(dy)) {
        clearTimeout(capHoldTimer);
        enterDragMode(e.clientX);
      }
    }
    if (capPhysics.dragging) {
      const raw = rawPosFromClientX(e.clientX);
      capPhysics.dragTarget = capsuleMagneticPosition(raw, CAP_MAX_INDEX);
      capPhysics.overscroll = capsuleOverscroll(raw, CAP_MAX_INDEX);
      setCapsuleHighlight(Math.max(0, Math.min(CAP_MAX_INDEX, Math.round(raw))));
      if (prefersReducedMotion()) {
        snapCapsuleImmediate(capPhysics.dragTarget);
      } else {
        startCapsuleLoop();
      }
    }
  });

  const finishCapsuleDrag = (e, cancelled = false) => {
    if (e.pointerId !== activePointerId) return;
    clearTimeout(capHoldTimer);
    activePointerId = null;
    try { capTabsEl.releasePointerCapture(e.pointerId); } catch (_) {}
    if (!capPhysics.dragging) return;
    suppressNextClick = true;
    setTimeout(() => { suppressNextClick = false; }, 0);
    const targetIdx = cancelled
      ? capPhysics.index
      : Math.max(0, Math.min(CAP_MAX_INDEX, Math.round(rawPosFromClientX(pointerLastX))));
    const velTabs = cancelled ? 0 : pointerVelPx / CAP_STRIDE_PX;
    animateCapsuleTo(targetIdx, true, velTabs);
  };

  capTabsEl.addEventListener('pointerup', (e) => finishCapsuleDrag(e, false));
  capTabsEl.addEventListener('pointercancel', (e) => finishCapsuleDrag(e, true));

  capBtns.forEach((btn) => {
    btn.addEventListener('click', () => {
      if (suppressNextClick) {
        suppressNextClick = false;
        return;
      }
      animateCapsuleTo(Number(btn.dataset.capIdx), false, 0);
    });
  });
  paintCapsulePill();
  $('cap-more-btn').addEventListener('click', () => openCapsulePop('more'));
  $('cap-kind-btn').addEventListener('click', () => openCapsulePop('kind'));
  $('cap-scroll-toggle').addEventListener('click', () => {
    closeCapsulePop();
    $('demo-capsule').classList.toggle('is-hidden');
  });

  // Media & Reader Primitives: Work mode swap, Player tabs, Stats bars
  document.querySelectorAll('[data-work-mode]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('[data-work-mode]').forEach((b) => b.classList.toggle('is-active', b === btn));
      const coverless = btn.dataset.workMode === 'coverless';
      $('pane-coverless').classList.toggle('is-active', coverless);
      $('pane-cover').classList.toggle('is-active', !coverless);
      $('pane-cover').dataset.placement = btn.dataset.workMode;
      $('demo-radius').disabled = coverless;
      $('demo-cover-replay').disabled = coverless;
      if (!coverless) showPanel($('pane-cover'));
    });
  });
  let playing = false;
  $('demo-play-btn').addEventListener('click', () => {
    playing = !playing;
    replaceGlyph($('demo-play-btn'), playing ? 'Pause' : 'Play', 22);
  });
  document.querySelectorAll('[data-player-tab]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('[data-player-tab]').forEach((b) => b.classList.toggle('is-active', b === btn));
      const eps = btn.dataset.playerTab === 'episodes';
      $('pane-episodes').classList.toggle('is-active', eps);
      $('pane-comments').classList.toggle('is-active', !eps);
    });
  });
  document.querySelectorAll('[data-ep-pick]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('[data-ep-pick]').forEach((b) => b.classList.toggle('is-active', b === btn));
      showToast(btn.textContent);
    });
  });

  const STATS_VALUES = [18, 42, 0, 64, 28, 76, 52, 14, 0, 88, 46, 62, 34, 92];
  const renderStatsBars = () => {
    const host = $('demo-stats-bars');
    host.innerHTML = STATS_VALUES.map((h, idx) => `
      <div class="ev-stats-col">
        <div class="ev-stats-fill${h === 0 ? ' is-zero' : ''}" style="--bar-h:3px" data-target="${Math.max(3, h)}"></div>
        <span class="ev-stats-day">${String(idx + 9).padStart(2, '0')}</span>
      </div>`).join('');
    requestAnimationFrame(() => requestAnimationFrame(() => {
      host.querySelectorAll('.ev-stats-fill').forEach((bar) => {
        bar.style.setProperty('--bar-h', `${bar.dataset.target}px`);
      });
    }));
  };
  renderStatsBars();
  $('demo-stats-replay').addEventListener('click', renderStatsBars);

  // Feedback & Icons: Dialog, Modal Sheet, Pull-to-Refresh + Progress Ring, Long-Press Tooltip, Icon Gallery
  $('open-dialog-btn').addEventListener('click', () => setBackdropOpen($('demo-dialog'), true));
  $('dialog-cancel-btn').addEventListener('click', () => setBackdropOpen($('demo-dialog'), false));
  $('dialog-close-btn').addEventListener('click', () => setBackdropOpen($('demo-dialog'), false));
  $('dialog-confirm-btn').addEventListener('click', () => {
    setBackdropOpen($('demo-dialog'), false);
    showToast(state.locale === 'zh' ? '已移除示例插件源' : 'Sample source removed');
  });
  $('demo-dialog').addEventListener('click', (e) => { if (e.target === $('demo-dialog')) setBackdropOpen($('demo-dialog'), false); });

  $('open-sheet-btn').addEventListener('click', () => setBackdropOpen($('demo-sheet'), true));
  $('sheet-close-btn').addEventListener('click', () => setBackdropOpen($('demo-sheet'), false));
  $('sheet-ok-btn').addEventListener('click', () => {
    setBackdropOpen($('demo-sheet'), false);
    showToast(state.locale === 'zh' ? '已保存底部表单设置' : 'Sheet settings applied');
  });
  $('demo-sheet').addEventListener('click', (e) => { if (e.target === $('demo-sheet')) setBackdropOpen($('demo-sheet'), false); });

  $('open-toast-btn').addEventListener('click', () => {
    showToast(state.locale === 'zh' ? 'EviloToast：悬停、按住或聚焦时暂停，释放后继续剩余倒计时' : 'EviloToast: hover, hold or focus pauses the countdown; release resumes the remaining time');
  });

  let ringBusy = false;
  $('demo-ring-btn').addEventListener('click', () => {
    if (ringBusy) return;
    ringBusy = true;
    $('demo-pull-reveal').classList.add('is-open');
    [22, 48, 76, 100].forEach((pct, i) => {
      setTimeout(() => {
        $('demo-ring-label').textContent = `${pct}%`;
        $('demo-ring-arc').style.strokeDashoffset = String(106.8 * (1 - pct / 100));
      }, i * 220);
    });
    setTimeout(() => {
      $('demo-pull-reveal').classList.remove('is-open');
      ringBusy = false;
    }, 1050);
  });

  // Long-press glass tooltip
  const trigger = $('demo-ellipsis-trigger');
  const tip = $('demo-fulltext-tooltip');
  let holdTimer = 0;
  let held = false;
  const hideTip = () => { clearTimeout(holdTimer); held = false; tip.classList.remove('is-visible'); };
  trigger.addEventListener('pointerdown', (e) => {
    trigger.setPointerCapture(e.pointerId);
    holdTimer = setTimeout(() => { held = true; tip.classList.add('is-visible'); }, 260);
  });
  trigger.addEventListener('pointerup', () => {
    if (held) hideTip();
    else { clearTimeout(holdTimer); tip.classList.toggle('is-visible'); }
  });
  trigger.addEventListener('pointercancel', hideTip);

  // Icon gallery controls
  renderIconGallery();
  document.querySelectorAll('[data-icon-size]').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.iconPx = Number(btn.dataset.iconSize);
      $('icon-gallery-grid').querySelectorAll('svg.ev-icon').forEach((svg) => {
        svg.style.width = `${state.iconPx}px`;
        svg.style.height = `${state.iconPx}px`;
      });
      document.querySelectorAll('[data-icon-size]').forEach((b) => b.classList.toggle('is-active', b === btn));
    });
  });
  $('icon-grid-toggle').addEventListener('click', () => {
    state.iconGrid = !state.iconGrid;
    $('icon-grid-toggle').classList.toggle('is-active', state.iconGrid);
    $('icon-gallery-grid').querySelectorAll('.ev-icon-cell').forEach((c) => c.classList.toggle('show-grid', state.iconGrid));
  });

  // Global outside click & Escape key handling
  document.addEventListener('pointerdown', (e) => {
    if (!$('palette-wrap').contains(e.target)) closePalettePopover();
    if (!menuPanel.contains(e.target) && !$('demo-capsule').contains(e.target)) closeCapsulePop();
    if (!held && tip.classList.contains('is-visible') && !trigger.contains(e.target) && !tip.contains(e.target)) hideTip();
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      closePalettePopover();
      closeCapsulePop();
      closeMobileDrawer();
      setBackdropOpen($('demo-dialog'), false);
      setBackdropOpen($('demo-sheet'), false);
      hideTip();
    }
  });
  window.addEventListener('resize', () => {
    syncSlidingIndicator($('sidebar-nav'), $('sidebar-indicator'), '.ev-nav-item.is-active');
  });

  applyLocale();
  setActiveView(state.view, false);
}

init();
