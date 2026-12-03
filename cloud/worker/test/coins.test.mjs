import test from 'node:test';
import assert from 'node:assert/strict';
import { grantWelcomeCoinsOnce, consumeCoins } from '../src/coins.js';

function createFakeDb() {
  const entitlements = new Map();
  const ledger = new Map(); // key: `${account_id}|${idempotency_key}`

  return {
    entitlements,
    ledger,
    prepare(sql) {
      return {
        bind(...params) {
          return {
            async first() {
              if (sql.includes('FROM entitlements WHERE account_id = ?')) {
                return entitlements.get(params[0]) || null;
              }
              if (sql.includes('FROM wallet_ledger WHERE account_id = ? AND idempotency_key = ?')) {
                return ledger.get(`${params[0]}|${params[1]}`) || null;
              }
              return null;
            },
            async run() {
              if (sql.startsWith('INSERT OR IGNORE INTO entitlements')) {
                const [account_id, plan, status, trial_started_at, trial_ends_at, read_only_until, unlimited, updated_at] = params;
                if (!entitlements.has(account_id)) {
                  entitlements.set(account_id, {
                    account_id, plan, status, trial_started_at, trial_ends_at, read_only_until,
                    credits: 0, unlimited, updated_at,
                  });
                }
              } else if (sql.includes('INTO wallet_ledger')) {
                const [id, account_id, kind, amount, reason, idempotency_key, created_at] = params;
                const key = `${account_id}|${idempotency_key}`;
                if (!ledger.has(key)) {
                  ledger.set(key, { id, account_id, kind, amount, reason, idempotency_key, created_at });
                }
              } else if (sql.includes('SET credits = credits + ?')) {
                const [delta, updated_at, account_id] = params;
                const row = entitlements.get(account_id);
                if (row) { row.credits += delta; row.updated_at = updated_at; }
              } else if (sql.includes('SET credits = credits - ?')) {
                const [delta, updated_at, account_id] = params;
                const row = entitlements.get(account_id);
                if (row) { row.credits -= delta; row.updated_at = updated_at; }
              }
              return { success: true };
            },
          };
        },
      };
    },
  };
}

test('50 monete iniziali accreditate una sola volta', async () => {
  const db = createFakeDb();
  const env = { DB: db };
  const first = await grantWelcomeCoinsOnce(env, 'acc-1');
  const second = await grantWelcomeCoinsOnce(env, 'acc-1');

  assert.equal(first.ok, true);
  assert.equal(first.granted, true);
  assert.equal(first.balance, 50);
  assert.equal(second.granted, false);
  assert.equal(second.balance, 50);
  assert.equal(db.ledger.size, 1);
});

test('consumo idempotente: doppio invio con stessa chiave scala una sola volta', async () => {
  const db = createFakeDb();
  const env = { DB: db };

  const c1 = await consumeCoins(env, 'acc-2', { amount: 15, reason: 'import', idempotencyKey: 'imp-1' });
  const c2 = await consumeCoins(env, 'acc-2', { amount: 15, reason: 'import', idempotencyKey: 'imp-1' });

  assert.equal(c1.ok, true);
  assert.equal(c1.body.balance, 35);
  assert.equal(c1.body.charged, 15);
  assert.equal(c2.ok, true);
  assert.equal(c2.body.duplicate, true);
  assert.equal(c2.body.balance, 35);
  assert.equal(c2.body.charged, 0);
});

test('saldo insufficiente restituisce 402 OUT_OF_CREDITS con needsUpgrade', async () => {
  const db = createFakeDb();
  const env = { DB: db };

  const res = await consumeCoins(env, 'acc-3', { amount: 80, reason: 'massive_import', idempotencyKey: 'imp-80' });
  assert.equal(res.ok, false);
  assert.equal(res.status, 402);
  assert.equal(res.code, 'OUT_OF_CREDITS');
  assert.equal(res.extra.needsUpgrade, true);
  assert.equal(res.extra.required, 80);
  assert.equal(res.extra.balance, 50);
  assert.equal(res.extra.missing, 30);
});

test('admin illimitato non subisce addebiti', async () => {
  const db = createFakeDb();
  const env = { DB: db };

  const res = await consumeCoins(env, 'admin-1', {
    amount: 9999,
    reason: 'massive_import',
    idempotencyKey: 'imp-admin',
    isAdmin: true,
  });
  assert.equal(res.ok, true);
  assert.equal(res.body.unlimited, true);
  assert.equal(res.body.charged, 0);
});

