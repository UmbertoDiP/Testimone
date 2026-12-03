# Requisiti — messaggi (WhatsApp/SMS), metadati chiamata e cloud

Data: 2026-12-02. Decisioni prese dall'owner in chat (le quattro risposte del 2 dicembre).

## Perimetro

1. **Cloud**: accesso con Google, backup **cifrato** e **opt-in**. Senza consenso esplicito l'app resta
   senza permesso di rete. L'admin e' riconosciuto **lato server** tramite un elenco in un segreto del
   Worker: l'email del titolare non compare nel bundle, nei log o nei file (regola 97).
2. **WhatsApp**: le conversazioni si acquisiscono **solo** importando l'esportazione che WhatsApp produce
   (Esporta chat). Nessuna cattura dal vivo: i messaggi sono cifrati end-to-end e chiusi nel sandbox
   dell'app, e un'acquisizione occulta di conversazioni di terzi sarebbe intercettazione.
3. **SMS**: import **opt-in**, solo dai contatti scelti, salvati **solo sul telefono** (salvo il backup
   cifrato se l'utente lo attiva).
4. **Metadati chiamata**: tipo (in entrata/uscita/persa), SIM, account telefonico, durata, segmenti,
   hash — tutto ciò che Android espone alla app.

## Modello dati (Room v4)

- `recordings`: nuove colonne `callType`, `simSlot`, `phoneAccount`, `metadataJson`. Migrazione
  additiva, nessuna riga persa, nessuna migrazione distruttiva.
- `messages`: `kind` (WHATSAPP|SMS), `threadKey`, `threadTitle`, `sender`, `outgoing`, `body`, `media`,
  `system`, `sentAtEpochMs`, `importId`, `labels`.
- `import_batches`: nome del file, SHA-256 del file importato, dimensione, numero di voci, data.
  L'impronta dell'esportazione e' la prova che il testo importato è quello consegnato da WhatsApp.

## Import WhatsApp (puro, testabile su JVM)

- Formati: `[gg/mm/aa, hh:mm:ss] Nome: testo` (iOS) e `gg/mm/aa, hh:mm - Nome: testo` (Android) con
  separatori `/`, `.`, `-` e secondi opzionali.
- Ordine data: se un giorno e' > 12 la fila è `gg/mm`, se il mese è > 12 è `mm/gg`, altrimenti `gg/mm`.
- Messaggi di sistema (cifratura, "ha aggiunto", "ha cambiato l'oggetto") conservati come `system`.
- Media: `<Media omitted>`, `image/video/audio/sticker/document omitted`, `GIF omitted`.
- Nome chat dal file (`WhatsApp Chat with X`, `Chat WhatsApp con X`, `WhatsApp-Chat mit X`, ...).
  Per le chat 1:1 i messaggi di X sono in entrata, gli altri in uscita; nei gruppi non si inventa il
  mittente: restano in entrata con il nome scritto da WhatsApp.
- ZIP: si legge il primo `.txt` dentro l'archivio.

## Esportazione

Quando la selezione include messaggi, lo ZIP aggiunge `messages.csv`, `messages.json` e nel manifest
l'elenco dei batch importati con il loro SHA-256. Gli audio restano nella stessa struttura.

## Gate

- Unit: parser WhatsApp (formati, date ambigue, sistema, media, zip), raggruppamento messaggi.
- Strumentati: migrazione 3→4 su vault esistente, import di un file reale, export con messaggi.
- Dispositivo: installazione **sopra** la 0.6.2 (migrazione reale) e verifica che le registrazioni
  precedenti restino leggibili.

## Cloud (seconda fase)

- Worker `testimone-api` su Cloudflare (D1 per gli account, R2 per i backup).
- Login Android con Credential Manager + Google ID token; il Worker verifica firma, audience e scadenza.
- Backup: il client cifra con AES-GCM e una chiave derivata dal token + sale locale; il server conserva
  solo ciphertext. L'admin è un elenco in `ADMIN_EMAILS` nei segreti del Worker.
- La landing e l'informativa privacy vengono aggiornate **prima** del rilascio che introduce la rete.

## Aggiornamento 2026-12-03 — monitoraggio totale, cloud giornaliero, monete, gruppi

Decisioni owner (R-888/R-889, chat madre):

1. **Nessuna chiamata in uscita, mai** (regola permanente 191). La prova si fa solo con una chiamata
   **in entrata**: l'umano chiama il Nothing e risponde sul Nothing.
2. **Registrazione totale in entrata**: tutti i contatti + numeri sconosciuti, anonimi, VoIP e SIM.
   Selezione verificata il 3 dic: 301 contatti + sconosciuti, turno in corso, checklist 7/7.
3. **WhatsApp tutto**, in due modi: import progressivo oppure immediato consumando **monete virtuali**
   in base ai messaggi stimati; poi l'utente compra le monete. L'admin ha monete infinite ed e' un
   utente del prodotto, senza accesso ai dati di altri utenti.
4. **Retention**: audio **30 giorni** (scelta owner 3 dic), metadati **12 mesi**. Il cloud conserva solo ciphertext; la
   decifratura avviene nel browser dell'utente dopo login Google.
5. **Gruppi lavoro/famiglia/amici**: proposta automatica **locale** (euristiche su nome chat,
   frequenza, parole chiave, gruppi WhatsApp) + conferma una tantum. Nessun dato a Gemini/fabbro/
   Sentry o terze parti: il fabbro scrive il codice, non vede i dati.
6. **Cloud**: pannello web sul dominio dev ufficiale di Testimone, integrato per l'utente; copiato
   dai moduli Genoma (`@genoma/auth`, dashboard, Worker `testimone-api`). Admin = utente.
7. **Monete**: modello copiato da Jarvis (`creditsModel` + wallet/ledger D1), chiave Stripe dedicata a
   Testimone, `402 Out of credits` + modale, nessun addebito reale senza PIN.

Integrazione decisa (R-890): tutti i moduli Genoma applicabili (`@genoma/auth`, `@genoma/sentry-config`
+ `@genoma/error-tracker`, `@genoma/alerts`, `@genoma/ui`, `@genoma/ram`, pattern dashboard), due
superfici (pannello utente + dashboard 8810), Sentry Android nativo, app locale senza login e cloud
opzionale, Stripe Testimone in test mode ora e live solo con PIN. Monete: port del comportamento Jarvis
(`creditsModel`/`newWallet`, gate 402/403) in Kotlin/Room, task **#1590** in coda.

Design completo e roadmap F0-F7:
`docs/superpowers/specs/2026-12-03-testimone-monitoraggio-totale-cloud-design.md`.

Dominio cloud scelto: `testimone.pages.dev`. Monete: 100=1,99 / 500=7,99 / 1500=19,99 EUR, 50
monete gratis alla registrazione, 1 moneta/1.000 messaggi + 1/10 min audio. Import WhatsApp: sia una
chat alla volta con coda, sia tutte le chat in un colpo. Digest alle 08:00 con notifica. Integrazione
dei moduli Genoma (auth, Sentry/error-tracker, alerts, UI, dashboard) senza riscrivere codice.

Domande ancora aperte (owner, una sola volta): dominio ufficiale; pacchetti monete; costo per 1.000
messaggi/10 min audio; omaggio iniziale; cosa fare dell'audio dopo 7 giorni; UX import (una chat alla
volta o tutte); orario del digest giornaliero.

