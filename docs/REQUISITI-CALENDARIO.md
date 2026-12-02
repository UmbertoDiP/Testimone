# Requisito — App a calendario (refactoring completo)

Data: 2026-12-02. Fonte: richiesta owner.

## Obiettivo

La schermata principale diventa un **calendario**. Toccando un giorno si apre la giornata:
audio di quel giorno **raggruppati per contatto**, e dentro ogni contatto tutto lo storico
strutturato (data, ora, durata, motore, hash, dimensione).

## Struttura

```
Calendario (mese)
  └─ Giorno
       ├─ Contatto A (3 registrazioni, 12:34 totali)
       │    ├─ 09:12 · 2:31 · SHA-256 · [seleziona]
       │    └─ 11:40 · 5:03 · SHA-256 · [seleziona]
       ├─ Contatto B (1 registrazione)
       └─ Numeri sconosciuti (2)
```

## Funzioni richieste

1. **Calendario**: mese corrente, pallini sui giorni con registrazioni, conteggio per giorno,
   scorrimento mesi, "oggi" evidenziato.
2. **Giorno**: elenco per contatto, totale durata, selezione multipla (singola, per contatto,
   tutto il giorno).
3. **Contatto**: dettaglio con tutte le registrazioni, riproduzione audio, metadati e hash.
4. **Export multi-modalita'**:
   - ZIP completo del giorno;
   - ZIP del solo contatto;
   - ZIP della selezione;
   - solo audio (senza CSV/JSON) oppure completo (CSV + JSON + manifest + audio).
5. **Condivisione**: share sheet Android (FileProvider) verso PC via Quick Share, Dropbox,
   OneDrive, Google Drive, email. Nessun account interno, nessun cloud obbligatorio.
6. **Ricerca**: per nome contatto o numero, con risultati che aprono il giorno.

## Vincoli

- Room gia' presente: aggiungere query per giorno/contatto senza rompere la migrazione.
- File audio restano privati; l'export passa da FileProvider.
- UI Compose, material3, icone lucide-equivalenti (material-icons-extended), niente emoji.
- 36 lingue: le nuove stringhe entrano nella base italiana e vanno tradotte.
- Test unitari (raggruppamento per giorno/contatto, selezione, nomi ZIP) + E2E sul dispositivo.

## Criterio di accettazione

Dalla dashboard si apre il calendario, si sceglie un giorno, si vede un contatto, si seleziona
una registrazione, si esporta lo ZIP del contatto e lo si condivide: tutto senza crash e con
hash verificabile.
