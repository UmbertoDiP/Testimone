// Testimone — sync metadati gruppi + aggregati giornalieri per gruppo (`track_group_daily`).
// ZERO PII: accettiamo solo id/nome/kind/confirmed/tombstone e contatori aggregati.
// Nessun numero di telefono, nessun nome contatto, nessun testo di messaggio.

const DAY_RE = /^\d{4}-\d{2}-\d{2}$/;
const ALLOWED_KINDS = new Set(['work', 'family', 'friends', 'custom']);
const MAX_NAME_LEN = 48;

function cleanName(raw) {
  return String(raw == null ? '' : raw).trim().replace(/\s+/g, ' ').slice(0, MAX_NAME_LEN);
}

function isValidDay(day) {
  if (typeof day !== 'string' || !DAY_RE.test(day)) return false;
  return Number.isFinite(Date.parse(day + 'T00:00:00.000Z'));
}

function nonNegInt(v) {
  const n = Number(v);
  return Number.isInteger(n) && n >= 0 ? n : null;
}

/**
 * Rifiuta esplicitamente campi PII se un client difettoso provasse a inviarli.
 */
export function hasForbiddenPiiFields(obj) {
  if (!obj || typeof obj !== 'object') return false;
  const forbidden = ['phone', 'phoneNumber', 'email', 'body', 'text', 'message', 'contacts', 'sender'];
  for (const k of forbidden) {
    if (Object.prototype.hasOwnProperty.call(obj, k)) return true;
  }
  return false;
}

export async function listMyGroups(env, accountId) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  try {
    const res = await env.DB.prepare(
      'SELECT id, name, kind, confidence, confirmed, created_at, updated_at, deleted_at '
      + 'FROM groups WHERE account_id = ?1 AND deleted_at IS NULL ORDER BY confirmed DESC, updated_at DESC',
    ).bind(accountId).all();
    return {
      status: 200,
      body: {
        ok: true,
        groups: (res && res.results) || [],
      },
    };
  } catch (e) {
    return { status: 502, body: { ok: false, code: 'groups_unavailable', reason: String((e && e.message) || e) } };
  }
}

export async function upsertMyGroups(request, env, auth) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  let body;
  try { body = await request.json(); } catch { return { status: 400, body: { ok: false, code: 'invalid_json', reason: 'JSON non valido' } }; }
  if (hasForbiddenPiiFields(body)) {
    return { status: 400, body: { ok: false, code: 'pii_forbidden', reason: 'campi PII non ammessi nel sync gruppi' } };
  }
  const items = Array.isArray(body && body.groups) ? body.groups : null;
  if (!items) return { status: 400, body: { ok: false, code: 'missing_groups', reason: 'atteso array groups' } };

  const nowIso = new Date().toISOString();
  let applied = 0;
  for (const g of items) {
    if (!g || typeof g !== 'object' || hasForbiddenPiiFields(g)) {
      return { status: 400, body: { ok: false, code: 'pii_forbidden', reason: 'campo PII vietato in un gruppo' } };
    }
    const id = String(g.id || '').trim();
    if (!/^[A-Za-z0-9_-]{3,64}$/.test(id)) continue;
    const name = cleanName(g.name);
    if (!name) continue;
    const kind = ALLOWED_KINDS.has(g.kind) ? g.kind : 'custom';
    const confidence = Number.isFinite(Number(g.confidence)) ? Math.max(0, Math.min(1, Number(g.confidence))) : 0;
    // Admin auto-approva sempre; utenti normali rispettano `confirmed`.
    const confirmed = auth.isAdmin ? 1 : (g.confirmed ? 1 : 0);
    const deletedAt = g.deletedAt ? String(g.deletedAt) : null;

    await env.DB.prepare(
      'INSERT INTO groups (id, account_id, name, kind, confidence, confirmed, created_at, updated_at, deleted_at) '
      + 'VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?7, ?8) '
      + 'ON CONFLICT(id) DO UPDATE SET '
      + 'name = excluded.name, kind = excluded.kind, confidence = excluded.confidence, '
      + 'confirmed = MAX(groups.confirmed, excluded.confirmed), updated_at = excluded.updated_at, deleted_at = excluded.deleted_at '
      + 'WHERE groups.account_id = excluded.account_id',
    ).bind(id, auth.ownerKey, name, kind, confidence, confirmed, nowIso, deletedAt).run();
    applied++;
  }

  return { status: 200, body: { ok: true, applied } };
}

