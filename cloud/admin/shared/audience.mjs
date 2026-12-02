// MAPPA + MOTORE del PUBBLICO della dashboard (regola 48): chi guarda e cosa puo' vedere.
//
// Perche' esiste (2026-11-13, R-561): la dashboard va aperta a un collaudatore esterno non-admin
// (ruolo `viewer`). Senza questo filtro il non-admin vedrebbe la lista utenti con piani e ricavi di
// altre persone (regola 94) e gli stack trace di produzione (regola 130.2): entrambi VIETATI fuori
// dall'admin. Il filtro sta qui, SERVER-SIDE, perche' nascondere in UI non e' una difesa.
//
// La firma del JWT la valida Cloudflare Access al bordo: qui si legge solo il claim `email`.
// Fail-closed: senza identita' riconosciuta si e' `viewer` (il ruolo piu' ristretto), mai `admin`.

export const ROLES = Object.freeze(['admin', 'viewer']);

export const AUDIENCE = Object.freeze({
  // Intestazioni che Access aggiunge alla richiesta autenticata.
  HEADERS: Object.freeze({
    jwt: 'cf-access-jwt-assertion',
    email: 'cf-access-authenticated-user-email',
  }),
  // Elenchi dichiarati dall'ambiente (mai PII nel codice, regola 97).
  ENV: Object.freeze({ admin: 'GENOMA_ADMIN_EMAILS', viewer: 'GENOMA_VIEWER_EMAILS' }),

  // Cosa il viewer NON riceve (sezioni intere).
  VIEWER_HIDDEN_SECTIONS: Object.freeze([
    'users',        // lista utenti: piani, premium, ricavi di altre persone
    'stripe',       // ricavi e pagamenti
    'paywall',      // conversioni e muro
    'credits',      // saldi dei clienti
    'portfolio',    // ricavi per prodotto
    'cam',          // schermate delle sessioni dei canali
    'gateHub',      // blocchi operativi dei connettori + cam
    'connectors',   // credenziali/stato dei canali
  ]),

  // Campi rimossi in profondita' (qualunque livello) per il viewer.
  VIEWER_STRIPPED_FIELDS: Object.freeze([
    'stack', 'diagnostics', 'breadcrumbs', 'exception',
    'revenue', 'revenueEur', 'revenueKnown', 'revenueReason', 'priceEur', 'mrr', 'arr',
    'email', 'contacts', 'contact', 'nominative',
  ]),

  // Campi di primo livello rimossi per il viewer.
  VIEWER_STRIPPED_TOP: Object.freeze(['cam', 'gateHub', 'quickLinks']),

  // Oltre questo numero di nodi il filtro dichiara il fallimento invece di restituire mezzo payload.
  MAX_NODES: 200000,
  MAX_DEPTH: 40,
  REDACTION: '[non disponibile per il collaudatore]',
});

function normList(v) {
  return String(v == null ? '' : v)
    .split(/[,;\s]+/)
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
}

// Legge il claim `email` dal JWT senza verificarne la firma: la verifica l'ha fatta Access.
export function emailFromJwt(token) {
  const t = String(token || '').trim();
  if (!t) return null;
  const parts = t.split('.');
  if (parts.length !== 3) return null;
  try {
    const b64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const pad = b64.length % 4 === 0 ? '' : '='.repeat(4 - (b64.length % 4));
    const txt = typeof Buffer !== 'undefined'
      ? Buffer.from(b64 + pad, 'base64').toString('utf8')
      : new TextDecoder().decode(Uint8Array.from(atob(b64 + pad), (c) => c.charCodeAt(0)));
    const payload = JSON.parse(txt);
    const email = payload && (payload.email || (payload.identity_nonce ? null : null));
    return typeof email === 'string' && email.includes('@') ? email.toLowerCase() : null;
  } catch {
    return null;
  }
}

// Chi sta guardando: admin solo se dichiarato nell'ambiente, altrimenti viewer (fail-closed).
export function resolveAudience(request, env = {}) {
  const headers = (request && request.headers) || null;
  const get = (name) => {
    if (!headers) return null;
    if (typeof headers.get === 'function') return headers.get(name);
    return headers[name] || null;
  };
  const C = AUDIENCE.HEADERS;
  const email = emailFromJwt(get(C.jwt)) || (get(C.email) || '').toLowerCase() || null;
  const admins = normList(env[AUDIENCE.ENV.admin]);
  const viewers = normList(env[AUDIENCE.ENV.viewer]);
  const role = email && admins.includes(email) ? 'admin' : 'viewer';
  const declared = !email ? false : (admins.includes(email) || viewers.includes(email));
  return { role, email, declared, known: !!email };
}

function stripDeep(value, spec, state, depth = 0) {
  if (state.nodes++ > spec.MAX_NODES) throw new Error('filtro pubblico: limite nodi superato');
  if (depth > spec.MAX_DEPTH) throw new Error('filtro pubblico: profondita limite superata');
  if (value == null) return value;
  if (typeof value === 'string') return value;
  if (Array.isArray(value)) return value.map((v) => stripDeep(v, spec, state, depth + 1));
  if (typeof value !== 'object') return value;
  const out = {};
  for (const [k, v] of Object.entries(value)) {
    if (spec.VIEWER_STRIPPED_FIELDS.includes(k) || spec.VIEWER_STRIPPED_FIELDS.includes(k.toLowerCase())) {
      state.stripped += 1;
      continue;
    }
    out[k] = stripDeep(v, spec, state, depth + 1);
  }
  return out;
}

// Filtro del payload per il ruolo. PURA (nessun I/O): il chiamante la applica prima di rispondere.
export function applyAudience(snapshot, audience, spec = AUDIENCE) {
  if (!snapshot || typeof snapshot !== 'object') return snapshot;
  if (audience && audience.role === 'admin') {
    return { ...snapshot, audience: { role: 'admin', filtered: false } };
  }

  const state = { nodes: 0, stripped: 0 };
  const out = {};
  const droppedSections = [];
  for (const [k, v] of Object.entries(snapshot)) {
    if (spec.VIEWER_STRIPPED_TOP.includes(k)) continue;
    if (k === 'sections' && Array.isArray(v)) {
      const kept = [];
      for (const s of v) {
        const id = s && s.id;
        if (id && spec.VIEWER_HIDDEN_SECTIONS.includes(id)) { droppedSections.push(id); continue; }
        kept.push(stripDeep(s, spec, state));
      }
      out.sections = kept;
      continue;
    }
    out[k] = stripDeep(v, spec, state, 1);
  }
  out.audience = {
    role: 'viewer',
    filtered: true,
    droppedSections,
    strippedFields: state.stripped,
    note: 'vista collaudatore: nessun dato di altre persone, nessun ricavo, nessuno stack',
  };
  return out;
}
