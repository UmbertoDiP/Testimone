// GOVERNANCE (Portfolio Control Center): normalizza `.genome/governance.json` in un modello di VISTA.
// Perche' qui e non nel render: i numeri che la pagina mostra (5 development, 2 marketing, 4 in
// archivio) e lo stato dei 4 controlli DEVONO essere derivati dal registro con una regola scritta e
// verificabile con un test. Il registro resta l'unica fonte: nessun valore e' scritto a mano.
//
// Il modulo NON emette il proprietario ne' note libere del registro: quello che esce di qui puo'
// viaggiare nello snapshot pubblicato (regole 36/39/97). Solo prodotti, conteggi, stato policy e log.

const str = (v) => (v == null ? '' : String(v));
const norm = (v) => str(v).toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^a-z0-9]/g, '');
const numOrNull = (v) => (v == null || v === '' || !Number.isFinite(Number(v)) ? null : Number(v));

export const AREA_ORDER = ['development', 'frozen'];
const PRIORITY_RANK = { high: 0, medium: 1, low: 2 };

function areaOf(product) {
  const p = product && typeof product === 'object' ? product : {};
  if (p.area === 'development') return 'development';
  if (p.area === 'frozen') return 'frozen';
  // `frozen: true` senza `area` e' comunque un progetto congelato: la regola non lo lascia "attivo".
  if (p.frozen === true) return 'frozen';
  if (p.frozen === false) return 'development';
  return 'unknown';
}

function lastChangeFor(row, log) {
  const idn = norm(row.id);
  const nameN = norm(row.name);
  let best = null;
  for (const entry of log) {
    const at = str(entry.at);
    const t = Date.parse(at);
    if (!Number.isFinite(t)) continue;
    const hay = norm(entry.what);
    if (!hay) continue;
    if (!(idn && hay.includes(idn)) && !(nameN && hay.includes(nameN))) continue;
    if (!best || t > best.t) best = { t, at, what: str(entry.what) };
  }
  return best ? { at: best.at, what: best.what } : null;
}

// Controlli mostrati come STATO (mai bottoni): i valori si derivano dal registro.
// `basis` e' la frase che dice su cosa si basa il verdetto (cosi' non sembra una costante scritta a mano).
function controlsFor({ development, marketing, frozen, policy }) {
  const frozenActivities = Array.isArray(policy.frozenAllowedActivities)
    ? policy.frozenAllowedActivities.map((a) => str(a).toLowerCase()).filter(Boolean) : [];
  const frozenOnlyRead = frozenActivities.length > 0 && frozenActivities.every((a) => a === 'read');
  const autoActivation = policy.autoActivation === true;

  const devValue = development.length > 0 ? 'enabled' : 'disabled';
  const marketingValue = marketing.length === 0
    ? 'disabled'
    : (marketing.length >= development.length ? 'enabled' : 'restricted');
  return [
    {
      id: 'development-authorization', value: devValue,
      basis: development.length + ' prodotti in sviluppo, ' + frozen.length + ' in archivio',
    },
    {
      id: 'marketing-authorization', value: marketingValue,
      basis: marketing.length + ' prodotti pubblicizzabili su ' + development.length + ' in sviluppo',
    },
    {
      id: 'frozen-protection', value: frozenOnlyRead ? 'enabled' : 'disabled',
      basis: frozenActivities.length
        ? 'attivita ammesse sui congelati: ' + frozenActivities.join(', ')
        : 'nessuna attivita dichiarata sui congelati',
    },
    {
      id: 'auto-activation', value: autoActivation ? 'enabled' : 'disabled',
      basis: 'policy.autoActivation = ' + (autoActivation ? 'true' : 'false'),
    },
  ];
}

// `raw` = contenuto di `.genome/governance.json`. Ritorna `{ ok:false, reason }` se il registro non
// ha la forma minima: il chiamante DICHIARA "registro non leggibile", non mostra numeri finti.
export function normalizeGovernance(raw, opts = {}) {
  const reg = raw && typeof raw === 'object' ? raw : null;
  if (!reg) return { ok: false, reason: 'registro assente' };
  const productsObj = reg.products && typeof reg.products === 'object' ? reg.products : null;
  if (!productsObj || Array.isArray(productsObj)) return { ok: false, reason: 'campo products assente o non valido' };
  const policy = reg.policy && typeof reg.policy === 'object' ? reg.policy : {};
  const maxLog = Number.isFinite(Number(opts.maxLog)) ? Number(opts.maxLog) : 10;

  const log = (Array.isArray(reg.changeLog) ? reg.changeLog : [])
    .filter((e) => e && typeof e === 'object' && Date.parse(str(e.at)) >= 0)
    .map((e) => ({ at: str(e.at), what: str(e.what) }))
    .sort((a, b) => Date.parse(b.at) - Date.parse(a.at));

  const rows = Object.entries(productsObj).map(([id, p]) => {
    const x = p && typeof p === 'object' ? p : {};
    const area = areaOf(x);
    const row = {
      id: str(id),
      name: str(x.name || id),
      area,
      marketing: x.marketing === true,
      priority: x.priority == null ? null : str(x.priority),
      progress: numOrNull(x.progress),
      budgetUSDMonth: numOrNull(x.budgetUSDMonth),
      frozen: area === 'frozen',
      lastChange: null,
    };
    row.lastChange = lastChangeFor(row, log);
    return row;
  }).sort((a, b) => {
    const aIdx = AREA_ORDER.indexOf(a.area);
    const bIdx = AREA_ORDER.indexOf(b.area);
    if (aIdx !== bIdx) return (aIdx < 0 ? 99 : aIdx) - (bIdx < 0 ? 99 : bIdx);
    const ap = PRIORITY_RANK[str(a.priority)] ?? 9;
    const bp = PRIORITY_RANK[str(b.priority)] ?? 9;
    if (ap !== bp) return ap - bp;
    return a.name.localeCompare(b.name);
  });

  const development = rows.filter((r) => r.area === 'development');
  const frozen = rows.filter((r) => r.area === 'frozen');
  const marketing = rows.filter((r) => r.marketing);
  const controls = controlsFor({ development, marketing, frozen, policy });
  // Un controllo FUORI dalla policy dichiarata e' un allarme (la salute della sezione lo legge).
  const desired = {
    'development-authorization': ['enabled'],
    'marketing-authorization': ['enabled', 'restricted'],
    'frozen-protection': ['enabled'],
    'auto-activation': ['disabled'],
  };
  const alerts = controls.filter((c) => !(desired[c.id] || []).includes(c.value)).map((c) => c.id);

  return {
    ok: true,
    reason: null,
    schema: numOrNull(reg.schema),
    updatedAt: str(reg.updatedAt) || null,
    rows,
    kpis: { development: development.length, marketing: marketing.length, frozen: frozen.length, total: rows.length },
    controls,
    alerts,
    // Solo le ultime voci: il registro cresce e la pagina non deve diventare un archivio.
    changeLog: log.slice(0, maxLog),
    changeLogTotal: log.length,
    policyPrinciple: str(policy.principle) || null,
  };
}
