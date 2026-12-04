import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { signSession } from '../src/index.js';
import {
  REFERRAL_SPEC,
  generateReferralCode,
  normalizeReferralCode,
  buildReferralLink,
  calculateCommission,
  calculateWelcomeDiscount,
  recordReferralCommissionForPayment,
} from '../src/referral.js';

function createMockDb() {
  const tables = {
    accounts: new Map(),
    entitlements: new Map(),
    wallet_ledger: new Map(),
    referral_codes: new Map(),
    referral_attributions: new Map(),
    referral_commissions: new Map(),
    account_audit: [],
  };

  function prepare(sql) {
    const norm = sql.replace(/\s+/g, ' ').trim();
    return {
      bind(...params) {
        return {
          async first() {
            if (norm.startsWith('SELECT account_id, code, created_at FROM referral_codes WHERE account_id =')) {
              return tables.referral_codes.get(params[0]) || null;
            }
            if (norm.startsWith('SELECT account_id, code FROM referral_codes WHERE code =')) {
              for (const row of tables.referral_codes.values()) {
                if (row.code === params[0]) return row;
              }
              return null;
            }
            if (norm.startsWith('SELECT COUNT(*) AS n FROM referral_attributions WHERE inviter_account_id =')) {
              let n = 0;
              for (const row of tables.referral_attributions.values()) {
                if (row.inviter_account_id === params[0]) n++;
              }
              return { n };
            }
            if (norm.startsWith('SELECT code, claimed_at, first_paid_at, expires_at FROM referral_attributions WHERE invitee_account_id =')) {
              return tables.referral_attributions.get(params[0]) || null;
            }
            if (norm.startsWith('SELECT inviter_account_id, code, claimed_at FROM referral_attributions WHERE invitee_account_id =')) {
              return tables.referral_attributions.get(params[0]) || null;
            }
            if (norm.startsWith('SELECT invitee_account_id, inviter_account_id, code, claimed_at, first_paid_at, expires_at FROM referral_attributions WHERE invitee_account_id =')) {
              return tables.referral_attributions.get(params[0]) || null;
            }
            if (norm.startsWith('SELECT id FROM referral_commissions WHERE stripe_event_id =')) {
              for (const row of tables.referral_commissions.values()) {
                if (row.stripe_event_id === params[0]) return { id: row.id };
              }
              return null;
            }
            return null;
          },
          async all() {
            if (norm.startsWith('SELECT id, invitee_account_id, gross_cents, commission_cents, currency, status, available_at, paid_at, created_at FROM referral_commissions WHERE inviter_account_id =')) {
              const rows = [...tables.referral_commissions.values()].filter(
                (r) => r.inviter_account_id === params[0],
              );
              return { results: rows };
            }
            return { results: [] };
          },
          async run() {
            if (norm.startsWith('INSERT OR IGNORE INTO referral_codes')) {
              const [accountId, code, createdAt] = params;
              if (!tables.referral_codes.has(accountId)) {
                tables.referral_codes.set(accountId, { account_id: accountId, code, created_at: createdAt });
              }
              return { meta: { changes: 1 } };
            }
            if (norm.startsWith('INSERT INTO referral_attributions')) {
              const [invitee, inviter, code, claimedAt] = params;
              tables.referral_attributions.set(invitee, {
                invitee_account_id: invitee,
                inviter_account_id: inviter,
                code,
                claimed_at: claimedAt,
                first_paid_at: null,
                expires_at: null,
              });
              return { meta: { changes: 1 } };
            }
            if (norm.startsWith('UPDATE referral_attributions SET first_paid_at =')) {
              const [firstPaidAt, expiresAt, invitee] = params;
              const cur = tables.referral_attributions.get(invitee);
              if (cur) {
                cur.first_paid_at = firstPaidAt;
                cur.expires_at = expiresAt;
              }
              return { meta: { changes: cur ? 1 : 0 } };
            }
            if (norm.startsWith('INSERT INTO referral_commissions')) {
              const [id, inviter, invitee, stripeEventId, grossCents, commissionCents, availableAt, createdAt] = params;
              tables.referral_commissions.set(id, {
                id,
                inviter_account_id: inviter,
                invitee_account_id: invitee,
                stripe_event_id: stripeEventId,
                gross_cents: grossCents,
                commission_cents: commissionCents,
                currency: 'eur',
                status: 'pending',
                available_at: availableAt,
                paid_at: null,
                created_at: createdAt,
              });
              return { meta: { changes: 1 } };
            }
            if (norm.startsWith('INSERT INTO account_audit')) {
              tables.account_audit.push(params);
              return { meta: { changes: 1 } };
            }
            return { meta: { changes: 0 } };
          },
        };
      },
    };
  }

  return { DB: { prepare }, tables };
}

