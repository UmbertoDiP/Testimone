// Testimone — Retention & Quota Cloud (decisioni owner 2026-12-03).
//
// Regole vincolanti:
// - Prova 7 giorni a quota piena; dopo la prova senza acquisto -> sola lettura per 30 giorni;
//   poi cleaner oldest-first: prima audio piu' vecchio, poi media.
// - Trascrizioni e metadati RESTANO SEMPRE (mai toccati dal cleaner cloud).
// - Avviso all'80% della quota e preavviso prima di ogni cancellazione (mai cancellazioni silenziose).
// - Premium: 50 GB.
// - Account soft-deleted: rimozione definitiva dei blob cifrati su R2 entro 30 giorni.
// - Cron idempotente con journal in `retention_runs`.

export const RETENTION_POLICY = {
  trialDays: 7,
  readOnlyGraceDays: 30,
  quotaWarnPct: 0.80,
  freeQuotaBytes: 5 * 1024 * 1024 * 1024,      // 5 GiB
  premiumQuotaBytes: 50 * 1024 * 1024 * 1024,  // 50 GiB
  accountDeleteGraceDays: 30,
  preNoticeHours: 48,
  cronScheduleUtc: '03:00 UTC',
  localThresholdFreePct: 0.20,
  localCadenceHours: 6,
};

/**
 * Calcola la prossima esecuzione UTC giornaliera (03:00 UTC) a partire da `nowMs`.
 * Funzione pura e deterministica.
 */
export function computeNextRetentionRunIso(nowMs = Date.now()) {
  const base = Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now();
  const d = new Date(base);
  const next = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate(), 3, 0, 0, 0));
  if (next.getTime() <= base) {
    next.setUTCDate(next.getUTCDate() + 1);
  }
  return next.toISOString();
}

/**
 * Classifica un backup in base al prefisso/tipo:
 * - `k-*`, `m-*`, `meta-*`, `transcript-*` -> metadati/chiavi/trascrizioni: PROTETTI SEMPRE.
 * - `a-*` o `audio` -> audio (priorita' 1 di cancellazione, oldest-first).
 * - `med-*` o `media` -> media (priorita' 2 di cancellazione, oldest-first).
 */
export function classifyBackupKind(row) {
  const id = String((row && row.id) || '').toLowerCase();
  const kind = String((row && row.kind) || '').toLowerCase();
  if (kind === 'metadata' || kind === 'transcript' || kind === 'key' || kind === 'manifest') return 'metadata';
  if (id.startsWith('k-') || id.startsWith('m-') || id.startsWith('meta-') || id.startsWith('tr-')) return 'metadata';
  if (kind === 'audio' || id.startsWith('a-') || id.startsWith('aud-')) return 'audio';
  if (kind === 'media' || id.startsWith('med-')) return 'media';
  // Default prudente: se non chiaramente audio/media, non si cancella silenziosamente.
  return 'metadata';
}

/**
 * Calcola lo stato di quota/retention per un account. Funzione pura e deterministica.
 */
