// Testimone — Stripe dedicato (test mode; passaggio live solo con PIN scritto dall'owner).
// Regole vincolanti:
// - Login Google obbligatorio prima del checkout (enforced dal router con requireAccount).
// - Saldo monete NON blocca mai l'acquisto.
// - branding_settings[display_name] = 'Testimone' su ogni sessione.
// - Webhook fail-closed con verifica HMAC-SHA256 e dedupe su `stripe_events`.

import { DAY_MS, ensureEntitlementRow, isPriceIdAllowed, resolveCatalogItem } from './entitlements.js';
import { creditCoins } from './coins.js';
import { normalizeReferralCode, recordReferralCommissionForPayment } from './referral.js';

const MAX_TOLERANCE_SEC = 300;

function hexToBytes(hex) {
  if (!/^[0-9a-fA-F]+$/.test(hex) || hex.length % 2 !== 0) return null;
  const bytes = new Uint8Array(hex.length / 2);
  for (let i = 0; i < bytes.length; i++) bytes[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  return bytes;
}

export async function verifyStripeSignature(payload, sigHeader, secret, nowSec = Math.floor(Date.now() / 1000)) {
  if (!sigHeader || !secret) return false;
  const parts = String(sigHeader).split(',').map((p) => p.trim());
  const ts = parts.find((p) => p.startsWith('t='))?.slice(2);
  const v1 = parts.find((p) => p.startsWith('v1='))?.slice(3);
  if (!ts || !v1) return false;
  const tsNum = Number(ts);
  if (!Number.isFinite(tsNum) || Math.abs(nowSec - tsNum) > MAX_TOLERANCE_SEC) return false;
  const sigBytes = hexToBytes(v1);
  if (!sigBytes) return false;
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['verify'],
  );
  return crypto.subtle.verify('HMAC', key, sigBytes, new TextEncoder().encode(`${ts}.${payload}`));
}

export function assertStripeKeyMode(env = {}) {
  const key = String(env.STRIPE_SECRET_KEY || '').trim();
  if (!key) {
    return { ok: false, status: 501, code: 'stripe_not_configured', reason: 'STRIPE_SECRET_KEY assente' };
  }
  if (key.startsWith('sk_live_') && !String(env.STRIPE_LIVE_PIN || '').trim()) {
    return {
      ok: false,
      status: 403,
      code: 'stripe_live_requires_pin',
      reason: 'passaggio Stripe live bloccato: manca STRIPE_LIVE_PIN approvato dall owner',
    };
  }
  if (!key.startsWith('sk_test_') && !key.startsWith('sk_live_')) {
    return {
      ok: false,
      status: 501,
      code: 'stripe_invalid_key',
      reason: 'STRIPE_SECRET_KEY non riconosciuta (attesa sk_test_ o sk_live_ con PIN)',
    };
  }
  return { ok: true, key, isTest: key.startsWith('sk_test_') };
}

export function safeReturnOrigin(urlStr, env = {}) {
  const fallback = String(env.PANEL_ORIGIN || 'https://testimone.pages.dev').replace(/\/+$/, '');
  if (!urlStr || typeof urlStr !== 'string') return fallback;
  try {
    const u = new URL(urlStr);
    if (u.protocol === 'https:' || u.hostname === 'localhost' || u.hostname === '127.0.0.1') {
      return u.origin;
    }
  } catch { /* fallback */ }
  return fallback;
}

/**
 * POST /api/coins/checkout — crea sessione Stripe Checkout (abbonamento o pacchetto monete).
 * NON controlla mai il saldo monete.
 */
