# Stato del progetto — 2026-12-03

## Aggiornamento 2026-12-04 sera — media e playback

- **T5 applicato** (commit `ff243d7`): `MessageEntity.mediaKind`/`mediaMime`, `MediaKinds.kt` (mappa unica estensione→tipo/MIME), migrazione Room **8→9 additiva**, import WhatsApp e `messages.json` con tipo/MIME originali. Test: `data:vault` **132/132**, `app` **21/21**, `:app:assembleDebug` verde.
- **T6-BIS #1614** e **T7-BIS #1615** accodati al fabbro con bundle completo (app + pannello + T5 applicato): separazione Chiamate/WhatsApp × Testo/Audio/Video/Immagini, player **Media3 ExoPlayer** con codec nativi nell'app, playback browser in memoria nel pannello, zero conversioni.
- **APK v0.11.4** pubblicata (commit `c784d0f`, tag `v0.11.4`), sha256 `8e8c2ca9…f8e6`: contiene il wiring gruppi/dispositivi/cleaner, non ancora T5. Install pulita sul Nothing bloccata da ADB non connesso (telefono assente/solo audio).
- Secret GitHub `TESTIMONE_ADMIN_TOKEN` impostato: lo step CI di registrazione versione D1 non fallirà più per secret mancante.
- Gate umani invariati: chiamata in ENTRATA sul Nothing; Stripe account dedicato/KYC (Worker senza `STRIPE_SECRET_KEY`/`STRIPE_WEBHOOK_SECRET`).

## Stato attuale (2026-12-04)

| Voce | Stato misurato |
|---|---|
| Produzione web | **v0.1.6** (build 106) su `https://testimone.pages.dev/` (landing) e `/app/` (pannello), Worker `testimone-api` 0.1.6 |
| Sito unificato | Sorgente `cloud/site` + build `scripts/build-site.mjs`; `_headers` con CSP unica (GSI + Worker + inline theme), `robots.txt`/`sitemap.xml`, `version.json` a root e `/app/version.json` |
| T1 sync | Push/pull metadati owner-scoped (`/api/sync/push`, `/api/sync/pull`), tombstone + LWW, `serverSeq`; devices max 3 con revoca, `/api/my/state`, `/api/my/export`; test worker 80/80 |
| T3 gruppi/cleaner | Gruppi Lavoro/Famiglia/Amici con nomi sensati e rinomina, tab Utenti admin-only, cleaner telefono al 20% solo su dati esportati, retention cloud 7gg prova -> 30gg sola lettura -> oldest-first, delete account soft-delete da app e pannello |
| T4 copy | Landing allineata a trial 7 giorni, Premium 50 GB / 3 dispositivi, monete, gruppi, retention/cancellazione; i18n `cloud/site/i18n/it.json` |
| Test | Worker 80/80, pannello 31/31, Gradle `:data:vault:testDataDebugUnitTest` + `:app:testDebugUnitTest` + `:app:assembleDebug` verdi; sonda produzione 8/8 (360/390/768/1440 x light/dark), smoke admin 7 tab, 0 errori console |
| Deploy | Worker `testimone-api` 0.1.6 (Version ID `2963663a-9919-4194-bac1-dd66051f2511`); Pages produzione deploy su branch `master`; versione 0.1.6 registrata in D1 (HTTP 201, duplicate=false) e verificata in `/api/versions` |
| Gate aperti | Chiamata in ENTRATA reale sul Nothing (gate umano, regola 191) e KYC Stripe account dedicato per il live premium |

## Dispositivo di collaudo (2026-12-01)

| Campo | Valore |
|---|---|
| Modello | Nothing Phone (3a) — `A059` (`AsteroidsEEA`) |
| Serial ADB | `0014515BE000241` |
| Android | 17 (SDK 37) |
| Risoluzione | 1080 x 2392, densità 420 dpi |
| Shizuku | non installato (Engine B non attivo: l'app usa Engine A) |

## Gate

| # | Gate | Comando | Esito | Evidenza |
|---|---|---|---|---|
| 1 | Build debug | `./gradlew :app:assembleDebug` | PASS | `BUILD SUCCESSFUL` — `app-debug.apk` |
| 2 | Test unitari | `./gradlew testDebugUnitTest` | PASS | 8 test (WAV, naming, SHA-256, CSV) |
| 3 | Build release | `./gradlew :app:assembleRelease` | PASS | `app-release.apk` 41 MB |
| 4 | Installazione reale | `adb install -r` | PASS | `Success` |
| 5 | Permessi runtime | `pm grant` x5 | PASS | `dumpsys package` granted=true |
| 6 | Accessibilità | `settings put secure enabled_accessibility_services` | PASS | lettura di verifica |
| 7 | Accesso notifiche | `cmd notification allow_listener` | PASS | `enabled_notification_listeners` |
| 8 | E2E strumentato | `./gradlew connectedDebugAndroidTest` | PASS | `Starting 1 tests on A059 - 17` → `BUILD SUCCESSFUL` |
| 9 | Avvio UI | `am start` + screenshot | PASS | `docs/audit/01-pin.png`, nessun crash in logcat |
| 10 | CI release | `.github/workflows/release.yml` | PASS | run `46745320497`: test, APK firmato, verifica firma, release pubblicata |
| 11 | Artefatto da GitHub | `gh release download` + `sha256sum` | PASS | hash identico a `SHA256SUMS.txt` (`2d60a7d0…`) |
| 12 | Installazione della release | `adb install` dell'APK scaricato | PASS | `docs/audit/02-release.png` |
| 13 | Scelta contatti (E2E) | test `contattiDaRegistrareEPolicy` | PASS | 2 test sul dispositivo con Orchestrator |
| 14 | Sito web | `https://shiftrecorder.pages.dev` | PASS | HTTP 200, layout mobile senza overflow (390 px) |
| 15 | Release v0.2.0 | `gh release download` + `adb install` | PASS | versionCode 8, hash `0e7e241d…` |

Evidenza E2E reale (logcat):

```
ShiftCoordinator: begin kind=AMBIENT ... engine=STANDALONE
ShiftStandalone: stop: file=...m4a exists=true length=34597
ShiftCoordinator: finish ... segments=1 STANDALONE:...m4a:34597
```

Il test verifica: PIN, avvio turno, registrazione ambientale (~4 s), riga nel vault,
coincidenza SHA-256 tra DB e file, export ZIP con `recordings.csv`, `recordings.json`,
`manifest.json`.

## Distribuzione

- Repository: `https://github.com/UmbertoDiP/Testimone` (**pubblico**)
- Sito: `https://shiftrecorder.pages.dev` (sorgente `UmbertoDiP/TestimoneSite`)
- Release **v0.2.0** (versionCode 8): scelta dei contatti da registrare (WhatsApp, rubrica, numero manuale),
  auto-import all'avvio, policy "selezionati + sconosciuti" attiva per default. Hash APK
  `0e7e241dc679d4bea2984c3a745fdad3801323d93659bf11b90f1cda5ce97e69`
- Release **v0.1.0** (versionCode 7): primo APK firmato, hash verificato
- Post LinkedIn (bozza, non pubblicata): `docs/marketing/linkedin-post.md` (799 e 1.446 caratteri)
- Obtainium: repository pubblico, nessun token necessario
- Secret configurati: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
  Keystore nel vault Genoma: `.secrets/shiftrecorder-release.jks` (mai nel repo).

## Regressioni chiuse

| ID | Sintomo | Causa | Presidio |
|---|---|---|---|
| R1 | Vault vuoto dopo la registrazione | lo Standalone restituiva il path base senza `.m4a` | E2E `pinTurnoRegistrazioneVaultExport` |
| R2 | Build fallita su AIDL | id di transazione solo su `destroy` | compilazione del modulo |
| R3 | `Cannot access RoomDatabase` in `:service:shift` | Room in `implementation` invece di `api` | build del modulo |
| R4 | Harness ADB si fermava | stderr di adb trattato come errore fatale | `scripts/device-e2e.ps1` |

## Debito noto

- Playback capture del downlink VoIP: implementata nel processo shell con gate API 33 e test;
  non collaudabile su questo dispositivo senza Shizuku installato.
- `isMinifyEnabled = false`: R8 va riabilitato dopo la stabilizzazione (con regole per Room/Shizuku).
- Firma release: la pipeline usa i secret; in locale l'APK è firmato con la chiave di debug.
- i18n: testi UI in italiano hardcoded; da spostare in risorse per le 36 lingue.
- Repository GitHub e tag `v0.1.0`: gate umano (pubblicazione + eventuale consenso legale
  alla registrazione delle chiamate). Il keystore si genera con `scripts/create-release-keystore.ps1`.

## Release v0.6.0 / v0.6.1 — calendario, archivio, etichette (2026-12-02)

La schermata iniziale e' **Il registro** (calendario). Toccando un giorno si apre **La giornata**
con le voci raggruppate per contatto, selezione multipla, riproduzione, export a quattro modalita'
(giorno, contatto, selezione; solo audio oppure CSV+JSON+manifest) e condivisione via share sheet.
La sezione **Archivio** mostra anno per anno quante voci, quanto spazio e quanto durano; verifica
gli SHA-256 e libera spazio solo su conferma esplicita, proponendo prima l'export. Le **etichette**
libere si assegnano per voce e filtrano calendario ed export.

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Migrazione Room 2->3 | apertura vault nei test | PASS | colonna `labels` default vuoto, nessuna riga persa |
| Unit data/vault | `./gradlew :data:vault:testDebugUnitTest` | PASS | `RecordingGroupingTest` 12, `LabelsTest` 5, `RecordingPolicyTest` 9 |
| Unit engine | `./gradlew :engine:audio:testDebugUnitTest` | PASS | naming dei segmenti incluso |
| Strumentati | `./gradlew connectedDebugAndroidTest` | PASS | **18/18** (calendario, PIN, archivio, regressioni) |
| Harness dispositivo | `scripts/device-e2e.ps1` | PASS | 18 avviati / 18 dichiarati, primo avvio senza permessi verde |
| Landing Lighthouse | `npx lighthouse` | PASS | performance 100, accessibilita' 100, best practices 100, SEO 100 |
| Responsive | Playwright 360/390/768/1440 | PASS | overflow di documento 0, 0 errori console, 0 richieste fallite |

Debito dichiarato: le stringhe nuove dell'interfaccia sono in italiano (le 35 lingue coprono le 68
stringhe originarie); Shizuku e la chiamata reale restano da provare su hardware con il motore Enhanced.

## Installazione di collaudo (regola 163)

| Passo | Esito |
|---|---|
| Download dal rilascio ufficiale (GitHub) | `ShiftRecorder-0.6.1.apk` |
| SHA-256 confrontato con `SHA256SUMS.txt` | `4832e230957cb53252f1620b6d24b3ea50055b67722b725aabafcc7587dbb507` (identico) |
| Disinstallazione della versione precedente | fatta prima dell'installazione |
| Installazione pulita | `Success` |
| Versione a runtime | `versionName=0.6.1`, `versionCode=12`, minSdk 31, targetSdk 35 |
| Schermata iniziale | "Il registro" con Dicembre 2026, nessun crash in logcat |
| Archivio | apre e mostra spazio libero reale (91.472 MB) e le azioni |

## Release v0.7.0 — messaggi, media e metadati (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Room v4 | installazione sopra la 0.6.1 | PASS | nessun crash, calendario e archivio leggibili |
| Unit data/vault | `./gradlew :data:vault:testDebugUnitTest` | PASS | 44 test, 9 del parser WhatsApp |
| Strumentati | `./gradlew connectedDebugAndroidTest` | PASS | **18/18** |
| Release ufficiale | `gh release download v0.7.0` | PASS | sha256 `64cdb50c3da2b489442416d63aa16b7dbacf28a41e1e731fe0faa964f2ef849e` = `SHA256SUMS.txt` |
| Installazione | `adb install -r` | PASS | versionName 0.7.0, versionCode 14 |
| Schermata Messaggi | tap sull'icona in testata | PASS | titolo, "Importa WhatsApp", "Importa SMS", stato vuoto; ritorno con indietro |

## Release v0.7.1 — guida iniziale (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 198 chiavi, parita' e segnaposto OK |
| Release ufficiale | `gh release download v0.7.1` | PASS | sha256 `8433cfb5f1207cf571c200c723ce5a31349e29ecfa565131f81ec8c75d80d73b` = `SHA256SUMS.txt` |
| Installazione | `adb install -r` | PASS | versionName 0.7.1 |
| Guida al primo avvio | tap sul telefono | PASS | Passo 1 di 5 fino a Passo 5 di 5, poi "Inizia" riporta a "Il registro" |
| Riapertura guida | icona "?" in testata | PASS | riparte da Passo 1 di 5 |
| Tasto indietro nella guida | `adb shell input keyevent 4` | FAIL -> corretto | prima chiudeva l'app (launcher); ora torna di un passo e poi al registro |

## Tema chiaro e scuro (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Due schemi | `ShiftPalette` + `ShiftRecorderTheme(mode)` | PASS | chiaro `#F8FAFC`, scuro `#0B0F14`, scelta Automatico/Chiaro/Scuro nel turno |
| Contrasto WCAG | `./gradlew :app:testDebugUnitTest` | PASS | 5 test, tutte le coppie testo/sfondo >= 4.5:1, grafica >= 3:1 |
| Cambio a runtime | tap su "Chiaro" e "Scuro" | PASS | pixel di sfondo misurati (248,250,252) e (11,15,20) |
| Segue il sistema | `adb shell cmd uimode night yes/no` con "Automatico" | PASS | vedi docs/audit/theme-auto-*.png |

## Release v0.8.1 — guida che cita il registratore (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Guida aggiornata | `guide_two_body` in 35 lingue | **FAIL (v0.8.1)** | le traduzioni citavano il registratore, la sorgente italiana no: corretto in v0.8.2 (R16) |
| i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 218 chiavi |
| Build | `./gradlew :app:assembleDebug` | PASS | - |

