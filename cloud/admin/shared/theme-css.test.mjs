// T-206 — UNA SOLA VERITA' PER I TOKEN.
// Questo test legge `styles.css` e lo confronta con la mappa del tema. Nasce da un difetto vero:
// la palette era scritta a mano in tre posti (pannello, app, contratto) e due valori divergevano
// senza che nessuno se ne accorgesse. Da qui in avanti una modifica a un colore che non passa dal
// tema fa fallire la suite.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import {
  THEMES,
  CSS_VARS,
  CONTRAST_PAIRS,
  CONTRAST_UI_PAIRS,
  AA_MIN,
  UI_MIN,
  themeVars,
  contrastRatio,
} from './theme.mjs';
import { tokensFor, assertNoHardcodedColors } from './tokens.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const CSS_PATH = join(HERE, '..', 'styles.css');
const CSS = readFileSync(CSS_PATH, 'utf8');

const isColor = (value) => /^#[0-9a-fA-F]{3,8}$/.test(value) || /^(?:rgb|rgba|hsl|hsla)\(/.test(value);

// Estrae le dichiarazioni `--var:valore;` del blocco che inizia al selettore dato.
function readBlock(css, selector) {
  const at = css.indexOf(selector);
  assert.ok(at >= 0, `selettore assente nel foglio: ${selector}`);
  const open = css.indexOf('{', at);
  const close = css.indexOf('}', open);
  const out = {};
  for (const m of css.slice(open + 1, close).matchAll(/(--[a-z0-9-]+)\s*:\s*([^;]+);/gi)) {
    out[m[1]] = m[2].trim();
  }
  return out;
}

const BASE = readBlock(CSS, ':root{');
const DARK = readBlock(CSS, ':root[data-theme="dark"]{');
const AUTO = readBlock(CSS, '@media (prefers-color-scheme: dark)');

test('il tema chiaro del foglio e la mappa del tema non divergono su NESSUN token', () => {
  const expected = themeVars('light');
  for (const [name, value] of Object.entries(expected)) {
    assert.ok(name in BASE, `manca ${name} in :root (atteso ${value})`);
    assert.equal(BASE[name].toLowerCase(), String(value).toLowerCase(), `:root ${name}`);
  }
  const extra = Object.keys(BASE).filter((k) => !(k in expected));
  assert.deepEqual(extra, [], 'variabili nel foglio che nessun ruolo del tema dichiara');
});

test('il tema scuro del foglio e la mappa del tema non divergono; i token invarianti restano uguali', () => {
  const expected = themeVars('dark');
  for (const [name, value] of Object.entries(expected)) {
    if (name in DARK) {
      assert.equal(DARK[name].toLowerCase(), String(value).toLowerCase(), `scuro ${name}`);
    } else {
      assert.ok(name in BASE, `token assente sia in :root sia in scuro: ${name}`);
      assert.equal(BASE[name].toLowerCase(), String(value).toLowerCase(),
        `${name} non e' dichiarato in scuro ma in chiaro vale ${BASE[name]} invece di ${value}`);
    }
  }
  const extra = Object.keys(DARK).filter((k) => !(k in expected));
  assert.deepEqual(extra, [], 'variabili nel blocco scuro che nessun ruolo del tema dichiara');
});

test('l\'auto-tema scuro del sistema e\' UNA COPIA del tema scuro, non una terza palette', () => {
  const dark = tokensFor('dark');
  for (const [name, value] of Object.entries(AUTO)) {
    assert.ok(name in dark, `il blocco automatico dichiara ${name}, che il tema non conosce`);
    assert.equal(value.toLowerCase(), String(dark[name]).toLowerCase(), `auto-scuro ${name}`);
  }
  for (const name of Object.keys(dark).filter((k) => isColor(String(dark[k])))) {
    if (String(dark[name]) === String(tokensFor('light')[name])) continue; // invariante: eredita da :root
    assert.ok(name in AUTO, `il blocco automatico non riporta ${name}: al buio quel token resterebbe chiaro`);
  }
});

test('ogni coppia testo/sfondo del contratto supera AA (4.5) in entrambi i temi', () => {
  for (const theme of ['light', 'dark']) {
    const t = THEMES[theme];
    for (const [fg, bg] of CONTRAST_PAIRS) {
      const ratio = contrastRatio(t[fg], t[bg]);
      assert.ok(ratio != null, `${theme}: ${fg}/${bg} non sono colori validi`);
      assert.ok(ratio >= AA_MIN,
        `${theme}: ${fg} (#${t[fg]}) su ${bg} (#${t[bg]}) = ${ratio.toFixed(2)} < ${AA_MIN}`);
    }
  }
});

test('ogni coppia grafica del contratto supera 3:1 in entrambi i temi', () => {
  for (const theme of ['light', 'dark']) {
    const t = THEMES[theme];
    for (const [fg, bg] of CONTRAST_UI_PAIRS) {
      const ratio = contrastRatio(t[fg], t[bg]);
      assert.ok(ratio != null, `${theme}: ${fg}/${bg} non sono colori validi`);
      assert.ok(ratio >= UI_MIN,
        `${theme}: ${fg} (#${t[fg]}) su ${bg} (#${t[bg]}) = ${ratio.toFixed(2)} < ${UI_MIN}`);
    }
  }
});

test('ogni ruolo ha una variabile CSS e ogni variabile un ruolo (niente orfani)', () => {
  for (const theme of ['light', 'dark']) {
    for (const [role, cssVar] of Object.entries(CSS_VARS)) {
      assert.ok(THEMES[theme][role], `${theme}: ruolo ${role} senza valore`);
      assert.ok(cssVar.startsWith('--'), `${role} mappato su ${cssVar}, non su una variabile`);
    }
  }
  const seen = new Set(Object.values(CSS_VARS));
  assert.equal(seen.size, Object.keys(CSS_VARS).length, 'due ruoli puntano alla stessa variabile');
});

test('fuori dai blocchi dei token il foglio non sceglie colori a mano (tranne la stampa)', () => {
  const stripBlock = (css, selector) => {
    const at = css.indexOf(selector);
    if (at < 0) return css;
    const open = css.indexOf('{', at);
    const close = css.indexOf('}', open);
    return css.slice(0, open + 1) + css.slice(close);
  };
  let rest = stripBlock(CSS, ':root{');
  rest = stripBlock(rest, ':root[data-theme="dark"]{');
  rest = stripBlock(rest, '@media (prefers-color-scheme: dark)');
  // La stampa vuole inchiostro nero su carta bianca per definizione: non e' un tema.
  const printAt = rest.indexOf('@media print');
  if (printAt >= 0) {
    const open = rest.indexOf('{', printAt);
    let depth = 0;
    let close = open;
    for (; close < rest.length; close += 1) {
      if (rest[close] === '{') depth += 1;
      if (rest[close] === '}') { depth -= 1; if (depth === 0) break; }
    }
    rest = rest.slice(0, printAt) + rest.slice(close + 1);
  }
  const verdict = assertNoHardcodedColors(rest);
  assert.equal(verdict.ok, true, `colori fuori dai token: ${verdict.offenders.join(', ')}`);
});
