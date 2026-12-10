# Wireframe — riga "contatto" e catalogo, prima / dopo

Data: 2026-12-10. Regola di prodotto: il nome di una chiamata o di un media non e' mai
un'etichetta generica ("WhatsApp", "Chiamata", "Sconosciuto", "Chiamata registrata") se esiste
un metadato utile.

Precedenza unica (app, registratore, pannello):

1. nome dalla rubrica (`ContactDirectory`);
2. numero di telefono (E.164 o come arriva);
3. titolo del thread/gruppo WhatsApp o nome del file originale;
4. solo se davvero non c'e' nulla: `Numero sconosciuto`.

Se ci sono sia nome sia numero, il numero resta in `phoneNumber` e nel nome del file si scrive
`Nome-Numero`, cosi' il numero non si perde mai.

Misure: 1080 x 2392 px, densita' 420 dpi (1 dp = 2,625 px). Tocchi >= 48 dp, testo >= 14 sp.

---

## 1. Riga chiamata — prima

```
+------------------------------------------------+ 1080 px
| [note]  Luca Bianchi                    (play) | titolo 15 sp, 1 riga
|         12/03/2026 . Audio . 2:31 . 240 KB      | meta 12 sp, 2 righe
+------------------------------------------------+
| [note]  Sconosciuti                     (play) | etichetta generica: il numero c'era
|         12/03/2026 . Audio . 0:42 . 88 KB       | ma non veniva mostrato
+------------------------------------------------+
```

Problemi misurati sul codice vecchio:

- la riga con solo numero mostrava `Sconosciuti` (`R.string.contact_unknown` usato come ripiego);
- il numero non compariva da nessuna parte quando il nome c'era;
- il titolo del player diceva `Chiamata registrata` (`MediaPlayerSheet`).

## 2. Riga chiamata — dopo

```
+------------------------------------------------+
| [note]  Luca Bianchi                    (play) | titolo = nome dalla rubrica
|         12/03/2026 . +39 333 123 4567 . Audio . 2:31
+------------------------------------------------+ 1080 px, meta 2 righe
| [note]  +39 333 123 4567                (play) | solo numero: il numero fa da titolo
|         12/03/2026 . Audio . 0:42 . 88 KB       |
+------------------------------------------------+
| [note]  Numero sconosciuto              (play) | nulla di utile: ultima risorsa
|         12/03/2026 . Audio . 0:11 . 40 KB       |
+------------------------------------------------+
```

Nome del file corrispondente (stessa regola, `ContactLabels.fileSlug`):

```
prima:  20261210-101500_+39-333-123-4567.m4a       (solo numero, nome perso)
dopo:   20261210-101500_Luca-Bianchi-393331234567.m4a
prima:  20261210-101500_WHATSAAP... (o "com-whatsapp", "rec")
dopo:   20261210-101500_Luca-Bianchi-393331234567.m4a
```

## 3. Riga WhatsApp — prima / dopo

```
prima:
| [chat] WhatsApp . WhatsApp          | thread generico dalla notifica
|        12/03/2026 . Testo . ...      |

dopo:
| [chat] Luca Bianchi . +39 333 123 4567 | thread = contatto o gruppo
|        12/03/2026 . Testo . ...         |

dopo (gruppo):
| [chat] Cantiere Nord . Luca Bianchi  | thread = gruppo, sender = partecipante
|        12/03/2026 . Testo . ...       |
```

## 4. Catalogo Chiamate — prima

```
Chiamate (4)
[ Tutti (4) ] [ Audio (4) ]
| Luca Bianchi   12/03/2026 . Audio . 2:31   (play) |   ordine: solo cronologico
| Sconosciuti    12/03/2026 . Audio . 0:42   (play) |   righe mescolate
| Luca Bianchi   11/03/2026 . Audio . 1:10   (play) |
| Sconosciuti    11/03/2026 . Audio . 0:11   (play) |
```

## 5. Catalogo Chiamate — dopo (raggruppato per contatto)

```
Chiamate (4)
[ Tutti (4) ] [ Audio (4) ]
+ Luca Bianchi . +39 333 123 4567 . 2 -----------+  intestazione gruppo, 12 sp
| [note] 12/03/2026 . Audio . 2:31        (play) |  righe dentro il gruppo: recenti prima
| [note] 11/03/2026 . Audio . 1:10        (play) |
+ Numero sconosciuto . 2 ------------------------+
| [note] 12/03/2026 . Audio . 0:42        (play) |
| [note] 11/03/2026 . Audio . 0:11        (play) |
```

WhatsApp: gruppi per thread, ordinati per ultimo messaggio (il piu' recente in cima), dentro
ogni gruppo i messaggi dal piu' recente; l'intestazione e' il contatto o il gruppo.

## 6. Pannello (Chiamate / Messaggi)

```
prima:  <b>Chiamata</b>            (fallback quando mancava contactName)
dopo:   <b>Luca Bianchi</b>        nome
        <b>+39 333 123 4567</b>    solo numero
        <b>Numero sconosciuto</b>  nulla di utile
```

## 7. Casi limite

| Caso | Titolo riga | Nome file |
|---|---|---|
| nome + numero | nome, numero nella meta | `Nome-Numero` |
| solo numero | numero | `Numero` |
| solo nome | nome | `Nome` |
| thread WhatsApp | titolo del thread | `Titolo-thread` |
| gruppo WhatsApp | titolo del gruppo, sender in coda | `Titolo-gruppo` |
| chiamata VoIP con titolo notifica | titolo notifica | `Titolo` |
| niente di niente | `Numero sconosciuto` | `Numero-sconosciuto` |
| vecchio record con `contactName = "WhatsApp"` + numero | numero | `Numero` |
