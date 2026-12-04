// Testimone — decifratura zero-knowledge formato SRBK / SRB1 (WebCrypto nativo, zero dipendenze).
// Replica al byte `BackupKeyFile.kt`, `RecoveryCode` e `SrbkFormat.kt` del vault Android.

export const VAULT_FORMAT = Object.freeze({
  KEYFILE_MAGIC: 'SRBK',
  KEYFILE_VERSION: 1,
  KDF_PBKDF2: 2,
  KEYFILE_HEADER_BYTES: 22,
  SALT_BYTES: 16,
  NONCE_BYTES: 12,
  VMK_BYTES: 32,
  TAG_BYTES: 16,
  KEYFILE_BYTES: 98,
  KEYFILE_AAD_INFO: 'srbk/v1/keyfile',
  MIN_ITERATIONS: 1000,

  SRB_MAGIC: 'SRB1',
  SRB_VERSION: 1,
  SRB_HEADER_BYTES: 40,
  NONCE_PREFIX_BYTES: 7,
  DEFAULT_CHUNK: 64 * 1024,
  MAX_CHUNK: 1024 * 1024,
  STREAM_INFO: 'srbk/v1/stream',
  CHUNK_INFO: 'srbk/v1/chunk',

  BASE32_ALPHABET: 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567',
  RECOVERY_CHARS: 52,
  RECOVERY_BYTES: 32,
});

const ENC = new TextEncoder();
const DEC = new TextDecoder();

export class VaultFormatError extends Error {
  constructor(code, message) {
    super(message);
    this.name = 'VaultFormatError';
    this.code = code;
  }
}

export function concatBytes(...parts) {
  const total = parts.reduce((n, p) => n + p.length, 0);
  const out = new Uint8Array(total);
  let off = 0;
  for (const p of parts) {
    out.set(p, off);
    off += p.length;
  }
  return out;
}

export function be32(value) {
  const b = new Uint8Array(4);
  new DataView(b.buffer).setUint32(0, value >>> 0, false);
  return b;
}

export function bytesToHex(bytes) {
  let out = '';
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, '0');
  }
  return out;
}

export function bytesToBase64Url(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function base64UrlToBytes(text) {
  const s = String(text || '').replace(/-/g, '+').replace(/_/g, '/');
  const pad = s.length % 4 ? '='.repeat(4 - (s.length % 4)) : '';
  const bin = atob(s + pad);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

const CRC_TABLE = (() => {
  const t = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xEDB88320 ^ (c >>> 1)) : (c >>> 1);
    t[n] = c >>> 0;
  }
  return t;
})();

export function crc32(bytes, length = bytes.length) {
  let c = 0xFFFFFFFF;
  for (let i = 0; i < length; i++) {
    c = CRC_TABLE[(c ^ bytes[i]) & 0xFF] ^ (c >>> 8);
  }
  return (c ^ 0xFFFFFFFF) >>> 0;
}

/** Normalizza il codice di recupero: maiuscole, solo lettere e cifre (toglie trattini e spazi). */
export function normalizeRecoveryCode(text) {
  return String(text == null ? '' : text).toUpperCase().replace(/[^A-Z0-9]/g, '');
}

/** Decodifica il codice di recupero Base32 (52 caratteri RFC 4648 -> 32 byte). */
export function decodeRecoveryCode(text) {
  const clean = normalizeRecoveryCode(text);
  if (clean.length !== VAULT_FORMAT.RECOVERY_CHARS) {
    throw new VaultFormatError(
      'bad_recovery_code',
      `codice di recupero di ${clean.length} caratteri, attesi ${VAULT_FORMAT.RECOVERY_CHARS}`,
    );
  }
  const out = new Uint8Array(VAULT_FORMAT.RECOVERY_BYTES);
  let buffer = 0;
  let bits = 0;
  let index = 0;
  for (let i = 0; i < clean.length; i++) {
    const ch = clean[i];
    const val = VAULT_FORMAT.BASE32_ALPHABET.indexOf(ch);
    if (val < 0) {
      throw new VaultFormatError('bad_recovery_code', `carattere '${ch}' non valido nel codice di recupero`);
    }
    buffer = (buffer << 5) | val;
    bits += 5;
    if (bits >= 8) {
      bits -= 8;
      if (index < VAULT_FORMAT.RECOVERY_BYTES) {
        out[index++] = (buffer >>> bits) & 0xFF;
      }
    }
  }
  if (index !== VAULT_FORMAT.RECOVERY_BYTES) {
    throw new VaultFormatError('bad_recovery_code', 'codice di recupero incompleto');
  }
  return out;
}

