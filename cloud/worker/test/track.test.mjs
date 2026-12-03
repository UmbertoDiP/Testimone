import test from "node:test";
import assert from "node:assert/strict";
import { handleTrackPost, queryTrackSummary } from "../src/track.js";

function createMockD1() {
  const trackDaily = new Map();
  const trackIdem = new Set();

  return {
    _daily: trackDaily,
    _idem: trackIdem,
    prepare(sql) {
      const normalized = sql.replace(/\s+/g, " ").trim();
      return {
        _params: [],
        bind(...params) {
          this._params = params;
          return this;
        },
        async run() {
          if (normalized.startsWith("INSERT OR IGNORE INTO track_idempotency")) {
            const [ownerKey, idempotencyKey] = this._params;
            const k = `${ownerKey}::${idempotencyKey}`;
            if (trackIdem.has(k)) {
              return { meta: { changes: 0 } };
            }
            trackIdem.add(k);
            return { meta: { changes: 1 } };
          }
          if (normalized.startsWith("INSERT INTO track_daily")) {
            const [ownerKey, day, calls, callsSeconds, messages, media, lastEventMs, updatedAt] = this._params;
            const k = `${ownerKey}::${day}`;
            const prev = trackDaily.get(k);
            if (!prev) {
              trackDaily.set(k, {
                owner_key: ownerKey,
                day,
                calls,
                calls_seconds: callsSeconds,
                messages,
                media,
                last_event_ms: lastEventMs,
                updated_at: updatedAt,
              });
            } else {
              trackDaily.set(k, {
                owner_key: ownerKey,
                day,
                calls: Math.max(prev.calls, calls),
                calls_seconds: Math.max(prev.calls_seconds, callsSeconds),
                messages: Math.max(prev.messages, messages),
                media: Math.max(prev.media, media),
                last_event_ms: Math.max(prev.last_event_ms, lastEventMs),
                updated_at: updatedAt,
              });
            }
            return { meta: { changes: 1 } };
          }
          throw new Error(`Unsupported SQL in mock run: ${normalized}`);
        },
        async all() {
          if (normalized.includes("GROUP BY day")) {
            const [from, to] = this._params;
            const byDay = new Map();
            for (const row of trackDaily.values()) {
              if (row.day >= from && row.day <= to) {
                const agg = byDay.get(row.day) || {
                  day: row.day,
                  calls: 0,
                  calls_seconds: 0,
                  messages: 0,
                  media: 0,
                  last_event_ms: 0,
                };
                agg.calls += row.calls;
                agg.calls_seconds += row.calls_seconds;
                agg.messages += row.messages;
                agg.media += row.media;
                agg.last_event_ms = Math.max(agg.last_event_ms, row.last_event_ms);
                byDay.set(row.day, agg);
              }
            }
            const results = Array.from(byDay.values()).sort((a, b) => b.day.localeCompare(a.day));
            return { results };
          }
          if (normalized.includes("WHERE owner_key = ?1")) {
            const [ownerKey, from, to] = this._params;
            const results = Array.from(trackDaily.values())
              .filter((r) => r.owner_key === ownerKey && r.day >= from && r.day <= to)
              .sort((a, b) => b.day.localeCompare(a.day));
            return { results };
          }
          throw new Error(`Unsupported SQL in mock all: ${normalized}`);
        },
      };
    },
  };
}

