// Testimone — versions: registra la versione DAVVERO servita (pannello/app) nella tabella D1.
//
// Perche' esiste (R-897): la tabella `versions` restava VUOTA. Il pannello la legge in /api/state
// (sezione "Versioni") ma nessun percorso SCRIVEVA mai una riga alla release: contatore a 0 mentre
// la produzione serviva la 0.1.3. Qui c'e' l'unico scrittore, admin-only, idempotente su
// (channel, version): un secondo POST identico NON crea un duplicato.
//
// Pattern: lo stesso di `track.js`/`backupCreate` (query D1 dirette, fail-closed con `reason`).
// Nessun dato personale: solo canale, versione, build, data. Vedi `migrations/0003_versions_unique.sql`
// per l'indice che rende l'upsert idempotente.

const VERSION_RE = /^\d+\.\d+\.\d+(?:[-+][0-9A-Za-z.-]{1,20})?$/;
const CHANNEL_RE = /^[a-z0-9][a-z0-9._-]{0,39}$/i;
// ISO 8601: data sola oppure data+ora con offset/Z. Validata con Date.parse, mai solo a regex.
const ISO_RE = /^\d{4}-\d{2}-\d{2}(?:[T ]\d{2}:\d{2}(?::\d{2}(?:\.\d{1,3})?)?(?:Z|[+-]\d{2}:?\d{2})?)?$/;

function fail(status, code, reason) {
  return { status, body: { ok: false, error: code, code, reason } };
}

function isValidIso(value) {
  if (typeof value !== "string") return false;
  const s = value.trim();
  if (!s || s.length > 40 || !ISO_RE.test(s)) return false;
  return Number.isFinite(Date.parse(s));
}

// Stesso codice-version usato dalla CI (0.1.3 -> 103): un build assente diventa un valore reale.
export function deriveBuild(version) {
  const m = /^(\d+)\.(\d+)\.(\d+)/.exec(String(version || ""));
  if (!m) return 0;
  return Number(m[1]) * 10000 + Number(m[2]) * 100 + Number(m[3]);
}

/**
 * POST /api/versions — { channel?, version, build?, publishedAt?, minSupported? }.
 * Admin-only (il router usa requireAdmin): qui si ricontrolla il ruolo, fail-closed.
 * Risponde 201 alla prima riga, 200 quando la stessa (channel, version) esiste gia' (idempotente).
 */
