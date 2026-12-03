// Vendorato da genoma-packages/packages/js/purchase/src/spec.js con voce prodotto `testimone`.
export const DEFAULT = Object.freeze({
  LOGIN_PATH: '/?login=1',
  INTENT_KEY: 'genoma.purchase.intent',
  INTENT_TTL_MS: 30 * 60 * 1000,
  RETURN_PARAM: 'next',
});

export const PRODUCTS = Object.freeze({
  testimone: {
    id: 'testimone',
    name: 'Testimone',
    endpoint: '/api/coins/checkout',
    loginPath: '/?login=1',
    plans: ['premium_monthly', 'premium_yearly', 'coins_100', 'coins_500', 'coins_1500'],
    creditsEndpoint: '/api/coins/checkout',
  },
});

export function productFor(id) {
  if (!id) return null;
  return PRODUCTS[id] || null;
}

export function hasPayments(id) {
  return Boolean(PRODUCTS[id]);
}

