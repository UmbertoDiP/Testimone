import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DAY_MS,
  TRIAL_DAYS,
  READ_ONLY_DAYS,
  CATALOG,
  buildAllowedPriceIds,
  isPriceIdAllowed,
  evaluateTrialLifecycle,
  buildEntitlementsPayload,
  resolveCatalogItem,
} from '../src/entitlements.js';

test('ciclo trial 7 giorni -> scadenza -> sola lettura 30 giorni -> cleaner (orologio simulato)', () => {
  const t0 = Date.parse('2026-12-03T10:00:00.000Z');
  const rec = {
    plan: 'trial',
    status: 'trial',
    trial_started_at: new Date(t0).toISOString(),
    trial_ends_at: new Date(t0 + TRIAL_DAYS * DAY_MS).toISOString(),
    read_only_until: new Date(t0 + (TRIAL_DAYS + READ_ONLY_DAYS) * DAY_MS).toISOString(),
    credits: 50,
    unlimited: 0,
  };

  // Giorno 3: trial attivo con quota piena (50 GB, 3 dispositivi)
  const day3 = evaluateTrialLifecycle(rec, t0 + 3 * DAY_MS);
  assert.equal(day3.tier, 'trial');
  assert.equal(day3.status, 'trial');
  assert.equal(day3.readOnly, false);
  assert.equal(day3.cleanerEligible, false);
  assert.equal(day3.quota.maxDevices, 3);
  assert.equal(day3.quota.storageBytes, 50 * 1024 * 1024 * 1024);

  // Giorno 8: trial scaduto -> sola lettura per 30 giorni
  const day8 = evaluateTrialLifecycle(rec, t0 + 8 * DAY_MS);
  assert.equal(day8.tier, 'free');
  assert.equal(day8.status, 'read_only');
  assert.equal(day8.readOnly, true);
  assert.equal(day8.cleanerEligible, false);
  assert.equal(day8.quota.cloudSync, false);
  assert.equal(day8.quota.storageBytes, 50 * 1024 * 1024 * 1024);
  assert.equal(day8.quota.player, undefined);

  // Giorno 38: oltre i 30 giorni di sola lettura -> cleaner oldest-first abilitato
  const day38 = evaluateTrialLifecycle(rec, t0 + (TRIAL_DAYS + READ_ONLY_DAYS + 1) * DAY_MS);
  assert.equal(day38.tier, 'free');
  assert.equal(day38.status, 'inactive');
  assert.equal(day38.readOnly, false);
  assert.equal(day38.cleanerEligible, true);
});

test('mappa piani/prezzi server-side da env + allowlist price id', () => {
  assert.equal(CATALOG.coins_100.priceEur, 1.99);
  assert.equal(CATALOG.coins_500.priceEur, 7.99);
  assert.equal(CATALOG.coins_1500.priceEur, 19.99);
  assert.ok(CATALOG.premium_yearly.badge.toLowerCase().includes('annuale'));
  assert.ok(CATALOG.premium_yearly.priceEur < CATALOG.premium_monthly.priceEur * 12);

  const env = {
    STRIPE_PRICE_COINS_500: 'price_test_custom_500',
    STRIPE_PRICE_MAP: JSON.stringify({ premium_monthly: 'price_test_map_monthly' }),
  };
  const resolved = resolveCatalogItem('coins_500', env);
  assert.equal(resolved.priceId, 'price_test_custom_500');
  const resolvedFromMap = resolveCatalogItem('premium_monthly', env);
  assert.equal(resolvedFromMap.priceId, 'price_test_map_monthly');

  const allowlist = buildAllowedPriceIds(env);
  assert.ok(allowlist.has('price_test_custom_500'));
  assert.ok(allowlist.has('price_test_map_monthly'));
  assert.equal(isPriceIdAllowed('price_test_custom_500', env), true);
  assert.equal(isPriceIdAllowed('price_unknown_attacker', env), false);
  assert.equal(resolveCatalogItem('invalid_plan', env), null);
});

test('admin ha unlimited=true e quota premium indipendentemente dal record', () => {
  const payload = buildEntitlementsPayload({ plan: 'free', status: 'inactive', credits: 0 }, { isAdmin: true });
  assert.equal(payload.unlimited, true);
  assert.equal(payload.tier, 'premium');
  assert.equal(payload.features.maxDevices, 3);
});


test('il negozio dichiara lo stato del checkout: chiuso se non configurato, aperto con la chiave', () => {
  const row = { plan: 'premium_monthly', status: 'active', credits: 0, unlimited: 0 };
  const closed = buildEntitlementsPayload(row, { nowMs: Date.now() });
  assert.equal(closed.checkout.enabled, false);
  assert.equal(closed.checkout.mode, null);

  const open = buildEntitlementsPayload(row, { nowMs: Date.now(), checkout: { enabled: true, mode: 'test' } });
  assert.equal(open.checkout.enabled, true);
  assert.equal(open.checkout.mode, 'test');
});
