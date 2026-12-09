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
| T-204 | Due gruppi di tab (I miei dati / Piattaforma) | `shared/layout.mjs`, `shared/tabs.mjs`, `app.js` | todo | le 3 tab admin non sono piu' nascoste senza indizio; `tabsForRole('user')` senza voci admin |
| T-205 | Timeline oltre 200 voci non piu' troncata in silenzio | `shared/render.mjs` | todo | 250 voci -> 250 righe (o "mostra tutte" esplicito), mai `slice(0,200)` muto |
| T-206 | Un solo sistema di token (theme.mjs) e presidio AA | `shared/theme.mjs`, `styles.css`, test | todo | test che fallisce se `styles.css` diverge da `CSS_VARS`; 10 coppie AA x 2 temi |

## Onda 2 — app Android (stessa funzione, stesso nome)

| id | titolo | lane | stato | accettazione |
|---|---|---|---|---|
| T-210 | "Salva in Download" per un singolo media (MediaStore) | `app/src/main/java/.../ui/DeviceExport.kt`, `MediaPlayerSheet.kt` | todo | file presente in `Download/Testimone/` dopo il tap, verificato con `adb shell ls` |
| T-211 | "Salva in Download" per lo ZIP del periodo | `VaultScreen.kt`, `ShiftViewModel.kt`, `DeviceExport.kt` | todo | ZIP in `Download/Testimone/` + `verify-install`-style controllo sha256 |
| T-212 | i18n delle due stringhe nuove su 35 locale | `app/src/main/res/values-*` | todo | `node scripts/check-i18n.cjs` exit 0 **e** nessuna stringa inglese nelle locale non inglesi |

Motivo del rinvio: le due stringhe nuove richiedono 35 traduzioni (gate `check-i18n.cjs`), che passano
dal traduttore; aggiungerle solo in italiano romperebbe la parita' dichiarata.

## Onda 3 — loot pronto, non applicato

| id | titolo | fonte (licenza) | perche' |
|---|---|---|---|
| T-220 | ZIP in streaming oltre 200 MB | `Touffy/client-zip` (MIT, 6,2 KB) | oggi `zip.mjs` materializza tutto in RAM: 5.000 voci ~ 1 GB |
| T-221 | Liste virtualizzate | algoritmo `NeXTs/Clusterize.js` (MIT) | la timeline tronca a 200: la virtualizzazione sostituisce un bug |
| T-222 | Ricerca full-text client | `lucaong/minisearch` (MIT, 76 KB ESM) | ricerca su migliaia di metadati decifrati in RAM |
| T-223 | Controlli accessibili del player | `muxinc/media-chrome` (MIT, 174 KB) | solo se i controlli scritti a mano non passano l'audit a11y |

---

## Difetti misurati da chiudere (dal loot)

1. **`render.mjs` tronca la timeline a 200 righe** senza dirlo (T-205).
2. **`theme.mjs` ha `CONTRAST_PAIRS` e `contrastRatio` ma nessun test li usa** (T-206).
3. **Bug latente tema scuro**: `onPrimary -> --ink` produce testo chiaro su accento chiaro (T-206).
4. **Tre palette** (app `#047857`, pannello `#0A69D0`, contratto `#3DDC97`): decidere quale vince e
   allineare il documento (T-206).
