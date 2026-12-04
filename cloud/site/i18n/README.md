# Localizzazione di Testimone (`cloud/site/i18n`)

Questo repertorio contiene le stringhe localizzate della landing e delle pagine pubbliche di Testimone.

## Sorgente unica e pipeline dedicata

- **Lingua attiva ora**: solo italiano (`it.json`).
- **Pipeline dedicata**: le traduzioni successive vengono generate e sincronizzate esclusivamente dalla pipeline `@genoma/i18n` (regola 88).
- **Divieto di traduzione manuale**: non aggiungere file di lingua inventati o tradotti a mano in questa cartella; la struttura `data-i18n` nel markup e il selettore lingua in `js/chrome.js` sono gia' predisposti per ricevere i dizionari prodotti dalla pipeline.

## Convenzione chiavi

- Ogni nodo testuale localizzabile porta l'attributo `data-i18n="<sezione>.<chiave>"` e contiene il testo italiano come fallback statico immediato (zero flash di chiavi grezze senza JavaScript).
- Attributi speciali: `data-i18n-aria="<chiave>"` per `aria-label` e `data-i18n-title="<chiave>"` per `title`.

