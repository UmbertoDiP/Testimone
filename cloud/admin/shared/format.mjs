// Helper PURI condivisi da pagina e worker (nessun DOM, nessun I/O): una sola implementazione
// della staleness e della formattazione, cosi' la pagina e il Worker dicono la stessa cosa.

// Soglie di staleness: il publisher gira ogni 5 min. 12 min = avviso, 20 min = stantio.
export const THRESHOLDS = { warnMs: 12 * 60 * 1000, staleMs: 20 * 60 * 1000 };

// Livello di freschezza di uno snapshot. Fail-closed: senza una data valida NON e' "fresco".
export function staleInfo(generatedAt, now, thresholds = THRESHOLDS) {
  const t = Date.parse(generatedAt);
  if (!Number.isFinite(t)) return { ageMs: null, level: 'unknown', label: 'data assente' };
  const ageMs = Math.max(0, now - t);
  if (ageMs > thresholds.staleMs) return { ageMs, level: 'stale', label: 'stantio' };
  if (ageMs > thresholds.warnMs) return { ageMs, level: 'warn', label: 'vecchio' };
  return { ageMs, level: 'fresh', label: 'fresco' };
}

export function humanAge(ms) {
  if (ms == null || !Number.isFinite(ms)) return 'n/d';
  const s = Math.round(ms / 1000);
  if (s < 60) return s + ' s fa';
  const m = Math.round(s / 60);
  if (m < 60) return m + ' min fa';
  const h = Math.floor(m / 60);
  return h + ' h ' + (m % 60) + ' min fa';
}

// Ora locale HH:MM (l'utente legge il telefono, non un ISO).
export function clockTime(isoOrMs) {
  const d = isoOrMs instanceof Date ? isoOrMs : new Date(isoOrMs);
  if (Number.isNaN(d.getTime())) return 'n/d';
  const p = (n) => String(n).padStart(2, '0');
  return p(d.getHours()) + ':' + p(d.getMinutes());
}

export function fmtNum(v, digits = 1) {
  if (v == null || v === '') return 'n/d';
  const n = Number(v);
  if (!Number.isFinite(n)) return String(v);
  return n.toLocaleString('it-IT', { minimumFractionDigits: 0, maximumFractionDigits: digits });
}
