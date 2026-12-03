import test from 'node:test';
import assert from 'node:assert/strict';
import {
  STEP,
  ACTION,
  resolveStep,
  safeNextPath,
  purchase,
  resumePurchase,
  DEFAULT,
} from '../vendor/genoma-purchase/engine.js';

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem(k) { return map.has(k) ? map.get(k) : null; },
    setItem(k, v) { map.set(k, String(v)); },
    removeItem(k) { map.delete(k); },
  };
}

test('saldo monete non blocca mai l acquisto', () => {
  assert.equal(resolveStep({ isAuthenticated: true, credits: 500 }), STEP.CHECKOUT);
  assert.equal(resolveStep({ isAuthenticated: true, credits: 0 }), STEP.CHECKOUT);
  assert.equal(resolveStep({ isAuthenticated: false, credits: 500 }), STEP.LOGIN);
});

test('next accetta solo path interni (nessun open redirect)', () => {
  assert.equal(safeNextPath('/?tab=premium', '/'), '/?tab=premium');
  assert.equal(safeNextPath('https://evil.example/phish', '/'), '/');
  assert.equal(safeNextPath('//evil.example/phish', '/'), '/');
  assert.equal(safeNextPath('javascript:alert(1)', '/'), '/');
});

test('login mancante salva intento one-shot (TTL 30 min) e riprende al ritorno', async () => {
  const storage = createMemoryStorage();
  const t0 = 1_764_800_000_000;

  const r1 = await purchase({
    product: 'testimone',
    planId: 'premium_yearly',
    isAuthenticated: false,
    credits: 120,
    storage,
    returnTo: '/?tab=premium',
    now: t0,
  });
  assert.equal(r1.action, ACTION.LOGIN);
  assert.ok(r1.loginUrl.includes('next=%2F%3Ftab%3Dpremium'));

  const fakeFetch = async () => new Response(
    JSON.stringify({ ok: true, id: 'cs_test_resume_1', url: 'https://checkout.stripe.com/c/pay/cs_test_resume_1' }),
    { status: 200, headers: { 'content-type': 'application/json' } },
  );

  // Ripresa entro 30 min -> va a Stripe
  const r2 = await resumePurchase({
    isAuthenticated: true,
    storage,
    now: t0 + 5 * 60 * 1000,
    fetchImpl: fakeFetch,
  });
  assert.equal(r2.action, ACTION.RESUMED);
  assert.equal(r2.id, 'cs_test_resume_1');

  // One-shot: seconda ripresa non fa nulla
  const r3 = await resumePurchase({
    isAuthenticated: true,
    storage,
    now: t0 + 6 * 60 * 1000,
    fetchImpl: fakeFetch,
  });
  assert.equal(r3.action, ACTION.NONE);

  // Intento scaduto (> 30 min) viene scartato
  await purchase({
    product: 'testimone',
    planId: 'coins_500',
    isAuthenticated: false,
    storage,
    returnTo: '/?tab=premium',
    now: t0,
  });
  const expired = await resumePurchase({
    isAuthenticated: true,
    storage,
    now: t0 + DEFAULT.INTENT_TTL_MS + 1000,
    fetchImpl: fakeFetch,
  });
  assert.equal(expired.action, ACTION.NONE);
});

