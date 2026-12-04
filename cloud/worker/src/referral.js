// Testimone — Referral & Share lato Worker (rotte owner-scoped, 30/20, payout solo EUR).
//
// Regole vincolanti:
// - Commissione: 30% per 12 mesi dal primo pagamento dell'invitato.
// - Sconto benvenuto: 20% sul primo pagamento dell'invitato.
// - Codice invito e promotion code Stripe sono LA STESSA STRINGA (`REF` + 8 char + check char).
// - Nessun doppio conteggio: NON incrementa MAI `credits` / `wallet_ledger` / `balance`.
// - Payout solo in EUR (`eur`).
// - Condivisione: prepara solo URL e payload senza PII, nessun invio automatico.

import { pseudonymFor } from './users.js';

export const REFERRAL_SPEC = Object.freeze({
  COMMISSION_PCT: 0.30,
  DURATION_MONTHS: 12,
  WELCOME_DISCOUNT_PCT: 0.20,
  MAX_ACTIVE_REFERRALS: 50,
  ATTRIBUTION_DAYS: 30,
  PAYOUT_DELAY_DAYS: 14,
  MIN_TRANSFER_CENTS: 50,
  CURRENCY: 'eur',
  COUPON: Object.freeze({
    REFERRAL_PREFIX: 'REF',
    ALPHABET: '23456789ABCDEFGHJKLMNPQRSTUVWXYZ',
    CODE_BODY_LENGTH: 8,
    MAX_CODE_LENGTH: 40,
    DISCOUNT_PCT: 0.20,
    DISCOUNT_DURATION: 'once',
    DISCOUNT_SCOPE: 'plans',
    DISCOUNT_MAX_PER_ACCOUNT: 1,
  }),
});

export const SHARE_SPEC = Object.freeze({
  URL_SCHEMES: Object.freeze(['http:', 'https:']),
  MAX_URL_LENGTH: 2048,
  MAX_TEXT_LENGTH: 1024,
  DEFAULT_CHANNEL_IDS: Object.freeze(['whatsapp', 'linkedin', 'facebook', 'x']),
  CHANNELS: Object.freeze([
    { id: 'whatsapp', title: 'WhatsApp', template: 'https://wa.me/?text={{titleUrl}}' },
    { id: 'telegram', title: 'Telegram', template: 'https://t.me/share/url?url={{url}}&text={{text}}' },
    { id: 'x', title: 'X', template: 'https://twitter.com/intent/tweet?url={{url}}&text={{text}}' },
    { id: 'linkedin', title: 'LinkedIn', template: 'https://www.linkedin.com/sharing/share-offsite/?url={{url}}' },
    { id: 'facebook', title: 'Facebook', template: 'https://www.facebook.com/sharer/sharer.php?u={{url}}' },
    { id: 'reddit', title: 'Reddit', template: 'https://www.reddit.com/submit?url={{url}}&title={{title}}' },
    { id: 'email', title: 'Email', template: 'mailto:?subject={{title}}&body={{titleUrl}}' },
  ]),
});

const MONTH_MS = 30 * 86_400_000;
const DAY_MS = 86_400_000;

function fnv1a32(str, seed = 2166136261) {
  let h = seed >>> 0;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619) >>> 0;
  }
  return h >>> 0;
}

/**
 * Calcola il check character deterministico sull'alfabeto canonico (senza 0/O, 1/I).
 */
export function computeCheckChar(rawWithoutCheck) {
  const alpha = REFERRAL_SPEC.COUPON.ALPHABET;
  let sum = 0;
  for (let i = 0; i < rawWithoutCheck.length; i++) {
    sum = (sum * 31 + rawWithoutCheck.charCodeAt(i)) % alpha.length;
  }
  return alpha[sum];
}

/**
 * Genera in modo deterministico il codice referral (identico al promotion code Stripe).
 * Formato: `REF` + 8 caratteri dell'alfabeto canonico + 1 check char.
 */
