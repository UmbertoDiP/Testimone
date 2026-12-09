// Sonda di autenticita' nel browser: decodifica i byte decifrati e misura il segnale.
// Perche' esiste: byte > 0 non significa "registrazione"; serve durata, RMS e quota di campioni a zero.
// Se WebAudio non e' disponibile il verdetto resta `unknown` (mai un `ok` dedotto).

export const PROBE_SAMPLE_LIMIT = 4_000_000; // ~90 s a 44,1 kHz stereo: oltre, si campiona a passi

export function hasAudioContext() {
  try {
    return typeof window !== 'undefined' && (window.AudioContext || window.webkitAudioContext);
  } catch {
    return false;
  }
}

/**
 * Misura un blob audio/video: durata, RMS, quota di campioni quasi nulli.
 * Restituisce `{ decodable, durationMs, rms, nearEmptyRatio, channels, sampleRate }`.
 */
export async function probeMediaBlob(blob, { AudioCtx = null } = {}) {
  const Ctx = AudioCtx || (hasAudioContext() ? (window.AudioContext || window.webkitAudioContext) : null);
  if (!Ctx || !blob) return { decodable: false, durationMs: null, rms: null, nearEmptyRatio: null };
  let ctx = null;
  try {
    ctx = new Ctx();
    const buf = await blob.arrayBuffer();
    const audio = await ctx.decodeAudioData(buf.slice(0));
    const channels = Math.max(1, audio.numberOfChannels);
    const total = audio.length * channels;
    const step = Math.max(1, Math.floor(total / PROBE_SAMPLE_LIMIT));
    let sumSq = 0;
    let nearZero = 0;
    let counted = 0;
    for (let c = 0; c < channels; c += 1) {
      const data = audio.getChannelData(c);
      for (let i = 0; i < data.length; i += step) {
        const v = data[i];
        sumSq += v * v;
        if (Math.abs(v) < 1e-4) nearZero += 1;
        counted += 1;
      }
    }
    const rms = counted ? Math.sqrt(sumSq / counted) : 0;
    return {
      decodable: true,
      durationMs: Math.round(audio.duration * 1000),
      rms: Number(rms.toFixed(6)),
      nearEmptyRatio: counted ? Number((nearZero / counted).toFixed(3)) : null,
      channels,
      sampleRate: audio.sampleRate,
    };
  } catch {
    // Un formato che il browser non sa decodificare non e' "silenzio": e' non verificabile.
    return { decodable: false, durationMs: null, rms: null, nearEmptyRatio: null };
  } finally {
    try { if (ctx && ctx.close) await ctx.close(); } catch { /* nulla da chiudere */ }
  }
}