export function evaluateAccountRetention(account, backups, nowMs = Date.now()) {
  const isPremium = Boolean(account && (account.plan === 'pass' || account.plan === 'career' || account.unlimited));
  const quotaBytes = isPremium ? RETENTION_POLICY.premiumQuotaBytes : RETENTION_POLICY.freeQuotaBytes;

  const activeBackups = (Array.isArray(backups) ? backups : []).filter((b) => !b.deleted_at);
  const usedBytes = activeBackups.reduce((sum, b) => sum + (Number(b.bytes) || 0), 0);
  const usedPct = quotaBytes > 0 ? usedBytes / quotaBytes : 0;

  const createdMs = account && account.created_at ? Date.parse(account.created_at) : nowMs;
  const ageDays = Number.isFinite(createdMs) ? Math.max(0, (nowMs - createdMs) / 86_400_000) : 0;

  let phase = 'active';
  if (!isPremium) {
    if (ageDays <= RETENTION_POLICY.trialDays) phase = 'trial';
    else if (ageDays <= RETENTION_POLICY.trialDays + RETENTION_POLICY.readOnlyGraceDays) phase = 'read_only';
    else phase = 'cleanup_eligible';
  }

  const quotaWarning = usedPct >= RETENTION_POLICY.quotaWarnPct;
  const needsCleanup = (phase === 'cleanup_eligible' || usedPct >= 1.0);

  // Selezione oldest-first: prima audio, poi media. Metadati e trascrizioni MAI toccati.
  const audioList = activeBackups
    .filter((b) => classifyBackupKind(b) === 'audio')
    .sort((a, b) => Date.parse(a.created_at || 0) - Date.parse(b.created_at || 0));
  const mediaList = activeBackups
    .filter((b) => classifyBackupKind(b) === 'media')
    .sort((a, b) => Date.parse(a.created_at || 0) - Date.parse(b.created_at || 0));

  const candidates = [...audioList, ...mediaList];
  const noticeSentAtMs = account && account.cleanup_notice_at ? Date.parse(account.cleanup_notice_at) : null;
  const preNoticeSatisfied = noticeSentAtMs != null && Number.isFinite(noticeSentAtMs)
    && (nowMs - noticeSentAtMs) >= RETENTION_POLICY.preNoticeHours * 3_600_000;

  const toDelete = [];
  if (needsCleanup && preNoticeSatisfied) {
    let remaining = usedBytes;
    const targetBytes = Math.floor(quotaBytes * RETENTION_POLICY.quotaWarnPct);
    for (const item of candidates) {
      if (phase !== 'cleanup_eligible' && remaining <= targetBytes) break;
      toDelete.push(item);
      remaining -= Number(item.bytes) || 0;
    }
  }

  return {
    phase,
    isPremium,
    quotaBytes,
    usedBytes,
    usedPct: Math.round(usedPct * 1000) / 1000,
    quotaWarning,
    needsPreNotice: needsCleanup && !preNoticeSatisfied && candidates.length > 0,
    preNoticeSatisfied,
    toDelete,
  };
}

/**
 * Cron giornaliero idempotente:
 * 1) Rimuove blob R2 degli account in soft-delete da >= 30 giorni;
 * 2) Applica retention oldest-first (audio -> media, mai metadati/trascrizioni) solo se il preavviso e' gia' scaduto;
 * 3) Registra ogni esecuzione in `retention_runs`.
 */
export async function runRetention(env, nowMs = Date.now()) {
  if (!env || !env.DB) return { ok: false, reason: 'binding D1 assente' };
  const nowIso = new Date(nowMs).toISOString();
  let deletedAudio = 0;
  let deletedMedia = 0;
  let freedBytes = 0;
  let purgedAccounts = 0;
  let noticesQueued = 0;

  // 1) Purge blob R2 per account soft-deleted oltre 30 giorni (diritto all'oblio).
  const deletedAccountsRes = await env.DB.prepare(
    'SELECT id, deleted_at FROM accounts WHERE deleted_at IS NOT NULL',
  ).all();
  for (const acc of (deletedAccountsRes && deletedAccountsRes.results) || []) {
    const delMs = Date.parse(acc.deleted_at);
    if (!Number.isFinite(delMs)) continue;
    if ((nowMs - delMs) < RETENTION_POLICY.accountDeleteGraceDays * 86_400_000) continue;

    const bRes = await env.DB.prepare(
      'SELECT id, r2_key, bytes FROM backups WHERE account_id = ?1 AND deleted_at IS NULL',
    ).bind(acc.id).all();
    for (const b of (bRes && bRes.results) || []) {
      if (env.BACKUPS && b.r2_key) {
        try { await env.BACKUPS.delete(b.r2_key); } catch { /* idempotente */ }
      }
      await env.DB.prepare('UPDATE backups SET deleted_at = ?1 WHERE id = ?2').bind(nowIso, b.id).run();
      freedBytes += Number(b.bytes) || 0;
    }
    // Diritto all'oblio su gruppi e assegnazioni
    await env.DB.prepare('DELETE FROM group_members WHERE account_id = ?1').bind(acc.id).run();
    await env.DB.prepare('DELETE FROM groups WHERE account_id = ?1').bind(acc.id).run();
    purgedAccounts++;
  }

  // 2) Retention per account attivi
  const activeRes = await env.DB.prepare(
    'SELECT a.id, a.created_at, e.plan, e.unlimited FROM accounts a '
    + 'LEFT JOIN entitlements e ON e.account_id = a.id WHERE a.deleted_at IS NULL',
  ).all();

  for (const acc of (activeRes && activeRes.results) || []) {
    const bRes = await env.DB.prepare(
      'SELECT id, created_at, bytes, r2_key, deleted_at FROM backups WHERE account_id = ?1 AND deleted_at IS NULL',
    ).bind(acc.id).all();
    const evalRes = evaluateAccountRetention(acc, (bRes && bRes.results) || [], nowMs);

    if (evalRes.needsPreNotice) {
      noticesQueued++;
      continue;
    }

    for (const item of evalRes.toDelete) {
      const kind = classifyBackupKind(item);
      if (kind === 'metadata') continue; // difesa in profondita': mai toccare metadati/trascrizioni
      if (env.BACKUPS && item.r2_key) {
        try { await env.BACKUPS.delete(item.r2_key); } catch { /* idempotente */ }
      }
      await env.DB.prepare('UPDATE backups SET deleted_at = ?1 WHERE id = ?2').bind(nowIso, item.id).run();
      if (kind === 'audio') deletedAudio++;
      else deletedMedia++;
      freedBytes += Number(item.bytes) || 0;
    }
  }

  const runId = 'ret_' + nowMs;
  await env.DB.prepare(
    'INSERT OR IGNORE INTO retention_runs (id, account_id, ran_at, deleted_audio, deleted_messages, freed_bytes, reason) '
    + 'VALUES (?1, NULL, ?2, ?3, ?4, ?5, ?6)',
  ).bind(runId, nowIso, deletedAudio, deletedMedia, freedBytes, `purged=${purgedAccounts},notices=${noticesQueued}`).run();

  return { ok: true, runId, deletedAudio, deletedMedia, freedBytes, purgedAccounts, noticesQueued };
}

