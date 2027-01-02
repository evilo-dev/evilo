import assert from 'node:assert/strict';
import { test } from 'node:test';
import { setupReadingSample, setupCoverStyles, setupGroupTrack, setupProgressSample, setupScrollSample, setupSearchSample, setupSheetEdges } from '../scripts/surfaces.js';

// Supply events and measurements, not a layout engine. Use the real choice, search and scroll handlers.
class Control extends EventTarget {
  constructor(id) { super(); this.id = id; }
  children = [];
  dataset = {};
  attributes = new Map();
  classes = new Set();
  classList = {
    add: name => this.classes.add(name), remove: name => this.classes.delete(name),
    toggle: (name, on) => on ? this.classes.add(name) : this.classes.delete(name),
  };
  style = { setProperty(name, value) { this[name] = value; } };
  value = '';
  inert = false;
  scrollTop = 0;
  scrollHeight = 1000;
  clientHeight = 300;
  offsetWidth = 198;
  offsetHeight = 48;
  isConnected = true;
  setAttribute(key, value) { this.attributes.set(key, value); }
  getAttribute(key) { return this.attributes.get(key); }
  removeAttribute(key) { this.attributes.delete(key); }
  focus() { document.activeElement = this; }
  get firstElementChild() { return this.children[0]; }
  get childElementCount() { return this.children.length; }
  append(...nodes) {
    for (const node of nodes) { node.remove(); node.parentElement = this; this.children.push(node); }
  }
  remove() {
    if (this.parentElement) this.parentElement.children.splice(this.parentElement.children.indexOf(this), 1);
    this.parentElement = null;
  }
  replaceChildren(...nodes) { for (const old of [...this.children]) old.remove(); this.append(...nodes); }
  insertAdjacentHTML() {} // Decorative choice arrows and check marks.
  set innerHTML(markup) {
    this.replaceChildren(...Array.from(markup.matchAll(this.id === 'demo-lines' ? /<div>/g : /<svg /g), () => new Control()));
  }
  getBoundingClientRect() { return { top: 24, bottom: 72, left: 16, right: 214, width: 198 }; }
  key(key, options) {
    const event = Object.assign(new Event('keydown', { cancelable: true }), { key, ...options });
    this.onkeydown?.(event);
    this.dispatchEvent(event);
    return event;
  }
  scroll(top) { this.scrollTop = top; this.dispatchEvent(new Event('scroll')); }
}

function controls(t) {
  const elements = new Map();
  const get = id => {
    if (!elements.has(id)) elements.set(id, new Control(id));
    return elements.get(id);
  };
  const env = {
    document: Object.assign(new EventTarget(), {
      documentElement: { dataset: {}, clientWidth: 360 }, body: new Control(),
      getElementById: get, createElement: () => new Control(),
    }),
    window: Object.assign(new EventTarget(), { innerHeight: 800, matchMedia: () => ({ matches: false }) }),
    getComputedStyle: () => ({ direction: 'ltr' }),
    ResizeObserver: class {
      constructor(notify) { this.notify = notify; }
      observe(target) { target.resize = this.notify; }
    },
  };
  for (const [name, value] of Object.entries(env)) {
    const original = Object.getOwnPropertyDescriptor(globalThis, name);
    t.after(() => original ? Object.defineProperty(globalThis, name, original) : delete globalThis[name]);
    globalThis[name] = value;
  }
  return name => get(`demo-${name}`);
}

function search(t) {
  const $ = controls(t), messages = [];
  const render = setupSearchSample(text => messages.push(text));
  render('zh', 'light');
  const input = $('search-input'), host = $('history-chips');
  const terms = () => host.children.map(chip => chip.firstElementChild.firstElementChild.textContent);
  const type = value => { input.value = value; input.dispatchEvent(new Event('input')); };
  return { $, input, host, terms, type, messages, render };
}