export function generateReferralCode(accountId) {
  const id = String(accountId || '').trim();
  if (!id) throw new Error('accountId obbligatorio per generare il codice referral');
  const alpha = REFERRAL_SPEC.COUPON.ALPHABET;
  const len = REFERRAL_SPEC.COUPON.CODE_BODY_LENGTH;
  let body = '';
  let state = fnv1a32('testimone:ref:v1:' + id);
  for (let i = 0; i < len; i++) {
    state = Math.imul(state ^ (i + 1), 1664525) + 1013904223 >>> 0;
    body += alpha[state % alpha.length];
  }
  const stem = REFERRAL_SPEC.COUPON.REFERRAL_PREFIX + body;
  return stem + computeCheckChar(stem);
}

/**
 * Normalizza e valida formalmente un codice referral/coupon.
 */
export function normalizeReferralCode(raw) {
  const code = String(raw == null ? '' : raw).trim().toUpperCase();
  if (!code || code.length > REFERRAL_SPEC.COUPON.MAX_CODE_LENGTH) return null;
  const prefix = REFERRAL_SPEC.COUPON.REFERRAL_PREFIX;
  const expectedLen = prefix.length + REFERRAL_SPEC.COUPON.CODE_BODY_LENGTH + 1;
  if (code.length !== expectedLen || !code.startsWith(prefix)) return null;
  const alpha = REFERRAL_SPEC.COUPON.ALPHABET;
  for (let i = prefix.length; i < code.length; i++) {
    if (!alpha.includes(code[i])) return null;
  }
  const stem = code.slice(0, -1);
  if (computeCheckChar(stem) !== code.slice(-1)) return null;
  return code;
}

/**
 * Costruisce il link di invito pubblico con `?ref=CODE` (stessa stringa del promotion code Stripe).
 */
export function buildReferralLink(origin, code) {
  const base = String(origin || 'https://testimone.pages.dev').replace(/\/+$/, '');
  const url = new URL(base + '/');
  url.searchParams.set('ref', code);
  return url.toString();
}

/**
 * Calcola la commissione in centesimi EUR (30%) entro la finestra di 12 mesi dal primo pagamento.
 */
export function calculateCommission({
  grossCents,
  currency = 'eur',
  firstPaidAtMs,
  paymentAtMs,
  spec = REFERRAL_SPEC,
}) {
  const curr = String(currency || '').trim().toLowerCase();
  if (curr !== spec.CURRENCY) {
    return { eligible: false, reason: 'currency_not_eur', commissionCents: 0, currency: curr || 'unknown' };
  }
  const gross = Math.floor(Number(grossCents || 0));
  if (!Number.isFinite(gross) || gross <= 0) {
    return { eligible: false, reason: 'non_positive_amount', commissionCents: 0, currency: spec.CURRENCY };
  }
  const startMs = Number(firstPaidAtMs);
  const atMs = Number(paymentAtMs);
  if (!Number.isFinite(startMs) || !Number.isFinite(atMs) || atMs < startMs) {
    return { eligible: false, reason: 'invalid_timestamps', commissionCents: 0, currency: spec.CURRENCY };
  }
  const maxDurationMs = spec.DURATION_MONTHS * MONTH_MS;
  if (atMs - startMs > maxDurationMs) {
    return { eligible: false, reason: 'window_expired_12m', commissionCents: 0, currency: spec.CURRENCY };
  }
  const commissionCents = Math.round(gross * spec.COMMISSION_PCT);
  if (commissionCents <= 0) {
    return { eligible: false, reason: 'zero_commission', commissionCents: 0, currency: spec.CURRENCY };
  }
  return {
    eligible: true,
    commissionCents,
    commissionPct: spec.COMMISSION_PCT,
    currency: spec.CURRENCY,
    expiresAtMs: startMs + maxDurationMs,
  };
}

/**
 * Calcola lo sconto benvenuto (20%) applicabile sul primo pagamento dell'invitato.
 */
export function calculateWelcomeDiscount(grossCents, spec = REFERRAL_SPEC) {
  const gross = Math.max(0, Math.floor(Number(grossCents || 0)));
  const discountCents = Math.round(gross * spec.WELCOME_DISCOUNT_PCT);
  return {
    discountPct: spec.WELCOME_DISCOUNT_PCT,
    discountCents,
    finalCents: Math.max(0, gross - discountCents),
    currency: spec.CURRENCY,
  };
}

/**
 * Risolve lo stato effettivo della riga commissione (`pending` -> `accrued` -> `paid`).
 */
