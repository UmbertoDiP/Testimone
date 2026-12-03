// Pannello di controllo di Testimone (mobile-first). Statico: nessun bundler, nessuna dipendenza.
// Legge UN endpoint (`/api/state`) che il Worker compone dai dati D1/R2; se l'endpoint non risponde
// (file aperto in locale, Worker non pubblicato, API 503) mostra la FIXTURE DICHIARATA e lo scrive in
// testa: nessun numero inventato viene presentato come reale.
//
// PROVENIENZA: derivato da `RMY_GENOME/dashboard-web/app.js` (dashboard admin del Genoma). Qui non ci
// sono cam, sblocchi, autofix, bug monitor o filtri di prodotto: si tengono solo impalcatura, tab,
// tema, freschezza, salute, tabella ordinabile e copia negli appunti.
//
// Il contenuto NON si scrive qui: lo produce il motore a mappa (`shared/render.mjs`) su una mappa
// (`shared/sections.mjs`). Aggiungere una sezione = una voce di mappa.

import { SECTIONS_MAP } from './shared/sections.mjs';
import { renderPage } from './shared/render.mjs';
import { tabFromSearch, nextTabId } from './shared/tabs.mjs';
import { pickTheme, THEME_KEY, THEME_QUERY, isTheme } from './shared/theme.mjs';
import { chromeHtml, menuItems, menuHtml } from './shared/chrome.mjs';
import { clockTime, humanAge } from './shared/format.mjs';
import { fixtureSnapshot } from './shared/fixture.mjs';

// Il pannello e' statico su Pages; l'API vive nel Worker (CORS aperto). URL assoluto: nessun
// rewrite cross-origin di Pages che possa servire l'HTML al posto del JSON.
const API_ORIGIN = 'https://testimone-api.dipuortoumberto.workers.dev';
const STATE_URL = API_ORIGIN + '/api/state';
const AUTH_URL = API_ORIGIN + '/api/auth/google';
const REFRESH_MS = 60 * 1000;
const HEALTH_LABEL = { ok: 'tutto ok', warn: 'attenzione', critical: 'critico', unknown: 'non so' };
const el = (id) => document.getElementById(id);

// Client id Google pubblico (non e' un segreto); l'admin NON si riconosce dal client: il ruolo
// lo decide il Worker dai propri secret (regole 39/97).
const CLIENT_ID = '675957370157-bn3ave824tihinenb05sdc3sssd96595.apps.googleusercontent.com';
const SESSION_KEY = 'testimone-session';

let inFlight = false;
let activeTab = tabFromSearch(window.location.search, SECTIONS_MAP).tab;
let lastData = null;
let demoMode = false;
let lastReason = null;
let chromeMounted = false;
let session = null;
let panelStarted = false;

// ---------------------------------------------------------------------------------------------
// IMPALCATURA: si monta una volta sola. Il refresh aggiorna solo i pezzi dinamici, cosi' il focus e
// il menu aperto non saltano.
// ---------------------------------------------------------------------------------------------
function mountChrome() {
  if (chromeMounted) return;
  const app = el('app');
  if (!app) return;
  app.innerHTML = chromeHtml();
  chromeMounted = true;

  const refreshBtn = el('refresh');
  if (refreshBtn) refreshBtn.addEventListener('click', () => refresh());
  const themeBtn = el('theme');
  if (themeBtn) themeBtn.addEventListener('click', toggleTheme);

  // Menu "Altro": si chiude toccando fuori o con Escape (regola 106).
  const menu = el('menu');
  if (menu) {
    document.addEventListener('pointerdown', (e) => {
      if (menu.open && !menu.contains(e.target)) menu.open = false;
    }, true);
    menu.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') { menu.open = false; const s = menu.querySelector('summary'); if (s) s.focus(); }
    });
  }
  wireTabs();
  syncThemeButton();
}