/** Legge e valida l'header del file chiave SRBK (98 byte). */
export function parseKeyFileHeader(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes || []);
  if (arr.length !== VAULT_FORMAT.KEYFILE_BYTES) {
    throw new VaultFormatError('bad_keyfile', `file chiave di ${arr.length} byte, attesi ${VAULT_FORMAT.KEYFILE_BYTES}`);
  }
  const magic = DEC.decode(arr.subarray(0, 4));
  if (magic !== VAULT_FORMAT.KEYFILE_MAGIC) {
    throw new VaultFormatError('bad_keyfile', `magic file chiave '${magic}' non riconosciuto`);
  }
  const view = new DataView(arr.buffer, arr.byteOffset, arr.byteLength);
  const version = view.getUint8(4);
  if (version !== VAULT_FORMAT.KEYFILE_VERSION) {
    throw new VaultFormatError('bad_keyfile', `versione file chiave ${version} non supportata`);
  }
  const kdf = view.getUint8(5);
  if (kdf !== VAULT_FORMAT.KDF_PBKDF2) {
    throw new VaultFormatError('bad_keyfile', `KDF ${kdf} non supportato`);
  }
  const epoch = view.getInt32(6, false);
  const iterations = view.getInt32(10, false);
  const memoryKib = view.getInt32(14, false);
  const parallelism = view.getInt32(18, false);
  if (iterations < VAULT_FORMAT.MIN_ITERATIONS) {
    throw new VaultFormatError('bad_keyfile', 'iterazioni KDF non valide');
  }
  const salt = arr.slice(22, 38);
  const nonce = arr.slice(38, 50);
  const wrapped = arr.slice(50, 98);
  return { version, kdf, epoch, iterations, memoryKib, parallelism, salt, nonce, wrapped };
}

/** Deriva la chiave AES-256-GCM dalla passphrase normalizzata (PBKDF2-HMAC-SHA256). */
export async function deriveWrappingKey(passphrase, salt, iterations) {
  const normalized = normalizeRecoveryCode(passphrase);
  if (!normalized) {
    throw new VaultFormatError('bad_recovery_code', 'codice di recupero vuoto');
  }
  const baseKey = await crypto.subtle.importKey(
    'raw',
    ENC.encode(normalized),
    'PBKDF2',
    false,
    ['deriveKey'],
  );
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['decrypt', 'encrypt'],
  );
}

/** Apre il file chiave SRBK e restituisce `{ vmk: Uint8Array(32), epoch }`. */
export async function deriveVmk(recoveryCode, keyFileBytes) {
  const arr = keyFileBytes instanceof Uint8Array ? keyFileBytes : new Uint8Array(keyFileBytes || []);
  const head = parseKeyFileHeader(arr);
  const wrapKey = await deriveWrappingKey(recoveryCode, head.salt, head.iterations);
  const aad = concatBytes(
    arr.subarray(0, VAULT_FORMAT.KEYFILE_HEADER_BYTES),
    head.salt,
    ENC.encode(VAULT_FORMAT.KEYFILE_AAD_INFO),
  );
  let plainBuf;
  try {
    plainBuf = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: head.nonce, additionalData: aad, tagLength: 128 },
      wrapKey,
      head.wrapped,
    );
  } catch {
    throw new VaultFormatError('wrong_passphrase', 'codice di recupero errato o file chiave manomesso');
  }
  const vmk = new Uint8Array(plainBuf);
  if (vmk.length !== VAULT_FORMAT.VMK_BYTES) {
    throw new VaultFormatError('bad_keyfile', `VMK di ${vmk.length} byte, attesi ${VAULT_FORMAT.VMK_BYTES}`);
  }
  return { vmk, epoch: head.epoch };
}

