// MOTORE della salute/della staleness (regola 48): legge le REGOLE dichiarative dalla mappa e le
// valuta sui dati. PURA: nessun DOM, nessuna rete, nessun I/O -> testabile in Node.
//
// Onesta' (regola 80.4): una fonte assente NON e' mai verde -> `unknown` col motivo; un campo
// mancante rende la sezione `unknown` (non si finge `ok`). La staleness puo' solo PEGGIORARE il
// livello, mai migliorarlo.
//
// Il pattern delle condizioni dichiarative (op/path/value) e' adattato dal modello di condizione
// di Home Assistant (validate-condition: numeric_state/state, and/or/not) - vedi il dossier di loot.

import { humanAge } from './format.mjs';

export const LEVELS = ['ok', 'unknown', 'warn', 'critical'];
const RANK = { ok: 0, unknown: 1, warn: 2, critical: 3 };

export function worst(a, b) {
  return (RANK[b] ?? 0) > (RANK[a] ?? 0) ? b : a;
}

function coerce(v) {
  if (typeof v === 'boolean' || typeof v === 'number') return v;
  if (typeof v === 'string') {
    const s = v.trim();
    if (s === 'true') return true;
    if (s === 'false') return false;
    if (s !== '' && Number.isFinite(Number(s))) return Number(s);
    return s;
  }
  return v;
}

function toBool(v) {
  const c = coerce(v);
  return c === true || c === 1 || c === 'true' || c === '1';
}

// Confronto con l'operatore dichiarato. Numerico quando entrambi sono numeri, altrimenti stringa;
// per i booleani solo == / != hanno senso.
export function compare(op, a, b) {
  const x = coerce(a), y = coerce(b);
  if (typeof x === 'boolean' || typeof y === 'boolean') {
    const bx = toBool(x), by = toBool(y);
    if (op === '==') return bx === by;
    if (op === '!=') return bx !== by;
    return false;
  }
  const nx = Number(x), ny = Number(y);
  const numeric = Number.isFinite(nx) && Number.isFinite(ny);
  switch (op) {
    case '==': return numeric ? nx === ny : String(x) === String(y);
    case '!=': return numeric ? nx !== ny : String(x) !== String(y);
    case '>=': return numeric && nx >= ny;
    case '>': return numeric && nx > ny;
    case '<=': return numeric && nx <= ny;
    case '<': return numeric && nx < ny;
    default: return false;
  }
}

// dot-path dentro i dati. `righe[].campo` raccoglie il valore di ogni elemento in un array.
export function resolvePath(data, path) {
  if (!path || typeof path !== 'string') return { ok: false, reason: 'path assente' };
  return walk(data, path.split('.'), path);
}

function walk(cur, segs, full) {
  if (segs.length === 0) return { ok: true, value: cur };
  if (cur === undefined || cur === null) return { ok: false, reason: 'campo assente: ' + full };
  const head = segs[0];
  const isArr = head.endsWith('[]');
  const name = isArr ? head.slice(0, -2) : head;
  let v;
  if (name === '') {
    v = cur;
  } else {
    if (typeof cur !== 'object') return { ok: false, reason: 'campo assente: ' + full };
    v = cur[name];
  }
  if (v === undefined || v === null) return { ok: false, reason: 'campo assente: ' + full };
  if (isArr) {
    if (!Array.isArray(v)) return { ok: false, reason: 'atteso un array: ' + name };
    const out = [];
    let firstReason = null;
    // Un BUCO in una riga non spegne il presidio su tutte le altre: si aggrega su quelle che il
    // campo ce l'hanno (es. `rows[].openIncidents` con 60 progetti tracciati e 13 no). Se NESSUNA
    // riga lo dichiara resta `ok:false` (mai fingere un dato). Il numero dei buchi viaggia in `holes`.
    for (const item of v) {
      const r = walk(item, segs.slice(1), full);
      if (!r.ok) { if (!firstReason) firstReason = r.reason; continue; }
      out.push(r.value);
    }
    if (out.length === 0) return { ok: false, reason: firstReason || ('campo assente: ' + full) };
    return { ok: true, value: out, holes: v.length - out.length };
  }
  return walk(v, segs.slice(1), full);
}