function wireTabs() {
  const host = el('tabs');
  if (!host) return;
  host.addEventListener('click', (e) => {
    const a = e.target && e.target.closest ? e.target.closest('[data-tab]') : null;
    if (!a) return;
    e.preventDefault();
    setTab(a.getAttribute('data-tab'), true);
  });
  host.addEventListener('keydown', (e) => {
    const a = e.target && e.target.closest ? e.target.closest('[data-tab]') : null;
    if (!a) return;
    const target = nextTabId(activeTab, e.key, SECTIONS_MAP);
    if (target === activeTab) return;
    e.preventDefault();
    setTab(target, true);
    const next = document.querySelector('[data-tab="' + target + '"]');
    if (next && next.focus) next.focus();
  });
}

function syncUrl(tab, push) {
  try {
    const url = new URL(window.location.href);
    url.searchParams.set('tab', tab);
    if (push) window.history.pushState({ tab }, '', url.toString());
    else window.history.replaceState({ tab }, '', url.toString());
  } catch { /* URL non disponibile: la pagina resta sulla tab attiva */ }
}

function setTab(tab, push) {
  const norm = tabFromSearch('tab=' + encodeURIComponent(String(tab || '')), SECTIONS_MAP);
  activeTab = norm.tab;
  syncUrl(activeTab, push);
  if (lastData) render(lastData, { demo: demoMode, reason: lastReason, silent: true });
  const active = document.querySelector('.tab.is-active');
  if (active && active.scrollIntoView) active.scrollIntoView({ block: 'nearest', inline: 'nearest' });
}

window.addEventListener('popstate', () => {
  activeTab = tabFromSearch(window.location.search, SECTIONS_MAP).tab;
  if (lastData) render(lastData, { demo: demoMode, reason: lastReason, silent: true });
});

// ---------------------------------------------------------------------------------------------
// COPIA negli appunti (stack/id) e ORDINAMENTO delle tabelle: due gestori delegati, zero dipendenze.
// ---------------------------------------------------------------------------------------------
function flashButton(btn, ok) {
  if (!btn || !btn.dataset) return;
  const prev = btn.dataset.prevText || btn.textContent;
  btn.dataset.prevText = prev;
  btn.textContent = ok ? 'Copiato' : 'Copia a mano';
  btn.classList.toggle('is-error', !ok);
  setTimeout(() => { btn.textContent = prev; btn.classList.remove('is-error'); }, 1600);
}

document.addEventListener('click', (e) => {
  const n = e.target && e.target.closest ? e.target.closest('[data-copy]') : null;
  if (!n) return;
  const txt = n.getAttribute('data-copy') || '';
  try {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(txt).then(() => flashButton(n, true), () => flashButton(n, false));
    } else flashButton(n, false);
  } catch { flashButton(n, false); }
});

document.addEventListener('click', (e) => {
  const th = e.target && e.target.closest ? e.target.closest('th[data-sort]') : null;
  if (!th) return;
  const table = th.closest('table');
  if (!table) return;
  const idx = [...th.parentElement.children].indexOf(th);
  const dir = th.dataset.dir === 'asc' ? 'desc' : 'asc';
  [...th.parentElement.children].forEach((h) => { h.dataset.dir = ''; h.classList.remove('sorted'); });
  th.dataset.dir = dir;
  th.classList.add('sorted');
  const tbody = table.querySelector('tbody');
  if (!tbody) return;
  const rows = [...tbody.querySelectorAll('tr')].sort((a, b) => {
    const va = a.children[idx]?.getAttribute('data-v') || a.children[idx]?.textContent || '';
    const vb = b.children[idx]?.getAttribute('data-v') || b.children[idx]?.textContent || '';
    const na = Number(va); const nb = Number(vb);
    const cmp = Number.isFinite(na) && Number.isFinite(nb) ? na - nb : String(va).localeCompare(String(vb));
    return dir === 'asc' ? cmp : -cmp;
  });
  rows.forEach((r) => tbody.appendChild(r));
});

// ---------------------------------------------------------------------------------------------
// RETE + RENDER
// ---------------------------------------------------------------------------------------------
function isFileProtocol() {
  try { return window.location.protocol === 'file:'; } catch { return false; }
}

