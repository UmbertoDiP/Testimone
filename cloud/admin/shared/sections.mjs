// MAPPA del pannello Testimone (regola 48: l'UNICO punto che cambia da caso a caso).
// Niente logica qui: solo tab, KPI, sezioni, icone (lucide) e REGOLE DI SALUTE dichiarative.
// Il motore (`shared/health.mjs` + `shared/render.mjs`) legge questa mappa e non conosce le fonti.
//
// PROVENIENZA: struttura copiata da `RMY_GENOME/dashboard-web/shared/sections.mjs` (dashboard admin
// del Genoma) e ridotta ai cinque assi del prodotto: Panoramica, Account, Backup, Versioni, Incidenti.
// Aggiungere una sezione o un KPI = una voce qui, ZERO modifiche al renderer.
//
// Salute ONESTA (regola 80.4): una fonte assente NON e' mai verde -> `unknown` col motivo; una card
// con dati di esempio (fixture) viene forzata a `unknown` dal renderer.
//   Regola dichiarativa: { path, op, value | valuePath, agg, optional }
//   op: '>=' | '>' | '<=' | '<' | '==' | '!='
//   path: dot-path dentro section.data; `righe[].campo` aggrega su array (default agg:'max')
//   agg: 'max' | 'min' | 'sum' | 'any' | 'count'
//   optional: se il campo manca la regola si salta invece di rendere la sezione `unknown`

