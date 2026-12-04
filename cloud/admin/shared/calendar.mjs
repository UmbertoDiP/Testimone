// MOTORE DEL CALENDARIO (puro: nessun DOM, nessuna rete, nessun I/O). Regola 48: mappa + motore + test.
//
// Perche' esiste: la tab Calendario deve mostrare i NUMERI REALI del giorno (chiamate, minuti, messaggi
// WhatsApp, media) letti da D1 `track_daily` via `/api/state` (sezione tracking). Qui c'e' solo la
// matematica del mese e l'aggregazione; il rendering vive in `render.mjs` (stessa verita' in Node e nel
// browser). `day` e' un identificativo `YYYY-MM-DD` OPACO: non si converte mai in UTC (un giorno non deve
// slittare di fuso). Il fuso locale si usa solo per gli istanti ISO dei backup (`toDayKey`).
//
// Onesta' (regola 80.4): un giorno senza righe nella fonte NON e' "0 chiamate", e' un giorno senza dato
// (`has: false`, nessun badge). I totali del mese sommano SOLO i giorni presenti.

import calendarize from '../vendor/calendar/calendarize.mjs';

export const MONTHS_IT = [
  'gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno',
  'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre',
];

export const WEEKDAYS_IT = ['Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab', 'Dom'];

export function pad2(n) {
  return String(n).padStart(2, '0');
}

// Giorno LOCALE di una data (per gli istanti ISO dei backup, es. createdAt). Non per le chiavi `day`.
export function toDayKey(date) {
  if (!(date instanceof Date) || Number.isNaN(date.getTime())) return null;
  return date.getFullYear() + '-' + pad2(date.getMonth() + 1) + '-' + pad2(date.getDate());
}

export function nowDayKey(now = Date.now()) {
  return toDayKey(new Date(now));
}

// Chiave mese `YYYY-MM` da una data o da un istante.
export function monthKeyOf(value) {
  const d = value instanceof Date ? value : new Date(value);
  if (Number.isNaN(d.getTime())) return null;
  return d.getFullYear() + '-' + pad2(d.getMonth() + 1);
}

export function parseMonthKey(key) {
  const m = /^(\d{4})-(\d{2})$/.exec(String(key == null ? '' : key));
  if (!m) return null;
  const year = Number(m[1]);
  const monthIndex = Number(m[2]) - 1;
  if (!Number.isInteger(monthIndex) || monthIndex < 0 || monthIndex > 11) return null;
  if (!Number.isFinite(year)) return null;
  return { year, monthIndex };
}

// Sposta il cursore di `delta` mesi (negativo = indietro). Ritorna `YYYY-MM`.
export function shiftMonth(key, delta) {
  const p = parseMonthKey(key);
  if (!p) return key;
  const d = new Date(p.year, p.monthIndex + Number(delta || 0), 1);
  return monthKeyOf(d);
}

export function capWord(s) {
  const str = String(s == null ? '' : s);
  return str ? str.charAt(0).toUpperCase() + str.slice(1) : str;
}

export function monthLabel(key, months = MONTHS_IT) {
  const p = parseMonthKey(key);
  if (!p) return '';
  const name = (Array.isArray(months) && months[p.monthIndex]) || MONTHS_IT[p.monthIndex];
  return capWord(name) + ' ' + p.year;
}

// Matrice del mese lun-dom: settimane x 7 numeri (0 = cella vuota). Usa il componente vendorizzato.
export function weeksOf(year, monthIndex) {
  return calendarize(new Date(year, monthIndex, 1), 1);
}

function num(v) {
  const n = Number(v);
  return Number.isFinite(n) ? n : 0;
}

/**
 * Modello del mese.
 * @param {Array} days righe della sezione tracking: [{ day, calls, minutes, messages, media, lastEvent }]
 * @param {string} key `YYYY-MM`
 * @param {object} opts { today, months, weekdays }
 * @returns {{key,year,monthIndex,label,weeks,byDay,totals,daysWithData}}
 */
