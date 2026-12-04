import test from 'node:test';
import assert from 'node:assert/strict';
import { myExport } from '../src/export.js';
import {
  sha256Hex,
  verifyOtsOffline,
  bytesToHex,
} from '../src/ots.js';

function fakeCalendarPayload(uri = 'https://a.pool.opentimestamps.org') {
  const uriBytes = new TextEncoder().encode(uri);
  const nonce = new Uint8Array([0xaa, 0xbb, 0xcc, 0xdd, 0x11, 0x22, 0x33, 0x44]);
  const pendingTag = new Uint8Array([0x83, 0xdf, 0xe3, 0x0d, 0x2e, 0xf9, 0x0c, 0x8e]);
  const out = new Uint8Array(2 + nonce.length + 1 + 1 + pendingTag.length + 1 + uriBytes.length);
  let p = 0;
  out[p++] = 0xf0; // OP_APPEND
  out[p++] = nonce.length;
  out.set(nonce, p); p += nonce.length;
  out[p++] = 0x08; // OP_SHA256
  out[p++] = 0x00; // OP_ATTESTATION
  out.set(pendingTag, p); p += pendingTag.length;
  out[p++] = uriBytes.length;
  out.set(uriBytes, p);
  return out;
}

function readZipEntries(zipBytes) {
  const view = new DataView(zipBytes.buffer, zipBytes.byteOffset, zipBytes.byteLength);
  const entries = new Map();
  let offset = 0;
  while (offset + 30 <= zipBytes.length) {
    const sig = view.getUint32(offset, true);
    if (sig !== 0x04034b50) break;
    const compSize = view.getUint32(offset + 18, true);
    const nameLen = view.getUint16(offset + 26, true);
    const extraLen = view.getUint16(offset + 28, true);
    const name = new TextDecoder().decode(zipBytes.slice(offset + 30, offset + 30 + nameLen));
    const dataStart = offset + 30 + nameLen + extraLen;
    const data = zipBytes.slice(dataStart, dataStart + compSize);
    entries.set(name, data);
    offset = dataStart + compSize;
  }
  return entries;
}

function makeMockEnv({ cipherBytes, otsFetch }) {
  const rows = [
    {
      id: 'bk-ots-001',
      account_id: 'sub-user-1',
      created_at: '2026-12-04T10:00:00.000Z',
      bytes: cipherBytes.length,
      sha256: 'deadbeef'.repeat(8),
      cipher: 'AES-256-GCM',
      r2_key: 'backups/sub-user-1/bk-ots-001.bin',
      status: 'verified',
      email: 'mario.rossi@example.com',
    },
  ];
  return {
    DB: {
      prepare() {
        return {
          bind() {
            return {
              async all() {
                return { results: rows };
              },
            };
          },
        };
      },
    },
    BACKUPS: {
      async get() {
        return {
          async arrayBuffer() {
            return cipherBytes.buffer.slice(
              cipherBytes.byteOffset,
              cipherBytes.byteOffset + cipherBytes.byteLength,
            );
          },
        };
      },
    },
    OTS_CALENDARS: 'https://a.pool.opentimestamps.org/digest',
    OTS_FETCH: otsFetch,
  };
}

test('myExport genera manifest.json.ots verificabile offline e invia solo il digest SHA-256 (zero PII)', async () => {
  const sentBodies = [];
  const cipherBytes = new TextEncoder().encode('CIPHERTEXT_PRIVATO_NON_DEVE_USCIRE');
  const env = makeMockEnv({
    cipherBytes,
    otsFetch: async (_url, init) => {
      sentBodies.push(new Uint8Array(init.body));
      return new Response(fakeCalendarPayload(), { status: 200 });
    },
  });

  const res = await myExport(env, 'sub-user-1', { from: '2026-12-04', to: '2026-12-04' });
  assert.equal(res.ok, true);
  assert.equal(res.status, 200);

  // Zero-knowledge / Zero PII: inviati esclusivamente 32 byte del digest SHA-256
  assert.equal(sentBodies.length, 1);
  assert.equal(sentBodies[0].length, 32);

  const entries = readZipEntries(res.raw);
  assert.ok(entries.has('manifest.json'));
  assert.ok(entries.has('manifest.json.sha256'));
  assert.ok(entries.has('manifest.json.ots'));
  assert.ok(entries.has('VERIFICA-OPENTIMESTAMPS.txt'));

  const manifestBytes = entries.get('manifest.json');
  const otsBytes = entries.get('manifest.json.ots');
  const shaLine = new TextDecoder().decode(entries.get('manifest.json.sha256'));
  const readme = new TextDecoder().decode(entries.get('VERIFICA-OPENTIMESTAMPS.txt'));

  const expectedDigest = await sha256Hex(manifestBytes);
  assert.equal(bytesToHex(sentBodies[0]), expectedDigest);
  assert.equal(shaLine, `${expectedDigest}  manifest.json\n`);
  assert.equal(res.headers['x-manifest-sha256'], expectedDigest);
  assert.equal(res.headers['x-ots-status'], 'pending');

  // Verifica offline del proof .ots
  const verify = await verifyOtsOffline(otsBytes, manifestBytes);
  assert.equal(verify.ok, true);
  assert.equal(verify.digestHex, expectedDigest);
  assert.equal(verify.attestationType, 'pending');
  assert.equal(verify.calendarUri, 'https://a.pool.opentimestamps.org');

  // Manomissione del manifest -> verifica offline fallisce
  const tampered = new Uint8Array(manifestBytes);
  tampered[0] ^= 0xff;
  const tamperedVerify = await verifyOtsOffline(otsBytes, tampered);
  assert.equal(tamperedVerify.ok, false);

  assert.ok(readme.includes('ots verify manifest.json.ots'));
});

test('myExport non si blocca se il calendario OpenTimestamps non risponde (proof opzionale)', async () => {
  const cipherBytes = new TextEncoder().encode('CIPHERTEXT_OFFLINE_TEST');
  const env = makeMockEnv({
    cipherBytes,
    otsFetch: async () => {
      throw new Error('network unreachable');
    },
  });

  const res = await myExport(env, 'sub-user-1', { from: '2026-12-04', to: '2026-12-04' });
  assert.equal(res.ok, true);
  assert.equal(res.status, 200);
  assert.equal(res.headers['x-ots-status'], 'unavailable');

  const entries = readZipEntries(res.raw);
  assert.ok(entries.has('manifest.json'));
  assert.ok(entries.has('manifest.json.sha256'));
  assert.equal(entries.has('manifest.json.ots'), false);
  const readme = new TextDecoder().decode(entries.get('VERIFICA-OPENTIMESTAMPS.txt'));
  assert.ok(readme.includes('unavailable'));
});
