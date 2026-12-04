// Test unit del Worker API (node --test, nessuna rete, nessun Cloudflare).
// Il finto D1 risponde alle stesse query del codice: se cambia una colonna o una condizione, il test
// cade e si riallinea (regola 71).
//
// Esecuzione:  node --test cloud/worker/test
import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { health, stats, maskEmail, verifyGoogleIdToken, panelState } from '../src/index.js';

function rowFor(sql) {
  const q = String(sql);
  if (q.includes('COUNT(*) AS total FROM accounts')) return { total: 3 };
  if (q.includes("status = 'suspended'")) return { n: 1 };
  if (q.includes('SUM(bytes)')) return { total: 5, bytes: 1000, lastAt: '2026-12-01T10:00:00Z' };
  if (q.includes("status = 'failed'")) return { n: 1 };
  if (q.includes("status = 'unverified'")) return { n: 2 };
  if (q.includes('COUNT(*) AS total FROM versions')) return { total: 2 };
  if (q.includes('COUNT(*) AS n FROM incidents')) return { n: 4 };
  return {};
}

function rowsFor(sql) {
  const q = String(sql);
  if (q.includes('LEFT JOIN accounts')) {
    return [{ id: 'b1', email: 'mario.rossi@example.com', created_at: '2026-12-01T10:00:00Z', bytes: 512,
      cipher: 'AES-256-GCM', sha256: 'abcdef0123456789abcdef', status: 'verified' }];
  }
  if (q.includes('SELECT channel')) {
    return [{ channel: 'stable', version: '0.2.0', build: 2, published_at: '2026-12-01T09:00:00Z', min_supported: '0.1.0' }];
  }
  if (q.includes('SELECT id, code')) {
    return [{ id: 'i1', code: 'backup_upload_timeout', severity: 'high', status: 'open', occurrences: 3,
      first_seen_at: '2026-12-01T08:00:00Z', last_seen_at: '2026-12-01T09:30:00Z' }];
  }
  if (q.includes('SELECT id, provider')) {
    return [{ id: 'a1', provider: 'google', email: 'mario.rossi@example.com', status: 'active',
      created_at: '2026-11-01T10:00:00Z', last_seen_at: '2026-12-01T10:00:00Z' }];
  }
  return [];
}

function fakeDb() {
  return {
    prepare(sql) {
      const stmt = {
        bind() { return stmt; },
        async first() { return rowFor(sql); },
        async all() { return { results: rowsFor(sql) }; },
        async run() { return { success: true }; },
      };
      return stmt;
    },
  };
}

function fakeEnv(extra = {}) {
  return {
    DB: fakeDb(),
    BACKUPS: { get: async () => null },
    APP_VERSION: '1.2.3',
    STORAGE_QUOTA_BYTES: '1000',
    ...extra,
  };
}

const req = (path, init = {}) => new Request('https://example.test' + path, init);

test('health: con D1 e R2 il servizio e operativo e dichiara la versione', () => {
  const h = health(fakeEnv());
  assert.equal(h.ok, true);
  assert.equal(h.state, 'operativo');
  assert.equal(h.versione, '1.2.3');
  assert.equal(h.d1, 'collegato');
  assert.equal(h.r2, 'collegato');
  assert.equal(h.authState, 'mancante');
});

test('health: senza binding lo stato e degradato (mai verde)', () => {
  const h = health({});
  assert.equal(h.ok, false);
  assert.equal(h.state, 'degradato');
  assert.equal(h.d1, 'assente');
  assert.equal(h.r2, 'assente');
});

test('maskEmail: nessun indirizzo completo esce dal Worker', () => {
  assert.equal(maskEmail('mario.rossi@example.com'), 'm***@e***.com');
  assert.equal(maskEmail(''), '');
  assert.equal(maskEmail('senza-at'), 's***');
});

