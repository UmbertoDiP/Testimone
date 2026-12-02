// Lettura dello snapshot dal KV: UNA implementazione, usata dal Worker standalone e dalla
// Pages Function (stesso codice, due punti d'ingresso). Nessun segreto qui: il KV arriva da `env`.
//
// Fail-closed: se il binding manca, se la chiave manca o se il JSON e' rotto, si risponde con un
// errore ESPLICITO (mai uno stato vuoto spacciato per valido).

import { staleInfo, THRESHOLDS } from './format.mjs';
import { resolveAudience, applyAudience } from './audience.mjs';

export const STATE_KEY = 'state';

function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'content-type': 'application/json; charset=utf-8',
      'cache-control': 'no-store',
      // Il corpo dipende da CHI guarda (admin/viewer): mai una cache condivisa.
      vary: 'Cf-Access-Jwt-Assertion, Cf-Access-Authenticated-User-Email',
    },
  });
}

export async function handleState(request, env, opts = {}) {
  const now = typeof opts.now === 'number' ? opts.now : Date.now();
  const thresholds = opts.thresholds || THRESHOLDS;
  const key = opts.key || STATE_KEY;

  let pathname = '/';
  try { pathname = new URL(request.url).pathname; } catch { /* URL non valido: si prosegue */ }
  if (pathname !== '/api/state') return json({ error: 'not found', reason: 'percorso non previsto: ' + pathname }, 404);
  if (request.method !== 'GET' && request.method !== 'HEAD') {
    return json({ error: 'method not allowed', reason: 'solo GET' }, 405);
  }

  const kv = env && env.GENOMA_STATE;
  if (!kv || typeof kv.get !== 'function') {
    return json({ error: 'fonte non disponibile', reason: 'binding KV "GENOMA_STATE" assente sul progetto', generatedAt: null }, 503);
  }

  let raw = null;
  try {
    raw = await kv.get(key);
  } catch (e) {
    return json({ error: 'lettura KV fallita', reason: String((e && e.message) || e), generatedAt: null }, 502);
  }
  if (!raw) {
    return json({ error: 'fonte non disponibile', reason: 'nessuno snapshot pubblicato (chiave "' + key + '" assente)', generatedAt: null }, 503);
  }

  let snapshot = null;
  try { snapshot = JSON.parse(raw); } catch (e) {
    return json({ error: 'snapshot non valido', reason: 'JSON non leggibile: ' + String((e && e.message) || e), generatedAt: null }, 502);
  }

  const fresh = staleInfo(snapshot.generatedAt, now, thresholds);
  // Il pubblico decide COSA vedi (admin/viewer): filtro server-side, mai nascosto solo in UI.
  const audience = opts.audience || resolveAudience(request, env || {});
  const body = applyAudience(
    { ...snapshot, servedAt: new Date(now).toISOString(), staleness: fresh },
    audience,
  );
  return json(body, 200);
}
