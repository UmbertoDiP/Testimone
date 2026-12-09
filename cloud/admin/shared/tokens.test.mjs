import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  SPACE,
  RADIUS,
  PLAYER_HEIGHT,
  TOKEN_NAMES,
  tokensCss,
  tokensFor,
  contrastRatio,
  assertNoHardcodedColors,
} from './tokens.mjs';

test('scale di spazio, raggi e altezze player rispettano il contratto', () => {
  assert.deepEqual(SPACE, { 1: 4, 2: 8, 3: 12, 4: 16, 5: 24, 6: 32 });
  assert.deepEqual(RADIUS, { sm: 6, md: 10, lg: 14, pill: 999 });
  assert.deepEqual(PLAYER_HEIGHT, { mobile: 64, tablet: 72, desktop: 88 });
});

test('tokensFor ripiega su light per temi sconosciuti o sporchi', () => {
  const light = tokensFor('light');
  assert.deepEqual(tokensFor('sepia'), light);
  assert.deepEqual(tokensFor(null), light);
  assert.deepEqual(tokensFor(undefined), light);
  assert.deepEqual(tokensFor(123), light);
});

test('tokensFor popola ogni nome in TOKEN_NAMES per entrambi i temi', () => {
  for (const theme of ['light', 'dark']) {
    const map = tokensFor(theme);
    for (const name of TOKEN_NAMES) {
      assert.equal(typeof map[name], 'string', `manca ${name} in ${theme}`);
      assert.ok(map[name].length > 0, `vuoto ${name} in ${theme}`);
    }
    assert.equal(map['--content-max'], '1200px');
  }
});

test('tokensCss genera selettore tema, breakpoint player e risultato idempotente', () => {
  const css = tokensCss('dark');
  assert.equal(css, tokensCss('dark'));
  assert.match(css, /:root\[data-theme="dark"\]/);
  assert.match(css, /--player-h:\s*64px;/);
  assert.match(css, /--player-h:\s*72px;/);
  assert.match(css, /--player-h:\s*88px;/);
  assert.match(css, /--content-max:\s*1200px;/);
});

test('contrastRatio gestisce estremi, simmetria e input invalidi senza eccezioni', () => {
  assert.equal(contrastRatio('#000000', '#ffffff'), 21);
  assert.equal(contrastRatio('#fff', '#000'), 21);
  assert.equal(contrastRatio('#336699', '#336699'), 1);
  assert.equal(contrastRatio('#0f172a', '#f8fafc'), contrastRatio('#f8fafc', '#0f172a'));
  assert.equal(contrastRatio('non-hex', '#ffffff'), 0);
  assert.equal(contrastRatio(null, undefined), 0);
});

test('tutte le coppie testo/sfondo (>=4.5) e grafica/sfondo (>=3) superano WCAG nei due temi', () => {
  const surfaces = ['--bg', '--surface', '--surface-2', '--accent-soft'];
  const textTokens = ['--text', '--text-muted'];
  const graphicTokens = ['--border', '--accent', '--accent-ring', '--danger', '--warn', '--ok'];

  for (const theme of ['light', 'dark']) {
    const p = tokensFor(theme);
    for (const bg of surfaces) {
      for (const fg of textTokens) {
        const r = contrastRatio(p[fg], p[bg]);
        assert.ok(r >= 4.5, `${theme} ${fg} (${p[fg]}) su ${bg} (${p[bg]}) = ${r}`);
      }
      for (const gfx of graphicTokens) {
        const r = contrastRatio(p[gfx], p[bg]);
        assert.ok(r >= 3.0, `${theme} ${gfx} (${p[gfx]}) su ${bg} (${p[bg]}) = ${r}`);
      }
    }
  }
});

test('assertNoHardcodedColors morde sui colori letterali e passa su sole var(--...)', () => {
  const badInline = assertNoHardcodedColors('color:#ff0000');
  assert.equal(badInline.ok, false);
  assert.deepEqual(badInline.offenders, ['#ff0000']);

  const badBlock = assertNoHardcodedColors('.box { color:#ff0000; background: rgba(1, 2, 3, 0.4); }');
  assert.equal(badBlock.ok, false);
  assert.equal(badBlock.offenders.length, 2);

  const clean = assertNoHardcodedColors('#playerhost { color: var(--text); background: var(--surface); border-color: var(--border); }');
  assert.deepEqual(clean, { ok: true, offenders: [] });

  assert.deepEqual(assertNoHardcodedColors(''), { ok: true, offenders: [] });
  assert.deepEqual(assertNoHardcodedColors(null), { ok: true, offenders: [] });
});