export async function handleCheckoutPost(request, env, gate, fetchImpl = fetch) {
  const keyCheck = assertStripeKeyMode(env);
  if (!keyCheck.ok) return keyCheck;

  let body = null;
  try {
    body = await request.json();
  } catch {
    return { ok: false, status: 400, code: 'invalid_body', reason: 'atteso JSON { planId }' };
  }

  const planId = body && (body.planId || body.packageId || body.plan);
  const item = resolveCatalogItem(planId, env);
  if (!item) {
    return { ok: false, status: 400, code: 'unknown_plan', reason: 'piano o pacchetto non riconosciuto' };
  }
  if (!isPriceIdAllowed(item.priceId, env)) {
    return { ok: false, status: 403, code: 'price_not_allowed', reason: 'price id non presente in allowlist' };
  }
  if (keyCheck.isTest && item.priceId.startsWith('price_live_')) {
    return { ok: false, status: 403, code: 'price_mode_mismatch', reason: 'price live non ammesso in test mode' };
  }

  const origin = safeReturnOrigin(body && body.returnOrigin, env);
  const successUrl = `${origin}/?tab=premium&checkout=success&session_id={CHECKOUT_SESSION_ID}`;
  const cancelUrl = `${origin}/?tab=premium&checkout=cancel`;

  const params = new URLSearchParams();
  params.set('mode', item.mode);
  params.set('line_items[0][price]', item.priceId);
  params.set('line_items[0][quantity]', '1');
  params.set('success_url', successUrl);
  params.set('cancel_url', cancelUrl);
  params.set('client_reference_id', gate.subject);
  params.set('metadata[product]', 'testimone');
  params.set('metadata[account_id]', gate.subject);
  params.set('metadata[plan_id]', item.id);
  if (item.coins) params.set('metadata[coins]', String(item.coins));
  // I metadata vanno anche sull'abbonamento: senza, un rinnovo senza webhook non saprebbe a chi appartiene.
  if (item.mode === 'subscription') {
    params.set('subscription_data[metadata][product]', 'testimone');
    params.set('subscription_data[metadata][account_id]', gate.subject);
    params.set('subscription_data[metadata][plan_id]', item.id);
  }
  const refCode = normalizeReferralCode(body && (body.referralCode || body.ref || body.promotionCode));
  if (refCode) params.set('metadata[referral_code]', refCode);
  params.set('branding_settings[display_name]', 'Testimone');
  params.set('allow_promotion_codes', 'true');

  let res;
  try {
    res = await fetchImpl('https://api.stripe.com/v1/checkout/sessions', {
      method: 'POST',
      headers: {
        authorization: `Bearer ${keyCheck.key}`,
        'content-type': 'application/x-www-form-urlencoded',
      },
      body: params.toString(),
    });
  } catch (e) {
    return { ok: false, status: 502, code: 'stripe_network', reason: String((e && e.message) || e) };
  }

  const data = await res.json().catch(() => null);
  if (!res.ok || !data || !data.url) {
    return {
      ok: false,
      status: 502,
      code: 'stripe_checkout_failed',
      reason: (data && data.error && data.error.message) || `HTTP ${res.status}`,
    };
  }

  return {
    ok: true,
    status: 200,
    body: {
      ok: true,
      id: data.id,
      url: data.url,
      mode: keyCheck.isTest ? 'test' : 'live',
      planId: item.id,
      priceId: item.priceId,
    },
  };
}

/**
 * Applica il diritto di una sessione di checkout pagata: monete o abbonamento, piu' la commissione invito.
 * Una sola funzione per tre strade (webhook, verifica al ritorno, riconciliazione periodica):
 * tre porte d'ingresso, una sola verita' scritta su D1.
 */
export async function fulfillCheckoutSession(env, session, { eventId = null, nowMs = Date.now() } = {}) {
  const obj = session || {};
  const meta = obj.metadata || {};
  const accountId = String(obj.client_reference_id || meta.account_id || '').trim();
  if (!accountId) return { applied: false, granted: null, reason: 'account_id assente' };

  const item = resolveCatalogItem(String(meta.plan_id || '').trim(), env);
  await ensureEntitlementRow(env, accountId, { nowMs });
  const nowIso = new Date(nowMs).toISOString();
  let granted = null;

  if (item && item.kind === 'coins') {
    await creditCoins(env, accountId, item.coins, `stripe:${item.id}`, eventId, { nowMs });
    granted = { kind: 'coins', planId: item.id, coins: item.coins };
  } else if (item && item.kind === 'subscription') {
    const days = item.interval === 'year' ? 365 : 30;
    const untilIso = new Date(nowMs + days * DAY_MS).toISOString();
    await env.DB.prepare(
      "UPDATE entitlements SET plan = ?, status = 'active', premium_until = ?, "
      + 'stripe_customer_id = COALESCE(?, stripe_customer_id), '
      + 'stripe_subscription_id = COALESCE(?, stripe_subscription_id), '
      + 'updated_at = ? WHERE account_id = ?',
    ).bind(
      item.id,
      untilIso,
      obj.customer || null,
      obj.subscription || null,
      nowIso,
      accountId,
    ).run();
    granted = { kind: 'subscription', planId: item.id, until: untilIso };
  }

  const grossCents = Number(obj.amount_total ?? obj.amount_subtotal ?? 0);
  const currency = String(obj.currency || 'eur').toLowerCase();
  if (grossCents > 0) {
    await recordReferralCommissionForPayment(env, {
      inviteeAccountId: accountId,
      stripeEventId: eventId || `cs_${obj.id || 'unknown'}`,
      grossCents,
      currency,
      nowMs,
    }).catch(() => {});
  }

  return { applied: Boolean(granted), granted, accountId };
}

