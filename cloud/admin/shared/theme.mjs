// MAPPA DEL TEMA (regola 48: l'UNICO punto che cambia). Palette copiata dalla dashboard Genoma
// (LavoraUnBot) e adottata da Testimone: il tema scuro resta DERIVATO dagli stessi ruoli. Il renderer
// non conosce colori: legge i nomi dei ruoli qui e li emette come variabili CSS.
//
// Precedenza del tema (DICHIARATA, testata): `?theme=dark|light` > scelta salvata > sistema > chiaro.
// ADATTAMENTO Testimone: la chiave di storage e' `testimone-theme` (nessuna collisione con la dashboard
// Genoma sullo stesso browser).

export const THEME_KEY = 'testimone-theme';
export const THEME_ATTR = 'data-theme';
export const THEME_QUERY = 'theme';
export const DEFAULT_THEME = 'light';

// Ruoli -> valori. `onPrimary` e' il testo SOPRA il primary (non e' "ink": quello e' il testo normale).
// `dangerText` esiste per l'AA sui fondi tinteggiati: il rosso pieno su un fondo rosso chiaro non
// arriva a 4.5, quindi il TESTO usa una tonalita' piu' scura. Il bordo/il pallino restano `danger`.
export const THEMES = {
  light: {
    canvas: '#F4F6FF', surface: '#FFFFFF', elevated: '#EEF2FF',
    ink: '#0B1B45', muted: '#55647F', border: '#E3E8F7',
    primary: '#0A69D0', accent: '#00C4F0', onPrimary: '#FFFFFF',
    ok: '#15803D', warn: '#B45309', danger: '#DC2626', dangerText: '#B91C1C',
    dangerSoft: '#FDECEC', dangerSoftLine: '#F3C6C6',
    warnSoft: '#FFF6E5', warnSoftLine: '#EBD3A0',
    primarySoft: '#EAF1FE', code: '#33415C',
  },
  dark: {
    canvas: '#0B1220', surface: '#121B33', elevated: '#1A2545',
    ink: '#E8EEFF', muted: '#A9B6D3', border: '#253154',
    primary: '#6FB0FF', accent: '#35D6F5', onPrimary: '#0B1220',
    ok: '#4ADE80', warn: '#FBBF24', danger: '#F87171', dangerText: '#F87171',
    dangerSoft: '#2A161B', dangerSoftLine: '#5A2A2E',
    warnSoft: '#2A2113', warnSoftLine: '#5B4620',
    primarySoft: '#12233D', code: '#B9C7E2',
  },
};

// Raggi (px): piccoli e coerenti in entrambi i temi.
export const RADII = { sm: 6, md: 10, lg: 14 };

// Ruolo -> variabile CSS. I nomi delle variabili sono quelli gia' usati dai fogli di stile:
// cambiarli qui senza allinearli ai CSS romperebbe la pagina (il test lo impedisce).
export const CSS_VARS = {
  canvas: '--bg', surface: '--panel', elevated: '--panel2',
  ink: '--fg', muted: '--muted', border: '--line',
  primary: '--accent', accent: '--accent2', onPrimary: '--ink',
  ok: '--ok', warn: '--warn', danger: '--na', dangerText: '--na-text',
  dangerSoft: '--nabg', dangerSoftLine: '--naline',
  warnSoft: '--alertbg', warnSoftLine: '--alertline',
  primarySoft: '--cam', code: '--code',
};

// Coppie che DEVONO passare l'AA (4.5:1) nel tema. Se si cambia un colore e una coppia scende
// sotto soglia, il test fallisce: il contrasto non si giudica a occhio.
export const CONTRAST_PAIRS = [
  ['ink', 'surface'], ['ink', 'canvas'], ['ink', 'elevated'],
  ['muted', 'surface'], ['muted', 'canvas'], ['muted', 'elevated'],
  ['primary', 'surface'], ['onPrimary', 'primary'],
  ['ok', 'surface'], ['warn', 'surface'], ['danger', 'surface'],
  ['warn', 'warnSoft'], ['dangerText', 'dangerSoft'], ['primary', 'primarySoft'],
  ['code', 'elevated'],
];

// Mapping dichiarativo dei colori (test/strumenti). NESSUN calcolo di tema qui.
export function themeVars(theme = DEFAULT_THEME) {
  const t = THEMES[theme] || THEMES[DEFAULT_THEME];
  const out = {};
  for (const [role, cssVar] of Object.entries(CSS_VARS)) out[cssVar] = t[role];
  out['--r-sm'] = RADII.sm + 'px';
  out['--r-md'] = RADII.md + 'px';
  out['--r-lg'] = RADII.lg + 'px';
  return out;
}

// Blocco `--var:valore;` del tema (lo usa il pannello locale per non duplicare i token).
export function themeCssBlock(theme = DEFAULT_THEME) {
  return Object.entries(themeVars(theme)).map(([k, v]) => k + ':' + v).join(';');
}

export function isTheme(value) {
  return value === 'light' || value === 'dark';
}

// Precedenza DICHIARATA: query > scelta salvata > sistema > default.
export function pickTheme({ query = null, stored = null, prefersDark = null } = {}) {
  if (isTheme(query)) return query;
  if (isTheme(stored)) return stored;
  if (prefersDark === true) return 'dark';
  if (prefersDark === false) return 'light';
  return DEFAULT_THEME;
}

// Contrasto WCAG (formula ufficiale). Esposto per i test e per i gate di pubblicazione.
export function contrastRatio(hexA, hexB) {
  const lum = (hex) => {
    const m = String(hex || '').replace('#', '').match(/^([0-9a-f]{6})$/i);
    if (!m) return null;
    const parts = [0, 2, 4].map((i) => parseInt(m[1].slice(i, i + 2), 16) / 255)
      .map((v) => (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4)));
    return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2];
  };
  const a = lum(hexA);
  const b = lum(hexB);
  if (a == null || b == null) return null;
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
}

export const AA_MIN = 4.5;
