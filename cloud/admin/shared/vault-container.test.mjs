import test from 'node:test';
import assert from 'node:assert/strict';
import {
  be32, buildSrbHeader, concatBytes, openSrbContainer,
} from './vault-format.mjs';
import { decryptChunk, decryptManifest } from './vault-decrypt.mjs';

const ENC = new TextEncoder();

/** Scrive un container SRB1 come SrbStreamWriter (chiave di stream, nonce derivato). */
async function sealStream(vmk, plain, epoch = 1, chunkSize = 64 * 1024) {
  const prefix = crypto.getRandomValues(new Uint8Array(7));
  const full = Math.floor(plain.length / chunkSize);
  const rem = plain.length % chunkSize;
  const count = full + (rem > 0 ? 1 : 0);
  const header = buildSrbHeader({ epoch, chunkSize, plaintextSize: plain.length, chunkCount: count, noncePrefix: prefix });
  const hmacKey = await crypto.subtle.importKey('raw', vmk, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const streamKey = new Uint8Array(await crypto.subtle.sign('HMAC', hmacKey, concatBytes(ENC.encode('srbk/v1/stream'), be32(epoch))));
  const aesKey = await crypto.subtle.importKey('raw', streamKey, { name: 'AES-GCM' }, false, ['encrypt']);
  const parts = [header];
  for (let i = 0; i < count; i += 1) {
    const start = i * chunkSize;
    const len = i < full ? chunkSize : rem;
    const last = i === count - 1;
    const nonce = new Uint8Array(12);
    nonce.set(prefix, 0);
    new DataView(nonce.buffer).setInt32(7, i, false);
    nonce[11] = last ? 1 : 0;
    const body = new Uint8Array(await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv: nonce, additionalData: header, tagLength: 128 }, aesKey, plain.subarray(start, start + len),
    ));
    parts.push(body);
  }
  return concatBytes(...parts);
}

test('openSrbContainer: formato stream reale (chiave di stream, nonce derivato)', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const plain = ENC.encode('contenuto del fascicolo');
  const container = await sealStream(vmk, plain);
  const out = await openSrbContainer(vmk, container);
  assert.deepEqual(Array.from(out.plain), Array.from(plain));
  assert.equal(out.header.epoch, 1);
});

test('openSrbContainer: multi-chunk (>64KB) ricomposto in ordine', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const plain = new Uint8Array(90000);
  for (let i = 0; i < plain.length; i += 1) plain[i] = (i * 7) & 0xFF;
  const container = await sealStream(vmk, plain, 1, 32 * 1024);
  const out = await openSrbContainer(vmk, container);
  assert.equal(out.plain.length, plain.length);
  assert.deepEqual(Array.from(out.plain.subarray(32000, 32100)), Array.from(plain.subarray(32000, 32100)));
});

test('decryptChunk e decryptManifest accettano il container (retrocompatibile col chunk nudo)', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const doc = { schema: 'shiftrecorder.backup.v1', files: [{ path: 'a', kind: 'audio', chunks: ['x'] }] };
  const container = await sealStream(vmk, ENC.encode(JSON.stringify(doc)));
  const plainChunk = await decryptChunk(vmk, container, 'irrilevante', 1);
  assert.equal(JSON.parse(new TextDecoder().decode(plainChunk)).files.length, 1);
  const manifest = await decryptManifest(vmk, container, 'irrilevante', 1);
  assert.equal(manifest.files[0].path, 'a');
});

test('openSrbContainer: byte alterati -> errore esplicito, mai plaintext', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const container = await sealStream(vmk, ENC.encode('x'));
  container[container.length - 1] ^= 0xFF;
  await assert.rejects(() => openSrbContainer(vmk, container), /chunk/i);
});
