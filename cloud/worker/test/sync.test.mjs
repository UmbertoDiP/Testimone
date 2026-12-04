import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { signSession } from '../src/index.js';
import { resolveLww } from '../src/sync.js';

function makeFakeDb() {
  const devices = new Map();
  const ops = [];
  return {
    devices,
    ops,
    prepare(sql) {
      let args = [];
      const stmt = {
        bind(...a) { args = a; return stmt; },
        async first() {
          if (sql.includes('FROM sync_devices WHERE id = ?1')) {
            return devices.get(args[0]) || null;
          }
          if (sql.includes('COUNT(*) AS n FROM sync_devices')) {
            let n = 0;
            for (const d of devices.values()) {
              if (d.account_id === args[0] && !d.revoked_at && Number(d.read_only) === 0) n += 1;
            }
            return { n };
          }
          if (sql.includes('MAX(server_seq)')) {
            const max = ops.filter((o) => o.account_id === args[0]).reduce((m, o) => Math.max(m, o.server_seq), 0);
            return { max_seq: max };
          }
          if (sql.includes('FROM sync_ops WHERE account_id = ?1 AND id = ?2')) {
            return ops.find((o) => o.account_id === args[0] && o.id === args[1]) || null;
          }
          if (sql.includes('FROM sync_ops WHERE account_id = ?1 AND entity = ?2 AND entity_id = ?3')) {
            const matching = ops
              .filter((o) => o.account_id === args[0] && o.entity === args[1] && o.entity_id === args[2])
              .sort((a, b) => b.server_seq - a.server_seq);
            return matching[0] || null;
          }
          return null;
        },
        async all() {
          if (sql.includes('FROM sync_ops WHERE account_id = ?1 AND server_seq > ?2')) {
            const results = ops
              .filter((o) => o.account_id === args[0] && o.server_seq > args[1])
              .sort((a, b) => a.server_seq - b.server_seq)
              .slice(0, args[2]);
            return { results };
          }
          return { results: [] };
        },
        async run() {
          if (sql.startsWith('INSERT INTO sync_devices')) {
            devices.set(args[0], {
              id: args[0],
              account_id: args[1],
              platform: args[2],
              app_version: args[3],
              read_only: args[4],
              created_at: new Date().toISOString(),
              last_seen_at: new Date().toISOString(),
              revoked_at: null,
            });
          } else if (sql.startsWith('UPDATE sync_devices SET platform')) {
            const d = devices.get(args[3]);
            if (d && d.account_id === args[4]) {
              d.platform = args[0];
              d.app_version = args[1] || d.app_version;
              d.read_only = args[2];
              d.last_seen_at = new Date().toISOString();
            }
          } else if (sql.startsWith('INSERT INTO sync_ops')) {
            ops.push({
              id: args[0],
              account_id: args[1],
              device_id: args[2],
              entity: args[3],
              entity_id: args[4],
              op: args[5],
              version: args[6],
              payload_sha256: args[7],
              backup_id: args[8],
              server_seq: args[9],
              created_at: new Date().toISOString(),
            });
          }
          return { meta: { changes: 1 } };
        },
      };
      return stmt;
    },
  };
}

async function makeEnv() {
  const secret = 'test-session-secret-123';
  const db = makeFakeDb();
  const env = { DB: db, SESSION_SECRET: secret, GOOGLE_CLIENT_ID: 'cid' };
  const exp = Math.floor(Date.now() / 1000) + 3600;
  const token = await signSession({ sub: 'acct-1', role: 'user', exp }, secret);
  return { env, token, db };
}

test('resolveLww: version maggiore vince, a parita vince deviceId lessicografico, tombstone non risorge', () => {
  assert.equal(resolveLww(null, { op: 'upsert', version: 1, device_id: 'dev-a' }).accept, true);
  assert.equal(resolveLww({ op: 'upsert', version: 2, device_id: 'dev-a' }, { op: 'upsert', version: 1, device_id: 'dev-z' }).accept, false);
  assert.equal(resolveLww({ op: 'upsert', version: 2, device_id: 'dev-a' }, { op: 'upsert', version: 2, device_id: 'dev-b' }).accept, true);
  assert.equal(resolveLww({ op: 'upsert', version: 2, device_id: 'dev-b' }, { op: 'upsert', version: 2, device_id: 'dev-a' }).accept, false);
  // Tombstone non risorge mai
  const res = resolveLww({ op: 'delete', version: 1, device_id: 'dev-a' }, { op: 'upsert', version: 99, device_id: 'dev-z' });
  assert.equal(res.accept, false);
  assert.equal(res.reason, 'tombstone_wins');
});

test('POST /api/sync/push idempotente per op.id e rifiuta contenuti immutabili', async () => {
  const { env, token } = await makeEnv();
  const op = { id: 'op-1', entity: 'group', entityId: 'grp-work', op: 'upsert', version: 1 };

  const r1 = await worker.fetch(new Request('https://api.test/api/sync/push', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
    body: JSON.stringify({ deviceId: 'dev-0001', ops: [op] }),
  }), env);
  assert.equal(r1.status, 200);
  const b1 = await r1.json();
  assert.equal(b1.serverSeq, 1);
  assert.equal(b1.applied[0].duplicate, false);

  // Secondo invio identico: idempotente, serverSeq invariato
  const r2 = await worker.fetch(new Request('https://api.test/api/sync/push', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
    body: JSON.stringify({ deviceId: 'dev-0001', ops: [op] }),
  }), env);
  assert.equal(r2.status, 200);
  const b2 = await r2.json();
  assert.equal(b2.serverSeq, 1);
  assert.equal(b2.applied[0].duplicate, true);

  // Tentativo di modificare contenuto immutabile -> 400
  const r3 = await worker.fetch(new Request('https://api.test/api/sync/push', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
    body: JSON.stringify({
      deviceId: 'dev-0001',
      ops: [{ id: 'op-bad', entity: 'audio_content', entityId: 'rec-1', op: 'upsert', version: 1 }],
    }),
  }), env);
  assert.equal(r3.status, 400);
});

test('GET /api/sync/pull restituisce tombstone e hasMore corretto', async () => {
  const { env, token } = await makeEnv();
  await worker.fetch(new Request('https://api.test/api/sync/push', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
    body: JSON.stringify({
      deviceId: 'dev-0001',
      ops: [
        { id: 'op-1', entity: 'group', entityId: 'g1', op: 'upsert', version: 1 },
        { id: 'op-2', entity: 'group', entityId: 'g1', op: 'delete', version: 2 },
      ],
    }),
  }), env);

  const p1 = await worker.fetch(new Request('https://api.test/api/sync/pull?since=0&limit=1', {
    headers: { authorization: 'Bearer ' + token },
  }), env);
  assert.equal(p1.status, 200);
  const d1 = await p1.json();
  assert.equal(d1.hasMore, true);
  assert.equal(d1.ops.length, 1);
  assert.equal(d1.serverSeq, 1);

  const p2 = await worker.fetch(new Request('https://api.test/api/sync/pull?since=1&limit=10', {
    headers: { authorization: 'Bearer ' + token },
  }), env);
  const d2 = await p2.json();
  assert.equal(d2.hasMore, false);
  assert.equal(d2.ops.length, 1);
  assert.equal(d2.ops[0].op, 'delete');
  assert.equal(d2.serverSeq, 2);
});

