// Test dei backup (node --test, nessuna rete, nessun Cloudflare).
// Fake R2 e fake D1 in memoria: se cambia una query o una condizione, il test cade.
import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { backupPut, backupBlob, daysList, signSession } from '../src/index.js';

const SECRET = 'segreto-di-test';

class FakeR2 {
  constructor() { this.map = new Map(); }
  async put(key, body) { this.map.set(key, new Uint8Array(body)); }
  async head(key) {
    const v = this.map.get(key);
    return v ? { size: v.byteLength } : null;
  }
  async get(key, opts) {
    const v = this.map.get(key);
    if (!v) return null;
    if (opts && opts.range) {
      const { offset, length } = opts.range;
      return { body: v.slice(offset, offset + length), size: v.byteLength };
    }
    return { body: v, size: v.byteLength };
  }
}

/** D1 in memoria: le stesse query del Worker, nessuna magia. */
class FakeDb {
  constructor(rows = []) {
    this.rows = new Map(rows.map((r) => [r.id, { ...r }]));
  }
  prepare(sql) {
    const db = this;
    const text = String(sql);
    const stmt = {
      args: [],
      bind(...args) { this.args = args; return this; },
      async first() {
        if (text.includes('SELECT * FROM backups')) return db.rows.get(this.args[0]) || null;
        return null;
      },
      async run() {
        if (text.startsWith('INSERT INTO backups')) {
          const [id, accountId, bytes, cipher, sha] = this.args;
          db.rows.set(id, {
            id, account_id: accountId, bytes, cipher, sha256: sha || null,
            created_at: '2026-12-02T10:00:00Z', status: 'unverified', r2_key: null,
          });
          return { success: true };
        }
        if (text.includes('UPDATE backups SET bytes') && text.includes('r2_key')) {
          const [bytes, sha, key, id] = this.args;
          const row = db.rows.get(id);
          if (row) {
            row.bytes = bytes;
            row.sha256 = sha || row.sha256;
            row.r2_key = key;
            row.status = 'verified';
          }
          return { success: true };
        }
        if (text.includes('UPDATE backups SET bytes = ?')) {
          const [bytes, cipher, sha, id] = this.args;
          const row = db.rows.get(id);
          if (row) {
            row.bytes = bytes;
            row.cipher = cipher;
            if (sha) row.sha256 = sha;
          }
          return { success: true };
        }
        return { success: true };
      },
      async all() {
        if (text.includes('FROM backups') && text.includes('account_id = ?') && text.includes('ORDER BY created_at DESC')) {
          const filter = this.args[0];
          const rows = [...db.rows.values()]
            .filter((row) => !row.deleted_at && row.account_id === filter)
            .sort((a, b) => String(b.created_at).localeCompare(String(a.created_at)))
            .map((row) => ({ id: row.id, created_at: row.created_at, bytes: row.bytes, status: row.status }));
          return { results: rows };
        }
        if (text.includes('substr(created_at')) {
          const filter = text.includes('account_id = ?') ? this.args[0] : null;
          const byDay = new Map();
          for (const row of db.rows.values()) {
            if (row.deleted_at) continue;
            if (filter && row.account_id !== filter) continue;
            const day = String(row.created_at).slice(0, 10);
            const entry = byDay.get(day) || { day, count: 0, bytes: 0 };
            entry.count += 1;
            entry.bytes += Number(row.bytes || 0);
            byDay.set(day, entry);
          }
          return { results: [...byDay.values()].sort((a, b) => b.day.localeCompare(a.day)) };
        }
        return { results: [] };
      },
    };
    return stmt;
  }
}

function envWith(rows = []) {
  return {
    BACKUPS: new FakeR2(),
    DB: new FakeDb(rows),
    SESSION_SECRET: SECRET,
  };
}

function request(body, headers = {}, method = 'PUT') {
  return {
    method,
    headers: new Headers(headers),
    async arrayBuffer() {
      const bytes = body instanceof Uint8Array ? body : new Uint8Array(body);
      return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
    },
    async json() { return JSON.parse(Buffer.from(body).toString('utf8')); },
  };
}

function http(path, options = {}) {
  return new Request('https://testimone.test' + path, options);
}

async function sessionFor(subject, role = 'user') {
  const now = Math.floor(Date.now() / 1000);
  return signSession({ sub: subject, role, iat: now, exp: now + 600, v: 1 }, SECRET);
}

test('PUT salva il ciphertext e aggiorna i byte', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1', r2_key: null }]);
  const bytes = new Uint8Array([1, 2, 3, 4, 5]);
  const r = await backupPut(request(bytes, { 'x-backup-sha256': 'ABC123' }), env, 'b1');
  assert.equal(r.ok, true);
  assert.equal(r.body.bytes, 5);
  assert.equal(r.body.sha256, 'abc123');
  assert.equal(env.BACKUPS.map.size, 1);
  assert.equal(env.DB.rows.get('b1').status, 'verified');
});

