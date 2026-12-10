// MOTORE di render (regola 48): costruisce l'HTML dalla MAPPA + dai dati. PURA (nessun DOM):
// app.js si limita a scrivere le stringhe nel documento, cosi' il render e' testabile in Node.
//
// Adatta il pattern "registro di renderer per tipo" di Home Assistant (create-card-element:
// un registro `type -> elemento`, il tipo sconosciuto mostra un blocco ESPLICITO - mai silenzio).
//
// Onesta': una sezione dichiarata ma assente nello snapshot compare lo stesso, `unknown` col motivo.

import { staleInfo, humanAge, clockTime, fmtNum, THRESHOLDS } from './format.mjs';
import { sectionStatus, kpiLevel, pageHealth } from './health.mjs';
import { iconSvg } from './icons.mjs';
import { haystackOf } from './search.mjs';
import { contactLabel } from './contact-label.mjs';
// T-213b: stesso verdetto dell'app davanti allo stesso file (silenzio, troncato, non misurato).
import { mediaQualityOf } from './media-quality.mjs';
import { SECTIONS_MAP, orderedSections, tabDef } from './sections.mjs';
import { defaultTabId, normalizeTab, tabEntries, tabCounts, renderTabNav, visibleTabIds } from './tabs.mjs';
// Motore dei filtri/KPI del Bug Monitor e normalizzatore del registro di governance: PURI e condivisi
// con il client (regola 71: la regola che il test verifica e' la stessa che il browser applica).
import {
  bugEventFilterFields, bugKpis, bugHasDetail, bugEventType, bugPseudonym, bugEventTiming, bugUserLogEvents,
} from './bug-monitor.mjs';
import { normalizeGovernance } from './governance.mjs';
// MOTORE del calendario (puro, condiviso col client: la regola che il test verifica e' la stessa che
// il browser applica). `calendarize` vendorizzato e' l'unico pezzo rubato (MIT, 202 B).
import {
  MONTHS_IT, buildMonth, monthKeyOf, nowDayKey, dayBadges, dayDetail, fmtDuration, daySummary,
  rovingTabIndex,
} from './calendar.mjs';
import { MEDIA_KINDS, resolveMediaDescriptor } from './media-kinds.mjs';

export const BADGE = { ok: 'ok', warn: 'attenzione', critical: 'critico', unknown: 'non so' };

// Pill di stato: icona + parola (mai solo colore), nomi icona dalla mappa (`badgeIcons`).
export function statusPill(level, map = SECTIONS_MAP, text = null) {
  const lvl = BADGE[level] ? level : 'unknown';
  const icon = (map && map.badgeIcons && map.badgeIcons[lvl]) || 'circle-help';
  return `<span class="badge pill ${lvl}">${iconSvg(icon)}<span>${esc(text || BADGE[lvl])}</span></span>`;
}

// Redazione dei SEGRETI Stripe (difesa in profondita', regole 36/39): un token che finisse in un campo
// libero (motivo, evidenza, nota) non deve MAI arrivare alla pagina. Il motore gia' redige il report:
// qui si chiude la seconda porta, perche' l'HTML e' la superficie piu' visibile.
const SECRET_TOKEN = /\b(sk|rk)_(live|test)_[A-Za-z0-9]+/g;
const WEBHOOK_TOKEN = /\bwhsec_[A-Za-z0-9]+/g;

export function redactSecrets(value) {
  return String(value == null ? '' : value)
    .replace(SECRET_TOKEN, (_m, p, mode) => p + '_' + mode + '_***')
    .replace(WEBHOOK_TOKEN, 'whsec_***');
}

export const esc = (v) => redactSecrets(v)
  .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

// Un URL cliccabile o `null` (dichiarato). Gli schemi ammessi arrivano dalla MAPPA (`projectsView`):
// il render non costruisce mai un link con uno schema non previsto (es. javascript:). PURA.
export function safeHttpUrl(value, schemes) {
  if (typeof value !== 'string') return null;
  const s = value.trim();
  if (!s) return null;
  const allowed = Array.isArray(schemes) && schemes.length ? schemes : ['http:', 'https:'];
  try {
    const parsed = new URL(s);
    return allowed.includes(parsed.protocol) ? s : null;
  } catch { return null; }
}

// ---------------------------------------------------------------------------------------------
// Corpi delle sezioni: un renderer per tipo. Aggiungere un TIPO = una voce qui; aggiungere una
// SEZIONE = una voce nella mappa (nessuna modifica a questo file).
// ---------------------------------------------------------------------------------------------
// Tutte le tabelle delle sezioni portano `class="rtable"`: sotto i 900px ogni riga diventa una
// scheda (l'etichetta della colonna sopra il valore) e l'header `display:none` — cosi' NESSUNA
// sezione puo' far scorrere la pagina in orizzontale sul telefono (regola 87).
// RAM: tre blocchi nella stessa vista (wireframe v2.1 §A): riepilogo con headroom/slot/coda,
// processi per memoria con barre, coda di ammissione. Nessun HTML duplicato: tutto da `d`.
function barHtml(pct, criticalPct, label) {
  const v = Math.max(0, Math.min(100, Number(pct) || 0));
  const tick = Number.isFinite(Number(criticalPct))
    ? `<i class="bar-tick" style="left:${Math.max(0, Math.min(100, Number(criticalPct)))}%"></i>` : '';
  return `<span class="bar" role="img" aria-label="${esc(label || v + '%')}">`
    + `<span class="bar-fill" style="width:${v}%"></span>${tick}</span>`;
}

function ramCmdButtons(view) {
  const cmds = Array.isArray(view.commands) ? view.commands : [];
  return cmds.map((c) => {
    const cls = c.kind === 'primary' ? 'btn btn-primary' : 'btn btn-secondary';
    return `<button type="button" class="${cls}" data-copy="${esc(c.command)}"`
      + ` aria-label="${esc(c.label)}: copia il comando (non lo esegue)" title="${esc(c.hint || c.label)}">`
      + `${esc(c.label)}</button>`;
  }).join('');
}

function bodyRam(d, ctx = {}) {
  const view = (ctx.map && ctx.map.ramView) || {};
  const n = (v, digits = 1, unit = '') => (v == null || !Number.isFinite(Number(v))
    ? 'n/d' : fmtNum(v, digits) + unit);
  const totalGB = Number(d.totalGB);
  const freeGB = Number(d.freeGB);
  const usedPct = Number(d.usedPct);
  const headroomGB = d.headroomGB != null ? Number(d.headroomGB)
    : (Number.isFinite(totalGB) && Number.isFinite(freeGB) ? Math.max(0, freeGB - (Number(view.reserveGB) || 0)) : null);
  const slots = d.slots != null ? Number(d.slots) : null;
  const q = d.queue || null;
  const qCounts = q && q.status === 'ok'
    ? { waiting: Number(q.waiting) || 0, running: Number(q.running) || 0, done: Number(q.done) || 0, failed: Number(q.failed) || 0 }
    : null;
  const queueBadge = qCounts ? (qCounts.waiting + qCounts.running) : null;

  const summary = `<div class="ramhead">
    <div class="ramscore">
      <div class="rambig"><b>${n(usedPct, 1, ' %')}</b> <span class="muted">usata</span></div>
      ${barHtml(usedPct, view.barCriticalPct, 'RAM usata ' + n(usedPct, 1, '%'))}
      <div class="kv">
        <span>Totali <b>${n(totalGB, 1, ' GB')}</b></span>
        <span>Liberi <b>${n(freeGB, 2, ' GB')}</b></span>
        <span>${esc(view.headroomLabel || 'headroom')} <b>${n(headroomGB, 2, ' GB')}</b></span>
        <span>${esc(view.slotsLabel || 'slot agenti')} <b>${slots == null ? 'n/d' : esc(slots)}</b></span>
        <span>${esc(view.queueLabel || 'coda')} <b>${queueBadge == null ? 'n/d' : esc(queueBadge)}</b></span>
      </div>
    </div>
    <div class="ramacts">
      ${ramCmdButtons(view)}
      <span class="muted small">${esc(view.updatedLabel || 'ultimo aggiornamento')}: ${esc(clockTime(d.generatedAt || d.updatedAt || d.at))}</span>
    </div>
  </div>`;

  const top = Array.isArray(d.top) ? d.top.slice(0, Number(view.maxRows) || 12) : [];
  const maxGB = top.reduce((m, p) => Math.max(m, (Number(p.wsMB) || 0) / 1024), 0);
  const rows = top.map((p) => {
    const wsGB = (Number(p.wsMB) || 0) / 1024;
    const commitGB = (Number(p.commitMB) || 0) / 1024;
    const pctOfTotal = Number.isFinite(totalGB) && totalGB > 0 ? (wsGB / totalGB) * 100 : null;
    const pctOfMax = maxGB > 0 ? (wsGB / maxGB) * 100 : 0;
    return `<tr>
      <td data-label="Processo"><b>${esc(p.name)}</b>${p.count > 1 ? ` <span class="muted">(${esc(p.count)})</span>` : ''}</td>
      <td data-label="Peso">${barHtml(pctOfMax, null, esc(p.name) + ' ' + n(wsGB, 2, ' GB'))}
        <span class="num small muted">${pctOfTotal == null ? 'n/d' : fmtNum(pctOfTotal, 1) + '%'}</span></td>
      <td data-label="WS GB" class="num">${n(wsGB, 2)}</td>
      <td data-label="Commit GB" class="num">${n(commitGB, 2)}</td>
      <td data-label="% memoria" class="num">${n(p.pctMem, 1)}</td>
    </tr>`;
  }).join('');

  const proc = `<div class="gthead">${esc(view.processesTitle || 'Processi per memoria')}</div>
    <div class="tablewrap"><table class="rtable ramtable"><thead><tr><th>Processo</th><th>Peso</th>
    <th class="num">WS GB</th><th class="num">Commit GB</th><th class="num">% memoria</th></tr></thead>
    <tbody>${rows || '<tr><td colspan="5" class="muted">nessun processo sopra la soglia (fonte letta)</td></tr>'}</tbody></table></div>`;

  let queue;
  if (!q) {
    queue = `<div class="nablock">${esc(view.queueState || 'registro coda non leggibile')}</div>`;
  } else if (q.status !== 'ok') {
    queue = `<div class="nablock">coda non disponibile: ${esc(q.reason || 'motivo non dichiarato')}</div>`;
  } else {
    const items = Array.isArray(q.items) ? q.items : [];
    const list = items.length
      ? `<details class="stackbox"><summary>apri registro (${items.length})</summary>
         <table class="rtable"><thead><tr><th>Lavoro</th><th>Priorita</th><th class="num">GB</th><th>Aggiunto</th></tr></thead>
         <tbody>${items.slice(0, 20).map((it) => `<tr>
           <td data-label="Lavoro">${esc(it.label || it.id || 'n/d')}</td>
           <td data-label="Priorita">${esc(it.priority || 'n/d')}</td>
           <td data-label="GB" class="num">${it.gb == null ? 'n/d' : fmtNum(it.gb, 1)}</td>
           <td data-label="Aggiunto">${esc(clockTime(it.addedAt))}</td></tr>`).join('')}</tbody></table>
         </details>`
      : `<div class="muted">${esc(view.queueEmpty || 'coda vuota')}</div>`;
    queue = `<div class="kv">
        <span>In attesa <b>${esc(qCounts ? qCounts.waiting : 'n/d')}</b></span>
        <span>In corso <b>${esc(qCounts ? qCounts.running : 'n/d')}</b></span>
        <span>Fatti <b>${esc(qCounts ? qCounts.done : 'n/d')}</b></span>
        <span>Falliti <b>${esc(qCounts && qCounts.failed > 0 ? qCounts.failed : 0)}</b></span>
        ${q.lastFreeAt ? `<span>ultimo trim <b>${esc(clockTime(q.lastFreeAt))}</b></span>` : ''}
      </div>${list}`;
  }

  return `${summary}
    ${proc}
    <div class="gthead">${esc(view.queueTitle || 'Coda di ammissione')}</div>
    ${queue}`;
}

// ---------------------------------------------------------------------------------------------
// TAB PROGETTI: registro delle CELLE (pattern `type -> elemento` dello stesso file). Aggiungere una
// COLONNA = una voce in `projectsView.columns` (mappa) che sceglie un `cell` ESISTENTE; aggiungere un
// TIPO di cella = una voce qui. Una cella sconosciuta si DICHIARA (mai silenzio). Nessun URL e' scritto
// nel render: passano tutti da `safeHttpUrl` con gli schemi della mappa.
// La vista amministrativa e' adattata dal pannello locale (genoma-admin-dashboard/render.cjs).
// ---------------------------------------------------------------------------------------------

function pageLink(url, label, hint, ctx) {
  const u = safeHttpUrl(url, ctx.schemes);
  if (!u) return `<span class="muted">${esc(ctx.na)}</span>`;
  const title = hint || label;
  return `<a href="${esc(u)}" target="_blank" rel="noopener" aria-label="${esc(label)}"`
    + ` title="${esc(title)}">${esc(label)}</a>`;
}

export const PROJECT_CELLS = {
  // Nome cliccabile verso la produzione. Senza URL il NOME resta e il link manca (`n/d`): mai perso.
  project(r, ctx) {
    const u = safeHttpUrl(r.prodUrl, ctx.schemes);
    const name = u
      ? `<a href="${esc(u)}" target="_blank" rel="noopener" aria-label="apri ${esc(r.project)}"`
        + ` title="apri ${esc(u)}">${esc(r.project)}</a>`
      : `<b>${esc(r.project)}</b> <span class="muted">URL ${esc(ctx.na)}</span>`;
    const rej = (r.rejected || []).length
      ? `<div class="warn">URL rifiutato dalla mappa: ${esc(r.rejected.join(', '))}</div>` : '';
    const missing = r.registryMissing
      ? `<div class="warn">${esc((ctx.labels && ctx.labels.registryMissingLabel) || 'non in anagrafe')}</div>` : '';
    const sub = [r.activeId || r.key, r.folder].filter(Boolean).map((v) => esc(v)).join(' | ');
    const live = [r.stage, (r.openIncidents ? 'incidenti ' + r.openIncidents : null)]
      .filter(Boolean).map((v) => esc(v)).join(' | ');
    return `${name}${rej}${missing}${sub ? `<div class="muted">${sub}</div>` : ''}${live ? `<div class="muted">${live}</div>` : ''}`;
  },
  status(r, ctx) {
    const s = r.status ? String(r.status) : '';
    if (!s) return `<span class="muted">${esc(ctx.na)}</span>`;
    const pending = r.priority === 'pending';
    const label = pending
      ? ((ctx.labels && ctx.labels.priorityLabels && ctx.labels.priorityLabels.pending) || 'pending')
      : s;
    // Un non prioritario e' visivamente secondario (badge spento), mai verde: non e' "ok".
    return `<span class="badge ${pending ? 'unknown' : (s === 'attivo' ? 'ok' : '')}">${esc(label)}</span>`;
  },
  dev(r, ctx) {
    if (r.devPort == null) return `<span class="muted">${esc(ctx.na)}</span>`;
    const link = safeHttpUrl(r.devUrl, ctx.schemes)
      ? pageLink(r.devUrl, ':' + r.devPort, 'dev locale del progetto', ctx) : '';
    return `${esc(r.devPort)}${link ? `<div class="muted">${link}</div>` : ''}`;
  },
  admin(r, ctx) {
    return r.adminUrl ? pageLink(r.adminUrl, 'admin', 'pannello admin del progetto', ctx)
      : `<span class="muted">${esc(ctx.na)}</span>`;
  },
  deploy(r, ctx) {
    const dep = r.deploy;
    if (!dep || !dep.domain) return `<span class="muted">${esc(ctx.na)}</span>`;
    return `<code>${esc(dep.domain)}</code>`
      + (dep.pagesProject ? `<div class="muted">pages: ${esc(dep.pagesProject)}</div>` : '');
  },
  // SOLO il nome della chiave (mai il valore: regola 36/39). Il tetto e' un metadato del registro.
  aiKey(r, ctx) {
    const k = r.aiKey;
    if (!k || !k.name) return `<span class="muted">${esc(ctx.na)}</span>`;
    let html = `<span class="chip">${esc(k.name)}</span>`;
    if (k.registryOk === false) html += '<div class="muted">registro non disponibile</div>';
    else if (k.inRegistry === false) html += '<div class="warn">non nel registro</div>';
    else if (k.limitUSD != null) html += `<div class="muted">tetto ${fmtNum(k.limitUSD, 0)} USD</div>`;
    return html;
  },
  repo(r, ctx) {
    if (!r.remote) return `<span class="muted">${esc(ctx.na)}</span>`;
    const name = String(r.remote).split('/').pop().replace(/\.git$/, '');
    return `<span class="chip" title="${esc(r.remote)}">${esc(name)}</span>`
      + (r.branch ? `<div class="muted">branch: ${esc(r.branch)}</div>` : '');
  },
  // Strumenti di debug: compaiono SOLO se esistono davvero (mai una voce fantasma).
  debug(r, ctx) {
    const tools = Array.isArray(r.debugTools) ? r.debugTools : [];
    if (!tools.length) return `<span class="muted">${esc(ctx.na)}</span>`;
    return tools.map((t) => {
      if (t.kind === 'link') {
        const u = safeHttpUrl(t.url, ctx.schemes);
        if (u) return pageLink(t.url, t.label, t.hint, ctx);
        return `<span class="chip" title="${esc(t.hint || '')}">${esc(t.label || '')}</span>`;
      }
      if (t.kind === 'command') return `<span class="chip" title="${esc(t.hint || '')}">${esc(t.command)}</span>`;
      return `<span class="chip" title="${esc(t.hint || '')}">${esc(t.path || t.label || '')}</span>`;
    }).join('<br>');
  },
};

function bodyProjects(d, ctx = {}) {
  const map = ctx.map || {};
  const view = map.projectsView || {};
  const cols = Array.isArray(view.columns) ? view.columns : [];
  const cctx = { schemes: view.urlSchemes, na: view.notAvailable || 'n/d', labels: view };
  const all = Array.isArray(d.rows) ? d.rows : [];
  const isActive = (r) => !r || r.priority == null || r.priority === 'active';
  const active = all.filter(isActive);
  const pending = all.filter((r) => !isActive(r));
  const hidePending = view.hidePendingByDefault !== false;

  const summary = (Array.isArray(view.summary) ? view.summary : []).map((s) => {
    const v = (d.counts || {})[s.field];
    return `<span>${esc(s.label)} <b>${v == null ? esc(cctx.na) : esc(v)}</b></span>`;
  }).join('');
  const sumBlock = summary ? `<div class="kv">${summary}</div>` : '';

  const minRows = Number(view.filterMinRows) || 0;
  const filter = all.length >= minRows
    ? `<div class="pfilter"><input id="pfilter" type="search" autocomplete="off" value=""`
      + ` placeholder="${esc(view.filterPlaceholder || 'cerca progetto')}" aria-label="cerca progetto">`
      + `<span class="muted">corrispondenti: <b id="pcount">${all.length}</b> / ${all.length}</span></div>`
    : '';

  const head = `<thead><tr>${cols.map((c) => `<th${c.num ? ' class="n"' : ''}>${esc(c.label)}</th>`).join('')}</tr></thead>`;
  const bodyOf = (list) => list.map((r) => {
    const search = [r.project, r.registryName, r.key, r.status, r.category, r.folder, r.type, r.stage,
      r.deploy && r.deploy.domain].filter(Boolean).join(' ').toLowerCase();
    const tds = cols.map((c) => {
      const fn = PROJECT_CELLS[c.cell];
      const html = fn ? fn(r, cctx) : `<span class="muted">cella "${esc(c.cell || 'assente')}" senza renderer</span>`;
      return `<td${c.num ? ' class="n"' : ''} data-label="${esc(c.label)}">${html}</td>`;
    }).join('');
    return `<tr data-search="${esc(search)}">${tds}</tr>`;
  }).join('');
  // Le due tabelle si riconoscono dall'id (`ptable`, `ptable-pending`): gli stili e il filtro
  // usano `[id^="ptable"]`, cosi' il markup resta identico fra le due rese del pannello.
  const table = (id, list) => (list.length
    ? `<table id="${id}">${head}<tbody>${bodyOf(list)}</tbody></table>`
    : '');

  if (!all.length) return '<div class="muted">nessun progetto nell anagrafe letta</div>';

  const main = active.length
    ? table('ptable', active)
    : '<div class="muted">nessun progetto prioritario nell anagrafe letta</div>';

  let more = '';
  if (pending.length) {
    // Un solo `span` per il conteggio: dentro un <summary> flex i nodi di testo diventano item
    // separati e le parentesi si spaziano ("( 66 non prioritari)"). Cosi' resta compatto.
    const count = `<span>(<b>${pending.length}</b> ${esc(view.otherLabel || 'non prioritari')})</span>`;
    more = hidePending
      ? `<details class="pmore" id="pmore"><summary>${esc(view.toggleLabel || 'Mostra tutti i progetti')} `
        + `${count}</summary>${table('ptable-pending', pending)}</details>`
      : table('ptable-pending', pending);
  }
  return `${sumBlock}${filter}${main}${more}`;
}

// Nome di prodotto CANONICO per le righe di errore. La mappa (`errorsView.projectCatalog`) dichiara
// catalogo e alias: qui non si inventa niente. `englishlab` -> `spaghettienglish` (rinomina 2026-11-10,
// lo storico resta sotto la chiave nuova); `LavoraUnBot` -> `lavoraunbot`; un nome sconosciuto resta
// se stesso ed e' dichiarato (`seen: false`), mai piegato a un prodotto che non e'.
// Etichetta da MOSTRARE per un prodotto: il catalogo e' l'unico posto dei nomi. Una sorgente che
// arriva col nome storico (`EnglishLab`, `englishlab`) si mostra come "Spaghetti English" in OGNI
// tab (errori, sessioni, vitals, canali, autofix, stripe): un refuso non deve sopravvivere in una
// superficie e sparire in un'altra. Un nome sconosciuto resta se stesso, mai piegato a un prodotto.
function projectLabel(name) {
  const cp = canonicalProject(name, SECTIONS_MAP.errorsView);
  return cp.seen ? cp.label : (name == null ? '' : String(name));
}

function canonicalProject(name, view) {
  const cat = (view && view.projectCatalog) || {};
  const norm = (s) => String(s || '').toLowerCase().replace(/[^a-z0-9]/g, '');
  const key = norm(name);
  const aliases = cat.aliases || {};
  const labels = cat.labels || {};
  const order = Array.isArray(cat.order) && cat.order.length ? cat.order : Object.keys(labels);
  if (!key) return { id: '', label: '', seen: false };
  if (aliases[key]) {
    const id = aliases[key];
    return { id, label: labels[id] || name, seen: true };
  }
  for (const id of order) {
    const nid = norm(id);
    const nlabel = norm(labels[id]);
    if (key === nid || key === nlabel || (nid && key.includes(nid)) || (nlabel && key.includes(nlabel))) {
      return { id, label: labels[id] || id, seen: true };
    }
  }
  return { id: String(name), label: String(name), seen: false };
}

// ERROR TRACKING: classifica "errori per primi" (impatto reale) + copertura.
// PERCHE' COSI': il payload pubblicava `leaderboard` e la pagina disegnava SOLO la copertura: il dato
// c'era e non si vedeva. Qui la classifica viene PRIMA (chi si sta rompendo), la copertura resta dopo.
// Il dettaglio con stack/breadcrumb vive nel pannello locale (`/errors/<id>`): lo stack non si pubblica.
function bodyErrors(d, ctx = {}) {
  const lb = d.leaderboard || null;
  if (!lb) {
    return '<div class="nablock">classifica non disponibile: il payload non porta la leaderboard</div>';
  }
  if (lb.status !== 'ok') {
    return `<div class="nablock">classifica non disponibile: ${esc(lb.reason || 'fonte assente')}
      - una fonte assente non e' "0 errori"</div>`;
  }
  // Link al dettaglio dell'incidente SOLO se il consumer lo dichiara (il pannello locale ha
  // `/errors/<id>` con lo stack; la pagina pubblica non lo raggiunge e non costruisce link).
  const tpl = typeof ctx.detailUrlTemplate === 'string' ? ctx.detailUrlTemplate : null;
  const incLink = (x) => {
    const label = '#' + String(x.id == null ? '?' : x.id) + (x.severity ? ' ' + x.severity : '')
      + (x.title ? ' ' + x.title : '');
    return tpl && x.id != null
      ? `<a href="${esc(tpl.replace('{id}', String(x.id)))}">${esc(label)}</a>`
      : `<span class="muted">${esc(label)}</span>`;
  };
  const rows = Array.isArray(lb.rows) ? lb.rows : [];
  const totalUsers = rows.reduce((n, r) => n + (Number(r.users) || 0), 0);
  const ev = ctx.map && ctx.map.errorsView ? ctx.map.errorsView : {};
  const toolbar = `<div class="toolbar" data-errors-toolbar>
      ${(ev.toolbar || []).map((t) => `<button type="button" class="iconbtn" data-err-action="${esc(t.id)}"`
        + ` aria-label="${esc(t.label)}" title="${esc(t.hint || t.label)}">${iconSvg(t.icon)}</button>`).join('')}
    </div>`;
  const platforms = [...new Set(rows.map((r) => r.platform).filter(Boolean))];
  // Il filtro Progetto elenca TUTTI i prodotti del catalogo (anche senza errori), non solo le
  // righe presenti: la lista costruita dai dati nascondeva i prodotti sani (difetto 2026-11-10).
  const rowProjects = rows.map((r) => canonicalProject(r.project, ev));
  const cat = ev.projectCatalog || {};
  const catOrder = Array.isArray(cat.order) ? cat.order : [];
  const catLabels = cat.labels || {};
  const unknownProjects = [...new Set(rowProjects.filter((p) => !p.seen && p.label).map((p) => p.label))];
  const projects = [
    ...catOrder.map((id) => ({ id, label: catLabels[id] || id })),
    ...unknownProjects.map((label) => ({ id: label, label })),
  ];
  const filterPanel = `<div class="filterpanel" data-filterpanel hidden>
      <label>${esc(ev.filters ? ev.filters.platform : 'Superficie')}
        <select data-filter="platform"><option value="">tutte</option>
          ${platforms.map((p) => `<option value="${esc(p)}">${esc(p)}</option>`).join('')}</select></label>
      <label>${esc(ev.filters ? ev.filters.severity : 'Severita')}
        <select data-filter="severity"><option value="">tutte</option>
          ${['critical', 'high', 'warning', 'low', 'info'].map((s) => `<option value="${esc(s)}">${esc(s)}</option>`).join('')}</select></label>
      <label>${esc(ev.filters ? ev.filters.period : 'Periodo')}
        <select data-filter="period">${(ev.periods || []).map((p) => `<option value="${esc(p.id)}">${esc(p.label)}</option>`).join('')}</select></label>
      <label>${esc(ev.filters ? ev.filters.project : 'Progetto')}
        <select data-filter="project"><option value="">tutti</option>
          ${projects.map((p) => `<option value="${esc(p.id)}">${esc(p.label)}</option>`).join('')}</select></label>
      <label class="search"><input type="search" data-filter="q" placeholder="cerca nel testo" aria-label="cerca nel testo"></label>
    </div>
    <div class="chips" data-filterchips aria-live="polite"></div>`;
  const kpis = `<div class="kv"><span>Superfici con errori <b data-errors-count>${esc(rows.length)}</b></span>
    <span>Utenti (pseudonimi) <b>${esc(totalUsers)}</b></span>
    <span>Progetti <b>${esc(lb.projects == null ? 'n/d' : lb.projects)}</b></span></div>`;
  // Legenda dell'impatto: i pesi NON si scrivono a mano qui, si leggono dalla mappa (`lb.rank`),
  // cosi' un cambio di formula si vede nella UI e nei test (regola 48, un solo posto).
  const rk = lb.rank || null;
  const sw = (rk && rk.severityWeights) || {};
  const legend = rk
    ? `<div class="note" data-impact-legend>Come si calcola l'impatto:
        severita' (critico ${esc(sw.critical)} &middot; alto ${esc(sw.high)} &middot; warning ${esc(sw.warning)})
        &times; aperti + <b>${esc(rk.usersWeight)} &times; utenti</b> (pseudonimi distinti)
        + recenza fino a ${esc(rk.recencyWeight)} (dimezza in ${esc(rk.recencyHalfLifeHours)}h).
        Dieci incidenti con lo stesso messaggio sono UNA causa: il conteggio non si gonfia.</div>`
    : '';
  const table = rows.length
    ? `<div class="tablewrap"><table class="rtable" id="errors-leaderboard" data-errors-table><thead><tr>
         <th data-sort="idx">#</th><th data-sort="project">Progetto / superficie</th>
         <th data-sort="open" class="num">Aperti</th><th data-sort="severity">Severita'</th>
         <th data-sort="users" class="num">Utenti</th><th data-sort="last">Ultimo evento</th>
         <th data-sort="impact" class="num">Impatto</th></tr></thead>
       <tbody>${rows.map((r, i) => {
    const sev = Object.entries(r.bySeverity || {}).sort((a, b) => b[1] - a[1])
      .map(([k, n]) => `<span class="chip sev-${esc(k)}">${esc(k)} ${esc(n)}</span>`).join(' ') || '-';
    const last = r.lastSeenAt ? esc(clockTime(r.lastSeenAt)) + ' (' + esc(humanAge(r.recencyMs)) + ')' : 'n/d';
    const dup = (r.causes != null && r.duplicates > 0)
      ? ` <span class="muted">(${esc(r.causes)} cause, ${esc(r.duplicates)} dup.)</span>` : '';
    const inc = (Array.isArray(r.incidents) ? r.incidents : []);
    const first = inc[0] || null;
    // Chiave di persistenza dello stack: canonica, cosi' la rinomina non lascia in giro il nome
    // storico (`englishlab`) e le due superfici dello stesso prodotto restano coerenti.
    const key = String(canonicalProject(r.project, ev).id || 'n/d') + '|' + String(r.platform || 'n/d');
    const stack = first && first.stack
      ? `<pre class="stack">${esc(first.stack)}</pre>`
      : `<div class="muted">${esc((ctx.map && ctx.map.todayView && ctx.map.todayView.stackUnavailable)
        || 'stack non nello snapshot: apri il cPanel locale per il dettaglio completo')}</div>`;
    const detail = `<div class="errdetail muted small">`
      + `<span>piattaforma <b>${esc(r.platform || 'n/d')}</b></span>`
      + `<span>OS <b>${esc(r.os || 'n/d')}</b></span>`
      + `<span>release <b>${esc(r.release || 'n/d')}</b></span>`
      + `<span>fingerprint <b>${esc((r.fingerprints || []).slice(0, 2).join(', ') || 'n/d')}</b></span>`
      + `<span>ultimo <b>${last}</b></span></div>`;
    const stackBox = `<details class="stackbox" data-stack data-stack-key="${esc(key)}" open>
        <summary>stacktrace e dettaglio</summary>
        ${inc.length ? `<ul class="incidents">${inc.slice(0, 4).map((x) => `<li>${incLink(x)}</li>`).join('')}</ul>` : ''}
        ${stack}
        ${typeof ctx.detailUrlTemplate === 'string' && first && first.id != null
          ? `<div><a class="btn btn-secondary" href="${esc(ctx.detailUrlTemplate.replace('{id}', String(first.id)))}">apri cPanel</a></div>` : ''}
      </details>`;
    const minSev = Object.keys(r.bySeverity || {})[0] || '';
    // Nome canonico: `englishlab` si mostra come "Spaghetti English" (nessun refuso), e il filtro
    // confronta la chiave canonica, non il nome grezzo arrivato da Sentry.
    const cp = canonicalProject(r.project, ev);
    return `<tr data-errors-row data-project="${esc(cp.id)}" data-platform="${esc(r.platform || '')}"
        data-severity="${esc(minSev)}" data-last="${esc(r.lastSeenAt || '')}" data-search="${esc((cp.label + ' ' + r.project + ' ' + r.platform + ' ' + inc.map((x) => x.title || '').join(' ')).toLowerCase())}">
      <td data-label="#" data-v="${i + 1}">${i + 1}</td>
      <td data-label="Progetto" data-v="${esc(cp.label)}"><b>${esc(cp.label)}</b> <span class="chip">${esc(r.platform)}</span>${detail}${stackBox}</td>
      <td data-label="Aperti" class="num" data-v="${esc(r.open)}">${esc(r.open)}${dup}</td>
      <td data-label="Severita" data-v="${esc(minSev)}">${sev}</td>
      <td data-label="Utenti" class="num" data-v="${esc(r.users || 0)}">${esc(r.users || 0)}</td>
      <td data-label="Ultimo evento" data-v="${esc(r.lastSeenAt || '')}">${last}</td>
      <td data-label="Impatto" class="num" data-v="${esc(r.impact)}">${esc(fmtNum(r.impact, 1))}</td></tr>`;
  }).join('')}</tbody></table></div>`
    : '<div class="muted">nessuna superficie con incidenti aperti</div>';
  const emptyNote = lb.empty
    ? '<div class="note">DB incidenti migrato ma senza incidenti registrati: la classifica e\' vuota, non "tutto a posto".</div>'
    : '';
  const clean = Array.isArray(lb.clean) && lb.clean.length
    ? `<div class="gthead">${esc(ev.cleanTitle || 'Senza incidenti aperti')}</div>
       <table class="rtable"><tbody>${lb.clean.map((c) => `<tr data-clean-project="${esc(canonicalProject(c.project, ev).id)}">
         <td data-label="Stato"><span class="badge ok">${iconSvg('circle-check')}<span>${esc(ev.cleanBadge || '0 aperti')}</span></span></td>
         <td data-label="Progetto">${esc(canonicalProject(c.project, ev).label)}</td>
         <td data-label="Superfici">${esc((c.platforms || []).join(', ') || 'non dichiarate')}</td>
         <td data-label="Produzione">${c.prod ? 'si' : 'no'}</td></tr>`).join('')}</tbody></table>`
    : '';
  const cov = d.coverage || { status: d.covered == null ? 'unavailable' : 'ok', rows: d.rows || [] };
  const covRows = (cov.rows || []).map((r) => `<tr><td data-label="Progetto">${esc(canonicalProject(r.project, ev).label)}</td>
    <td data-label="Tracking">${r.covered ? '<span class="badge ok">coperto</span>' : '<span class="badge critical">assente</span>'}</td>
    <td data-label="Buco">${esc(r.gap || '')}</td></tr>`).join('');
  const covBlock = `<div class="gthead">Copertura error tracking</div>
    <div class="kv"><span>Coperti <b>${esc(cov.covered == null ? d.covered : cov.covered)} / ${esc(cov.total == null ? d.total : cov.total)}</b></span></div>
    <table class="rtable"><thead><tr><th>Progetto</th><th>Tracking</th><th>Buco</th></tr></thead>
    <tbody>${covRows || '<tr><td colspan="3" class="muted">nessun progetto nel report</td></tr>'}</tbody></table>`;
  const srcs = Array.isArray(lb.sources) && lb.sources.length
    ? `<div class="gthead">Fonti della classifica</div>
       <table class="rtable"><tbody>${lb.sources.map((s) => `<tr>
         <td data-label="Fonte">${esc(s.label)}</td>
         <td data-label="Stato">${s.status === 'ok' ? 'ok' : 'non disponibile'}</td>
         <td data-label="Motivo">${esc(s.reason || '')}</td></tr>`).join('')}</tbody></table>`
    : '';
  const localNote = `<div class="muted">${esc(ev.closedHiddenNote || '')}${ev.closedHiddenNote ? ' · ' : ''}stack trace e breadcrumb del singolo incidente: pannello locale (<code>/errors/&lt;id&gt;</code>), mai nello snapshot pubblico</div>`;
  return `${emptyNote}${toolbar}${filterPanel}${kpis}${legend}${table}${clean}${covBlock}${srcs}${localNote}`;
}

