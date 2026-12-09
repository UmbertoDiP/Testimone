# Wireframe — Fascicoli (home e nuova schermata)

Data: 2026-12-02 · Dispositivo di misura: A059, 1080x2392 px · App: Testimone v0.8.5
Riferimento: `docs/superpowers/specs/2026-12-02-multi-fascicoli-design.md`

## PRIMA (misurato sul telefono)

```
┌──────────────────────────────────────────────┐  y
│ Il registro                                  │  168  h 84
│ Le voci del turno, giorno per giorno.        │  252  h 53
│                                              │
│ Turno                                        │  211  h 53   (azione rapida)
│ Sessione libera                              │  516  h 53
│ Registra una conversazione dal vivo...        │  569  h 84
│                                              │
│ Il Testimone non e' al completo              │  759  h 53
│ Mancano 6 passaggi: ...                      │  828  h 84
│ Permessi utili · Accessibilita' · ...        │  928  h 42
│ Completa                                     │ 1023  h 53
│                                              │
│ Dicembre 2026                                │ 1213  h 63
│ lun  mar  mer  gio  ven  sab  dom            │ 1339  h 42
└──────────────────────────────────────────────┘  2392
```

Misure chiave: parte alta libera a 168 px; **banner 264 px** (759→1023); calendario che inizia a
**1213 px**, cioe' a meta' schermo. Non c'e' spazio per un selettore fascicolo senza spingere il
calendario ancora piu' in basso.

## DOPO (proposto)

```
┌──────────────────────────────────────────────┐  y
│ Il registro        [Lavoro principale v]     │  168  h 84   <- selettore nella riga del titolo
│ Le voci del turno, giorno per giorno.        │  252  h 53
│                                              │
│ Turno                                        │  305  h 64
│ Sessione libera                              │  390  h 64
│                                              │
│ ! 6 passaggi mancanti            Completa >  │  470  h 48   <- banner da 264 a 48 px
│                                              │
│ [Tutti] [Bar *] [Studio *] [Cliente *]       │  530  h 48   <- filtro fascicoli
│                                              │
│ Dicembre 2026                                │  600  h 63
│ lun  mar  mer  gio  ven  sab  dom            │  720  h 42
└──────────────────────────────────────────────┘  2392
```

**Pixel guadagnati**: il calendario passa da 1213 a **600 px** (−613 px, il 26% dello schermo
restituito al contenuto) e i filtri costano 48 px: il saldo e' **−565 px** per il solo banner
compattato, senza togliere nessuna informazione (il dettaglio dei passaggi resta nel wizard).

## Stati

| Stato | Cosa si vede |
|---|---|
| Nessun fascicolo oltre a quello iniziale | il selettore mostra "Lavoro principale" e non c'e' la riga filtri |
| Piu' fascicoli | selettore + chips colorate; "Tutti" sempre prima |
| Voci da assegnare | banner ambra `N voci da assegnare` con azione `Assegna`, sopra i filtri |
| Fascicolo riservato chiuso | lucchetto nel selettore; il contenuto resta nascosto finche' manca il PIN |
| Fascicolo attivo filtrato | chip selezionata con bordo, contatore del giorno ricalcolato solo su quel fascicolo |
| Fascicolo archiviato | non compare nelle chips; resta in schermata Fascicoli con etichetta "archiviato" |

## Zone interattive (minimo 44x44 px)

