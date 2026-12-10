# Design gate di Testimone (cancello visivo pre-release)

Skill: `genoma-design-gate` (`C:\Users\umber\.config\opencode\skill\genoma-design-gate\`).
Misura il **DOM reale** con Playwright locale: contrasto WCAG sul fondo effettivo, font minimo,
interlinea, spaziature, raggi/ombre incoerenti, icone, tap target, focus visibile, overflow,
gradienti tinta-a-tinta, emoji nei titoli, copy hype. Gratis, nessuna API esterna.

## Cosa copre qui

| rotta | cosa si misura |
|---|---|
| `/` | landing (`cloud/site`) |
| `/app/?demo=1` | pannello in anteprima dichiarata: la fixture che il pannello mostra quando l'API non risponde, con il banner "DATI DI ESEMPIO". Senza `?demo=1` il pannello mostra solo l'accesso Google (3 nodi di testo) e il gate lo dichiara "contesto non caricato" — misurarlo li' non direbbe nulla |
| `/privacy.html` | pagina legale rappresentativa (link, tipografia) |

L'app Android **non** e' misurabile da questo strumento: per lei valgono `palette-parity.test.mjs`
(stessa palette del pannello) e i test strumentati.

## Comandi

```
node scripts/build-site.mjs          # dist aggiornato (cloud/site-dist)
npm run design:gate                  # misura + report
npm run design:gate:release          # cancello: exit 1 se NON PRONTA
```

Report: `.design-gate/design-gate.md` (leggibile) e `.design-gate/design-gate.json` (dati).
Screenshot: `.design-gate/<rotta>-<viewport>-<tema>.png`.

Soglia: **80/100** (`design-gate.config.json`), 12 contesti (3 rotte x 2 temi x 390/1440 px).

## Gancio alla release

`package.json` (nuovo, solo cancelli, nessuna dipendenza):

```
npm run build:site && npm run design:gate:release && npm run deploy
```

`scripts/design-gate.cjs` inoltra al CLI canonico e restituisce lo stesso exit code (percorso in
un punto solo; override con `GENOMA_DESIGN_GATE`).

## Storico misurato (stesso strumento, prima/dopo)

| giro | punteggio | verdetto | note |
|---|---|---|---|
| 1 (produzione 0.1.27, solo `/` e `/app/`) | 92 | NON PRONTA | 4 contesti `/app/` non caricati (solo schermata di accesso) |
| 2 (dist, `/app/?demo=1`) | 94 | PRONTA | 12 contesti; landing 99, pannello 85 |
| 3 | 98 | PRONTA | scala tipografica fissa, griglia `g4`, raggi, icone 18/20, tap target legali |
| 4 | **99** | **PRONTA** | pannello 98, landing 100, privacy 100; pillole e ombre chiuse |

## Difetti chiusi (con il file)

| difetto | prima | dopo |
|---|---|---|
| `gradient-hue` (HIGH) | CTA con gradiente verde→blu | `cloud/site/css/site.css`: fondo a tinta unica `--badge-bg` |
| `heavy-headings` + `too-many-weights` | pesi 800/500, heading 800 | pesi 400/600/700, heading a 600 |
| `too-many-sizes` | 11 dimensioni | scala fissa 12/14/16/18/20/24/30/36 (8) |
| `uppercase-tracked` | kicker e footer in MAIUSCOLA con tracking | kicker normale; footer e titoli sezione senza MAIUSCOLA |
| `incoherent-radius` | 10/14/20/34/999 | 10/14/20 sulle card (`--radius-*`), 34 e 24 riportati al sistema |
| `mixed-icons` | 12/14/16/18/20/30 | 16/18 (pannello), 18/20 (landing) |
| `pill-everywhere` | 12 pillole nel pannello | tab, filtri, chip e badge al raggio del sistema |
| `density-long-lines` | card e FAQ a ~140-187 caratteri | `.g4` esiste davvero (4 colonne), FAQ `max-width:70ch`, nota footer 70ch |
| `tap-target` (HIGH) | link legali 56x19 px | link in linea con area 44 px, link footer larghi >= 44 px |
| `tap-target-mobile` | "fonte: ..." 32 px, link "Sorgente" 42 px | summary a 44 px, link a 44 px |
| `colored-glow` | ombre con tinta blu nel buio | ombre neutre |
| `font-too-small` (HIGH) | 10-11 px nel pannello | minimo 12 px |
| `card-uniformity` (LOW) | 4 card prezzi + riga KPI identiche | **debito dichiarato**: sono tabelle prezzo e KPI, l'uniformita' e' voluta; non si distorce il layout per il check |

Restano solo `text-color-sprawl` (MED: 7-8 colori di testo contro 6) e `card-uniformity` (LOW).
Motivo del debito: i colori `ok`/`warn`/`na` sono semantici (stato dei servizi) e le card KPI/prezzi
sono uniformi per scelta di prodotto. Verdetto comunque **PRONTA** a 99/100.
