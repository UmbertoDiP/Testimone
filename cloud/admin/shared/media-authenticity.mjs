// Autenticita' di un media: una registrazione VERA ha byte, durata e segnale.
// Perche' esiste: un file da 0 byte o una traccia di silenzio digitale non e' "una registrazione":
// e' un bug travestito da dato. Il pannello lo deve dichiarare, non mostrarlo come riuscito.

export const MEDIA_VERDICTS = Object.freeze({
  OK: 'ok',
  SILENT: 'silent',
  TOO_SMALL: 'too_small',
  TOO_SHORT: 'too_short',
  UNDECODABLE: 'undecodable',
  MISSING: 'missing',
  UNKNOWN: 'unknown',
});

// Soglie dichiarate (un valore vincolante ha un test che fallisce se cambia).
export const MIN_BYTES = 1024;          // sotto 1 KB nessun encoder produce una registrazione utile
export const MIN_DURATION_MS = 300;     // sotto 0,3 s e' un tasto premuto, non una voce
export const SILENCE_RMS = 0.0035;      // circa -49 dBFS: sotto e' silenzio digitale
export const NEAR_EMPTY_RATIO = 0.6;    // oltre il 60% dei campioni a zero = traccia vuota

export const VERDICT_LABELS = Object.freeze({
  ok: 'verificato: audio presente',
  silent: 'silenzio: nessun segnale registrato',
  too_small: 'file troppo piccolo per essere una registrazione',
  too_short: 'durata troppo breve per essere una registrazione',
  undecodable: 'formato non decodificabile: impossibile verificare',
  missing: 'file assente: nessun byte da verificare',
  unknown: 'non verificato',
});

export function describeVerdict(verdict) {
  return VERDICT_LABELS[verdict] || VERDICT_LABELS.unknown;
}

// Un verdetto "ok" e' l'unico che autorizza a dire "registrazione verificata".
export function isVerified(verdict) {
  return verdict === MEDIA_VERDICTS.OK;
}

export function isPlayableVerdict(verdict) {
  return verdict === MEDIA_VERDICTS.OK || verdict === MEDIA_VERDICTS.SILENT;
}

/**
 * Classifica un media dai dati MISURATI (mai da un'ipotesi).
 * `rms` e `nearEmptyRatio` arrivano dalla sonda WebAudio; se mancano il verdetto e' `unknown`,
 * non `ok`: senza misura non si dichiara nulla.
 */
export function classifyMedia({
  bytes = 0,
  durationMs = null,
  rms = null,
  nearEmptyRatio = null,
  kind = 'audio',
  decodable = true,
  probed = false,
} = {}) {
  const size = Number(bytes);
  const sizeOk = Number.isFinite(size) ? size : 0;
  const out = { bytes: sizeOk, durationMs, rms, nearEmptyRatio, kind, verdict: MEDIA_VERDICTS.UNKNOWN };

  if (sizeOk <= 0) return { ...out, verdict: MEDIA_VERDICTS.MISSING };
  if (sizeOk < MIN_BYTES) return { ...out, verdict: MEDIA_VERDICTS.TOO_SMALL };
  if (decodable === false) return { ...out, verdict: MEDIA_VERDICTS.UNDECODABLE };

  const timed = kind === 'audio' || kind === 'video';
  if (timed) {
    const d = Number(durationMs);
    if (Number.isFinite(d) && d > 0 && d < MIN_DURATION_MS) {
      return { ...out, verdict: MEDIA_VERDICTS.TOO_SHORT };
    }
  }

  // Immagini e documenti: la dimensione basta, non c'e' segnale da misurare.
  if (!timed) return { ...out, verdict: MEDIA_VERDICTS.OK };

  if (!probed || rms === null || !Number.isFinite(Number(rms))) {
    return { ...out, verdict: MEDIA_VERDICTS.UNKNOWN };
  }
  const level = Number(rms);
  const emptyRatio = Number(nearEmptyRatio);
  if (level < SILENCE_RMS) return { ...out, verdict: MEDIA_VERDICTS.SILENT };
  if (Number.isFinite(emptyRatio) && emptyRatio > NEAR_EMPTY_RATIO && level < SILENCE_RMS * 3) {
    return { ...out, verdict: MEDIA_VERDICTS.SILENT };
  }
  return { ...out, verdict: MEDIA_VERDICTS.OK };
}

// Riepilogo per il pannello: conta per verdetto e dice quanti NON sono verificati.
export function summarizeVerdicts(verdicts = []) {
  const counts = {};
  for (const v of verdicts) {
    const key = MEDIA_VERDICTS[String(v || '').toUpperCase()] || v || MEDIA_VERDICTS.UNKNOWN;
    counts[key] = (counts[key] || 0) + 1;
  }
  const total = verdicts.length;
  const verified = counts[MEDIA_VERDICTS.OK] || 0;
  return {
    total,
    verified,
    failed: total - verified,
    counts,
    label: total === 0 ? 'nessun media da verificare' : `${verified}/${total} verificati`,
  };
}
