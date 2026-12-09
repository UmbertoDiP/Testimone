# Wireframe — Testimone, l'app completa

Data: 2026-12-02. Misure reali sul Nothing Phone (3a), 1080 × 2392 px, densità 420 dpi (1 dp = 2,625 px).
Le schermate nuove (messaggi, import, cloud) sono disegnate qui prima del codice; le esistenti sono
riportate con i pixel misurati dal dump di accessibilità.

Regole valide su OGNI schermata:

- **Indietro sempre**: freccia in testata (48 × 48 dp) **e** tasto di sistema; nessuna schermata senza
  via d'uscita. La freccia ha `contentDescription = "Indietro"`.
- **Tocchi ≥ 48 dp**, testo ≥ 14 sp, contrasto AA (4,5:1 sul testo normale), `fontScale` 0,85–2,0 senza
  tagli (le righe crescono, non si troncano i titoli).
- **TalkBack**: ordine di lettura = titolo, sottotitolo, azione, contenuto; ogni icona ha etichetta;
  ogni stato (vuoto, errore, occupato) è annunciato.
- **RTL**: layout specchiato; le frecce usano `AutoMirrored`.
- Nessun elemento flottante interattivo: tutto vive in testata, righe o pannelli.
- Suoni/vibrazione: vedi tabella finale.

---

## 1. Home — Il registro (calendario)

```
┌──────────────────────────────────────────────┐ 1080 px
│ Il registro                    ✉  ▣  ⌕  Turno│ testata 126 px
│ Le voci del turno, giorno per giorno.        │
│ [ Tutto ] [ Chiamate ] [ Messaggi ]          │ chips 44 px
│ ‹              Dicembre 2026              ›  │
│ lun mar mer gio ven sab dom                  │
│ 30   1   2   3   4   5   6                   │ cella 127×138
│  7   8 ● 9 •10  11 ●12  13                   │ ● audio  • messaggi
│ 14  15 •16  17  18  19  20                   │
├──────────────────────────────────────────────┤
│ Oggi · 4 voci · 1 thread · 18:42             │
│ Mario Rossi          3 · 12:34           ›   │ riga 74 px
│ Anna Bianchi         1 · 5:03            ›   │
│ WhatsApp · Mario     12 · 18:42          ›   │
└──────────────────────────────────────────────┘
```

Stati: caricamento (scheletro griglia), vuoto ("Nessuna voce in questo mese" + hint), errore di
lettura (riga con "Riprova"), senza permessi (card che porta ai permessi), ricerca attiva (i chip
spariscono, appare "N risultati · X" con la X 48 dp).

Interazioni: tocco giorno → La giornata; tocco riga contatto → La voce di X; ✉ → Messaggi;
▣ → Archivio; ⌕ → ricerca; Turno → schermata turno (126 × 126 px).

## 2. La giornata

```
┌──────────────────────────────────────────────┐
│ ← 9 dicembre · 4 voci · 18:42                │ testata 112 px
│ Chiamate                                     │
│ Mario Rossi          3 · 12:34           ›   │
│ Anna Bianchi         1 · 5:03            ›   │
│ Sconosciuti          2 · 1:05            ›   │
│ Messaggi                                     │
│ WhatsApp · Mario     12 · 18:42          ›   │ giorno 5
│ SMS · Anna           3 · 17:10           ›   │
│ [ Seleziona ]                                │
└──────────────────────────────────────────────┘
```

Con selezione attiva compare la barra "N selezionati · 2:31" con "Porta con te". Stato vuoto:
"Nessuna voce in questo giorno" + "Avvia il turno e le voci compariranno qui". I messaggi sono
selezionabili solo per l'export del giorno (non hanno audio).

## 3. La voce di <contatto>

```
┌──────────────────────────────────────────────┐
│ ← Mario Rossi                                │
│ 3 voci · 12:34 · 3 giorni                    │
│ [ Chiamate 3 ] [ Messaggi 12 ]               │ linguette 48 px
├──────────────────────────────────────────────┤
│ ☑ 09:12  2:31  a1b2…  ▶                      │ riga 96 px
│ ☐ 11:40  5:03  c3d4…  ▶                      │
│ Etichette: turno, riunione  [ Modifica ]     │
│ [ Porta con te ]                             │
└──────────────────────────────────────────────┘
```

Linguetta Messaggi: stesse righe del thread (mittente, ora, testo, miniatura se media), con
"Esporta conversazione". Con TalkBack la linguetta è un `Tab` con `selected`.

## 4. Player audio

```
┌──────────────────────────────────────────────┐
│ ▶  09:12 · Mario Rossi          02:31 / 05:03│ barra 72 px
│ ▬▬▬▬▬▬▬▬▬░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░  │
│    ⏪ 10s            ⏩ 10s                   │
└──────────────────────────────────────────────┘
```

Stati: in riproduzione, in pausa, errore ("File non disponibile" con "Riprova"), cuffia scollegata
(pausa automatica). Il cursore è un `Slider` con `stateDescription` "0:45 di 5:03".

## 5. Messaggi (thread)

```
┌──────────────────────────────────────────────┐
│ ← Messaggi                          ⇩ Importa│
│ WhatsApp       12 · 18:42                    │
│ SMS · Anna      3 · 17:10                    │
│ …                                            │
└──────────────────────────────────────────────┘
```

