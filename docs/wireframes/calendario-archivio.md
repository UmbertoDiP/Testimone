# Wireframe — Il registro e Archivio (PRIMA / DOPO)

Data: 2026-12-02. Dispositivo di misura: Nothing Phone (3a), 1080 × 2392 px, densità 420 dpi.
Misure reali prese dal dump di accessibilità dopo l'installazione della release v0.6.0.

## PRIMA (v0.5.0) — dashboard a elenco

```
┌──────────────────────────────────────┐  y 126
│ Testimone                            │
│ stato turno                          │
├──────────────────────────────────────┤
│ Turno: Avvia / Blocca                │
│ Motore: Standalone                   │
│ Contatti da registrare · Gestisci    │
│ Registrazioni                        │
│  • 09:12  2:31  hash                 │  elenco piatto, nessun giorno
│  • 11:40  5:03  hash                 │
│  • 08/12 18:20 3:44  hash            │
│ Export ZIP                           │
└──────────────────────────────────────┘
```

Problema misurato: con 3 anni di registrazioni l'elenco diventa un muro unico; trovare
"quel giorno, con quel contatto" richiede di scorrere tutto.

## DOPO (v0.6.0) — calendario, giornata, contatto

```
┌──────────────────────────────────────┐  y 126
│ Il registro            [▣] [⌕] [Turno]│  ▣ = Archivio, 44×44 px
│ Le voci del turno, giorno per giorno. │
│ ‹            Dicembre 2026         ›  │
│ lun mar mer gio ven sab dom           │  riga 42 px
│ 30  1   2   3   4   5   6             │
│  7  8 ● 9 10 11 ●12 13                │  cella 127×138 px, pallino 4 px
├──────────────────────────────────────┤
│ Oggi · 4 voci · 18:42                 │
│ Mario Rossi        3 · 12:34      ›   │  riga 74 px
│ Anna Bianchi       1 · 5:03       ›   │
│ Sconosciuti        2 · 1:05       ›   │
├──────────────────────────────────────┤
│ [ Vai al turno ]                      │
└──────────────────────────────────────┘

┌──────────── La giornata ─────────────┐
│ ← 9 dicembre · 4 voci · 18:42        │
│ Mario Rossi         3 · 12:34        │
│  ☑ 09:12  2:31  a1b2…   ▶            │  40 px checkbox, ▶ 48 px
│  ☐ 11:40  5:03  c3d4…   ▶            │
│ [ Tutte ] [ Deseleziona ]            │
│ [ Porta con te ]                     │
└──────────────────────────────────────┘

┌────────────── Archivio ──────────────┐
│ Spazio                               │
│ Registrazioni: 10,3 GB               │
│ Liberi sul telefono: 41,2 GB         │
│ Nessuna registrazione viene          │
│ cancellata da sola.                  │
│ Integrità delle prove      [Verifica]│
│ Anno per anno                        │
│ 2026 · 412 voci · 3,2 GB             │
│ [ Esporta anno ]  [ Libera spazio ]  │
└──────────────────────────────────────┘
```

## Zone interattive (tutte ≥ 44 px)

| Elemento | Dimensione misurata | Stato |
|---|---|---|
| Bottone Turno (testata) | 126 × 126 px | attivo sempre |
| Icona Archivio / Cerca | 48 × 48 px | attivo sempre |
| Cella giorno | 127 × 138 px | disabilitata fuori mese |
| Riga contatto | 720 × 74 px | apre il contatto |
| Checkbox selezione | 40 px + area riga | attiva in giornata |
| Play | 48 × 48 px | disabilitato se il file manca |
| Esporta / Libera spazio | 240 × 96 px | "Libera" richiede conferma |

## Eventi non visivi

| Evento | Segnale |
|---|---|
| Apertura di un giorno | cambio schermata, nessun suono (lettura) |
| Selezione di una voce | vibrazione leggera (Compose ripple + haptic) |
| Export pronto | nome e dimensione archivio sotto il bottone, poi "Invia a…" |
| Liberazione spazio | dialog con conteggio esatto; la conferma richiede un secondo tocco |
| Integrità | icona verde se sana, rossa con "mancanti/hash diverso" |

## Spazio guadagnato

- La dashboard non e' piu' la prima schermata: il calendario mostra 31 giorni in 690 px di altezza
  (22 px per giorno) invece di un elenco verticale potenzialmente infinito.
- Riga contatto 74 px = nome + conteggio + durata + affordance in una riga sola.
- Nessun elemento flottante interattivo: tutto vive in testata, righe o sheet.