function asStripeObject(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) return null;
  return body.object && body.data && typeof body.data === 'object' && !Array.isArray(body.data) ? body.data : body;
}

/**
 * Marcatore unico di "sessione gia' consegnata", condiviso da webhook, verifica e riconciliazione:
 * senza, lo stesso acquisto arrivato da due strade (es. webhook + cron) verrebbe consegnato due volte.
 */
async function claimSessionFulfillment(env, sessionId, { nowMs = Date.now() } = {}) {
  const key = `session:${sessionId}`;
  const seen = await env.DB.prepare('SELECT id FROM stripe_events WHERE id = ?').bind(key).first();
  if (seen) return { claimed: false, key };
  await env.DB.prepare('INSERT INTO stripe_events (id, type, received_at) VALUES (?, ?, ?)')
    .bind(key, 'checkout.session.completed', new Date(nowMs).toISOString()).run();
  return { claimed: true, key };
}

function asStripeList(body) {
  if (!body || typeof body !== 'object') return [];
  if (Array.isArray(body)) return body;
  return Array.isArray(body.data) ? body.data : [];
}

/**
 * POST /api/stripe/verify — l'app torna dal browser e chiede "ho pagato?".
 * Fonte di verita' l'API Stripe (non il ritorno del browser, falsificabile): la sessione appartiene
 * all'account che la chiede? e' pagata? solo allora il diritto viene scritto, una sola volta.
 */
export async function handleVerifyCheckout(request, env, gate, fetchImpl = fetch) {
  const keyCheck = assertStripeKeyMode(env);
  if (!keyCheck.ok) return keyCheck;
  if (!env.DB) return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };

  let body = null;
  try {
    body = await request.json();
  } catch {
    return { ok: false, status: 400, code: 'invalid_body', reason: 'atteso JSON { sessionId }' };
  }
  const sessionId = String((body && (body.sessionId || body.session_id)) || '').trim();
  if (!/^cs_[A-Za-z0-9_]+$/.test(sessionId)) {
    return { ok: false, status: 400, code: 'invalid_session', reason: 'sessionId Stripe non valido' };
  }

  let res;
  try {
    res = await fetchImpl(`https://api.stripe.com/v1/checkout/sessions/${encodeURIComponent(sessionId)}`, {
      headers: { authorization: `Bearer ${keyCheck.key}` },
    });
  } catch (e) {
    return { ok: false, status: 502, code: 'stripe_network', reason: String((e && e.message) || e) };
  }
  const data = asStripeObject(await res.json().catch(() => null));
  if (!res.ok || !data || !data.id) {
    return { ok: false, status: 404, code: 'session_not_found', reason: 'sessione di pagamento non trovata' };
  }

  const owner = String(data.client_reference_id || (data.metadata && data.metadata.account_id) || '').trim();
  if (owner !== gate.subject) {
    return { ok: false, status: 403, code: 'not_your_session', reason: 'la sessione appartiene a un altro account' };
  }
  const paid = data.payment_status === 'paid' || data.payment_status === 'no_payment_required';
  if (!paid) {
    return { ok: false, status: 409, code: 'not_paid', reason: 'pagamento non ancora completato', extra: { paymentStatus: data.payment_status || null } };
  }

  const claim = await claimSessionFulfillment(env, data.id, { nowMs: Date.now() });
  if (!claim.claimed) {
    return { ok: true, status: 200, body: { ok: true, duplicate: true, sessionId: data.id } };
  }
  const out = await fulfillCheckoutSession(env, data, { eventId: claim.key, nowMs: Date.now() });
  await env.DB.prepare('UPDATE stripe_events SET processed_at = ? WHERE id = ?')
    .bind(new Date().toISOString(), claim.key).run();
  return {
    ok: true,
    status: 200,
    body: { ok: true, duplicate: false, sessionId: data.id, granted: out.granted },
  };
}