test('the history heading follows its chips when picking, typing, clearing and changing tone', t => {
  const { $, host, input, terms, render, type } = search(t);
  const heading = $('history-heading'), clear = $('search-clear');
  const original = terms();
  const light = host.firstElementChild.style['--chip-bg'];
  host.children[1].firstElementChild.onclick();
  assert.equal(input.value, original[1]);
  assert.equal(document.activeElement, input);
  assert.ok(host.hidden && heading.hidden && !clear.disabled);
  render('en', 'dark');
  assert.ok(host.hidden && heading.hidden);
  clear.onclick();
  assert.ok(!host.hidden && !heading.hidden && clear.disabled);
  assert.equal(terms()[0], original[1]);
  assert.notEqual(host.children[1].style['--chip-bg'], light);
  assert.equal($('history-clear').getAttribute('aria-label'), 'Clear search history');
  type('    ');
  assert.ok(!host.hidden && !heading.hidden);
  $('history-clear').onclick();
  assert.ok(host.hidden && heading.hidden);
  assert.equal($('count').textContent, '0');
  assert.equal(document.activeElement, input);
});

test('IME confirmation and key repeat never submit; committed terms are trimmed and deduplicated', t => {
  const { $, input, type, messages, terms } = search(t);
  $('history-clear').onclick();
  type('xing');
  input.key('Enter', { isComposing: true });
  type('星');
  input.key('Enter', { keyCode: 229 });
  input.key('Enter', { repeat: true });
  assert.deepEqual(messages, []);
  input.key('Enter');
  type('  North  ');
  input.key('Enter');
  type('NORTH');
  input.key('Enter');
  $('search-clear').onclick();
  assert.deepEqual(terms(), ['NORTH', '星']);
  assert.equal(messages.length, 3);
});

test('search history rejects invalid drafts and keeps only the eight newest sample terms', t => {
  const { $, input, type, messages, terms } = search(t);
  $('history-clear').onclick();
  const save = value => { type(value); input.key('Enter'); };
  const limit = '字'.repeat(160);
  for (const invalid of ['   ', 'one\ttwo', 'a\u007fb', 'a\u009fb', limit + '字']) save(invalid);
  assert.deepEqual(messages, []);
  save(` ${limit} `);
  assert.deepEqual(terms(), [limit]);
  const recent = Array.from({ length: 8 }, (_, index) => `query ${index}`);
  recent.forEach(save);
  $('search-clear').onclick();
  assert.deepEqual(terms(), recent.reverse());
  assert.equal($('count').textContent, '8');
});

test('held activation keys never toggle or commit a choice twice, but arrow keys still repeat', t => {
  const { $, terms } = search(t), sort = $('sort');
  for (const [key, arrow] of [['Enter', 'ArrowDown'], [' ', 'ArrowUp']]) {
    const before = terms();
    sort.key(key);
    sort.key(arrow, { repeat: true });
    const held = sort.key(key, { repeat: true });
    assert.equal(sort.getAttribute('aria-expanded'), 'true');
    assert.ok(held.defaultPrevented);
    assert.deepEqual(terms(), before);
    sort.key(key);
    assert.deepEqual(terms(), before.reverse());
    assert.ok(sort.key(key, { repeat: true }).defaultPrevented);
    assert.equal(sort.getAttribute('aria-expanded'), 'false');
  }
});

test('IME confirmation does not open the sort menu or commit the highlighted option', t => {
  const { $, terms } = search(t), sort = $('sort'), before = terms();
  for (const ime of [{ isComposing: true }, { keyCode: 229 }]) {
    sort.key('Enter', ime);
    assert.equal(sort.getAttribute('aria-expanded'), 'false');
    sort.key('Enter');
    sort.key('ArrowDown');
    sort.key('Enter', ime);
    assert.equal(sort.getAttribute('aria-expanded'), 'true');
    assert.deepEqual(terms(), before);
    sort.key('Escape');
  }
});

test('sort menu placement follows supplied phone and desktop bounds on resize in either tone', t => {
  const { $, render } = search(t), sort = $('sort');
  for (const tone of ['light', 'dark']) {
    render('en', tone);
    document.documentElement.clientWidth = 360;
    window.innerHeight = 800;
    sort.getBoundingClientRect = () => ({ top: 24, bottom: 72, left: 16, right: 64, width: 48 });
    sort.key('Enter');
    const popup = document.body.firstElementChild;
    assert.equal(popup.style.left, '8px');
    assert.equal(popup.style.top, '78px');
    document.documentElement.clientWidth = 1024;
    window.innerHeight = 900;
    popup.offsetWidth = 216;
    popup.offsetHeight = 160;
    sort.getBoundingClientRect = () => ({ top: 836, bottom: 884, left: 960, right: 1008, width: 48 });
    window.dispatchEvent(new Event('resize'));
    assert.equal(popup.style.left, '792px');
    assert.equal(popup.style.top, '670px');
    assert.equal(popup.style.transformOrigin, 'right bottom');
    sort.key('Escape');
  }
});

