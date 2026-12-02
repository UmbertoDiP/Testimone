# Requisiti — messaggi (WhatsApp/SMS), metadati chiamata e cloud

Data: 2026-12-02. Decisioni prese dall'owner in chat (le quattro risposte del 2 dicembre).

## Perimetro

1. **Cloud**: accesso con Google, backup **cifrato** e **opt-in**. Senza consenso esplicito l'app resta
   senza permesso di rete. L'admin e' riconosciuto **lato server** tramite un elenco in un segreto del
   Worker: l'email del titolare non compare nel bundle, nei log o nei file (regola 97).
2. **WhatsApp**: le conversazioni si acquisiscono **solo** importando l'esportazione che WhatsApp produce
   (Esporta chat). Nessuna cattura dal vivo: i messaggi sono cifrati end-to-end e chiusi nel sandbox
   dell'app, e un'acquisizione occulta di conversazioni di terzi sarebbe intercettazione.
3. **SMS**: import **opt-in**, solo dai contatti scelti, salvati **solo sul telefono** (salvo il backup
   cifrato se l'utente lo attiva).
4. **Metadati chiamata**: tipo (in entrata/uscita/persa), SIM, account telefonico, durata, segmenti,
   hash — tutto ciò che Android espone alla app.

## Modello dati (Room v4)

- `recordings`: nuove colonne `callType`, `simSlot`, `phoneAccount`, `metadataJson`. Migrazione
  additiva, nessuna riga persa, nessuna migrazione distruttiva.
- `messages`: `kind` (WHATSAPP|SMS), `threadKey`, `threadTitle`, `sender`, `outgoing`, `body`, `media`,
  `system`, `sentAtEpochMs`, `importId`, `labels`.
- `import_batches`: nome del file, SHA-256 del file importato, dimensione, numero di voci, data.
  L'impronta dell'esportazione e' la prova che il testo importato è quello consegnato da WhatsApp.

## Import WhatsApp (puro, testabile su JVM)

- Formati: `[gg/mm/aa, hh:mm:ss] Nome: testo` (iOS) e `gg/mm/aa, hh:mm - Nome: testo` (Android) con
  separatori `/`, `.`, `-` e secondi opzionali.
- Ordine data: se un giorno e' > 12 la fila è `gg/mm`, se il mese è > 12 è `mm/gg`, altrimenti `gg/mm`.
- Messaggi di sistema (cifratura, "ha aggiunto", "ha cambiato l'oggetto") conservati come `system`.
- Media: `<Media omitted>`, `image/video/audio/sticker/document omitted`, `GIF omitted`.
- Nome chat dal file (`WhatsApp Chat with X`, `Chat WhatsApp con X`, `WhatsApp-Chat mit X`, ...).
  Per le chat 1:1 i messaggi di X sono in entrata, gli altri in uscita; nei gruppi non si inventa il
  mittente: restano in entrata con il nome scritto da WhatsApp.
- ZIP: si legge il primo `.txt` dentro l'archivio.

## Esportazione

Quando la selezione include messaggi, lo ZIP aggiunge `messages.csv`, `messages.json` e nel manifest
l'elenco dei batch importati con il loro SHA-256. Gli audio restano nella stessa struttura.

## Gate

- Unit: parser WhatsApp (formati, date ambigue, sistema, media, zip), raggruppamento messaggi.
- Strumentati: migrazione 3→4 su vault esistente, import di un file reale, export con messaggi.
- Dispositivo: installazione **sopra** la 0.6.2 (migrazione reale) e verifica che le registrazioni
  precedenti restino leggibili.

## Cloud (seconda fase)

- Worker `testimone-api` su Cloudflare (D1 per gli account, R2 per i backup).
- Login Android con Credential Manager + Google ID token; il Worker verifica firma, audience e scadenza.
- Backup: il client cifra con AES-GCM e una chiave derivata dal token + sale locale; il server conserva
  solo ciphertext. L'admin è un elenco in `ADMIN_EMAILS` nei segreti del Worker.
- La landing e l'informativa privacy vengono aggiornate **prima** del rilascio che introduce la rete.
