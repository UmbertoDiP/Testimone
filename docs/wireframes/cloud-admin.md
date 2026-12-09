# Wireframe — Pannello cloud Testimone (login admin + rifiniture AA)

Data: 2026-12-03. Schermata: `https://testimone.pages.dev` (statico su Pages, API sul Worker
`testimone-api`). Regole 47/99/106/124/144: PRIMA e DOPO con pixel reali, niente flottanti interattivi.

## 1. Login obbligatorio per il pannello (PRIMA assente)

PRIMA (misurato prima del fix): `GET /api/state` = **401**, ma la pagina mostrava solo la fixture
"dati di esempio" senza alcun accesso. Nessun modo di entrare.

DOPO:

```
+--------------------------------------------------------------+
|  (header sticky 56px)                                        |
|  Testimone - pannello                          [tema]        |
+--------------------------------------------------------------+
|                                                              |
|   +------------------------------------------------------+   |
|   | Testimone                                            |   |
|   | Pannello di controllo del servizio.                  |   |
|   | Accedi con Google per vedere i tuoi dati.            |   |
|   |                                                      |   |
|   |            [ Accedi con Google ]  (>= 44px)          |   |
|   |                                                      |   |
|   | <messaggio stato / errore, 12px, --muted>            |   |
|   +------------------------------------------------------+   |
|                                                              |
+--------------------------------------------------------------+
```

Stati: `idle` (card), `popup Google` (account chooser + consenso), `2FA` (gate umano, finestra aperta),
`ok` (sessionStorage `testimone-session` + pannello), `errore` (401/403 -> sessione scartata + card con
motivo). Zona interattiva unica = bottone GSI (44px) + eventuale link tema in header.
Eventi non visivi: toast/errore in `#authmsg` con `role=status`.

## 2. Rifiniture AA dopo falco gate (PRIMA -> DOPO, pixel misurati)

| Voce | PRIMA (falco, 3 dic) | DOPO (fix) | Guadagno |
|---|---|---|---|
| Contrasto testo muted light (11px) | 4,48 (0,02 sotto AA) | `--muted` #55647F -> #4C5A74 = **6,44** | +1,96 |
| Tap target tab | 36px | `min-height: 44px` | +8px |
| Flottanti interattivi fuori header/footer/modali | 0 | 0 | invariato |
| Overflow 360/390/768/1440 | 0 | da riverificare dopo deploy | - |

## 3. Breakpoint

360x800, 390x844, 768x1024, 1440x900. Header sticky, tab in `.tabs` con scroll orizzontale e nessun
elemento fuori dal flusso. Light e dark (`data-theme`), contrasto AA su entrambi.

## 4. Verifica

- `node healer-toolkit/fleet-quality` / falco gate: L0-L7 + responsive + light/dark.
- Login reale eseguito dall'agente (credenziali dal vault, **solo tap 2FA dell'admin**), sessione
  verificata a 2 segnali: token presente **e** `/api/state` = 200 con JSON `ok:true`.

---

## 5. Card Tracciamento nel cloud (v0.1.3, 2026-12-03)

PRIMA (v0.1.2, misurato): il pannello mostrava servizio, spazio, attivita, account, backup,
versioni, incidenti. **Nessun totale di chiamate/WhatsApp**: i dati esistevano solo nel vault del
telefono.

DOPO (v0.1.3, misurato dal falco gate alle 17:14Z): sezione **Tracciamento** nella tab Panoramica,
sopra Account, con i totali letti da D1 `track_daily` via `/api/state`:

```
+--------------------------------------------------------------+
| Tracciamento                                    [pill ok]   |
| fonte: D1 track_daily (contatori aggregati, zero PII)        |
+--------------------------------------------------------------+
|  chiamate 1 | minuti 1 | messaggi 4 | media 1 | ultimo 15:33 |
|--------------------------------------------------------------|
|  giorno      | chiamate | minuti | messaggi | media | ultimo  |
|  2026-12-03  |    1     |   1    |    4     |   1   | 15:33   |
+--------------------------------------------------------------+
```

- Dati reali verificati nel DOM 8/8 combinazioni, identici a `/api/state`
  (`calls 1, minutes 1, messages 4, media 1, lastEvent 2026-12-03 15:33`).
- Responsive 360x800, 390x844, 768x1024, 1440x900: **0 overflow**, 0 elementi larghi,
  0 flottanti interattivi fuori header/footer/modali.
- Light/dark: tema applicato 8/8, contrasto minimo **6,0** (light) e **6,77** (dark).
- Tap target tab **44 px**; icone header 44x44 su telefono (40x40 a 768/1440: rilievo P3).
- Fail-closed senza sessione: login visibile, **nessuna** card Tracciamento nel DOM.
- Falco gate L0-L7: **PRONTA, health score 100/100**; report
  `%TEMP%\opencode\falco-testimone\report-v0.1.3.md`.