test('stats: aggrega i numeri dalle query', async () => {
  const s = await stats(fakeEnv());
  assert.equal(s.ok, true);
  assert.equal(s.accounts.total, 3);
  assert.equal(s.accounts.suspended, 1);
  assert.equal(s.backups.total, 5);
  assert.equal(s.backups.bytes, 1000);
  assert.equal(s.backups.failed24h, 1);
  assert.equal(s.backups.unverified, 2);
  assert.equal(s.versions.total, 2);
  assert.equal(s.incidents.open, 4);
});

test('stats: senza D1 risponde errore esplicito, non zero', async () => {
  const s = await stats({});
  assert.equal(s.ok, false);
  assert.match(String(s.reason), /binding D1/);
});

test('verifyGoogleIdToken: senza configurazione resta fail-closed', async () => {
  const v = await verifyGoogleIdToken('qualsiasi', fakeEnv());
  assert.equal(v.ok, false);
  assert.equal(v.status, 501);
  assert.equal(v.code, 'auth_not_configured');
});

test('gate admin: 501 senza configurazione, 401 senza token, 501 con token ma auth non cablata', async () => {
  const r1 = await worker.fetch(req('/api/accounts'), {});
  assert.equal(r1.status, 501);
  assert.equal((await r1.json()).code, 'admin_gate_not_configured');

  const env = fakeEnv({ GOOGLE_CLIENT_ID: 'client-id.test', ADMIN_SUBS: 'sub-1' });
  const r2 = await worker.fetch(req('/api/accounts'), env);
  assert.equal(r2.status, 401);
  assert.equal((await r2.json()).code, 'missing_token');

  const r3 = await worker.fetch(req('/api/accounts', { headers: { authorization: 'Bearer finto' } }), env);
  assert.equal(r3.status, 401);
  assert.equal((await r3.json()).code, 'invalid_token');
});

test('gate admin: vale anche per /api/state e /api/backups', async () => {
  for (const path of ['/api/state', '/api/backups']) {
    const res = await worker.fetch(req(path), {});
    assert.equal(res.status, 501, path);
  }
});

test('panelState: compone le sezioni del pannello con email mascherata e hash ridotto', async () => {
  const st = await panelState(fakeEnv());
  assert.equal(st.ok, true);
  assert.equal(st.sections.length, 11);
  const ids = st.sections.map((s) => s.id);
  for (const id of ['service', 'storage', 'activity', 'tracking', 'accounts', 'backups', 'backupPolicy', 'versions', 'incidents', 'incidentPolicy', 'cleaner']) {
    assert.ok(ids.includes(id), id);
  }
  const tracking = st.sections.find((s) => s.id === 'tracking');
  assert.equal(tracking.status, 'ok');
  assert.equal(tracking.data.calls, 0);
  assert.equal(tracking.data.messages, 0);
  const accounts = st.sections.find((s) => s.id === 'accounts');
  assert.equal(accounts.status, 'ok');
  assert.ok(accounts.data.rows.every((r) => !String(r.account).includes('@example.com')));
  const backups = st.sections.find((s) => s.id === 'backups');
  assert.ok(!String(backups.data.rows[0].sha256).includes('abcdef0123456789abcdef'));
  assert.equal(st.summary.authConfigured, false);
});

test('panelState: quota assente -> storage dichiara il motivo invece di un numero', async () => {
  const st = await panelState(fakeEnv({ STORAGE_QUOTA_BYTES: '' }));
  assert.equal(st.ok, true);
  const storage = st.sections.find((s) => s.id === 'storage');
  assert.equal(storage.data.usedPct, null);
  assert.match(String(storage.reason), /quota non dichiarata/);
});

test('router: health pubblico, 404 sui percorsi ignoti, 405 sulle scritture', async () => {
  const ok = await worker.fetch(req('/api/health'), fakeEnv());
  assert.equal(ok.status, 200);
  assert.equal((await ok.json()).product, 'testimone');

  const nf = await worker.fetch(req('/api/ignoto'), fakeEnv());
  assert.equal(nf.status, 404);

  const m = await worker.fetch(req('/api/stats', { method: 'POST' }), fakeEnv());
  assert.equal(m.status, 405);
});

// --- Verifica REALE del token Google (chiavi generate nel test, JWKS finto, nessuna rete) ---
import crypto from 'node:crypto';

