import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const tokens = readFileSync(new URL('../styles/tokens.css', import.meta.url), 'utf8');
const components = readFileSync(new URL('../styles/components.css', import.meta.url), 'utf8');

test('compact action height token and button class stay in sync with EviloLayout', () => {
  assert.match(tokens, /--ev-compact-action-h:\s*40px;/);
  const compact = components.match(/(?:^|\n)\.ev-btn-compact \{([^}]*)\}/);
  assert.ok(compact, 'Missing .ev-btn-compact CSS block');
  assert.match(compact[1], /min-height:\s*var\(--ev-compact-action-h\)/);
  assert.match(compact[1], /padding:\s*0 12px;/);
  assert.match(compact[1], /gap:\s*6px;/);
  assert.match(compact[1], /border-radius:\s*var\(--ev-r-sm\)/);
});
