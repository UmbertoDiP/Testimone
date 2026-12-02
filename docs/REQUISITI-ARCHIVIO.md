# Requisito — Archivio pluriennale, etichette e pulizia

Data: 2026-12-02. Fonte: richiesta owner.

## Contesto

Testimone nasce per chi lavora e vuole una traccia verificabile di cio' che accade
(compresi i casi di mobbing). Le prove servono **anni dopo**: il prodotto deve
conservare tutto finche' c'e' spazio, e solo allora aiutare a liberare spazio
in modo consapevole.

## Regole

1. **Nessuna cancellazione automatica.** Mai. Ne' per anzianita', ne' per quota.
   L'utente e' l'unico che puo' liberare spazio, con conferma esplicita.
2. **Conservazione per anni.** Il calendario naviga indietro di 5 anni (60 mesi),
   con vista per anno: quante voci, quanto spazio, quali etichette.
3. **Etichette.** Ogni registrazione puo' avere una o piu' etichette libere
   (es. "Turno", "Riunione", "Straordinario" o testo personale). Servono a
   ritrovare e a esportare per argomento, non a decidere cosa cancellare.
4. **Spazio.** L'app mostra spazio occupato dal vault e spazio libero del disco.
   Soglie: < 2 GB liberi = avviso, < 500 MB = avviso forte con azioni.
5. **Pulizia consapevole.** Dalla sezione Archivio si puo':
   - esportare un anno intero o un'etichetta (ZIP) **prima** di liberare;
   - liberare una selezione (anno, etichetta, singole voci) con dialog di conferma
     che dice esattamente quante voci e quanti byte, e ricorda che l'audio esportato
     resta nel file ZIP.
6. **Integrita'.** Ogni cancellazione rimuove anche il file audio. Se un file non
   esiste gia', la riga viene comunque rimossa ma il conteggio lo dichiara.
7. **Tutto locale.** Nessun upload, nessun account.

## Schermate

```
Archivio
  Anno 2026 · 412 voci · 3,2 GB
  Anno 2025 · 890 voci · 7,1 GB
  Etichette: Turno 900 · Riunione 120 · Straordinario 88
  Spazio: vault 10,3 GB · liberi 41,2 GB
  [ Esporta anno ]  [ Libera spazio ]
```

## Accettazione

- Migrazione Room 2->3 senza perdita di dati (colonna `labels` vuota di default).
- Filtro per etichetta nel calendario e nell'export.
- Vista anni con totali reali (query aggregate, non calcolo a occhio).
- "Libera spazio" non parte senza conferma esplicita e senza aver proposto l'export.
- Test: migrazione, filtri, totali, nessuna cancellazione senza conferma.
