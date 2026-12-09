// SCHELETRO DELLA PAGINA (regola 48: una sola UI per web e pannello). Questo modulo produce l'HTML
// STATICO dell'impalcatura: header sticky (56px) con azioni a sola icona, tab bar, area dei pannelli,
// footer. Il contenuto lo scrive `app.js` con il motore condiviso.
//
// PROVENIENZA: copiato da `RMY_GENOME/dashboard-web/shared/chrome.mjs` e adattato a Testimone:
// - brand `TESTIMONE` (nessuna emoji, nessun riferimento a persone o modelli);
// - NESSUN tasto "Cam / Sblocchi" (Testimone non ha connettori con cam);
// - header: solo icone 40x40 con tooltip; nessuna azione distruttiva qui (wireframe v2.1 §B).

import { iconSvg } from './icons.mjs';

export const HEADER_ACTIONS = [
  { id: 'refresh', icon: 'refresh-cw', label: 'Aggiorna', hint: 'rileggi lo stato dal servizio' },
  { id: 'theme', icon: 'sun-moon', label: 'Tema', hint: 'chiaro / scuro' },
  { id: 'menu', icon: 'ellipsis', label: 'Altro', hint: 'altre sezioni e collegamenti', menu: true },
];

function actionHtml(a) {
  const icon = iconSvg(a.icon);
  if (a.menu) {
    return `<details class="menu" id="menu"><summary class="iconbtn" role="button" tabindex="0"`
      + ` aria-label="${a.label}" title="${a.hint || a.label}" aria-haspopup="menu">${icon}</summary>`
      + `<div class="menu-panel" id="menupanel" role="menu"></div></details>`;
  }
  return `<button id="${a.id}" type="button" class="iconbtn" aria-label="${a.label}"`
    + ` title="${a.hint || a.label}">${icon}</button>`;
}

// Skeleton della STESSA forma del contenuto (niente spinner a tutto schermo, wireframe v2.1 §C.7).
export function skeletonHtml() {
  const kpi = '<div class="kpi skel-card"><span class="skel skel-k"></span><span class="skel skel-v"></span></div>';
  const card = '<section class="card skel-card"><span class="skel skel-title"></span>'
    + '<span class="skel skel-line"></span><span class="skel skel-line"></span><span class="skel skel-line short"></span></section>';
  return `<section id="kpis" class="kpis" aria-label="Riepilogo">${kpi.repeat(6)}</section>
    <div id="panels" role="tabpanel"><div id="sections">${card.repeat(2)}</div></div>`;
}

export function chromeHtml() {
  return `<header class="top">
  <div class="top-row">
    <h1>TESTIMONE</h1>
    <div class="top-actions" role="group" aria-label="azioni">
      ${HEADER_ACTIONS.map(actionHtml).join('')}
    </div>
  </div>
  <nav id="tabs" class="tabbar" aria-label="Sezioni del pannello"></nav>
</header>
<main id="main">
  <div id="banner" class="banner" hidden></div>
  <!-- Freschezza e salute come chip: stavano nell'header e spingevano il calendario sotto la piega. -->
  <div class="chiprow">
    <p id="staleness" class="stale unknown" role="status" aria-live="polite">in caricamento...</p>
    <p id="health" class="healthline unknown" role="status" aria-live="polite">salute: in caricamento...</p>
  </div>
  ${skeletonHtml()}
</main>
<footer class="foot">Pannello admin di Testimone. Le card dichiarano la fonte e lo stato: nessun valore inventato.</footer>
<!-- Player persistente e selezione multipla: ospiti FUORI dal contenuto, cosi' un re-render della
     barra non interrompe la riproduzione. Il media element vive qui una volta sola. -->
<div id="playerhost" hidden>
  <audio data-player-media preload="metadata"></audio>
  <div id="playerbar"></div>
</div>
<div id="selectionbar" class="selectionbar" data-selection-bar hidden></div>`;
}

// Voci del menu "Altro": le tab (deep-link) + i collegamenti dichiarati dal payload (solo se presenti).
export function menuItems(snapshot, map, quickLinks = []) {
  const def = (map && map.defaultTab) || null;
  const items = (map.tabs || []).filter((t) => t.id !== def).map((t) => ({
    label: t.title, href: '?tab=' + encodeURIComponent(t.id), hint: t.hint || t.title,
  }));
  const extra = (Array.isArray(quickLinks) ? quickLinks : []).map((l) => ({
    label: l.label, href: l.url, hint: l.hint || l.label, external: true,
  }));
  return items.concat(extra);
}

export function menuHtml(items) {
  return (items || []).map((it) => {
    const ext = it.external ? ' target="_blank" rel="noopener"' : '';
    return `<a role="menuitem" href="${escapeAttr(it.href)}"${ext} title="${escapeAttr(it.hint || it.label)}">`
      + `${escapeHtml(it.label)}</a>`;
  }).join('');
}

function escapeHtml(v) {
  return String(v == null ? '' : v)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}
function escapeAttr(v) {
  return escapeHtml(v).replace(/'/g, '&#39;');
}
