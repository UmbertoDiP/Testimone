// T-206 — il modulo token non ha piu' una palette propria: e' la vista piatta di `theme.mjs`.
// Questi test difendono l'adapter (nomi, ripiego, generazione CSS), non i colori (quelli stanno in
// `theme-css.test.mjs`, che li confronta con il foglio di stile vero).

import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  SPACE,
  RADIUS,
  RADIUS_PILL,
  FONT_SIZE,
  TOKEN_NAMES,
  tokensCss,
  tokensFor,
  contrastRatio,
  assertNoHardcodedColors,
} from './tokens.mjs';
import { THEMES, CSS_VARS, themeVars } from './theme.mjs';

test('scale di spazio, raggi e corpo testo rispettano il contratto', () => {
  assert.deepEqual(SPACE, { 1: 4, 2: 8, 3: 12, 4: 16, 5: 24, 6: 32 });
  assert.deepEqual(RADIUS, { sm: 6, md: 10, lg: 14 });
  assert.equal(RADIUS_PILL, 999);
  assert.deepEqual(FONT_SIZE, { body: 13 });
});

test('tokensFor ripiega su light per temi sconosciuti o sporchi', () => {
  const light = tokensFor('light');
  assert.deepEqual(tokensFor('sepia'), light);
  assert.deepEqual(tokensFor(null), light);
  assert.deepEqual(tokensFor(undefined), light);
  assert.deepEqual(tokensFor(123), light);
});

test('tokensFor e la mappa del tema sono la stessa cosa (una sola verita)', () => {
  for (const theme of ['light', 'dark']) {
    assert.deepEqual(tokensFor(theme), themeVars(theme));
  }
});

test('i colori dei token vengono dai RUOLI del tema, non da una seconda palette', () => {
  for (const theme of ['light', 'dark']) {
    const map = tokensFor(theme);
    for (const [role, cssVar] of Object.entries(CSS_VARS)) {
      assert.equal(map[cssVar], THEMES[theme][role], `${theme} ${cssVar} <- ${role}`);
    }
  }
});

test('TOKEN_NAMES e\' derivato: copre ogni variabile emessa, senza duplicati', () => {
  const map = tokensFor('light');
  assert.deepEqual([...TOKEN_NAMES].sort(), Object.keys(map).sort());
  assert.equal(new Set(TOKEN_NAMES).size, TOKEN_NAMES.length);
  for (const name of TOKEN_NAMES) {
    assert.match(name, /^--[a-z0-9-]+$/, `${name} non e' una variabile CSS`);
    assert.ok(String(map[name]).length > 0, `${name} vuoto`);
  }
});

test('tokensCss genera un blocco per tema, idempotente e completo', () => {
  for (const theme of ['light', 'dark']) {
    const css = tokensCss(theme);
    assert.equal(css, tokensCss(theme));
    assert.match(css, new RegExp(`^:root\\[data-theme="${theme}"\\] \\{`));
    assert.equal((css.match(/\{/g) || []).length, 1, 'un solo blocco, niente media query inventate');
    for (const name of TOKEN_NAMES) {
      assert.ok(css.includes(`  ${name}: ${tokensFor(theme)[name]};`), `${theme}: manca ${name}`);
    }
  }
});

test('contrastRatio: estremi, simmetria, forme corte e input invalidi', () => {
  assert.equal(contrastRatio('#000000', '#ffffff'), 21);
  assert.equal(contrastRatio('#fff', '#000'), 21);
  assert.equal(contrastRatio('#336699', '#336699'), 1);
  assert.equal(contrastRatio('#0f172a', '#f8fafc'), contrastRatio('#f8fafc', '#0f172a'));
  assert.equal(contrastRatio('#000000ff', '#ffffff'), 21);
  assert.equal(contrastRatio('non-hex', '#ffffff'), null);
  assert.equal(contrastRatio(null, undefined), null);
  assert.equal(contrastRatio('rgb(0,0,0)', '#fff'), null);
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