function makeEnv(db) {
  return {
    DB: db.DB,
    SESSION_SECRET: 'test-session-secret-32-chars-minimum!!',
    GOOGLE_CLIENT_ID: 'test-google-client-id',
    ADMIN_SUBS: 'admin_1',
    PANEL_ORIGIN: 'https://testimone.pages.dev',
  };
}

async function authHeaders(sub, role = 'user', extra = {}) {
  const now = Math.floor(Date.now() / 1000);
  const token = await signSession(
    { sub, role, iat: now, exp: now + 3600, v: 1 },
    'test-session-secret-32-chars-minimum!!',
  );
  return {
    authorization: `Bearer ${token}`,
    'content-type': 'application/json',
    ...extra,
  };
}

test('numeri canonici Genoma: 30% commissione per 12 mesi, 20% sconto, payout solo EUR', () => {
  assert.equal(REFERRAL_SPEC.COMMISSION_PCT, 0.30);
  assert.equal(REFERRAL_SPEC.DURATION_MONTHS, 12);
  assert.equal(REFERRAL_SPEC.WELCOME_DISCOUNT_PCT, 0.20);
  assert.equal(REFERRAL_SPEC.CURRENCY, 'eur');

  const discount = calculateWelcomeDiscount(1000);
  assert.equal(discount.discountPct, 0.20);
  assert.equal(discount.discountCents, 200);
  assert.equal(discount.finalCents, 800);
  assert.equal(discount.currency, 'eur');

  const startMs = Date.UTC(2026, 0, 1);
  const within12m = calculateCommission({
    grossCents: 1000,
    currency: 'eur',
    firstPaidAtMs: startMs,
    paymentAtMs: startMs + 11 * 30 * 86_400_000,
  });
  assert.equal(within12m.eligible, true);
  assert.equal(within12m.commissionCents, 300);
  assert.equal(within12m.currency, 'eur');

  const after12m = calculateCommission({
    grossCents: 1000,
    currency: 'eur',
    firstPaidAtMs: startMs,
    paymentAtMs: startMs + 13 * 30 * 86_400_000,
  });
  assert.equal(after12m.eligible, false);
  assert.equal(after12m.reason, 'window_expired_12m');

  const nonEur = calculateCommission({
    grossCents: 1000,
    currency: 'usd',
    firstPaidAtMs: startMs,
    paymentAtMs: startMs + 1000,
  });
  assert.equal(nonEur.eligible, false);
  assert.equal(nonEur.reason, 'currency_not_eur');
});

test('coupon Stripe e link ?ref=CODE sono la stessa stringa', () => {
  const code = generateReferralCode('user_alice');
  assert.equal(normalizeReferralCode(code), code);
  const link = buildReferralLink('https://testimone.pages.dev', code);
  const parsed = new URL(link);
  assert.equal(parsed.searchParams.get('ref'), code);
});

