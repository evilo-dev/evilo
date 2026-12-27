import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const css = readFileSync(new URL('../styles/components.css', import.meta.url), 'utf8');

test('app bar icon buttons keep 48px touch targets', () => {
  const match = css.match(/(?:^|\n)\.ev-appbar-icon-btn \{([^}]*)\}/);
  assert.ok(match, 'Missing .ev-appbar-icon-btn CSS block');
  const button = match[1];
  assert.match(button, /width:\s*48px/);
  assert.match(button, /height:\s*48px/);
});