Vuoto: "Nessun messaggio importato" + spiegazione. Import: pannello (vedi 6).

## 6. Import (pannello)

```
┌──────────────────────────────────────────────┐
│ Importa                                      │
│ ┌──────────────────────────────────────────┐ │
│ │ WhatsApp · da un'esportazione della chat │ │
│ │ Scegli il file .txt o .zip               │ │
│ └──────────────────────────────────────────┘ │
│ ┌──────────────────────────────────────────┐ │
│ │ SMS · dai contatti scelti per il turno   │ │
│ │ Serve il permesso SMS                    │ │
│ └──────────────────────────────────────────┘ │
│ Esito: "12 nuovi messaggi · 3 media"         │
└──────────────────────────────────────────────┘
```

Stati: file troppo grande (> 200 MB) → errore dichiarato; ZIP senza .txt → errore; permesso negato →
riga con "Apri impostazioni"; import in corso → progresso indeterminato con testo.

## 7. Archivio

```
┌──────────────────────────────────────────────┐
│ ← Archivio                                   │
│ Spazio · Registrazioni 10,3 GB · Liberi 41 GB│
│ Nessuna registrazione viene cancellata da sola│
│ Integrità delle prove              [Verifica]│
│ Anno per anno                                │
│ 2026 · 412 voci · 3,2 GB                     │
│ [ Esporta anno ]   [ Libera spazio ]         │
└──────────────────────────────────────────────┘
```

"Libera spazio" apre il dialog a due passi con il conteggio esatto e "Esporta prima". Il pulsante è
disabilitato finché non si abilita la cancellazione.

## 8. PIN

Onboarding (3 passi): titolo, "Il PIN serve solo ad avviare e fermare il turno", campi, "Indietro"
e "Avanti", poi "Crea PIN". Sblocco: campo + "Sblocca" + "PIN dimenticato?" (48 dp). Cambio: PIN
attuale, nuovo, conferma. Reset: dialog "Le registrazioni restano" + campo nuovo PIN.

## 9. Turno

```
┌──────────────────────────────────────────────┐
│ ← Turno                                      │
│ ● In ascolto          00:42:10               │
│ Motore: Standalone · Enhanced non disponibile│
│ [ Ferma ]                                    │
│ Contatti da registrare · Gestisci            │
└──────────────────────────────────────────────┘
```

Stato senza permessi: card "Servono microfono e telefono" con "Apri impostazioni". Enhanced non
pronto: riga con "Installa Shizuku" (link) e spiegazione.

## 10. Cloud (backup)

```
┌──────────────────────────────────────────────┐
│ ← Backup nel cloud                           │
│ ☐ Attiva il backup cifrato                   │
│ Il server non può leggere i tuoi file.       │
│ Ultimo backup: mai                           │
│ [ Accedi con Google ]                        │
│ Chiave di recupero: mostra QR  ·  copia      │
│ [ Ripristina su questo telefono ]            │
└──────────────────────────────────────────────┘
```

Senza consenso la riga di rete resta spenta (l'app non chiede Internet). Con consenso compare lo
stato reale (ultimo backup, spazio, errori). Il QR contiene la chiave; il server non la riceve.

## 11. Vault web (PC/telefono)

```
┌───────────────────────────────────────────────────────────────┐
│ Testimone                    Mario Rossi ▾        [ Esci ]    │
│ ‹  Dicembre 2026  ›     [Tutto] [Chiamate] [Messaggi]         │
│ ┌──────────────┬────────────────────────────────────────────┐ │
│ │ 30  1  2  3  │ 9 dicembre · 4 voci · 18:42                │ │
│ │  7  8 ● 9 •  │ Mario Rossi     3 · 12:34      ▶            │ │
│ │ 14 15 16 17  │ WhatsApp · Mario 12 · 18:42    ▶            │ │
│ └──────────────┴────────────────────────────────────────────┘ │
└───────────────────────────────────────────────────────────────┘
```

Breakpoint: 360 (una colonna, calendario collassato), 768 (due colonne), 1440 (calendario 320 px +
contenuto). Player sticky in basso, 64 px, con tastiera (spazio = play/pausa, ←/→ = 10 s).

## 12. Pannello admin (sito separato)

```
┌───────────────────────────────────────────────────────────────┐
│ Panoramica | Account | Backup | Versioni | Incidenti           │
│ Account attivi 12 · Backup 8 · Spazio 4,2 GB / 10 GB           │
│ Ultima release servita 0.7.0 · Incidenti aperti 1              │
└───────────────────────────────────────────────────────────────┘
```

Ogni sezione dichiara la fonte e lo stato; niente verde senza prova. Accesso solo con l'account
admin (elenco lato server).

---

## Eventi non visivi

| Evento | Segnale |
|---|---|
| Turno avviato | vibrazione breve + notifica persistente |
| Turno fermato | vibrazione doppia |
| Errore di registrazione | notifica con suono di avviso (canale "errori") |
| Import completato | notifica silenziosa con il conteggio |
| Backup completato | nessun suono; riga di stato aggiornata |
| Integrità fallita | notifica ad alta priorità con "Apri archivio" |
