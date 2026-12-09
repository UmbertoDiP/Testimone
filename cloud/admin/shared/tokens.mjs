
// Token di design unici per C:\Users\umber\Documents\MyProjects\08-mobile-apps\Testimone\cloud\admin\styles.css: sorgente deterministica per CSS e contrasto.

export const SPACE = Object.freeze({ 1: 4, 2: 8, 3: 12, 4: 16, 5: 24, 6: 32 });
export const RADIUS = Object.freeze({ sm: 6, md: 10, lg: 14, pill: 999 });
export const PLAYER_HEIGHT = Object.freeze({ mobile: 64, tablet: 72, desktop: 88 });

export const TOKEN_NAMES = Object.freeze([
  '--bg',
  '--surface',
  '--surface-2',
  '--text',
  '--text-muted',
  '--border',
  '--accent',
  '--accent-soft',
  '--accent-ring',
  '--danger',
  '--warn',
  '--ok',
  '--radius-sm',
  '--radius-md',
  '--radius-lg',
  '--radius-pill',
  '--space-1',
  '--space-2',
  '--space-3',
  '--space-4',
  '--space-5',
  '--space-6',
  '--player-h',
  '--content-max',
]);

const PALETTES = Object.freeze({
  light: Object.freeze({
    '--bg': '#f8fafc',
    '--surface': '#ffffff',
    '--surface-2': '#f1f5f9',
    '--text': '#0f172a',
    '--text-muted': '#334155',
    '--border': '#64748b',
    '--accent': '#1d4ed8',
    '--accent-soft': '#e0e7ff',
    '--accent-ring': '#1e40af',
    '--danger': '#b91c1c',
    '--warn': '#92400e',
    '--ok': '#166534',
  }),
  dark: Object.freeze({
    '--bg': '#090d16',
    '--surface': '#111827',
    '--surface-2': '#1e293b',
    '--text': '#f8fafc',
    '--text-muted': '#cbd5e1',
    '--border': '#8a9cb5',
    '--accent': '#93c5fd',
    '--accent-soft': '#172554',
    '--accent-ring': '#bfdbfe',
    '--danger': '#fca5a5',
    '--warn': '#fcd34d',
    '--ok': '#4ade80',
  }),
});

function normalizeTheme(theme) {
  return theme === 'dark' ? 'dark' : 'light';
}

export function tokensFor(theme = 'light') {
  const t = normalizeTheme(theme);
  return {
    ...PALETTES[t],
    '--radius-sm': `${RADIUS.sm}px`,
    '--radius-md': `${RADIUS.md}px`,
    '--radius-lg': `${RADIUS.lg}px`,
    '--radius-pill': `${RADIUS.pill}px`,
    '--space-1': `${SPACE[1]}px`,
    '--space-2': `${SPACE[2]}px`,
    '--space-3': `${SPACE[3]}px`,
    '--space-4': `${SPACE[4]}px`,
    '--space-5': `${SPACE[5]}px`,
    '--space-6': `${SPACE[6]}px`,
    '--player-h': `${PLAYER_HEIGHT.mobile}px`,
    '--content-max': '1200px',
  };
}

// Media query integrate cosi' l'altezza barra player si adatta ai 3 breakpoint senza CSS duplicato.
export function tokensCss(theme = 'light') {
  const t = normalizeTheme(theme);
  const map = tokensFor(t);
  const lines = TOKEN_NAMES.map((name) => `  ${name}: ${map[name]};`).join('\n');
  return [
    `:root[data-theme="${t}"] {`,
    lines,
    '}',
    '@media (min-width: 768px) {',
    `  :root[data-theme="${t}"] {`,
    `    --player-h: ${PLAYER_HEIGHT.tablet}px;`,
    '  }',
    '}',
    '@media (min-width: 1024px) {',
    `  :root[data-theme="${t}"] {`,
    `    --player-h: ${PLAYER_HEIGHT.desktop}px;`,
    '  }',
    '}',
  ].join('\n');
}

function parseHexRgb(hex) {
  if (typeof hex !== 'string') return null;
  const clean = hex.trim().replace(/^#/, '');
  if (!/^[0-9a-fA-F]+$/.test(clean)) return null;
  if (clean.length === 3 || clean.length === 4) {
    return [
      parseInt(clean[0] + clean[0], 16),
      parseInt(clean[1] + clean[1], 16),
      parseInt(clean[2] + clean[2], 16),
    ];
  }
  if (clean.length === 6 || clean.length === 8) {
    return [
      parseInt(clean.slice(0, 2), 16),
      parseInt(clean.slice(2, 4), 16),
      parseInt(clean.slice(4, 6), 16),
    ];
  }
  return null;
}

function relativeLuminance([r, g, b]) {
  const linear = (c) => {
    const s = c / 255;
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b);
}

export function contrastRatio(hexA, hexB) {
  const a = parseHexRgb(hexA);
  const b = parseHexRgb(hexB);
  if (!a || !b) return 0;
  const lumA = relativeLuminance(a);
  const lumB = relativeLuminance(b);
  const hi = Math.max(lumA, lumB);
  const lo = Math.min(lumA, lumB);
  return Number(((hi + 0.05) / (lo + 0.05)).toFixed(2));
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
