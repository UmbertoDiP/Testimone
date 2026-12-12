import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../src/index.js';
import { handleCheckoutPost, handleStripeWebhook, handleVerifyCheckout, reconcileStripe } from '../src/stripe.js';

async function signStripePayload(payload, secret, ts) {
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(`${ts}.${payload}`));
  const hex = [...new Uint8Array(sig)].map((b) => b.toString(16).padStart(2, '0')).join('');
  return `t=${ts},v1=${hex}`;
}

function createFakeStripeDb() {
  const entitlements = new Map();
  const ledger = new Map();
  const stripeEvents = new Map();
  let writes = 0;

  return {
    entitlements,
    ledger,
    stripeEvents,
    get writes() { return writes; },
    prepare(sql) {
      return {
        bind(...params) {
          return {
            async first() {
              if (sql.includes('FROM stripe_events WHERE id = ?')) return stripeEvents.get(params[0]) || null;
              if (sql.includes('FROM entitlements WHERE account_id = ?')) return entitlements.get(params[0]) || null;
              if (sql.includes('FROM wallet_ledger WHERE account_id = ? AND idempotency_key = ?')) {
                return ledger.get(`${params[0]}|${params[1]}`) || null;
              }
              return null;
            },
            async run() {
              writes++;
              if (sql.startsWith('INSERT INTO stripe_events')) {
                stripeEvents.set(params[0], { id: params[0], type: params[1], received_at: params[2], processed_at: null });
              } else if (sql.startsWith('UPDATE stripe_events SET processed_at')) {
                const row = stripeEvents.get(params[1]);
                if (row) row.processed_at = params[0];
              } else if (sql.startsWith('INSERT OR IGNORE INTO entitlements')) {
                const [account_id, plan, status, trial_started_at, trial_ends_at, read_only_until, unlimited, updated_at] = params;
                if (!entitlements.has(account_id)) {
                  entitlements.set(account_id, {
                    account_id, plan, status, trial_started_at, trial_ends_at, read_only_until,
                    credits: 0, unlimited, updated_at, stripe_customer_id: null, stripe_subscription_id: null,
                  });
                }
              } else if (sql.includes("SET plan = ?, status = 'active'")) {
                const [plan, premium_until, cust, sub, updated_at, account_id] = params;
                const row = entitlements.get(account_id);
                if (row) {
                  row.plan = plan;
                  row.status = 'active';
                  row.premium_until = premium_until;
                  if (cust) row.stripe_customer_id = cust;
                  if (sub) row.stripe_subscription_id = sub;
                  row.updated_at = updated_at;
                }
              } else if (sql.includes("SET status = 'inactive'")) {
                const [updated_at, target] = params;
                const row = entitlements.get(target);
                if (row) { row.status = 'inactive'; row.updated_at = updated_at; }
              } else if (sql.includes("SET status = 'past_due'")) {
                const [updated_at, target] = params;
                for (const row of entitlements.values()) {
                  if (row.account_id === target || row.stripe_subscription_id === target || row.stripe_customer_id === target) {
                    row.status = 'past_due';
                    row.updated_at = updated_at;
                  }
                }
              } else if (sql.includes('INTO wallet_ledger')) {
                const [id, account_id, kind, amount, reason, idempotency_key, created_at] = params;
                ledger.set(`${account_id}|${idempotency_key}`, { id, account_id, kind, amount, reason, idempotency_key, created_at });
              } else if (sql.includes('SET credits = credits + ?')) {
                const [delta, updated_at, account_id] = params;
                const row = entitlements.get(account_id);
                if (row) { row.credits += delta; row.updated_at = updated_at; }
              }
              return { success: true };
            },
          };
        },
      };
    },
  };
}

