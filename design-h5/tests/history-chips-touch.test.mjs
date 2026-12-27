import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const css = readFileSync(new URL('../styles/components.css', import.meta.url), 'utf8');

function block(pattern) {
  const match = css.match(pattern);
  assert.ok(match, `Missing CSS block ${pattern}`);
  return match[1];
}

test('history chips and search clear keep 48px touch targets with a 32px visual pill', () => {
  const chip = block(/(?:^|\n)\.ev-history-chip \{([^}]*)\}/);
  assert.match(chip, /height:\s*48px/);
  assert.match(chip, /position:\s*relative/);
  assert.doesNotMatch(chip, /background:\s*var\(--chip-bg\)/);

  const pill = block(/(?:^|\n)\.ev-history-chip::before \{([^}]*)\}/);
  assert.match(pill, /top:\s*8px/);
  assert.match(pill, /bottom:\s*8px/);
  assert.match(pill, /background:\s*var\(--chip-bg\)/);

  const regions = block(/\.ev-history-chip-pick,\s*\.ev-history-chip-remove \{([^}]*)\}/);
  assert.match(regions, /height:\s*48px/);
  assert.match(regions, /position:\s*relative/);

  const clear = block(/(?:^|\n)\.ev-search-clear \{([^}]*)\}/);
  assert.match(clear, /width:\s*48px/);
  assert.match(clear, /height:\s*48px/);
  assert.match(clear, /background-clip:\s*content-box/);
});