test('reopening a listbox while it exits preserves the new options and keyboard focus', async t => {
  const { $ } = search(t), sort = $('sort');
  sort.key('Enter');
  const old = document.body.firstElementChild;
  let fade, cancelScale;
  old.getAnimations = () => [
    { finished: new Promise(resolve => { fade = resolve; }) },
    { finished: new Promise((_, reject) => { cancelScale = reject; }) },
  ];
  sort.key('Escape');
  assert.equal(old.inert, true);
  assert.ok(!sort.getAttribute('aria-controls'));
  sort.key('Enter');
  const current = document.body.children[1];
  assert.equal(sort.getAttribute('aria-controls'), current.id);
  cancelScale(new Error('Scale cancelled'));
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(old.parentElement, document.body);
  fade();
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(document.body.childElementCount, 1);
  assert.equal(document.body.firstElementChild, current);
  assert.equal(document.activeElement, sort);
  assert.equal(sort.getAttribute('aria-activedescendant'), current.firstElementChild.id);
  sort.key('Escape');
  assert.equal(document.body.childElementCount, 0);
});

test('removal updates the count immediately and an interrupted exit cannot delete a new submission', async t => {
  const { $, input, host, type, terms, render } = search(t);
  const removed = host.firstElementChild, term = terms()[0], count = terms().length;
  let cancel;
  removed.getAnimations = () => [{ finished: new Promise((_, reject) => { cancel = reject; }) }];
  removed.children[1].onclick();
  assert.equal(removed.inert, true);
  assert.equal(removed.parentElement, host);
  assert.equal($('count').textContent, String(count - 1));
  render('en', 'dark');
  assert.ok(!terms().includes(term));
  type(term);
  input.key('Enter');
  $('search-clear').onclick();
  cancel(new Error('Exit interrupted'));
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(terms()[0], term);
  assert.equal(terms().length, count);
});

test('deleting and re-entering a term before the old exit ends retains the new record', async t => {
  const { $, input, host, type, terms } = search(t);
  const chip = host.firstElementChild, term = terms()[0];
  let finish;
  chip.getAnimations = () => [{ finished: new Promise(resolve => { finish = resolve; }) }];
  chip.children[1].onclick();
  type(term);
  input.key('Enter');
  $('search-clear').onclick();
  finish();
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(terms()[0], term);
});

test('with no transitions the last chip and heading disappear synchronously', t => {
  const { $, input, host, type } = search(t);
  document.documentElement.dataset.reducedMotion = 'true';
  $('history-clear').onclick();
  type('Only');
  input.key('Enter');
  $('search-clear').onclick();
  const chip = host.firstElementChild;
  chip.getAnimations = () => [];
  chip.children[1].onclick();
  assert.equal(host.children.length, 0);
  assert.ok(host.hidden && $('history-heading').hidden);
  assert.equal(input.value, '');
});

test('the progress sample shares one count, ignores repeat starts and resets after completion', t => {
  controls(t);
  const get = id => document.getElementById(`sim-${id}`);
  const start = get('refresh-btn'), banner = get('status-reveal'), dismiss = get('banner-dismiss');
  const progress = get('progress-fill'), label = get('progress-label');
  const steps = [];
  progress.max = 6;
  setupProgressSample(callback => steps.push(callback));
  assert.ok(banner.inert);
  start.onclick(); start.onclick();
  assert.ok(!banner.inert && dismiss.disabled && start.classes.has('is-spinning'));
  assert.equal(steps.length, 4);
  for (const value of [0, 1, 3, 5, 6]) {
    if (value) steps.shift()();
    assert.equal(progress.value, value);
    assert.equal(label.textContent, `${value} / 6`);
    assert.equal(progress.classes.has('is-complete'), value === 6);
  }
  assert.ok(!dismiss.disabled && !start.classes.has('is-spinning'));
  dismiss.focus(); dismiss.onclick();
  assert.ok(banner.inert && !banner.classes.has('is-open'));
  assert.equal(document.activeElement, start);
  start.onclick();
  assert.equal(progress.value, 0);
  assert.ok(!progress.classes.has('is-complete'));
});