export function buildMonth(days, key, opts = {}) {
  const p = parseMonthKey(key) || parseMonthKey(monthKeyOf(new Date()));
  const months = Array.isArray(opts.months) && opts.months.length ? opts.months : MONTHS_IT;
  const today = opts.today || nowDayKey();
  const byDay = {};
  const list = Array.isArray(days) ? days : [];
  for (const row of list) {
    if (!row || typeof row.day !== 'string') continue;
    const day = row.day;
    byDay[day] = {
      day,
      calls: num(row.calls),
      minutes: num(row.minutes),
      messages: num(row.messages),
      media: num(row.media),
      lastEvent: row.lastEvent || null,
    };
  }

  const prefix = key && p ? (p.year + '-' + pad2(p.monthIndex + 1) + '-') : '';
  let daysWithData = 0;
  const totals = { calls: 0, minutes: 0, messages: 0, media: 0 };
  for (const day of Object.keys(byDay)) {
    if (prefix && !day.startsWith(prefix)) continue;
    const a = byDay[day];
    totals.calls += a.calls;
    totals.minutes += a.minutes;
    totals.messages += a.messages;
    totals.media += a.media;
    daysWithData += 1;
  }

  const weeks = weeksOf(p.year, p.monthIndex).map((week) => week.map((n) => {
    if (!n) return null;
    const dayKey = (p.year + '-' + pad2(p.monthIndex + 1) + '-' + pad2(n));
    const agg = byDay[dayKey] || null;
    return {
      n,
      key: dayKey,
      today: dayKey === today,
      has: !!agg,
      calls: agg ? agg.calls : 0,
      minutes: agg ? agg.minutes : 0,
      messages: agg ? agg.messages : 0,
      media: agg ? agg.media : 0,
      lastEvent: agg ? agg.lastEvent : null,
    };
  }));

  return {
    key, year: p.year, monthIndex: p.monthIndex,
    label: monthLabel(key, months), weeks, byDay, totals, daysWithData,
  };
}

// Badge del giorno: SOLO i tipi con valore > 0 (un giorno con 0 non produce badge, mai uno zero finto).
// `types` viene dalla mappa (`calendarView.filters`): { id, key, label, ... }.
export function dayBadges(cell, types) {
  if (!cell || !cell.has) return [];
  const out = [];
  for (const t of Array.isArray(types) ? types : []) {
    if (!t || !t.key) continue;
    const value = num(cell[t.key]);
    if (value > 0) out.push({ id: t.id || t.key, key: t.key, label: t.label || t.key, value });
  }
  return out;
}

// Dettaglio di un giorno: aggregati + backup del giorno (i backup hanno un `day` locale gia' calcolato).
export function dayDetail(data, dayKey) {
  const d = data && typeof data === 'object' ? data : {};
  const byDay = d.byDay && typeof d.byDay === 'object' ? d.byDay : buildMonth(d.days, monthKeyOf(dayKey), {}).byDay;
  const agg = byDay[dayKey] || null;
  const backups = (Array.isArray(d.backups) ? d.backups : []).filter((b) => b && b.day === dayKey);
  return { agg, backups };
}

function dayKeyToDate(dayKey) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dayKey == null ? '' : dayKey));
  if (!m) return null;
  const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
  return Number.isNaN(d.getTime()) ? null : d;
}

// Settimana lun-dom che contiene `dayKey`.
export function weekRange(dayKey) {
  const d = dayKeyToDate(dayKey);
  if (!d) return null;
  const dow = d.getDay(); // 0 = domenica
  const back = dow === 0 ? 6 : dow - 1; // quanti giorni indietro fino a lunedi
  const monday = new Date(d.getFullYear(), d.getMonth(), d.getDate() - back);
  const sunday = new Date(monday.getFullYear(), monday.getMonth(), monday.getDate() + 6);
  return { from: toDayKey(monday), to: toDayKey(sunday) };
}

export function monthRange(monthKey) {
  const p = parseMonthKey(monthKey);
  if (!p) return null;
  const from = new Date(p.year, p.monthIndex, 1);
  const to = new Date(p.year, p.monthIndex + 1, 0);
  return { from: toDayKey(from), to: toDayKey(to) };
}

export function yearRange(monthKey) {
  const p = parseMonthKey(monthKey);
  if (!p) return null;
  return { from: p.year + '-01-01', to: p.year + '-12-31' };
}

/**
 * Intervallo di export da una frequenza dichiarata in mappa (`calendarView.export.freqs`).
 * ctx: { dayKey, monthKey }. Ritorna { from, to } oppure null se non calcolabile.
 */
export function rangeFor(freq, ctx = {}) {
  const id = String(freq || '').toLowerCase();
  const dayKey = ctx.dayKey || nowDayKey();
  const monthKey = ctx.monthKey || monthKeyOf(dayKey);
  if (id === 'day' || id === 'giorno') return { from: dayKey, to: dayKey };
  if (id === 'week' || id === 'settimana') return weekRange(dayKey);
  if (id === 'month' || id === 'mese') return monthRange(monthKey);
  if (id === 'year' || id === 'anno') return yearRange(monthKey);
  return null; // intervallo: lo dichiara il client (due date)
}

