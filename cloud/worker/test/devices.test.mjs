import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { signSession } from '../src/index.js';

function makeDeviceDb() {
  const devices = new Map();
  const ops = [];
  return {
    devices,
    prepare(sql) {
      let args = [];
      const stmt = {
        bind(...a) { args = a; return stmt; },
        async first() {
          if (sql.includes('FROM sync_devices WHERE id = ?1')) return devices.get(args[0]) || null;
          if (sql.includes('COUNT(*) AS n FROM sync_devices')) {
            let n = 0;
            for (const d of devices.values()) {
              if (d.account_id === args[0] && !d.revoked_at && Number(d.read_only) === 0) n += 1;
            }
            return { n };
          }
          if (sql.includes('MAX(server_seq)')) return { max_seq: ops.length };
          return null;
        },
        async all() {
          if (sql.includes('FROM sync_devices WHERE account_id = ?1')) {
            const results = [...devices.values()].filter((d) => d.account_id === args[0]);
            return { results };
          }
          return { results: [] };
        },
        async run() {
          if (sql.startsWith('INSERT INTO sync_devices')) {
            devices.set(args[0], {
              id: args[0], account_id: args[1], platform: args[2], app_version: args[3],
              read_only: args[4], created_at: '2026-12-03', last_seen_at: '2026-12-03', revoked_at: null,
            });
          } else if (sql.startsWith('UPDATE sync_devices SET revoked_at')) {
            const d = devices.get(args[0]);
            if (d && d.account_id === args[1]) {
              d.revoked_at = new Date().toISOString();
              d.read_only = 1;
            }
          } else if (sql.startsWith('UPDATE sync_devices SET platform')) {
            const d = devices.get(args[3]);
            if (d && d.account_id === args[4]) {
              d.read_only = args[2];
            }
          }
          return { meta: { changes: 1 } };
        },
      };
      return stmt;
    },
  };
}

test('3 dispositivi attivi ok, 4o dispositivo in sola lettura, revoca libera uno slot', async () => {
  const secret = 'dev-secret-123';
  const db = makeDeviceDb();
  const env = { DB: db, SESSION_SECRET: secret, GOOGLE_CLIENT_ID: 'cid' };
  const exp = Math.floor(Date.now() / 1000) + 3600;
  const token = await signSession({ sub: 'u-1', role: 'user', exp }, secret);

  const push = (deviceId) => worker.fetch(new Request('https://api.test/api/sync/push', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
    body: JSON.stringify({ deviceId, ops: [] }),
  }), env);

  assert.equal((await push('dev-0001')).status, 200);
  assert.equal((await push('dev-0002')).status, 200);
  assert.equal((await push('dev-0003')).status, 200);

  // Quarto dispositivo -> 403 device_read_only
  const r4 = await push('dev-0004');
  assert.equal(r4.status, 403);
  const b4 = await r4.json();
  assert.equal(b4.code, 'device_read_only');

  // Revoca dev-0001 -> dev-0001 diventa revocato e dev-0004 puo' promuovere a scrittura
  const rev = await worker.fetch(new Request('https://api.test/api/my/devices/dev-0001/revoke', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + token },
  }), env);
  assert.equal(rev.status, 200);

  const r1After = await push('dev-0001');
  assert.equal(r1After.status, 403);
  assert.equal((await r1After.json()).code, 'device_revoked');

  const r4After = await push('dev-0004');
  assert.equal(r4After.status, 200);

  const list = await worker.fetch(new Request('https://api.test/api/my/devices?device=dev-0004', {
    headers: { authorization: 'Bearer ' + token },
  }), env);
  assert.equal(list.status, 200);
  const body = await list.json();
  assert.equal(body.limit, 3);
  assert.equal(body.activeCount, 3);
  assert.equal(body.devices.find((d) => d.id === 'dev-0004').current, true);
});

