import test from 'node:test';
import assert from 'node:assert/strict';
import {
  VAULT_FORMAT,
  VaultFormatError,
  normalizeRecoveryCode,
  decodeRecoveryCode,
  sealKeyFile,
  parseKeyFileHeader,
  deriveVmk,
  sealChunk,
  openChunk,
  computeChunkId,
} from './vault-format.mjs';

// 52 caratteri RFC 4648 Base32 validi (= 32 byte)
const SAMPLE_CODE_RAW = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567ABCDEFGHIJKLMNOPQRST';
const SAMPLE_CODE_DASHED = SAMPLE_CODE_RAW.match(/.{1,4}/g).join('-');

test('Base32: decodeRecoveryCode accetta codice con o senza trattini e rifiuta caratteri invalidi', () => {
  assert.equal(normalizeRecoveryCode(SAMPLE_CODE_DASHED), SAMPLE_CODE_RAW);
  const b1 = decodeRecoveryCode(SAMPLE_CODE_RAW);
  const b2 = decodeRecoveryCode(SAMPLE_CODE_DASHED.toLowerCase());
  assert.equal(b1.length, 32);
  assert.deepEqual(b1, b2);

  assert.throws(() => decodeRecoveryCode('TOO-SHORT'), (e) => e instanceof VaultFormatError && e.code === 'bad_recovery_code');
  assert.throws(
    () => decodeRecoveryCode('0' + SAMPLE_CODE_RAW.slice(1)),
    (e) => e instanceof VaultFormatError && e.code === 'bad_recovery_code',
  );
});

test('Keyfile SRBK: seal -> parseHeader -> deriveVmk con codice con/senza trattini e rifiuto codice errato', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const keyFile = await sealKeyFile(vmk, SAMPLE_CODE_DASHED, 3, 1000);
  assert.equal(keyFile.length, VAULT_FORMAT.KEYFILE_BYTES);

  const head = parseKeyFileHeader(keyFile);
  assert.equal(head.version, 1);
  assert.equal(head.kdf, 2);
  assert.equal(head.epoch, 3);
  assert.equal(head.iterations, 1000);

  const opened1 = await deriveVmk(SAMPLE_CODE_RAW, keyFile);
  assert.deepEqual(opened1.vmk, vmk);
  assert.equal(opened1.epoch, 3);

  const opened2 = await deriveVmk(SAMPLE_CODE_DASHED, keyFile);
  assert.deepEqual(opened2.vmk, vmk);

  const wrongCode = 'ZZZZ' + SAMPLE_CODE_RAW.slice(4);
  await assert.rejects(
    () => deriveVmk(wrongCode, keyFile),
    (e) => e instanceof VaultFormatError && e.code === 'wrong_passphrase',
  );
});

test('SRB1 chunk: sealChunk -> openChunk ok; chunkId mismatch o bit flip falliscono', async () => {
  const vmk = crypto.getRandomValues(new Uint8Array(32));
  const plain = new TextEncoder().encode('trascrizione di prova immutabile');
  const sealed = await sealChunk(vmk, plain, 2);

  const opened = await openChunk(vmk, sealed.blob, sealed.id, 2);
  assert.deepEqual(opened, plain);

  // chunkId diverso -> errore
  const otherId = await computeChunkId(new TextEncoder().encode('altro'));
  await assert.rejects(
    () => openChunk(vmk, sealed.blob, otherId, 2),
    (e) => e instanceof VaultFormatError && e.code === 'chunk_auth_failed',
  );

  // Corruzione di un byte nel ciphertext -> errore
  const tampered = new Uint8Array(sealed.blob);
  tampered[tampered.length - 1] ^= 0xFF;
  await assert.rejects(
    () => openChunk(vmk, tampered, sealed.id, 2),
    (e) => e instanceof VaultFormatError && e.code === 'chunk_auth_failed',
  );
});

