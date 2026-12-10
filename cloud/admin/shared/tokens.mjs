// TOKEN DI DESIGN (T-206): qui non c'e' nessun colore. Questa e' la vista "piatta" della mappa del
// tema (`theme.mjs`), pensata per generare CSS e per i gate di contrasto. Prima di questo modulo
// esistevano due palette che si contraddicevano (`tokens.mjs` con nomi nuovi mai cablati e
// `theme.mjs` con i nomi veri): ora la palette vive SOLO in `theme.mjs` e questo file la re-espone.
//
// Perche' tiene il nome `tokens`: chi importa `tokensFor`/`tokensCss`/`contrastRatio` continua a
// funzionare, ma il valore viene da un unico posto.

import { themeVars, RADII, SPACE, SHADOW, FONT_SIZE, contrastRatio, AA_MIN, UI_MIN } from './theme.mjs';

export { contrastRatio, AA_MIN, UI_MIN, RADII as RADIUS, SPACE, SHADOW, FONT_SIZE };

// Token che non sono colori ma fanno parte del contratto visivo (raggio a pillola).
export const RADIUS_PILL = 999;

// Elenco DERIVATO: se `themeVars` aggiunge un token, questo elenco lo vede senza modifiche.
export const TOKEN_NAMES = Object.freeze(Object.keys(themeVars('light')));

// Tema -> { '--var': 'valore' }. Gli input sconosciuti ricadono su `light` (in `themeVars`).
export function tokensFor(theme = 'light') {
  return themeVars(theme);
}

// Blocco CSS pronto da scrivere in `:root[data-theme="..."]`. Insostituibile con il foglio vero?
// Il test `theme-css.test.mjs` confronta questo output con `styles.css`: se divergono, fallisce.
export function tokensCss(theme = 'light') {
  const map = tokensFor(theme);
  const lines = TOKEN_NAMES.map((name) => `  ${name}: ${map[name]};`).join('\n');
  return `:root[data-theme="${theme}"] {\n${lines}\n}`;
}

// Ispeziona solo i valori delle dichiarazioni CSS per evitare falsi positivi sui selettori ID.
export function assertNoHardcodedColors(css) {
  if (typeof css !== 'string' || !css.trim()) {
    return { ok: true, offenders: [] };
  }
  const clean = css.replace(/\/\*[\s\S]*?\*\//g, '');
  const offenders = [];
  const declRe = /(?:^|[;{\n])\s*[a-zA-Z-]+\s*:\s*([^;{}]+)/g;
  let match;
  while ((match = declRe.exec(clean)) !== null) {
    const val = match[1];
    const hexes = val.match(/#[0-9a-fA-F]{3,8}\b/g);
    if (hexes) offenders.push(...hexes);
    const fns = val.match(/\b(?:rgb|rgba|hsl|hsla|oklch|oklab|lab|lch)\s*\([^)]*\)/gi);
    if (fns) offenders.push(...fns);
  }
  return { ok: offenders.length === 0, offenders };
}