/**
 * Riconciliazione periodica: senza webhook il pagamento non va perso.
 * Legge le sessioni pagate delle ultime ore e gli abbonamenti, e scrive il diritto mancante.
 * Idempotente: la chiave di dedupe e' `cs_<session_id>`, la stessa che usa la verifica al ritorno.
 */
export async function reconcileStripe(env, { nowMs = Date.now(), fetchImpl = fetch, lookbackHours = 72, limit = 50 } = {}) {
  const keyCheck = assertStripeKeyMode(env);
  if (!keyCheck.ok) return { ok: false, status: keyCheck.status, code: keyCheck.code, reason: keyCheck.reason };
  if (!env.DB) return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };

  const headers = { authorization: `Bearer ${keyCheck.key}` };
  const sinceSec = Math.floor(nowMs / 1000) - Math.max(1, lookbackHours) * 3600;
  const report = { ok: true, status: 200, scanned: 0, fulfilled: 0, subscriptions: 0, failed: [] };

  const listUrl = `https://api.stripe.com/v1/checkout/sessions?${new URLSearchParams({
    limit: String(limit),
    'created[gte]': String(sinceSec),
  }).toString()}`;

  try {
    const res = await fetchImpl(listUrl, { headers });
    const rows = asStripeList(await res.json().catch(() => null));
    for (const s of rows) {
      report.scanned++;
      if (!s || s.payment_status !== 'paid') continue;
      const meta = s.metadata || {};
      // Sull'account Stripe convivono piu' prodotti: si tocca solo cio' che e' nostro.
      if (String(meta.product || '') !== 'testimone') continue;
      const claim = await claimSessionFulfillment(env, s.id, { nowMs });
      if (!claim.claimed) continue;
      const out = await fulfillCheckoutSession(env, s, { eventId: claim.key, nowMs });
      await env.DB.prepare('UPDATE stripe_events SET processed_at = ? WHERE id = ?')
        .bind(new Date(nowMs).toISOString(), claim.key).run();
      if (out.applied) report.fulfilled++;
    }
  } catch (e) {
    report.failed.push({ stage: 'sessions', reason: String((e && e.message) || e) });
  }

  // Rinnovi e disdette: senza webhook il periodo pagato va comunque allineato.
  const subUrl = `https://api.stripe.com/v1/subscriptions?${new URLSearchParams({
    limit: String(limit),
    status: 'all',
  }).toString()}`;
  try {
    const res = await fetchImpl(subUrl, { headers });
    const rows = asStripeList(await res.json().catch(() => null));
    const nowIso = new Date(nowMs).toISOString();
    for (const sub of rows) {
      const meta = (sub && sub.metadata) || {};
      if (String(meta.product || '') !== 'testimone') continue;
      const accountId = String(meta.account_id || '').trim();
      if (!accountId) continue;
      const item = resolveCatalogItem(String(meta.plan_id || ''), env);
      if (!item || item.kind !== 'subscription') continue;
      const periodEnd = Number(sub.current_period_end) || 0;
      const status = String(sub.status || '');
      const activeIs = status === 'active' || status === 'trialing';
      const untilIso = periodEnd ? new Date(periodEnd * 1000).toISOString() : null;
      if (activeIs) {
        await env.DB.prepare(
          "UPDATE entitlements SET plan = ?, status = 'active', premium_until = ?, "
          + 'stripe_customer_id = COALESCE(?, stripe_customer_id), '
          + 'stripe_subscription_id = COALESCE(?, stripe_subscription_id), updated_at = ? WHERE account_id = ?',
        ).bind(item.id, untilIso, sub.customer || null, sub.id || null, nowIso, accountId).run();
      } else if (status === 'past_due' || status === 'unpaid') {
        await env.DB.prepare("UPDATE entitlements SET status = 'past_due', updated_at = ? WHERE account_id = ?")
          .bind(nowIso, accountId).run();
      } else if (status === 'canceled' || status === 'incomplete_expired') {
        await env.DB.prepare("UPDATE entitlements SET status = 'inactive', updated_at = ? WHERE account_id = ?")
          .bind(nowIso, accountId).run();
      } else {
        continue;
      }
      report.subscriptions++;
    }
  } catch (e) {
    report.failed.push({ stage: 'subscriptions', reason: String((e && e.message) || e) });
  }

  return report;
}

