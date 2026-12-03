// Vendorato da genoma-packages/packages/js/purchase/src/engine.js.
// Invarianti:
// 1. Login Google obbligatorio prima del checkout; intento one-shot TTL 30 min.
// 2. Il saldo monete (`credits`) e' IGNORATO: non blocca mai l'acquisto.
// 3. `next` solo path interno (nessun open redirect).

import { DEFAULT, productFor } from './spec.js';

export const STEP = Object.freeze({ LOGIN: 'login', CHECKOUT: 'checkout' });
export const ACTION = Object.freeze({
  LOGIN: 'login',
  REDIRECT: 'redirect',
  RESUMED: 'resumed',
  ERROR: 'error',
  NONE: 'none',
});

export function resolveStep(ctx) {
  const isAuthenticated = Boolean(ctx && ctx.isAuthenticated);
  return isAuthenticated ? STEP.CHECKOUT : STEP.LOGIN;
}

export function safeNextPath(value, fallback) {
  const base = fallback || '/';
  if (!value || typeof value !== 'string') return base;
  if (!value.startsWith('/')) return base;
  if (value.startsWith('//')) return base;
  return value;
}

export function buildLoginUrl(opts) {
  const o = opts || {};
  const loginPath = o.loginPath || DEFAULT.LOGIN_PATH;
  const param = o.param || DEFAULT.RETURN_PARAM;
  const next = safeNextPath(o.returnTo, '/');
  const sep = loginPath.includes('?') ? '&' : '?';
  return loginPath + sep + param + '=' + encodeURIComponent(next);
}

export function createIntent(input, now) {
  const i = input || {};
  return {
    product: String(i.product || ''),
    planId: String(i.planId || ''),
    packageId: i.packageId ? String(i.packageId) : undefined,
    returnTo: safeNextPath(i.returnTo, '/'),
    createdAt: typeof now === 'number' ? now : Date.now(),
  };
}

export function saveIntent(store, intent) {
  if (!store || typeof store.setItem !== 'function') return false;
  try {
    store.setItem(DEFAULT.INTENT_KEY, JSON.stringify(intent));
    return true;
  } catch {
    return false;
  }
}

export function takeIntent(store, now, ttlMs) {
  if (!store || typeof store.getItem !== 'function') return null;
  let raw = null;
  try { raw = store.getItem(DEFAULT.INTENT_KEY); } catch { return null; }
  if (!raw) return null;
  if (typeof store.removeItem === 'function') {
    try { store.removeItem(DEFAULT.INTENT_KEY); } catch { /* ignore */ }
  }
  let parsed;
  try { parsed = JSON.parse(raw); } catch { return null; }
  if (!parsed || !parsed.product || !parsed.createdAt) return null;
  const ttl = typeof ttlMs === 'number' ? ttlMs : DEFAULT.INTENT_TTL_MS;
  const at = typeof now === 'number' ? now : Date.now();
  if (at - Number(parsed.createdAt) > ttl) return null;
  return parsed;
}

export function peekIntent(store) {
  if (!store || typeof store.getItem !== 'function') return null;
  try {
    const raw = store.getItem(DEFAULT.INTENT_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export async function startCheckout(opts) {
  const o = opts || {};
  if (typeof o.fetchImpl !== 'function') return { ok: false, status: 0, code: 'no_fetch' };
  if (!o.endpoint) return { ok: false, status: 0, code: 'no_endpoint' };
  const headers = Object.assign({ 'Content-Type': 'application/json' }, o.headers || {});
  let res;
  try {
    res = await o.fetchImpl(o.endpoint, {
      method: 'POST',
      headers,
      credentials: o.credentials || 'same-origin',
      body: JSON.stringify(o.body || {}),
    });
  } catch (e) {
    return { ok: false, status: 0, code: 'network', detail: String((e && e.message) || e) };
  }
  if (!res || !res.ok) {
    let code = 'http_' + (res ? res.status : 0);
    let detail = '';
    try {
      const payload = await res.json();
      code = (payload && (payload.error || payload.code)) || code;
      detail = payload && (payload.reason || payload.message) ? String(payload.reason || payload.message) : '';
    } catch { /* non-json */ }
    return { ok: false, status: res ? res.status : 0, code: String(code), detail };
  }
  let payload = null;
  try { payload = await res.json(); } catch { return { ok: false, status: res.status, code: 'bad_json' }; }
  const url = payload && (payload.url || payload.checkoutUrl);
  if (!url) return { ok: false, status: res.status, code: 'no_url' };
  return { ok: true, status: res.status, url: String(url), id: payload.id || null };
}

export async function purchase(opts) {
  const o = opts || {};
  const spec = o.product ? productFor(o.product) : null;
  if (!spec) return { action: ACTION.ERROR, code: 'unknown_product' };

  const endpoint = o.endpoint || spec.endpoint;
  const loginPath = o.loginPath || spec.loginPath || DEFAULT.LOGIN_PATH;
  const step = resolveStep({ isAuthenticated: o.isAuthenticated, credits: o.credits });

  if (step === STEP.LOGIN) {
    const intent = createIntent({
      product: spec.id,
      planId: o.planId,
      packageId: o.packageId,
      returnTo: o.returnTo,
    }, o.now);
    saveIntent(o.storage, intent);
    return {
      action: ACTION.LOGIN,
      loginUrl: buildLoginUrl({ loginPath, returnTo: intent.returnTo, param: o.returnParam }),
      intent,
    };
  }

  const body = o.body || {
    planId: o.planId,
    packageId: o.packageId,
    returnOrigin: o.returnOrigin,
  };
  const res = await startCheckout({ fetchImpl: o.fetchImpl, endpoint, body, headers: o.headers, credentials: o.credentials });
  if (!res.ok) return { action: ACTION.ERROR, code: res.code, status: res.status, detail: res.detail };
  return { action: ACTION.REDIRECT, url: res.url, id: res.id, status: res.status };
}

export async function resumePurchase(opts) {
  const o = opts || {};
  const intent = takeIntent(o.storage, o.now, o.ttlMs);
  if (!intent) return { action: ACTION.NONE };
  if (!o.isAuthenticated) return { action: ACTION.NONE, code: 'not_authenticated' };
  const spec = productFor(intent.product);
  if (!spec) return { action: ACTION.ERROR, code: 'unknown_product' };

  const res = await startCheckout({
    fetchImpl: o.fetchImpl,
    endpoint: o.endpoint || spec.endpoint,
    body: {
      planId: intent.planId || undefined,
      packageId: intent.packageId || undefined,
      returnOrigin: o.returnOrigin,
    },
    headers: o.headers,
    credentials: o.credentials,
  });
  if (!res.ok) return { action: ACTION.ERROR, code: res.code, status: res.status, detail: res.detail, intent };
  return { action: ACTION.RESUMED, url: res.url, id: res.id, status: res.status, intent };
}

export { DEFAULT };

