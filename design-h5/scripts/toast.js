/* Identity-scoped countdown for the shared floating notification reference. */
export function createToastController({
  toast, text, bar, close,
  now = () => performance.now(),
  setTimer = setTimeout,
  clearTimer = clearTimeout,
  requestFrame = requestAnimationFrame,
  cancelFrame = cancelAnimationFrame,
}) {
  const duration = 5000;
  let serial = 0;
  let current = null;
  let timer = 0;
  let frame = 0;
  let clockGeneration = 0;
  let hovered = false;
  let focused = false;
  const pressedPointers = new Set();

  const cancelClocks = () => {
    clearTimer(timer);
    cancelFrame(frame);
    timer = frame = 0;
    clockGeneration++;
  };
  const remainingAt = (entry, time) => entry.paused
    ? entry.remaining
    : Math.max(0, entry.remaining - (time - entry.startedAt));
  const paint = (entry, time = now()) => {
    bar.style.transform = `scaleX(${remainingAt(entry, time) / duration})`;
  };
  const dismiss = (id = current?.id) => {
    if (!current || current.id !== id) return;
    cancelClocks();
    current = null;
    toast.classList.remove('is-open');
  };
  const startClocks = (entry) => {
    const generation = clockGeneration;
    const ownsClock = () => current === entry && !entry.paused && generation === clockGeneration;
    const tick = (time) => {
      if (!ownsClock()) return;
      paint(entry, time);
      frame = requestFrame(tick);
    };
    frame = requestFrame(tick);
    timer = setTimer(() => {
      if (ownsClock()) dismiss(entry.id);
    }, entry.remaining);
  };
  const updatePause = () => {
    const entry = current;
    if (!entry) return;
    const paused = hovered || focused || pressedPointers.size > 0;
    if (entry.paused === paused) return;
    entry.remaining = remainingAt(entry, now());
    entry.paused = paused;
    entry.startedAt = now();
    cancelClocks();
    paint(entry);
    if (!paused) {
      if (entry.remaining === 0) dismiss(entry.id);
      else startClocks(entry);
    }
  };
  const show = (message) => {
    cancelClocks();
    hovered = toast.matches(':hover');
    focused = toast.matches(':focus-within');
    const entry = {
      id: ++serial, remaining: duration, startedAt: now(),
      paused: hovered || focused || pressedPointers.size > 0,
    };
    current = entry;
    text.textContent = message;
    toast.classList.add('is-open');
    paint(entry);
    if (!entry.paused) startClocks(entry);
    return entry.id;
  };

  toast.addEventListener('pointerenter', (event) => {
    if (event.pointerType === 'touch') return;
    hovered = true;
    updatePause();
  });
  toast.addEventListener('pointerleave', () => { hovered = false; updatePause(); });
  toast.addEventListener('pointerdown', (event) => {
    pressedPointers.add(event.pointerId);
    // Capture on the original target so an action button retains its click target.
    event.target.setPointerCapture(event.pointerId);
    updatePause();
  });
  const release = (event) => { pressedPointers.delete(event.pointerId); updatePause(); };
  toast.addEventListener('pointerup', release);
  toast.addEventListener('pointercancel', release);
  toast.addEventListener('lostpointercapture', release);
  toast.addEventListener('focusin', () => { focused = true; updatePause(); });
  toast.addEventListener('focusout', (event) => {
    focused = event.relatedTarget != null && toast.contains(event.relatedTarget);
    updatePause();
  });
  close.addEventListener('click', () => dismiss());
  return { show, dismiss };
}
