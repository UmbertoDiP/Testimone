# Wireframe — Testimone: pannello cloud calendario-first (PRIMA/DOPO)

Data: 2026-12-03 (sera). Regole 47/124: PRIMA misurato, DOPO con pixel e stati, auto-approvazione UX/UI.
Riferimento visivo: il registro dell'app Testimone (calendario mese, voci giorno per giorno) + template
Genoma/LavoraUnBot (header, tab 44px, card, tabelle, light/dark, lucide, 360/390/768/1440).

## PRIMA — pannello v0.1.4 (misurato dal falco gate e dal probe tap)

Desktop 1440x900 (light/dark):

```
+----------------------------------------------------------------------------------+
| TESTIMONE                    [Panoramica][Account][Backup][Versioni][Incidenti]  |  header 157px
|                                              [icona 44][icona 44][tema]           |
+----------------------------------------------------------------------------------+
| Servizio (card)                 | Spazio (card)                                   |
|  stato ok, versione, d1/r2      |  usato 0,5 MB / 5 GB, 22 file                   |
+---------------------------------+--------------------------------------------------+
| Attivita' (card)                | Tracciamento (card)                             |
|  ultimi eventi                  |  chiamate 1 | minuti 1 | messaggi 4 | media 1   |
|                                 |  tabella giorno (solo aggregati)                |
+---------------------------------+--------------------------------------------------+
| Account (tabella)  |  Backup (tabella)  |  Versioni (tabella)  | Incidenti          |
+----------------------------------------------------------------------------------+
```

Mobile 360x800: stesse card impilate; tab in riga orizzontale scrollabile; nessun calendario, nessun
gruppo, nessun export dal pannello. Tap target 44x44 ovunque (v0.1.4). Overflow 0.

Limiti misurati:
- La data vive solo in tabelle: per "cosa e' successo oggi" bisogna leggere la riga del giorno.
- Nessun export dal pannello (l'export per periodo esiste solo nell'app).
- Nessun concetto di gruppo (lavoro/famiglia/amici) nel cloud: solo aggregati totali.
- La tab Versioni e Incidenti sono amministrative, non di prodotto.

## DOPO — pannello cloud calendario-first

Decisioni approvate (2026-12-03): calendario mese come vista primaria; 3 bucket fissi
(Lavoro/Famiglia/Amici) + gruppi liberi; suggerimenti gruppi con euristiche locali sul telefono
(zero rete, zero PII); un bottone "Esporta periodo" con selettore giorno/settimana/mese/anno/intervallo;
pannello web prima, app poi con lo stesso disegno.

### Anatomia desktop 1440x900 (light)

```
+----------------------------------------------------------------------------------+
| TESTIMONE          Calendario  Gruppi  Backup  Versioni  Incidenti      [menu ut.] | header 60px
+----------------------------------------------------------------------------------+
| Dicembre 2026   [<] [>]        [Voce][WhatsApp][SMS][Media]   [Esporta periodo v]  | toolbar 56px
| Gruppo: [Tutti v]                                                                  |
+----------------------------------------------------------------------------------+
| LUN      MAR      MER      GIO      VEN      SAB      DOM                          |
| +------+ +------+ +------+ +------+ +------+ +------+ +------+                     |
| | 1    | | 2    | | 3    | | 4    | | 5    | | 6    | | 7    |                     | cella 148x104
| |      | |      | | 1ch  | |      | |      | |      | |      |                     |
| |      | |      | | 4wa  | |      | |      | |      | |      |                     |
| |      | |      | | 0:40 | |      | |      | |      | |      |                     |
| +------+ +------+ +------+ +------+ +------+ +------+ +------+                     |
| ...                                                                                |
+----------------------------------------------------------------------------------+
| Oggi — 3 dicembre           1 voce | 0:40 | 1 media            [Esporta giorno v]   |
| +------------------------------------------------------------------------------+ |
| | 15:33  [tel] Chiamata in entrata  Sconosciuti  Lavoro?     0:40   [audio][ZIP]| |
| | 16:33  [wa]  Messaggio WhatsApp   Chat con Test Alpha      4 msg [apri]      | |
| +------------------------------------------------------------------------------+ |
+----------------------------------------------------------------------------------+
```

