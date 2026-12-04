// Testimone — player audio in memoria (decifratura nel browser, mai file temporanei in chiaro).
// Cap di sicurezza 200 MB: oltre soglia restituisce errore esplicito `audio_too_large`.

import { VaultFormatError } from './vault-format.mjs';
import { decryptFile } from './vault-decrypt.mjs';

export const MAX_AUDIO_BYTES = 200 * 1024 * 1024;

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
  const declaredSize = Number(entry && entry.sizeBytes) || 0;
  if (declaredSize > maxBytes) {
    throw new VaultFormatError(
      'audio_too_large',
      `audio oltre la soglia di sicurezza (${Math.round(declaredSize / (1024 * 1024))} MB > ${Math.round(maxBytes / (1024 * 1024))} MB)`,
    );
  }
  const plain = await decryptFile({ vmk, epoch, entry, fetchChunkBytes });
  if (plain.length > maxBytes) {
    throw new VaultFormatError(
      'audio_too_large',
      `audio decifrato oltre la soglia di sicurezza (${plain.length} byte)`,
    );
  }
  const blob = new Blob([plain], { type: mime });
  const url = createObjectURL(blob);
  return {
    state: 'ready',
    url,
    bytes: plain.length,
    mime,
    revoke() {
      try { revokeObjectURL(url); } catch { /* noop */ }
    },
  };
}

