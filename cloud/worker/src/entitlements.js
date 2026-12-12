// Testimone — mappa unica server-side dei piani, prezzi, quote e ciclo di vita trial/premium.
// Nessun prezzo hardcoded nel client: tutto si risolve qui.
// Passaggio LIVE bloccato finche' non e' presente il PIN scritto dall'owner (`STRIPE_LIVE_PIN`).

export const DAY_MS = 24 * 60 * 60 * 1000;
export const TRIAL_DAYS = 7;
export const READ_ONLY_DAYS = 30;
export const WELCOME_COINS = 50; // non scadenti, una sola volta per account

// Nota: i vecchi flag `player` e `transcriptions` sono stati rimossi dai piani perche' nessun client
// li sa eseguire (il pannello non decifra e non trascrive): un piano dichiara solo cio' che esiste.
export const QUOTAS = Object.freeze({
  free: Object.freeze({
    storageBytes: 0,
    maxDevices: 1,
    cloudSync: false,
    dailyReview: false,
    localCaptureAndExport: true,
  }),
  trial: Object.freeze({
    storageBytes: 50 * 1024 * 1024 * 1024, // 50 GB
    maxDevices: 3,
    cloudSync: true,
    dailyReview: true,
    localCaptureAndExport: true,
  }),
  premium: Object.freeze({
    storageBytes: 50 * 1024 * 1024 * 1024, // 50 GB
    maxDevices: 3,
    cloudSync: true,
    dailyReview: true,
    localCaptureAndExport: true,
  }),
  read_only: Object.freeze({
    storageBytes: 50 * 1024 * 1024 * 1024,
    maxDevices: 3,
    cloudSync: false, // sola lettura: nessun nuovo upload
    dailyReview: true,
    localCaptureAndExport: true,
  }),
});

// Proposta piani/prezzi server-side (test mode; passaggio live solo con PIN owner).
export const CATALOG = Object.freeze({
  premium_monthly: Object.freeze({
    id: 'premium_monthly',
    kind: 'subscription',
    mode: 'subscription',
    tier: 'premium',
    label: 'Premium Mensile',
    priceEur: 4.99,
    interval: 'month',
    badge: null,
    envPriceKey: 'STRIPE_PRICE_PREMIUM_MONTHLY',
    testPriceId: 'price_test_testimone_premium_monthly',
  }),
  premium_yearly: Object.freeze({
    id: 'premium_yearly',
    kind: 'subscription',
    mode: 'subscription',
    tier: 'premium',
    label: 'Premium Annuale',
    priceEur: 39.99,
    interval: 'year',
    badge: 'Conviene l\'annuale (-33%)',
    envPriceKey: 'STRIPE_PRICE_PREMIUM_YEARLY',
    testPriceId: 'price_test_testimone_premium_yearly',
  }),
  coins_100: Object.freeze({
    id: 'coins_100',
    kind: 'coins',
    mode: 'payment',
    coins: 100,
    label: '100 Monete',
    priceEur: 1.99,
    badge: null,
    envPriceKey: 'STRIPE_PRICE_COINS_100',
    testPriceId: 'price_test_testimone_coins_100',
  }),
  coins_500: Object.freeze({
    id: 'coins_500',
    kind: 'coins',
    mode: 'payment',
    coins: 500,
    label: '500 Monete',
    priceEur: 7.99,
    badge: 'Piu scelto',
    envPriceKey: 'STRIPE_PRICE_COINS_500',
    testPriceId: 'price_test_testimone_coins_500',
  }),
  coins_1500: Object.freeze({
    id: 'coins_1500',
    kind: 'coins',
    mode: 'payment',
    coins: 1500,
    label: '1500 Monete',
    priceEur: 19.99,
    badge: 'Miglior valore',
    envPriceKey: 'STRIPE_PRICE_COINS_1500',
    testPriceId: 'price_test_testimone_coins_1500',
  }),
});

