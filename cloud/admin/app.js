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
import { renderPage, calendarDynamicHtml, calendarDataScript, messagesDynamicHtml } from './shared/render.mjs';
import { monthKeyOf, toDayKey, shiftMonth, rangeFor, isValidDayKey, moveFocus } from './shared/calendar.mjs';
import { unlockVmk, decryptChunk, decryptFile } from './shared/vault-decrypt.mjs';
import { loadDecryptedMedia, MAX_MEDIA_BYTES } from './shared/vault-player.mjs';
import { zipBlob, crc32, safeName, buildManifest } from './shared/zip.mjs';
import { normalizeText } from './shared/search.mjs';
import { buildDossierPrintHtml } from './shared/dossier-print.mjs';
import { resolveMediaDescriptor, checkBrowserMediaSupport, MEDIA_KINDS } from './shared/media-kinds.mjs';
import { contactLabel } from './shared/contact-label.mjs';
import { createQueue } from './shared/player-queue.mjs';
import { createSelection } from './shared/media-selection.mjs';
import { playerBarHtml, playerBarBind, keyToAction } from './shared/player-bar.mjs';
import { classifyMedia, MEDIA_VERDICTS, describeVerdict, summarizeVerdicts } from './shared/media-authenticity.mjs';
import { probeMediaBlob } from './shared/media-probe.mjs';
import { pickSaveTarget, saveBlob } from './shared/save-file.mjs';
import { attachAutoMore, nextTimelineLimit } from './shared/auto-more.mjs';

import { tabFromSearch, nextTabId } from './shared/tabs.mjs';
import { pickTheme, THEME_KEY, THEME_QUERY, isTheme } from './shared/theme.mjs';
import { chromeHtml, menuItems, menuHtml } from './shared/chrome.mjs';
import { clockTime, humanAge } from './shared/format.mjs';
import { fixtureSnapshot, fixtureTimeline } from './shared/fixture.mjs';
import { purchase, resumePurchase, ACTION } from './vendor/genoma-purchase/engine.js';

// Il pannello e' statico su Pages; l'API vive nel Worker (CORS aperto). URL assoluto: nessun
// rewrite cross-origin di Pages che possa servire l'HTML al posto del JSON.
const API_ORIGIN = 'https://testimone-api.dipuortoumberto.workers.dev';
const STATE_URL = API_ORIGIN + '/api/state';
const MY_STATE_URL = API_ORIGIN + '/api/my/state';
const AUTH_URL = API_ORIGIN + '/api/auth/google';
const ADMIN_USERS_URL = API_ORIGIN + '/api/admin/users';
const ADMIN_SWITCH_URL = API_ORIGIN + '/api/admin/switch';
const ADMIN_AUDIT_URL = API_ORIGIN + '/api/admin/audit';
const RETENTION_URL = API_ORIGIN + '/api/retention/history';
const ENTITLEMENTS_URL = API_ORIGIN + '/api/my/entitlements';
const CHECKOUT_URL = API_ORIGIN + '/api/coins/checkout';
const PROFILE_KEY = 'testimone-profile';
const ROLE_KEY = 'testimone-role';
const SCOPE_KEY = 'testimone-account-scope';
const REFRESH_MS = 60 * 1000;
const HEALTH_LABEL = { ok: 'tutto ok', warn: 'attenzione', critical: 'critico', unknown: 'non so' };
const el = (id) => document.getElementById(id);

// Client id Google pubblico (non e' un segreto); l'admin NON si riconosce dal client: il ruolo
// lo decide il Worker dai propri secret (regole 39/97).
const CLIENT_ID = '675957370157-bn3ave824tihinenb05sdc3sssd96595.apps.googleusercontent.com';
const SESSION_KEY = 'testimone-session';

let inFlight = false;
let activeTab = tabFromSearch(window.location.search, SECTIONS_MAP).tab;
// Anteprima dichiarata: `?demo=1` rende la fixture con il banner "DATI DI ESEMPIO".
// Serve al cancello visivo e alle prove di layout quando non c'e' sessione: non e' un dato finto
// presentato come reale, la fixture e' la stessa che il pannello mostra quando l'API non risponde.
const DEMO_PREVIEW = /(?:^|[?&])demo=1(?:&|$)/.test(window.location.search);
let lastData = null;
let demoMode = false;
let lastReason = null;
let chromeMounted = false;
let session = null;
let sessionRole = 'user';
let activeAccountScope = null;
let adminAccountsCache = [];
let recentAuditRows = [];
let profile = null;
let panelStarted = false;
// STATO DEL CALENDARIO (persistente tra i refresh): mese visualizzato (`YYYY-MM`), giorno selezionato
// (`YYYY-MM-DD`) e tipi attivi nei filtri. `null` = default (mese corrente, nessuna selezione, tutti).
// I dati arrivano dallo snapshot composto (`tracking` + `backups`), mai da una seconda fonte.
let calState = { month: null, selected: null, focusKey: null, types: null, dayScope: 'day', timelineLimit: 200, exportSource: 'all', exportType: 'all', zipPending: null };
let calData = { days: [], backups: [] };

