// Testimone — sync bidirezionale SOLO METADATI (gruppi, fascicoli, assegnazioni, tombstone).
// I contenuti (audio, messaggi, trascrizioni) sono IMMUTABILI e rifiutati qui: nessun plaintext in D1.
// Conflitti: LWW su (version, deviceId lessicografico) + tombstone irreversibile (le eliminazioni non risorgono).

import { touchDevice, isValidDeviceId } from './devices.js';

// Mappa dichiarativa delle entita' ammesse al sync metadati.
export const SYNC_ENTITIES = Object.freeze({
  group: { mutable: true },
  group_member: { mutable: true },
  folder: { mutable: true },
  assignment: { mutable: true },
  recording_meta: { mutable: true },
  message_meta: { mutable: true },
});

export const SYNC_OPS = Object.freeze(new Set(['upsert', 'delete']));
const MAX_BATCH_OPS = 200;
const DEFAULT_PULL_LIMIT = 100;
const MAX_PULL_LIMIT = 500;
const ID_RE = /^[A-Za-z0-9_.:-]{1,128}$/;
const SHA_RE = /^[0-9a-f]{64}$/;

function fail(status, code, reason, extra = {}) {
  return { ok: false, status, code, reason, ...extra };
}

/**
 * Regola LWW pura (esportata per i test):
 * - Se lo stato corrente e' un tombstone (`op === 'delete'`), nessuna operazione lo fa risorgere.
 * - Se l'operazione in arrivo e' `delete` e la sua versione >= versione corrente, vince il tombstone.
 * - Altrimenti vince `version` piu' alta; a parita' di versione vince `deviceId` lessicograficamente maggiore.
 */
export function resolveLww(existing, incoming) {
  if (!existing) return { accept: true, reason: null };
  if (existing.op === 'delete') {
    if (incoming.op === 'delete') return { accept: false, reason: 'already_deleted' };
    return { accept: false, reason: 'tombstone_wins' };
  }
  const exVer = Number(existing.version) || 0;
  const inVer = Number(incoming.version) || 0;
  if (incoming.op === 'delete') {
    if (inVer >= exVer) return { accept: true, reason: null };
    return { accept: false, reason: 'stale_version' };
  }
  if (inVer > exVer) return { accept: true, reason: null };
  if (inVer < exVer) return { accept: false, reason: 'stale_version' };
  const exDev = String(existing.device_id || existing.deviceId || '');
  const inDev = String(incoming.device_id || incoming.deviceId || '');
  if (inDev > exDev) return { accept: true, reason: null };
  return { accept: false, reason: 'device_tie_lost' };
}

function validateOp(raw) {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return { ok: false, reason: 'op non valida' };
  }
  const id = String(raw.id || '').trim();
  if (!ID_RE.test(id)) return { ok: false, reason: 'op.id non valido' };
  const entity = String(raw.entity || '').trim();
  if (!SYNC_ENTITIES[entity]) {
    return { ok: false, reason: 'entity non ammessa (solo metadati, contenuti immutabili): ' + entity };
  }
  const entityId = String(raw.entityId || raw.entity_id || '').trim();
  if (!ID_RE.test(entityId)) return { ok: false, reason: 'entityId non valido' };
  const op = String(raw.op || '').trim();
  if (!SYNC_OPS.has(op)) return { ok: false, reason: 'op deve essere upsert o delete' };
  const version = Number(raw.version);
  if (!Number.isInteger(version) || version < 1 || version > 1_000_000_000) {
    return { ok: false, reason: 'version deve essere un intero >= 1' };
  }
  const shaRaw = raw.payloadSha256 != null ? String(raw.payloadSha256).trim().toLowerCase() : '';
  if (shaRaw && !SHA_RE.test(shaRaw)) {
    return { ok: false, reason: 'payloadSha256 deve essere hex SHA-256 (64 caratteri)' };
  }
  const backupId = raw.backupId != null ? String(raw.backupId).trim() : null;
  if (backupId && !ID_RE.test(backupId)) {
    return { ok: false, reason: 'backupId non valido' };
  }
  return {
    ok: true,
    op: {
      id,
      entity,
      entityId,
      op,
      version,
      payloadSha256: shaRaw || null,
      backupId: backupId || null,
    },
  };
}

/**
 * POST /api/sync/push — { deviceId, platform?, appVersion?, ops: [...] }
 * Idempotente per op.id; LWW + tombstone per (entity, entityId); assegna server_seq monotono.
 */
