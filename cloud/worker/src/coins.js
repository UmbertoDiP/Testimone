// Testimone — gestione monete: 50 monete di benvenuto una sola volta (non scadenti),
// consumo idempotente, 402 Out of credits, admin illimitato.

import { WELCOME_COINS, ensureEntitlementRow } from './entitlements.js';

function makeLedgerId(prefix, accountId, idempotencyKey) {
  return `${prefix}:${accountId}:${idempotencyKey}`.slice(0, 128);
}

/**
 * Accredita le 50 monete di benvenuto una sola volta per account (idempotente su wallet_ledger).
 */
export async function grantWelcomeCoinsOnce(env, accountId, { isAdmin = false, nowMs = Date.now() } = {}) {
  const ensured = await ensureEntitlementRow(env, accountId, { isAdmin, nowMs });
  if (!ensured.ok) return ensured;

  const idemKey = 'welcome_grant_v1';
  const existing = await env.DB.prepare(
    'SELECT id FROM wallet_ledger WHERE account_id = ? AND idempotency_key = ?',
  ).bind(accountId, idemKey).first();

  if (existing) {
    const row = await env.DB.prepare('SELECT * FROM entitlements WHERE account_id = ?').bind(accountId).first();
    return { ok: true, granted: false, balance: Number(row?.credits || 0), row };
  }

  const nowIso = new Date(nowMs).toISOString();
  await env.DB.prepare(
    'INSERT OR IGNORE INTO wallet_ledger (id, account_id, kind, amount, reason, idempotency_key, created_at) '
    + 'VALUES (?, ?, ?, ?, ?, ?, ?)',
  ).bind(
    makeLedgerId('grant', accountId, idemKey),
    accountId,
    'grant',
    WELCOME_COINS,
    'welcome_bonus_non_expiring',
    idemKey,
    nowIso,
  ).run();

  await env.DB.prepare(
    'UPDATE entitlements SET credits = credits + ?, updated_at = ? WHERE account_id = ?',
  ).bind(WELCOME_COINS, nowIso, accountId).run();

  const row = await env.DB.prepare('SELECT * FROM entitlements WHERE account_id = ?').bind(accountId).first();
  return { ok: true, granted: true, balance: Number(row?.credits || 0), row };
}

/**
 * Accredita monete acquistate (idempotente su idempotencyKey, es. stripe event.id).
 */
export async function creditCoins(env, accountId, amount, reason, idempotencyKey, { nowMs = Date.now() } = {}) {
  const qty = Math.floor(Number(amount || 0));
  if (!Number.isFinite(qty) || qty <= 0) {
    return { ok: false, status: 400, code: 'invalid_amount', reason: 'importo monete non valido' };
  }
  const ensured = await ensureEntitlementRow(env, accountId, { nowMs });
  if (!ensured.ok) return ensured;

  const existing = await env.DB.prepare(
    'SELECT id FROM wallet_ledger WHERE account_id = ? AND idempotency_key = ?',
  ).bind(accountId, idempotencyKey).first();
  if (existing) {
    const row = await env.DB.prepare('SELECT * FROM entitlements WHERE account_id = ?').bind(accountId).first();
    return { ok: true, duplicate: true, balance: Number(row?.credits || 0) };
  }

  const nowIso = new Date(nowMs).toISOString();
  await env.DB.prepare(
    'INSERT INTO wallet_ledger (id, account_id, kind, amount, reason, idempotency_key, created_at) '
    + 'VALUES (?, ?, ?, ?, ?, ?, ?)',
  ).bind(
    makeLedgerId('purchase', accountId, idempotencyKey),
    accountId,
    'purchase',
    qty,
    String(reason || 'stripe_purchase').slice(0, 80),
    idempotencyKey,
    nowIso,
  ).run();

  await env.DB.prepare(
    'UPDATE entitlements SET credits = credits + ?, updated_at = ? WHERE account_id = ?',
  ).bind(qty, nowIso, accountId).run();

  const row = await env.DB.prepare('SELECT * FROM entitlements WHERE account_id = ?').bind(accountId).first();
  return { ok: true, duplicate: false, balance: Number(row?.credits || 0) };
}

/**
 * Consumo monete idempotente.
 * - Admin o unlimited: nessun addebito, ok immediato.
 * - Doppio invio con stessa idempotencyKey: nessuna seconda riga, saldo invariato.
 * - Saldo insufficiente: 402 OUT_OF_CREDITS con `needsUpgrade: true`, `required`, `balance`.
 */
export async function consumeCoins(env, accountId, { amount, reason, idempotencyKey, isAdmin = false, nowMs = Date.now() }) {
  const qty = Math.floor(Number(amount || 0));
  if (!Number.isFinite(qty) || qty <= 0) {
    return { ok: false, status: 400, code: 'invalid_amount', reason: 'amount deve essere un intero positivo' };
  }
  const idem = String(idempotencyKey || '').trim();
  if (!idem || idem.length > 120) {
    return { ok: false, status: 400, code: 'missing_idempotency_key', reason: 'idempotencyKey obbligatoria' };
  }

  const granted = await grantWelcomeCoinsOnce(env, accountId, { isAdmin, nowMs });
  if (!granted.ok) return granted;

  const row = granted.row;
  const unlimited = Boolean(isAdmin || row?.unlimited === 1);
  if (unlimited) {
    return { ok: true, status: 200, body: { ok: true, balance: Number(row?.credits || 0), unlimited: true, charged: 0 } };
  }

  const existing = await env.DB.prepare(
    'SELECT id, amount FROM wallet_ledger WHERE account_id = ? AND idempotency_key = ?',
  ).bind(accountId, idem).first();
  if (existing) {
    return {
      ok: true,
      status: 200,
      body: { ok: true, balance: Number(row?.credits || 0), unlimited: false, duplicate: true, charged: 0 },
    };
  }

  const balance = Number(row?.credits || 0);
  if (balance < qty) {
    return {
      ok: false,
      status: 402,
      code: 'OUT_OF_CREDITS',
      reason: `Servono ${qty} monete, disponibili ${balance}`,
      extra: { needsUpgrade: true, required: qty, balance, missing: qty - balance },
    };
  }

  const nowIso = new Date(nowMs).toISOString();
  await env.DB.prepare(
    'INSERT INTO wallet_ledger (id, account_id, kind, amount, reason, idempotency_key, created_at) '
    + 'VALUES (?, ?, ?, ?, ?, ?, ?)',
  ).bind(
    makeLedgerId('debit', accountId, idem),
    accountId,
    'debit',
    -qty,
    String(reason || 'consume').slice(0, 80),
    idem,
    nowIso,
  ).run();

  await env.DB.prepare(
    'UPDATE entitlements SET credits = credits - ?, updated_at = ? WHERE account_id = ?',
  ).bind(qty, nowIso, accountId).run();

  const updated = await env.DB.prepare('SELECT credits FROM entitlements WHERE account_id = ?').bind(accountId).first();
  return {
    ok: true,
    status: 200,
    body: { ok: true, balance: Number(updated?.credits || 0), unlimited: false, duplicate: false, charged: qty },
  };
}