async function refresh() {
  if (inFlight) return;
  inFlight = true;
  const btn = el('refresh');
  if (btn) btn.disabled = true;
  const st = el('staleness');
  if (st && !st.dataset.loaded) st.textContent = 'in caricamento...';
  try {
    // Aperto dal disco: nessun backend possibile. Si mostra la fixture e lo si DICHIARA.
    if (isFileProtocol()) {
      render(fixtureSnapshot(), { demo: true, reason: 'file aperto in locale (nessuna API)' });
      return;
    }
    const headers = { accept: 'application/json' };
    if (session) headers.authorization = 'Bearer ' + session;
    const res = await fetch(STATE_URL, { headers, cache: 'no-store' });
    let data = null;
    try { data = await res.json(); } catch { data = null; }
    if (res.status === 401 || res.status === 403) {
      dropSession();
      panelStarted = false;
      showLogin('Sessione scaduta: rifai l\'accesso con Google.');
      return;
    }
    if (!res.ok || !data) {
      const why = (data && (data.reason || data.error)) || ('HTTP ' + res.status);
      render(fixtureSnapshot(), { demo: true, reason: 'API non disponibile: ' + why });
      return;
    }
    render(data, { demo: !!data.fixture, reason: null });
  } catch (e) {
    render(fixtureSnapshot(), { demo: true, reason: 'rete: ' + String((e && e.message) || e) });
  } finally {
    inFlight = false;
    if (btn) btn.disabled = false;
  }
}

function render(data, opts = {}) {
  lastData = data;
  demoMode = !!opts.demo;
  if (opts.reason !== undefined) lastReason = opts.reason;
  mountChrome();

  const page = renderPage(data, SECTIONS_MAP, Date.now(), { tab: activeTab, counts: !demoMode });
  activeTab = page.activeTab;
  if (!opts.silent) syncUrl(activeTab, false);

  const banner = el('banner');
  if (banner) {
    if (opts.reason) {
      banner.hidden = false;
      banner.innerHTML = '<strong>DATI DI ESEMPIO</strong><br>' + escapeHtml(opts.reason)
        + '<div class="muted small">Pubblica il Worker (cloud/worker) o avvialo in locale per vedere i dati reali: '
        + 'le card qui sotto NON sono misure.</div>';
    } else {
      banner.hidden = true;
      banner.innerHTML = '';
    }
  }

  const fresh = data.staleness || page.staleness;
  const st = el('staleness');
  if (st) {
    if (demoMode) {
      st.className = 'stale unknown';
      st.textContent = 'dati di esempio, nessuna fonte viva';
    } else {
      st.className = 'stale ' + fresh.level;
      st.textContent = (fresh.level === 'stale' ? 'STANTIO - ' : (fresh.level === 'warn' ? 'da aggiornare - ' : ''))
        + 'letto alle ' + clockTime(data.generatedAt) + ' (' + humanAge(fresh.ageMs) + ')';
    }
    st.dataset.loaded = '1';
  }

  const hl = el('health');
  if (hl) {
    const c = page.health.counts;
    hl.className = 'healthline ' + page.health.level;
    hl.dataset.loaded = '1';
    hl.textContent = 'salute: ' + (HEALTH_LABEL[page.health.level] || page.health.level)
      + ' (' + c.ok + ' ok, ' + c.warn + ' attenzione, ' + c.critical + ' critico, ' + c.unknown + ' non so)';
  }

  const kpis = el('kpis');
  if (kpis) kpis.innerHTML = page.kpisHtml;
  const tabs = el('tabs');
  if (tabs) tabs.innerHTML = page.tabsHtml;
  const panels = el('panels');
  if (panels) {
    panels.id = 'panel-' + page.activeTab;
    panels.setAttribute('aria-labelledby', 'tab-' + page.activeTab);
  }
  const sections = el('sections');
  if (sections) sections.innerHTML = page.sectionsHtml;

  const panel = el('menupanel');
  if (panel) panel.innerHTML = menuHtml(menuItems(data, SECTIONS_MAP, data && data.quickLinks));
}

