// MOTORE della tab Mercati (regole 134/183): normalizza la mappa dei mercati dei contenuti digitali
// (`.genome/markets/digital-markets.json`) e i ricavi importati. PURA: nessun DOM, nessuna rete,
// nessun I/O. Le parole dell'interfaccia vivono nella mappa (`sections.mjs` -> `marketsView`), qui
// vive solo la LOGICA: ordinamento per priorita', classe della policy AI, aggregazione dei ricavi.
//
// Onesta' (regola 80.4): un file assente o invalido produce `ok:false` con il motivo, MAI una tabella
// vuota spacciata per "nessun mercato"; i ricavi senza report importato dicono "nessun report", mai 0.

export const MARKETS_SCHEMA = 'genoma.digital-markets/1';
export const REVENUE_SCHEMA = 'genoma.markets-revenue/1';

// Priorita' dichiarata dall'owner (P0 = si fa adesso). Una priorita' ignota va in fondo: non si
// promuove un mercato perche' il campo manca.
export const PRIORITY_ORDER = ['P0', 'P1', 'P2', 'P3', 'P4', 'P5'];

// Classi della policy AI. L'ordine e' il contratto: la PRIMA regola che matcha vince.
// Le liste esplicite del file (`ai_blockers`) hanno la precedenza sull'euristica testuale: il testo
// delle note e' prosa, la lista e' un dato.
export const AI_CLASSES = ['banned', 'filtered', 'tightened', 'allowed', 'undeclared'];
export const AI_TEXT_RULES = [
  { id: 'banned', pattern: /vietat|rifiut|non accetta|ban\b|esclus/i },
  { id: 'filtered', pattern: /editing umano|editing esteso|editing umano significativo|richiede editing/i },
  { id: 'tightened', pattern: /irrigidit|vieta pattern|stretta/i },
  { id: 'allowed', pattern: /consentit|ammess|consentita con dichiarazione/i },
];

// Stato del canale: dal testo libero del file a una classe stabile (il renderer non legge la prosa).
export const STATE_RULES = [
  { id: 'attivo', pattern: /^attivo/i },
  { id: 'da_attivare', pattern: /^da[ _]?attivare/i },
  { id: 'evitare', pattern: /^evitare/i },
  { id: 'rimandare', pattern: /^rimand/i },
  { id: 'secondario', pattern: /^secondario/i },
  { id: 'chiuso', pattern: /^chiuso/i },
  { id: 'non_attivabile', pattern: /^non[ _]attivabile/i },
];

export function priorityRank(priority) {
  const i = PRIORITY_ORDER.indexOf(String(priority || '').toUpperCase());
  return i === -1 ? PRIORITY_ORDER.length + 1 : i;
}

export function stateClassOf(status) {
  const s = String(status == null ? '' : status).trim();
  if (!s) return 'sconosciuto';
  const rule = STATE_RULES.find((r) => r.pattern.test(s));
  return rule ? rule.id : 'altro';
}

// Classe della policy AI di un mercato: prima le liste esplicite, poi il testo.
export function aiClassOf(id, aiPolicy, blockers) {
  const b = blockers && typeof blockers === 'object' ? blockers : {};
  const lists = [
    ['banned', b.banned],
    ['filtered', b.filtered_human_editing || b.filtered],
    ['tightened', b.tightened_2026 || b.tightened],
    ['allowed', b.allowed_with_disclosure || b.allowed],
  ];
  for (const [cls, list] of lists) {
    if (Array.isArray(list) && list.map(String).includes(String(id))) return cls;
  }
  const text = String(aiPolicy || '');
  const rule = AI_TEXT_RULES.find((r) => r.pattern.test(text));
  return rule ? rule.id : 'undeclared';
}

function text(v) {
  return v == null ? null : String(v);
}

function list(v) {
  return Array.isArray(v) ? v.map(String) : [];
}

