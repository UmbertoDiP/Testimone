# Requisito — PIN: onboarding, modifica, recupero

Data: 2026-12-02. Fonte: richiesta owner.

## Cosa deve capire l'utente

Il PIN **non** protegge i file, **non** cripta le registrazioni, **non** serve per esportare.
Serve **solo** a due cose:

1. **Avviare il turno** (da fermo a registrazione attiva).
2. **Fermarlo in modo sicuro** (evita stop accidentali durante il lavoro).

E' un controllo aggiuntivo, non una serratura: se lo dimentichi non perdi nulla.

## Flussi

### 1. Primo avvio — onboarding (3 passi, una volta sola)

```
┌──────────────────────────────────────┐
│ 1/3  Cosa fa Testimone               │
│ Registra le chiamate del turno e le  │
│ sigilla con SHA-256.                 │
│                         [ Avanti ]   │
├──────────────────────────────────────┤
│ 2/3  A cosa serve il PIN             │
│ Solo ad avviare e fermare il turno.  │
│ Non protegge i file, non serve per   │
│ esportarli.                          │
│                         [ Avanti ]   │
├──────────────────────────────────────┤
│ 3/3  Scegli il PIN                   │
│ 4-8 cifre. Potrai cambiarlo quando   │
│ vuoi. Se lo dimentichi, lo reimposti │
│ senza perdere le registrazioni.      │
│ [ PIN ] [ Ripeti ]     [ Crea PIN ]  │
└──────────────────────────────────────┘
```

Testi chiave (italiano base, poi 36 lingue):
- `pin_help`: "Il PIN serve solo ad avviare e fermare il turno. Non protegge i file e non serve per esportarli."
- `pin_change`: "Cambia PIN" (visibile nel turno sbloccato, nessuna richiesta oltre al PIN attuale).
- `pin_forgot`: "PIN dimenticato?" sulla schermata di sblocco.

### 2. Modifica del PIN (sempre disponibile)

- Dashboard sbloccata -> "Cambia PIN" -> PIN attuale + nuovo PIN -> salva.
- Il cambio non tocca le registrazioni e non cambia l'hash gia' calcolato.
- Dopo il cambio la sessione resta sbloccata.

### 3. PIN dimenticato — reimpostazione

```
┌──────────────────────────────────────┐
│ PIN dimenticato?                     │
│ Il PIN non protegge i file: puoi      │
│ reimpostarlo senza perdere nulla.    │
│ Le registrazioni restano.            │
│ [ Reimposta PIN ]  [ Annulla ]       │
└──────────────────────────────────────┘
```

- Conferma esplicita (dialog) -> nuovo PIN -> sblocco.
- Nessuna email, nessun account, nessun codice: non c'e' un server che possa verificare l'identita'.
- Il reset e' registrato nel log del turno ("PIN reimpostato") per trasparenza.

## Regole

1. Il PIN non e' mai salvato: HMAC con chiave nel Keystore (gia' implementato).
2. Il reset cancella solo la verifica del PIN, **mai** le registrazioni.
3. Il PIN non e' richiesto per: leggere il vault, esportare, condividere, cambiare policy.
4. Il PIN e' richiesto per: avviare il turno, fermarlo, registrare in ambientale.
5. Onboarding mostrato una sola volta (flag in preferenze), riapribile da "Aiuto".

## Accettazione

- Primo avvio: onboarding in 3 passi, PIN creato, turno avviabile.
- "Cambia PIN" funziona da dashboard sbloccata.
- "PIN dimenticato" reimposta e sblocca, con le registrazioni intatte (test E2E).