function bodyGate(d) {
  const rows = (d.gates || []).map((g) => `<tr><td data-label="Canale">${esc(g.label)}</td>
    <td data-label="Stato">${esc(g.state)}</td><td data-label="Motivo">${esc(g.reason)}</td></tr>`).join('');
  return `<div class="kv"><span>Gate aperti <b>${esc(d.open)}</b></span>
    <span>Attivi <b>${esc(d.activeConnectors)} / ${esc(d.totalConnectors)}</b></span></div>
    <table class="rtable"><thead><tr><th>Canale</th><th>Stato</th><th>Motivo</th></tr></thead>
    <tbody>${rows || '<tr><td colspan="3" class="muted">nessun gate aperto</td></tr>'}</tbody></table>`;
}

function bodyJobs(d) {
  const ks = d.killswitch && d.killswitch.active
    ? `<div class="alert">killswitch ATTIVO: ${esc(d.killswitch.reason)}</div>` : '';
  return `${ks}<div class="kv"><span>queued <b>${esc(d.queued)}</b></span><span>processing <b>${esc(d.processing)}</b></span>
    <span>done <b>${esc(d.done)}</b></span><span>failed <b>${esc(d.failed)}</b></span></div>`;
}

// ---------------------------------------------------------------------------------------------
// CAM / SBLOCCHI (H2): il cPanel di sblocco visto dal TELEFONO. Mostra SOLO i blocchi VERI (riletti
// dalla fonte), il link per aprire il gate, il fotogramma quando c'e' (toccabile: il tocco calcola il
// punto e invia il comando) e come si sblocca. Chi invia il comando NON e' qui: e' `app.js` (delega su
// `[data-gate-cmd]`), cosi' il render resta PURO e testabile.
// Onesta': un blocco risolto NON compare (auto-eviction a monte); un "non so" e una sorgente non
// disponibile sono RIGHE DICHIARATE, mai nascoste.
// ---------------------------------------------------------------------------------------------
export const HB_LABEL = { fresh: 'attivo', warn: 'in ritardo', stale: 'FERMO', unknown: 'assente' };

// Gli schemi ammessi per un link arrivano dalla MAPPA (`projectsView.urlSchemes`): il render non
// costruisce mai un link con uno schema non previsto. PURA.
function gatewaySchemes(ctx) {
  const view = (ctx && ctx.map && ctx.map.projectsView) || {};
  return (Array.isArray(view.urlSchemes) && view.urlSchemes.length) ? view.urlSchemes : ['http:', 'https:'];
}

function gateHubActions(g, frame) {
  const id = esc(g.id);
  const buttons = [];
  // Tocco sulla cam: il punto lo calcola il client (coordinate in pixel dell'immagine).
  if (frame && frame.dataUri && frame.id === g.id) {
    buttons.push(`<button type="button" class="gbtn" data-gate-cmd="click" data-gate="${id}">Invia il tocco</button>`);
  }
  if (g.hasFrame) {
    buttons.push(`<button type="button" class="gbtn ghost" data-gate-cmd="opengate" data-gate="${id}">Apri la cam</button>`);
  }
  const out = `<span class="gout" data-gate-out="${id}" role="status" aria-live="polite"></span>`;
  return (buttons.length ? `<div class="gbtns">${buttons.join('')}</div>` : '')
    + out;
}

function gateHubCam(g, frame) {
  const img = frame && frame.dataUri && frame.id === g.id
    ? `<img class="camshot" data-gate-cmd="click" data-gate="${esc(g.id)}" src="${esc(frame.dataUri)}"
         alt="fotogramma del gate ${esc(g.id)}: tocca il punto da sbloccare">`
    : '';
  const hint = img
    ? '<div class="muted">tocca il punto da sbloccare sulla cam</div>'
    : (frame && frame.unavailable ? `<span class="muted">fotogramma non disponibile (${esc(frame.reason || 'motivo non dichiarato')})</span>`
      : (frame && frame.dropped ? '<span class="muted">fotogramma non inviato dal canale (oltre il tetto)</span>'
        : '<span class="muted">nessuna cam per questo blocco (dichiarato)</span>'));
  return img + hint;
}

// ---------------------------------------------------------------------------------------------
// VISTA CAM (tre zone) — la pagina web e' uno SNAPSHOT: mostra elenco, anteprima statica e link.
// Le zone arrivano GIA' calcolate dal PC (`data.cam`, motore `cam-view.cjs`): qui non si riordina e
// non si decide l'eviction (una sola implementazione, lato PC). Se il payload e' vecchio e non ha
// `cam`, si ricade sulla tabella piatta (compatibilita', mai una pagina vuota).
// LIMITE DICHIARATO: il video live dal telefono richiede un tunnel -> non e' promesso.
// ---------------------------------------------------------------------------------------------
function camItemAsGate(it) {
  return {
    id: it.id, kind: it.kind, kindTitle: it.kindTitle, project: it.project, title: it.title,
    link: it.link, linkKind: it.linkKind, reason: it.reason, who: it.who,
    resolveCommandDeclared: it.resolveCommand || null, hasFrame: !!it.hasFrame,
    actions: Array.isArray(it.actions) ? it.actions : null,
  };
}

// Bottoni di un item cam: il render fa un CICLO sulle azioni dichiarate (mai un ramo per progetto).
// `unlock` copia il comando di ripresa DICHIARATO (non lo esegue); le altre azioni sono link alla
// vista live. Senza link/commando la voce e' spenta e dice perche' (mai un bottone morto).
function camActionsHtml(it, zoneId, ctx) {
  const camMap = (ctx && ctx.map && ctx.map.camView) || {};
  const labels = camMap.actionLabel || {};
  let list = Array.isArray(it.actions) ? it.actions.filter(Boolean) : [];
  if (!list.length) {
    if (zoneId === 'blocked' && it.resolveCommandDeclared) list.push('unlock');
    if (it.link) list.push('openlive');
  }
  if (!list.length) return '';
  const link = safeHttpUrl(it.link, gatewaySchemes(ctx));
  const parts = [];
  for (const act of list) {
    if (act === 'unlock') {
      if (it.resolveCommandDeclared) {
        parts.push(`<button type="button" class="cbtn primary" data-cam-copy="${esc(it.resolveCommandDeclared)}"`
          + ` aria-label="${esc(labels.unlock || 'Sblocca')}: copia il comando di ripresa dichiarato">`
          + `${esc(labels.unlock || 'Sblocca')}</button>`);
      } else {
        parts.push(`<span class="cbtn off" aria-disabled="true" title="${esc(camMap.noCommand || 'nessun comando dichiarato')}">`
          + `${esc(labels.unlock || 'Sblocca')}</span>`);
      }
      continue;
    }
    const label = labels[act] || act;
    if (!link) {
      parts.push(`<span class="cbtn off" aria-disabled="true" title="${esc(camMap.noLink || 'nessuna vista live dichiarata')}">`
        + `${esc(label)}</span>`);
      continue;
    }
    const cls = act === 'openlive' ? 'cbtn ghost' : 'cbtn';
    parts.push(`<a class="${cls}" href="${esc(link)}" target="_blank" rel="noopener"`
      + ` data-cam-action="${esc(act)}" aria-label="${esc(label)} ${esc(it.project || it.id)}">${esc(label)}</a>`);
  }
  const cmdLine = it.resolveCommandDeclared
    ? `<div class="camcmd">ripresa dichiarata: <code>${esc(it.resolveCommandDeclared)}</code></div>` : '';
  return `<div class="camacts">${parts.join('')}</div>${cmdLine}`;
}

function camCardHtml(it, zoneId, frame, ctx) {
  const g = camItemAsGate(it);
  const link = safeHttpUrl(g.link, gatewaySchemes(ctx));
  const where = link
    ? `<a href="${esc(link)}" target="_blank" rel="noopener" aria-label="apri ${esc(g.title || g.id)}">apri</a>`
    : '<span class="muted">nessun link (dichiarato)</span>';
  const wait = zoneId === 'blocked'
    ? (it.waitedMs == null ? '<span class="muted">attesa non dichiarata</span>' : esc('in attesa da ' + humanAge(it.waitedMs)))
    : (zoneId === 'resolved' ? esc('risolto ' + humanAge(it.ageMs) + ' fa') : '<span class="muted">nessuna azione richiesta</span>');
  const resolvedAttr = zoneId === 'resolved' && Number.isFinite(Number(it.resolvedAtMs))
    ? ` data-cam-resolved-at="${esc(it.resolvedAtMs)}"` : '';
  const cam = zoneId === 'blocked' ? `${gateHubCam(g, frame)}${gateHubActions(g, frame)}` : '';
  const actions = camActionsHtml(g, zoneId, ctx);
  return `<article class="camcard ${zoneId === 'active' ? 'active' : (zoneId === 'resolved' ? 'resolved' : '')}"
      data-cam-gate="${esc(g.id)}" data-cam-zone="${esc(zoneId)}"${resolvedAttr}>
    <div class="camhead"><span class="chip">${esc(g.kindTitle || g.kind || 'gate')}</span>
      <b>${esc(g.project || 'flotta')}</b><span class="camwait">${wait}</span></div>
    <div class="camtitle">${esc(g.title || g.id)}</div>
    ${g.reason ? `<div class="camreason">${esc(g.reason)}</div>` : ''}
    <div class="muted">${where} <span class="muted">(${esc(g.linkKind || 'none')})</span></div>
    ${cam}${actions}
    <div class="muted">id: ${esc(g.id)}</div>
  </article>`;
}

function camZoneHtml(zone, d, ctx) {
  const frame = d.frame || null;
  const cards = (zone.items || []).map((it) => camCardHtml(it, zone.id, frame, ctx)).join('');
  const inner = cards ? `<div class="camgrid">${cards}</div>`
    : `<div class="muted">${zone.id === 'blocked' ? 'nessun gate aperto: non c e nulla da sbloccare'
      : (zone.id === 'active' ? 'nessuna cam attiva' : 'nessuna cam sbloccata di recente')}</div>`;
  const title = `<h3 class="camzh">${esc(zone.title)} <span class="chip">${esc(zone.count)}</span></h3>`;
  if (zone.id === 'resolved') {
    return `<section class="camzone" data-cam-zone="resolved" data-cam-ttl="${esc(d.resolvedTtlSec || '')}">${title}${inner}</section>`;
  }
  if (zone.id === 'active') {
    return `<details class="camzone" data-cam-zone="active"><summary>${title}</summary>${inner}</details>`;
  }
  return `<section class="camzone" data-cam-zone="blocked">${title}${inner}</section>`;
}

function bodyGateHub(d, ctx) {
  const hb = d.heartbeat || {};
  const ch = d.channel || {};
  const frame = d.frame || null;
  const gates = Array.isArray(d.gates) ? d.gates : [];
  const unknown = Array.isArray(d.unknown) ? d.unknown : [];
  const unavailable = Array.isArray(d.unavailable) ? d.unavailable : [];
  const cam = d.cam && Array.isArray(d.cam.zones) ? d.cam : null;
  const N = (v) => (v == null ? 'n/d' : String(v));
  const kv = `<div class="kv"><span>Blocchi aperti <b>${esc(N(d.count))}</b></span>
    <span>Da verificare <b>${esc(unknown.length)}</b></span>
    <span>Canale <b>${ch.configured ? 'configurato' : 'unavailable'}</b></span>
    <span>Poller <b>${esc(HB_LABEL[hb.level] || hb.level || 'n/d')}</b></span></div>`;
  const hbLine = `<div class="note ${hb.level === 'stale' || hb.level === 'unknown' ? '' : 'muted'}">polling: ${esc(HB_LABEL[hb.level] || hb.level || 'n/d')}`
    + (hb.at ? ` (ultimo battito ${esc(clockTime(hb.at))}, ${esc(humanAge(hb.ageMs))})` : '')
    + (hb.reason ? ` - ${esc(hb.reason)}` : '')
    + (hb.lastPass ? ` - ultima passata: applicati ${esc(hb.lastPass.applied)}, falliti ${esc(hb.lastPass.failed)}` : '')
    + '</div>';
  const chLine = ch.configured
    ? `<div class="muted">canale comandi: <code>${esc(ch.commandsKey || 'n/d')}</code> (${esc(ch.provider || 'n/d')})</div>`
    : `<div class="note">canale comandi non configurato: ${esc(ch.reason || 'motivo non dichiarato')}</div>`;

  // Le tre zone (dal PC). Il limite del web e' DICHIARATO, mai una promessa di video live.
  const camMap = (ctx && ctx.map && ctx.map.camView) || {};
  // L'ORDINE e' un contratto: i gate aperti in cima, qualunque ordine arrivi nel payload.
  const order = Array.isArray(camMap.zoneOrder) ? camMap.zoneOrder : ['blocked', 'active', 'resolved'];
  const orderedZones = cam
    ? order.map((id) => cam.zones.find((z) => z && z.id === id)).filter(Boolean)
    : [];
  const zones = cam
    ? orderedZones.map((z) => camZoneHtml(z, { ...d, resolvedTtlSec: cam.resolvedTtlSec }, ctx)).join('')
      + `<div class="camlimit">${esc(cam.webLimit || camMap.webLimitFallback || '')}</div>`
    : '';

  const rows = gates.map((g) => {
    const link = safeHttpUrl(g.link, gatewaySchemes(ctx));
    const where = link
      ? `<a href="${esc(link)}" target="_blank" rel="noopener" aria-label="apri ${esc(g.title || g.id)}">apri</a>`
      : '<span class="muted">nessun link (dichiarato)</span>';
    return `<tr>
      <td data-label="Blocco"><span class="chip">${esc(g.kindTitle || g.kind || 'gate')}</span>
        <b>${esc(g.title || g.id)}</b>
        <div class="muted">${esc(g.project || 'n/d')} | id: ${esc(g.id)}</div></td>
      <td data-label="Perche">${esc(g.reason || 'motivo non dichiarato')}
        ${g.who ? `<div class="muted">chi: ${esc(g.who)}</div>` : ''}
        ${g.resolveCommandDeclared ? `<div class="muted">ripresa dichiarata: <code>${esc(g.resolveCommandDeclared)}</code></div>` : ''}</td>
      <td data-label="Dove">${where}<div class="muted">${esc(g.linkKind || 'none')}</div></td>
      <td data-label="Cam">${gateHubCam(g, frame)}${gateHubActions(g, frame)}</td>
    </tr>`;
  }).join('');

  const table = gates.length
    ? `<table class="rtable" id="gates-table"><thead><tr><th>Blocco</th><th>Perche</th><th>Dove</th><th>Cam</th></tr></thead>
       <tbody>${rows}</tbody></table>`
    : '<div class="muted">nessun blocco aperto: non c e nulla da sbloccare</div>';
  const unknownBlock = unknown.length
    ? `<div class="gthead">Da verificare (fonte non leggibile: un "non so" non e un "pulito")</div>
       <table class="rtable"><tbody>${unknown.map((u) => `<tr>
         <td data-label="Stato"><span class="badge warn">non so</span></td>
         <td data-label="Fonte">${esc(u.id)}${u.title ? ' - ' + esc(u.title) : ''}</td>
         <td data-label="Motivo">${esc(u.reason || '')}</td></tr>`).join('')}</tbody></table>`
    : '<div class="muted">nessun elemento da verificare</div>';
  const unavailBlock = unavailable.length
    ? `<div class="muted">sorgenti non disponibili (dichiarate): ${esc(unavailable.map((u) => u.id + (u.reason ? ' (' + u.reason + ')' : '')).join('; '))}</div>`
    : '';
  // CAM CHE DANNO PROBLEMI: aperture, sbloccate, bloccate ORA, ultima attivita', motivo. I contatori
  // arrivano dal PC (cam-view.cjs): qui non si calcola nulla, si disegna.
  const camStats = (cam && Array.isArray(cam.camStats)) ? cam.camStats : [];
  const camStatsBlock = camStats.length
    ? `<div class="gthead">Cam che danno problemi</div>
       <table class="rtable" id="cam-problems"><thead><tr><th>Cam</th><th>Progetto</th><th>Aperture</th>
       <th>Sbloccate</th><th>Ora</th><th>Ultima attivita'</th><th>Motivo</th></tr></thead><tbody>${
    camStats.slice(0, 20).map((x) => `<tr>
      <td data-label="Cam"><b>${esc(x.title)}</b> <span class="muted">${esc(x.id)}</span></td>
      <td data-label="Progetto">${esc(x.project || 'n/d')}</td>
      <td data-label="Aperture">${esc(x.opens)}</td>
      <td data-label="Sbloccate">${esc(x.resolved)}</td>
      <td data-label="Ora">${x.blocked ? '<span class="badge critical">bloccata</span>' : '<span class="badge ok">chiusa</span>'}</td>
      <td data-label="Ultima attivita'">${x.lastActivityAt ? esc(clockTime(x.lastActivityAt)) : 'n/d'}</td>
      <td data-label="Motivo">${esc(x.reason || 'non dichiarato')}</td></tr>`).join('')
  }</tbody></table>`
    : '';
  // Con le zone si mostra la vista cam; la tabella piatta resta solo per gli snapshot vecchi.
  // Il LIMITE del web e' DICHIARATO anche quando le zone non arrivano: mai una promessa di video live.
  const limit = cam ? '' : `<div class="camlimit">${esc(camMap.webLimitFallback || '')}</div>`;
  return `${kv}${hbLine}${chLine}${zones || table}${limit}${camStatsBlock}${unknownBlock}${unavailBlock}`;
}

// Riepilogo del blocco per il tasto in header (`app.js` lo usa; il test lo confronta col payload).
// PURA: nessun DOM. `hub` puo' essere la voce della mappa (`{data}`) o il blocco diretto.
export function gateHubSummary(hub) {
  const d = (hub && hub.data && typeof hub.data === 'object') ? hub.data : (hub && typeof hub === 'object' ? hub : null);
  const count = d && d.count != null && Number.isFinite(Number(d.count)) ? Number(d.count) : null;
  const unknown = d && Array.isArray(d.unknown) ? d.unknown.length : null;
  const level = (d && d.heartbeat && d.heartbeat.level) || 'unknown';
  // Nessun dato (poller mai girato) => il tasto NON dice "0": non sappiamo, quindi niente conteggio.
  const label = count == null ? 'Cam / Sblocchi' : 'Cam / Sblocchi (' + count + ')';
  return { count, unknown, level, label, unknownState: d == null };
}

// SESSIONI (RUM): chi ha usato il prodotto, cosa ha visto, da dove arriva l'errore.
// Tutto pseudonimo (id di sessione): la pagina PUBBLICA non vede nomi ne email (regole 36/39/94).
function bodySessions(d) {
  const t = d.totals || {};
  const ses = Array.isArray(d.sessions) ? d.sessions : [];
  const pages = Array.isArray(d.pages) ? d.pages : [];
  const routes = Array.isArray(d.routes) ? d.routes : [];
  const users = Array.isArray(d.users) ? d.users : [];
  const missing = Array.isArray(d.missing) ? d.missing : [];
  const stale = d.stale
    ? `<div class="note">fonte stantia: ultimo evento ${esc(humanAge((d.ageMin || 0) * 60000))} (tetto ${esc(d.staleMin)} min)</div>`
    : '';
  const kpis = `<div class="kv"><span>Sessioni <b>${esc(t.sessions == null ? 'n/d' : t.sessions)}</b></span>
    <span>Utenti (pseudonimi) <b>${esc(users.length)}</b></span>
    <span>Pagine viste <b>${esc(t.pages == null ? 'n/d' : t.pages)}</b></span>
    <span>Errori <b>${esc(t.errors == null ? 'n/d' : t.errors)}</b></span></div>`;
  const sesTable = ses.length
    ? `<table class="rtable"><thead><tr><th>Progetto</th><th>Pseudonimo</th><th>Pagine</th>
       <th>Durata</th><th>Errori</th><th>Esito</th><th>Ultima attivita'</th></tr></thead><tbody>${
    ses.map((x) => `<tr>
      <td data-label="Progetto">${esc(projectLabel(x.project))}</td>
      <td data-label="Pseudonimo">${esc(x.pseudonym)}</td>
      <td data-label="Pagine">${esc(x.pages == null ? 'n/d' : x.pages)}</td>
      <td data-label="Durata">${esc(Math.round((Number(x.durationMs) || 0) / 1000))} s</td>
      <td data-label="Errori">${esc(x.errors == null ? 'n/d' : x.errors)}</td>
      <td data-label="Esito">${esc(x.outcome || 'n/d')}</td>
      <td data-label="Ultima attivita'">${x.lastSeen ? esc(clockTime(x.lastSeen)) + ' (' + esc(humanAge(x.ageMs)) + ')' : 'n/d'}</td></tr>`).join('')
  }</tbody></table>`
    : '<div class="muted">nessuna sessione nel periodo: la fonte ha risposto con zero righe</div>';
  const pagesTable = pages.length
    ? `<div class="gthead">Pagine piu' visitate</div>
       <table class="rtable"><tbody>${pages.map((p) => `<tr>
         <td data-label="Rotta"><code>${esc(p.route)}</code></td>
         <td data-label="Progetto">${esc(projectLabel(p.project))}</td>
         <td data-label="Viste">${esc(p.views)}</td></tr>`).join('')}</tbody></table>`
    : '';
  const routeTable = routes.length
    ? `<div class="gthead">Errori per rotta</div>
       <table class="rtable"><tbody>${routes.map((r) => `<tr>
         <td data-label="Rotta"><code>${esc(r.route)}</code></td>
         <td data-label="Progetto">${esc(projectLabel(r.project))}</td>
         <td data-label="Errori">${esc(r.errors)}</td></tr>`).join('')}</tbody></table>`
    : '';
  const miss = missing.length
    ? `<div class="note">progetti non leggibili (dichiarati): ${esc(missing.map((m) => projectLabel(m.project)).join(', '))}</div>`
    : '';
  const note = `<div class="muted">${esc(d.note || 'pseudonimo = id di sessione: la pagina pubblica non vede nomi ne email')}</div>`;
  return `${stale}${kpis}${sesTable}${pagesTable}${routeTable}${miss}${note}`;
}

// WEB VITALS: il peggiore dei campioni per progetto. Un vitale non misurato e' `n/d`, mai `0`.
function bodyVitals(d) {
  const rows = Array.isArray(d.rows) ? d.rows : [];
  const th = d.thresholds || {};
  const cell = (v, unit) => (v == null ? 'n/d' : fmtNum(v, 0) + (unit ? ' ' + unit : ''));
  const table = rows.length
    ? `<table class="rtable"><thead><tr><th>Progetto</th><th>LCP</th><th>CLS</th><th>INP</th>
       <th>Campioni</th><th>Verdetto</th></tr></thead><tbody>${
    rows.map((r) => `<tr>
      <td data-label="Progetto">${esc(projectLabel(r.project))}</td>
      <td data-label="LCP">${esc(cell(r.lcp, 'ms'))}</td>
      <td data-label="CLS">${esc(cell(r.cls, ''))}</td>
      <td data-label="INP">${esc(cell(r.inp, 'ms'))}</td>
      <td data-label="Campioni">${esc(r.samples || 0)}</td>
      <td data-label="Verdetto">${r.level === 'ok' ? '<span class="badge ok">ok</span>'
        : (r.level === 'poor' ? '<span class="badge critical">scarso</span>' : '<span class="badge unknown">n/d</span>')}</td></tr>`).join('')
  }</tbody></table>`
    : '<div class="muted">nessun vitale misurato</div>';
  const kpis = `<div class="kv"><span>Progetti misurati <b>${esc(d.measured == null ? 'n/d' : d.measured)} / ${esc(d.total == null ? 'n/d' : d.total)}</b></span></div>`;
  const thresholds = `<div class="muted">soglie dichiarate: LCP &lt;= ${esc(th.lcp)} ms, CLS &lt;= ${esc(th.cls)}, INP &lt;= ${esc(th.inp)} ms</div>`;
  return `${kpis}${table}${thresholds}`;
}

// CANALI: salute dei connettori. `unknown` NON e' verde: la riga dice che il file non c'e'.
function bodyConnectors(d) {
  const rows = Array.isArray(d.rows) ? d.rows : [];
  const c = d.counts || {};
  const drift = Array.isArray(d.drift) ? d.drift : [];
  const absent = Array.isArray(d.absent) ? d.absent : [];
  const kpis = `<div class="kv"><span>Canali misurati <b>${esc(c.channels == null ? 'n/d' : c.channels)}</b></span>
    <span>Rotti <b>${esc(c.broken || 0)}</b></span><span>Degradati <b>${esc(c.degraded || 0)}</b></span>
    <span>Sani <b>${esc(c.healthy || 0)}</b></span></div>`;
  const badge = (v) => v === 'healthy' ? '<span class="badge ok">sano</span>'
    : (v === 'broken' ? '<span class="badge critical">rotto</span>'
      : ((v === 'degraded' || v === 'unhealthy') ? '<span class="badge warn">degradato</span>'
        : '<span class="badge unknown">non so</span>'));
  const table = rows.length
    ? `<table class="rtable"><thead><tr><th>Progetto</th><th>Canale</th><th>Verdetto</th>
       <th>Passi ok</th><th>Pass rate</th><th>Ultimo ok</th><th>Passi rotti</th></tr></thead><tbody>${
    rows.map((r) => `<tr>
      <td data-label="Progetto">${esc(projectLabel(r.project))}</td>
      <td data-label="Canale">${esc(r.channel)}</td>
      <td data-label="Verdetto">${badge(r.verdict)}</td>
      <td data-label="Passi ok">${r.stepsGreen == null ? 'n/d' : esc(r.stepsGreen) + ' / ' + esc(r.stepsTotal)}</td>
      <td data-label="Pass rate">${r.passRate == null ? 'n/d' : esc(Math.round(Number(r.passRate) * 100)) + '%'}</td>
      <td data-label="Ultimo ok">${r.lastOkAt ? esc(clockTime(r.lastOkAt)) : 'n/d'}</td>
      <td data-label="Passi rotti">${(Array.isArray(r.failures) && r.failures.length)
        ? r.failures.map((f) => esc(f.step || 'passo') + ': ' + esc(f.status || '?')
          + (f.suggestion ? ' -&gt; <code>' + esc(f.suggestion) + '</code>' : '')).join('<br>')
        : 'n/d'}</td></tr>`).join('')
  }</tbody></table>`
    : '<div class="muted">nessun canale misurato</div>';
  const driftBlock = drift.length
    ? `<div class="gthead">Drift osservati</div>
       <table class="rtable"><tbody>${drift.map((x) => `<tr>
         <td data-label="Canale">${esc(x.connector || 'n/d')}</td>
         <td data-label="Passo">${esc(x.step || '-')}</td>
         <td data-label="Esito">${esc(x.status || '?')}</td></tr>`).join('')}</tbody></table>`
    : '';
  const absentBlock = absent.length
    ? `<div class="gthead">Progetti senza file di salute (un canale non misurato non e' sano)</div>
       <table class="rtable"><tbody>${absent.map((a) => `<tr>
         <td data-label="Progetto">${esc(projectLabel(a.project))}</td>
         <td data-label="Motivo">${esc(a.reason || '')}</td></tr>`).join('')}</tbody></table>`
    : '';
  return `${kpis}${table}${driftBlock}${absentBlock}`;
}

// ---------------------------------------------------------------------------------------------
// TAB AUTOFIX (2026-11-10): le PIPELINE di correzione visibili — fase corrente, tentativi, blocco,
// budget e ultima evidenza apribile. Prima non c'era ne' tab ne' sezione: l'utente non le trovava.
// Onesta': store vuoto = la sezione DICE "nessuna pipeline ancora registrata" (mai un pannello vuoto),
// journal non leggibile = nota esplicita (mai un verde finto). Il filtro per prodotto e' client-side
// (`app.js`), come quello della tab Errori: qui si emettono gli attributi e il conteggio.
// ---------------------------------------------------------------------------------------------
function phaseBadge(phase, view) {
  const cls = (view.phaseBadge && view.phaseBadge[phase]) || 'unknown';
  const label = (view.phaseLabels && view.phaseLabels[phase]) || phase || 'n/d';
  return `<span class="badge ${esc(cls)}">${esc(label)}</span>`;
}

function blockText(reason, view) {
  if (!reason) return '<span class="muted">-</span>';
  const label = (view.blockLabels && view.blockLabels[reason]) || reason;
  return `<span>${esc(label)}</span><br><code class="small muted">${esc(reason)}</code>`;
}

function budgetText(b) {
  if (!b || !Number.isFinite(Number(b.max)) || Number(b.max) <= 0) return 'n/d';
  const used = Number(b.used) || 0;
  const max = Number(b.max);
  return `${esc(used)} / ${esc(max)} <span class="muted small">(${esc(Math.max(0, max - used))} residui)</span>`;
}

function journalText(j, view) {
  if (!j || j.status !== 'ok') return '<span class="muted">non leggibile</span>';
  if (j.ageMin == null || !Number.isFinite(Number(j.ageMin))) return '<span class="muted">n/d</span>';
  const min = Number(j.ageMin);
  const label = view.journalFreshLabel || 'ultimo evento';
  return `${esc(min)} min <span class="muted small">(${esc(label)})</span>`;
}

// BLOCCO 2 della tab Autofix: il SUPERVISORE DI FLOTTA (la rotazione su tutti i prodotti).
// Perche' sta qui: le pipeline sono il lavoro, il supervisore e' chi lo muove. Se il suo stato non e'
// leggibile lo si DICE (mai un blocco che sparisce in silenzio).
function afxStepBadge(value, view) {
  if (value == null || value === '') return '<span class="muted">-</span>';
  const key = String(value).toLowerCase();
  // La mappa vive sotto `autofixView.supervisor.stepBadge` (una sola dichiarazione, regola 48).
  const map = (view.supervisor && view.supervisor.stepBadge) || {};
  let cls = map[key];
  if (!cls) {
    // Valore non dichiarato (es. un contatore): positivo = attenzione, zero = neutro. Mai un verde.
    cls = Number.isFinite(Number(key)) && Number(key) > 0 ? 'warn' : 'na';
  }
  return `<span class="badge ${esc(cls)}">${esc(value)}</span>`;
}