// `raw` = contenuto di `.genome/markets/digital-markets.json` (gia' parsato) oppure null.
export function normalizeMarkets(raw) {
  if (raw == null || typeof raw !== 'object' || Array.isArray(raw)) {
    return { ok: false, reason: 'mappa dei mercati assente o non e un oggetto JSON' };
  }
  if (!Array.isArray(raw.markets)) {
    return { ok: false, reason: 'mappa dei mercati senza elenco `markets`' };
  }
  const blockers = raw.ai_blockers && typeof raw.ai_blockers === 'object' ? raw.ai_blockers : {};
  const activation = new Map();
  for (const a of Array.isArray(raw.activation_order) ? raw.activation_order : []) {
    if (!a || !a.market) continue;
    activation.set(String(a.market), Number(a.step) || activation.size + 1);
  }

  const rows = raw.markets
    .filter((m) => m && typeof m === 'object' && m.id)
    .map((m) => {
      const id = String(m.id);
      const aiClass = aiClassOf(id, m.ai_policy, blockers);
      return {
        id,
        name: text(m.name) || id,
        url: text(m.url),
        type: text(m.type),
        accepts: list(m.accepts),
        royalty: text(m.royalty),
        fees: text(m.fees),
        payout: text(m.payout),
        limits: text(m.limits),
        status: text(m.status),
        stateClass: stateClassOf(m.status),
        priority: text(m.priority) ? String(m.priority).toUpperCase() : null,
        verifiedAt: text(m.verified_at || m.verified),
        aiPolicy: text(m.ai_policy),
        aiClass,
        activationStep: activation.has(id) ? activation.get(id) : null,
        source: text(m.source),
      };
    })
    .sort((a, b) => {
      const d = priorityRank(a.priority) - priorityRank(b.priority);
      return d !== 0 ? d : 0; // Array.prototype.sort e' stabile: a pari priorita' si tiene l'ordine del file
    });

  const counts = {
    total: rows.length,
    active: rows.filter((r) => r.stateClass === 'attivo').length,
    toActivate: rows.filter((r) => r.stateClass === 'da_attivare').length,
    avoid: rows.filter((r) => r.stateClass === 'evitare').length,
    postponed: rows.filter((r) => r.stateClass === 'rimandare').length,
    secondary: rows.filter((r) => r.stateClass === 'secondario').length,
    closed: rows.filter((r) => r.stateClass === 'chiuso' || r.stateClass === 'non_attivabile').length,
    banned: rows.filter((r) => r.aiClass === 'banned').length,
    filtered: rows.filter((r) => r.aiClass === 'filtered').length,
    tightened: rows.filter((r) => r.aiClass === 'tightened').length,
    allowed: rows.filter((r) => r.aiClass === 'allowed').length,
    undeclared: rows.filter((r) => r.aiClass === 'undeclared').length,
  };

  const byId = new Map(rows.map((r) => [r.id, r]));
  const steps = (Array.isArray(raw.activation_order) ? raw.activation_order : [])
    .filter((a) => a && a.market)
    .map((a) => ({
      step: Number(a.step) || null,
      marketId: String(a.market),
      marketName: (byId.get(String(a.market)) || {}).name || String(a.market),
      product: text(a.product),
      why: text(a.why),
    }))
    .sort((a, b) => (a.step || 99) - (b.step || 99));

  const research = raw.research && typeof raw.research === 'object'
    ? { report: text(raw.research.report), note: text(raw.research.note) } : null;

  return {
    ok: true,
    schema: text(raw.schema),
    updated: text(raw.updated),
    products: list(raw.products),
    rows,
    counts,
    activation: steps,
    aiBlockers: {
      banned: list(blockers.banned),
      filtered: list(blockers.filtered_human_editing || blockers.filtered),
      tightened: list(blockers.tightened_2026 || blockers.tightened),
      allowed: list(blockers.allowed_with_disclosure || blockers.allowed),
    },
    research,
  };
}

// Ricavi: `raw` = contenuto di `.genome/markets/revenue.json` (opzionale, oggi non esiste).
// Senza report la risposta e' `imported:false` col MOTIVO: la pagina non disegna zeri finti.
export function normalizeRevenue(raw, opts = {}) {
  const fallbackCurrency = String(opts.currency || 'EUR');
  if (raw == null) {
    return { imported: false, reason: opts.reason || 'nessun report ricavi importato', rows: [], byProduct: [], totals: null };
  }
  if (typeof raw !== 'object' || Array.isArray(raw)) {
    return { imported: false, reason: 'report ricavi illeggibile: non e un oggetto JSON', rows: [], byProduct: [], totals: null };
  }
  const list0 = Array.isArray(raw.rows) ? raw.rows : (Array.isArray(raw.sources) ? raw.sources : null);
  if (!list0) {
    return { imported: false, reason: 'report ricavi senza elenco `rows`', rows: [], byProduct: [], totals: null };
  }
  const rows = list0
    .filter((r) => r && typeof r === 'object')
    .map((r) => ({
      product: text(r.product) || 'n/d',
      market: text(r.market || r.market_id) || 'n/d',
      amount: Number.isFinite(Number(r.amount)) ? Number(r.amount) : null,
      currency: text(r.currency) || text(raw.currency) || fallbackCurrency,
      period: text(r.period),
      source: text(r.source),
    }))
    .filter((r) => r.amount != null);

  const by = new Map();
  for (const r of rows) {
    const key = r.product;
    if (!by.has(key)) by.set(key, { product: key, total: 0, markets: [] });
    const g = by.get(key);
    const cur = g.markets.find((m) => m.market === r.market && m.currency === r.currency);
    if (cur) cur.amount += r.amount;
    else g.markets.push({ market: r.market, amount: r.amount, currency: r.currency });
    g.total += r.amount;
  }
  const byProduct = [...by.values()].sort((a, b) => a.product.localeCompare(b.product));
  const totalsByCurrency = {};
  for (const r of rows) totalsByCurrency[r.currency] = (totalsByCurrency[r.currency] || 0) + r.amount;
  const currencies = Object.keys(totalsByCurrency);
  const totals = currencies.length === 1
    ? { amount: totalsByCurrency[currencies[0]], currency: currencies[0] }
    : { amount: null, currency: null, byCurrency: totalsByCurrency };
  return {
    imported: rows.length > 0,
    reason: rows.length ? null : 'report presente ma senza importi validi',
    updated: text(raw.updated || raw.generated_at),
    rows,
    byProduct,
    totals,
    currencies,
    mixed: currencies.length > 1,
  };
}
