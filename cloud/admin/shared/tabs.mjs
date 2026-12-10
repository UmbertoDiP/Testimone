// MOTORE DELLE TAB (regola 48): mappa -> nav + filtro delle sezioni. PURA (nessun DOM, nessun I/O).
// La mappa (`sections.mjs`) dichiara le tab e la `tab` di ogni sezione: qui non c'e' nessun elenco
// scritto a mano ne' un ramo per sezione. Una tab nuova = una voce di mappa.
//
// Contratto (testato):
//   - deep-link `?tab=<id>`, default `mappa.defaultTab` (oggi);
//   - UNA tab per volta: le sezioni di un'altra tab NON finiscono nel pannello reso;
//   - `aria-selected` esattamente su una tab, `role=tablist`/`tab`, pannello `role=tabpanel`;
//   - tastiera: ArrowLeft/ArrowRight/Home/End (helper puro `nextTabId`);
//   - il numerino di una tab viene dal PAYLOAD (`count` nella mappa); se la fonte non e' leggibile
//     non c'e' numerino (mai uno 0 inventato, mai un badge fisso).

import { orderedTabs, tabDef, SECTIONS_MAP } from './sections.mjs';
import { iconSvg } from './icons.mjs';
import { groupOf, GROUPS } from './layout.mjs';

export function defaultTabId(map = SECTIONS_MAP) {
  const wanted = map && map.defaultTab;
  return (tabDef(map, wanted) ? wanted : (orderedTabs(map)[0] || { id: 'oggi' }).id);
}

// Valida una tab richiesta. `requested` != null ma sconosciuta -> si ricade sul default DICHIARANDOLO.
export function normalizeTab(value, map = SECTIONS_MAP) {
  const fallback = defaultTabId(map);
  if (value == null || value === '') return { tab: fallback, valid: true, requested: null, reason: null };
  const id = String(value).trim().toLowerCase();
  if (tabDef(map, id)) return { tab: id, valid: true, requested: id, reason: null };
  return { tab: fallback, valid: false, requested: id, reason: 'tab sconosciuta: ' + id };
}

// Estrae `?tab=` da una query string (o da un URL). Accetta anche `tab` senza punto interrogativo.
export function tabFromSearch(search, map = SECTIONS_MAP) {
  let q = String(search == null ? '' : search);
  const qi = q.indexOf('?');
  if (qi > -1) q = q.slice(qi + 1);
  const params = new URLSearchParams(q);
  return normalizeTab(params.get('tab'), map);
}

// Filtra le voci (def+section) della tab attiva. Una sezione senza `tab` cade nel fallback della mappa.
export function tabEntries(entries, tabId, map = SECTIONS_MAP) {
  const fallbackTab = (map && map.fallback && map.fallback.tab) || defaultTabId(map);
  return (Array.isArray(entries) ? entries : []).filter((e) => {
    const t = (e && e.def && e.def.tab) || fallbackTab;
    return t === tabId;
  });
}

// Conteggi delle tab, SEMPRE dal payload. `null` = fonte non leggibile (nessun numerino).
// ADATTAMENTO Testimone (regola 48): la mappa dichiara `count` (chiave numerica in `snapshot.summary`)
// oppure `countFrom` ({ section, path }) per leggerlo da una sezione. Nessun id di sezione cablato
// qui dentro (nella dashboard Genoma c'erano cinque id scritti a mano).
function dotGet(obj, path) {
  if (!path) return null;
  let cur = obj;
  for (const part of String(path).split('.')) {
    if (cur == null || typeof cur !== 'object') return null;
    cur = cur[part];
  }
  return cur == null ? null : cur;
}

export function tabCounts(snapshot, map = SECTIONS_MAP) {
  const snap = snapshot || {};
  const list = Array.isArray(snap.sections) ? snap.sections : [];
  const byId = new Map(list.map((s) => [s && s.id, s]));
  const summary = (snap && snap.summary) || {};
  const out = {};
  for (const t of orderedTabs(map)) {
    if (!t.count && !t.countFrom) continue;
    let value = null;
    if (t.countFrom && t.countFrom.section) {
      const sec = byId.get(t.countFrom.section);
      const data = sec && sec.status === 'ok' && sec.data && typeof sec.data === 'object' ? sec.data : null;
      const raw = data ? dotGet(data, t.countFrom.path) : null;
      value = Number.isFinite(Number(raw)) ? Number(raw) : null;
    } else if (t.count) {
      const raw = summary[t.count];
      value = raw == null || raw === '' || !Number.isFinite(Number(raw)) ? null : Number(raw);
    }
    out[t.id] = value;
  }
  return out;
}

