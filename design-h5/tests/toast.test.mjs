import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createToastController } from '../scripts/toast.js';

class Clock {
  time = 0;
  serial = 0;
  tasks = new Map();
  timeouts = [];
  frames = [];
  now = () => this.time;
  setTimer = (callback, delay) => {
    this.timeouts.push(callback);
    return this.schedule(callback, delay);
  };
  clearTimer = (id) => this.tasks.delete(id);
  requestFrame = (callback) => {
    this.frames.push(callback);
    return this.schedule(() => callback(this.time), 16);
  };
  cancelFrame = (id) => this.tasks.delete(id);
  schedule(callback, delay) {
    const id = ++this.serial;
    this.tasks.set(id, { callback, at: this.time + delay });
    return id;
  }
  advance(duration) {
    const target = this.time + duration;
    while (true) {
      const next = [...this.tasks].filter(([, task]) => task.at <= target)
        .sort((a, b) => a[1].at - b[1].at)[0];
      if (!next) break;
      const [id, task] = next;
      this.tasks.delete(id);
      this.time = task.at;
      task.callback();
    }
    this.time = target;
  }
}

class Element extends EventTarget {
  style = {};
  textContent = '';
  hovered = false;
  focused = false;
  captures = [];
  children = new Set();
  classes = new Set();
  classList = {
    add: (name) => this.classes.add(name),
    remove: (name) => this.classes.delete(name),
    contains: (name) => this.classes.has(name),
  };
  matches(selector) { return selector === ':hover' ? this.hovered : this.focused; }
  contains(target) { return target === this || this.children.has(target); }
  setPointerCapture(id) { this.captures.push(id); }
  emit(type, { pointerId = 1, pointerType = 'mouse', relatedTarget = null } = {}) {
    if (type === 'pointerenter' && pointerType !== 'touch') this.hovered = true;
    if (type === 'pointerleave') this.hovered = false;
    if (type === 'focusin') this.focused = true;
    if (type === 'focusout') this.focused = this.contains(relatedTarget);
    const event = new Event(type);
    Object.defineProperties(event, {
      pointerId: { value: pointerId }, pointerType: { value: pointerType }, relatedTarget: { value: relatedTarget },
    });
    this.dispatchEvent(event);
  }
}

function fixture() {
  const clock = new Clock();
  const toast = new Element();
  const text = new Element();
  const bar = new Element();
  const close = new Element();
  toast.children.add(close);
  const controller = createToastController({ toast, text, bar, close,
    now: clock.now, setTimer: clock.setTimer, clearTimer: clock.clearTimer,
    requestFrame: clock.requestFrame, cancelFrame: clock.cancelFrame });
  return { clock, toast, text, bar, close, controller, open: () => toast.classList.contains('is-open') };
}

test('a hovered replacement ignores old timeouts, frames and dismissals', () => {
  const f = fixture();
  const old = f.controller.show('Previous notification');
  f.clock.advance(1000);
  const oldTimeout = f.clock.timeouts.at(-1);
  const oldFrame = f.clock.frames.at(-1);
  f.toast.emit('pointerenter');
  f.controller.show('Current notification');
  f.clock.advance(6000);
  oldTimeout();
  oldFrame(f.clock.time);
  f.controller.dismiss(old);
  assert.equal(f.open(), true);
  assert.equal(f.text.textContent, 'Current notification');
  assert.equal(f.bar.style.transform, 'scaleX(1)');
  assert.equal(f.clock.tasks.size, 0, 'Paused notifications must not keep a frame loop running.');
  f.toast.emit('pointerleave');
  f.clock.advance(4999);
  assert.equal(f.open(), true);
  f.clock.advance(1);
  assert.equal(f.open(), false);
  assert.equal(f.clock.tasks.size, 0);
});

test('hover exit resumes remaining time and rejects a canceled run of the same notification', () => {
  const f = fixture();
  f.controller.show('Halfway notification');
  f.clock.advance(2200);
  const canceledTimeout = f.clock.timeouts.at(-1);
  f.toast.emit('pointerenter');
  const progress = f.bar.style.transform;
  f.clock.advance(6000);
  assert.equal(f.open(), true);
  assert.equal(f.bar.style.transform, progress);
  assert.equal(progress, 'scaleX(0.56)');
  f.toast.emit('pointerleave');
  canceledTimeout();
  f.clock.advance(2799);
  assert.equal(f.open(), true);
  f.clock.advance(1);
  assert.equal(f.open(), false);
});

test('releasing an old pointer cannot release a newer touch hold', () => {
  const f = fixture();
  f.controller.show('Previous notification');
  f.toast.emit('pointerdown', { pointerId: 1, pointerType: 'touch' });
  f.controller.show('Held replacement');
  f.toast.emit('pointerdown', { pointerId: 2, pointerType: 'touch' });
  f.toast.emit('pointerup', { pointerId: 1, pointerType: 'touch' });
  f.clock.advance(6000);
  assert.equal(f.open(), true);
  assert.deepEqual(f.toast.captures, [1, 2]);
  f.toast.emit('pointerup', { pointerId: 2, pointerType: 'touch' });
  f.clock.advance(5000);
  assert.equal(f.open(), false);
});

test('pointer cancellation and lost capture each resume the countdown once', () => {
  for (const release of ['pointercancel', 'lostpointercapture']) {
    const f = fixture();
    f.controller.show('Held notification');
    f.toast.emit('pointerdown', { pointerType: 'touch' });
    f.clock.advance(6000);
    assert.equal(f.open(), true);
    f.toast.emit(release, { pointerType: 'touch' });
    f.clock.advance(2500);
    f.toast.emit('pointerup', { pointerType: 'touch' });
    f.clock.advance(2500);
    assert.equal(f.open(), false, 'Duplicate release must not reset the timeout.');
  }
});

test('keyboard focus follows replacements and moving within the toast stays paused', () => {
  const f = fixture();
  f.controller.show('Previous notification');
  f.toast.emit('focusin');
  f.controller.show('Focused replacement');
  f.toast.emit('focusout', { relatedTarget: f.close });
  f.clock.advance(6000);
  assert.equal(f.open(), true);
  f.toast.emit('focusout');
  f.clock.advance(4999);
  assert.equal(f.open(), true);
  f.clock.advance(1);
  assert.equal(f.open(), false);
});

test('identical replacements get a fresh timeout and the close action cancels clocks', () => {
  const f = fixture();
  f.controller.show('Repeated notification');
  f.clock.advance(4000);
  const oldTimeout = f.clock.timeouts.at(-1);
  f.controller.show('Repeated notification');
  f.clock.advance(1500);
  oldTimeout();
  assert.equal(f.open(), true);
  f.clock.advance(3499);
  assert.equal(f.open(), true);
  f.clock.advance(1);
  assert.equal(f.open(), false);
  f.controller.show('Manually dismissed notification');
  f.close.emit('click');
  assert.equal(f.open(), false);
  assert.equal(f.clock.tasks.size, 0);
});
