import test from 'node:test';
import assert from 'node:assert/strict';
import { VaultFormatError, sealChunk, sha256Hex } from './vault-format.mjs';
import { decryptManifest, decryptFile } from './vault-decrypt.mjs';
import { loadDecryptedAudio } from './vault-player.mjs';
import { setVaultKey, getVaultKey, isVaultUnlocked, clearVaultKey } from './vault-store.mjs';

test('decryptManifest: manifest valido ok, JSON corrotto -> corrupt_manifest', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const manifestObj = { schema: 'shiftrecorder.backup.v1', files: [{ path: 'a.m4a', kind: 'audio', sizeBytes: 4, sha256: '00', chunks: ['c1'] }] };
  const sealedOk = await sealChunk(vmk, new TextEncoder().encode(JSON.stringify(manifestObj)), 1);
  const parsed = await decryptManifest(vmk, sealedOk.blob, sealedOk.id, 1);
  assert.equal(parsed.files.length, 1);

  const sealedBad = await sealChunk(vmk, new TextEncoder().encode('{not-json'), 1);
  await assert.rejects(
    () => decryptManifest(vmk, sealedBad.blob, sealedBad.id, 1),
    (e) => e instanceof VaultFormatError && e.code === 'corrupt_manifest',
  );
});

test('decryptFile e loadDecryptedAudio: ok entro soglia, errore esplicito oltre soglia', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const audioBytes = new Uint8Array([10, 20, 30, 40, 50, 60]);
  const sealed = await sealChunk(vmk, audioBytes, 1);
  const sha = await sha256Hex(audioBytes);
  const entry = { path: 'rec.m4a', kind: 'audio', sizeBytes: audioBytes.length, sha256: sha, chunks: [sealed.id] };

  const out = await decryptFile({
    vmk,
    epoch: 1,
    entry,
    fetchChunkBytes: async () => sealed.blob,
  });
  assert.deepEqual(out, audioBytes);

  let revoked = false;
  const player = await loadDecryptedAudio({
    vmk,
    epoch: 1,
    entry,
    fetchChunkBytes: async () => sealed.blob,
    maxBytes: 1024,
    createObjectURL: () => 'blob:test-audio',
    revokeObjectURL: () => { revoked = true; },
  });
  assert.equal(player.state, 'ready');
  assert.equal(player.url, 'blob:test-audio');
  player.revoke();
  assert.equal(revoked, true);

  // Audio oltre soglia -> errore esplicito audio_too_large
  await assert.rejects(
    () => loadDecryptedAudio({
      vmk,
      epoch: 1,
      entry: { ...entry, sizeBytes: 5000 },
      fetchChunkBytes: async () => sealed.blob,
      maxBytes: 100,
    }),
    (e) => e instanceof VaultFormatError && e.code === 'audio_too_large',
  );
});

test('vault-store: wipe azzera la VMK in memoria', () => {
  const vmk = new Uint8Array(32).fill(7);
  setVaultKey({ vmk, epoch: 2 });
  assert.equal(isVaultUnlocked(), true);
  const ref = getVaultKey().vmk;
  clearVaultKey();
  assert.equal(isVaultUnlocked(), false);
  assert.equal(ref.every((b) => b === 0), true);
});

