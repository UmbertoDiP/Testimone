// Test dell'export periodo (node --test, nessuna rete, nessun Cloudflare).
// Fake D1 + fake R2 in memoria: se cambia la query, il contratto ZIP o il manifest, il test cade.
//
// Esecuzione:  node --test cloud/worker/test/export.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { signSession } from '../src/index.js';
import { panelExport, zipStore, crc32 } from '../src/export.js';

const SECRET = 'segreto-di-test';
const enc = new TextEncoder();

class FakeDb {
  constructor(rows = []) { this.rows = rows; }
  prepare(sql) {
    const db = this;
    const text = String(sql);
    const stmt = {
      args: [],
      bind(...args) { this.args = args; return this; },
      async all() {
        if (text.includes('FROM backups b LEFT JOIN accounts')) {
          const [from, to] = this.args;
          const rows = db.rows
            .filter((r) => {
              const day = String(r.created_at).slice(0, 10);
              return day >= from && day <= to;
            })
            .sort((a, b) => String(a.created_at).localeCompare(String(b.created_at)));
          return { results: rows };
        }
        return { results: [] };
      },
      async first() { return null; },
      async run() { return { success: true }; },
    };
    return stmt;
  }
}

class FakeR2 {
  constructor(map = {}) { this.map = new Map(Object.entries(map)); }
  async get(key) {
    if (!this.map.has(key)) return null;
    const bytes = this.map.get(key);
    return { arrayBuffer: async () => bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) };
  }
}

function rows() {
  return [
    { id: 'bkp-1', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-03T10:00:00Z',
      bytes: 11, sha256: 'aa'.repeat(32), cipher: 'AES-256-GCM', r2_key: 'backups/acc-1/bkp-1.bin', status: 'verified' },
    { id: 'bkp-2', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-04T09:00:00Z',
      bytes: 5, sha256: 'bb'.repeat(32), cipher: 'AES-256-GCM', r2_key: null, status: 'verified' },
    { id: 'bkp-fuori', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-11-01T09:00:00Z',
      bytes: 3, sha256: null, cipher: 'AES-256-GCM', r2_key: null, status: 'verified' },
  ];
}

function env(extra = {}) {
  return {
    DB: new FakeDb(rows()),
    BACKUPS: new FakeR2({
      'backups/acc-1/bkp-1.bin': enc.encode('CIPHERTEXT1'),
    }),
    SESSION_SECRET: SECRET,
    GOOGLE_CLIENT_ID: 'client-id.test',
    ADMIN_SUBS: 'sub-admin',
    ...extra,
  };
}

function http(path, options = {}) { return new Request('https://testimone.test' + path, options); }

async function adminSession() {
  const now = Math.floor(Date.now() / 1000);
  return signSession({ sub: 'sub-admin', role: 'admin', iat: now, exp: now + 600, v: 1 }, SECRET);
}

test('crc32: valore standard di riferimento', () => {
  assert.equal(crc32(enc.encode('123456789')), 0xCBF43926);
  assert.equal(crc32(new Uint8Array(0)), 0);
});

test('zipStore: archivio valido con firma locale, centrale e EOCD', () => {
  const zip = zipStore([{ name: 'a.txt', data: enc.encode('hello') }], new Date(2026, 11, 3, 10, 0, 0));
  // Local header
  assert.equal(zip[0], 0x50); assert.equal(zip[1], 0x4b); assert.equal(zip[2], 0x03); assert.equal(zip[3], 0x04);
  // End of central directory (ultimi 22 byte)
  const eocd = zip.slice(zip.length - 22);
  assert.equal(eocd[0], 0x50); assert.equal(eocd[1], 0x4b); assert.equal(eocd[2], 0x05); assert.equal(eocd[3], 0x06);
  // Il contenuto e' in chiaro (store): il nome e i byte sono cercabili.
  const text = Buffer.from(zip).toString('latin1');
  assert.ok(text.includes('a.txt'));
  assert.ok(text.includes('hello'));
});

test('panelExport: ZIP dei soli backup nell intervallo + manifest con hash e email mascherata', async () => {
  const r = await panelExport(env(), { from: '2026-12-03', to: '2026-12-04' });
  assert.equal(r.ok, true);
  assert.equal(r.status, 200);
  assert.equal(r.headers['content-type'], 'application/zip');
  assert.match(r.headers['content-disposition'], /testimone-backup-2026-12-03_2026-12-04\.zip/);
  const text = Buffer.from(r.raw).toString('latin1');
  assert.ok(text.includes('manifest.json'));
  assert.ok(text.includes('backups/bkp-1.bin'));
  assert.ok(text.includes('CIPHERTEXT1'));
  // bkp-2 non ha un blob in R2: il manifest lo dichiara mancante, ma il resto dell archivio si costruisce.
  assert.ok(text.includes('"status": "missing"'));
  assert.ok(!text.includes('backups/bkp-2.bin'));
  // nessuna email in chiaro
  assert.ok(!text.includes('mario.rossi@example.com'));
  assert.ok(text.includes('m***@e***.com'));
  // bkp-fuori (novembre) non entra nell intervallo
  assert.ok(!text.includes('bkp-fuori'));
});

test('panelExport: intervallo non valido -> 400', async () => {
  const a = await panelExport(env(), { from: '2026-12-04', to: '2026-12-03' });
  assert.equal(a.ok, false);
  assert.equal(a.status, 400);
  assert.equal(a.code, 'invalid_range');
  const b = await panelExport(env(), { from: 'x', to: '2026-12-03' });
  assert.equal(b.status, 400);
});

test('panelExport: binding R2 o D1 assente -> 503 onesto', async () => {
  const noR2 = await panelExport({ DB: new FakeDb([]) }, { from: '2026-12-01', to: '2026-12-31' });
  assert.equal(noR2.status, 503);
  assert.equal(noR2.code, 'r2_missing');
  const noDb = await panelExport({ BACKUPS: new FakeR2({}) }, { from: '2026-12-01', to: '2026-12-31' });
  assert.equal(noDb.status, 503);
  assert.equal(noDb.code, 'db_missing');
});

test('panelExport: tetto byte -> gli eccessi sono dichiarati skipped_over_limit', async () => {
  const r = await panelExport(env({ EXPORT_MAX_BYTES: '8' }), { from: '2026-12-03', to: '2026-12-04' });
  assert.equal(r.ok, true);
  const text = Buffer.from(r.raw).toString('latin1');
  assert.ok(text.includes('skipped_over_limit'));
});

test('route /api/export: senza gate configurato risponde 501 (fail-closed)', async () => {
  const res = await worker.fetch(http('/api/export?from=2026-12-01&to=2026-12-31'), {});
  assert.equal(res.status, 501);
  assert.equal((await res.json()).code, 'admin_gate_not_configured');
});

test('route /api/export: admin riceve lo ZIP, anonimo 401', async () => {
  const envx = env();
  const token = await adminSession();
  const ok = await worker.fetch(http('/api/export?from=2026-12-03&to=2026-12-03', {
    headers: { authorization: 'Bearer ' + token },
  }), envx);
  assert.equal(ok.status, 200);
  assert.equal(ok.headers.get('content-type'), 'application/zip');
  const bytes = new Uint8Array(await ok.arrayBuffer());
  assert.equal(bytes[0], 0x50); assert.equal(bytes[1], 0x4b);

  const anon = await worker.fetch(http('/api/export?from=2026-12-03&to=2026-12-03'), envx);
  assert.equal(anon.status, 401);
});
