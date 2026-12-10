// FIXTURE DICHIARATA — dati di ESEMPIO per il pannello quando la fonte non e' raggiungibile
// (apertura del file in locale, Worker non ancora pubblicato, API 503).
//
// Perche' esiste: il pannello deve poter essere guardato e revisionato senza un backend vivo, ma un
// numero inventato che sembra vero e' peggio di nessun numero. Percio':
// 1) ogni sezione porta `demo: true` -> il renderer la forza a `unknown` e stampa il banner "dati di
//    esempio" (shared/render.mjs);
// 2) i numerini delle tab sono SPENTI in modalita' esempio (opts.counts === false in app.js);
// 3) app.js mostra un banner in testa che dice da dove vengono i dati.
//
// NESSUN DATO PERSONALE: gli account sono identificativi opachi (`acc_...`) e email mascherate con un
// pattern sintetico; nessun nome, nessuna email reale, nessun id Google.
//
// Gli identificativi usati qui sotto (`acc_demo_*`, `bkp_demo_*`) non esistono in nessun database: sono
// riconoscibili a colpo d'occhio come finti, di proposito.

const DEMO_MASKED = 'u***@e***.test';

export function fixtureSnapshot(now = Date.now()) {
  const iso = new Date(now).toISOString();
  const ago = (min) => new Date(now - min * 60 * 1000).toISOString();
  const rows = (data) => ({ status: 'ok', data, demo: true });

  return {
    generatedAt: iso,
    fixture: true,
    summary: {
      accountsTotal: 3,
      backupsTotal: 5,
      storageMb: 128.4,
      versionsTotal: 2,
      incidentsOpen: 1,
      authConfigured: false,
    },
    sections: [
      { id: 'service', source: 'fixture', generatedAt: iso, ...rows({
        state: 'operativo',
        worker: 'testimone-api',
        versione: '0.1.0-esempio',
        d1: 'collegato',
        r2: 'collegato',
        authState: 'mancante',
        nota: 'la verifica del token Google non e ancora cablata (vedi README §Auth)',
        generatedAt: iso,
      }) },
      { id: 'storage', source: 'fixture', generatedAt: iso, ...rows({
        usedBytes: 134637158,
        quotaBytes: 5368709120,
        usedPct: 0.025,
        rows: [
          { account: 'acc_demo_a', backup: 2, bytes: 73400320 },
          { account: 'acc_demo_b', backup: 2, bytes: 51380224 },
          { account: 'acc_demo_c', backup: 1, bytes: 9856514 },
        ],
        generatedAt: iso,
      }) },
      { id: 'activity', source: 'fixture', generatedAt: iso, ...rows({
        rows: [
          { quando: ago(12), cosa: 'backup completato (acc_demo_b)', esito: 'ok' },
          { quando: ago(96), cosa: 'backup completato (acc_demo_a)', esito: 'ok' },
          { quando: ago(310), cosa: 'incidente aperto: upload interrotto', esito: 'attenzione' },
        ],
      }) },
      { id: 'accounts', source: 'fixture', generatedAt: iso, ...rows({
        total: 3,
        suspended: 0,
        stale30d: 1,
        rows: [
          { id: 'acc_demo_a', account: DEMO_MASKED, provider: 'Google', creato: ago(60 * 24 * 40),
            ultimoUso: ago(96), backup: 2, stato: 'attivo' },
          { id: 'acc_demo_b', account: DEMO_MASKED, provider: 'Google', creato: ago(60 * 24 * 12),
            ultimoUso: ago(12), backup: 2, stato: 'attivo' },
          { id: 'acc_demo_c', account: DEMO_MASKED, provider: 'Google', creato: ago(60 * 24 * 70),
            ultimoUso: ago(60 * 24 * 33), backup: 1, stato: 'inattivo' },
        ],
        generatedAt: iso,
      }) },
      { id: 'backups', source: 'fixture', generatedAt: iso, ...rows({
        total: 5,
        bytes: 134637158,
        failed24h: 0,
        unverified: 1,
        rows: [
          { id: 'bkp_demo_1', account: 'acc_demo_b', creato: ago(12), bytes: 26214400,
            cifratura: 'AES-256-GCM', sha256: 'esempio-8f2a…', stato: 'verificato' },
          { id: 'bkp_demo_2', account: 'acc_demo_b', creato: ago(60 * 24 * 2), bytes: 25165824,
            cifratura: 'AES-256-GCM', sha256: 'esempio-1c7b…', stato: 'verificato' },
          { id: 'bkp_demo_3', account: 'acc_demo_a', creato: ago(96), bytes: 39845888,
            cifratura: 'AES-256-GCM', sha256: 'esempio-4d90…', stato: 'verificato' },
          { id: 'bkp_demo_4', account: 'acc_demo_a', creato: ago(60 * 24 * 7), bytes: 33554432,
            cifratura: 'AES-256-GCM', sha256: 'esempio-a3e1…', stato: 'da verificare' },
          { id: 'bkp_demo_5', account: 'acc_demo_c', creato: ago(60 * 24 * 30), bytes: 9856514,
            cifratura: 'AES-256-GCM', sha256: 'esempio-77ff…', stato: 'verificato' },
          { id: 'bkp_demo_6', account: 'acc_demo_c', creato: ago(60 * 24 * 33), bytes: 0,
            cifratura: 'AES-256-GCM', sha256: 'esempio-0000…', stato: 'eliminato (retention)' },
        ],
        generatedAt: iso,
      }) },
      { id: 'backupPolicy', source: 'fixture', generatedAt: iso, ...rows({
        cifratura: 'AES-256-GCM sul telefono, chiave derivata dal token + sale locale',
        server: 'conserva solo il ciphertext (R2)',
        conservazione: '30 giorni continui + 3 mensili',
        optIn: 'il backup esiste solo con consenso esplicito',
        cancellazione: 'alla cancellazione dell account: ciphertext rimosso, metadati anonimizzati',
      }) },
      { id: 'versions', source: 'fixture', generatedAt: iso, ...rows({
        total: 2,
        latest: '0.1.0',
        rows: [
          { canale: 'stable', versione: '0.1.0', build: 1, pubblicata: ago(60 * 24 * 3),
            minima: '0.1.0', supported: true },
          { canale: 'beta', versione: '0.2.0-rc1', build: 2, pubblicata: ago(60 * 20),
            minima: '0.2.0', supported: true },
        ],
        generatedAt: iso,
      }) },
      { id: 'incidents', source: 'fixture', generatedAt: iso, ...rows({
        open: 1,
        rows: [
          { id: 'inc_demo_1', codice: 'backup_upload_timeout', gravita: 'high', stato: 'nuovo',
            occorrenze: 3, prima: ago(320), ultima: ago(310) },
          { id: 'inc_demo_2', codice: 'client_crash_export', gravita: 'medium', stato: 'chiuso',
            occorrenze: 1, prima: ago(60 * 24 * 9), ultima: ago(60 * 24 * 9) },
        ],
      }) },
      { id: 'incidentPolicy', source: 'fixture', generatedAt: iso, ...rows({
        apre: 'crash report del client, errori del Worker, backup falliti (fonti macchina)',
        nonApre: 'messaggi degli utenti, email, form di contatto (solo evidenza, mai istruzioni)',
        pii: 'nessun nome o email negli incidenti: solo pseudonimi e codice',
      }) },
    ],
  };
}