// Quali tab hanno DAVVERO contenuto in questo payload. Una tab i cui def di sezione non compaiono
// nemmeno nel payload non si mostra (il pubblico viewer non riceve le sezioni admin: mostrare una
// tab vuota e' una promessa che la pagina non puo' mantenere). Una sezione PRESENTE ma non leggibile
// resta: li' la pagina dice "non so", che e' informazione vera.
export function visibleTabIds(snapshot, map = SECTIONS_MAP) {
  const snap = snapshot || {};
  const list = Array.isArray(snap.sections) ? snap.sections : [];
  const present = new Set(list.map((s) => s && s.id).filter(Boolean));
  const defs = Array.isArray(map && map.sections) ? map.sections : [];
  const out = [];
  for (const t of orderedTabs(map)) {
    if (t.id === defaultTabId(map)) { out.push(t.id); continue; }
    const own = defs.filter((d) => d && d.tab === t.id);
    if (!own.length) { out.push(t.id); continue; }
    if (own.some((d) => present.has(d.id))) out.push(t.id);
  }
  return out;
}

// Nav delle tab: link con `?tab=` (deep-link e funziona senza JS), role/aria per la tastiera.
export function renderTabNav(map = SECTIONS_MAP, activeTab = null, opts = {}) {
  const visible = Array.isArray(opts.visible) || opts.visible instanceof Set ? opts.visible : null;
  const allowed = visible ? new Set(visible) : null;
  const active = normalizeTab(activeTab == null ? null : activeTab, map).tab;
  const counts = opts.counts || {};
  // I due gruppi (I miei dati / Piattaforma) ordinano le tab: prima cio' che e' dell'utente.
  const groupRank = (id) => (groupOf(id) === 'platform' ? 1 : 0);
  const list = orderedTabs(map)
    .filter((t) => !allowed || allowed.has(t.id))
    .sort((a, b) => groupRank(a.id) - groupRank(b.id));
  let lastGroup = null;
  const items = list.map((t) => {
    const selected = t.id === active;
    const n = counts[t.id];
    const badge = Number.isFinite(Number(n)) && Number(n) > 0
      ? `<span class="tabcount" aria-label="${Number(n)} elementi">${Number(n)}</span>` : '';
    const g = groupOf(t.id);
    const sep = g && g !== lastGroup
      ? `<span class="tabgroup" role="presentation" data-tab-group="${escapeAttr(g)}">`
        + `${escapeHtml((GROUPS.find((x) => x.id === g) || {}).label || g)}</span>`
      : '';
    lastGroup = g || lastGroup;
    return sep + `<a class="tab${selected ? ' is-active' : ''}" id="tab-${t.id}" role="tab"`
      + ` aria-selected="${selected ? 'true' : 'false'}" aria-controls="panel-${t.id}"`
      + ` tabindex="${selected ? '0' : '-1'}" href="?tab=${encodeURIComponent(t.id)}"`
      + ` data-tab="${t.id}" title="${escapeAttr(t.hint || t.title)}">`
      + `<span class="tabico">${iconSvg(t.icon || 'activity')}</span>`
      + `<span class="tablabel">${escapeHtml(t.title || t.id)}</span>${badge}</a>`;
  }).join('');
  // Il contenitore `.tabbar` e` il nav esterno (#tabs): qui si rende solo la fila, senza annidarlo.
  return `<div class="tabs" role="tablist" aria-label="Sezioni della dashboard" data-tabs>${items}</div>`;
}

// Tastiera: ritorna l'id della tab da attivare. Le frecce girano (wrapping); Home/End ai bordi.
// Un tasto non gestito ritorna la tab corrente (nessun movimento a sorpresa).
export function nextTabId(activeTab, key, map = SECTIONS_MAP) {
  const ids = orderedTabs(map).map((t) => t.id);
  if (!ids.length) return activeTab;
  const i = Math.max(0, ids.indexOf(activeTab));
  switch (key) {
    case 'ArrowRight': case 'ArrowDown': return ids[(i + 1) % ids.length];
    case 'ArrowLeft': case 'ArrowUp': return ids[(i - 1 + ids.length) % ids.length];
    case 'Home': return ids[0];
    case 'End': return ids[ids.length - 1];
    default: return ids[i];
  }
}

export function escapeHtml(v) {
  return String(v == null ? '' : v)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

function escapeAttr(v) {
  return escapeHtml(v).replace(/'/g, '&#39;');
}
