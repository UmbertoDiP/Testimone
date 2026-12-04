# Testimone — cloud (Worker API + pannello admin)

Questa cartella contiene il lato cloud del prodotto **Testimone** (repo Android `ShiftRecorder`):
un Worker Cloudflare che espone i dati di servizio e un pannello statico che li mostra. Il codice
Android dell'app **non e' stato toccato**.

```
cloud/
  worker/
    src/index.js              API: /api/health, /api/stats, /api/accounts, /api/backups, /api/state
    migrations/0001_init.sql  schema D1 (accounts, backups, versions, incidents)
    wrangler.toml             binding D1/R2 SEGNAPOSTO + comandi per crearli
    test/api.test.mjs         11 test (node --test)
  admin/
    index.html  app.js  styles.css  favicon.svg  serve.mjs
    shared/                   mappa + motore + fixture (ex dashboard Genoma, adattati)
      sections.mjs            MAPPA di Testimone (5 tab, 9 sezioni)
      render.mjs  health.mjs  tabs.mjs  chrome.mjs  theme.mjs  format.mjs  icons.mjs  …
      fixture.mjs             dati di ESEMPIO dichiarati
      engine.test.mjs         11 test sul motore (node --test)
```

---

## 1. Cosa e' stato copiato, da dove

Regola 28 (ladro-first): il pannello **non e' stato scritto da zero**. La sorgente unica e' la dashboard
admin del Genoma (indicata dall'owner come «il migliore, uno solo»). Gli altri progetti (ClearCvApp,
LavoraUnBot, JarvisInterviews) **non sono stati usati**: non mancava nessun pezzo che la dashboard Genoma
non avesse gia' (motore a mappa, salute dichiarativa, tab, tema, responsive, tabelle).

| Sorgente (path assoluto) | Destinazione | Cosa |
|---|---|---|
| `dashboard-web/shared/render.mjs` (Genoma) | `cloud\admin\shared\render.mjs` | motore mappa→HTML (2823 righe) |
| `…\dashboard-web\shared\health.mjs` | `cloud\admin\shared\health.mjs` | motore di salute dichiarativa + staleness (252 righe, **invariato**) |
| `…\dashboard-web\shared\format.mjs` | `cloud\admin\shared\format.mjs` | num/età/ora (40 righe, **invariato**) |
| `…\dashboard-web\shared\icons.mjs` | `cloud\admin\shared\icons.mjs` | icone **lucide** inline (118 righe, **invariato**) |
| `…\dashboard-web\shared\tabs.mjs` | `cloud\admin\shared\tabs.mjs` | tab engine (adattato, vedi §2) |
| `…\dashboard-web\shared\theme.mjs` | `cloud\admin\shared\theme.mjs` | token tema + contrasto AA (adattato: `THEME_KEY`) |
| `…\dashboard-web\shared\chrome.mjs` | `cloud\admin\shared\chrome.mjs` | impalcatura header/tab/footer (adattata: brand, no cam) |
| `…\dashboard-web\shared\sections.mjs` | `cloud\admin\shared\sections.mjs` | **forma** della mappa (contenuto riscritto per Testimone) |
| `…\dashboard-web\app.js` | `cloud\admin\app.js` | shell client (ridotta alle parti utili) |
| `…\dashboard-web\styles.css` | `cloud\admin\styles.css` | foglio unico, token light/dark, responsive |
| `…\dashboard-web\index.html` | `cloud\admin\index.html` | documento (adattato: titolo/brand/OG rimossi) |

Copiati **invariati** come dipendenze del motore (non usati dalla mappa di Testimone, ma importati da
`render.mjs`): `bug-monitor.mjs`, `governance.mjs`, `audience.mjs`, `state.mjs`, `document.mjs`,
`markets.mjs`, `privacy.mjs`, `gate-commands.mjs`, `autofix-filter.mjs`, `bug-fixture.mjs`,
`layout`-helper vari. Tenerli evita di ritagliare il motore: una sezione futura puo' riusarli.

### Cosa NON e' stato copiato (dichiarato)