- Cella giorno: numero + fino a 3 righe di conteggi (chiamate, WhatsApp, minuti). Giorni senza dati:
  numero attenuato, nessun badge. Oggi: bordo accent. Selezionato: fondo `--color-surface-alt`.
- Tap/click cella -> dettaglio giorno in basso (desktop) o drawer full-screen (mobile).
- Riga voce: ora, icona tipo (telefono/messaggio/SMS), etichetta, gruppo (chip colorato), durata/conteggio,
  azioni [audio] (se voce) e [ZIP] (export singola voce). Contatti mascherati come oggi.
- `Esporta periodo`: dropdown giorno/settimana/mese/anno/intervallo -> conferma con intervallo scritto ->
  job con progress -> ZIP (audio + WhatsApp + SMS + manifest SHA-256). Nel cloud il pacchetto contiene
  i file CIFRATI (zero-knowledge); la decifratura resta nell'app con il codice di recupero.

### Tab Gruppi (desktop 1440)

```
+----------------------------------------------------------------------------------+
| TESTIMONE          Calendario  Gruppi  Backup  Versioni  Incidenti                 |
+----------------------------------------------------------------------------------+
| Gruppi fissi                                                                       |
| +----------------+ +----------------+ +----------------+                           |
| | Lavoro         | | Famiglia       | | Amici          |                           |
| | 0 voci         | | 0 voci         | | 0 voci         |       [Crea gruppo]       |
| +----------------+ +----------------+ +----------------+                           |
| Gruppi personalizzati                                                              |
| +-------------------------------------------------------------------------------+ |
| | (nessun gruppo)                                                               | |
| +-------------------------------------------------------------------------------+ |
| Suggeriti per te  (calcolati sul telefono, zero rete)          [Come funziona?]    |
| +-------------------------------------------------------------------------------+ |
| | (in attesa della prima sincronizzazione dal telefono)                         | |
| +-------------------------------------------------------------------------------+ |
```

- I suggerimenti nascono SOLO sul telefono (euristiche su nome chat, frequenza, parole chiave, gruppi
  WhatsApp reali) e arrivano come etichette + conteggi aggregati, mai nomi o numeri. Conferma una tantum
  nell'app; il pannello mostra i gruppi confermati.
- Crea gruppo: nome libero (max 40), colore dal set brand, tipo fisso o libero. Elimina solo gruppi
  liberi (i 3 fissi restano).

### Mobile 360x800 (light/dark)

```
+------------------------------------+
| TESTIMONE                 [menu]   |  header 56px
+------------------------------------+
| Dicembre 2026   [<] [>]            |
| [Tutti v]                [Esporta] |
+------------------------------------+
| LUN MAR MER GIO VEN SAB DOM        |
| [ 1][ 2][ 3][ 4][ 5][ 6][ 7]       |  celle 44x44 min (7 colonne)
| [ 8][ 9][10][11][12][13][14]       |  conteggi come puntini: . chiamate . wa
| ...                                |
+------------------------------------+
| Oggi — 3 dicembre                  |
| 1 voce | 0:40                      |
| +--------------------------------+ |
| |15:33 [tel] Chiamata  Sconosc.  | |  riga 56px
| |      0:40           [audio][ZIP]| |
| +--------------------------------+ |
| |16:33 [wa] 4 messaggi  Test Alpha| |
| |                    [apri]      | |
| +--------------------------------+ |
+------------------------------------+
```

- Drawer giorno full-screen con X in alto a 44px; focus ring visibile; Escape chiude.
- Il menu utente contiene Account, tema, lingua, admin (se role admin) — regola 172: il titolo non si
  tronca mai, le voci non prioritarie stanno nel menu.

### Stati (tutte le viste)

| Stato | Comportamento |
|---|---|
| loading | skeleton delle celle giorno + righe; nessun layout shift |
| empty | calendario con giorni attenuati e riga "Nessuna voce in questo periodo" + CTA Esporta disabilitata |
| errore API | banner rosso con motivo + Riprova; nessun dato inventato (unknown dichiarato) |
| no sessione | login GSI centrato, calendario assente dal DOM (fail-closed, come oggi) |
| export running | bottone disabled + progress "Preparo le voci... N/M" |
| export ok | toast con intervallo + dimensione ZIP + link download |
| export fail | toast rosso con causa; nessun file parziale scaricato |
| suggerimenti pending | card informativa "calcolati sul telefono al prossimo giro" |

