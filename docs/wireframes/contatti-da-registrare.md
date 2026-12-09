# Wireframe — Contatti da registrare

Data: 2026-12-02. Schermata: elenco dei soggetti che il turno deve registrare.

## PRIMA — Dashboard attuale (misure reali, 1080x2392 @420dpi ≈ 411x911 dp)

```
┌───────────────────────────────────────────┐ 411dp
│ Shift Recorder                   56dp    │
│ Registrazione del turno con hash forense  │ 20dp
│ ● Turno fermo                    24dp    │
│ ┌───────────────────────────────────────┐ │
│ │ PIN (4-8 cifre)                       │ │ 56dp
│ │ Ripeti il PIN                         │ │ 56dp
│ │ [ Salva PIN ]                         │ │ 48dp
│ └───────────────────────────────────────┘ │
│ ┌ Segnali ┐ ┌ Motore ┐ ┌ Permessi ┐       │
│ │ ...     │ │ ...    │ │ ...      │       │
│ └─────────┘ └────────┘ └──────────┘       │
│ Registrazioni                              │
│ ┌───────────────────────────────────────┐ │
│ │ [ Esporta ZIP ]                       │ │
│ └───────────────────────────────────────┘ │
└───────────────────────────────────────────┘
```

Manca del tutto la scelta di **chi** registrare: oggi registra qualsiasi chiamata con turno attivo
e PIN sbloccato.

## DOPO — Dashboard con la nuova card

```
│ ┌───────────────────────────────────────┐ │
│ │ Contatti da registrare                │ │
│ │ 12 selezionati · 9 WhatsApp           │ │ 20dp
│ │ Sconosciuti: registrati               │ │ 20dp
│ │ [ Gestisci ]                          │ │ 48dp
│ └───────────────────────────────────────┘ │
```

## DOPO — Schermata "Contatti da registrare" (390dp)

```
┌───────────────────────────────────────────┐
│ ←  Contatti da registrare         56dp    │  ← header, tap target 48dp
│                                           │
│ CHI REGISTRARE                            │
│ ┌───────────────────────────────────────┐ │
│ │ (•) Selezionati + numeri sconosciuti  │ │ 56dp  ← default
│ │ ( ) Solo selezionati                  │ │ 56dp
│ │ ( ) Tutti i contatti                  │ │ 56dp
│ └───────────────────────────────────────┘ │
│                                           │
│ [x] Importa i contatti WhatsApp all'avvio │ 48dp  ← default ON
│                                           │
│ ── Cerca ─────────────────────────────────│
│ ┌───────────────────────────────────────┐ │
│ │ 🔍 Cerca nome o numero                │ │ 56dp
│ └───────────────────────────────────────┘ │
│ ┌───────────────────────────────────────┐ │
│ │ [x] Mario Rossi        · WhatsApp     │ │ 56dp
│ │ [ ] Anna Bianchi                      │ │ 56dp
│ │ [x] +39 333 123 4567   · manuale      │ │ 56dp
│ │ ...                                   │ │
│ └───────────────────────────────────────┘ │
│ ┌───────────────────────────────────────┐ │
│ │ + Aggiungi numero                     │ │ 48dp
│ └───────────────────────────────────────┘ │
│ ── Riepilogo ─────────────────────────────│
│ 12 selezionati · 9 da WhatsApp            │ 20dp
│ [ Importa WhatsApp ]  [ Importa rubrica ] │ 48dp
└───────────────────────────────────────────┘
```

### Stati

| Stato | Cosa vede l'utente | Comportamento |
|---|---|---|
| Vuoto | elenco vuoto + banner "Nessun contatto: importa da WhatsApp o rubrica" | il pulsante "Importa WhatsApp" è primario |
| Importazione | progress lineare + conteggio "Importati N" | idempotente: i duplicati non si sommano |
| WhatsApp non sincronizzato | banner "WhatsApp non ha sincronizzato i contatti: importo la rubrica" | fallback dichiarato, non silenzioso |
| Permesso rubrica negato | banner + pulsante "Concedi accesso" | nessuna lista finché non è concesso |
| Numero manuale | dialog: campo numerico + nome opzionale | validazione: almeno 6 cifre |
| Ricerca | filtro su nome e numero normalizzato | nessun risultato → "Nessun contatto" |

### Breakpoint e misure

| Larghezza | Layout | Note |
|---|---|---|
| 360dp | lista a una colonna, testo 2 righe max | tap target ≥ 48dp, nessun overflow orizzontale |
| 390dp (default) | come sopra | misurato sul dispositivo (411dp reali) |
| 768dp (tablet) | due colonne: policy a sinistra, lista a destra | la larghezza della lista resta ≤ 640dp |

### Zone interattive e disabilitazioni

| Zona | Abilitata quando | Disabilitata quando |
|---|---|---|
| Radio policy | sempre | mai |
| Toggle auto-import | sempre | mai |
| Checkbox contatto | permesso rubrica concesso | permesso negato (riga spiegata) |
| Aggiungi numero | sempre | durante un'importazione |
| Importa WhatsApp | permesso rubrica concesso | importazione in corso |

### Eventi non visivi

| Evento | Segnale | Priorità |
|---|---|---|
| Import completato | snackbar + suono breve | bassa |
| Contatto aggiunto | snackbar | bassa |
| Permesso negato | banner persistente | alta |
| Chiamata non registrata per policy | riga nel log del turno ("esclusa da policy") | media |

## Regole di comportamento

1. **Policy**: `SELECTED_PLUS_UNKNOWN` (default) registra i selezionati **e** i numeri non in rubrica;
   `SELECTED_ONLY` solo i selezionati; `ALL` tutto.
2. **Ambientale** e **VoIP senza numero** non sono filtrabili: si registrano sempre con turno e PIN attivi.
3. **Auto-import**: all'avvio, se non ci sono contatti e il toggle è attivo, importa i contatti
   WhatsApp (account `com.whatsapp` nei RawContacts). Se WhatsApp non ha sincronizzato nulla,
   importa la rubrica e lo dichiara.
4. **Dedup**: il confronto è sul numero normalizzato (solo cifre, confronto per suffisso ≥ 8 cifre).
5. **Rimozione**: togliere un contatto non cancella le registrazioni già salvate.
