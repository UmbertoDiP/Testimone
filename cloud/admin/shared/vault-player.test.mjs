import test from 'node:test';
import assert from 'node:assert/strict';
import { sealChunk } from './vault-format.mjs';
import { loadDecryptedAudio, loadDecryptedMedia, MAX_MEDIA_BYTES } from './vault-player.mjs';

test('vault-player: decifra audio, video, immagine e documento sicuro in memoria e revoca URL', async () => {
  const vmk = new Uint8Array(32).fill(7);
  const payload = new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8]);
  const sealed = await sealChunk(vmk, payload, 1);
  const entry = { path: 'media/sample', sizeBytes: payload.length, chunks: [sealed.id] };

  const revoked = [];
  let seq = 0;
  const createObjectURL = (blob) => `blob:mem-${++seq}-${blob.type}`;
  const revokeObjectURL = (url) => revoked.push(url);

  const audioHandle = await loadDecryptedAudio({
    vmk,
    epoch: 1,
    entry,
    mime: 'audio/ogg',
    fetchChunkBytes: async () => sealed.blob,
    createObjectURL,
    revokeObjectURL,
  });
  assert.equal(audioHandle.state, 'ready');
  assert.equal(audioHandle.url, 'blob:mem-1-audio/ogg');
  audioHandle.revoke();

  const videoHandle = await loadDecryptedMedia({
    vmk,
    epoch: 1,
    entry,
    mime: 'video/mp4',
    fetchChunkBytes: async () => sealed.blob,
    createObjectURL,
    revokeObjectURL,
  });
  assert.equal(videoHandle.kind, 'video');
  assert.equal(videoHandle.url, 'blob:mem-2-video/mp4');
  videoHandle.revoke();

  const imgHandle = await loadDecryptedMedia({
    vmk,
    epoch: 1,
    entry,
    mime: 'image/webp',
    fetchChunkBytes: async () => sealed.blob,
    createObjectURL,
    revokeObjectURL,
  });
  assert.equal(imgHandle.kind, 'image');
  assert.equal(imgHandle.url, 'blob:mem-3-image/webp');
  imgHandle.revoke();

  const pdfHandle = await loadDecryptedMedia({
    vmk,
    epoch: 1,
    entry,
    mime: 'application/pdf',
    fetchChunkBytes: async () => sealed.blob,
    createObjectURL,
    revokeObjectURL,
  });
  assert.equal(pdfHandle.kind, 'document');
  pdfHandle.revoke();

  assert.equal(revoked.length, 4);
});

test('vault-player: rifiuta file oltre 200 MB e documenti non sicuri', async () => {
  const vmk = new Uint8Array(32).fill(9);
  await assert.rejects(
    () => loadDecryptedMedia({
      vmk,
      epoch: 1,
      entry: { path: 'big.mp4', sizeBytes: MAX_MEDIA_BYTES + 1, chunks: ['c1'] },
      mime: 'video/mp4',
      fetchChunkBytes: async () => new Uint8Array(0),
    }),
    (err) => err && err.code === 'media_too_large',
  );

  await assert.rejects(
    () => loadDecryptedMedia({
      vmk,
      epoch: 1,
      entry: { path: 'app.apk', sizeBytes: 100, chunks: ['c1'] },
      mime: 'application/vnd.android.package-archive',
      fetchChunkBytes: async () => new Uint8Array(0),
    }),
    (err) => err && err.code === 'unsafe_document_mime',
  );
});