export async function handleVersionsPost(request, env, auth = {}) {
  if (!String(auth.ownerKey || "").trim()) return fail(401, "unauthorized", "serve una sessione admin");
  if (auth.isAdmin !== true) return fail(403, "not_admin", "ruolo admin richiesto");
  if (!env || !env.DB || typeof env.DB.prepare !== "function") {
    return fail(503, "db_missing", "binding D1 assente");
  }

  let body;
  try {
    body = await request.json();
  } catch {
    return fail(400, "invalid_json", "atteso JSON { channel, version, build, publishedAt, minSupported }");
  }
  if (!body || typeof body !== "object" || Array.isArray(body)) {
    return fail(400, "invalid_payload", "corpo non valido");
  }

  const channelRaw = body.channel === undefined ? "stable" : body.channel;
  if (typeof channelRaw !== "string" || !CHANNEL_RE.test(channelRaw.trim())) {
    return fail(400, "invalid_channel", "channel non valido (1-40 caratteri A-Z a-z 0-9 . _ -)");
  }
  const channel = channelRaw.trim().toLowerCase();

  const versionRaw = body.version;
  if (typeof versionRaw !== "string") {
    return fail(400, "invalid_version", "version assente o non testuale");
  }
  const version = versionRaw.trim();
  if (!version || version.length > 40 || !VERSION_RE.test(version)) {
    return fail(400, "invalid_version", "version semver-like (es. 0.1.3), max 40 caratteri");
  }

  let build;
  if (body.build === undefined || body.build === null) {
    build = deriveBuild(version);
  } else {
    build = Number(body.build);
    if (!Number.isInteger(build) || build < 0 || build > 1_000_000_000) {
      return fail(400, "invalid_build", "build intero non negativo");
    }
  }

  let publishedAt;
  if (body.publishedAt === undefined || body.publishedAt === null) {
    publishedAt = new Date().toISOString();
  } else {
    if (!isValidIso(body.publishedAt)) {
      return fail(400, "invalid_published_at", "publishedAt deve essere una data ISO 8601");
    }
    publishedAt = String(body.publishedAt).trim();
  }

  let minSupported = null;
  if (body.minSupported !== undefined && body.minSupported !== null) {
    const ms = String(body.minSupported).trim();
    if (ms && (ms.length > 40 || !VERSION_RE.test(ms))) {
      return fail(400, "invalid_min_supported", "minSupported semver-like oppure null");
    }
    minSupported = ms || null;
  }

  // Id deterministico da (channel, version): la stessa release non genera mai due righe.
  const id = "v-" + channel + "-" + version;

  let existing;
  try {
    existing = await env.DB.prepare(
      "SELECT channel, version FROM versions WHERE channel = ?1 AND version = ?2",
    ).bind(channel, version).first();
  } catch (e) {
    return fail(502, "versions_unavailable", "lettura D1 versions fallita: " + String((e && e.message) || e));
  }

  const payload = { id, channel, version, build, publishedAt, minSupported };
  if (existing && existing.channel) {
    try {
      await env.DB.prepare(
        "UPDATE versions SET build = ?1, published_at = ?2, min_supported = ?3 WHERE channel = ?4 AND version = ?5",
      ).bind(build, publishedAt, minSupported, channel, version).run();
    } catch (e) {
      return fail(502, "versions_unavailable", "scrittura D1 versions fallita: " + String((e && e.message) || e));
    }
    return { status: 200, body: { ok: true, ...payload, created: false, duplicate: true } };
  }

  try {
    await env.DB.prepare(
      "INSERT INTO versions (id, channel, version, build, published_at, min_supported) "
      + "VALUES (?1, ?2, ?3, ?4, ?5, ?6) "
      + "ON CONFLICT(channel, version) DO UPDATE SET build = excluded.build, "
      + "published_at = excluded.published_at, min_supported = excluded.min_supported",
    ).bind(id, channel, version, build, publishedAt, minSupported).run();
  } catch (e) {
    return fail(502, "versions_unavailable", "scrittura D1 versions fallita: " + String((e && e.message) || e));
  }
  return { status: 201, body: { ok: true, ...payload, created: true, duplicate: false } };
}

/**
 * GET /api/versions — admin-only. Ultime 50 versioni registrate, piu' recenti prima.
 * Serve al passo di release per la verifica a 2 segnali (POST + GET riflette).
 */
export async function queryVersions(env, auth = {}) {
  if (!String(auth.ownerKey || "").trim()) return fail(401, "unauthorized", "serve una sessione admin");
  if (auth.isAdmin !== true) return fail(403, "not_admin", "ruolo admin richiesto");
  if (!env || !env.DB || typeof env.DB.prepare !== "function") {
    return fail(503, "db_missing", "binding D1 assente");
  }
  let res;
  try {
    res = await env.DB.prepare(
      "SELECT channel, version, build, published_at, min_supported FROM versions ORDER BY published_at DESC LIMIT 50",
    ).all();
  } catch (e) {
    return fail(502, "versions_unavailable", "lettura D1 versions fallita: " + String((e && e.message) || e));
  }
  const rows = (res && res.results) || [];
  return {
    status: 200,
    body: {
      ok: true,
      generatedAt: new Date().toISOString(),
      total: rows.length,
      rows: rows.map((r) => ({
        channel: String(r.channel),
        version: String(r.version),
        build: Number(r.build || 0),
        publishedAt: r.published_at || null,
        minSupported: r.min_supported || null,
      })),
    },
  };
}