---

## Stato implementazione — tracking totali cloud (R-895, 2026-12-03)

- **D1**: `track_daily` (owner_key, day, calls, calls_seconds, messages, media, last_event_ms)
  + `track_idempotency` (owner_key, idempotency_key). Migrazione `cloud/worker/migrations/0002_track.sql`
  additiva: nessuna tabella esistente toccata, zero PII.
- **Worker** (`testimone-api` 0.1.1): `POST /api/track` (auth account, upsert monotono con `MAX`,
  dedup su `idempotencyKey`) e `GET /api/track?from&to` (admin vede tutti gli owner, utente solo se
  stesso). `/api/state` espone la sezione `tracking` (ultimi 30 giorni) senza endpoint client nuovi.
- **App** (0.11.2): `CloudTrackWorker` (`CoroutineWorker`, 24h + run immediato all'avvio) legge SOLO
  aggregati dal vault (`COUNT(*)`/`SUM(durationMs)` per giorno, mai contenuti), usa la stessa sessione
  Bearer del backup, rispetta consenso opt-in. `idempotencyKey = "track:<ownerHash>:<day>:<calls>-<messages>"`.
- **Pannello** (0.1.3): sezione **Tracciamento** con chiamate, minuti, messaggi, media, ultimo evento
  e tabella per giorno; responsive 360/390/768/1440, light/dark, nessun elemento flottante interattivo.
- **Prova in produzione**: `/api/state` -> `{"calls":1,"minutes":1,"messages":4,"media":1}` (3 dic 2026,
  ultimo evento 15:33 UTC); backup D1 22 file / 0,5 MB. Test: Worker 38/38, vault 115/115, APK debug e
  release verdi. Commit `9e8471e`.
- **Nota**: la prova VOICE_CALL reale resta un gate umano (l'owner chiama il Nothing; nessuna chiamata
  in uscita, regola 191).

## Stato implementazione — versioni servite (R-897, 2026-12-03)

- **D1 `versions`** ora si popola alla release: `POST /api/versions` (admin-only, 401 anonimo, upsert
  idempotente su `(channel, version)` con indice unico `0003_versions_unique.sql`) + `GET /api/versions`;
  modulo `cloud/worker/src/versions.js`, rotta in `cloud/worker/src/index.js`, test 8 casi.
- **Release**: step in `.github/workflows/release.yml` dopo il deploy del pannello, token admin dal
  secret GitHub `TESTIMONE_ADMIN_TOKEN` (valore mai nel repo); CLI locale `scripts/register-version.mjs`
  (legge `cloud/admin/version.json`, POST + verifica GET = 2 segnali, `--dry-run` disponibile).
- **Prova dalla fonte reale (3 dic 2026)**: registrate `production 0.1.3 (build 103)` e
  `production 0.1.4 (build 104)`, `/api/state` -> versions.total=2; POST anonimo 401; secondo POST
  identico -> `duplicate:true` senza nuova riga. Worker 0.1.2, health ok.

## Stato implementazione — chiamata in entrata con turno fermo (R-888, 2026-12-03)

Il punto 2 dell'aggiornamento (monitoraggio totale sempre) non era rispettato col turno fermo.

| Verifica | Evidenza |
|---|---|
| Causa radice | `RecordingCoordinator.canAutoRecord()` richiedeva `shiftRunning`: `onSimPhase(OFFHOOK)` e `onVoipChanged(true)` non innestavano la cattura con il turno non avviato (misurato 3 dic 21:07: chiamata risposta, zero `begin` in logcat, registro fermo a 1 voce delle 15:33) |
| Fix | Decisione pura `CallCapturePolicy.canStart(engineIdle, pinUnlocked, hasActiveSession)` in `:service:shift` **senza** ingresso turno; `canAutoRecord()` delega. Condizioni invariate richieste da R-888: PIN sbloccato + motore `IDLE` + nessuna sessione attiva (una sessione libera in corso non si interrompe). `shiftRunning` resta solo per la sessione libera/ambientale |
| WhatsApp | Il listener notifiche serve al VoIP (chiamata), non all'import messaggi: `onVoipChanged(true)` passa dallo stesso gate, quindi ora registra anche con il turno fermo. L'import dei MESSAGGI resta il flusso di export dalla UI (`MessagesScreen` -> `importWhatsApp`), che non dipende dal turno |
| Osservabilita' | `onSimPhase` logga `ShiftCoordinator: chiamata in entrata non innestata: pin=... live=... attiva=...` quando la chiamata non si innesta; `begin()` logga sempre `begin kind=... start=...` |
| Test unit (JVM) | `:service:shift:testDebugUnitTest` -> `CallCapturePolicyTest` 5/5 (turno fermo registra, PIN bloccato, sessione attiva, policy esclusa, guardia sorgente). Guardia verificata RED reintroducendo `shiftRunning`, poi GREEN |
| Build | suite intera `testDebugUnitTest` = 28 suite / **162 test, 0 falliti** (di cui `:service:shift` 5 nuovi); `:app:assembleDebug` e `:app:assembleRelease` BUILD SUCCESSFUL |
| Release installata | `ShiftRecorder-0.11.3` `versionName=0.11.3` `versionCode=1103`, firmata SHA-1 `efbd…215e`, `adb -s 0014515BE000241 install -r` -> `Success` |
| Prova E2E (gate umano, R-191) | L'owner: app aperta sulla home ("Sessione libera") con PIN sbloccato, turno NON avviato; riceve una chiamata in ENTRATA da un altro telefono e risponde. Atteso in logcat `ShiftCoordinator: begin kind=SIM ... start=Started(engine=SHIZUKU_SHELL)` (o `STANDALONE` senza Shizuku) e una voce nuova nel registro |
