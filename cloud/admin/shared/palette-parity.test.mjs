// T-206 — APP E PANNELLO SONO LA STESSA APP: una sola palette.
// Il pannello legge i colori da `theme.mjs`; l'app li ha in `Theme.kt` (ARGB, perche' Compose non
// legge JSON). Due copie sono inevitabili, due palette no: questo test confronta le due copie e
// fallisce appena divergono. In piu' ricalcola l'AA sui valori VERI dell'app, cosi' il gate di
// contrasto funziona anche quando Gradle non puo' scaricare le dipendenze.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { THEMES, AA_MIN, UI_MIN, contrastRatio } from './theme.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const KOTLIN = join(HERE, '..', '..', '..', 'app', 'src', 'main', 'java', 'com', 'genoma', 'shiftrecorder', 'ui', 'theme', 'Theme.kt');
const SOURCE = readFileSync(KOTLIN, 'utf8');

// Costante Kotlin -> ruolo del tema. La tabella e' il contratto: una costante nuova senza ruolo
// (o un ruolo nuovo senza costante) fa fallire il test.
const MAP = {
  LightPrimary: ['light', 'primary'],
  LightOnPrimary: ['light', 'onPrimary'],
  LightPrimaryContainer: ['light', 'primarySoft'],
  LightOnPrimaryContainer: ['light', 'ink'],
  LightSecondary: ['light', 'code'],
  LightOnSecondary: ['light', 'surface'],
  LightTertiary: ['light', 'warn'],
  LightOnTertiary: ['light', 'onPrimary'],
  LightBackground: ['light', 'canvas'],
  LightOnBackground: ['light', 'ink'],
  LightSurface: ['light', 'surface'],
  LightOnSurface: ['light', 'ink'],
  LightSurfaceVariant: ['light', 'elevated'],
  LightOnSurfaceVariant: ['light', 'muted'],
  LightOutline: ['light', 'muted'],
  LightError: ['light', 'danger'],
  LightOnError: ['light', 'onPrimary'],
  DarkPrimary: ['dark', 'primary'],
  DarkOnPrimary: ['dark', 'onPrimary'],
  DarkPrimaryContainer: ['dark', 'primarySoft'],
  DarkOnPrimaryContainer: ['dark', 'ink'],
  DarkSecondary: ['dark', 'code'],
  DarkOnSecondary: ['dark', 'surface'],
  DarkTertiary: ['dark', 'warn'],
  DarkOnTertiary: ['dark', 'onPrimary'],
  DarkBackground: ['dark', 'canvas'],
  DarkOnBackground: ['dark', 'ink'],
  DarkSurface: ['dark', 'surface'],
  DarkOnSurface: ['dark', 'ink'],
  DarkSurfaceVariant: ['dark', 'elevated'],
  DarkOnSurfaceVariant: ['dark', 'muted'],
  DarkOutline: ['dark', 'muted'],
  DarkError: ['dark', 'danger'],
  DarkOnError: ['dark', 'onPrimary'],
};

function parsePalette() {
  const out = {};
  for (const m of SOURCE.matchAll(/const val (Light[A-Za-z]+|Dark[A-Za-z]+)\s*=\s*0x([0-9A-Fa-f]{8})/g)) {
    out[m[1]] = '#' + m[2].slice(2).toUpperCase();
  }
  return out;
}

const PALETTE = parsePalette();

test('Theme.kt dichiara esattamente le costanti del contratto (ne una in piu\' ne una in meno)', () => {
  assert.deepEqual(Object.keys(PALETTE).sort(), Object.keys(MAP).sort());
});

test('ogni colore dell\'app e\' identico al ruolo corrispondente del pannello', () => {
  for (const [constant, [theme, role]] of Object.entries(MAP)) {
    const expected = String(THEMES[theme][role]).toUpperCase();
    assert.ok(PALETTE[constant], `manca la costante ${constant}`);
    assert.equal(PALETTE[constant], expected,
      `${constant} = ${PALETTE[constant]} ma ${theme}.${role} = ${expected}: app e pannello sono la stessa app`);
  }
});

test('il contrasto del testo nell\'app supera AA (4.5) su entrambi i temi', () => {
  const pairs = [
    ['OnBackground', 'Background'],
    ['OnSurface', 'Surface'],
    ['OnSurfaceVariant', 'SurfaceVariant'],
    ['OnPrimary', 'Primary'],
    ['OnPrimaryContainer', 'PrimaryContainer'],
    ['OnSecondary', 'Secondary'],
    ['OnTertiary', 'Tertiary'],
    ['OnError', 'Error'],
  ];
  for (const theme of ['Light', 'Dark']) {
    for (const [fg, bg] of pairs) {
      const f = PALETTE[theme + fg];
      const b = PALETTE[theme + bg];
      const ratio = contrastRatio(f, b);
      assert.ok(ratio != null && ratio >= AA_MIN,
        `${theme} ${fg} (${f}) su ${bg} (${b}) = ${ratio == null ? 'n/d' : ratio.toFixed(2)} < ${AA_MIN}`);
    }
  }
});

test('la grafica dell\'app (primary, outline, error) resta visibile: 3:1', () => {
  const pairs = [
    ['Primary', 'Background'],
    ['Primary', 'Surface'],
    ['Outline', 'SurfaceVariant'],
    ['Error', 'Surface'],
  ];
  for (const theme of ['Light', 'Dark']) {
    for (const [fg, bg] of pairs) {
      const f = PALETTE[theme + fg];
      const b = PALETTE[theme + bg];
      const ratio = contrastRatio(f, b);
      assert.ok(ratio != null && ratio >= UI_MIN,
        `${theme} ${fg} (${f}) su ${bg} (${b}) = ${ratio == null ? 'n/d' : ratio.toFixed(2)} < ${UI_MIN}`);
    }
  }
});

test('il velo dei fogli modali e\' lo stesso rgba del pannello', () => {
  const m = SOURCE.match(/const val Scrim\s*=\s*0x([0-9A-Fa-f]{8})/);
  assert.ok(m, 'manca Scrim in Theme.kt');
  const scrim = String(THEMES.light.scrim).match(/^rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)$/);
  assert.ok(scrim, `theme.mjs scrim non e' un rgba leggibile: ${THEMES.light.scrim}`);
  const hex = (n) => Number(n).toString(16).padStart(2, '0').toUpperCase();
  const alpha = Math.round(Number(scrim[4] ?? 1) * 255);
  const expected = hex(alpha) + hex(scrim[1]) + hex(scrim[2]) + hex(scrim[3]);
  assert.equal(m[1].toUpperCase(), expected, 'Scrim diverge da theme.mjs');
});

test('la spunta bianca sopra ogni accento cartella resta leggibile (4.5)', () => {
  const list = SOURCE.match(/val FolderAccents = listOf\(([^)]+)\)/);
  assert.ok(list, 'manca FolderAccents in Theme.kt');
  const accents = list[1].split(',').map((s) => s.trim()).filter(Boolean);
  assert.ok(accents.length >= 5, 'servono almeno 5 accenti');
  for (const argb of accents) {
    const rgb = '#' + argb.replace(/^0x/i, '').slice(2);
    const ratio = contrastRatio(rgb, '#FFFFFF');
    assert.ok(ratio != null && ratio >= AA_MIN, `${rgb} con spunta bianca = ${ratio}`);
  }
});
