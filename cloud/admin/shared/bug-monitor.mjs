// MOTORE del Bug Monitor (regola 48): filtri, KPI e stato autofix calcolati dai DATI del contratto
// (`.genome/contracts/BUG-MONITOR-CONTRACT.md`). PURA: nessun DOM, nessuna rete -> testabile in Node.
//
// Perche' qui e non nel client: i filtri DEVONO essere verificabili con un test (regola 71) e la
// pagina deve applicare ESATTAMENTE la stessa regola del test. Una sola implementazione.

// Periodi dichiarati dal contratto (1h/24h/7g/30g). `''` = nessun filtro temporale.
export const BUG_PERIOD_HOURS = { '1h': 1, '24h': 24, '7g': 24 * 7, '30g': 24 * 30 };

const str = (v) => (v == null ? '' : String(v));

// TIPO EVENTO (filtro "tipo evento" della tabella log utenti). Ordine di lettura DICHIARATO:
// `eventType` (campo dedicato del contratto, opzionale) -> `diagnostics.eventType` (dove lo mette un
// collettore che non vuole toccare il contratto) -> `kind`. Mai inventato.
export function bugEventType(ev) {
  const e = ev && typeof ev === 'object' ? ev : {};
  const diag = e.diagnostics && typeof e.diagnostics === 'object' ? e.diagnostics : {};
  return str(e.eventType) || str(diag.eventType) || str(e.kind);
}

// PSEUDONIMO: la pagina mostra al massimo 8 caratteri. Un valore con `@` o spazi NON e' uno pseudonimo
// (sarebbe un contatto): non si mostra affatto (regole 36/39/94).
export function bugPseudonym(user) {
  const raw = str(user).trim();
  if (!raw) return null;
  if (raw.includes('@') || /\s/.test(raw)) return null;
  return { short: raw.slice(0, 8), truncated: raw.length > 8, length: raw.length };
}

// Durata ed esito di un evento utente, dove il collettore li mette (evento o diagnostica). `n/d` se
// non ci sono: un tempo non misurato non si scrive "0 ms".
export function bugEventTiming(ev) {
  const e = ev && typeof ev === 'object' ? ev : {};
  const diag = e.diagnostics && typeof e.diagnostics === 'object' ? e.diagnostics : {};
  const rawDuration = e.durationMs != null ? e.durationMs : diag.durationMs;
  const durationMs = Number.isFinite(Number(rawDuration)) ? Number(rawDuration) : null;
  const outcome = str(e.outcome) || str(diag.outcome) || str(e.status) || null;
  return { durationMs, outcome };
}

// LOG UTENTI: gli eventi di tipo `log` (contratto §2), nell'ordine dello snapshot (ts DESC).
export function bugUserLogEvents(events) {
  const list = Array.isArray(events) ? events : [];
  return list.filter((ev) => ev && typeof ev === 'object' && str(ev.kind) === 'log');
}

// Campi su cui il client filtra una riga. Sono gli STESSI attributi `data-bug-*` emessi dal render:
// cosi' il test e il browser leggono la stessa cosa (mai due semantiche).
export function bugEventFilterFields(ev) {
  const e = ev && typeof ev === 'object' ? ev : {};
  const search = [e.title, e.message, e.route, e.product, e.platform, e.source, e.severity, e.fingerprint,
    bugEventType(e)]
    .map(str).filter(Boolean).join(' ').toLowerCase();
  return {
    product: str(e.product),
    platform: str(e.platform),
    severity: str(e.severity),
    source: str(e.source),
    status: str(e.status),
    eventType: bugEventType(e),
    ts: str(e.ts),
    search,
  };
}