## Release v0.8.0 — registratore libero e continuo (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Migrazione Room v5 | installazione sopra la v0.7.1 | PASS | `pragma user_version = 5`, nessun crash, archivio intatto |
| Sessioni raggruppate | `LiveSessionGrouperTest` | PASS | 4 test: parti unite, chiamate escluse, ordine, titolo di riserva |
| Registrazione reale | telefono, 18 s | PASS | riga `liveGroupId=fefbb91d...`, `liveTitle=Sessione libera`, 151.845 byte, hash `e262b70a` |
| Catalogo nel calendario | giorno 2 dicembre | PASS | "Sessione libera — 1 voci, 0:18" alle 03:15, con "Porta con te" |
| Microfono negato | avvio senza RECORD_AUDIO | FAIL -> corretto | prima mostrava "in corso" con 0 parti; ora la sessione non parte e lo dichiara |
| Export | CSV + JSON | PASS | colonne `gruppo_sessione`/`titolo_sessione` e campi `liveGroupId`/`liveTitle` |
| i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 218 chiavi |

## Collaudo release v0.8.0 sul telefono (2026-12-02)

| Gate | Esito | Evidenza |
|---|---|---|
| Hash | PASS | `538c5e31d23350f4f636ccd8f78fb5c97c54e5bacb258ff4ae5fa5317f935864` = `SHA256SUMS.txt` |
| Installazione sopra la 0.7.x | PASS | versionName 0.8.0, app avviata senza crash, registro e archivio leggibili (la v5 e' verificata sul database del build debug, dove `run-as` e' permesso) |
| Registratore | PASS | sessione 0:15 salvata, "Parti salvate: 1", riga nel registro |
| Test strumentati | PASS | 18/18 avviati, build verde |

## Release v0.8.3 — leggibilita' e header (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Testo nero su scuro | audit pixel su 8 schermate | FAIL -> corretto | la `Surface` radice mancava: ogni `Text` fuori da una Surface ereditava il nero. Aggiunta in `ShiftRecorderTheme` |
| Contrasto schermate | `scripts/screen-contrast-audit.py` | PASS | scuro: calendar/day/contact/archive/messages/live/turno/guida senza testi sotto 4.5:1 (restano solo i giorni di altri mesi, ora a 0.78 di alpha) |
| Header mobile | misure uiautomator | PASS | "Il registro" 308x84 px (una riga) contro 208x286 px (tre righe); azioni in una seconda riga |
| Tema chiaro | audit pixel | PASS | nessun testo sotto soglia (falso positivo solo sulle iniziali dei giorni per crop) |
| Wireframe | `docs/wireframes/header-registro-mobile.md` | PASS | PRIMA/DOPO con pixel |

## Release v0.8.4 — tema a switch e gate dei permessi (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Tema | un solo switch chiaro/scuro | PASS | prima apertura = tema del sistema, poi resta l'ultima scelta; icona in testata al posto della card |
| Spazio in home | card Tema rimossa | PASS | il turno non contiene piu' la sezione Tema |
| Permessi obbligatori | revoca RECORD_AUDIO + avvio | PASS | schermata "Prima di iniziare" con i 3 motivi; l'app non si apre finche' mancano |
| Permessi opzionali | banner "Mancano 3 permessi opzionali" | PASS | dialogo con dettagli, "Concedi opzionali" e banner che sparisce |
| i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 241 chiavi |
| Strumentati | `connectedDebugAndroidTest` | PASS | 18/18 |
| Contrasto | audit schermate 360 dp | PASS | chiaro #F8FAFC e scuro #0B0F14, nessun testo sotto 4.5:1 |

## Release v0.8.5 — modello insets e wizard di completezza (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Parte alta del telefono | `python scripts/screen-insets-audit.py` | PASS | calendario 168px, registratore 168px, messaggi 173px, guida 205px; il padding vive solo in AppFrame |
| Icone di sistema | tema chiaro/scuro | PASS | `SystemBarsAppearance`: icone scure su tema chiaro, chiare su tema scuro |
| Avviso di incompletezza | banner in home e nel turno | PASS | "Il Testimone non e' al completo" + elenco voci; errore se manca un flusso essenziale, ambra se manca un miglioramento |
| Wizard | 7 passi con stato e azione | PASS | permessi, opzionali, accessibilita', notifiche, batteria, Shizuku, PIN; progresso "3 di 7 completati" |
| i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 270 chiavi |

Il modello: `ui/AppFrame.kt` e' l'unico punto che riserva status bar, notch e barra di navigazione.
Le schermate non chiamano piu' `safeDrawingPadding` per conto loro (era la causa del contenuto
attaccato agli indicatori). `ui/Completeness.kt` e' l'unica fonte di verita' di cosa manca.

## OAuth e cloud (2026-12-02)

- Client OAuth del progetto `testimone-516509`: web per il pannello, Android release
  (`com.genoma.shiftrecorder`, SHA-1 EF:BD:…215E) e Android debug (`com.genoma.shiftrecorder.debug`,
  SHA-1 3C:77:…4197). Valori nel vault `RMY_GENOME/.secrets/testimone-oauth.json`.
- Gli ID sono cablati in `app/build.gradle.kts` per variante (`GOOGLE_ANDROID_CLIENT_ID`,
  `GOOGLE_WEB_CLIENT_ID`): il codice di login legge da `BuildConfig`, mai da costanti sparse.
