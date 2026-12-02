// MAPPA DELLA PRIVACY DELLE EMAIL (regola 48: l'UNICO punto che cambia).
//
// REGOLA UTENTE (2026-11-10): nelle VISTE ADMIN l'email e' completa di default (niente maschera):
// la dashboard la usa solo l'admin. La maschera resta disponibile come OPZIONE (`maskEmails: true`).
//
// CONFINE DI SICUREZZA (invariato, fail-closed):
//   - l'email completa puo' stare solo su una superficie AUTENTICATA (pannello locale in loopback,
//     pagina dietro Cloudflare Access);
//   - lo SNAPSHOT pubblicato su KV resta PSEUDONIMO/MASCHERATO: e' un payload separato dalla pagina
//     e il presidio email del publisher (`genoma-publish-snapshot/engine.cjs`) e' l'ultimo gate.
//     La vista locale svela l'email perche' ha accesso diretto al DB; la pagina pubblica no.
//   - una superficie NON dichiarata come autenticata ricade su `masked` (mai un default permissivo).
//
// Se un giorno si vorra' l'email completa anche su pages.dev, si dichiara qui la superficie e si
// adegua il presidio dello snapshot: NON si allenta il default.

export const EMAIL_POLICY = {
  schema: 1,
  // Nome dell'opzione che riporta alla maschera (default: false = email completa nelle viste admin).
  maskOption: 'maskEmails',
  defaultMode: 'full',
  // Superfici dichiarate. `authenticated: false` -> sempre mascherate (fail-closed).
  surfaces: {
    'admin-local': { authenticated: true, transport: 'loopback', note: 'pannello 8810 su 127.0.0.1' },
    'pages-access': { authenticated: true, transport: 'cloudflare-access', note: 'genoma-dashboard.pages.dev dietro Access' },
    public: { authenticated: false, transport: 'internet', note: 'qualsiasi lettore non autenticato' },
  },
  // Superficie usata dallo SNAPSHOT pubblicato: resta mascherata per scelta (vedi commento sopra).
  snapshotSurface: 'public',
  // Etichette della colonna: la pagina dichiara cosa sta mostrando (mai un'ambiguita').
  labels: { full: 'Email', masked: 'Email (mascherata)' },
};

export function isEmail(value) {
  return /[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/.test(String(value == null ? '' : value));
}

// Decisione DICHIARATA: `maskEmails: true` vince sempre; una superficie non autenticata maschera
// sempre; una superficie autenticata mostra l'email completa.
export function emailMode({ surface = 'admin-local', maskEmails = null } = {}) {
  if (maskEmails === true) return { mode: 'masked', maskEmails: true, reason: 'opzione ' + EMAIL_POLICY.maskOption };
  const s = EMAIL_POLICY.surfaces[surface] || EMAIL_POLICY.surfaces.public;
  if (!s.authenticated) return { mode: 'masked', maskEmails: true, reason: 'superficie non autenticata: ' + surface };
  return { mode: 'full', maskEmails: false, reason: 'vista admin autenticata: ' + surface };
}

export function emailLabel(mode) {
  return mode === 'masked' ? EMAIL_POLICY.labels.masked : EMAIL_POLICY.labels.full;
}