- `…\dashboard-web\functions\api\state.js` e `functions\api\gate.js`: sono **Pages Functions** che leggono
  uno snapshot **KV**. Testimone non ha KV: i dati sono in **D1** e i backup in **R2**, letti dal Worker.
  Copiarli avrebbe creato un secondo endpoint che risponde 503 per sempre. Il loro ruolo e' svolto da
  `cloud\worker\src\index.js` (`/api/state`).
- La tab "Oggi" (coda di lavoro con cam/sblocchi/autofix) e la tab "Cam": non esistono in Testimone. Il
  codice resta dentro `render.mjs` copiato **non usato**, ma `renderPage` non lo chiama piu'.

Licenze: tutto il codice copiato e' **nostro** (RMY_GENOME). I path delle icone provengono da
**lucide** (licenza **ISC**, https://lucide.dev): nessun'altra libreria, nessun SVG disegnato a mano.

---

## 2. Cosa e' stato adattato (e perche')

1. **Mappa riscritta** (`shared/sections.mjs`): 5 tab (Panoramica, Account, Backup, Versioni, Incidenti),
   9 sezioni, 6 KPI, regole di salute dichiarative. Ogni sezione dichiara `source` (endpoint/tabella) e
   `labels` (etichette italiane delle colonne). Aggiungere una sezione = **una voce di mappa**.
2. **`renderPage` reso generico**: via il ramo `defaultTab`→`renderTodayHtml` e il ramo `'cam'` di Genoma.
   Ogni tab rende soltanto le proprie sezioni.
3. **Onesta' sui dati di esempio**: una sezione con `demo: true` viene forzata a `unknown` con motivo
   (sia nella card sia nel conteggio di pagina) e mostra il banner «dati di esempio». I numerini delle tab
   si spengono (`opts.counts === false`). Nessuna card verde su una fixture.
4. **`bodyGeneric` con etichette**: usa `def.labels` della mappa (header delle colonne e chip in italiano).
5. **`tabCounts` senza id cablati**: la mappa dichiara `count` (chiave di `summary`) oppure
   `countFrom: {section, path}`. Nella dashboard Genoma c'erano cinque id scritti a mano nel motore.
6. **`app.js` riscritto al minimo utile**: refresh, tab, tema, menu (chiuso toccando fuori/Escape),
   copia negli appunti, ordinamento tabelle. Niente cam, gate, autofix, bug monitor, filtri di prodotto.
   **Fallback dichiarato**: se `/api/state` non risponde (file aperto dal disco, Worker non pubblicato,
   503) il pannello mostra la fixture **e lo scrive nel banner**.
7. **`chrome.mjs`**: brand `TESTIMONE`, rimosso il tasto «Cam / Sblocchi», footer dedicato.
8. **`theme.mjs`**: `THEME_KEY = 'testimone-theme'` (nessuna collisione con la dashboard Genoma).

---

## 3. Il pannello in locale (dati di esempio dichiarati)

```powershell
node cloud/admin/serve.mjs 8814
# -> http://127.0.0.1:8814/
```

Il server e' minimo (zero dipendenze) e serve i `.mjs` con il MIME corretto: il `http.server` di Python
li manda come `text/plain` e il browser rifiuta i moduli.

Senza Worker il banner dice **DATI DI ESEMPIO** con il motivo (`API non disponibile: …`), la riga di
stato dice «dati di esempio, nessuna fonte viva» e ogni card riporta «dati di esempio: nessun valore
reale in questa card». Con il Worker pubblicato e l'accesso admin cablato, gli stessi elementi mostrano
i dati veri e la loro eta'.

Tema: `?theme=dark` / `?theme=light` oppure il tasto in header (scelta salvata). Deep-link per tab:
`?tab=account`, `?tab=backup`, `?tab=versioni`, `?tab=incidenti`. Tastiera: frecce/Home/End sulla tabbar.

---

## 4. Il Worker

### Contratto API

| Endpoint | Accesso | Risposta |
|---|---|---|
| `GET /api/health` | pubblico | `{ok, product, state: operativo\|degradato, versione, d1, r2, authState, now}` |
| `GET /api/stats` | pubblico (solo aggregati) | conteggi e byte da D1: account, backup, versioni, incidenti |
| `GET /api/accounts` | **admin** | righe account con **email mascherata** (`m***@e***.com`) |
| `GET /api/backups` | **admin** | metadati backup; `sha256` solo come prefisso; nessun ciphertext |
| `GET /api/state` | **admin** | snapshot completo per il pannello (`summary` + 9 `sections`) |
| `POST /api/versions` | **admin** | registra la versione servita: `{channel, version, build, publishedAt, minSupported}`. Idempotente su `(channel, version)`: 201 alla prima riga, 200 con `duplicate:true` se esiste gia'. |
| `GET /api/versions` | **admin** | ultime 50 versioni registrate (piu' recenti prima); serve alla verifica a 2 segnali del passo di release |

Fail-closed: binding assente → `502` con `reason`; gate admin non configurato → `501`; token assente →
`401`. Mai uno zero presentato come dato.

### Auth — punto di innesto DICHIARATO (non un finto controllo)

`verifyGoogleIdToken()` in `worker/src/index.js` **non verifica** e risponde `501 auth_not_wired`.
Non esiste nessun percorso che «sembra» verificare e lascia passare: finche' non e' cablata, `/api/accounts`,
`/api/backups` e `/api/state` rispondono 501 anche con un token valido. Cosa manca, in ordine:

1. leggere il JWKS da `https://www.googleapis.com/oauth2/v3/certs` (cache per `kid`);
2. verificare la firma **RS256** con `crypto.subtle.importKey`/`verify` (nessuna libreria JWT necessaria);
3. pretendere `aud === GOOGLE_CLIENT_ID`, `iss` Google, `exp`/`iat` validi;
4. autorizzare solo gli identificativi in `ADMIN_SUBS` (`SUB` opzionale via `ADMIN_EMAILS`);
5. restituire `{ok:true, subject, email}` (l'email serve al gate, non alla risposta).

L'admin e' **riconosciuto lato server**: nessuna email o nome nel bundle, nel pannello o nel codice
(regola 97). Riferimento di pattern (solo architetturale): `cloudflare/workers-jwt` (MIT), gia' nel
registro `taskforge_tracked_repos.json`.

### Binding e comandi

```powershell
cd cloud/worker

# D1 (poi incolla il database_id reale in wrangler.toml: oggi e' un PLACEHOLDER)
npx wrangler d1 create testimone
npx wrangler d1 execute testimone --local  --file migrations/0001_init.sql
npx wrangler d1 execute testimone --remote --file migrations/0001_init.sql
npx wrangler d1 execute testimone --local  --file migrations/0002_track.sql
npx wrangler d1 execute testimone --remote --file migrations/0002_track.sql
# R-897: indice unico (channel, version) per l'upsert idempotente di POST /api/versions
npx wrangler d1 execute testimone --local  --file migrations/0003_versions_unique.sql
npx wrangler d1 execute testimone --remote --file migrations/0003_versions_unique.sql

# R2 (ciphertext dei backup: il pannello non lo legge mai)
npx wrangler r2 bucket create testimone-backups

# segreti (mai nel repo, mai in wrangler.toml)
npx wrangler secret put GOOGLE_CLIENT_ID
npx wrangler secret put ADMIN_SUBS        # elenco `sub` separati da virgola

# locale
npx wrangler dev
```

`wrangler.toml` contiene un `database_id = "PLACEHOLDER-…"`: e' voluto, un id inventato farebbe fallire
il deploy con un errore chiaro invece di scrivere sul database sbagliato.

### Schema D1 (`migrations/0001_init.sql`)

`accounts` (id, provider, email, status, created_at, last_seen_at, deleted_at) ·
`backups` (id, account_id, created_at, bytes, cipher, sha256, r2_key, status, deleted_at) ·
`versions` (channel, version, build, published_at, min_supported) ·
`incidents` (code, severity, status, occurrences, first_seen_at, last_seen_at).
`status` usati dal codice: account `active|suspended`; backup `verified|unverified|failed`;
incidenti `open|fixing|closed` (chiusi = `closed`).

### Registrazione della versione servita (R-897)

La tabella `versions` non si scrive a mano: la popola il passo di release, che legge
`cloud/admin/version.json` (sorgente unica) e fa `POST /api/versions` sul Worker.

```powershell
# dopo il deploy del pannello (Pages) e del Worker
$env:TESTIMONE_ADMIN_TOKEN = (Get-Content "$env:TEMP\opencode\testimone-session.txt" -Raw).Trim()
node scripts/register-version.mjs            # POST + verifica GET (2 segnali)
node scripts/register-version.mjs --dry-run  # mostra il corpo, nessun POST
```

Idempotente su `(channel, version)`: rilanciarlo sulla stessa versione non crea duplicati. In CI lo
stesso script gira in `.github/workflows/release.yml` (step "Registra la versione servita") col secret
`TESTIMONE_ADMIN_TOKEN`; il token non si stampa mai. Il deploy del pannello Pages resta un passo a
parte (non e' in quel workflow): dopo quel deploy si lancia lo script da qui.

---

## 5. Privacy e sicurezza

- **Nessun dato personale nel pannello oltre il necessario**: le email degli account arrivano **sempre
  mascherate** dal Worker; il `sha256` e' troncato; i backup restano in R2 e il pannello vede solo metadati.
- **Nessun dato personale nei log**: il Worker non logga email; l'unico identificativo che circola e' il
  `sub` (usato dal gate, mai restituito).
- **Nessun nome/email del titolare** in codice, pannello o documentazione (regola 97): l'admin e' un elenco
  di `sub` in un secret.
- **Incidenti da sole fonti macchina** (regola 125): un testo scritto da una persona non apre un incidente.
- Il pannello ha `robots: noindex, nofollow`; la protezione vera e' il gate lato Worker (e, in produzione,
  Cloudflare Access davanti al dominio).

---

## 6. Verifica (eseguita, output reale)

```powershell
cd cloud
node --check admin/app.js        # OK
node --check worker/src/index.js # OK
node --test admin/shared/engine.test.mjs   # 11/11 pass
node --test worker/test/api.test.mjs       # 11/11 pass
```

Pannello verificato con browser reale (`cloud/admin/serve.mjs`, 2026-12-02):

| Larghezza | Tema | Overflow orizzontale | Tab | Card verdi sui dati finti |
|---|---|---|---|---|
| 1440 | light | no | 5 | 0 |
| 768 | dark | no | 5 | 0 |
| 390 | light/dark | no | 5 | 0 |

Su tutte le cinque tab: card presenti, banner «DATI DI ESEMPIO», stato di pagina `non so`
(0 ok, 0 attenzione, 0 critico, 9 non so), 6 KPI.

---

## 7. Cosa manca (elenco onesto)

1. **Verifica del token Google**: punto di innesto dichiarato (§4), risponde 501. Finche' manca, il
   pannello in produzione mostra la fixture (e lo dice).
2. **Deploy del pannello**: nessun `deploy-config.json`/progetto Pages creato qui. Due vie, da decidere
   con l'owner: (a) Pages project del prodotto + route `/api/*` verso il Worker; (b) Worker con asset
   statici. In entrambi i casi l'origine deve essere **una sola** (niente CORS aperto in produzione:
   oggi `access-control-allow-origin: *` e' comodo in sviluppo e va ristretto al dominio del pannello).
3. **Scrittura dei dati**: le API sono in **sola lettura**. L'ingest dei backup (client -> R2 + riga D1)
   e l'invio dei crash report non sono in questo perimetro.
4. **E2E in browser automatizzato**: eseguito a mano con Playwright MCP (misure in §6) ma non ancora
   versionato come test ripetibile; il candidato naturale e' un `@playwright/test` sul server locale.
5. **Rotazione/retention**: la policy di conservazione e' documentata nel contratto del prodotto
   (`docs/REQUISITI-MESSAGGI-CLOUD.md`) ma non c'e' un job che la applica (cancellazione ciphertext +
   anonimizzazione metadati).

---

## 8. Calendario (tab Calendario-first, 2026-12-03)

La vista principale e' una **calendar app mese** (`?tab=calendario`, default). I numeri delle celle
(chiamate, minuti, messaggi WhatsApp, media) si leggono dalla sezione `tracking` di `/api/state`
(D1 `track_daily`, aggregati, zero PII); il dettaglio giorno mostra gli aggregati e i backup
**ciphertext** del giorno (R2, il pannello non decifra: zero-knowledge).

- Componente rubato (thief-first): **`lukeed/calendarize`** (MIT, 202 v1.1.1, `src/index.js`) per la
  sola matrice del mese, vendorizzato in `cloud/admin/vendor/calendar/` (`calendarize.mjs` + `LICENSE`).
  FullCalendar/Schedule-X/TUI scartati per peso (120-500 KB) e perche' impongono un DOM proprio;
  cal.com scartato (AGPL), Bryntum (commerciale), react-big-calendar (React).
- Motore puro: `cloud/admin/shared/calendar.mjs` (`buildMonth`, `shiftMonth`, `weekRange`/`monthRange`/
  `yearRange`, `rangeFor`, `dayDetail`). Render: `calendarDynamicHtml`/`calendarDataScript` in
  `cloud/admin/shared/render.mjs` (stessa funzione usata da `app.js` per navigare mese/giorno/filtri).
- **Export periodo**: `GET /api/export?from=YYYY-MM-DD&to=YYYY-MM-DD` (admin) -> ZIP *store* dei backup
  cifrati del periodo + `manifest.json` con SHA-256 e email mascherate. Implementazione:
  `cloud/worker/src/export.js` (`zipStore` + CRC32, zero dipendenze). Tetto dichiarato:
  `EXPORT_MAX_BYTES` (default 64 MB), gli eccessi risultano `skipped_over_limit` nel manifest.
- Gruppo (Lavoro/Famiglia/Amici + liberi): toolbar **predisposta e nascosta** (`data-cal-group hidden`)
  finche' il dato non esiste (ondata gruppi). SMS: filtro presente ma dichiarato non tracciato.

### Verifica

```powershell
cd cloud
node --test admin/shared/calendar.test.mjs   # 10/10
node --test admin/shared/engine.test.mjs     # 11/11
node --test worker/test/*.test.mjs           # 54/54 (incluso export)
```

Misure Playwright (8 combinazioni 360/390/768/1440 x light/dark): calendario presente, 31 celle,
4 badge sul giorno con dati, overflow X 0, tap target < 44 = 0, flottanti = 0, errori console = 0,
risposte 4xx/5xx = 0. Screenshot in `%TEMP%/opencode/falco-testimone/calendar-after/`.

---

## 9. Sito unificato (`cloud/site` + `scripts/build-site.mjs`)

Un unico progetto Cloudflare Pages (`testimone` -> `https://testimone.pages.dev/`) ospita:
- la **landing** e le pagine legali/informative alla radice `/` (sorgente `cloud/site`);
- il **pannello admin** invariato sotto `/app/` (copiato dal build da `cloud/admin`, escludendo file locali/test).

### Struttura e build

```powershell
# Costruzione e verifica del bundle statico in cloud/site-dist
node scripts/build-site.mjs
node scripts/build-site.mjs --check
node scripts/build-site.mjs --check --json

# Deploy su Cloudflare Pages (eseguito dal centralino dopo verifica)
npx wrangler pages deploy cloud/site-dist --project-name testimone --branch master

```-
**Localizzazione**: `cloud/site/i18n/it.json` e' la sorgente unica attiva; le lingue successive sono gestite esclusivamente dalla pipeline `@genoma/i18n` (`cloud/site/i18n/README.md`).

-
**Sicurezza e indicizzazione**: `_headers` applica una CSP unica valida sia per la landing sia per GSI/Worker su `/app/*`, piu' `X-Robots-Tag: noindex, nofollow` su `/app/*` (affiancato a `Disallow: /app/` in `robots.txt`).

-
**Recensioni**: predisposte via `window.TESTIMONE_REVIEWS` in `js/chrome.js`, assenti dal DOM finche' il conteggio resta 0.