export async function handleSyncPush(request, env, accountId) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return fail(503, 'db_missing', 'binding D1 assente');
  }
  let body = null;
  try {
    body = await request.json();
  } catch {
    return fail(400, 'invalid_json', 'atteso JSON { deviceId, ops }');
  }
  if (!body || typeof body !== 'object' || Array.isArray(body)) {
    return fail(400, 'invalid_payload', 'corpo non valido');
  }
  const deviceId = String(body.deviceId || '').trim();
  if (!isValidDeviceId(deviceId)) {
    return fail(400, 'invalid_device_id', 'deviceId non valido');
  }
  if (!Array.isArray(body.ops)) {
    return fail(400, 'invalid_ops', 'ops deve essere un array');
  }
  if (body.ops.length > MAX_BATCH_OPS) {
    return fail(400, 'batch_too_large', 'massimo ' + MAX_BATCH_OPS + ' operazioni per push');
  }

  const dev = await touchDevice(env, accountId, deviceId, {
    platform: body.platform,
    appVersion: body.appVersion,
  });
  if (!dev.ok) return dev;
  if (dev.device.revoked) {
    return fail(403, 'device_revoked', 'dispositivo revocato: sola lettura');
  }
  if (dev.device.readOnly) {
    return fail(403, 'device_read_only', 'limite di 3 dispositivi attivi raggiunto: dispositivo in sola lettura');
  }

  let seqRow = null;
  try {
    seqRow = await env.DB.prepare(
      'SELECT COALESCE(MAX(server_seq), 0) AS max_seq FROM sync_ops WHERE account_id = ?1',
    ).bind(accountId).first();
  } catch (e) {
    return fail(502, 'sync_unavailable', 'lettura server_seq fallita: ' + String((e && e.message) || e));
  }
  let serverSeq = Number((seqRow && seqRow.max_seq) || 0);

  const applied = [];
  const conflicts = [];

  for (const raw of body.ops) {
    const v = validateOp(raw);
    if (!v.ok) {
      return fail(400, 'invalid_op', v.reason);
    }
    const item = v.op;

    // Idempotenza: se op.id esiste gia' per questo account, non si duplica.
    let dup = null;
    try {
      dup = await env.DB.prepare(
        'SELECT id, server_seq FROM sync_ops WHERE account_id = ?1 AND id = ?2',
      ).bind(accountId, item.id).first();
    } catch (e) {
      return fail(502, 'sync_unavailable', 'controllo idempotenza fallito: ' + String((e && e.message) || e));
    }
    if (dup) {
      applied.push({ id: item.id, serverSeq: Number(dup.server_seq), duplicate: true });
      continue;
    }

    // Ultimo stato vincente per (account_id, entity, entity_id).
    let latest = null;
    try {
      latest = await env.DB.prepare(
        'SELECT id, device_id, op, version, server_seq FROM sync_ops '
        + 'WHERE account_id = ?1 AND entity = ?2 AND entity_id = ?3 '
        + 'ORDER BY server_seq DESC LIMIT 1',
      ).bind(accountId, item.entity, item.entityId).first();
    } catch (e) {
      return fail(502, 'sync_unavailable', 'lettura stato entita fallita: ' + String((e && e.message) || e));
    }

    const decision = resolveLww(latest, { ...item, device_id: deviceId });
    if (!decision.accept) {
      conflicts.push({
        id: item.id,
        entity: item.entity,
        entityId: item.entityId,
        reason: decision.reason,
        winner: latest ? {
          id: latest.id,
          deviceId: latest.device_id,
          op: latest.op,
          version: Number(latest.version),
          serverSeq: Number(latest.server_seq),
        } : null,
      });
      continue;
    }

    serverSeq += 1;
    try {
      await env.DB.prepare(
        'INSERT INTO sync_ops (id, account_id, device_id, entity, entity_id, op, version, payload_sha256, backup_id, server_seq) '
        + 'VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)',
      ).bind(
        item.id,
        accountId,
        deviceId,
        item.entity,
        item.entityId,
        item.op,
        item.version,
        item.payloadSha256,
        item.backupId,
        serverSeq,
      ).run();
    } catch (e) {
      return fail(502, 'sync_unavailable', 'scrittura sync_ops fallita: ' + String((e && e.message) || e));
    }
    applied.push({ id: item.id, serverSeq, duplicate: false });
  }

  return {
    ok: true,
    status: 200,
    body: {
      ok: true,
      serverSeq,
      applied,
      conflicts,
    },
  };
}

/**
 * GET /api/sync/pull?since=<seq>&device=<id>&limit=<n>
 * Restituisce le operazioni dell'account con server_seq > since, inclusi i tombstone.
 */
export async function handleSyncPull(url, env, accountId) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return fail(503, 'db_missing', 'binding D1 assente');
  }
  const sinceRaw = url.searchParams.get('since');
  const since = sinceRaw == null || sinceRaw === '' ? 0 : Number(sinceRaw);
  if (!Number.isInteger(since) || since < 0) {
    return fail(400, 'invalid_since', 'since deve essere un intero >= 0');
  }
  const limitRaw = url.searchParams.get('limit');
  const limit = limitRaw == null || limitRaw === ''
    ? DEFAULT_PULL_LIMIT
    : Math.min(MAX_PULL_LIMIT, Math.max(1, Number(limitRaw) || DEFAULT_PULL_LIMIT));

  const deviceId = (url.searchParams.get('device') || '').trim();
  if (deviceId) {
    if (!isValidDeviceId(deviceId)) {
      return fail(400, 'invalid_device_id', 'deviceId non valido');
    }
    const dev = await touchDevice(env, accountId, deviceId);
    if (!dev.ok) return dev;
  }

  let res;
  try {
    res = await env.DB.prepare(
      'SELECT id, device_id, entity, entity_id, op, version, payload_sha256, backup_id, server_seq, created_at '
      + 'FROM sync_ops WHERE account_id = ?1 AND server_seq > ?2 '
      + 'ORDER BY server_seq ASC LIMIT ?3',
    ).bind(accountId, since, limit + 1).all();
  } catch (e) {
    return fail(502, 'sync_unavailable', 'lettura sync_ops fallita: ' + String((e && e.message) || e));
  }

  const all = Array.isArray(res && res.results) ? res.results : [];
  const hasMore = all.length > limit;
  const page = hasMore ? all.slice(0, limit) : all;
  const lastSeq = page.length ? Number(page[page.length - 1].server_seq) : since;

  return {
    ok: true,
    status: 200,
    body: {
      ok: true,
      serverSeq: lastSeq,
      hasMore,
      ops: page.map((r) => ({
        id: r.id,
        deviceId: r.device_id,
        entity: r.entity,
        entityId: r.entity_id,
        op: r.op,
        version: Number(r.version),
        payloadSha256: r.payload_sha256 || null,
        backupId: r.backup_id || null,
        serverSeq: Number(r.server_seq),
        createdAt: r.created_at || null,
      })),
    },
  };
}