test('checkout test mode crea sessione cs_test_ con display_name=Testimone, price id da env e senza bloccare sul saldo', async () => {
  let capturedBody = '';
  const fakeFetch = async (_url, init) => {
    capturedBody = init.body;
    return new Response(JSON.stringify({ id: 'cs_test_123', url: 'https://checkout.stripe.com/c/pay/cs_test_123' }), {
      status: 200,
      headers: { 'content-type': 'application/json' },
    });
  };

  const req = new Request('https://api.test/api/coins/checkout', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ planId: 'premium_yearly' }),
  });

  const res = await handleCheckoutPost(
    req,
    {
      STRIPE_SECRET_KEY: 'sk_test_dummy',
      STRIPE_PRICE_PREMIUM_YEARLY: 'price_test_env_yearly_99',
    },
    { subject: 'acc-1' },
    fakeFetch,
  );
  assert.equal(res.ok, true);
  assert.equal(res.body.id, 'cs_test_123');
  assert.equal(res.body.mode, 'test');
  assert.equal(res.body.priceId, 'price_test_env_yearly_99');
  assert.ok(capturedBody.includes('branding_settings%5Bdisplay_name%5D=Testimone'));
  assert.ok(capturedBody.includes('client_reference_id=acc-1'));
  assert.ok(capturedBody.includes('line_items%5B0%5D%5Bprice%5D=price_test_env_yearly_99'));
});

test('checkout senza STRIPE_SECRET_KEY risponde 501 fail-closed', async () => {
  const req = new Request('https://api.test/api/coins/checkout', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ planId: 'premium_monthly' }),
  });
  const res = await handleCheckoutPost(req, {}, { subject: 'acc-1' });
  assert.equal(res.ok, false);
  assert.equal(res.status, 501);
  assert.equal(res.code, 'stripe_not_configured');
});

test('router /api/coins/checkout richiede login Google (401 senza token)', async () => {
  const req = new Request('https://api.test/api/coins/checkout', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ planId: 'premium_monthly' }),
  });
  const res = await worker.fetch(req, { SESSION_SECRET: 'sec_test', STRIPE_SECRET_KEY: 'sk_test_dummy' });
  assert.equal(res.status, 401);
});

test('chiave sk_live_ senza STRIPE_LIVE_PIN viene bloccata fail-closed', async () => {
  const req = new Request('https://api.test/api/coins/checkout', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ planId: 'coins_100' }),
  });
  const res = await handleCheckoutPost(req, { STRIPE_SECRET_KEY: 'sk_live_blocked' }, { subject: 'acc-1' });
  assert.equal(res.ok, false);
  assert.equal(res.status, 403);
  assert.equal(res.code, 'stripe_live_requires_pin');
});

test('webhook firma errata -> 400 senza scritture su D1', async () => {
  const db = createFakeStripeDb();
  const req = new Request('https://api.test/api/stripe/webhook', {
    method: 'POST',
    headers: { 'stripe-signature': 't=1700000000,v1=deadbeef' },
    body: JSON.stringify({ id: 'evt_bad', type: 'checkout.session.completed' }),
  });
  const res = await handleStripeWebhook(req, { DB: db, STRIPE_WEBHOOK_SECRET: 'whsec_test_123' }, { nowMs: 1700000000000 });
  assert.equal(res.ok, false);
  assert.equal(res.status, 400);
  assert.equal(db.writes, 0);
});

