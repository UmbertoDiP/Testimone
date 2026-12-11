import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { signSession } from '../src/index.js';

function makeScopedEnv() {
  const backups = [
    { id: 'b-own-0001', account_id: 'u-1', created_at: '2026-12-03 10:00:00', bytes: 100, status: 'verified', cipher: 'AES-256-GCM', sha256: 'aa', r2_key: 'backups/u-1/b-own-0001.bin', email: 'u1@example.com' },
    { id: 'b-oth-0002', account_id: 'u-2', created_at: '2026-12-03 11:00:00', bytes: 500, status: 'verified', cipher: 'AES-256-GCM', sha256: 'bb', r2_key: 'backups/u-2/b-oth-0002.bin', email: 'u2@example.com' },
  ];
  const r2 = new Map([
    ['backups/u-1/b-own-0001.bin', new Uint8Array([1, 2, 3, 4])],
    ['backups/u-2/b-oth-0002.bin', new Uint8Array([9, 9, 9, 9])],
  ]);
  const db = {
    prepare(sql) {
      let args = [];
      const stmt = {
        bind(...a) { args = a; return stmt; },
        async first() {
          if (sql.includes('SUM(bytes)')) {
            const own = backups.filter((b) => b.account_id === args[0]);
            return { total: own.length, bytes: own.reduce((s, b) => s + b.bytes, 0), lastAt: own[0]?.created_at || null };
          }
          return {};
        },
        async all() {
          if (sql.includes('FROM backups b LEFT JOIN accounts')) {
            const own = backups.filter((b) => b.account_id === args[0]);
            return { results: own };
          }
          if (sql.includes('FROM backups')) {
            const own = backups.filter((b) => b.account_id === args[0]);
            return { results: own };
          }
          return { results: [] };
        },
      };
      return stmt;
    },
  };
  return {
    DB: db,
    BACKUPS: {
      async get(key) {
        const data = r2.get(key);
        return data ? { arrayBuffer: async () => data.buffer } : null;
      },
    },
    SESSION_SECRET: 'scoped-secret-123',
    GOOGLE_CLIENT_ID: 'cid',
  };
}

test('GET /api/my/state e owner-scoped e non espone accounts/incidents globali', async () => {
  const env = makeScopedEnv();
  const exp = Math.floor(Date.now() / 1000) + 3600;
  const token = await signSession({ sub: 'u-1', role: 'user', exp }, env.SESSION_SECRET);

  const res = await worker.fetch(new Request('https://api.test/api/my/state', {
    headers: { authorization: 'Bearer ' + token },
  }), env);
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.ok, true);
  assert.equal(body.scope, 'my');
  assert.equal(body.summary.backupsTotal, 1);
  const ids = body.sections.map((s) => s.id);
  assert.equal(ids.includes('accounts'), false);
  assert.equal(ids.includes('incidents'), false);
  assert.equal(ids.includes('devices'), true);
  // Le registrazioni sincronizzate dal telefono devono avere una sezione propria: se la fonte
  // manca la sezione dice il motivo, ma non deve mai sparire dal pannello.
  assert.equal(ids.includes('recordingsSync'), true);
  const rec = body.sections.find((s) => s.id === 'recordingsSync');
  assert.equal(Array.isArray(rec.data?.rows ?? rec.data?.righe ?? []), true);
});

test('GET /api/my/export restituisce ZIP con solo i backup del proprietario', async () => {
  const env = makeScopedEnv();
  const exp = Math.floor(Date.now() / 1000) + 3600;
  const token = await signSession({ sub: 'u-1', role: 'user', exp }, env.SESSION_SECRET);

  const res = await worker.fetch(new Request('https://api.test/api/my/export?from=2026-12-01&to=2026-12-31', {
    headers: { authorization: 'Bearer ' + token },
  }), env);
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('content-type'), 'application/zip');
  const text = new TextDecoder('latin1').decode(new Uint8Array(await res.arrayBuffer()));
  assert.equal(text.includes('b-own-0001'), true);
  assert.equal(text.includes('b-oth-0002'), false);
});