/**
 * Legge la mappa opzionale JSON da `env.STRIPE_PRICE_MAP` (es. `{"premium_monthly":"price_..."}`)
 * oppure le singole variabili `env.STRIPE_PRICE_*`.
 */
export function parseEnvPriceMap(env = {}) {
  const raw = String(env.STRIPE_PRICE_MAP || '').trim();
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {};
  } catch {
    return {};
  }
}

export function buildAllowedPriceIds(env = {}) {
  const mapFromJson = parseEnvPriceMap(env);
  const allowed = new Set();
  for (const item of Object.values(CATALOG)) {
    const fromEnv = String(env[item.envPriceKey] || mapFromJson[item.id] || '').trim();
    if (fromEnv) allowed.add(fromEnv);
    allowed.add(item.testPriceId);
  }
  return allowed;
}

export function isPriceIdAllowed(priceId, env = {}) {
  const id = String(priceId || '').trim();
  if (!id) return false;
  return buildAllowedPriceIds(env).has(id);
}

export function resolveCatalogItem(planId, env = {}) {
  const key = String(planId || '').trim().toLowerCase();
  const item = CATALOG[key] || null;
  if (!item) return null;
  const mapFromJson = parseEnvPriceMap(env);
  const envPrice = String(env[item.envPriceKey] || mapFromJson[item.id] || '').trim();
  const priceId = envPrice || item.testPriceId;
  if (!isPriceIdAllowed(priceId, env)) return null;
  return { ...item, priceId };
}

export function publicCatalog() {
  return Object.values(CATALOG).map((item) => ({
    id: item.id,
    kind: item.kind,
    mode: item.mode,
    label: item.label,
    priceEur: item.priceEur,
    interval: item.interval || null,
    coins: item.coins || 0,
    badge: item.badge || null,
  }));
}

function toMs(iso) {
  if (!iso) return null;
  const t = Date.parse(iso);
  return Number.isFinite(t) ? t : null;
}

/**
 * Valuta lo stato effettivo del ciclo di vita trial -> read_only -> cleaner (con orologio iniettabile).
 * - Prova cloud 7 giorni senza carta (quota piena).
 * - Scaduta la prova senza pagamento: sola lettura 30 giorni.
 * - Oltre i 30 giorni di sola lettura: idoneo al cleaner oldest-first.
 */
export function evaluateTrialLifecycle(record, nowMs = Date.now()) {
  const rec = record || {};
  const status = String(rec.status || 'inactive').toLowerCase();
  const plan = String(rec.plan || 'free').toLowerCase();

  if (status === 'active' && (plan === 'premium_monthly' || plan === 'premium_yearly')) {
    const until = toMs(rec.premium_until);
    if (!until || until > nowMs) {
      return {
        tier: 'premium',
        status: 'active',
        readOnly: false,
        cleanerEligible: false,
        expiresAt: rec.premium_until || null,
        readOnlyUntil: null,
        quota: QUOTAS.premium,
      };
    }
    // Abbonamento scaduto: entra in sola lettura 30 gg da premium_until
    const roUntil = until + READ_ONLY_DAYS * DAY_MS;
    if (nowMs < roUntil) {
      return {
        tier: 'free',
        status: 'read_only',
        readOnly: true,
        cleanerEligible: false,
        expiresAt: rec.premium_until,
        readOnlyUntil: new Date(roUntil).toISOString(),
        quota: QUOTAS.read_only,
      };
    }
    return {
      tier: 'free',
      status: 'inactive',
      readOnly: false,
      cleanerEligible: true,
      expiresAt: rec.premium_until,
      readOnlyUntil: new Date(roUntil).toISOString(),
      quota: QUOTAS.free,
    };
  }

  if (status === 'past_due') {
    return {
      tier: 'free',
      status: 'past_due',
      readOnly: true,
      cleanerEligible: false,
      expiresAt: rec.premium_until || null,
      readOnlyUntil: rec.read_only_until || null,
      quota: QUOTAS.read_only,
    };
  }

  const trialEnds = toMs(rec.trial_ends_at);
  if (trialEnds != null) {
    if (nowMs < trialEnds) {
      return {
        tier: 'trial',
        status: 'trial',
        readOnly: false,
        cleanerEligible: false,
        expiresAt: new Date(trialEnds).toISOString(),
        readOnlyUntil: new Date(trialEnds + READ_ONLY_DAYS * DAY_MS).toISOString(),
        quota: QUOTAS.trial,
      };
    }
    const roUntil = toMs(rec.read_only_until) ?? (trialEnds + READ_ONLY_DAYS * DAY_MS);
    if (nowMs < roUntil) {
      return {
        tier: 'free',
        status: 'read_only',
        readOnly: true,
        cleanerEligible: false,
        expiresAt: new Date(trialEnds).toISOString(),
        readOnlyUntil: new Date(roUntil).toISOString(),
        quota: QUOTAS.read_only,
      };
    }
    return {
      tier: 'free',
      status: 'inactive',
      readOnly: false,
      cleanerEligible: true,
      expiresAt: new Date(trialEnds).toISOString(),
      readOnlyUntil: new Date(roUntil).toISOString(),
      quota: QUOTAS.free,
    };
  }

  return {
    tier: 'free',
    status: 'inactive',
    readOnly: false,
    cleanerEligible: false,
    expiresAt: null,
    readOnlyUntil: null,
    quota: QUOTAS.free,
  };
}