function makeReq(payload) {
  return new Request("https://testimone.pages.dev/api/track", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
}

test("rejects missing owner / unauthenticated context with 401", async () => {
  const env = { DB: createMockD1() };
  const res = await handleTrackPost(
    makeReq({ day: "2026-04-10", calls: 1, callsSeconds: 60, messages: 2, media: 0, lastEventMs: 1000, idempotencyKey: "k1" }),
    env,
    {}
  );
  assert.equal(res.status, 401);
});

test("rejects negative and non-integer counters with 400", async () => {
  const env = { DB: createMockD1() };
  const auth = { ownerKey: "owner_a", isAdmin: false };

  const negRes = await handleTrackPost(
    makeReq({ day: "2026-04-10", calls: -1, callsSeconds: 60, messages: 2, media: 0, lastEventMs: 1000, idempotencyKey: "k_neg" }),
    env,
    auth
  );
  assert.equal(negRes.status, 400);

  const nanRes = await handleTrackPost(
    makeReq({ day: "2026-04-10", calls: "3", callsSeconds: 60, messages: 2, media: 0, lastEventMs: 1000, idempotencyKey: "k_nan" }),
    env,
    auth
  );
  assert.equal(nanRes.status, 400);
});

test("idempotency key prevents duplicate application and MAX keeps monotonic highs", async () => {
  const env = { DB: createMockD1() };
  const auth = { ownerKey: "owner_a", isAdmin: false };

  const first = await handleTrackPost(
    makeReq({ day: "2026-04-10", calls: 5, callsSeconds: 300, messages: 20, media: 4, lastEventMs: 1700000000000, idempotencyKey: "track:owner_a:2026-04-10:5-20" }),
    env,
    auth
  );
  assert.equal(first.status, 200);
  assert.equal(first.body.duplicate, false);

  const dup = await handleTrackPost(
    makeReq({ day: "2026-04-10", calls: 5, callsSeconds: 300, messages: 20, media: 4, lastEventMs: 1700000000000, idempotencyKey: "track:owner_a:2026-04-10:5-20" }),
    env,
    auth
  );
  assert.equal(dup.status, 200);
  assert.equal(dup.body.duplicate, true);

  const lower = await handleTrackPost(
    makeReq({ day: "2026-04-10", calls: 2, callsSeconds: 100, messages: 25, media: 2, lastEventMs: 1600000000000, idempotencyKey: "track:owner_a:2026-04-10:2-25" }),
    env,
    auth
  );
  assert.equal(lower.status, 200);
  assert.equal(lower.body.duplicate, false);

  const summary = await queryTrackSummary(env, auth, "2026-04-10", "2026-04-10");
  assert.equal(summary.status, 200);
  assert.equal(summary.body.days.length, 1);
  assert.deepEqual(summary.body.days[0], {
    day: "2026-04-10",
    calls: 5,
    callsSeconds: 300,
    messages: 25,
    media: 4,
    lastEventMs: 1700000000000,
  });
});

test("admin sees aggregated owners while user sees only own records and no PII columns exist", async () => {
  const env = { DB: createMockD1() };
  const userA = { ownerKey: "owner_a", isAdmin: false };
  const userB = { ownerKey: "owner_b", isAdmin: false };
  const admin = { ownerKey: "admin_key", isAdmin: true };

  await handleTrackPost(
    makeReq({
      day: "2026-04-11",
      calls: 3,
      callsSeconds: 180,
      messages: 10,
      media: 1,
      lastEventMs: 1000,
      phone: "+390000000",
      contactName: "Mario",
      body: "Secret text",
      idempotencyKey: "k_a1",
    }),
    env,
    userA
  );

  await handleTrackPost(
    makeReq({
      day: "2026-04-11",
      calls: 4,
      callsSeconds: 240,
      messages: 15,
      media: 2,
      lastEventMs: 2000,
      idempotencyKey: "k_b1",
    }),
    env,
    userB
  );

  for (const stored of env.DB._daily.values()) {
    const keys = Object.keys(stored);
    assert.deepEqual(keys.sort(), [
      "calls",
      "calls_seconds",
      "day",
      "last_event_ms",
      "media",
      "messages",
      "owner_key",
      "updated_at",
    ]);
  }

  const resUserA = await queryTrackSummary(env, userA, "2026-04-11", "2026-04-11");
  assert.equal(resUserA.body.totals.calls, 3);
  assert.equal(resUserA.body.totals.messages, 10);

  const resAdmin = await queryTrackSummary(env, admin, "2026-04-11", "2026-04-11");
  assert.equal(resAdmin.body.totals.calls, 7);
  assert.equal(resAdmin.body.totals.callsSeconds, 420);
  assert.equal(resAdmin.body.totals.messages, 25);
  assert.equal(resAdmin.body.totals.media, 3);
  assert.equal(resAdmin.body.totals.lastEventMs, 2000);
});

