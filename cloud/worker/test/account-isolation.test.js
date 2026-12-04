import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { signSession } from '../src/index.js';
import { resolveAccountScope, pseudonymFor } from '../src/users.js';

function createMockDb() {
  const state = {
    accounts: new Map([
      ['sub-admin', { id: 'sub-admin', provider: 'google', email: 'a***@e***.com', status: 'active', created_at: '2026-12-01T00:00:00Z', last_seen_at: '2026-12-04T10:00:00Z', deleted_at: null }],
      ['sub-a', { id: 'sub-a', provider: 'google', email: 'u***@e***.com', status: 'active', created_at: '2026-12-01T00:00:00Z', last_seen_at: '2026-12-04T10:00:00Z', deleted_at: null }],
      ['sub-b', { id: 'sub-b', provider: 'google', email: 'b***@e***.com', status: 'active', created_at: '2026-12-01T00:00:00Z', last_seen_at: '2026-12-04T10:00:00Z', deleted_at: null }],
    ]),
    backups: new Map([
      ['bkp_account_a_1', { id: 'bkp_account_a_1', account_id: 'sub-a', created_at: '2026-12-04T09:00:00Z', bytes: 12, cipher: 'AES-256-GCM', sha256: 'aa'.repeat(32), r2_key: 'backups/sub-a/bkp_account_a_1.bin', status: 'verified', deleted_at: null }],
      ['bkp_account_b_1', { id: 'bkp_account_b_1', account_id: 'sub-b', created_at: '2026-12-04T09:05:00Z', bytes: 16, cipher: 'AES-256-GCM', sha256: 'bb'.repeat(32), r2_key: 'backups/sub-b/bkp_account_b_1.bin', status: 'verified', deleted_at: null }],
    ]),
    devices: new Map([
      ['dev-a-1', { id: 'dev-a-1', account_id: 'sub-a', platform: 'android', app_version: '1.0', read_only: 0, created_at: '2026-12-04T08:00:00Z', last_seen_at: '2026-12-04T08:00:00Z', revoked_at: null }],
      ['dev-b-1', { id: 'dev-b-1', account_id: 'sub-b', platform: 'android', app_version: '1.0', read_only: 0, created_at: '2026-12-04T08:00:00Z', last_seen_at: '2026-12-04T08:00:00Z', revoked_at: null }],
    ]),
    audit: [],
  };

  return {
    state,
    prepare(sql) {
      let bound = [];
      const stmt = {
        bind(...args) {
          bound = args;
          return stmt;
        },
        async first() {
          if (sql.includes('FROM accounts WHERE id = ?1')) {
            return state.accounts.get(bound[0]) || null;
          }
          if (sql.includes('FROM backups WHERE id = ?')) {
            const row = state.backups.get(bound[0]);
            return row && !row.deleted_at ? row : null;
          }
          if (sql.includes('FROM sync_devices WHERE id = ?1 AND account_id = ?2')) {
            const d = state.devices.get(bound[0]);
            return d && d.account_id === bound[1] ? d : null;
          }
          if (sql.includes('FROM sync_devices WHERE id = ?1 AND account_id <> ?2')) {
            const d = state.devices.get(bound[0]);
            return d && d.account_id !== bound[1] ? { account_id: d.account_id } : null;
          }
          if (sql.includes('SELECT COUNT(*) AS n FROM sync_devices')) {
            const n = [...state.devices.values()].filter((d) => d.account_id === bound[0] && !d.revoked_at && d.read_only === 0).length;
            return { n };
          }
          if (sql.includes('SELECT COUNT(*) AS total FROM accounts')) return { total: state.accounts.size };
          if (sql.includes("status = 'suspended'")) return { n: 0 };
          if (sql.includes('SELECT COUNT(*) AS total, COALESCE(SUM(bytes), 0)')) {
            const rows = [...state.backups.values()].filter((b) => !b.deleted_at);
            return { total: rows.length, bytes: rows.reduce((s, r) => s + r.bytes, 0), lastAt: '2026-12-04T09:05:00Z' };
          }
          if (sql.includes("status = 'failed'")) return { n: 0 };
          if (sql.includes("status = 'unverified'")) return { n: 0 };
          if (sql.includes('SELECT COUNT(*) AS total FROM versions')) return { total: 0 };
          if (sql.includes('FROM incidents')) return { n: 0 };
          return null;
        },
        async all() {
          if (sql.includes('FROM backups') && sql.includes('account_id = ?')) {
            const rows = [...state.backups.values()].filter((b) => !b.deleted_at && b.account_id === bound[0]);
            return { results: rows };
          }
          if (sql.includes('FROM sync_devices WHERE account_id = ?1')) {
            const rows = [...state.devices.values()].filter((d) => d.account_id === bound[0]);
            return { results: rows };
          }
          if (sql.includes('FROM account_audit WHERE target_account_id = ?1')) {
            const rows = state.audit.filter((a) => a.target_account_id === bound[0]).slice(0, bound[1]);
            return { results: rows };
          }
          if (sql.includes('FROM account_audit ORDER BY')) {
            return { results: state.audit.slice(0, bound[0]) };
          }
          if (sql.includes('FROM accounts a LEFT JOIN entitlements')) {
            return { results: [...state.accounts.values()] };
          }
          if (sql.includes('FROM sync_devices')) {
            return { results: [...state.devices.values()] };
          }
          if (sql.includes('GROUP BY account_id')) {
            return { results: [] };
          }
          return { results: [] };
        },
        async run() {
          if (sql.startsWith('INSERT INTO account_audit')) {
            state.audit.unshift({
              id: bound[0],
              actor_id: bound[1],
              target_account_id: bound[2],
              actor_pseudonym: bound[3],
              target_pseudonym: bound[4],
              action: bound[5],
              route: bound[6],
              detail: bound[7],
              created_at: new Date().toISOString(),
            });
          } else if (sql.startsWith('INSERT INTO sync_devices')) {
            state.devices.set(bound[0], {
              id: bound[0],
              account_id: bound[1],
              platform: bound[2],
              app_version: bound[3],
              read_only: bound[4],
              created_at: new Date().toISOString(),
              last_seen_at: new Date().toISOString(),
              revoked_at: null,
            });
          } else if (sql.startsWith('UPDATE sync_devices SET revoked_at')) {
            const d = state.devices.get(bound[0]);
            if (d && d.account_id === bound[1]) {
              d.revoked_at = new Date().toISOString();
              d.read_only = 1;
            }
          }
          return { meta: { changes: 1 } };
        },
      };
      return stmt;
    },
  };
}