export function buildEntitlementsPayload(record, { isAdmin = false, nowMs = Date.now(), checkout = null } = {}) {
  const rec = record || {};
  const unlimited = Boolean(isAdmin || rec.unlimited === 1 || rec.unlimited === true);
  const life = unlimited
    ? {
        tier: 'premium',
        status: 'active',
        readOnly: false,
        cleanerEligible: false,
        expiresAt: null,
        readOnlyUntil: null,
        quota: QUOTAS.premium,
      }
    : evaluateTrialLifecycle(rec, nowMs);

  return {
    tier: life.tier,
    plan: rec.plan || (life.tier === 'trial' ? 'trial' : 'free'),
    status: life.status,
    readOnly: life.readOnly,
    cleanerEligible: life.cleanerEligible,
    expiresAt: life.expiresAt,
    readOnlyUntil: life.readOnlyUntil,
    credits: Number(rec.credits || 0),
    unlimited,
    features: { ...life.quota },
    catalog: publicCatalog(),
    // Il negozio dice la verita': se il server non puo' incassare, l'app non mostra un bottone che fallisce.
    checkout: checkout || { enabled: false, mode: null },
  };
}

/**
 * Inizializza la riga entitlements con prova cloud 7 giorni senza carta (idempotente).
 */
export async function ensureEntitlementRow(env, accountId, { isAdmin = false, nowMs = Date.now() } = {}) {
  if (!env || !env.DB) return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  const existing = await env.DB.prepare('SELECT * FROM entitlements WHERE account_id = ?').bind(accountId).first();
  if (existing) return { ok: true, row: existing, created: false };

  const nowIso = new Date(nowMs).toISOString();
  const trialEndsIso = new Date(nowMs + TRIAL_DAYS * DAY_MS).toISOString();
  const roUntilIso = new Date(nowMs + (TRIAL_DAYS + READ_ONLY_DAYS) * DAY_MS).toISOString();

  await env.DB.prepare(
    'INSERT OR IGNORE INTO entitlements '
    + '(account_id, plan, status, trial_started_at, trial_ends_at, read_only_until, credits, unlimited, updated_at) '
    + 'VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?)',
  ).bind(
    accountId,
    isAdmin ? 'premium_yearly' : 'trial',
    isAdmin ? 'active' : 'trial',
    nowIso,
    trialEndsIso,
    roUntilIso,
    isAdmin ? 1 : 0,
    nowIso,
  ).run();

  const row = await env.DB.prepare('SELECT * FROM entitlements WHERE account_id = ?').bind(accountId).first();
  return { ok: true, row, created: true };
}

