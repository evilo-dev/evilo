// One owner for a cover and its caption. Never schedule a copy for an ordinary click.
export function bindHold(target, { caption, actions, feedback, copy, schedule = setTimeout, cancel = clearTimeout }) {
  let pointer, timer, suppressClick = false;
  function end(event) {
    if (!pointer) return;
    if (event?.type !== 'pointerup') suppressClick = true;
    cancel(timer);
    if (pointer.copy) feedback(null);
    pointer = null;
  }
  function valid(press) {
    if (pointer !== press) return false;
    if (!target.isConnected || document.hidden || document.hasFocus?.() === false || caption.textContent !== press.title ||
        target.closest('[inert]') || target.getClientRects().length === 0 || target.checkVisibility?.({ visibilityProperty: true }) === false) {
      end();
      return false;
    }
    return true;
  }
  async function tick(press, remaining) {
    if (!valid(press)) return;
    feedback(press.title, remaining, caption);
    if (remaining) {
      timer = schedule(() => tick(press, remaining - 1), 1000);
    } else {
      const success = await copy(press.title);
      if (valid(press)) feedback(press.title, success, caption);
    }
  }
  target.addEventListener('pointerdown', e => {
    if (pointer || e.button !== 0 || !e.isPrimary) return;
    suppressClick = false;
    const press = { id: e.pointerId, x: e.clientX, y: e.clientY,
      title: caption.textContent, copy: !actions || caption.contains(e.target) };
    target.setPointerCapture(press.id);
    pointer = press;
    timer = schedule(() => {
      if (!valid(press)) return;
      suppressClick = true;
      if (press.copy) tick(press, 3);
      else { end(); actions(target); }
    }, 500);
  });
  target.addEventListener('pointermove', e => {
    if (pointer?.id === e.pointerId && Math.hypot(e.clientX - pointer.x, e.clientY - pointer.y) > 10) {
      suppressClick = true;
      end();
    }
  });
  for (const type of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    target.addEventListener(type, e => { if (pointer?.id === e.pointerId) end(e); });
  }
  target.addEventListener('click', e => {
    if (e.detail && suppressClick) { e.preventDefault(); suppressClick = false; return; }
    if (actions) actions(target); else copy(caption.textContent);
  });
  target.addEventListener('contextmenu', e => {
    if (pointer || suppressClick) e.preventDefault();
  });
  target.addEventListener('keydown', e => {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      if (!e.repeat) target.click();
    }
  });
  document.addEventListener('pointerdown', e => { if (pointer && pointer.id !== e.pointerId) end(); }, true);
  document.addEventListener('keydown', e => { if (e.key === 'Escape') end(); });
  document.addEventListener('visibilitychange', end);
  document.addEventListener('scroll', end, true);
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
  function feedback(text, state, caption) {
    tip.classList.toggle('is-visible', text !== null);
    tip.setAttribute('aria-hidden', String(text === null));
    if (text === null) return;
    tip.firstElementChild.textContent = text;
    tip.lastElementChild.textContent = typeof state === 'boolean'
      ? (state ? (zh() ? '已复制' : 'Copied') : (zh() ? '复制失败' : 'Copy failed'))
      : state ? (zh() ? `${state} 秒后复制` : `Copy in ${state}s`) : (zh() ? '正在复制…' : 'Copying…');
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
  sheet.addEventListener('click', event => {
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
    bindHold(card, { caption: card.querySelector('.ev-cover-caption'), feedback, copy, actions }));
  const title = document.querySelector('#pane-coverless .ev-row-title');
  holds.push(bindHold(title, { caption: title, feedback, copy }));
  return () => holds.forEach(cancel => cancel());
}
