# Wireframe — Landing Testimone (refactoring UX/UI)

Data: 2026-12-02. Pagina: `https://shiftrecorder.pages.dev`.

## PRIMA (misure reali a 390 px)

```
┌────────────────────────────────────────────┐ 390
│ [logo] Testimone   IT EN   [ Scarica ]     │ 64
├────────────────────────────────────────────┤
│ ● Gratis · Open source · Android 12+       │ 40
│ Registra il turno. Porta                   │ h1 34px, 2 righe
│ la prova.                                  │
│ Shift Recorder registra le chiamate...     │ 18px, 5 righe
│ [ Scarica l'APK ] [ Codice su GitHub ]     │ 48
│ APK firmato · aggiornamenti...             │ 13px
│ ┌──────────── mockup 260px ─────────────┐  │
│ │            (screenshot)               │  │
│ └───────────────────────────────────────┘  │
└────────────────────────────────────────────┘
```

Problemi: gerarchia piatta (titolo e corpo quasi uguali), superfici tutte dello stesso tono,
CTA senza profondità, sezioni troppo ravvicinate, hover assente sui desktop.

## DOPO (target)

```
┌────────────────────────────────────────────┐ 390
│ [logo] Testimone   IT EN   [ Scarica ]     │ 64  vetro, bordo basso
├────────────────────────────────────────────┤
│ ● Gratis · Open source · Android 12+       │ 40  verde tenue
│ Registra tutto.                            │ h1 38-64px, gradiente
│ Porta la prova.                            │     peso 800, -0.04em
│ Registra le chiamate del turno e le        │ 17px, max 54ch
│ sigilla con SHA-256.                       │
│ [ Scarica l'APK ]  [ Codice su GitHub ]    │ 48  primario con ombra
│ APK firmato · Obtainium · nessun account   │ 13
│        ┌── alone verde ──┐                 │
│        │   mockup 260    │                 │
│        └─────────────────┘                 │
├────────────────────────────────────────────┤
│ Doppio motore · SHA-256 · PIN · Export     │ 56  strip con separatori
└────────────────────────────────────────────┘

Sezioni: 80px desktop / 56px mobile, titoli -0.03em, card con hover
(translateY -3px, bordo #33506b, ombra 0 18px 40px), focus ring blu 2px.
```

## Token aggiornati

| Token | Prima | Dopo |
|---|---|---|
| Sfondo | `#0b0f14` | `#080b10` |
| Card | `#151d29` | `#121a24` |
| Bordo | `#243041` | `#22303f` |
| Verde | `#34d399` | `#3ddc97` (CTA con gradiente) |
| Blu | `#60a5fa` | `#6aa9ff` |
| Testo | `#e5e7eb` | `#eef2f7` |
| Muted | `#9aa7b8` | `#93a1b3` |
| Raggio | 18 | 20 |
| Corpo | 16px | 17px |
| h1 | 34-56, peso 700 | 38-64, peso 800, gradiente |

## Stati interattivi

| Elemento | Default | Hover | Focus | Active |
|---|---|---|---|---|
| CTA primaria | gradiente verde + ombra | `translateY(-1px)`, ombra +20% | ring blu 2px | scala 0.99 |
| CTA secondaria | bordo | bordo chiaro | ring blu | scala 0.99 |
| Card | bordo 1px | `translateY(-3px)` + ombra | — | — |
| Link nav | muted | testo pieno | ring | — |

## Breakpoint

| Larghezza | Layout |
|---|---|
| 360 | una colonna, h1 38px, sezioni 56px |
| 390 (default) | come sopra, misure verificate |
| 768 | griglie 2 colonne, hero 1 colonna |
| 1200 | hero 2 colonne (testo + mockup), griglie 4 colonne |
