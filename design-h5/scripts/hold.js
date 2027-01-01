// The pointer owns recognition, not the lifetime of the copy action.
export function bindHold(target, { caption, actions, feedback, copy, popup, schedule = setTimeout, cancel = clearTimeout }) {
  let pointer, timer, shown, suppressClick = false;
  function end() {
    if (pointer) suppressClick = true;
    cancel(timer);
    pointer = null;
    if (shown) feedback(null);
    shown = null;
  }
  function valid(press) {
    return target.isConnected && !document.hidden && document.hasFocus?.() !== false &&
      caption.textContent === press.title && !target.closest('[inert]') && target.getClientRects().length !== 0 &&
      target.checkVisibility?.({ visibilityProperty: true }) !== false;
  }
  function reveal(press) {
    shown = press;
    feedback(press.title, async () => {
      if (shown !== press || press.busy) return;
      if (!valid(press)) { end(); return; }
      press.busy = true;
      try {
        const result = await copy(press.title);
        if (result && shown === press) end();
        return result;
      } finally { press.busy = false; }
    }, caption);
  }
  target.addEventListener('pointerdown', e => {
    if (pointer || e.button !== 0 || !e.isPrimary) return;
    end();
    suppressClick = false;
    const press = { id: e.pointerId, x: e.clientX, y: e.clientY,
      title: caption.textContent, text: !actions || caption.contains(e.target) };
    target.setPointerCapture(press.id);
    pointer = press;
    timer = schedule(() => {
      if (pointer !== press || !valid(press)) return;
      suppressClick = true;
      if (press.text) reveal(press);
      else { end(); actions(target); }
    }, 500);
  });
  target.addEventListener('pointermove', e => {
    if (pointer?.id === e.pointerId && Math.hypot(e.clientX - pointer.x, e.clientY - pointer.y) > 10) end();
  });
  target.addEventListener('pointerup', e => {
    if (pointer?.id === e.pointerId) { cancel(timer); pointer = null; }
  });
  for (const type of ['pointercancel', 'lostpointercapture']) {
    target.addEventListener(type, e => { if (pointer?.id === e.pointerId) end(); });
  }
  target.addEventListener('click', e => {
    if (e.detail && suppressClick) { e.preventDefault(); suppressClick = false; return; }
    if (actions) actions(target); else reveal({ title: caption.textContent });
  });
  target.addEventListener('contextmenu', e => { if (pointer || suppressClick) e.preventDefault(); });
  target.addEventListener('keydown', e => {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      if (!e.repeat) {
        if (e.shiftKey || !actions) reveal({ title: caption.textContent }); else target.click();
      }
    }
  });
  document.addEventListener('pointerdown', e => { if (!popup?.contains(e.target)) end(); }, true);
  document.addEventListener('keydown', e => { if (e.key === 'Escape') end(); });
  document.addEventListener('visibilitychange', end);
  document.addEventListener('scroll', e => { if (!popup?.contains(e.target)) end(); }, true);
  window.addEventListener('blur', end);
  window.addEventListener('resize', end);
  return end;
}

export function setupCoverHolds(copy) {
  const tip = document.getElementById('demo-title-hold');
  const sheet = document.getElementById('demo-cover-actions');
  const note = document.getElementById('demo-cover-note');
  const preview = document.getElementById('demo-cover-preview');
  const close = document.getElementById('demo-cover-close');
  const zh = () => document.documentElement.lang.startsWith('zh');
  const hint = () => zh() ? '组件演示，不会保存、分享或更改壁纸。' : 'Component demo. No files are sent or saved, and wallpaper stays unchanged.';
  const button = tip.lastElementChild;
  let owner;
  function feedback(text, action, caption) {
    tip.classList.toggle('is-visible', text !== null);
    tip.inert = text === null;
    if (text === null) {
      if (tip.contains(document.activeElement)) owner?.focus({ preventScroll: true });
      owner?.setAttribute('aria-expanded', 'false');
      button.onclick = null;
      return;
    }
    owner = caption.closest('[role="button"]');
    owner?.setAttribute('aria-expanded', 'true');
    tip.firstElementChild.textContent = text;
    button.onclick = action;
    button.focus({ preventScroll: true });
    const rect = caption.getBoundingClientRect();
    tip.style.left = `${Math.max(8, Math.min(innerWidth - tip.offsetWidth - 8, rect.left + (rect.width - tip.offsetWidth) / 2))}px`;
    const above = rect.top - tip.offsetHeight - 8;
    tip.style.top = `${above >= 8 ? above : Math.max(8, Math.min(rect.bottom + 8, innerHeight - tip.offsetHeight - 8))}px`;
  }
  function actions(card) {
    document.getElementById('demo-cover-name').textContent = card.querySelector('.ev-cover-caption').textContent;
    close.setAttribute('aria-label', zh() ? '关闭' : 'Close');
    note.textContent = hint();
    preview.replaceChildren(card.querySelector('.ev-cover-art').cloneNode(true));
    preview.style.setProperty('--art-color', card.parentElement.style.getPropertyValue('--art-color'));
    preview.hidden = true;
    sheet.showModal();
  }
  close.onclick = () => sheet.close();
  if (!('closedBy' in sheet)) sheet.addEventListener('click', event => {
    if (event.target !== sheet) return;
    const box = sheet.getBoundingClientRect();
    if (event.clientX < box.left || event.clientX > box.right || event.clientY < box.top || event.clientY > box.bottom) sheet.close();
  });
  sheet.querySelectorAll('.ev-hold-options button').forEach((button, i) => {
    button.onclick = () => {
      if (i === 0) preview.hidden = !preview.hidden;
      note.textContent = i === 0 ? hint() : `${button.textContent} · ${hint()}`;
    };
  });
  const holds = [...document.querySelectorAll('.ev-cover-card')].map(card =>
    bindHold(card, { caption: card.querySelector('.ev-cover-caption'), feedback, copy, popup: tip, actions }));
  const title = document.querySelector('#pane-coverless .ev-row-title');
  holds.push(bindHold(title, { caption: title, feedback, copy, popup: tip }));
  for (const field of document.querySelectorAll('.ev-credit [data-zh], .ev-value-strip dd, .ev-byline')) {
    field.tabIndex = 0;
    field.setAttribute('role', 'button');
    holds.push(bindHold(field, { caption: field, feedback, copy, popup: tip }));
  }
  return () => holds.forEach(cancel => cancel());
}
