// Test unit del modulo versions (node --test, nessuna rete, nessun Cloudflare).
// Il finto D1 emula la tabella `versions` con un indice unico (channel, version): un secondo POST
// identico deve lasciare UNA sola riga (idempotenza, R-897). Se cambia una query o una condizione,
// il test cade e si riallinea (regola 71).
//
// Esecuzione:  node --test cloud/worker/test/versions.test.mjs
import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";
import { handleVersionsPost, queryVersions, deriveBuild } from "../src/versions.js";

function createMockD1() {
  const rows = new Map(); // key = channel::version

  return {
    _rows: rows,
    prepare(sql) {
      const q = sql.replace(/\s+/g, " ").trim();
      return {
        _params: [],
        bind(...params) {
          this._params = params;
          return this;
        },
        async first() {
          if (q.startsWith("SELECT channel, version FROM versions WHERE channel = ?1 AND version = ?2")) {
            const [channel, version] = this._params;
            return rows.get(channel + "::" + version) || null;
          }
          throw new Error("Unsupported SQL in mock first: " + q);
        },
        async all() {
          if (q.startsWith("SELECT channel, version, build, published_at, min_supported FROM versions")) {
            const results = Array.from(rows.values())
              .sort((a, b) => String(b.published_at).localeCompare(String(a.published_at)))
              .slice(0, 50);
            return { results };
          }
          throw new Error("Unsupported SQL in mock all: " + q);
        },
        async run() {
          if (q.startsWith("INSERT INTO versions")) {
            const [id, channel, version, build, publishedAt, minSupported] = this._params;
            rows.set(channel + "::" + version, {
              id,
              channel,
              version,
              build,
              published_at: publishedAt,
              min_supported: minSupported,
            });
            return { meta: { changes: 1 } };
          }
          if (q.startsWith("UPDATE versions SET build")) {
            const [build, publishedAt, minSupported, channel, version] = this._params;
            const key = channel + "::" + version;
            const prev = rows.get(key);
            if (!prev) return { meta: { changes: 0 } };
            rows.set(key, { ...prev, build, published_at: publishedAt, min_supported: minSupported });
            return { meta: { changes: 1 } };
          }
          throw new Error("Unsupported SQL in mock run: " + q);
        },
      };
    },
  };
}

function fakeEnv(extra = {}) {
  return { DB: createMockD1(), ...extra };
}

const admin = { ownerKey: "admin_key", isAdmin: true };
const user = { ownerKey: "owner_x", isAdmin: false };

function makeReq(payload) {
  return new Request("https://testimone-api.example/api/versions", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(payload),
  });
}

const validBody = () => ({
  channel: "production",
  version: "0.1.3",
  build: 103,
  publishedAt: "2026-12-03T17:10:00Z",
  minSupported: "0.1.0",
});

test("401: senza sessione il POST e rifiutato", async () => {
  const res = await handleVersionsPost(makeReq(validBody()), fakeEnv(), {});
  assert.equal(res.status, 401);
  assert.equal(res.body.code, "unauthorized");
});

test("403: sessione non admin rifiutata", async () => {
  const res = await handleVersionsPost(makeReq(validBody()), fakeEnv(), user);
  assert.equal(res.status, 403);
  assert.equal(res.body.code, "not_admin");
});

test("400: version non semver-like, data invalida, channel con spazi, build negativo", async () => {
  const env = fakeEnv();

  const badVersion = await handleVersionsPost(makeReq({ ...validBody(), version: "1.0" }), env, admin);
  assert.equal(badVersion.status, 400);
  assert.equal(badVersion.body.code, "invalid_version");

  const badDate = await handleVersionsPost(makeReq({ ...validBody(), publishedAt: "not-a-date" }), env, admin);
  assert.equal(badDate.status, 400);
  assert.equal(badDate.body.code, "invalid_published_at");

  const badChannel = await handleVersionsPost(makeReq({ ...validBody(), channel: "with space" }), env, admin);
  assert.equal(badChannel.status, 400);
  assert.equal(badChannel.body.code, "invalid_channel");

  const badBuild = await handleVersionsPost(makeReq({ ...validBody(), build: -1 }), env, admin);
  assert.equal(badBuild.status, 400);
  assert.equal(badBuild.body.code, "invalid_build");
});

test("201 + GET riflette: la versione servita entra in D1 una volta", async () => {
  const env = fakeEnv();
  const res = await handleVersionsPost(makeReq(validBody()), env, admin);
  assert.equal(res.status, 201);
  assert.equal(res.body.ok, true);
  assert.equal(res.body.created, true);
  assert.equal(res.body.channel, "production");
  assert.equal(res.body.version, "0.1.3");

  const list = await queryVersions(env, admin);
  assert.equal(list.status, 200);
  assert.equal(list.body.ok, true);
  assert.equal(list.body.total, 1);
  assert.equal(list.body.rows[0].channel, "production");
  assert.equal(list.body.rows[0].version, "0.1.3");
  assert.equal(list.body.rows[0].build, 103);
  assert.equal(list.body.rows[0].publishedAt, "2026-12-03T17:10:00Z");
});

test("idempotenza: due POST identici = una sola riga (duplicate true al secondo)", async () => {
  const env = fakeEnv();
  const first = await handleVersionsPost(makeReq(validBody()), env, admin);
  assert.equal(first.status, 201);
  assert.equal(first.body.created, true);

  const second = await handleVersionsPost(makeReq(validBody()), env, admin);
  assert.equal(second.status, 200);
  assert.equal(second.body.created, false);
  assert.equal(second.body.duplicate, true);

  assert.equal(env.DB._rows.size, 1);
  const list = await queryVersions(env, admin);
  assert.equal(list.body.total, 1);
});

test("build assente = derivato dalla versione, channel assente = stable", async () => {
  assert.equal(deriveBuild("0.1.3"), 103);
  assert.equal(deriveBuild("1.2.3"), 10203);

  const env = fakeEnv();
  const res = await handleVersionsPost(
    makeReq({ version: "0.1.3", publishedAt: "2026-12-03T17:10:00Z" }),
    env,
    admin,
  );
  assert.equal(res.status, 201);
  assert.equal(res.body.channel, "stable");
  assert.equal(res.body.build, 103);
});

test("GET: 401 anonimo e 403 non-admin, stessa auth del POST", async () => {
  const env = fakeEnv();
  const anon = await queryVersions(env, {});
  assert.equal(anon.status, 401);
  assert.equal(anon.body.code, "unauthorized");

  const notAdmin = await queryVersions(env, user);
  assert.equal(notAdmin.status, 403);
  assert.equal(notAdmin.body.code, "not_admin");
});

test("router: /api/versions e admin-only (401 senza Bearer con auth configurata)", async () => {
  const env = fakeEnv({ GOOGLE_CLIENT_ID: "client-id.test", ADMIN_SUBS: "sub-admin" });
  const res = await worker.fetch(
    new Request("https://testimone-api.example/api/versions", { method: "POST", body: "{}" }),
    env,
  );
  assert.equal(res.status, 401);
  const body = await res.json();
  assert.equal(body.code, "missing_token");
});
