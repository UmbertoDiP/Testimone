# Testimone 0.18.16

Trascrizione gratuita e on-device con whisper.cpp: il riconoscimento non passa più da un
server e non consuma credito.

## Motore

- **whisper.cpp in locale** (arm64), modello `small` quantizzato (`q5_1`, 190 MB) scaricato
  la prima volta solo su Wi-Fi e con batteria non bassa, con SHA-256 verificato. Chi vuole il
  massimo può attivare il modello `medium` dalle impostazioni.
- **Vosk resta solo come riserva**: se il modello whisper non è disponibile la registrazione
  resta in coda e viene ripresa dopo il download, invece di degradare subito.
- **Una trascrizione alla volta**: la corsia unica evita due whisper in parallelo sullo stesso
  telefono. I lavori lunghi girano in foreground service, così non vengono interrotti dal
  limite di dieci minuti di JobScheduler.
- **Niente loop sull'audio senza parlato**: finestre indipendenti, fallback di temperatura e
  soppressione dei token non parlati.

## Affidabilità

- **Cifratura regge i file grandi**: AES/GCM di Android tiene tutto il ciphertext in memoria
  fino alla fine, quindi oltre i 64 MB la cifratura andava in `OutOfMemory` e il file restava
  in chiaro. Nuovo formato a blocchi indipendenti da 4 MB (indice e totale nel AAD, contro
  riordino e troncamento), con lettura retrocompatibile del formato precedente.
- **Ciclo delle finestre corretto**: sull'ultimo pezzo di audio l'avanzamento diventava di un
  campione e il lavoro non finiva mai.
- **Misura invece di ipotesi**: tracce di tempo per decodifica, inizializzazione e ogni
  finestra, più dump delle trascrizioni in `Download/Testimone`.

## Note

- La prima trascrizione richiede il download del modello: su rete lenta può volerci qualche
  minuto, la registrazione non si perde.
- I file registrati con la versione nuova usano il formato di cifratura a blocchi: le versioni
  precedenti dell'app non li leggono. Aggiorna prima di ripristinare un backup su un telefono
  nuovo.