export function isValidDayKey(value) {
  const s = String(value == null ? '' : value);
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(s);
  if (!m) return false;
  const y = Number(m[1]); const mo = Number(m[2]); const d = Number(m[3]);
  if (mo < 1 || mo > 12 || d < 1 || d > 31) return false;
  const date = new Date(y, mo - 1, d);
  // Rifiuta le date normalizzate (es. 2026-02-30 -> 2 marzo): deve essere un giorno REALE.
  return date.getFullYear() === y && date.getMonth() === mo - 1 && date.getDate() === d;
}

// Durata leggibile: secondi/minuti -> `m:ss` per i badge, `Xh Ym` per il riepilogo.
export function fmtDuration(totalMinutes) {
  const m = Math.max(0, Math.round(Number(totalMinutes) || 0));
  if (m < 60) return '0:' + pad2(m);
  const h = Math.floor(m / 60);
  const rest = m % 60;
  return h + 'h ' + pad2(rest) + 'm';
}

// Riepilogo sintetico del giorno: "1 voce | 0:40 | 1 media" (mai un conteggio inventato).
export function daySummary(agg, labels = {}) {
  if (!agg) return '';
  const parts = [];
  if (num(agg.calls) > 0) parts.push(num(agg.calls) + ' ' + (labels.calls || 'voci'));
  if (num(agg.minutes) > 0) parts.push(fmtDuration(agg.minutes));
  if (num(agg.messages) > 0) parts.push(num(agg.messages) + ' ' + (labels.messages || 'messaggi'));
  if (num(agg.media) > 0) parts.push(num(agg.media) + ' ' + (labels.media || 'media'));
  return parts.join(' | ');
}

// ---------------------------------------------------------------------------------------------
// TASTIERA DEL CALENDARIO (ARIA grid, direttiva 2026-12-04): roving tabindex e movimento del
// focus sono PURI (nessun DOM), cosi' la regola che il test verifica e' la stessa che il browser
// applica. Un solo giorno ha tabindex 0 (quello selezionato o oggi), gli altri -1.
// ---------------------------------------------------------------------------------------------
export function rovingTabIndex(cells, selected) {
  const list = Array.isArray(cells) ? cells : [];
  const keys = list.filter((c) => c && typeof c.key === 'string').map((c) => c.key);
  const todayKey = (list.find((c) => c && c.today && typeof c.key === 'string') || {}).key;
  const focusKey = (typeof selected === 'string' && keys.includes(selected))
    ? selected
    : (todayKey || keys[0] || null);
  return list.map((c) => ({
    ...(c || {}),
    tabindex: c && c.key === focusKey ? 0 : -1,
    selected: !!(c && typeof selected === 'string' && c.key === selected),
  }));
}

// Frecce: -1/+1 giorno, -7/+7 settimana; Home/End: lunedi/domenica della settimana; PageUp/
// PageDown: mese precedente/successivo (giorno clampato). Le frecce restano DENTRO il mese
// mostrato (clamp ai bordi): il focus non esce mai dalle celle reali della griglia.
const KEY_DELTA = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };

export function moveFocus(dayKey, key, opts = {}) {
  const d = dayKeyToDate(dayKey);
  if (!d) return dayKey;
  const monthKey = opts.monthKey || monthKeyOf(dayKey);
  if (key === 'PageUp' || key === 'PageDown') {
    const shifted = shiftMonth(monthKey, key === 'PageUp' ? -1 : 1);
    const r = monthRange(shifted);
    if (!r) return dayKey;
    const lastDay = Number(r.to.slice(8, 10));
    return shifted + '-' + pad2(Math.min(d.getDate(), lastDay));
  }
  let delta = KEY_DELTA[key];
  if (key === 'Home') delta = -((d.getDay() + 6) % 7);
  else if (key === 'End') delta = 6 - ((d.getDay() + 6) % 7);
  if (!Number.isFinite(delta)) return dayKey;
  const next = new Date(d.getFullYear(), d.getMonth(), d.getDate() + delta);
  let nextKey = toDayKey(next);
  if (!nextKey) return dayKey;
  const range = monthRange(monthKey);
  if (range) {
    if (nextKey < range.from) nextKey = range.from;
    if (nextKey > range.to) nextKey = range.to;
  }
  return nextKey;
}
