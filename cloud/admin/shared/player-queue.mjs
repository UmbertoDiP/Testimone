// Coda di riproduzione del pannello: macchina a stati PURA, senza DOM.
// Perche' esiste: l'app ha `TrackPlayerState` (VaultScreen.kt:1430) e il pannello no, quindi ogni
// voce chiudeva la precedente invece di continuare la coda.

export const QUEUE_ERRORS = Object.freeze({
  EMPTY: 'queue_empty',
  BAD_INDEX: 'bad_index',
  BAD_ITEM: 'bad_item',
});

// Un item senza id non e' riproducibile: si scarta invece di produrre una riga muta.
export function normalizeQueueItem(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const id = raw.id == null ? '' : String(raw.id).trim();
  if (!id) return null;
  const bytes = Number(raw.bytes);
  return {
    id,
    title: String(raw.title == null ? '' : raw.title),
    subtitle: String(raw.subtitle == null ? '' : raw.subtitle),
    kind: String(raw.kind == null ? '' : raw.kind),
    mime: String(raw.mime == null ? '' : raw.mime),
    bytes: Number.isFinite(bytes) && bytes > 0 ? bytes : 0,
    entry: raw.entry && typeof raw.entry === 'object' ? raw.entry : null,
    source: raw.source || null,
  };
}

function clampIndex(i, size) {
  if (!size) return 0;
  const n = Number.isFinite(i) ? Math.trunc(i) : 0;
  if (n < 0) return 0;
  if (n > size - 1) return size - 1;
  return n;
}

export function createQueue(items = [], startIndex = 0) {
  const list = (Array.isArray(items) ? items : [])
    .map(normalizeQueueItem)
    .filter(Boolean);
  let index = clampIndex(startIndex, list.length);

  const api = {
    get size() { return list.length; },
    get index() { return index; },
    items() { return list.slice(); },
    at(i) {
      const n = Number(i);
      if (!Number.isFinite(n)) return null;
      const k = Math.trunc(n);
      return k >= 0 && k < list.length ? list[k] : null;
    },
    current() { return list.length ? list[index] : null; },
    get hasNext() { return list.length > 0 && index < list.length - 1; },
    get hasPrev() { return list.length > 0 && index > 0; },
    next() {
      if (!api.hasNext) return null;
      index += 1;
      return list[index];
    },
    prev() {
      if (!api.hasPrev) return null;
      index -= 1;
      return list[index];
    },
    select(id) {
      const key = id == null ? '' : String(id);
      const found = list.findIndex((it) => it.id === key);
      if (found < 0) return null;
      index = found;
      return list[index];
    },
    selectAt(i) {
      const n = Number(i);
      if (!Number.isFinite(n)) return null;
      const k = Math.trunc(n);
      if (k < 0 || k >= list.length) return null;
      index = k;
      return list[index];
    },
    // Fine coda: si resta sull'ultima voce (nessun avvolgimento silenzioso).
    ended() {
      if (!list.length) return { ok: false, reason: QUEUE_ERRORS.EMPTY };
      return { ok: true, atEnd: !api.hasNext, item: list[index] };
    },
    clear() {
      list.length = 0;
      index = 0;
      return api;
    },
    toJSON() {
      return { size: list.length, index, item: api.current() };
    },
  };
  return api;
}
