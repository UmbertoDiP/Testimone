# Ticket aperti — "una sola app" Testimone (2026-12-09)

Contesto: wireframe `docs/wireframes/unificata-pannello-app-2026-12-09.md`, loot
`docs/loot/LOOT-PLAYER-2026-12-09.md`, parita' misurata `docs/PARITA-WEB-APP-2026-12-07.md`.

Regola di lettura: un ticket e' chiuso solo quando il criterio di accettazione e' **misurato**.

---

## Onda 1 — pannello speculare (questa release)

| id | titolo | lane | stato | accettazione |
|---|---|---|---|---|
| T-201 | Player persistente con coda nel pannello | `cloud/admin/shared/player-*.mjs`, `app.js`, `styles.css` | in corso | `node cloud/admin/test/player-check.mjs` -> barra visibile, `next` cambia voce, `close` la rimuove |
| T-202 | Selezione multipla + download massivo (ZIP della selezione) | `cloud/admin/shared/media-selection.mjs`, `app.js`, `render.mjs` | in corso | stesso check: `2 selezionati`, ZIP con manifest >= 2 file |
| T-203 | Calendario sopra la piega + fonte/stato su una riga | `shared/chrome.mjs`, `shared/render.mjs`, `styles.css` | **fatto** | misurato: griglia calendario da **1171 px a 528 px** a 390x844, header 189 -> 147 px, KPI sotto la griglia |
| T-204 | Due gruppi di tab (I miei dati / Piattaforma) | `shared/layout.mjs`, `shared/tabs.mjs`, `app.js` | **fatto** | le 3 tab admin non sono piu' nascoste senza indizio; `tabsForRole('user')` senza voci admin |
| T-205 | Timeline oltre 200 voci non piu' troncata in silenzio | `shared/render.mjs`, `app.js` | **fatto** | misurato: 250 voci -> 200 righe + pulsante "Mostra altre 50 (200 di 250)"; alzando il limite si vedono 250 e il pulsante sparisce |
| T-206 | Un solo sistema di token (theme.mjs) e presidio AA | `shared/theme.mjs`, `shared/tokens.mjs`, `styles.css`, `Theme.kt`, test | **fatto** | `theme-css.test.mjs` fallisce se `styles.css` diverge da `CSS_VARS` (3 blocchi letti e confrontati); 18 coppie AA + 6 coppie 3:1 x 2 temi; `palette-parity.test.mjs` tiene app e pannello sulla stessa palette (30 costanti Kotlin) |

## Onda 2 — app Android (stessa funzione, stesso nome)

| id | titolo | lane | stato | accettazione |
|---|---|---|---|---|
| T-210 | "Salva in Download" per un singolo media (MediaStore) | `app/src/main/java/.../ui/DeviceExport.kt`, `MediaPlayerSheet.kt` | todo | file presente in `Download/Testimone/` dopo il tap, verificato con `adb shell ls` |
| T-211 | "Salva in Download" per lo ZIP del periodo | `VaultScreen.kt`, `ShiftViewModel.kt`, `DeviceExport.kt` | todo | ZIP in `Download/Testimone/` + `verify-install`-style controllo sha256 |
| T-212 | i18n delle due stringhe nuove su 35 locale | `app/src/main/res/values-*` | todo | `node scripts/check-i18n.cjs` exit 0 **e** nessuna stringa inglese nelle locale non inglesi |
| T-213 | L'app misura il file appena chiuso e marca `silent`/`too_small` nel vault | `service/shift/.../RecordingCoordinator.kt`, `data/vault` | todo | una registrazione di silenzio digitale compare nel registro con il verdetto, non come voce valida |

Motivo del rinvio: le due stringhe nuove richiedono 35 traduzioni (gate `check-i18n.cjs`), che passano
dal traduttore; aggiungerle solo in italiano romperebbe la parita' dichiarata.

## Onda 3 — loot pronto, non applicato

| id | titolo | fonte (licenza) | perche' |
|---|---|---|---|
| T-220 | ZIP in streaming oltre 200 MB | scritto in casa (`zipStream` + `createZipVerifier`) | **fatto**: generatore pigro (un file alla volta, byte identici a `zipStore`) + verifica incrementale CRC/size senza buffer completo; resta dichiarato che il `Blob` finale e' ancora in RAM (T-220b: `showSaveFilePicker`) |
| T-221 | Liste virtualizzate | algoritmo `NeXTs/Clusterize.js` (MIT) | la timeline tronca a 200: la virtualizzazione sostituisce un bug |
| T-222 | Ricerca full-text client | scritta in casa (`shared/search.mjs`, 0 KB di dipendenze) | **fatto**: filtro AND su testo normalizzato (accenti compresi), su messaggi, conversazioni e timeline del giorno; contatore "N risultati", nota "nessuna voce", Esc per svuotare. `minisearch` resta il piano B se le voci passano a centinaia di migliaia |
| T-223 | Controlli accessibili del player | `muxinc/media-chrome` (MIT, 174 KB) | solo se i controlli scritti a mano non passano l'audit a11y |

---

## Autenticita' del media (richiesta owner 2026-12-09)

Il rischio dichiarato: *"gli audio che registriamo sono reali o sono file vuoti/silenzio?"*.

| Pezzo | Dove | Cosa misura |
|---|---|---|
| Classificatore puro | `cloud/admin/shared/media-authenticity.mjs` | byte, durata, RMS, quota campioni nulli -> `ok / silent / too_small / too_short / undecodable / missing / unknown` |
| Sonda nel browser | `cloud/admin/shared/media-probe.mjs` | decodifica il file decifrato e calcola RMS reale (WebAudio) |
| Azione nel pannello | dettaglio giorno -> **Verifica media** | riepilogo `n/m verificati` e conteggio dei non verificati per tipo |
| Verifica offline | `scripts/verify-media.mjs <cartella|zip>` | `ffprobe` + `volumedetect`, exit 1 se un media non e' verificato |
| Caso noto gia' chiuso | `RecordingCoordinator.kt:456` | `VOICE_CALL` sul processo shell restituiva **silenzio** su questo Android: dal 2026-12-06 si registra con `VOICE_RECOGNITION` |

Prova della sonda (misurata, fixture generata con ffmpeg):

```
silent      silenzio.m4a    2.0s   -91 dB    1527 B
ok          tono.m4a        2.0s   -21.1 dB  17580 B
too_small   vuoto.m4a       n/d    n/d       300 B
1/3 verificati
```

## Difetti misurati da chiudere (dal loot)

1. **`render.mjs` tronca la timeline a 200 righe** senza dirlo (T-205).
2. ~~`theme.mjs` ha `CONTRAST_PAIRS` e `contrastRatio` ma nessun test li usa~~ — **chiuso**:
   `theme-css.test.mjs` li usa su entrambi i temi (18 coppie AA + 6 coppie 3:1).
3. ~~**Bug latente tema scuro**: `onPrimary -> --ink`~~ — **verificato, non e' un bug**: in scuro
   `--ink` e' `#0B1220` (testo scuro sopra l'accento chiaro) e la coppia `onPrimary/primary` sta a
   **8,3:1** (chiaro 5,3:1). Il test la difende da ora in poi.
4. ~~**Tre palette** (app `#047857`, pannello `#0A69D0`, contratto `#3DDC97`)~~ — **chiuso**: vince
   `theme.mjs`; l'app ha adottato la palette del pannello (`Theme.kt`, 30 costanti) e
   `palette-parity.test.mjs` fallisce appena le due copie divergono.