function applyAgg(values, agg) {
  const mode = agg || 'max';
  if (mode === 'count') return values.length;
  if (mode === 'any') return values.some((v) => toBool(v));
  const nums = values.map(Number).filter((n) => Number.isFinite(n));
  if (nums.length === 0) return { ok: false, reason: 'nessun valore numerico da aggregare' };
  if (mode === 'min') return Math.min(...nums);
  if (mode === 'sum') return nums.reduce((a, b) => a + b, 0);
  return Math.max(...nums);
}

export function resolveMetric(data, path, agg) {
  const r = resolvePath(data, path);
  if (!r.ok) return r;
  if (Array.isArray(r.value)) {
    const a = applyAgg(r.value, agg);
    if (a && typeof a === 'object') return a;
    // `holes` = righe senza il campo (dichiarato, non nascosto): il valore resta valido.
    return { ok: true, value: a, holes: r.holes || 0 };
  }
  return r;
}

// Valuta UNA regola. optional: campo mancante -> la regola si salta (non rende `unknown`).
export function evaluateRule(rule, data) {
  if (!rule || typeof rule !== 'object' || !rule.path) {
    return { decided: false, triggered: false, skipped: true, reason: null };
  }
  const m = resolveMetric(data, rule.path, rule.agg);
  if (!m.ok) {
    if (rule.optional) return { decided: false, triggered: false, skipped: true, reason: null };
    return { decided: false, triggered: false, skipped: false, reason: 'dato mancante: ' + rule.path };
  }
  let ref;
  if (rule.valuePath) {
    const rv = resolveMetric(data, rule.valuePath, rule.agg);
    if (!rv.ok) return { decided: false, triggered: false, skipped: false, reason: 'dato mancante: ' + rule.valuePath };
    ref = rv.value;
  } else {
    ref = rule.value;
  }
  if (ref === undefined) return { decided: false, triggered: false, skipped: false, reason: 'regola senza valore: ' + rule.path };
  return { decided: true, triggered: compare(rule.op || '==', m.value, ref), reason: null };
}

// Le regole di livello di un KPI possono omettere `path`: in quel caso ereditano il path del KPI.
function withDefaultPath(rules, path) {
  if (rules === undefined || rules === null) return rules;
  const list = Array.isArray(rules) ? rules : [rules];
  return list.map((r) => (r && r.path ? r : { ...r, path }));
}

function describeRule(rule, data) {
  if (!rule || !rule.path) return null;
  const mv = resolveMetric(data, rule.path, rule.agg);
  const rv = rule.valuePath ? resolveMetric(data, rule.valuePath, rule.agg) : null;
  const now = mv.ok ? mv.value : '?';
  const ref = rv ? (rv.ok ? rv.value : '?') : rule.value;
  return `${rule.path} ${rule.op || '=='} ${ref} (ora ${now})`;
}

// Valuta un gruppo di regole (oggetto o array). Un array scatta se UNA regola scatta.
export function evalGroup(rules, data) {
  if (rules === undefined || rules === null) return { decided: true, triggered: false, reason: null };
  const list = Array.isArray(rules) ? rules : [rules];
  if (list.length === 0) return { decided: true, triggered: false, reason: null };
  let undecided = null;
  for (const r of list) {
    const ev = evaluateRule(r, data);
    if (ev.decided && ev.triggered) {
      return { decided: true, triggered: true, rule: r, reason: describeRule(r, data) };
    }
    if (!ev.decided && !ev.skipped) undecided = ev.reason;
  }
  if (undecided) return { decided: false, triggered: false, reason: undecided };
  return { decided: true, triggered: false, reason: null };
}