test('sheet fades are proportional to hidden content, clear at the edge and reset on reopen', t => {
  const viewport = controls(t)('sheet-scroll');
  const reset = setupSheetEdges(viewport);
  const edges = () => [viewport.style['--top'], viewport.style['--bottom']];
  assert.deepEqual(edges(), ['0px', '16px']);
  viewport.scroll(2); assert.deepEqual(edges(), ['2px', '16px']);
  viewport.scroll(699); assert.deepEqual(edges(), ['16px', '1px']);
  viewport.scroll(701); assert.deepEqual(edges(), ['16px', '0px']);
  reset(); assert.deepEqual(edges(), ['0px', '16px']);
  viewport.scrollHeight = 280; viewport.resize();
  assert.deepEqual(edges(), ['0px', '0px']);
});

test('group track changes between equal columns and horizontal overflow after label or width changes', t => {
  const $ = controls(t), track = $('track'), first = $('first'), last = $('last');
  track.querySelectorAll = () => [first, last];
  first.scrollWidth = 55; last.scrollWidth = 102; track.clientWidth = 300;
  setupGroupTrack(track);
  assert.equal(track.classes.has('has-overflow'), false);
  last.scrollWidth = 190; last.resize(); assert.equal(track.classes.has('has-overflow'), true);
  track.clientWidth = 500; track.resize(); assert.equal(track.classes.has('has-overflow'), false);
});

function scrollSample(t) {
  const $ = controls(t), list = $('scroll'), floating = $('float');
  const filters = ['all', 'read', 'unread'].map(value => ({ value, checked: value === 'all' }));
  list.querySelectorAll = selector => { assert.equal(selector, 'input[type="radio"]'); return filters; };
  $('region').append(list, floating);
  $('prefix').append(new Control('cover'), new Control('tags'), new Control('summary'));
  $('favorite').append(new Control());
  $('favorite').setAttribute('aria-pressed', 'false');
  $('categories').hidden = true;
  const render = setupScrollSample();
  render(true);
  return { $, list, floating, filters, render };
}

test('eight pixels within a gesture toggle actions; resizing is not a new gesture', t => {
  const { list, floating } = scrollSample(t);
  list.scroll(4);
  assert.equal(floating.inert, false);
  list.resize();
  list.scroll(8);
  assert.equal(floating.inert, true);
  list.scroll(60);
  list.scroll(55);
  list.scroll(58);
  list.scroll(51);
  assert.equal(floating.inert, true);
  list.scroll(50);
  assert.equal(floating.inert, false);
  list.scroll(55);
  list.dispatchEvent(new Event('scrollend'));
  list.scroll(60);
  assert.equal(floating.inert, false);
});

test('the last edge hides actions, the top wins for a short list, and filtering restores the top', t => {
  const { $, list, floating, filters } = scrollSample(t);
  list.scroll(698);
  list.scroll(685);
  assert.equal(floating.inert, false);
  list.scroll(700);
  assert.equal(floating.inert, true);
  assert.ok(list.classes.has('can-up') && !list.classes.has('can-down'));
  for (const filter of filters) {
    filters.forEach(item => { item.checked = item === filter; });
    filter.onchange();
    assert.equal(list.scrollTop, 0);
    assert.equal(floating.inert, false);
    const visible = $('lines').children.filter(item => !item.hidden).length;
    assert.equal(visible, filter.value === 'all' ? 18 : 9);
    assert.equal($('chapters-count').textContent, String(visible));
  }
  list.scrollHeight = list.clientHeight;
  list.resize();
  assert.equal(floating.inert, false);
  assert.ok(!list.classes.has('can-up') && !list.classes.has('can-down'));
});

