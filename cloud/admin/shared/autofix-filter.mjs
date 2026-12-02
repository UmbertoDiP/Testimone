// Filtro delle PIPELINE di autofixing: motore PURO, condiviso fra la pagina (app.js) e i test.
// Perche' un modulo e non due copie: la regola del filtro deve essere la STESSA che il test verifica,
// altrimenti il test prova una cosa e l'utente ne vede un'altra (lezione dei filtri che "non filtrano").
//
// Contratto dei campi di una riga (li scrive `bodyPipelines` negli attributi `data-afx-*`):
//   product   id canonico del prodotto ('' se non dichiarato)
//   blocked   true = chiede una mano adesso (una pipeline CHIUSA non e' bloccata)
//   finished  true = closed | released | dropped
//   text      id + incidente + messaggio + prodotto + motivo del blocco, in minuscolo

export const PIPELINE_STATUS = Object.freeze({
  ALL: 'all',
  BLOCKED: 'blocked',
  ACTIVE: 'active',
  CLOSED: 'closed',
});

function norm(v) {
  return String(v == null ? '' : v).trim().toLowerCase();
}

/**
 * Una riga passa i filtri?
 * @param {{product?:string, blocked?:boolean, finished?:boolean, text?:string}} fields
 * @param {{product?:string, status?:string, search?:string}} filters
 */
export function matchesPipeline(fields, filters = {}) {
  const f = fields || {};
  const product = norm(filters.product);
  if (product && norm(f.product) !== product) return false;

  const status = norm(filters.status) || PIPELINE_STATUS.ALL;
  if (status === PIPELINE_STATUS.BLOCKED && !f.blocked) return false;
  if (status === PIPELINE_STATUS.ACTIVE && (f.blocked || f.finished)) return false;
  if (status === PIPELINE_STATUS.CLOSED && !f.finished) return false;

  const search = norm(filters.search);
  if (search) {
    // Piu' parole = tutte devono comparire (ricerca AND, come ci si aspetta da una casella "cerca").
    const hay = norm(f.text);
    for (const word of search.split(/\s+/).filter(Boolean)) {
      if (!hay.includes(word)) return false;
    }
  }
  return true;
}

/**
 * Conteggi sulle righe VISIBILI: cosi' i numeri in testa alla card non possono contraddire l'elenco.
 * @returns {{shown:number,total:number,blocked:number,active:number,closed:number}}
 */
export function countPipelines(list, filters = {}) {
  const rows = Array.isArray(list) ? list : [];
  const out = { shown: 0, total: rows.length, blocked: 0, active: 0, closed: 0 };
  for (const row of rows) {
    if (!matchesPipeline(row, filters)) continue;
    out.shown += 1;
    if (row.blocked) out.blocked += 1;
    else if (row.finished) out.closed += 1;
    else out.active += 1;
  }
  return out;
}

/** I filtri sono tutti vuoti? (serve al bottone "azzera": disabilitato quando non c'e' nulla da azzerare) */
export function filtersEmpty(filters = {}) {
  return !norm(filters.product) && (!norm(filters.status) || norm(filters.status) === PIPELINE_STATUS.ALL)
    && !norm(filters.search);
}
