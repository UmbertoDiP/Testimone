// COMANDI DEL CPANEL DI SBLOCCO (H2): la coda che il telefono scrive e il poller del PC legge.
// UNA implementazione, due punti d'ingresso (Worker standalone + Pages Function), come per /api/state.
//
// Contratto FISSO con il PC (se cambia da un lato solo, la coda non arriva): la chiave
// `genoma/gate-hub/commands` nello STESSO namespace KV dello snapshot (`genoma-dashboard-state`). Il
// lato PC e' `healer-toolkit/genoma-publish-snapshot/gate-hub-channel.cjs` (SPEC.kv.commandsKey): un
// test della dashboard fallisce se i due valori divergono.
//
// Default-deny: due sole azioni ammesse (`click`, `opengate`), id obbligatorio (senza id non c'e'
// idempotenza), coordinate in scala, tetto alla coda. Nessun segreto ne' dato personale: il comando e'
// solo "tocca quel punto" / "apri quella cam". Mai un invio, mai un testo libero.

export const GATE_PATH = '/api/gate';
export const COMMANDS_KEY = 'genoma/gate-hub/commands';   // FISSO (lato PC: gate-hub-channel.cjs)
export const MAX_PENDING = 20;                             // tetto della coda (oltre: 413, mai silenzioso)
export const MAX_COORD = 20000;                            // coordinate plausibili
export const MAX_ID_LEN = 120;
export const KINDS = ['click', 'opengate'];

function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
  });
}

// Validazione PURA di cio' che arriva dal telefono. Ritorna la forma canonica o il motivo.
export function validateGateCommand(raw, opts = {}) {
  if (!raw || typeof raw !== 'object') return { ok: false, error: 'corpo non valido', code: 'bad_body' };
  const action = String(raw.action == null ? '' : raw.action).trim();
  if (KINDS.indexOf(action) === -1) {
    return { ok: false, error: 'azione non ammessa: ' + (action || '(vuota)') + ' (ammesse: ' + KINDS.join(', ') + ')', code: 'bad_action' };
  }
  const gate = String(raw.id == null ? raw.gate == null ? '' : raw.gate : raw.id).trim();
  if (!gate) return { ok: false, error: 'gate mancante', code: 'bad_gate' };
  if (gate.length > MAX_ID_LEN) return { ok: false, error: 'gate troppo lungo (max ' + MAX_ID_LEN + ')', code: 'bad_gate' };
  if (!/^[A-Za-z0-9._:-]+$/.test(gate)) return { ok: false, error: 'gate con caratteri non ammessi', code: 'bad_gate' };
  const maxCoord = Number(opts.maxCoord || MAX_COORD);
  const cmd = { id: gate, action, gate };
  if (action === 'click') {
    // Una coordinata VUOTA non e' uno zero: `Number('')` sarebbe 0 e il click finirebbe nell'angolo.
    if (raw.x == null || raw.y == null || String(raw.x).trim() === '' || String(raw.y).trim() === '') {
      return { ok: false, error: 'coordinate mancanti', code: 'bad_coords' };
    }
    const x = Number(raw.x);
    const y = Number(raw.y);
    if (!Number.isFinite(x) || !Number.isFinite(y)) return { ok: false, error: 'coordinate mancanti o non numeriche', code: 'bad_coords' };
    if (Math.abs(x) > maxCoord || Math.abs(y) > maxCoord) return { ok: false, error: 'coordinate fuori scala (max ' + maxCoord + ')', code: 'bad_coords' };
    cmd.x = Math.round(x);
    cmd.y = Math.round(y);
  }
  // Id del COMANDO in coda: quello del gate + un progressivo, cosi' due click sullo stesso gate sono
  // due azioni distinte (e ripetere lo stesso POST non crea doppioni: l'id e' stabile).
  const seq = Number.isFinite(Number(opts.seq)) ? Number(opts.seq) : Date.now();
  cmd.commandId = 'g:' + gate + ':' + action + ':' + seq + (opts.genId ? ':' + String(opts.genId).slice(0, 40) : '');
  return { ok: true, cmd };
}

