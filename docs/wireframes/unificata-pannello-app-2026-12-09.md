# Wireframe — Testimone "una sola app": pannello speculare all'app

Data: 2026-12-09 · Fase: PRIMA/DOPO con pixel misurati · Scope: pannello web `cloud/admin/` +
allineamento IA con l'app Android.

Misure PRIMA prese sul pannello reale servito da `cloud/admin/serve.mjs` (fixture dichiarata, nessuna
API), Playwright 1.62.1, 4 breakpoint x 2 temi, viewport esatti. Screenshot:
`docs/audit/prima-*.png` e `docs/audit/prima-giorno-*.png`, `docs/audit/prima-messaggi-*.png`.

---

## 0. Il difetto misurato (perche' questo wireframe esiste)

| # | Misura PRIMA (reale) | 360x800 | 390x844 | 768x1024 | 1440x900 |
|---|---|---|---|---|---|
| M1 | Altezza **header** (marchio + salute + fila tab) | **189 px** | 189 px | 189 px | 189 px |
| M2 | Fila tab: larghezza contenuto vs contenitore | **873 / 336 px** (537 px nascosti) | 873 / 366 | 873 / 744 | 873 / 1416 |
| M3 | Y di inizio della **griglia calendario** (contenuto primario) | **1215 px** | 1171 px | 1215 px | 1215 px |
| M4 | Altezza blocco KPI prima del calendario | **257 px** | 257 px | 257 px | 257 px |
| M5 | Player persistente / coda | **assente** | assente | assente | assente |
| M6 | `<audio>`/`<video>` presenti a riposo | 0 | 0 | 0 | 0 |
| M7 | Overflow orizzontale documento | 0 | 0 | 0 | 0 |
| M8 | Tab totali raggiungibili senza scroll | **5 di 8** | 5 di 8 | 8 di 8 | 8 di 8 |