function supervisorHtml(sup, view) {
  const cfg = view.supervisor || {};
  const rows = Array.isArray(sup.rows) ? sup.rows : [];
  const phases = Array.isArray(sup.phases) ? sup.phases : [];
  const c = sup.counts || {};
  const life = sup.lifecycle || null;
  const head = `<div class="gthead">${esc(cfg.title || 'Supervisore di flotta')}</div>`;
  if (sup.status !== 'ok') {
    return `${head}<div class="note">${esc(cfg.missing || 'stato del supervisore non leggibile')}: ${esc(sup.reason || 'motivo non dichiarato')}</div>`;
  }
  const kv = `<div class="kv">
      <span>${esc(cfg.ticksLabel || 'tick')} <b>${esc(sup.ticks == null ? 'n/d' : sup.ticks)}</b></span>
      <span>${esc(cfg.cursorLabel || 'rotazione')} <b>${esc(sup.cursor == null ? 'n/d' : sup.cursor)}</b></span>
      <span>${esc(cfg.productsLabel || 'prodotti')} <b>${esc(c.products == null ? 'n/d' : c.products)}</b></span>
      <span>${esc(cfg.debtLabel || 'in debito')} <b>${esc(c.debt == null ? 'n/d' : c.debt)}</b></span>
      <span>${esc(cfg.stalledLabel || 'stallati')} <b>${esc(c.stalled == null ? 'n/d' : c.stalled)}</b></span>
      ${life ? `<span>${esc(cfg.lifeLabel || 'autofix')} <b>${esc(life.enabled ? (cfg.lifeOn || 'attivo') : (cfg.lifeOff || 'spento'))}</b></span>` : ''}
      ${life && life.daysLeft != null ? `<span>${esc(cfg.daysLeftLabel || 'giorni residui')} <b>${esc(life.daysLeft)}</b></span>` : ''}
    </div>`;
  const staleLine = sup.stale
    ? `<div class="note">${esc(cfg.staleLabel || 'supervisore fermo da')} ${esc(sup.ageMin == null ? 'n/d' : sup.ageMin + ' min')}: la rotazione potrebbe non girare</div>`
    : '';
  const table = rows.length
    ? `<div class="tablewrap"><table class="rtable"><thead><tr><th>Prodotto</th>
        ${phases.map((p) => `<th>${esc(p)}</th>`).join('')}<th class="num">stall</th>
        <th>${esc(cfg.lastTickLabel || 'ultimo tick')}</th></tr></thead><tbody>${
    rows.map((r) => `<tr data-afx-sup-row data-product="${esc(r.product || '')}">
        <td data-label="Prodotto">${esc(r.product)}</td>
        ${phases.map((p) => {
      const step = (r.steps || []).find((s) => s.id === p) || {};
      return `<td data-label="${esc(p)}">${afxStepBadge(step.value, view)}</td>`;
    }).join('')}
        <td data-label="stall" class="num">${esc(r.stalledTicks == null ? 'n/d' : r.stalledTicks)}</td>
        <td data-label="${esc(cfg.lastTickLabel || 'ultimo tick')}">${esc(r.lastTick ? clockTime(r.lastTick) : 'n/d')}</td>
      </tr>`).join('')
  }</tbody></table></div>`
    : `<div class="muted">${esc(cfg.emptyLabel || 'nessun prodotto tracciato dal supervisore')}</div>`;
  return `${head}${kv}${staleLine}${table}`;
}

// Data + ora in due righe: l'utente deve poter ORDINARE a occhio per quando e' successo, e la sola
// ora non basta (oggi le pipeline coprono piu' giorni).
function whenParts(iso) {
  if (!iso) return { date: 'n/d', time: '' };
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return { date: 'n/d', time: '' };
  const p = (n) => String(n).padStart(2, '0');
  return {
    date: p(d.getDate()) + '/' + p(d.getMonth() + 1) + '/' + d.getFullYear(),
    time: p(d.getHours()) + ':' + p(d.getMinutes()),
  };
}

function bodyPipelines(d, ctx = {}) {
  const view = (ctx.map && ctx.map.autofixView) || {};
  const map = ctx.map || null;
  const all = Array.isArray(d.pipelines) ? d.pipelines : [];
  const rows = all.slice(0, Number(view.maxRows) || 40);
  const c = d.counts || {};
  const b = d.budget || {};
  const j = d.journal || {};
  const sup = d.supervisor || { status: 'unavailable' };
  const products = Array.isArray(d.products) ? d.products : [];
  const productLabel = (id) => {
    const raw = String(id || '').trim();
    if (!raw) return 'n/d';
    const hit = map ? productInfo(raw, map) : null;
    // `productInfo` ricade su "flotta" per cio' che la mappa non conosce: qui NON si inventa un
    // prodotto -- si mostra l'id dichiarato dal motore (es. `jarvis`), mai "flotta" al suo posto.
    if (hit && hit.id !== 'flotta') return hit.label;
    // Nome storico/esteso -> etichetta canonica del catalogo (`EnglishLab` -> "Spaghetti English").
    return projectLabel(raw);
  };

  const budgetNow = `${esc(b.usedToday == null ? 'n/d' : b.usedToday)} / ${esc(b.maxPerDay == null ? 'n/d' : b.maxPerDay)}`;
  // I KPI portano il nome della chiave: il filtro lato client li RICALCOLA sulle righe visibili,
  // cosi' il numero grande e l'elenco sotto non possono raccontare due cose diverse.
  const kpis = `<div class="kv">
      <span>${esc((view.kpi && view.kpi.total) || 'tutte')} <b data-afx-kpi="total">${esc(c.total == null ? 'n/d' : c.total)}</b></span>
      <span>${esc((view.kpi && view.kpi.blocked) || 'bloccate')} <b data-afx-kpi="blocked">${esc(c.blocked == null ? 'n/d' : c.blocked)}</b></span>
      <span>${esc((view.kpi && view.kpi.active) || 'attive')} <b data-afx-kpi="active">${esc(c.active == null ? 'n/d' : c.active)}</b></span>
      <span>${esc((view.kpi && view.kpi.completedToday) || 'chiuse oggi')} <b data-afx-kpi="completedToday">${esc(c.completedToday == null ? 'n/d' : c.completedToday)}</b></span>
      <span>${esc((view.kpi && view.kpi.budget) || 'budget oggi')} <b>${budgetNow}</b></span>
      <span>${esc((view.kpi && view.kpi.journal) || 'journal')} <b>${journalText(j, view)}</b></span>
    </div>`;

  const notes = [];
  if (j.status !== 'ok') {
    notes.push(`<div class="note">${esc(view.journalMissing || 'journal non leggibile')}: ${esc(j.reason || 'motivo non dichiarato')}</div>`);
  }
  if (!rows.length) {
    notes.push(`<div class="note">${esc(view.emptyTitle || 'nessuna pipeline ancora registrata')}: ${esc(view.emptyNote || '')}</div>`);
  }
  // Journal fermo: DUE fatti distinti. Se il supervisore e' vivo (tick recente) il journal tace perche'
  // nessuna pipeline e' avanzata -- non perche' il ciclo sia morto. Prima si allarmava sempre (falso).
  const supFresh = sup.status === 'ok' && sup.stale === false && sup.updatedAt;
  const journalQuiet = d.stale === true && rows.length && supFresh
    ? (view.journalQuiet || 'nessuna pipeline e avanzata dal {at}: il journal tace perche non c e lavoro che gira (supervisore attivo, ultimo tick {tick})')
      .replace('{at}', whenParts(j.lastAt).date + ' ' + whenParts(j.lastAt).time)
      .replace('{tick}', whenParts(sup.updatedAt).time)
    : '';
  const staleNote = d.stale === true && rows.length && !supFresh
    ? `<div class="note">journal piu' vecchio di ${esc(d.staleMin == null ? (view.journalStaleMin || 30) : d.staleMin)} min e supervisore non recente: il ciclo potrebbe non stare girando</div>`
    : '';
  const quietNote = journalQuiet ? `<div class="note note--quiet">${esc(journalQuiet)}</div>` : '';

  const showFilter = products.length >= (Number(view.productFilterMin) || 2);
  const statusOptions = [
    { id: 'all', label: view.statusAll || 'tutte', count: c.total },
    { id: 'blocked', label: view.statusBlocked || 'da sbloccare', count: c.blocked },
    { id: 'active', label: view.statusActive || 'in corso', count: c.active },
    { id: 'closed', label: view.statusClosed || 'chiuse', count: c.closed },
  ];
  const filter = `${showFilter ? `<label class="afxfilter">${esc(view.filterLabel || 'Prodotto')}
      <select data-afx-product aria-label="${esc(view.filterLabel || 'Prodotto')}">
        <option value="">${esc(view.filterAll || 'tutti')}</option>
        ${products.map((p) => `<option value="${esc(p.id)}">${esc(productLabel(p.id))} (${esc(p.total == null ? 0 : p.total)})</option>`).join('')}
      </select></label>` : ''}
    ${rows.length ? `<label class="afxfilter">${esc(view.statusLabel || 'Stato')}
      <select data-afx-status aria-label="${esc(view.statusLabel || 'Stato')}">
        ${statusOptions.map((s) => `<option value="${esc(s.id)}">${esc(s.label)} (${esc(s.count == null ? 'n/d' : s.count)})</option>`).join('')}
      </select></label>
    <label class="afxfilter afxsearch">${esc(view.searchLabel || 'cerca')}
      <input type="search" data-afx-search aria-label="${esc(view.searchLabel || 'cerca')}"
        placeholder="${esc(view.searchPlaceholder || 'id, messaggio, motivo...')}">
    </label>
    <button type="button" class="btn-ghost afxreset" data-afx-reset disabled>${esc(view.resetLabel || 'azzera')}</button>` : ''}
    <span class="muted small"><b data-afx-count>${esc(rows.length)}</b> ${esc(view.countOf || 'di')} <span data-afx-total>${esc(c.total == null ? rows.length : c.total)}</span> ${esc(view.countInList || 'in elenco')}</span>`;

  // STORICO DELLE FASI (R-421): il percorso errore -> pipeline -> fix -> rilascio si legge dentro
  // la riga, con l'ora di ogni passaggio e la durata dal precedente. Dati dal motore, non inventati.
  const durText = (ms) => {
    if (ms == null || !Number.isFinite(ms)) return 'n/d';
    if (ms < 1000) return '0 s';
    if (ms < 60000) return Math.round(ms / 1000) + ' s';
    if (ms < 3600000) return Math.round(ms / 60000) + ' min';
    return Math.round((ms / 3600000) * 10) / 10 + ' h';
  };
  const afxHistory = (r) => {
    const h = Array.isArray(r.history) ? r.history : [];
    if (!h.length) return '';
    let prev = r.createdAt ? Date.parse(r.createdAt) : NaN;
    const items = h.map((x) => {
      const at = x.at ? Date.parse(x.at) : NaN;
      const dur = Number.isFinite(at) && Number.isFinite(prev) ? Math.max(0, at - prev) : null;
      if (Number.isFinite(at)) prev = at;
      const to = (view.phaseLabels && view.phaseLabels[x.to]) || x.to || '?';
      const from = x.from ? ((view.phaseLabels && view.phaseLabels[x.from]) || x.from) : null;
      return `<li><span class="muted">${esc(x.at ? clockTime(x.at) : 'n/d')}</span> `
        + `${from ? esc(from) + ' -&gt; ' : ''}<b>${esc(to)}</b> <span class="muted">(${esc(durText(dur))})</span></li>`;
    }).join('');
    return `<details class="stackbox afxhistory"><summary>${esc(view.historyLabel || 'storico fasi')} (${esc(h.length)})</summary>`
      + `<ol class="afxtl">${items}</ol></details>`;
  };

  // Righe: la PRIMA colonna e' quando (data + ora) e l'ordine e' per evento piu' recente (il motore
  // le ordina gia' cosi'; qui non si riordina). Il motivo del blocco sta sotto la fase: e' un
  // attributo della fase, non una colonna che si ripete.
  const body = rows.length
    ? `<div class="tablewrap"><table class="rtable" data-afx-table><thead><tr>
        <th class="afxwhen">${esc(view.dateLabel || 'Data e ora')}</th><th>Pipeline</th><th>Prodotto</th><th>Fase</th>
        <th class="num">${esc(view.attemptsLabel || 'tentativi')}</th><th>${esc(view.budgetLabel || 'budget')}</th>
        <th>${esc(view.evidenceLabel || 'ultima evidenza')}</th>
      </tr></thead><tbody>${
    rows.map((r) => {
      const ev = r.evidence || {};
      const when = whenParts(r.at);
      const detail = [ev.ref ? 'rif: ' + ev.ref : null, ev.commit ? 'commit: ' + ev.commit : null,
        ev.at ? 'a: ' + clockTime(ev.at) : null].filter(Boolean).join(' | ');
      const stack = r.stack ? `<pre class="stack">${esc(r.stack)}</pre>` : '';
      const finished = r.phase === 'closed' || r.phase === 'released' || r.phase === 'dropped';
      const text = [r.id, r.incidentId, r.message, r.project, r.blockedReason, r.phase]
        .filter(Boolean).join(' ').toLowerCase();
      return `<tr data-afx-row data-product="${esc(canonicalProject(r.project, (map && map.errorsView) || {}).id)}" data-phase="${esc(r.phase || '')}"
        data-afx-blocked="${r.blocked ? '1' : '0'}" data-afx-finished="${finished ? '1' : '0'}" data-afx-text="${esc(text)}">
        <td data-label="${esc(view.dateLabel || 'Data e ora')}" class="afxwhen"><b>${esc(when.date)}</b><span class="muted">${esc(when.time)}</span></td>
        <td data-label="Pipeline"><b>${esc(r.id)}</b>
          <span class="muted small">${esc(r.incidentId || '')}</span>
          ${r.message ? `<div class="todaysub muted">${esc(r.message)}</div>` : ''}</td>
        <td data-label="Prodotto">${esc(productLabel(r.project))}</td>
        <td data-label="Fase">${phaseBadge(r.phase, view)}
          ${r.nextPhase && !finished
    ? `<span class="muted small"> &rarr; ${esc((view.phaseLabels && view.phaseLabels[r.nextPhase]) || r.nextPhase)}</span>` : ''}
          ${r.blocked ? `<div class="afxblock">${blockText(r.blockedReason, view)}</div>` : ''}
          ${r.stuck ? '<div class="muted small">ferma da oltre 24 ore</div>' : ''}
          ${afxHistory(r)}</td>
        <td data-label="${esc(view.attemptsLabel || 'tentativi')}" class="num">${esc(r.attempts == null ? 'n/d' : r.attempts)}</td>
        <td data-label="${esc(view.budgetLabel || 'budget')}">${budgetText(r.budget)}</td>
        <td data-label="${esc(view.evidenceLabel || 'ultima evidenza')}">
          <details class="stackbox"><summary>${esc(ev.label || 'nessuna evidenza')}</summary>
            <div class="small muted">${esc(detail || 'nessun riferimento dichiarato')}</div>${stack}</details></td>
      </tr>`;
    }).join('')
  }</tbody><tbody><tr data-afx-empty hidden><td colspan="7" class="muted">${esc(view.noMatch || 'nessuna pipeline con questi filtri')}</td></tr></tbody></table></div>`
    : '';

  return `${kpis}${notes.join('')}${quietNote}${staleNote}<div class="afxbar">${filter}</div>${body}${supervisorHtml(d.supervisor || { status: 'unavailable' }, view)}`;
}