export function resolveCommissionStatus(row, nowMs = Date.now()) {
  if (!row) return 'pending';
  if (row.paid_at || row.status === 'paid') return 'paid';
  const availMs = Date.parse(String(row.available_at || ''));
  if (Number.isFinite(availMs) && nowMs >= availMs) return 'accrued';
  return row.status === 'accrued' ? 'accrued' : 'pending';
}

function safePublicOrigin(env = {}) {
  const raw = String(env.PANEL_ORIGIN || 'https://testimone.pages.dev').trim().replace(/\/+$/, '');
  try {
    const u = new URL(raw);
    if (u.protocol === 'https:' || u.hostname === 'localhost' || u.hostname === '127.0.0.1') {
      return u.origin;
    }
  } catch { /* fallback */ }
  return 'https://testimone.pages.dev';
}

/**
 * Assicura che l'account abbia il proprio codice referral persistito su D1.
 */
export async function ensureReferralCode(env, accountId, { nowMs = Date.now() } = {}) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  }
  const id = String(accountId || '').trim();
  if (!id) return { ok: false, status: 401, code: 'missing_account', reason: 'account assente' };

  const existing = await env.DB.prepare(
    'SELECT account_id, code, created_at FROM referral_codes WHERE account_id = ?',
  ).bind(id).first();
  if (existing && existing.code) {
    return { ok: true, code: existing.code, createdAt: existing.created_at };
  }

  const code = generateReferralCode(id);
  const nowIso = new Date(nowMs).toISOString();
  await env.DB.prepare(
    'INSERT OR IGNORE INTO referral_codes (account_id, code, created_at) VALUES (?, ?, ?)',
  ).bind(id, code, nowIso).run();

  const row = await env.DB.prepare(
    'SELECT account_id, code, created_at FROM referral_codes WHERE account_id = ?',
  ).bind(id).first();
  return { ok: true, code: (row && row.code) || code, createdAt: (row && row.created_at) || nowIso };
}

/**
 * GET /api/referral/me — restituisce codice invito (= promotion code Stripe), link `?ref=CODE`,
 * termini canonici (30% / 12 mesi / 20% / EUR) e eventuale attribuzione in ingresso dell'utente.
 */
export async function getMyReferral(env, accountId, { nowMs = Date.now() } = {}) {
  const ensured = await ensureReferralCode(env, accountId, { nowMs });
  if (!ensured.ok) return ensured;

  const origin = safePublicOrigin(env);
  const link = buildReferralLink(origin, ensured.code);

  const countRow = await env.DB.prepare(
    'SELECT COUNT(*) AS n FROM referral_attributions WHERE inviter_account_id = ?',
  ).bind(accountId).first();
  const invitedCount = Number((countRow && countRow.n) || 0);

  const inbound = await env.DB.prepare(
    'SELECT code, claimed_at, first_paid_at, expires_at FROM referral_attributions WHERE invitee_account_id = ?',
  ).bind(accountId).first();

  return {
    ok: true,
    status: 200,
    body: {
      ok: true,
      ownerPseudonym: pseudonymFor(accountId),
      code: ensured.code,
      promotionCode: ensured.code,
      link,
      terms: {
        commissionPct: REFERRAL_SPEC.COMMISSION_PCT,
        durationMonths: REFERRAL_SPEC.DURATION_MONTHS,
        welcomeDiscountPct: REFERRAL_SPEC.WELCOME_DISCOUNT_PCT,
        payoutCurrency: REFERRAL_SPEC.CURRENCY,
        maxActiveReferrals: REFERRAL_SPEC.MAX_ACTIVE_REFERRALS,
      },
      invitedCount,
      claimedReferral: inbound
        ? {
            code: inbound.code,
            claimedAt: inbound.claimed_at,
            firstPaidAt: inbound.first_paid_at || null,
            expiresAt: inbound.expires_at || null,
            welcomeDiscountPct: REFERRAL_SPEC.WELCOME_DISCOUNT_PCT,
            welcomeDiscountAvailable: !inbound.first_paid_at,
          }
        : null,
    },
  };
}

/**
 * POST /api/referral/claim — associa un codice invito all'account corrente (mono-livello, no self-referral).
 */
