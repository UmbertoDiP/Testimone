# vendor/calendar — griglia mese (thief-first)

Fonte: **`lukeed/calendarize`** (GitHub) — licenza **MIT**, versione **1.1.1**, file **`src/index.js`** (202 B).
Vendored in `calendarize.mjs` (adattamento: `export default`, commenti; algoritmo invariato). `LICENSE` accanto.

## Perche' questa e non FullCalendar / Schedule-X / Toast UI

Il pannello Testimone e' **statico, senza bundler**, con un motore di render **puro testabile in Node**
(`shared/render.mjs`) e token CSS propri. Una calendar app DOM completa sposterebbe lo stato fuori dal
motore e porterebbe un peso non giustificato:

| Repo | Licenza | Build vanilla | Peso misurato | Verdetto |
|---|---|---|---|---|
| fullcalendar/fullcalendar | MIT | si (global build) | 282 117 B (275,5 KB) js | scartato: troppo grosso, DOM proprio |
| schedule-x/schedule-x | MIT | ESM (+preact) | build non prelevata; CSS tema 43 343 B | scartato: runtime proprio |
| nhn/tui.calendar | MIT | si | 387 542 B (378,5 KB) | scartato: troppo grosso |
| react-big-calendar | MIT | no (React) | 299 889 B (292,9 KB) | scartato: stack React |
| **lukeed/calendarize** | **MIT** | **si** | **202 B** | **scelto**: solo la matematica del mese |

La **calendar app** (mese lun-dom, celle con numeri reali, click giorno, drawer, filtri, export) e'
costruita nel motore del pannello (`shared/render.mjs` + `shared/calendar.mjs`) con i token esistenti:
il pezzo battle-tested che si ruba e' la griglia, non il tema.

Scartati per licenza: **cal.com** (AGPL), **Bryntum** (commerciale). Scartato per stack: **react-big-calendar** (React, il pannello e' vanilla).
