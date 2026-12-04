import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { signSession } from '../src/index.js';
import { buildSharePayload, generateReferralCode } from '../src/referral.js';

function createMockDb() {
  const codes = new Map();
  return {
    DB: {
      prepare(sql) {
        const norm = sql.replace(/\s+/g, ' ').trim();
        return {
          bind(...params) {
            return {
              async first() {
                if (norm.startsWith('SELECT account_id, code, created_at FROM referral_codes WHERE account_id =')) {
                  return codes.get(params[0]) || null;
                }
                return null;
              },
              async run() {
                if (norm.startsWith('INSERT OR IGNORE INTO referral_codes')) {
                  const [accountId, code, createdAt] = params;
                  if (!codes.has(accountId)) {
                    codes.set(accountId, { account_id: accountId, code, created_at: createdAt });
                  }
                }
                return { meta: { changes: 1 } };
              },
            };
          },
        };
      },
    },
  };
}

async function authHeaders(sub, role = 'user', extra = {}) {
  const now = Math.floor(Date.now() / 1000);
  const token = await signSession(
    { sub, role, iat: now, exp: now + 3600, v: 1 },
    'test-session-secret-32-chars-minimum!!',
  );
  return {
    authorization: `Bearer ${token}`,
    'content-type': 'application/json',
    ...extra,
  };
}

test('buildSharePayload rimuove PII (email/telefono) e non effettua invii', () => {
  const code = generateReferralCode('user_alice');
  const res = buildSharePayload({
    origin: 'https://testimone.pages.dev',
    code,
    title: 'Invito da mario.rossi@example.com',
    text: 'Scrivimi al +39 333 1234567 o mario.rossi@example.com per attivare',
  });
  assert.equal(res.ok, true);
  assert.equal(res.body.sent, false);
  assert.equal(res.body.manualActionRequired, true);
  assert.equal(res.body.payload.url, `https://testimone.pages.dev/?ref=${code}`);
  assert.equal(res.body.payload.title.includes('@'), false);
  assert.equal(res.body.payload.text.includes('@'), false);
  assert.equal(res.body.payload.text.includes('333 1234567'), false);
  assert.equal(res.body.targets.length, 4);
});

test('POST /api/share/prepare: 401 anonimo, 403 non proprietario, 200 proprietario senza chiamate esterne', async () => {
  const db = createMockDb();
  const env = {
    DB: db.DB,
    SESSION_SECRET: 'test-session-secret-32-chars-minimum!!',
    GOOGLE_CLIENT_ID: 'test-google-client-id',
    PANEL_ORIGIN: 'https://testimone.pages.dev',
  };

  let externalFetchCalls = 0;
  const origFetch = globalThis.fetch;
  globalThis.fetch = async () => {
    externalFetchCalls++;
    throw new Error('nessuna chiamata di rete consentita durante /api/share/prepare');
  };

  try {
    const anon = await worker.fetch(
      new Request('https://testimone.pages.dev/api/share/prepare', { method: 'POST' }),
      env,
    );
    assert.equal(anon.status, 401);

    const forbidden = await worker.fetch(
      new Request('https://testimone.pages.dev/api/share/prepare', {
        method: 'POST',
        headers: await authHeaders('user_bob', 'user', { 'x-account-scope': 'user_alice' }),
        body: JSON.stringify({ channel: 'whatsapp' }),
      }),
      env,
    );
    assert.equal(forbidden.status, 403);

    const okRes = await worker.fetch(
      new Request('https://testimone.pages.dev/api/share/prepare', {
        method: 'POST',
        headers: await authHeaders('user_alice'),
        body: JSON.stringify({
          channel: 'whatsapp',
          text: 'Contattami a alice@example.com per usare il codice',
        }),
      }),
      env,
    );
    assert.equal(okRes.status, 200);
    const body = await okRes.json();
    assert.equal(body.ok, true);
    assert.equal(body.sent, false);
    assert.equal(body.targets.length, 1);
    assert.equal(body.targets[0].id, 'whatsapp');
    assert.equal(body.payload.text.includes('alice@example.com'), false);
    assert.equal(externalFetchCalls, 0);
  } finally {
    globalThis.fetch = origFetch;
  }
});