// Aggiunge un comando alla coda: cap dichiarato, dedupe per `commandId` (idempotente).
export function appendCommand(list, cmd, opts = {}) {
  const max = Number(opts.maxPending || MAX_PENDING);
  const cur = Array.isArray(list) ? list.filter((c) => c && c.commandId) : [];
  const existing = cur.findIndex((c) => c.commandId === cmd.commandId);
  const next = existing >= 0
    ? cur.map((c, i) => (i === existing ? cmd : c))
    : cur.concat([cmd]);
  if (next.length > max) return { ok: false, error: 'coda piena (max ' + max + '): attendi che il PC la smaltisca', code: 'queue_full', pending: cur.length };
  return { ok: true, list: next, pending: next.length, replaced: existing >= 0 };
}

// Conteggio dei comandi in coda (per il GET): accetta array, oggetto `{commands}` o testo JSON.
export function pendingCount(raw) {
  if (raw == null) return 0;
  let v = raw;
  if (typeof v === 'string') { try { v = JSON.parse(v); } catch { return null; } }
  const arr = Array.isArray(v) ? v : (v && Array.isArray(v.commands) ? v.commands : null);
  if (!arr) return null;
  return arr.filter((c) => c && (c.commandId || c.id)).length;
}

async function readQueue(kv) {
  const raw = await kv.get(COMMANDS_KEY);
  if (raw == null || raw === '') return [];
  try {
    const v = JSON.parse(raw);
    const arr = Array.isArray(v) ? v : (v && Array.isArray(v.commands) ? v.commands : null);
    return Array.isArray(arr) ? arr : [];
  } catch { return []; } // coda illeggibile: si riparte da vuoto (il PC ha gia' applicato cio' che poteva)
}

// Gestore UNICO: usato dal Worker standalone e dalla Pages Function.
export async function handleGateCommand(request, env, opts = {}) {
  const now = typeof opts.now === 'number' ? opts.now : Date.now();
  let pathname = '/';
  try { pathname = new URL(request.url).pathname; } catch { /* URL non valido: si prosegue */ }
  if (pathname !== GATE_PATH) return json({ error: 'not found', reason: 'percorso non previsto: ' + pathname }, 404);

  const kv = env && env.GENOMA_STATE;
  const configured = !!(kv && typeof kv.get === 'function' && typeof kv.put === 'function');

  if (request.method === 'GET' || request.method === 'HEAD') {
    if (!configured) return json({ configured: false, pending: null, maxPending: MAX_PENDING, kinds: KINDS, commandsKey: COMMANDS_KEY, reason: 'binding KV "GENOMA_STATE" assente' }, 503);
    try {
      const raw = await kv.get(COMMANDS_KEY);
      return json({ configured: true, pending: pendingCount(raw), maxPending: MAX_PENDING, kinds: KINDS, commandsKey: COMMANDS_KEY, at: new Date(now).toISOString() });
    } catch (e) {
      return json({ configured: true, pending: null, reason: 'lettura coda fallita: ' + String((e && e.message) || e) }, 502);
    }
  }

  if (request.method !== 'POST') {
    return json({ error: 'method not allowed', reason: 'solo GET e POST' }, 405);
  }

  let body = null;
  try { body = await request.json(); } catch { body = null; }
  if (!body) return json({ error: 'corpo non valido', reason: 'atteso JSON con { action, id, x?, y? }' }, 400);
  const v = validateGateCommand(body, { seq: now, genId: opts.genId });
  if (!v.ok) return json({ error: 'comando rifiutato', reason: v.error, code: v.code }, 400);
  if (!configured) {
    return json({ error: 'canale non disponibile', reason: 'binding KV "GENOMA_STATE" assente: il comando non puo essere recapitato al PC', code: 'not_configured' }, 503);
  }
  try {
    const list = await readQueue(kv);
    const app = appendCommand(list, v.cmd, { maxPending: MAX_PENDING });
    if (!app.ok) return json({ error: 'comando non accodato', reason: app.error, code: app.code, pending: app.pending }, 413);
    await kv.put(COMMANDS_KEY, JSON.stringify(app.list));
    return json({ ok: true, queued: v.cmd, pending: app.pending, at: new Date(now).toISOString() }, 200);
  } catch (e) {
    return json({ error: 'accodamento fallito', reason: String((e && e.message) || e) }, 502);
  }
}
