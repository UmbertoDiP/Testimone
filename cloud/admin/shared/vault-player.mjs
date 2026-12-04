// Testimone — player media in memoria (decifratura nel browser, mai file temporanei in chiaro).
// Cap di sicurezza 200 MB: oltre soglia restituisce errore esplicito `media_too_large` / `audio_too_large`.

import { VaultFormatError } from './vault-format.mjs';
import { decryptFile } from './vault-decrypt.mjs';
import { kindOfMime, isSafeDocumentMime, MEDIA_KINDS } from './media-kinds.mjs';

export const MAX_MEDIA_BYTES = 200 * 1024 * 1024;
export const MAX_AUDIO_BYTES = MAX_MEDIA_BYTES;

/**
 * Decifra un file media (audio, video, immagine o documento sicuro) in memoria
 * e crea un Object URL temporaneo nel formato originale, senza alcuna conversione.
 * Restituisce `{ state: 'ready', kind, url, bytes, mime, revoke }` oppure lancia `VaultFormatError`.
 */
export async function loadDecryptedMedia({
  vmk,
  epoch,
  entry,
  fetchChunkBytes,
  maxBytes = MAX_MEDIA_BYTES,
  mime = 'application/octet-stream',
  kind = null,
  errorCodeTooLarge = 'media_too_large',
  createObjectURL = (blob) => URL.createObjectURL(blob),
  revokeObjectURL = (url) => URL.revokeObjectURL(url),
}) {
  const resolvedKind = kind || kindOfMime(mime);
  if (resolvedKind === MEDIA_KINDS.DOCUMENT && !isSafeDocumentMime(mime)) {
    throw new VaultFormatError(
      'unsafe_document_mime',
      `tipo documento non apribile in sicurezza nel browser (${mime})`,
    );
  }
  const declaredSize = Number(entry && entry.sizeBytes) || 0;
  if (declaredSize > maxBytes) {
    throw new VaultFormatError(
      errorCodeTooLarge,
      `file oltre la soglia di sicurezza (${Math.round(declaredSize / (1024 * 1024))} MB > ${Math.round(maxBytes / (1024 * 1024))} MB)`,
    );
  }
  const plain = await decryptFile({ vmk, epoch, entry, fetchChunkBytes });
  if (plain.length > maxBytes) {
    throw new VaultFormatError(
      errorCodeTooLarge,
      `file decifrato oltre la soglia di sicurezza (${plain.length} byte)`,
    );
  }
  const blob = new Blob([plain], { type: mime });
  const url = createObjectURL(blob);
  return {
    state: 'ready',
    kind: resolvedKind,
    url,
    bytes: plain.length,
    mime,
    revoke() {
      try { revokeObjectURL(url); } catch { /* noop */ }
    },
  };
}

/**
 * Decifra un file audio in memoria e crea un Object URL temporaneo per `<audio>`.
 * Restituisce `{ state: 'ready', url, bytes, mime, revoke }` oppure lancia `VaultFormatError`.
 */
export async function loadDecryptedAudio({
  vmk,
  epoch,
  entry,
  fetchChunkBytes,
  maxBytes = MAX_AUDIO_BYTES,
  mime = 'audio/mp4',
  createObjectURL = (blob) => URL.createObjectURL(blob),
  revokeObjectURL = (url) => URL.revokeObjectURL(url),
}) {
  return loadDecryptedMedia({
    vmk,
    epoch,
    entry,
    fetchChunkBytes,
    maxBytes,
    mime,
    kind: MEDIA_KINDS.AUDIO,
    errorCodeTooLarge: 'audio_too_large',
    createObjectURL,
    revokeObjectURL,
  });
}