// ---------------------------------------------------------------------------------------------
// TAB UTENTI (admin): chi e', che piano ha, se ha pagato, quando e' entrato, su quale prodotto.
// Regola 94: NESSUNA email in chiaro - solo pseudonimo stabile + forma mascherata senza `@`.
// Regola 80.4: un importo che la fonte non ha si scrive `n/d` col motivo, mai `0`.
// ---------------------------------------------------------------------------------------------
function eurText(v) {
  if (v == null || !Number.isFinite(Number(v))) return 'n/d';
  return 'EUR ' + Number(v).toLocaleString('it-IT', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function dayStamp(iso) {
  if (!iso) return 'n/d';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return 'n/d';
  const p = (n) => String(n).padStart(2, '0');
  return p(d.getDate()) + '/' + p(d.getMonth() + 1) + '/' + d.getFullYear();
}

function tierBadge(t) {
  const v = String(t || '').toLowerCase();
  if (v === 'admin') return '<span class="badge warn">admin</span>';
  if (v === 'premium') return '<span class="badge ok">premium</span>';
  if (v === 'free') return '<span class="badge unknown">free</span>';
  if (v === 'guest') return '<span class="badge unknown">ospite</span>';
  return '<span class="badge unknown">n/d</span>';
}

function bodyUsers(d) {
  const rows = Array.isArray(d.rows) ? d.rows : [];
  const c = d.counts || {};
  const sources = Array.isArray(d.sources) ? d.sources : [];
  const absent = Array.isArray(d.absent) ? d.absent : [];
  const ledger = d.platformRevenue || null;
  const emailMode = d.emailMode === 'full' ? 'full' : 'masked';
  const emailLabel = emailMode === 'full' ? 'Email' : 'Email (mascherata)';
  const kpis = `<div class="kv">
      <span>Utenti <b>${esc(c.total == null ? 'n/d' : c.total)}</b></span>
      <span>Premium <b>${esc(c.premium == null ? 'n/d' : c.premium)}</b></span>
      <span>Admin <b>${esc(c.admin == null ? 'n/d' : c.admin)}</b></span>
      <span>Free <b>${esc(c.free == null ? 'n/d' : c.free)}</b></span>
      <span>Incasso utenti <b>${esc(eurText(c.revenueEur))}</b></span>
      <span>Piattaforma (Stripe) <b>${esc(ledger ? eurText(ledger.total) : 'n/d')}</b></span>
    </div>`;
  const note = `<div class="note muted">${esc(d.cached ? 'cache locale' : 'letto ora')}
      | fonti lette ${esc(c.sourcesOk == null ? 'n/d' : c.sourcesOk)} / ${esc(c.sourcesOk == null ? 'n/d' : Number(c.sourcesOk) + Number(c.sourcesUnavailable || 0))}
      | raccolto ${esc(d.collectedAt ? clockTime(d.collectedAt) : 'n/d')}
      ${c.revenueUnknownUsers ? '| ' + esc(c.revenueUnknownUsers) + ' utenti senza importo nella fonte (n/d, mai 0)' : ''}
      ${ledger && ledger.note ? '| ' + esc(ledger.note) : ''}</div>`;
  const table = rows.length
    ? `<div class="tablewrap"><table class="rtable"><thead><tr><th>Utente</th><th>${esc(emailLabel)}</th><th>Prodotto</th>
       <th>Tier</th><th>Premium</th><th>Incasso</th><th>Ultimo accesso</th></tr></thead><tbody>${
  rows.map((r) => `<tr>
      <td data-label="Utente"><code>${esc(r.pseudonym || 'n/d')}</code></td>
      <td data-label="${esc(emailLabel)}">${esc(r.user || 'n/d')}</td>
      <td data-label="Prodotto">${esc(r.product ? projectLabel(r.product) : 'n/d')}</td>
      <td data-label="Tier">${tierBadge(r.tier)}</td>
      <td data-label="Premium">${r.premium ? esc(r.premium) : 'n/d'}</td>
      <td data-label="Incasso">${r.revenueKnown ? esc(eurText(r.revenueEur)) : `<span class="muted" title="${esc(r.revenueReason || 'fonte senza importi')}">n/d</span>`}</td>
      <td data-label="Ultimo accesso">${r.lastAccess ? esc(dayStamp(r.lastAccess)) : 'n/d'}</td></tr>`).join('')
}</tbody></table></div>`
    : '<div class="muted">nessuna riga utente nelle fonti lette (e un fatto, non un verde)</div>';
  const srcTable = sources.length
    ? `<table class="rtable"><thead><tr><th>Prodotto</th><th>DB</th><th>Stato</th><th>Utenti</th><th>Incassi</th><th>Motivo</th></tr></thead><tbody>${
      sources.map((s) => `<tr>
        <td data-label="Prodotto">${esc(projectLabel(s.product))}</td>
        <td data-label="DB"><code>${esc(s.db || 'n/d')}</code></td>
        <td data-label="Stato">${s.status === 'ok' ? '<span class="badge ok">ok</span>' : '<span class="badge unknown">non so</span>'}</td>
        <td data-label="Utenti">${s.status === 'ok' ? esc(s.users) : 'n/d'}</td>
        <td data-label="Incassi">${s.revenue && s.revenue !== 'n/d' ? 'disponibile' : 'n/d'}</td>
        <td data-label="Motivo">${esc(s.reason || s.revenueReason || 'n/d')}</td></tr>`).join('')
    }</tbody></table>`
    : '<div class="muted">nessuna fonte utenti dichiarata</div>';
  const absentBlock = absent.length
    ? `<div class="note">Prodotti senza fonte utenti (dichiarato, non ignorato): ${
      absent.map((a) => esc(projectLabel(a.product)) + ' - ' + esc(a.reason)).join(' | ')}</div>`
    : '';
  return `${kpis}${note}${table}${srcTable}${absentBlock}`;
}

// ---------------------------------------------------------------------------------------------
// TAB "OGGI" = CODA DI LAVORO (wireframe v2). Ordine CONTRATTUALE: errori raggruppati per
// progetto/fingerprint PRIMA, cam bloccate SUBITO DOPO, riga dei job in coda. Le fonti sono le
// sezioni gia' esistenti (`errors`, `gateHub`, `gate`, `jobs`): nessun dato inventato, nessuna
// seconda verita'. PURA: il chiamante passa lo snapshot (web) o lo costruisce (pannello locale).
// ---------------------------------------------------------------------------------------------
function ageText(recencyMs) {
  return recencyMs == null || !Number.isFinite(Number(recencyMs)) ? 'n/d' : humanAge(Number(recencyMs));
}

export function todayQueue(snapshot, map = SECTIONS_MAP) {
  const snap = snapshot || {};
  const view = (map && map.todayView) || {};
  const entries = composeSections(snap.sections, map);
  const by = new Map(entries.map((e) => [e.def.id, e.section]));
  const sec = (id) => by.get(id) || null;
  const errorsSec = sec('errors');
  const hubSec = sec('gateHub');
  const gateSec = sec('gate');
  const jobsSec = sec('jobs');

  // --- ERRORI: la classifica del motore (gia' ordinata per impatto) raggruppata per PROGETTO.
  const lb = errorsSec && errorsSec.status === 'ok' && errorsSec.data ? errorsSec.data.leaderboard : null;
  let errState;
  if (!errorsSec) errState = { status: 'unknown', reason: 'sezione errori assente dallo snapshot' };
  else if (errorsSec.status !== 'ok') errState = { status: 'unknown', reason: errorsSec.reason || 'fonte errori non disponibile' };
  else if (!lb) errState = { status: 'unknown', reason: 'il payload non porta la classifica' };
  else if (lb.status !== 'ok') errState = { status: 'unknown', reason: lb.reason || 'classifica non disponibile' };
  else errState = { status: 'ok', rows: Array.isArray(lb.rows) ? lb.rows : [] };

  const groupsBy = new Map();
  for (const r of errState.rows || []) {
    const project = r.project || 'unknown';
    let g = groupsBy.get(project);
    if (!g) {
      g = { project, open: 0, users: 0, impact: 0, platforms: [], fingerprints: [], incidents: [], lastSeenAt: null, recencyMs: null };
      groupsBy.set(project, g);
    }
    g.open += Number(r.open) || 0;
    g.users += Number(r.users) || 0;
    g.impact += Number(r.impact) || 0;
    if (r.platform && !g.platforms.includes(r.platform)) g.platforms.push(r.platform);
    if (r.fingerprint && !g.fingerprints.includes(r.fingerprint)) g.fingerprints.push(r.fingerprint);
    for (const fp of (Array.isArray(r.fingerprints) ? r.fingerprints : [])) {
      if (!g.fingerprints.includes(fp)) g.fingerprints.push(fp);
    }
    for (const inc of (Array.isArray(r.incidents) ? r.incidents : [])) {
      g.incidents.push(inc);
      if (inc && inc.fingerprint && !g.fingerprints.includes(inc.fingerprint)) g.fingerprints.push(inc.fingerprint);
    }
    if (r.lastSeenAt) {
      const t = Date.parse(r.lastSeenAt);
      if (Number.isFinite(t) && (!g.lastSeenAt || t > Date.parse(g.lastSeenAt))) g.lastSeenAt = r.lastSeenAt;
    }
    if (r.recencyMs != null) {
      const v = Number(r.recencyMs);
      if (Number.isFinite(v) && (g.recencyMs == null || v < g.recencyMs)) g.recencyMs = v;
    }
  }
  const groups = [...groupsBy.values()]
    .sort((a, b) => (b.impact - a.impact) || (a.project.localeCompare(b.project)))
    .slice(0, Number(view.maxErrors) || 6);

  // --- CAM BLOCCATE: il conteggio e i blocchi vengono dal payload (`gateHub`, poi `gate`).
  let camState;
  if (hubSec && hubSec.status === 'ok' && hubSec.data) {
    const d = hubSec.data;
    camState = {
      status: 'ok',
      count: Number.isFinite(Number(d.count)) ? Number(d.count) : (Array.isArray(d.gates) ? d.gates.length : 0),
      items: Array.isArray(d.gates) ? d.gates : [],
      unknown: Array.isArray(d.unknown) ? d.unknown.length : 0,
      reason: null,
    };
  } else if (gateSec && gateSec.status === 'ok' && gateSec.data) {
    const d = gateSec.data;
    camState = {
      status: 'ok',
      count: Number.isFinite(Number(d.open)) ? Number(d.open) : (Array.isArray(d.gates) ? d.gates.length : 0),
      items: Array.isArray(d.gates) ? d.gates : [],
      unknown: 0,
      reason: null,
    };
  } else {
    camState = {
      status: 'unknown',
      count: null,
      items: [],
      unknown: 0,
      reason: (hubSec && hubSec.reason) || (gateSec && gateSec.reason) || 'fonte dei gate non disponibile',
    };
  }
  const cams = camState.items.slice(0, Number(view.maxCams) || 6);

  // --- JOB: una riga di stato (fonte assente = `n/d`, mai 0).
  const jd = jobsSec && jobsSec.status === 'ok' ? (jobsSec.data || {}) : null;
  const jobs = {
    status: jd ? 'ok' : 'unknown',
    reason: jd ? null : ((jobsSec && jobsSec.reason) || 'coda job non disponibile'),
    queued: jd ? jd.queued : null,
    processing: jd ? jd.processing : null,
    failed: jd ? jd.failed : null,
    killswitch: !!(jd && jd.killswitch && jd.killswitch.active),
  };

  const errorsTotal = errState.status === 'ok' ? groups.reduce((n, g) => n + g.open, 0) : null;
  const total = (errorsTotal == null && camState.count == null)
    ? null : (Number(errorsTotal) || 0) + (Number(camState.count) || 0);
  return { errors: { ...errState, groups, total: errorsTotal }, cams: { ...camState, items: cams }, jobs, total };
}

// HTML della coda. `opts.cpanelUrlTemplate` (es. '/errors/{id}') lo dichiara il consumer: la pagina
// pubblica non raggiunge il pannello locale, quindi NON costruisce link (dichiara il limite).
export function renderTodayHtmlLegacy(snapshot, map = SECTIONS_MAP, now = Date.now(), opts = {}) {
  const view = (map && map.todayView) || {};
  const q = todayQueue(snapshot, map);
  const cpanelTpl = typeof opts.cpanelUrlTemplate === 'string' ? opts.cpanelUrlTemplate : view.cpanelUrlTemplate;
  const note = opts.tabReason ? `<div class="note">${esc(opts.tabReason)}: mostro la tab predefinita</div>` : '';

  // Blocco ERRORI (prima: sono la causa).
  let errorsBlock;
  if (q.errors.status !== 'ok') {
    errorsBlock = `<div class="nablock">errori: non so (${esc(q.errors.reason || 'fonte assente')}) - una fonte assente non e' "0 errori"</div>`;
  } else if (!q.errors.groups.length) {
    errorsBlock = '<div class="muted">nessun errore aperto nella classifica</div>';
  } else {
    errorsBlock = q.errors.groups.map((g, i) => {
      const sev = g.incidents.reduce((acc, inc) => {
        const k = inc && inc.severity ? String(inc.severity) : null;
        if (k) acc[k] = (acc[k] || 0) + 1;
        return acc;
      }, {});
      const sevLine = Object.entries(sev).sort((a, b) => b[1] - a[1])
        .map(([k, n]) => `<span class="chip sev-${esc(k)}">${esc(k)} ${esc(n)}</span>`).join(' ');
      const top = g.incidents[0] || null;
      const fps = g.fingerprints.length
        ? `<div class="todaysub muted">fingerprint: ${g.fingerprints.slice(0, 3).map((f) => `<code>${esc(String(f).slice(0, 12))}</code>`).join(' ')}`
          + `${g.fingerprints.length > 3 ? ' +' + (g.fingerprints.length - 3) : ''}</div>` : '';
      const incidents = g.incidents.slice(0, Number(view.maxIncidentsPerGroup) || 4).map((inc) => {
        const fp = inc && inc.fingerprint ? ` <code>${esc(String(inc.fingerprint).slice(0, 12))}</code>` : '';
        const link = (inc && inc.id != null && typeof cpanelTpl === 'string')
          ? ` <a href="${esc(cpanelTpl.replace('{id}', String(inc.id)))}">${esc(view.openLabel || 'apri il dettaglio')} #${esc(inc.id)}</a>` : '';
        return `<li><span class="chip sev-${esc((inc && inc.severity) || 'warning')}">${esc((inc && inc.severity) || 'n/d')}</span>`
          + ` ${esc((inc && inc.title) || '(senza titolo)')}${fp}${link}</li>`;
      }).join('');
      const stack = top && top.stack
        ? `<pre class="stack">${esc(top.stack)}</pre>`
        : `<div class="muted">${esc(view.stackUnavailable || 'stack non nello snapshot')}</div>`;
      const cpanel = (typeof cpanelTpl === 'string' && top && top.id != null)
        ? `<div><a href="${esc(cpanelTpl.replace('{id}', String(top.id)))}">${esc(view.cpanelLabel || 'apri cPanel')}</a></div>`
        : `<div class="muted">${esc(view.cpanelLabel || 'apri cPanel')}: non dichiarato per questa superficie</div>`;
      return `<article class="todayrow" data-today-kind="error" data-project="${esc(canonicalProject(g.project, SECTIONS_MAP.errorsView).id)}">
        <div class="todayhead"><span class="todaynum">${i + 1}</span> <b>${esc(projectLabel(g.project))}</b>
          ${g.platforms.map((p) => `<span class="chip">${esc(p)}</span>`).join(' ')}
          <span class="muted">${esc(g.open)} aperti · ${esc(g.users)} utenti · ultimo ${esc(ageText(g.recencyMs))}</span></div>
        <div class="todaysub"><b>${esc((top && top.title) || 'titolo non dichiarato')}</b></div>
        <div class="todaysub">${sevLine}</div>${fps}
        <details class="stackbox"><summary>${esc(view.stackTitle || 'stacktrace e dettaglio')}</summary>
          ${incidents ? `<ul class="incidents">${incidents}</ul>` : '<div class="muted">nessun incidente elencato</div>'}
          ${stack}${cpanel}
        </details>
      </article>`;
    }).join('');
  }

  // Blocco CAM (subito dopo: sono il gate umano).
  let camsBlock;
  if (q.cams.status !== 'ok') {
    camsBlock = `<div class="nablock">cam bloccate: non so (${esc(q.cams.reason || 'fonte assente')})</div>`;
  } else if (!q.cams.count) {
    camsBlock = '<div class="muted">nessuna cam bloccata: non c e nulla da sbloccare</div>';
  } else {
    const rows = q.cams.items.map((g, i) => `<article class="todayrow" data-today-kind="cam" data-gate="${esc(g.id || '')}">
      <div class="todayhead"><span class="todaynum">${q.errors.groups.length + i + 1}</span>
        <span class="chip">${esc(g.kindTitle || g.kind || 'gate')}</span>
        <b>${esc(g.project || 'flotta')}</b>
        <span class="muted">${esc(g.title || g.id || '')}</span></div>
      ${g.reason ? `<div class="todaysub">${esc(g.reason)}</div>` : ''}
      <div class="todaysub"><a href="?tab=cam" data-goto-tab="cam">sblocca (tab Cam)</a></div>
    </article>`).join('');
    const more = q.cams.count > q.cams.items.length
      ? `<div class="muted">+${esc(q.cams.count - q.cams.items.length)} altri blocchi nella tab Cam</div>` : '';
    const unsure = q.cams.unknown ? `<div class="note">${esc(q.cams.unknown)} blocchi non verificabili: la fonte non li sa leggere</div>` : '';
    camsBlock = `<div class="todaylist">${rows}</div>${more}${unsure}`;
  }

  const jobsLine = `<div class="kv todayjobs"><span>Coda job <b>${esc(q.jobs.queued == null ? 'n/d' : q.jobs.queued)}</b></span>
    <span>In corso <b>${esc(q.jobs.processing == null ? 'n/d' : q.jobs.processing)}</b></span>
    <span>Falliti <b>${esc(q.jobs.failed == null ? 'n/d' : q.jobs.failed)}</b></span>
    ${q.jobs.status === 'ok' ? '' : `<span>${esc(q.jobs.reason || 'coda non disponibile')}</span>`}
    ${q.jobs.killswitch ? '<span class="badge critical">killswitch attivo</span>' : ''}</div>`;

  const total = q.total == null ? 'non so' : esc(q.total);
  const empty = (q.errors.status === 'ok' && !q.errors.groups.length)
    && (q.cams.status === 'ok' && !q.cams.count)
    ? `<div class="note">${esc(view.empty || 'niente da fare adesso')}</div>` : '';

  return `${note}<section class="card wide today" id="sec-oggi">
    <div class="cardhead"><h2><span class="ico">${iconSvg(tabDef(map, 'oggi') ? tabDef(map, 'oggi').icon : 'sun')}</span>${esc(view.title || 'Da fare adesso')}</h2>
      <span class="chip">${total} elementi</span></div>
    <div class="gthead">${esc(view.errorsTitle || 'Errori')}</div>
    ${errorsBlock}
    <div class="gthead">${esc(view.camsTitle || 'Cam bloccate')}</div>
    ${camsBlock}
    <div class="gthead">${esc(view.jobsTitle || 'Coda dei job')}</div>
    ${jobsLine}
    ${empty}
  </section>`;
}

// ---------------------------------------------------------------------------------------------
// CREDITI AI (sezione OPZIONALE, solo pannello locale): righe dallo stato scritto dal job. Il render
// fa un ciclo e non conosce nomi di chiave ne' soglie. Stessi token del resto della pagina.
// ---------------------------------------------------------------------------------------------
function bodyCredits(d) {
  const rows = Array.isArray(d.rows) ? d.rows : [];
  if (!rows.length) return '<div class="nablock">nessuna riga di credito nello stato letto</div>';
  const sm = d.summary || {};
  const acct = d.account || {};
  const budget = d.budget || {};
  const totalToday = rows.reduce((s, r) => s + (Number(r.todayUSD) || 0), 0);
  const kpi = (label, v, cls) => `<div class="kpi ${cls || ''}"><span class="k">${esc(label)}</span>`
    + `<span class="v">${esc(v == null ? 'n/d' : v)}</span></div>`;
  const kpis = `<div class="kpis">${kpi('Chiavi', sm.total)}${kpi('ok', sm.ok)}`
    + `${kpi('warn', sm.warn, sm.warn > 0 ? 'warn' : '')}${kpi('stop', sm.stop, sm.stop > 0 ? 'critical' : '')}`
    + `${kpi('Credito', fmtNum(acct.creditsRemaining, 2) + ' USD', acct.verdict === 'warn' ? 'warn' : '')}`
    + `${kpi('Oggi', fmtNum(totalToday, 2) + ' USD')}</div>`;
  const budgetLine = budget.available
    ? `<div class="muted small">budget: ${fmtNum(budget.spendUSD, 2)}/${fmtNum(budget.limitUSD, 2)} USD`
      + ` (${Math.round((Number(budget.pct) || 0) * 100)}%), residuo ${fmtNum(budget.remainingUSD, 2)} USD, reset ${esc(budget.resetInterval || 'n/d')}</div>`
    : '';
  const body = rows.map((r) => `<tr>
      <td data-label="chiave"><b>${esc(r.name)}</b>${r.neverStop ? ' <span class="chip">mai stop</span>' : ''}</td>
      <td data-label="ruolo">${esc(r.roleLabel || r.role || 'n/d')}</td>
      <td data-label="oggi" class="num">${fmtNum(r.todayUSD, 2)}</td>
      <td data-label="sett" class="num">${fmtNum(r.weekUSD, 2)}</td>
      <td data-label="%" class="num">${r.pct == null ? 'n/d' : fmtNum(Number(r.pct) * 100, 1) + '%'}</td>
      <td data-label="verdetto">${statusPill(r.verdict === 'ok' || r.verdict === 'exempt' ? 'ok'
        : (r.verdict === 'warn' || r.verdict === 'retire' ? 'warn' : 'critical'), SECTIONS_MAP, r.verdict)}</td>
      <td data-label="cosa fare">${esc(r.action || '-')}</td></tr>`).join('');
  return `${kpis}${budgetLine}
    <div class="tablewrap"><table class="rtable"><thead><tr><th>chiave</th><th>ruolo</th><th class="num">oggi</th>
    <th class="num">settimana</th><th class="num">%</th><th>verdetto</th><th>cosa fare</th></tr></thead>
    <tbody>${body}</tbody></table></div>`;
}

// ---------------------------------------------------------------------------------------------
// VERIFICA PAGAMENTI (tab `stripe`, R-409): una riga per prodotto che incassa, con il verdetto
// MISURATO (non un elenco di configurazione). Le parole e i badge vengono dalla mappa
// (`stripeView`): qui non si inventa nessuna etichetta. Un verdetto `no-key` e' grigio (dichiarato),
// `degraded` ambra, `fail` rosso.
// ---------------------------------------------------------------------------------------------
function stripeWhen(p, view) {
  if (p.webhook && Number.isFinite(Number(p.webhook.httpStatus))) {
    const ms = Number.isFinite(Number(p.webhook.ms)) ? ' · ' + Number(p.webhook.ms) + ' ' + (view.msLabel || 'ms') : '';
    return 'HTTP ' + Number(p.webhook.httpStatus) + ms;
  }
  return 'n/d';
}

function stripeCheckoutCell(p, view) {
  if (!p.checkout) return '<span class="muted">n/d</span>';
  const st = p.checkout.status;
  const lvl = (view.statusLevels || {})[st] || 'unknown';
  const ms = Number.isFinite(Number(p.checkout.ms)) ? ' · ' + Number(p.checkout.ms) + ' ' + (view.msLabel || 'ms') : '';
  const code = Number.isFinite(Number(p.checkout.httpStatus)) ? 'HTTP ' + Number(p.checkout.httpStatus) : 'n/d';
  return `<span class="badge pill ${esc(lvl)}"><span>${esc(code)}${esc(ms)}</span></span>`;
}

function stripeSentryCell(p, view) {
  const labels = view.sentryLabels || {};
  const s = p.sentry;
  if (!s || s.status === 'unknown') return `<span class="muted">${esc(labels.unknown || 'n/d')}</span>`;
  if (s.status === 'none') return `<span class="badge pill unknown"><span>${esc(labels.none || 'non associato')}</span></span>`;
  const issues = Number.isFinite(Number(s.issues)) ? Number(s.issues) : null;
  const n = issues == null ? 'n/d' : String(issues);
  const lvl = issues == null ? 'unknown' : (issues > 0 ? 'warn' : 'ok');
  return `<span class="badge pill ${esc(lvl)}"><span>${esc(s.project || 'n/d')} · ${esc(n)}</span></span>`;
}

function stripeChecks(p, ctx) {
  const view = (ctx.map && ctx.map.stripeView) || {};
  const labels = view.checkLabels || {};
  const levels = view.statusLevels || {};
  const words = view.statusLabels || {};
  const items = (Array.isArray(p.checks) ? p.checks : []).map((c) => {
    const lvl = levels[c.status] || 'unknown';
    const word = words[c.status] || c.status;
    const ms = Number.isFinite(Number(c.ms)) ? ` <span class="muted small">${Number(c.ms)} ${esc(view.msLabel || 'ms')}</span>` : '';
    return `<li><b>${esc(labels[c.name] || c.name)}</b> ${statusPill(lvl, ctx.map, word)}${ms}`
      + `<div class="muted small">${esc(c.evidence || 'evidenza non dichiarata')}</div></li>`;
  }).join('');
  const key = p.keySource ? `<div class="muted small">chiave: ${esc(p.keySource)}`
    + (p.webhookSecret && p.webhookSecret.declared
      ? ' · webhook secret ' + (p.webhookSecret.present ? 'presente' : 'assente') : '') + '</div>' : '';
  const note = p.note ? `<div class="muted small">nota: ${esc(p.note)}</div>` : '';
  const why = p.reason ? `<div class="muted small">motivo: ${esc(p.reason)}</div>` : '';
  return `<details class="inline why"><summary>${esc(view.detailTitle || 'dettaglio')}</summary>
    <ul class="incidents">${items || '<li>nessun check</li>'}</ul>${why}${key}${note}</details>`;
}

function bodyStripe(d, ctx = {}) {
  const view = (ctx.map && ctx.map.stripeView) || {};
  const s = (d && d.stripe) || null;
  if (!s || !s.available) {
    return `<div class="nablock">${esc(view.empty || 'report assente')}</div>
      <div class="src">comando: <code>${esc(view.command || '')}</code> ${esc(view.commandHint || '')}</div>`;
  }
  const sum = s.summary || {};
  const levels = view.verdictLevels || {};
  const labels = view.verdictLabels || {};
  const kpiLabel = view.kpi || {};
  const age = s.ageMinutes == null ? 'n/d' : humanAge(Number(s.ageMinutes) * 60000);
  const head = `<div class="kv">
      <span>${esc(view.updatedLabel || 'aggiornato')} <b>${esc(clockTime(s.generatedAt))}</b>
        <span class="muted">(${esc(age)})</span></span>
      ${['ok', 'degraded', 'fail', 'noKey'].map((k) => {
        const lvl = k === 'ok' ? 'ok' : (k === 'degraded' ? 'warn' : (k === 'fail' ? 'critical' : 'unknown'));
        return statusPill(lvl, ctx.map, (kpiLabel[k] || k) + ' ' + (sum[k] || 0));
      }).join('')}
      ${s.network === false ? `<span class="badge pill warn"><span>${esc(view.networkOff || 'senza rete')}</span></span>` : ''}
      ${s.stale ? `<span class="badge pill warn"><span>${esc(view.staleLabel || 'report vecchio')}</span></span>` : ''}
    </div>`;
  const rows = (Array.isArray(s.products) ? s.products : []).slice(0, Number(view.maxRows) || 20).map((p) => {
    const lvl = levels[p.verdict] || 'unknown';
    // Anche il report Stripe puo' portare il nome storico: si mostra l'etichetta canonica.
    const pname = projectLabel(p.label || p.id);
    const name = p.productionUrl
      ? `<a href="${esc(p.productionUrl)}" target="_blank" rel="noopener"><b>${esc(pname)}</b></a>`
      : `<b>${esc(pname)}</b>`;
    const mode = `<span class="muted small">${esc(p.mode || 'n/d')}${p.restricted ? ' · restricted' : ''}</span>`;
    const prices = p.prices
      ? `${esc(p.prices.currency)} ${esc(view.priceUnit || 'EUR')} <span class="muted">/ ${esc(p.prices.total)}</span>`
      : '<span class="muted">n/d</span>';
    const whLevel = p.webhook ? ((view.statusLevels || {})[p.webhook.status] || 'unknown') : 'unknown';
    const webhook = p.webhook
      ? `<span class="badge pill ${esc(whLevel)}"><span>${esc(stripeWhen(p, view))}</span></span>`
      : '<span class="muted">n/d</span>';
    return `<tr data-stripe-product="${esc(p.id)}" data-stripe-verdict="${esc(p.verdict)}">
      <td data-label="${esc((view.columns || {}).product || 'Prodotto')}">${name}<div>${mode}</div></td>
      <td data-label="${esc((view.columns || {}).verdict || 'Verdetto')}">${statusPill(lvl, ctx.map, labels[p.verdict] || p.verdict)}</td>
      <td data-label="${esc((view.columns || {}).sentry || 'Sentry')}">${stripeSentryCell(p, view)}</td>
      <td data-label="${esc((view.columns || {}).prices || 'Prezzi')}" class="num">${prices}</td>
      <td data-label="${esc((view.columns || {}).webhook || 'Webhook')}">${webhook}</td>
      <td data-label="${esc((view.columns || {}).checkout || 'Checkout')}">${stripeCheckoutCell(p, view)}</td>
      <td data-label="${esc((view.columns || {}).detail || 'Dettaglio')}">${stripeChecks(p, ctx)}</td></tr>`;
  }).join('');
  if (!rows) return `${head}<div class="note">${esc(view.empty || 'report assente')}</div>`;
  return `${head}
    <div class="tablewrap"><table class="rtable"><thead><tr>
      <th>${esc((view.columns || {}).product || 'Prodotto')}</th>
      <th>${esc((view.columns || {}).verdict || 'Verdetto')}</th>
      <th>${esc((view.columns || {}).sentry || 'Sentry')}</th>
      <th class="num">${esc((view.columns || {}).prices || 'Prezzi')}</th>
      <th>${esc((view.columns || {}).webhook || 'Webhook')}</th>
      <th>${esc((view.columns || {}).checkout || 'Checkout')}</th>
      <th>${esc((view.columns || {}).detail || 'Dettaglio')}</th>
    </tr></thead><tbody>${rows}</tbody></table></div>
    <div class="src">comando: <code>${esc(view.command || '')}</code> - ${esc(view.commandHint || '')}</div>`;
}

// Renderer generico: per una sezione non dichiarata (auto-evoluzione) o senza renderer dedicato.
// ---------------------------------------------------------------------------------------------
// INBOX CAM (wireframe v2.2) — SOLO admin: una lista unica dei gate che chiedono una persona, di
// tutti i prodotti, raggruppata per prodotto. `DA SBLOCARE` (tecnici) e `DA DECIDERE` (policy/
// credenziali) separati. I motivi sono quelli dei collector: mai un testo riscritto a mano.
// ---------------------------------------------------------------------------------------------
export function gateState(reason, map = SECTIONS_MAP) {
  const cfg = (map && map.camInbox) || {};
  const txt = String(reason || '').toLowerCase();
  for (const st of cfg.states || []) {
    if (!st.pattern) continue;
    if (new RegExp(st.pattern, 'i').test(txt)) return st;
  }
  return (cfg.states || []).find((s) => !s.pattern) || { id: 'da sbloccare', label: 'da sbloccare', decide: false };
}

function productInfo(name, map) {
  const key = String(name || '').toLowerCase().replace(/[^a-z0-9]/g, '');
  for (const [id, p] of Object.entries((map && map.products) || {})) {
    if (key.includes(id) || id.includes(key)) return { id, ...p };
  }
  // Prodotto non riconoscibile: si DICHIARA `flotta` (il canale resta visibile), mai un nome inventato.
  return { id: 'flotta', label: 'flotta', live: null, cpanel: null, cpanelReason: null };
}

export function buildCamInbox(snapshot, map = SECTIONS_MAP) {
  const entries = composeSections((snapshot || {}).sections, map);
  const by = new Map(entries.map((e) => [e.def.id, e.section]));
  const gate = by.get('gate');
  const hub = by.get('gateHub');
  const conn = by.get('connectors');
  const gd = gate && gate.status === 'ok' ? (gate.data || {}) : {};
  const hd = hub && hub.status === 'ok' ? (hub.data || {}) : {};
  const cd = conn && conn.status === 'ok' ? (conn.data || {}) : {};
  const rows = [];
  const seen = new Set();
  const push = (r) => {
    if (!r || !r.reason) return;
    const key = (r.product + '|' + r.channel + '|' + r.reason).toLowerCase();
    if (seen.has(key)) return;
    seen.add(key);
    const st = gateState(r.reason, map);
    rows.push({ ...r, state: st.id, stateLabel: st.label, decide: !!st.decide });
  };
  const cfgInbox = (map && map.camInbox) || {};
  const productBySource = cfgInbox.productBySource || {};
  for (const g of (Array.isArray(gd.gates) ? gd.gates : [])) {
    push({
      product: productBySource.gate || 'flotta',
      channel: g.label || g.id, reason: g.reason || '',
      link: (g.unblock && g.unblock.url) || null, source: 'gate',
    });
  }
  for (const g of (Array.isArray(hd.gates) ? hd.gates : [])) {
    push({
      // Il gateHub porta il canale in `project` (es. linkedin). La FONTE dice il prodotto
      // (`productBySource.gateHub`), dichiarata in mappa: mai un prodotto inventato dalla riga.
      product: productBySource.gateHub || 'flotta',
      channel: g.project || g.kindTitle || g.kind || 'gate',
      reason: g.reason || '', link: g.link || null, source: 'gateHub',
    });
  }
  for (const r of (Array.isArray(cd.rows) ? cd.rows : [])) {
    if (r.verdict !== 'broken' && r.verdict !== 'degraded') continue;
    const f = (Array.isArray(r.failures) ? r.failures : [])[0] || null;
    const why = f ? (f.step || 'passo') + ': ' + (f.status || '?') + (f.suggestion ? ' -> ' + f.suggestion : '')
      : 'verdetto ' + r.verdict;
    push({ product: r.project, channel: r.channel, reason: why, link: null, source: 'connectors' });
  }
  const blocked = rows.filter((r) => !r.decide);
  const decide = rows.filter((r) => r.decide);
  return {
    blocked, decide,
    products: new Set(rows.map((r) => productInfo(r.product, map).id)).size,
    blockedGroups: groupByProduct(blocked, map),
    decideGroups: groupByProduct(decide, map),
    frame: hd.frame || null,
    unknown: Array.isArray(hd.unknown) ? hd.unknown : [],
    unavailable: Array.isArray(hd.unavailable) ? hd.unavailable : [],
    sources: {
      gate: !!(gate && gate.status === 'ok'),
      gateHub: !!(hub && hub.status === 'ok'),
      connectors: !!(conn && conn.status === 'ok'),
    },
  };
}

function groupByProduct(rows, map) {
  const by = new Map();
  for (const r of rows) {
    const info = productInfo(r.product, map);
    const g = by.get(info.id) || { product: info, rows: [] };
    g.rows.push(r);
    by.set(info.id, g);
  }
  return [...by.values()].sort((a, b) => b.rows.length - a.rows.length || a.product.label.localeCompare(b.product.label));
}

function inboxRow(r, map) {
  const info = productInfo(r.product, map);
  const link = safeHttpUrl(r.link, gatewaySchemes({ map })) || safeHttpUrl(info.live, gatewaySchemes({ map }));
  const cfg = (map && map.camInbox) || {};
  const unlock = link
    ? `<a class="btn btn-secondary" href="${esc(link)}" target="_blank" rel="noopener">${esc(cfg.openLabel || 'Sblocca')}</a>`
    : `<span class="btn btn-secondary is-disabled" aria-disabled="true" title="nessun link dichiarato">${esc(cfg.openLabel || 'Sblocca')}</span>`;
  return `<tr data-cam-inbox-row data-product="${esc(info.id)}">
    <td data-label="Canale"><b>${esc(r.channel || 'n/d')}</b> <span class="muted">· ${esc(info.label)}</span></td>
    <td data-label="Stato">${statusPill(r.decide ? 'warn' : 'unknown', map, r.stateLabel || r.state)}</td>
    <td data-label="Motivo"><span>${esc(r.reason)}</span>
      <details class="inline why"><summary>${esc(cfg.whyLabel || 'Perche')}</summary>
        <div class="muted small">origine: ${esc(r.source || 'n/d')} | prodotto: ${esc(info.label)}</div></details></td>
    <td data-label="Azione">${unlock}</td></tr>`;
}

function inboxBlock(rows, groups, title, empty, map, opts = {}) {
  const cfg = (map && map.camInbox) || {};
  const head = `<div class="cardhead"><h2><span class="ico">${iconSvg(opts.icon || 'door-open')}</span>${esc(title)}</h2>
    <span class="badge pill unknown"><span>${esc(rows.length)}</span></span></div>`;
  if (!rows.length) {
    // Niente da fare: si DICHIARA. Il bottone "apri Cam" ha senso solo nella fascia principale.
    const open = opts.id === 'sec-cam-blocked' ? '<a class="btn btn-secondary" href="?tab=cam">Apri la tab Cam</a>' : '';
    return `<section class="card wide" id="${esc(opts.id || 'sec-cam-inbox')}">${head}
      <div class="note">${esc(empty)}</div>${open}</section>`;
  }
  const body = groups.map((g) => `<div class="gthead">${esc(g.product.label)} <span class="chip">${g.rows.length}</span></div>
    <div class="tablewrap"><table class="rtable"><thead><tr><th>Canale</th><th>Stato</th><th>Motivo</th><th>Azione</th></tr></thead>
    <tbody>${g.rows.map((r) => inboxRow(r, map)).join('')}</tbody></table></div>`).join('');
  const links = groups.map((g) => {
    const p = g.product;
    if (p.cpanel) {
      return `<a class="btn btn-secondary" href="${esc(p.cpanel)}" target="_blank" rel="noopener">${esc(cfg.cpanelLabel || 'Apri cPanel')} ${esc(p.label)}</a>`;
    }
    return `<span class="btn btn-secondary is-disabled" aria-disabled="true" title="${esc(p.cpanelReason || 'cPanel non pubblicato')}">`
      + `${esc(cfg.cpanelLabel || 'Apri cPanel')} ${esc(p.label)}</span>`;
  }).join('');
  return `<section class="card wide" id="${esc(opts.id || 'sec-cam-inbox')}">${head}
    <div class="src">${esc(cfg.note || '')}</div>${body}
    <div class="rowacts">${links}</div></section>`;
}

export function renderCamInboxHtml(snapshot, map = SECTIONS_MAP) {
  const inbox = buildCamInbox(snapshot, map);
  const cfg = (map && map.camInbox) || {};
  const src = `<div class="src">fonti: gate ${inbox.sources.gate ? 'letta' : 'assente'} |
    gateHub ${inbox.sources.gateHub ? 'letto' : 'assente'} | connettori ${inbox.sources.connectors ? 'letti' : 'assenti'}
    - ${inbox.products} prodotti</div>`;
  const unknown = inbox.unknown.length
    ? `<div class="note">${inbox.unknown.length} blocchi non verificabili: la fonte non li sa leggere</div>` : '';
  return `<div id="sec-cam-inbox-wrap">${src}
    ${inboxBlock(inbox.blocked, inbox.blockedGroups, cfg.title || 'Da sbloccare', cfg.emptyBlocked || 'niente da sbloccare', map, { id: 'sec-cam-blocked' })}
    ${inboxBlock(inbox.decide, inbox.decideGroups, cfg.decideTitle || 'Da decidere', cfg.emptyDecide || 'nessuna decisione in sospeso', map, { id: 'sec-cam-decide', icon: 'circle-help' })}
    ${unknown}</div>`;
}

// ---------------------------------------------------------------------------------------------
// TAB "OGGI" v2.3/v2.4: CAM in rotazione SOPRA (cio' che chiede un'azione), errori SOTTO con lo
// stacktrace APERTO di default e richiudibile (scelta persistita dal client).
// ---------------------------------------------------------------------------------------------
function carouselSlide(row, idx, total, inbox, map, opts) {
  const info = productInfo(row.product, map);
  const cfg = (map && map.camInbox) || {};
  const link = safeHttpUrl(row.link, gatewaySchemes({ map })) || safeHttpUrl(info.live, gatewaySchemes({ map }));
  const frame = inbox.frame && inbox.frame.id === row.id ? inbox.frame : null;
  const preview = frame && frame.dataUri
    ? `<img class="camshot" src="${esc(frame.dataUri)}" alt="anteprima della cam ${esc(row.channel || '')}">`
    : `<div class="camfallback"><b>anteprima non disponibile</b>
       <span class="muted small">${esc(frame && frame.reason ? frame.reason : 'nessun fotogramma dal canale (web: serve un tunnel)')}</span></div>`;
  const unlock = link
    ? `<a class="btn btn-primary" href="${esc(link)}" target="_blank" rel="noopener">${esc(cfg.openLabel || 'Sblocca')}</a>`
    : `<span class="btn btn-primary is-disabled" aria-disabled="true" title="nessun link dichiarato">${esc(cfg.openLabel || 'Sblocca')}</span>`;
  return `<article class="slide${idx === 0 ? ' is-active' : ''}" data-slide="${idx}" role="group"
      aria-roledescription="slide" aria-label="${idx + 1} di ${total}">
    <div class="slidepreview">${preview}</div>
    <div class="slidebody">
      <div class="slidehead"><span class="chip">${esc(row.channel || 'gate')}</span>
        <b>${esc(info.label)}</b> <span class="muted">${idx + 1}/${total}</span></div>
      <div class="slidetitle">${esc((row.channel || 'gate') + ': ' + (row.reason || ''))}</div>
      <div class="slideacts">${unlock}
        <details class="inline"><summary class="btn btn-secondary">${esc(cfg.whyLabel || 'Perche')}</summary>
          <div class="muted small">${esc(row.reason || 'motivo non dichiarato')} (origine: ${esc(row.source || 'n/d')})</div></details></div>
    </div></article>`;
}

function todayCarousel(inbox, map, opts) {
  const cfg = (map && map.camInbox) || {};
  const rows = inbox.blocked.slice(0, Number((opts && opts.maxSlides) || 8));
  const head = `<div class="cardhead"><h2><span class="ico">${iconSvg('siren')}</span>Da sbloccare adesso</h2>
    <span class="chip">${inbox.blocked.length} gate · ${inbox.products} prodotti</span></div>`;
  if (!rows.length) {
    return `<section class="card wide today-cams" id="sec-oggi-cam">${head}
      <div class="note">niente da sbloccare</div>
      <a class="btn btn-secondary" href="?tab=cam">Apri la tab Cam</a></section>`;
  }
  const slides = rows.map((r, i) => carouselSlide(r, i, rows.length, inbox, map, opts)).join('');
  const dots = rows.map((r, i) => `<button type="button" class="dot${i === 0 ? ' is-active' : ''}" data-dot="${i}"
    aria-label="vai allo slide ${i + 1}" aria-pressed="${i === 0 ? 'true' : 'false'}"></button>`).join('');
  return `<section class="card wide today-cams" id="sec-oggi-cam">${head}
    <div class="carousel" data-carousel data-rot="6000">
      <div class="slides">${slides}</div>
      <div class="carouselbar"><div class="dots" data-dots>${dots}</div>
        <span class="muted small">ruota ogni 6 s · si ferma al passaggio o col focus</span></div>
    </div>
    <a class="btn btn-secondary" href="?tab=cam">Apri la tab Cam (${inbox.blocked.length})</a></section>`;
}

function todayErrors(q, map, opts) {
  const ev = (map && map.errorsView) || {};
  const view = (map && map.todayView) || {};
  const cpanelTpl = typeof opts.cpanelUrlTemplate === 'string' ? opts.cpanelUrlTemplate
    : (view.cpanelUrlTemplate || null);
  const head = `<div class="cardhead"><h2><span class="ico">${iconSvg('bug')}</span>${esc(view.errorsTitle || 'Errori')}</h2>
    <span class="chip">${q.errors.status === 'ok' ? q.errors.groups.reduce((n, g) => n + g.open, 0) + ' ' + esc(ev.countLabel || 'aperti') : 'non so'}</span></div>`;
  if (q.errors.status !== 'ok') {
    return `<section class="card wide today-errors" id="sec-oggi-errors">${head}
      <div class="nablock">errori: non so (${esc(q.errors.reason || 'fonte assente')}) - una fonte assente non e' "0 errori"</div></section>`;
  }
  if (!q.errors.groups.length) {
    return `<section class="card wide today-errors" id="sec-oggi-errors">${head}
      <div class="muted">nessun errore aperto nella classifica</div></section>`;
  }
  const rows = q.errors.groups.map((g, i) => {
    const top = g.incidents[0] || null;
    const key = g.project + '|' + (g.platforms[0] || 'n/d');
    const stack = top && top.stack ? `<pre class="stack">${esc(top.stack)}</pre>`
      : `<div class="muted">${esc(view.stackUnavailable || 'stack non nello snapshot')}</div>`;
    const detail = `<div class="errdetail muted small">
      <span>piattaforma <b>${esc(g.platforms.join(', ') || 'n/d')}</b></span>
      <span>utenti <b>${esc(g.users)}</b></span>
      <span>fingerprint <b>${esc(g.fingerprints.slice(0, 2).join(', ') || 'n/d')}</b></span>
      <span>ultimo <b>${esc(ageText(g.recencyMs))}</b></span></div>`;
    const inc = g.incidents.slice(0, Number(view.maxIncidentsPerGroup) || 4).map((x) => {
      const link = x.id != null && typeof cpanelTpl === 'string'
        ? ` <a href="${esc(cpanelTpl.replace('{id}', String(x.id)))}">#${esc(x.id)}</a>` : '';
      return `<li><span class="chip sev-${esc(x.severity || 'warning')}">${esc(x.severity || 'n/d')}</span>
        ${esc(x.title || '(senza titolo)')}${link}</li>`;
    }).join('');
    const cpanel = (typeof cpanelTpl === 'string' && top && top.id != null)
      ? `<a class="btn btn-secondary" href="${esc(cpanelTpl.replace('{id}', String(top.id)))}">${esc(view.cpanelLabel || 'apri cPanel')}</a>` : '';
    return `<article class="todayrow" data-today-kind="error" data-project="${esc(canonicalProject(g.project, SECTIONS_MAP.errorsView).id)}">
      <div class="todayhead"><span class="todaynum">${i + 1}</span> <b>${esc(projectLabel(g.project))}</b>
        <span class="muted">${esc(g.open)} aperti · ${esc(g.users)} utenti · ultimo ${esc(ageText(g.recencyMs))}</span></div>
      <div class="todaysub"><b>${esc((top && top.title) || 'titolo non dichiarato')}</b></div>${detail}
      <details class="stackbox" data-stack data-stack-key="${esc(key)}" open>
        <summary>${esc(view.stackTitle || 'stacktrace e dettaglio')}</summary>
        ${inc ? `<ul class="incidents">${inc}</ul>` : ''}${stack}${cpanel}
      </details></article>`;
  }).join('');
  const jobs = `<div class="kv todayjobs"><span>Coda job <b>${esc(q.jobs.queued == null ? 'n/d' : q.jobs.queued)}</b></span>
    <span>In corso <b>${esc(q.jobs.processing == null ? 'n/d' : q.jobs.processing)}</b></span>
    <span>Falliti <b>${esc(q.jobs.failed == null ? 'n/d' : q.jobs.failed)}</b></span>
    ${q.jobs.killswitch ? '<span class="badge critical pill">killswitch attivo</span>' : ''}</div>`;
  return `<section class="card wide today-errors" id="sec-oggi-errors">${head}
    <div class="todaylist">${rows}</div>${jobs}
    <a class="btn btn-secondary" href="?tab=errori">apri la tab Errori</a></section>`;
}

export function renderTodayHtml(snapshot, map = SECTIONS_MAP, now = Date.now(), opts = {}) {
  const q = todayQueue(snapshot, map);
  const inbox = buildCamInbox(snapshot, map);
  const note = opts.tabReason ? `<div class="note">${esc(opts.tabReason)}: mostro la tab predefinita</div>` : '';
  return `${note}${todayCarousel(inbox, map, opts)}${todayErrors(q, map, opts)}`;
}

export function renderCamTab(snapshot, map = SECTIONS_MAP, now = Date.now()) {
  const entries = composeSections((snapshot || {}).sections, map);
  const hub = entries.find((e) => e.def.id === 'gateHub');
  // MISURA cam: la sezione arriva dal collettore come `snapshot.cam.measure` (forma di sezione).
  // Si rende con lo STESSO renderer delle altre card (stato, fonte, freschezza) e si dichiara
  // `unknown` se manca: mai una tabella vuota spacciata per "tutto ok".
  const measure = snapshot && snapshot.cam ? snapshot.cam.measure : null;
  const measureDef = (map && map.camMeasure) || null;
  const measureHtml = measureDef && measure
    ? renderSection({ def: measureDef, section: measure }, map, snapshot, now)
    : '';
  return renderCamInboxHtml(snapshot, map)
    + measureHtml
    + (hub ? renderSection(hub, map, snapshot, now) : '');
}

// Corpo della misura cam: una riga per canale con i numeri REALI (browser, frame) e il perche'
// quando la cam non puo' trasmettere. Ordinamento: prima chi ha un problema.
function bodyCamMeasure(d) {
  const rows = Array.isArray(d && d.rows) ? d.rows : [];
  if (!rows.length) {
    return `<div class="nablock">nessuna misura: ${esc((d && d.reason) || 'il collettore non ha prodotto righe')}</div>`;
  }
  const t = (d && d.totals) || {};
  const kpi = (label, v, cls) => `<div class="kpi ${cls || ''}"><span class="k">${esc(label)}</span>`
    + `<span class="v">${esc(v == null ? 'n/d' : v)}</span></div>`;
  const kpis = `<div class="kpis">${kpi('Canali', t.canali)}${kpi('Vivi', t.vivi)}`
    + `${kpi('Senza browser', t.senzaBrowser, t.senzaBrowser > 0 ? 'critical' : '')}`
    + `${kpi('Fermi', t.fermi, t.fermi > 0 ? 'warn' : '')}`
    + `${kpi('Ignoti', t.ignoti, t.ignoti > 0 ? 'warn' : '')}</div>`;
  const levelOf = (stato) => (stato === 'live' ? 'ok'
    : stato === 'idle' || stato === 'stale' ? 'warn'
      : stato === 'no_browser' || stato === 'black' ? 'critical' : 'unknown');
  const order = { no_browser: 0, black: 1, unknown: 2, stale: 3, idle: 4, live: 5 };
  const sorted = rows.slice().sort((a, b) => (order[a.stato] ?? 9) - (order[b.stato] ?? 9));
  const body = sorted.map((r) => `<tr>
      <td data-label="canale"><b>${esc(r.canale || r.id || 'n/d')}</b></td>
      <td data-label="progetto">${esc(r.progetto || 'n/d')}</td>
      <td data-label="stato">${statusPill(levelOf(r.stato), SECTIONS_MAP, r.stato || 'n/d')}</td>
      <td data-label="browser">${esc(r.browser == null ? 'n/d' : r.browser)}</td>
      <td data-label="frame">${esc(r.frame == null ? 'n/d' : r.frame)}</td>
      <td data-label="ultimo frame">${esc(r.ultima || '-')}</td>
      <td data-label="perche">${esc(r.perche || (r.stato === 'live' ? 'sta trasmettendo' : 'n/d'))}</td>
    </tr>`).join('');
  return `${kpis}<table class="rtable"><thead><tr><th>canale</th><th>progetto</th><th>stato</th>`
    + `<th>browser</th><th>frame</th><th>ultimo frame</th><th>perche</th></tr></thead><tbody>${body}</tbody></table>`
    + `<div class="muted small">misura presa alle ${esc(clockTime((d && d.generatedAt) || ''))}: `
    + `i browser si contano da <code>/proc</code> nei container (pgrep non esiste nelle immagini dei runner)</div>`;
}

export function bodyGeneric(d, ctx = {}) {
  // ADATTAMENTO Testimone: le ETICHETTE delle colonne/campi si dichiarano nella mappa (`def.labels`).
  // Il renderer resta generico: senza etichette mostra la chiave, con le etichette mostra l'italiano.
  const labels = (ctx && ctx.def && ctx.def.labels) || {};
  const labelFor = (key) => (labels && labels[key]) || key;
  // Valori con un nome leggibile (es. SHIFT -> "a turno"): mappa dichiarata nella sezione.
  const values = (ctx && ctx.def && ctx.def.values) || {};
  const valueFor = (key, value) => {
    const map = values[key];
    return (map && map[value] != null) ? map[value] : value;
  };
  if (d == null) return '<div class="muted">nessun dato</div>';
  if (typeof d !== 'object') return `<div class="kv"><span>valore <b>${esc(d)}</b></span></div>`;
  const scalars = Object.entries(d).filter(([, v]) => v == null || typeof v !== 'object');
  const chips = scalars.map(([k, v]) => `<span>${esc(labelFor(k))} <b>${esc(v == null ? 'n/d' : valueFor(k, v))}</b></span>`).join('');
  let html = chips ? `<div class="kv">${chips}</div>` : '';
  const arrObj = Object.entries(d).find(([, v]) => Array.isArray(v) && v.length && v[0] && typeof v[0] === 'object');
  if (arrObj) {
    const cols = [...new Set(arrObj[1].flatMap((r) => Object.keys(r || {})))].slice(0, 6);
    const head = cols.map((c) => `<th>${esc(labelFor(c))}</th>`).join('');
    const rows = arrObj[1].slice(0, 20)
      .map((r) => `<tr>${cols.map((c) => `<td data-label="${esc(labelFor(c))}">${esc(r && r[c] != null ? r[c] : '')}</td>`).join('')}</tr>`).join('');
    html += `<table class="rtable"><thead><tr>${head}</tr></thead><tbody>${rows}</tbody></table>`;
  }
  const arrScalar = Object.entries(d).find(([, v]) => Array.isArray(v) && !(v.length && typeof v[0] === 'object'));
  if (arrScalar) html += `<div class="kv"><span>${esc(labelFor(arrScalar[0]))} <b>${arrScalar[1].length}</b></span></div>`;
  return html || '<div class="muted">nessun campo scalare</div>';
}

// ---------------------------------------------------------------------------------------------
// MODULI CONDIVISI (tab `moduli`, regole 48/59): una riga per modulo di `genoma-packages`, con i
// consumer REALI (dal vendoring) e l'ultima modifica (git). Non e' un elenco di intenzioni: se il
// modulo non ha consumer o il repo non risponde, lo DICHIARA (mai una riga verde per fede).
// ---------------------------------------------------------------------------------------------
function bodyModules(d) {
  const rows = Array.isArray(d && d.rows) ? d.rows : [];
  if (!rows.length) {
    return `<div class="nablock">${esc((d && d.reason) || 'nessun modulo letto da sync-targets.json')}</div>`;
  }
  const sm = (d && d.summary) || {};
  const kpi = (label, v, cls) => `<div class="kpi ${cls || ''}"><span class="k">${esc(label)}</span>`
    + `<span class="v">${esc(v == null ? 'n/d' : v)}</span></div>`;
  const kpis = `<div class="kpis">${kpi('Moduli', sm.total)}${kpi('Con consumer', sm.withConsumer)}`
    + `${kpi('Senza consumer', sm.noConsumer, sm.noConsumer > 0 ? 'warn' : '')}`
    + `${kpi('Congelati', sm.frozen, sm.frozen > 0 ? 'warn' : '')}</div>`;
  const body = rows.map((r) => {
    const consumers = Array.isArray(r.consumers) && r.consumers.length
      ? r.consumers.map((c) => `<span class="chip">${esc(c)}</span>`).join(' ')
      : '<span class="muted">nessun consumer</span>';
    return `<tr>
      <td data-label="modulo"><b>${esc(r.module)}</b>${r.version ? ` <span class="muted small">v${esc(r.version)}</span>` : ''}</td>
      <td data-label="cosa fa">${esc(r.description || 'n/d')}</td>
      <td data-label="consumer">${consumers}</td>
      <td data-label="ultima fix">${r.lastDate ? `${esc(r.lastDate)} — ${esc(r.lastSubject || '')}` : '<span class="muted">n/d</span>'}</td>
      <td data-label="stato">${statusPill(r.frozen ? 'warn' : (r.consumers && r.consumers.length ? 'ok' : 'unknown'),
        SECTIONS_MAP, r.frozen ? 'congelato' : (r.consumers && r.consumers.length ? 'in uso' : 'senza consumer'))}</td>
    </tr>`;
  }).join('');
  const frozen = (d && d.freeze && Array.isArray(d.freeze.products) && d.freeze.products.length)
    ? `<div class="muted small">congelati: ${d.freeze.products.map((p) => esc(p)).join(', ')}</div>`
    : '';
  // Policy dei due assi (sviluppo / pubblicita): la dashboard la mostra, cosi' non va ricordata.
  const matrixRows = (d && d.freeze && Array.isArray(d.freeze.matrix)) ? d.freeze.matrix : [];
  const matrix = matrixRows.length
    ? `<div class="kv">${matrixRows.map((r) => `<span>${esc(r.product)}`
      + ` <b>${r.develop ? 'sviluppo' : 'congelato'}</b>`
      + `${r.publish ? ' + pubblicabile' : ''}</span>`).join('')}</div>`
    : '';
  return `${kpis}${frozen}${matrix}
    <div class="tablewrap"><table class="rtable"><thead><tr><th>modulo</th><th>cosa fa</th><th>consumer</th>
    <th>ultima fix</th><th>stato</th></tr></thead><tbody>${body}</tbody></table></div>`;
}

// ---------------------------------------------------------------------------------------------
// TAB BUG MONITOR (contratto `.genome/contracts/BUG-MONITOR-CONTRACT.md` §5). Telaio COMUNE a ogni
// superficie di monitoraggio: filtri -> KPI -> tabella eventi -> dettaglio con stack COMPLETO ->
// badge dei provider -> live con fallback al polling. Onesta': lo stack mancante si dichiara, un
// provider illeggibile resta in pagina (rosso), e i dati di esempio hanno un banner esplicito.
// Il render e' PURO: i filtri li applica il client con lo stesso motore (`shared/bug-monitor.mjs`).
// ---------------------------------------------------------------------------------------------
function bugNum(v) {
  return v == null || !Number.isFinite(Number(v)) ? 'n/d' : fmtNum(v, 0);
}

function bugFilterSelect(name, label, options, allLabel) {
  const opts = options.map((o) => `<option value="${esc(o.value)}">${esc(o.label)}</option>`).join('');
  return `<label>${esc(label)}<select data-bug-filter="${esc(name)}" aria-label="${esc(label)}">`
    + `<option value="">${esc(allLabel)}</option>${opts}</select></label>`;
}

function bugValues(list, key) {
  return [...new Set((Array.isArray(list) ? list : []).map((x) => String((x && x[key]) || '')).filter(Boolean))];
}

function bugDetailHtml(ev, view, ctx) {
  const e = ev && typeof ev === 'object' ? ev : {};
  const parts = [];
  if (e.message) parts.push(`<div class="todaysub">${esc(e.message)}</div>`);

  // STACK COMPLETO + copia. Il pulsante riusa il gestore `[data-copy]` di app.js (nessun codice nuovo).
  const stack = typeof e.stack === 'string' && e.stack.trim() ? e.stack : null;
  if (stack) {
    parts.push(`<div class="gthead">${esc(view.stackLabel || 'Stack trace completo')}
        <button type="button" class="chip bugcopy" data-copy="${esc(stack)}"
          aria-label="${esc(view.copyLabel || 'Copia stack')}"
          title="${esc(view.copyLabel || 'Copia stack')}">${iconSvg('copy')}${esc(view.copyLabel || 'Copia stack')}</button>
      </div><pre class="stack" data-bug-stack>${esc(stack)}</pre>`);
  } else {
    parts.push(`<div class="muted">${esc(view.stackMissing || 'nessuno stack nello snapshot')}</div>`);
  }

  const crumbs = Array.isArray(e.breadcrumbs) ? e.breadcrumbs.slice(0, Number(view.maxBreadcrumbs) || 25) : [];
  parts.push(`<div class="gthead">${esc(view.breadcrumbsLabel || 'Breadcrumbs')} <span class="chip">${crumbs.length}</span></div>`
    + (crumbs.length
      ? `<ol class="incidents bugcrumbs">${crumbs.map((c) => {
        const x = c && typeof c === 'object' ? c : {};
        const when = x.timestamp ? clockTime(x.timestamp) : '-';
        const what = x.message || (x.data && (x.data.url || x.data.status_code)) || '';
        return `<li><span class="muted">${esc(when)}</span> <span class="chip">${esc(x.category || x.type || 'evento')}</span> `
          + `${esc(what || '-')}${x.level ? ` <span class="muted small">(${esc(x.level)})</span>` : ''}</li>`;
      }).join('')}</ol>`
      : `<div class="muted">${esc(view.breadcrumbsEmpty || 'nessun breadcrumb')}</div>`));

  const diag = e.diagnostics && typeof e.diagnostics === 'object' ? e.diagnostics : null;
  const diagKeys = diag ? Object.keys(diag).filter((k) => diag[k] != null) : [];
  parts.push(`<div class="gthead">${esc(view.diagnosticsLabel || 'Diagnostica')}</div>`
    + (diagKeys.length
      ? `<div class="kv bugdiag">${diagKeys.slice(0, 12).map((k) => {
        const val = diag[k];
        const text = val && typeof val === 'object' ? JSON.stringify(val) : String(val);
        return `<span>${esc(k)} <b>${esc(text)}</b></span>`;
      }).join('')}</div>`
      : `<div class="muted">${esc(view.diagnosticsEmpty || 'nessuna diagnostica')}</div>`));

  // Incidente collegato: link SOLO se il consumer dichiara il template (il web non lo ha).
  const tpl = typeof ctx.detailUrlTemplate === 'string' ? ctx.detailUrlTemplate : null;
  const inc = e.incidentId == null ? null : String(e.incidentId);
  const incText = inc
    ? (tpl ? `<a href="${esc(tpl.replace('{id}', inc))}">#${esc(inc)}</a>` : `#${esc(inc)} <span class="muted small">${esc(view.incidentLocalOnly || '')}</span>`)
    : `<span class="muted">${esc(view.incidentNone || 'nessun incidente collegato')}</span>`;
  const timing = bugEventTiming(e);
  const result = timing.durationMs == null && !timing.outcome
    ? 'n/d' : `${timing.durationMs == null ? 'n/d' : esc(timing.durationMs) + ' ms'}${timing.outcome ? ' · ' + esc(timing.outcome) : ''}`;
  parts.push(`<div class="errdetail muted small">
      <span>${esc(view.incidentLabel || 'Incidente collegato')} <b>${incText}</b></span>
      <span>${esc(view.statusLabel || 'Stato')} <b>${esc(e.status || 'n/d')}</b></span>
      <span>${esc((view.filters || {}).eventType || 'Tipo evento')} <b>${esc(bugEventType(e) || 'n/d')}</b></span>
      <span>${esc((view.userLogColumns || {}).result || 'Durata / esito')} <b>${result}</b></span>
      <span>id <b>${esc(e.id || 'n/d')}</b></span>
    </div>`);
  return `<details class="stackbox" data-bug-detail><summary>${esc(view.detailTitle || 'dettaglio')}</summary>${parts.join('')}</details>`;
}

function bugTableHtml(d, view, ctx, now) {
  const list = Array.isArray(d.events) ? d.events : [];
  const maxRows = Number(view.maxRows) || 60;
  const shown = list.slice(0, maxRows);
  if (!shown.length) return `<div class="muted">${esc(view.empty || 'nessun evento nello snapshot')}</div>`;
  const rows = shown.map((ev) => {
    const e = ev && typeof ev === 'object' ? ev : {};
    const f = bugEventFilterFields(e);
    const t = Date.parse(f.ts);
    const when = Number.isFinite(t)
      ? `${esc(clockTime(f.ts))} <span class="muted small">${esc(humanAge(Math.max(0, now - t)))}</span>`
      : 'n/d';
    const sevLevel = (view.severityLevels || {})[f.severity] || 'unknown';
    return `<tr data-bug-row data-bug-product="${esc(f.product)}" data-bug-platform="${esc(f.platform)}"
        data-bug-severity="${esc(f.severity)}" data-bug-source="${esc(f.source)}"
        data-bug-status="${esc(f.status)}" data-bug-event-type="${esc(f.eventType)}"
        data-bug-ts="${esc(f.ts)}" data-bug-search="${esc(f.search)}">
      <td data-label="${esc(view.columns.time || 'Ora')}">${when}</td>
      <td data-label="${esc(view.columns.product || 'Prodotto')}"><b>${esc(projectLabel(f.product))}</b>
        ${e.route ? `<div class="muted small"><code>${esc(e.route)}</code></div>` : ''}</td>
      <td data-label="${esc(view.columns.platform || 'Piattaforma')}"><span class="chip">${esc(f.platform || 'unknown')}</span></td>
      <td data-label="${esc(view.columns.severity || 'Severita')}">${statusPill(sevLevel, ctx.map, f.severity || 'n/d')}</td>
      <td data-label="${esc(view.columns.source || 'Fonte')}"><span class="chip">${esc(f.source || 'n/d')}</span>
        <div class="muted small">${esc(f.eventType || 'n/d')}</div></td>
      <td data-label="${esc(view.columns.title || 'Titolo')}"><b>${esc(e.title || '(senza titolo)')}</b>
        ${bugHasDetail(e) ? bugDetailHtml(e, view, ctx) : `<div class="muted small">${esc(view.diagnosticsEmpty || '')}</div>`}</td>
      <td data-label="${esc(view.columns.count || 'Occorrenze')}" class="num">${bugNum(e.count == null ? 1 : e.count)}</td>
    </tr>`;
  }).join('');
  const more = list.length > shown.length
    ? `<div class="muted small">${esc(view.truncatedNote || '')} (${shown.length} ${esc(view.shownOf || 'di')} ${list.length})</div>`
    : '';
  return `<div class="tablewrap"><table class="rtable bugtable" data-bug-table><thead><tr>
      <th>${esc(view.columns.time || 'Ora')}</th><th>${esc(view.columns.product || 'Prodotto')}</th>
      <th>${esc(view.columns.platform || 'Piattaforma')}</th><th>${esc(view.columns.severity || 'Severita')}</th>
      <th>${esc(view.columns.source || 'Fonte')}</th><th>${esc(view.columns.title || 'Titolo')}</th>
      <th class="num">${esc(view.columns.count || 'Occorrenze')}</th>
    </tr></thead><tbody>${rows}</tbody></table></div>
    <div class="muted small" data-bug-count-wrap><b data-bug-count>${shown.length}</b> ${esc(view.countLabel || 'eventi mostrati')}
      (${esc(view.shownOf || 'di')} ${list.length})</div>
    <div class="muted" data-bug-none hidden>nessuna riga con questi filtri</div>${more}`;
}

// ---------------------------------------------------------------------------------------------
// LOG UTENTI (realtime): gli eventi `kind: 'log'` del collettore `genoma-ingest` (page/click/form/api/
// error). Pseudonimo TRONCATO a 8 caratteri, mai email/IP (regole 36/39/94); la fonte di ogni riga e'
// nella colonna dedicata e il provider `ingest` non sano e' dichiarato qui (oltre che nella barra).
// ---------------------------------------------------------------------------------------------
function bugUserLogHtml(d, view, ctx, now) {
  const cols = view.userLogColumns || {};
  const logs = bugUserLogEvents(d.events);
  const max = Number(view.userLogLimit) || 40;
  const shown = logs.slice(0, max);
  const ingestId = view.ingestProviderId || 'ingest';
  const providers = Array.isArray(d.providers) ? d.providers : [];
  const ingest = providers.find((p) => p && String(p.id) === ingestId) || null;
  const status = ingest ? String(ingest.status || 'unknown') : null;
  const level = status ? ((view.providerLevels || {})[status] || 'unknown') : 'unknown';
  const word = status ? ((view.providerLabels || {})[status] || status) : (view.ingestMissing || 'provider non dichiarato');
  const countLine = `<div class="kv">
      <span>${esc(cols.source || 'Fonte')} <b>${esc(ingestId)}</b> ${statusPill(level, ctx.map, word)}</span>
      <span>${esc(view.userLogCountLabel || 'eventi utente')} <b data-bug-log-count>${shown.length}</b> / ${logs.length}</span>
    </div>`;
  const warn = status && status !== 'ok'
    ? `<div class="note" data-bug-ingest-warn>${esc(ingestId)}: ${esc(word)} - ${esc(view.ingestWarn || '')}${ingest && ingest.note ? ' (' + esc(ingest.note) + ')' : ''}</div>`
    : '';
  const head = `<div class="gthead">${esc(view.userLogTitle || 'Log utenti (realtime)')} <span class="chip">${logs.length}</span></div>`;
  if (!logs.length) return `${head}${countLine}${warn}<div class="muted">${esc(view.userLogEmpty || 'nessun evento utente')}</div>`;

  const rows = shown.map((ev) => {
    const e = ev && typeof ev === 'object' ? ev : {};
    const f = bugEventFilterFields(e);
    const t = Date.parse(f.ts);
    const when = Number.isFinite(t)
      ? `${esc(clockTime(f.ts))} <span class="muted small">${esc(humanAge(Math.max(0, now - t)))}</span>`
      : 'n/d';
    const pseudo = bugPseudonym(e.user);
    const pseudoHtml = pseudo
      ? `<code title="${esc(view.userLogTruncated || '')}">${esc(pseudo.short)}</code>${pseudo.truncated ? ' <span class="muted small">+</span>' : ''}`
      : `<span class="muted">${esc(view.userLogAnon || 'anonimo')}</span>`;
    const timing = bugEventTiming(e);
    const result = timing.durationMs == null && !timing.outcome ? 'n/d'
      : `${timing.durationMs == null ? 'n/d' : esc(timing.durationMs) + ' ms'}${timing.outcome ? ' · ' + esc(timing.outcome) : ''}`;
    return `<tr data-bug-log-row data-bug-product="${esc(f.product)}" data-bug-platform="${esc(f.platform)}"
        data-bug-severity="${esc(f.severity)}" data-bug-source="${esc(f.source)}"
        data-bug-status="${esc(f.status)}" data-bug-event-type="${esc(f.eventType)}"
        data-bug-ts="${esc(f.ts)}" data-bug-search="${esc(f.search)}">
      <td data-label="${esc(cols.time || 'Ora')}">${when}</td>
      <td data-label="${esc(cols.product || 'Prodotto')}">${esc(projectLabel(f.product))}</td>
      <td data-label="${esc(cols.user || 'Pseudonimo')}">${pseudoHtml}</td>
      <td data-label="${esc(cols.type || 'Tipo')}"><span class="chip">${esc(f.eventType || 'n/d')}</span></td>
      <td data-label="${esc(cols.route || 'Route')}">${e.route ? `<code>${esc(e.route)}</code>` : '<span class="muted">n/d</span>'}</td>
      <td data-label="${esc(cols.platform || 'Piattaforma')}"><span class="chip">${esc(f.platform || 'unknown')}</span></td>
      <td data-label="${esc(cols.result || 'Durata / esito')}">${result}</td>
      <td data-label="${esc(cols.source || 'Fonte')}"><span class="chip">${esc(f.source || 'n/d')}</span></td>
    </tr>`;
  }).join('');

  return `${head}${countLine}${warn}<div class="tablewrap"><table class="rtable buglogtable" data-bug-log-table><thead><tr>
      <th>${esc(cols.time || 'Ora')}</th><th>${esc(cols.product || 'Prodotto')}</th>
      <th>${esc(cols.user || 'Pseudonimo')}</th><th>${esc(cols.type || 'Tipo')}</th>
      <th>${esc(cols.route || 'Route')}</th><th>${esc(cols.platform || 'Piattaforma')}</th>
      <th>${esc(cols.result || 'Durata / esito')}</th><th>${esc(cols.source || 'Fonte')}</th>
    </tr></thead><tbody>${rows}</tbody></table></div>`;
}

function bugProvidersHtml(d, view, ctx) {
  const list = Array.isArray(d.providers) ? d.providers : [];
  const head = `<div class="gthead">${esc(view.providersTitle || 'Provider')} <span class="chip">${list.length}</span></div>`;
  if (!list.length) {
    return `${head}<div class="muted">nessun provider dichiarato nello snapshot: non sappiamo chi ha risposto</div>`;
  }
  const items = list.map((p) => {
    const x = p && typeof p === 'object' ? p : {};
    const status = String(x.status || 'unknown');
    const level = (view.providerLevels || {})[status] || 'unknown';
    const word = (view.providerLabels || {})[status] || status;
    const note = x.note ? ` <span class="muted small">${esc(x.note)}</span>` : '';
    return `<li data-bug-provider="${esc(x.id || 'n/d')}" data-status="${esc(status)}">`
      + `${statusPill(level, ctx.map, (x.id || 'n/d') + ' · ' + word)}${note}</li>`;
  }).join('');
  return `${head}<ul class="bugprov">${items}</ul>`;
}

function bugLiveHtml(view) {
  const url = view.liveUrl ? `<code class="small">${esc(view.liveUrl)}</code>` : '';
  const note = view.liveNote ? `<span class="muted small">${esc(view.liveNote)}</span>` : '';
  return `<div class="buglive" data-bug-livebar>
    <button type="button" class="btn btn-secondary" data-bug-live="off" aria-pressed="false"
      title="${esc(view.liveNote || 'live')}">${iconSvg('radio')}<span>${esc(view.liveLabel || 'Live')}</span></button>
    <span class="muted small" data-bug-live-state role="status" aria-live="polite">${esc(view.liveOff || 'spento')}</span>
    ${url}${note}</div>`;
}

function bodyBugMonitor(d, ctx = {}) {
  const view = (ctx.map && ctx.map.bugMonitorView) || {};
  const now = Number.isFinite(Number(ctx.now)) ? Number(ctx.now) : Date.now();
  const k = bugKpis(d);
  const events = Array.isArray(d.events) ? d.events : [];
  const demo = d.sample === true || ctx.demo === true;

  // Un campione dichiarato non deve MAI sembrare un dato vero (regola 80.4).
  const sampleNote = demo
    ? `<div class="note" data-bug-sample>${esc(view.sample || 'dati di esempio')}</div>` : '';

  // Staleness DICHIARATA: quando lo snapshot e' stato preso e se e' vecchio (soglie dalla mappa).
  const genAt = d.generatedAt || d.updatedAt || null;
  const genT = Date.parse(genAt);
  const ageMin = Number.isFinite(genT) ? Math.max(0, Math.round((now - genT) / 60000)) : null;
  const warnMin = Number(view.staleWarnMin) || 15;
  const staleMin = Number(view.staleAfterMin) || 60;
  const staleLevel = ageMin == null ? 'unknown' : (ageMin > staleMin ? 'critical' : (ageMin > warnMin ? 'warn' : 'ok'));
  const staleText = ageMin == null ? 'istante non dichiarato'
    : humanAge(ageMin * 60000) + (staleLevel === 'critical' ? ' - STANTIO' : (staleLevel === 'warn' ? ' - da aggiornare' : ''));
  const snapLine = `<div class="kv">
      <span>${esc(view.generatedLabel || 'snapshot')} <b>${esc(genAt ? clockTime(genAt) : 'n/d')}</b>
        <span class="muted">(${esc(staleText)})</span></span>
      ${staleLevel === 'ok' ? '' : statusPill(staleLevel, ctx.map, staleLevel === 'critical' ? 'stantio' : (staleLevel === 'warn' ? 'vecchio' : 'ne so'))}
    </div>`;

  // FILTRI (contratto §5.1): prodotto, piattaforma, severita, fonte, stato, periodo, ricerca.
  const products = (Array.isArray(d.products) && d.products.length ? d.products : bugValues(events, 'product'))
    .map((p) => ({ value: String(p), label: projectLabel(String(p)) }));
  const platforms = [...new Set([
    ...bugValues(events, 'platform'),
    ...Object.values(d.byProduct && typeof d.byProduct === 'object' ? d.byProduct : {})
      .flatMap((x) => (x && Array.isArray(x.platforms) ? x.platforms : [])),
  ])].filter(Boolean).map((p) => ({ value: p, label: p }));
  const severities = [...new Set([...(view.severities || []), ...bugValues(events, 'severity')])]
    .map((s) => ({ value: s, label: s }));
  const sources = [...new Set([...(view.sources || []), ...bugValues(events, 'source')])]
    .map((s) => ({ value: s, label: s }));
  const statuses = [...new Set([...(view.statuses || []), ...bugValues(events, 'status')])]
    .map((s) => ({ value: s, label: s }));
  // "Tipo evento" (page/click/form/api/error/...): catalogo dichiarato + cio' che lo snapshot porta.
  const eventTypes = [...new Set([...(view.eventTypes || []), ...events.map((ev) => bugEventType(ev))])]
    .filter(Boolean).map((t) => ({ value: t, label: t }));
  const periods = (view.periods || []).map((p) => ({ value: p.id, label: p.label }));
  const filters = `<div class="filterpanel bugfilters" data-bug-filters>
      ${bugFilterSelect('product', (view.filters || {}).product || 'Prodotto', products, view.filterAll || 'tutti')}
      ${bugFilterSelect('platform', (view.filters || {}).platform || 'Piattaforma', platforms, view.filterAll || 'tutti')}
      ${bugFilterSelect('severity', (view.filters || {}).severity || 'Severita', severities, view.filterAll || 'tutte')}
      ${bugFilterSelect('eventType', (view.filters || {}).eventType || 'Tipo evento', eventTypes, view.filterAll || 'tutti')}
      ${bugFilterSelect('source', (view.filters || {}).source || 'Fonte', sources, view.filterAll || 'tutte')}
      ${bugFilterSelect('status', (view.filters || {}).status || 'Stato', statuses, view.filterAll || 'tutti')}
      ${bugFilterSelect('period', (view.filters || {}).period || 'Periodo', periods, view.filterAll || 'tutti')}
      <label class="search">${esc((view.filters || {}).q || 'Cerca')}
        <input type="search" data-bug-filter="q" placeholder="${esc(view.searchPlaceholder || 'cerca')}"
          aria-label="${esc((view.filters || {}).q || 'Cerca')}"></label>
    </div>`;

  // KPI (contratto §5.2): numeri dal payload, `n/d` quando la fonte non li dichiara.
  const af = k.autofix || { status: 'unknown', counts: {}, total: 0 };
  const afLevel = (view.autofixLevels || {})[af.status] || 'unknown';
  const afWord = (view.autofixLabels || {})[af.status] || af.status;
  const afExtra = af.total
    ? ` <span class="muted small">(${esc(af.counts.blocked || 0)} bloccati / ${esc(af.total)})</span>` : '';
  const lastText = k.lastEventAt
    ? `${esc(clockTime(k.lastEventAt))} <span class="muted small">${esc(humanAge(Math.max(0, now - Date.parse(k.lastEventAt))))}</span>`
    : 'n/d';
  const kpis = `<div class="kv" data-bug-kpi>
      <span>${esc((view.kpi || {}).events || 'eventi')} <b>${bugNum(k.events)}</b></span>
      <span>${esc((view.kpi || {}).errors || 'errori')} <b>${bugNum(k.errors)}</b></span>
      <span>${esc((view.kpi || {}).fatal || 'fatali')} <b>${bugNum(k.fatal)}</b></span>
      <span>${esc((view.kpi || {}).open || 'aperti')} <b>${bugNum(k.open)}</b></span>
      <span>${esc((view.kpi || {}).lastEvent || 'ultimo evento')} <b>${lastText}</b></span>
      <span>${esc((view.kpi || {}).autofix || 'autofix')} ${statusPill(afLevel, ctx.map, afWord)}${afExtra}</span>
    </div>`;

  // STATO PER PRODOTTO (contratto §3 `byProduct`): collassato, non ruba spazio alla tabella.
  const byProduct = d.byProduct && typeof d.byProduct === 'object' ? d.byProduct : {};
  const prodRows = Object.entries(byProduct).map(([id, x]) => {
    const p = x && typeof x === 'object' ? x : {};
    const hLevel = (view.healthLevels || {})[p.health] || 'unknown';
    const aLevel = (view.autofixLevels || {})[p.autofix] || 'unknown';
    const cols = view.byProductColumns || {};
    return `<tr><td data-label="${esc(cols.product || 'Prodotto')}"><b>${esc(projectLabel(id))}</b></td>
      <td data-label="${esc(cols.health || 'Salute')}">${statusPill(hLevel, ctx.map, p.health || 'unknown')}</td>
      <td data-label="${esc(cols.autofix || 'Autofix')}">${statusPill(aLevel, ctx.map, (view.autofixLabels || {})[p.autofix] || p.autofix || 'unknown')}</td>
      <td data-label="${esc(cols.platforms || 'Piattaforme')}">${esc((p.platforms || []).join(', ') || 'n/d')}</td>
      <td data-label="${esc(cols.lastSeen || 'Ultimo evento')}">${p.lastSeenAt ? esc(clockTime(p.lastSeenAt)) : 'n/d'}</td>
      <td data-label="${esc(cols.errors || 'Errori')}" class="num">${bugNum(p.errors)}</td>
      <td data-label="${esc(cols.fatal || 'Fatali')}" class="num">${bugNum(p.fatal)}</td>
      <td data-label="${esc(cols.open || 'Aperti')}" class="num">${bugNum(p.open)}</td></tr>`;
  }).join('');
  const cols = view.byProductColumns || {};
  const byProductHtml = prodRows
    ? `<details class="stackbox" data-bug-byproduct><summary>${esc(view.byProductTitle || 'Stato per prodotto')}
        (${Object.keys(byProduct).length})</summary>
       <div class="tablewrap"><table class="rtable"><thead><tr>
        <th>${esc(cols.product || 'Prodotto')}</th><th>${esc(cols.health || 'Salute')}</th>
        <th>${esc(cols.autofix || 'Autofix')}</th><th>${esc(cols.platforms || 'Piattaforme')}</th>
        <th>${esc(cols.lastSeen || 'Ultimo evento')}</th><th class="num">${esc(cols.errors || 'Errori')}</th>
        <th class="num">${esc(cols.fatal || 'Fatali')}</th><th class="num">${esc(cols.open || 'Aperti')}</th>
       </tr></thead><tbody>${prodRows}</tbody></table></div></details>`
    : '';

  // DICHIARATO NON LEGGIBILE: un buco si vede, non si nasconde (contratto §3 `unreadable`).
  const unreadable = Array.isArray(d.unreadable) ? d.unreadable : [];
  const unreadableHtml = `<div class="gthead">${esc(view.unreadableTitle || 'Dichiarato non leggibile')}
      <span class="chip">${unreadable.length}</span></div>`
    + (unreadable.length
      ? `<ul class="incidents" data-bug-unreadable>${unreadable.map((u) => `<li>${esc(String(u))}</li>`).join('')}</ul>`
      : `<div class="muted" data-bug-unreadable>${esc(view.unreadableEmpty || 'niente di illeggibile')}</div>`);

  // `bugFilterSelect` per il periodo usa `filterAll` come "tutti": qui il default e' "tutte le ore".

  // ORDINE DEL TELAIO (contratto §5): filtri -> KPI -> tabella (col dettaglio) -> log utenti ->
  // provider -> live.
  return `${sampleNote}${snapLine}${filters}${kpis}
    ${bugTableHtml(d, view, ctx, now)}
    ${bugUserLogHtml(d, view, ctx, now)}
    ${bugProvidersHtml(d, view, ctx)}
    ${byProductHtml}
    ${unreadableHtml}
    ${bugLiveHtml(view)}
    <div class="muted small">${esc(view.detailLocalNote || '')}</div>`;
}

// ---------------------------------------------------------------------------------------------
// TAB PORTFOLIO (Portfolio Control Center). Il registro `.genome/governance.json` e' la FONTE UNICA:
// qui si mostra il modello derivato (`shared/governance.mjs`), con i controlli come STATO (mai
// bottoni: la policy non si cambia da una dashboard di lettura). Registro assente/illeggibile =>
// si DICHIARA, mai numeri finti.
// ---------------------------------------------------------------------------------------------
function portfolioControlHtml(c, view, map) {
  const words = (view.controlWords || {})[c.id] || {};
  const levels = (view.controlLevels || {})[c.id] || {};
  const word = words[c.value] || c.value;
  const level = levels[c.value] || 'unknown';
  return `<tr data-portfolio-control="${esc(c.id)}" data-value="${esc(c.value)}">
    <td data-label="${esc(view.controlLabels ? 'Controllo' : 'Controllo')}"><b>${esc((view.controlLabels || {})[c.id] || c.id)}</b></td>
    <td data-label="Stato">${statusPill(level, map, word)}</td>
    <td data-label="${esc(view.controlBasisLabel || 'derivazione')}" class="muted small">${esc(c.basis || '-')}</td></tr>`;
}

function bodyPortfolio(d, ctx = {}) {
  const view = (ctx.map && ctx.map.portfolioView) || {};
  const raw = d && typeof d === 'object' ? d : {};
  // Il contratto e' `data.portfolio` (gia' normalizzato dal collettore). Il registro grezzo si accetta
  // come difesa (pannello locale/lettura diretta): la normalizzazione e' la STESSA funzione, mai una copia.
  const g = raw.portfolio && typeof raw.portfolio === 'object' && raw.portfolio.ok
    ? raw.portfolio
    : normalizeGovernance(raw.registry || null);
  if (!g || g.ok !== true) {
    return `<div class="nablock" data-portfolio-unreadable>${esc(view.unreadable || 'registro non leggibile')}:
      ${esc((g && g.reason) || raw.reason || 'motivo non dichiarato')}</div>`;
  }

  const kp = g.kpis || {};
  const kpis = `<div class="kpis portkpis">
      <div class="kpi"><span class="k">${esc((view.kpi || {}).development || 'Development')}</span>
        <span class="v" data-portfolio-kpi="development">${bugNum(kp.development)}</span></div>
      <div class="kpi"><span class="k">${esc((view.kpi || {}).marketing || 'Marketing')}</span>
        <span class="v" data-portfolio-kpi="marketing">${bugNum(kp.marketing)}</span></div>
      <div class="kpi"><span class="k">${esc((view.kpi || {}).frozenArchive || 'Frozen archive')}</span>
        <span class="v" data-portfolio-kpi="frozen">${esc(view.frozenInfinity || '\u221e')}</span>
        <span class="muted small"><b>${bugNum(kp.frozen)}</b> ${esc(view.frozenNote || 'in archivio')}</span></div>
    </div>
    <div class="muted small">${esc(view.frozenNature || '')}</div>`;

  const genT = Date.parse(g.updatedAt || '');
  const updatedLine = `<div class="kv"><span>${esc(view.updatedLabel || 'registro aggiornato')}
      <b>${esc(Number.isFinite(genT) ? clockTime(g.updatedAt) : 'n/d')}</b>
      ${Number.isFinite(genT) ? `<span class="muted">(${esc(humanAge(Math.max(0, Date.now() - genT)))})</span>` : ''}</span>
      <span>${esc(view.sourceNote || '')}</span></div>`;

  const controls = Array.isArray(g.controls) ? g.controls : [];
  const controlsHtml = `<div class="gthead">${esc(view.controlsTitle || 'Controlli')}</div>
    <div class="tablewrap"><table class="rtable portctl"><tbody>
      ${controls.map((c) => portfolioControlHtml(c, view, ctx.map)).join('')}
    </tbody></table></div>`;

  const rows = Array.isArray(g.rows) ? g.rows : [];
  const cols = view.columns || {};
  const budgetUnit = view.budgetUnit || 'USD/mese';
  const tableRows = rows.map((r) => {
    const areaWord = (view.areaLabels || {})[r.area] || r.area;
    const pct = Number.isFinite(Number(r.progress)) ? Math.max(0, Math.min(100, Number(r.progress))) : null;
    const last = r.lastChange
      ? `<b>${esc(r.lastChange.what)}</b><div class="muted small">${esc(dayStamp(r.lastChange.at))} ${esc(clockTime(r.lastChange.at))}</div>`
      : `<span class="muted">${esc(view.lastChangeNone || 'nessun cambio registrato')}</span>`;
    return `<tr data-portfolio-product="${esc(r.id)}" data-area="${esc(r.area)}">
      <td data-label="${esc(cols.name || 'Prodotto')}"><b>${esc(r.name)}</b>
        <div class="muted small">${esc(r.id)}</div></td>
      <td data-label="${esc(cols.area || 'Area')}">${esc(areaWord)}
        <span class="muted small">${esc(r.area)}</span></td>
      <td data-label="${esc(cols.marketing || 'Marketing')}">${esc((view.marketingLabels || {})[r.marketing ? 'yes' : 'no'] || (r.marketing ? 'si' : 'no'))}</td>
      <td data-label="${esc(cols.priority || 'Priorita')}">${r.priority ? `<span class="chip">${esc(r.priority)}</span>` : '<span class="muted">n/d</span>'}</td>
      <td data-label="${esc(cols.progress || 'Progresso')}">${pct == null ? '<span class="muted">n/d</span>'
        : `${barHtml(pct, null, 'progresso ' + r.name + ' ' + pct + '%')} <span class="num small muted">${esc(pct)}%</span>`}</td>
      <td data-label="${esc(cols.budget || 'Budget mensile')}" class="num">${r.budgetUSDMonth == null
        ? `<span class="muted">${esc(view.budgetMissing || 'n/d')}</span>`
        : `${esc(fmtNum(r.budgetUSDMonth, 0))} <span class="muted small">${esc(budgetUnit)}</span>`}</td>
      <td data-label="${esc(cols.lastChange || 'Ultimo cambio')}">${last}</td></tr>`;
  }).join('');
  const productsTable = rows.length
    ? `<div class="gthead">${esc(view.productsTitle || 'Prodotti')} <span class="chip">${rows.length}</span></div>
       <div class="tablewrap"><table class="rtable porttable"><thead><tr>
        <th>${esc(cols.name || 'Prodotto')}</th><th>${esc(cols.area || 'Area')}</th>
        <th>${esc(cols.marketing || 'Marketing')}</th><th>${esc(cols.priority || 'Priorita')}</th>
        <th>${esc(cols.progress || 'Progresso')}</th><th class="num">${esc(cols.budget || 'Budget mensile')}</th>
        <th>${esc(cols.lastChange || 'Ultimo cambio')}</th></tr></thead><tbody>${tableRows}</tbody></table></div>`
    : `<div class="muted">${esc(view.empty || 'nessun prodotto nel registro')}</div>`;

  const log = Array.isArray(g.changeLog) ? g.changeLog : [];
  const logHtml = `<details class="stackbox" data-portfolio-changelog><summary>${esc(view.changeLogTitle || 'Change log')}
      (${log.length}${g.changeLogTotal > log.length ? ' / ' + g.changeLogTotal : ''})</summary>
    ${log.length
      ? `<ol class="incidents">${log.map((e) => `<li><span class="muted">${esc(clockTime(e.at))} ${esc(dayStamp(e.at))}</span> ${esc(e.what)}</li>`).join('')}</ol>`
      : `<div class="muted">${esc(view.changeLogEmpty || 'nessun cambio registrato')}</div>`}</details>`;

  const principle = g.policyPrinciple ? `<div class="src">policy: ${esc(g.policyPrinciple)}</div>` : '';
  return `${kpis}${updatedLine}${controlsHtml}${productsTable}${logHtml}${principle}`;
}

// ---------------------------------------------------------------------------------------------
// MERCATI (regole 183 + 134): la tab dei canali di vendita dei contenuti digitali. Legge SOLO il
// modello che `collect.cjs` porta nello snapshot (nessun file, nessuna rete): la sezione e identica
// su 8810 e nello snapshot pubblicato. I RICAVI si dichiarano: senza un report la pagina scrive
// "nessun report importato" col comando previsto, mai un totale a zero (che sarebbe una bugia).
// ---------------------------------------------------------------------------------------------
function bodyMarkets(d, ctx = {}) {
  const map = ctx.map || SECTIONS_MAP;
  const view = map.marketsView || {};
  const data = d && typeof d === 'object' ? d : {};
  if (data.available !== true) {
    return `<div class="nablock" data-markets-unavailable>${esc(view.unavailable || 'mappa dei mercati non disponibile')}: `
      + `${esc(data.reason || 'motivo non dichiarato')}</div>
      <div class="src">fonte attesa: <code>${esc(view.sourceFile || '.genome/markets/digital-markets.json')}</code></div>`;
  }
  const rows = Array.isArray(data.rows) ? data.rows : [];
  const counts = data.counts || {};
  const k = view.kpi || {};
  const revenue = data.revenue && typeof data.revenue === 'object' ? data.revenue : { imported: false };
  const revenueValue = revenue.imported && revenue.totals && revenue.totals.amount != null
    ? `${fmtNum(revenue.totals.amount, 2)} ${revenue.totals.currency || (view.revenue || {}).currency || 'EUR'}`
    : 'n/d';
  const kpi = (label, value, cls) => `<div class="kpi ${cls || ''}"><span class="k">${esc(label)}</span>`
    + `<span class="v">${esc(value == null ? 'n/d' : value)}</span></div>`;
  const kpis = `<div class="kpis mkpis">`
    + kpi(k.total || 'mercati', counts.total)
    + kpi(k.active || 'attivi', counts.active)
    + kpi(k.toActivate || 'da attivare', counts.toActivate)
    + kpi(k.banned || 'vietati AI', counts.banned, counts.banned > 0 ? 'critical' : '')
    + kpi(k.filtered || 'da editing umano', counts.filtered, counts.filtered > 0 ? 'warn' : '')
    + kpi(k.revenue || 'ricavi', revenueValue, revenue.imported ? '' : 'unknown')
    + `</div>`;

  const when = data.updated ? `<div class="kv"><span>${esc(view.updatedLabel || 'mappa aggiornata')}
      <b>${esc(dayStamp(data.updated) === 'n/d' ? data.updated : dayStamp(data.updated))}</b></span>
      <span>${esc(view.sourceNote || '')}</span></div>` : '';

  const cols = view.columns || {};
  const aiLabels = view.aiLabels || {};
  const aiLevels = view.aiLevels || {};
  const aiNotes = view.aiNotes || {};
  const stateLabels = view.stateLabels || {};
  const maxRows = Number(view.maxRows) || 60;
  const tableRows = rows.slice(0, maxRows).map((r) => {
    const url = safeHttpUrl(r.url, (map.projectsView || {}).urlSchemes);
    const host = url ? (() => { try { return new URL(url).host; } catch { return url; } })() : null;
    const link = url
      ? `<a href="${esc(url)}" target="_blank" rel="noopener" aria-label="apri ${esc(r.name)}">${esc(host)}</a>`
      : '<span class="muted">nessun URL dichiarato</span>';
    const accepts = r.accepts && r.accepts.length
      ? r.accepts.map((a) => `<span class="chip">${esc(a)}</span>`).join(' ')
      : '<span class="muted">n/d</span>';
    const aiLevel = aiLevels[r.aiClass] || 'unknown';
    const aiPill = statusPill(aiLevel, map, aiLabels[r.aiClass] || r.aiClass || 'n/d');
    const aiNote = aiNotes[r.aiClass] ? `<div class="muted small">${esc(aiNotes[r.aiClass])}</div>` : '';
    return `<tr data-market="${esc(r.id)}" data-ai="${esc(r.aiClass || 'undeclared')}" data-state="${esc(r.stateClass || 'sconosciuto')}">
      <td data-label="${esc(cols.market || 'Mercato')}"><b>${esc(r.name)}</b>
        ${r.type ? `<span class="chip">${esc(r.type)}</span>` : ''}
        ${r.priority ? `<span class="chip">${esc(r.priority)}</span>` : ''}
        <div class="muted small">${link}</div></td>
      <td data-label="${esc(cols.accepts || 'Accetta')}">${accepts}</td>
      <td data-label="${esc(cols.royalty || 'Royalty / fee')}">${esc(r.royalty || 'n/d')}
        <div class="muted small">fee: ${esc(r.fees == null ? 'n/d' : r.fees)}</div></td>
      <td data-label="${esc(cols.payout || 'Payout')}">${esc(r.payout || 'n/d')}</td>
      <td data-label="${esc(cols.limits || 'Limiti')}">${esc(r.limits || 'n/d')}</td>
      <td data-label="${esc(cols.ai || 'Policy AI')}">${aiPill}${aiNote}
        <div class="muted small">${esc(r.aiPolicy || 'policy non dichiarata')}</div></td>
      <td data-label="${esc(cols.status || 'Stato')}" title="classe: ${esc(stateLabels[r.stateClass] || r.stateClass || 'n/d')}">${esc(r.status || 'n/d')}</td>
      <td data-label="${esc(cols.verified || 'Verificato')}">${r.verifiedAt ? esc(dayStamp(r.verifiedAt) === 'n/d' ? r.verifiedAt : dayStamp(r.verifiedAt)) : '<span class="muted">non verificato</span>'}</td>
    </tr>`;
  }).join('');

  const table = rows.length
    ? `<div class="tablewrap"><table class="rtable mktable"><thead><tr>
        <th>${esc(cols.market || 'Mercato')}</th><th>${esc(cols.accepts || 'Accetta')}</th>
        <th>${esc(cols.royalty || 'Royalty / fee')}</th><th>${esc(cols.payout || 'Payout')}</th>
        <th>${esc(cols.limits || 'Limiti')}</th><th>${esc(cols.ai || 'Policy AI')}</th>
        <th>${esc(cols.status || 'Stato')}</th><th>${esc(cols.verified || 'Verificato')}</th>
      </tr></thead><tbody>${tableRows}</tbody></table></div>`
    : `<div class="muted">${esc(view.empty || 'nessun mercato dichiarato')}</div>`;

  // ATTIVARE ADESSO: l'ordine deciso dall'owner. Il mercato si risolve dalla mappa: se non c'e'
  // (rinominato o tolto) la riga lo DICHIARA invece di stampare un id nudo senza contesto.
  const act = view.activation || {};
  const steps = Array.isArray(data.activation) ? data.activation : [];
  const actRows = steps.map((s) => {
    const known = rows.some((r) => r.id === s.marketId);
    const badge = known ? '' : ` <span class="chip stop">${esc(act.missingMarket || 'non in mappa')}</span>`;
    return `<tr data-activation-step="${esc(s.step == null ? '' : s.step)}">
      <td data-label="${esc((act.columns || {}).step || '#')}" class="num">${esc(s.step == null ? 'n/d' : s.step)}</td>
      <td data-label="${esc((act.columns || {}).market || 'Mercato')}"><b>${esc(s.marketName)}</b>${badge}</td>
      <td data-label="${esc((act.columns || {}).product || 'Prodotto')}">${esc(s.product || 'n/d')}</td>
      <td data-label="${esc((act.columns || {}).why || 'Perche')}">${esc(s.why || 'n/d')}</td></tr>`;
  }).join('');
  const activation = steps.length
    ? `<div class="gthead">${esc(act.title || 'Attivare adesso')} <span class="chip">${steps.length}</span></div>
       <div class="muted small">${esc(act.note || '')}</div>
       <div class="tablewrap"><table class="rtable mkact"><thead><tr>
         <th class="num">${esc((act.columns || {}).step || '#')}</th>
         <th>${esc((act.columns || {}).market || 'Mercato')}</th>
         <th>${esc((act.columns || {}).product || 'Prodotto')}</th>
         <th>${esc((act.columns || {}).why || 'Perche')}</th>
       </tr></thead><tbody>${actRows}</tbody></table></div>`
    : `<div class="gthead">${esc(act.title || 'Attivare adesso')}</div>
       <div class="muted">${esc(act.empty || 'nessun ordine di attivazione dichiarato')}</div>`;

  // RICAVI: per prodotto -> canale -> importo. Nessun report -> si DICHIARA (col comando previsto):
  // un totale "0" direbbe "non hai incassato nulla", che e' un'altra cosa dal "non lo sappiamo".
  const rev = view.revenue || {};
  const revCols = rev.columns || {};
  const revCurrency = rev.currency || 'EUR';
  let revenueHtml = `<div class="gthead">${esc(rev.title || 'Ricavi')} <span class="muted small">${esc(rev.subtitle || '')}</span></div>`;
  if (revenue.imported) {
    const byProd = Array.isArray(revenue.byProduct) ? revenue.byProduct : [];
    const revRows = byProd.map((p) => {
      const chans = (p.markets || []).map((m) => `<span class="chip">${esc(m.market)}: `
        + `${esc(fmtNum(m.amount, 2))} ${esc(m.currency)}</span>`).join(' ');
      return `<tr data-revenue-product="${esc(p.product)}">
        <td data-label="${esc(revCols.product || 'Prodotto')}"><b>${esc(p.product)}</b></td>
        <td data-label="${esc(revCols.market || 'Canale')}">${chans || '<span class="muted">n/d</span>'}</td>
        <td class="num" data-label="${esc(revCols.amount || 'Importo')}">${esc(fmtNum(p.total, 2))} ${esc(revCurrency)}</td></tr>`;
    }).join('');
    const totals = revenue.totals || {};
    const totalLine = revenue.mixed
      ? `<div class="muted small">${esc(rev.mixed || 'piu valute nel report')}</div>`
      : `<div class="kv"><span>${esc(rev.totalLabel || 'totale')}
          <b>${esc(fmtNum(totals.amount, 2))} ${esc(totals.currency || revCurrency)}</b></span>
          <span>${esc(rev.rowsUnit || 'righe')} <b>${esc((revenue.rows || []).length)}</b></span></div>`;
    revenueHtml += `<div class="tablewrap"><table class="rtable mkrev"><thead><tr>
        <th>${esc(revCols.product || 'Prodotto')}</th><th>${esc(revCols.market || 'Canale')}</th>
        <th class="num">${esc(revCols.amount || 'Importo')}</th></tr></thead><tbody>${revRows}</tbody></table></div>${totalLine}`;
  } else {
    revenueHtml += `<div class="nablock" data-markets-revenue-missing>${esc(rev.missingTitle || 'nessun report ricavi importato')}`
      + `${revenue.reason ? ': ' + esc(revenue.reason) : ''}. ${esc(rev.missingNote || '')}</div>
      <div class="src">${esc(rev.commandLabel || 'comando previsto')}: <code>${esc(rev.command || '')}</code>
        - atteso in <code>${esc(rev.file || '.genome/markets/revenue.json')}</code></div>`;
  }

  const research = data.research && data.research.report
    ? `<div class="muted small">${esc((view.research || {}).title || 'Ricerca')}: <code>${esc(data.research.report)}</code>`
      + `${data.research.note ? ' - ' + esc(data.research.note) : ''}</div>`
    : '';
  return `${kpis}${when}${table}${activation}${revenueHtml}${research}`;
}

// ---------------------------------------------------------------------------------------------
// BONIFICA PER ERRORE (tab `autofix`, design 2026-11-16 §4.3/§5): per ogni prodotto la release
// servita, la fonte macchina e POI una riga per errore con lo stato REALE e PROGRESSIVO. Legge SOLO
// il modello che `collect.cjs` porta nello snapshot (nessun file, nessuna rete): cosi' la sezione e'
// identica su 8810 e su Pages (regola 87). Fonte assente -> "bonifica non ancora eseguita" + comando.
// ---------------------------------------------------------------------------------------------
function bodySanitize(d, ctx = {}) {
  const view = (ctx.map && ctx.map.sanitizeView) || {};
  const labels = view.stateLabels || {};
  const levels = view.stateLevels || {};
  // Data + ora in due parti (data sopra, ora sotto): formatter LOCALE, cosi' la funzione non dipende
  // da helper nati in altre sezioni (autosufficienza: la sezione si regge da sola sul solo modello).
  const sanWhen = (iso) => {
    if (!iso) return { date: 'n/d', time: '' };
    const dd = new Date(iso);
    if (Number.isNaN(dd.getTime())) return { date: 'n/d', time: '' };
    const p = (n) => String(n).padStart(2, '0');
    return {
      date: p(dd.getDate()) + '/' + p(dd.getMonth() + 1) + '/' + dd.getFullYear(),
      time: p(dd.getHours()) + ':' + p(dd.getMinutes()),
    };
  };
  if (!d || d.available !== true) {
    const reason = (d && d.reason) || view.emptyNote || 'nessun dato di bonifica';
    return `<div class="nablock">${esc(view.empty || 'bonifica non ancora eseguita')}: ${esc(reason)}</div>
      <div class="src">comando: <code>${esc(view.command || '')}</code> ${esc(view.commandHint || '')}</div>`;
  }
  const projects = Array.isArray(d.projects) ? d.projects : [];
  const c = d.counts || {};
  const k = view.kpi || {};
  const kpi = (label, v, cls) => `<div class="kpi ${cls || ''}"><span class="k">${esc(label)}</span>`
    + `<span class="v">${esc(v == null ? 'n/d' : v)}</span></div>`;
  const kpis = `<div class="kpis">`
    + kpi(k.projects || 'prodotti', c.projects)
    + kpi(k.archived || 'archiviati', c.archived)
    + kpi(k.newSinceCutoff || 'nuovi dal taglio', c.newSinceCutoff)
    + kpi(k.closed || 'bonificati', c.closed)
    + kpi(k.stillVisible || 'ancora visibili', c.stillVisible, c.stillVisible > 0 ? 'critical' : '')
    + kpi(k.noEvidence || 'senza prova', c.noEvidence, c.noEvidence > 0 ? 'warn' : '')
    + kpi(k.open || 'aperti', c.open)
    + `</div>`;

  const rlab = view.releaseLabels || {};
  const slab = view.sourceLabels || {};
  const cols = view.columns || {};
  const maxRows = Number(view.maxRowsPerProject) || 60;

  const blocks = projects.map((p) => {
    const rel = (p && p.release) || null;
    const relLevel = !rel ? 'unknown' : (rel.live === true ? 'ok' : (rel.live === false ? 'warn' : 'unknown'));
    const relWord = !rel ? (rlab.unknown || 'release non nota')
      : (rel.live === true ? (rlab.live || 'live')
        : (rel.live === false ? (rlab.notLive || 'non live') : (rlab.unknown || 'release non nota')));
    const relChip = rel
      ? `<span class="badge pill ${esc(relLevel)}">${esc('release ' + (rel.version || 'n/d'))}</span>
         <span class="badge pill ${esc(relLevel)}">${esc(relWord)}</span>
         ${rel.commit ? `<span class="muted small">${esc(rel.commit)}</span>` : ''}
         ${rel.builtAt ? `<span class="muted small">build ${esc(sanWhen(rel.builtAt).date)} ${esc(sanWhen(rel.builtAt).time)}</span>` : ''}`
      : `<span class="badge pill unknown">${esc(rlab.unknown || 'release non nota')}</span>`;
    const src = (p && p.source) || null;
    const srcLevel = !src ? 'unknown' : (src.reachable === true ? 'ok' : (src.reachable === false ? 'warn' : 'unknown'));
    const srcWord = !src ? (slab.unknown || 'fonte non nota')
      : (src.reachable === true ? (slab.reachable || 'raggiungibile')
        : (src.reachable === false ? (slab.unreachable || 'non raggiungibile') : (slab.unknown || 'fonte non nota')));
    const srcChip = `<span class="badge pill ${esc(srcLevel)}">${esc('fonte: ' + ((src && src.id) || 'n/d'))}</span>
      <span class="muted small">${esc(srcWord)}</span>`;
    const pc = (p && p.counts) || {};
    const cv = (v) => esc(v == null ? 'n/d' : v);
    const counts = `<div class="kv">
        <span>${esc(k.archived || 'archiviati')} <b>${cv((p && p.archive && p.archive.archived))}</b></span>
        <span>${esc(k.newSinceCutoff || 'nuovi dal taglio')} <b>${cv(pc.newSinceCutoff)}</b></span>
        <span>${esc(k.closed || 'bonificati')} <b>${cv(pc.closed)}</b></span>
        <span>${esc(k.stillVisible || 'ancora visibili')} <b>${cv(pc.stillVisible)}</b></span>
        <span>${esc(k.noEvidence || 'senza prova')} <b>${cv(pc.noEvidence)}</b></span>
        <span>${esc(k.open || 'aperti')} <b>${cv(pc.open)}</b></span>
      </div>`;
    const al = view.archiveLabels || {};
    const arch = (p && p.archive) || {};
    const archLine = arch.available
      ? `<div class="kv"><span>${esc(al.archived || 'archiviati')} <b>${cv(arch.archived)}</b></span>`
        + `<span>${esc(al.cutoff || 'taglio')} <b>${esc(sanWhen(arch.cutoffAt).date)} ${esc(sanWhen(arch.cutoffAt).time)}</b></span>`
        + `${arch.lastRunId ? `<span class="muted small">${esc(arch.lastRunId)}</span>` : ''}</div>`
      : `<div class="muted small">${esc(al.unavailable || 'archivio non eseguito')}</div>`;
    const items = Array.isArray(p && p.items) ? p.items.slice(0, maxRows) : [];
    const body = items.length ? items.map((it) => {
      const st = String((it && it.state) || 'no-evidence');
      const lvl = levels[st] || 'unknown';
      const word = labels[st] || st;
      const link = it && typeof it.link === 'string' && /^https?:\/\//i.test(it.link)
        ? `<a href="${esc(it.link)}" target="_blank" rel="noopener" aria-label="apri la fonte">${iconSvg('search')}</a>`
        : '<span class="muted">-</span>';
      const seen = it && it.lastSeen
        ? `${esc(sanWhen(it.lastSeen).date)}<span class="muted small"> ${esc(sanWhen(it.lastSeen).time)}</span>`
        : '<span class="muted">n/d</span>';
      const occ = it && it.occurrencesAfter != null ? esc(it.occurrencesAfter) : esc(view.noOccurrences || 'n/d');
      const closedIn = it && it.closedInVersion ? esc(it.closedInVersion) : '<span class="muted">-</span>';
      const reason = it && it.reason ? `<div class="muted small">${esc(it.reason)}</div>` : '';
      return `<tr data-sanitize-item="${esc((it && it.id) || '')}" data-sanitize-state="${esc(st)}">
        <td data-label="${esc(cols.kind || 'Tipo')}"><span class="chip">${esc((it && it.kind) || 'n/d')}</span></td>
        <td data-label="${esc(cols.title || 'Errore')}">${esc((it && it.title) || (it && it.id) || 'n/d')}${reason}</td>
        <td data-label="${esc(cols.state || 'Stato')}">${statusPill(lvl, ctx.map, word)}</td>
        <td data-label="${esc(cols.closedInVersion || 'Chiusa in')}">${closedIn}</td>
        <td data-label="${esc(cols.occurrencesAfter || 'Occorrenze')}" class="num">${occ}</td>
        <td data-label="${esc(cols.lastSeen || 'Ultimo')}">${seen}</td>
        <td data-label="${esc(cols.source || 'Fonte')}">${link}</td></tr>`;
    }).join('') : `<tr><td colspan="7" class="muted">${esc(view.noItems || 'nessun errore tracciato per questo prodotto')}</td></tr>`;
    const table = `<div class="tablewrap"><table class="rtable"><thead><tr>
        <th>${esc(cols.kind || 'Tipo')}</th><th>${esc(cols.title || 'Errore')}</th>
        <th>${esc(cols.state || 'Stato')}</th><th>${esc(cols.closedInVersion || 'Chiusa in')}</th>
        <th class="num">${esc(cols.occurrencesAfter || 'Occorrenze')}</th><th>${esc(cols.lastSeen || 'Ultimo')}</th>
        <th>${esc(cols.source || 'Fonte')}</th></tr></thead><tbody>${body}</tbody></table></div>`;
    return `<div class="sanblock" data-sanitize-project="${esc((p && p.id) || '')}">
      <div class="sanhead">${esc(projectLabel((p && p.id) || ''))} ${relChip} ${srcChip}</div>
      ${counts}${archLine}${table}</div>`;
  }).join('');

  const updated = d.generatedAt
    ? `<div class="muted small">${esc(view.updatedLabel || 'aggiornato')} ${esc(clockTime(d.generatedAt))}</div>` : '';
  const emptyProjects = projects.length
    ? '' : `<div class="note">${esc(view.empty || 'bonifica non ancora eseguita')}: ${esc(view.emptyNote || '')}</div>`;
  return `${kpis}${emptyProjects}${blocks}${updated}`;
}

// ---------------------------------------------------------------------------------------------
// CALENDARIO (tab `calendario`, direttiva 2026-12-03). Una VERA calendar app mese: griglia lun-dom,
// celle con i numeri REALI del giorno (chiamate, minuti, messaggi, media) dalla sezione `tracking`,
// dettaglio giorno col backup (ciphertext, zero-knowledge), filtri per tipo, export periodo.
//
// La sezione `calendar` e' COMPOSTA da `tracking` + `backups` (COMPOSERS) perche' non esiste nello
// snapshot del Worker: cosi' il motore resta generico e aggiungere una vista composta = una voce.
// Il render e' PURO: lo usano sia la pagina sia `app.js` (navigazione client-side, stessa funzione).
// ---------------------------------------------------------------------------------------------
function composeCalendarSection(byId) {
  const trk = byId.get('tracking');
  const bak = byId.get('backups');
  const trkOk = !!(trk && trk.status === 'ok' && trk.data && typeof trk.data === 'object');
  const bakOk = !!(bak && bak.status === 'ok' && bak.data && typeof bak.data === 'object');
  const demo = !!(trk && trk.demo) || !!(bak && bak.demo);

  const trackRows = trkOk && Array.isArray(trk.data.rows) ? trk.data.rows : [];
  const days = trackRows.map((r) => ({
    day: r && typeof r.day === 'string' ? r.day : null,
    calls: Number(r && r.calls) || 0,
    minutes: Number(r && r.minutes) || 0,
    messages: Number(r && r.messages) || 0,
    media: Number(r && r.media) || 0,
    lastEvent: (r && r.lastEvent) || null,
  })).filter((r) => !!r.day);

  // `creato` puo' essere ISO o `YYYY-MM-DD HH:MM:SS` (D1): il giorno e' la stessa convenzione del
  // Worker (`substr(created_at,1,10)`), cosi' il calendario e i giorni dell'API non divergono mai.
  const backupRows = bakOk && Array.isArray(bak.data.rows) ? bak.data.rows : [];
  const backups = backupRows.map((r) => {
    const creato = r && r.creato ? String(r.creato) : '';
    const day = /^\d{4}-\d{2}-\d{2}/.test(creato) ? creato.slice(0, 10) : null;
    return {
      id: (r && r.id) || null,
      day,
      creato: creato || null,
      bytes: Number(r && r.bytes) || 0,
      sha256: (r && r.sha256) || null,
      stato: (r && r.stato) || null,
      account: (r && r.account) || null,
    };
  }).filter((r) => !!r.day);

  const missing = [];
  if (!trkOk) missing.push('tracking');
  if (!bakOk) missing.push('backups');
  const status = (trkOk || bakOk) ? 'ok' : 'unavailable';
  // `generatedAt` dentro `data`: la freschezza della card (health.mjs) lo legge da `section.data`.
  const generatedAt = (trkOk && trk.data.generatedAt) || (bakOk && bak.data.generatedAt) || null;
  return {
    status,
    source: 'D1 track_daily + D1 backups via /api/state',
    reason: missing.length ? ('fonti assenti: ' + missing.join(', ') + ' - i giorni senza fonte restano unknown') : null,
    data: { days, backups, trackingOk: trkOk, backupsOk: bakOk, missing, generatedAt },
    demo,
  };
}

function composeMessagesSection(byId, def) {
  const existing = byId.get('messagesHub');
  if (existing && typeof existing === 'object') {
    return existing;
  }
  return {
    status: 'ok',
    source: (def && def.source) || 'GET /api/my/backups (audio + metadata + media decifrati solo in RAM)',
    reason: null,
    data: {
      locked: true,
      loading: false,
      error: null,
      noMetadata: false,
      calls: [],
      whatsapp: [],
    },
  };
}

const COMPOSERS = { calendar: composeCalendarSection, messages: composeMessagesSection };

function calActiveTypes(types, filters) {
  const out = {};
  for (const f of Array.isArray(filters) ? filters : []) {
    if (!f || !f.id) continue;
    out[f.id] = !(types && types[f.id] === false);
  }
  return out;
}

function calDayName(dayKey, view) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dayKey == null ? '' : dayKey));
  if (!m) return 'n/d';
  const months = (view && view.months) || MONTHS_IT;
  const md = Number(m[2]) - 1;
  return Number(m[3]) + ' ' + (months[md] || (md + 1));
}