export async function claimReferralCode(request, env, accountId, { nowMs = Date.now() } = {}) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  }
  let body = null;
  try {
    body = await request.json();
  } catch {
    return { ok: false, status: 400, code: 'invalid_body', reason: 'atteso JSON { code }' };
  }
  const normalized = normalizeReferralCode(body && (body.code || body.ref || body.promotionCode));
  if (!normalized) {
    return { ok: false, status: 400, code: 'invalid_referral_code', reason: 'codice referral non valido' };
  }

  const ownerRow = await env.DB.prepare(
    'SELECT account_id, code FROM referral_codes WHERE code = ?',
  ).bind(normalized).first();
  if (!ownerRow || !ownerRow.account_id) {
    return { ok: false, status: 404, code: 'referral_code_not_found', reason: 'codice referral inesistente' };
  }
  if (ownerRow.account_id === accountId) {
    return { ok: false, status: 403, code: 'self_referral_forbidden', reason: 'non puoi usare il tuo stesso codice invito' };
  }

  const alreadyClaimed = await env.DB.prepare(
    'SELECT inviter_account_id, code, claimed_at FROM referral_attributions WHERE invitee_account_id = ?',
  ).bind(accountId).first();
  if (alreadyClaimed) {
    if (alreadyClaimed.code === normalized) {
      return {
        ok: true,
        status: 200,
        body: {
          ok: true,
          claimed: true,
          duplicate: true,
          code: alreadyClaimed.code,
          promotionCode: alreadyClaimed.code,
          welcomeDiscountPct: REFERRAL_SPEC.WELCOME_DISCOUNT_PCT,
          claimedAt: alreadyClaimed.claimed_at,
        },
      };
    }
    return {
      ok: false,
      status: 409,
      code: 'referral_already_claimed',
      reason: 'account gia associato a un altro invito',
    };
  }

  if (REFERRAL_SPEC.MAX_ACTIVE_REFERRALS != null) {
    const activeCnt = await env.DB.prepare(
      'SELECT COUNT(*) AS n FROM referral_attributions WHERE inviter_account_id = ?',
    ).bind(ownerRow.account_id).first();
    if (Number((activeCnt && activeCnt.n) || 0) >= REFERRAL_SPEC.MAX_ACTIVE_REFERRALS) {
      return {
        ok: false,
        status: 409,
        code: 'inviter_cap_reached',
        reason: 'limite massimo di referral attivi raggiunto per questo codice',
      };
    }
  }

  const nowIso = new Date(nowMs).toISOString();
  await env.DB.prepare(
    'INSERT INTO referral_attributions (invitee_account_id, inviter_account_id, code, claimed_at) VALUES (?, ?, ?, ?)',
  ).bind(accountId, ownerRow.account_id, normalized, nowIso).run();

  return {
    ok: true,
    status: 201,
    body: {
      ok: true,
      claimed: true,
      duplicate: false,
      code: normalized,
      promotionCode: normalized,
      welcomeDiscountPct: REFERRAL_SPEC.WELCOME_DISCOUNT_PCT,
      claimedAt: nowIso,
    },
  };
}

/**
 * Registra una commissione maturata da un pagamento Stripe dell'invitato (30% per 12 mesi, solo EUR).
 * NON tocca `entitlements.credits` ne' `wallet_ledger` (nessun doppio conteggio).
 */
