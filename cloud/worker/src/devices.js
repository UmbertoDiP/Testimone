// Testimone — gestione dispositivi per account (max 3 attivi; quarto+ in sola lettura).
// Nessuna PII: solo device_id tecnico, piattaforma, versione, timestamp e stato revoca.

export const MAX_ACTIVE_DEVICES = 3;
const DEVICE_ID_RE = /^[A-Za-z0-9_-]{4,64}$/;
const PLATFORM_RE = /^[a-z0-9._-]{2,24}$/i;

function fail(status, code, reason, extra = {}) {
  return { ok: false, status, code, reason, ...extra };
}

export function isValidDeviceId(id) {
  return typeof id === 'string' && DEVICE_ID_RE.test(id.trim());
}

/**
 * Registra o aggiorna un dispositivo per l'account.
 * - Se gia' presente e revocato -> readOnly: true, revoked: true.
 * - Se gia' presente e attivo -> aggiorna last_seen_at; se era read_only ma ora c'e' posto (< 3 attivi), promuove ad attivo.
 * - Se nuovo -> attivo se activeCount < MAX_ACTIVE_DEVICES, altrimenti read_only = 1 (sola lettura).
 */
export async function touchDevice(env, accountId, deviceId, meta = {}) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return fail(503, 'db_missing', 'binding D1 assente');
  }
  const id = String(deviceId || '').trim();
  if (!isValidDeviceId(id)) {
    return fail(400, 'invalid_device_id', 'deviceId non valido (4-64 caratteri A-Z a-z 0-9 _ -)');
  }
  const platformRaw = String((meta && meta.platform) || 'android').trim().toLowerCase();
  const platform = PLATFORM_RE.test(platformRaw) ? platformRaw : 'android';
  const appVersion = meta && meta.appVersion ? String(meta.appVersion).trim().slice(0, 40) : null;

  let existing = null;
  try {
    existing = await env.DB.prepare(
      'SELECT id, account_id, platform, app_version, read_only, created_at, last_seen_at, revoked_at '
      + 'FROM sync_devices WHERE id = ?1 AND account_id = ?2',
    ).bind(id, accountId).first();
  } catch (e) {
    return fail(502, 'devices_unavailable', 'lettura sync_devices fallita: ' + String((e && e.message) || e));
  }

  if (!existing) {
    let crossAccount = null;
    try {
      crossAccount = await env.DB.prepare(
        'SELECT account_id FROM sync_devices WHERE id = ?1 AND account_id <> ?2',
      ).bind(id, accountId).first();
    } catch (e) {
      return fail(502, 'devices_unavailable', 'verifica isolamento sync_devices fallita: ' + String((e && e.message) || e));
    }
    if (crossAccount) {
      return fail(409, 'device_conflict', 'deviceId gia associato a un altro account');
    }
  }

  if (existing && existing.revoked_at) {
    return {
      ok: true,
      device: {
        id: existing.id,
        platform: existing.platform,
        appVersion: existing.app_version || null,
        readOnly: true,
        revoked: true,
        revokedAt: existing.revoked_at,
        lastSeenAt: existing.last_seen_at,
      },
    };
  }

  let activeCount = 0;
  try {
    const cnt = await env.DB.prepare(
      'SELECT COUNT(*) AS n FROM sync_devices WHERE account_id = ?1 AND revoked_at IS NULL AND read_only = 0',
    ).bind(accountId).first();
    activeCount = Number((cnt && cnt.n) || 0);
  } catch (e) {
    return fail(502, 'devices_unavailable', 'conteggio sync_devices fallito: ' + String((e && e.message) || e));
  }

  if (existing) {
    const wasReadOnly = Number(existing.read_only) === 1;
    const nextReadOnly = wasReadOnly ? (activeCount < MAX_ACTIVE_DEVICES ? 0 : 1) : 0;
    try {
      await env.DB.prepare(
        "UPDATE sync_devices SET platform = ?1, app_version = COALESCE(?2, app_version), "
        + "read_only = ?3, last_seen_at = datetime('now') WHERE id = ?4 AND account_id = ?5",
      ).bind(platform, appVersion, nextReadOnly, id, accountId).run();
    } catch (e) {
      return fail(502, 'devices_unavailable', 'aggiornamento sync_devices fallito: ' + String((e && e.message) || e));
    }
    return {
      ok: true,
      device: {
        id,
        platform,
        appVersion: appVersion || existing.app_version || null,
        readOnly: nextReadOnly === 1,
        revoked: false,
        revokedAt: null,
        lastSeenAt: new Date().toISOString(),
      },
    };
  }

  const readOnly = activeCount >= MAX_ACTIVE_DEVICES ? 1 : 0;
  try {
    await env.DB.prepare(
      "INSERT INTO sync_devices (id, account_id, platform, app_version, read_only, created_at, last_seen_at) "
      + "VALUES (?1, ?2, ?3, ?4, ?5, datetime('now'), datetime('now'))",
    ).bind(id, accountId, platform, appVersion, readOnly).run();
  } catch (e) {
    return fail(502, 'devices_unavailable', 'inserimento sync_devices fallito: ' + String((e && e.message) || e));
  }

  return {
    ok: true,
    device: {
      id,
      platform,
      appVersion,
      readOnly: readOnly === 1,
      revoked: false,
      revokedAt: null,
      lastSeenAt: new Date().toISOString(),
    },
  };
}

