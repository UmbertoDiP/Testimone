import test from 'node:test';
import assert from 'node:assert/strict';
import { assertDeviceCanWrite, deleteMyAccount, listAdminUsers, pseudonymFor } from '../src/users.js';

test('devices: 3 dispositivi attivi consentiti, il quarto non puo scrivere (409)', async () => {
  const devices = [
    { id: 'd1', account_id: 'u1', revoked_at: null },
    { id: 'd2', account_id: 'u1', revoked_at: null },
    { id: 'd3', account_id: 'u1', revoked_at: null },
  ];
  const db = {
    prepare(sql) {
      return {
        bind(...args) {
          return {
            async first() {
              if (sql.includes('SELECT id, revoked_at')) return devices.find((d) => d.id === args[0]) || null;
              if (sql.includes('COUNT(*)')) return { n: devices.filter((d) => !d.revoked_at).length };
              return null;
            },
            async run() { return { meta: { changes: 1 } }; },
          };
        },
      };
    },
  };

  const ok3 = await assertDeviceCanWrite({ DB: db }, 'u1', 'd1');
  assert.equal(ok3.ok, true);

  const blocked4 = await assertDeviceCanWrite({ DB: db }, 'u1', 'd4');
  assert.equal(blocked4.ok, false);
  assert.equal(blocked4.status, 409);
  assert.equal(blocked4.code, 'device_limit_reached');
});

test('account delete: richiede conferma scritta DELETE e imposta soft-delete 30 giorni', async () => {
  const calls = [];
  const db = {
    prepare(sql) {
      return {
        bind(...args) {
          return { async run() { calls.push({ sql, args }); return { meta: { changes: 1 } }; } };
        },
      };
    },
  };

  const badReq = new Request('https://test/api/my/account', { method: 'DELETE', body: JSON.stringify({ confirm: 'no' }) });
  const badRes = await deleteMyAccount(badReq, { DB: db }, 'u1');
  assert.equal(badRes.status, 400);

  const okReq = new Request('https://test/api/my/account', { method: 'DELETE', body: JSON.stringify({ confirm: 'DELETE' }) });
  const okRes = await deleteMyAccount(okReq, { DB: db }, 'u1');
  assert.equal(okRes.status, 200);
  assert.equal(okRes.body.deleted, true);
  assert.ok(okRes.body.r2PurgeDeadline);
});

test('users admin: restituisce solo pseudonimi e email mascherate, mai email complete', async () => {
  const db = {
    prepare(sql) {
      return {
        async all() {
          if (sql.includes('FROM accounts')) {
            return { results: [{ id: 'sub_123', email: 'mario.rossi@example.com', status: 'active', plan: 'free', credits: 50, unlimited: 0 }] };
          }
          return { results: [] };
        },
      };
    },
  };

  const res = await listAdminUsers({ DB: db }, () => 'm***@e***.com');
  assert.equal(res.status, 200);
  assert.equal(res.body.rows[0].pseudonym, pseudonymFor('sub_123'));
  assert.equal(res.body.rows[0].user, 'm***@e***.com');
  assert.ok(!JSON.stringify(res.body).includes('mario.rossi@example.com'));
});