function normalizeRunRow(r) {
  const deletedAudio = Number(r && r.deleted_audio) || 0;
  const deletedMedia = Number(r && r.deleted_messages) || 0;
  const freedBytes = Number(r && r.freed_bytes) || 0;
  return {
    id: (r && r.id) || null,
    scope: r && r.account_id ? 'account' : 'cloud',
    ranAt: (r && r.ran_at) || null,
    deletedAudio,
    deletedMedia,
    deletedTotal: deletedAudio + deletedMedia,
    freedBytes,
    reason: (r && r.reason) || 'non dichiarato',
  };
}

export async function queryRetentionHistory(env, accountId = null, nowMs = Date.now()) {
  if (!env || !env.DB) return { status: 503, body: { ok: false, code: 'db_missing', reason: 'binding D1 assente' } };
  try {
    const stmt = accountId
      ? env.DB.prepare('SELECT * FROM retention_runs WHERE account_id = ?1 OR account_id IS NULL ORDER BY ran_at DESC LIMIT 30').bind(accountId)
      : env.DB.prepare('SELECT * FROM retention_runs ORDER BY ran_at DESC LIMIT 50');
    const res = await stmt.all();
    const rawRuns = (res && res.results) || [];
    const runs = rawRuns.map(normalizeRunRow);
    const totalFreedBytes = runs.reduce((sum, r) => sum + r.freedBytes, 0);
    const totalDeletedAudio = runs.reduce((sum, r) => sum + r.deletedAudio, 0);
    const totalDeletedMedia = runs.reduce((sum, r) => sum + r.deletedMedia, 0);
    const lastRun = runs[0] || null;
    const nextRunAt = computeNextRetentionRunIso(nowMs);
    return {
      status: 200,
      body: {
        ok: true,
        runs,
        summary: {
          runsCount: runs.length,
          totalFreedBytes,
          totalDeletedAudio,
          totalDeletedMedia,
          lastRunAt: lastRun ? lastRun.ranAt : null,
          lastFreedBytes: lastRun ? lastRun.freedBytes : null,
          nextRunAt,
          cronScheduleUtc: RETENTION_POLICY.cronScheduleUtc,
          quotaWarnPct: RETENTION_POLICY.quotaWarnPct,
          trialDays: RETENTION_POLICY.trialDays,
          readOnlyGraceDays: RETENTION_POLICY.readOnlyGraceDays,
          localThresholdFreePct: RETENTION_POLICY.localThresholdFreePct,
          localCadenceHours: RETENTION_POLICY.localCadenceHours,
        },
      },
    };
  } catch (e) {
    return { status: 502, body: { ok: false, code: 'retention_unavailable', reason: String((e && e.message) || e) } };
  }
}

