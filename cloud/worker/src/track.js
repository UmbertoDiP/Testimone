const DAY_RE = /^\d{4}-\d{2}-\d{2}$/;

function isValidDay(day) {
  if (typeof day !== "string" || !DAY_RE.test(day)) return false;
  const parsed = Date.parse(`${day}T00:00:00.000Z`);
  return Number.isFinite(parsed);
}

function parseNonNegInt(value) {
  if (typeof value !== "number" || !Number.isFinite(value) || !Number.isInteger(value) || value < 0) {
    return null;
  }
  return value;
}

function defaultRange() {
  const now = new Date();
  const to = now.toISOString().slice(0, 10);
  const fromDate = new Date(now.getTime() - 29 * 86400000);
  const from = fromDate.toISOString().slice(0, 10);
  return { from, to };
}

export async function handleTrackPost(request, env, auth) {
  let body;
  try {
    body = await request.json();
  } catch {
    return { status: 400, body: { ok: false, error: "invalid_json" } };
  }

  if (!body || typeof body !== "object") {
    return { status: 400, body: { ok: false, error: "invalid_payload" } };
  }

  const day = body.day;
  if (!isValidDay(day)) {
    return { status: 400, body: { ok: false, error: "invalid_day" } };
  }

  const calls = parseNonNegInt(body.calls);
  const callsSeconds = parseNonNegInt(body.callsSeconds);
  const messages = parseNonNegInt(body.messages);
  const media = parseNonNegInt(body.media);
  const lastEventMs = body.lastEventMs === undefined ? 0 : parseNonNegInt(body.lastEventMs);

  if (calls === null || callsSeconds === null || messages === null || media === null || lastEventMs === null) {
    return { status: 400, body: { ok: false, error: "invalid_counters" } };
  }

  const idempotencyKey = typeof body.idempotencyKey === "string" ? body.idempotencyKey.trim() : "";
  if (!idempotencyKey || idempotencyKey.length > 160) {
    return { status: 400, body: { ok: false, error: "invalid_idempotency_key" } };
  }

  const ownerKey = String(auth.ownerKey || auth.email || "");
  if (!ownerKey) {
    return { status: 401, body: { ok: false, error: "unauthorized" } };
  }

  const nowIso = new Date().toISOString();

  let idemResult;
  try {
    idemResult = await env.DB.prepare(
      "INSERT OR IGNORE INTO track_idempotency (owner_key, idempotency_key, day, created_at) VALUES (?1, ?2, ?3, ?4)"
    )
      .bind(ownerKey, idempotencyKey, day, nowIso)
      .run();
  } catch (e) {
    return { status: 502, body: { ok: false, error: "track_unavailable", reason: String((e && e.message) || e) } };
  }

  const inserted = Number(idemResult?.meta?.changes || 0);
  if (inserted === 0) {
    return { status: 200, body: { ok: true, duplicate: true } };
  }

  try {
    await env.DB.prepare(
      `INSERT INTO track_daily (owner_key, day, calls, calls_seconds, messages, media, last_event_ms, updated_at)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
       ON CONFLICT(owner_key, day) DO UPDATE SET
         calls = MAX(track_daily.calls, excluded.calls),
         calls_seconds = MAX(track_daily.calls_seconds, excluded.calls_seconds),
         messages = MAX(track_daily.messages, excluded.messages),
         media = MAX(track_daily.media, excluded.media),
         last_event_ms = MAX(track_daily.last_event_ms, excluded.last_event_ms),
         updated_at = excluded.updated_at`
    )
      .bind(ownerKey, day, calls, callsSeconds, messages, media, lastEventMs, nowIso)
      .run();
  } catch (e) {
    return { status: 502, body: { ok: false, error: "track_unavailable", reason: String((e && e.message) || e) } };
  }

  return { status: 200, body: { ok: true, duplicate: false, day } };
}

export async function queryTrackSummary(env, auth, fromParam, toParam) {
  const def = defaultRange();
  const from = fromParam && isValidDay(fromParam) ? fromParam : def.from;
  const to = toParam && isValidDay(toParam) ? toParam : def.to;

  if ((fromParam && !isValidDay(fromParam)) || (toParam && !isValidDay(toParam)) || from > to) {
    return { status: 400, body: { ok: false, error: "invalid_range" } };
  }

  const isAdmin = Boolean(auth.isAdmin);
  const ownerKey = String(auth.ownerKey || auth.email || "");

  const stmt = isAdmin
    ? env.DB.prepare(
        `SELECT day,
                SUM(calls) AS calls,
                SUM(calls_seconds) AS calls_seconds,
                SUM(messages) AS messages,
                SUM(media) AS media,
                MAX(last_event_ms) AS last_event_ms
         FROM track_daily
         WHERE day >= ?1 AND day <= ?2
         GROUP BY day
         ORDER BY day DESC`
      ).bind(from, to)
    : env.DB.prepare(
        `SELECT day,
                calls,
                calls_seconds,
                messages,
                media,
                last_event_ms
         FROM track_daily
         WHERE owner_key = ?1 AND day >= ?2 AND day <= ?3
         ORDER BY day DESC`
      ).bind(ownerKey, from, to);

  const res = await (async () => {
    try { return await stmt.all(); }
    catch (e) { return { ok: false, reason: String((e && e.message) || e) }; }
  })();
  if (res && res.ok === false) {
    return { status: 502, body: { ok: false, error: "track_unavailable", reason: res.reason } };
  }
  const rows = Array.isArray(res?.results) ? res.results : [];

  const totals = {
    calls: 0,
    callsSeconds: 0,
    messages: 0,
    media: 0,
    lastEventMs: 0,
  };

  const days = rows.map((r) => {
    const item = {
      day: String(r.day),
      calls: Number(r.calls || 0),
      callsSeconds: Number(r.calls_seconds || 0),
      messages: Number(r.messages || 0),
      media: Number(r.media || 0),
      lastEventMs: Number(r.last_event_ms || 0),
    };
    totals.calls += item.calls;
    totals.callsSeconds += item.callsSeconds;
    totals.messages += item.messages;
    totals.media += item.media;
    if (item.lastEventMs > totals.lastEventMs) {
      totals.lastEventMs = item.lastEventMs;
    }
    return item;
  });

  return {
    status: 200,
    body: {
      ok: true,
      from,
      to,
      days,
      totals,
    },
  };
}