test('auth gate: 401 anonimo, 403 non proprietario su X-Account-Scope, 200 proprietario', async () => {
  const db = createMockDb();
  const env = makeEnv(db);

  // 401 anonimo
  const resAnon = await worker.fetch(new Request('https://testimone.pages.dev/api/referral/me'), env);
  assert.equal(resAnon.status, 401);

  // 403 non proprietario che tenta di leggere lo scope di un altro account
  const resForbidden = await worker.fetch(
    new Request('https://testimone.pages.dev/api/referral/commissions', {
      headers: await authHeaders('user_bob', 'user', { 'x-account-scope': 'user_alice' }),
    }),
    env,
  );
  assert.equal(resForbidden.status, 403);

  // 200 proprietario
  const resOwner = await worker.fetch(
    new Request('https://testimone.pages.dev/api/referral/me', {
      headers: await authHeaders('user_alice', 'user'),
    }),
    env,
  );
  assert.equal(resOwner.status, 200);
  const body = await resOwner.json();
  assert.equal(body.ok, true);
  assert.equal(body.code, body.promotionCode);
  assert.equal(new URL(body.link).searchParams.get('ref'), body.code);
  assert.equal(body.terms.payoutCurrency, 'eur');
});

test('claim invito + maturazione commissione EUR senza incrementare wallet/credits', async () => {
  const db = createMockDb();
  const env = makeEnv(db);
  db.tables.entitlements.set('user_alice', { account_id: 'user_alice', credits: 50 });

  // Alice genera il proprio codice
  const meRes = await worker.fetch(
    new Request('https://testimone.pages.dev/api/referral/me', {
      headers: await authHeaders('user_alice'),
    }),
    env,
  );
  const me = await meRes.json();

  // Bob fa claim del codice di Alice
  const claimRes = await worker.fetch(
    new Request('https://testimone.pages.dev/api/referral/claim', {
      method: 'POST',
      headers: await authHeaders('user_bob'),
      body: JSON.stringify({ code: me.code }),
    }),
    env,
  );
  assert.equal(claimRes.status, 201);
  const claimBody = await claimRes.json();
  assert.equal(claimBody.claimed, true);
  assert.equal(claimBody.promotionCode, me.code);
  assert.equal(claimBody.welcomeDiscountPct, 0.20);

  // Pagamento Stripe di Bob (10.00 EUR -> commissione 3.00 EUR = 300 cent)
  const comm = await recordReferralCommissionForPayment(env, {
    inviteeAccountId: 'user_bob',
    stripeEventId: 'evt_test_1',
    grossCents: 1000,
    currency: 'eur',
    nowMs: Date.UTC(2026, 2, 1),
  });
  assert.equal(comm.recorded, true);
  assert.equal(comm.commissionCents, 300);
  assert.equal(comm.currency, 'eur');

  // Nessun doppio conteggio: credits e wallet_ledger restano intatti
  assert.equal(db.tables.entitlements.get('user_alice').credits, 50);
  assert.equal(db.tables.wallet_ledger.size, 0);

  // Alice legge lo stato delle proprie commissioni in EUR
  const listRes = await worker.fetch(
    new Request('https://testimone.pages.dev/api/referral/commissions', {
      headers: await authHeaders('user_alice'),
    }),
    env,
  );
  assert.equal(listRes.status, 200);
  const listBody = await listRes.json();
  // La commissione e' registrata con available_at = now + PAYOUT_DELAY_DAYS: interrogando con
  // l'orologio reale (molto dopo il 2026-03-01 del pagamento simulato) risulta gia' maturata
  // (accrued). Il totale in EUR resta 300 cent e nessun contatore interno viene toccato.
  assert.equal(listBody.currency, 'eur');
  assert.equal(listBody.totals.totalCents, 300);
  assert.equal(listBody.totals.pendingCents + listBody.totals.accruedCents, 300);
  assert.equal(listBody.rows.length, 1);
  assert.equal(listBody.rows[0].currency, 'eur');
  assert.equal('invitee_account_id' in listBody.rows[0], false);
});