/**
 * GET /api/my/devices — lista dispositivi dell'account corrente.
 */
export async function listMyDevices(env, accountId, currentDeviceId = null) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return fail(503, 'db_missing', 'binding D1 assente');
  }
  let res;
  try {
    res = await env.DB.prepare(
      'SELECT id, platform, app_version, read_only, created_at, last_seen_at, revoked_at '
      + 'FROM sync_devices WHERE account_id = ?1 ORDER BY revoked_at IS NOT NULL ASC, last_seen_at DESC LIMIT 50',
    ).bind(accountId).all();
  } catch (e) {
    return fail(502, 'devices_unavailable', 'lettura sync_devices fallita: ' + String((e && e.message) || e));
  }
  const rows = Array.isArray(res && res.results) ? res.results : [];
  const activeCount = rows.filter((r) => !r.revoked_at && Number(r.read_only) === 0).length;
  return {
    ok: true,
    status: 200,
    body: {
      ok: true,
      limit: MAX_ACTIVE_DEVICES,
      activeCount,
      devices: rows.map((r) => ({
        id: r.id,
        platform: r.platform || 'android',
        appVersion: r.app_version || null,
        readOnly: Boolean(r.revoked_at) || Number(r.read_only) === 1,
        revoked: Boolean(r.revoked_at),
        current: Boolean(currentDeviceId && r.id === currentDeviceId),
        createdAt: r.created_at || null,
        lastSeenAt: r.last_seen_at || null,
        revokedAt: r.revoked_at || null,
      })),
    },
  };
}

/**
 * POST /api/my/devices/:id/revoke — revoca un dispositivo dell'account.
 */
export async function revokeMyDevice(env, accountId, deviceId) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return fail(503, 'db_missing', 'binding D1 assente');
  }
  const id = String(deviceId || '').trim();
  if (!isValidDeviceId(id)) {
    return fail(400, 'invalid_device_id', 'deviceId non valido');
  }
  let existing = null;
  try {
    existing = await env.DB.prepare(
      'SELECT id, account_id, revoked_at FROM sync_devices WHERE id = ?1 AND account_id = ?2',
    ).bind(id, accountId).first();
  } catch (e) {
    return fail(502, 'devices_unavailable', 'lettura sync_devices fallita: ' + String((e && e.message) || e));
  }
  if (!existing) {
    return fail(404, 'device_not_found', 'dispositivo non trovato per questo account');
  }
  if (existing.revoked_at) {
    return { ok: true, status: 200, body: { ok: true, id, revoked: true, alreadyRevoked: true, revokedAt: existing.revoked_at } };
  }
  try {
    await env.DB.prepare(
      "UPDATE sync_devices SET revoked_at = datetime('now'), read_only = 1 WHERE id = ?1 AND account_id = ?2",
    ).bind(id, accountId).run();
  } catch (e) {
    return fail(502, 'devices_unavailable', 'revoca sync_devices fallita: ' + String((e && e.message) || e));
  }
  return { ok: true, status: 200, body: { ok: true, id, revoked: true, alreadyRevoked: false } };
}

