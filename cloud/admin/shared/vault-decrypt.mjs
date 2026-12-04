// Testimone — orchestratore di decifratura nel browser (zero-knowledge).
// Scarica keyfile (`k-*`), manifest (`m-*`) e chunk dal Worker via fetch iniettato;
// decifra SOLO in memoria; mai plaintext su disco o localStorage.

import {
  VaultFormatError,
  concatBytes,
  deriveVmk,
  openChunk,
  openSrbContainer,
  sha256Hex,
} from './vault-format.mjs';

const DEC = new TextDecoder();

const PREFIX_TO_KIND = {
  'k-': 'keyfile',
  'm-': 'manifest',
  'f-': 'file',
  'a-': 'audio',
};

/** Seleziona il backup piu' recente per `kind` esplicito o prefisso id (`k-` keyfile, `m-` manifest). */
export function pickLatestByPrefix(rows, prefix) {
  const expectedKind = PREFIX_TO_KIND[prefix] || null;
  const list = (Array.isArray(rows) ? rows : [])
    .filter((r) => r && (
      (expectedKind && r.kind === expectedKind)
      || (typeof r.id === 'string' && r.id.startsWith(prefix))
    ))
    .sort((a, b) => String(b.creato || '').localeCompare(String(a.creato || '')));
  return list[0] || null;
}

/** Deriva la VMK dal keyfile e dal codice di recupero (usato dal pannello). */
export async function unlockVmk(keyBytes, recoveryCode) {
  return deriveVmk(recoveryCode, keyBytes);
}

/** Decifra un singolo chunk già scaricato (usato dal pannello per media e metadati). */
export async function decryptChunk(vmk, blob, chunkId, epoch = 1) {
  const bytes = blob instanceof Uint8Array ? blob : new Uint8Array(blob || []);
  if (isSrbContainer(bytes)) {
    return (await openSrbContainer(vmk, bytes)).plain;
  }
  return openChunk(vmk, bytes, chunkId, epoch);
}

/** Vero se i byte iniziano con il magic del container SRB1. */
function isSrbContainer(bytes) {
  return bytes.length >= 4 && bytes[0] === 0x53 && bytes[1] === 0x52 && bytes[2] === 0x42 && bytes[3] === 0x31;
}

/** Decifra e valida il JSON del manifest `shiftrecorder.backup.v1`. */
export async function decryptManifest(vmk, manifestBlob, chunkId, epoch = 1) {
  const blob = manifestBlob instanceof Uint8Array ? manifestBlob : new Uint8Array(manifestBlob || []);
  const plain = isSrbContainer(blob)
    ? (await openSrbContainer(vmk, blob)).plain
    : await openChunk(vmk, blob, chunkId, epoch);
  let doc = null;
  try {
    doc = JSON.parse(DEC.decode(plain));
  } catch {
    throw new VaultFormatError('corrupt_manifest', 'manifest decifrato non e un JSON valido');
  }
  if (!doc || typeof doc !== 'object' || !Array.isArray(doc.files)) {
    throw new VaultFormatError('corrupt_manifest', 'manifest privo del campo files');
  }
  return doc;
}

/**
 * Decifra un file del manifest. L'app carica un container SRB1 per file con id
 * `f-<sha256 plaintext, 56 hex>`: si scarica il container, si aprono i chunk in ordine
 * (AAD = header) e si verifica lo SHA-256 finale.
 */
export async function decryptFile({ vmk, epoch, entry, fetchChunkBytes, fetchBlob }) {
  if (!entry || !Array.isArray(entry.chunks) || !entry.chunks.length) {
    throw new VaultFormatError('bad_entry', 'voce manifest priva di chunk');
  }
  const getBlob = fetchBlob || fetchChunkBytes;
  const sha = String(entry.sha256 || '').toLowerCase();
  let full = null;
  if (sha.length >= 56 && typeof getBlob === 'function') {
    try {
      const container = await getBlob('f-' + sha.slice(0, 56));
      if (container && container.length > 40) {
        full = (await openSrbContainer(vmk, container)).plain;
      }
    } catch (e) {
      full = null;
    }
  }
  if (!full) {
    const parts = [];
    for (const chunkId of entry.chunks) {
      const blob = await getBlob(chunkId);
      parts.push(await openChunk(vmk, blob, chunkId, epoch));
    }
    full = concatBytes(...parts);
  }
  if (entry.sha256) {
    const actual = await sha256Hex(full);
    if (actual !== String(entry.sha256).toLowerCase()) {
      throw new VaultFormatError('sha256_mismatch', `SHA-256 non corrisponde per ${entry.path}`);
    }
  }
  return full;
}

/**
 * Sblocca il vault del proprietario:
 * 1. legge la lista `/api/my/backups`
 * 2. scarica `k-*` piu' recente -> `deriveVmk(recoveryCode, keyBytes)`
 * 3. scarica `m-*` piu' recente -> `decryptManifest`
 * Restituisce `{ vmk, epoch, manifest, recordings, messages, groups }`.
 */
export async function unlockVault({ recoveryCode, apiOrigin, token, fetchImpl = fetch }) {
  const headers = token ? { authorization: 'Bearer ' + token } : {};
  const listRes = await fetchImpl(apiOrigin + '/api/my/backups', { headers, cache: 'no-store' });
  if (!listRes.ok) {
    throw new VaultFormatError('backups_fetch_failed', 'impossibile leggere i backup: HTTP ' + listRes.status);
  }
  const listBody = await listRes.json();
  const rows = Array.isArray(listBody && listBody.rows) ? listBody.rows : [];
  const keyRow = pickLatestByPrefix(rows, 'k-');
  const manifestRow = pickLatestByPrefix(rows, 'm-');
  if (!keyRow) throw new VaultFormatError('no_keyfile', 'nessun file chiave (k-*) trovato nel cloud');
  if (!manifestRow) throw new VaultFormatError('no_manifest', 'nessun manifest (m-*) trovato nel cloud');

  const fetchBlob = async (id) => {
    const res = await fetchImpl(apiOrigin + '/api/backups/' + encodeURIComponent(id) + '/blob', {
      headers,
      cache: 'no-store',
    });
    if (!res.ok) throw new VaultFormatError('blob_fetch_failed', `blob ${id} non leggibile: HTTP ${res.status}`);
    return new Uint8Array(await res.arrayBuffer());
  };

  const keyBytes = await fetchBlob(keyRow.id);
  const { vmk, epoch } = await deriveVmk(recoveryCode, keyBytes);
  const manifestBlob = await fetchBlob(manifestRow.id);
  const manifestChunkId = manifestRow.id.slice(2);
  const manifest = await decryptManifest(vmk, manifestBlob, manifestChunkId, epoch);

  const files = manifest.files || [];
  const recordings = files.filter((f) => f.kind === 'audio' || f.kind === 'recording');
  const messages = files.filter((f) => f.kind === 'messages' || f.kind === 'message');
  const groups = Array.isArray(manifest.groups) ? manifest.groups : [];

  return { vmk, epoch, manifest, recordings, messages, groups, fetchBlob };
}

