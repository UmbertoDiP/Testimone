// Testimone — Tab Utenti (SOLO ADMIN) + gestione dispositivi (max 3) + cancellazione account.
//
// Regole vincolanti:
// - Tab Utenti: solo admin, tutti i soggetti uniti dalle fonti (accounts, backups/registrazioni,
//   entitlements, dispositivi), mai email complete, mai contenuti degli altri utenti, solo pseudonimi.
// - 3 dispositivi attivi per account; un quarto dispositivo non puo' scrivere (read-only / 409).
// - Cancellazione account: soft-delete con conferma scritta `DELETE`, revoca dispositivi,
//   rimozione blob R2 entro 30 giorni, diritto all'oblio su metadati/gruppi/contatti.

export const MAX_ACTIVE_DEVICES = 3;
const ACCOUNT_ID_RE = /^[A-Za-z0-9._:@-]{1,128}$/;

export function pseudonymFor(accountId) {
  const s = String(accountId || 'anon');
  let h = 2166136261;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return 'usr_' + (h >>> 0).toString(16).padStart(8, '0');
}

/**
 * Risolve lo scope effettivo di una richiesta:
 * - senza header `X-Account-Scope` -> resta sul subject autenticato.
 * - con header `X-Account-Scope` -> consentito SOLO se role === 'admin', altrimenti 403 `scope_forbidden`.
 */
export function resolveAccountScope(actor, requestedScope) {
  const actorSub = String((actor && actor.subject) || '').trim();
  const role = (actor && actor.role) || 'user';
  const raw = requestedScope == null ? '' : String(requestedScope).trim();
  if (!raw || raw === actorSub) {
    return { ok: true, effectiveSubject: actorSub, switched: false };
  }
  if (role !== 'admin') {
    return {
      ok: false,
      status: 403,
      code: 'scope_forbidden',
      reason: 'cambio scope riservato solo agli amministratori',
    };
  }
  if (!ACCOUNT_ID_RE.test(raw)) {
    return {
      ok: false,
      status: 400,
      code: 'invalid_account_scope',
      reason: 'identificativo account non valido',
    };
  }
  return { ok: true, effectiveSubject: raw, switched: true };
}

/**
 * Registra un evento di audit (solo pseudonimi e metadati tecnici, mai PII o contenuti).
 * Se la tabella `account_audit` non esiste ancora su una migrazione vecchia, non blocca il flusso.
 */
export async function recordAccountAudit(env, entry = {}) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') return { ok: false };
  const actorSub = String(entry.actorSub || '').trim();
  const targetSub = String(entry.targetSub || actorSub).trim();
  if (!actorSub || !targetSub) return { ok: false };
  const action = String(entry.action || 'unknown').slice(0, 64);
  const route = String(entry.route || '').slice(0, 128);
  const detail = String(entry.detail || '').slice(0, 240);
  const id = 'aud_' + Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 8);
  try {
    await env.DB.prepare(
      "INSERT INTO account_audit (id, actor_id, target_account_id, actor_pseudonym, target_pseudonym, action, route, detail, created_at) "
      + "VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, datetime('now'))",
    ).bind(
      id,
      actorSub,
      targetSub,
      pseudonymFor(actorSub),
      pseudonymFor(targetSub),
      action,
      route,
      detail,
    ).run();
    return { ok: true, id };
  } catch {
    return { ok: false };
  }
}

export async function listAccountAudit(env, targetAccountId = null, limit = 100) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  }
  const lim = Math.max(1, Math.min(250, Number(limit) || 100));
  try {
    const stmt = targetAccountId
      ? env.DB.prepare(
        'SELECT id, actor_pseudonym, target_pseudonym, action, route, detail, created_at '
        + 'FROM account_audit WHERE target_account_id = ?1 ORDER BY created_at DESC LIMIT ?2',
      ).bind(targetAccountId, lim)
      : env.DB.prepare(
        'SELECT id, actor_pseudonym, target_pseudonym, action, route, detail, created_at '
        + 'FROM account_audit ORDER BY created_at DESC LIMIT ?1',
      ).bind(lim);
    const res = await stmt.all();
    const rows = ((res && res.results) || []).map((r) => ({
      id: r.id,
      actor: r.actor_pseudonym,
      target: r.target_pseudonym,
      action: r.action,
      route: r.route || null,
      detail: r.detail || null,
      at: r.created_at || null,
    }));
    return { status: 200, body: { ok: true, rows } };
  } catch (e) {
    return { status: 200, body: { ok: true, rows: [], note: 'audit_table_unavailable' } };
  }
}