/**
 * Costruisce il payload visibile per il pannello (solo metadati, zero PII):
 * - stato quota e preavviso 80%;
 * - storico esecuzioni `retention_runs` + spazio liberato;
 * - prossima pulizia programmata (cloud cron + policy cleaner locale).
 * Onesta': se D1 non e' leggibile restituisce `ok: false` con `reason`, mai zeri inventati.
 */
export async function buildCleanerPanelData(env, opts = {}) {
  if (!env || !env.DB) return { ok: false, reason: 'binding D1 assente' };
  const nowMs = Number.isFinite(Number(opts.nowMs)) ? Number(opts.nowMs) : Date.now();
  const accountId = opts.accountId || null;
  const usedBytes = opts.usedBytes != null && Number.isFinite(Number(opts.usedBytes)) ? Number(opts.usedBytes) : null;
  const quotaBytes = opts.quotaBytes != null && Number.isFinite(Number(opts.quotaBytes)) && Number(opts.quotaBytes) > 0
    ? Number(opts.quotaBytes)
    : null;
  const usedPct = (usedBytes != null && quotaBytes != null && quotaBytes > 0)
    ? Math.round((usedBytes / quotaBytes) * 1000) / 1000
    : null;

  const hist = await queryRetentionHistory(env, accountId, nowMs);
  if (hist.status !== 200 || !hist.body || !hist.body.ok) {
    return { ok: false, reason: (hist.body && hist.body.reason) || 'storico retention non leggibile' };
  }

  let accountRetention = null;
  if (accountId) {
    try {
      const accRow = await env.DB.prepare(
        'SELECT a.id, a.created_at, e.plan, e.unlimited FROM accounts a '
        + 'LEFT JOIN entitlements e ON e.account_id = a.id WHERE a.id = ?1 AND a.deleted_at IS NULL',
      ).bind(accountId).first();
      const bRes = await env.DB.prepare(
        'SELECT id, created_at, bytes, deleted_at FROM backups WHERE account_id = ?1 AND deleted_at IS NULL',
      ).bind(accountId).all();
      if (accRow) {
        accountRetention = evaluateAccountRetention(accRow, (bRes && bRes.results) || [], nowMs);
      }
    } catch {
      accountRetention = null;
    }
  }

  const effectiveQuotaBytes = accountRetention ? accountRetention.quotaBytes : quotaBytes;
  const effectiveUsedBytes = accountRetention ? accountRetention.usedBytes : usedBytes;
  const effectiveUsedPct = accountRetention
    ? accountRetention.usedPct
    : usedPct;
  const warnThresholdPct = RETENTION_POLICY.quotaWarnPct;
  const quotaWarning = effectiveUsedPct != null ? effectiveUsedPct >= warnThresholdPct : null;

  const sum = hist.body.summary || {};
  const runs = hist.body.runs || [];

  return {
    ok: true,
    data: {
      usedBytes: effectiveUsedBytes,
      quotaBytes: effectiveQuotaBytes,
      usedPct: effectiveUsedPct,
      warnThresholdPct,
      quotaWarning,
      phase: accountRetention ? accountRetention.phase : (accountId ? 'non so' : 'global'),
      needsPreNotice: accountRetention ? accountRetention.needsPreNotice : false,
      runsCount: sum.runsCount,
      totalFreedBytes: sum.totalFreedBytes,
      totalDeletedAudio: sum.totalDeletedAudio,
      totalDeletedMedia: sum.totalDeletedMedia,
      lastRunAt: sum.lastRunAt,
      lastFreedBytes: sum.lastFreedBytes,
      nextCloudRunAt: sum.nextRunAt,
      cloudSchedule: RETENTION_POLICY.cronScheduleUtc,
      localThresholdFreePct: RETENTION_POLICY.localThresholdFreePct,
      localCadenceHours: RETENTION_POLICY.localCadenceHours,
      localLastRunAt: null,
      localFreedBytes: null,
      localNextRunAt: null,
      runs,
      generatedAt: new Date(nowMs).toISOString(),
    },
  };
}
