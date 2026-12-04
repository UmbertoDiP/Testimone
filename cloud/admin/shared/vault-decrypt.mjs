// Testimone — orchestratore di decifratura nel browser (zero-knowledge).
// Scarica keyfile (`k-*`), manifest (`m-*`) e chunk dal Worker via fetch iniettato;
// decifra SOLO in memoria; mai plaintext su disco o localStorage.

import {
  VaultFormatError,
  concatBytes,
  deriveVmk,
  openChunk,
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
  return openChunk(vmk, blob, chunkId, epoch);
}

/** Decifra e valida il JSON del manifest `shiftrecorder.backup.v1`. */
export async function decryptManifest(vmk, manifestBlob, chunkId, epoch = 1) {
  const plain = await openChunk(vmk, manifestBlob, chunkId, epoch);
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

/** Decifra un file del manifest assemblando i suoi chunk e verificando lo SHA-256 finale. */
export async function decryptFile({ vmk, epoch, entry, fetchChunkBytes }) {
  if (!entry || !Array.isArray(entry.chunks) || !entry.chunks.length) {
    throw new VaultFormatError('bad_entry', 'voce manifest priva di chunk');
  }
  const parts = [];
  for (const chunkId of entry.chunks) {
    const blob = await fetchChunkBytes(chunkId);
    const plain = await openChunk(vmk, blob, chunkId, epoch);
    parts.push(plain);
  }
  const full = concatBytes(...parts);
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