// STATO MESSAGGI E CHIAMATE (T7-TER): chiave VMK solo in RAM (mai localStorage/IndexedDB),
// canale attivo, filtri per canale e player attivo con revoca immediata dell'Object URL.
let msgVmk = null;
let msgEpoch = 1;
let msgState = {
  unlocked: false,
  unlockError: null,
  channel: 'calls',
  group: 'all',
  mediaLimit: 200,
  filters: { calls: 'all', whatsapp: 'all', contacts: 'all', media: 'all', conversations: 'all' },
  activePlayer: null,
};
let msgData = {
  loading: false,
  error: null,
  noMetadata: false,
  calls: [],
  whatsapp: [],
  sms: [],
  contacts: [],
  manifestFiles: new Map(),
  backupRows: [],
};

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
    if (DEMO_PREVIEW) {
      // La vetrina dichiarata: snapshot di esempio + righe di esempio nel catalogo.
      const snap = upsertMessagesHubSection(fixtureSnapshot(), {
        id: 'messagesHub',
        status: 'ok',
        source: 'anteprima ?demo=1 (dati di esempio)',
        generatedAt: new Date().toISOString(),
        data: msgData,
      });
      render(snap, { demo: true, reason: 'anteprima richiesta (?demo=1): dati di esempio dichiarati' });
      return;
    }
    // Aperto dal disco: nessun backend possibile. Si mostra la fixture e lo si DICHIARA.
    if (isFileProtocol()) {
      render(fixtureSnapshot(), { demo: true, reason: 'file aperto in locale (nessuna API)' });
      return;
    }
    const headers = authHeaders({ accept: 'application/json' });
    const useMyScope = sessionRole !== 'admin' || Boolean(activeAccountScope);
    const targetUrl = useMyScope ? MY_STATE_URL : STATE_URL;
    const res = await fetch(targetUrl, { headers, cache: 'no-store' });
    let data = null;
    try { data = await res.json(); } catch { data = null; }
    if (res.status === 401 || res.status === 403) {
      lockVaultMemory();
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
    if (session) {
      const hasCleaner = Array.isArray(data.sections) && data.sections.some((s) => s && s.id === 'cleaner');
      if (!hasCleaner) {
        try {
          const retRes = await fetch(RETENTION_URL, { headers, cache: 'no-store' });
          const ret = await retRes.json().catch(() => null);
          if (retRes.ok && ret && ret.ok) {
            const storageSec = Array.isArray(data.sections) ? data.sections.find((s) => s && s.id === 'storage') : null;
            const stData = (storageSec && storageSec.data) || {};
            const sum = ret.summary || {};
            const secs = Array.isArray(data.sections) ? data.sections.slice() : [];
            secs.push({
              id: 'cleaner',
              status: 'ok',
              source: 'worker:/api/retention/history',
              generatedAt: new Date().toISOString(),
              data: {
                usedBytes: stData.usedBytes ?? null,
                quotaBytes: stData.quotaBytes ?? null,
                usedPct: stData.usedPct ?? null,
                warnThresholdPct: sum.quotaWarnPct ?? 0.8,
                quotaWarning: stData.usedPct != null ? Number(stData.usedPct) >= (sum.quotaWarnPct ?? 0.8) : null,
                runsCount: sum.runsCount ?? (Array.isArray(ret.runs) ? ret.runs.length : 0),
                totalFreedBytes: sum.totalFreedBytes ?? null,
                totalDeletedAudio: sum.totalDeletedAudio ?? null,
                totalDeletedMedia: sum.totalDeletedMedia ?? null,
                lastRunAt: sum.lastRunAt ?? null,
                lastFreedBytes: sum.lastFreedBytes ?? null,
                nextCloudRunAt: sum.nextRunAt ?? null,
                cloudSchedule: sum.cronScheduleUtc || '03:00 UTC',
                localThresholdFreePct: sum.localThresholdFreePct ?? 0.2,
                localCadenceHours: sum.localCadenceHours ?? 6,
                localLastRunAt: null,
                localFreedBytes: null,
                localNextRunAt: null,
                runs: Array.isArray(ret.runs) ? ret.runs : [],
                generatedAt: new Date().toISOString(),
              },
            });
            data = { ...data, sections: secs };
          }
        } catch { /* retention history opzionale in caso di errore rete */ }
      }
      try {
        const entRes = await fetch(ENTITLEMENTS_URL, { headers, cache: 'no-store' });
        const ent = await entRes.json().catch(() => null);
        if (entRes.ok && ent && ent.ok) {
          const secs = Array.isArray(data.sections) ? data.sections.filter((s) => s && s.id !== 'premium') : [];
          secs.push({
            id: 'premium',
            status: 'ok',
            source: 'worker:/api/my/entitlements',
            generatedAt: new Date().toISOString(),
            data: ent,
          });
          data = { ...data, sections: secs };
        }
      } catch { /* entitlements opzionale in caso di errore rete */ }
      if (sessionRole === 'admin') {
        await loadAdminSwitchMetadata(headers);
      }
    }
    if (session && activeTab === 'messaggi') {
      data = await enrichMessagesSection(data, headers);
    }
    render(data, { demo: !!data.fixture, reason: null });
    renderAccountSwitcher();  } catch (e) {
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

  const page = renderPage(data, SECTIONS_MAP, Date.now(), {
    tab: activeTab,
    counts: !demoMode,
    calendarState: calState,
    messagesState: msgState,
  });
  activeTab = page.activeTab;
  // Il foglio di stile sposta le card KPI sotto il calendario leggendo questo attributo.
  document.body.dataset.tab = page.activeTab;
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
  mountCalendar();
  // Lo stato del player e della selezione vive fuori dal DOM: si riapplica dopo ogni render.
  ensurePlayerHost();
  playerRender();
  selectionSync();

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

function loadProfile() {
  try {
    const raw = sessionStorage.getItem(PROFILE_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch { return null; }
}

function saveProfile(p) {
  profile = p || null;
  try {
    if (p) sessionStorage.setItem(PROFILE_KEY, JSON.stringify({ name: p.name || '', picture: p.picture || '' }));
    else sessionStorage.removeItem(PROFILE_KEY);
  } catch { /* ignore */ }
}

function renderAvatarBadge() {
  const actions = document.querySelector('.top-actions');
  if (!actions || !profile) return;
  let host = el('user-avatar');
  if (!host) {
    host = document.createElement('span');
    host.id = 'user-avatar';
    host.className = 'user-avatar';
    actions.prepend(host);
  }
  const initial = (profile.name || 'U').trim().slice(0, 1).toUpperCase() || 'U';
  if (profile.picture && profile.picture.startsWith('https://')) {
    host.innerHTML = `<img src="${escapeHtml(profile.picture)}" alt="Avatar" referrerpolicy="no-referrer" width="32" height="32" style="border-radius:999px;object-fit:cover;display:block">`;
  } else {
    host.innerHTML = `<span class="badge" aria-label="Utente">${escapeHtml(initial)}</span>`;
  }
}

function loadRole() {
  try { return sessionStorage.getItem(ROLE_KEY) || 'user'; } catch { return 'user'; }
}

function saveRole(r) {
  sessionRole = r === 'admin' ? 'admin' : 'user';
  try { sessionStorage.setItem(ROLE_KEY, sessionRole); } catch { /* ignore */ }
}

function loadAccountScope() {
  try { return sessionStorage.getItem(SCOPE_KEY) || null; } catch { return null; }
}

function saveAccountScope(sub) {
  activeAccountScope = sub && String(sub).trim() ? String(sub).trim() : null;
  try {
    if (activeAccountScope) sessionStorage.setItem(SCOPE_KEY, activeAccountScope);
    else sessionStorage.removeItem(SCOPE_KEY);
  } catch { /* ignore */ }
}

function authHeaders(extra = {}) {
  const h = { ...extra };
  if (session) h.authorization = 'Bearer ' + session;
  if (sessionRole === 'admin' && activeAccountScope) {
    h['x-account-scope'] = activeAccountScope;
  }
  return h;
}

async function loadAdminSwitchMetadata(baseHeaders) {
  if (sessionRole !== 'admin' || !session) return;
  const adminOnlyHeaders = { accept: 'application/json', authorization: 'Bearer ' + session };
  try {
    const [uRes, aRes] = await Promise.all([
      fetch(ADMIN_USERS_URL, { headers: adminOnlyHeaders, cache: 'no-store' }),
      fetch(ADMIN_AUDIT_URL + '?limit=15', { headers: adminOnlyHeaders, cache: 'no-store' }),
    ]);
    const uJson = await uRes.json().catch(() => null);
    if (uRes.ok && uJson && Array.isArray(uJson.rows)) {
      adminAccountsCache = uJson.rows;
    }
    const aJson = await aRes.json().catch(() => null);
    if (aRes.ok && aJson && Array.isArray(aJson.rows)) {
      recentAuditRows = aJson.rows;
    }
  } catch { /* metadata switch opzionali */ }
}

function renderAccountSwitcher() {
  const actions = document.querySelector('.top-actions');
  if (!actions) return;
  let host = el('account-switcher');
  if (sessionRole !== 'admin') {
    if (host) host.remove();
    return;
  }
  if (!host) {
    host = document.createElement('span');
    host.id = 'account-switcher';
    host.className = 'account-switcher';
    actions.prepend(host);
  }
  const options = ['<option value="">Vista Admin (globale)</option>'];
  for (const row of adminAccountsCache) {
    if (!row || !row.id) continue;
    const selected = activeAccountScope === row.id ? ' selected' : '';
    const label = (row.pseudonym || row.id) + ' (' + (row.user || 'n/d') + ')';
    options.push(`<option value="${escapeHtml(row.id)}"${selected}>${escapeHtml(label)}</option>`);
  }
  const auditCount = recentAuditRows.length;
  host.innerHTML = `<label class="small muted" for="account-scope-select">Scope:</label>`
    + `<select id="account-scope-select" data-account-switch aria-label="Switch account admin">${options.join('')}</select>`
    + (auditCount ? `<span class="badge" title="Eventi audit registrati">audit:${auditCount}</span>` : '');
}

async function switchAdminAccountScope(nextAccountId) {
  if (sessionRole !== 'admin' || !session) return;
  lockVaultMemory();
  calData = { days: [], backups: [] };
  calState.selected = null;
  const target = nextAccountId && String(nextAccountId).trim() ? String(nextAccountId).trim() : null;
  try {
    const res = await fetch(ADMIN_SWITCH_URL, {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: 'Bearer ' + session },
      body: JSON.stringify({ accountId: target }),
    });
    const data = await res.json().catch(() => null);
    if (!res.ok || !data || !data.ok) {
      saveAccountScope(null);
    } else {
      saveAccountScope(data.switched ? data.accountId : null);
    }
  } catch {
    saveAccountScope(target);
  }
  await refresh();
}

function dropSession() {
  session = null;
  saveRole('user');
  saveAccountScope(null);
  adminAccountsCache = [];
  recentAuditRows = [];
  saveProfile(null);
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

// La barra delle tab scorre in orizzontale: senza un segnale il resto sparisce a destra.
// Le classi sul contenitore accendono la sfumatura giusta (sinistra quando sei dentro,
// destra finche' c'e' altro). Nessun ridisegno: solo classi.
function wireTabScroll() {
  const sync = (bar) => {
    const tabs = bar && bar.querySelector('.tabs');
    if (!tabs) return;
    bar.classList.toggle('is-scrolled', tabs.scrollLeft > 4);
    bar.classList.toggle('is-at-end', tabs.scrollLeft + tabs.clientWidth >= tabs.scrollWidth - 4);
  };
  document.addEventListener('scroll', (e) => {
    const t = e.target;
    if (t && t.classList && t.classList.contains('tabs')) sync(t.closest('.tabbar'));
  }, true);
  document.addEventListener('click', (e) => {
    const t = e.target;
    if (!t || !t.closest) return;
    if (t.closest('[data-tab]')) requestAnimationFrame(() => sync(document.getElementById('tabs')));
  });
  requestAnimationFrame(() => sync(document.getElementById('tabs')));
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
    saveRole(data.role || 'user');
    saveAccountScope(null);
    saveProfile({ name: data.name || '', picture: data.picture || '' });
    startPanel();
    await tryResumePurchase();  } catch (e) {
    if (msg) msg.textContent = 'Rete: ' + String((e && e.message) || e);
  }
}

async function startPurchaseFlow(planId) {
  const msg = document.querySelector('[data-premium-msg]');
  if (msg) msg.textContent = 'Preparo il checkout Stripe...';
  const res = await purchase({
    product: 'testimone',
    planId,
    isAuthenticated: Boolean(session),
    storage: window.sessionStorage,
    returnTo: '/?tab=premium',
    endpoint: CHECKOUT_URL,
    returnOrigin: window.location.origin,
    fetchImpl: window.fetch.bind(window),
    headers: session ? { authorization: 'Bearer ' + session } : {},
  });
  if (res.action === ACTION.LOGIN) {
    showLogin('Accedi con Google per completare l\'acquisto.');
    return;
  }
  if (res.action === ACTION.REDIRECT && res.url) {
    window.location.assign(res.url);
    return;
  }
  if (msg) msg.textContent = 'Checkout non riuscito: ' + (res.detail || res.code || 'errore');
}

async function tryResumePurchase() {
  if (!session) return;
  const res = await resumePurchase({
    isAuthenticated: true,
    storage: window.sessionStorage,
    endpoint: CHECKOUT_URL,
    returnOrigin: window.location.origin,
    fetchImpl: window.fetch.bind(window),
    headers: { authorization: 'Bearer ' + session },
  });
  if (res.action === ACTION.RESUMED && res.url) {
    window.location.assign(res.url);
  }
}

function startPanel() {
  if (panelStarted) return;
  panelStarted = true;
  mountChrome();
  renderAvatarBadge();
  refresh();
  setInterval(refresh, REFRESH_MS);
}
// ---------------------------------------------------------------------------------------------
// CALENDARIO (tab Calendario): navigazione mese, dettaglio giorno, filtri tipo, export periodo.
// Le funzioni di render sono le STESSE del motore (`shared/render.mjs` + `shared/calendar.mjs`):
// nessuna seconda verita'. Il pannello resta statico - ogni azione ridisegna solo il calendario.
// ---------------------------------------------------------------------------------------------
function mountCalendar() {
  const root = document.querySelector('[data-cal]');
  if (!root) return;
  const seed = root.querySelector('script[data-cal-data]');
  if (seed) {
    try {
      const parsed = JSON.parse(seed.textContent || '{}');
      calData = {
        days: Array.isArray(parsed.days) ? parsed.days : [],
        backups: Array.isArray(parsed.backups) ? parsed.backups : [],
        items: Array.isArray(parsed.items) ? parsed.items : [],
      };
    } catch { calData = { days: [], backups: [], items: [] }; }
  }
  // Se il vault e' gia' sbloccato in questa sessione, la timeline usa i dati veri gia' in RAM.
  if (msgVmk || DEMO_PREVIEW) calData.items = buildCalItems();
  if (calState.month == null) calState.month = monthKeyOf(new Date());
}

let calAutoMore = null;

/** Quante voci ha davvero la vista corrente: il tetto si ferma li', mai oltre. */
function timelineTotal() {
  const items = Array.isArray(calData && calData.items) ? calData.items : [];
  const scope = calState.dayScope === 'all' ? 'all' : 'day';
  return scope === 'all' ? items.length : items.filter((it) => it && it.day === calState.selected).length;
}

function calRerender() {
  const root = document.querySelector('[data-cal]');
  if (!root) return;
  root.innerHTML = calendarDynamicHtml(calData, SECTIONS_MAP, { ...calState, activePlayer: msgState.activePlayer }, Date.now())
    + calendarDataScript(calData);
  reapplySearches();
  // T-205b: le voci successive arrivano quando la sentinella entra in vista. Il pulsante resta
  // per chi non ha IntersectionObserver o naviga da tastiera.
  if (calAutoMore) { try { calAutoMore.disconnect(); } catch { /* gia' chiuso */ } calAutoMore = null; }
  calAutoMore = attachAutoMore({
    root,
    onMore: () => {
      calState.timelineLimit = nextTimelineLimit(calState.timelineLimit, timelineTotal());
      calRerender();
    },
  });
  if (calState.selected) {
    const close = root.querySelector('[data-cal-close]');
    if (close && close.focus) close.focus();
    return;
  }
  const wanted = calState.focusKey && root.querySelector('[data-cal-day="' + calState.focusKey + '"]');
  const cell = wanted || root.querySelector('[data-cal-day].is-today') || root.querySelector('[data-cal-day]');
  if (cell && cell.focus) cell.focus();
}

// Timeline del giorno: normalizza le voci vere gia' decifrate in RAM (`msgData`) in righe con `day`
// locale. Nessun dato inventato: una voce senza `at` valido non entra.
// `?demo=1` mostra la fixture: senza righe la vetrina era tutta a zero. Le righe sono
// dichiarate di esempio (banner) e passano dagli stessi campi delle voci reali.
function seedDemoCatalog() {
  const items = fixtureTimeline();
  msgData = {
    ...msgData,
    calls: items.filter((i) => i.kind === 'calls'),
    whatsapp: items.filter((i) => i.kind === 'whatsapp'),
    sms: items.filter((i) => i.kind === 'sms'),
  };
  // In anteprima non esiste un vault cifrato da sbloccare: le righe sono di esempio e il banner
  // lo dichiara. Senza questo il catalogo restava dietro il gate di sblocco e mostrava zero.
  msgState = { ...msgState, unlocked: true };
}

function buildCalItems() {
  const dayOf = (at) => {
    if (at == null || at === '') return null;
    const d = new Date(String(at).replace(' ', 'T'));
    return Number.isNaN(d.getTime()) ? null : toDayKey(d);
  };
  const map = (it, kind) => (it ? {
    id: it.id,
    kind,
    channel: it.channel || (kind === 'calls' ? 'calls' : 'whatsapp'),
    day: dayOf(it.at),
    at: it.at,
    mediaKind: it.mediaKind,
    mediaMime: it.mediaMime,
    mediaName: it.mediaName,
    thread: it.thread,
    sender: it.sender,
    durationMs: it.durationMs,
    sizeBytes: it.sizeBytes,
    hasBlob: !!it.hasBlob,
    body: it.body,
    // T-213b: il verdetto qualita' segue la riga anche nella timeline.
    quality: it.quality || null,
    qualityBytesPerSecond: it.qualityBytesPerSecond || null,
    backupRow: it.backupRow || null,
    manifestEntry: it.manifestEntry || null,
  } : null);
  return [
    ...(Array.isArray(msgData.calls) ? msgData.calls.map((it) => map(it, 'calls')) : []),
    ...(Array.isArray(msgData.whatsapp) ? msgData.whatsapp.map((it) => map(it, 'whatsapp')) : []),
    ...(Array.isArray(msgData.sms) ? msgData.sms.map((it) => map(it, 'sms')) : []),
  ].filter((it) => it && it.day);
}

// Byte necessari per decifrare una voce media (entry del manifest o riga backup).
function mediaEntryFor(item) {
  if (!item) return null;
  if (item.manifestEntry && Array.isArray(item.manifestEntry.chunks) && item.manifestEntry.chunks.length) {
    return item.manifestEntry;
  }
  const r = item.backupRow;
  if (r) {
    return {
      sizeBytes: Number(r.sizeBytes || r.bytes) || 0,
      chunks: Array.isArray(r.chunks) && r.chunks.length ? r.chunks : [r.id],
    };
  }
  return item.manifestEntry || null;
}

function setCalOut(text) {
  const out = document.querySelector('[data-cal-out]');
  if (out) out.textContent = text == null ? '' : String(text);
}

function calHostsRerender() {
  if (document.querySelector('[data-msg-root]')) messagesRerender();
  if (document.querySelector('[data-cal]')) calRerender();
}

function closeCalDialog() {
  const back = calState.focusKey || calState.selected;
  calState.selected = null;
  calState.timelineLimit = 200;
  calRerender();
  const root = document.querySelector('[data-cal]');
  const el = back && root ? root.querySelector('[data-cal-day="' + back + '"]') : null;
  if (el && el.focus) el.focus();
}

function openCalDay(dayKey) {
  if (!dayKey) return;
  calState.selected = dayKey;
  calState.focusKey = dayKey;
  calState.timelineLimit = 200;
  calRerender();
}

function trapFocus(container, e) {
  const items = [...container.querySelectorAll(
    'a[href],button:not([disabled]),input:not([disabled]),select:not([disabled]),textarea:not([disabled]),[tabindex]:not([tabindex="-1"])'
  )].filter((el) => el.offsetParent !== null);
  if (!items.length) return;
  const first = items[0];
  const last = items[items.length - 1];
  if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
  else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
}

async function sha256Hex(bytes) {
  if (!globalThis.crypto || !globalThis.crypto.subtle) return null;
  const digest = await globalThis.crypto.subtle.digest('SHA-256', bytes);
  return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, '0')).join('');
}

