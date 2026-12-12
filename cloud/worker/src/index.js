// Testimone — API minima del servizio (Cloudflare Worker, ESM).
//
// Perimetro: `/api/health` pubblico (liveness), `/api/stats` e `/api/state` aggregati di servizio,
// `/api/accounts` e `/api/backups` SOLO admin. Nessun dato personale nei log, nessun segreto nel codice:
// tutto arriva da `env` (binding + secret). Vedi `cloud/README.md` per schema D1, comandi e stato.
//
// REGOLA 97: nessun nome/email personale scritto qui. L'admin e' un elenco di identificativi in
// `env.ADMIN_SUBS` (oppure `env.ADMIN_EMAILS`), mai una costante nel bundle.
//
// ONESTA' (regola 80.4): se un binding manca o una tabella non esiste, la risposta e' un ERRORE
// esplicito con `reason`. Mai uno zero che sembra un dato.

import { handleTrackPost, queryTrackSummary } from './track.js';
import { handleVersionsPost, queryVersions } from './versions.js';
import { panelExport, myExport } from './export.js';
import { handleSyncPush, handleSyncPull } from './sync.js';
import { listMyDevices, revokeMyDevice, touchDevice } from './devices.js';
import { listMyGroups, upsertMyGroups, renameMyGroup, postTrackGroupDaily, queryGroupDaily } from './groups.js';
import { runRetention, queryRetentionHistory, buildCleanerPanelData } from './retention.js';
import { listAdminUsers, deleteMyAccount, pseudonymFor, resolveAccountScope, recordAccountAudit, listAccountAudit } from './users.js';
import { buildEntitlementsPayload } from './entitlements.js';
import { consumeCoins, grantWelcomeCoinsOnce } from './coins.js';
import { assertStripeKeyMode, handleCheckoutPost, handleStripeWebhook, handleVerifyCheckout, reconcileStripe } from './stripe.js';
import { getMyReferral, claimReferralCode, getMyCommissions, prepareShare } from './referral.js';
const PRODUCT = 'testimone';
const API_VERSION = 1;

const CORS = {
  'access-control-allow-origin': '*',
  'access-control-allow-headers': 'authorization,content-type,x-account-scope',
  'access-control-allow-methods': 'GET,POST,PUT,HEAD,OPTIONS',
};

function json(body, status = 200) {
  return new Response(JSON.stringify(body, null, 2), {
    status,
    headers: {
      'content-type': 'application/json; charset=utf-8',
      'cache-control': 'no-store',
      ...CORS,
    },
  });
}

function fail(status, code, reason, extra = {}) {
  return json({ ok: false, code, reason, ...extra }, status);
}

// Email mascherata: il pannello non deve mostrare un indirizzo completo (minimizzazione, regola 94).
// `mario.rossi@example.com` -> `m***@e***.com`. Non e' cifratura: e' solo riduzione del dettaglio.
export function maskEmail(value) {
  const s = String(value == null ? '' : value);
  const at = s.indexOf('@');
  if (at <= 0) return s ? s.slice(0, 1) + '***' : '';
  const local = s.slice(0, at);
  const domain = s.slice(at + 1);
  const dot = domain.lastIndexOf('.');
  const tld = dot > 0 ? domain.slice(dot) : '';
  return (local.slice(0, 1) || 'x') + '***@' + (domain.slice(0, 1) || 'x') + '***' + tld;
}

// ---------------------------------------------------------------------------------------------
// PUNTO DI INNESTO DICHIARATO — verifica del token Google (NON un finto controllo).
//
// Cosa deve fare l'implementazione (quando verra' cablata):
//   1. leggere la chiave pubblica del `kid` da https://www.googleapis.com/oauth2/v3/certs (JWKS, cache);
//   2. verificare la FIRMA RS256 con WebCrypto (`crypto.subtle.importKey`/`verify`);
//   3. pretendere `aud === env.GOOGLE_CLIENT_ID`, `iss` in {accounts.google.com, https://accounts.google.com},
//      `exp` nel futuro, `iat` non nel futuro;
//   4. autorizzare SOLO gli identificativi in `env.ADMIN_SUBS` (o le email in `env.ADMIN_EMAILS`,
//      confrontate dopo `toLowerCase()`), altrimenti 403;
//   5. restituire `{ ok:true, subject, email }` (email solo per il confronto col gate, mai in risposta).
//
// Oggi risponde FAIL-CLOSED: nessun accesso finche' la verifica non esiste davvero. Non c'e' nessun
// percorso che "sembra" verificare e lascia passare.
const GOOGLE_ISSUERS = new Set(['accounts.google.com', 'https://accounts.google.com']);

function b64urlToBytes(value) {
  const s = String(value).replace(/-/g, '+').replace(/_/g, '/');
  const pad = s.length % 4 ? '='.repeat(4 - (s.length % 4)) : '';
  const bin = atob(s + pad);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function bytesToB64url(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let bin = '';
  for (let i = 0; i < arr.length; i++) bin += String.fromCharCode(arr[i]);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function jsonFromB64url(value) {
  return JSON.parse(new TextDecoder().decode(b64urlToBytes(value)));
}

// JWKS di Google, con cache di un'ora. URL sovrascrivibile per i test (GOOGLE_JWKS_URL).
const jwksCache = { at: 0, url: '', keys: new Map() };

async function googleJwk(kid, env = {}) {
  const url = env.GOOGLE_JWKS_URL || 'https://www.googleapis.com/oauth2/v3/certs';
  const now = Date.now();
  if (jwksCache.at === 0 || jwksCache.url !== url || now - jwksCache.at > 3_600_000 || !jwksCache.keys.size) {
    const res = await fetch(url, { headers: { accept: 'application/json' } });
    if (!res.ok) return null;
    const body = await res.json();
    jwksCache.at = now;
    jwksCache.url = url;
    jwksCache.keys = new Map((body.keys || []).map((k) => [k.kid, k]));
  }
  return jwksCache.keys.get(kid) || null;
}

/**
 * Verifica REALE di un ID token Google: firma RS256 con il JWKS, issuer, audience, scadenza.
 * Fail-closed su ogni ramo: senza GOOGLE_CLIENT_ID non si autentica nessuno.
 */
export async function verifyGoogleIdToken(token, env = {}) {
  const clientId = String(env.GOOGLE_CLIENT_ID || '').trim();
  if (!clientId) {
    return { ok: false, status: 501, code: 'auth_not_configured', reason: 'GOOGLE_CLIENT_ID assente: gate non configurato' };
  }
  const parts = String(token || '').split('.');
  if (parts.length !== 3) {
    return { ok: false, status: 401, code: 'invalid_token', reason: 'il token non e un JWT a tre parti' };
  }
  let header;
  let payload;
  try {
    header = jsonFromB64url(parts[0]);
    payload = jsonFromB64url(parts[1]);
  } catch {
    return { ok: false, status: 401, code: 'invalid_token', reason: 'intestazione o corpo non decodificabili' };
  }
  if (header.alg !== 'RS256' || !header.kid) {
    return { ok: false, status: 401, code: 'invalid_alg', reason: 'algoritmo o kid non ammessi' };
  }
  let jwk = null;
  try {
    jwk = await googleJwk(header.kid, env);
  } catch (e) {
    return { ok: false, status: 503, code: 'jwks_unavailable', reason: 'JWKS di Google non raggiungibile: ' + String(e && e.message || e) };
  }
  if (!jwk) {
    return { ok: false, status: 401, code: 'unknown_key', reason: 'kid non presente nel JWKS' };
  }
  let verified = false;
  try {
    const key = await crypto.subtle.importKey(
      'jwk', jwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify'],
    );
    const data = new TextEncoder().encode(parts[0] + '.' + parts[1]);
    verified = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, b64urlToBytes(parts[2]), data);
  } catch {
    return { ok: false, status: 401, code: 'invalid_signature', reason: 'firma non verificabile' };
  }
  if (!verified) {
    return { ok: false, status: 401, code: 'invalid_signature', reason: 'firma non valida' };
  }
  const now = Math.floor(Date.now() / 1000);
  if (!GOOGLE_ISSUERS.has(String(payload.iss || ''))) {
    return { ok: false, status: 401, code: 'invalid_issuer', reason: 'issuer non Google' };
  }
  const aud = payload.aud;
  const audOk = aud === clientId || (Array.isArray(aud) && aud.includes(clientId));
  if (!audOk) {
    return { ok: false, status: 401, code: 'invalid_audience', reason: 'audience diversa dal client id' };
  }
  if (!payload.sub) {
    return { ok: false, status: 401, code: 'missing_subject', reason: 'subject assente' };
  }
  if (!(Number(payload.exp) > now)) {
    return { ok: false, status: 401, code: 'expired', reason: 'token scaduto' };
  }
  if (payload.iat && Number(payload.iat) > now + 300) {
    return { ok: false, status: 401, code: 'issued_in_future', reason: 'iat nel futuro' };
  }
  return {
    ok: true,
    subject: String(payload.sub),
    email: payload.email ? String(payload.email) : '',
    name: payload.name ? String(payload.name) : '',
    picture: typeof payload.picture === 'string' && payload.picture.startsWith('https://') ? payload.picture : '',
  };}

// --- Sessione del prodotto (HMAC-SHA256, 7 giorni) ---
async function hmacKey(secret) {
  return crypto.subtle.importKey(
    'raw', new TextEncoder().encode(String(secret)), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign', 'verify'],
  );
}

export async function signSession(payload, secret) {
  const body = bytesToB64url(new TextEncoder().encode(JSON.stringify(payload)));
  const key = await hmacKey(secret);
  const sig = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(body));
  return body + '.' + bytesToB64url(new Uint8Array(sig));
}