const { privateKey, publicKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
const publicJwk = { ...publicKey.export({ format: 'jwk' }), kid: 'test-kid', alg: 'RS256', use: 'sig' };

function makeToken(claims, kid = 'test-kid') {
  const enc = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
  const head = enc({ alg: 'RS256', kid, typ: 'JWT' });
  const body = enc(claims);
  const sig = crypto.sign('RSA-SHA256', Buffer.from(head + '.' + body), privateKey).toString('base64url');
  return head + '.' + body + '.' + sig;
}

function stubJwks() {
  const original = globalThis.fetch;
  globalThis.fetch = async (url) => {
    // Il Worker chiede il JWKS all'URL dichiarato: qui si risponde sempre con la chiave di test.
    return new Response(JSON.stringify({ keys: [publicJwk] }), {
      status: 200,
      headers: { 'content-type': 'application/json' },
    });
  };
  return () => { globalThis.fetch = original; };
}

const authEnv = (extra = {}) => fakeEnv({
  GOOGLE_CLIENT_ID: 'client-id.test',
  GOOGLE_JWKS_URL: 'https://jwks.test/certs',
  SESSION_SECRET: 'segreto-di-test',
  ADMIN_SUBS: 'sub-admin',
  ...extra,
});

const baseClaims = () => ({
  iss: 'https://accounts.google.com',
  aud: 'client-id.test',
  sub: 'sub-admin',
  email: 'titolare@example.test',
  iat: Math.floor(Date.now() / 1000),
  exp: Math.floor(Date.now() / 1000) + 600,
});

test('token Google valido: firma, issuer e audience verificate', async () => {
  const restore = stubJwks();
  try {
    const v = await verifyGoogleIdToken(makeToken(baseClaims()), authEnv());
    assert.equal(v.ok, true);
    assert.equal(v.subject, 'sub-admin');
    assert.equal(v.email, 'titolare@example.test');
  } finally { restore(); }
});

test('token con audience sbagliata: rifiutato', async () => {
  const restore = stubJwks();
  try {
    const v = await verifyGoogleIdToken(makeToken({ ...baseClaims(), aud: 'altro-client' }), authEnv());
    assert.equal(v.ok, false);
    assert.equal(v.code, 'invalid_audience');
  } finally { restore(); }
});

test('token scaduto e firma manomessa: rifiutati', async () => {
  const restore = stubJwks();
  try {
    const expired = await verifyGoogleIdToken(makeToken({ ...baseClaims(), exp: 1 }), authEnv());
    assert.equal(expired.code, 'expired');
    const good = makeToken(baseClaims());
    const tampered = good.slice(0, -4) + 'AAAA';
    const bad = await verifyGoogleIdToken(tampered, authEnv());
    assert.equal(bad.ok, false);
    assert.equal(bad.code, 'invalid_signature');
  } finally { restore(); }
});

test('authGoogle: emette sessione admin e il gate la accetta', async () => {
  const restore = stubJwks();
  try {
    const login = await worker.fetch(req('/api/auth/google', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ id_token: makeToken(baseClaims()) }),
    }), authEnv());
    assert.equal(login.status, 200);
    const body = await login.json();
    assert.equal(body.ok, true);
    assert.equal(body.role, 'admin');
    assert.equal(body.email_masked, 't***@e***.test');

    const list = await worker.fetch(req('/api/accounts', {
      headers: { authorization: 'Bearer ' + body.session },
    }), authEnv());
    assert.equal(list.status, 200);
  } finally { restore(); }
});

test('sessione utente non admin: 403 sul gate', async () => {
  const { signSession } = await import('../src/index.js');
  const now = Math.floor(Date.now() / 1000);
  const session = await signSession({ sub: 'sub-utente', role: 'user', iat: now, exp: now + 600, v: 1 }, 'segreto-di-test');
  const res = await worker.fetch(req('/api/accounts', { headers: { authorization: 'Bearer ' + session } }), authEnv());
  assert.equal(res.status, 403);
  assert.equal((await res.json()).code, 'not_admin');
});