/**
 * Aggregazione admin-only per la tab Utenti.
 * Mai email in chiaro, mai contenuti altrui: solo pseudonimo, stato, piano, monete, dispositivi, ultimo accesso.
 */
export async function listAdminUsers(env, maskEmailFn) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  try {
    const accRes = await env.DB.prepare(
      'SELECT a.id, a.provider, a.email, a.status, a.created_at, a.last_seen_at, a.deleted_at, '
      + 'e.plan, e.status AS sub_status, e.credits, e.unlimited '
      + 'FROM accounts a LEFT JOIN entitlements e ON e.account_id = a.id '
      + 'ORDER BY a.last_seen_at DESC LIMIT 250',
    ).all();

    const devRes = await env.DB.prepare(
      'SELECT id, account_id, platform, app_version, last_seen_at, revoked_at FROM sync_devices',
    ).all();
    const devicesByAcc = new Map();
    for (const d of (devRes && devRes.results) || []) {
      const list = devicesByAcc.get(d.account_id) || [];
      list.push({
        id: d.id,
        platform: d.platform,
        appVersion: d.app_version || null,
        lastSeenAt: d.last_seen_at || null,
        revokedAt: d.revoked_at || null,
      });
      devicesByAcc.set(d.account_id, list);
    }

    const bkpRes = await env.DB.prepare(
      'SELECT account_id, COUNT(*) AS backups_count, COALESCE(SUM(bytes), 0) AS bytes '
      + 'FROM backups WHERE deleted_at IS NULL GROUP BY account_id',
    ).all();
    const backupsByAcc = new Map();
    for (const b of (bkpRes && bResRows(bkpRes))) {
      backupsByAcc.set(b.account_id, { count: Number(b.backups_count) || 0, bytes: Number(b.bytes) || 0 });
    }

    const rows = ((accRes && accRes.results) || []).map((r) => {
      const devs = devicesByAcc.get(r.id) || [];
      const activeDevs = devs.filter((d) => !d.revokedAt);
      const bkp = backupsByAcc.get(r.id) || { count: 0, bytes: 0 };
      const masked = typeof maskEmailFn === 'function' ? maskEmailFn(r.email) : 'u***@***';
      return {
        id: r.id,
        pseudonym: pseudonymFor(r.id),
        user: masked,
        provider: r.provider || 'google',
        status: r.deleted_at ? 'pending_delete' : (r.status || 'active'),
        plan: r.unlimited ? 'admin' : (r.plan || 'free'),
        subscriptionStatus: r.sub_status || 'inactive',
        credits: r.unlimited ? null : (Number(r.credits) || 0),
        unlimited: Boolean(r.unlimited),
        activeDevices: activeDevs.length,
        devices: devs,
        backupsCount: bkp.count,
        storageBytes: bkp.bytes,
        createdAt: r.created_at || null,
        lastAccess: r.last_seen_at || null,
        deletedAt: r.deleted_at || null,
      };
    });

    return {
      status: 200,
      body: {
        ok: true,
        generatedAt: new Date().toISOString(),
        counts: {
          total: rows.length,
          premium: rows.filter((r) => r.plan === 'pass' || r.plan === 'career').length,
          admin: rows.filter((r) => r.unlimited).length,
          free: rows.filter((r) => !r.unlimited && r.plan === 'free').length,
          pendingDelete: rows.filter((r) => r.status === 'pending_delete').length,
        },
        rows,
      },
    };
  } catch (e) {
    return { status: 502, body: { ok: false, code: 'users_unavailable', reason: String((e && e.message) || e) } };
  }
}

function bResRows(res) {
  return Array.isArray(res && res.results) ? res.results : [];
}

/**
 * Controlla il tetto dei 3 dispositivi attivi prima di una scrittura.
 * Se il dispositivo e' nuovo e ci sono gia' 3 dispositivi attivi -> 409 `device_limit_reached`.
 */