### Breakpoint e misure DOPO

| Viewport | Header | Toolbar | Celle giorno | Tap min | Overflow X |
|---|---|---|---|---|---|
| 360x800 | 56 | 2 righe (56+48) | 7 col x 44 | 44 | 0 |
| 390x844 | 56 | 2 righe | 7 col x 48 | 44 | 0 |
| 768x1024 | 60 | 1 riga 56 | 7 col x 96 | 44 | 0 |
| 1440x900 | 60 | 1 riga 56 | 7 col x 148 | 44 | 0 |

Light/dark da token (`--color-*` brand gia' in uso): contrasto AA >= 4.5 sul testo normale, 0
elementi flottanti interattivi fuori da header/menu/modali (regola 99), icone solo lucide.

### Eventi non visivi

- Toast export avviato/completato (aria-live polite), errore (aria-live assertive).
- Nessun suono: superficie web di consultazione, non di cattura.
- Focus: dopo la chiusura del drawer torna alla cella del giorno; dopo il login torna alla vista.

## Cosa NON cambia (vincoli)

- Zero-knowledge: il server continua a conservare solo ciphertext; il pannello non decifra e non stampa
  nomi/numeri; i contatti restano nel vault del telefono (regole 36/39/94).
- Le 5 tab amministrative esistenti restano (Backup/Versioni/Incidenti) — il calendario e i gruppi si
  aggiungono davanti, non sostituiscono i presidi.
- Nessuna spesa, nessun invio, nessuna chiamata in uscita (regole 8/38/191).

## Prossimi passi (ondata pannello)

1. Shell sul template Genoma/LavoraUnBot: header, tab, card, token, lucide, 44px.
2. Calendario mese (dati `track_daily` gia' in D1) + dettaglio giorno (aggregati + backup del giorno).
3. Export periodo: endpoint Worker `GET /api/export?from&to` -> ZIP (file cifrati + manifest SHA-256).
4. Gruppi: D1 `groups` + `group_daily` (aggregati per gruppo, zero PII), tab Gruppi con 3 fissi + liberi
   + Crea gruppo + area suggerimenti (in attesa della sync dal telefono).
5. App (ondata 2): aggiornare il registro con lo stesso disegno + euristiche locali per i suggerimenti.

---

## Calendario app (ladro) — 2026-12-03 sera

Stato: **fatto** (release 0.1.5; commit e deploy li fa la madre).

### Componente scelto (thief-first)

| Repo | Licenza | File esatto | Cosa si adatta | Peso |
|---|---|---|---|---|
| **lukeed/calendarize** | **MIT** | `src/index.js` (v1.1.1) | solo la matrice mese `weeks x 7` (lun-dom con `offset=1`) | **202 B** |
| fullcalendar/fullcalendar | MIT | `index.global.min.js` | — | **282 117 B (275,5 KB)** misurato: scartato (DOM/theme proprio) |
| schedule-x/schedule-x | MIT | `@schedule-x/calendar` | — | build ESM+Preact non prelevata (CSS tema 43 343 B): scartato (runtime proprio) |
| nhn/tui.calendar | MIT | `dist/tui-calendar.min.js` | — | **387 542 B (378,5 KB)** misurato: scartato (troppo grosso) |
| react-big-calendar | MIT | `dist/react-big-calendar.min.js` | — | **299 889 B (292,9 KB)** misurato: scartato (React) |
| cal.com | AGPL | — | — | **scartato: AGPL** |
| Bryntum | commerciale | — | — | **scartato: a pagamento** |

Verdetto: si ruba la **matematica del mese** (202 B, MIT) e si costruisce la vista nel motore esistente
(`shared/render.mjs` + `shared/calendar.mjs`), con i token del brand. Vendorizzato in
`cloud/admin/vendor/calendar/` (`calendarize.mjs`, `LICENSE`, `README.md`); upstream
`lukeed/calendarize` v1.1.1 `src/index.js`, integrita' verificata con sha256 del file vendored.

### Anatomia (DOPO, realizzata)

```
+------------------------------------------------------------------------------+
| Dicembre 2026  [<][>]  [Oggi]     [Voce][WhatsApp][SMS][Media]  [Esporta]     | toolbar
|                                                 [Gruppo] (nascosto: no dato)  |
| LUN   MAR   MER   GIO   VEN   SAB   DOM                                       |
| +-----+ +-----+ +-----+ +-----+ +-----+ +-----+ +-----+                       |
| | 1   | | 2   | | 3   | | 4   | | 5   | | 6   | | 7   |  cella 104px (48 mobile)|
| |     | |     | |• 1  | |     | |     | |     | |     |  badge calls/messages/ |
| |     | |     | |• 4  | |     | |     | |     | |     |  media + minuti (sempre)|
| |     | |     | |1:01 | |     | |     | |     | |     |                       |
| +-----+ +-----+ +-----+ +-----+ +-----+ +-----+ +-----+                       |
| Dicembre 2026: voci 1 | minuti 1 | messaggi 4 | media 1                        |
| [dettaglio giorno] dialog (role=dialog, aria-modal): voci, backup cifrati, [Scarica] |
+------------------------------------------------------------------------------+
```

- Mese in **italiano** (`calendarView.months`/`weekdays`), oggi con bordo accent, selezionato su fondo panel.
- Celle = `<button>` con `aria-label` (giorno + conteggi) e `aria-pressed`; >= 44 px ad ogni breakpoint
  (360 ~45 px/lato, 390 ~49, 768 ~96, 1440 ~148; altezza 48 mobile / 104 desktop).
- Filtri tipo: toggle `aria-pressed` (Voce/WhatsApp/SMS/Media). SMS e' **dichiarato non tracciato**
  (`source:false` in mappa) finche' `track_daily` non porta il contatore: mai uno 0 finto.
- Minuti: mostrati sempre nella cella (non sono un filtro) perche' sono un numero del giorno.
- Dettaglio giorno: soli aggregati della fonte + backup **ciphertext** del giorno con `Scarica`
  (fetch autenticato del blob). Il pannello non decifra mai: zero-knowledge.
- Esporta periodo: giorno/settimana/mese/anno/intervallo -> `GET /api/export?from&to` -> ZIP (store) dei
  backup cifrati + `manifest.json` con SHA-256 e email mascherate. Intervallo libero con due date.
- Gruppo: **predisposto e nascosto** (`data-cal-group hidden`) finche' il dato non esiste (ondata gruppi).

### Misure reali (Playwright headless + stub `/api/state`)

8 combinazioni 360x800 / 390x844 / 768x1024 / 1440x900 x light/dark, snapshot con calls=1,
messages=4, media=1, minutes=1 del giorno corrente:

| Viewport | Tema | Celle | Badge oggi | Overflow X | Tap < 44 | Flottanti | Errori console | Rete 4xx/5xx |
|---|---|---|---|---|---|---|---|---|
| 360x800 | light/dark | 31 | 4 | no | 0 | 0 | 0 | 0 |
| 390x844 | light/dark | 31 | 4 | no | 0 | 0 | 0 | 0 |
| 768x1024 | light/dark | 31 | 4 | no | 0 | 0 | 0 | 0 |
| 1440x900 | light/dark | 31 | 4 | no | 0 | 0 | 0 | 0 |

Screenshot: `%TEMP%/opencode/falco-testimone/calendar-after/tap-<vp>-<tema>.png` (8). Click giorno ->
dialog `open=true`, aggregati presenti, backup `bkp_probe_1` + `Scarica`, Escape chiude (`escapeClosed=true`).

### Test

- `node --test cloud/admin/shared/calendar.test.mjs` -> **10/10**.
- `node --test cloud/admin/shared/engine.test.mjs` -> **11/11**.
- `node --test cloud/worker/test/*.test.mjs` -> **54/54** (incluso export).

### Cosa resta (dichiarato)

1. **Gruppi** (Lavoro/Famiglia/Amici + liberi): toolbar gia' predisposta e nascosta; mancano D1
   `groups`/`group_daily` e le euristiche locali sul telefono. Una voce di mappa quando ci saranno.
2. **SMS**: filtro presente ma dichiarato non tracciato (nessuna colonna in `track_daily`).
3. **Download singolo backup**: via fetch autenticato del blob; il file resta ciphertext (decifratura
   nell'app col codice di recupero).
4. **Multi-mese**: lo snapshot tracking copre la finestra del Worker (30 giorni); i mesi fuori finestra
   restano attenuati senza badge, dichiarati (mai zeri inventati).