Conseguenze dichiarate:
- a 390x844 il **calendario** (l'oggetto principale del prodotto) inizia a **1171 px**: 1,4 schermate
  sotto la piega. L'utente vede KPI e salute prima del dato che gli serve.
- 3 tab su 8 (Versioni, Premium, Incidenti) sono **fuori schermo** su telefono, senza indicatore di
  scorrimento: esistono ma non si trovano.
- **non esiste il player persistente**: ogni riproduzione e' isolata, e non c'e' modo di scaricare in
  blocco cio' che si sta ascoltando (solo ZIP per periodo dal calendario).

---

## 1. IA unificata: una mappa sola per app e pannello

PRIMA: 8 tab piattaforma-centrica (Calendario, Messaggi, Panoramica, Account, Backup, Versioni,
Premium, Incidenti) in una fila sola.

DOPO: **due gruppi** nella stessa fila, separati da un segmented control: `I MIEI DATI` (5) e
`PIATTAFORMA` (3, solo admin). Le voci corrispondono 1:1 alle schermate dell'app.

| Gruppo | Tab pannello | Schermata app corrispondente |
|---|---|---|
| I miei dati | Calendario | `VaultScreen` (Il registro) |
| I miei dati | Messaggi | `MessagesScreen` |
| I miei dati | Archivio | `ArchiveScreen` + `FoldersScreen` |
| I miei dati | Persone | `FoldersScreen` / `GroupsScreen` / `TargetsScreen` |
| I miei dati | Dispositivi | `DevicesScreen` |
| I miei dati | Premium | `PremiumSheet` + `CloudCard` |
| I miei dati | Guida | `GuideScreen` + `Completeness` |
| Piattaforma | Panoramica, Versioni, Incidenti, Backup, Account | (solo pannello, admin) |

Regola: una funzione che esiste in app **compare nel pannello** con lo stesso nome e la stessa
posizione; cio' che il browser non puo' fare (registrazione di sistema, permessi OS, app lock
biometrico, notification listener) **non si finge**: si dichiara con il suo equivalente.

---

## 2. Shell — PRIMA / DOPO

### PRIMA (misurato, 390x844)

```
y=0    +--------------------------------------------------+
       | TESTIMONE        [salute: non so]      [tema][?] |  36 px
       | dati di esempio, nessuna fonte viva              |  22 px
       |==================================================|   <-- banner fixture
       | Calendario | Messaggi | Panoramica | Account | Ba |  46 px  (scrollW 873)
       |             (3 tab fuori schermo)                  |
y=189  +--------------------------------------------------+
y=314  | [ACCOUNT 3] [BACKUP 5] [SPAZIO 128,4 MB] [VER 2] | 257 px
y=571  | ...card salute / cleaner / retention...           |
y=1171 | <  dicembre 2026  >                               |
       | Lun Mar Mer Gio Ven Sab Dom                       | 248 px
       |  1   2   3   4   5   6   7                        |
y=1419 +--------------------------------------------------+
```

### DOPO (target)

```
y=0    +--------------------------------------------------+
       | TESTIMONE   [1,2 GB / 50 GB]   [cerca] [tema][?]  |  56 px
y=56   | ( I MIEI DATI )  ( PIATTAFORMA )                  |  44 px
y=100  | Calendario  Messaggi  Archivio  Persone ...  ->   |  44 px (scroll + fade)
y=144  +--------------------------------------------------+
y=144  | [ogg: 3 voci] [128,4 MB] [backup 2h fa]  (chip)   |  48 px
y=192  | <  dicembre 2026  >        [filtri] [esporta]     |  40 px
y=232  | Lun Mar Mer Gio Ven Sab Dom                       |
       |  1   2   3   4   5   6   7                        | 248 px
y=480  | ... resto sotto la piega, non sopra                |
y=776  +--------------------------------------------------+
       | [<] [>]  titolo voce — 0:12 / 3:40  [1x] [x]      |  64 px  <-- player fisso
y=840  +--------------------------------------------------+
```

**Pixel guadagnati:** calendario da **1171 px a 232 px** = **939 px** (da 1,4 schermate sotto la piega
a visibile al primo colpo a 390x844). Header da **189 a 144 px** (-45). Tab tutte raggiungibili con
fade + freccia; nessuna voce nascosta senza indizio.

### Zone interattive

| Zona | Azione | Disabilitato quando |
|---|---|---|
| `( I MIEI DATI )` / `( PIATTAFORMA )` | cambia gruppo di tab (persistito) | gruppo con 0 voci visibili (ruolo non admin) |
| Tab | cambia vista, deep-link `?tab=` | durante un export in corso: spinner sul tab |
| Campo `cerca` | apre la ricerca full-text (Ctrl/Cmd+K) | vault bloccato: mostra "sblocca il vault" |
| `[tema]` | chiaro / scuro / automatico | — |
| Chip KPI | apre il dettaglio della sezione | fonte assente: chip grigio con "non tracciato" |
| Player bar | play/pausa, prev/next, seek, velocita', chiudi | coda vuota: la barra non esiste |

---

## 3. Giorno — PRIMA / DOPO

### PRIMA (misurato)

```
+--------------------------------------------------+
| Dettaglio giorno  3 dicembre 2026         [x]     |
| Backup del giorno                          [Scarica]|
| Timeline del giorno                               |
|  - 09:12  Mario Rossi   audio 0:42   [Scarica]    |
|  - 09:40  Mario Rossi   video 1:10   [Scarica]    |
| Totale giorno: 2 voci                             |
| [Esporta periodo] [ZIP] [Stampa/Salva PDF]        |
+--------------------------------------------------+
```
Nessuna riproduzione dal giorno; solo "Scarica". Nessuna selezione multipla.

### DOPO

```
+--------------------------------------------------+
| 3 dicembre 2026        [seleziona: 0] [Scarica tutto]|
| 2 voci · 1:52 · 12,4 MB                          |
+--------------------------------------------------+
| [x] 09:12  Mario Rossi   audio 0:42  [>] [v] [Scarica]|
| [x] 09:40  Mario Rossi   video 1:10  [>] [v] [Scarica]|
| [ ] 10:02  Sara Bianchi  img 2,1 MB  [>]     [Scarica]|
+--------------------------------------------------+
| 2 selezionati  [Riproduci] [Scarica ZIP] [Annulla]|   <-- barra selezione, 56 px
+--------------------------------------------------+
| [<] [>] Mario Rossi — 0:12 / 0:42  [1x] [x]       |   <-- player fisso
+--------------------------------------------------+
```

Stati della riga: `non selezionata` / `selezionata` (fondo `--accent-soft`) / `in riproduzione`
(barra `--accent` a sinistra + icona pausa) / `file mancante` (testo grigio, azioni disabilitate con
motivo "file non presente nel backup") / `tipo non supportato dal browser` (badge "scarica").

---

## 4. Messaggi — PRIMA / DOPO

PRIMA: 6 canali, filtri con conteggi, righe con player inline **uno alla volta**; nessuna selezione,
nessuna coda; `<audio>` distrutto quando si cambia riga.

DOPO:

```
+--------------------------------------------------+
| Canali:  Chiamate(12) Conversazioni(4) Media(31) ...|
| Filtri:  [Tutti 12] [Audio 9] [Video 2] [Img 1]   |
+--------------------------------------------------+
| [x] 09:12  Mario Rossi   0:42   [>] [v] [Scarica] |
| [x] 09:40  Gruppo Cantiere 1:10 [>] [v] [Scarica] |
+--------------------------------------------------+
| 2 selezionati  [Riproduci] [Scarica ZIP]          |
+--------------------------------------------------+
| [<] [>] Gruppo Cantiere — 0:00 / 1:10  [1x] [x]   |
+--------------------------------------------------+
```

Regola d'oro della coda: premendo `>` su una riga si costruisce la coda con **tutte le righe
riproducibili del contesto corrente** (giorno, contatto, thread, filtro) e si parte da quella
toccata. Il tasto successivo scorre la coda, non ricarica la pagina.

---

## 5. Player persistente — 3 breakpoint

| Breakpoint | Altezza barra | Layout |
|---|---|---|
| `< 600 px` (telefono) | **64 px** | `[<][>] titolo — 0:12/3:40 [1x][x]` su 2 righe: titolo sopra, controlli sotto |
| `600-1023 px` (tablet) | **72 px** | `[<][>] titolo — tempo — seek — [1x][x]` su 1 riga |
| `>= 1024 px` (desktop) | **88 px** | barra + mini-copertina + volume + coda a comparsa a destra |

Stati (tutti obbligatori):
1. `idle` — barra assente, nessun pixel occupato.
2. `loading` — titolo visibile, spinner al posto del play, seek disabilitato (decifratura in corso).
3. `playing` / `paused` — icona coerente, `aria-pressed`, tempo corrente che avanza.
4. `ended` — passa da solo alla voce successiva della coda; in coda finita torna `paused` a 0:00.
5. `error` — messaggio in chiaro ("file non leggibile", "formato non supportato"), azione "Scarica".
6. `too_large` — oltre la soglia di sicurezza: nessun play, solo "Scarica" (nessun crash di memoria).
7. `locked` — vault bloccato: la barra mostra "sblocca il vault" e non parte.

Eventi non visivi (contratto suoni): `play` nessun suono; `error` un suono grave singolo; `zip_done`
un suono acuto singolo. Vibrazione solo su telefono per `error`. Rispetto di `prefers-reduced-motion`.

---

## 6. Selezione multipla — stati

| Stato | Barra selezione | Azioni |
|---|---|---|
| 0 selezionati | assente | — |
| 1..N | `N selezionati · M MB` | Riproduci (se almeno 1 audio/video), Scarica ZIP, Annulla |
| tutti | `Tutti i N selezionati` | come sopra + "Deseleziona" |
| in corso | `preparo lo ZIP… n/m` | Annulla (aborta, nessun file parziale) |
| errore | `ZIP non riuscito: <motivo>` | Riprova |
| vault bloccato | `sblocca il vault per scaricare` | Sblocca (apre il campo codice) |

Il download singolo resta **sempre** disponibile sulla riga: la selezione e' un moltiplicatore, non
un requisito.

---

## 7. Tema chiaro/scuro e responsive

- Token in un posto solo (`shared/tokens.mjs` -> CSS custom properties): `--bg`, `--surface`,
  `--surface-2`, `--text`, `--text-muted`, `--border`, `--accent`, `--accent-soft`, `--accent-ring`,
  `--danger`, `--warn`, `--ok`, `--radius`, `--space-1..6`, `--player-h`.
- Nessun colore scritto a mano nei componenti (il presidio e' un test che fallisce su `#rrggbb` fuori
  da `tokens.mjs`).
- Contrasto minimo: 4,5:1 testo, 3:1 grafica e contorni attivi, **verificato su 10 coppie x 2 temi**.
- Soglie: `360` (minimo supportato), `600` (tablet, barra player 72), `1024` (desktop, 88),
  `1440` (ultrawide: contenuto max 1200 px centrato, niente righe lunghe).
- Zero overflow orizzontale a 360/390/768/1440 x chiaro/scuro; tap >= 44 px su tutti i controlli.

---

## 8. Cosa NON si fa (per non fingere parita')

- Non si reimplementa nel browser la registrazione di chiamate/audio di sistema.
- Non si simulano i permessi Android, il notification listener o Shizuku.
- Non si sostituisce l'app lock biometrico con un finto lock: PIN di sessione + blocco chiave.
- Non si dichiarano "trascrizioni" finche' non esistono su entrambi i fronti.
- Non si sposta la decifratura lato server (romperebbe lo zero-knowledge).
- Non si da' al pannello la purge distruttiva dei dati che esistono solo sul telefono.