/**
 * POST /api/stripe/webhook — verifica firma HMAC, dedupe su `stripe_events`, aggiorna entitlements/wallet.
 * Fail-closed: firma errata o secret assente -> 400/501 senza alcuna scrittura su D1.
 */
export async function handleStripeWebhook(request, env, { nowMs = Date.now() } = {}) {
  const secret = String(env.STRIPE_WEBHOOK_SECRET || '').trim();
  if (!secret) {
    return { ok: false, status: 501, code: 'webhook_not_configured', reason: 'STRIPE_WEBHOOK_SECRET assente' };
  }
  if (!env.DB) {
    return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  }

  const rawBody = await request.text();
  const sigHeader = request.headers.get('stripe-signature') || '';
  const valid = await verifyStripeSignature(rawBody, sigHeader, secret, Math.floor(nowMs / 1000));
  if (!valid) {
    return { ok: false, status: 400, code: 'invalid_signature', reason: 'firma webhook Stripe non valida' };
  }

  let event = null;
  try {
    event = JSON.parse(rawBody);
  } catch {
    return { ok: false, status: 400, code: 'invalid_json', reason: 'payload webhook non JSON' };
  }

  const eventId = String(event && event.id || '').trim();
  const eventType = String(event && event.type || '').trim();
  if (!eventId || !eventType) {
    return { ok: false, status: 400, code: 'invalid_event', reason: 'event.id o event.type assenti' };
  }

  // Idempotenza: se event.id e' gia' in stripe_events, nessuna seconda scrittura.
  const seen = await env.DB.prepare('SELECT id FROM stripe_events WHERE id = ?').bind(eventId).first();
  if (seen) {
    return { ok: true, status: 200, body: { ok: true, duplicate: true, eventId } };
  }

  const nowIso = new Date(nowMs).toISOString();
  await env.DB.prepare(
    'INSERT INTO stripe_events (id, type, received_at) VALUES (?, ?, ?)',
  ).bind(eventId, eventType, nowIso).run();

  const obj = (event.data && event.data.object) || {};
  const meta = obj.metadata || {};
  const accountId = String(obj.client_reference_id || meta.account_id || '').trim();

  if (eventType === 'checkout.session.completed' && accountId) {
    const claim = await claimSessionFulfillment(env, String(obj.id || eventId), { nowMs });
    if (claim.claimed) {
      await fulfillCheckoutSession(env, obj, { eventId: claim.key, nowMs });
      await env.DB.prepare('UPDATE stripe_events SET processed_at = ? WHERE id = ?')
        .bind(nowIso, claim.key).run();
    }
  } else if (eventType === 'invoice.paid') {
    const grossCents = Number(obj.amount_paid ?? obj.amount_due ?? 0);
    const currency = String(obj.currency || 'eur').toLowerCase();
    const subMeta = (obj.subscription_details && obj.subscription_details.metadata) || meta;
    const invAccountId = String(accountId || subMeta.account_id || '').trim();
    if (invAccountId && grossCents > 0) {
      await recordReferralCommissionForPayment(env, {
        inviteeAccountId: invAccountId,
        stripeEventId: eventId,
        grossCents,
        currency,
        nowMs,
      }).catch(() => {});
    }
  } else if (eventType === 'invoice.payment_failed') {
    const subId = String(obj.subscription || '').trim();
    const custId = String(obj.customer || '').trim();
    if (accountId) {
      await env.DB.prepare(
        "UPDATE entitlements SET status = 'past_due', updated_at = ? WHERE account_id = ?",
      ).bind(nowIso, accountId).run();
    } else if (subId) {
      await env.DB.prepare(
        "UPDATE entitlements SET status = 'past_due', updated_at = ? WHERE stripe_subscription_id = ?",
      ).bind(nowIso, subId).run();
    } else if (custId) {
      await env.DB.prepare(
        "UPDATE entitlements SET status = 'past_due', updated_at = ? WHERE stripe_customer_id = ?",
      ).bind(nowIso, custId).run();
    }
  }

  await env.DB.prepare('UPDATE stripe_events SET processed_at = ? WHERE id = ?').bind(nowIso, eventId).run();
  return { ok: true, status: 200, body: { ok: true, duplicate: false, eventId, type: eventType } };
}
