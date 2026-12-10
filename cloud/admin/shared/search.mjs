// RICERCA LOCALE (T-222): filtra cio' che e' GIA' decifrato in RAM, senza indice e senza rete.
//
// Perche' cosi' e non un motore full-text: i metadati sono gia' nel browser (nessun byte in piu'
// da scaricare) e servono risposte immediate su qualche migliaio di righe. Un indice (minisearch)
// avrebbe senso con centinaia di migliaia di voci: qui aggiungerebbe un motore da difendere senza
// un guadagno misurato. Quando il numero cresce, questo modulo e' l'unico punto da sostituire.
//
// Onesta': la ricerca e' per SOTTOSTRINGHE su testo normalizzato (minuscole, senza accenti):
// "citta" trova "Città", "pietro" trova "Di Pietro". Nessuna fuzzy, nessun ranking inventato.

/** Testo normalizzato per il confronto: minuscole, senza diacritici, spazi compattati. */
export function normalizeText(value) {
  if (value == null) return '';
  return String(value)
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/\s+/g, ' ')
    .trim();
}

/** Query -> elenco di token (AND): "marco audio" richiede entrambe le parole. */
export function tokensOf(query, maxTokens = 8) {
  const q = normalizeText(query);
  if (!q) return [];
  return q.split(' ').filter(Boolean).slice(0, maxTokens);
}

/** Stringa su cui cercare, costruita dai campi di una voce (null/undefined ignorati). */
export function haystackOf(...parts) {
  return normalizeText(parts.filter((p) => p != null && p !== '').join(' '));
}

/**
 * `true` se TUTTI i token compaiono nel testo. Query vuota = tutto passa (nessun filtro implicito,
 * che sarebbe un risultato inventato).
 */
export function matchesText(haystack, tokens) {
  const hay = normalizeText(haystack);
  if (!hay && tokens && tokens.length) return false;
  if (!tokens || !tokens.length) return true;
  return tokens.every((t) => hay.includes(t));
}

export function matchesQuery(value, query) {
  return matchesText(value, tokensOf(query));
}

/** Filtra una lista pura: `pick` estrae il testo su cui cercare. */
export function filterByQuery(list, query, pick) {
  const items = Array.isArray(list) ? list : [];
  const tokens = tokensOf(query);
  if (!tokens.length) return items.slice();
  const read = typeof pick === 'function' ? pick : (x) => x;
  return items.filter((x) => matchesText(read(x), tokens));
}

/**
 * Posizioni dei token nel testo ORIGINALE (per evidenziare senza rompere l'HTML):
 * il chiamante escapizza i pezzi e mette `<mark>` solo su questi intervalli.
 * Ritorna al massimo `limit` intervalli non sovrapposti, ordinati.
 */
export function hitRanges(text, query, limit = 40) {
  const raw = String(text == null ? '' : text);
  if (!raw) return [];
  const folded = [];
  let at = 0;
  for (const ch of raw) {
    const norm = normalizeText(ch);
    if (norm) folded.push({ ch: norm, start: at, end: at + ch.length });
    at += ch.length;
  }
  if (!folded.length) return [];
  const flat = folded.map((f) => f.ch).join('');
  const ranges = [];
  for (const token of tokensOf(query)) {
    let from = 0;
    while (ranges.length < limit) {
      const i = flat.indexOf(token, from);
      if (i < 0) break;
      const start = folded[i].start;
      const end = folded[i + token.length - 1].end;
      if (!ranges.some((r) => start < r.end && end > r.start)) ranges.push({ start, end });
      from = i + token.length;
    }
  }
  return ranges.sort((a, b) => a.start - b.start).slice(0, limit);
}