/** Sigilla un file chiave SRBK (usato nei test deterministici). */
export async function sealKeyFile(vmk, recoveryCode, epoch = 1, iterations = 1000) {
  if (!(vmk instanceof Uint8Array) || vmk.length !== VAULT_FORMAT.VMK_BYTES) {
    throw new VaultFormatError('bad_vmk', 'VMK deve essere di 32 byte');
  }
  const salt = crypto.getRandomValues(new Uint8Array(VAULT_FORMAT.SALT_BYTES));
  const nonce = crypto.getRandomValues(new Uint8Array(VAULT_FORMAT.NONCE_BYTES));
  const header = new Uint8Array(VAULT_FORMAT.KEYFILE_HEADER_BYTES);
  header.set(ENC.encode(VAULT_FORMAT.KEYFILE_MAGIC), 0);
  const view = new DataView(header.buffer);
  view.setUint8(4, VAULT_FORMAT.KEYFILE_VERSION);
  view.setUint8(5, VAULT_FORMAT.KDF_PBKDF2);
  view.setInt32(6, epoch, false);
  view.setInt32(10, iterations, false);
  view.setInt32(14, 0, false);
  view.setInt32(18, 1, false);

  const wrapKey = await deriveWrappingKey(recoveryCode, salt, iterations);
  const aad = concatBytes(header, salt, ENC.encode(VAULT_FORMAT.KEYFILE_AAD_INFO));
  const wrapped = new Uint8Array(await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: nonce, additionalData: aad, tagLength: 128 },
    wrapKey,
    vmk,
  ));
  return concatBytes(header, salt, nonce, wrapped);
}

/** Legge e valida l'header SRB1 (40 byte con CRC32). */
export function parseSrbHeader(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes || []);
  if (arr.length !== VAULT_FORMAT.SRB_HEADER_BYTES) {
    throw new VaultFormatError('bad_header', `header di ${arr.length} byte, attesi ${VAULT_FORMAT.SRB_HEADER_BYTES}`);
  }
  const magic = DEC.decode(arr.subarray(0, 4));
  if (magic !== VAULT_FORMAT.SRB_MAGIC) {
    throw new VaultFormatError('bad_header', `magic '${magic}' non riconosciuto`);
  }
  const view = new DataView(arr.buffer, arr.byteOffset, arr.byteLength);
  const version = view.getUint8(4);
  if (version !== VAULT_FORMAT.SRB_VERSION) {
    throw new VaultFormatError('bad_header', `versione ${version} non supportata`);
  }
  const expectedCrc = crc32(arr, VAULT_FORMAT.SRB_HEADER_BYTES - 4);
  const storedCrc = view.getUint32(VAULT_FORMAT.SRB_HEADER_BYTES - 4, false);
  if (expectedCrc !== storedCrc) {
    throw new VaultFormatError('bad_header', 'header corrotto (CRC)');
  }
  const flags = view.getUint8(5);
  const epoch = view.getInt32(8, false);
  const chunkSize = view.getInt32(12, false);
  const plaintextSize = Number(view.getBigInt64(16, false));
  const noncePrefix = arr.slice(24, 31);
  const chunkCount = view.getInt32(32, false);
  if (chunkSize < 1 || chunkSize > VAULT_FORMAT.MAX_CHUNK) {
    throw new VaultFormatError('bad_header', `chunkSize ${chunkSize} fuori intervallo`);
  }
  return { flags, epoch, chunkSize, plaintextSize, noncePrefix, chunkCount };
}

