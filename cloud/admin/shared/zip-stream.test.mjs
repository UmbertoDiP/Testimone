// T-220 — ZIP in streaming: stesso formato di `zipStore`, ma senza tenere in RAM l'intero archivio.
// Questi test difendono tre cose: i byte sono IDENTICI al vecchio percorso, la produzione e' pigra
// (un file alla volta), e il verificatore incrementale se ne accorge se qualcuno altera un byte.

import test from 'node:test';
import assert from 'node:assert/strict';
import {
  crc32,
  CRC_FLOW_START,
  crc32FlowUpdate,
  crc32FlowValue,
  zipStore,
  zipStream,
  zipBlob,
  createZipVerifier,
  parseStoredZip,
  buildManifest,
} from './zip.mjs';

const enc = new TextEncoder();
const mtime = new Date(2026, 11, 3, 10, 0, 0);

const files = [
  { name: 'manifest.json', bytes: enc.encode('{"schema":"testimone.export.v1"}'), mtime },
  { name: 'voce.opus', bytes: Uint8Array.from({ length: 500 }, (_, i) => i % 251), mtime },
  { name: 'nota con accenti e spazi.txt', bytes: enc.encode('riga uno\nriga due'), mtime },
];

async function collect(gen) {
  const chunks = [];
  for await (const c of gen) chunks.push(c);
  let total = 0;
  for (const c of chunks) total += c.length;
  const out = new Uint8Array(total);
  let at = 0;
  for (const c of chunks) { out.set(c, at); at += c.length; }
  return { out, chunks };
}

test('crc32Flow: stesso risultato del crc32 a blocco unico, anche a pezzi da 1 byte', () => {
  const data = enc.encode('123456789');
  assert.equal(crc32FlowValue(CRC_FLOW_START), 0);
  let state = CRC_FLOW_START;
  for (const b of data) state = crc32FlowUpdate(state, Uint8Array.of(b));
  assert.equal(crc32FlowValue(state), crc32(data));
  assert.equal(crc32FlowValue(state), 0xcbf43926);
});

test('zipStream produce byte IDENTICI a zipStore (stesso formato, stessa firma)', async () => {
  const { out } = await collect(zipStream(files));
  const legacy = zipStore(files);
  assert.equal(out.length, legacy.length);
  assert.deepEqual([...out.slice(0, 8)], [...legacy.slice(0, 8)]);
  const same = out.every((b, i) => b === legacy[i]);
  assert.ok(same, 'lo stream deve essere byte per byte uguale al percorso in RAM');
});

test('zipStream e\' pigro: nessun file letto finche\' non si consuma', async () => {
  const opened = [];
  const lazy = files.map((f, i) => ({
    name: f.name,
    mtime: f.mtime,
    bytes: async () => { opened.push(i); return f.bytes; },
  }));
  const gen = zipStream(lazy);
  assert.deepEqual(opened, [], 'creare il generatore non legge niente');
  await gen.next();
  assert.deepEqual(opened, [0], 'al primo chunk e\' stato letto solo il primo file');
  await gen.next();
  assert.deepEqual(opened, [0], 'il nome non forza la lettura del secondo file');
  await gen.next();
  assert.deepEqual(opened, [0], 'i byte del primo file sono gia\' in memoria');
  const rest = [];
  for await (const _ of gen) rest.push(1);
  assert.deepEqual(opened, [0, 1, 2], 'ogni file viene letto una volta sola, in ordine');
  assert.ok(rest.length > 0);
});

test('zipBlob: verifica automatica sulle voci dichiarate, con Blob assente (Node)', async () => {
  const declared = files.map((f) => ({ file: f.name, bytes: f.bytes.length, crc: crc32(f.bytes) }));
  const { out, check } = await zipBlob(files, { BlobCtor: null, declared });
  assert.equal(check.ok, true, check.reason || '');
  assert.equal(check.verifiedCount, 3);
  assert.equal(check.missingCount, 0);
  assert.equal(check.extraFiles, 0);
  const parsed = parseStoredZip(out);
  assert.deepEqual(parsed.map((e) => e.name), files.map((f) => f.name));
});

