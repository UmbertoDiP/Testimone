// FIXTURE del Bug Monitor: dati di ESEMPIO, mai spacciati per veri.
// Perche' esiste: finche' il collettore non scrive `.genome/bug-monitor/snapshot.json` la tab deve
// comunque mostrare il telaio (filtri, KPI, tabella, dettaglio, provider). L'unico punto che costruisce
// il campione e' questo: la copia su disco (`tests/fixtures/bug-snapshot.json`) e' verificata da un test
// che fallisce se le due divergono. Deterministico a parita' di `now` (i test ci contano).

const MIN = 60 * 1000;
const HOUR = 60 * MIN;

const STACK = [
  'TypeError: Cannot read properties of undefined (reading \'map\')',
  '    at InterviewTimeline (src/components/InterviewTimeline.tsx:88:24)',
  '    at renderWithHooks (node_modules/react-dom/cjs/react-dom.development.js:14985:18)',
  '    at mountIndeterminateComponent (node_modules/react-dom/cjs/react-dom.development.js:17811:13)',
  '    at beginWork (node_modules/react-dom/cjs/react-dom.development.js:19049:16)',
  '    at HTMLUnknownElement.callCallback (node_modules/react-dom/cjs/react-dom.development.js:3945:14)',
  '    at Object.invokeGuardedCallbackDev (node_modules/react-dom/cjs/react-dom.development.js:3994:16)',
  '    at invokeGuardedCallback (node_modules/react-dom/cjs/react-dom.development.js:4056:31)',
  '    at beginWork$1 (node_modules/react-dom/cjs/react-dom.development.js:23964:16)',
  '    at performUnitOfWork (node_modules/react-dom/cjs/react-dom.development.js:22776:12)',
  '    at workLoopSync (node_modules/react-dom/cjs/react-dom.development.js:22707:9)',
  '    at renderRootSync (node_modules/react-dom/cjs/react-dom.development.js:22670:7)',
  '    at performSyncWorkOnRoot (node_modules/react-dom/cjs/react-dom.development.js:22293:18)',
  '    at scheduleUpdateOnFiber (node_modules/react-dom/cjs/react-dom.development.js:21881:21)',
  '    at dispatchAction (node_modules/react-dom/cjs/react-dom.development.js:16139:17)',
  '    at handleTranscript (src/hooks/useTranscript.ts:54:7)',
  '    at WebSocket.onmessage (src/lib/liveSocket.ts:71:12)',
  '    at WebSocket.dispatchEvent (node:internal/deps/undici/undici:12345:11)',
  '    at Receiver.onMessage (node_modules/ws/lib/receiver.js:619:18)',
  '    at Receiver.dataMessage (node_modules/ws/lib/receiver.js:545:14)',
  '    at Receiver.getData (node_modules/ws/lib/receiver.js:475:17)',
  '    at Receiver.startLoop (node_modules/ws/lib/receiver.js:161:22)',
  '    at Receiver._write (node_modules/ws/lib/receiver.js:94:10)',
  '    at writeOrBuffer (node:internal/streams/writable:562:12)',
  '    at _write (node:internal/streams/writable:496:13)',
  '    at Socket.write (node:internal/streams/writable:474:11)',
  '    at Receiver.add (node_modules/ws/lib/receiver.js:133:24)',
  '    at Socket.onData (node_modules/ws/lib/websocket.js:548:16)',
].join('\n');

function event(over) {
  return {
    id: null, ts: null, product: null, platform: 'unknown', source: 'sentry', kind: 'error',
    severity: 'error', title: '', message: null, route: null, release: null, user: null,
    stack: null, breadcrumbs: [], diagnostics: {}, status: null, incidentId: null, count: 1,
    fingerprint: null,
    // Campo OPZIONALE del contratto (2026-11-11): tipo evento del collettore ingest. Null =
    // si ricade su `diagnostics.eventType`, poi su `kind` (fallback dichiarato in bug-monitor.mjs).
    eventType: null,
    ...over,
  };
}

