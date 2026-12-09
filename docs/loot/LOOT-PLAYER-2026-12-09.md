# LOOT — player persistente, selezione, virtualizzazione, ricerca, token (pannello web Testimone)

Data: 2026-12-09 · Modalita': 360, **sola lettura sul repo Testimone** (nessun file di prodotto
modificato, nessun commit) · Obiettivo: portare `cloud/admin/` (ESM statico, zero bundler, zero npm)
a specchio dell'app Android sui 5 punti richiesti.

---

## 0. Metodo, misure e limiti dichiarati

**Cosa ho letto davvero (verita' misurata, non presunta).**

| File | Cosa ci ho misurato |
|---|---|
| `cloud/admin/index.html` | unico host: `<div id="app">` (riga 31). Nessun contenitore per una barra persistente. |
| `cloud/admin/app.js` (71.770 B) | `:17` import `vault-player`; `:828` `revokeObjectURL` dopo 4 s (download backup); `:1078` `downloadMediaItem`; `:1231-1233` revoke del player attivo; `:1685` `handlePlayMessageMedia`; `:1684-1685` **chiude il player precedente prima di aprirne uno nuovo**; `:1712-1726` `msgState.activePlayer = { id, kind, url, mime, revoke }`. |
| `cloud/admin/shared/render.mjs` (228.619 B) | `:2836` `calTimelineHtml`; `:2841` **`list.slice(0, 200)`**: oltre 200 voci la timeline viene **troncata in silenzio** (non e' virtualizzazione); `:3130` `msgMediaPlayerHtml` (elemento `<audio>/<video>/<img>` costruito come stringa, ricreato a ogni rerender); `:3140/3142/3144/3146` i 4 rami media; `:3203` il player inline dipende da `state.activePlayer`. |
| `cloud/admin/shared/vault-player.mjs` (2.863 B) | `:8` `MAX_MEDIA_BYTES = 200 MB`; `:16` `loadDecryptedMedia` -> `Blob` + `createObjectURL`; `:67` `loadDecryptedAudio`. Tutto il file decifrato in RAM. |
| `cloud/admin/shared/media-kinds.mjs` (6.272 B) | `:113` `checkBrowserMediaSupport` (`canPlayType`), set immagini web-native, HEIC non supportato. |
| `cloud/admin/shared/zip.mjs` (7.584 B) | ZIP STORE + CRC-32 + `safeName` + manifest SHA-256. Costruisce l'archivio **interamente in RAM**. |
| `cloud/admin/shared/theme.mjs` | ruoli (`canvas/surface/elevated/ink/muted/border/primary/accent/danger...`), `CSS_VARS`, `CONTRAST_PAIRS` (`:55`). |
| `cloud/admin/styles.css` (37.244 B) | grep `player|bottom`: **nessuna barra fissa in basso**; `.bar` e' la barra di progresso delle metriche. |
| `app/.../ui/VaultScreen.kt` | `PlayerBar` `:1261`, `rememberTrackPlayer` `:1418`, `class TrackPlayerState` `:1430` (stato: `current/playing/positionMs`, `progressFraction`, `toggle/seekTo/refresh/release`, poll 250 ms). |
| `app/.../ui/MediaPlayerSheet.kt` | ExoPlayer, seek, velocita', zoom immagine, documento, file mancante (righe da `docs/PARITA-WEB-APP-2026-12-07.md` §A5). |
| `app/.../ui/theme/Theme.kt` (138 righe) | `ShiftPalette` `:22-54`: **i valori reali dell'app** (light primary `#047857`, dark primary `#34D399`, dark background `#0B0F14`). |
| `docs/CONTRATTO-DESIGN.md` | **terza** palette: sfondo `#080B10`, superficie `#121A24`, verde `#3DDC97`. |
| `cloud/admin/package.json` | `type: module`, nessuna dipendenza, **nessuno script test**. |
| `cloud/admin/test/*.e2e.mjs` | harness **Playwright** (`PANEL_URL`, 4 viewport x 2 temi, overflow/tap 44/console). |
| `cloud/admin/shared/*.test.mjs` | harness **`node --test`** (motori puri, nessun DOM). |
| `docs/PARITA-WEB-APP-2026-12-07.md` | primo loot (licenze verificate il 2026-12-07). Qui **riverificate** e in parte **corrette** (vedi §6). |

**Cosa non ho potuto misurare.** Il comportamento a runtime nel browser reale (Safari/iOS, memoria,
codec) e la dimensione **gzip** dei file vendorati: `[DA VERIFICARE]` al primo deploy (Cloudflare Pages
comprime, ma non l'ho misurato). Il peso esatto della tree ESM di media-chrome (somma dei moduli) non e'
stato sommato file per file: uso il bundle IIFE, che e' misurato.

**Budget e deviazioni (dichiarate, non nascoste).**

- Chiamate di ricerca GitHub (`search_code`/`search_repositories`/`websearch`): **0**. I candidati erano
  gia' noti e il costo e' tutto nella **verifica**: ho letto i file `LICENSE` reali e ho interrogato
  `api.github.com` + `data.jsdelivr.com` per path e dimensioni esatte.
- Repo toccati: **5** (uno per punto). Il tetto generale e' 3 per workstream: qui i punti sono 5 e
  distinti, quindi l'ho superato di 2 **dichiarandolo**, con 1 file per repo (2 per media-chrome, che e'
  l'unico con due varianti di bundle).
- File `LICENSE` letti alla fonte: 5 su 5. Nessun GPL/AGPL, nessuna licenza non-commerciale.
- Nessuna modifica al repo Testimone. Nessun file scaricato dentro il repo: i comandi di download
  scrivono in `%TEMP%`.

---

## 1. Player persistente con coda continua

### 1.1 Loot

| Campo | Valore misurato |
|---|---|
| Repo | `muxinc/media-chrome` |
| Licenza | **MIT** — `LICENSE` raw: "Copyright (c) 2020 Mux, Inc." + testo MIT standard (verificato 2026-12-09) |
| Versione | `4.19.5` (`package.json`: `"type": "module"`, `"main": "dist/index.js"`) |
| File da copiare | **`dist/iife/index.js`** (bundle IIFE dei componenti core, 178.279 B = **174,1 KB**) — un solo file, `<script>` classico o import ESM di un file che non importa nulla |
| Alternativa | `dist/iife/all.js` (243.131 B = **237,4 KB**) include menu/experimental; `dist/index.js` (2.791 B) e' ESM ma **importa ~40 moduli fratelli** (`./constants.js`, `./utils/time.js`, `./media-controller.js`, ...) -> va copiata l'intera tree `dist/` |
| Dove vive il file | **non in git**: `GET /repos/muxinc/media-chrome/contents/dist` -> **404**. `dist/` e' un artefatto di build: si preleva dal tarball npm/CDN (pin di versione obbligatorio) |
| Componenti utili (file presenti in `dist/`) | `media-controller.js` (36,9 KB), `media-control-bar.js`, `media-play-button.js`, `media-time-range.js` (29,6 KB), `media-time-display.js`, `media-playback-rate-button.js`, `media-seek-backward-button.js`, `media-seek-forward-button.js`, `media-volume-range.js`, `media-keyboard-shortcuts-dialog.js`, `media-loading-indicator.js` |

**Attributi verificati nel codice** (non nel README):

- `media-playback-rate-button` osserva `MediaUIAttributes.MEDIA_PLAYBACK_RATE` e **`Attributes.RATES`**
  -> si configura con `rates="0.5 0.75 1 1.25 1.5 2"`.
- `media-time-display` accetta `showduration` (trovato nel README: `<media-time-display showduration>`).
- `media-controller` osserva `NO_HOTKEYS`, `HOTKEYS`, `DEFAULT_DURATION`, `DEFAULT_STREAM_TYPE`,
  `DEFAULT_SUBTITLES` (da `observedAttributes()` di `dist/media-controller.js`) -> `nohotkeys` per
  disattivare le scorciatoie, `defaultduration` per la durata nota dal manifest.
- Lingue incluse nel pacchetto: `dist/lang/{en,de,es,fr,pt,zh-CN,zh-TW}.js`. **Italiano assente**: le
  etichette di default sono in inglese e vanno sovrascritte (`aria-label` sul componente o slot di
  testo). Il meccanismo esatto di override va confermato al vendor: **`[DA VERIFICARE]`**.

**Cosa media-chrome NON da' (dichiarato, non aggirato).** Non esiste un componente "coda/playlist":
nessun `<media-queue>`, nessun `next()`. Ci sono `seek-backward/forward` (offset), non "traccia
precedente/successiva". La **coda continua** e' quindi il nostro motore, e la specifica e' gia' in casa:
`TrackPlayerState` (`VaultScreen.kt:1430`).

### 1.2 Come si adatta al nostro caso

Il difetto attuale non e' "manca il player": e' che il player **vive dentro l'HTML rigenerato**.
`msgMediaPlayerHtml` (`render.mjs:3130`) emette `<audio controls>` come stringa dentro la timeline; ogni
`calHostsRerender()`/`messagesRerender()` ricrea quell'elemento e la riproduzione muore. Inoltre
`handlePlayMessageMedia` chiude il player precedente (`app.js:1684-1685`). Quindi:

1. **Un solo elemento media, fuori dagli host.** Nuovo `<div id="playerbar">` in `index.html` (fratello di
   `#app`, non figlio), montato **una volta** da `shared/player-bar.mjs`. Nessun rerender del pannello lo
   tocca: la riproduzione sopravvive ai cambi tab/giorno/filtro.
2. **Motore puro separato**: `shared/player-queue.mjs` (mappa + motore, testabile con `node --test`).
   API proposta: `createQueue({ items, index })` con stato `{ items, index, current, playing, positionMs,
   durationMs, rate }`, metodi `setItems(items, keepCurrentId)`, `play(id)`, `next()`, `prev()`,
   `toggle()`, `seekFraction(f)`, `setRate(r)`, `close()`; eventi `change` (titolo+contesto+indice),
   `time` (posizione/durata), `state` (playing/loading/error), `ended`.
3. **Coda = la lista visibile.** Chi chiama `play` passa l'**array ordinato della vista corrente**
   (`calData.items` del giorno, o il risultato filtrato di `msgData`/thread): cosi' "successivo" continua
   dentro il giorno, il contatto e il thread senza codice speciale, come `PlayerBar` fra le voci del giorno.
4. **Controlli = media-chrome sopra lo stesso `<audio>`.** La barra usa
   `<media-controller audio nohotkeys>` + `<media-control-bar>` con `media-play-button`,
   `media-time-range`, `media-time-display showduration`, `media-playback-rate-button rates="0.5 ... 2"`,
   `media-volume-range`. Precedente/successivo restano **bottoni nostri** (media-chrome non li ha): icone
   `skip-back`/`skip-forward` da aggiungere al registro unico `shared/icons.mjs` (regola: una sola
   libreria icone, nomi lucide).
5. **Decifratura pigra, non eager.** Si decifra solo la voce corrente e (al massimo) la successiva;
   quando si avanza si chiama `revoke()` della precedente (`app.js:1231` e' gia' il pattern giusto).
   Con il cap a 200 MB (`vault-player.mjs:8`) due file in RAM sono 400 MB: **prefetch massimo 1** e solo
   se `sizeBytes < 25 MB`.
6. **Titolo + contesto**: la barra mostra `contactName/thread` (prima riga) e `kind · data · durata`
   (seconda), come `PlayerBar` (`VaultScreen.kt:1261`) che mostra contatto e `formatDuration`.
7. **Chiudi** = `queue.close()` -> `revoke()` + `audio.removeAttribute('src')` + `load()` per liberare
   il buffer, poi si nasconde la barra (`hidden`), senza lasciare il `<audio>` con un blob vivo.
8. **Video**: stesso controller, ma l'elemento `<video playsinline>` va spostato nel pannello di dettaglio
   (non in una barra da 64 px). La barra resta audio-first: per un video mostra titolo + "Apri" e la coda
   continua al termine (`ended`), come fa `MediaPlayerSheet` quando chiude.
9. **Tastiera**: `media-controller` porta Space/k, mute, seek con frecce, rate con `<`/`>` (test
   `media-controller-hotkeys.spec.ts`, §1.3). Le nostre scorciatoie globali non devono duplicarle: si
   lasciano a media-chrome e si aggiungono solo `j/k` o `n/p` per la coda, con `nohotkeys` se il focus e'
   in un campo di testo.

Scheletro (nel report, non nel repo):

```html
<div id="playerbar" hidden aria-label="Player">
  <media-controller audio nohotkeys>
    <audio slot="media" preload="metadata"></audio>
    <media-control-bar>
      <button data-q-prev aria-label="Precedente">...</button>
      <media-play-button aria-label="Riproduci o metti in pausa"></media-play-button>
      <button data-q-next aria-label="Successivo">...</button>
      <media-time-display showduration></media-time-display>
      <media-time-range></media-time-range>
      <media-playback-rate-button rates="0.5 0.75 1 1.25 1.5 2"></media-playback-rate-button>
      <media-volume-range></media-volume-range>
      <button data-q-close aria-label="Chiudi player">...</button>
    </media-control-bar>
  </media-controller>
  <div class="pb-meta"><b data-q-title></b><span data-q-context></span></div>
</div>
```

### 1.3 Test che il repo porta con se'

| Path | Copre |
|---|---|
| `test/unit/media-controller-hotkeys.spec.ts` (37.784 B) | Space/k play-pause, `m` mute, `f` fullscreen, `c` captions, `p` PiP, seek avanti/indietro con **clamp a 0** e "current time sconosciuto = 0", `keyboardbackwardseekoffset`/`keyboardforwardseekoffset`, volume con frecce e **clamp 0..1**, rate con `<`/`>` **clampato al range**, tasti su discendenti, `preventDefault` solo dove serve (non sulle range), modifica meta/alt/ctrl ignorata, keyup solo dopo keydown, `keysused`/`keysUsed`, blocklist, `nohotkeys` anche a meta'-pressione, `Shift+?` dialogo, disconnect. |
| `test/unit/media-controller.spec.ts` (23.859 B) | attributi/proprieta' del controller, store di default, fullscreen element, default stream type/duration. |
| `test/unit/media-play-button.spec.ts` (4.237 B) | stato play/pausa e label. |
| `test/unit/media-playback-rate-button.spec.ts` (1.383 B) | ciclo delle velocita'. |
| `test/unit/media-volume-range.spec.ts` (7.694 B) | range volume, mute. |
| `test/unit/media-keyboard-shortcuts-dialog.spec.ts` (14.858 B) | dialog accessibile delle scorciatoie. |
| `test/unit/media-error-dialog.spec.ts` (4.507 B) | errore media dichiarato all'utente. |
| `test/unit/media-loading-indicator` (in `test/unit/`, `media-container.spec.ts` 4.137 B) | stato di caricamento. |

Casi limite che ci portiamo dietro: **clamp** di seek e volume, **tempo sconosciuto**, **modificatori**,
**keyup orfano**, **disconnessione** del controller, **rate fuori range**. Da replicare nei nostri test di
`player-queue.mjs`: coda vuota, indice oltre il fondo, `next()` sull'ultimo (stop pulito), `prev()` sul
primo (resta), `seekFraction(0/1/NaN)`, `setRate(0.25/3)` (clamp 0.5-2), `close()` idempotente,
`revoke` chiamato **esattamente una volta** per voce.

### 1.4 Rischi e trappole misurati

1. **Shadow DOM e CSS.** I componenti sono custom elements con shadow root: il nostro `styles.css` non li
   raggiunge, **ma le custom properties si ereditano** attraverso il confine -> `--accent`, `--fg`,
   `--panel` funzionano gia'. Ogni altra regola (bordi, padding interni) va fatta con le variabili esposte
   dal componente (`--media-*`) o non si applica.
2. **Etichette in inglese.** `dist/lang/` non ha `it`. Senza override, uno screen reader legge "play".
   Va imposto `aria-label` italiano su ogni componente: e' un requisito di prodotto (36 lingue), non un
   dettaglio.
3. **Peso.** 174 KB (IIFE core) prima di gzip. Su 3G lento e' un secondo in piu' al primo paint: caricarlo
   **dopo** il render iniziale (`import()` dinamico quando si apre il primo media), non nell'entry.
4. **iOS/Safari.** `playsinline` obbligatorio per il video (altrimenti fullscreen automatico); il
   fullscreen su iPhone e' limitato (`webkitEnterFullscreen`), il bottone fullscreen va nascosto dove non
   supportato. L'autoplay resta bloccato: il primo `play()` deve stare dentro un gesto utente — la coda
   **non** puo' partire da sola al cambio traccia senza interazione (Safari rifiuta la promise).
5. **`ended` non arriva se il file e' corrotto.** Con AES-GCM un chunk non autentico fa fallire la
   decifratura prima del media: l'errore va mostrato nella barra (`state=error`) e la coda **non** deve
   avanzare in loop (guardia anti-ciclo: se `next()` fallisce, stop).
6. **Doppio `revoke`.** Se la barra viene chiusa mentre un `loadDecryptedMedia` e' in volo, il `revoke`
   arriva su un URL non ancora creato: serve un token di generazione (`seq`) come fa il test esistente
   (`shared/vault-player.test.mjs` usa `blob:mem-${++seq}`).

---

## 2. Selezione multipla + download massivo (ZIP)

### 2.1 Loot

| Campo | Valore misurato |
|---|---|
| Repo | `Touffy/client-zip` |
| Licenza | **MIT** — `LICENSE.txt` raw: "Copyright 2020 David Junger" + testo MIT (verificato 2026-12-09); `api.github.com` riporta `spdx_id: MIT` (concorde) |
| Versione | repo `master` = `2.6.0`; su npm l'ultima pubblicata misurata e' `2.4.6` (pin a una delle due, non "latest") |
| File da copiare | **`index.js`** (6.334 B = **6,2 KB**), ESM puro, `"type": "module"`, `"exports": "./index.js"`, **zero dipendenze** |
| Secondario | `index.d.ts` (2.752 B) per i tipi; `worker.js` (6.306 B) e' la variante IIFE (`globalThis.downloadZip`) da usare dentro un Web Worker |
| Dove vive il file | repo: `index.js` alla radice (artefatto committato, generato con esbuild+terser da `src/index.ts`). Build **non necessaria**: si copia l'output |
| API misurata su `index.d.ts` | `downloadZip(files: ForAwaitable<...>, options?): Response` (**ritorna subito una `Response`**, il corpo e' uno stream) · `makeZip(files, options?): ReadableStream<Uint8Array>` · `predictLength(files): bigint` · `Options.metadata` (per sovrascrivere le lunghezze) · `Options.buffersAreUTF8` (bit 11 del flag lingua) |

**Perche' non basta il nostro `zip.mjs`.** Il nostro motore e' corretto (STORE + CRC-32 + `safeName` +
manifest SHA-256) ma **materializza l'archivio intero in memoria**: 5.000 note vocali da 200 KB = 1 GB di
ZIP in RAM -> crash del tab. `client-zip` scrive **in streaming**: il picco e' un file alla volta, e
supporta ZIP64 (misurato: i test parlano di `ZIP version 4.5`, `zip64ExtraField`, archivi > 4 GB).

### 2.2 Come si adatta al nostro caso

1. **Selezione = motore puro**, `shared/selection.mjs`: `createSelection({ onChange })` con
   `toggle(id, { shift })`, `selectRange(orderedIds, fromId, toId)`, `clear()`, `has(id)`, `size`,
   `ids()`. Lo `shift` usa l'ordine della vista corrente (quello che gia' produce `calTimelineHtml`).
   Test: doppio toggle, shift inverso (dal basso verso l'alto), selezione dopo un filtro (gli id spariti
   restano? -> **si scartano**, la selezione e' per id presenti), 0 elementi, 10.000 id.
2. **Barra di selezione**: `N selezionati` + `Riproduci selezione` (= `queue.setItems(selected)` +
   `play` sul primo) + `Scarica ZIP` + `Deseleziona`. Compare solo con `size > 0`, `role="region"`
   `aria-live="polite"`, tap >= 44 px (il gate `parity.e2e.mjs` lo misura gia').
3. **Scarica tutto**: stesso bottone con `items = vista corrente` (giorno/contatto/thread/tutto). Nessun
   codice duplicato: cambia solo la sorgente dell'array.
4. **ZIP in streaming con manifest**: generatore asincrono che decifra **una voce alla volta**, calcola
   SHA-256 con `crypto.subtle.digest` **prima** di cedere i byte, e produce
   `{ name: safeName(...), input: new Blob([bytes], { type }), size: bytes.length }`. Il manifest
   (`manifest.json` con `path/sha256/bytes`) si accoda come **ultima** entry: la garanzia di oggi resta,
   il picco di RAM no.
5. **Nomi**: `safeName` di `zip.mjs` resta l'unico punto che rende i nomi salvabili (Windows/macOS/Linux).
   `client-zip` non sanifica nulla: se gli passi `../x` scrive `../x` nel path interno.
6. **Content-Length**: con un generatore non si conosce la lunghezza in anticipo. Due strade: (a) niente
   `Content-Length` (la barra di download del browser mostra "dimensione sconosciuta"), (b) `metadata`
   con `size` noto dal manifest, che richiede di leggere prima tutti i `sizeBytes` (economico: sono
   metadati gia' in RAM). Consiglio: (b) quando tutti gli `entry.sizeBytes` sono presenti, altrimenti (a).
7. **Progresso**: `downloadZip` ritorna una `Response`; per una barra di avanzamento serve
   `makeZip` + `response.body.pipeThrough(...)` o contare le voci cedute dal generatore. Il contatore per
   voce e' sufficiente e piu' semplice del conteggio byte.
8. **Zero-knowledge**: il Worker non vede nulla, la decifratura resta nel browser e il plaintext non tocca
   disco ne' IndexedDB. `client-zip` lavora su `Blob`/`Response` in memoria: compatibile.
9. **Fallback**: se `downloadZip` non e' disponibile (browser senza `ReadableStream`), si usa il nostro
   `zip.mjs` con il vecchio cap (es. 200 voci / 300 MB) e messaggio esplicito "scarica a blocchi".

### 2.3 Test che il repo porta con se'

| Path | Copre |
|---|---|
| `test/zip.test.ts` (12.363 B) | header locale file/cartella, merge dei flag extra, **data descriptor** e **data descriptor ZIP64**, header centrale, `zip64ExtraField` con ordine originale/compresso, `DEFLATE` solo per file compressi, `contentLength` **accurato su archivio grande** e **senza errori su file di lunghezza zero**, bit 11 UTF-8 (nome Buffer valido/non valido/forzato), versione 2.0 vs 4.5, puntatori a extra field da 28 byte. |
| `test/crc32.test.ts` (980 B) | CRC-32 su vettori noti. |
| `test/datetime.test.ts` (405 B) | data/ora DOS. |
| `test/metadata.test.ts` (3.124 B) | `metadata`/`predictLength`, override di nome/data/dimensione. |
| `test/compress.test.ts` (3.783 B) | DEFLATE su stream. |
| `test/integration.test.ts` (9.210 B) | end-to-end su archivio reale. |
| `test/APPNOTE.TXT` (171.326 B) | specifica PKWARE usata come riferimento. |

Casi limite da replicare da noi: 0 file, 1 file da 0 byte, nome con `/`, nome con caratteri DOS riservati,
10.000 voci, voce > 4 GB (ZIP64), `sizeBytes` mancante nel manifest, errore di decifratura a meta' stream
(lo ZIP deve fallire in modo visibile, non produrre un archivio troncato valido).

### 2.4 Rischi e trappole misurati

1. **Doppia copia dei byte.** `new Blob([bytes])` copia: su 50 MB si vede. Per i file grandi meglio
   `new Response(bytes)` (che il `.d.ts` accetta come `InputWithMeta`) o passare il `Blob` prodotto da
   `loadDecryptedMedia` direttamente.
2. **Nessun manifest in client-zip.** Se qualcuno sostituisce `zip.mjs` "perche' tanto fa lo ZIP", si
   perde SHA-256 e verifica: e' una regressione di garanzia, non un refactor. Va scritto nel commento del
   file e coperto da un test che fallisce se il manifest manca.
3. **ZIP64 e Windows Explorer.** Archivi > 4 GB o > 65.535 voci: lo ZIP64 e' corretto ma il "Estrai" di
   Windows 10/11 recente lo gestisce; versioni vecchie no. Meglio **spezzare** per anno/contatto sopra
   una soglia (es. 2 GB) e dirlo all'utente.
4. **Memoria comunque alta su un file.** Il picco e' la voce piu' grande decifrata: con il cap a 200 MB
   serve il prefiltro `sizeBytes > soglia -> escludi e dichiara` (non silenzioso).
5. **Compressione inutile.** Le note vocali (opus/m4a) sono gia' compresse: DEFLATE le gonfia di CPU e non
   le riduce. Usare STORE (come fa `zip.mjs`).
6. **`predictLength` e' `bigint`.** Se lo si usa per `Content-Length` va convertito e confrontato con i
   limiti del browser; un `Number` troppo grande perde precisione.

---

## 3. Liste virtualizzate (migliaia di righe)

### 3.1 Loot

| Campo | Valore misurato |
|---|---|
| Repo | `NeXTs/Clusterize.js` |
| Licenza | **MIT** — `LICENSE` raw: "The MIT License (MIT) Copyright (c) 2015 Denis Lukov" (verificato 2026-12-09) |
| Versione | `1.0.0` (banner nel file: `Clusterize.js - v1.0.0 - 2023-01-22`) |
| File da copiare | **`clusterize.min.js`** (6.440 B = **6,3 KB**) + `clusterize.css` (991 B = **1,0 KB**) |
| Alternativa leggibile | `clusterize.js` (12.650 B) non minificato, se vogliamo estrarre l'algoritmo invece di vendorare |
| Dove vive il file | radice del repo (committato). Nessuna build, UMD (`module.exports` / AMD / `this.Clusterize`) |
| API | `new Clusterize({ rows, scrollId, contentId, rows_in_block, block_height, tag, show_no_data_row, no_data_text })`, poi `update(rows)`, `refresh(force)`, `destroy()`, `getRowsAmount()` |

**Perche' non e' la scelta finale cosi' com'e'.** Clusterize assume **altezza di riga fissa**
(`block_height`) e riempie i cluster con `innerHTML`. Le nostre righe della timeline hanno `msg-body`
multiriga (testo del messaggio) e i thread hanno intestazioni: altezze variabili -> i "cluster" ballano e
la scrollbar scatta. Inoltre **il repo non ha test** (radice: solo `LICENSE`, `README.md`,
`clusterize.css`, `clusterize.js`, `clusterize.min.js`, `externs.js`, `package.json`).

### 3.2 Come si adatta al nostro caso

1. **Si prende l'algoritmo, non il file.** `shared/virtual-list.mjs` con una funzione pura:
   `virtualWindow({ scrollTop, viewportHeight, rowHeight, count, overscan = 6 }) -> { start, end, padTop,
   padBottom, total }`. E' la stessa matematica di Clusterize (`rows_in_block` + `block_height`) ma
   restituisce **numeri**, non HTML: testabile con `node --test`, zero DOM.
2. **Il render resta nostro.** `render.mjs` produce gia' righe come stringhe (`caltTimelineHtml`): si
   estrae `calRowHtml(it)` e si costruiscono solo le righe `start..end`. I `data-*` (`data-calt-id`,
   `data-msg-play`, `data-dl-media`) restano identici -> **i gestori delegati su `document` continuano a
   funzionare** senza riscrivere il wiring (`app.js:1738+`).
3. **Il cap silenzioso sparisce.** Oggi `render.mjs:2841` fa `list.slice(0, 200)`: oltre 200 voci l'utente
   **non vede** il resto e nessuno glielo dice. La virtualizzazione lo sostituisce con "tutte le righe,
   solo quelle visibili nel DOM".
4. **Altezza**: due modalita'. (a) righe a altezza fissa (elenco chiamate, media, contatti: `56px`) ->
   finestra esatta; (b) righe variabili (timeline con corpo messaggio) -> `rowHeight` = media misurata e
   `overscan` piu' alto (10), oppure si accorcia il `msg-body` a 2 righe con "espandi" (che rende
   l'altezza fissa e toglie il problema).
5. **Contenitore**: `scrollId` = il `.tablewrap`/`.caltimeline` padre con `overflow:auto` e altezza
   definita (su mobile `calc(100dvh - header - playerbar)`); `contentId` = il `<ul>` interno.
6. **Spacer**: `padTop`/`padBottom` come `padding-top`/`padding-bottom` del content, oppure due `<li>`
   segnaposto con `aria-hidden="true"`.
7. **Selezione e ricerca** lavorano sugli **id di tutti gli item**, non sulle righe renderizzate: la
   checkbox di una riga non visibile resta coerente perche' lo stato vive in `selection.mjs`.
8. **`IntersectionObserver`** per il caricamento incrementale delle anteprime (miniature immagine) dentro
   la finestra: nessuna `<img>` fuori schermo.
9. **a11y**: `role="list"`/`listitem`, `aria-setsize`/`aria-posinset` sulle righe (il totale e' noto), e
   un annuncio `aria-live` quando cambia il numero di risultati del filtro.

### 3.3 Test che il repo porta con se'

**Nessuno.** `NeXTs/Clusterize.js` non contiene test (verificato: contenuto della radice elencato sopra).
Quindi i test li scriviamo noi su `virtualWindow`, con i casi che il repo non copre: `count = 0`,
`count = 1`, `scrollTop = -10` (clamp a 0), `scrollTop` oltre il totale, `rowHeight = 0` e `NaN`
(-> errore esplicito, non divisione per zero), viewport piu' piccola di una riga, `count = 100000` con
verifica che `end - start <= ceil(viewport/rowHeight) + 2*overscan`, idempotenza (`start/end` uguali a
parita' di input).

### 3.4 Rischi e trappole misurati

1. **Altezza variabile**: e' il rischio numero uno (sopra). Se le righe cambiano altezza dopo il render
   (immagine caricata, testo espanso) la finestra va ricalcolata: `ResizeObserver` sul content, non
   `setTimeout`.
2. **Scroll iOS**: il momentum scroll su iOS non emette `scroll` a ogni frame; un `requestAnimationFrame`
   con coalescing evita righe bianche durante il flick.
3. **`innerHTML` per riga**: le nostre stringhe passano da `esc()`; se si copia il codice di Clusterize
   cosi' com'e' si perde quella garanzia (XSS su un `mediaName` con `<`).
4. **Focus**: se l'utente tabba su un bottone di una riga che esce dalla finestra, il focus si perde.
   Presidio: la finestra non deve mai rimuovere l'elemento con `document.activeElement` (guardia esplicita).
5. **`dvh` e barra del player**: con la barra fissa in basso l'altezza utile cambia; va usata una
   variabile CSS (`--playerbar-h`) aggiornata all'apertura/chiusura, altrimenti l'ultima riga resta coperta.

---

## 4. Ricerca full-text client-side sui metadati decifrati

### 4.1 Loot

| Campo | Valore misurato |
|---|---|
| Repo | `lucaong/minisearch` |
| Licenza | **MIT** — `LICENSE.txt` raw: "Copyright 2022 Luca Ongaro" + testo MIT (verificato 2026-12-09) |
| Versione | `7.2.0` |
| File da copiare | **`dist/es/index.js`** (78.014 B = **76,2 KB**) — ESM **gia' bundle-ato** (verificato: nessun `import` in testa, `SearchableMap`/`TreeIterator` inclusi) |
| Alternativa | `dist/umd/index.js` (86.348 B = 84,3 KB) se servisse uno `<script>` classico |
| Dove vive il file | **non in git**: `contents/dist` -> 404. Artefatto di build pubblicato su npm: si preleva dal CDN con pin di versione |
| API | `new MiniSearch({ fields, storeFields, tokenize, processTerm, searchOptions, extractField })`, `addAll`, `add`, `discard`, `removeAll`, `search(q, opts)`, `autoSuggest(q, opts)`, `has(id)` |

**Perche' MiniSearch e non altro.** E' l'unico della lista con **test propri molto estesi**, indice in
RAM (nessuna persistenza: obbligatorio per lo zero-knowledge), fuzzy + prefix + boost per campo, e un
singolo file ESM senza dipendenze. Le alternative (FTS5 in wasm, Orama) aggiungono wasm/build o un
modello dati esterno.

### 4.2 Come si adatta al nostro caso

1. **Indice in RAM, mai su disco.** `shared/search-index.mjs`: `buildIndex(items)` al termine di
   `loadMessagesFromVault` (`app.js:1340`), `clearIndex()` dentro `lockVaultMemory` (`app.js:1237`) e
   anche su `visibilitychange` se l'auto-lock e' attivo. `removeAll()` + azzeramento del riferimento.
2. **Campi**: `id`, `title` (nome file/oggetto), `contact` (thread/contatto), `kind` (audio/video/
   immagine/documento/chiamata/sms), `body` (testo del messaggio), `date` (ISO, per ordinare).
   `storeFields: ['id','at','kind','thread']` per rendere i risultati senza rileggere l'array.
3. **Boost e opzioni**: `searchOptions: { boost: { contact: 2, thread: 2, body: 1 }, prefix: true,
   fuzzy: 0.2, combineWith: 'AND' }`. La ricerca parte a **>= 2 caratteri**, debounce 120 ms.
4. **Italiano**: il tokenizer di default spezza su non-alfanumerici ma **non toglie gli accenti**.
   `processTerm: (t) => t.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '')` cosi'
   "perche'" trova "perché". Le stopword non servono (i documenti sono corti).
5. **Risultati = id**: la ricerca restituisce `id` + `score`; il render passa gli id a `selection.mjs` e
   alla lista virtualizzata. Nessun HTML costruito dentro il motore.
6. **Evidenziazione**: si evidenzia **solo la riga visibile** (la finestra), con un match sul termine
   normalizzato: evidenziare 10.000 righe costerebbe piu' della ricerca stessa.
7. **Limiti**: cap dell'indice a un numero di documenti dichiarato (es. 50.000) con messaggio "affina il
   periodo" oltre soglia; il periodo si filtra **prima** di indicizzare (si indicizza il mese aperto, non
   tutto l'archivio).
8. **Nessuna chiamata di rete**: la ricerca e' 100% client-side, coerente con la decifratura in RAM e con
   l'assenza di API di ricerca lato Worker.

### 4.3 Test che il repo porta con se'

| Path | Copre |
|---|---|
| `src/MiniSearch.test.js` (80.884 B, Jest) | **campi mancanti** nel documento, **ID duplicato**, `extractField` custom, **termini falsy rifiutati**, conversione a stringa prima della tokenizzazione, `stringifyField` custom, passaggio di documento/nome campo a extractField e tokenizer, `processTerm` che espande un termine in piu' termini, `remove`/`removeAll` con **pulizia completa** dei termini, **non rimuove termini di altri documenti**, ri-aggiunta dello stesso id, campi con nomi uguali a proprieta' di `Object.prototype`, **non riassegna gli id**, warning di possibile corruzione dell'indice, logger custom, `discard`, `vacuum` automatico, indice lasciato coerente dopo il discard. |
| `src/SearchableMap/SearchableMap.test.js` (10.781 B) | mappa ordinata, iteratori, fuzzy search. |
| `src/SearchableMap/fuzzySearch.ts` (3.842 B) | distanza di edit usata dal fuzzy. |

Casi limite da replicare da noi: query vuota, query di 1 carattere, query con solo spazi, accenti
(`perché`/`perche`), maiuscole, apostrofi (`l'ho`), numeri di telefono con `+39` (il tokenizer li spezza:
serve `tokenize` custom o campo `phone` separato con solo cifre), 50.000 documenti (tempo di build),
`clearIndex()` chiamato due volte (idempotente), ricerca dopo il lock (deve restituire vuoto, non
esplodere).

### 4.4 Rischi e trappole misurati

1. **Plaintext in RAM.** L'indice contiene i metadati in chiaro: stessa esposizione del media decifrato,
   ma va **dichiarato** e va svuotato al lock. Mai in `localStorage`/`sessionStorage`/IndexedDB.
2. **Memoria.** Un indice MiniSearch e' tipicamente diverse volte il testo indicizzato: 50.000 documenti
   corti sono decine di MB. Il cap e la scelta del periodo non sono optional.
3. **Costo di build.** `addAll` su decine di migliaia di documenti blocca il thread: farlo in un
   `requestIdleCallback` a blocchi da 500 documenti, o in un Worker (senza `worker.js`: MiniSearch e' ESM
   e si importa in un modulo worker).
4. **Accenti e telefono.** Senza `processTerm` la ricerca italiana sembra rotta; senza un campo cifre la
   ricerca per numero non trova nulla. Sono due test che devono fallire sul codice "ingenuo".
5. **Risultati e selezione.** Se l'utente seleziona 3 risultati e poi cambia query, la selezione resta per
   id (giusto) ma "Scarica ZIP" deve scaricare la selezione, non i risultati: la barra deve dire cosa
   scarica ("3 selezionati" vs "12 risultati"). Ambiguita' da chiudere nel copy.

---

## 5. Design token condivisi chiaro/scuro

### 5.1 Loot

| Campo | Valore misurato |
|---|---|
| Repo | `argyleink/open-props` |
| Licenza | **MIT** — `LICENSE` raw: "MIT License Copyright (c) 2021 Adam Argyle" (verificato 2026-12-09) |
| Versione | `1.7.23` (`package.json`: `"license": "MIT"`, `"style": "open-props.min.css"`) |
| File da copiare | **`open-props.min.css`** (29.566 B = **28,9 KB**) per i token globali; **`open-props.shadow.min.css`** (29.545 B = 28,9 KB) se servono **dentro gli shadow root** (media-chrome) |
| Sottoinsiemi utili | `sizes.min.css` (1.645 B), `shadows.min.css` (3.100 B), `easings.min.css` (5.504 B), `borders.min.css` (1.285 B), `colors-hsl.min.css` (6.325 B) |
| Dove vive il file | radice del pacchetto npm (non nel repo git: la radice git ha `src/props.*.css` e `package.json`; i `.min.css` sono generati e pubblicati). `[DA VERIFICARE]` la presenza dei `.min.css` nel tarball al momento del vendor (su jsdelivr ci sono, misurati) |
| Test | `test/basic.test.cjs` (4.784 B) |

**Cosa ho misurato sul nostro repo: tre palette, tre "primari".** Questo e' il vero problema del punto 5,
non la mancanza di una libreria.

| Ruolo | App (`ui/theme/Theme.kt:22-54`) | Pannello (`shared/theme.mjs`) | Contratto design (`docs/CONTRATTO-DESIGN.md`) |
|---|---|---|---|
| primario chiaro | `#047857` (verde) | `#0A69D0` (blu) | `#3DDC97` (verde) |
| sfondo chiaro | `#F8FAFC` | `#F4F6FF` | `#080B10` (e' un fondo scuro) |
| superficie chiara | `#FFFFFF` | `#FFFFFF` | `#121A24` |
| testo chiaro | `#0F172A` | `#0B1B45` | `#EEF2F7` |
| bordo chiaro | `#475569` | `#E3E8F7` | `#22303F` |
| errore | `#B91C1C` | `#DC2626` | `#F87171` |
| sfondo scuro | `#0B0F14` | `#0B1220` | `#080B10` |
| primario scuro | `#34D399` | `#6FB0FF` | `#3DDC97` |

In piu': `theme.mjs:55` dichiara `CONTRAST_PAIRS` con il commento "se una coppia scende sotto soglia, il
test fallisce", ma **nessun test usa `CONTRAST_PAIRS` ne' `contrastRatio`** (grep su `cloud/admin`: solo
`theme.mjs`). La garanzia AA oggi e' **non verificata**, nonostante il commento.

### 5.2 Come si adatta al nostro caso

1. **Un solo punto che cambia (regola 48): `shared/theme.mjs`.** Non si importa `open-props.min.css` in
   blocco: sarebbe una **seconda** fonte di verita' e le sue palette non c'entrano con il prodotto. Si
   copiano **solo i nomi delle scale** (spazio `--size-*`, raggi, tipografia, easing) e i valori si
   scrivono nella mappa.
2. **Si estende la mappa**, non il CSS: aggiungere in `theme.mjs` i gruppi `SPACE` (4/8/12/16/24/32),
   `TYPE` (12/13/15/17/22/28), `RADII` (gia' presente: 6/10/14) ed emetterli in `themeVars()` come
   `--s1..--s6`, `--t1..--t6`, `--r-sm/md/lg`. `styles.css` usa gia' `--s2/--s4`: la mappa li governa.
3. **Tabella di corrispondenza Material -> CSS**, per far combaciare app e pannello:
   `primary -> --accent`, `onPrimary -> --ink`, `primaryContainer -> --cam`, `secondary -> --accent2`,
   `background -> --bg`, `surface -> --panel`, `surfaceVariant -> --panel2`,
   `onSurfaceVariant -> --muted`, `outline -> --line`, `error -> --na`, `onError -> --ink`.
   La tabella va **nel codice** (export `MATERIAL_ROLE_MAP`), non in un documento: cosi' un test la legge.
4. **Chi vince sui valori**: l'app. `ShiftPalette` e' cio' che l'utente vede sul telefono e negli store;
   il pannello deve adottare il **verde** (`#047857` / `#34D399`) e i fondi `#F8FAFC` / `#0B0F14`, e
   `docs/CONTRATTO-DESIGN.md` va riscritto per **puntare** a `theme.mjs` invece di ripetere colori.
   E' una decisione di prodotto (l'owner puo' scegliere il contrario): la conseguenza tecnica e' la stessa,
   **una** palette e due emettitori (CSS vars + `ShiftPalette`).
5. **Test AA finalmente reale**: `shared/theme.test.mjs` che itera `CONTRAST_PAIRS` in entrambi i temi e
   fallisce sotto 4.5, piu' un test che verifica che ogni ruolo di `CSS_VARS` esista in `styles.css`
   (gia' dichiarato nel commento, mai implementato).
6. **Shadow DOM**: le custom properties **attraversano** lo shadow boundary. Per i componenti
   media-chrome basta che `#playerbar` (o `:root`) esponga le stesse variabili. Se un componente usasse
   nomi propri (`--media-primary-color`), si mappano in `player-bar.mjs` con un piccolo `style.setProperty`.
   `open-props.shadow.min.css` serve solo se si vuole un set completo **dentro** la shadow root.
7. **Tema del player**: la barra usa `--panel` (superficie), `--line` (bordo alto), `--ink` (titolo),
   `--muted` (contesto), `--accent` (range/track). Nessun colore letterale: e' la regola che rende il
   pannello identico all'app in chiaro e scuro senza doppio lavoro.
8. **Nessun token in JS duplicato**: `themeVars()` e' l'unico emettitore; il player e i nuovi moduli non
   devono contenere `#RRGGBB`.

### 5.3 Test che il repo porta con se'

| Path | Copre |
|---|---|
| `test/basic.test.cjs` (4.784 B) | coerenza tra sorgenti e CSS generato (presenza delle proprieta' attese). |

E' poco: il valore di open-props qui e' **di nomenclatura**, non di test. I test veri sono i nostri:
contrasto AA su `CONTRAST_PAIRS` (15 coppie x 2 temi), presenza di ogni var di `CSS_VARS` in
`styles.css`, e un test di parita' che confronta i valori di `theme.mjs` con `ShiftPalette` letta dal
`.kt` (parse testuale: il file e' `object` con `const val` esadecimali, leggibile con una regex — nessuna
dipendenza).

### 5.4 Rischi e trappole misurati

1. **Tre palette oggi**: cambiare `theme.mjs` senza toccare `CONTRATTO-DESIGN.md` e `ShiftPalette` lascia
   il problema identico, con un colore in piu' da mantenere.
2. **Contrasto non testato**: `CONTRAST_PAIRS` senza test e' una promessa scritta e non mantenuta; il
   verde `#34D399` su `#0B0F14` va **misurato** (e' plausibile ma non verificato qui).
3. **`--ink` usato come `onPrimary`** (`CSS_VARS.onPrimary = '--ink'`): in tema scuro `--ink` e' chiaro e
   `--accent` e' chiaro -> testo chiaro su fondo chiaro. E' un bug latente che il test AA sulle coppie
   `onPrimary/primary` scoprirebbe subito.
4. **open-props intero = 28,9 KB** di variabili in gran parte inutilizzate, e nessuna corrispondenza con
   i ruoli Material: adottarlo in blocco crea un vocabolario parallelo.
5. **Tema e `color-scheme`**: `index.html:6` dichiara `light dark`; i controlli nativi (scrollbar, range)
   seguono `color-scheme`, non le nostre var. Va impostato `color-scheme: dark` sul `:root` in tema scuro,
   altrimenti la scrollbar resta chiara e "stona" con l'app.

---

## 6. Tabella finale e lista di download

### 6.1 Punto -> scelta consigliata -> perche'

| # | Punto | Scelta consigliata | Perche' |
|---|---|---|---|
| 1 | Player persistente + coda | `media-chrome` **`dist/iife/index.js`** (MIT, 174,1 KB) per i controlli + **motore nostro** `player-queue.mjs` (la coda non esiste in nessuna libreria permissiva; la specifica e' `TrackPlayerState`) | Un solo file, zero build, controlli accessibili gia' testati (hotkey/clamp/rate). La persistenza si ottiene **spostando l'elemento fuori dagli host** (`#playerbar`), non con una libreria |
| 2 | Selezione + download massivo | **`client-zip` `index.js`** (MIT, 6,2 KB) in streaming + il nostro `zip.mjs` per `safeName` e manifest SHA-256 | Il nostro ZIP e' corretto ma materializza tutto in RAM (1 GB su 5.000 voci). client-zip scrive in streaming e gestisce ZIP64; il manifest resta nostro |
| 3 | Liste virtualizzate | **Algoritmo** di `Clusterize.js` (MIT, 6,3 KB) riscritto in `virtual-list.mjs` puro | Clusterize non ha test e assume altezza fissa: le nostre righe hanno corpo messaggio. Si copia la matematica (`rows_in_block`/`block_height`), si testa la funzione, si tiene il render nostro |
| 4 | Ricerca full-text client | **`minisearch` `dist/es/index.js`** (MIT, 76,2 KB) | ESM singolo, zero dipendenze, indice in RAM, fuzzy/prefix/boost, e la suite di test piu' completa del gruppo (duplicati, campi mancanti, cleanup) |
| 5 | Design token chiaro/scuro | **Nessuna libreria a runtime**: `theme.mjs` come unica mappa, estesa con le scale di `open-props` (MIT, riferimento) + tabella Material->CSS + test AA | Il problema misurato sono **tre palette** e un test AA dichiarato e assente. Aggiungere CSS di terzi creerebbe una quarta fonte di verita' |

### 6.2 File da scaricare (dimensioni misurate in byte -> KB)

| Repo @ versione | Path nel pacchetto | Byte | KB | Licenza | Destinazione proposta |
|---|---|---|---|---|---|
| `muxinc/media-chrome@4.19.5` | `dist/iife/index.js` | 178.279 | **174,1** | MIT | `cloud/admin/vendor/media-chrome/media-chrome.js` + `LICENSE` |
| `muxinc/media-chrome@4.19.5` | `dist/iife/all.js` (opzionale) | 243.131 | 237,4 | MIT | solo se servono i menu |
| `Touffy/client-zip@2.4.6` | `index.js` | 6.334 | **6,2** | MIT | `cloud/admin/vendor/client-zip/index.js` + `LICENSE.txt` |
| `Touffy/client-zip@2.4.6` | `index.d.ts` | 2.752 | 2,7 | MIT | accanto (documentazione tipi) |
| `Touffy/client-zip@2.4.6` | `worker.js` (opzionale) | 6.306 | 6,2 | MIT | ZIP in Web Worker |
| `NeXTs/Clusterize.js@1.0.0` | `clusterize.min.js` | 6.440 | **6,3** | MIT | riferimento, non vendorato (si riscrive il motore) |
| `NeXTs/Clusterize.js@1.0.0` | `clusterize.css` | 991 | 1,0 | MIT | riferimento |
| `lucaong/minisearch@7.2.0` | `dist/es/index.js` | 78.014 | **76,2** | MIT | `cloud/admin/vendor/minisearch/index.js` + `LICENSE.txt` |
| `lucaong/minisearch@7.2.0` | `dist/umd/index.js` (alternativa) | 86.348 | 84,3 | MIT | solo se serve uno script classico |
| `argyleink/open-props@1.7.23` | `open-props.min.css` (riferimento) | 29.566 | 28,9 | MIT | NON vendorare in blocco: solo nomi scala |
| `argyleink/open-props@1.7.23` | `open-props.shadow.min.css` (opzionale) | 29.545 | 28,9 | MIT | solo per shadow root |

**Peso totale minimo consigliato: 174,1 + 6,2 + 76,2 = 256,5 KB** (gzip non misurato:
`[DA VERIFICARE]`). Con il riferimento Clusterize: 262,8 KB. Con open-props: 291,7 KB.

Comandi di prelievo (PowerShell, fuori dal repo; il pin di versione e' parte del contratto):

```powershell
$v = "$env:TEMP\opencode\testimone-vendor"
New-Item -ItemType Directory -Force $v | Out-Null
Invoke-WebRequest -UseBasicParsing "https://cdn.jsdelivr.net/npm/media-chrome@4.19.5/dist/iife/index.js" -OutFile "$v\media-chrome.js"
Invoke-WebRequest -UseBasicParsing "https://cdn.jsdelivr.net/npm/media-chrome@4.19.5/LICENSE"        -OutFile "$v\media-chrome.LICENSE"
Invoke-WebRequest -UseBasicParsing "https://cdn.jsdelivr.net/npm/minisearch@7.2.0/dist/es/index.js"  -OutFile "$v\minisearch.js"
Invoke-WebRequest -UseBasicParsing "https://cdn.jsdelivr.net/npm/client-zip@2.4.6/index.js"          -OutFile "$v\client-zip.js"
Invoke-WebRequest -UseBasicParsing "https://cdn.jsdelivr.net/npm/client-zip@2.4.6/index.d.ts"        -OutFile "$v\client-zip.d.ts"
Invoke-WebRequest -UseBasicParsing "https://raw.githubusercontent.com/Touffy/client-zip/master/LICENSE.txt" -OutFile "$v\client-zip.LICENSE"
Invoke-WebRequest -UseBasicParsing "https://raw.githubusercontent.com/NeXTs/Clusterize.js/master/clusterize.js" -OutFile "$v\clusterize.reference.js"
Invoke-WebRequest -UseBasicParsing "https://raw.githubusercontent.com/NeXTs/Clusterize.js/master/LICENSE" -OutFile "$v\clusterize.LICENSE"
```

**Obbligo MIT (non facoltativo):** ogni file vendorato deve avere accanto il testo della licenza con il
copyright. Tre file MIT = tre copie di licenza in `cloud/admin/vendor/<nome>/LICENSE`. Senza, il vendor
non e' lecito.

### 6.3 Correzioni al loot precedente (`docs/PARITA-WEB-APP-2026-12-07.md` §4)

| Voce precedente | Esito della riverifica 2026-12-09 |
|---|---|
| `muxinc/media-chrome` — "`dist/` web components", MIT | Licenza **confermata** (MIT). Path corretto: **non** `dist/media-chrome.js` (non esiste); il file singolo e' `dist/iife/index.js` (174,1 KB) oppure `dist/iife/all.js` (237,4 KB). `dist/index.js` e' ESM con ~40 import |
| `lucaong/minisearch` — "`dist/minisearch.js` (UMD/ESM)", MIT | Licenza **confermata**. Path corretto: `dist/es/index.js` (ESM, 76,2 KB) o `dist/umd/index.js` (84,3 KB). `dist/minisearch.js` **non esiste** |
| `TanStack/virtual` — "prebuilt ESM ok" | `[DA VERIFICARE]` in questo lavoro: non ho trovato un file prebuilt nella tree git. Scelta finale: algoritmo Clusterize (misurato) invece di TanStack |
| `sampotts/plyr` — "MIT `[DA VERIFICARE]`" | non riverificato (fuori budget): resta `[DA VERIFICARE]` |
| `muxinc/mux.js` — "`[DA VERIFICARE]` (LICENSE path 404)" | non riverificato: resta `[DA VERIFICARE]`, e comunque non serve per i 5 punti |

### 6.4 Registro repo (blocco da accodare, non scritto da me)

Non ho toccato `RMY_GENOME/healer-toolkit/taskforge_tracked_repos.json`: e' stato condiviso e altri agenti
possono scriverci in parallelo (rischio di corruzione JSON). Le 5 voci da accodare sono:

```json
[
  {"repo":"muxinc/media-chrome","license":"MIT","license_file":"LICENSE","version":"4.19.5","files":["dist/iife/index.js","dist/iife/all.js"],"topic":"player-persistente","verified":"2026-12-09"},
  {"repo":"Touffy/client-zip","license":"MIT","license_file":"LICENSE.txt","version":"2.4.6","files":["index.js","index.d.ts","worker.js"],"topic":"zip-streaming","verified":"2026-12-09"},
  {"repo":"NeXTs/Clusterize.js","license":"MIT","license_file":"LICENSE","version":"1.0.0","files":["clusterize.min.js","clusterize.css"],"topic":"liste-virtualizzate","verified":"2026-12-09","tests":0},
  {"repo":"lucaong/minisearch","license":"MIT","license_file":"LICENSE.txt","version":"7.2.0","files":["dist/es/index.js","dist/umd/index.js"],"topic":"ricerca-full-text","verified":"2026-12-09"},
  {"repo":"argyleink/open-props","license":"MIT","license_file":"LICENSE","version":"1.7.23","files":["open-props.min.css","open-props.shadow.min.css"],"topic":"design-token","verified":"2026-12-09"}
]
```

---

## 7. Ordine di lavoro consigliato (per chi implementa)

1. **`#playerbar` + `player-queue.mjs` + test** (punto 1): e' il cuore della richiesta e sblocca tutto il
   resto (la coda e' anche la base di "Riproduci selezione").
2. **`selection.mjs` + barra "N selezionati"** (punto 2, senza ZIP): veloce, alto valore.
3. **`virtual-list.mjs` + rimozione del `slice(0, 200)`** (punto 3): toglie un troncamento silenzioso.
4. **`client-zip` in streaming + manifest** (punto 2, parte ZIP): dopo la virtualizzazione, perche' "Scarica
   tutto" diventa realistico solo quando le voci sono migliaia.
5. **`search-index.mjs` con MiniSearch** (punto 4): dipende dalla lista virtualizzata per rendere i
   risultati.
6. **Palette unica + test AA** (punto 5): ultimo, perche' tocca CSS e `styles.css` in modo trasversale e
   va fatto quando la barra del player esiste (e' il primo componente nuovo che deve nascere con i token).

**Cosa NON fare.** Non vendorare open-props in blocco; non sostituire `zip.mjs` (si perderebbe il
manifest SHA-256); non spostare la decifratura lato Worker (rompe lo zero-knowledge); non usare
`page.fill`/`innerHTML` non filtrato per i nomi dei media (XSS su `mediaName`); non lasciare il `<audio>`
dentro l'HTML rigenerato (e' la causa esatta del player che si interrompe oggi).