function savedNote(saved) {
  if (!saved) return '';
  return saved.mode === 'disk' ? ' · salvato sul disco' : ' · scaricato dal browser';
}

function downloadBlob(blob, name) {  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url; a.download = name; a.rel = 'noopener';
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
}

// Legge il periodo scelto nella toolbar (giorno/settimana/mese/anno/intervallo). Ritorna
// { from, to } oppure null (con il motivo scritto in `[data-cal-out]`).
function resolveCalRange() {
  const freqEl = document.querySelector('[data-cal-freq]');
  const srcEl = document.querySelector('[data-cal-export-source]');
  const typeEl = document.querySelector('[data-cal-export-type]');
  const freq = freqEl ? freqEl.value : 'month';
  const source = srcEl ? srcEl.value : (calState.exportSource || 'all');
  const type = typeEl ? typeEl.value : (calState.exportType || 'all');
  calState.exportSource = source;
  calState.exportType = type;

  let range = null;
  if (freq === 'interval') {
    const fromEl = document.querySelector('[data-cal-from]');
    const toEl = document.querySelector('[data-cal-to]');
    const from = fromEl ? fromEl.value : '';
    const to = toEl ? toEl.value : '';
    if (!isValidDayKey(from) || !isValidDayKey(to) || from > to) {
      setCalOut('intervallo non valido: scegli due date (dal <= al)');
      return null;
    }
    range = { from, to };
  } else {
    range = rangeFor(freq, {
      dayKey: calState.selected || toDayKey(new Date()),
      monthKey: calState.month || monthKeyOf(new Date()),
    });
  }
  if (!range || !range.from || !range.to) {
    setCalOut('periodo non calcolabile');
    return null;
  }
  return range;
}

// Passo 1: prepara la conferma (intervallo scritto + conteggio + dimensione), senza toccare nulla.

function calPrintItems() {
  const items = Array.isArray(calData.items) ? calData.items : [];
  const sel = calState.selected;
  if (sel) return { items: items.filter((it) => String(it.day) === String(sel)), period: String(sel) };
  const days = items.map((it) => it.day).filter(Boolean).sort();
  if (!days.length) return { items, period: 'nessun elemento' };
  const month = String(days[days.length - 1]).slice(0, 7);
  return { items: items.filter((it) => String(it.day || '').startsWith(month)), period: month };
}

function handleCalPrint() {
  const { items, period } = calPrintItems();
  const labels = (SECTIONS_MAP.calendar && SECTIONS_MAP.calendar.labels) || {};
  const html = buildDossierPrintHtml({
    subject: 'Testimone - registro del periodo',
    counterparty: 'Registro personale',
    period,
    items,
    labels,
  });
  const win = window.open('', '_blank');
  if (!win) {
    window.alert(labels.printPopupBlocked || 'finestra di stampa bloccata dal browser: consenti i popup per questo sito');
    return;
  }
  win.document.open();
  win.document.write(html);
  win.document.close();
  win.focus();
  win.print();
}

function prepareZip() {
  if (!msgVmk) { setCalOut('sblocca il vault per scaricare i file originali'); return; }
  const range = resolveCalRange();
  if (!range) return;
  const src = calState.exportSource || 'all';
  const typ = calState.exportType || 'all';
  const items = (Array.isArray(calData.items) ? calData.items : []).filter((it) => it
    && it.hasBlob
    && it.day >= range.from && it.day <= range.to
    && (src === 'all' || it.channel === src)
    && (typ === 'all' || it.mediaKind === typ));
  if (!items.length) { setCalOut('nessun file con blob nel periodo'); return; }
  const total = items.reduce((a, it) => a + (Number(it.sizeBytes) || 0), 0);
  if (total > MAX_MEDIA_BYTES) { setCalOut('periodo oltre 200 MB: restringi l intervallo'); return; }
  calState.zipPending = { range, items, source: src, type: typ };
  calRerender();
}

function cancelZip() {
  calState.zipPending = null;
  calRerender();
}

// Passo 2: decifra in RAM le voci del periodo, le impacchetta in ZIP STORE (byte originali) con
// manifest SHA-256 e le scarica. Nessun plaintext su disco, nessun Object URL persistente.
async function executeZip() {
  const pending = calState.zipPending;
  if (!pending || !msgVmk) return;
  calState.zipPending = null;
  const prog = document.querySelector('[data-cal-progress]');
  const btn = document.querySelector('[data-cal-export]');
  const suffix = (pending.source === 'all' && pending.type === 'all') ? '' : ('-' + pending.source + '-' + pending.type);
  const name = 'testimone-backup-' + pending.range.from + '_' + pending.range.to + suffix + '.zip';
  // T-220b: la destinazione si sceglie ADESSO (il gesto e' ancora valido); si scrive alla fine.
  const target = await pickSaveTarget(name);
  if (target.cancelled) {
    setCalOut('salvataggio annullato: nessun file creato');
    return;
  }
  if (btn) btn.disabled = true;
  if (prog) { prog.hidden = false; prog.value = 0; }
  setCalOut('preparo lo ZIP... 0%');
  const headers = authHeaders({ accept: 'application/octet-stream' });
  try {
    const used = new Set();
    const files = [];
    const entries = [];
    let done = 0;
    for (const it of pending.items) {
      const entry = mediaEntryFor(it);
      if (!entry) continue;
      const bytes = await decryptFile({
        vmk: msgVmk,
        epoch: msgEpoch,
        entry,
        fetchChunkBytes: (cid) => fetchMyBlobBytes(cid, headers),
      });
      let name = safeName(it.mediaName || (it.id + '-' + (it.kind || 'file')));
      if (used.has(name)) {
        const dot = name.lastIndexOf('.');
        name = dot > 0 ? name.slice(0, dot) + '-' + done + name.slice(dot) : name + '-' + done;
      }
      used.add(name);
      files.push({ name, bytes, mtime: Date.now() });
      entries.push({ id: it.id, file: name, bytes: bytes.length, sha256: await sha256Hex(bytes), status: 'verified' });
      done += 1;
      const pct = Math.round((done / pending.items.length) * 100);
      if (prog) prog.value = pct;
      setCalOut('preparo lo ZIP... ' + pct + '% (' + done + '/' + pending.items.length + ')');
    }
    if (!files.length) throw new Error('nessun file decifrabile');
    const manifest = buildManifest({
      from: pending.range.from,
      to: pending.range.to,
      filter: { source: pending.source || 'all', type: pending.type || 'all' },
      entries,
    });
    files.unshift({
      name: 'manifest.json',
      bytes: new TextEncoder().encode(JSON.stringify(manifest, null, 2)),
      mtime: Date.now(),
    });
    // T-220: lo ZIP si scrive in streaming e si verifica pezzo per pezzo (niente terza copia in RAM).
    const declared = files
      .filter((f) => f.name !== 'manifest.json')
      .map((f) => ({ file: f.name, bytes: f.bytes.length, crc: crc32(f.bytes) }));
    const { out: blob, bytes: zipBytes, check } = await zipBlob(files, { declared });
    const saved = await saveBlob(blob, name, target);
    const kb = Math.max(1, Math.round(zipBytes / 1024));
    if (check.ok) {
      setCalOut('ZIP pronto e verificato: ' + files.length + ' file, ' + kb + ' KB, '
        + check.verifiedCount + '/' + check.declaredTotal + ' SHA-256 ok' + savedNote(saved));
    } else {
      setCalOut('ZIP pronto (' + kb + ' KB) con avviso verifica: '
        + (check.reason || ('mismatch=' + check.mismatches + ', extra=' + check.extraFiles)) + savedNote(saved));
    }
  } catch (e) {
    setCalOut('ZIP non riuscito: ' + String((e && e.message) || e));
  } finally {
    if (btn) btn.disabled = false;
    if (prog) setTimeout(() => { prog.hidden = true; }, 1200);
  }
}