// Snapshot di ESEMPIO nella forma esatta del contratto (schema 3), costruito a partire da `now`.
export function buildSampleBugSnapshot(nowMs) {
  const now = Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now();
  const at = (ms) => new Date(now - ms).toISOString();

  const events = [
    event({
      id: 'evt-jarvis-web-timeline', ts: at(4 * MIN), product: 'jarvis', platform: 'web',
      source: 'sentry', kind: 'error', severity: 'fatal', status: 'open', incidentId: '1042',
      title: 'TypeError: Cannot read properties of undefined (reading map)', route: '/dashboard/interview',
      release: 'jarvis@5.11.301', user: 'u-3f9a1c', count: 17, fingerprint: 'fp-jarvis-timeline',
      message: 'La timeline del colloquio esplode quando il trascritto arriva senza segmenti.',
      stack: STACK,
      breadcrumbs: [
        { timestamp: at(6 * MIN), category: 'navigation', level: 'info', message: 'route -> /dashboard/interview' },
        { timestamp: at(5 * MIN), category: 'xhr', level: 'info', data: { method: 'POST', status_code: 200, url: '/api/interview/start' } },
        { timestamp: at(4 * MIN), category: 'websocket', level: 'info', message: 'message: transcript.partial' },
      ],
      diagnostics: {
        browser: 'Chrome 156', os: 'Windows 11', runtime: 'web', release: 'jarvis@5.11.301',
        request: { method: 'GET', url: '/dashboard/interview' },
        contexts: { trace: { op: 'pageload', status: 'internal_error' } },
      },
    }),
    event({
      id: 'evt-jarvis-desktop-deeplink', ts: at(16 * MIN), product: 'jarvis', platform: 'desktop-windows',
      source: 'sentry', kind: 'error', severity: 'error', status: 'triaged', incidentId: '1043',
      title: 'Error: deep link scaduto (auth code non valido)', route: 'jarvis://callback',
      release: 'jarvis@5.11.301', user: 'u-77be02', count: 3, fingerprint: 'fp-jarvis-deeplink',
      message: 'Il codice di autorizzazione desktop e stato consumato due volte.',
      stack: [
        'Error: auth code non valido',
        '    at completeLogin (electron/lib/auth-code.mjs:73:11)',
        '    at async JarvisProtocol.handle (electron/lib/protocol.mjs:41:5)',
      ].join('\n'),
      breadcrumbs: [{ timestamp: at(17 * MIN), category: 'app', level: 'info', message: 'protocollo jarvis:// invocato' }],
      diagnostics: { os: 'Windows 11', runtime: 'electron 34', request: { method: 'POST', url: '/api/desktop-callback' } },
    }),
    event({
      id: 'evt-lavoraunbot-quota', ts: at(40 * MIN), product: 'lavoraunbot', platform: 'web',
      source: 'rum', kind: 'error', severity: 'error', status: 'open', incidentId: null,
      title: 'Unhandled rejection: quota di generazione esaurita', route: '/app/cv/variants',
      release: 'lavoraunbot@1.42.0', user: 'u-1c02aa', count: 9, fingerprint: 'fp-lab-quota',
      message: 'La richiesta di variante non gestisce il 402: la UI resta in caricamento.',
      stack: [
        'Error: 402 Out of credits',
        '    at generateVariant (src/worker/routes/generate.ts:188:13)',
        '    at async handleGenerate (src/worker/routes/cv.ts:96:7)',
      ].join('\n'),
      breadcrumbs: [{ timestamp: at(41 * MIN), category: 'fetch', level: 'warning', data: { method: 'POST', status_code: 402, url: '/api/cv/variants/generate' } }],
      diagnostics: { browser: 'Chrome 155', os: 'Windows 11', runtime: 'web', request: { method: 'POST', url: '/api/cv/variants/generate' } },
    }),
    event({
      id: 'evt-lavoraunbot-worker-retry', ts: at(2 * HOUR), product: 'lavoraunbot', platform: 'server',
      source: 'live-log', kind: 'log', severity: 'warning', status: null,
      title: 'worker: retry sul canale email (SMTP 421)', route: '/api/apply',
      release: 'lavoraunbot@1.42.0', user: null, count: 41, fingerprint: 'fp-lab-smtp',
      message: 'Il server SMTP ha risposto 421 (servizio temporaneamente non disponibile).',
      stack: null, breadcrumbs: [], diagnostics: { runtime: 'worker', request: { method: 'POST', url: '/api/apply' } },
    }),
    // LOG UTENTI (collettore `genoma-ingest`): la forma che il Worker scrive su D1. Pseudonimi, mai
    // email/IP; il tipo evento arriva da `eventType` o da `diagnostics.eventType` (fallback dichiarato).
    event({
      id: 'evt-jarvis-page-interview', ts: at(5 * MIN), product: 'jarvis', platform: 'web',
      source: 'rum', kind: 'log', severity: 'info', status: null, eventType: 'page',
      title: 'page: /dashboard/interview', route: '/dashboard/interview',
      release: 'jarvis@5.11.301', user: 'u-3f9a1c7d2b', count: 1, fingerprint: 'fp-jarvis-page',
      diagnostics: { browser: 'Chrome 156', os: 'Windows 11', runtime: 'web', durationMs: 820, outcome: 'ok' },
    }),
    event({
      id: 'evt-lavoraunbot-click-generate', ts: at(7 * MIN), product: 'lavoraunbot', platform: 'web',
      source: 'rum', kind: 'log', severity: 'info', status: null, eventType: 'click',
      title: 'click: genera variante', route: '/app/cv',
      release: 'lavoraunbot@1.42.0', user: 'u-1c02aa9f', count: 1, fingerprint: 'fp-lab-click',
      diagnostics: { browser: 'Chrome 155', os: 'Windows 11', runtime: 'web', durationMs: 120, outcome: 'ok' },
    }),
    event({
      id: 'evt-lavoraunbot-form-profile', ts: at(9 * MIN), product: 'lavoraunbot', platform: 'web',
      source: 'rum', kind: 'log', severity: 'info', status: null,
      title: 'form_submit: profilo candidato', route: '/app/cv/new',
      release: 'lavoraunbot@1.42.0', user: 'u-5aa913bb', count: 1, fingerprint: 'fp-lab-form',
      diagnostics: {
        browser: 'Chrome 155', os: 'Windows 11', runtime: 'web',
        eventType: 'form_submit', durationMs: 2140, outcome: 'ok',
      },
    }),
    event({
      id: 'evt-agora-api-session', ts: at(12 * MIN), product: 'agora', platform: 'web',
      source: 'rum', kind: 'log', severity: 'info', status: null, eventType: 'api_call',
      title: 'api_call: POST /api/session', route: '/api/session',
      release: 'agora@0.9.7', user: 'u-77be0221', count: 1, fingerprint: 'fp-agora-api',
      diagnostics: { browser: 'Chrome 156', os: 'Windows 11', runtime: 'web', durationMs: 340, outcome: '200' },
    }),
    event({
      id: 'evt-spaghetti-error-audio', ts: at(22 * MIN), product: 'spaghettienglish', platform: 'mobile',
      source: 'rum', kind: 'log', severity: 'warning', status: null,
      title: 'error: audio non disponibile nella lezione', route: '/lesson',
      release: 'spaghettienglish@2.4.1', user: 'u-90ff12cd', count: 1, fingerprint: 'fp-spag-audio',
      diagnostics: {
        browser: 'Safari 18', os: 'iOS 18', runtime: 'web', eventType: 'error', outcome: 'error',
      },
    }),
    event({
      id: 'evt-agora-gate-2fa', ts: at(6 * HOUR), product: 'agora', platform: 'web',
      source: 'incidents', kind: 'error', severity: 'error', status: 'diagnosed', incidentId: '1031',
      title: 'Gate 2FA non completato: sessione del canale scaduta', route: '/app/live',
      release: 'agora@0.9.7', user: 'u-5aa913', count: 2, fingerprint: 'fp-agora-2fa',
      message: 'Il canale richiede una persona: gate proiettato e in attesa.',
      stack: null,
      breadcrumbs: [{ timestamp: at(7 * HOUR), category: 'gate', level: 'warning', message: 'needs_human: 2fa' }],
      diagnostics: { browser: 'Chrome 156', os: 'Windows 11', runtime: 'web' },
    }),
    event({
      id: 'evt-spaghetti-health', ts: at(20 * MIN), product: 'spaghettienglish', platform: 'server',
      source: 'health', kind: 'availability', severity: 'info', status: 'closed',
      title: 'health: /api/health 200 in 84 ms', route: '/api/health',
      release: 'spaghettienglish@2.4.1', count: 1, fingerprint: 'fp-spag-health',
    }),
    event({
      id: 'evt-kioskly-ga', ts: at(30 * HOUR), product: 'kioskly', platform: 'web',
      source: 'sentry', kind: 'error', severity: 'error', status: 'open', incidentId: '1034',
      title: 'ReferenceError: ga is not defined', route: '/menu',
      release: 'kioskly@1.0.4', user: 'u-90ff12', count: 5, fingerprint: 'fp-kioskly-ga',
      message: 'Il tag analytics viene chiamato prima del consenso.',
      stack: ['ReferenceError: ga is not defined', '    at track (src/lib/analytics.ts:12:3)'].join('\n'),
      diagnostics: { browser: 'Safari 18', os: 'iOS 18', runtime: 'web' },
    }),
  ].sort((a, b) => Date.parse(b.ts) - Date.parse(a.ts));

  const lastSeen = (product) => events.filter((e) => e.product === product)
    .reduce((acc, e) => (acc && Date.parse(acc) > Date.parse(e.ts) ? acc : e.ts), null);

  const byProduct = {
    jarvis: {
      errors: 2, logs: 1, open: 1, fatal: 1, lastSeenAt: lastSeen('jarvis'),
      health: 'degraded', autofix: 'running', platforms: ['web', 'desktop-windows'],
    },
    lavoraunbot: {
      errors: 1, logs: 3, open: 1, fatal: 0, lastSeenAt: lastSeen('lavoraunbot'),
      health: 'ok', autofix: 'idle', platforms: ['web', 'server'],
    },
    agora: {
      errors: 1, logs: 1, open: 0, fatal: 0, lastSeenAt: lastSeen('agora'),
      health: 'degraded', autofix: 'blocked', platforms: ['web'],
    },
    spaghettienglish: {
      errors: 0, logs: 1, open: 0, fatal: 0, lastSeenAt: lastSeen('spaghettienglish'),
      health: 'ok', autofix: 'idle', platforms: ['server', 'mobile'],
    },
    kioskly: {
      errors: 1, logs: 0, open: 1, fatal: 0, lastSeenAt: lastSeen('kioskly'),
      health: 'down', autofix: 'unknown', platforms: ['web'],
    },
  };

  const providers = [
    // `ingest` = il collettore utenti (`cloud/genoma-ingest`: /v1/events + /v1/sessions su D1).
    // Quando e' `needs-token` o `unreadable` la tab lo DICE anche sopra la tabella dei log utenti.
    { id: 'ingest', status: 'ok', note: 'D1 genoma-ingest: events + sessions', count: 5 },
    { id: 'sentry', status: 'ok', note: '2 progetti letti su 3', count: 2 },
    { id: 'incidents', status: 'ok', note: null, count: 1 },
    { id: 'live-log', status: 'ok', note: null, count: 1 },
    { id: 'rum', status: 'ok', note: null, count: 1 },
    { id: 'health', status: 'ok', note: null, count: 1 },
    { id: 'security', status: 'needs-token', note: 'token Access assente: nessun evento di sicurezza letto', count: 0 },
    { id: 'sentry-kioskly', status: 'unreadable', note: 'DSN del progetto assente nel vault', count: 0 },
  ];

  return {
    schema: 1,
    generatedAt: new Date(now).toISOString(),
    products: ['jarvis', 'lavoraunbot', 'agora', 'spaghettienglish', 'kioskly'],
    events,
    byProduct,
    providers,
    unreadable: ['sentry: progetto kioskly non leggibile (DSN assente nel vault)'],
    totals: {
      events: events.length,
      errors: events.filter((e) => e.kind === 'error').length,
      fatal: events.filter((e) => e.severity === 'fatal').length,
      open: events.filter((e) => e.status === 'open').length,
    },
  };
}

