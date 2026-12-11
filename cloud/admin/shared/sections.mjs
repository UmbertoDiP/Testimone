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
  // CALENDARIO (mappa della vista mese). L'engine (`shared/calendar.mjs`) legge questa mappa: mesi,
  // giorni, filtri, frequenze di export, testi e il filtro gruppo (predisposto, nascosto). Nessun
  // testo o soglia cablati nel motore (regola 48).
  // ---------------------------------------------------------------------------------------------
  calendarView: {
    id: 'calendar',
    tab: 'calendario',
    title: 'Calendario',
    icon: 'calendar',
    source: 'D1 track_daily (chiamate, minuti, messaggi, media; zero PII) + D1 backups (metadati) via /api/state',
    months: ['gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno',
      'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre'],
    weekdays: ['Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab', 'Dom'],
    weekdaysLong: ['lunedi', 'martedi', 'mercoledi', 'giovedi', 'venerdi', 'sabato', 'domenica'],
    maxBadges: 3,
    labels: {
      prev: 'Mese precedente', next: 'Mese successivo', today: 'Oggi',
      filtersLabel: 'Filtra per tipo', exportLabel: 'Esporta periodo', exportGo: 'Esporta',
      exportHint: 'scarica un archivio ZIP dei backup cifrati del periodo',
      fromLabel: 'Dal', toLabel: 'Al', closeLabel: 'Chiudi dettaglio',
      detailTitle: 'Dettaglio giorno', todayBadge: 'oggi',
      noData: 'nessuna voce in questo giorno nella fonte',
      backupTitle: 'Backup del giorno', noBackup: 'nessun backup in questo giorno',
      backupDownload: 'Scarica', bytes: 'byte', expected: 'attesi',
      monthSummary: 'Totale mese', daySummary: 'Totale giorno',
      calls: 'voci', messages: 'messaggi', media: 'media', minutes: 'minuti',
      empty: 'nessuna voce in questo periodo: la fonte ha risposto con zero righe',
      unknown: 'fonte dei giorni non leggibile: i numeri restano non so',
      groupFilter: 'Gruppo', groupHidden: 'gruppi (Lavoro/Famiglia/Amici + liberi): prossima ondata',
      missingSource: 'fonte assente',
      exportBadRange: 'intervallo non valido: scegli due date (dal <= al)',
      exportRunning: 'preparo l archivio...',
      exportOk: 'archivio pronto', exportFail: 'esportazione non riuscita',
      unknownSource: 'non tracciato', cipher: 'AES-256-GCM',
      zeroKnowledge: 'ciphertext: il pannello non decifra',
      zeroKnowledgeNote: 'i backup sono cifrati (AES-GCM): la decifratura resta nell app con il codice di recupero',
      actions: 'Azioni',
      // TIMELINE del giorno + export gruppo (direttiva 2026-12-04): testi dichiarati in mappa.
      timelineTitle: 'Timeline del giorno',
      download: 'Scarica',
      downloadOk: 'scaricato',
      downloadFail: 'download non riuscito',
      zipGo: 'Scarica gruppo (ZIP)',
      zipHint: 'scarica i file originali decifrati in RAM con manifest SHA-256 (zero conversioni)',
      zipConfirmLabel: 'Conferma esportazione',
      zipConfirm: 'Scarica',
      files: 'file',
      zipConfirmGo: 'Conferma ZIP',
      zipCancel: 'Annulla',
      zipLocked: 'sblocca il vault per scaricare i file originali',
      zipEmpty: 'nessun file con blob nel periodo',
      zipTooLarge: 'periodo oltre 200 MB: restringi l intervallo',
      zipRunning: 'preparo lo ZIP',
      zipDone: 'ZIP pronto',
      zipFail: 'ZIP non riuscito',
      printGo: 'Stampa / Salva PDF',
      printHint: 'apre la vista stampabile A4 del fascicolo (copertina, indice, timeline e hash)',
      printEmpty: 'nessun elemento nel periodo',
      printPopupBlocked: 'finestra di stampa bloccata dal browser: consenti i popup per questo sito',
      // Player persistente e selezione multipla (wireframe 2026-12-09): testi dichiarati in mappa.
      playerPlay: 'Riproduci', playerPause: 'Pausa', playerNext: 'Voce successiva',
      playerPrev: 'Voce precedente', playerClose: 'Chiudi player', playerSpeed: 'Velocita',
      playerSeek: 'Posizione della riproduzione', playerLoading: 'decifro la voce...',
      playerLocked: 'sblocca il vault per riprodurre', playerError: 'voce non leggibile',
      playerTooLarge: 'voce oltre il limite di 200 MB: scaricala',
      playerUnsupported: 'formato non supportato dal browser: scaricalo',
      playerEmpty: 'nessuna voce in coda', playerQueue: 'in coda',
      selectRow: 'Seleziona', selectAll: 'Seleziona tutto', selectNone: 'Deseleziona tutto',
      selectionOne: '1 selezionato', selectionMany: 'selezionati', selectionAll: 'Tutti i',
      selectionPlay: 'Riproduci selezione', selectionZip: 'Scarica ZIP', selectionClear: 'Annulla',
      selectionRunning: 'preparo lo ZIP', selectionError: 'ZIP non riuscito',
      selectionLocked: 'sblocca il vault per scaricare', selectionOverLimit: 'troppi byte selezionati',
      downloadOne: 'Scarica', downloadAll: 'Scarica tutto',
    },

    // Tipi mostrati nelle celle/dettaglio. `source:false` = il contatore non esiste ancora in
    // `track_daily` (SMS): il filtro resta visibile ma il valore si dichiara non tracciato.
    filters: [
      { id: 'calls', key: 'calls', label: 'Voce', icon: 'phone' },
      { id: 'messages', key: 'messages', label: 'WhatsApp', icon: 'message-circle' },
      { id: 'sms', key: 'sms', label: 'SMS', icon: 'message-square', source: false },
      { id: 'media', key: 'media', label: 'Media', icon: 'image' },
    ],
    measureTypes: ['calls', 'minutes', 'messages', 'media'],
    frequencies: [
      { id: 'day', label: 'Giorno' },
      { id: 'week', label: 'Settimana' },
      { id: 'month', label: 'Mese' },
      { id: 'year', label: 'Anno' },
      { id: 'interval', label: 'Intervallo' },
    ],
    defaultFreq: 'month',
    // Filtro gruppo: predisposto e NASCOSTO finche' il dato non esiste (nessun bottone muto).
    groupFilter: { enabled: false, label: 'Gruppo', note: 'attivo quando la sync portera i gruppi confermati' },
  },

  // ---------------------------------------------------------------------------------------------
  // MESSAGGI E CHIAMATE (due assi separati: Chiamate = audio, WhatsApp = testo/audio/video/immagini/doc)
  // ---------------------------------------------------------------------------------------------
  messagesView: {
    channels: [
      {
        id: 'calls',
        title: 'Chiamate',
        icon: 'phone',
        filters: [
          { id: 'all', label: 'Tutti' },
          { id: 'audio', label: 'Audio' },
        ],
        emptyByFilter: {
          all: 'nessuna chiamata registrata importata',
          audio: 'nessuna registrazione audio importata',
        },
      },
      {
        id: 'conversations',
        title: 'Conversazioni',
        icon: 'message-square',
        filters: [{ id: 'all', label: 'Tutte' }],
        emptyByFilter: { all: 'nessuna conversazione nel backup' },
      },
      {
        id: 'media',
        title: 'Media',
        icon: 'image',
        filters: [
          { id: 'all', label: 'Tutti' },
          { id: 'audio', label: 'Audio' },
          { id: 'video', label: 'Video' },
          { id: 'image', label: 'Immagini' },
          { id: 'document', label: 'Documenti' },
        ],
        emptyByFilter: { all: 'nessun media nel backup' },
      },
      {
        id: 'sms',
        title: 'SMS',
        icon: 'message-square',
        filters: [{ id: 'all', label: 'Tutti' }],
        emptyByFilter: { all: 'nessun SMS nel backup' },
      },
      {
        id: 'contacts',
        title: 'Rubrica',
        icon: 'users',
        filters: [
          { id: 'all', label: 'Tutti' },
        ],
        emptyByFilter: {
          all: 'nessun contatto nel backup',
        },
      },
      {
        id: 'whatsapp',
        title: 'WhatsApp',
        icon: 'message-circle',
        filters: [
          { id: 'all', label: 'Tutti' },
          { id: 'text', label: 'Testo' },
          { id: 'audio', label: 'Audio' },
          { id: 'video', label: 'Video' },
          { id: 'image', label: 'Immagini' },
          { id: 'document', label: 'Documenti' },
        ],
        emptyByFilter: {
          all: 'nessun messaggio WhatsApp importato',
          text: 'nessun messaggio di testo importato',
          audio: 'nessun audio importato',
          video: 'nessun video importato',
          image: 'nessuna immagine importata',
          document: 'nessun documento importato',
        },
      },
    ],
    labels: {
      unlockTitle: 'Sblocca il vault',
      unlockHint: 'Inserisci il codice di recupero (52 caratteri): la chiave resta solo nella RAM del browser.',
      unlockPlaceholder: 'Codice di recupero (es. ABCD-EFGH-...)',
      unlockGo: 'Sblocca il vault',
      lockGo: 'Blocca e cancella chiave',
      unlockedBadge: 'VMK in memoria',
      lockedBadge: 'Vault bloccato',
      playAudio: 'Riproduci audio',
      playVideo: 'Riproduci video',
      viewImage: 'Apri immagine',
      openDoc: 'Apri documento',
      closePlayer: 'Chiudi player',
      missingBlob: 'file non caricato sul cloud',
      unsupportedFormat: 'formato non supportato dal browser',
      unsafeDocument: 'documento non apribile direttamente nel browser per sicurezza',
      tooLarge: 'file oltre il limite di 200 MB per la decifratura in memoria',
      noMetadataBackup: 'nessun backup metadata (messages.json) trovato nel cloud',
    },
  },

  // ---------------------------------------------------------------------------------------------
  // TAB. UNA tab per volta; deep-link `?tab=<id>`; tastiera con le frecce.
  // `count` = chiave numerica in `snapshot.summary` (se manca, nessun numerino: mai uno 0 inventato).
  // ---------------------------------------------------------------------------------------------
  defaultTab: 'calendario',
  tabs: [
    // Calendario-first (direttiva 2026-12-03): la vista principale e' una vera calendar app mese.
    { id: 'calendario', title: 'Calendario', icon: 'calendar', order: 5,
      hint: 'cosa e successo giorno per giorno: chiamate, minuti, messaggi, media' },
    { id: 'messaggi', title: 'Messaggi', icon: 'message-circle', order: 8,
      hint: 'chiamate registrate e chat WhatsApp (testo, audio, video, immagini, documenti)' },
    { id: 'panoramica', title: 'Panoramica', icon: 'layout-dashboard', order: 10,
      hint: 'stato del servizio, spazio usato, attivita' },
    { id: 'account', title: 'Account', icon: 'users', order: 20, count: 'accountsTotal',
      hint: 'account Google collegati al backup (solo admin)' },
    { id: 'backup', title: 'Backup', icon: 'lock', order: 30, count: 'backupsTotal',
      hint: 'backup cifrati: dimensione, data, integrita' },
    { id: 'versioni', title: 'Versioni', icon: 'boxes', order: 40, count: 'versionsTotal',
      hint: 'versioni dell app per canale e minima supportata' },
    { id: 'premium', title: 'Premium', icon: 'credit-card', order: 45,
      hint: 'piano cloud, scadenza, saldo monete e acquisto Stripe' },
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
    // CALENDARIO (vista principale): non arriva dallo snapshot cosi' com'e' - il motore la COMPONE
    // dalle sezioni `tracking` (D1 track_daily) + `backups` (metadati R2). `compose: 'calendar'` e' il
    // punto di innesto unico (comporre un'altra vista = una voce di mappa + un composer).
    {
      id: 'calendar',
      title: 'Calendario',
      icon: 'calendar',
      tab: 'calendario',
      order: 5,
      wide: true,
      renderer: 'calendar',
      compose: 'calendar',
      source: 'D1 track_daily (chiamate, minuti, messaggi, media; zero PII) + D1 backups (metadati) via /api/state',
      reasonPath: 'reason',
      labels: {
        calls: 'chiamate', minutes: 'minuti', messages: 'messaggi', media: 'media',
        day: 'giorno', lastEvent: 'ultimo evento', generatedAt: 'letto',
      },
      // Un giorno senza fonte non e' un guasto; una fonte intera assente e' un avviso (mai verde finto).
      health: {
        warn: [{ path: 'trackingOk', op: '==', value: false, optional: true }],
      },
    },
    {
      id: 'messagesHub',
      title: 'Chiamate e WhatsApp',
      icon: 'message-circle',
      tab: 'messaggi',
      order: 5,
      wide: true,
      renderer: 'messages',
      compose: 'messages',
      source: 'GET /api/my/backups (audio + metadata + media decifrati solo in RAM)',
      reasonPath: 'reason',
    },
    {
      id: 'recordingsSync',
      title: 'Registrazioni sincronizzate',
      icon: 'clock',
      tab: 'panoramica',
      order: 15,
      renderer: 'generic',
      source: 'D1 sync_ops (entity=recording_meta: esistenza, impronta e ora; nessun numero, nessun audio)',
      reasonPath: 'reason',
      labels: {
        last24h: 'ultime 24 ore', importMessaggi24h: 'import messaggi (24 ore)',
        quando: 'quando', impronta: 'impronta', backup: 'backup',
        versione: 'versione', generatedAt: 'letto',
        rows: 'ultime registrazioni arrivate dal telefono',
      },
    },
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
        // La modalita' del telefono (a turno / sempre attivo) compare solo se la fonte la espone.
        mode: 'modalità', shiftMode: 'modalità',
      },
      values: {
        mode: { SHIFT: 'a turno', ALWAYS_ON: 'sempre attivo' },
        shiftMode: { SHIFT: 'a turno', ALWAYS_ON: 'sempre attivo' },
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
      id: 'cleaner',
      title: 'Cleaner e retention',
      icon: 'trash-2',
      tab: 'panoramica',
      order: 22,
      wide: true,
      renderer: 'cleaner',
      source: 'D1 retention_runs + D1 backups (cloud 7/30g oldest-first; telefono soglia 20% ogni 6h)',
      reasonPath: 'reason',
      labels: {
        usedBytes: 'spazio usato',
        quotaBytes: 'quota cloud',
        usedPct: 'quota usata',
        warnThresholdPct: 'soglia preavviso',
        runsCount: 'esecuzioni',
        totalFreedBytes: 'spazio liberato totale',
        lastRunAt: 'ultima pulizia cloud',
        nextCloudRunAt: 'prossima pulizia cloud',
        localThresholdFreePct: 'soglia libero telefono',
        localCadenceHours: 'frequenza telefono',
        emptyRuns: 'nessuna esecuzione cleaner registrata finora (store vuoto, nessun file rimosso)',
        localUnknownNote: 'telemetria cleaner dispositivo non sincronizzata nel cloud: stato telefono = non so',
        protectedNote: 'trascrizioni e metadati non vengono mai cancellati dal cleaner cloud; sul telefono nessuna copia unica viene toccata',
      },
      health: {
        critical: [{ path: 'usedPct', op: '>=', value: 0.95, optional: true }],
        warn: [
          { path: 'usedPct', op: '>=', value: 0.8, optional: true },
          { path: 'needsPreNotice', op: '==', value: true, optional: true },
        ],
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
      id: 'premium',
      title: 'Premium e Monete',
      icon: 'credit-card',
      tab: 'premium',
      order: 10,
      wide: true,
      renderer: 'premium',
      source: 'worker:/api/my/entitlements (D1 entitlements + wallet_ledger)',
      reasonPath: 'reason',
      health: {
        warn: [{ path: 'status', op: '==', value: 'past_due', optional: true }],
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