export const SECTIONS_MAP = {
  schema: 1,
  // Lo snapshot del pannello si aggiorna a ogni richiesta (Worker) o a ogni refresh del client.
  // 10 min = avviso, 30 = stantio: un pannello di controllo che mostra numeri vecchi senza dirlo mente.
  thresholds: { warnMs: 10 * 60 * 1000, staleMs: 30 * 60 * 1000 },
  // Una sezione presente nel payload ma non dichiarata qui compare lo stesso (mai invisibile).
  fallback: { icon: 'activity', renderer: 'generic', order: 1000, title: null, tab: 'panoramica' },

  // ---------------------------------------------------------------------------------------------
  // TAB (5). UNA tab per volta; deep-link `?tab=<id>`; tastiera con le frecce.
  // `count` = chiave numerica in `snapshot.summary` (se manca, nessun numerino: mai uno 0 inventato).
  // ---------------------------------------------------------------------------------------------
  defaultTab: 'panoramica',
  tabs: [
    { id: 'panoramica', title: 'Panoramica', icon: 'layout-dashboard', order: 10,
      hint: 'stato del servizio, spazio usato, attivita' },
    { id: 'account', title: 'Account', icon: 'users', order: 20, count: 'accountsTotal',
      hint: 'account Google collegati al backup (solo admin)' },
    { id: 'backup', title: 'Backup', icon: 'lock', order: 30, count: 'backupsTotal',
      hint: 'backup cifrati: dimensione, data, integrita' },
    { id: 'versioni', title: 'Versioni', icon: 'boxes', order: 40, count: 'versionsTotal',
      hint: 'versioni dell app per canale e minima supportata' },
    { id: 'incidenti', title: 'Incidenti', icon: 'siren', order: 50, count: 'incidentsOpen',
      hint: 'errori registrati dalle fonti macchina, con stato' },
  ],

  // Stato -> icona della pill (mai solo colore: icona + parola). Nomi lucide, presenti in icons.mjs.
  badgeIcons: { ok: 'circle-check', warn: 'triangle-alert', critical: 'circle-x', unknown: 'circle-help' },

  // ---------------------------------------------------------------------------------------------
  // KPI (dalla sintesi `snapshot.summary`). Valore assente -> `n/d` (mai uno 0 finto).
  // ---------------------------------------------------------------------------------------------
  kpis: [
    { label: 'Account', path: 'accountsTotal', digits: 0 },
    { label: 'Backup', path: 'backupsTotal', digits: 0 },
    { label: 'Spazio usato', path: 'storageMb', digits: 1, unit: ' MB' },
    { label: 'Versioni', path: 'versionsTotal', digits: 0 },
    { label: 'Incidenti aperti', path: 'incidentsOpen', digits: 0,
      level: { critical: [{ op: '>=', value: 1 }] } },
    { label: 'Verifica login', path: 'authConfigured', format: 'bool', trueLabel: 'cablata', falseLabel: 'mancante',
      level: { warn: [{ op: '==', value: false }] } },
  ],

  // ---------------------------------------------------------------------------------------------
  // SEZIONI. `source` e' la fonte DICHIARATA (endpoint/tabella): la card la stampa, cosi' nessuno
  // deve indovinare da dove arriva un numero.
  // ---------------------------------------------------------------------------------------------
  sections: [
    {
      id: 'service',
      title: 'Servizio',
      icon: 'activity',
      tab: 'panoramica',
      order: 10,
      renderer: 'generic',
      source: 'worker:/api/health',
      reasonPath: 'reason',
      labels: {
        state: 'stato', worker: 'servizio', versione: 'versione', d1: 'D1', r2: 'R2',
        authState: 'verifica login', nota: 'nota', generatedAt: 'letto',
      },
      health: {
        critical: [{ path: 'state', op: '!=', value: 'operativo' }],
        warn: [{ path: 'authState', op: '!=', value: 'cablata', optional: true }],
      },
    },
    {
      id: 'storage',
      title: 'Spazio usato',
      icon: 'database',
      tab: 'panoramica',
      order: 20,
      renderer: 'generic',
      source: 'D1 backups (somma bytes per account) / quota dichiarata',
      reasonPath: 'reason',
      labels: {
        usedBytes: 'usati (byte)', quotaBytes: 'quota (byte)', usedPct: 'quota usata', generatedAt: 'letto',
        account: 'account', backup: 'backup', bytes: 'byte',
      },
      // `usedPct` e' calcolato dalla fonte (0..1): il motore non fa divisioni, le regole restano bool.
      health: {
        critical: [{ path: 'usedPct', op: '>=', value: 0.95 }],
        warn: [{ path: 'usedPct', op: '>=', value: 0.8 }],
      },
    },
    {
      id: 'activity',
      title: 'Ultime attivita',
      icon: 'list-checks',
      tab: 'panoramica',
      order: 30,
      renderer: 'generic',
      source: 'D1 backups + incidents (ultime righe, senza PII)',
      labels: { quando: 'quando', cosa: 'cosa', esito: 'esito' },
      // Nessuna regola: non c'e' una soglia su "ultime attivita"; la freschezza la copre la staleness.
    },
    {
      id: 'tracking',
      title: 'Tracciamento',
      icon: 'activity',
      tab: 'panoramica',
      order: 25,
      wide: true,
      renderer: 'generic',
      source: 'D1 track_daily (contatori aggregati: chiamate, secondi, messaggi, media; zero PII)',
      reasonPath: 'reason',
      labels: {
        calls: 'chiamate', minutes: 'minuti', messages: 'messaggi', media: 'media',
        lastEvent: 'ultimo evento', day: 'giorno', generatedAt: 'letto',
      },
      // Nessuna soglia: un giorno senza traffico non e' un guasto. Fonte assente = unavailable.
    },

    {
      id: 'accounts',
      title: 'Account Google collegati',
      icon: 'users',
      tab: 'account',
      order: 10,
      wide: true,
      renderer: 'generic',
      source: 'D1 accounts (identificativi e conteggi; email mascherata, mai visibile per intero)',
      reasonPath: 'reason',
      labels: {
        total: 'account', suspended: 'sospesi', stale30d: 'inattivi 30g', generatedAt: 'letto',
        id: 'id', account: 'email (mascherata)', provider: 'provider', creato: 'creato',
        ultimoUso: 'ultimo uso', backup: 'backup', stato: 'stato',
      },
      health: {
        critical: [{ path: 'suspended', op: '>', value: 0 }],
        warn: [{ path: 'stale30d', op: '>', value: 0, optional: true }],
      },
    },

    {
      id: 'backups',
      title: 'Backup cifrati',
      icon: 'lock',
      tab: 'backup',
      order: 10,
      wide: true,
      renderer: 'generic',
      source: 'D1 backups (metadati) + R2 (ciphertext, mai letto dal pannello)',
      reasonPath: 'reason',
      labels: {
        total: 'backup', bytes: 'byte totali', failed24h: 'falliti 24h', unverified: 'da verificare',
        generatedAt: 'letto', id: 'id', account: 'account', creato: 'creato', cifratura: 'cifratura',
        sha256: 'sha256 (prefisso)', stato: 'stato',
      },
      health: {
        critical: [{ path: 'failed24h', op: '>', value: 0 }],
        warn: [{ path: 'unverified', op: '>', value: 0, optional: true }],
      },
    },
    {
      id: 'backupPolicy',
      title: 'Regole di conservazione',
      icon: 'copy',
      tab: 'backup',
      order: 20,
      renderer: 'generic',
      source: 'contratto del prodotto (docs/REQUISITI-MESSAGGI-CLOUD.md)',
      labels: {
        cifratura: 'cifratura', server: 'sul server', conservazione: 'conservazione',
        optIn: 'consenso', cancellazione: 'cancellazione', generatedAt: 'letto',
      },
    },

    {
      id: 'versions',
      title: 'Versioni dell app',
      icon: 'boxes',
      tab: 'versioni',
      order: 10,
      wide: true,
      renderer: 'generic',
      source: 'D1 versions (canale, build, minima supportata)',
      reasonPath: 'reason',
      labels: {
        total: 'versioni', latest: 'ultima', generatedAt: 'letto', canale: 'canale', versione: 'versione',
        build: 'build', pubblicata: 'pubblicata', minima: 'minima supportata', supported: 'supportata',
      },
      health: {
        warn: [{ path: 'rows[].supported', agg: 'any', op: '==', value: false }],
      },
    },

    {
      id: 'incidents',
      title: 'Incidenti',
      icon: 'siren',
      tab: 'incidenti',
      order: 10,
      wide: true,
      renderer: 'generic',
      source: 'D1 incidents (fonti macchina: worker, backup, client crash report, senza PII)',
      reasonPath: 'reason',
      labels: {
        open: 'aperti', generatedAt: 'letto', id: 'id', codice: 'codice', gravita: 'gravita',
        stato: 'stato', occorrenze: 'occorrenze', prima: 'prima', ultima: 'ultima',
      },
      health: {
        critical: [{ path: 'rows[].severity', agg: 'any', op: '==', value: 'critical' }],
        warn: [{ path: 'rows[].severity', agg: 'any', op: '==', value: 'high' }],
      },
    },
    {
      id: 'incidentPolicy',
      title: 'Cosa NON apre un incidente',
      icon: 'circle-help',
      tab: 'incidenti',
      order: 20,
      renderer: 'generic',
      source: 'contratto (regola 125: solo fonti macchina, mai testi umani)',
      labels: { apre: 'apre un incidente', nonApre: 'non lo apre', pii: 'dati personali', generatedAt: 'letto' },
    },
  ],
};

// Ordina le sezioni della mappa per `order` (stabile). PURA.
export function orderedSections(map = SECTIONS_MAP) {
  return [...(map.sections || [])].sort((a, b) => (a.order ?? 0) - (b.order ?? 0));
}

// Cerca una definizione di sezione per id (o null). PURA.
export function sectionDef(map, id) {
  return (map.sections || []).find((s) => s.id === id) || null;
}

// Tab in ordine di priorita' (stabile). PURA.
export function orderedTabs(map = SECTIONS_MAP) {
  return [...(map.tabs || [])].sort((a, b) => (a.order ?? 0) - (b.order ?? 0));
}

// Definizione di una tab per id (o null). PURA.
export function tabDef(map, id) {
  return (map.tabs || []).find((t) => t.id === id) || null;
}
