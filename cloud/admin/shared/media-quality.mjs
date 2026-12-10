// T-213b — verdetto di qualita' di un audio, lato pannello.
//
// Perche' vive qui: il pannello deve dire la stessa cosa che dice l'app davanti alla stessa
// registrazione (silenzio digitale, file troncato). I valori sono quelli scritti da
// `RecordingQuality.Verdict` nel vault: se il Kotlin cambia, il test di parita' fallisce.

export const QUALITY_VERDICTS = Object.freeze({
  OK: 'OK',
  TOO_SMALL: 'TOO_SMALL',
  TOO_SHORT: 'TOO_SHORT',
  LOW_SIGNAL: 'LOW_SIGNAL',
  UNKNOWN: 'UNKNOWN',
});

/** Soglie dichiarate dall'app: servono solo per spiegare il numero nel tooltip, non per decidere. */
export const QUALITY_THRESHOLDS = Object.freeze({
  MIN_BYTES: 1024,
  MIN_DURATION_MS: 300,
  MIN_BYTES_PER_SECOND: 1500,
});

const LABELS = Object.freeze({
  OK: 'audio verificato',
  TOO_SMALL: 'file troppo piccolo',
  TOO_SHORT: 'registrazione troppo corta',
  LOW_SIGNAL: 'segnale assente o troppo basso',
  UNKNOWN: 'non misurato',
});

/**
 * Verdetto leggibile per una riga media.
 *
 * - `key`    : uno dei QUALITY_VERDICTS, oppure `UNMEASURED` quando il manifest non lo dichiara
 * - `tone`   : `ok` | `warn` | `bad` | `muted` (lo stile vive in styles.css)
 * - `needsAttention`: true solo quando il file non e' utilizzabile
 * - `detail` : numeri misurati, da mettere nel title (mai un aggettivo senza numero)
 */
export function mediaQualityOf(item) {
  const raw = item && typeof item.quality === 'string' ? item.quality.trim().toUpperCase() : '';
  const bps = Number(item && item.qualityBytesPerSecond);
  const measuredBps = Number.isFinite(bps) && bps > 0 ? bps : null;
  const key = raw && Object.prototype.hasOwnProperty.call(QUALITY_VERDICTS, raw) ? raw : null;

  if (!key) {
    return {
      key: 'UNMEASURED',
      label: LABELS.UNKNOWN,
      tone: 'muted',
      needsAttention: false,
      detail: 'l\'app non ha misurato questa registrazione: nessun verdetto dichiarato',
    };
  }

  const tone = key === QUALITY_VERDICTS.OK
    ? 'ok'
    : (key === QUALITY_VERDICTS.TOO_SMALL ? 'bad' : 'warn');
  const parts = [LABELS[key]];
  if (measuredBps != null) parts.push(`${measuredBps} B/s`);
  return {
    key,
    label: LABELS[key],
    tone,
    needsAttention: key !== QUALITY_VERDICTS.OK && key !== QUALITY_VERDICTS.UNKNOWN,
    detail: parts.join(' · ') + ` (minimo dichiarato ${QUALITY_THRESHOLDS.MIN_BYTES_PER_SECOND} B/s)`,
  };
}
