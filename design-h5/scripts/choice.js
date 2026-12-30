import { iconSvg } from './icons.js';
import { afterExit } from './motion.js';

// A single anchored listbox, outside clipped cards. Focus stays on the trigger so
// Tab follows document order and an outside pointer keeps its own focus target.
let dismiss;
export function closeChoice() { dismiss?.(); }

export function bindChoice(button, { title, choices, value, onSelect, icon, iconOnly = false }) {
  if (button.getAttribute('aria-expanded') === 'true') closeChoice();
  const id = `${button.id}-options`;
  button.setAttribute('role', 'combobox');
  button.setAttribute('aria-haspopup', 'listbox');
  button.setAttribute('aria-expanded', 'false');
  button.classList.add('ev-choice-trigger');
  button.classList.toggle('is-icon', iconOnly);
  let open = false;
  let popup;
  let active;
  let prefix = '';
  let lastTyped = 0;
  const label = document.createElement('span');
  label.className = 'ev-choice-value';
  button.innerHTML = icon ? iconSvg(icon, 20) : '';
  if (!iconOnly) button.append(label);
  if (!icon) button.insertAdjacentHTML('beforeend', iconSvg('Down', 18, 'ev-choice-arrow'));

  function sync(next) {
    value = next;
    const text = choices.find(([key]) => key === value)?.[1] || '';
    label.textContent = text;
    button.setAttribute('aria-label', `${title}: ${text}`);
    if (iconOnly) button.title = `${title}: ${text}`;
    if (open) close();
  }
  function position() {
    const rect = button.getBoundingClientRect();
    const width = document.documentElement.clientWidth;
    const height = window.innerHeight;
    if (!button.isConnected || !rect.width || rect.bottom < 0 || rect.top > height) return close();
    const gap = 6, margin = 8;
    popup.style.minWidth = `${Math.min(360, Math.max(196, rect.width), width - margin * 2)}px`;
    const below = height - rect.bottom - margin - gap;
    const above = rect.top - margin - gap;
    const up = below < Math.min(320, popup.scrollHeight + 2) && above > below;
    popup.style.maxHeight = `${Math.max(48, Math.min(360, up ? above : below))}px`;
    const rightAlign = iconOnly !== (getComputedStyle(button).direction === 'rtl');
    const left = rightAlign ? rect.right - popup.offsetWidth : rect.left;
    const top = up ? rect.top - gap - popup.offsetHeight : rect.bottom + gap;
    popup.style.left = `${Math.max(margin, Math.min(left, width - margin - popup.offsetWidth))}px`;
    popup.style.top = `${Math.max(margin, Math.min(top, height - margin - popup.offsetHeight))}px`;
    popup.style.transformOrigin = `${rightAlign ? 'right' : 'left'} ${up ? 'bottom' : 'top'}`;
  }
  function highlight(index) {
    if (!open) return;
    active = (index + choices.length) % choices.length;
    const row = popup.children[active];
    for (const option of popup.children) option.classList.toggle('is-current', row === option);
    button.setAttribute('aria-activedescendant', row.id);
    if (row.offsetTop < popup.scrollTop) popup.scrollTop = row.offsetTop;
    else if (row.offsetTop + row.offsetHeight > popup.scrollTop + popup.clientHeight) {
      popup.scrollTop = row.offsetTop + row.offsetHeight - popup.clientHeight;
    }
  }
  function outside(event) {
    if (!button.contains(event.target) && !popup.contains(event.target)) close();
  }
  function reposition(event) { if (event.target !== popup) position(); }
  function close() {
    if (!open) return;
    open = false;
    dismiss = undefined;
    document.removeEventListener('pointerdown', outside, true);
    document.removeEventListener('focusin', outside, true);
    window.removeEventListener('scroll', reposition, true);
    window.removeEventListener('resize', position);
    button.removeAttribute('aria-controls');
    button.removeAttribute('aria-activedescendant');
    button.setAttribute('aria-expanded', 'false');
    const leaving = popup;
    leaving.inert = true;
    leaving.removeAttribute('id');
    for (const row of leaving.children) row.removeAttribute('id');
    leaving.classList.remove('is-open');
    afterExit(leaving, () => leaving.remove());
  }
  function choose(index, event) {
    const next = choices[index][0];
    close();
    button.focus({ preventScroll: true });
    if (next !== value) {
      sync(next);
      onSelect(next, event);
    }
  }
  function show() {
    if (button.disabled || !choices.length || open) return;
    closeChoice();
    open = true;
    dismiss = close;
    prefix = '';
    popup = document.createElement('div');
    popup.id = id;
    popup.className = 'ev-choice-popup ev-panel-glass';
    popup.setAttribute('role', 'listbox');
    popup.setAttribute('aria-label', title);
    choices.forEach(([key, text], index) => {
      const row = document.createElement('div');
      row.id = `${id}-${index}`;
      row.setAttribute('role', 'option');
      row.setAttribute('aria-selected', String(key === value));
      row.textContent = text;
      row.insertAdjacentHTML('beforeend', iconSvg('Check', 18));
      row.onpointerdown = e => { if (e.pointerType === 'mouse') e.preventDefault(); };
      row.onclick = e => choose(index, e);
      popup.append(row);
    });
    button.focus({ preventScroll: true });
    button.setAttribute('aria-expanded', 'true');
    button.setAttribute('aria-controls', id);
    document.body.append(popup);
    position();
    if (!open) return;
    highlight(Math.max(0, choices.findIndex(([key]) => key === value)));
    popup.classList.add('is-open');
    document.addEventListener('pointerdown', outside, true);
    document.addEventListener('focusin', outside, true);
    window.addEventListener('scroll', reposition, true);
    window.addEventListener('resize', position);
  }
  button.onclick = () => open ? close() : show();
  button.onkeydown = e => {
    if (e.ctrlKey || e.metaKey || e.isComposing || e.keyCode === 229 || !choices.length) return;
    if (e.key === 'Tab') { close(); return; }
    if (e.key === 'Escape' && !open) return;
    if (e.key === 'Escape') close();
    else if (e.key === 'Enter' || e.key === ' ') {
      // Consume repeats so the button's native click cannot reopen the listbox.
      if (!e.repeat) open ? choose(active, e) : show();
    } else if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      if (open) highlight(active + (e.key === 'ArrowDown' ? 1 : -1)); else show();
    } else if (e.key === 'Home' || e.key === 'End') {
      show(); highlight(e.key === 'Home' ? 0 : choices.length - 1);
    } else if (e.key.length === 1 && !e.altKey) {
      show();
      prefix = (e.timeStamp - lastTyped < 600 ? prefix : '') + e.key.toLocaleLowerCase();
      lastTyped = e.timeStamp;
      const match = choices.findIndex(([, text]) => text.toLocaleLowerCase().startsWith(prefix));
      if (match >= 0) highlight(match);
    } else return;
    e.preventDefault();
    e.stopPropagation();
  };
  sync(value);
  return sync;
}