// Download del SINGOLO media: decifra in RAM e salva, nessuna conversione.
async function downloadMediaItem(id, btn) {
  if (!msgVmk || !id) return;
  const item = [...msgData.calls, ...msgData.whatsapp, ...msgData.sms].find((x) => x && x.id === id);
  if (!item) return;
  const mediaName = safeName(item.mediaName || (item.id + '.bin'));
  const target = await pickSaveTarget(mediaName, {
    types: [{ description: 'Media originale', accept: { [item.mediaMime || 'application/octet-stream']: ['.' + (mediaName.split('.').pop() || 'bin')] } }],
  });
  if (target.cancelled) { setCalOut('salvataggio annullato'); return; }
  if (btn) btn.disabled = true;
  try {
    const entry = mediaEntryFor(item);
    if (!entry) throw new Error('file non caricato sul cloud');
    if (Number(entry.sizeBytes) > MAX_MEDIA_BYTES) throw new Error('file oltre 200 MB');
    const bytes = await decryptFile({
      vmk: msgVmk,
      epoch: msgEpoch,
      entry,
      fetchChunkBytes: (cid) => fetchMyBlobBytes(cid, authHeaders({ accept: 'application/octet-stream' })),
    });
    const saved = await saveBlob(
      new Blob([bytes], { type: item.mediaMime || 'application/octet-stream' }), mediaName, target,
    );
    setCalOut('scaricato: ' + mediaName + savedNote(saved));
  } catch (e) {
    setCalOut('download non riuscito: ' + String((e && e.message) || e));
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function downloadBackup(id, btn) {
  if (!id) return;
  const backupName = 'testimone-backup-' + id + '.bin';
  const target = await pickSaveTarget(backupName, {
    types: [{ description: 'Backup cifrato', accept: { 'application/octet-stream': ['.bin'] } }],
  });
  if (target.cancelled) return;
  if (btn) btn.disabled = true;
  try {
    const blobEndpoint = (sessionRole !== 'admin' || Boolean(activeAccountScope))
      ? '/api/my/backups/' + encodeURIComponent(id) + '/blob'
      : '/api/backups/' + encodeURIComponent(id) + '/blob';
    const res = await fetch(API_ORIGIN + blobEndpoint, {
      headers: authHeaders(),
      cache: 'no-store',
    });
    if (!res.ok) {
      let why = 'HTTP ' + res.status;
      try { const j = await res.json(); why = (j && (j.reason || j.error)) || why; } catch { /* corpo non JSON */ }
      const out = document.querySelector('[data-cal-out]');
      if (out) out.textContent = 'download non riuscito: ' + why;
      return;
    }
    const blob = await res.blob();
    await saveBlob(blob, backupName, target);
  } catch (e) {
    const out = document.querySelector('[data-cal-out]');
    if (out) out.textContent = 'rete: ' + String((e && e.message) || e);
  } finally {
    if (btn) btn.disabled = false;
  }
}

function wireCalendar() {
  document.addEventListener('click', (e) => {
    const t = e.target;
    if (!t || !t.closest) return;
    const nav = t.closest('[data-cal-nav]');
    if (nav) {
      const dir = nav.getAttribute('data-cal-nav');
      const cur = calState.month || monthKeyOf(new Date());
      if (dir === 'prev') calState.month = shiftMonth(cur, -1);
      else if (dir === 'next') calState.month = shiftMonth(cur, 1);
      else calState.month = monthKeyOf(new Date());
      calState.selected = null;
      calState.focusKey = null;
      calRerender();
      return;
    }
    const day = t.closest('[data-cal-day]');
    if (day) {
      const k = day.getAttribute('data-cal-day');
      calState.focusKey = k;
      calState.selected = calState.selected === k ? null : k;
      calState.timelineLimit = 200;
      calRerender();
      return;
    }
    const filt = t.closest('[data-cal-filter]');
    if (filt) {
      const id = filt.getAttribute('data-cal-filter');
      const types = { ...(calState.types || {}) };
      types[id] = types[id] === false ? true : false;
      calState.types = types;
      calRerender();
      return;
    }
    const close = t.closest('[data-cal-close]');
    if (close) { closeCalDialog(); return; }
    if (t.closest('[data-cal-print]')) { handleCalPrint(); return; }
    const exp = t.closest('[data-cal-export]');
    if (exp) { prepareZip(); return; }
    const zipGo = t.closest('[data-cal-zip-go]');
    if (zipGo) { executeZip(); return; }
    const zipCancel = t.closest('[data-cal-zip-cancel]');
    if (zipCancel) { cancelZip(); return; }
    const dlMedia = t.closest('[data-dl-media]');
    if (dlMedia) { downloadMediaItem(dlMedia.getAttribute('data-dl-media'), dlMedia); return; }
    const dl = t.closest('[data-dl-backup]');
    if (dl) { downloadBackup(dl.getAttribute('data-dl-backup'), dl); return; }
    // Click FUORI dal dialog (sull'overlay): si chiude, come un drawer vero.
    if (t.matches && t.matches('[data-cal-dialog].is-open')) { closeCalDialog(); }
  });
  document.addEventListener('change', (e) => {
    const t = e.target;
    if (!t || !t.matches) return;
    if (t.matches('[data-cal-freq]')) {
      const iv = document.querySelector('[data-cal-interval]');
      if (iv) iv.hidden = t.value !== 'interval';
    } else if (t.matches('[data-cal-export-source]')) {
      calState.exportSource = t.value || 'all';
    } else if (t.matches('[data-cal-export-type]')) {
      calState.exportType = t.value || 'all';
    }
  });
  // Tastiera (ARIA grid): frecce/Home/End/PageUp/PageDown spostano il focus, Enter/Space apre il
  // dettaglio, Escape chiude e restituisce il focus al giorno; dentro il dialog Tab resta intrappolato.
  document.addEventListener('keydown', (e) => {
    const root = document.querySelector('[data-cal]');
    if (!root) return;
    const dialog = root.querySelector('[data-cal-dialog].is-open');
    if (dialog) {
      if (e.key === 'Escape') { e.preventDefault(); closeCalDialog(); return; }
      if (e.key === 'Tab') { trapFocus(dialog, e); return; }
      return;
    }
    const active = document.activeElement;
    const dayBtn = active && active.closest ? active.closest('[data-cal-day]') : null;
    if (!dayBtn) return;
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      openCalDay(dayBtn.getAttribute('data-cal-day'));
      return;
    }
    const keys = ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End', 'PageUp', 'PageDown'];
    if (!keys.includes(e.key)) return;
    e.preventDefault();
    const cur = dayBtn.getAttribute('data-cal-day');
    const next = moveFocus(cur, e.key, { monthKey: calState.month });
    if (!next) return;
    const nextMonth = monthKeyOf(next);
    if (nextMonth && nextMonth !== calState.month) calState.month = nextMonth;
    calState.focusKey = next;
    if (next === cur) return;
    calRerender();
    const el = root.querySelector('[data-cal-day="' + next + '"]');
    if (el && el.focus) el.focus();
  });
}

// ---------------------------------------------------------------------------------------------
// MESSAGGI E CHIAMATE (T7-TER): decifratura zero-knowledge in memoria e playback originale
// ---------------------------------------------------------------------------------------------
function closeActiveMediaPlayer() {
  if (msgState.activePlayer && typeof msgState.activePlayer.revoke === 'function') {
    try { msgState.activePlayer.revoke(); } catch { /* noop */ }
  }
  msgState.activePlayer = null;
  // La barra persistente si spegne con la stessa azione: una sola chiusura per tutti i percorsi.
  playerQueue = createQueue([], 0);
  playerStatus = 'idle';
  releasePlayerUrl();
  playerRender();
}

function lockVaultMemory() {
  closeActiveMediaPlayer();
  clearSavedVaultCode();
  if (msgVmk && typeof msgVmk.fill === 'function') msgVmk.fill(0);
  msgVmk = null;
  msgEpoch = 1;
  msgState = {
    ...msgState,
    unlocked: false,
    unlockError: null,
    activePlayer: null,
  };
  msgData = {
    loading: false,
    error: null,
    noMetadata: false,
    calls: [],
    whatsapp: [],
  sms: [],
    contacts: [],
    manifestFiles: new Map(),
    backupRows: [],
  };
  // La timeline del calendario non puo' mostrare voci senza chiave: si svuota e si ridisegna.
  calData = { days: calData.days, backups: calData.backups, items: [] };
  calState.selected = null;
  calState.zipPending = null;
  if (document.querySelector('[data-cal]')) calRerender();
}

// RICERCA LOCALE (T-222): si filtra il DOM gia' decifrato, non si ri-renderizza a ogni tasto.
// Cosi' il cursore non salta, non si rifa' la rete e la risposta e' immediata. Il testo cercabile
// lo scrive il renderer in `data-search-text` (contenuto, non etichette dei pulsanti).
function applyTextFilter(input, { rows, count, empty }) {
  if (!input) return;
  const tokens = normalizeText(input.value).split(' ').filter(Boolean).slice(0, 8);
  let shown = 0;
  for (const row of document.querySelectorAll(rows)) {
    const hay = row.getAttribute('data-search-text') || normalizeText(row.textContent);
    const ok = tokens.every((t) => hay.indexOf(t) >= 0);
    row.hidden = !ok;
    if (ok) shown += 1;
  }
  const countEl = document.querySelector(count);
  const emptyEl = document.querySelector(empty);
  const used = tokens.length > 0;
  if (countEl) countEl.textContent = used ? `${shown} ${shown === 1 ? 'risultato' : 'risultati'}` : '';
  if (emptyEl) emptyEl.hidden = !used || shown > 0;
  const clearBtn = input.parentElement && input.parentElement.querySelector('[data-msg-search-clear], [data-cal-search-clear]');
  if (clearBtn) clearBtn.hidden = !used;
}

function reapplySearches() {
  const msgInput = document.querySelector('[data-msg-search]');
  if (msgInput) {
    applyTextFilter(msgInput, {
      rows: '[data-msg-row], [data-msg-conv]',
      count: '[data-msg-search-count]',
      empty: '[data-msg-search-empty]',
    });
  }
  const calInput = document.querySelector('[data-cal-search]');
  if (calInput) {
    applyTextFilter(calInput, {
      rows: '[data-cal-dialog] [data-calt-id]',
      count: '[data-cal-search-count]',
      empty: '[data-cal-search-empty]',
    });
  }
}

function messagesRerender() {
  const root = document.querySelector('[data-msg-root]');
  if (!root || !root.parentElement) return;
  root.parentElement.innerHTML = messagesDynamicHtml(msgData, SECTIONS_MAP, msgState);
  reapplySearches();
  scheduleVaultAutoUnlock();
}

function upsertMessagesHubSection(snapshot, sectionObj) {
  const secs = Array.isArray(snapshot.sections)
    ? snapshot.sections.filter((s) => s && s.id !== 'messagesHub')
    : [];
  secs.push(sectionObj);
  return { ...snapshot, sections: secs };
}

async function fetchMyBlobBytes(backupOrChunkId, headers) {
  const res = await fetch(API_ORIGIN + '/api/my/backups/' + encodeURIComponent(backupOrChunkId) + '/blob', {
    headers,
    cache: 'no-store',
  });
  if (!res.ok) {
    let why = 'HTTP ' + res.status;
    try { const j = await res.json(); why = (j && (j.reason || j.error)) || why; } catch { /* corpo non JSON */ }
    throw new Error(why);
  }
  return new Uint8Array(await res.arrayBuffer());
}

function isBackupKind(row, targetKind, prefix) {
  if (!row) return false;
  if (row.kind === targetKind) return true;
  return typeof row.id === 'string' && row.id.startsWith(prefix);
}

// Le righe backup portano il prefisso `m-`/`k-`/`a-`/`f-` davanti al chunk id (contenuto).
// `openChunk` vuole il chunk id SENZA prefisso: passare l'epoch al suo posto fa fallire l'AEAD.
function callTypeLabel(type) {
  const map = {
    INCOMING: 'in entrata', OUTGOING: 'in uscita', MISSED: 'persa',
    REJECTED: 'rifiutata', BLOCKED: 'bloccata', VOICEMAIL: 'segreteria', OTHER: 'chiamata',
  };
  return map[String(type || '').toUpperCase()] || 'chiamata';
}

function chunkIdOfRow(row) {
  const id = row && typeof row.id === 'string' ? row.id : '';
  return /^[kmfa]-/.test(id) ? id.slice(2) : id;
}

function isMediaOrFileRow(row) {
  if (!row) return false;
  if (row.kind === 'media' || row.kind === 'file') return true;
  return typeof row.id === 'string' && row.id.startsWith('f-');
}

function findMediaBackupRow(rows, manifestMap, item) {
  const byId = rows.find((r) => isMediaOrFileRow(r) && r.id === item.id);
  if (byId) return byId;
  if (item.mediaSha256) {
    const bySha = rows.find((r) => isMediaOrFileRow(r) && r.sha256 === item.mediaSha256);
    if (bySha) return bySha;
  }
  if (item.mediaName) {
    const suffix = '-' + item.mediaName;
    const byName = rows.find((r) => isMediaOrFileRow(r) && typeof r.path === 'string' && r.path.endsWith(suffix));
    if (byName) return byName;
  }
  const byPrefix = rows.find((r) => isMediaOrFileRow(r) && typeof r.path === 'string' && r.path.startsWith('media/' + item.id + '-'));
  if (byPrefix) return byPrefix;
  if (manifestMap.has(item.id)) return manifestMap.get(item.id);
  return null;
}

async function loadMessagesFromVault(headers) {
  const listRes = await fetch(API_ORIGIN + '/api/my/backups?limit=2000', { headers, cache: 'no-store' });
  const listJson = await listRes.json().catch(() => null);
  if (!listRes.ok || !listJson || !listJson.ok) {
    throw new Error((listJson && (listJson.reason || listJson.error)) || ('HTTP ' + listRes.status));
  }
  const rows = Array.isArray(listJson.rows) ? listJson.rows : [];
  msgData.backupRows = rows;

  const manifestMap = new Map();
  let metaManifestEntry = null;
  // I media condividono il prefisso m-: i manifest sono i file piccoli.
  const manifestRows = rows.filter((r) => isBackupKind(r, 'manifest', 'm-') && Number(r.bytes || 0) < 65536);
  for (const mf of manifestRows) {
    // I manifest vecchi sono cifrati con chiavi precedenti: si prova il piu' recente e si
    // passa al successivo solo se il tag non torna (mai far fallire l'intero sblocco).
    let doc = null;
    try {
      const mfBytes = await fetchMyBlobBytes(mf.id, headers);
      const mfPlain = await decryptChunk(msgVmk, mfBytes, chunkIdOfRow(mf), msgEpoch);
      doc = JSON.parse(new TextDecoder().decode(mfPlain));
    } catch (e) {
      continue;
    }
    const files = Array.isArray(doc && doc.files) ? doc.files : [];
    for (const f of files) {
      if (!f) continue;
      if (f.kind === 'metadata' && typeof f.path === 'string' && f.path.endsWith('messages.json')) {
        metaManifestEntry = f;
      }
      if (f.id) manifestMap.set(f.id, f);
      if (f.path) manifestMap.set(f.path, f);
      if (f.sha256) manifestMap.set(f.sha256, f);
    }
  }
  msgData.manifestFiles = manifestMap;

  // Le registrazioni dell'app arrivano come file (`f-`) dichiarati `audio` nel manifest:
  // senza questa mappa la scheda Chiamate restava a 0 anche con l'audio nel cloud.
  const audioEntries = Array.from(manifestMap.values())
    .filter((f, i, arr) => f && f.kind === 'audio' && arr.findIndex((x) => x && x.path === f.path) === i);

  const calls = rows
    .filter((r) => isBackupKind(r, 'audio', 'a-'))
    .map((r) => {
      const desc = resolveMediaDescriptor({
        media: true,
        mediaKind: MEDIA_KINDS.AUDIO,
        mediaMime: r.media_mime || null,
        mediaName: r.path || null,
        path: r.path || null,
      });
      const entry = manifestMap.get(r.id) || manifestMap.get(r.path) || null;
      return {
        id: r.id,
        channel: 'calls',
        // Nome, poi numero, poi thread: mai "Chiamata" al posto di un numero che c'e'.
        thread: contactLabel({ contactName: r.contactName, phoneNumber: r.phoneNumber, thread: r.thread }),
        sender: contactLabel({ contactName: r.contactName, phoneNumber: r.phoneNumber, fallback: '' }),
        at: r.startedAtEpochMs || r.creato || null,
        durationMs: Number(r.durationMs) || (entry && Number(entry.durationMs)) || null,
        sizeBytes: Number(r.sizeBytes || r.bytes) || 0,
        mediaKind: desc.kind,
        mediaMime: desc.mime,
        mediaName: r.path || r.id,
        quality: (entry && entry.quality) || r.quality || null,
        qualityBytesPerSecond: Number((entry && entry.qualityBytesPerSecond) || r.qualityBytesPerSecond) || null,
        hasBlob: true,
        backupRow: r,
        manifestEntry: entry,
      };
    });

  const alreadyInCalls = new Set(calls.map((c) => c.mediaName));
  for (const entry of audioEntries) {
    if (alreadyInCalls.has(entry.path)) continue;
    calls.push({
      id: entry.id || entry.path,
      channel: 'calls',
      thread: contactLabel({ contactName: entry.contactName, phoneNumber: entry.phoneNumber, thread: entry.path }),
      sender: contactLabel({ contactName: entry.contactName, phoneNumber: entry.phoneNumber, fallback: '' }),
      at: entry.startedAtEpochMs || null,
      durationMs: Number(entry.durationMs) || null,
      sizeBytes: Number(entry.sizeBytes) || 0,
      mediaKind: MEDIA_KINDS.AUDIO,
      mediaMime: entry.mediaMime || null,
      mediaName: entry.path,
      // T-213b: verdetto misurato sul contenuto, quando l'app lo ha dichiarato nel manifest.
      quality: entry.quality || null,
      qualityBytesPerSecond: Number(entry.qualityBytesPerSecond) || null,
      hasBlob: true,
      backupRow: null,
      manifestEntry: entry,
    });
  }

  const metaRow = rows.find((r) => r && r.kind === 'metadata' && typeof r.path === 'string' && r.path.endsWith('messages.json'));
  let rawMessages = null;
  if (metaManifestEntry) {
    const metaPlain = await decryptFile({
      vmk: msgVmk,
      epoch: msgEpoch,
      entry: metaManifestEntry,
      fetchChunkBytes: (cid) => fetchMyBlobBytes(cid, headers),
    });
    rawMessages = JSON.parse(new TextDecoder().decode(metaPlain));
  } else if (metaRow) {
    const metaBytes = await fetchMyBlobBytes(metaRow.id, headers);
    const metaPlain = await decryptChunk(msgVmk, metaBytes, chunkIdOfRow(metaRow), msgEpoch);
    rawMessages = JSON.parse(new TextDecoder().decode(metaPlain));
  }

  const msgArray = Array.isArray(rawMessages)
    ? rawMessages
    : (rawMessages && Array.isArray(rawMessages.messages) ? rawMessages.messages : []);

  const mappedMessages = msgArray.map((m, idx) => {
    const id = String((m && m.id) || ('msg-' + idx));
    const hasMediaFlag = !!(m && (m.media || m.media_name || m.media_kind || m.media_mime || m.media_sha256));
    const desc = resolveMediaDescriptor({
      media: hasMediaFlag,
      mediaKind: m && m.media_kind,
      mediaMime: m && m.media_mime,
      mediaName: m && m.media_name,
    });
    const matchedBackup = desc.kind !== MEDIA_KINDS.TEXT
      ? findMediaBackupRow(rows, manifestMap, {
        id,
        mediaName: m && m.media_name,
        mediaSha256: m && m.media_sha256,
      })
      : null;
    const manifestEntry = (matchedBackup && matchedBackup.path && manifestMap.get(matchedBackup.path))
      || (m && m.media_sha256 && manifestMap.get(m.media_sha256))
      || (matchedBackup && Array.isArray(matchedBackup.chunks) ? matchedBackup : null);
    return {
      id,
      channel: (m && String(m.kind || '').toUpperCase() === 'SMS') ? 'sms' : 'whatsapp',
      thread: contactLabel({ thread: m && m.thread, sender: m && m.sender }),
      threadKey: (m && m.thread_key) || '',
      sender: (m && m.sender) || '',
      at: (m && (m.sent_at || m.at)) || null,
      body: (m && m.body) || '',
      sizeBytes: Number((matchedBackup && (matchedBackup.sizeBytes || matchedBackup.bytes)) || (m && m.media_bytes)) || 0,
      mediaKind: desc.kind,
      mediaMime: desc.mime,
      mediaName: (m && m.media_name) || '',
      hasBlob: !!(matchedBackup || manifestEntry),
      backupRow: matchedBackup,
      manifestEntry,
    };
  });
  const whatsapp = mappedMessages.filter((m) => m.channel === 'whatsapp');
  const sms = mappedMessages.filter((m) => m.channel === 'sms');

  const metaEntryBySuffix = (suffix) => Array.from(manifestMap.values())
    .find((f) => f && typeof f.path === 'string' && f.path.endsWith(suffix));
  const loadMetaDoc = async (suffix) => {
    const e = metaEntryBySuffix(suffix);
    if (!e) return null;
    try {
      const plain = await decryptFile({
        vmk: msgVmk, epoch: msgEpoch, entry: e,
        fetchChunkBytes: (cid) => fetchMyBlobBytes(cid, headers),
      });
      return JSON.parse(new TextDecoder().decode(plain));
    } catch (err) {
      return null;
    }
  };
  const contactsDoc = await loadMetaDoc('contacts.json');
  const contacts = (contactsDoc && Array.isArray(contactsDoc.contacts) ? contactsDoc.contacts : []).map((c, idx) => ({
    id: 'contact-' + idx,
    channel: 'contacts',
    thread: contactLabel({ contactName: c && c.name, phoneNumber: c && c.number }),
    sender: String((c && c.number) || ''),
    body: (c && c.company) ? String(c.company) : '',
    at: null,
    mediaKind: MEDIA_KINDS.TEXT,
    sizeBytes: 0,
    hasBlob: false,
  }));
  const groupsDoc = await loadMetaDoc('groups.json');
  const groupList = (groupsDoc && Array.isArray(groupsDoc.groups) ? groupsDoc.groups : [])
    .filter((g) => g && g.id);
  const groupById = new Map(groupList.map((g) => [String(g.id), g]));
  const groupByThread = new Map();
  for (const link of (groupsDoc && Array.isArray(groupsDoc.members) ? groupsDoc.members : [])) {
    if (link && link.threadKey && link.groupId) groupByThread.set(String(link.threadKey), String(link.groupId));
  }
  for (const it of whatsapp) {
    const gid = groupByThread.get(String(it.threadKey || ''));
    const g = gid ? groupById.get(gid) : null;
    if (g) it.group = { id: String(g.id), kind: String(g.kind || 'custom'), name: String(g.name || '') };
  }
  // Le chiamate non hanno threadKey: si agganciano al gruppo della chat con lo stesso titolo.
  // Senza corrispondenza restano "senza gruppo" (visibili solo in Tutti), mai etichettate a caso.
  const titleKey = (v) => String(v || '').trim().toLowerCase();
  const groupByTitle = new Map();
  for (const it of whatsapp) {
    if (it.group) groupByTitle.set(titleKey(it.thread), it.group);
  }
  for (const it of calls) {
    const g = groupByTitle.get(titleKey(it.thread));
    if (g) it.group = g;
  }

  const callLogDoc = await loadMetaDoc('calllog.json');
  const logCalls = (callLogDoc && Array.isArray(callLogDoc.calls) ? callLogDoc.calls : []).map((c, idx) => ({
    id: 'logcall-' + idx,
    channel: 'calls',
    thread: contactLabel({ contactName: c && c.name, phoneNumber: c && c.number }),
    sender: String((c && c.number) || ''),
    body: callTypeLabel(c && c.type),
    at: (c && c.atEpochMs) ? Number(c.atEpochMs) : null,
    durationMs: (c && c.durationSec) ? Number(c.durationSec) * 1000 : null,
    mediaKind: MEDIA_KINDS.TEXT,
    sizeBytes: 0,
    hasBlob: false,
  }));
  const seenCalls = new Set(calls.map((c) => String(c.thread) + '|' + String(c.at)));
  for (const lc of logCalls) {
    const k = String(lc.thread) + '|' + String(lc.at);
    if (!seenCalls.has(k)) { seenCalls.add(k); calls.push(lc); }
  }
  // Anche le voci del registro chiamate (aggiunte dopo) prendono il gruppo della chat omonima.
  for (const it of calls) {
    if (it.group) continue;
    const g = groupByTitle.get(titleKey(it.thread));
    if (g) it.group = g;
  }

  msgData = {
    ...msgData,
    loading: false,
    error: null,
    noMetadata: !metaRow && !metaManifestEntry,
    calls,
    whatsapp,
    contacts,
    groups: groupList,
  };
}

async function enrichMessagesSection(snapshot, headers) {
  if (!msgVmk) {
    return upsertMessagesHubSection(snapshot, {
      id: 'messagesHub',
      status: 'ok',
      source: 'GET /api/my/backups (audio + metadata + media decifrati solo in RAM)',
      generatedAt: new Date().toISOString(),
      data: msgData,
    });
  }
  try {
    await loadMessagesFromVault(headers);
    return upsertMessagesHubSection(snapshot, {
      id: 'messagesHub',
      status: 'ok',
      source: 'GET /api/my/backups (audio + metadata + media decifrati solo in RAM)',
      generatedAt: new Date().toISOString(),
      data: msgData,
    });
  } catch (e) {
    msgData = { ...msgData, loading: false, error: 'Errore decifratura/rete: ' + String((e && e.message) || e) };
    return upsertMessagesHubSection(snapshot, {
      id: 'messagesHub',
      status: 'unavailable',
      reason: msgData.error,
      source: 'GET /api/my/backups',
      data: msgData,
    });
  }
}

// Il vault si sblocca da solo sul dispositivo dell'admin: il codice resta solo in questo browser
// (localStorage) e viene rimosso con "Blocca e cancella chiave".
const VAULT_CODE_KEY = 'testimone.vault.code';
let autoUnlockTried = false;

function readSavedVaultCode() {
  try { return localStorage.getItem(VAULT_CODE_KEY) || ''; } catch (e) { return ''; }
}

function saveVaultCode(code) {
  try { localStorage.setItem(VAULT_CODE_KEY, String(code)); } catch (e) { /* storage negato */ }
}

function clearSavedVaultCode() {
  try { localStorage.removeItem(VAULT_CODE_KEY); } catch (e) { /* storage negato */ }
}

function scheduleVaultAutoUnlock() {
  if (autoUnlockTried || msgState.unlocked) return;
  const code = readSavedVaultCode();
  if (!code) return;
  autoUnlockTried = true;
  setTimeout(() => {
    if (!msgState.unlocked) handleUnlockVault(code);
  }, 50);
}

async function handleUnlockVault(explicitCode) {
  const fromStore = explicitCode != null && String(explicitCode).trim() !== '';
  const input = document.querySelector('[data-msg-root] input[name="recoveryCode"]');
  const code = fromStore ? String(explicitCode) : (input ? input.value : '');
  if (!code || !code.trim()) {
    msgState.unlockError = 'Inserisci il codice di recupero per sbloccare il vault.';
    messagesRerender();
    return;
  }
  const headers = authHeaders({ accept: 'application/json' });
  try {
    const listRes = await fetch(API_ORIGIN + '/api/my/backups?limit=2000', { headers, cache: 'no-store' });
    const listJson = await listRes.json().catch(() => null);
    if (!listRes.ok || !listJson || !listJson.ok) {
      throw new Error((listJson && (listJson.reason || listJson.error)) || ('HTTP ' + listRes.status));
    }
    const rows = Array.isArray(listJson.rows) ? listJson.rows : [];
    let keyRow = rows.find((r) => isBackupKind(r, 'keyfile', 'k-'));
    if (!keyRow) {
      // Con migliaia di media il keyfile esce dalle prime 500 righe: lo si chiede a parte.
      const keyRes = await fetch(API_ORIGIN + '/api/my/backups?keyfile=1', { headers, cache: 'no-store' });
      const keyJson = await keyRes.json().catch(() => null);
      const keyRows = (keyJson && Array.isArray(keyJson.rows)) ? keyJson.rows : [];
      keyRow = keyRows[0];
    }
    if (!keyRow) throw new Error('keyfile non trovato nel cloud');
    const keyBytes = await fetchMyBlobBytes(keyRow.id, headers);
    const unlocked = await unlockVmk(keyBytes, code);
    msgVmk = unlocked.vmk;
    msgEpoch = unlocked.epoch;
    msgState.unlocked = true;
    msgState.unlockError = null;
    saveVaultCode(code);
    autoUnlockTried = true;
    msgData.loading = true;
    messagesRerender();
    await loadMessagesFromVault(headers);
    messagesRerender();
    // La timeline del calendario usa le stesse voci decifrate in RAM: si aggiorna subito.
    calData.items = buildCalItems();
    if (document.querySelector('[data-cal]')) calRerender();
  } catch (e) {
    msgState.unlocked = false;
    msgState.unlockError = String((e && e.message) || e);
    if (fromStore) clearSavedVaultCode();
    messagesRerender();
  }
}

// ---------------------------------------------------------------------------------------------
// PLAYER PERSISTENTE, SELEZIONE MULTIPLA, AUTENTICITA' DEL MEDIA
// Una sola barra e un solo media element (`#playerhost`): il re-render della barra non interrompe
// la riproduzione. L'app fa lo stesso con `TrackPlayerState` (VaultScreen.kt:1430).
// ---------------------------------------------------------------------------------------------
let playerQueue = createQueue([], 0);
let playerStatus = 'idle';
let playerSpeed = 1;
let playerUrl = null;
let playerBound = false;
let selectedIds = new Set();
let selection = createSelection({ items: [] });
const mediaAuth = new Map();

function allMediaItems() {
  return [...msgData.calls, ...msgData.whatsapp, ...msgData.sms].filter(Boolean);
}

function queueItemOf(it) {
  const entry = mediaEntryFor(it);
  const bytes = Number(it.sizeBytes) || Number(entry && entry.sizeBytes) || 0;
  const dur = it.durationMs ? Math.round(Number(it.durationMs) / 1000) + 's' : '';
  return {
    id: it.id,
    title: it.thread || it.sender || it.mediaName || it.id,
    subtitle: [it.mediaKind || 'media', dur, bytes ? Math.round(bytes / 1024) + ' KB' : ''].filter(Boolean).join(' · '),
    kind: it.mediaKind,
    mime: it.mediaMime,
    bytes,
    entry,
  };
}

function playableItems() {
  return allMediaItems()
    .filter((it) => it && it.hasBlob && it.mediaKind && it.mediaKind !== MEDIA_KINDS.TEXT)
    .map(queueItemOf)
    .filter((it) => it.entry);
}

function ensurePlayerHost() {
  const host = el('playerhost');
  const bar = el('playerbar');
  if (!host || !bar) return null;
  let media = host.querySelector('[data-player-media]');
  if (!media) {
    media = document.createElement('audio');
    media.setAttribute('data-player-media', '');
    media.preload = 'metadata';
    host.insertBefore(media, bar);
  }
  media.onended = () => playerNext(true);
  media.ontimeupdate = () => playerRender();
  media.onplay = () => { playerStatus = 'playing'; playerRender(); };
  media.onpause = () => { if (playerStatus !== 'loading') { playerStatus = 'paused'; playerRender(); } };
  if (!playerBound) {
    playerBarBind(bar, {
      onPlay: () => playerToggle(),
      onPause: () => playerToggle(),
      onNext: () => playerNext(false),
      onPrev: () => playerPrev(),
      onSeek: (ms) => { if (media.duration) media.currentTime = ms / 1000; },
      onSpeed: () => playerCycleSpeed(),
      onClose: () => closeActiveMediaPlayer(),
      onDownload: () => { const it = playerQueue.current(); if (it) downloadMediaItem(it.id); },
    });
    playerBound = true;
  }
  return media;
}

function playerRender() {
  const host = el('playerhost');
  const bar = el('playerbar');
  if (!host || !bar) return;
  const media = host.querySelector('[data-player-media]');
  const it = playerQueue.current();
  const html = playerBarHtml({
    status: playerStatus,
    item: it,
    positionMs: media && Number.isFinite(media.currentTime) ? media.currentTime * 1000 : 0,
    durationMs: media && Number.isFinite(media.duration) ? media.duration * 1000 : 0,
    speed: playerSpeed,
    queue: { index: playerQueue.index, size: playerQueue.size },
  });
  bar.innerHTML = html;
  host.hidden = !html;
  document.body.dataset.player = html ? 'on' : 'off';
  markPlayingRow(it ? it.id : null);
}

function markPlayingRow(id) {
  document.querySelectorAll('[data-media-row]').forEach((row) => {
    const on = id && row.getAttribute('data-media-id') === id;
    row.classList.toggle('is-playing', Boolean(on));
  });
}

function releasePlayerUrl() {
  if (playerUrl) {
    try { URL.revokeObjectURL(playerUrl); } catch { /* gia' revocato */ }
    playerUrl = null;
  }
  const media = document.querySelector('[data-player-media]');
  if (media) {
    try { media.pause(); } catch { /* niente in riproduzione */ }
    media.removeAttribute('src');
    try { media.load(); } catch { /* noop */ }
  }
}

function playerBadge(id, verdict) {
  const row = document.querySelector(`[data-media-row][data-media-id="${CSS.escape(String(id))}"]`);
  if (!row) return;
  let badge = row.querySelector('[data-media-auth]');
  if (!badge) {
    badge = document.createElement('span');
    badge.setAttribute('data-media-auth', '');
    badge.className = 'chip medauth';
    const acts = row.querySelector('.caltacts');
    (acts || row).appendChild(badge);
  }
  badge.textContent = verdict;
  badge.setAttribute('data-verdict', verdict);
  badge.title = describeVerdict(verdict);
}

async function playerLoad({ autoplay = true } = {}) {
  const it = playerQueue.current();
  if (!it) { playerStatus = 'idle'; playerRender(); return; }
  const media = ensurePlayerHost();
  if (!msgVmk) { playerStatus = 'locked'; playerRender(); return; }
  releasePlayerUrl();
  playerStatus = 'loading';
  playerRender();
  try {
    const headers = authHeaders({ accept: 'application/octet-stream' });
    const loaded = await loadDecryptedMedia({
      vmk: msgVmk,
      epoch: msgEpoch,
      entry: it.entry,
      mime: it.mime || 'application/octet-stream',
      kind: it.kind,
      fetchChunkBytes: (cid) => fetchMyBlobBytes(cid, headers),
    });
    playerUrl = loaded.url;
    // Sonda: byte non bastano, si misura durata e segnale sul file decifrato.
    let probe = { decodable: false, durationMs: null, rms: null, nearEmptyRatio: null };
    try {
      const blob = await (await fetch(loaded.url)).blob();
      probe = await probeMediaBlob(blob);
    } catch { /* sonda non disponibile: resta unknown, mai ok dedotto */ }
    const verdict = classifyMedia({
      bytes: loaded.bytes,
      durationMs: probe.durationMs,
      rms: probe.rms,
      nearEmptyRatio: probe.nearEmptyRatio,
      kind: loaded.kind,
      decodable: probe.decodable,
      probed: Boolean(probe.decodable),
    }).verdict;
    mediaAuth.set(it.id, verdict);
    playerBadge(it.id, verdict);
    msgState.activePlayer = { id: it.id, kind: loaded.kind, mime: loaded.mime };
    if (media) {
      media.src = loaded.url;
      media.playbackRate = playerSpeed;
      if (autoplay) {
        try { await media.play(); playerStatus = 'playing'; } catch { playerStatus = 'paused'; }
      } else {
        playerStatus = 'paused';
      }
    } else {
      playerStatus = 'paused';
    }
  } catch (e) {
    const code = String((e && e.code) || '');
    playerStatus = code === 'media_too_large' || code === 'audio_too_large' ? 'too_large'
      : (code === 'unsafe_document_mime' ? 'unsupported' : 'error');
  }
  playerRender();
  calHostsRerender();
}

function playerStart(id, { autoplay = true } = {}) {
  const items = playableItems();
  if (!items.length) return;
  const idx = Math.max(0, items.findIndex((it) => it.id === id));
  playerQueue = createQueue(items, idx);
  return playerLoad({ autoplay });
}

function playerToggle() {
  const media = document.querySelector('[data-player-media]');
  if (!media || !playerUrl) { playerLoad({ autoplay: true }); return; }
  if (media.paused) { media.play().catch(() => {}); } else { media.pause(); }
}

function playerNext(auto = false) {
  const nxt = playerQueue.next();
  if (!nxt) {
    if (auto) { playerStatus = 'paused'; playerRender(); }
    return;
  }
  return playerLoad({ autoplay: true });
}

function playerPrev() {
  if (!playerQueue.hasPrev) return;
  playerQueue.prev();
  return playerLoad({ autoplay: true });
}

function playerCycleSpeed() {
  const steps = [1, 1.25, 1.5, 2, 0.75];
  const i = steps.indexOf(playerSpeed);
  playerSpeed = steps[(i + 1) % steps.length];
  const media = document.querySelector('[data-player-media]');
  if (media) media.playbackRate = playerSpeed;
  playerRender();
}

// --- selezione multipla ---------------------------------------------------------------------
function selectionRender() {
  const bar = el('selectionbar');
  if (!bar) return;
  const labels = (SECTIONS_MAP.calendarView && SECTIONS_MAP.calendarView.labels) || {};
  const s = selection.summary();
  if (!s.count) { bar.hidden = true; bar.innerHTML = ''; return; }
  bar.hidden = false;
  bar.innerHTML = `<span class="sb-count" data-selection-count>${escapeHtml(s.label)}</span>`
    + `<button type="button" class="sb-btn" data-selection-play${selection.canPlay() ? '' : ' disabled'}>${escapeHtml(labels.selectionPlay || 'Riproduci selezione')}</button>`
    + `<button type="button" class="sb-btn" data-selection-zip>${escapeHtml(labels.selectionZip || 'Scarica ZIP')}</button>`
    + `<button type="button" class="sb-btn" data-selection-clear>${escapeHtml(labels.selectionClear || 'Annulla')}</button>`;
}

function selectionSync() {
  selection = createSelection({ items: playableItems(), maxBytes: MAX_MEDIA_BYTES });
  // La selezione sopravvive al re-render: si riapplicano gli id ancora esistenti.
  for (const id of selectedIds) selection.add(id);
  selectedIds = new Set(selection.ids());
  document.querySelectorAll('[data-media-row]').forEach((row) => {
    row.classList.toggle('is-selected', selection.has(row.getAttribute('data-media-id')));
    const box = row.querySelector('[data-media-select]');
    if (box) box.checked = selection.has(row.getAttribute('data-media-id'));
  });
  selectionRender();
}

function selectionToggle(id) {
  const r = selection.toggle(id);
  if (!r.ok && r.reason) {
    const labels = (SECTIONS_MAP.calendarView && SECTIONS_MAP.calendarView.labels) || {};
    setCalOut(r.reason === 'selection_over_limit'
      ? (labels.selectionOverLimit || 'troppi byte selezionati') : 'limite di voci raggiunto');
  }
  selectedIds = new Set(selection.ids());
  selectionSync();
}

async function selectionZip() {
  const items = selection.items();
  if (!items.length || !msgVmk) return;
  const bar = el('selectionbar');
  const labels = (SECTIONS_MAP.calendarView && SECTIONS_MAP.calendarView.labels) || {};
  const countEl = bar && bar.querySelector('[data-selection-count]');
  const btn = bar && bar.querySelector('[data-selection-zip]');
  const zipName = 'testimone-selezione-' + Date.now() + '.zip';
  const target = await pickSaveTarget(zipName);
  if (target.cancelled) {
    if (countEl) countEl.textContent = 'salvataggio annullato';
    return;
  }
  if (btn) btn.disabled = true;
  const headers = authHeaders({ accept: 'application/octet-stream' });
  try {
    const used = new Set();
    const files = [];
    const entries = [];
    let done = 0;
    for (const it of items) {
      if (countEl) countEl.textContent = `${labels.selectionRunning || 'preparo lo ZIP'} ${done}/${items.length}`;
      const bytes = await decryptFile({
        vmk: msgVmk,
        epoch: msgEpoch,
        entry: it.entry,
        fetchChunkBytes: (cid) => fetchMyBlobBytes(cid, headers),
      });
      let name = safeName(it.title + '-' + it.id + (it.kind === 'video' ? '.mp4' : '.m4a'));
      if (used.has(name)) name = name.replace(/(\.[^.]+)$/, '-' + done + '$1');
      used.add(name);
      files.push({ name, bytes, mtime: Date.now() });
      entries.push({ id: it.id, file: name, bytes: bytes.length, sha256: await sha256Hex(bytes), status: 'verified' });
      done += 1;
    }
    const manifest = buildManifest({ from: null, to: null, filter: { source: 'selection', type: 'all' }, entries });
    files.unshift({ name: 'manifest.json', bytes: new TextEncoder().encode(JSON.stringify(manifest, null, 2)), mtime: Date.now() });
    const declared = files
      .filter((f) => f.name !== 'manifest.json')
      .map((f) => ({ file: f.name, bytes: f.bytes.length, crc: crc32(f.bytes) }));
    const { out: blob, check } = await zipBlob(files, { declared });
    const saved = await saveBlob(blob, zipName, target);
    if (countEl) {
      countEl.textContent = (check.ok
        ? `${labels.selectionReady || 'ZIP pronto'}: ${check.verifiedCount}/${check.declaredTotal}`
        : `${labels.selectionWarn || 'ZIP con avviso'}: ${check.reason || 'verifica parziale'}`) + savedNote(saved);
    }
  } catch (e) {
    if (countEl) countEl.textContent = (labels.selectionError || 'ZIP non riuscito') + ': ' + String((e && e.message) || e);
  } finally {
    if (btn) btn.disabled = false;
    setTimeout(() => selectionRender(), 1500);
  }
}

function selectionPlay() {
  const first = selection.items().find((it) => it.kind === 'audio' || it.kind === 'video');
  if (first) playerStart(first.id, { autoplay: true });
}

// --- verifica strutturata dei media del giorno -------------------------------------------------
async function verifyDayMedia() {
  const rows = [...document.querySelectorAll('[data-media-row]')];
  if (!rows.length) { setCalOut('nessun media da verificare in questo giorno'); return; }
  if (!msgVmk) { setCalOut('sblocca il vault per verificare i media'); return; }
  const headers = authHeaders({ accept: 'application/octet-stream' });
  const verdicts = [];
  for (const row of rows) {
    const id = row.getAttribute('data-media-id');
    const it = allMediaItems().find((x) => x && x.id === id);
    if (!it) continue;
    let verdict = mediaAuth.get(id);
    if (!verdict) {
      try {
        const entry = mediaEntryFor(it);
        const loaded = await loadDecryptedMedia({
          vmk: msgVmk, epoch: msgEpoch, entry, mime: it.mediaMime || 'application/octet-stream',
          kind: it.mediaKind, fetchChunkBytes: (cid) => fetchMyBlobBytes(cid, headers),
        });
        const blob = await (await fetch(loaded.url)).blob();
        const probe = await probeMediaBlob(blob);
        verdict = classifyMedia({
          bytes: loaded.bytes, durationMs: probe.durationMs, rms: probe.rms,
          nearEmptyRatio: probe.nearEmptyRatio, kind: loaded.kind,
          decodable: probe.decodable, probed: Boolean(probe.decodable),
        }).verdict;
        loaded.revoke();
      } catch (e) {
        verdict = String((e && e.code) === 'media_too_large' ? MEDIA_VERDICTS.UNKNOWN : MEDIA_VERDICTS.UNDECODABLE);
      }
      mediaAuth.set(id, verdict);
    }
    playerBadge(id, verdict);
    verdicts.push(verdict);
  }
  const sum = summarizeVerdicts(verdicts);
  setCalOut(`verifica media: ${sum.label}`
    + (sum.failed ? ` — ${sum.failed} non verificati (${Object.entries(sum.counts).filter(([k]) => k !== 'ok').map(([k, v]) => k + ':' + v).join(', ')})` : ''));
}

async function handlePlayMessageMedia(itemId) {
  return playerStart(itemId, { autoplay: true });
}

function wireMessages() {
  document.addEventListener('click', (e) => {
    const t = e.target;
    if (!t || !t.closest) return;
    if (t.closest('[data-vault-unlock-btn]')) {
      handleUnlockVault();
      return;
    }
    if (t.closest('[data-vault-lock]')) {
      lockVaultMemory();
      messagesRerender();
      return;
    }
    const scopeBtn = t.closest('[data-cal-scope]');
    if (scopeBtn) {
      calState.dayScope = scopeBtn.getAttribute('data-cal-scope') === 'all' ? 'all' : 'day';
      calState.timelineLimit = 200;
      calRerender();
      return;
    }
    const caltMore = t.closest('[data-calt-more]');
    if (caltMore) {
      calState.timelineLimit = nextTimelineLimit(calState.timelineLimit, timelineTotal());
      calRerender();
      return;
    }
    const mediaMore = t.closest('[data-msg-media-more]');
    if (mediaMore) {
      msgState.mediaLimit = (Number(msgState.mediaLimit) || 200) + 200;
      messagesRerender();
      return;
    }
    const clearThread = t.closest('[data-msg-clear-thread]');
    if (clearThread) {
      msgState.thread = null;
      messagesRerender();
      return;
    }
    const openConv = t.closest('[data-msg-open-conv]');
    if (openConv) {
      msgState.channel = 'whatsapp';
      msgState.thread = openConv.getAttribute('data-msg-open-conv') || null;
      messagesRerender();
      return;
    }
    const grpBtn = t.closest('[data-msg-group]');
    if (grpBtn) {
      msgState.group = grpBtn.getAttribute('data-msg-group') || 'all';
      messagesRerender();
      return;
    }
    const chBtn = t.closest('[data-msg-channel]');
    if (chBtn) {
      const nextCh = chBtn.getAttribute('data-msg-channel');
      if (nextCh && nextCh !== msgState.channel) {
        closeActiveMediaPlayer();
        msgState.channel = nextCh;
        messagesRerender();
      }
      return;
    }
    const fltBtn = t.closest('[data-msg-filter]');
    if (fltBtn) {
      const fId = fltBtn.getAttribute('data-msg-filter');
      const chId = fltBtn.getAttribute('data-msg-filter-channel') || msgState.channel;
      closeActiveMediaPlayer();
      msgState.filters = { ...msgState.filters, [chId]: fId };
      messagesRerender();
      return;
    }
    const playBtn = t.closest('[data-msg-play]');
    // I bottoni con `data-media-play` sono gestiti dal player persistente (init): non si duplica.
    if (playBtn && !playBtn.hasAttribute('data-media-play')) {
      handlePlayMessageMedia(playBtn.getAttribute('data-msg-play'));
      return;
    }
    const closeBtn = t.closest('[data-msg-close]');
    if (closeBtn) {
      closeActiveMediaPlayer();
      calHostsRerender();
    }
  });
}

// Ricerca locale: un solo listener delegato per i due campi (messaggi e dettaglio giorno).
function wireSearch() {
  document.addEventListener('input', (e) => {
    const t = e.target;
    if (!t || !t.matches) return;
    if (t.matches('[data-msg-search]')) {
      msgState.q = t.value;
      applyTextFilter(t, { rows: '[data-msg-row], [data-msg-conv]', count: '[data-msg-search-count]', empty: '[data-msg-search-empty]' });
    } else if (t.matches('[data-cal-search]')) {
      calState.calQuery = t.value;
      applyTextFilter(t, { rows: '[data-cal-dialog] [data-calt-id]', count: '[data-cal-search-count]', empty: '[data-cal-search-empty]' });
    }
  });
  document.addEventListener('keydown', (e) => {
    const t = e.target;
    if (!t || !t.matches || e.key !== 'Escape') return;
    if (!t.matches('[data-msg-search], [data-cal-search]')) return;
    t.value = '';
    if (t.matches('[data-msg-search]')) msgState.q = '';
    else calState.calQuery = '';
    t.dispatchEvent(new Event('input', { bubbles: true }));
  });
  document.addEventListener('click', (e) => {
    const t = e.target;
    if (!t || !t.closest) return;
    const clear = t.closest('[data-msg-search-clear], [data-cal-search-clear]');
    if (!clear) return;
    const input = clear.parentElement && clear.parentElement.querySelector('input[type="search"]');
    if (!input) return;
    input.value = '';
    input.dispatchEvent(new Event('input', { bubbles: true }));
    if (input.focus) input.focus();
  });
}

function init() {
  session = loadSession();
  sessionRole = loadRole();
  activeAccountScope = sessionRole === 'admin' ? loadAccountScope() : null;
  profile = loadProfile();
  wireCalendar();
  wireMessages();
  wireSearch();
  document.addEventListener('change', (e) => {
    const sel = e.target && e.target.matches ? (e.target.matches('[data-account-switch]') ? e.target : null) : null;
    if (!sel) return;
    switchAdminAccountScope(sel.value);
  });
  document.addEventListener('click', (e) => {
    const buy = e.target && e.target.closest ? e.target.closest('[data-buy-plan]') : null;
    if (!buy) return;
    e.preventDefault();
    startPurchaseFlow(buy.getAttribute('data-buy-plan'));
  });
  wireTabScroll();
  if (DEMO_PREVIEW) seedDemoCatalog();
  if (session || DEMO_PREVIEW) {
    startPanel();
    if (session) tryResumePurchase();
  } else {
    showLogin('');
  }
  // Player persistente, selezione multipla e verifica dei media: un solo punto di ascolto.
  document.addEventListener('click', (e) => {
    const t = e.target;
    if (!t || !t.closest) return;
    const play = t.closest('[data-media-play]');
    if (play) { e.preventDefault(); playerStart(play.getAttribute('data-media-play')); return; }
    const dl = t.closest('[data-media-download]');
    if (dl) { e.preventDefault(); downloadMediaItem(dl.getAttribute('data-media-download'), dl); return; }
    if (t.closest('[data-selection-zip]')) { selectionZip(); return; }
    if (t.closest('[data-selection-clear]')) { selection.clear(); selectedIds = new Set(); selectionSync(); return; }
    if (t.closest('[data-selection-play]')) { selectionPlay(); return; }
    if (t.closest('[data-verify-media]')) { verifyDayMedia(); return; }
  });
  document.addEventListener('change', (e) => {
    const box = e.target;
    if (box && box.matches && box.matches('[data-media-select]')) {
      selectionToggle(box.getAttribute('data-media-select'));
    }
  });
  document.addEventListener('keydown', (e) => {
    const action = keyToAction(e.key, {
      hasNext: playerQueue.hasNext, hasPrev: playerQueue.hasPrev, target: e.target,
    });
    if (!action || playerStatus === 'idle') return;
    const media = document.querySelector('[data-player-media]');
    if (action === 'toggle') { e.preventDefault(); playerToggle(); }
    else if (action === 'next') { e.preventDefault(); playerNext(false); }
    else if (action === 'prev') { e.preventDefault(); playerPrev(); }
    else if (action === 'seek-forward') { e.preventDefault(); if (media) media.currentTime = Math.min(media.duration || 0, media.currentTime + 10); }
    else if (action === 'seek-back') { e.preventDefault(); if (media) media.currentTime = Math.max(0, media.currentTime - 10); }
    else if (action === 'close') { e.preventDefault(); closeActiveMediaPlayer(); }
  });
}
init();
document.addEventListener('visibilitychange', () => { if (!document.hidden && panelStarted) refresh(); });