// Una riga passa i filtri? `filters` = { product, platform, severity, source, status, period, q }.
// Un periodo chiesto su un evento SENZA data valida lo esclude (dichiarato: non si inventa un'ora).
export function matchesBugFields(fields, filters, nowMs) {
  const f = fields && typeof fields === 'object' ? fields : {};
  const q = filters && typeof filters === 'object' ? filters : {};
  if (q.product && f.product !== q.product) return false;
  if (q.platform && f.platform !== q.platform) return false;
  if (q.severity && f.severity !== q.severity) return false;
  if (q.source && f.source !== q.source) return false;
  if (q.status && f.status !== q.status) return false;
  if (q.eventType && f.eventType !== q.eventType) return false;
  const text = str(q.q).trim().toLowerCase();
  if (text && !str(f.search).includes(text)) return false;
  const hours = BUG_PERIOD_HOURS[q.period];
  if (hours) {
    const t = Date.parse(str(f.ts));
    if (!Number.isFinite(t)) return false;
    const now = Number(nowMs);
    if (!Number.isFinite(now)) return true;      // senza "adesso" il filtro tempo non esclude nulla
    if (t < now - hours * 3600 * 1000) return false;
  }
  return true;
}

export function filterBugEvents(events, filters, nowMs) {
  const list = Array.isArray(events) ? events : [];
  return list.filter((ev) => matchesBugFields(bugEventFilterFields(ev), filters, nowMs));
}

const numOrNull = (v) => (v == null || v === '' || !Number.isFinite(Number(v)) ? null : Number(v));

// Ultimo evento dello snapshot (ISO) o null: e' il KPI "ultimo evento", mai un'ora inventata.
export function bugLastEventAt(events) {
  const list = Array.isArray(events) ? events : [];
  let best = null;
  for (const ev of list) {
    const t = Date.parse(str(ev && ev.ts));
    if (!Number.isFinite(t)) continue;
    if (!best || t > best.t) best = { t, iso: str(ev.ts) };
  }
  return best ? best.iso : null;
}

// Stato dell'autofixing AGGREGATO dai prodotti (`byProduct[].autofix`). `blocked` vince su `running`
// (un blocco e' cio' che chiede una mano); senza dati la risposta e' `unknown`, mai `idle` per finta.
export function bugAutofixState(byProduct) {
  const obj = byProduct && typeof byProduct === 'object' ? byProduct : {};
  const states = Object.values(obj).map((p) => (p && typeof p === 'object' ? str(p.autofix) : '')).filter(Boolean);
  const counts = { idle: 0, running: 0, blocked: 0, unknown: 0 };
  for (const s of states) counts[counts[s] != null ? s : 'unknown'] += 1;
  if (!states.length) return { status: 'unknown', counts, total: 0 };
  const status = counts.blocked > 0 ? 'blocked' : (counts.running > 0 ? 'running' : (counts.idle === states.length ? 'idle' : 'unknown'));
  return { status, counts, total: states.length };
}

// KPI della tab: NUMERI dal payload, `null` quando la fonte non li dichiara (mai 0 inventato).
export function bugKpis(snapshot) {
  const d = snapshot && typeof snapshot === 'object' ? snapshot : {};
  const totals = d.totals && typeof d.totals === 'object' ? d.totals : {};
  const events = Array.isArray(d.events) ? d.events : [];
  return {
    events: numOrNull(totals.events != null ? totals.events : events.length),
    errors: numOrNull(totals.errors),
    fatal: numOrNull(totals.fatal),
    open: numOrNull(totals.open),
    lastEventAt: bugLastEventAt(events),
    autofix: bugAutofixState(d.byProduct),
  };
}

// Un evento ha abbastanza per il dettaglio? Serve a dichiarare "niente stack" invece di un riquadro
// vuoto (l'operatore deve sapere che il dato manca, non credere a un errore senza traccia).
export function bugHasDetail(ev) {
  const e = ev && typeof ev === 'object' ? ev : {};
  return !!(str(e.stack).trim() || str(e.message).trim()
    || (Array.isArray(e.breadcrumbs) && e.breadcrumbs.length)
    || (e.diagnostics && typeof e.diagnostics === 'object' && Object.keys(e.diagnostics).length));
}
