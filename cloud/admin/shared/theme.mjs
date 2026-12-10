// MAPPA DEL TEMA (regola 48: l'UNICO punto che cambia). Palette nata dalla dashboard Genoma
// (LavoraUnBot) e adottata da Testimone: il tema scuro resta DERIVATO dagli stessi ruoli. Il renderer
// non conosce colori: legge i nomi dei ruoli qui e li emette come variabili CSS.
//
// Precedenza del tema (DICHIARATA, testata): `?theme=dark|light` > scelta salvata > sistema > chiaro.
// ADATTAMENTO Testimone: la chiave di storage e' `testimone-theme` (nessuna collisione con la dashboard
// Genoma sullo stesso browser).
//
// REGOLA UNA SOLA VERITA' (T-206): `styles.css` non sceglie colori, li riceve da qui. Il test
// `theme-css.test.mjs` legge i blocchi `:root` del foglio e fallisce se un valore diverge, quindi non
// possono piu' esistere tre palette (pannello, app, contratto) che si contraddicono in silenzio.

export const THEME_KEY = 'testimone-theme';
export const THEME_ATTR = 'data-theme';
export const THEME_QUERY = 'theme';
export const DEFAULT_THEME = 'light';

// Ruoli -> valori. `onPrimary` e' il testo SOPRA il primary (non e' "ink": quello e' il testo normale).
// `dangerText` esiste per l'AA sui fondi tinteggiati: il rosso usato come grafica (pallino, bordo,
// barra) e il rosso usato come TESTO possono divergere; se coincidono restano due ruoli distinti,
// perche' il giorno in cui uno dei due cambia deve cambiare solo quello.
export const THEMES = {
  light: {
    canvas: '#F4F6FF', surface: '#FFFFFF', elevated: '#EEF2FF',
    ink: '#0B1B45', muted: '#4C5A74', border: '#E3E8F7',
    primary: '#0A69D0', accent: '#00C4F0', onPrimary: '#FFFFFF',
    ok: '#166534', warn: '#B45309', danger: '#B91C1C', dangerText: '#B91C1C',
    dangerSoft: '#FDECEC', dangerSoftLine: '#F3C6C6',
    warnSoft: '#FFF6E5', warnSoftLine: '#EBD3A0',
    primarySoft: '#EAF1FE', code: '#33415C',
    bannerBg: '#FDECEC', bannerLine: '#F3C6C6', bannerFg: '#B91C1C',
    scrim: 'rgba(4,10,24,.45)',
  },
  dark: {
    canvas: '#0B1220', surface: '#121B33', elevated: '#1A2545',
    ink: '#E8EEFF', muted: '#A9B6D3', border: '#253154',
    primary: '#6FB0FF', accent: '#35D6F5', onPrimary: '#0B1220',
    ok: '#4ADE80', warn: '#FBBF24', danger: '#F87171', dangerText: '#F87171',
    dangerSoft: '#2A161B', dangerSoftLine: '#5A2A2E',
    warnSoft: '#2A2113', warnSoftLine: '#5B4620',
    primarySoft: '#12233D', code: '#B9C7E2',
    bannerBg: '#2A161B', bannerLine: '#5A2A2E', bannerFg: '#FFD7D3',
    scrim: 'rgba(4,10,24,.45)',
  },
};

// Raggi (px) e ritmo (px): piccoli e coerenti in entrambi i temi.
export const RADII = { sm: 6, md: 10, lg: 14 };
export const SPACE = { 1: 4, 2: 8, 3: 12, 4: 16, 5: 24, 6: 32 };

// Ombra: l'unico valore che cambia fra i temi e non e' un colore.
export const SHADOW = {
  light: 'none',
  dark: '0 1px 2px rgba(0,0,0,.35),0 8px 24px rgba(2,8,23,.28)',
};

// Corpo del testo: 13px e' la misura con cui il pannello e' stato misurato (density desktop).
export const FONT_SIZE = { body: 13 };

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
  bannerBg: '--bannerbg', bannerLine: '--bannerline', bannerFg: '--bannerfg',
  scrim: '--scrim',
};

// Coppie che DEVONO passare l'AA (4.5:1) nel tema: testo su sfondo, in ogni combinazione che il
// pannello usa davvero. Se si cambia un colore e una coppia scende sotto soglia, il test fallisce:
// il contrasto non si giudica a occhio.
export const CONTRAST_PAIRS = [
  ['ink', 'surface'], ['ink', 'canvas'], ['ink', 'elevated'],
  ['muted', 'surface'], ['muted', 'canvas'], ['muted', 'elevated'],
  ['primary', 'surface'], ['primary', 'elevated'], ['primary', 'primarySoft'],
  ['onPrimary', 'primary'],
  ['ok', 'surface'], ['warn', 'surface'], ['danger', 'surface'], ['dangerText', 'surface'],
  ['warn', 'warnSoft'], ['dangerText', 'dangerSoft'],
  ['bannerFg', 'bannerBg'],
  ['code', 'elevated'],
];

// Coppie grafiche: 3:1 (WCAG 1.4.11) per pallini, bordi di stato e barre che portano informazione
// senza essere testo. Le linee dei blocchi tinteggiati (`--naline`, `--alertline`) restano fuori:
// sono la cornice di un messaggio il cui contenuto informativo e' il testo, che e' gia' coperto da AA.
export const CONTRAST_UI_PAIRS = [
  ['primary', 'surface'], ['primary', 'canvas'],
  ['ok', 'surface'], ['warn', 'surface'], ['danger', 'surface'],
  ['bannerFg', 'bannerBg'],
];

// Mapping dichiarativo dei colori (test/strumenti). NESSUN calcolo di tema qui.
export function themeVars(theme = DEFAULT_THEME) {
  const t = THEMES[theme] || THEMES[DEFAULT_THEME];
  const out = {};
  for (const [role, cssVar] of Object.entries(CSS_VARS)) out[cssVar] = t[role];
  out['--r-sm'] = RADII.sm + 'px';
  out['--r-md'] = RADII.md + 'px';
  out['--r-lg'] = RADII.lg + 'px';
  for (const [step, px] of Object.entries(SPACE)) out[`--s${step}`] = px + 'px';
  out['--shadow'] = SHADOW[theme] || SHADOW[DEFAULT_THEME];
  out['--fs'] = FONT_SIZE.body + 'px';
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

// Contrasto WCAG (formula ufficiale). Accetta #rgb, #rgba, #rrggbb, #rrggbbaa; null se il valore non
// e' un colore esadecimale (mai un numero inventato: chi confronta un valore sporco deve accorgersene).
export function contrastRatio(hexA, hexB) {
  const lum = (hex) => {
    const clean = String(hex == null ? '' : hex).trim().replace(/^#/, '');
    if (!/^[0-9a-fA-F]+$/.test(clean)) return null;
    const full = clean.length === 3 || clean.length === 4
      ? clean.slice(0, 3).split('').map((c) => c + c).join('')
      : clean;
    if (full.length !== 6 && full.length !== 8) return null;
    const parts = [0, 2, 4].map((i) => parseInt(full.slice(i, i + 2), 16) / 255)
      .map((v) => (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4)));
    return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2];
  };
  const a = lum(hexA);
  const b = lum(hexB);
  if (a == null || b == null) return null;
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
}

export const AA_MIN = 4.5;
export const UI_MIN = 3;
