// Selezione multipla con tetto di byte e di voci: pura, senza DOM.
// Perche' esiste: il pannello sapeva scaricare un file alla volta o un periodo intero, mai
// "questi tre che sto ascoltando".

export const SELECTION_ERRORS = Object.freeze({
  OVER_LIMIT: 'selection_over_limit',
  OVER_ITEMS: 'selection_over_items',
  EMPTY: 'selection_empty',
});

export function createSelection({ items = [], maxBytes = 200 * 1024 * 1024, maxItems = 500 } = {}) {
  const list = (Array.isArray(items) ? items : []).filter((it) => it && it.id != null);
  const byId = new Map(list.map((it) => [String(it.id), it]));
  const chosen = new Set();
  const bytesCap = Number(maxBytes) > 0 ? Number(maxBytes) : 200 * 1024 * 1024;
  const itemsCap = Number(maxItems) > 0 ? Math.trunc(Number(maxItems)) : 500;

  const sizeOf = (it) => {
    const n = Number(it && it.bytes);
    return Number.isFinite(n) && n > 0 ? n : 0;
  };
  const bytesOf = (set) => {
    let total = 0;
    for (const id of set) total += sizeOf(byId.get(id));
    return total;
  };

  const api = {
    has(id) { return chosen.has(String(id)); },
    add(id) {
      const key = String(id);
      if (!byId.has(key) || chosen.has(key)) return { ok: chosen.has(key), id: key };
      if (chosen.size + 1 > itemsCap) return { ok: false, reason: SELECTION_ERRORS.OVER_ITEMS };
      if (bytesOf(chosen) + sizeOf(byId.get(key)) > bytesCap) {
        return { ok: false, reason: SELECTION_ERRORS.OVER_LIMIT };
      }
      chosen.add(key);
      return { ok: true, id: key };
    },
    remove(id) {
      const key = String(id);
      const had = chosen.delete(key);
      return { ok: had, id: key };
    },
    toggle(id) {
      const key = String(id);
      return chosen.has(key) ? api.remove(key) : api.add(key);
    },
    setAll(on) {
      if (!on) {
        chosen.clear();
        return { ok: true, count: 0 };
      }
      // Si aggiunge finche' si sta nei tetti: il resto resta fuori e viene dichiarato.
      let skipped = 0;
      for (const it of list) {
        const r = api.add(it.id);
        if (!r.ok) skipped += 1;
      }
      return { ok: skipped === 0, count: chosen.size, skipped };
    },
    clear() { chosen.clear(); return api; },
    ids() { return [...chosen]; },
    count() { return chosen.size; },
    bytes() { return bytesOf(chosen); },
    isFull() { return chosen.size >= itemsCap || bytesOf(chosen) >= bytesCap; },
    items() { return [...chosen].map((id) => byId.get(id)).filter(Boolean); },
    summary() {
      const count = chosen.size;
      const label = count === 0
        ? ''
        : (count === 1 ? '1 selezionato'
          : (list.length && count === list.length ? `Tutti i ${count} selezionati` : `${count} selezionati`));
      return { count, bytes: bytesOf(chosen), label };
    },
    canPlay() {
      return [...chosen].some((id) => {
        const k = String((byId.get(id) || {}).kind || '');
        return k === 'audio' || k === 'video';
      });
    },
    canDownload() { return chosen.size > 0; },
  };
  return api;
}
