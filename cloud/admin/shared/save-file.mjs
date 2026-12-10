// T-220b — il download grande non deve vivere in RAM.
//
// Perche' esiste: `URL.createObjectURL(blob)` su un ZIP da centinaia di MB tiene TUTTA la copia
// in memoria e il browser puo' chiudere la scheda. Con il File System Access API il file si
// scrive a blocchi sul disco scelto dall'utente, e la RAM contiene un blocco alla volta.
//
// Regola d'oro: il picker va aperto DENTRO il gesto dell'utente (prima di decifrare), altrimenti
// Chrome lo rifiuta con SecurityError. Qui si separano le due fasi: `pickSaveTarget` (subito)
// e `writeBlobToHandle` (alla fine, quando i byte sono pronti).

export const SAVE_CHUNK_BYTES = 4 * 1024 * 1024;

/** Il browser sa scrivere su disco scegliendo il file? (Chrome/Edge desktop, secure context) */
export function supportsDiskSave(win) {
  return !!(win && typeof win.showSaveFilePicker === 'function' && win.isSecureContext !== false);
}

/**
 * Apre il selettore di destinazione. Ritorna:
 * - `{ handle }`      : si scrivera' sul file scelto
 * - `{ handle: null }`: browser senza picker (si usa il download classico)
 * - `{ cancelled: true }`: l'utente ha annullato (non si deve decifrare nulla)
 */
export async function pickSaveTarget(name, opts = {}) {
  const win = opts.win || globalThis;
  const picker = opts.picker || win.showSaveFilePicker;
  if (typeof picker !== 'function') return { handle: null };
  // In automazione (webdriver) il selettore nativo non e' governabile e puo' restare appeso:
  // si usa il download classico, che e' anche cio' che i test devono poter osservare.
  const nav = win.navigator || (typeof globalThis !== 'undefined' ? globalThis.navigator : null);
  if (opts.forcePicker !== true && nav && nav.webdriver === true) {
    return { handle: null, reason: 'automazione: si usa il download classico' };
  }
  try {
    const handle = await picker.call(win, {
      suggestedName: name,
      types: opts.types || [{
        description: 'Archivio ZIP',
        accept: { 'application/zip': ['.zip'] },
      }],
    });
    return { handle: handle || null };
  } catch (error) {
    // Solo l'annullamento dell'utente ferma l'export. `NotAllowedError` (nessun gesto valido,
    // ambiente headless, iframe) NON e' una scelta dell'utente: si torna al download classico.
    if (error && error.name === 'AbortError') return { cancelled: true };
    return { handle: null, reason: String((error && error.message) || error) };
  }
}

/**
 * Scrive il blob a blocchi. Non usa `pipeTo` perche' qui serve sapere quanti byte sono passati
 * e perche' il test deve poter contare le `write()` senza un vero stream.
 */
export async function writeBlobToHandle(handle, blob, opts = {}) {
  const chunk = Math.max(64 * 1024, Number(opts.chunkBytes) || SAVE_CHUNK_BYTES);
  const writable = await handle.createWritable();
  let written = 0;
  try {
    for (let offset = 0; offset < blob.size; offset += chunk) {
      const slice = blob.slice(offset, Math.min(offset + chunk, blob.size));
      await writable.write(await slice.arrayBuffer());
      written += slice.size;
    }
    await writable.close();
  } catch (error) {
    // Il writer va chiuso comunque: un file a meta' e' meglio di un handle appeso.
    try { await writable.abort(); } catch { /* gia' chiuso */ }
    throw error;
  }
  return { bytes: written };
}

/**
 * Salvataggio con il gesto gia' consumato: usa l'handle se c'e', altrimenti il download classico.
 * `anchor` e' iniettabile per il test.
 */
export function downloadViaAnchor(blob, name, opts = {}) {
  const doc = opts.document || globalThis.document;
  const urlFactory = opts.createObjectURL || ((b) => globalThis.URL.createObjectURL(b));
  const revoke = opts.revokeObjectURL || ((u) => globalThis.URL.revokeObjectURL(u));
  if (!doc) throw new Error('documento non disponibile per il download');
  const url = urlFactory(blob);
  const a = doc.createElement('a');
  a.href = url;
  a.download = name;
  a.rel = 'noopener';
  doc.body.appendChild(a);
  a.click();
  a.remove();
  (opts.revokeLater || ((fn) => setTimeout(fn, 4000)))(() => revoke(url));
  return { mode: 'ram' };
}

/** Salva davvero: disco se possibile, altrimenti RAM. Ritorna il modo usato e i byte scritti. */
export async function saveBlob(blob, name, target, opts = {}) {
  if (target && target.cancelled) return { mode: 'cancelled', bytes: 0 };
  if (target && target.handle) {
    const { bytes } = await writeBlobToHandle(target.handle, blob, opts);
    return { mode: 'disk', bytes };
  }
  downloadViaAnchor(blob, name, opts);
  return { mode: 'ram', bytes: blob.size };
}