export async function renameMyGroup(request, env, auth, groupId) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  let body;
  try { body = await request.json(); } catch { return { status: 400, body: { ok: false, code: 'invalid_json', reason: 'JSON non valido' } }; }
  const name = cleanName(body && body.name);
  if (!name) return { status: 400, body: { ok: false, code: 'invalid_name', reason: 'nome gruppo vuoto' } };
  const nowIso = new Date().toISOString();
  const res = await env.DB.prepare(
    'UPDATE groups SET name = ?1, updated_at = ?2 WHERE id = ?3 AND account_id = ?4 AND deleted_at IS NULL',
  ).bind(name, nowIso, groupId, auth.ownerKey).run();
  const changes = Number(res && res.meta && res.meta.changes || 0);
  if (changes === 0) return { status: 404, body: { ok: false, code: 'group_not_found', reason: 'gruppo inesistente' } };
  return { status: 200, body: { ok: true, id: groupId, name } };
}

export async function postTrackGroupDaily(request, env, auth) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  let body;
  try { body = await request.json(); } catch { return { status: 400, body: { ok: false, code: 'invalid_json', reason: 'JSON non valido' } }; }
  if (hasForbiddenPiiFields(body)) {
    return { status: 400, body: { ok: false, code: 'pii_forbidden', reason: 'PII vietate in track_group_daily' } };
  }
  const rows = Array.isArray(body && body.rows) ? body.rows : [];
  const nowIso = new Date().toISOString();
  let upserted = 0;

  for (const r of rows) {
    if (!r || typeof r !== 'object' || hasForbiddenPiiFields(r)) {
      return { status: 400, body: { ok: false, code: 'pii_forbidden', reason: 'PII vietate in riga track_group_daily' } };
    }
    const groupId = String(r.groupId || '').trim();
    const day = String(r.day || '').trim();
    const calls = nonNegInt(r.calls ?? 0);
    const callsSeconds = nonNegInt(r.callsSeconds ?? 0);
    const messages = nonNegInt(r.messages ?? 0);
    const media = nonNegInt(r.media ?? 0);
    const lastEventMs = nonNegInt(r.lastEventMs ?? 0);
    if (!groupId || !isValidDay(day) || calls === null || callsSeconds === null || messages === null || media === null || lastEventMs === null) {
      return { status: 400, body: { ok: false, code: 'invalid_row', reason: 'riga aggregata non valida' } };
    }
    await env.DB.prepare(
      'INSERT INTO track_group_daily (owner_key, group_id, day, calls, calls_seconds, messages, media, last_event_ms, updated_at) '
      + 'VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9) '
      + 'ON CONFLICT(owner_key, group_id, day) DO UPDATE SET '
      + 'calls = MAX(track_group_daily.calls, excluded.calls), '
      + 'calls_seconds = MAX(track_group_daily.calls_seconds, excluded.calls_seconds), '
      + 'messages = MAX(track_group_daily.messages, excluded.messages), '
      + 'media = MAX(track_group_daily.media, excluded.media), '
      + 'last_event_ms = MAX(track_group_daily.last_event_ms, excluded.last_event_ms), '
      + 'updated_at = excluded.updated_at',
    ).bind(auth.ownerKey, groupId, day, calls, callsSeconds, messages, media, lastEventMs, nowIso).run();
    upserted++;
  }
  return { status: 200, body: { ok: true, upserted } };
}

export async function queryGroupDaily(env, auth, from, to) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  try {
    const stmt = auth.isAdmin
      ? env.DB.prepare(
        'SELECT group_id, day, SUM(calls) AS calls, SUM(calls_seconds) AS calls_seconds, '
        + 'SUM(messages) AS messages, SUM(media) AS media, MAX(last_event_ms) AS last_event_ms '
        + 'FROM track_group_daily WHERE (?1 IS NULL OR day >= ?1) AND (?2 IS NULL OR day <= ?2) '
        + 'GROUP BY group_id, day ORDER BY day DESC',
      ).bind(from || null, to || null)
      : env.DB.prepare(
        'SELECT group_id, day, calls, calls_seconds, messages, media, last_event_ms '
        + 'FROM track_group_daily WHERE owner_key = ?1 AND (?2 IS NULL OR day >= ?2) AND (?3 IS NULL OR day <= ?3) '
        + 'ORDER BY day DESC',
      ).bind(auth.ownerKey, from || null, to || null);
    const res = await stmt.all();
    return { status: 200, body: { ok: true, rows: (res && res.results) || [] } };
  } catch (e) {
    return { status: 502, body: { ok: false, code: 'group_daily_unavailable', reason: String((e && e.message) || e) } };
  }
}

