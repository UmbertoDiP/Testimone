// DOCUMENTO HTML (una sola testata per tutte le pagine). Lo usano le pagine locali (contatti,
// dettaglio incidente); la dashboard usa `index.html` + `app.js` (lo stesso file servito dal web).
// Tema applicato PRIMA del CSS: chiave e attributo da shared/theme.mjs (una sola verita').

import { THEME_KEY, THEME_ATTR, THEME_QUERY } from './theme.mjs';

export function themeBoot() {
  return `<script>(function(){try{var k=${JSON.stringify(THEME_KEY)},a=${JSON.stringify(THEME_ATTR)};`
    + `var m=new RegExp('[?&]'+${JSON.stringify(THEME_QUERY)}+'=(dark|light)').exec(location.search||'');`
    + `var t=m?m[1]:localStorage.getItem(k);if(m){try{localStorage.setItem(k,m[1]);}catch(e){}}`
    + `if(t==='light'||t==='dark'){document.documentElement.setAttribute(a,t);}}catch(e){}})();</script>`;
}

function esc(v) {
  return String(v == null ? '' : v)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

export function renderDocument({ title = 'Genoma', body = '', scripts = '', footer = null } = {}) {
  return `<!doctype html><html lang="it"><head><meta charset="utf-8">
${themeBoot()}
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="light dark">
<meta name="robots" content="noindex, nofollow">
<title>${esc(title)}</title>
<link rel="icon" href="/favicon.ico" sizes="any">
<link rel="icon" type="image/svg+xml" href="/favicon.svg">
<link rel="apple-touch-icon" href="/apple-touch-icon.png">
<link rel="stylesheet" href="/styles.css">
</head><body>
<main id="main">${body}</main>
${footer == null ? '<footer class="foot">Genoma - dati vivi dalle fonti dichiarate, nessun valore inventato.</footer>' : footer}
${scripts}
</body></html>`;
}