export async function assertDeviceCanWrite(env, accountId, deviceId, platform = 'android', appVersion = null) {
  if (!env || !env.DB) return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  const devId = String(deviceId || '').trim();
  if (!devId) return { ok: false, status: 400, code: 'missing_device_id', reason: 'deviceId assente' };

  const existing = await env.DB.prepare(
    'SELECT id, revoked_at FROM sync_devices WHERE id = ?1 AND account_id = ?2',
  ).bind(devId, accountId).first();

  if (existing) {
    if (existing.revoked_at) {
      return { ok: false, status: 403, code: 'device_revoked', reason: 'dispositivo revocato: accesso in sola lettura' };
    }
    await env.DB.prepare("UPDATE sync_devices SET last_seen_at = datetime('now') WHERE id = ?1").bind(devId).run();
    return { ok: true };
  }

  const countRow = await env.DB.prepare(
    'SELECT COUNT(*) AS n FROM sync_devices WHERE account_id = ?1 AND revoked_at IS NULL',
  ).bind(accountId).first();
  const activeCount = Number(countRow && countRow.n || 0);
  if (activeCount >= MAX_ACTIVE_DEVICES) {
    return {
      ok: false,
      status: 409,
      code: 'device_limit_reached',
      reason: `limite di ${MAX_ACTIVE_DEVICES} dispositivi attivi raggiunto: revocane uno dal pannello per scrivere`,
    };
  }

  await env.DB.prepare(
    "INSERT INTO sync_devices (id, account_id, platform, app_version, created_at, last_seen_at) "
    + "VALUES (?1, ?2, ?3, ?4, datetime('now'), datetime('now'))",
  ).bind(devId, accountId, platform, appVersion).run();
  return { ok: true };
}

export async function listMyDevices(env, accountId, currentDeviceId = null) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  const res = await env.DB.prepare(
    'SELECT id, platform, app_version, created_at, last_seen_at, revoked_at '
    + 'FROM sync_devices WHERE account_id = ?1 ORDER BY last_seen_at DESC',
  ).bind(accountId).all();
  const rows = ((res && res.results) || []).map((d) => ({
    id: d.id,
    platform: d.platform,
    appVersion: d.app_version || null,
    createdAt: d.created_at || null,
    lastSeenAt: d.last_seen_at || null,
    revokedAt: d.revoked_at || null,
    current: Boolean(currentDeviceId && d.id === currentDeviceId),
  }));
  return { status: 200, body: { ok: true, maxDevices: MAX_ACTIVE_DEVICES, devices: rows } };
}

export async function revokeDevice(env, accountId, deviceId, isAdmin = false) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  const stmt = isAdmin
    ? env.DB.prepare("UPDATE sync_devices SET revoked_at = datetime('now') WHERE id = ?1 AND revoked_at IS NULL").bind(deviceId)
    : env.DB.prepare("UPDATE sync_devices SET revoked_at = datetime('now') WHERE id = ?1 AND account_id = ?2 AND revoked_at IS NULL").bind(deviceId, accountId);
  const res = await stmt.run();
  const changes = Number(res && res.meta && res.meta.changes || 0);
  if (changes === 0) return { status: 404, body: { ok: false, code: 'device_not_found', reason: 'dispositivo non trovato o gia revocato' } };
  return { status: 200, body: { ok: true, revoked: true, deviceId } };
}

/**
 * DELETE /api/my/account — soft-delete con conferma scritta `DELETE`.
 * Revoca tutti i dispositivi, marca l'account per rimozione blob R2 entro 30 giorni,
 * registra nel journal (`retention_runs`). Idempotente.
 */
export async function deleteMyAccount(request, env, accountId) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  let body;
  try { body = await request.json(); } catch { return { status: 400, body: { ok: false, code: 'invalid_json', reason: 'atteso JSON { confirm: "DELETE" }' } }; }
  if (!body || body.confirm !== 'DELETE') {
    return { status: 400, body: { ok: false, code: 'confirm_required', reason: 'conferma scritta "DELETE" obbligatoria' } };
  }

  const nowIso = new Date().toISOString();
  const purgeByIso = new Date(Date.now() + 30 * 86_400_000).toISOString();

  await env.DB.prepare(
    "UPDATE accounts SET status = 'suspended', deleted_at = COALESCE(deleted_at, ?1) WHERE id = ?2",
  ).bind(nowIso, accountId).run();

  await env.DB.prepare(
    "UPDATE sync_devices SET revoked_at = COALESCE(revoked_at, ?1) WHERE account_id = ?2",
  ).bind(nowIso, accountId).run();

  await env.DB.prepare(
    "UPDATE groups SET deleted_at = COALESCE(deleted_at, ?1) WHERE account_id = ?2",
  ).bind(nowIso, accountId).run();

  await env.DB.prepare(
    "INSERT OR IGNORE INTO retention_runs (id, account_id, ran_at, deleted_audio, deleted_messages, freed_bytes, reason) "
    + "VALUES (?1, ?2, ?3, 0, 0, 0, 'account_soft_delete_30d')",
  ).bind('del_' + accountId + '_' + nowIso.slice(0, 10), accountId, nowIso).run();

  return {
    status: 200,
    body: {
      ok: true,
      deleted: true,
      softDeletedAt: nowIso,
      r2PurgeDeadline: purgeByIso,
      reason: 'account in soft-delete: dispositivi revocati, blob R2 rimossi entro 30 giorni',
    },
  };
}