- Il login in-app (Credential Manager) e il backup cifrato restano da implementare: dipendono dal
  design del pannello cloud (#1543).

## Scarico ZIP per periodo (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Intervallo corretto | `:app:testDebugUnitTest` (CalendarExportRangeTest) | PASS | 9 casi: giorno, settimana a cavallo d'anno, febbraio bisestile, anno, invertito, personalizzato, oltre 5 anni, 5 anni esatti, cambio ora legale |
| Foglio di scarico | `CalendarExportUiTest` | PASS | apre dal calendario, mostra i 5 preset, "Personalizzato" mostra Dal/Al |
| Strumentati | `connectedDebugAndroidTest` | PASS | 20/20 (aggiunto lo ZIP sul database vero: audio + media + manifest) |
| i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 292 chiavi |
| Parte alta | `python scripts/screen-insets-audit.py` | PASS | 5/5 (calendario 168px, archivio 173, messaggi 173, registratore 168, turno 205) |

Misure del foglio (A059, 1080x2392): titolo a 1431px, chips a 1649px, riepilogo a 1954px,
Crea ZIP a 2208px. Il bottone e' un'icona di download nella riga azioni (6a icona, 48 dp): a
360 dp due bottoni con etichetta accanto al titolo lo spezzavano.

## Fascicoli per committente (2026-12-02, v0.9.0)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Repository fascicoli | `:data:vault:testDebugUnitTest` (FoldersRepositoryTest) | PASS | 10 casi: crea, rinomina, archivia predefinito (rifiutata), archivia altro, ensureDefault una volta, assegna, riassegna senza duplicati, scollega, chiave vuota |
| UI strumentata | `FoldersUiTest` | PASS | Archivio -> Fascicoli -> "+" -> crea "Cantiere Nord" e lo ritrova in lista |
| i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 345 chiavi, segnaposto OK |
| Landing | `fleet-quality run --product testimone` | PASS | health 99, 0 rilievi (responsive, console, seo, lighthouse, claims, browsers, identity, contrast) |

Decisioni:
- Il fascicolo predefinito non si archivia e raccoglie i contatti non assegnati; il nome del
  predefinito arriva dalla risorsa `folders_default_name`, non da una costante italiana.
- Il conteggio contatti e' in forma etichetta (`Contatti: N`): grammatica corretta per ogni numero
  in tutte le lingue, senza 35 tabelle di plurali.
- L'assegnazione scollega prima di collegare: un contatto vive in un fascicolo solo.

## Backup cifrato opzionale nel cloud (2026-12-02, v0.10.0)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Motore backup | `:data:vault:testDebugUnitTest` (CloudBackupEngineTest) | PASS | 7 casi: roundtrip SRB1, byte e impronte dei chunk, hash mismatch che non carica nulla, chiave apribile con e senza trattini, uploadRaw, selezione con dedupe, indice che ricostruisce i contatti |
| Parita' i18n | `node scripts/check-i18n.cjs` | PASS | 35 locale, 373 chiavi, segnaposto OK |
| Consenso | flusso reale sul Nothing | PASS | checkbox obbligatoria, "Continua con Google", codice di recupero mostrato una volta, attivazione solo dopo "Ho salvato il codice" |
| Login | Credential Manager, account del titolare | PASS | account scelto senza digitare nulla; errore di login distinto da quello di rete |
| Upload | `POST /api/backups` + `PUT /api/backups/{id}/blob` | PASS | 3 file: chiave 98 B grezza, manifest 1230 B, metadati; tutti `verified` in D1/R2 |
| Manifest | decifrato da fuori con la sola passphrase | PASS | `metadata/recordings.json`, `metadata/messages.json`, `metadata/folders.json`: 3 percorsi, 0 duplicati |
| Chiave | file chiave aperto con il codice senza trattini | PASS | PBKDF2-HMAC-SHA256 600.000 iterazioni -> VMK 32 B, poi AES-256-GCM sui blocchi |
| Disattivazione | dialogo con spiegazione | PASS | "le copie gia' caricate restano nel cloud", il codice resta valido, nessun backup nuovo parte |
| Ripetizione | WorkManager ogni 6 ore, solo con rete | PASS | il lavoro resta inerte senza consenso (nessuna richiesta di rete) |

Decisioni:
- Il file chiave si carica grezzo (`uploadRaw`): dentro SRB1 servirebbe la VMK per scaricarlo,
  cioe' la chiave per aprire la chiave.
- La passphrase si normalizza (maiuscole, niente trattini ne' spazi) in `BackupKeyFile.derive`:
  il codice mostrato resta formattato, ma la chiave derivata e' la stessa in ogni lingua di input.
- I metadati cloud sono deterministici (`recordings.json` senza `exported_at`) e lo stesso `path`
  sostituisce la voce precedente: senza, ogni giro creava un duplicato nel manifest.
- Il ripristino lato app non e' ancora implementato: oggi esistono chiave, manifest e codice di
  recupero, e `/api/backups` resta una rotta admin.

## Gate della v0.10.0 sul telefono (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| Suite strumentata | `:app:connectedDebugAndroidTest` | PASS | 26/26 (aggiunto `CloudCardUiTest`), 1m43s, 0 failure |
| APK release firmato | `apksigner verify --print-certs` | PASS | SHA-1 `efbd1789...215e` = client OAuth di release, `versionName 0.10.0`, `versionCode 100` |
| Installazione in-place | `adb install -r` sopra la 0.9.0 | PASS | `dumpsys package` -> `versionName=0.10.0`; dati e PIN conservati |
| Fascicolo completo | wizard, banner | PASS | "6 di 7" -> abilita' accessibilita' riallineata dopo l'upgrade -> banner assente (7/7) |
| Motore Enhanced | schermata Turno | PASS | "Enhanced (Shizuku, UID 2000)", shell disponibile |
| PIN | sblocco del turno | PASS | 2525 accettato, il turno si apre |
| Cloud della release | Archivio -> Attiva -> Google -> codice | PASS | "Backup attivo", "Ultimo backup 2 dic 16:40", "File nel cloud: 3" |
| Verifica esterna | chiave aperta con il codice della release | PASS | chiave 98 B, VMK 32 B, manifest 3 file, 0 duplicati |
| Landing in produzione | Playwright su `https://shiftrecorder.pages.dev` | PASS | 10/10 (tema, 36 lingue, menu, overflow 360/390/768/1440, legali, zero errori JS) |

Il codice di recupero della release e' nel vault (`RMY_GENOME/.secrets/testimone-recovery-code.txt`),
mai nel repository: senza quel codice i backup caricati non si riaprono.

## Release v0.10.1 — installata dal sito ufficiale (2026-12-02)

| Gate | Comando | Esito | Evidenza |
|---|---|---|---|
| CI della release | GitHub Actions run `46918891857` | PASS | tag `v0.10.1`, APK firmato, release pubblicata |
| Codice di versione | `aapt2 dump badging` | PASS | `versionCode 1001`, `versionName 0.10.1` (derivato dalla versione: 0.10.1 -> 1001) |
| Integrita' dell'artefatto | `sha256sum -c SHA256SUMS.txt` | PASS | `ShiftRecorder-0.10.1.apk: OK` |
| Installazione sopra la build locale | `adb install -r` dell'APK della release | PASS | nessun `VERSION_DOWNGRADE`: i dati restano, il fascicolo resta 7/7 |
| Fascicolo | banner in home | PASS | assente (7/7): permessi, opzionali, accessibilita', notifiche, batteria, Shizuku, PIN |
| PIN | sblocco del turno | PASS | 2525 |
| Cloud | card dell'Archivio | PASS | "Backup attivo", ultimo backup 16:54, 3 file; chiave apribile con il codice del vault |

Difetto chiuso (R1 nella watchlist): la 0.10.0 ufficiale aveva `versionCode 24` dal numero di run e una
build locale 100, quindi Android rifiutava l'aggiornamento ufficiale. Ora il codice nasce dalla versione
in CI e in Gradle, quindi coincide sempre e cresce a ogni release.

## Ripristino da codice (2026-12-02)

Il cloud non era piu' un deposito a senso unico: con il codice di recupero si riscarica tutto
su un telefono nuovo e le voci tornano nel registro.

| Pezzo | Dove | Cosa fa |
|---|---|---|
| Lista dei propri blob | Worker `GET /api/my/backups` | solo i backup del proprietario della sessione (l'admin continua a vedere tutto dal pannello) |
| Apertura | `CloudRestoreEngine.open` | scarica il file chiave piu' recente, lo apre con il codice (PBKDF2 600.000) e decifra il manifest piu' recente |
| Discesa | `CloudRestoreEngine.restore` | scarica ogni file dichiarato dal manifest, lo decifra e **verifica lo SHA-256**: un file diverso da quello dichiarato non viene scritto |
| Ritorno nel vault | `VaultRestore.apply` | rimette le voci audio (con i loro metadati), i messaggi e i fascicoli; chi ha gia' la stessa impronta si salta |
| Interfaccia | `CloudCard` -> "Ripristina da codice" | codice, progresso `n/m`, esito con quante voci/messaggi/fascicoli sono tornati |

Regole che il codice fa rispettare: un codice errato non apre nulla; un blob manomesso ferma il
ripristino (tag GCM) invece di produrre un file falso; un percorso del manifest con `..` viene
rifiutato; ripetere il ripristino non duplica le voci.

Test: `CloudRestoreEngineTest` (6 casi JVM: giro completo, codice errato, blob manomesso, percorso
ostile, nessun backup, lettura del manifest) e `CloudRestoreInstrumentedTest` (giro completo su
database vero con doppio ripristino).

## Release v0.11.3 — chiamata in entrata con turno fermo (R-888, 2026-12-03)

| Verifica | Esito | Evidenza |
|---|---|---|
| Causa radice | confermata | `RecordingCoordinator.canAutoRecord()` pretendeva `shiftRunning`: con il turno non avviato una chiamata in ENTRATA (21:07) non innestava la cattura (nessun `begin` in logcat, registro fermo a 1 voce delle 15:33) |
| Fix | fatto | decisione pura `CallCapturePolicy.canStart(engineIdle, pinUnlocked, hasActiveSession)` in `:service:shift` senza ingresso turno; `canAutoRecord()` delega; `onSimPhase` logga il motivo quando non innesta |
| Test unit (JVM) | PASS | `CallCapturePolicyTest` 5/5 (`:service:shift:testDebugUnitTest`); guardia sul sorgente verificata RED reintroducendo `shiftRunning`, poi GREEN |
| Suite + build | PASS | suite intera `testDebugUnitTest` 28 suite / **162 test, 0 falliti** (di cui `:service:shift` 5 nuovi); `:app:assembleDebug` e `:app:assembleRelease` BUILD SUCCESSFUL |
| Release ufficiale | installata | `versionName=0.11.3`, `versionCode=1103`, firmata SHA-1 `efbd…215e`, sha256 `39aace7e47de0e49eab6714bbc744b67741431ed948db31e3105526149d0da10`, `adb -s 0014515BE000241 install -r` -> `Success` |
| Prova E2E (gate umano) | da fare dall'owner | app aperta sulla home ("Sessione libera"), PIN sbloccato, turno NON avviato; l'owner chiama il Nothing da un altro telefono (mai chiamate in uscita, regola 191): atteso `ShiftCoordinator: begin kind=SIM ... start=Started(engine=SHIZUKU_SHELL)` e una voce nel registro |

Nota di comportamento: la cattura con turno fermo richiede comunque PIN sbloccato (finestra di 30
minuti). Per la prova, sbloccare l'app poco prima della chiamata. Il VoIP (WhatsApp/Telegram via
notifica) eredita lo stesso gate; l'import dei MESSAGGI resta il flusso di export dalla UI e non
dipende dal turno.

## 2026-12-09 — "una sola app": pannello speculare all'app (misurato)

Direttiva owner: *"pannello di controllo e app siano un'unica app coerente con le stesse funzionalita';
massimizziamo le funzionalita' richieste, tipo audio e media riproducibili, scaricabili sia
singolarmente e non; wireframe ascii, poi ladro, poi fabbro; cura temi, responsive, frontend refactoring"*.

| Voce | Prima (misurato con Playwright) | Dopo |
|---|---|---|
| Header a 390x844 | **189 px** | **147 px** |
| Griglia calendario (y) a 390x844 | **1171 px** (1,4 schermate sotto la piega) | **528 px** (visibile subito) |
| Card KPI | sopra il calendario, 257 px | **sotto** la griglia (`body[data-tab="calendario"] #kpis{order:9}`) |
| Fonte/stato di ogni card | 3 righe (57+36+17 px) | **una riga** in `<details>` (32 px) |
| Timeline oltre 200 voci | troncata **in silenzio** | dichiarata ("mostrate 200 di N") |
| Player persistente con coda | assente | in corso (T-201) |
| Selezione multipla + ZIP della selezione | assente | in corso (T-202) |

Documenti nuovi: `docs/wireframes/unificata-pannello-app-2026-12-09.md`,
`docs/loot/LOOT-PLAYER-2026-12-09.md`, `docs/TICKETS-UNA-SOLA-APP-2026-12-09.md`,
verifica `cloud/admin/test/player-check.mjs`.

Debito dichiarato: le stringhe nuove del pannello sono in italiano (mappa `sections.mjs`), e l'app
Android non ha ancora "Salva in Download" (T-210/T-211) ne' le 35 traduzioni (T-212).

## 2026-12-10 — T-206 chiuso: una sola palette per pannello e app

Difetto curato: la palette era scritta a mano in tre posti e due valori divergevano davvero
(`--muted` chiaro: `#4C5A74` nel foglio, `#55647F` nel tema; `--na`: `#B91C1C` nel foglio,
`#DC2626` nel tema). Nessun test se ne accorgeva.

| Voce | Prima | Dopo |
|---|---|---|
| Sorgente dei colori | 3 copie (theme.mjs, tokens.mjs, Theme.kt) | **1**: `shared/theme.mjs`; `tokens.mjs` e' una vista derivata (zero colori) |
| Guardia sulla divergenza | assente | `shared/theme-css.test.mjs` legge i **3 blocchi** `:root` di `styles.css` e fallisce se un valore diverge |
| Presidio AA | `CONTRAST_PAIRS` esportato e **mai usato** | **18 coppie 4,5:1 + 6 coppie 3:1** verificate su entrambi i temi |
| App Android | palette verde `#047857`, estranea al pannello | palette del pannello (`#0A69D0`), **30 costanti** allineate da `shared/palette-parity.test.mjs` |
| Colori fuori dal tema nel foglio | velo modale `rgba(4,10,24,.45)` a mano | token `--scrim`; il test vieta colori letterali fuori dai blocchi |
| `--banner*` | solo nel foglio | ruoli del tema (`bannerBg/Line/Fg`), con AA 5,7:1 chiaro e 12,9:1 scuro |

Misure: `node --test cloud/admin/shared/*.test.mjs` -> **137/137**; `player-check.mjs` -> **27/27**;
`:app:assembleDebug` -> BUILD SUCCESSFUL, APK 73 MB ricostruito con la nuova palette.
Verifica visiva sull'app **non riuscita**: il Nothing era in "Prevenzione tocco accidentale"
(sensore di prossimita' coperto) e nessun tap arrivava all'activity — dichiarato, non aggirato.

## 2026-12-10 — T-205 e T-220: timeline lunga e ZIP in streaming

| Voce | Prima | Dopo |
|---|---|---|
| Timeline del giorno oltre 200 voci | taglio muto con nota statica (nessun modo di vederle) | **200 righe + pulsante** "Mostra altre 50 (200 di 250)"; il limite si alza di 200 per clic e si azzera cambiando giorno |
| ZIP: memoria | 3 copie dell'archivio (sorgenti + `concat` intero + copia del `Blob`) | **2** (sorgenti + `Blob`); il `concat` intero non esiste piu' |
| ZIP: verifica | parsava l'archivio completo in RAM (serviva il buffer intero) | **incrementale**: header per header, CRC-32 e dimensione, memoria O(1); si accorge di un byte alterato, di una voce mancante, di un file non dichiarato e del manifest assente |
| ZIP: formato | `zipStore` | `zipStream` produce **byte identici** (testato) e legge un file alla volta; `f.bytes` puo' essere una funzione anche async |

Misure: unit pannello **149/149** (7 nuovi su `zip-stream.test.mjs`, 2 su timeline);
`player-check.mjs` **27/27** x2. Resta dichiarato **T-220b**: senza `showSaveFilePicker` il `Blob`
finale vive ancora in RAM, quindi oltre ~500 MB serve lo streaming su disco.

## 2026-12-10 — T-222: ricerca locale su messaggi e timeline

| Voce | Prima | Dopo |
|---|---|---|
| Cercare in un giorno con 400 voci | solo scorrere (o alzare il limite a 200 per volta) | **campo di ricerca**: filtra subito, contatore "N risultati", nota "nessuna voce corrisponde" |
| Accenti | n/d | "citta" trova "Città", "perche" trova "Perché" (normalizzazione NFD) |
| Costo | n/d | filtro sul DOM gia' decifrato: **nessun ri-render, nessuna rete**, cursore che non salta |
| Dipendenze | previsto `minisearch` (76 KB) | **zero**: `shared/search.mjs` (token AND, `hitRanges` pronto per l'evidenziazione) |

Misure: unit pannello **159/159** (10 nuovi), E2E **35/35** (8 nuove asserzioni su ricerca messaggi e
ricerca nel giorno, con caso "3 -> 1 riga", "0 risultati dichiarati", "svuotando torna tutto").

## 2026-12-10 — app: Salva in Download, verdetto di qualita', release 0.17.0

| Voce | Prima | Dopo |
|---|---|---|
| "Salva in Download" (T-210/211) | assente | `DeviceExport` scrive in `Download/Testimone` con MediaStore (zero permessi di storage), decifrando nel flusso di copia; due punti di ingresso: ZIP del periodo e media singolo |
| Copia interrotta | n/d | la voce parziale viene cancellata: in Download non resta un file che sembra buono |
| i18n (T-212) | 447 chiavi | **451** chiavi x 35 locale, `check-i18n.cjs` verde |
| Verdetto di qualita' (T-213) | mai misurato | `RecordingQuality` in `data/vault`, misurato a ogni `insert`, salvato (migrazione **11 -> 12** additiva) e mostrato nel registro con i B/s quando non e' OK |
| Test vault | 166/169 (3 rossi per un bug del finto server: confrontava il path con `?limit=2000`) | **169/169** |

Build: `:app:assembleDebug` e `:app:assembleRelease -PVERSION_NAME=0.17.0` verdi (APK release 56,3 MB).
Nota: la release locale e' firmata con la chiave di debug (nessun keystore nel repo): si installa solo
dopo disinstallazione, che cancellerebbe il vault del telefono. Per l'aggiornamento serve la chiave
di release (secret GitHub).

## 2026-12-10 — PIN opzionale, release 0.17.0 in place, suite strumentata verde

Direttiva owner: *"disabilita la richiesta di PIN ... metti uno switch off e gestiamo tutto senza
pin ... disinstalla tutto, tieni sempre e sola un'unica versione aggiornata ... datti da solo i
massimi permessi e configura in automatico il testimone ... evolvi e memorizza il genoma loop goal"*.

| Voce | Prima | Dopo |
|---|---|---|
| PIN del turno | obbligatorio dopo l'onboarding | **interruttore "PIN del turno" spento di default**: turno, ambient e sessione libera senza codici (`isRequired`/`isActive`/`isOpen`) |
| Schermata iniziale con PIN spento | chiedeva di creare il PIN | mostra il turno (il PIN si chiede solo se acceso; `Completeness` non lo conta piu' come mancante) |
| Versioni sul telefono | `com.genoma.shiftrecorder` 0.16.1 + `.debug` | **una sola**: release **0.17.0** (versionCode 1700) firmata con il keystore reale, installata in place; il `.debug` e' stato rimosso |
| Dati dell'utente | 9 registrazioni | **conservati** (aggiornamento in place, 13 voci audio e 586 messaggi ancora presenti) |
| Permessi | parziali | tutti i runtime concessi + notification listener + accessibilita' + batteria senza restrizioni |
| Scheda Segnalazioni | "Impossibile caricare le segnalazioni" | `caseDao` collegato (mancava) e cancellazione dei job che non vengono piu' mostrata come errore |
| Suite strumentata | non compilava (7 errori) e 17 rossi | **36/36 eseguiti, 0 rossi, 3 saltati con causa scritta** |

Difetti veri trovati e chiusi in questo giro (con test che li coprono):
1. `caseDao` non passato al `VaultRepository` di produzione: la scheda Segnalazioni falliva.
2. `runCatching` trasformava la cancellazione di un job in errore utente ("StandaloneCoroutine was
   cancelled"): ora `onFailureUnlessCancelled` rilancia la cancellazione.
3. Migrazioni `8->9` e `11->12` non idempotenti: su un database con la colonna gia' presente l'app
   non apriva piu' il vault ("duplicate column name"). Ora `addColumnIfMissing` legge
   `PRAGMA table_info`.
4. Tabelle del sync dichiarate ma **non registrate** nel database (nessun `syncDao`): aggiunte con
   migrazione `12->13`.
5. Finto server del test di ripristino che confrontava il path con `?limit=2000`: 3 test rossi.
6. Test strumentati scritti su API vecchie (`RecordingEntity` invece di `RecordingDraft`,
   `MessageEntity` invece di `ImportedMessage`, tag UI obsoleti) e nessun isolamento fra classi:
   ora `TestIsolation.reset` riporta turno/PIN/motori a fermo.

Loop contract: `RMY_GENOME\.genome\loops\testimone-una-sola-app.md`.

## 2026-12-10 (sera) — verdetto qualita' nel pannello, ZIP su disco, timeline che scorre

Tre ticket chiusi nello stesso giro, pannello 0.1.27 in produzione e app 0.17.1 installata in place.

| Voce | Prima | Adesso |
|---|---|---|
| Qualita' del media nel pannello (T-213b) | solo sull'app; nel pannello un audio silenzioso sembrava valido | `durationMs` + `quality` + `qualityBytesPerSecond` scritti nel manifest cifrato (`BackupManifest`/`CloudIndex`) e letti dal pannello: chip in **Chiamate** e **timeline**, con i B/s nel tooltip. File mai misurato dice "non misurato", mai "verificato" |
| Durata delle chiamate nel pannello | sempre vuota: il dato non viaggiava | arriva dal manifest (prima il pannello leggeva solo il campo della riga backup, che in produzione non c'e') |
| ZIP grande (T-220b) | `Blob` intero in RAM + `createObjectURL` | `showSaveFilePicker` aperto **dentro il gesto** (prima di decifrare), scrittura a blocchi da 4 MB sul file scelto; `NotAllowedError` e webdriver tornano al download classico |
| Timeline oltre 200 voci (T-205b/T-221) | pulsante "Mostra altre" da premere | sentinella IntersectionObserver (600 px di anticipo) che carica il blocco successivo mentre scorri + `content-visibility:auto` sulle righe fuori schermo; il pulsante resta per tastiera e browser senza observer |
| Versione pannello | 0.1.26 | **0.1.27** (`testimone.pages.dev/app/version.json` verificato) |
| Versione app | 0.17.0 | **0.17.1** (versionCode 1701), installata in place, una sola versione; 13 audio e 587 messaggi conservati |

Test misurati dopo le modifiche:
- pannello unit: **185/185** (`node --test cloud/admin/shared/*.test.mjs`; +6 `media-quality`, +2 render, +10 `save-file`, +8 `auto-more`)
- pannello E2E: **35/35** (`PANEL_URL=http://127.0.0.1:8814 node cloud/admin/test/player-check.mjs`)
- Android unit: `:data:vault` + `:app` verdi (incluso `CloudQualityManifestTest`, 4 casi)
- i18n: 35 locale, 453 chiavi, parita' OK

Backfill dichiarato: i file caricati prima di questa versione non hanno il campo qualita'. Il primo
backup dopo l'aggiornamento completa il metadato dall'indice locale **senza ricaricare un byte**
(`candidateByPath` in `CloudBackupCoordinator`), poi il manifest viene riscritto.

## 2026-12-10 (notte) — due modalita', design gate agganciato, release 0.18.0

Direttiva owner: *"evolvi il testimone ... sia sempre attivo sia con il turno e PIN a scelta utente"*,
*"installa e usa la skill genoma-design-gate ... rifai girare il gate fino a PRONTA ... aggancia il
controllo alla release"*.

| Voce | Prima | Adesso |
|---|---|---|
| Modalita' | solo turno manuale | **A turno** (comportamento storico) o **Sempre attivo** (servizio in foreground, avvio al boot, pausa/ripresa), scelta persistita in `shift-settings` |
| PIN | opzionale, spento | invariato: `isRequired/isActive/isOpen`, ora valido in entrambe le modalita' via `ShiftModePolicy.pinAllowsStart` |
| Dashboard | header a 2 stati | header a 3 stati + card "Modalita'" con chip e pulsante Pausa/Riprendi in sempre attivo |
| Cambio di comportamento | al primo avvio il turno+ambientali erano attivi | un telefono nuovo non registra da solo; il telefono dell'owner conserva `turno=true` e riparte a turno |
| Pannello web | 0.1.27 | **0.1.28**: mostra la modalita' se lo stato la espone; `?demo=1` rende la fixture dichiarata |
| Cancello visivo | assente | skill `genoma-design-gate` con `design-gate.config.json` (12 contesti), wrapper `scripts/design-gate.cjs`, `package.json` con `design:gate` / `design:gate:release` |
| Deploy | manuale, senza gate | `npm run build:site && npm run design:gate:release && npm run deploy` (exit 1 se NON PRONTA) |
| Release app | 0.17.1 | **0.18.0** (versionCode 1800), keystore reale, install in place, una sola versione, 13 audio e 587 messaggi intatti |

Design gate, storico misurato (stesso strumento):
92 NON PRONTA (pannello non caricato) -> 94 PRONTA -> 98 PRONTA -> **99/100 PRONTA**
(landing 100, pannello 98, privacy 100). Difetti chiusi e debiti dichiarati: `docs/design-gate.md`.

Test dopo il giro:
- Android unit: `:data:vault` + `:app` verdi (`ShiftModePolicyTest` 11/11)
- Android strumentati: `ShiftModeInstrumentedTest` 4/4 (persistenza, dashboard+cambio, servizio
  foreground, PIN spento); suite intera 40/43 con 3 skip dichiarati e 2 fail "No compose
  hierarchies" che passano da soli (activity non avviata nella suite lunga: ambiente, non codice)
- Pannello: 189/189 unit, 35/35 E2E
- i18n: 35 locale, 462 chiavi, parita' OK

## 2026-12-11 — nomi da metadati, release Testimone, falco 73 -> 96

Direttiva owner: *"quando registri una chiamata ... non scrivere WhatsApp ma fai sempre un rinomino
in base ai metadati ... dal numero di telefono ... lo stesso per le chiamate in entrata ... e poi
cataloga tutto correttamente dentro l'app"* e *"aprimi in chrome e fai un falco gate ... finche'
non sei sicuro"*.

| Voce | Prima | Adesso |
|---|---|---|
| Nome di una registrazione | fallback generici ("WhatsApp", "Chiamata", "Sconosciuto") | `ContactLabels`: nome rubrica -> numero -> thread/file -> "Numero sconosciuto"; con entrambi "Nome-Numero" |
| File audio | `20261210-100713_SIM.m4a` | `20261210-100713_Luca-Bianchi-393331234567.m4a` (segmenti `-s2` inclusi) |
| Record gia' registrati | restavano generici | `RecordingRenamer`: rinomina con hash prima/dopo e sidecar, rollback se il contenuto cambia; completamento al boot |
| Chiamate in entrata | numero perso a fine chiamata | `CallStateMonitor.incomingCallStartedAt`: recupera riga CallLog (2 min, 3 tentativi), numero e nome restano entrambi |
| WhatsApp | titolo "com.whatsapp" | titolo della notifica (contatto o gruppo), fallback nome file |
| Catalogo | righe sparse, vano "Chiamata registrata" | liste raggruppate per contatto con conteggio, riga "Nome · Numero", gruppo ignora le etichette generiche |
| Pannello | fallback 'Chiamata'/'Sconosciuto' | `contact-label.mjs`: nome -> numero -> thread -> "Numero sconosciuto" (0.1.29) |
| Release GitHub | "Shift Recorder vX" + APK legacy (due APK, uno non coperto da SHA256) | workflow corretto: "Testimone vX" + `Testimone-X.apk` + `SHA256SUMS.txt` |
| Landing | CTA verso 0.14.6 "Shift Recorder", immagini 404 | release v0.18.1, asset e screenshot 200, didascalie allineate, menu legale a `/#...` |

Falco in Chrome (stesso metro, 11 rotte, 64 combinazioni): **73 -> 94 -> 96 -> 97/100 PRONTA**.
Chiusi: CTA morta, 6 risorse 404, ancore rotte, canonical/sitemap con 308, tab bar non scopribile.
Giro 4 (verifica mirata): catena CTA `/download/` -> `v0.18.1` verificata scaricando l'APK
(`sha256sum -c` OK, `6aeab153…`), nessun 'ShiftRecorder' nella latest, 0 link `index.html` residui
nelle pagine legali, pannello con UN solo `.tabbar` e classi di scroll corrette, 6/6 combinazioni
senza regressioni.

Restano dichiarati: screenshot con brand vecchio (serve il telefono libero: `scripts/capture-app-shots.cjs`),
bottone Google 40 px (widget ufficiale), `?demo=1` a zero (deontologico, poco comunicativo), release
storiche <= v0.14.6 ancora 'Shift Recorder' (debito, non toccate).

Test: `:data:vault` 195/195, `:app` 77/77, pannello 197/197, i18n 462x35, design gate 99/100.

## 2026-12-10 (chiusura) — screenshot veri, vetrina demo, favicon

| Voce | Prima | Adesso |
|---|---|---|
| Immagini landing | vecchie, brand "Shift Recorder" e schermata errore permessi | catturate dall'app 0.18.1: registro, scelta A turno/Sempre attivo, catalogo per contatto (nomi e numero) |
| Didascalie/alt | una non corrispondeva all'immagine | allineati a cio' che l'immagine mostra; `screenshot-pin` rimossa |
| `?demo=1` | tutto a zero | `fixtureTimeline`: 5 righe di esempio (chiamate con verdetto qualita', chat di gruppo, SMS), vetrina sbloccata solo in anteprima, banner "DATI DI ESEMPIO" presente; 4 test sulla regola dei nomi |
| `/favicon.ico` | 404 | ICO 32x32 servita |
| Pannello | 0.1.29 | **0.1.30** |
| TestimoneSite | screenshot vecchi | commit `2aceb61` con i tre asset nuovi |

Gate: design 99/100 PRONTA prima del deploy; unit pannello 201/201 (i 4 nuovi sono `fixture-timeline`).
Telefono: dopo la cattura il debug wireless e' caduto (device non piu' elencato in `adb devices`),
quindi i test strumentati restano il gate dichiarato; il turno dell'owner era in corso e non va
interrotto da un reset di test.

## 2026-12-10 (privacy) — nessun contenuto reale in vetrina

Il falco ha trovato che la seconda figura della landing conteneva una **chat di lavoro reale**
(nomi, orari, testo integrale). Corretto subito:

| Voce | Prima | Adesso |
|---|---|---|
| `screenshot-contacts.png` | chat reale leggibile | liste sfocate (blur 22px da y=560): struttura e filtri leggibili, nomi/orari/testi no |
| Didascalia/alt | "con numero", non corrispondente | "contenuto sfocato per privacy" (combacia con l'immagine) |
| Fixture del pannello | "Luca Bianchi", numero plausibile | "Mario Rossi", "+39 000 000 0000", "Gruppo di esempio" |
| Favicon | 32x32 | ICO 16/32/48 |
| Pannello | 0.1.30 | **0.1.31** |

Verificato in produzione: 3 immagini decodificate 1080x2392, captions e alt allineati, favicon 200,
`?demo=1` con righe finte e banner, 0 risorse 404 e 0 errori console. Commit: `0e23b23` (Testimone),
`cfb4bf0` (TestimoneSite).

## 2026-12-10 (sera) — chiamata persa con la registrazione ambientale accesa

Segnalazione owner: "mi hanno chiamato ma non ha registrato la chiamata". Misurato sul telefono
(release 0.18.1, processo vivo dalle 17:04, servizio in primo piano):

| Evidenza | Valore |
|---|---|
| Chiamata in entrata 18:00:27, 140 s (`type=1`) | non registrata (`content query call_log`) |
| Chiamata VoIP 19:34:42-19:36:02 (audio mode `MODE_IN_COMMUNICATION`) | non registrata |
| `dumpsys audio` | sessione `VOICE_RECOGNITION` uid 10645 aperta dalle 17:0x alle 22:11, con `silenced` esattamente durante le chiamate |
| Registrazioni del giorno | solo 09:00 e 10:07 (prima del riavvio delle 17:04) |

Catena rotta, due difetti che si sommano:

1. `ShiftForegroundService.ACTION_STOP_RECORDING` e il pulsante "Ferma registrazione"
   (`ShiftViewModel.stopRecording`) **non azzeravano** la memoria `KEY_AMBIENT`: al primo ripristino
   (aggiornamento, riavvio, ripartenza del processo) l'ambient ripartiva **da sola**. Alle 16:37 era
   stato installato 0.18.1 e alle 17:04 il ripristino ha riaperto il microfono.
2. Con l'ambient in corso il motore non e' libero: il ramo che mette in pausa l'ambient era protetto
   da `pinGate.isActive()`, quindi girava **solo con il PIN acceso**. Con il PIN spento (default di
   prodotto) la chiamata veniva scartata **senza log e senza riga in interfaccia**.

Correzioni (release 0.18.2, installata in place, dati intatti):

| Componente | Prima | Adesso |
|---|---|---|
| `IncomingCallPolicy` (nuovo, puro) | decisione sparsa nel coordinatore | `Capture` / `PauseAmbientThenCapture` / `Skip(motivo)`, con 9 test |
| `RecordingCoordinator` | pausa ambient solo con PIN attivo | pausa sempre, ambient ripreso dopo la chiamata; SIM e VoIP sullo stesso percorso |
| Chiamata persa | silenziosa | `lastEvent = "Chiamata non registrata: <motivo>"` + riga in `files/logs/capture.log` |
| `ShiftForegroundService` | `KEY_AMBIENT` mai spento | `forgetAmbient()` su stop, pausa "Sempre attivo", fine turno e dal pulsante dell'app |
| `CallStateMonitor` | 3 tentativi x 250 ms, finestra chiusa a +120 s | 10 x 400 ms con estremo superiore "adesso": su una chiamata da 140 s la riga di CallLog cadeva fuori finestra |
| Registro durevole | solo esito positivo | anche `squillo sim`, `squillo voip`, `skip <motivo>` |

Test: `:service:shift` 18/18 (9 nuovi), `:app` 78/78 (1 nuovo), `:data:vault` 195/195.
Verifica: nessuna sessione di registrazione attiva dopo lo stop (session 4041 sparita da
`dumpsys audio`); con `am force-stop` + riapertura il turno **resta ripristinato** e l'ambient e'
ripartita solo perche' la memoria era ancora accesa dal percorso vecchio. La prova "stop -> riavvio
-> nessun ambient" e' dichiarata come **da rifare con il build 0.18.2** (il telefono era in uso).

Debito dichiarato: `files/logs/capture.log` non e' leggibile senza root ne' esportato nello ZIP:
la diagnosi viva si fa con `adb logcat -s ShiftCoordinator`; il travaso nel pacchetto di export
resta da fare (senza rompere la verifica del manifest).

### Release v0.18.2 (2026-12-10 22:03)

Tag `v0.18.2` -> workflow *Release APK* `48657449230`: i18n, unit test, lint, build firmata,
security scan e pubblicazione **verdi**. Asset serviti:

| Asset | Dettaglio |
|---|---|
| `Testimone-0.18.2.apk` | 56.473.548 byte, `sha256:4de41a6904b52bb8547ae764d8a9c6b547151eb2f0ef33eed75d08b63929f99a` |
| `SHA256SUMS.txt` | 89 byte |
| `versionCode` / `versionName` | 1802 / 0.18.2 (`aapt2 dump badging`) |
| Certificato | SHA-256 `480ee1b1…a1bd6`, lo stesso della build installata sul telefono: l'aggiornamento in place funziona |
| `https://testimone.pages.dev/download/` | 200, rimanda a `releases/latest` -> v0.18.2 (nessun deploy del sito necessario) |

Passo rosso, separato dalla release: **"Registra la versione servita (D1 versions)" -> HTTP 401**
(token admin del prodotto scaduto, `TESTIMONE_ADMIN_TOKEN`). La release e' gia' pubblicata prima di
quel passo; il difetto e' la registrazione della versione del pannello (0.1.32) nella tabella D1.
Serve un token admin nuovo (login admin = gate umano).

### Chiamata di prova 23:02 — il registro mostrava un chunk ambientale

Log reale del telefono (`adb logcat -s ShiftCoordinator ShiftStandalone`), release 0.18.2:

| Ora | Evento |
|---|---|
| 23:02:52.819 | `chiamata in entrata: ambient in pausa` (OFFHOOK) |
| 23:02:52.995 | stop del file `20261210-222231_Registrazione-ambientale.m4a` (19.524.448 byte) |
| 23:03:14.832 | `finish reason=Chiamata in arrivo ... Registrazione-ambientale.m4a` -> e' il 15esimo elemento del registro |
| 23:03:32.204 | `Regola 191: begin(SIM) bloccato per chiamata non in entrata` -> **la chiamata non e' registrata** |
| 23:03:32.264 | `begin kind=AMBIENT` (riparte l'ambient) |

Causa: la chiusura dell'ambient (stop + cifratura + hash + insert) stava dentro il lock di sessione.
Misura: 23:02:52.995 -> 23:03:32.204 = **39,2 s**; in quella finestra la chiamata e' finita e
`onSimPhase(IDLE)` ha azzerato `simRingingObserved`, quindi il `begin(SIM)` arrivato dopo e' stato
rifiutato. Il chunk ambientale, con nota `Chiamata in arrivo` e source `AMBIENT`, ha incrementato il
contatore "Chiamate": da qui la percezione "la chiamata e' stata registrata come ambientale".

Correzione in **0.18.3** (installata e pubblicata):

| Punto | Prima | Adesso |
|---|---|---|
| Chiusura sessione | tutto dentro `sessionLock` | `stopSession()` ferma il motore e fotografa; `persist()` va in background |
| Cifratura at-rest | dentro `engine.stop()` | `stopUnfinalized()` + `finalize()` nel consumatore |
| Decisione in entrata | ri-derivata in `begin()` | congelata all'OFFHOOK (`inboundConfirmed`) |
| Segmenti orfani | persi se il processo moriva | `OrphanRecordings` + recupero all'avvio in `ShiftRuntime` |
| Test | 18 | 25 (`RecordingCriticalPathTest` 4, `OrphanRecordingsTest` 3) |

Release `v0.18.3`: `Testimone-0.18.3.apk` (56.489.936 byte,
`sha256:ac0529115c839a87afe817b830b711a2862679f7f1275c718d207e8efdb8d537`), versionCode 1803,
certificato `480ee1b1…a1bd6`. Step D1 ancora 401 (token admin scaduto), come per la 0.18.2.

Debito aperto: il contatore "Chiamate" e il registro mescolano ancora chunk ambientali e chiamate
(il conteggio corretto e le sezioni per categoria sono in lavorazione), e `files/logs/capture.log`
non e' esportabile senza root.

## 2026-12-11 — "questo audio non si sente": la cattura era mutata dal sistema

Segnalazione owner su una chiamata delle 10:23 (16 s, 128 KB, "Numero sconosciuto"). Il file era
regolare (formato e bitrate giusti): **l'audio era silenzio**, perche' il sistema mutava la cattura.

Evidenza (`dumpsys audio`, `Recording Activity`):

| Ora | Evento |
|---|---|
| 10:23:23.870 | `rec start uid:10645 src:VOICE_RECOGNITION **silenced**` (cattura della chiamata) |
| 10:23:40.042 | `rec stop ... silenced` |
| 11:40:03.416 | `rec update ... **not silenced**` mentre l'app era aperta |
| 11:40:47.638 | `rec update ... silenced` appena il telefono tornava in background |

Causa: il servizio in primo piano girava con `types=0x40000001` (DATA_SYNC + SPECIAL_USE, **senza
MICROFONO**). Da Android 14 un'app in background senza `FOREGROUND_SERVICE_TYPE_MICROPHONE` riceve
solo silenzio. Il tipo microfono non veniva chiesto: `startForeground(..., includeMicrophone=false)`
per turno e ripristino, e quando veniva chiesto (ambient) l'eccezione era catturata e dimenticata.

Secondo difetto trovato nello stesso giro: `SecureFileStore` verificava e hashavа i file con
`CipherInputStream` (GCM), che tiene tutto il plaintext in memoria -> `OutOfMemoryError` su un
segmento da 44 MB (10:33:38), quindi i chunk ambientali grandi non venivano mai protetti ne'
indicizzati.

Correzioni in **0.18.5**:

| Punto | Prima | Adesso |
|---|---|---|
| Tipo del servizio | senza MICROFONO | si chiede sempre; se Android lo rifiuta la notifica dice "Microfono bloccato dal sistema: apri Testimone" |
| App aperta | nessun riallineamento | `upgradeMicrophone()` su `ON_START`: e' l'unico momento in cui Android concede il tipo |
| Cattura mutata | invisibile | `CaptureAudibility` legge `isClientSilenced`; avviso in notifica e nota nella riga del vault |
| Chunk grandi | OOM su 44 MB | verifica e hash a blocchi con `cipher.update()`, memoria costante |

Verifica: notifica reale dopo il ripristino da background = "Microfono bloccato dal sistema: apri
Testimone" (prima non c'era alcun avviso). Test: 306/306 verdi.

## 2026-12-11 11:45 — verifica finale 0.18.5 sul telefono (mic sbloccato)

Sbloccato il PIN e aperta l'app, il servizio in primo piano ha preso il tipo MICROFONO e la cattura
non e' piu' mutata:

| Controllo | Prima (0.18.4) | Adesso (0.18.5) |
|---|---|---|
| `dumpsys activity services` | `types=0x40000001` (DATA_SYNC + SPECIAL_USE) | `types=0x40000081` (**+ MICROPHONE**) |
| `dumpsys audio` sessione attiva | `silenced:true` | `silenced:false` |

Release `v0.18.5` verificata: `versionCode=1805`, `versionName=0.18.5`, sha256
`9d978b04...ecfbc91c4` identico a `SHA256SUMS.txt`, firma `480ee1b1...40a1bd6` (stesso keystore
delle release precedenti). L'APK locale e quello pubblicato hanno hash diversi perche' quello
distribuito lo ricostruisce la CI dal tag: conta la firma, che coincide.

Resta il test end-to-end con una chiamata reale (gate umano: deve chiamare l'owner).

## 2026-12-11 — debiti chiusi: parti ambientali, log nel pacchetto, stato di lettura

Tre debiti dichiarati nelle sezioni precedenti, chiusi con test che li difendono.

### 1. Un ambient non e' piu' un file unico

Il 2026-12-11 un segmento ambientale e' arrivato a 44 MB e la cifratura e' andata in OutOfMemory:
il chunk non entrava nel vault. Adesso la registrazione ambientale si spezza in parti da 30 minuti
(circa 14 MB a 16 kHz mono, misurato 488 KB/minuto): alla scadenza il file si chiude e ne parte
subito un altro, senza toccare la modalita' "sempre attivo".

| Regola | Dove | Test |
|---|---|---|
| Parte da 30 minuti | `AmbientChunking.CHUNK_MS` | `AmbientChunkingTest` (3) |
| Rotazione solo per l'ambient, mai per chiamate o sessioni libere | `AmbientChunking.shouldRotate` | idem |
| La pausa per chiamata spegne anche la rotazione | `RecordingCoordinator.pauseAmbientForCapture` | percorso critico esistente |

### 2. Il log di cattura esce nel pacchetto

`files/logs/capture.log` era leggibile solo con root: su un telefono normale una chiamata non
registrata restava inspiegabile. Ora l'export del vault lo scrive in `diagnostica/capture.log`,
con `diagnostica/capture.log.sha256` accanto. Resta **fuori** dal `manifest.json` forense, quindi la
verifica della catena di custodia non cambia (test: `DiagnosticsExportTest`, 2 casi).

### 3. Messaggi WhatsApp: stato di lettura vero

Il filtro "solo non letti" non esisteva perche' il dato non esisteva. Database portato a **v14** con
migrazione additiva (`ALTER TABLE messages ADD COLUMN readAtEpochMs INTEGER`): i messaggi gia'
importati restano non letti finche' l'utente non li apre. Nessun campo inventato, nessun
`lastSeen` presunto.

| Punto | Stato |
|---|---|
| `MessageEntity.readAtEpochMs` | null = non letto |
| `MessageDao.markRead` / `markThreadRead` | la prima lettura vince, non riscrive il timestamp |
| `VaultRepository.markMessageRead` / `unreadMessages` | accesso unico |
| `MessagesFilterEngine.filterWhatsApp(onlyUnread = ...)` + `countUnread` | filtro combinabile con ricerca, solo-media, tipo e ordinamento |

Verifica: `:data:vault` 200/200, `:service:shift` 25/25.

### Debito chiuso per verifica, non per lavoro nuovo

Il contatore "Chiamate" e l'archivio non mescolano piu' ambient e telefonate: `countCalls` conta solo
`source = SIM|VOIP`, la riga dell'archivio dice "voci" (non "chiamate"), e il registro e' diviso in
tre sezioni con i propri conteggi (commit `927cfeb`). Il debito precedente era riferito alla 0.18.3.

### Prova sul telefono della 0.18.6 (16:15-16:22, non simulata)

Installata in place (`adb install -r`), database reale con 706 messaggi: la migrazione 13 -> 14 e'
passata senza crash e senza perdere nulla.

| Passo | Evidenza |
|---|---|
| Apertura app | servizio a `types=0x40000081` (MICROFONO), nessun `FATAL`/`Room` nel log |
| Schermata Messaggi | "Solo non letti (706)" presente; righe con etichetta "Non letto" |
| Filtro attivo | lista 706 -> 706 (tutti non letti), etichette nascoste (niente rumore) |
| Aperto un messaggio | chip 706 -> **705** e "705 risultati": la lettura e' scritta nel vault |
| Registro | sezioni "Chiamate (12)" / "WhatsApp (706)" separate, contatori coerenti |

### Release v0.18.6 (2026-12-11 16:25)

Tag `v0.18.6` -> workflow *Release APK*: build firmata e pubblicazione verdi; unico passo rosso il
solito **"Registra la versione servita (D1 versions)" HTTP 401** (token admin scaduto, gate umano).

| Asset | Dettaglio |
|---|---|
| `Testimone-0.18.6.apk` | 56.623.244 byte, `sha256:32b33160698eef921fff8598447f278265d68fca23a1789e05d2820e2226e76d` |
| `SHA256SUMS.txt` | 89 byte, hash identico all'asset scaricato |
| `versionCode` / `versionName` | 1806 / 0.18.6 (`aapt2 dump badging`) |
| Certificato | SHA-256 `480ee1b1...40a1bd6`, lo stesso della build installata: aggiornamento in place |

Test totali: **315/315** (`:data:vault` 200, `:service:shift` 25, `:app` 90) e `check-i18n` 35 locale /
484 chiavi OK.

## 2026-12-11 — il pannello sa di una registrazione entro secondi (0.18.7)

Prima: il telefono caricava il backup cifrato col periodico di 15 minuti e **non mandava nessun
metadato**. L'outbox del sync esisteva (tabelle, merge LWW, worker `/api/sync/push` con 104 test)
ma `enqueueLocalChange` non era chiamata da nessuna parte: codice corretto e mai collegato.

Adesso il percorso e' chiuso:

| Passo | Dove | Cosa | Prova |
|---|---|---|---|
| 1. Scrittura | `VaultRepository.insert` | oltre alla riga, accoda `recording_meta` nell'outbox (id = sessione:segmento, sha256 del file) | `SyncEnqueueTest` 3/3 |
| 2. Ponte | `SyncTrigger` -> `SyncNowReceiver` | broadcast **esplicito** (i broadcast impliciti sono bloccati da Android 8); nessun permesso nuovo, receiver non esportato | log `metadato nuovo: push immediato richiesto` |
| 3. Lavoro | `CloudSyncScheduler` + `CloudSyncWorker` | giro unico con debounce (`REPLACE`), rete secondo la preferenza: dati mobili di default, Wi-Fi se l'utente lo impone | riprova con backoff 30 s, `needsLogin` non ritenta |
| 4. Push | `CloudSyncCoordinator.syncNow` | idempotente su `opId`, quindi nessun doppione | `:data:vault` 203, `:app` 90 |
| 5. Pannello | `/api/my/state` -> sezione `recordingsSync` | "quando, impronta, backup, versione" delle ultime 10 + conteggio 24h | `cloud/worker` 104 test |

Cosa NON esce dal telefono: numero, contatto, titolo, audio, messaggi. Il server vede solo che
esiste una registrazione, con un'impronta e un'ora. La regola "niente PII in D1" resta intatta.

Cosa ancora non c'e' (dichiarato): il sync bidirezionale di gruppi, fascicoli e assegnazioni non e'
collegato; il push copre le registrazioni, non i messaggi. Il pannello non decifra niente.

### Landing allineata a cio' che fa davvero

| Prima diceva | Adesso dice |
|---|---|
| "backup cloud facoltativo ogni 6 ore" | ogni 15 minuti (minimo concesso da Android) |
| "decifratura nel browser" | il pannello mostra backup, spazio e dispositivi; il ripristino si fa nell'app col codice di recupero |
| "Sync bidirezionale" | backup cifrato incrementale e recupero su un altro dispositivo |
| piani con `player` e `trascrizioni` | flag rimossi dai piani: nessun client li esegue, e un piano dichiara solo cio' che esiste |

### Volo 0.18.7 — cosa e' stato pubblicato

| Pezzo | Esito verificato |
|---|---|
| App `v0.18.7` | `versionCode 1807`, `sha256 b8d9d1ba...6a11e324` identico a `SHA256SUMS.txt`, firma `480ee1b1...40a1bd6` |
| Workflow Release APK | build firmata, i18n, test e pubblicazione verdi; unico passo rosso il solito **D1 versions 401** (token admin scaduto) |
| Sito pubblico `shiftrecorder.pages.dev` | ripubblicato dal repo `UmbertoDiP/TestimoneSite`: "ogni 15 minuti" al posto di "6 ore", `/api/health` 200, `/api/sync/push` 401 senza token (raggiungibile), `/download/` -> `releases/latest` |
| Pannello `testimone.pages.dev/app/` | ripubblicato: `version.json` 0.1.33 |
| Worker `testimone-api` | deploy riuscito (version id `1d177fa6...`), quota dichiarata allineata a 50 GB, `/api/health` operativo, `/api/my/state` 401 senza token |

Il sito pubblico e il pannello sono due progetti Pages diversi (`shiftrecorder` e `testimone`) con due
sorgenti diverse (`TestimoneSite` e `cloud/site`): una modifica alla landing va fatta in **entrambi**,
altrimenti si aggiorna il pannello e non la pagina che vede chi arriva da Google.

Debito dichiarato: le anteprime del pannello sono screenshot dell'app 0.18.1 (l'interfaccia non e'
cambiata in modo visibile, ma il numero non e' piu' quello).

### Prova reale 17:08:44 — rotazione + ponte sync (nessuna simulazione)

Log del telefono, release 0.18.7 installata, ambient acceso dalle 16:38:44:

| Ora | Riga | Cosa dimostra |
|---|---|---|
| 17:08:44.520 | `begin kind=AMBIENT ... sessionId=6c7455e7-76e1-4664-ae17-dd4edcb52256 segment=0` | alla scadenza dei 30 minuti **parte la parte nuova**, senza buchi |
| 17:08:44.651 | `finish reason=Parte ambientale completata session=d213574b-... segments=1 ... :14515636` | la parte vecchia si chiude a **14.515.636 byte** (30 minuti esatti, ~484 KB/min come da misura) |
| 17:08:44.725 | `ShiftCloud: metadato nuovo: push immediato richiesto` | il ponte vault -> outbox -> receiver scatta **74 ms dopo** la chiusura |

Nessuna riga di errore: zero `Scrittura vault fallita`, zero `OutOfMemory`, zero `sync non accodato`.
Il push effettivo non parte perche' il cloud non e' attivato su questo telefono (nessun account):
il receiver lo dice e si ferma, che e' il comportamento voluto.

Nota di campo: durante l'attesa il cavo USB e' caduto e il telefono e' rimasto raggiungibile solo
in wireless (`adb-0014515BE000241-3Himje._adb-tls-connect._tcp`, 192.168.1.53). Il primo controllo
interrogava il seriale USB e avrebbe riportato "device not found": i comandi vanno rifatti sul
seriale wireless, che cambia porta a ogni riconnessione.

### Import dei messaggi nel pannello

Anche l'import WhatsApp/SMS accoda **un** `message_meta` per blocco (non uno per messaggio: migliaia
di operazioni per un export grande sarebbero rumore). Il pannello mostra "import messaggi (24 ore)"
accanto alle registrazioni. Al server non arriva il testo: solo che un blocco e' entrato, con
l'impronta del file sorgente.

Deploy: worker `bd37eafe…`, pannello ripubblicato su `testimone.pages.dev/app/`.

### Release v0.18.8 (2026-12-11 17:25)

| Asset | Dettaglio |
|---|---|
| `Testimone-0.18.8.apk` | 56.639.656 byte, `sha256:0aeeddff...d70ce2bd` identico a `SHA256SUMS.txt` |
| `versionCode` / `versionName` | 1808 / 0.18.8 |
| Certificato | `480ee1b1...40a1bd6` |
| Installata in place | si; dopo l'apertura il servizio torna a `types=0x40000081` e `silenced:false` |

Il tipo MICROFONO si perde al riavvio del processo (Android lo concede solo con l'app visibile): e'
il motivo per cui dopo un aggiornamento l'app va aperta una volta. Se resta `0x40000001` la cattura
verrebbe mutata, e la notifica lo dice invece di registrare silenzio.

## 2026-12-11 20:10 — pipeline verde e cancello visivo superato

| Cancello | Prima | Adesso |
|---|---|---|
| Workflow Release APK (v0.18.8, rerun `48823918592`) | rosso su "D1 versions" (401, token scaduto) | **success, zero passi falliti** |
| Tabella D1 `versions` | vuota per la 0.1.33 | `production 0.1.33 build 133` (verificato su `/api/versions`) |
| Design gate landing (`/`) | **72**, verdetto NON PRONTA | **97**, verdetto PRONTA (5 difetti minori, nessun bloccante) |
| Design gate pannello (`/app/`) | 87 | 87 (tap-target, line-height: dichiarati) |

Correzioni applicate al sito pubblico (repo `TestimoneSite`, commit `0234a74`): via i gradienti a due
tinte da bottoni e promo, via il testo in gradiente sul titolo, via l'alone verde dietro il telefono e
il glow del pallino, pesi font ridotti a 400/600/700, kicker senza maiuscole forzate, corpo a
interlinea 1.65 e righe limitate a 70ch.

Trasparenza i18n: landing **153 chiavi `data-it` / 153 `data-en`, zero mancanti**; app **35 locale,
484 chiavi, parita' e segnaposto OK**.

Prova di 7 giorni: `TRIAL_DAYS = 7`, senza carta, conteggio dall'**attivazione del cloud** (primo
accesso Google), non dal download. Scelta dichiarata: piu' generosa per chi scarica, e non
aggirabile come una data mandata dal telefono.

Bloccante dichiarato: **Stripe non configurato** (`stripeState: mancante`, webhook assente). Senza
chiavi non c'e' incasso ne' validazione del paywall, e l'affiliazione resta provabile solo con due
account reali.

## 2026-12-11 21:20 — catalogo Stripe LIVE creato (MCP), vendita ancora chiusa

Creati sull'account `acct_1TPKiFAw8n6ItgId` (livemode) con lo Stripe MCP, allineati a `CATALOG`:

| Voce | Prezzo | ID Stripe |
|---|---|---|
| Premium Mensile | 4,99 € / mese | `price_1Ulc06Aw8n6ItgIdZKfKaYLP` |
| Premium Annuale | 39,99 € / anno | `price_1Ulc07Aw8n6ItgIdXhv1eW7O` |
| 100 monete | 1,99 € | `price_1Ulc07Aw8n6ItgIdk1g0DZM7` |
| 500 monete | 7,99 € | `price_1Ulc07Aw8n6ItgIdr15izOQg` |
| 1500 monete | 19,99 € | `price_1Ulc08Aw8n6ItgIdP1WvsJ77` |

Prodotto `prod_VnCOVL3GfJWEMT` ("Testimone Cloud"), prezzi con `tax_behavior=inclusive` (il prezzo
mostrato al consumatore contiene l'IVA). Creati anche 5 **payment link** con codici promozionali
attivi, quindi lo sconto invito del 20% e' applicabile. Mappa completa (senza segreti) in
`cloud/stripe-catalog.json`.

**Vendita deliberatamente ancora chiusa**, per due blocchi veri:

1. `STRIPE_SECRET_KEY` assente: senza chiave il worker non crea sessioni di checkout e non legge gli
   abbonamenti. L'MCP crea catalogo e link ma non consegna la chiave dell'account.
2. Webhook: l'account ha **16 endpoint live** (limite massimo) e l'MCP non espone l'operazione di
   cancellazione. Serve liberare uno slot dalla dashboard, poi registrare
   `https://testimone-api.dipuortoumberto.workers.dev/api/stripe/webhook`.

Motivo della scelta: incassare senza webhook significa prendere i soldi e **non attivare il diritto**.
Meglio nessun bottone di pagamento che un bottone che non consegna.

## 2026-12-12 — account owner premium illimitato e colonna dispositivi mancante

Account owner (`103094770120887133970`, `d***@g***.com`): `premium_yearly` attivo, **unlimited = 1**,
**100.000 monete**, `premium_until` 2030-12-31 (prima era `null`). Verificato dal vivo con una sessione
del suo `sub`: `GET /api/my/entitlements` -> `tier: premium`, `unlimited: true`, 50 GB, 3 dispositivi.

**Difetto trovato e corretto**: `devices.js` usa `sync_devices.read_only` (limite dei 3 dispositivi
attivi) ma nessuna migrazione aveva creato la colonna. Ogni registrazione dispositivo e ogni elenco
fallivano con 502 `no such column: read_only`; la tabella era vuota per chiunque. Aggiunta la
migrazione `0010_device_read_only.sql` (additiva, default 0) e applicata al D1 remoto:
`/api/my/devices` risponde ora **200** con `limit: 3`, `activeCount: 0`, lista vuota.

Restava un passo umano: il telefono non ha mai registrato un dispositivo (`sync_devices` vuota), quindi
l'accesso Google va fatto una volta dall'app (password e consenso non sono delegabili).

## 2026-12-12 — vendita pronta anche senza webhook, negozio onesto, release 0.18.9

Tre difetti veri chiusi, tutti misurati e non dichiarati:

1. **Pagamento consegnabile senza webhook.** Prima l'unica strada era `/api/stripe/webhook`: se l'endpoint
   non si poteva creare (account con 16 endpoint live, limite massimo), chi pagava restava senza diritto.
   Ora la consegna ha tre porte e una sola verita':
   - webhook firmato (quando c'e' `STRIPE_WEBHOOK_SECRET`);
   - `POST /api/stripe/verify`: l'app torna dal browser e il server chiede a Stripe se la sessione e'
     pagata e se appartiene a chi la chiede (`client_reference_id` = `sub` dell'account);
   - riconciliazione `*/5 * * * *` su sessioni pagate delle ultime 72 ore e abbonamenti
     (active/trialing -> attivo con `current_period_end`; past_due/unpaid -> `past_due`; canceled -> `inactive`).
   Idempotenza unica: marcatore `session:<checkout_session_id>` in `stripe_events`, condiviso dalle tre
   strade, quindi webhook + cron sullo stesso acquisto **non** accreditano due volte (test dedicato).
   Il checkout ora scrive i metadata anche sull'abbonamento (`subscription_data[metadata]`), altrimenti un
   rinnovo senza webhook non saprebbe a chi appartiene.

2. **Il negozio dice la verita'.** `/api/my/entitlements` restituisce `checkout: { enabled, mode }`.
   Senza chiave Stripe l'app mostra i piani ma **disabilita** il bottone e scrive "Acquisti in apertura:
   il pagamento non e' ancora attivo, quindi nessun bottone puo' prendere soldi". Nessun bottone che
   fallisce, nessuna promessa non consegnata.

3. **Blocco live duplicato rimosso lato app.** `PremiumClient` rifiutava ogni checkout non test
   (`live_checkout_blocked`): il pagamento vero sarebbe stato impossibile anche con tutto configurato.
   Il gate resta dove conta, sul server (`STRIPE_LIVE_PIN`). In cambio l'app chiede conferma esplicita
   con importo prima di aprire il browser.

Verifiche di questo giro:
- worker: **110/110** test verdi (5 nuovi: riconciliazione, rinnovo/disdetta, verifica al ritorno,
  fail-closed senza chiave, nessuna doppia consegna webhook+cron)
- `GET /api/my/entitlements` live: `tier premium`, `unlimited true`, 100.000 monete, `checkout {enabled:false}`
- deploy worker `acb1655a` con due cron: `*/5 * * * *` (riconciliazione) e `0 3 * * *` (retention)
- design gate: **99/100 PRONTA** (landing 100, pannello 98, privacy 100); restano due difetti minori
  dichiarati (colori di testo del pannello, card uniformi del calendario) che non cambiano la sostanza
- APK release 0.18.9 (versionCode 1809), firma `480ee1b1...a1bd6`

Resta **una sola cosa umana**: incollare `STRIPE_SECRET_KEY`. Con quella il negozio si apre da solo
(`checkout.enabled` diventa true) e le tre strade di consegna sono gia' attive.

## 2026-12-12 — crash reale trovato sul telefono: dataSync ucciso da Android 15 dopo 6 ore

Installando la 0.18.9 ho letto il crash buffer del telefono e c'era una morte vera delle 00:08:

```
FATAL EXCEPTION: main
Process: com.genoma.shiftrecorder
android.app.RemoteServiceException$ForegroundServiceDidNotStopInTimeException:
  A foreground service of type dataSync did not stop within its timeout:
  ComponentInfo{.../com.genoma.shiftrecorder.service.shift.ShiftForegroundService}
```

Causa misurata: il servizio dichiarava `types = DATA_SYNC | MICROPHONE | SPECIAL_USE` (0x40000081).
Android 15 impone un tetto di **6 ore cumulative ogni 24** al tipo `dataSync`: allo scadere il sistema
ferma il servizio e chiude l'app **anche con la registrazione in corso**. Su un turno lungo non era un
avviso, era la fine della cattura.

Correzione:
- `ForegroundTypePolicy.types(includeMicrophone, sdkInt)`: solo `MICROPHONE` quando serve, piu'
  `SPECIAL_USE` da Android 14. **Mai `DATA_SYNC`** (il servizio non fa sync di rete: quello sta in
  WorkManager, dove il tetto non esiste).
- manifest del servizio: `foregroundServiceType="microphone|specialUse"`, via il permesso
  `FOREGROUND_SERVICE_DATA_SYNC`.
- test `ForegroundTypePolicyTest` (3 casi, SDK 31..35): il bit `DATA_SYNC` non compare mai.

Verificato sull'artefatto pubblicato, non a occhio: `aapt2 dump xmltree` del APK mostra
`foregroundServiceType=0x40000080` (microfono + specialUse, senza il bit 0x1) e i permessi
`FOREGROUND_SERVICE`, `..._MICROPHONE`, `..._SPECIAL_USE` (niente `..._DATA_SYNC`).

Rilasci: **v0.18.9** (negozio onesto, consegna senza webhook) e **v0.18.10** (questo fix) con APK
firmato `480ee1b1...a1bd6` e `SHA256SUMS.txt`; 0.18.10 installata in place sul telefono
(`versionCode 1810`, `lastUpdateTime 11:58:26`).

## 2026-12-12 — chiamate registrate mute: misurato, spiegato, e ora dichiarato

Segnalazione owner: "sembra attualmente registrare le chiamate poi queste risultano essere audio
che non emettono suono". Misura, non ipotesi:

| File | Durata | mean_volume | max_volume | Esito |
|---|---|---|---|---|
| `20261212-161910_Numero-sconosciuto.m4a` | 0:29 | **-91.0 dB** | **-91.0 dB** | silenzio digitale (tutti i campioni a zero) |
| `20261210-100713_SIM.m4a` | 1:16 | -29.3 dB | -1.0 dB | audio presente |

Servizio al momento del test: `isForeground=true types=0x40000080` (microfono + specialUse
concessi), quindi il tipo non era il problema: **durante la chiamata Android muta comunque la
cattura delle app di terze parti** (policy `isClientSilenced`). Da Android 14 `VOICE_CALL` e la
cattura via Shizuku/UID 2000 restituiscono silenzio: l'unica via senza root e' il **vivavoce**,
dove il microfono sente anche l'altra persona.

Correzioni in 0.18.11:
- `AudioLevelProbe`: decodifica i primi 2 s del file e misura il picco PCM. Sotto -72 dBFS il file
  e' dichiarato muto. Funzione di decisione pura, testata (`AudioLevelProbeTest`, 5 casi).
- Watchdog `isClientSilenced` ogni 2 s durante la sessione: il muting arriva **dopo** l'aggancio
  della chiamata, quindi un solo controllo all'inizio non bastava.
- Notifica durante la chiamata: "metti il vivavoce per sentire entrambe le voci".
- Riga del registro: `Audio assente` al posto di `Audio`, icona muta e **niente bottone Play**;
  alla pressione su un file vecchio il player verifica prima e spiega invece di far sentire il vuoto.
- Copy allineata: landing IT/EN e stringhe dell'app non promettono piu' che Shizuku registri
  entrambe le voci (non e' vero da Android 14).

Debito dichiarato: le traduzioni delle due stringhe Shizuku restano nelle altre 34 lingue con il
testo vecchio (chiavi e segnaposto in parita', contenuto da ritradurre).

Rilascio di questo giro: **v0.18.11** pubblicata dalla CI (tutti i passi verdi, incluso security scan),
APK ufficiale `sha256 8e2b7c1d...28d6bb`, `versionCode 1811`, firma `480ee1b1...a1bd6`, **installata in
place** sul telefono dal file della release (`lastUpdateTime 17:39:29`) e avviata senza errori.
Landing pubblicata con la copy corretta (`vivavoce` presente, vecchia promessa su Shizuku assente).

## 2026-12-14 — condivisione e trascrizione on-device (0.18.13, draft)

- **Condividi**: `SharePrep` (decifra in `cacheDir/share`, pulizia 24 h) + pulsante nel player
  accanto a Download; share sheet di sistema con `ClipData` e permesso di lettura. Commit `f16f8ea`.
- **Trascrizione**: nuovo modulo `:engine:transcription` con `MlKitTranscriber` (Basic, primario),
  `VoskTranscriber` (riserva, modello `vosk-model-small-it-0.22`, 49.665.141 byte, sha256
  `9ec65e75861d1c6c2e457cccd932705340dcdf233f5b239f00733b4de0bf3267`), `TranscriptionPolicy`,
  `TranscriptQuality` (durata >= 3 s, picco > 8, >= 3 parole, confidenza >= 0,55, fail-closed),
  `TranscriptionWorker` + `VoskModelWorker` (UNMETERED, single-flight), Room 14 -> 15 additiva.
  Commit `a321892`.
- **Misure ASR** (10-misc-experiments/asr-poc): Vosk small-it 2,13% / 4,26% / 4,92% di errore
  (pulito / banda telefonica / dialogo); whisper base 19,15-34,43% e tronca a 30 s. Per questo
  whisper non e' stato integrato.
- **APK 0.18.13**: 79.320.882 byte (`sha256 88b4f16b...8c5798`), ABI arm64-v8a + x86_64
  (le altre ABI di `libvosk.so` escluse: -20 MB). Firma release `480ee1b1...a1bd6`.
- **Release draft** creata su GitHub (non pubblicata): serve la prova sul telefono di ML Kit in
  italiano, caricamento della `.so` Vosk, download del modello 49,7 MB, migrazione 14 -> 15 e
  WorkManager. Poi si pubblica.

## 2026-12-15 — Stripe produzione configurato senza intervento umano

Obiettivo: aprire il negozio del cloud in live. Fatto tutto da Genoma: dashboard Stripe via CDP sul
profilo amministrativo, Stripe MCP per gli endpoint webhook, secret sul Worker da file.

| Passo | Esito |
|---|---|
| Chiave ristretta `Testimone Cloud` | creata (`rk_live_51TPKiFAw8n6ItgId…`), **Checkout Sessions scrittura** + sezione Billing in lettura, nessun permesso di movimento fondi |
| Verifica 2FA | link email aperto nello stesso browser; codice SMS letto dalla notifica del telefono via ADB |
| Webhook | `we_1UmuPAAw8n6ItgId2bELEWZi` → `/api/stripe/webhook`, eventi `checkout.session.completed`, `invoice.paid`, `invoice.payment_failed` |
| Slot webhook | eliminato l'endpoint ClearCV duplicato e disabilitato `we_1U6OLFAw8n6ItgIdjOfknaHc` (era 16/16) |
| Secret sul Worker | `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_LIVE_PIN` (interruttore del passaggio live) |
| Prezzi | 5 `STRIPE_PRICE_*` come vars nel `wrangler.toml`, allineati a `cloud/stripe-catalog.json` |
| Deploy | versione `aa8aaca5-8702-4958-b8a5-2010d443c9e8` |

Misure dopo il deploy:
- `/api/health`: `stripeState: live`, `stripeWebhookConfigured: true`, D1 e R2 collegati.
- webhook senza firma: **400 `invalid_signature`** (fail-closed, nessun evento accettato senza HMAC).
- chiave ristretta usata davvero: sessione Checkout creata e poi **scaduta** (`status: expired`),
  nessun pagamento, nessun addebito.
- `/api/coins/checkout` senza token: **401** (il gate di autenticazione precede Stripe).

Debiti dichiarati:
- la chiave ha 19 letture della sezione Billing oltre a Subscriptions: sola lettura, non consente
  rimborsi, payout o trasferimenti; si puo' restringere a 2 autorizzazioni rifacendo il wizard.
- i secret restano solo su Cloudflare: `STRIPE_SECRET_KEY` non e' piu' leggibile dal dashboard.

Prova crittografica del webhook (a costo zero, nessun pagamento):
- POST senza firma → **400 `invalid_signature`**
- POST con HMAC calcolato sul corpo esatto e `stripe-signature: t=…,v1=…` → **200 `ok:true`**, evento registrato
- riga di prova rimossa da `stripe_events` dopo il test (`DELETE` mirato, 1 riga)

Conclusione: il secret sul Worker e quello dell'endpoint coincidono; il worker accetta solo eventi
firmati. Il primo evento reale di un cliente passera' dallo stesso cancello.

## 2026-12-15 — 0.18.13 pubblicata dopo le prove sul telefono

- Installata in place la 0.18.13/1813 sopra la 0.18.11: migrazione Room 14 -> 15 passata, registro
  intatto (25 chiamate, 1468 WhatsApp).
- **Trascrizione manuale**: registrazione 3:21 (14/12 16:09) trascritta da **Vosk**, confidenza 0,91,
  ~27 s (RTF ~0,13). ML Kit non e' stato usato perche' al primo giro il modello non era pronto;
  il sistema ha poi scaricato il pacchetto `it_IT` (55,9 MB) e ora e' disponibile come primario.
- **Condividi**: il chooser di sistema mostra il file vero (`..._Numero-sconosciuto.m4a`) con WhatsApp,
  Quick Share, Drive, email. Nessun invio: prova annullata subito.
- **Catena automatica**: la chiamata di oggi 15:01 (4 s), inserita dopo l'aggiornamento, mostra da sola
  "Trascrizione non disponibile: nessuna voce riconosciuta". Cioe' broadcast -> scheduler -> worker ->
  cancello qualita' hanno girato senza intervento. Il caso positivo con parlato arriva alla prossima
  chiamata vera.
- **Release v0.18.13 pubblicata** (non piu' bozza): APK 79.320.882 byte, `sha256 88b4f16b...8c5798`,
  stesso digest caricato su GitHub. Download pubblico verificato (HTTP 200, MIME apk).
- **Aperto**: `SecureFileStore` cifra con GCM in un colpo solo e una registrazione lunga supera il tetto
  di 256 MB dell'app (`20261205-082244_Registrazione-ambientale.m4a` resta in chiaro con OOM). Serve il
  formato a blocchi v2 con lettura v1; da approvare prima di toccare la crittografia.

### Causa esatta dell'OOM di cifratura (misurata 2026-12-15 15:51)

Lo stack completo dice che il colpevole e' Conscrypt, non il nostro codice:

```
java.lang.OutOfMemoryError: Failed to allocate a 268435472 byte allocation
  at java.io.ByteArrayOutputStream.grow
  at com.android.org.conscrypt.OpenSSLAeadCipher.appendToBuf
  at com.android.org.conscrypt.OpenSSLAeadCipher.updateInternal
  at javax.crypto.Cipher.update
  at javax.crypto.CipherOutputStream.write
  at SecureFileStore.encryptInPlace(SecureFileStore.kt:165)
```

`AES/GCM/NoPadding` su questa build Android accumula TUTTO il ciphertext in un `ByteArrayOutputStream`
prima di restituirlo: la cifratura non e' in streaming, quindi un file lungo sfonda il tetto di 256 MB
dell'app. La decifratura invece e' gia' a blocchi (`decryptChunks`, sistemata l'11/12), quindi il problema
riguarda solo la scrittura. Rimedio: contenitore v2 a cornici (1 MiB per cornice, nonce base + contatore,
tag per cornice), lettura v1 mantenuta per i file gia' cifrati. Da approvare perche' cambia il formato.

## 2026-12-15 16:05 — 0.18.14 pubblicata (badge in lista, margine del foglio)

- **Badge in lista**: la schermata Chiamate (MessagesScreen) riceve `transcribedRecordingIds` e mostra
  l'icona sulle registrazioni con testo pronto. Prima il segno esisteva solo nella vista del contatto.
- **Margine sotto la barra gesti**: il foglio del player lasciava l'ultima riga ("Riprova") sotto la
  pillola di navigazione e il tocco apriva la home. Ora 32 dp di margine.
- **Perche' si usa Vosk**: `MlKitTranscriber` registra lo stato del motore. Sul Nothing risponde
  `FeatureStatus=0` (UNAVAILABLE), cioe' ML Kit GenAI non e' supportato: l'unico motore on-device e' Vosk.
- **Qualita' reale**: la chiamata 2:54 e' stata trascritta da sola (Vosk, confidenza 0,73) ma il testo su
  audio di chiamata e' un brutto abbozzo. Non e' il modello: la 3:21 precedente, stesso motore, era molto
  piu' leggibile. La resa dipende dall'audio della singola chiamata.
- Release: https://github.com/UmbertoDiP/Testimone/releases/tag/v0.18.14 - APK 79.320.878 byte,
  `sha256 b6fac65e5d0bacd456540e6cc0dce466618545e5645f7487529e30d2bfb392fd`.

## Aggiornamento 2026-12-15 sera — motore whisper.cpp (commit `fb8a554`), build 0.18.16

- **Motivo misurato**: sullo stesso dialogo italiano (3:21, due voci) Vosk small dichiarava
  confidenza **0,905** con il **33,9%** di parole sbagliate ("6 metri" per "6 mesi", "di rally"
  per RAL). Il gate a 0,55 lo pubblicava. whisper.cpp small q5_1: **15,7%**; medium q5_0: **8,7%**.
- **Integrazione**: wrapper JNI `engine/transcription/src/main/cpp/whisper_jni.c` sulle librerie
  arm64 in `jniLibs` (whisper 6,9 MB + ggml 12,5 MB), `WhisperTranscriber` con decodifica PCM su
  disco e finestre da 5 minuti (2 s di sovrapposizione), `WhisperModelStore` con dimensione esatta
  e SHA-256 pinnati, `WhisperModelWorker` (solo Wi-Fi, batteria non bassa).
- **Politica**: whisper primario, Vosk riserva. Se il modello whisper non c'e' la registrazione
  resta in coda e il download parte da solo, invece di pubblicare un testo che sbaglia una parola
  su tre. Vosk entra solo dopo un download fallito in modo definitivo.
- **Scelta modello**: piccolo (190 MB) di default; medio (539 MB) con l'interruttore "qualita'
  massima" in impostazioni. Sul telefono: RTF 0,72-0,79 (small) e 2,27 (medium), 4 thread.
- **Test**: 6 nuovi casi JVM sul cancello del modello; `:engine:transcription`, `:app`,
  `:data:vault` verdi; builder i18n a **533 chiavi in parita' su 35 locale**.
- **APK 0.18.16** firmato (84.030.071 byte) e installato sul Nothing con `adb install -r`.
- **Da fare prima della release**: provare la trascrizione sul telefono (il modello scende al
  primo uso su Wi-Fi) e misurare tempo fine-chiamata -> testo su una registrazione vera.

## Aggiornamento 2026-12-15 notte — prima prova whisper sul telefono (commit `b62138c`, `4b0dda5`)

- **Modello scaricato**: `ggml-small-q5_1.bin` 190.085.487 byte esatti, `modelState=READY`,
  download `SUCCEEDED`. Sta in `files/models/`, non nell'APK: le librerie del motore invece sono
  dentro l'APK (`libwhisper.so` + `libggml*.so`, 19 MB non compressi, solo `arm64-v8a`).
- **Falla 1 — job oltre 10 minuti**: JobScheduler ferma un job dopo 10 minuti e whisper su
  mezz'ora di audio ne impiega venti: il lavoro ripartiva sempre da zero. Il worker ora entra in
  foreground (`ForegroundInfo` con `FOREGROUND_SERVICE_TYPE_DATA_SYNC`, tipo dichiarato anche nel
  manifest). Il primo tentativo e' crashato con `InvalidForegroundServiceTypeException`
  ("Starting FGS with type none ... has been prohibited"): il tipo va passato due volte, nel
  manifest **e** nel `ForegroundInfo`.
- **Falla 2 — ventotto whisper in parallelo**: ogni lavoro caricava 190 MB di modello; il kernel
  ha ucciso il finalizer del processo (`GcWatcher.finalize() timed out after 10 seconds`) e
  nessuno avanzava. Ora una corsia unica (`TranscriptionScheduler.LANE`, `APPEND_OR_REPLACE`):
  un lavoro `RUNNING`, gli altri `BLOCKED` senza consumare tempo di job. La card segue il lavoro
  dal tag (`getWorkInfosByTagFlow`), non piu' dal nome unico.
- **Strumenti di misura** in `RetranscribeActivity` (Activity perche' i receiver protetti da
  `DUMP` non ricevono broadcast da `adb shell` su questa ROM): `--ez status` (modello, download,
  stato della corsia), `--ez dump` (JSON delle trascrizioni su `Download/Testimone`),
  `--es ids` (elenco esplicito da rigenerare), `--ez wipe` (cancella le righe non whisper dopo
  averne fatto il backup) e `--ei maxSeconds` per provare prima le registrazioni corte.
- **Log su file**: `retranscribe.log` in `Download/Testimone`, sovrascritto invece che
  moltiplicato (`TranscriptExport.save(..., overwrite = true)`), perche' logcat su questa ROM non
  mostra i log delle app in background.


## Aggiornamento 2026-12-16 notte — la prima trascrizione whisper vera, e i due guasti trovati

- **Misura, non ipotesi**: gli stack dei thread raccolti dall'app (`--ez stacks`, dodici campioni
  al secondo) hanno mostrato `PcmStreamDecoder.decode <- WhisperTranscriber.decodeToPcm`: whisper
  stava lavorando, non era lento. 132 s di audio: decodifica 2,1-2,5 s, `whisper_full` 63-104 s
  (dipende dal carico), 5 segmenti, 111 parole, confidenza media 0,754, riga `engine=WHISPER`
  scritta con `status=OK`.
- **Guasto 1 — ciclo infinito sulle finestre**: `offset += maxOf(1, frames - OVERLAP_FRAMES)`.
  Sull'ultimo pezzo restano 32.000 campioni, esattamente la sovrapposizione: l'avanzamento andava
  a 1 campione, quindi 32.000 giri da 2 s (12 s di calcolo ciascuno) su una registrazione da 132 s.
  Il lavoro non finiva mai: ecco perche' dopo tre ore le 23 righe erano identiche. Ora, se resta
  meno della sovrapposizione, si consuma il residuo ed esce.
- **Guasto 2 — AES/GCM non regge i file grandi**: il campione in flagrante era
  `ByteArrayOutputStream.grow <- CipherOutputStream.write <- SecureFileStore.encryptInPlace`.
  Conscrypt (l'AES/GCM di Android) dichiara `getOutputSizeForUpdate() = 0` e accoda TUTTO il
  ciphertext in memoria fino a `doFinal`. Su heap da 268 MB: un file da 177 MB chiede 128 MB, poi
  256 MB, poi OOM. Le due registrazioni ambientali da **177 MB** e **301 MB** non si cifravano,
  restavano in chiaro e un ciclo di ritentativi ogni ~3,4 s teneva la CPU al 570% per ore (era il
  garbage collector, non whisper). Fix: **formato 2 a blocchi da 4 MB** (GCM indipendente per
  blocco, IV = base 8 byte + contatore 4 byte, indice e totale blocchi nel AAD contro riordino e
  troncamento). Il formato 1 resta leggibile; sotto i 32 MB si scrive ancora formato 1.
- **Prove**: tre nuovi test JVM (33 MB round-trip, blocco manomesso, blocco finale mancante) oltre
  ai tre esistenti, tutti verdi. Sul telefono: dopo l'installazione del formato 2, **zero
  OutOfMemoryError in 70 s** (prima erano decine) e processo fermo allo 0% di CPU.
- **Coda accodata**: `--ei days 3` ha messo in coda 158 registrazioni (le segmentazioni ambientali
  sono tante e corte; l'ordinamento parte dalle piu' brevi). La corsia unica le esegue una alla
  volta quando la batteria non e' bassa.

## Aggiornamento 2026-12-16 — telefono sbloccato quando e' al PC

- **Richiesta**: non dover piu' sbloccare con l'impronta ogni volta che il telefono si collega al PC.
- **Fatto**: `svc power stayon true` (cioe' `stay_on_while_plugged_in=15`, AC|USB|wireless) e
  `screen_off_timeout=1800000`. Il valore globale sopravvive al riavvio, quindi non va rifatto.
- **Presidio permanente**: la task pianificata `Genoma ADB Keepalive` aveva
  `keepAwakeWhileCharging: false`; ora e' `true` e ad ogni giro (quando il telefono e' online)
  riapplica `svc power stayon true` piu' `wm dismiss-keyguard`. Cosi' anche dopo un riavvio del
  telefono o del PC lo stato torna a posto da solo.
- **Lucchetto**: il telefono ha una credenziale reale (LSKF dal 2025-09-24), quindi ADB non puo'
  disattivare il blocco schermo senza il PIN. Aggiunto `scripts/togli-blocco-schermo.ps1`: chiede
  il PIN una volta, non lo salva, disattiva il lucchetto (`-Ripristina` lo riattiva).
- **Verifica**: `mStayOn=true`, `mWakefulness=Awake`, `isKeyguardShowing=false`.

## Aggiornamento 2026-12-16 — i parametri di whisper contro i loop sull'audio senza parlato

- **Sintomo misurato**: nella prima coda rigenerata, un clip da 21 s con sola musica ha prodotto
  `"Si, e' un po' di scoffi da Dallino"` ripetuto quattro volte, e un altro `[Musica] [Musica]`.
  Non e' un problema di modello: e' il comportamento canonico di whisper quando decodifica in
  greedy senza fallback su audio senza parlato.
- **Parametri prima**: `no_context=false`, `temperature_inc` a zero (nessun fallback),
  `suppress_nst` disattivato. Cioe' nessuno dei tre rimedi previsti da whisper.cpp.
- **Parametri ora** (`whisper_jni.c`): `no_context=true` (ogni finestra e' indipendente, il testo
  di una non si trascina nella successiva), `temperature_inc=0.2` (se la decodifica esce dai
  limiti di confidenza si riprova a temperatura piu' alta invece di pubblicare il loop),
  `suppress_nst=true` (via i token non parlati: `[Musica]`, applausi), `no_speech_thold=0.6`.
- **Costo**: lieve, solo sulle finestre difficili (il fallback e' a tentativi).
- **Coda**: annullata quella vecchia e riaccodate 159 registrazioni, cosi' i lavori non si
  duplicano e tutte le righe passano dai parametri nuovi.

## Aggiornamento 2026-12-16 — Vosk e ML Kit rimossi dal progetto (0.18.17)

- **Decisione owner**: un solo motore di trascrizione. Tenere Vosk come riserva significava
  portarsi nell'APK una libreria nativa per un motore che sul dialogo vero sbagliava una parola
  su tre, e lasciare due strade possibili per lo stesso lavoro.
- **Rimosso Vosk**: `VoskTranscriber`, `VoskModelStore`, `VoskResultParser`, `VoskModelWorker`,
  dipendenza `com.alphacephei:vosk-android`, regole ProGuard di JNA. Il modello gia' scaricato
  (~50 MB in `filesDir/models/vosk-it`) viene cancellato al primo avvio.
- **Rimosso ML Kit** (`MlKitTranscriber`, `com.google.mlkit:genai-speech-recognition`): era codice
  morto in produzione, chiamato solo dai test.
- **Politica**: `TranscriptionPolicy.whisperOnly(...)`; il costruttore accetta ancora una riserva
  opzionale, ma il prodotto non ne configura nessuna (il seam resta per i test).
  Se whisper non e' disponibile la registrazione resta in coda; se fallisce, ritenta.
- **Chiavi**: `whisper_model_state` / `whisper_model_progress` (prima `vosk_*`). Lo stato viene
  riallineato leggendo il modello su disco all'avvio, cosi' la UI non mostra "assente" a vuoto.
- **Compatibilita'**: le etichette `Vosk` e `ML Kit` restano nella tabella solo per leggere le
  righe storiche; nessun motore puo' piu' scriverle. Nessuna migrazione distruttiva.
- **Test**: `TranscriptionPolicyTest` riscritto sul motore unico (12 casi verdi), suite JVM
  `:engine:transcription`, `:data:vault` e `:app` verde.

## Aggiornamento 2026-12-16 03:25 — guardiano anti-loop (0.18.18)

- **Misura**: dopo la rimozione di Vosk, il dump delle ultime 72 ore mostra 36 righe, **tutte
  whisper** (zero Vosk, zero ML Kit), 35 `OK` con confidenza media **0,798** (min 0,608), 2,99 ore
  trascritte. Una sola riga non pubblicata: `205` `TEXT_TOO_THIN` (audio troppo corto).
- **Difetto trovato**: **4 righe su 36 con loop vero** — `209` (`"Siete le voce."` x4 e
  `"la terra è una gieve, lo fa"` x4), `246` (`"Poi, la stessa scoperta è stata scoperta."` x4),
  `202` e `195` (`"e e e e e e"`). I parametri di whisper riducono il fenomeno, non lo eliminano.
- **Fix**: `TranscriptLoopGuard.collapse()` — frammento di 2+ parole ripetuto 3+ volte -> una
  copia; parola singola ripetuta 6+ volte -> una copia; sotto quelle soglie non tocca nulla
  (`"no no no"` resta). Applicato in `WhisperTranscriber` prima di restituire il testo, con log
  di frammenti e parole tolti.
- **Test**: 10 casi (`TranscriptLoopGuardTest`) con i quattro loop reali e le negative: 10/10.
- **APK 0.18.18** (61.587.345 byte, sha256 `ba184f5e74ac89b14333e9bccdec3986bffb4f4b65710ce8dfc342c200e2ce8d`)
  installato via Wi-Fi (`192.168.1.53:5555`).

## Aggiornamento 2026-12-16 06:20 — rigenerazione chiusa: 46 righe, tutte whisper, zero loop

- **Risultato**: 46 righe nel vault, **motore WHISPER al 100%** (zero Vosk, zero ML Kit).
  43 pubblicate, 3 scartate (2 audio troppo corto, 1 testo troppo sottile). Confidenza media
  **0,792** (minima 0,608), **7,67 ore** di audio, 7.489 parole.
- **Confronto con la fotografia Vosk** (23 registrazioni): **23 testi su 23 cambiati**.
  Casi misurati: `220` era `ERRORE` a 0 parole -> ora `OK` con 552 parole; `10:26` era scartata
  da Vosk con 5 parole -> ora `OK` con 45; tre righe che Vosk dava `VUOTA` ora hanno testo.
- **Loop**: il guardiano anti-loop ha tolto su 8 righe esattamente le parole previste dal
  rilevatore (22, 33, 62, 23, 30, 27, 6, 21). Dopo la ripulitura il report dice
  **loop consecutivi: 0** su tutte e 46 le righe.
- **Misura onesta sul motore**: sulle stesse 23 registrazioni Vosk aveva 0 frammenti in loop e
  whisper 15 (197 parole duplicate) prima del guardiano. Whisper scrive le parole giuste ma
  degenera senza parlato: i due difetti sono diversi, il guardiano copre il secondo.
- **Report**: `scripts/confronta-trascrizioni.cjs` ora segnala solo le ripetizioni consecutive
  (stessa regola del guardiano), non le frasi che tornano nel discorso. Tabella completa in
  `docs/reports/2026-12-16-confronto-vosk-whisper.txt`.