// Sezione PRONTA per il render: la usa il client quando lo snapshot vero non c'e'. `demo: true` e'
// il segnale che la card deve dichiarare "dati di esempio" (e la salute resta `non so`).
export function sampleBugSection(nowMs) {
  return {
    id: 'bugMonitor',
    title: 'Bug Monitor',
    source: 'fixture (dati di esempio)',
    status: 'unavailable',
    reason: 'dati di esempio: il collettore non ha ancora scritto .genome/bug-monitor/snapshot.json',
    demo: true,
    updatedAt: new Date(Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now()).toISOString(),
    data: { ...buildSampleBugSnapshot(nowMs), sample: true },
  };
}

// Inietta il campione SOLO quando la sezione manca davvero (mai sopra un errore vero del collettore).
// Il collettore segnala "non ha ancora scritto nulla" con `absent: true` (segnale macchina): in quel
// caso il campione e' ammesso, perche' non c'e' nessun dato da sostituire. Un file illeggibile NON ha
// il flag e resta visibile con il suo motivo.
export function withSampleBugSection(snapshot, nowMs) {
  const snap = snapshot && typeof snapshot === 'object' ? snapshot : {};
  const list = Array.isArray(snap.sections) ? snap.sections : [];
  const found = list.find((s) => s && s.id === 'bugMonitor');
  if (found && found.absent !== true) return snap;
  const rest = list.filter((s) => !s || s.id !== 'bugMonitor');
  return { ...snap, sections: [...rest, sampleBugSection(nowMs)] };
}
