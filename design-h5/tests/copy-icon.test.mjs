import assert from 'node:assert/strict';
import test from 'node:test';
import { EVILO_ICONS } from '../scripts/icons.js';

test('the shared icon registry exposes one Copy glyph matching EviloIcons', () => {
  const copies = EVILO_ICONS.filter((icon) => icon.name === 'Copy');
  assert.equal(copies.length, 1);
  assert.equal(
    copies[0].path,
    'M9,9h10a1,1 0 0 1,1,1v10a1,1 0 0 1,-1,1H9a1,1 0 0 1,-1,-1V10a1,1 0 0 1,1,-1z M5,15H4a1,1 0 0 1,-1,-1V4a1,1 0 0 1,1,-1h10a1,1 0 0 1,1,1v1',
  );
});