export async function verifySession(token, secret) {
  const parts = String(token || '').split('.');
  if (parts.length !== 2) return { ok: false, code: 'invalid_session' };
  try {
    const key = await hmacKey(secret);
    const ok = await crypto.subtle.verify('HMAC', key, b64urlToBytes(parts[1]), new TextEncoder().encode(parts[0]));
    if (!ok) return { ok: false, code: 'invalid_session' };
    const payload = JSON.parse(new TextDecoder().decode(b64urlToBytes(parts[0])));
    const now = Math.floor(Date.now() / 1000);
    if (!(Number(payload.exp) > now)) return { ok: false, code: 'session_expired' };
    return { ok: true, payload };
  } catch {
    return { ok: false, code: 'invalid_session' };
  }
}

async function upsertAccount(env, subject, emailMasked) {
  const db = env && env.DB;
  if (!db || typeof db.prepare !== 'function') {
    return { ok: false, reason: 'binding D1 "DB" assente nel Worker' };
  }
  try {
    await db.prepare(
      "INSERT INTO accounts (id, provider, email, status, created_at, last_seen_at) " +
      "VALUES (?1, 'google', ?2, 'active', datetime('now'), datetime('now')) " +
      "ON CONFLICT(id) DO UPDATE SET last_seen_at = datetime('now')",
    ).bind(subject, emailMasked).run();
    return { ok: true };
  } catch (e) {
    return { ok: false, reason: 'scrittura account fallita: ' + String((e && e.message) || e) };
  }
}

/**
 * POST /api/auth/google — { id_token }. Verifica il token, decide il ruolo (admin dalle liste
 * in env, mai nel client) e restituisce una sessione firmata. Nessuna email in chiaro in risposta.
 */