test('webhook idempotente: checkout.session.completed attiva piano e accredita monete una sola volta; invoice.payment_failed porta a past_due', async () => {
  const db = createFakeStripeDb();
  const secret = 'whsec_test_secret';
  const nowSec = 1764800000;
  const nowMs = nowSec * 1000;

  const completedPayload = JSON.stringify({
    id: 'evt_sub_1',
    type: 'checkout.session.completed',
    data: {
      object: {
        client_reference_id: 'acc-9',
        customer: 'cus_test_9',
        subscription: 'sub_test_9',
        metadata: { plan_id: 'premium_yearly' },
      },
    },
  });
  const sig1 = await signStripePayload(completedPayload, secret, nowSec);

  const r1 = await handleStripeWebhook(
    new Request('https://api.test/api/stripe/webhook', { method: 'POST', headers: { 'stripe-signature': sig1 }, body: completedPayload }),
    { DB: db, STRIPE_WEBHOOK_SECRET: secret },
    { nowMs },
  );
  assert.equal(r1.ok, true);
  assert.equal(r1.body.duplicate, false);
  assert.equal(db.entitlements.get('acc-9').status, 'active');
  assert.equal(db.entitlements.get('acc-9').plan, 'premium_yearly');
  const writesAfterFirst = db.writes;

  // Evento duplicato: nessuna scrittura aggiuntiva
  const r2 = await handleStripeWebhook(
    new Request('https://api.test/api/stripe/webhook', { method: 'POST', headers: { 'stripe-signature': sig1 }, body: completedPayload }),
    { DB: db, STRIPE_WEBHOOK_SECRET: secret },
    { nowMs },
  );
  assert.equal(r2.ok, true);
  assert.equal(r2.body.duplicate, true);
  assert.equal(db.writes, writesAfterFirst);

  // Acquisto pacchetto monete via webhook idempotente
  const coinsPayload = JSON.stringify({
    id: 'evt_coins_1',
    type: 'checkout.session.completed',
    data: {
      object: {
        client_reference_id: 'acc-9',
        metadata: { plan_id: 'coins_500' },
      },
    },
  });
  const sigCoins = await signStripePayload(coinsPayload, secret, nowSec);
  const rc1 = await handleStripeWebhook(
    new Request('https://api.test/api/stripe/webhook', { method: 'POST', headers: { 'stripe-signature': sigCoins }, body: coinsPayload }),
    { DB: db, STRIPE_WEBHOOK_SECRET: secret },
    { nowMs },
  );
  assert.equal(rc1.ok, true);
  assert.equal(db.entitlements.get('acc-9').credits, 500);

  // Replay pacchetto monete: saldo resta 500
  const rc2 = await handleStripeWebhook(
    new Request('https://api.test/api/stripe/webhook', { method: 'POST', headers: { 'stripe-signature': sigCoins }, body: coinsPayload }),
    { DB: db, STRIPE_WEBHOOK_SECRET: secret },
    { nowMs },
  );
  assert.equal(rc2.body.duplicate, true);
  assert.equal(db.entitlements.get('acc-9').credits, 500);

  // Pagamento fallito -> past_due
  const failedPayload = JSON.stringify({
    id: 'evt_fail_1',
    type: 'invoice.payment_failed',
    data: { object: { subscription: 'sub_test_9', customer: 'cus_test_9' } },
  });
  const sig2 = await signStripePayload(failedPayload, secret, nowSec);
  const r3 = await handleStripeWebhook(
    new Request('https://api.test/api/stripe/webhook', { method: 'POST', headers: { 'stripe-signature': sig2 }, body: failedPayload }),
    { DB: db, STRIPE_WEBHOOK_SECRET: secret },
    { nowMs },
  );
  assert.equal(r3.ok, true);
  assert.equal(db.entitlements.get('acc-9').status, 'past_due');
});


