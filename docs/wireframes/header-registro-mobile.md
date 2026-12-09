# Header del registro — wireframe PRIMA / DOPO (mobile)

Data: 2026-12-02. Schermata: "Il registro" (VaultScreen), tema scuro e chiaro.
Problema osservato sul telefono: il titolo si spezza in **tre righe verticali** ("Il / regis / tro")
perche' la riga mette sulla stessa linea titolo + 4 icone + bottone "Turno"; l'altezza dell'header
sballa e il titolo non si legge piu' orizzontalmente.

## PRIMA (misurato, 1080x2392 px, 360 dp)

```
┌──────────────────────────────────────────────┐
│ Il            (?)  ✉  ▣  🔍   [ 🎙 Turno ]   │   titolo: 3 righe
│ regis                                        │   header: ~150 dp
│ tro                                          │   icone: 4 x 48dp
│ Le voci del turno, giorno per giorno.        │   bottone: ~120dp
└──────────────────────────────────────────────┘
```

Misure reali (uiautomator, 360 dp): titolo `[42,168][250,454]` = 286 px di altezza per una sola
stringa ("Il registro"); riga header occupata da 4 icone (63x63 px ciascuna) + bottone "Turno".

## DOPO (proposto)

```
┌──────────────────────────────────────────────┐
│ Il registro                     [ 🎙 Turno ] │   titolo: 1 riga, orizzontale
│ Le voci del turno, giorno per giorno.        │   sottotitolo: max 2 righe
│                                              │
│ (?) Guida   ✉ Messaggi   ▣ Archivio   🔍 Cerca│   azioni: seconda riga
└──────────────────────────────────────────────┘
```

- Titolo: `maxLines = 1`, `headlineSmall` (24 sp), nessun troncamento (lo spazio e' tutto suo:
  la riga 1 contiene solo titolo + "Turno").
- Azioni secondarie: seconda riga, 4 IconButton da 48 dp, etichette come contentDescription.
- Altezza stimata: ~118 dp (titolo 32 + sottotitolo 40 + azioni 48) contro ~150 dp di prima,
  **e** il titolo torna leggibile.
- Breakpoint: 320-419 dp -> questo layout; >= 600 dp (tablet) si puo' tornare a una sola riga.

## Verifica
- `getBoundingClientRect` del titolo: altezza <= 1.2 x lineHeight.
- Screenshot 360x800 e 390x844, tema chiaro e scuro.
- Contrasto del titolo >= 4.5:1 in entrambi i temi (audit `scripts/screen-contrast-audit.py`).