- Selettore fascicolo nella riga del titolo: apre un foglio con l'elenco, la voce attiva segnata.
- Chips filtro: tocco singolo, orizzontali con scroll se non entrano; "Tutti" non si puo' deselezionare.
- `Completa` del banner: apre il wizard (gia' esistente).
- `Assegna`: apre la lista delle voci "Da assegnare", ognuna con "Assegna a...".
- FAB `+` nella schermata Fascicoli: crea un fascicolo (nome, colore, riservato).

## Eventi non visivi

| Evento | Riscontro |
|---|---|
| Nuova voce finita in un fascicolo | nessun suono (silenzioso per scelta), pallino colorato del giorno aggiornato |
| Voce finita in "Da assegnare" | vibrazione breve + banner che sale (una volta per sessione) |
| Fascicolo riservato sbloccato | vibrazione breve all'apertura, lucchetto aperto in testata |
| Errore di assegnazione | vibrazione doppia + messaggio inline, nessun dialog modale |

## Breakpoint e verifica

- 360x800, 412x915, 1080x2392 (telefono reale): nessun overflow orizzontale (`scrollWidth <= clientWidth`), chip che vanno a capo o scorrono.
- Chiaro e scuro: contrasto AA sul testo delle chip e sul numero del giorno, non solo sul pallino.
- Zoom di sistema 100-150%: la riga del titolo non tronca mai il nome del fascicolo (ellissi solo sul nome lungo, con tooltip al tocco lungo).

## Note di implementazione

- Il colore del fascicolo e' un **indice di palette** (8 colori dal tema), non un hex salvato: chiaro e
  scuro restano leggibili senza doppia palette nel DB.
- Il selettore e le chips leggono lo stesso stato (`folderId` attivo): nessuna duplicazione di logica.
- Il banner compattato mantiene il testo completo nel wizard, dove c'e' spazio per spiegare.

## Applicato il 2026-12-02 (misura dopo il cambio)

Banner compattato a una riga: il dettaglio dei passaggi resta nel wizard.

| Elemento | PRIMA | DOPO (misurato su A059) | Guadagno |
|---|---|---|---|
| Banner di completezza | top 759, h 264 px | top 770, **h 53 px** | **211 px** |
| Calendario ("Dicembre 2026") | top 1213 | top **934** | **279 px** |

Restano da fare (fase UI fascicoli): selettore nella riga del titolo e riga filtri 48 px.
Anche cosi', il calendario guadagna 279 px senza togliere nessuna informazione.

## Scarico ZIP per periodo (applicato il 2026-12-02)

Il bottone e' una **icona di download** nella riga azioni della testata (sesta icona, 48 dp),
non un bottone a testo: a 360 dp due bottoni con etichetta accanto al titolo lo spezzavano.

Misure reali sul foglio aperto (A059, 1080x2392):

| Elemento | top | altezza |
|---|---|---|
| Titolo "Scarica archivio ZIP" | 1431 | 75 |
| Sottotitolo | 1538 | 42 |
| Chips Giorno/Settimana/Mese/Anno | 1649 | 53 |
| Personalizzato | 1796 | 53 |
| Riepilogo "Dicembre 2026 (01/12/2026 - 31/12/2026)" | 1954 | 53 |
| Avviso periodo vuoto | 2018 | 84 |
| Crea ZIP (disabilitato se vuoto) | 2208 | 53 |

Stati verificati: periodo con voci (riepilogo con conteggi e dimensione stimata), periodo vuoto
(avviso e Crea ZIP disabilitato), intervallo invertito (errore, nessun accesso al database),
oltre 5 anni (conferma esplicita prima di creare).

## Fase UI fascicoli (applicata il 2026-12-02)

Riga filtri e schermata dedicata, come da DOPO proposto. Il selettore nella riga del titolo
e' sostituito dalla **riga filtri** (stessa scelta, meno pixel in testa); il filtro compare
solo da 2 fascicoli in su.

```
CALENDARIO (dopo)
┌──────────────────────────────────────────────┐
│ Il registro                       [Turno]    │
│ [ZIP] [?] [Messaggi] [Archivio] [Cerca] [Tema]│
│                                              │
│ [Tutti] [Lavoro principale ●] [Cantiere ●]   │  <- solo con >= 2 fascicoli, scroll orizz.
│                                              │
│ Dicembre 2026                                │
└──────────────────────────────────────────────┘

FASCICOLI (nuova schermata)
┌──────────────────────────────────────────────┐
│ <- Fascicoli                              +  │
│ ● Lavoro principale            3 contatti  ⋮ │
│ ● Cantiere Nord   [Riservato]  2 contatti  ⋮ │
└──────────────────────────────────────────────┘
DETTAGLIO: elenco contatti collegati (con "x" per togliere) + "Assegna contatti"
           apre il foglio con le checkbox sui contatti noti (registrazioni + turno).

CONTATTO: riga "Fascicolo — <nome> [Cambia]" apre il foglio con le stesse scelte.
```

Regole applicate: archivio del predefinito impossibile (voce di menu assente e DAO che
ignora), nome max 40 caratteri con blocco dei duplicati, "Riservato" solo badge (il flag
non si cambia da qui), filtro puramente visivo (nessuna scrittura sui dati); le voci dei
contatti non assegnati restano in "Tutti" e nel predefinito.

Da misurare sul dispositivo appena e' libero (in questa fase il telefono era impegnato in
altri test): altezza reale della riga filtri e overflow orizzontale a 360 dp. La verifica
strutturale e' coperta dal test strumentato `FoldersUiTest` e dai test JVM del repository.

