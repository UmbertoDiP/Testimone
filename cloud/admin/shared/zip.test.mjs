// Test del MOTORE ZIP lato browser (puro: nessun DOM, nessuna rete). node --test.
// Verifica la direttiva 2026-12-04: ZIP STORE (byte originali, zero conversioni), nomi sicuri
// Windows, manifest SHA-256 compatibile con `verifyExportZip`, deterministico.
//
// Esecuzione:  node --test cloud/admin/shared/zip.test.mjs

import test from 'node:test';
import assert from 'node:assert/strict';
import { crc32, safeName, zipStore, buildManifest, parseStoredZip } from './zip.mjs';

const enc = new TextEncoder();

test('crc32: vettore noto IEEE 802.3', () => {
  assert.equal(crc32(enc.encode('123456789')), 0xcbf43926);
  assert.equal(crc32(new Uint8Array(0)), 0);
});

test('safeName: caratteri vietati, separatori, riservati DOS, dot/spazio finali', () => {
  assert.equal(safeName('a/b\\c:d*?.txt'), 'c_d__.txt');
  assert.equal(safeName('  nome.  '), 'nome');
  assert.equal(safeName('CON'), '_CON');
  assert.equal(safeName('con.txt'), '_con.txt');
  assert.equal(safeName('LPT1'), '_LPT1');
  assert.equal(safeName(''), 'file');
  assert.equal(safeName('..'), 'file');
  // cap lunghezza preservando l'estensione
  const long = safeName('a'.repeat(200) + '.txt', 40);
  assert.equal(long.length, 40);
  assert.ok(long.endsWith('.txt'));
});

test('zipStore: STORE (nessuna compressione) + round-trip nomi/byte + EOCD', () => {
  const files = [
    { name: 'a.txt', bytes: enc.encode('ciao'), mtime: new Date(2026, 11, 3, 10, 0, 0) },
    { name: 'b.bin', bytes: Uint8Array.from([1, 2, 3, 4]), mtime: new Date(2026, 11, 3, 10, 0, 0) },
  ];
  const zip = zipStore(files);
  assert.ok(zip instanceof Uint8Array);
  // firma local file header
  assert.deepEqual([...zip.subarray(0, 4)], [0x50, 0x4b, 0x03, 0x04]);
  // EOCD in coda (nessun commento): firma PK\x05\x06 negli ultimi 22 byte
  const view = new DataView(zip.buffer, zip.byteOffset, zip.byteLength);
  assert.equal(view.getUint32(zip.length - 22, true), 0x06054b50);
  assert.equal(view.getUint16(zip.length - 22 + 10, true), files.length); // total entries
  const parsed = parseStoredZip(zip);
  assert.deepEqual(parsed.map((e) => e.name), ['a.txt', 'b.bin']);
  assert.equal(new TextDecoder().decode(parsed[0].bytes), 'ciao');
  assert.deepEqual([...parsed[1].bytes], [1, 2, 3, 4]);
});

test('zipStore: deterministico a parita di input', () => {
  const mtime = new Date(2026, 11, 3, 10, 0, 0);
  const a = zipStore([{ name: 'x.txt', bytes: enc.encode('x'), mtime }]);
  const b = zipStore([{ name: 'x.txt', bytes: enc.encode('x'), mtime }]);
  assert.deepEqual([...a], [...b]);
});

test('buildManifest: schema stabile con file/byte/sha256', () => {
  const m = buildManifest({
    from: '2026-12-01',
    to: '2026-12-31',
    filter: { source: 'whatsapp', type: 'audio' },
    generatedAt: '2026-12-04T10:00:00.000Z',
    entries: [
      { id: 'wa-2', file: 'PTT.opus', bytes: 24, sha256: 'a'.repeat(64), status: 'verified' },
      { id: 'wa-3', file: 'VID.mp4', bytes: 16, sha256: 'b'.repeat(64) },
    ],
  });
  assert.equal(m.schema, 'testimone.export.v1');
  assert.equal(m.from, '2026-12-01');
  assert.equal(m.to, '2026-12-31');
  assert.deepEqual(m.filter, { source: 'whatsapp', type: 'audio' });
  assert.equal(m.entries.length, 2);
  assert.equal(m.entries[0].file, 'PTT.opus');
  assert.equal(m.entries[0].sha256, 'a'.repeat(64));
  assert.equal(m.entries[1].status, 'verified'); // default onesto quando non dichiarato
});