test('senza webhook: la riconciliazione attiva un pagamento reale una sola volta e ignora gli altri prodotti', async () => {
  const db = createFakeStripeDb();
  const env = { DB: db, STRIPE_SECRET_KEY: 'sk_test_fake_key' };
  const sessions = {
    object: 'list',
    data: [
      {
        id: 'cs_paid_1',
        object: 'checkout.session',
        payment_status: 'paid',
        amount_total: 499,
        currency: 'eur',
        customer: 'cus_1',
        subscription: 'sub_1',
        client_reference_id: 'acc-1',
        metadata: { product: 'testimone', account_id: 'acc-1', plan_id: 'premium_monthly' },
      },
      {
        id: 'cs_other_product',
        object: 'checkout.session',
        payment_status: 'paid',
        amount_total: 2999,
        currency: 'eur',
        client_reference_id: 'acc-1',
        metadata: { product: 'clearcv', account_id: 'acc-1', plan_id: 'premium_monthly' },
      },
      {
        id: 'cs_unpaid',
        object: 'checkout.session',
        payment_status: 'unpaid',
        amount_total: 199,
        currency: 'eur',
        client_reference_id: 'acc-1',
        metadata: { product: 'testimone', account_id: 'acc-1', plan_id: 'coins_100' },
      },
    ],
  };
  const subscriptions = { object: 'list', data: [] };
  const fakeFetch = async (url) => new Response(
    JSON.stringify(String(url).includes('/v1/subscriptions') ? subscriptions : sessions),
    { status: 200, headers: { 'content-type': 'application/json' } },
  );

  const nowMs = 1764800000000;
  const r1 = await reconcileStripe(env, { nowMs, fetchImpl: fakeFetch });
  assert.equal(r1.ok, true);
  assert.equal(r1.scanned, 3);
  assert.equal(r1.fulfilled, 1);
  assert.equal(db.entitlements.get('acc-1').status, 'active');
  assert.equal(db.entitlements.get('acc-1').plan, 'premium_monthly');
  assert.equal(db.entitlements.get('acc-1').stripe_subscription_id, 'sub_1');
  assert.ok(db.stripeEvents.has('session:cs_paid_1'));
  assert.equal(db.stripeEvents.has('session:cs_unpaid'), false);
  assert.equal(db.stripeEvents.has('session:cs_other_product'), false);

  const writesAfterFirst = db.writes;
  const r2 = await reconcileStripe(env, { nowMs, fetchImpl: fakeFetch });
  assert.equal(r2.fulfilled, 0);
  assert.equal(db.writes, writesAfterFirst);
});

test('senza webhook: la riconciliazione allinea rinnovo e disdetta dell abbonamento', async () => {
  const db = createFakeStripeDb();
  const env = { DB: db, STRIPE_SECRET_KEY: 'sk_test_fake_key' };
  const emptySessions = { object: 'list', data: [] };
  let subs = {
    object: 'list',
    data: [{
      id: 'sub_9',
      status: 'active',
      customer: 'cus_9',
      current_period_end: 1767225600,
      metadata: { product: 'testimone', account_id: 'acc-9', plan_id: 'premium_yearly' },
    }],
  };
  db.entitlements.set('acc-9', {
    account_id: 'acc-9', plan: 'premium_monthly', status: 'inactive', credits: 0,
    unlimited: 0, updated_at: '2026-01-01T00:00:00.000Z',
  });
  const fakeFetch = async (url) => new Response(
    JSON.stringify(String(url).includes('/v1/subscriptions') ? subs : emptySessions),
    { status: 200, headers: { 'content-type': 'application/json' } },
  );

  const r1 = await reconcileStripe(env, { fetchImpl: fakeFetch });
  assert.equal(r1.subscriptions, 1);
  assert.equal(db.entitlements.get('acc-9').status, 'active');
  assert.equal(db.entitlements.get('acc-9').plan, 'premium_yearly');
  assert.equal(db.entitlements.get('acc-9').premium_until, new Date(1767225600000).toISOString());

  subs = {
    object: 'list',
    data: [{
      id: 'sub_9',
      status: 'canceled',
      customer: 'cus_9',
      current_period_end: 1767225600,
      metadata: { product: 'testimone', account_id: 'acc-9', plan_id: 'premium_yearly' },
    }],
  };
  const r2 = await reconcileStripe(env, { fetchImpl: fakeFetch });
  assert.equal(r2.subscriptions, 1);
  assert.equal(db.entitlements.get('acc-9').status, 'inactive');
});