/** Deriva la chiave per singolo chunk: HMAC-SHA256(vmk, utf8(chunkId) || be32(epoch)). */
async function deriveChunkAesKey(vmk, chunkId, epoch, usages) {
  const hmacKey = await crypto.subtle.importKey(
    'raw',
    vmk,
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const rawKey = new Uint8Array(await crypto.subtle.sign(
    'HMAC',
    hmacKey,
    concatBytes(ENC.encode(chunkId), be32(epoch)),
  ));
  return crypto.subtle.importKey('raw', rawKey, { name: 'AES-GCM' }, false, usages);
}

/** Calcola l'id di un chunk (base64url dello SHA-256). */
export async function computeChunkId(plainBytes) {
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256', plainBytes));
  return bytesToBase64Url(hash);
}

/** Calcola lo SHA-256 hex di un buffer. */
export async function sha256Hex(bytes) {
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
  return bytesToHex(hash);
}

/** Sigilla un chunk nel formato `SrbkFormat.sealChunk` (usato nei test). */
export async function sealChunk(vmk, plainBytes, epoch = 1) {
  const plain = plainBytes instanceof Uint8Array ? plainBytes : new Uint8Array(plainBytes || []);
  const id = await computeChunkId(plain);
  const nonce = crypto.getRandomValues(new Uint8Array(VAULT_FORMAT.NONCE_BYTES));
  const aesKey = await deriveChunkAesKey(vmk, id, epoch, ['encrypt']);
  const aad = concatBytes(ENC.encode(id), be32(epoch), ENC.encode(VAULT_FORMAT.CHUNK_INFO));
  const body = new Uint8Array(await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: nonce, additionalData: aad, tagLength: 128 },
    aesKey,
    plain,
  ));
  return { id, blob: concatBytes(nonce, body) };
}

/** Apre un chunk SRB1 e verifica che SHA-256(plain) corrisponda a `chunkId`. */
export async function openChunk(vmk, blobBytes, chunkId, epoch = 1) {  const blob = blobBytes instanceof Uint8Array ? blobBytes : new Uint8Array(blobBytes || []);
  if (blob.length < VAULT_FORMAT.NONCE_BYTES + VAULT_FORMAT.TAG_BYTES) {
    throw new VaultFormatError('bad_chunk', 'chunk troppo corto');
  }
  const nonce = blob.subarray(0, VAULT_FORMAT.NONCE_BYTES);
  const body = blob.subarray(VAULT_FORMAT.NONCE_BYTES);
  const aesKey = await deriveChunkAesKey(vmk, chunkId, epoch, ['decrypt']);
  const aad = concatBytes(ENC.encode(chunkId), be32(epoch), ENC.encode(VAULT_FORMAT.CHUNK_INFO));
  let plainBuf;
  try {
    plainBuf = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: nonce, additionalData: aad, tagLength: 128 },
      aesKey,
      body,
    );
  } catch {
    throw new VaultFormatError('chunk_auth_failed', 'decifratura chunk fallita (tag AEAD o chunkId errato)');
  }
  const plain = new Uint8Array(plainBuf);
  const actualId = await computeChunkId(plain);
  if (actualId !== chunkId) {
    throw new VaultFormatError('chunk_id_mismatch', 'chunkId non corrisponde al contenuto decifrato');
  }
  return plain;
}