test('il verificatore incrementale se ne accorge se un byte cambia', () => {
  const data = enc.encode('contenuto originale');
  const declared = [{ file: 'a.txt', bytes: data.length, crc: crc32(data) }];
  const zip = zipStore([{ name: 'a.txt', bytes: data, mtime }]);
  const tampered = zip.slice();
  // un byte dentro i dati (offset 30 + nome 5 = 35)
  tampered[35] = tampered[35] ^ 0xff;
  const v = createZipVerifier(declared);
  for (let i = 0; i < tampered.length; i += 7) v.feed(tampered.subarray(i, Math.min(i + 7, tampered.length)));
  const check = v.finish();
  assert.equal(check.ok, false);
  assert.equal(check.verifiedCount, 0);
  assert.match(check.reason, /CRC/);
});

test('il verificatore dichiara le voci mancanti e i file non dichiarati', () => {
  const filesShort = [{ name: 'a.txt', bytes: enc.encode('uno'), mtime }];
  const zip = zipStore(filesShort);

  const missing = createZipVerifier([
    { file: 'a.txt', bytes: 3, crc: crc32(enc.encode('uno')) },
    { file: 'b.txt', bytes: 3, crc: crc32(enc.encode('due')) },
  ], { required: [] });
  missing.feed(zip);
  const mc = missing.finish();
  assert.equal(mc.ok, false);
  assert.equal(mc.missingCount, 1);
  assert.match(mc.reason, /assenti/);

  const extra = createZipVerifier([], { required: [] });
  extra.feed(zip);
  const ec = extra.finish();
  assert.equal(ec.ok, false);
  assert.equal(ec.extraFiles, 1);
  assert.match(ec.reason, /non dichiarati/);
});

test('il verificatore pretende il manifest quando l\'archivio deve averlo', () => {
  const zip = zipStore([{ name: 'a.txt', bytes: enc.encode('uno'), mtime }]);
  const v = createZipVerifier([{ file: 'a.txt', bytes: 3, crc: crc32(enc.encode('uno')) }]);
  v.feed(zip);
  const check = v.finish();
  assert.equal(check.ok, false);
  assert.match(check.reason, /manifest\.json/);
});

test('manifest in streaming: lo ZIP prodotto supera il verificatore costruito sul manifest', async () => {
  const payload = Uint8Array.from({ length: 2048 }, (_, i) => (i * 7) % 256);
  const declared = [{ file: 'audio.opus', bytes: payload.length, crc: crc32(payload) }];
  const manifest = buildManifest({
    from: '2026-12-01', to: '2026-12-31', filter: { source: 'calls', type: 'audio' },
    generatedAt: '2026-12-10T00:00:00.000Z',
    entries: [{ id: 'c1', file: 'audio.opus', bytes: payload.length, sha256: 'c'.repeat(64) }],
  });
  const all = [
    { name: 'manifest.json', bytes: enc.encode(JSON.stringify(manifest)), mtime },
    { name: 'audio.opus', bytes: payload, mtime },
  ];
  const { out, check } = await zipBlob(all, { BlobCtor: null, declared });
  assert.equal(check.ok, true, check.reason || '');
  const parsed = parseStoredZip(out);
  const back = JSON.parse(new TextDecoder().decode(parsed[0].bytes));
  assert.equal(back.schema, 'testimone.export.v1');
  assert.deepEqual([...parsed[1].bytes], [...payload]);
});

test('zipBlob senza lista dichiarata si verifica da solo (le voci arrivano dal produttore)', async () => {
  const { check } = await zipBlob(files, { BlobCtor: null });
  assert.equal(check.ok, true, check.reason || '');
  assert.equal(check.declaredTotal, files.length);
  assert.equal(check.verifiedCount, files.length);
  assert.equal(check.extraFiles, 0);
});

test('zipBlob si accorge di un byte alterato anche in modalita\' automatica', async () => {
  const tampered = files.map((f, i) => (i === 1 ? { ...f, bytes: Uint8Array.from(f.bytes, (b) => b ^ 1) } : f));
  const declared = files.map((f) => ({ file: f.name, bytes: f.bytes.length, crc: crc32(f.bytes) }));
  const { check } = await zipBlob(tampered, { BlobCtor: null, declared });
  assert.equal(check.ok, false);
  assert.equal(check.mismatches, 1);
  assert.match(check.reason, /CRC/);
});
