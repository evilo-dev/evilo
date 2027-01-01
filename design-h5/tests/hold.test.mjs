import assert from 'node:assert/strict';
import { test } from 'node:test';
import { bindHold } from '../scripts/hold.js';

function sample(t, { artwork = false, copyResult = true, coverless = false } = {}) {
  const target = Object.assign(new EventTarget(), {
    isConnected: true, closest: () => null, getClientRects: () => [1], setPointerCapture() {},
  });
  const caption = { textContent: 'Entire title, including the invisible ending', contains: () => !artwork };
  const tasks = new Set(), events = [], writes = [];
  for (const key of ['window', 'document']) {
    globalThis[key] = new EventTarget();
    t.after(() => { delete globalThis[key]; });
  }
  bindHold(target, { caption, actions: coverless ? null : () => events.push('actions'),
    copy: async text => { writes.push(text); return copyResult; }, feedback: (text, state) => events.push(text ? state : 'dismiss'),
    schedule: (fn, ms) => { const task = { fn, ms }; tasks.add(task); return task; }, cancel: task => tasks.delete(task) });
  function send(type, overrides = {}) {
    target.dispatchEvent(Object.assign(new Event(type, { cancelable: true }), {
      pointerId: 7, isPrimary: true, button: 0, clientX: 30, clientY: 10, detail: 1, ...overrides,
    }));
  }
  async function step(delay) {
    const [task] = tasks;
    assert.equal(task.ms, delay);
    tasks.delete(task);
    await task.fn();
  }
  return { send, step, tasks, caption, events, writes };
}

test('only a continued title hold copies the full text once and suppresses the subsequent click', async t => {
  const { send, step, events, writes, caption, tasks } = sample(t);
  send('pointerdown'); await step(500); await step(1000); await step(1000);
  assert.deepEqual(events, [3, 2, 1]); assert.deepEqual(writes, []);
  await step(1000); send('pointerup'); send('click');
  assert.deepEqual(writes, [caption.textContent]); assert.equal(tasks.size, 0);
  assert.deepEqual(events, [3, 2, 1, 0, true, 'dismiss']);
});

test('release, scrolling, movement, lost capture, blur and replaced titles cancel before writing', async t => {
  const { send, step, tasks, caption, writes } = sample(t);
  for (const cancel of [() => send('pointerup'), () => send('pointermove', { clientX: 100 }), () => send('lostpointercapture'),
    () => document.dispatchEvent(new Event('scroll')), () => window.dispatchEvent(new Event('blur')), () => send('pointercancel')]) {
    send('pointerdown'); await step(500); cancel(); assert.equal(tasks.size, 0);
  }
  send('pointerdown'); await step(500); caption.textContent = 'Changed'; await step(1000);
  assert.equal(tasks.size, 0); assert.deepEqual(writes, []);
});

test('a cover hold opens just one action sheet, never the copy timer', async t => {
  const { send, step, tasks, events, writes } = sample(t, { artwork: true });
  send('pointerdown'); await step(500); send('pointerup'); send('click');
  assert.deepEqual(events, ['actions']); assert.equal(tasks.size, 0); assert.deepEqual(writes, []);
});

test('a short tap is forwarded once while cancelling a press suppresses its synthetic click', t => {
  const { send, tasks, events } = sample(t, { artwork: true });
  send('pointerdown'); send('pointercancel'); send('click');
  assert.deepEqual(events, []);
  send('pointerdown'); send('pointerup'); send('click');
  assert.deepEqual(events, ['actions']); assert.equal(tasks.size, 0);
});

test('a rejected clipboard write does not report success on a text-only item', async t => {
  const { send, step, events } = sample(t, { coverless: true, copyResult: false });
  send('pointerdown'); await step(500);
  for (let i = 0; i < 3; i++) await step(1000);
  assert.deepEqual(events, [3, 2, 1, 0, false]);
});
