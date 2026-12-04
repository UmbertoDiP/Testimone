// Test dell'export periodo (node --test, nessuna rete, nessun Cloudflare).
// Fake D1 + fake R2 in memoria: se cambia la query, il contratto ZIP o il manifest, il test cade.
//
// Esecuzione:  node --test cloud/worker/test/export.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import worker, { signSession } from '../src/index.js';
import { panelExport, myExport, zipStore, crc32, normalizeExportFilter, matchesExportFilter } from '../src/export.js';

const SECRET = 'segreto-di-test';
const enc = new TextEncoder();
const dec = new TextDecoder();

function sha256(bytes) {
  return crypto.createHash('sha256').update(bytes).digest('hex');
}

function parseZip(raw) {
  const bytes = raw instanceof Uint8Array ? raw : new Uint8Array(raw);
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const out = [];
  let offset = 0;
  while (offset + 30 <= bytes.length) {
    const sig = view.getUint32(offset, true);
    if (sig !== 0x04034b50) break;
    const compSize = view.getUint32(offset + 18, true);
    const nameLen = view.getUint16(offset + 26, true);
    const extraLen = view.getUint16(offset + 28, true);
    const nameStart = offset + 30;
    const dataStart = nameStart + nameLen + extraLen;
    const dataEnd = dataStart + compSize;
    assert.ok(dataEnd <= bytes.length, 'entry ZIP troncata');
    const name = dec.decode(bytes.subarray(nameStart, nameStart + nameLen));
    const data = bytes.subarray(dataStart, dataEnd);
    out.push({ name, data });
    offset = dataEnd;
  }
  return out;
}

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
          const hasAccount = text.includes('b.account_id = ?1');
          const accountId = hasAccount ? this.args[0] : null;
          const from = hasAccount ? this.args[1] : this.args[0];
          const to = hasAccount ? this.args[2] : this.args[1];
          const rows = db.rows
            .filter((r) => {
              if (hasAccount && r.account_id !== accountId) return false;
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

const PAYLOADS = {
  callAudio: enc.encode('CIPHER_CALL_AUDIO_1'),
  waText: enc.encode('CIPHER_WA_MESSAGES_JSON'),
  waAudio: enc.encode('CIPHER_WA_PTT_OPUS'),
  waVideo: enc.encode('CIPHER_WA_VIDEO_MP4'),
  waImage: enc.encode('CIPHER_WA_IMAGE_JPG'),
  waDoc: enc.encode('CIPHER_WA_DOC_PDF'),
};

function matrixRows() {
  return [
    {
      id: 'a-call-1', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-03T10:00:00Z',
      bytes: PAYLOADS.callAudio.length, sha256: sha256(PAYLOADS.callAudio), cipher: 'AES-256-GCM',
      r2_key: 'audio/a-call-1.m4a.enc', status: 'verified',
    },
    {
      id: 'msg-wa-1', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-03T10:05:00Z',
      bytes: PAYLOADS.waText.length, sha256: sha256(PAYLOADS.waText), cipher: 'AES-256-GCM',
      r2_key: 'metadata/messages.json.enc', status: 'verified',
    },
    {
      id: 'f-wa-aud', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-03T10:10:00Z',
      bytes: PAYLOADS.waAudio.length, sha256: sha256(PAYLOADS.waAudio), cipher: 'AES-256-GCM',
      r2_key: 'media/f-wa-aud-ptt.opus.enc', status: 'verified',
    },
    {
      id: 'f-wa-vid', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-03T10:15:00Z',
      bytes: PAYLOADS.waVideo.length, sha256: sha256(PAYLOADS.waVideo), cipher: 'AES-256-GCM',
      r2_key: 'media/f-wa-vid-clip.mp4.enc', status: 'verified',
    },
    {
      id: 'f-wa-img', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-03T10:20:00Z',
      bytes: PAYLOADS.waImage.length, sha256: sha256(PAYLOADS.waImage), cipher: 'AES-256-GCM',
      r2_key: 'media/f-wa-img-photo.jpg.enc', status: 'verified',
    },
    {
      id: 'f-wa-doc', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-03T10:25:00Z',
      bytes: PAYLOADS.waDoc.length, sha256: sha256(PAYLOADS.waDoc), cipher: 'AES-256-GCM',
      r2_key: 'media/f-wa-doc-contract.pdf.enc', status: 'verified',
    },
    {
      id: 'bkp-missing', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-12-04T09:00:00Z',
      bytes: 5, sha256: 'bb'.repeat(32), cipher: 'AES-256-GCM', r2_key: null, status: 'verified',
    },
    {
      id: 'bkp-fuori', account_id: 'acc-1', email: 'mario.rossi@example.com', created_at: '2026-11-01T09:00:00Z',
      bytes: 3, sha256: null, cipher: 'AES-256-GCM', r2_key: null, status: 'verified',
    },
  ];
}

function env(extra = {}) {
  return {
    DB: new FakeDb(matrixRows()),
    BACKUPS: new FakeR2({
      'audio/a-call-1.m4a.enc': PAYLOADS.callAudio,
      'metadata/messages.json.enc': PAYLOADS.waText,
      'media/f-wa-aud-ptt.opus.enc': PAYLOADS.waAudio,
      'media/f-wa-vid-clip.mp4.enc': PAYLOADS.waVideo,
      'media/f-wa-img-photo.jpg.enc': PAYLOADS.waImage,
      'media/f-wa-doc-contract.pdf.enc': PAYLOADS.waDoc,
    }),
    SESSION_SECRET: SECRET,
    GOOGLE_CLIENT_ID: 'client-id.test',
    ADMIN_SUBS: 'sub-admin',
    // Test deterministici: nessuna chiamata di rete ai calendari OTS in questa suite.
    OTS_ENABLED: 'false',
    ...extra,
  };
}

function http(path, options = {}) { return new Request('https://testimone.test' + path, options); }

async function adminSession() {
  const now = Math.floor(Date.now() / 1000);
  return signSession({ sub: 'sub-admin', role: 'admin', iat: now, exp: now + 600, v: 1 }, SECRET);
}

async function userSession(sub = 'acc-1') {
  const now = Math.floor(Date.now() / 1000);
  return signSession({ sub, role: 'user', iat: now, exp: now + 600, v: 1 }, SECRET);
}

test('crc32: valore standard di riferimento', () => {
  assert.equal(crc32(enc.encode('123456789')), 0xCBF43926);
  assert.equal(crc32(new Uint8Array(0)), 0);
});

test('zipStore: archivio valido con firma locale, centrale e EOCD', () => {
  const zip = zipStore([{ name: 'a.txt', data: enc.encode('hello') }], new Date(2026, 11, 3, 10, 0, 0));
  assert.equal(zip[0], 0x50); assert.equal(zip[1], 0x4b); assert.equal(zip[2], 0x03); assert.equal(zip[3], 0x04);
  const eocd = zip.slice(zip.length - 22);
  assert.equal(eocd[0], 0x50); assert.equal(eocd[1], 0x4b); assert.equal(eocd[2], 0x05); assert.equal(eocd[3], 0x06);
  const text = Buffer.from(zip).toString('latin1');
  assert.ok(text.includes('a.txt'));
  assert.ok(text.includes('hello'));
});

test('normalizeExportFilter: normalizza alias italiani/inglesi e rifiuta valori ignoti', () => {
  assert.deepEqual(normalizeExportFilter({ source: 'Chiamate', type: 'Immagini' }), { ok: true, source: 'calls', type: 'image' });
  assert.deepEqual(normalizeExportFilter({ source: 'WhatsApp', type: 'Documenti' }), { ok: true, source: 'whatsapp', type: 'document' });
  assert.equal(normalizeExportFilter({ source: 'telegram', type: 'all' }).ok, false);
  assert.equal(normalizeExportFilter({ source: 'all', type: 'exe' }).ok, false);
});

test('panelExport: ZIP dei soli backup nell intervallo + manifest con hash e email mascherata', async () => {
  const r = await panelExport(env(), { from: '2026-12-03', to: '2026-12-04' });
  assert.equal(r.ok, true);
  assert.equal(r.status, 200);
  assert.equal(r.headers['content-type'], 'application/zip');
  assert.match(r.headers['content-disposition'], /testimone-backup-2026-12-03_2026-12-04\.zip/);
  const text = Buffer.from(r.raw).toString('latin1');
  assert.ok(text.includes('manifest.json'));
  assert.ok(text.includes('backups/a-call-1.bin'));
  assert.ok(text.includes('"status": "missing"'));
  assert.ok(!text.includes('backups/bkp-missing.bin'));
  assert.ok(!text.includes('mario.rossi@example.com'));
  assert.ok(text.includes('m***@e***.com'));
  assert.ok(!text.includes('bkp-fuori'));
});

// Matrice completa: Chiamate vs WhatsApp x Testo / Audio / Video / Immagini / Documenti
const MATRIX_CASES = [
  { source: 'calls', type: 'text', expectedIds: [] },
  { source: 'calls', type: 'audio', expectedIds: ['a-call-1'] },
  { source: 'calls', type: 'video', expectedIds: [] },
  { source: 'calls', type: 'image', expectedIds: [] },
  { source: 'calls', type: 'document', expectedIds: [] },
  { source: 'whatsapp', type: 'text', expectedIds: ['msg-wa-1'] },
  { source: 'whatsapp', type: 'audio', expectedIds: ['f-wa-aud'] },
  { source: 'whatsapp', type: 'video', expectedIds: ['f-wa-vid'] },
  { source: 'whatsapp', type: 'image', expectedIds: ['f-wa-img'] },
  { source: 'whatsapp', type: 'document', expectedIds: ['f-wa-doc'] },
];

for (const tc of MATRIX_CASES) {
  test(`matrice export source=${tc.source} x type=${tc.type}: ZIP valido, manifest coerente, 0 file indesiderati`, async () => {
    const r = await panelExport(env(), {
      from: '2026-12-03',
      to: '2026-12-03',
      source: tc.source,
      type: tc.type,
    });
    assert.equal(r.ok, true);
    assert.equal(r.status, 200);
    assert.match(r.headers['content-disposition'], new RegExp(`-${tc.source}-${tc.type}\\.zip`));

    const entries = parseZip(r.raw);
    const manifestEntry = entries.find((e) => e.name === 'manifest.json');
    assert.ok(manifestEntry, 'manifest.json deve esistere sempre');
    const manifest = JSON.parse(dec.decode(manifestEntry.data));

    assert.deepEqual(manifest.filter, { source: tc.source, type: tc.type });
    assert.equal(manifest.count, tc.expectedIds.length);
    assert.deepEqual(manifest.entries.map((e) => e.id), tc.expectedIds);

    // I sidecar del manifest (sha256, proof .ots, readme) non sono "file indesiderati":
    // sono artefatti dichiarati dal contratto export. I dati sono solo il resto.
    const manifestSidecars = new Set([
      'manifest.json',
      'manifest.json.sha256',
      'manifest.json.ots',
      'VERIFICA-OPENTIMESTAMPS.txt',
    ]);
    const dataEntries = entries.filter((e) => !manifestSidecars.has(e.name));
    assert.equal(dataEntries.length, tc.expectedIds.length);

    for (const item of manifest.entries) {
      const zipItem = dataEntries.find((e) => e.name === item.file);
      assert.ok(zipItem, `file ${item.file} dichiarato nel manifest ma assente nello ZIP`);
      assert.equal(zipItem.data.length, item.bytes);
      assert.equal(sha256(zipItem.data), item.sha256);
    }
  });
}

test('panelExport: intervallo o filtri non validi -> 400', async () => {
  const a = await panelExport(env(), { from: '2026-12-04', to: '2026-12-03' });
  assert.equal(a.ok, false);
  assert.equal(a.status, 400);
  assert.equal(a.code, 'invalid_range');

  const badSource = await panelExport(env(), { from: '2026-12-03', to: '2026-12-03', source: 'invalid' });
  assert.equal(badSource.status, 400);
  assert.equal(badSource.code, 'invalid_source');

  const badType = await panelExport(env(), { from: '2026-12-03', to: '2026-12-03', type: 'invalid' });
  assert.equal(badType.status, 400);
  assert.equal(badType.code, 'invalid_type');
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

test('route /api/export e /api/my/export: accettano source e type senza duplicare endpoint', async () => {
  const envx = env();
  const adminTok = await adminSession();
  const okAdmin = await worker.fetch(http('/api/export?from=2026-12-03&to=2026-12-03&source=whatsapp&type=image', {
    headers: { authorization: 'Bearer ' + adminTok },
  }), envx);
  assert.equal(okAdmin.status, 200);
  const adminZip = parseZip(new Uint8Array(await okAdmin.arrayBuffer()));
  const adminManifest = JSON.parse(dec.decode(adminZip.find((e) => e.name === 'manifest.json').data));
  assert.deepEqual(adminManifest.entries.map((e) => e.id), ['f-wa-img']);

  const userTok = await userSession('acc-1');
  const okUser = await worker.fetch(http('/api/my/export?from=2026-12-03&to=2026-12-03&source=calls&type=audio', {
    headers: { authorization: 'Bearer ' + userTok },
  }), envx);
  assert.equal(okUser.status, 200);
  const userZip = parseZip(new Uint8Array(await okUser.arrayBuffer()));
  const userManifest = JSON.parse(dec.decode(userZip.find((e) => e.name === 'manifest.json').data));
  assert.deepEqual(userManifest.entries.map((e) => e.id), ['a-call-1']);
});

test('route /api/export: senza gate configurato risponde 501 (fail-closed)', async () => {
  const res = await worker.fetch(http('/api/export?from=2026-12-01&to=2026-12-31'), {});
  assert.equal(res.status, 501);
  assert.equal((await res.json()).code, 'admin_gate_not_configured');
});

test('route /api/export: anonimo 401', async () => {
  const envx = env();
  const anon = await worker.fetch(http('/api/export?from=2026-12-03&to=2026-12-03'), envx);
  assert.equal(anon.status, 401);
});
