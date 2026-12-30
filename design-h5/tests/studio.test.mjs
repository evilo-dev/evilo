import { test } from 'node:test';
import assert from 'node:assert/strict';
import { bindRange, motionMillis, motionOptions } from '../scripts/studio.js';

test('stored motion settings only restore valid speeds and channel-specific effects', () => {
  const initial = motionOptions();
  assert.equal(initial.speed, 100);
  assert.equal(initial.icon, 'bounce');
  assert.equal(initial.page, 'stack');
  assert.equal(motionOptions({ icon: 'pop' }).icon, 'pop');
  for (const page of ['short', 'offset', 'blur', 'flip', 'wipe']) {
    const configured = { speed: 90, page, text: 'decode', icon: 'rotate', panel: 'blurRise', layout: 'glide', theme: 'diamond' };
    assert.deepEqual(motionOptions(configured), configured);
  }
  for (const speed of [null, 0, 49, '100', 75.2, 201, Infinity]) {
    assert.deepEqual(motionOptions({ speed, text: 'pop', theme: 'stack', other: true }), initial);
  }
  const custom = { speed: 137, text: 'zoom', page: 'rise', layout: 'linear', icon: 'slide', panel: 'none', theme: 'wipe' };
  assert.deepEqual(motionOptions(JSON.parse(JSON.stringify(custom))), custom);
});

test('speed is an inverse duration multiplier and reduced motion wins', () => {
  assert.equal(motionMillis(320, 50), 640);
  assert.equal(motionMillis(320, 200), 160);
  assert.equal(motionMillis(320, 137), 234);
  assert.equal(motionMillis(320, 50, true), 0);
});

test('live scrubber updates track, output and accessible value on every input without a commit handler', () => {
  const input = new EventTarget();
  input.min = '1'; input.max = '48'; input.valueAsNumber = 18;
  input.setAttribute = (key, value) => { input[key] = value; };
  input.style = { setProperty(key, value) { this[key] = value; } };
  const output = {};
  bindRange(input, output, n => `${n} / 48`);
  assert.equal(output.value, '18 / 48');
  for (let n = 1; n <= 48; n++) {
    input.valueAsNumber = n;
    input.dispatchEvent(new Event('input'));
    assert.equal(output.value, `${n} / 48`);
    assert.equal(input['aria-valuetext'], output.value);
    assert.equal(input.style['--ev-progress'], (n - 1) / 47);
  }
});