function calCellHtml(cell, model, selected, active, view, focusInfo) {
  if (!cell) return '<span class="calcell is-blank" aria-hidden="true"></span>';
  const badges = dayBadges(cell, view.filters).filter((b) => active[b.id] !== false);
  // I MINUTI non sono un filtro (la toolbar filtra Voce/WhatsApp/SMS/Media) ma sono un numero del
  // giorno: si mostrano SEMPRE nella cella quando > 0, cosi' "minuti" non sparisce dalla vista.
  if (cell.has && Number(cell.minutes) > 0 && !badges.some((b) => b.key === 'minutes')) {
    badges.push({ id: 'minutes', key: 'minutes', label: (view.labels && view.labels.minutes) || 'minuti', value: cell.minutes });
  }
  const months = view.months || MONTHS_IT;
  const aria = cell.n + ' ' + (months[model.monthIndex] || '') + ' ' + model.year
    + (badges.length ? ', ' + badges.map((b) => b.value + ' ' + (b.label || b.key)).join(', ') : ', nessun dato');
  const cls = ['calcell'];
  if (cell.today) cls.push('is-today');
  if (selected === cell.key) cls.push('is-selected');
  cls.push(cell.has ? 'has-data' : 'is-empty');
  const body = badges.map((b) => `<span class="calbadge"><span class="caldot" data-type="${esc(b.id)}" aria-hidden="true"></span>`
    + `<span class="calbt">${esc(b.value)}</span></span>`).join('');
  // Roving tabindex: UN solo giorno e' raggiungibile con Tab (quello selezionato o oggi), gli altri
  // -1 e si raggiungono con le frecce (ARIA grid).
  const tabindex = focusInfo ? focusInfo.tabindex : (selected === cell.key ? 0 : -1);
  const isSelected = focusInfo ? !!focusInfo.selected : (selected === cell.key);
  return `<button type="button" class="${esc(cls.join(' '))}" data-cal-day="${esc(cell.key)}" role="gridcell"`
    + ` tabindex="${tabindex}" aria-selected="${isSelected ? 'true' : 'false'}"`
    + ` aria-label="${esc(aria)}"><span class="calnum">${esc(cell.n)}</span>`
    + `<span class="calbadges">${body}</span></button>`;
}