test('PUT rifiuta un corpo vuoto senza toccare R2', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1', r2_key: null }]);
  const r = await backupPut(request(new Uint8Array(0)), env, 'b1');
  assert.equal(r.ok, false);
  assert.equal(r.status, 400);
  assert.equal(env.BACKUPS.map.size, 0);
});

test('PUT su backup inesistente risponde 404', async () => {
  const env = envWith();
  const r = await backupPut(request(new Uint8Array([1])), env, 'nope');
  assert.equal(r.ok, false);
  assert.equal(r.status, 404);
});

test('GET senza Range risponde 200 con la lunghezza', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1' }]);
  await backupPut(request(new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8])), env, 'b1');
  const r = await backupBlob(request(new Uint8Array(0)), env, 'b1');
  assert.equal(r.ok, true);
  assert.equal(r.status, 200);
  assert.equal(r.headers['content-length'], '8');
});

test('GET con Range risponde 206 e Content-Range', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1' }]);
  await backupPut(request(new Uint8Array([0, 1, 2, 3, 4, 5, 6, 7, 8, 9])), env, 'b1');
  const r = await backupBlob(request(new Uint8Array(0), { range: 'bytes=2-5' }), env, 'b1');
  assert.equal(r.ok, true);
  assert.equal(r.status, 206);
  assert.equal(r.headers['content-range'], 'bytes 2-5/10');
  assert.equal(r.headers['content-length'], '4');
});

test('GET con suffisso bytes=-4 restituisce la coda', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1' }]);
  await backupPut(request(new Uint8Array([0, 1, 2, 3, 4, 5, 6, 7, 8, 9])), env, 'b1');
  const r = await backupBlob(request(new Uint8Array(0), { range: 'bytes=-4' }), env, 'b1');
  assert.equal(r.status, 206);
  assert.equal(r.headers['content-range'], 'bytes 6-9/10');
});

test('Range malformato risponde 400', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1' }]);
  await backupPut(request(new Uint8Array([1, 2, 3])), env, 'b1');
  const r = await backupBlob(request(new Uint8Array(0), { range: 'bytes=abc' }), env, 'b1');
  assert.equal(r.ok, false);
  assert.equal(r.status, 400);
});

test('Range oltre la fine risponde 416 con la dimensione', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1' }]);
  await backupPut(request(new Uint8Array([1, 2, 3])), env, 'b1');
  const r = await backupBlob(request(new Uint8Array(0), { range: 'bytes=99-120' }), env, 'b1');
  assert.equal(r.ok, false);
  assert.equal(r.status, 416);
  assert.equal(r.headers['content-range'], 'bytes */3');
});

test('GET su ciphertext assente risponde 404', async () => {
  const env = envWith([{ id: 'b1', account_id: 'acc1' }]);
  const r = await backupBlob(request(new Uint8Array(0)), env, 'b1');
  assert.equal(r.ok, false);
  assert.equal(r.status, 404);
});

test('i giorni tornano aggregati e filtrabili per account', async () => {
  const env = envWith([
    { id: 'b1', account_id: 'acc1', bytes: 1024, created_at: '2026-12-02T10:00:00Z' },
    { id: 'b2', account_id: 'acc1', bytes: 1024, created_at: '2026-12-02T11:00:00Z' },
    { id: 'b3', account_id: 'acc2', bytes: 999, created_at: '2026-12-01T09:00:00Z' },
  ]);
  const all = await daysList(env);
  assert.deepEqual(all.days, [
    { day: '2026-12-02', count: 2, bytes: 2048 },
    { day: '2026-12-01', count: 1, bytes: 999 },
  ]);
  const mine = await daysList(env, 'acc1');
  assert.deepEqual(mine.days, [{ day: '2026-12-02', count: 2, bytes: 2048 }]);
});

test('POST /api/backups crea la riga del proprietario, idempotente', async () => {
  const env = envWith();
  const session = await sessionFor('sub-mario');
  const body = JSON.stringify({ id: 'snap-20261202-aaaa', bytes: 1200, cipher: 'AES-256-GCM', sha256: 'ab'.repeat(32) });

  const first = await worker.fetch(http('/api/backups', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + session, 'content-type': 'application/json' },
    body,
  }), env);
  assert.equal(first.status, 201);
  assert.equal((await first.json()).created, true);
  assert.equal(env.DB.rows.get('snap-20261202-aaaa').account_id, 'sub-mario');

  const again = await worker.fetch(http('/api/backups', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + session, 'content-type': 'application/json' },
    body,
  }), env);
  assert.equal(again.status, 200);
  assert.equal((await again.json()).created, false);
});