/** Costruisce l'header SRB1 di 40 byte (stessa struttura di SrbkFormat.header). */
export function buildSrbHeader({ epoch = 1, chunkSize, plaintextSize = 0, chunkCount = 1, noncePrefix }) {
  const prefix = noncePrefix instanceof Uint8Array ? noncePrefix : new Uint8Array(7);
  if (prefix.length !== 7) throw new VaultFormatError('bad_header', 'noncePrefix di 7 byte');
  const out = new Uint8Array(VAULT_FORMAT.SRB_HEADER_BYTES);
  out.set(ENC.encode(VAULT_FORMAT.SRB_MAGIC), 0);
  out[4] = VAULT_FORMAT.SRB_VERSION;
  out[5] = 1;
  const view = new DataView(out.buffer);
  view.setInt32(8, epoch, false);
  view.setInt32(12, chunkSize, false);
  view.setBigInt64(16, BigInt(plaintextSize), false);
  out.set(prefix, 24);
  view.setInt32(32, chunkCount, false);
  view.setUint32(36, crc32(out, 36) >>> 0, false);
  return out;
}

/**
 * Apre un container SRB1 come lo scrive `SrbStreamWriter`: chiave di stream
 * HMAC(vmk, "srbk/v1/stream" || be32(epoch)), nonce = prefix(7)||be32(index)||last,
 * AAD = header. I chunk nel file sono solo ciphertext||tag (il nonce non e' salvato).
 */
export async function openSrbContainer(vmk, containerBytes) {
  const arr = containerBytes instanceof Uint8Array ? containerBytes : new Uint8Array(containerBytes || []);
  if (arr.length < VAULT_FORMAT.SRB_HEADER_BYTES + VAULT_FORMAT.TAG_BYTES) {
    throw new VaultFormatError('bad_container', 'container troppo corto');
  }
  const header = arr.subarray(0, VAULT_FORMAT.SRB_HEADER_BYTES);
  const meta = parseSrbHeader(header);
  const body = arr.subarray(VAULT_FORMAT.SRB_HEADER_BYTES);

  const hmacKey = await crypto.subtle.importKey('raw', vmk, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const streamKey = new Uint8Array(await crypto.subtle.sign(
    'HMAC',
    hmacKey,
    concatBytes(ENC.encode('srbk/v1/stream'), be32(meta.epoch)),
  ));
  const aesKey = await crypto.subtle.importKey('raw', streamKey, { name: 'AES-GCM' }, false, ['decrypt']);

  const sizeKnown = (meta.flags & 1) === 1;
  if (!sizeKnown) {
    throw new VaultFormatError('bad_header', 'container senza dimensione nota: chunk non separabili');
  }
  const fullChunks = Math.floor(meta.plaintextSize / meta.chunkSize);
  const remainder = meta.plaintextSize % meta.chunkSize;
  const expected = fullChunks + (remainder > 0 ? 1 : 0);
  if (meta.chunkCount && meta.chunkCount !== expected) {
    throw new VaultFormatError('bad_header', `chunk dichiarati ${meta.chunkCount}, attesi ${expected}`);
  }

  const parts = [];
  let offset = 0;
  for (let i = 0; i < expected; i += 1) {
    const plainLen = i < fullChunks ? meta.chunkSize : remainder;
    const cipherLen = plainLen + VAULT_FORMAT.TAG_BYTES;
    if (offset + cipherLen > body.length) {
      throw new VaultFormatError('bad_container', `chunk ${i} troncato`);
    }
    const last = i === expected - 1;
    const nonce = new Uint8Array(VAULT_FORMAT.NONCE_BYTES);
    nonce.set(meta.noncePrefix, 0);
    new DataView(nonce.buffer).setInt32(7, i, false);
    nonce[11] = last ? 1 : 0;
    let plainBuf;
    try {
      plainBuf = await crypto.subtle.decrypt(
        { name: 'AES-GCM', iv: nonce, additionalData: header, tagLength: 128 },
        aesKey,
        body.subarray(offset, offset + cipherLen),
      );
    } catch {
      throw new VaultFormatError('chunk_auth_failed', 'decifratura chunk del container fallita (tag AEAD o header errato)');
    }
    parts.push(new Uint8Array(plainBuf));
    offset += cipherLen;
  }
  return { plain: concatBytes(...parts), header: meta };
}