function calEntriesHtml(agg, view) {
  const labels = view.labels || {};
  const rows = [];
  for (const f of Array.isArray(view.filters) ? view.filters : []) {
    if (!f || !f.id) continue;
    let value;
    if (f.source === false) {
      value = `<span class="badge pill unknown">${esc(labels.unknownSource || 'non tracciato')}</span>`;
    } else {
      const v = agg ? Number(agg[f.key]) || 0 : null;
      value = v == null ? `<span class="muted">${esc(labels.noData || 'n/d')}</span>` : esc(fmtNum(v, 0));
    }
    const extra = f.key === 'minutes' && agg && (Number(agg.minutes) || 0) > 0
      ? ` <span class="muted small">(${esc(fmtDuration(agg.minutes))})</span>` : '';
    rows.push(`<li data-cal-entry="${esc(f.id)}"><b>${esc(f.label || f.id)}</b> ${value}${extra}</li>`);
  }
  return `<ul class="calentries">${rows.join('')}</ul>`;
}

function calBackupsHtml(backups, view) {
  const labels = view.labels || {};
  const list = Array.isArray(backups) ? backups : [];
  if (!list.length) return `<div class="gthead">${esc(labels.backupTitle || 'Backup del giorno')}</div>`
    + `<div class="muted">${esc(labels.noBackup || 'nessun backup in questo giorno')}</div>`;
  const rows = list.slice(0, 12).map((b) => {
    const name = b.id ? String(b.id) : 'backup';
    const size = Number.isFinite(Number(b.bytes)) ? fmtNum(b.bytes, 0) + ' ' + esc(labels.bytes || 'byte') : 'n/d';
    const sha = b.sha256 ? `<span class="muted small">sha256 ${esc(String(b.sha256).slice(0, 12))}...</span>` : '';
    const stato = b.stato ? `<span class="chip">${esc(b.stato)}</span>` : '';
    const dl = b.id
      ? `<button type="button" class="cbtn" data-dl-backup="${esc(b.id)}" aria-label="${esc(labels.backupDownload || 'Scarica')} ${esc(name)}">`
        + `${iconSvg('download')}<span>${esc(labels.backupDownload || 'Scarica')}</span></button>`
      : '<span class="muted small">n/d</span>';
    return `<tr data-cal-backup="${esc(name)}"><td data-label="${esc(labels.backupTitle || 'Backup')}">`
      + `<b>${esc(name.slice(0, 20))}</b> ${stato}<div class="muted small">${size} ${sha}</div></td>`
      + `<td data-label="cifratura"><span class="chip">${esc(labels.cipher || 'AES-256-GCM')}</span>`
      + `<div class="muted small">${esc(labels.zeroKnowledge || 'ciphertext: il pannello non decifra')}</div></td>`
      + `<td data-label="${esc(labels.actions || 'Azioni')}">${dl}</td></tr>`;
  }).join('');
  return `<div class="gthead">${esc(labels.backupTitle || 'Backup del giorno')} <span class="chip">${list.length}</span></div>`
    + `<div class="tablewrap"><table class="rtable calbackups"><tbody>${rows}</tbody></table></div>`;
}