test('POST /api/backups rifiuta un id gia usato da un altro account', async () => {
  const env = envWith([{ id: 'snap-condiviso', account_id: 'altro', bytes: 1 }]);
  const session = await sessionFor('sub-mario');
  const res = await worker.fetch(http('/api/backups', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + session, 'content-type': 'application/json' },
    body: JSON.stringify({ id: 'snap-condiviso', bytes: 10 }),
  }), env);
  assert.equal(res.status, 409);
  assert.equal((await res.json()).code, 'backup_exists');
});

test('POST /api/backups valida id e bytes', async () => {
  const env = envWith();
  const session = await sessionFor('sub-mario');
  const bad = await worker.fetch(http('/api/backups', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + session, 'content-type': 'application/json' },
    body: JSON.stringify({ id: 'x', bytes: 10 }),
  }), env);
  assert.equal(bad.status, 400);
  const negative = await worker.fetch(http('/api/backups', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + session, 'content-type': 'application/json' },
    body: JSON.stringify({ id: 'snap-valido-1', bytes: -5 }),
  }), env);
  assert.equal(negative.status, 400);
});

test('POST /api/backups senza token risponde 401', async () => {
  const env = envWith();
  const res = await worker.fetch(http('/api/backups', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ id: 'snap-senza-token', bytes: 1 }),
  }), env);
  assert.equal(res.status, 401);
});

test('PUT/GET blob: il proprietario passa, un altro account no', async () => {
  const env = envWith([{ id: 'snap-mario-1', account_id: 'sub-mario', r2_key: null }]);
  const mario = await sessionFor('sub-mario');
  const anna = await sessionFor('sub-anna');

  const put = await worker.fetch(http('/api/backups/snap-mario-1/blob', {
    method: 'PUT',
    headers: { authorization: 'Bearer ' + mario, 'x-backup-sha256': 'aa' },
    body: new Uint8Array([1, 2, 3]),
  }), env);
  assert.equal(put.status, 200);

  const get = await worker.fetch(http('/api/backups/snap-mario-1/blob', {
    headers: { authorization: 'Bearer ' + mario },
  }), env);
  assert.equal(get.status, 200);

  const denied = await worker.fetch(http('/api/backups/snap-mario-1/blob', {
    headers: { authorization: 'Bearer ' + anna },
  }), env);
  assert.equal(denied.status, 403);
  assert.equal((await denied.json()).code, 'not_owner');

  const putDenied = await worker.fetch(http('/api/backups/snap-mario-1/blob', {
    method: 'PUT',
    headers: { authorization: 'Bearer ' + anna },
    body: new Uint8Array([9]),
  }), env);
  assert.equal(putDenied.status, 403);
});

test('GET /api/days: l\'utente vede solo i suoi giorni, l\'admin tutti', async () => {
  const env = envWith([
    { id: 'd1', account_id: 'sub-mario', bytes: 10, created_at: '2026-12-02T10:00:00Z' },
    { id: 'd2', account_id: 'sub-anna', bytes: 20, created_at: '2026-12-01T10:00:00Z' },
  ]);
  const mario = await sessionFor('sub-mario');
  const admin = await sessionFor('sub-admin', 'admin');

  const mine = await worker.fetch(http('/api/days', { headers: { authorization: 'Bearer ' + mario } }), env);
  assert.equal(mine.status, 200);
  const mineBody = await mine.json();
  assert.deepEqual(mineBody.days.map((d) => d.day), ['2026-12-02']);

  const all = await worker.fetch(http('/api/days', { headers: { authorization: 'Bearer ' + admin } }), env);
  const allBody = await all.json();
  assert.deepEqual(allBody.days.map((d) => d.day), ['2026-12-02', '2026-12-01']);
});

test('GET /api/my/backups: solo i miei, con la sessione owner', async () => {
  const env = envWith([
    { id: 'k-aaaa', account_id: 'owner-1', bytes: 98, created_at: '2026-12-02T10:00:00Z' },
    { id: 'm-bbbb', account_id: 'owner-1', bytes: 700, created_at: '2026-12-02T11:00:00Z' },
    { id: 'm-cccc', account_id: 'owner-2', bytes: 800, created_at: '2026-12-02T12:00:00Z' },
  ]);
  const token = await sessionFor('owner-1');
  const res = await worker.fetch(http('/api/my/backups', {
    method: 'GET',
    headers: { authorization: 'Bearer ' + token },
  }), env);
  const body = await res.json();
  assert.equal(res.status, 200);
  assert.equal(body.rows.length, 2);
  assert.deepEqual(body.rows.map((r) => r.id), ['m-bbbb', 'k-aaaa']);
});

test('GET /api/my/backups senza token risponde 401', async () => {
  const res = await worker.fetch(http('/api/my/backups', { method: 'GET' }), envWith());
  assert.equal(res.status, 401);
});