export async function recordReferralCommissionForPayment(
  env,
  { inviteeAccountId, stripeEventId, grossCents, currency = 'eur', nowMs = Date.now() },
) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return { ok: false, recorded: false, reason: 'db_missing' };
  }
  const invitee = String(inviteeAccountId || '').trim();
  const eventId = String(stripeEventId || '').trim();
  if (!invitee || !eventId) return { ok: true, recorded: false, reason: 'missing_ids' };

  const attr = await env.DB.prepare(
    'SELECT invitee_account_id, inviter_account_id, code, claimed_at, first_paid_at, expires_at '
    + 'FROM referral_attributions WHERE invitee_account_id = ?',
  ).bind(invitee).first();
  if (!attr) return { ok: true, recorded: false, reason: 'no_attribution' };

  const existing = await env.DB.prepare(
    'SELECT id FROM referral_commissions WHERE stripe_event_id = ?',
  ).bind(eventId).first();
  if (existing) return { ok: true, recorded: false, duplicate: true, commissionId: existing.id };

  const firstPaidMs = attr.first_paid_at ? Date.parse(attr.first_paid_at) : nowMs;
  const calc = calculateCommission({
    grossCents,
    currency,
    firstPaidAtMs: firstPaidMs,
    paymentAtMs: nowMs,
  });
  if (!calc.eligible) {
    return { ok: true, recorded: false, reason: calc.reason };
  }

  const nowIso = new Date(nowMs).toISOString();
  if (!attr.first_paid_at) {
    const expiresIso = new Date(calc.expiresAtMs).toISOString();
    await env.DB.prepare(
      'UPDATE referral_attributions SET first_paid_at = ?, expires_at = ? WHERE invitee_account_id = ?',
    ).bind(nowIso, expiresIso, invitee).run();
  }

  const availableIso = new Date(nowMs + REFERRAL_SPEC.PAYOUT_DELAY_DAYS * DAY_MS).toISOString();
  const commId = ('refc_' + eventId).slice(0, 128);
  await env.DB.prepare(
    'INSERT INTO referral_commissions '
    + '(id, inviter_account_id, invitee_account_id, stripe_event_id, gross_cents, commission_cents, currency, status, available_at, created_at) '
    + "VALUES (?, ?, ?, ?, ?, ?, 'eur', 'pending', ?, ?)",
  ).bind(
    commId,
    attr.inviter_account_id,
    invitee,
    eventId,
    Math.floor(Number(grossCents)),
    calc.commissionCents,
    availableIso,
    nowIso,
  ).run();

  return {
    ok: true,
    recorded: true,
    commissionId: commId,
    inviterAccountId: attr.inviter_account_id,
    commissionCents: calc.commissionCents,
    currency: 'eur',
  };
}

/**
 * GET /api/referral/commissions — stato commissioni owner-scoped (solo EUR, zero PII, zero dati altrui).
 */
export async function getMyCommissions(env, accountId, { nowMs = Date.now() } = {}) {
  if (!env || !env.DB || typeof env.DB.prepare !== 'function') {
    return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  }
  const ensured = await ensureReferralCode(env, accountId, { nowMs });
  if (!ensured.ok) return ensured;

  const res = await env.DB.prepare(
    'SELECT id, invitee_account_id, gross_cents, commission_cents, currency, status, available_at, paid_at, created_at '
    + 'FROM referral_commissions WHERE inviter_account_id = ? ORDER BY created_at DESC LIMIT 200',
  ).bind(accountId).all();

  const rawRows = (res && res.results) || [];
  let pendingCents = 0;
  let accruedCents = 0;
  let paidCents = 0;

  const rows = rawRows.map((r) => {
    const effectiveStatus = resolveCommissionStatus(r, nowMs);
    const cents = Number(r.commission_cents) || 0;
    if (effectiveStatus === 'paid') paidCents += cents;
    else if (effectiveStatus === 'accrued') accruedCents += cents;
    else pendingCents += cents;

    return {
      id: r.id,
      inviteePseudonym: pseudonymFor(r.invitee_account_id),
      grossCents: Number(r.gross_cents) || 0,
      commissionCents: cents,
      currency: 'eur',
      status: effectiveStatus,
      availableAt: r.available_at || null,
      paidAt: r.paid_at || null,
      createdAt: r.created_at || null,
    };
  });

  return {
    ok: true,
    status: 200,
    body: {
      ok: true,
      ownerPseudonym: pseudonymFor(accountId),
      code: ensured.code,
      currency: 'eur',
      payoutMethod: 'eur_transfer',
      minTransferCents: REFERRAL_SPEC.MIN_TRANSFER_CENTS,
      totals: {
        pendingCents,
        accruedCents,
        paidCents,
        totalCents: pendingCents + accruedCents + paidCents,
        currency: 'eur',
      },
      rows,
    },
  };
}

// ---------------------------------------------------------------------------------------------
// Condivisione (senza PII, nessun invio automatico)
// ---------------------------------------------------------------------------------------------