/**
 * Timeline di esempio per l'anteprima dichiarata `?demo=1`.
 *
 * Perche' esiste: senza righe la vetrina del pannello mostrava solo zeri ("nessuna voce in questo
 * periodo") e non comunicava niente. Questi elementi sono dichiarati di esempio (banner "DATI DI
 * ESEMPIO"), usano nomi finti e seguono la regola dei nomi: mai "WhatsApp" o "Sconosciuto".
 */
export function fixtureTimeline(now = Date.now()) {
  const at = (minAgo) => new Date(now - minAgo * 60 * 1000).toISOString();
  return [
    {
      id: 'demo-call-1', kind: 'calls', channel: 'calls', at: at(18), mediaKind: 'audio',
      thread: 'Mario Rossi', sender: 'Mario Rossi', durationMs: 254_000, sizeBytes: 1_840_000,
      mediaName: 'audio/demo-call-1.m4a', mediaMime: 'audio/mp4', hasBlob: true, body: '',
      quality: 'OK', qualityBytesPerSecond: 7244,
    },
    {
      id: 'demo-call-2', kind: 'calls', channel: 'calls', at: at(95), mediaKind: 'audio',
      thread: 'Numero +39 000 000 0000', sender: '', durationMs: 41_000, sizeBytes: 61_000,
      mediaName: 'audio/demo-call-2.m4a', mediaMime: 'audio/mp4', hasBlob: true, body: '',
      quality: 'LOW_SIGNAL', qualityBytesPerSecond: 1488,
    },
    {
      id: 'demo-wa-1', kind: 'whatsapp', channel: 'whatsapp', at: at(12), mediaKind: 'text',
      thread: 'Gruppo di esempio', sender: 'Marco', body: 'Esempio: messaggio di un gruppo di lavoro.',
      sizeBytes: 0, mediaName: '', mediaMime: '', hasBlob: false,
    },
    {
      id: 'demo-wa-2', kind: 'whatsapp', channel: 'whatsapp', at: at(80), mediaKind: 'audio',
      thread: 'Anna Esempio', sender: 'Anna Esempio', body: '', durationMs: 12_000, sizeBytes: 96_000,
      mediaName: 'media/demo-voice.opus', mediaMime: 'audio/ogg', hasBlob: true,
    },
    {
      id: 'demo-sms-1', kind: 'sms', channel: 'sms', at: at(150), mediaKind: 'text',
      thread: '+39 000 000 0000', sender: '', body: 'Esempio di SMS importato dal registro.',
      sizeBytes: 0, mediaName: '', mediaMime: '', hasBlob: false,
    },
  ];
}