function createMockR2() {
  const objects = new Map([
    ['backups/sub-a/bkp_account_a_1.bin', new TextEncoder().encode('cipher-vault-A')],
    ['backups/sub-b/bkp_account_b_1.bin', new TextEncoder().encode('cipher-vault-B')],
  ]);
  return {
    objects,
    async head(key) {
      const v = objects.get(key);
      return v ? { size: v.byteLength } : null;
    },
    async get(key) {
      const v = objects.get(key);
      return v ? { body: v } : null;
    },
    async put(key, body) {
      objects.set(key, new Uint8Array(body));
    },
  };
}

test('isolamento account A/B: backups, devices e switch solo admin con audit', async () => {
  const secret = 'test-session-secret-0123456789';
  const db = createMockDb();
  const r2 = createMockR2();
  const env = {
    DB: db,
    BACKUPS: r2,
    SESSION_SECRET: secret,
    GOOGLE_CLIENT_ID: 'client-id.apps.googleusercontent.com',
    ADMIN_SUBS: 'sub-admin',
  };

  const now = Math.floor(Date.now() / 1000);
  const tokA = await signSession({ sub: 'sub-a', role: 'user', iat: now, exp: now + 3600, v: 1 }, secret);
  const tokB = await signSession({ sub: 'sub-b', role: 'user', iat: now, exp: now + 3600, v: 1 }, secret);
  const tokAdmin = await signSession({ sub: 'sub-admin', role: 'admin', iat: now, exp: now + 3600, v: 1 }, secret);

  // 1. Account A vede solo i propri backups e non quelli di B
  const listARes = await worker.fetch(new Request('https://api.test/api/my/backups', {
    headers: { authorization: 'Bearer ' + tokA },
  }), env);
  assert.equal(listARes.status, 200);
  const listA = await listARes.json();
  assert.equal(listA.rows.length, 1);
  assert.equal(listA.rows[0].id, 'bkp_account_a_1');

  // 2. Account A non puo' leggere il blob di B ne' impostare X-Account-Scope su B
  const crossBlob = await worker.fetch(new Request('https://api.test/api/my/backups/bkp_account_b_1/blob', {
    headers: { authorization: 'Bearer ' + tokA },
  }), env);
  assert.equal(crossBlob.status, 403);

  const spoofScope = await worker.fetch(new Request('https://api.test/api/my/backups', {
    headers: { authorization: 'Bearer ' + tokA, 'x-account-scope': 'sub-b' },
  }), env);
  assert.equal(spoofScope.status, 403);

  // 3. Devices isolati: A non vede dev-b-1 e non puo' revocarlo
  const devARes = await worker.fetch(new Request('https://api.test/api/my/devices', {
    headers: { authorization: 'Bearer ' + tokA },
  }), env);
  const devA = await devARes.json();
  assert.deepEqual(devA.devices.map((d) => d.id), ['dev-a-1']);

  const revokeBByA = await worker.fetch(new Request('https://api.test/api/my/devices/dev-b-1/revoke', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + tokA },
  }), env);
  assert.equal(revokeBByA.status, 404);

  // 4. Switch solo admin + audit senza PII
  const userSwitch = await worker.fetch(new Request('https://api.test/api/admin/switch', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + tokA, 'content-type': 'application/json' },
    body: JSON.stringify({ accountId: 'sub-b' }),
  }), env);
  assert.equal(userSwitch.status, 403);

  const adminSwitch = await worker.fetch(new Request('https://api.test/api/admin/switch', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + tokAdmin, 'content-type': 'application/json' },
    body: JSON.stringify({ accountId: 'sub-b' }),
  }), env);
  assert.equal(adminSwitch.status, 200);
  const switched = await adminSwitch.json();
  assert.equal(switched.switched, true);
  assert.equal(switched.targetPseudonym, pseudonymFor('sub-b'));

  // 5. Admin in scope sub-b vede solo i backup di B, mentre B conserva la propria sessione
  const scopedMyBackups = await worker.fetch(new Request('https://api.test/api/my/backups', {
    headers: { authorization: 'Bearer ' + tokAdmin, 'x-account-scope': 'sub-b' },
  }), env);
  assert.equal(scopedMyBackups.status, 200);
  const scopedRows = await scopedMyBackups.json();
  assert.deepEqual(scopedRows.rows.map((r) => r.id), ['bkp_account_b_1']);

  const stillB = await worker.fetch(new Request('https://api.test/api/my/backups', {
    headers: { authorization: 'Bearer ' + tokB },
  }), env);
  assert.equal(stillB.status, 200);

  // 6. Audit registrato con soli pseudonimi (zero PII)
  const auditRes = await worker.fetch(new Request('https://api.test/api/admin/audit?accountId=sub-b', {
    headers: { authorization: 'Bearer ' + tokAdmin },
  }), env);
  assert.equal(auditRes.status, 200);
  const auditJson = await auditRes.json();
  assert.equal(auditJson.rows.length, 1);
  assert.equal(auditJson.rows[0].action, 'account_switch');
  assert.equal(auditJson.rows[0].target, pseudonymFor('sub-b'));

  const nonAdminScope = resolveAccountScope({ subject: 'sub-a', role: 'user' }, 'sub-b');
  assert.equal(nonAdminScope.ok, false);
});
