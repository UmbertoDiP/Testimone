// Testimone — tassonomia media condivisa (equivalente JS di `MediaKinds.kt` di T5).
// Nessuna conversione lato server: mappa estensioni e MIME ai tipi canonici del prodotto.

export const MEDIA_KINDS = Object.freeze({
  AUDIO: 'audio',
  VIDEO: 'video',
  IMAGE: 'image',
  DOCUMENT: 'document',
  TEXT: 'text',
});

const EXTENSION_MAP = Object.freeze({
  // Audio
  opus: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/ogg' },
  ogg: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/ogg' },
  oga: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/ogg' },
  m4a: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/mp4' },
  aac: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/aac' },
  mp3: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/mpeg' },
  wav: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/wav' },
  amr: { kind: MEDIA_KINDS.AUDIO, mime: 'audio/amr' },
  // Video
  mp4: { kind: MEDIA_KINDS.VIDEO, mime: 'video/mp4' },
  '3gp': { kind: MEDIA_KINDS.VIDEO, mime: 'video/3gpp' },
  webm: { kind: MEDIA_KINDS.VIDEO, mime: 'video/webm' },
  mkv: { kind: MEDIA_KINDS.VIDEO, mime: 'video/x-matroska' },
  mov: { kind: MEDIA_KINDS.VIDEO, mime: 'video/quicktime' },
  // Image
  jpg: { kind: MEDIA_KINDS.IMAGE, mime: 'image/jpeg' },
  jpeg: { kind: MEDIA_KINDS.IMAGE, mime: 'image/jpeg' },
  png: { kind: MEDIA_KINDS.IMAGE, mime: 'image/png' },
  webp: { kind: MEDIA_KINDS.IMAGE, mime: 'image/webp' },
  gif: { kind: MEDIA_KINDS.IMAGE, mime: 'image/gif' },
  heic: { kind: MEDIA_KINDS.IMAGE, mime: 'image/heic' },
  heif: { kind: MEDIA_KINDS.IMAGE, mime: 'image/heic' },
  bmp: { kind: MEDIA_KINDS.IMAGE, mime: 'image/bmp' },
  // Document
  pdf: { kind: MEDIA_KINDS.DOCUMENT, mime: 'application/pdf' },
  vcf: { kind: MEDIA_KINDS.DOCUMENT, mime: 'text/vcard' },
  txt: { kind: MEDIA_KINDS.DOCUMENT, mime: 'text/plain' },
  csv: { kind: MEDIA_KINDS.DOCUMENT, mime: 'text/csv' },
  doc: { kind: MEDIA_KINDS.DOCUMENT, mime: 'application/msword' },
  docx: {
    kind: MEDIA_KINDS.DOCUMENT,
    mime: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  },
  xls: { kind: MEDIA_KINDS.DOCUMENT, mime: 'application/vnd.ms-excel' },
  xlsx: {
    kind: MEDIA_KINDS.DOCUMENT,
    mime: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  },
  ppt: { kind: MEDIA_KINDS.DOCUMENT, mime: 'application/vnd.ms-powerpoint' },
  pptx: {
    kind: MEDIA_KINDS.DOCUMENT,
    mime: 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
  },
});

const SAFE_DOCUMENT_MIMES = new Set([
  'application/pdf',
  'text/vcard',
  'text/x-vcard',
]);

/** Risolve `{ kind, mime }` dal nome file (es. `PTT-2026-WA0001.opus`), o `null` se ignoto. */
export function mediaFromName(fileName) {
  if (!fileName || typeof fileName !== 'string') return null;
  const cleanName = fileName.split('/').pop().split('\\').pop();
  const dotIndex = cleanName.lastIndexOf('.');
  if (dotIndex <= 0 || dotIndex === cleanName.length - 1) return null;
  const ext = cleanName.slice(dotIndex + 1).toLowerCase();
  return EXTENSION_MAP[ext] || null;
}

/** Restituisce il tipo canonico (`audio`, `video`, `image`, `document`) dato un MIME. */
export function kindOfMime(mime) {
  if (!mime || typeof mime !== 'string') return MEDIA_KINDS.DOCUMENT;
  const normalized = mime.trim().toLowerCase();
  if (!normalized) return MEDIA_KINDS.DOCUMENT;
  if (normalized.startsWith('audio/')) return MEDIA_KINDS.AUDIO;
  if (normalized.startsWith('video/')) return MEDIA_KINDS.VIDEO;
  if (normalized.startsWith('image/')) return MEDIA_KINDS.IMAGE;
  return MEDIA_KINDS.DOCUMENT;
}

/** Risolve tipo e MIME effettivi per un messaggio o record. */
export function resolveMediaDescriptor({ media, mediaKind, mediaMime, mediaName, path }) {
  const nameHint = mediaName || path || '';
  const fromExt = mediaFromName(nameHint);
  const rawMime = typeof mediaMime === 'string' && mediaMime.trim() ? mediaMime.trim().toLowerCase() : null;
  const mime = rawMime || (fromExt && fromExt.mime) || null;
  const rawKind = typeof mediaKind === 'string' && mediaKind.trim() ? mediaKind.trim().toLowerCase() : null;

  if (!media && !rawKind && !mime && !fromExt) {
    return { kind: MEDIA_KINDS.TEXT, mime: null };
  }
  const kind = rawKind && Object.values(MEDIA_KINDS).includes(rawKind)
    ? rawKind
    : (mime ? kindOfMime(mime) : (fromExt ? fromExt.kind : MEDIA_KINDS.DOCUMENT));
  return { kind, mime: mime || 'application/octet-stream' };
}

/** Verifica se un documento puo' essere aperto direttamente nel browser in sicurezza. */
export function isSafeDocumentMime(mime) {
  if (!mime || typeof mime !== 'string') return false;
  const base = mime.split(';')[0].trim().toLowerCase();
  if (SAFE_DOCUMENT_MIMES.has(base)) return true;
  if (base.startsWith('text/')) return true;
  return false;
}

/** Verifica supporto nativo del browser per audio/video/immagine senza conversione. */
export function checkBrowserMediaSupport(kind, mime, probeElFactory = null) {
  if (!mime) return { supported: false, reason: 'MIME non dichiarato' };
  const base = mime.split(';')[0].trim().toLowerCase();
  if (kind === MEDIA_KINDS.IMAGE) {
    // Formati raster web nativi; HEIC/HEIF non sono supportati su Chrome/Firefox/Edge desktop
    const webImages = new Set(['image/jpeg', 'image/png', 'image/webp', 'image/gif', 'image/bmp', 'image/svg+xml']);
    if (webImages.has(base)) return { supported: true, mime: base };
    return { supported: false, mime: base };
  }
  if (kind === MEDIA_KINDS.AUDIO || kind === MEDIA_KINDS.VIDEO) {
    const createEl = probeElFactory || ((tag) => (typeof document !== 'undefined' ? document.createElement(tag) : null));
    const el = createEl(kind === MEDIA_KINDS.AUDIO ? 'audio' : 'video');
    if (el && typeof el.canPlayType === 'function') {
      const res = el.canPlayType(base);
      if (res === 'probably' || res === 'maybe') return { supported: true, mime: base };
      return { supported: false, mime: base };
    }
    // Fallback ambiente headless senza DOM
    const commonPlayable = new Set([
      'audio/ogg', 'audio/mp4', 'audio/mpeg', 'audio/wav', 'audio/aac', 'audio/webm',
      'video/mp4', 'video/webm', 'video/ogg',
    ]);
    return { supported: commonPlayable.has(base), mime: base };
  }
  return { supported: isSafeDocumentMime(base), mime: base };
}