function escapeHtml(v) {
  return String(v == null ? '' : v)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

// ---------------------------------------------------------------------------------------------
// TEMA: precedenza `?theme` > scelta salvata > sistema (logica in shared/theme.mjs, una sola verita').
// ---------------------------------------------------------------------------------------------
function currentTheme() {
  const attr = document.documentElement.getAttribute('data-theme');
  if (isTheme(attr)) return attr;
  let stored = null;
  try { stored = localStorage.getItem(THEME_KEY); } catch { stored = null; }
  let prefersDark = null;
  try { prefersDark = !window.matchMedia('(prefers-color-scheme: light)').matches; } catch { prefersDark = null; }
  let query = null;
  try { query = new URL(window.location.href).searchParams.get(THEME_QUERY); } catch { query = null; }
  return pickTheme({ query, stored, prefersDark });
}

function syncThemeButton() {
  const b = el('theme');
  if (!b) return;
  const t = currentTheme();
  b.setAttribute('aria-pressed', t === 'light' ? 'true' : 'false');
  b.title = t === 'light' ? 'Tema scuro' : 'Tema chiaro';
}

function toggleTheme() {
  const t = currentTheme() === 'light' ? 'dark' : 'light';
  document.documentElement.setAttribute('data-theme', t);
  try { localStorage.setItem(THEME_KEY, t); } catch { /* storage negato: resta per la sessione */ }
  syncThemeButton();
}

// ---------------------------------------------------------------------------------------------
// ---------------------------------------------------------------------------------------------
// ACCESSO: Google Identity Services -> POST /api/auth/google -> sessione del prodotto (Bearer).
// Senza sessione valida il pannello non legge nulla: il Worker risponde 401 (fail-closed).
// ---------------------------------------------------------------------------------------------
function loadSession() {
  try { return sessionStorage.getItem(SESSION_KEY) || ''; } catch { return ''; }
}

function saveSession(v) {
  try { sessionStorage.setItem(SESSION_KEY, v); } catch { /* storage negato: vale solo in memoria */ }
}

function dropSession() {
  session = null;
  try { sessionStorage.removeItem(SESSION_KEY); } catch { /* nulla da fare */ }
}

function waitForGsi() {
  return new Promise((resolve, reject) => {
    let tries = 0;
    const tick = () => {
      if (window.google && window.google.accounts && window.google.accounts.id) return resolve();
      if (++tries > 100) return reject(new Error('gsi assente'));
      setTimeout(tick, 100);
    };
    tick();
  });
}

function showLogin(reason) {
  demoMode = false;
  lastData = null;
  chromeMounted = false;
  const app = el('app');
  if (!app) return;
  app.innerHTML = '<section class="auth" aria-labelledby="auth-title">'
    + '<h1 id="auth-title">Testimone</h1>'
    + '<p class="muted">Pannello di controllo del servizio. Accedi con Google per vedere i tuoi dati.</p>'
    + '<div id="gsi"></div>'
    + '<p id="authmsg" class="muted small" role="status"></p>'
    + '</section>';
  const msg = el('authmsg');
  if (msg && reason) msg.textContent = reason;
  waitForGsi().then(() => {
    window.google.accounts.id.initialize({ client_id: CLIENT_ID, callback: onCredential });
    window.google.accounts.id.renderButton(el('gsi'), {
      theme: 'outline', size: 'large', text: 'signin_with', shape: 'pill',
    });
  }).catch(() => { if (msg) msg.textContent = 'Google non raggiungibile: ricarica la pagina.'; });
}

async function onCredential(resp) {
  const msg = el('authmsg');
  if (!resp || !resp.credential) {
    if (msg) msg.textContent = 'Accesso annullato.';
    return;
  }
  try {
    const res = await fetch(AUTH_URL, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ id_token: resp.credential }),
    });
    const data = await res.json().catch(() => null);
    if (!res.ok || !data || !data.session) {
      if (msg) msg.textContent = 'Accesso negato: ' + ((data && (data.reason || data.code)) || ('HTTP ' + res.status));
      return;
    }
    session = data.session;
    saveSession(session);
    startPanel();
  } catch (e) {
    if (msg) msg.textContent = 'Rete: ' + String((e && e.message) || e);
  }
}

function startPanel() {
  if (panelStarted) return;
  panelStarted = true;
  mountChrome();
  refresh();
  setInterval(refresh, REFRESH_MS);
}

function init() {
  session = loadSession();
  if (session) startPanel();
  else showLogin('');
}

init();
document.addEventListener('visibilitychange', () => { if (!document.hidden && panelStarted) refresh(); });
