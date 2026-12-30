/* ==========================================================================
   evilo Motion Engine — Matches EviloMotion.kt & EviloThemeReveal.kt
   450ms soft-edge circular View Transition + disc fallback,
   sliding selection indicator, and reduced-motion discipline.
   ========================================================================== */

export const MOTION_SPECS = [
  { role: 'Theme / Tone Reveal', duration: '450ms', curve: 'cubic-bezier(0.455, 0.03, 0.515, 0.955)', detail: '40% soft-edge radial feather (expand on dark/palette, contract on dark→light)' },
  { role: 'Page Stack Slide', duration: '400ms', curve: 'cubic-bezier(0.48, 0.19, 0.05, 1.03)', detail: 'Full-width slide with slight overshoot' },
  { role: 'Page Stack Fade / Scale', duration: '300 / 500ms', curve: '(0.4, 0.4, 0.17, 0.9) / (0.55, 0.55, 0, 1)', detail: 'Incoming settles 1.15 → 1.0; underlying recedes 1.0 → 0.95' },
  { role: 'Classic short slide', duration: '460ms', curve: 'Standard', detail: 'Opposing 20dp shifts and crossfade' },
  { role: 'Offset slide', duration: '380ms', curve: 'Navigation', detail: '56dp foreground / 28dp background; staggered fade' },
  { role: 'Shared Spatial / Bars', duration: '460ms', curve: 'cubic-bezier(0.4, 0, 0.2, 1)', detail: 'Shared layout & chart bar height interpolation' },
  { role: 'Modal Sheet (SheetScheme)', duration: '400ms', curve: 'cubic-bezier(0.4, 0, 0.2, 1)', detail: 'Dedicated show/drag/scrim/hide scheme' },
  { role: 'Content Swap', duration: '380ms', curve: 'cubic-bezier(0.48, 0.19, 0.10, 1)', detail: '56dp incoming / 28dp outgoing asymmetric local slide' },
  { role: 'Text / Icon Replace', duration: '320 / 240ms', curve: 'Standard / bounce', detail: 'Discrete updates only; live drag labels stay opaque' },
  { role: 'Capsule Selection & Drag', duration: 'Underdamped springs', curve: 'Lead (0.56/460) + Follow (0.64/290) + Lift (0.50/520) + Squish (0.36/520)', detail: '140ms hold-lift, magnetic pull, edge rubber-band, up to 32% liquid stretch & jelly settle' },
  { role: 'Capsule Press / Release', duration: '80ms + spring', curve: 'damping 0.5, stiffness 550', detail: 'Press to 88%, spring to 108% selected / 100% resting' },
  { role: 'Component Enter / Exit', duration: '220 / 180ms', curve: 'cubic-bezier(0.4, 0, 0.2, 1)', detail: 'Contextual actions, popovers, dialogs, tooltips' },
  { role: 'Spinning Refresh Action', duration: '900ms', curve: 'linear infinite', detail: 'TopAppBar refresh icon rotates while checking' },
];

const SOFT_EDGE = 0.4;
let revealSeq = 0;

export function prefersReducedMotion() {
  return document.documentElement.dataset.reducedMotion === 'true'
    || (typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches);
}

// Use the actual transitions, including cancellation and the no-motion case.
export function afterExit(element, finish) {
  const animations = element.getAnimations?.() || [];
  if (animations.length) Promise.allSettled(animations.map(a => a.finished)).then(finish);
  else finish();
}

export function originFromEvent(event, fallbackEl) {
  if (event && event.detail > 0) return { x: event.clientX, y: event.clientY };
  const target = fallbackEl || (event && event.currentTarget);
  if (target && typeof target.getBoundingClientRect === 'function') {
    const rect = target.getBoundingClientRect();
    return { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 };
  }
  return { x: window.innerWidth - 40, y: 28 };
}

export function runThemeReveal(commit, origin, direction = 'expand') {
  const effect = document.documentElement.dataset.themeEffect;
  if (prefersReducedMotion() || effect === 'none') {
    commit();
    return;
  }
  const point = origin || { x: window.innerWidth - 40, y: 28 };
  const radius = Math.hypot(
    Math.max(point.x, window.innerWidth - point.x),
    Math.max(point.y, window.innerHeight - point.y),
  );
  const root = document.documentElement;

  if (typeof document.startViewTransition === 'function' && document.visibilityState !== 'hidden') {
    const seq = ++revealSeq;
    root.style.setProperty('--ev-vt-x', `${point.x}px`);
    root.style.setProperty('--ev-vt-y', `${point.y}px`);
    root.style.setProperty('--ev-vt-cover', `${radius / (1 - SOFT_EDGE)}px`);
    let timer = 0;
    const cleanup = () => {
      if (seq !== revealSeq) return;
      window.clearTimeout(timer);
      delete root.dataset.vt;
      root.style.removeProperty('--ev-vt-x');
      root.style.removeProperty('--ev-vt-y');
      root.style.removeProperty('--ev-vt-cover');
    };
    try {
      const vt = document.startViewTransition(() => {
        root.dataset.vt = effect && effect !== 'circle' ? effect : direction;
        commit();
      });
      vt.ready?.catch(() => {});
      vt.finished.catch(() => {}).finally(cleanup);
      timer = window.setTimeout(cleanup, 1500);
      return;
    } catch (_) {
      cleanup();
      commit();
      return;
    }
  }

  commit();
  if (effect && effect !== 'circle') return;
  const disc = document.createElement('div');
  disc.className = 'ev-theme-disc';
  disc.setAttribute('aria-hidden', 'true');
  disc.style.setProperty('--disc-x', `${point.x}px`);
  disc.style.setProperty('--disc-y', `${point.y}px`);
  disc.style.setProperty('--disc-r', `${radius}px`);
  disc.addEventListener('animationend', () => disc.remove(), { once: true });
  // Allow the full 640ms ripple at the slowest (0.5×) pace if animationend is delayed.
  window.setTimeout(() => disc.remove(), 1500);
  document.body.appendChild(disc);
}

export function capsuleMagneticPosition(rawPosition, maxIndex) {
  if (maxIndex <= 0) return 0;
  if (rawPosition < 0 || rawPosition > maxIndex) {
    const clamped = Math.max(0, Math.min(maxIndex, rawPosition));
    const overflow = rawPosition - clamped;
    return clamped + (overflow / (1 + Math.abs(overflow) * 2.8)) * 0.42;
  }
  const nearest = Math.max(0, Math.min(maxIndex, Math.round(rawPosition)));
  const delta = rawPosition - nearest;
  const magneticDelta = delta - (0.28 / (2 * Math.PI)) * Math.sin(2 * Math.PI * delta);
  return nearest + magneticDelta;
}

export function capsuleOverscroll(rawPosition, maxIndex) {
  if (maxIndex <= 0) return 0;
  const clamped = Math.max(0, Math.min(maxIndex, rawPosition));
  const overflow = rawPosition - clamped;
  return overflow === 0 ? 0 : overflow / (1 + Math.abs(overflow) * 2.8);
}

export function syncSlidingIndicator(container, indicator, activeSelector = '.is-active') {
  if (!container || !indicator) return;
  const active = container.querySelector(activeSelector);
  if (!active) {
    indicator.style.opacity = '0';
    return;
  }
  const containerRect = container.getBoundingClientRect();
  const itemRect = active.getBoundingClientRect();
  const offset = itemRect.top - containerRect.top + container.scrollTop;
  indicator.style.opacity = '1';
  indicator.style.height = `${itemRect.height}px`;
  indicator.style.setProperty('--ind-y', `${offset}px`);
}