test('verifica al ritorno: solo il proprietario della sessione, solo se pagata, una sola scrittura', async () => {
  const db = createFakeStripeDb();
  const env = { DB: db, STRIPE_SECRET_KEY: 'sk_test_fake_key' };
  let paymentStatus = 'unpaid';
  const session = {
    id: 'cs_verify_1',
    object: 'checkout.session',
    payment_status: 'unpaid',
    amount_total: 799,
    currency: 'eur',
    client_reference_id: 'acc-1',
    metadata: { product: 'testimone', account_id: 'acc-1', plan_id: 'coins_500' },
  };
  const fakeFetch = async () => new Response(
    JSON.stringify({ ...session, payment_status: paymentStatus }),
    { status: 200, headers: { 'content-type': 'application/json' } },
  );
  const req = (sessionId) => new Request('https://api.test/api/stripe/verify', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ sessionId }),
  });

  const pending = await handleVerifyCheckout(req('cs_verify_1'), env, { ok: true, subject: 'acc-1' }, fakeFetch);
  assert.equal(pending.ok, false);
  assert.equal(pending.status, 409);
  assert.equal(db.entitlements.size, 0);

  const foreign = await handleVerifyCheckout(req('cs_verify_1'), env, { ok: true, subject: 'acc-2' }, fakeFetch);
  assert.equal(foreign.status, 403);

  paymentStatus = 'paid';
  const paid = await handleVerifyCheckout(req('cs_verify_1'), env, { ok: true, subject: 'acc-1' }, fakeFetch);
  assert.equal(paid.ok, true);
  assert.equal(paid.body.granted.kind, 'coins');
  assert.equal(db.entitlements.get('acc-1').credits, 500);

  const again = await handleVerifyCheckout(req('cs_verify_1'), env, { ok: true, subject: 'acc-1' }, fakeFetch);
  assert.equal(again.body.duplicate, true);
  assert.equal(db.entitlements.get('acc-1').credits, 500);
});

test('riconciliazione senza chiave: 501 fail-closed e nessuna scrittura', async () => {
  const db = createFakeStripeDb();
  const r = await reconcileStripe({ DB: db }, { fetchImpl: async () => new Response('{}') });
  assert.equal(r.ok, false);
  assert.equal(r.status, 501);
  assert.equal(db.writes, 0);
});

test('webhook e riconciliazione sullo stesso acquisto: un solo accredito, nessuna doppia consegna', async () => {
  const db = createFakeStripeDb();
  const secret = 'whsec_test_secret';
  const nowSec = 1764800000;
  const nowMs = nowSec * 1000;
  const session = {
    id: 'cs_dup_1',
    object: 'checkout.session',
    payment_status: 'paid',
    amount_total: 799,
    currency: 'eur',
    client_reference_id: 'acc-7',
    metadata: { product: 'testimone', account_id: 'acc-7', plan_id: 'coins_500' },
  };

  const payload = JSON.stringify({ id: 'evt_dup_1', type: 'checkout.session.completed', data: { object: session } });
  const sig = await signStripePayload(payload, secret, nowSec);
  const r1 = await handleStripeWebhook(
    new Request('https://api.test/api/stripe/webhook', { method: 'POST', headers: { 'stripe-signature': sig }, body: payload }),
    { DB: db, STRIPE_WEBHOOK_SECRET: secret },
    { nowMs },
  );
  assert.equal(r1.ok, true);
  assert.equal(db.entitlements.get('acc-7').credits, 500);

  const env = { DB: db, STRIPE_SECRET_KEY: 'sk_test_fake_key' };
  const fakeFetch = async (url) => new Response(
    JSON.stringify(String(url).includes('/v1/subscriptions') ? { data: [] } : { object: 'list', data: [session] }),
    { status: 200, headers: { 'content-type': 'application/json' } },
  );
  const r2 = await reconcileStripe(env, { nowMs, fetchImpl: fakeFetch });
  assert.equal(r2.fulfilled, 0);
  assert.equal(db.entitlements.get('acc-7').credits, 500);
});