// Livello di salute di una sezione dalle regole della mappa. Fonte assente -> unknown col motivo.
export function sectionHealth(section, def) {
  const status = section && section.status;
  if (status !== 'ok') {
    return { level: 'unknown', reason: (section && section.reason) || 'fonte non disponibile' };
  }
  const data = (section && section.data) || {};
  const health = (def && def.health) || {};
  const crit = evalGroup(health.critical, data);
  const warn = evalGroup(health.warn, data);
  if (crit.decided && crit.triggered) return { level: 'critical', reason: crit.reason };
  if (warn.decided && warn.triggered) return { level: 'warn', reason: warn.reason };
  if (!crit.decided) return { level: 'unknown', reason: crit.reason || 'dato insufficiente' };
  if (!warn.decided) return { level: 'unknown', reason: warn.reason || 'dato insufficiente' };
  return { level: 'ok', reason: null };
}

function sectionTimestamp(section, snapshot) {
  const d = (section && section.data) || {};
  return d.generatedAt || d.updatedAt || d.ts || d.at || (snapshot && snapshot.generatedAt) || null;
}

// Freschezza di SEZIONE (soglie dalla mappa, sezione puo' sovrascriverle).
export function sectionFreshness(section, def, snapshot, now, map) {
  const ts = sectionTimestamp(section, snapshot);
  const t = Date.parse(ts);
  const th = (map && map.thresholds) || { warnMs: 12 * 60 * 1000, staleMs: 20 * 60 * 1000 };
  const warnMs = (def && def.staleWarnMs) != null ? def.staleWarnMs : th.warnMs;
  const staleMs = (def && def.staleAfterMs) != null ? def.staleAfterMs : th.staleMs;
  if (!Number.isFinite(t)) {
    return { ageMs: null, level: 'unknown', timestamp: ts, label: 'aggiornamento non dichiarato' };
  }
  const ageMs = Math.max(0, now - t);
  if (ageMs > staleMs) return { ageMs, level: 'critical', timestamp: ts, label: 'stantio' };
  if (ageMs > warnMs) return { ageMs, level: 'warn', timestamp: ts, label: 'vecchio' };
  return { ageMs, level: 'ok', timestamp: ts, label: 'aggiornato' };
}

// Stato finale di una sezione: salute + staleness (la staleness puo' solo peggiorare).
export function sectionStatus(section, def, ctx = {}) {
  const now = typeof ctx.now === 'number' ? ctx.now : Date.now();
  const health = sectionHealth(section, def);
  const freshness = sectionFreshness(section, def, ctx.snapshot, now, ctx.map);
  let level = health.level;
  let reason = health.reason;
  if (freshness.level !== 'ok' && RANK[freshness.level] > RANK[level]) {
    level = freshness.level;
    reason = freshness.level === 'unknown'
      ? 'aggiornamento non dichiarato'
      : 'aggiornamento ' + freshness.label + ' (' + humanAge(freshness.ageMs) + ')';
  }
  return { level, reason, health, freshness };
}

// Livello di un KPI. Valore assente -> unknown (mai verde).
export function kpiLevel(kpi, summary) {
  const data = summary || {};
  const declared = kpi.path && (data[kpi.path] !== undefined && data[kpi.path] !== null);
  const crit = evalGroup(withDefaultPath(kpi.level && kpi.level.critical, kpi.path), data);
  const warn = evalGroup(withDefaultPath(kpi.level && kpi.level.warn, kpi.path), data);
  if (crit.decided && crit.triggered) return 'critical';
  if (warn.decided && warn.triggered) return 'warn';
  if (!declared) return 'unknown';
  return 'ok';
}

// Salute complessiva: il PEGGIORE dei livelli presenti (mai un 100/100 finto).
export function pageHealth(states) {
  const counts = { ok: 0, warn: 0, critical: 0, unknown: 0 };
  let level = 'ok';
  for (const s of states || []) {
    const l = (s && s.level) || 'unknown';
    counts[l] = (counts[l] || 0) + 1;
    level = worst(level, l);
  }
  return { level, counts };
}
