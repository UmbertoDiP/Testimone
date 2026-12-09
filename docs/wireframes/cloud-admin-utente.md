# Wireframe — Testimone pannello utente finale, calendario-first (PRIMA/DOPO)

Data: 2026-12-04. Regole 47/99/106/122/124/144.
Decisioni owner: il pannello è del **prodotto**; l'admin è un **utente premium come gli altri**;
ogni utente vede **solo i propri file**; palette Testimone attuale + componenti `@genoma/ui`.

## PRIMA (codice attuale, 1440x900 light)

```
+----------------------------------------------------------------------------------+
| TESTIMONE          Calendario  Gruppi  Backup  Versioni  Incidenti      [menu ut.] | header 60px
+----------------------------------------------------------------------------------+
| Dicembre 2026  [<][>] [Oggi]   [Voce][WhatsApp][SMS][Media]   [Esporta periodo v]  | toolbar 56px
+----------------------------------------------------------------------------------+
| LUN     MAR     MER     GIO     VEN     SAB     DOM                               |
| +------+ +------+ +------+ +------+ +------+ +------+ +------+                    |
| | 1    | | 2    | | 3    | | 4    | | 5    | | 6    | | 7    |   cella 148x104    |
| |      | |      | | 1ch  | |      | |      | |      | |      |                    |
| |      | |      | | 4wa  | |      | |      | |      | |      |                    |
| +------+ +------+ +------+ +------+ +------+ +------+ +------+                    |
+----------------------------------------------------------------------------------+
| Dialog giorno: solo conteggi + tabella backup + [Scarica] backup                  |
| Player media: solo nella tab Messaggi (fuori dal calendario)                      |
+----------------------------------------------------------------------------------+
```

Limiti misurati: media non riproducibile dal giorno; download singolo assente dal calendario;
download percepito come "backup" e non come "gruppo media"; veste da dashboard admin, non da prodotto.

## DOPO (proposta, desktop 1440x900 light)

```
+----------------------------------------------------------------------------------+
| TESTIMONE          Calendario  Messaggi  Gruppi  Account  Premium      [avatar 32] | header 60px
+----------------------------------------------------------------------------------+
| Dicembre 2026  [<][>] [Oggi]   [Voce][WhatsApp][SMS][Media]                       | toolbar 72px
| Periodo: [Giorno][Settimana][Mese][Anno][Intervallo]   [Scarica gruppo (ZIP)]     |
+----------------------------------------------------------------------------------+
| LUN     MAR     MER     GIO     VEN     SAB     DOM                               |
| +------+ +------+ +------+ +------+ +------+ +------+ +------+                    |
| | 1    | | 2    | | 3    | | 4    | | 5    | | 6    | | 7    |   cella 148x104    |
| |      | |      | | 1ch  | |      | |      | |      | |      |                    |
| |      | |      | | 4wa  | |      | |      | |      | |      |                    |
| +------+ +------+ +------+ +------+ +------+ +------+ +------+                    |
+----------------------------------------------------------------------------------+
| Oggi 3 dicembre — 1 voce | 0:40 | 1 media                    [Scarica giorno ZIP] |
| +------------------------------------------------------------------------------+ |
| | 15:33 [tel] Chiamata in entrata  Sconosciuto  Lavoro   0:40  [play] [download]| |
| |       <audio controls src=objectURL>                                        | |
| | 16:33 [wa]  Test Alpha          4 messaggi  1 media    [apri] [download ZIP] | |
| +------------------------------------------------------------------------------+ |
+----------------------------------------------------------------------------------+
```

## DOPO (mobile 390x844)

```
+--------------------------------+
| TESTIMONE              [menu]  | header 60px sticky
+--------------------------------+
| Dicembre 2026   [<] [Oggi] [>] | toolbar 64px
| [Voce][WhatsApp][SMS][Media]   | chip scroll orizzontale, 44px
| Periodo: [Mese v]  [ZIP]       |
+--------------------------------+
| LUN MAR MER GIO VEN SAB DOM    |
| [1] [2] [3] [4] [5] [6] [7]    | celle 48x56 (7 colonne)
| ...                            |
+--------------------------------+
| Dettaglio giorno (drawer full) |
| 15:33 Chiamata 0:40 [play] [dl]|
| 16:33 WhatsApp 4 msg [apri]    |
+--------------------------------+
```

## Pixel e stati

| Elemento | PRIMA | DOPO | Note |
|---|---|---|---|
| Header | 60 px | 60 px | SiteHeader con avatar 32 px |
| Toolbar | 56 px | 72 px | +16 px per riga periodo |
| Cella giorno desktop | 148x104 | 148x104 | invariata |
| Cella giorno mobile | 7 colonne | 48x56 | tap >= 44 px |
| Riga timeline | assente | 64 px chiusa / 120 px con player | player inline |
| Pulsante download singolo | assente | 44x44 | icona lucide + label a11y |
| Pulsante ZIP periodo | 44 px (select + bottone) | 44 px | conferma intervallo |
| Overflow orizzontale | 0 | 0 | scrollWidth <= clientWidth |
| Flottanti interattivi | 0 | 0 | solo header/footer/modali/drawer |

## Eventi non visivi

- Apertura giorno: focus sul titolo del dettaglio; `aria-live` con "3 dicembre, 1 voce, 1 media".
- Play: stato "in riproduzione" con icona `pause`; stop/close -> revoca Object URL.
- Download singolo: toast "scaricato <nome>" + link al file; errore -> testo e retry.
- ZIP periodo: progress "preparo N file", poi "archivio pronto"; errore -> motivo esplicito.
- Scope account: se la sessione non è valida -> login; se il file non è del proprietario -> 403.

## Verifica

- 8 combinazioni 360/390/768/1440 x light/dark: 0 overflow, 0 flottanti, tap >= 44 px, contrasto AA.
- Lighthouse production: performance >= 85, accessibilita' 100, best practices 100, SEO 100.
- E2E: giorno -> play -> download singolo -> ZIP mese -> manifest SHA-256 coerente.
- Isolamento: utente A non vede/scarica i file di B (401/403); nessun plaintext sul server.