const PII_EMAIL_RE = /[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/gi;
const PII_PHONE_RE = /\+?\d[\d\s().-]{7,}\d/g;

function sanitizeShareText(raw, maxLen) {
  const s = String(raw == null ? '' : raw)
    .replace(PII_EMAIL_RE, '')
    .replace(PII_PHONE_RE, '')
    .replace(/\s+/g, ' ')
    .trim();
  return s.slice(0, maxLen);
}

function interpolateShareTemplate(template, payload) {
  const titleUrl = [payload.title, payload.url].filter(Boolean).join(' ').trim();
  const map = {
    url: encodeURIComponent(payload.url),
    title: encodeURIComponent(payload.title || ''),
    text: encodeURIComponent(payload.text || ''),
    titleUrl: encodeURIComponent(titleUrl),
    image: encodeURIComponent(payload.image || ''),
  };
  return String(template).replace(/\{\{(\w+)\}\}/g, (_, k) => (k in map ? map[k] : ''));
}

/**
 * Valida e costruisce il payload di condivisione (fail-closed su URL con credenziali o schemi non http/https).
 * Non contiene PII e non effettua alcun invio.
 */
export function buildSharePayload({ origin, code, channelId = null, title = '', text = '' } = {}) {
  const normalizedCode = normalizeReferralCode(code);
  if (!normalizedCode) {
    return { ok: false, status: 400, code: 'invalid_referral_code', reason: 'codice referral non valido' };
  }
  const shareUrl = buildReferralLink(origin, normalizedCode);
  let parsed;
  try {
    parsed = new URL(shareUrl);
  } catch {
    return { ok: false, status: 400, code: 'invalid_share_url', reason: 'URL di condivisione non valido' };
  }
  if (!SHARE_SPEC.URL_SCHEMES.includes(parsed.protocol)) {
    return { ok: false, status: 400, code: 'disallowed_scheme', reason: 'schema URL non consentito' };
  }
  if (parsed.username || parsed.password) {
    return { ok: false, status: 400, code: 'credentials_in_url', reason: 'credenziali vietate nell URL' };
  }
  if (shareUrl.length > SHARE_SPEC.MAX_URL_LENGTH) {
    return { ok: false, status: 400, code: 'url_too_long', reason: 'URL oltre la lunghezza massima' };
  }

  const safeTitle = sanitizeShareText(title || 'Testimone — prova con il 20% di sconto', 120);
  const safeText = sanitizeShareText(
    text || 'Usa il mio codice invito al checkout per ottenere il 20% di sconto sul primo pagamento.',
    SHARE_SPEC.MAX_TEXT_LENGTH,
  );

  const requestedChannel = channelId == null ? '' : String(channelId).trim().toLowerCase();
  const selectedChannels = requestedChannel
    ? SHARE_SPEC.CHANNELS.filter((c) => c.id === requestedChannel)
    : SHARE_SPEC.CHANNELS.filter((c) => SHARE_SPEC.DEFAULT_CHANNEL_IDS.includes(c.id));

  if (requestedChannel && selectedChannels.length === 0) {
    return { ok: false, status: 400, code: 'unknown_channel', reason: 'canale di condivisione non supportato' };
  }

  const payload = {
    url: shareUrl,
    title: safeTitle,
    text: safeText,
    referralCode: normalizedCode,
    welcomeDiscountPct: REFERRAL_SPEC.WELCOME_DISCOUNT_PCT,
  };

  const targets = selectedChannels.map((ch) => ({
    id: ch.id,
    title: ch.title,
    shareUrl: interpolateShareTemplate(ch.template, payload),
  }));

  return {
    ok: true,
    status: 200,
    body: {
      ok: true,
      sent: false,
      manualActionRequired: true,
      payload,
      targets,
    },
  };
}

/**
 * POST /api/share/prepare — prepara link e target di condivisione per il proprietario.
 * Nessuna PII, nessun contenuto del vault, nessun invio automatico.
 */
export async function prepareShare(request, env, accountId, { nowMs = Date.now() } = {}) {
  const ensured = await ensureReferralCode(env, accountId, { nowMs });
  if (!ensured.ok) return ensured;

  let body = {};
  if (request && typeof request.json === 'function') {
    try {
      const parsed = await request.json();
      if (parsed && typeof parsed === 'object') body = parsed;
    } catch {
      body = {};
    }
  }

  const origin = safePublicOrigin(env);
  return buildSharePayload({
    origin,
    code: ensured.code,
    channelId: body.channel || body.channelId || null,
    title: body.title,
    text: body.text,
  });
}