// TIMELINE del giorno (direttiva 2026-12-04): una riga per voce reale (ora, tipo, contatto/gruppo,
// durata/conteggio) e, per i media con blob, player inline decifrato in RAM + download singolo.
// I pulsanti riusano i gestori del pannello: `data-msg-play` e `data-dl-media` (nessun doppione).
function calTimelineHtml(items, view, activePlayer, limit) {
  const labels = (view && view.labels) || {};
  const list = Array.isArray(items) ? items : [];
  if (!list.length) return '';
  // T-205: il tetto non e' muto. Si parte da 200 righe e un pulsante dichiara quante ne restano;
  // nessun `slice(0, 200)` che fa sparire voci senza dirlo.
  const STEP = 200;
  const cap = Math.max(STEP, Math.min(20000, Number(limit) || STEP));
  const shown = list.slice(0, cap);
  const rest = list.length - shown.length;
  const truncated = rest > 0
    ? `<li class="caltrow caltmore"><button type="button" class="cbtn" data-calt-more>`
      + `${iconSvg('chevron-down')}<span>${esc(labels.showMore || 'Mostra altre')} `
      + `${Math.min(STEP, rest)} (${shown.length} di ${list.length})</span></button></li>`
    : '';
  const rows = shown.map((it) => {
    if (!it) return '';
    const isMedia = it.mediaKind && it.mediaKind !== MEDIA_KINDS.TEXT;
    const kindLabel = it.kind === 'calls'
      ? (labels.calls || 'chiamata')
      : (isMedia ? it.mediaKind : (labels.messages || 'messaggio'));
    const meta = [
      it.durationMs ? fmtCallDuration(it.durationMs) : null,
      it.sizeBytes ? fmtMediaSize(it.sizeBytes) : null,
      it.mediaMime || null,
    ].filter(Boolean).join(' · ');
    const quality = it.kind === 'calls' && it.mediaKind === MEDIA_KINDS.AUDIO ? qualityChipHtml(it) : '';
    let acts = '';
    if (isMedia && it.hasBlob) {
      acts = `<button type="button" class="cbtn" data-msg-play="${esc(it.id)}" data-media-play="${esc(it.id)}"`
        + ` aria-label="${esc(msgActionLabel(it.mediaKind, labels))}">${iconSvg('play')}`
        + `<span>${esc(msgActionLabel(it.mediaKind, labels))}</span></button>`
        + `<button type="button" class="cbtn ghost" data-dl-media="${esc(it.id)}" data-media-download="${esc(it.id)}"`
        + ` aria-label="${esc(labels.download || 'Scarica')} ${esc(it.mediaName || it.id)}">`
        + `${iconSvg('download')}<span>${esc(labels.download || 'Scarica')}</span></button>`;
    }
    const check = isMedia && it.hasBlob
      ? `<label class="rowcheck"><input type="checkbox" data-media-select="${esc(it.id)}"`
        + ` aria-label="${esc((labels.selectRow || 'Seleziona') + ' ' + (it.mediaName || it.id))}"></label>`
      : '<span class="rowcheck" aria-hidden="true"></span>';
    const player = isMedia && it.hasBlob ? msgMediaPlayerHtml(it, activePlayer, labels) : '';
    const searchText = haystackOf(it.thread, it.sender, it.body, it.mediaName, it.mediaKind, kindLabel, meta);
    return `<li class="caltrow" data-calt-id="${esc(it.id)}" data-calt-kind="${esc(it.kind)}"`
      + ` data-search-text="${esc(searchText)}"`
      + `${isMedia && it.hasBlob ? ` data-media-row data-media-id="${esc(it.id)}" data-media-kind="${esc(it.mediaKind || '')}"` : ''}>`
      + `${check}`
      + `<time class="caltime" datetime="${esc(it.at || '')}">${esc(clockTime(it.at))}</time>`
      + `<span class="calttype"><span class="chip">${esc(kindLabel)}</span></span>`
      + `<span class="caltwho"><b>${esc(contactLabel({ thread: it.thread }))}</b>`
      + `${it.sender && it.sender !== it.thread ? ` <span class="muted small">(${esc(it.sender)})</span>` : ''}</span>`
      + `<span class="caltmeta muted small">${esc(meta)}${quality ? ' ' + quality : ''}</span>`
      + `${acts ? `<span class="caltacts">${acts}</span>` : ''}`
      + `${it.body ? `<div class="msg-body">${esc(it.body)}</div>` : ''}`
      + `${player}</li>`;
  }).join('');
  return `<div class="gthead">${esc(labels.timelineTitle || 'Timeline del giorno')}</div>`
    + `<ul class="caltimeline">${rows}${truncated}</ul>`;
}

function calDialogHtml(data, model, selected, view, state) {
  const labels = view.labels || {};
  if (!selected) {
    return '<div class="caldialog" data-cal-dialog hidden></div>';
  }
  const detail = dayDetail({ days: data.days, backups: data.backups, byDay: model.byDay }, selected);
  const scope = state && state.dayScope === 'all' ? 'all' : 'day';
  const allItems = (Array.isArray(data.items) ? data.items : []).filter(Boolean);
  const items = scope === 'all' ? allItems : allItems.filter((it) => it.day === selected);
  const title = scope === 'all'
    ? (labels.allItemsTitle || 'Tutti gli elementi')
    : (labels.detailTitle || 'Dettaglio giorno') + ' - ' + calDayName(selected, view);
  const aggAll = items.reduce((acc, it) => {
    const kind = it.kind === 'calls' ? 'calls' : 'messages';
    acc[kind] += 1;
    if (it.mediaKind && it.mediaKind !== 'text') acc.media += 1;
    return acc;
  }, { calls: 0, messages: 0, media: 0 });
  const summary = scope === 'all'
    ? daySummary(aggAll, { calls: labels.calls || 'voci', messages: labels.messages || 'messaggi', media: labels.media || 'media' })
    : daySummary(detail.agg, { calls: labels.calls || 'voci', messages: labels.messages || 'messaggi', media: labels.media || 'media' });
  const scopeToggle = `<div class="calscope" role="group" aria-label="${esc(labels.scopeLabel || 'Vista')}">`
    + `<button type="button" class="calfilter${scope === 'day' ? ' is-on' : ''}" data-cal-scope="day" aria-pressed="${scope === 'day' ? 'true' : 'false'}">${esc(labels.scopeDay || 'Questo giorno')}</button>`
    + `<button type="button" class="calfilter${scope === 'all' ? ' is-on' : ''}" data-cal-scope="all" aria-pressed="${scope === 'all' ? 'true' : 'false'}">${esc(labels.scopeAll || 'Tutto')}</button>`
    + `<button type="button" class="calfilter" data-verify-media title="${esc(labels.verifyMediaHint || 'misura byte, durata e segnale di ogni media del giorno')}">${esc(labels.verifyMedia || 'Verifica media')}</button>`
    + '</div>';
  const searchBar = `<div class="searchbar" role="search">
      <input type="search" data-cal-search value="${esc(state && state.calQuery ? state.calQuery : '')}"
        placeholder="${esc(labels.searchPlaceholder || 'Cerca nel giorno (contatto, testo, file)')}"
        aria-label="${esc(labels.searchLabel || 'Cerca nel giorno')}" autocomplete="off">
      <span class="muted small" data-cal-search-count aria-live="polite"></span>
      <button type="button" class="iconbtn" data-cal-search-clear hidden
        aria-label="${esc(labels.searchClear || 'Cancella ricerca')}">${iconSvg('x')}</button>
    </div>
    <div class="note" data-cal-search-empty hidden>${esc(labels.searchEmpty || 'nessuna voce corrisponde alla ricerca')}</div>`;
  const line = summary ? `<div class="kv"><span>${esc(scope === 'all' ? (labels.allSummary || 'Totale complessivo') : (labels.daySummary || 'Totale giorno'))} <b>${esc(summary)}</b></span></div>`
    : `<div class="muted">${esc(labels.noData || 'nessuna voce in questo giorno nella fonte')}</div>`;
  return `<div class="caldialog is-open" data-cal-dialog role="dialog" aria-modal="true" aria-labelledby="cal-dialog-title">
    <div class="caldialogcard">
      <div class="caldialoghead"><h3 id="cal-dialog-title">${esc(title)}</h3>
        <button type="button" class="iconbtn" data-cal-close aria-label="${esc(labels.closeLabel || 'Chiudi dettaglio')}"
          title="${esc(labels.closeLabel || 'Chiudi dettaglio')}">${iconSvg('x')}</button></div>
      <div class="caldialogbody">${scopeToggle}${searchBar}${line}${scope === 'day' ? calEntriesHtml(detail.agg, view) : ''}
        ${calTimelineHtml(items, view, state && state.activePlayer, state && state.timelineLimit)}
        ${calBackupsHtml(detail.backups, view)}
        <div class="muted small">${esc(labels.zeroKnowledgeNote || 'i backup sono cifrati (AES-GCM): la decifratura resta nell app con il codice di recupero')}</div>
      </div></div></div>`;
}

// HTML dinamico del calendario (toolbar + griglia + dialog). ESPORTATO: lo usa anche `app.js` per
// navigare mese/giorno/filtri senza rifare la pagina. `state` = { month, selected, types }.
export function calendarDynamicHtml(data, map = SECTIONS_MAP, state = {}, now = Date.now()) {
  const view = (map && map.calendarView) || {};
  const labels = view.labels || {};
  const filters = Array.isArray(view.filters) ? view.filters : [];
  const d = data && typeof data === 'object' ? data : {};
  const monthKey = (state && typeof state.month === 'string' && /^\d{4}-\d{2}$/.test(state.month))
    ? state.month : (monthKeyOf(new Date(now)) || nowDayKey(now).slice(0, 7));
  const model = buildMonth(d.days, monthKey, { today: nowDayKey(now), months: view.months });
  const active = calActiveTypes(state && state.types, filters);
  const selected = (state && typeof state.selected === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(state.selected))
    ? state.selected : null;
  const rovingByKey = new Map(rovingTabIndex(model.weeks.flat().filter(Boolean), selected).map((c) => [c.key, c]));

  const freq = (view.frequencies || []).map((f) => `<option value="${esc(f.id)}"`
    + `${f.id === (view.defaultFreq || 'month') ? ' selected' : ''}>${esc(f.label || f.id)}</option>`).join('');

  const exportSources = Array.isArray(view.exportSources) && view.exportSources.length
    ? view.exportSources
    : [
      { id: 'all', label: 'Tutte le fonti' },
      { id: 'calls', label: 'Chiamate' },
      { id: 'whatsapp', label: 'WhatsApp' },
    ];
  const exportTypes = Array.isArray(view.exportTypes) && view.exportTypes.length
    ? view.exportTypes
    : [
      { id: 'all', label: 'Tutti i tipi' },
      { id: 'text', label: 'Testo' },
      { id: 'audio', label: 'Audio' },
      { id: 'video', label: 'Video' },
      { id: 'image', label: 'Immagini' },
      { id: 'document', label: 'Documenti' },
    ];
  const selectedExportSource = (state && typeof state.exportSource === 'string') ? state.exportSource : 'all';
  const selectedExportType = (state && typeof state.exportType === 'string') ? state.exportType : 'all';
  const sourceOpts = exportSources.map((s) => `<option value="${esc(s.id)}"${s.id === selectedExportSource ? ' selected' : ''}>${esc(s.label || s.id)}</option>`).join('');
  const typeOpts = exportTypes.map((t) => `<option value="${esc(t.id)}"${t.id === selectedExportType ? ' selected' : ''}>${esc(t.label || t.id)}</option>`).join('');

  const toolbar = `<div class="caltoolbar" role="toolbar" aria-label="${esc(labels.title || 'Calendario')}">
    <div class="calnav">
      <button type="button" class="iconbtn" data-cal-nav="prev" aria-label="${esc(labels.prev || 'Mese precedente')}"
        title="${esc(labels.prev || 'Mese precedente')}">${iconSvg('chevron-left')}</button>
      <span class="calmonth" aria-live="polite">${esc(model.label)}</span>
      <button type="button" class="iconbtn" data-cal-nav="next" aria-label="${esc(labels.next || 'Mese successivo')}"
        title="${esc(labels.next || 'Mese successivo')}">${iconSvg('chevron-right')}</button>
      <button type="button" class="btn btn-secondary" data-cal-nav="today">${esc(labels.today || 'Oggi')}</button>
    </div>
    <div class="calfilters" role="group" aria-label="${esc(labels.filtersLabel || 'Filtra per tipo')}">
      ${filters.map((f) => `<button type="button" class="calfilter${active[f.id] ? ' is-on' : ''}"
        data-cal-filter="${esc(f.id)}" aria-pressed="${active[f.id] ? 'true' : 'false'}"
        title="${esc(f.label || f.id)}">${iconSvg(f.icon || 'filter')}<span>${esc(f.label || f.id)}</span></button>`).join('')}
    </div>
    <div class="calexport">
      <label class="calfreqlabel">${esc(labels.exportLabel || 'Esporta periodo')}
        <select data-cal-freq aria-label="${esc(labels.exportLabel || 'Esporta periodo')}">${freq}</select></label>
      <label class="calsourcelabel">${esc(labels.exportSourceLabel || 'Fonte')}
        <select data-cal-export-source aria-label="${esc(labels.exportSourceLabel || 'Fonte')}">${sourceOpts}</select></label>
      <label class="caltypelabel">${esc(labels.exportTypeLabel || 'Tipo')}
        <select data-cal-export-type aria-label="${esc(labels.exportTypeLabel || 'Tipo')}">${typeOpts}</select></label>
      <span class="calinterval" data-cal-interval hidden>
        <label>${esc(labels.fromLabel || 'Dal')}<input type="date" data-cal-from aria-label="${esc(labels.fromLabel || 'Dal')}"></label>
        <label>${esc(labels.toLabel || 'Al')}<input type="date" data-cal-to aria-label="${esc(labels.toLabel || 'Al')}"></label>
      </span>
      <button type="button" class="btn btn-secondary calprint" data-cal-print title="${esc(labels.printHint || 'Stampa / Salva PDF')}" aria-label="${esc(labels.printGo || 'Stampa / Salva PDF')}">${iconSvg('printer')}<span>${esc(labels.printGo || 'Stampa / Salva PDF')}</span></button>
      <button type="button" class="btn btn-primary calsubmit" data-cal-export>${iconSvg('download')}<span>${esc(labels.zipGo || 'Scarica gruppo (ZIP)')}</span></button>
      <progress class="calprogress" data-cal-progress max="100" value="0" hidden></progress>
      <span class="calout muted small" data-cal-out role="status" aria-live="polite"></span>
    </div>
    ${(() => {
      const g = view.groupFilter || {};
      return g.enabled
        ? `<label class="calgroupf">${esc(g.label || 'Gruppo')}<select data-cal-group aria-label="${esc(g.label || 'Gruppo')}"></select></label>`
        : `<div class="calgroupf" data-cal-group hidden aria-hidden="true"><span class="muted small">${esc(g.note || '')}</span></div>`;
    })()}
  </div>`;

  const weekhead = `<div class="calweekhead" aria-hidden="true">${(view.weekdays || []).map((w) => `<span>${esc(w)}</span>`).join('')}</div>`;
  const grid = `<div class="calgrid" role="grid" aria-label="${esc(model.label)}">${
    model.weeks.map((week) => `<div class="calweek" role="row">${week.map((cell) => calCellHtml(cell, model, selected, active, view, cell ? rovingByKey.get(cell.key) : null)).join('')}</div>`).join('')
  }</div>`;

  const tot = model.totals || {};
  const kpi = (label, v) => `<div class="kpi"><span class="k">${esc(label)}</span><span class="v">${esc(v)}</span></div>`;
  const monthTotals = `<div class="kpis calkpis">
    ${kpi(labels.calls || 'voci', fmtNum(tot.calls, 0))}
    ${kpi(labels.minutes || 'minuti', fmtDuration(tot.minutes))}
    ${kpi(labels.messages || 'messaggi', fmtNum(tot.messages, 0))}
    ${kpi(labels.media || 'media', fmtNum(tot.media, 0))}</div>`;

  const empty = model.daysWithData === 0
    ? `<div class="note">${esc(labels.empty || 'nessuna voce in questo periodo: la fonte ha risposto con zero righe')}</div>` : '';

  const pending = state && state.zipPending && Array.isArray(state.zipPending.items) ? state.zipPending : null;
  const pendingBytes = pending ? pending.items.reduce((a, it) => a + (Number(it.sizeBytes) || 0), 0) : 0;
  const conf = pending ? `<div class="calconf" data-cal-conf role="group" aria-label="${esc(labels.zipConfirmLabel || 'Conferma esportazione')}">
      <span class="small">${esc(labels.zipConfirm || 'Scarica')} <b>${pending.items.length}</b> ${esc(labels.files || 'file')}
        &middot; ${esc(pending.range.from)} &rarr; ${esc(pending.range.to)}
        (${esc(fmtNum(Math.max(1, Math.round(pendingBytes / 1024)), 0))} KB)</span>
      <span class="calconfacts">
        <button type="button" class="btn btn-primary" data-cal-zip-go>${esc(labels.zipConfirmGo || 'Conferma ZIP')}</button>
        <button type="button" class="btn btn-secondary" data-cal-zip-cancel>${esc(labels.zipCancel || 'Annulla')}</button>
      </span></div>` : '';

  const dialog = calDialogHtml(d, model, selected, view, state);
  return `${toolbar}${conf}${weekhead}${grid}${empty}${monthTotals}${dialog}`;
}

// Script JSON con i dati del calendario: `app.js` lo legge per navigare senza rifare la pagina.
// `<` escapato: il markup non puo' chiudere il tag per sbaglio.
export function calendarDataScript(data) {
  const d = data && typeof data === 'object' ? data : {};
  // `items`: timeline del giorno. Si serializzano SOLO i campi necessari al render (mai entry/chunk
  // o riferimenti a blob): i byte restano in RAM, qui viaggia solo metadato non sensibile.
  const items = (Array.isArray(d.items) ? d.items : []).map((it) => (it ? {
    id: it.id, day: it.day, at: it.at, kind: it.kind, mediaKind: it.mediaKind,
    thread: it.thread, sender: it.sender, durationMs: it.durationMs, sizeBytes: it.sizeBytes,
    mediaName: it.mediaName, mediaMime: it.mediaMime, hasBlob: !!it.hasBlob, body: it.body,
    // T-213b: senza questi due il verdetto spariva al primo re-render del calendario.
    quality: it.quality, qualityBytesPerSecond: it.qualityBytesPerSecond,
  } : null)).filter(Boolean);
  const json = JSON.stringify({ days: d.days || [], backups: d.backups || [], items })
    .replace(/</g, '\\u003c').replace(/>/g, '\\u003e').replace(/&/g, '\\u0026');
  return `<script type="application/json" data-cal-data>${json}</script>`;
}

function bodyCalendar(d, ctx = {}) {
  const map = (ctx && ctx.map) || SECTIONS_MAP;
  const now = Number.isFinite(Number(ctx && ctx.now)) ? Number(ctx.now) : Date.now();
  const data = d && typeof d === 'object' ? d : {};
  const view = (map && map.calendarView) || {};
  const labels = view.labels || {};
  const missing = Array.isArray(data.missing) ? data.missing : [];
  const note = missing.length
    ? `<div class="note">${esc(labels.missingSource || 'fonte assente')}: ${esc(missing.join(', '))}
        - i giorni senza fonte restano unknown (mai zero finti)</div>` : '';
  return `${note}<div class="cal" data-cal>${calendarDynamicHtml(data, map, (ctx && ctx.calendarState) || {}, now)}${calendarDataScript(data)}</div>`;
}

function bodyPremium(d) {
  const data = d && typeof d === 'object' ? d : {};
  const catalog = Array.isArray(data.catalog) ? data.catalog : [];
  const subs = catalog.filter((c) => c.kind === 'subscription');
  const packs = catalog.filter((c) => c.kind === 'coins');
  const balance = data.unlimited ? 'Illimitate (Admin)' : String(data.credits == null ? 'n/d' : data.credits);
  const plan = data.plan || data.tier || 'free';
  const status = data.status || 'inactive';
  const expires = data.expiresAt ? dayStamp(data.expiresAt) : 'n/d';
  const roUntil = data.readOnlyUntil ? dayStamp(data.readOnlyUntil) : null;

  const summary = `<div class="kv" data-premium-summary>
    <span>Piano <b>${esc(plan)}</b></span>
    <span>Stato <b>${esc(status)}</b></span>
    <span>Scadenza <b>${esc(expires)}</b></span>
    ${roUntil && data.readOnly ? `<span>Sola lettura fino al <b>${esc(roUntil)}</b></span>` : ''}
    <span>Saldo monete <b>${esc(balance)}</b></span>
  </div>`;

  const renderCards = (items) => items.map((it) => `
    <article class="card" data-plan-card="${esc(it.id)}">
      <div class="cardhead">
        <h3>${esc(it.label)}</h3>
        ${it.badge ? `<span class="badge ok">${esc(it.badge)}</span>` : ''}
      </div>
      <div class="kv">
        <span>Prezzo <b>${esc(eurText(it.priceEur))}</b>${it.interval ? ` / ${esc(it.interval === 'year' ? 'anno' : 'mese')}` : ''}</span>
        ${it.coins ? `<span>Monete <b>+${esc(it.coins)}</b></span>` : ''}
      </div>
      <button type="button" class="btn btn-primary" data-buy-plan="${esc(it.id)}">Acquista</button>
    </article>`).join('');

  const subBlock = subs.length
    ? `<div class="gthead">Abbonamento Cloud (50 GB, 3 dispositivi, player e trascrizioni)</div><div class="kpis">${renderCards(subs)}</div>`
    : '';
  const packBlock = packs.length
    ? `<div class="gthead">Pacchetti Monete (GB extra e import massivi, non scadenti)</div><div class="kpis">${renderCards(packs)}</div>`
    : '';
  const msg = '<div class="muted small" data-premium-msg role="status" aria-live="polite"></div>';
  return `${summary}${subBlock}${packBlock}${msg}`;
}

// ---------------------------------------------------------------------------------------------
// MESSAGGI E CHIAMATE (tab `messaggi`, T7-TER): due assi separati (Chiamate vs WhatsApp), filtri
// dichiarati in `messagesView`, conteggi reali, decifratura solo in memoria e playback originale.
// ---------------------------------------------------------------------------------------------
function fmtMediaSize(bytes) {
  const n = Number(bytes);
  if (!Number.isFinite(n) || n <= 0) return null;
  if (n < 1024) return fmtNum(n, 0) + ' B';
  if (n < 1024 * 1024) return fmtNum(n / 1024, 1) + ' KB';
  return fmtNum(n / (1024 * 1024), 1) + ' MB';
}

/** Chip del verdetto qualita': nessun allarme inventato, nessun verde senza misura. */
function qualityChipHtml(item) {
  if (!item) return '';
  const q = mediaQualityOf(item);
  const title = q.detail ? ` title="${esc(q.detail)}"` : '';
  return `<span class="qchip qchip-${q.tone}" data-quality="${esc(q.key)}"${title}>${esc(q.label)}</span>`;
}

function fmtCallDuration(ms) {
  const n = Number(ms);
  if (!Number.isFinite(n) || n <= 0) return null;
  const totalSec = Math.round(n / 1000);
  const min = Math.floor(totalSec / 60);
  const sec = totalSec % 60;
  return min > 0 ? `${min}m ${String(sec).padStart(2, '0')}s` : `${sec}s`;
}