test('inset search and order preserve the read filter, count and input focus', t => {
  const { $, filters, render } = scrollSample(t);
  const input = $('line-search'), order = $('line-order');
  input.focus(); input.value = '1'; input.oninput();
  assert.equal($('chapters-count').textContent, '10');
  filters.forEach(control => { control.checked = control.value === 'read'; });
  filters[1].onchange();
  assert.equal($('chapters-count').textContent, '5');
  order.onclick(); render(false);
  assert.equal(order.getAttribute('aria-pressed'), 'true');
  assert.ok($('lines').classes.has('is-reversed'));
  assert.equal(order.getAttribute('aria-label'), 'Newest first');
  assert.equal(document.activeElement, input);
  input.value = ''; input.oninput(); order.onclick();
  assert.equal($('chapters-count').textContent, '9');
  assert.ok(!$('lines').classes.has('is-reversed'));
});

test('keyboard choices move the same three sections and never reset the list on a language change', t => {
  const { $, list, render } = scrollSample(t);
  const pieces = [...$('prefix').children], pin = $('pin');
  for (const n of [1, 2, 3, 0]) {
    list.scroll(72);
    pin.key('Enter');
    pin.key('ArrowDown');
    pin.key('Enter');
    assert.equal(pin.getAttribute('aria-expanded'), 'false');
    assert.equal(document.activeElement, pin);
    assert.equal(list.scrollTop, 0);
    assert.deepEqual($('pinned').children, pieces.slice(0, n));
    assert.deepEqual($('prefix').children, pieces.slice(n));
  }
  list.scroll(90);
  render(false);
  assert.equal(list.scrollTop, 90);
  assert.equal(pin.getAttribute('aria-label'), 'Scroll range: Scroll entire page');
});

test('cover styles keep custom color and motion local and disable artwork tools for text rows', t => {
  const $ = controls(t), grid = document.getElementById('pane-cover');
  const cards = [new Control(), new Control()];
  for (const [i, card] of cards.entries()) {
    const drawing = new Control(['peaks', 'orbit'][i]);
    drawing.cloneNode = function () { return Object.assign(new Control(this.id), { cloneNode: this.cloneNode }); };
    card.append(drawing);
  }
  grid.querySelectorAll = () => cards;
  grid.toggleAttribute = (key, visible) => grid.classList.toggle(key, visible);
  $('art-style').value = 'pair';
  $('art-motion').checked = true;
  const update = setupCoverStyles();
  assert.deepEqual(cards.map(el => el.firstElementChild.id), ['peaks', 'orbit']);
  assert.equal($('art-palette').children.length, 15);
  $('art-style').value = 'orbit'; $('art-style').onchange();
  assert.ok(cards.every(card => card.firstElementChild.id === 'orbit'));
  $('art-palette').value = 'custom'; $('art-palette').onchange();
  $('art-color').value = '#123456'; $('art-color').oninput();
  assert.equal(grid.style['--art-color'], '#123456');
  assert.equal($('art-custom').hidden, false);
  $('art-motion').checked = false; $('art-motion').onchange();
  assert.ok(grid.classes.has('data-still'));
  $('art-style').value = 'solid'; $('art-style').onchange();
  assert.ok(cards.every(card => !card.childElementCount && card.classes.has('ev-solid')));
  assert.equal($('art-motion').disabled, true);
  grid.dataset.placement = 'coverless'; update();
  assert.ok(['style', 'palette', 'color', 'motion'].every(id => $(`art-${id}`).disabled));
});

test('cover replay leaves titles visible by default and can synchronize both layouts', t => {
  const { $ } = scrollSample(t);
  const grid = document.getElementById('pane-cover');
  const targets = [];
  grid.querySelectorAll = selector => { targets.push(selector); return [new Control()]; };
  for (const placement of ['overlay', 'below']) {
    grid.dataset.placement = placement;
    $('cover-sync').checked = false;
    $('cover-replay').onclick();
    $('cover-sync').checked = true;
    $('cover-replay').onclick();
  }
  assert.deepEqual(targets, ['.ev-cover-art', '.ev-cover-card', '.ev-cover-art', '.ev-cover-card']);
});