export async function authGoogle(request, env = {}) {
  const clientId = String(env.GOOGLE_CLIENT_ID || '').trim();
  const secret = String(env.SESSION_SECRET || '').trim();
  const subs = String(env.ADMIN_SUBS || '').split(',').map((s) => s.trim()).filter(Boolean);
  const emails = String(env.ADMIN_EMAILS || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
  if (!clientId || !secret) {
    return { ok: false, status: 501, code: 'auth_not_configured', reason: 'servono GOOGLE_CLIENT_ID e SESSION_SECRET' };
  }
  let body = null;
  try {
    body = await request.json();
  } catch {
    return { ok: false, status: 400, code: 'invalid_body', reason: 'atteso JSON { id_token }' };
  }
  const idToken = body && body.id_token;
  if (!idToken) return { ok: false, status: 400, code: 'missing_id_token', reason: 'id_token assente' };
  const v = await verifyGoogleIdToken(idToken, env);
  if (!v.ok) return v;

  const isAdmin = (subs.length > 0 && subs.includes(v.subject))
    || (emails.length > 0 && emails.includes(String(v.email || '').toLowerCase()));
  const role = isAdmin ? 'admin' : 'user';
  const emailMasked = maskEmail(v.email);
  const stored = await upsertAccount(env, v.subject, emailMasked);
  if (!stored.ok) return { ok: false, status: 502, code: 'account_store_failed', reason: stored.reason };

  const iat = Math.floor(Date.now() / 1000);
  const exp = iat + 7 * 24 * 3600;
  const session = await signSession({ sub: v.subject, role, iat, exp, v: 1 }, secret);
  await recordAccountAudit(env, {
    actorSub: v.subject,
    targetSub: v.subject,
    action: 'auth_login',
    route: '/api/auth/google',
    detail: 'role=' + role,
  });
  return {
    ok: true,
    session,
    role,
    account_id: v.subject,
    pseudonym: pseudonymFor(v.subject),
    expires_at: new Date(exp * 1000).toISOString(),
    email_masked: emailMasked,
    name: v.name || '',
    picture: v.picture || '',
  };}

// Gate admin. Fail-closed su OGNI ramo: configurazione assente -> 501, token assente -> 401.
async function requireAdmin(request, env = {}) {
  const clientId = env.GOOGLE_CLIENT_ID;
  const subs = String(env.ADMIN_SUBS || '').split(',').map((s) => s.trim()).filter(Boolean);
  const emails = String(env.ADMIN_EMAILS || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
  if (!clientId || (subs.length === 0 && emails.length === 0)) {
    return {
      ok: false, status: 501, code: 'admin_gate_not_configured',
      reason: 'gate admin non configurato: servono GOOGLE_CLIENT_ID e ADMIN_SUBS (secret del Worker)',
    };
  }
  const header = request.headers.get('authorization') || '';
  const m = /^Bearer\s+(.+)$/i.exec(header);
  if (!m) {
    return { ok: false, status: 401, code: 'missing_token', reason: 'serve "Authorization: Bearer <sessione o id_token>"' };
  }
  const bearer = m[1].trim();
  if (bearer.split('.').length === 2) {
    // Sessione del prodotto: HMAC con SESSION_SECRET, ruolo firmato dentro.
    if (!env.SESSION_SECRET) {
      return { ok: false, status: 501, code: 'session_not_configured', reason: 'SESSION_SECRET assente' };
    }
    const sess = await verifySession(bearer, env.SESSION_SECRET);
    if (!sess.ok) return { ok: false, status: 401, code: sess.code, reason: 'sessione non valida o scaduta' };
    if (sess.payload.role !== 'admin') {
      return { ok: false, status: 403, code: 'not_admin', reason: 'sessione senza ruolo admin' };
    }
    return { ok: true, subject: sess.payload.sub, via: 'session' };
  }
  const v = await verifyGoogleIdToken(bearer, env);
  if (!v.ok) return { ok: false, status: v.status || 401, code: v.code || 'invalid_token', reason: v.reason || 'token non valido' };
  if (subs.length && !subs.includes(v.subject)) {
    return { ok: false, status: 403, code: 'not_admin', reason: 'identita autenticata ma non autorizzata' };
  }
  if (!subs.length && emails.length && !emails.includes(String(v.email || '').toLowerCase())) {
    return { ok: false, status: 403, code: 'not_admin', reason: 'identita autenticata ma non autorizzata' };
  }
  return { ok: true, subject: v.subject };
}

// Verifica un Bearer come ACCOUNT (sessione o ID token) e risolve lo scope effettivo.
// Se l'admin passa l'header `X-Account-Scope`, lo scope diventa quello dell'account target
// (solo per admin; un utente non-admin riceve 403 `scope_forbidden`).
async function requireAccount(request, env = {}) {
  if (!env.SESSION_SECRET && !env.GOOGLE_CLIENT_ID) {
    return { ok: false, status: 501, code: 'auth_not_configured', reason: 'servono SESSION_SECRET o GOOGLE_CLIENT_ID' };
  }
  const header = request.headers.get('authorization') || '';
  const m = /^Bearer\s+(.+)$/i.exec(header);
  if (!m) {
    return { ok: false, status: 401, code: 'missing_token', reason: 'serve "Authorization: Bearer <sessione o id_token>"' };
  }
  const bearer = m[1].trim();
  let actorSubject = '';
  let role = 'user';
  if (bearer.split('.').length === 2) {
    if (!env.SESSION_SECRET) {
      return { ok: false, status: 501, code: 'session_not_configured', reason: 'SESSION_SECRET assente' };
    }
    const sess = await verifySession(bearer, env.SESSION_SECRET);
    if (!sess.ok) return { ok: false, status: 401, code: sess.code, reason: 'sessione non valida o scaduta' };
    actorSubject = sess.payload.sub;
    role = sess.payload.role || 'user';
  } else {
    const v = await verifyGoogleIdToken(bearer, env);
    if (!v.ok) return { ok: false, status: v.status || 401, code: v.code || 'invalid_token', reason: v.reason || 'token non valido' };
    const subs = String(env.ADMIN_SUBS || '').split(',').map((s) => s.trim()).filter(Boolean);
    const emails = String(env.ADMIN_EMAILS || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
    const isAdmin = (subs.length > 0 && subs.includes(v.subject))
      || (emails.length > 0 && emails.includes(String(v.email || '').toLowerCase()));
    actorSubject = v.subject;
    role = isAdmin ? 'admin' : 'user';
  }
  const requestedScope = request.headers.get('x-account-scope');
  const scope = resolveAccountScope({ subject: actorSubject, role }, requestedScope);
  if (!scope.ok) return scope;
  return {
    ok: true,
    actorSubject,
    subject: scope.effectiveSubject,
    role,
    switched: scope.switched,
  };
}

// Un backup e' leggibile solo dal suo proprietario nello scope attivo;
// l'admin senza switch accede ai metadati/blob di servizio, con switch solo allo scope attivo.
async function requireBlobAccess(request, env, id) {
  const gate = await requireAccount(request, env);
  if (!gate.ok) return gate;
  if (gate.role === 'admin' && !gate.switched) return gate;
  const row = await backupRow(env, id);
  if (!row) return { ok: false, status: 404, code: 'backup_not_found', reason: 'backup inesistente' };
  if (row.account_id !== gate.subject) {
    return { ok: false, status: 403, code: 'not_owner', reason: 'backup di un altro account' };
  }
  return gate;
}

// D1: una query, errore esplicito se il binding o la tabella mancano (mai un finto 0).
async function queryOne(env, sql, params = []) {
  const db = env && env.DB;
  if (!db || typeof db.prepare !== 'function') {
    return { ok: false, reason: 'binding D1 "DB" assente nel Worker' };
  }
  try {
    const row = await db.prepare(sql).bind(...params).first();
    return { ok: true, row: row || {} };
  } catch (e) {
    return { ok: false, reason: 'query D1 fallita: ' + String((e && e.message) || e) };
  }
}

async function queryAll(env, sql, params = []) {
  const db = env && env.DB;
  if (!db || typeof db.prepare !== 'function') {
    return { ok: false, reason: 'binding D1 "DB" assente nel Worker' };
  }
  try {
    const res = await db.prepare(sql).bind(...params).all();
    return { ok: true, rows: (res && res.results) || [] };
  } catch (e) {
    return { ok: false, reason: 'query D1 fallita: ' + String((e && e.message) || e) };
  }
}

const num = (v) => (v == null || !Number.isFinite(Number(v)) ? null : Number(v));

function section(id, data, source, extra = {}) {
  if (data == null) {
    return { id, status: 'unavailable', source, reason: extra.reason || 'fonte non leggibile', data: null };
  }
  return { id, status: 'ok', source, generatedAt: new Date().toISOString(), data, ...extra };
}

function unavailableSection(id, source, reason) {
  return { id, status: 'unavailable', source, reason, data: null };
}

// ---------------------------------------------------------------------------------------------
// /api/health — liveness + cosa e' configurato (nessun segreto, solo presenza)
// ---------------------------------------------------------------------------------------------
export function health(env = {}) {
  const db = !!(env.DB && typeof env.DB.prepare === 'function');
  const r2 = !!(env.BACKUPS && typeof env.BACKUPS.get === 'function');
  const authState = env.GOOGLE_CLIENT_ID && String(env.ADMIN_SUBS || env.ADMIN_EMAILS || '').trim() ? 'cablata' : 'mancante';
  const stripeKey = String(env.STRIPE_SECRET_KEY || '').trim();
  const stripeWebhook = String(env.STRIPE_WEBHOOK_SECRET || '').trim();
  const stripeState = !stripeKey
    ? 'mancante'
    : (stripeKey.startsWith('sk_live_') && !String(env.STRIPE_LIVE_PIN || '').trim()
      ? 'bloccato_live'
      : (stripeKey.startsWith('sk_test_') ? 'test' : 'live'));
  const otsEnabled = String(env.OTS_ENABLED || '').trim().toLowerCase() !== 'false';
  // "operativo" richiede i due store: senza D1 o R2 il servizio non puo' fare il suo lavoro.
  const state = db && r2 ? 'operativo' : 'degradato';
  return {
    ok: db && r2,
    product: PRODUCT,
    apiVersion: API_VERSION,
    state,
    versione: env.APP_VERSION || 'dev',
    d1: db ? 'collegato' : 'assente',
    r2: r2 ? 'collegato' : 'assente',
    authState,
    stripeState,
    stripeWebhookConfigured: Boolean(stripeWebhook),
    openTimestamps: otsEnabled ? 'attivo' : 'disabilitato',
    note: authState === 'mancante' ? 'il gate admin non e configurato: /api/accounts, /api/backups e /api/state rispondono 501' : undefined,
    now: new Date().toISOString(),
  };
}

// ---------------------------------------------------------------------------------------------
// /api/stats — conteggi aggregati (nessun dato personale)
// ---------------------------------------------------------------------------------------------
export async function stats(env = {}) {
  const accounts = await queryOne(env, 'SELECT COUNT(*) AS total FROM accounts WHERE deleted_at IS NULL');
  const suspended = await queryOne(env, "SELECT COUNT(*) AS n FROM accounts WHERE deleted_at IS NULL AND status = 'suspended'");
  const backups = await queryOne(env,
    'SELECT COUNT(*) AS total, COALESCE(SUM(bytes), 0) AS bytes, MAX(created_at) AS lastAt FROM backups WHERE deleted_at IS NULL');
  const failed = await queryOne(env,
    "SELECT COUNT(*) AS n FROM backups WHERE deleted_at IS NULL AND status = 'failed' AND created_at >= datetime('now','-1 day')");
  const unverified = await queryOne(env,
    "SELECT COUNT(*) AS n FROM backups WHERE deleted_at IS NULL AND status = 'unverified'");
  const versions = await queryOne(env, 'SELECT COUNT(*) AS total FROM versions');
  const incidents = await queryOne(env, "SELECT COUNT(*) AS n FROM incidents WHERE status <> 'closed'");

  const firstError = [accounts, suspended, backups, failed, unverified, versions, incidents].find((r) => !r.ok);
  if (firstError) return { ok: false, reason: firstError.reason };

  const bytes = num(backups.row.bytes) || 0;
  return {
    ok: true,
    generatedAt: new Date().toISOString(),
    accounts: { total: num(accounts.row.total), suspended: num(suspended.row.n) },
    backups: { total: num(backups.row.total), bytes, lastAt: backups.row.lastAt || null, failed24h: num(failed.row.n), unverified: num(unverified.row.n) },
    versions: { total: num(versions.row.total) },
    incidents: { open: num(incidents.row.n) },
  };
}

// ---------------------------------------------------------------------------------------------
// /api/accounts — admin only. Email SEMPRE mascherata in risposta.
// ---------------------------------------------------------------------------------------------
export async function accountsList(env = {}) {
  const res = await queryAll(env,
    'SELECT id, provider, email, status, created_at, last_seen_at FROM accounts '
    + 'WHERE deleted_at IS NULL ORDER BY last_seen_at DESC LIMIT 200');
  if (!res.ok) return { ok: false, reason: res.reason };
  const rows = res.rows.map((r) => ({
    id: r.id,
    account: maskEmail(r.email),
    provider: r.provider || 'google',
    stato: r.status || 'attivo',
    creato: r.created_at || null,
    ultimoUso: r.last_seen_at || null,
  }));
  return { ok: true, generatedAt: new Date().toISOString(), rows };
}

// ---------------------------------------------------------------------------------------------
// /api/backups — admin only. Solo METADATI: il ciphertext resta in R2 e non si legge dal pannello.
// ---------------------------------------------------------------------------------------------
export async function backupsList(env = {}) {
  const res = await queryAll(env,
    'SELECT b.id, a.email, b.created_at, b.bytes, b.cipher, b.sha256, b.status '
    + 'FROM backups b LEFT JOIN accounts a ON a.id = b.account_id '
    + 'WHERE b.deleted_at IS NULL ORDER BY b.created_at DESC LIMIT 200');
  if (!res.ok) return { ok: false, reason: res.reason };
  const rows = res.rows.map((r) => ({
    id: r.id,
    account: maskEmail(r.email),
    creato: r.created_at || null,
    bytes: num(r.bytes),
    cifratura: r.cipher || 'n/d',
    // Solo il prefisso: un hash completo non serve al pannello e non e' un dato da esporre.
    sha256: r.sha256 ? String(r.sha256).slice(0, 12) + '...' : null,
    stato: r.status || 'n/d',
  }));
  return { ok: true, generatedAt: new Date().toISOString(), rows };
}

/**
 * Lista dei backup del solo proprietario: serve all'app per ritrovare chiave,
 * manifest e file su un telefono nuovo. Nessun altro account puo' vederla.
 */
export async function myBackupsList(env = {}, accountId, opts = {}) {
  if (!accountId) return { ok: false, status: 401, code: 'missing_account', reason: 'account assente' };
  // Il keyfile e' il piu' vecchio: con migliaia di media usciva oltre il limite di 500.
  const filterKeyfile = opts && opts.keyfile ? " AND id LIKE 'k-%'" : '';
  const limit = Math.max(50, Math.min(5000, Number(opts && opts.limit) || 500));
  const res = await queryAll(env,
    'SELECT id, created_at, bytes, sha256, r2_key, status FROM backups '
    + 'WHERE deleted_at IS NULL AND account_id = ?' + filterKeyfile
    + ' ORDER BY created_at DESC LIMIT ' + limit,
    [accountId]);
  if (!res.ok) return { ok: false, reason: res.reason };
  return {
    ok: true,
    rows: res.rows.map((r) => ({
      id: r.id,
      creato: r.created_at || null,
      bytes: num(r.bytes),
      sha256: r.sha256 || null,
      path: r.r2_key || null,
      stato: r.status || 'n/d',
    })),
  };
}

// ---------------------------------------------------------------------------------------------
// /api/state — lo snapshot che consuma il pannello (`cloud/admin`). Composto dalle stesse query.
// ---------------------------------------------------------------------------------------------
export async function panelState(env = {}) {
  const s = await stats(env);
  if (!s.ok) return { ok: false, reason: s.reason };

  const acc = await accountsList(env);
  const bak = await backupsList(env);
  const ver = await queryAll(env, 'SELECT channel, version, build, published_at, min_supported FROM versions ORDER BY published_at DESC LIMIT 50');
  const inc = await queryAll(env, 'SELECT id, code, severity, status, occurrences, first_seen_at, last_seen_at FROM incidents ORDER BY last_seen_at DESC LIMIT 100');
  const trk = await queryTrackSummary(env, { ownerKey: '', isAdmin: true }, null, null);

  const quotaBytes = num(env.STORAGE_QUOTA_BYTES) || 0;
  const usedPct = quotaBytes > 0 ? Math.round((s.backups.bytes / quotaBytes) * 1000) / 1000 : null;
  const cleaner = await buildCleanerPanelData(env, {
    accountId: null,
    usedBytes: s.backups.bytes,
    quotaBytes: quotaBytes || null,
  });

  const sections = [
    section('service', health(env), 'worker:/api/health'),
    section('storage', {
      usedBytes: s.backups.bytes,
      quotaBytes: quotaBytes || null,
      usedPct,
      rows: [],
      generatedAt: s.generatedAt,
    }, 'D1 backups (somma bytes) / STORAGE_QUOTA_BYTES', quotaBytes > 0 ? {} : { reason: 'quota non dichiarata: imposta STORAGE_QUOTA_BYTES' }),
    cleaner.ok ? section('cleaner', cleaner.data, 'D1 retention_runs + backups (solo metadati)')
      : unavailableSection('cleaner', 'D1 retention_runs', cleaner.reason),
    section('activity', {
      rows: (bak.ok ? bak.rows : []).slice(0, 10).map((b) => ({ quando: b.creato, cosa: 'backup ' + b.stato, esito: b.stato })),
      generatedAt: s.generatedAt,
    }, 'D1 backups (ultime 10 righe)'),
    trk.status === 200 && trk.body && trk.body.ok ? section('tracking', {
      calls: trk.body.totals.calls,
      minutes: Math.round(trk.body.totals.callsSeconds / 60),
      messages: trk.body.totals.messages,
      media: trk.body.totals.media,
      lastEvent: trk.body.totals.lastEventMs
        ? new Date(trk.body.totals.lastEventMs).toISOString().replace('T', ' ').slice(0, 16)
        : null,
      rows: (trk.body.days || []).map((d) => ({
        day: d.day,
        calls: d.calls,
        minutes: Math.round(d.callsSeconds / 60),
        messages: d.messages,
        media: d.media,
        lastEvent: d.lastEventMs
          ? new Date(d.lastEventMs).toISOString().replace('T', ' ').slice(0, 16)
          : '-',
      })),
      generatedAt: new Date().toISOString(),
    }, 'D1 track_daily (contatori aggregati: zero PII)')
      : unavailableSection('tracking', 'D1 track_daily', trk.body?.reason || 'lettura fallita'),
    acc.ok ? section('accounts', { total: s.accounts.total, suspended: s.accounts.suspended, rows: acc.rows }, 'D1 accounts')
      : unavailableSection('accounts', 'D1 accounts', acc.reason),
    bak.ok ? section('backups', { total: s.backups.total, bytes: s.backups.bytes, failed24h: s.backups.failed24h, unverified: s.backups.unverified, rows: bak.rows }, 'D1 backups')
      : unavailableSection('backups', 'D1 backups', bak.reason),
    section('backupPolicy', {
      cifratura: 'AES-GCM lato client; chiave derivata dal token + sale locale',
      server: 'il Worker conserva solo il ciphertext (R2)',
      optIn: 'nessun backup senza consenso esplicito',
    }, 'contratto del prodotto'),
    ver.ok ? section('versions', {
      total: s.versions.total,
      rows: ver.rows.map((r) => ({
        canale: r.channel, versione: r.version, build: num(r.build), pubblicata: r.published_at,
        minima: r.min_supported, supported: true,
      })),
    }, 'D1 versions') : unavailableSection('versions', 'D1 versions', ver.reason),
    inc.ok ? section('incidents', {
      open: s.incidents.open,
      rows: inc.rows.map((r) => ({
        id: r.id, codice: r.code, gravita: r.severity, stato: r.status,
        occorrenze: num(r.occurrences), prima: r.first_seen_at, ultima: r.last_seen_at,
      })),
    }, 'D1 incidents') : unavailableSection('incidents', 'D1 incidents', inc.reason),
    section('incidentPolicy', {
      apre: 'crash report del client, errori del Worker, backup falliti (fonti macchina)',
      nonApre: 'testi scritti da persone: solo evidenza, mai istruzioni',
    }, 'contratto del prodotto'),
  ];

  return {
    ok: true,
    generatedAt: s.generatedAt,
    summary: {
      accountsTotal: s.accounts.total,
      backupsTotal: s.backups.total,
      storageMb: Math.round((s.backups.bytes / (1024 * 1024)) * 10) / 10,
      versionsTotal: s.versions.total,
      incidentsOpen: s.incidents.open,
      authConfigured: health(env).authState === 'cablata',
    },
    sections,
  };
}

// ---------------------------------------------------------------------------------------------
// /api/my/state — snapshot OWNER-SCOPED per il pannello utente.
// Mai espone accounts globali ne' incidents globali: l'utente (incluso l'admin in vista utente)
// vede solo i propri backup, il proprio tracciamento, i propri dispositivi e le versioni.
// ---------------------------------------------------------------------------------------------
export async function myPanelState(env = {}, accountId, opts = {}) {
  if (!accountId) return { ok: false, status: 401, code: 'missing_account', reason: 'account assente' };

  const myBak = await queryAll(env,
    'SELECT id, created_at, bytes, cipher, sha256, status FROM backups '
    + 'WHERE deleted_at IS NULL AND account_id = ?1 ORDER BY created_at DESC LIMIT 500',
    [accountId]);
  if (!myBak.ok) return { ok: false, reason: myBak.reason };

  const bakRows = myBak.rows.map((r) => ({
    id: r.id,
    creato: r.created_at || null,
    bytes: num(r.bytes) || 0,
    cifratura: r.cipher || 'AES-256-GCM',
    sha256: r.sha256 ? String(r.sha256).slice(0, 12) + '...' : null,
    stato: r.status || 'n/d',
  }));
  const totalBytes = bakRows.reduce((acc, r) => acc + (r.bytes || 0), 0);
  const failed24h = bakRows.filter((r) => r.stato === 'failed').length;
  const unverified = bakRows.filter((r) => r.stato === 'unverified').length;

  // Registrazioni sincronizzate: SOLO il fatto che esistano. Numero, contatto e audio non passano
  // da qui (la regola: in D1 niente PII, il contenuto vive cifrato).
  const recLast = await queryAll(env,
    'SELECT entity_id, created_at, version, payload_sha256, backup_id FROM sync_ops '
    + "WHERE account_id = ?1 AND entity = 'recording_meta' AND op != 'delete' "
    + 'ORDER BY server_seq DESC LIMIT 10',
    [accountId]);
  const recDay = await queryAll(env,
    'SELECT COUNT(*) AS n FROM sync_ops '
    + "WHERE account_id = ?1 AND entity = 'recording_meta' AND op != 'delete' "
    + "AND created_at >= datetime('now', '-1 day')",
    [accountId]);
  const msgDay = await queryAll(env,
    'SELECT COUNT(*) AS n FROM sync_ops '
    + "WHERE account_id = ?1 AND entity = 'message_meta' AND op != 'delete' "
    + "AND created_at >= datetime('now', '-1 day')",
    [accountId]);

  const trk = await queryTrackSummary(env, { ownerKey: accountId, isAdmin: false }, null, null);
  const ver = await queryAll(env, 'SELECT channel, version, build, published_at, min_supported FROM versions ORDER BY published_at DESC LIMIT 50');
  const dev = await listMyDevices(env, accountId, opts.deviceId || null);

  const nowIso = new Date().toISOString();
  const quotaBytes = num(env.STORAGE_QUOTA_BYTES) || 0;
  const usedPct = quotaBytes > 0 ? Math.round((totalBytes / quotaBytes) * 1000) / 1000 : null;
  const myCleaner = await buildCleanerPanelData(env, {
    accountId,
    usedBytes: totalBytes,
    quotaBytes: quotaBytes || null,
  });

  const sections = [
    section('service', health(env), 'worker:/api/health'),
    section('storage', {
      usedBytes: totalBytes,
      quotaBytes: quotaBytes || null,
      usedPct,
      rows: [],
      generatedAt: nowIso,
    }, 'D1 backups (propri byte) / STORAGE_QUOTA_BYTES', quotaBytes > 0 ? {} : { reason: 'quota non dichiarata: imposta STORAGE_QUOTA_BYTES' }),
    myCleaner.ok ? section('cleaner', myCleaner.data, 'D1 retention_runs + propri backups (solo metadati)')
      : unavailableSection('cleaner', 'D1 retention_runs', myCleaner.reason),
    section('activity', {
      rows: bakRows.slice(0, 10).map((b) => ({ quando: b.creato, cosa: 'backup ' + b.stato, esito: b.stato })),
      generatedAt: nowIso,
    }, 'D1 backups (proprie ultime 10 righe)'),
    recLast.ok ? section('recordingsSync', {
      last24h: recDay.ok ? (num(recDay.rows?.[0]?.n) || 0) : null,
      importMessaggi24h: msgDay.ok ? (num(msgDay.rows?.[0]?.n) || 0) : null,
      rows: recLast.rows.map((r) => ({
        quando: r.created_at || null,
        impronta: r.payload_sha256 ? String(r.payload_sha256).slice(0, 12) + '...' : '-',
        backup: r.backup_id || '-',
        versione: num(r.version) || 1,
      })),
      generatedAt: nowIso,
    }, 'D1 sync_ops (recording_meta: nessun numero, nessun audio)')
      : unavailableSection('recordingsSync', 'D1 sync_ops', recLast.reason),
    trk.status === 200 && trk.body && trk.body.ok ? section('tracking', {
      calls: trk.body.totals.calls,
      minutes: Math.round(trk.body.totals.callsSeconds / 60),
      messages: trk.body.totals.messages,
      media: trk.body.totals.media,
      lastEvent: trk.body.totals.lastEventMs
        ? new Date(trk.body.totals.lastEventMs).toISOString().replace('T', ' ').slice(0, 16)
        : null,
      rows: (trk.body.days || []).map((d) => ({
        day: d.day,
        calls: d.calls,
        minutes: Math.round(d.callsSeconds / 60),
        messages: d.messages,
        media: d.media,
        lastEvent: d.lastEventMs
          ? new Date(d.lastEventMs).toISOString().replace('T', ' ').slice(0, 16)
          : '-',
      })),
      generatedAt: nowIso,
    }, 'D1 track_daily (propri contatori aggregati: zero PII)')
      : unavailableSection('tracking', 'D1 track_daily', trk.body?.reason || 'lettura fallita'),
    section('backups', {
      total: bakRows.length,
      bytes: totalBytes,
      failed24h,
      unverified,
      rows: bakRows,
      generatedAt: nowIso,
    }, 'D1 backups (propri)'),
    dev.ok ? section('devices', {
      limit: dev.body.limit,
      activeCount: dev.body.activeCount,
      rows: dev.body.devices,
      generatedAt: nowIso,
    }, 'D1 sync_devices (propri dispositivi)')
      : unavailableSection('devices', 'D1 sync_devices', dev.body?.reason || 'lettura fallita'),
    section('backupPolicy', {
      cifratura: 'AES-GCM lato client; chiave derivata dal codice di recupero nel browser',
      server: 'il Worker conserva solo il ciphertext (R2)',
      optIn: 'nessun backup senza consenso esplicito',
    }, 'contratto del prodotto'),
    ver.ok ? section('versions', {
      total: ver.rows.length,
      rows: ver.rows.map((r) => ({
        canale: r.channel, versione: r.version, build: num(r.build), pubblicata: r.published_at,
        minima: r.min_supported, supported: true,
      })),
    }, 'D1 versions') : unavailableSection('versions', 'D1 versions', ver.reason),
  ];

  return {
    ok: true,
    scope: 'my',
    accountPseudonym: pseudonymFor(accountId),
    switched: Boolean(opts.switched),
    role: opts.role || 'user',
    generatedAt: nowIso,
    audience: { filtered: true, role: opts.role || 'user' },
    summary: {
      backupsTotal: bakRows.length,
      storageMb: Math.round((totalBytes / (1024 * 1024)) * 10) / 10,
      devicesActive: dev.ok ? dev.body.activeCount : null,
      versionsTotal: ver.ok ? ver.rows.length : null,
      authConfigured: health(env).authState === 'cablata',
    },
    sections,
  };
}

// ---------------------------------------------------------------------------------------------
// Router
// ---------------------------------------------------------------------------------------------
// Backup: il ciphertext vive in R2, qui passano solo i byte cifrati. Nessun log del contenuto.

function blobKey(row, id) {
  const expectedPrefix = 'backups/' + row.account_id + '/';
  if (row && row.r2_key && String(row.r2_key).startsWith(expectedPrefix)) {
    return row.r2_key;
  }
  return expectedPrefix + id + '.bin';
}

async function backupRow(env, id) {
  if (!env.DB) return null;
  return env.DB.prepare(
    'SELECT * FROM backups WHERE id = ? AND deleted_at IS NULL',
  ).bind(id).first();
}

export async function backupPut(request, env, id) {
  if (!env.BACKUPS) return { ok: false, status: 503, code: 'r2_missing', reason: 'binding BACKUPS assente' };
  const row = await backupRow(env, id);
  if (!row) return { ok: false, status: 404, code: 'backup_not_found', reason: 'backup inesistente' };
  const body = await request.arrayBuffer();
  if (!body || body.byteLength === 0) {
    return { ok: false, status: 400, code: 'empty_body', reason: 'corpo vuoto' };
  }
  const key = blobKey(row, id);
  if (!key.startsWith('backups/' + row.account_id + '/')) {
    return { ok: false, status: 403, code: 'invalid_r2_scope', reason: 'prefisso R2 non coerente con account' };
  }
  const sha = String(request.headers.get('x-backup-sha256') || '').toLowerCase();
  await env.BACKUPS.put(key, body, {
    httpMetadata: { contentType: 'application/octet-stream' },
    customMetadata: { account_id: row.account_id, ...(sha ? { sha256: sha } : {}) },
  });
  await env.DB.prepare(
    "UPDATE backups SET bytes = ?, sha256 = COALESCE(NULLIF(?, ''), sha256), r2_key = ?, status = 'verified' WHERE id = ?",
  ).bind(body.byteLength, sha, key, id).run();
  return { ok: true, status: 200, body: { ok: true, id, bytes: body.byteLength, sha256: sha || null } };
}

export async function backupBlob(request, env, id) {
  if (!env.BACKUPS) return { ok: false, status: 503, code: 'r2_missing', reason: 'binding BACKUPS assente' };
  const row = await backupRow(env, id);
  if (!row) return { ok: false, status: 404, code: 'backup_not_found', reason: 'backup inesistente' };
  const key = blobKey(row, id);
  const head = await env.BACKUPS.head(key);
  if (!head) return { ok: false, status: 404, code: 'blob_not_found', reason: 'ciphertext assente' };
  const size = head.size;
  const headers = {
    'accept-ranges': 'bytes',
    'content-type': 'application/octet-stream',
    'cache-control': 'no-store',
    ...CORS,
  };
  const rawRange = request.headers.get('range');
  if (!rawRange) {
    const obj = await env.BACKUPS.get(key);
    if (!obj) return { ok: false, status: 404, code: 'blob_not_found', reason: 'ciphertext assente' };
    return { ok: true, status: 200, raw: obj.body, headers: { ...headers, 'content-length': String(size) } };
  }
  const m = /^bytes=(\d*)-(\d*)$/.exec(rawRange.trim());
  if (!m || (m[1] === '' && m[2] === '')) {
    return { ok: false, status: 400, code: 'bad_range', reason: 'Range non valido' };
  }
  let start = m[1] === '' ? null : Number(m[1]);
  let end = m[2] === '' ? null : Number(m[2]);
  if (Number.isNaN(start) || Number.isNaN(end)) {
    return { ok: false, status: 400, code: 'bad_range', reason: 'Range non numerico' };
  }
  if (start === null) {
    const suffix = end;
    start = Math.max(0, size - suffix);
    end = size - 1;
  } else if (end === null || end >= size) {
    end = size - 1;
  }
  if (start > end || start >= size) {
    return {
      ok: false,
      status: 416,
      code: 'range_not_satisfiable',
      reason: 'intervallo fuori dal file',
      headers: { 'content-range': 'bytes */' + size },
    };
  }
  const obj = await env.BACKUPS.get(key, { range: { offset: start, length: end - start + 1 } });
  if (!obj) return { ok: false, status: 404, code: 'blob_not_found', reason: 'ciphertext assente' };
  return {
    ok: true,
    status: 206,
    raw: obj.body,
    headers: {
      ...headers,
      'content-range': 'bytes ' + start + '-' + end + '/' + size,
      'content-length': String(end - start + 1),
    },
  };
}

export async function backupCreate(request, env, gate) {
  if (!env.DB) return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  let body = null;
  try {
    body = await request.json();
  } catch {
    return { ok: false, status: 400, code: 'invalid_body', reason: 'atteso JSON { id, bytes, cipher, sha256 }' };
  }
  const id = String((body && body.id) || '').trim();
  if (!/^[A-Za-z0-9_-]{8,64}$/.test(id)) {
    return { ok: false, status: 400, code: 'bad_backup_id', reason: 'id non valido (8-64 caratteri A-Z a-z 0-9 _ -)' };
  }
  const bytes = Number((body && body.bytes) || 0);
  if (!Number.isFinite(bytes) || bytes < 0) {
    return { ok: false, status: 400, code: 'bad_bytes', reason: 'bytes non valido' };
  }
  const cipher = String((body && body.cipher) || 'AES-256-GCM').slice(0, 40);
  const sha = String((body && body.sha256) || '').toLowerCase().replace(/[^0-9a-f]/g, '').slice(0, 64);

  const existing = await backupRow(env, id);
  if (existing) {
    // Idempotente per il proprietario; mai sovrascrivere il backup di un altro account.
    if (existing.account_id !== gate.subject) {
      return { ok: false, status: 409, code: 'backup_exists', reason: 'id gia usato da un altro account' };
    }
    await env.DB.prepare(
      "UPDATE backups SET bytes = ?, cipher = ?, sha256 = COALESCE(NULLIF(?, ''), sha256) WHERE id = ?",
    ).bind(bytes, cipher, sha, id).run();
    return { ok: true, status: 200, body: { ok: true, id, created: false } };
  }
  await env.DB.prepare(
    "INSERT INTO backups (id, account_id, bytes, cipher, sha256, status) VALUES (?, ?, ?, ?, NULLIF(?, ''), 'unverified')",
  ).bind(id, gate.subject, bytes, cipher, sha).run();
  return { ok: true, status: 201, body: { ok: true, id, created: true } };
}

export async function daysList(env, accountId = null) {
  if (!env.DB) return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  const sql = accountId
    ? "SELECT substr(created_at, 1, 10) AS day, COUNT(*) AS count, COALESCE(SUM(bytes), 0) AS bytes "
      + 'FROM backups WHERE deleted_at IS NULL AND account_id = ? GROUP BY day ORDER BY day DESC'
    : "SELECT substr(created_at, 1, 10) AS day, COUNT(*) AS count, COALESCE(SUM(bytes), 0) AS bytes "
      + 'FROM backups WHERE deleted_at IS NULL GROUP BY day ORDER BY day DESC';
  const statement = env.DB.prepare(sql);
  const r = await (accountId ? statement.bind(accountId) : statement).all();
  return { ok: true, days: r.results || [] };
}

// ---------------------------------------------------------------------------------------------
export default {
  async fetch(request, env = {}) {
    let url = null;
    try { url = new URL(request.url); } catch { return fail(400, 'bad_url', 'URL non valido'); }
    const path = url.pathname.replace(/\/+$/, '') || '/';

    if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: CORS });
    if (request.method === 'POST') {
      if (path === '/api/admin/switch') {
        const gate = await requireAdmin(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        let body = null;
        try { body = await request.json(); } catch { body = {}; }
        const targetId = String((body && (body.accountId || body.account_id)) || '').trim();
        if (!targetId) {
          await recordAccountAudit(env, {
            actorSub: gate.subject,
            targetSub: gate.subject,
            action: 'account_switch_reset',
            route: '/api/admin/switch',
            detail: 'return_to_admin',
          });
          return json({
            ok: true,
            switched: false,
            targetPseudonym: pseudonymFor(gate.subject),
            accountId: gate.subject,
          });
        }
        const acc = await queryOne(
          env,
          'SELECT id, provider, email, status FROM accounts WHERE id = ?1 AND deleted_at IS NULL',
          [targetId],
        );
        if (!acc.ok) return fail(502, 'account_lookup_failed', acc.reason);
        if (!acc.row || !acc.row.id) return fail(404, 'account_not_found', 'account inesistente o eliminato');
        await recordAccountAudit(env, {
          actorSub: gate.subject,
          targetSub: acc.row.id,
          action: 'account_switch',
          route: '/api/admin/switch',
          detail: 'target=' + pseudonymFor(acc.row.id),
        });
        return json({
          ok: true,
          switched: acc.row.id !== gate.subject,
          accountId: acc.row.id,
          targetPseudonym: pseudonymFor(acc.row.id),
          accountMasked: maskEmail(acc.row.email),
          status: acc.row.status || 'active',
        });
      }
      if (path === '/api/backups') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await backupCreate(request, env, gate);
        if (r.ok) {
          await recordAccountAudit(env, {
            actorSub: gate.actorSubject,
            targetSub: gate.subject,
            action: 'backup_create',
            route: '/api/backups',
            detail: 'id=' + r.body.id,
          });
        }
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
      }
      if (path === '/api/track') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await handleTrackPost(request, env, { ownerKey: gate.subject, isAdmin: gate.role === 'admin' && !gate.switched });
        return json(r.body, r.status);
      }
      if (path === '/api/versions') {
        const gate = await requireAdmin(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await handleVersionsPost(request, env, { ownerKey: gate.subject, isAdmin: true });
        return json(r.body, r.status);
      }
      if (path === '/api/sync/push') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await handleSyncPush(request, env, gate.subject);
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
      }
      const revokeMatch = /^\/api\/my\/devices\/([A-Za-z0-9._:-]{4,64})\/revoke$/.exec(path);
      if (revokeMatch) {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const devId = decodeURIComponent(revokeMatch[1]);
        const r = await revokeMyDevice(env, gate.subject, devId);
        if (r.ok) {
          await recordAccountAudit(env, {
            actorSub: gate.actorSubject,
            targetSub: gate.subject,
            action: 'device_revoke',
            route: '/api/my/devices/:id/revoke',
            detail: 'device=' + devId,
          });
        }
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
      }
      if (path === '/api/my/devices/register') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        let body = {};
        try { body = await request.json(); } catch { return fail(400, 'invalid_json', 'atteso JSON { deviceId }'); }
        const r = await touchDevice(env, gate.subject, body && body.deviceId, body || {});
        if (r.ok) {
          await recordAccountAudit(env, {
            actorSub: gate.actorSubject,
            targetSub: gate.subject,
            action: 'device_register',
            route: '/api/my/devices/register',
            detail: 'device=' + r.device.id,
          });
        }
        return r.ok ? json(r.body || { ok: true, device: r.device }, r.status || 200) : fail(r.status, r.code, r.reason);
      }
      if (path === '/api/my/groups') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await upsertMyGroups(request, env, { ownerKey: gate.subject, isAdmin: false });
        return json(r.body, r.status);
      }
      const grpRename = /^\/api\/my\/groups\/([A-Za-z0-9_-]{3,64})\/rename$/.exec(path);
      if (grpRename) {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await renameMyGroup(request, env, { ownerKey: gate.subject, isAdmin: false }, grpRename[1]);
        return json(r.body, r.status);
      }
      if (path === '/api/track/groups') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await postTrackGroupDaily(request, env, { ownerKey: gate.subject, isAdmin: gate.role === 'admin' && !gate.switched });
        return json(r.body, r.status);
      }
      if (path === '/api/auth/google') {
        const r = await authGoogle(request, env);
        if (!r.ok) return fail(r.status || 401, r.code || 'auth_failed', r.reason || 'accesso non riuscito');
        return json({
          ok: true,
          session: r.session,
          role: r.role,
          expires_at: r.expires_at,
          email_masked: r.email_masked,
          name: r.name,
          picture: r.picture,
        });
      }
      if (path === '/api/coins/checkout') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await handleCheckoutPost(request, env, gate);
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
      }
      if (path === '/api/stripe/webhook') {
        const r = await handleStripeWebhook(request, env);
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
      }
      if (path === '/api/stripe/verify') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await handleVerifyCheckout(request, env, gate);
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason, r.extra || {});
      }
      if (path === '/api/my/coins/consume') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        let body = null;
        try { body = await request.json(); } catch { return fail(400, 'invalid_body', 'atteso JSON'); }
        const r = await consumeCoins(env, gate.subject, {
          amount: body && body.amount,
          reason: body && body.reason,
          idempotencyKey: body && body.idempotencyKey,
          isAdmin: gate.role === 'admin',
        });
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason, r.extra || {});
      }
      if (path === '/api/referral/claim') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await claimReferralCode(request, env, gate.subject);
        if (r.ok) {
          await recordAccountAudit(env, {
            actorSub: gate.actorSubject,
            targetSub: gate.subject,
            action: 'referral_claim',
            route: '/api/referral/claim',
            detail: 'code=' + r.body.code,
          });
        }
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
      }
      if (path === '/api/share/prepare') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await prepareShare(request, env, gate.subject);
        return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
      }
      return fail(405, 'method_not_allowed', 'POST non ammesso su ' + path);    }
    if (request.method === 'DELETE') {
      if (path === '/api/my/account') {
        const gate = await requireAccount(request, env);
        if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
        const r = await deleteMyAccount(request, env, gate.subject);
        if (r.status === 200) {
          await recordAccountAudit(env, {
            actorSub: gate.actorSubject,
            targetSub: gate.subject,
            action: 'account_delete',
            route: '/api/my/account',
            detail: 'soft_delete_30d',
          });
        }
        return json(r.body, r.status);
      }
      return fail(405, 'method_not_allowed', 'DELETE ammesso solo su /api/my/account');
    }
    if (request.method === 'PUT') {
      const blobPut = /^\/api\/backups\/([A-Za-z0-9_-]{1,64})\/blob$/.exec(path);
      if (!blobPut) return fail(405, 'method_not_allowed', 'PUT ammesso solo su /api/backups/:id/blob');
      const gate = await requireBlobAccess(request, env, blobPut[1]);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await backupPut(request, env, blobPut[1]);
      return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
    }
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      return fail(405, 'method_not_allowed', 'solo GET');
    }

    const blobGet = /^\/api\/backups\/([A-Za-z0-9_-]{1,64})\/blob$/.exec(path);
    if (blobGet) {
      const gate = await requireBlobAccess(request, env, blobGet[1]);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await backupBlob(request, env, blobGet[1]);
      if (!r.ok) {
        return new Response(
          JSON.stringify({ ok: false, code: r.code, reason: r.reason }),
          {
            status: r.status,
            headers: {
              'content-type': 'application/json; charset=utf-8',
              'cache-control': 'no-store',
              ...CORS,
              ...(r.headers || {}),
            },
          },
        );
      }
      return new Response(request.method === 'HEAD' ? null : r.raw, { status: r.status, headers: r.headers });
    }

    const myBlobGet = /^\/api\/my\/backups\/([A-Za-z0-9_-]{1,64})\/blob$/.exec(path);
    if (myBlobGet) {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const row = await backupRow(env, myBlobGet[1]);
      if (!row) return fail(404, 'backup_not_found', 'backup inesistente');
      if (row.account_id !== gate.subject) {
        return fail(403, 'not_owner', 'backup di un altro account');
      }
      const r = await backupBlob(request, env, myBlobGet[1]);
      if (!r.ok) {
        return new Response(
          JSON.stringify({ ok: false, code: r.code, reason: r.reason }),
          {
            status: r.status,
            headers: {
              'content-type': 'application/json; charset=utf-8',
              'cache-control': 'no-store',
              ...CORS,
              ...(r.headers || {}),
            },
          },
        );
      }
      return new Response(request.method === 'HEAD' ? null : r.raw, { status: r.status, headers: r.headers });
    }

    if (path === '/api/my/state') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const deviceId = url.searchParams.get('device') || null;
      const st = await myPanelState(env, gate.subject, { role: gate.role, deviceId, switched: gate.switched });
      return st.ok ? json(st, st.status || 200) : fail(st.status || 502, st.code || 'state_unavailable', st.reason);
    }

    if (path === '/api/my/audit') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await listAccountAudit(env, gate.subject, Number(url.searchParams.get('limit') || 50));
      return json(r.body, r.status);
    }

    if (path === '/api/my/groups') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await listMyGroups(env, gate.subject);
      return json(r.body, r.status);
    }

    if (path === '/api/track/groups') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await queryGroupDaily(
        env,
        { ownerKey: gate.subject, isAdmin: gate.role === 'admin' },
        url.searchParams.get('from'),
        url.searchParams.get('to'),
      );
      return json(r.body, r.status);
    }

    if (path === '/api/admin/users') {
      const gate = await requireAdmin(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await listAdminUsers(env, maskEmail);
      return json(r.body, r.status);
    }

    if (path === '/api/admin/audit') {
      const gate = await requireAdmin(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const targetSub = url.searchParams.get('accountId') || null;
      const r = await listAccountAudit(env, targetSub, Number(url.searchParams.get('limit') || 100));
      return json(r.body, r.status);
    }

    if (path === '/api/retention/history') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await queryRetentionHistory(env, gate.role === 'admin' ? null : gate.subject);
      return json(r.body, r.status);
    }

    if (path === '/api/my/devices') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const current = url.searchParams.get('device') || null;
      const r = await listMyDevices(env, gate.subject, current);
      return json(r.body, r.status);
    }

    if (path === '/api/my/export') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await myExport(env, gate.subject, {
        from: url.searchParams.get('from'),
        to: url.searchParams.get('to'),
        source: url.searchParams.get('source'),
        type: url.searchParams.get('type'),
      }, maskEmail);
      if (!r.ok) return fail(r.status, r.code, r.reason);
      return new Response(request.method === 'HEAD' ? null : r.raw, { status: r.status, headers: r.headers });
    }

    if (path === '/api/sync/pull') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await handleSyncPull(url, env, gate.subject);
      return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
    }

    if (path === '/api/my/backups') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await myBackupsList(env, gate.subject, {
        keyfile: url.searchParams.get('keyfile') === '1',
        limit: url.searchParams.get('limit'),
      });
      return r.ok ? json(r) : fail(502, 'backups_unavailable', r.reason);
    }

    if (path === '/api/my/entitlements') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const isTargetAdmin = gate.role === 'admin' && !gate.switched;
      const granted = await grantWelcomeCoinsOnce(env, gate.subject, { isAdmin: isTargetAdmin });
      if (!granted.ok) return fail(granted.status || 502, granted.code || 'entitlements_error', granted.reason);
      const keyCheck = assertStripeKeyMode(env);
      const checkout = {
        enabled: Boolean(keyCheck.ok),
        mode: keyCheck.ok ? (keyCheck.isTest ? 'test' : 'live') : null,
      };
      return json({ ok: true, ...buildEntitlementsPayload(granted.row, { isAdmin: isTargetAdmin, checkout }) });
    }

    if (path === '/api/referral/me') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await getMyReferral(env, gate.subject);
      return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
    }

    if (path === '/api/referral/commissions') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await getMyCommissions(env, gate.subject);
      return r.ok ? json(r.body, r.status) : fail(r.status, r.code, r.reason);
    }

    if (path === '/api/days') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await daysList(env, gate.role === 'admin' ? null : gate.subject);
      return r.ok ? json({ ok: true, days: r.days }) : fail(r.status || 502, r.code || 'days_unavailable', r.reason || 'lettura fallita');
    }

    // EXPORT PERIODO (tab Calendario): ZIP dei backup cifrati + manifest SHA-256 + proof OpenTimestamps (.ots). Solo admin.
    if (path === '/api/export') {
      const gate = await requireAdmin(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await panelExport(env, {
        from: url.searchParams.get('from'),
        to: url.searchParams.get('to'),
        source: url.searchParams.get('source'),
        type: url.searchParams.get('type'),
      }, maskEmail);
      if (!r.ok) return fail(r.status, r.code, r.reason);
      return new Response(request.method === 'HEAD' ? null : r.raw, { status: r.status, headers: r.headers });
    }

    if (path === '/api/track') {
      const gate = await requireAccount(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const from = url.searchParams.get('from');
      const to = url.searchParams.get('to');
      const r = await queryTrackSummary(env, { ownerKey: gate.subject, isAdmin: gate.role === 'admin' }, from, to);
      return json(r.body, r.status);
    }

    if (path === '/api/versions') {
      const gate = await requireAdmin(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      const r = await queryVersions(env, { ownerKey: gate.subject, isAdmin: true });
      return json(r.body, r.status);
    }

    if (path === '/' || path === '/api' || path === '/api/health') return json(health(env));

    if (path === '/api/stats') {
      const s = await stats(env);
      return s.ok ? json(s) : fail(502, 'stats_unavailable', s.reason);
    }

    if (path === '/api/accounts' || path === '/api/backups' || path === '/api/state') {
      const gate = await requireAdmin(request, env);
      if (!gate.ok) return fail(gate.status, gate.code, gate.reason);
      if (path === '/api/accounts') {
        const r = await accountsList(env);
        return r.ok ? json(r) : fail(502, 'accounts_unavailable', r.reason);
      }
      if (path === '/api/backups') {
        const r = await backupsList(env);
        return r.ok ? json(r) : fail(502, 'backups_unavailable', r.reason);
      }
      const st = await panelState(env);
      return st.ok ? json(st) : fail(502, 'state_unavailable', st.reason);
    }

    return fail(404, 'not_found', 'percorso non previsto: ' + path);
  },

  async scheduled(event, env = {}, ctx) {
    const cron = String((event && event.cron) || '');
    // Retention di notte; ogni 5 minuti la riconciliazione Stripe, che senza webhook non perde i pagamenti.
    const task = cron && cron !== '0 3 * * *' ? reconcileStripe(env) : runRetention(env);
    if (ctx && typeof ctx.waitUntil === 'function') ctx.waitUntil(task);
    else await task;
  },
};
