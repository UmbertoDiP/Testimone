# Contratto di design — Testimone (rotta A: Il Testimone discreto)

Data: 2026-12-02. Vale per app e landing.

## Idea
"Testimone è il calendario che ascolta al posto tuo." Non un registratore: un registro.

## Nomi pubblici
| Funzione | Nome |
|---|---|
| Calendario (home) | Il registro |
| Giorno | La giornata |
| Contatto | La voce di <nome> |
| Player | Ascolta |
| Export | Porta con te |
| Condivisione | Invia a… |

## Palette (tokens.css / Compose)
- Sfondo `#080B10`, superficie `#121A24`, bordo `#22303F`
- Testo `#EEF2F7`, muted `#93A1B3`
- Verde `#3DDC97` (primario), blu `#6AA9FF` (focus/link)
- Errore `#F87171`, raggio 20, mono per i metadati

## Tipografia
- Titoli 800, letter-spacing -0.03/-0.04; corpo 17; metadati mono 12-13.

## Struttura schermate
1. **Il registro**: mese con indicatori di presenza (pallino = giorno con audio, conteggio), oggi evidenziato, riepilogo del giorno sotto, CTA turno.
2. **La giornata**: contatti raggruppati, totale durata, righe `ora · durata · hash breve · play · selezione`.
3. **La voce di X**: storico completo del contatto, player, esporta.
4. **Porta con te**: sheet con target (giorno/contatto/selezione) e contenuto (audio, CSV, JSON, manifest), poi "Invia a…".
5. **Onboarding/PIN**: 3 passi; il PIN serve solo ad avviare/fermare il turno, modificabile sempre, reimpostabile senza perdere nulla.

## Tono
Frasi brevi, mai allarmistiche. "Oggi hai 4 voci registrate." Stati vuoti gentili.

## Vincoli
- 36 lingue per ogni nuova stringa.
- Nessun riferimento a modelli AI, nessuna emoji, icone material.
- Dati locali, condivisione solo su azione dell'utente.