test('switching cover timing during a replay never keeps both the card and its artwork fading', async t => {
  const { $ } = scrollSample(t);
  const grid = document.getElementById('pane-cover');
  const card = new Control(), art = new Control(), finishes = [];
  grid.querySelectorAll = selector => [selector === '.ev-cover-card' ? card : art];
  card.getAnimations = art.getAnimations = () => [{ finished: new Promise(resolve => finishes.push(resolve)) }];
  for (const sync of [true, false, true]) {
    $('cover-sync').checked = sync;
    $('cover-replay').onclick();
    assert.equal(card.classes.has('ev-replay-cover'), sync);
    assert.equal(art.classes.has('ev-replay-cover'), !sync);
  }
  finishes[0](); finishes[1]();
  await new Promise(resolve => setImmediate(resolve));
  assert.ok(card.classes.has('ev-replay-cover'), 'An earlier completion must not stop a new replay.');
  finishes[2]();
  await new Promise(resolve => setImmediate(resolve));
  assert.ok(!card.classes.size && !art.classes.size);
  document.documentElement.dataset.reducedMotion = 'true';
  $('cover-replay').onclick();
  assert.equal(finishes.length, 3, 'Reduced motion must skip replay.');
});

test('rapid favorite toggles reveal categories only when saved and reserve the measured row height', t => {
  const { $, list, floating } = scrollSample(t);
  const favorite = $('favorite');
  for (const saved of [true, false, true, false]) {
    favorite.onclick();
    assert.equal(favorite.getAttribute('aria-pressed'), String(saved));
    assert.equal(favorite.classes.has('ev-btn-accent'), saved);
    assert.equal($('categories').hidden, !saved);
    floating.offsetHeight = saved ? 112 : 52;
    floating.resize();
    assert.equal(list.parentElement.style['--action-space'], saved ? '140px' : '80px');
  }
  $('read').onclick();
  assert.equal(document.activeElement, list);
  assert.equal(list.scrollTop, list.scrollHeight);
});

test('jump controls keep the previous viewport across edge jumps and forget it on filter change', t => {
  const { $, list } = scrollSample(t);
  list.scroll(319);
  $('jump-top').onclick(); assert.equal(list.scrollTop, 0);
  $('jump-bottom').onclick(); assert.equal(list.scrollTop, 700);
  $('jump-back').onclick(); assert.equal(list.scrollTop, 319);
  assert.ok($('jump-back').disabled);
  $('jump-top').onclick(); $('line-search').value = '1'; $('line-search').oninput();
  assert.ok($('jump-back').disabled);
});

test('history is inert while browsing forward and returns on reversal before the top', t => {
  const { $, type, host } = search(t);
  type('drift');
  const list = $('search-results'), panel = $('history-panel');
  list.scroll(110); assert.equal(panel.inert, true);
  list.scroll(109); assert.equal(panel.inert, true);
  list.scroll(98); assert.equal(panel.inert, false); assert.equal(host.hidden, false);
  list.scroll(130); assert.equal(panel.inert, true);
  type(''); assert.equal(panel.inert, false);
});

test('translation preview returns to the selected script without modifying the sample', t => {
  const $ = controls(t), buttons = [new Control(), new Control(), new Control()];
  $('script').querySelectorAll = () => buttons;
  $('passage').textContent = 'Original';
  setupReadingSample();
  assert.equal($('reading-prev').disabled, true);
  assert.equal($('reading-next').disabled, false);
  buttons[2].dispatchEvent(new Event('click'));
  const previous = $('passage').textContent;
  assert.match(previous, /下一頁/);
  $('translate').dispatchEvent(new Event('click'));
  assert.equal($('passage').lang, 'en');
  $('translate').dispatchEvent(new Event('click'));
  assert.equal($('passage').textContent, previous);
  $('translate').dispatchEvent(new Event('click'));
  buttons[1].dispatchEvent(new Event('click'));
  assert.equal($('passage').lang, 'en');
  $('reading-next').dispatchEvent(new Event('click'));
  assert.equal($('translate').getAttribute('aria-pressed'), 'false');
  assert.match($('passage').textContent, /旧车票/);
  assert.equal($('reading-next').disabled, true);
  assert.equal($('reading-prev').disabled, false);
  $('reading-prev').dispatchEvent(new Event('click'));
  buttons[0].dispatchEvent(new Event('click'));
  assert.equal($('passage').textContent, 'Original');
});