function fmtMsgWhen(isoOrMs) {
  if (isoOrMs == null || isoOrMs === '') return 'n/d';
  const d = typeof isoOrMs === 'number' ? new Date(isoOrMs) : new Date(String(isoOrMs));
  if (Number.isNaN(d.getTime())) return 'n/d';
  const p = (v) => String(v).padStart(2, '0');
  return `${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

function msgActionLabel(kind, labels) {
  if (kind === MEDIA_KINDS.AUDIO) return labels.playAudio || 'Riproduci audio';
  if (kind === MEDIA_KINDS.VIDEO) return labels.playVideo || 'Riproduci video';
  if (kind === MEDIA_KINDS.IMAGE) return labels.viewImage || 'Apri immagine';
  return labels.openDoc || 'Apri documento';
}

function msgMediaPlayerHtml(item, active, labels) {
  if (!active || active.id !== item.id) return '';
  // Audio e video vivono nella barra persistente (#playerhost): qui restano solo i tipi che la barra
  // non sa mostrare, cosi' non ci sono due player per la stessa voce.
  if (active.kind === MEDIA_KINDS.AUDIO || active.kind === MEDIA_KINDS.VIDEO) return '';
  const closeBtn = `<button type="button" class="btn btn-secondary msg-close-btn" data-msg-close="${esc(item.id)}">`
    + `${iconSvg('x')}<span>${esc(labels.closePlayer || 'Chiudi player')}</span></button>`;
  if (active.error) {
    return `<div class="msg-player" data-msg-player="${esc(item.id)}">`
      + `<div class="nablock">${esc(active.error)}</div>${closeBtn}</div>`;
  }
  let el = '';
  if (active.kind === MEDIA_KINDS.AUDIO) {
    el = `<audio controls preload="metadata" src="${esc(active.url)}"></audio>`;
  } else if (active.kind === MEDIA_KINDS.VIDEO) {
    el = `<video controls playsinline preload="metadata" src="${esc(active.url)}"></video>`;
  } else if (active.kind === MEDIA_KINDS.IMAGE) {
    el = `<img src="${esc(active.url)}" alt="${esc(item.mediaName || item.thread || 'immagine')}">`;
  } else {
    el = `<a class="btn btn-secondary" href="${esc(active.url)}" target="_blank" rel="noopener">${esc(labels.openDoc || 'Apri documento')} (${esc(active.mime)})</a>`;
  }
  return `<div class="msg-player" data-msg-player="${esc(item.id)}">${el}`
    + `<div class="msg-player-bar"><span class="muted small">${esc(active.mime)}</span>${closeBtn}</div></div>`;
}

function bodyMessagesChannel(channelDef, items, state, labels) {
  const chId = channelDef.id;
  const activeFilter = (state.filters && state.filters[chId]) || 'all';
  const activeThread = chId === 'whatsapp' && state.thread ? String(state.thread) : null;
  const source = activeThread ? items.filter((it) => String(it.thread || '') === activeThread) : items;
  const threadNotice = activeThread
    ? `<div class="msg-thread-note"><span>${esc(labels.onlyConversation || 'Solo la conversazione')}: <b>${esc(activeThread)}</b></span>`
      + `<button type="button" class="iconbtn" data-msg-clear-thread aria-label="${esc(labels.showAllConversations || 'Mostra tutte')}">×</button></div>`
    : '';
  const filters = Array.isArray(channelDef.filters) ? channelDef.filters : [];
  const counts = {};
  for (const f of filters) {
    counts[f.id] = f.id === 'all' ? source.length : source.filter((it) => it.mediaKind === f.id).length;
  }
  const filtered = activeFilter === 'all'
    ? source
    : source.filter((it) => it.mediaKind === activeFilter);

  const filterBar = `<div class="msg-filters" role="group" aria-label="${esc(channelDef.title)}">`
    + filters.map((f) => {
      const on = f.id === activeFilter;
      return `<button type="button" class="calfilter${on ? ' is-on' : ''}" data-msg-filter="${esc(f.id)}"`
        + ` data-msg-filter-channel="${esc(chId)}" aria-pressed="${on ? 'true' : 'false'}">`
        + `<span>${esc(f.label)}</span><span class="chip">${esc(counts[f.id] ?? 0)}</span></button>`;
    }).join('')
    + '</div>';

  if (!filtered.length) {
    const emptyMsg = (channelDef.emptyByFilter && channelDef.emptyByFilter[activeFilter])
      || (channelDef.emptyByFilter && channelDef.emptyByFilter.all)
      || 'nessun elemento importato';
    return `${threadNotice}${filterBar}<div class="note" data-msg-empty>${esc(emptyMsg)}</div>`;
  }

  const rowsHtml = filtered.map((it) => {
    const isMedia = it.mediaKind !== MEDIA_KINDS.TEXT;
    const metaParts = [
      fmtMsgWhen(it.at),
      it.mediaKind,
      it.durationMs ? fmtCallDuration(it.durationMs) : fmtMediaSize(it.sizeBytes),
      it.mediaMime || null,
    ].filter(Boolean);
    let actionHtml = '';
    if (isMedia) {
      if (it.hasBlob) {
        actionHtml = `<button type="button" class="btn btn-secondary msg-play-btn" data-msg-play="${esc(it.id)}">`
          + `${iconSvg('play')}<span>${esc(msgActionLabel(it.mediaKind, labels))}</span></button>`;
      } else {
        actionHtml = `<span class="muted small">${esc(labels.missingBlob || 'file non caricato sul cloud')}</span>`;
      }
    }
    const playerHtml = msgMediaPlayerHtml(it, state.activePlayer, labels);
    // `data-search-text` = cio' che l'utente vede come contenuto (non le etichette dei pulsanti).
    const searchText = haystackOf(it.thread, it.sender, it.body, it.mediaName, it.mediaKind, fmtMsgWhen(it.at));
    return `<article class="msg-row" data-msg-row="${esc(it.id)}" data-msg-kind="${esc(it.mediaKind)}"`
      + ` data-search-text="${esc(searchText)}">`
      + `<div class="msg-row-head">`
      + `<div><b>${esc(contactLabel({ thread: it.thread }))}</b>`
      + `${it.sender && it.sender !== it.thread ? ` <span class="muted small">(${esc(it.sender)})</span>` : ''}`
      + `<div class="muted small">${esc(metaParts.join(' · '))}`
      + `${chId === 'calls' && it.mediaKind === MEDIA_KINDS.AUDIO ? ' ' + qualityChipHtml(it) : ''}</div></div>`
      + `<div class="msg-row-act">${actionHtml}</div></div>`
      + `${it.body ? `<div class="msg-body">${esc(it.body)}</div>` : ''}`
      + `${playerHtml}</article>`;
  }).join('');

  return `${threadNotice}${filterBar}<div class="msg-list">${rowsHtml}</div>`;
}

function conversationsHtml(conversations, labels) {
  if (!conversations.length) {
    return `<div class="note" data-msg-empty>${esc(labels.noConversations || 'nessuna conversazione nel backup')}</div>`;
  }
  const rows = conversations.map((c) => {
    const meta = [fmtMsgWhen(c.lastAt), `${c.count} ${c.count === 1 ? 'messaggio' : 'messaggi'}`];
    if (c.media) meta.push(`${c.media} media`);
    const grp = c.group ? `<span class="chip">${esc(c.group.kind || '')}</span>` : '';
    return `<article class="msg-row" data-msg-conv="${esc(c.thread)}"`
      + ` data-search-text="${esc(haystackOf(c.thread, c.group && c.group.kind, c.count + ' messaggi'))}">`
      + `<div class="msg-row-head"><div><b>${esc(c.thread)}</b> ${grp}`
      + `<div class="muted small">${esc(meta.filter(Boolean).join(' · '))}</div></div>`
      + `<div class="msg-row-act"><button type="button" class="btn btn-secondary" data-msg-open-conv="${esc(c.thread)}">Apri chat</button></div></div>`
      + '</article>';
  }).join('');
  return `<div class="msg-list">${rows}</div>`;
}

export function messagesDynamicHtml(data, map = SECTIONS_MAP, state = {}) {
  const view = (map && map.messagesView) || {};
  const labels = view.labels || {};
  const channels = Array.isArray(view.channels) ? view.channels : [];
  const d = data && typeof data === 'object' ? data : {};
  const unlocked = !!state.unlocked;
  const activeChannel = state.channel && channels.some((c) => c.id === state.channel)
    ? state.channel
    : (channels[0] ? channels[0].id : 'calls');

  const vaultBox = unlocked
    ? `<div class="msg-vault is-unlocked">
        <div class="kv">
          <span>${statusPill('ok', map, labels.unlockedBadge || 'VMK in memoria')}</span>
          <span class="muted small">${esc(labels.unlockHint || '')}</span>
        </div>
        <button type="button" class="btn btn-secondary" data-vault-lock>${iconSvg('lock')}<span>${esc(labels.lockGo || 'Blocca e cancella chiave')}</span></button>
      </div>`
    : `<div class="msg-vault is-locked">
        <div class="cardhead">
          <h3>${esc(labels.unlockTitle || 'Sblocca il vault')}</h3>
          ${statusPill('unknown', map, labels.lockedBadge || 'Vault bloccato')}
        </div>
        <p class="muted small">${esc(labels.unlockHint || 'Inserisci il codice di recupero (52 caratteri): la chiave resta solo nella RAM del browser.')}</p>
        <div class="msg-unlock-row">
          <input type="password" name="recoveryCode" autocomplete="off" spellcheck="false"
            placeholder="${esc(labels.unlockPlaceholder || 'Codice di recupero (es. ABCD-EFGH-...)')}"
            aria-label="${esc(labels.unlockTitle || 'Codice di recupero')}">
          <button type="button" class="btn btn-primary" data-vault-unlock-btn>${esc(labels.unlockGo || 'Sblocca il vault')}</button>
        </div>
        ${state.unlockError ? `<div class="nablock" role="alert">${esc(state.unlockError)}</div>` : ''}
      </div>`;

  const groupsList = Array.isArray(d.groups) ? d.groups.filter((g) => g && g.id) : [];
  const activeGroup = state.group || 'all';
  const inGroup = (it) => activeGroup === 'all' || !!(it && it.group && it.group.kind === activeGroup);
  const callsList = (Array.isArray(d.calls) ? d.calls : []).filter(inGroup);
  const waList = (Array.isArray(d.whatsapp) ? d.whatsapp : []).filter(inGroup);
  const smsList = (Array.isArray(d.sms) ? d.sms : []).filter(inGroup);
  const contactsList = Array.isArray(d.contacts) ? d.contacts : [];
  // Conversazioni: aggregato per thread (nome chat), con conteggio, ultimo evento e media.
  const convMap = new Map();
  for (const it of waList) {
    const key = contactLabel({ thread: it.thread });
    const prev = convMap.get(key);
    const at = it.at || null;
    const isMedia = it.mediaKind && it.mediaKind !== 'text';
    if (!prev) {
      convMap.set(key, { id: key, thread: key, count: 1, media: isMedia ? 1 : 0, lastAt: at, group: it.group || null });
    } else {
      prev.count += 1;
      if (isMedia) prev.media += 1;
      if (at && (!prev.lastAt || String(at) > String(prev.lastAt))) prev.lastAt = at;
      if (!prev.group && it.group) prev.group = it.group;
    }
  }
  const conversations = [...convMap.values()].sort((a, b) => String(b.lastAt || '').localeCompare(String(a.lastAt || '')));
  const mediaAll = [...callsList, ...waList]
    .filter((it) => it && it.mediaKind && it.mediaKind !== 'text')
    .sort((a, b) => String(b.at || '').localeCompare(String(a.at || '')));
  const mediaLimit = Math.max(100, Math.min(2000, Number(state.mediaLimit) || 200));
  const mediaList = mediaAll.slice(0, mediaLimit);
  const byChannel = {
    calls: callsList,
    conversations,
    media: mediaList,
    whatsapp: waList,
    sms: smsList,
    contacts: contactsList,
  };

  const groupChips = groupsList.length
    ? `<div class="msg-groups" role="group" aria-label="${esc(labels.groupFilter || 'Gruppo')}">`
      + [{ id: 'all', label: labels.groupAll || 'Tutti' }]
        .concat([
          { id: 'work', label: labels.groupWork || 'Lavoro' },
          { id: 'family', label: labels.groupFamily || 'Famiglia' },
          { id: 'friends', label: labels.groupFriends || 'Amici' },
        ])
        .map((g) => {
          const on = g.id === activeGroup;
          return `<button type="button" class="calfilter${on ? ' is-on' : ''}" data-msg-group="${esc(g.id)}"`
            + ` aria-pressed="${on ? 'true' : 'false'}"><span>${esc(g.label)}</span></button>`;
        }).join('')
      + '</div>'
    : '';

  const channelTabs = `<div class="msg-channels" role="tablist" aria-label="Canali">`
    + channels.map((c) => {
      const selected = c.id === activeChannel;
      const count = c.id === 'media' ? mediaAll.length : (byChannel[c.id] || []).length;
      return `<button type="button" role="tab" class="tab${selected ? ' is-active' : ''}"`
        + ` data-msg-channel="${esc(c.id)}" aria-selected="${selected ? 'true' : 'false'}">`
        + `${iconSvg(c.icon || 'message-circle')}<span>${esc(c.title)}</span>`
        + `<span class="tabcount">${esc(count)}</span></button>`;
    }).join('')
    + '</div>';

  let bodyHtml = '';
  if (d.error) {
    bodyHtml = `<div class="nablock" role="alert">${esc(d.error)}</div>`;
  } else if (!unlocked) {
    bodyHtml = `<div class="note">${esc(labels.unlockHint || 'Sblocca il vault per decifrare messaggi e media in memoria.')}</div>`;
  } else if (d.loading) {
    bodyHtml = '<div class="muted">decifratura metadati in memoria...</div>';
  } else if (d.noMetadata && !callsList.length && !waList.length) {
    bodyHtml = `<div class="note" data-msg-empty>${esc(labels.noMetadataBackup || 'nessun backup metadata (messages.json) trovato nel cloud')}</div>`;
  } else {
    const chDef = channels.find((c) => c.id === activeChannel) || channels[0];
    if (chDef && chDef.id === 'conversations') {
      bodyHtml = conversationsHtml(conversations, labels);
    } else if (chDef && chDef.id === 'media') {
      bodyHtml = bodyMessagesChannel(chDef, mediaList, state, labels)
        + (mediaAll.length > mediaList.length
          ? `<div class="msg-more"><button type="button" class="btn btn-secondary" data-msg-media-more>`
            + `Mostra altri ${Math.min(200, mediaAll.length - mediaList.length)} (${mediaList.length} di ${mediaAll.length})</button></div>`
          : '');
    } else {
      bodyHtml = chDef ? bodyMessagesChannel(chDef, byChannel[chDef.id] || [], state, labels) : '';
    }
  }

  const searchBar = (unlocked && !d.error)
    ? `<div class="searchbar" role="search">
        <input type="search" data-msg-search value="${esc(state.q || '')}"
          placeholder="${esc(labels.searchPlaceholder || 'Cerca in messaggi, contatti e file')}"
          aria-label="${esc(labels.searchLabel || 'Cerca nei messaggi')}" autocomplete="off">
        <span class="muted small" data-msg-search-count aria-live="polite"></span>
        <button type="button" class="iconbtn" data-msg-search-clear hidden
          aria-label="${esc(labels.searchClear || 'Cancella ricerca')}">${iconSvg('x')}</button>
      </div>
      <div class="note" data-msg-search-empty hidden>${esc(labels.searchEmpty || 'nessuna voce corrisponde alla ricerca')}</div>`
    : '';

  return `<div class="msg-root" data-msg-root>${vaultBox}${groupChips}${channelTabs}${searchBar}${bodyHtml}</div>`;
}

function bodyMessages(d, ctx = {}) {
  const map = (ctx && ctx.map) || SECTIONS_MAP;
  const state = (ctx && ctx.messagesState) || {};
  return messagesDynamicHtml(d, map, state);
}

// ---------------------------------------------------------------------------------------------
// CLEANER E RETENTION (tab `panoramica`, Testimone S8): esecuzioni cloud/telefono, spazio
// liberato, quota usata con preavviso all'80% e prossima pulizia programmata.
// Onesta': valori mancanti -> `non so` / `n/d` (mai zeri inventati); storico vuoto -> esplicito.
// ---------------------------------------------------------------------------------------------
function fmtCleanerBytes(bytes) {
  if (bytes == null || !Number.isFinite(Number(bytes))) return 'non so';
  const n = Number(bytes);
  if (n === 0) return '0 B';
  if (n < 1024) return fmtNum(n, 0) + ' B';
  if (n < 1024 * 1024) return fmtNum(n / 1024, 1) + ' KB';
  if (n < 1024 * 1024 * 1024) return fmtNum(n / (1024 * 1024), 1) + ' MB';
  return fmtNum(n / (1024 * 1024 * 1024), 2) + ' GB';
}

function fmtCleanerPct(ratio) {
  if (ratio == null || !Number.isFinite(Number(ratio))) return 'non so';
  return fmtNum(Number(ratio) * 100, 1) + '%';
}

function fmtCleanerWhen(iso) {
  if (!iso) return 'non so';
  const ts = Date.parse(String(iso));
  if (!Number.isFinite(ts)) return esc(String(iso));
  return `${dayStamp(iso)} ${clockTime(iso)}`;
}

function bodyCleaner(d, ctx = {}) {
  const data = d && typeof d === 'object' ? d : {};
  const labels = (ctx && ctx.def && ctx.def.labels) || {};
  const warnPct = Number.isFinite(Number(data.warnThresholdPct)) ? Number(data.warnThresholdPct) : 0.8;
  const usedPctNum = data.usedPct != null && Number.isFinite(Number(data.usedPct)) ? Number(data.usedPct) : null;
  const quotaPctDisplay = usedPctNum != null ? Math.round(usedPctNum * 1000) / 10 : null;
  const warnTickDisplay = Math.round(warnPct * 100);
  const isOverWarn = usedPctNum != null && usedPctNum >= warnPct;
  const isCritical = usedPctNum != null && usedPctNum >= 0.95;

  const runs = Array.isArray(data.runs) ? data.runs : [];
  const runsCount = data.runsCount != null && Number.isFinite(Number(data.runsCount))
    ? Number(data.runsCount)
    : runs.length;
  const totalFreed = data.totalFreedBytes != null && Number.isFinite(Number(data.totalFreedBytes))
    ? fmtCleanerBytes(data.totalFreedBytes)
    : 'non so';

  const warnBanner = isOverWarn
    ? `<div class="${isCritical ? 'alert' : 'note'}" data-cleaner-quota-warn>`
      + `<b>Preavviso quota (${esc(fmtCleanerPct(usedPctNum))} / soglia ${esc(warnTickDisplay)}%):</b> `
      + `spazio cloud sopra l'${esc(warnTickDisplay)}%. `
      + `${data.needsPreNotice ? 'Preavviso 48h in attesa prima di qualsiasi pulizia oldest-first.' : 'Cleaner cloud pronto su audio e media piu vecchi (trascrizioni e metadati restano protetti).'}`
      + `</div>`
    : (usedPctNum == null
      ? '<div class="muted small" data-cleaner-quota-unknown>Quota cloud non dichiarata: soglia preavviso 80% non verificabile.</div>'
      : '');

  const bar = quotaPctDisplay != null
    ? `<div class="ramscore" data-cleaner-quota-bar>
        <div class="rambig"><b>${esc(fmtCleanerPct(usedPctNum))}</b> <span class="muted">quota cloud usata (avviso a ${esc(warnTickDisplay)}%)</span></div>
        ${barHtml(quotaPctDisplay, warnTickDisplay, 'Quota cloud usata ' + fmtCleanerPct(usedPctNum))}
      </div>`
    : '';

  const kpis = `<div class="kv" data-cleaner-kpis>
    <span>${esc(labels.usedBytes || 'spazio usato')} <b>${esc(fmtCleanerBytes(data.usedBytes))}</b></span>
    <span>${esc(labels.quotaBytes || 'quota cloud')} <b>${esc(fmtCleanerBytes(data.quotaBytes))}</b></span>
    <span>${esc(labels.runsCount || 'esecuzioni')} <b>${esc(fmtNum(runsCount, 0))}</b></span>
    <span>${esc(labels.totalFreedBytes || 'spazio liberato totale')} <b>${esc(totalFreed)}</b></span>
    <span>${esc(labels.lastRunAt || 'ultima pulizia cloud')} <b>${esc(fmtCleanerWhen(data.lastRunAt))}</b></span>
    <span>${esc(labels.nextCloudRunAt || 'prossima pulizia cloud')} <b>${esc(fmtCleanerWhen(data.nextCloudRunAt))}</b>${data.cloudSchedule ? ` <span class="muted small">(${esc(data.cloudSchedule)})</span>` : ''}</span>
  </div>`;

  const localFreeThresholdPct = data.localThresholdFreePct != null && Number.isFinite(Number(data.localThresholdFreePct))
    ? Math.round(Number(data.localThresholdFreePct) * 100) + '%'
    : '20%';
  const localCadence = data.localCadenceHours != null && Number.isFinite(Number(data.localCadenceHours))
    ? 'ogni ' + Number(data.localCadenceHours) + 'h'
    : 'non so';
  const localLast = data.localLastRunAt ? fmtCleanerWhen(data.localLastRunAt) : 'non so';
  const localFreed = data.localFreedBytes != null ? fmtCleanerBytes(data.localFreedBytes) : 'non so';
  const localNext = data.localNextRunAt ? fmtCleanerWhen(data.localNextRunAt) : 'non so';

  const targetsTable = `<div class="gthead">Stato cleaner telefono e cloud</div>
    <div class="tablewrap"><table class="rtable" data-cleaner-targets><thead><tr>
      <th>Ambito</th><th>Regola / Soglia</th><th>Ultima esecuzione</th><th>Spazio liberato</th><th>Prossima pulizia</th><th>Stato</th>
    </tr></thead><tbody>
      <tr data-cleaner-scope="cloud">
        <td data-label="Ambito"><b>Cloud (R2/D1)</b></td>
        <td data-label="Regola / Soglia">Avviso ${esc(warnTickDisplay)}% · 7g prova + 30g sola lettura · oldest-first</td>
        <td data-label="Ultima esecuzione">${esc(fmtCleanerWhen(data.lastRunAt))}</td>
        <td data-label="Spazio liberato">${esc(totalFreed)}</td>
        <td data-label="Prossima pulizia">${esc(fmtCleanerWhen(data.nextCloudRunAt))}</td>
        <td data-label="Stato">${statusPill(isCritical ? 'critical' : (isOverWarn ? 'warn' : (usedPctNum == null ? 'unknown' : 'ok')), ctx.map, isOverWarn ? 'avviso >=80%' : (usedPctNum == null ? 'non so' : 'ok'))}</td>
      </tr>
      <tr data-cleaner-scope="device">
        <td data-label="Ambito"><b>Telefono (locale)</b></td>
        <td data-label="Regola / Soglia">Spazio libero &lt; ${esc(localFreeThresholdPct)} (${esc(localCadence)}) · solo copie gia' backuppate/esportate</td>
        <td data-label="Ultima esecuzione">${esc(localLast)}</td>
        <td data-label="Spazio liberato">${esc(localFreed)}</td>
        <td data-label="Prossima pulizia">${esc(localNext)}</td>
        <td data-label="Stato">${statusPill(data.localLastRunAt ? 'ok' : 'unknown', ctx.map, data.localLastRunAt ? 'attivo' : 'non so')}</td>
      </tr>
    </tbody></table></div>`;

  const runsBlock = runs.length
    ? `<div class="gthead">Storico esecuzioni retention (${esc(runs.length)})</div>
       <div class="tablewrap"><table class="rtable" data-cleaner-runs><thead><tr>
         <th>Data</th><th>Ambito</th><th class="num">Audio rimossi</th><th class="num">Media rimossi</th><th class="num">Spazio liberato</th><th>Dettaglio</th>
       </tr></thead><tbody>${
    runs.slice(0, 20).map((r) => `<tr>
      <td data-label="Data">${esc(fmtCleanerWhen(r.ranAt))}</td>
      <td data-label="Ambito"><span class="chip">${esc(r.scope || 'cloud')}</span></td>
      <td data-label="Audio rimossi" class="num">${esc(fmtNum(r.deletedAudio ?? 0, 0))}</td>
      <td data-label="Media rimossi" class="num">${esc(fmtNum(r.deletedMedia ?? 0, 0))}</td>
      <td data-label="Spazio liberato" class="num">${esc(fmtCleanerBytes(r.freedBytes))}</td>
      <td data-label="Dettaglio">${esc(r.reason || 'non dichiarato')}</td>
    </tr>`).join('')
  }</tbody></table></div>`
    : `<div class="note" data-cleaner-empty>${esc(labels.emptyRuns || 'nessuna esecuzione cleaner registrata finora (store vuoto, nessun file rimosso)')}</div>`;

  const honestyNote = !data.localLastRunAt
    ? `<div class="muted small">${esc(labels.localUnknownNote || 'telemetria cleaner dispositivo non sincronizzata nel cloud: stato telefono = non so')}</div>`
    : '';
  const policyNote = `<div class="muted small">${esc(labels.protectedNote || 'trascrizioni e metadati non vengono mai cancellati dal cleaner cloud; sul telefono nessuna copia unica viene toccata')}</div>`;

  return `${warnBanner}${bar}${kpis}${targetsTable}${runsBlock}${honestyNote}${policyNote}`;
}

export const RENDERERS = {
  ram: bodyRam, projects: bodyProjects, errors: bodyErrors, gate: bodyGate, jobs: bodyJobs,
  gateHub: bodyGateHub, sessions: bodySessions, vitals: bodyVitals, connectors: bodyConnectors,
  users: bodyUsers, credits: bodyCredits, pipelines: bodyPipelines, stripe: bodyStripe,
  modules: bodyModules, bugMonitor: bodyBugMonitor, portfolio: bodyPortfolio,
  markets: bodyMarkets,
  camMeasure: bodyCamMeasure, sanitize: bodySanitize,
  calendar: bodyCalendar,
  messages: bodyMessages,
  cleaner: bodyCleaner,
  premium: bodyPremium,
  generic: bodyGeneric,
};
// ---------------------------------------------------------------------------------------------
// KPI (dalla mappa + summary)
// ---------------------------------------------------------------------------------------------
export function kpiValue(k, summary) {
  const s = summary || {};
  const raw = k.path ? s[k.path] : undefined;
  if (k.format === 'bool') {
    if (raw === undefined || raw === null) return 'n/d';
    return raw ? (k.trueLabel || 'si') : (k.falseLabel || 'no');
  }
  if (k.format === 'ratio') {
    if (raw === undefined || raw === null) return 'n/d';
    const tot = k.ofPath ? s[k.ofPath] : undefined;
    return fmtNum(raw, 0) + ' / ' + (tot === undefined || tot === null ? 'n/d' : fmtNum(tot, 0));
  }
  if (raw === undefined || raw === null) return 'n/d';
  return fmtNum(raw, k.digits != null ? k.digits : 1) + (k.unit || '');
}

function kpiCard(k, summary) {
  const level = kpiLevel(k, summary);
  const cls = level === 'warn' || level === 'critical' ? level : (level === 'unknown' ? 'unknown' : '');
  return `<div class="kpi ${cls}"><span class="k">${esc(k.label)}</span><span class="v">${esc(kpiValue(k, summary))}</span></div>`;
}

export function renderKpis(summary, map = SECTIONS_MAP) {
  return (map.kpis || []).map((k) => kpiCard(k, summary)).join('');
}

// ---------------------------------------------------------------------------------------------
// Sezioni: unione di (mappa) e (snapshot). Una sezione dichiarata ma assente compare `unknown`;
// una sezione presente ma non dichiarata compare col `fallback`.
// ---------------------------------------------------------------------------------------------
export function composeSections(sections, map = SECTIONS_MAP) {
  const list = Array.isArray(sections) ? sections : [];
  const byId = new Map(list.map((s) => [s && s.id, s]));
  const out = [];
  const seen = new Set();
  for (const def of orderedSections(map)) {
    seen.add(def.id);
    let sec = byId.get(def.id);
    // Sezione COMPOSTA (es. il calendario da `tracking` + `backups`): il motore la costruisce dalla
    // mappa (`compose`) e dai composer dichiarati. Aggiungere una vista composta = una voce + un composer.
    if (!sec && def.compose && COMPOSERS[def.compose]) {
      const built = COMPOSERS[def.compose](byId, def, map);
      sec = { id: def.id, title: def.title, source: def.source, ...built };
    }
    if (!sec) {
      // Sezione OPZIONALE assente: non e' un buco, semplicemente questo host non la produce.
      if (def.optional) continue;
      sec = {
        id: def.id, title: def.title, source: def.source, status: 'unavailable',
        reason: 'sezione non presente nello snapshot', data: null,
      };
    }
    out.push({ def, section: sec });
  }
  const fb = map.fallback || {};
  let extra = 0;
  for (const sec of list) {
    if (!sec || seen.has(sec.id)) continue;
    const def = {
      id: sec.id,
      title: fb.title || sec.title || sec.id,
      source: sec.source,
      icon: fb.icon || 'activity',
      renderer: fb.renderer || 'generic',
      order: (fb.order ?? 1000) + extra++,
    };
    out.push({ def, section: sec });
  }
  return out;
}

// `ctx` = contesto di render (def + map): un renderer che ha bisogno di voci di mappa (es. la tab
// Progetti) le legge da qui; gli altri lo ignorano. Cosi' il motore non conosce nessun caso singolo.
function renderBody(def, section, status, ctx) {
  // Una sezione DEMO dichiara i suoi dati d'esempio (`section.demo`): si rende lo stesso, con il
  // banner nel corpo, ma la salute resta `non so` -> mai una card verde su dati finti.
  const demo = !!(section.demo && section.data && typeof section.data === 'object');
  if (section.status !== 'ok' && !demo) {
    return `<div class="nablock">non disponibile: ${esc(section.reason || 'motivo non dichiarato')}</div>`;
  }
  const fn = RENDERERS[def.renderer];
  if (!fn) {
    return `<div class="nablock">senza renderer per "${esc(def.renderer || 'assente')}": aggiungi una voce nella mappa</div>`;
  }
  const note = status.level === 'unknown'
    ? `<div class="note">dato incompleto: ${esc(status.reason || 'campo mancante')}</div>` : '';
  return note + fn(section.data || {}, ctx);
}

// ADATTAMENTO Testimone — ONESTA' (regola 80.4): una sezione con dati di ESEMPIO non puo' mai
// risultare verde, ne' nella card ne' nel conteggio di pagina. Il livello viene forzato a `unknown`
// col motivo dichiarato; il corpo aggiunge il banner. Una sola funzione per i due punti di uso.
function effectiveStatus(section, status) {
  if (section && section.demo && section.data) {
    return { ...status, level: 'unknown', reason: 'dati di esempio (fixture dichiarata)' };
  }
  return status;
}

export function renderSection(entry, map = SECTIONS_MAP, snapshot = null, now = Date.now(), opts = {}) {
  const { def, section } = entry;
  let status = sectionStatus(section, def, { now, snapshot, map });
  const isDemo = !!(section && section.demo && section.data);
  status = effectiveStatus(section, status);
  const demoNote = isDemo
    ? `<div class="note" data-demo="1">dati di <b>esempio</b>: nessun valore reale in questa card</div>`
    : '';
  // Motivo DICHIARATO dalla sezione (mappa `reasonPath`): piu' preciso della regola di salute.
  const customReason = def.reasonPath && section && section.data ? section.data[def.reasonPath] : null;
  const reasonText = status.level === 'ok' ? '' : (customReason ? String(customReason) : (status.reason || ''));
  const reason = reasonText ? ` <span class="reason">- ${esc(reasonText)}</span>` : '';
  const fresh = status.freshness || {};
  const freshLine = fresh.timestamp && Number.isFinite(Date.parse(fresh.timestamp))
    ? `<div class="fresh ${fresh.level}">aggiornato ${clockTime(fresh.timestamp)} (${humanAge(fresh.ageMs)})</div>`
    : `<div class="fresh unknown">aggiornamento non dichiarato</div>`;
  const srcText = def.source || (section && section.source) || 'non dichiarata';
  // La fonte e lo stato restano dichiarati ma su una riga sola: tre righe di meta sopra il contenuto
  // spostavano il calendario sotto la piega (misurato: 1171 px su 390x844).
  const freshShort = fresh.timestamp && Number.isFinite(Date.parse(fresh.timestamp))
    ? `agg. ${clockTime(fresh.timestamp)}` : 'agg. non dichiarato';
  return `<section class="card lvl-${status.level}${def.wide ? ' wide' : ''}" id="sec-${esc(def.id)}">
    <div class="cardhead"><h2><span class="ico">${iconSvg(def.icon)}</span>${esc(def.title || def.id)}</h2>
      ${statusPill(status.level, map)}</div>
    <details class="secmeta"><summary><span class="secmeta-line">fonte: <code>${esc(srcText)}</code>`
      + ` <span class="muted">· ${esc(freshShort)}</span></span></summary>
      <div class="src">fonte: <code>${esc(srcText)}</code>${reason}</div>
      ${demoNote}
      ${freshLine}
    </details>
    ${renderBody(def, section, status, { def, map, now, ...(opts || {}), demo: !!section.demo })}
  </section>`;
}

export function renderSections(sections, map = SECTIONS_MAP, snapshot = null, now = Date.now(), opts = {}) {
  return composeSections(sections, map)
    .map((e) => renderSection(e, map, snapshot, now, opts)).join('');
}

// ---------------------------------------------------------------------------------------------
// Pagina intera (pura): la usa app.js (solo per scrivere nel DOM) e i test.
// Con `opts.tab` (o `snapshot.tab`) mostra UNA tab per volta; default = `mappa.defaultTab` (oggi).
// `sectionsHtml` e' SEMPRE cio' che si vede: nessun consumatore puo' finire per impilare tutto.
// ---------------------------------------------------------------------------------------------
export function renderPage(snapshot, map = SECTIONS_MAP, now = Date.now(), opts = {}) {
  const snap = snapshot || {};
  const thresholds = (map && map.thresholds) || THRESHOLDS;
  const staleness = staleInfo(snap.generatedAt, now, thresholds);
  const entries = composeSections(snap.sections, map);
  const states = entries.map((e) => effectiveStatus(e.section, sectionStatus(e.section, e.def, { now, snapshot: snap, map })));
  const health = pageHealth(states);
  const requested = opts.tab != null ? opts.tab : snap.tab;
  // Le tab si potano SOLO sul payload dichiaratamente filtrato (vista collaudatore): la vista admin
  // resta identica, e un fixture parziale non fa sparire tab per sbaglio.
  const filtered = !!(snap.audience && snap.audience.filtered === true);
  const visible = filtered ? visibleTabIds(snap, map) : null;
  const requestedNorm = normalizeTab(requested, map);
  // Una tab richiesta ma senza contenuto (es. sezione admin filtrata per il viewer) non si apre.
  const norm = !visible || visible.includes(requestedNorm.tab)
    ? requestedNorm
    : { ...normalizeTab(null, map), valid: false, requested: requestedNorm.requested, reason: requestedNorm.reason };
  const activeTab = norm.tab;
  // ADATTAMENTO Testimone: con dati di esempio i numerini delle tab si SPENGONO (opts.counts === false),
  // perche' un badge e' un'affermazione sul presente. Le card lo dichiarano comunque col banner.
  const counts = opts.counts === false ? {} : tabCounts(snap, map);
  const tabsHtml = renderTabNav(map, activeTab, { counts, visible });
  const tabTitle = (tabDef(map, activeTab) || {}).title || activeTab;
  let sectionsHtml;
  const note = norm.reason ? `<div class="note">${esc(norm.reason)}: mostro la tab "${esc(tabTitle)}"</div>` : '';
  // ADATTAMENTO Testimone: NESSUNA tab speciale. Ogni tab (compresa la default) rende le proprie
  // sezioni dalla mappa. La coda di lavoro di Genoma (`renderTodayHtml`) e la tab cam non esistono in
  // questo prodotto: restano nel file copiato come codice non usato, non come ramo del motore.
  const list = tabEntries(entries, activeTab, map);
  const sectionOpts = {
    detailUrlTemplate: opts.detailUrlTemplate,
    calendarState: opts.calendarState,
    messagesState: opts.messagesState,
  };
  sectionsHtml = note + list.map((e) => renderSection(e, map, snap, now, sectionOpts)).join('');
  return {
    staleness, health,
    kpisHtml: renderKpis(snap.summary || {}, map),
    tabsHtml, activeTab, tabTitle, requestedTab: norm.requested, tabValid: norm.valid,
    tabCounts: counts,
    sectionsHtml, entries, states,
  };
}

export function killswitchBanner(summary) {
  const s = summary || {};
  if (!s.killswitch) return null;
  return '<strong>KILLSWITCH ATTIVO</strong><br>' + esc(s.killswitchReason || 'motivo non dichiarato');
}
