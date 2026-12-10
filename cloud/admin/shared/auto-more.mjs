// T-205b — la timeline non si carica "a comando": le righe arrivano mentre scorri.
//
// Perche' non si costruiscono tutte insieme: un turno pieno ha migliaia di voci e il browser
// impiega secondi a creare il DOM. Qui si tengono due cose separate:
//   1. il tetto cresce a blocchi quando la sentinella entra in vista (IntersectionObserver);
//   2. il paint delle righe fuori schermo e' delegato a `content-visibility:auto` (styles.css).
// Nessun troncamento silenzioso: il conteggio mostrato e' sempre "X di Y".

export const TIMELINE_STEP = 200;
export const TIMELINE_MAX = 20000;

/** Prossimo tetto: cresce a blocchi, non supera il totale e non supera il massimo dichiarato. */
export function nextTimelineLimit(current, total, step = TIMELINE_STEP, max = TIMELINE_MAX) {
  const cap = Math.max(step, Math.min(max, Number(current) || step));
  const size = Math.max(1, Number(step) || TIMELINE_STEP);
  const rest = Math.max(0, (Number(total) || 0) - cap);
  if (rest <= 0) return cap;
  return Math.min(cap + size, Math.max(cap, Number(total) || 0), max);
}

/**
 * Osserva la sentinella "Mostra altre" e chiama `onMore` quando sta per entrare in vista.
 * Il pulsante resta: senza IntersectionObserver (o con JS che non arriva) l'utente puo' sempre
 * premerlo, e la tastiera non dipende dallo scroll.
 */
export function attachAutoMore(opts = {}) {
  const implem = opts.IntersectionObserverImpl
    || (typeof globalThis !== 'undefined' ? globalThis.IntersectionObserver : null);
  const root = opts.root;
  if (!implem || !root || typeof root.querySelector !== 'function') return null;
  const target = root.querySelector(opts.selector || '[data-calt-more]');
  if (!target) return null;

  let fired = false;
  const observer = new implem((entries) => {
    if (fired) return;
    const visible = (entries || []).some((entry) => entry && entry.isIntersecting !== false);
    if (!visible) return;
    fired = true;
    observer.disconnect();
    opts.onMore();
  }, {
    root: opts.scrollRoot || null,
    rootMargin: opts.rootMargin || '600px 0px',
    threshold: Number(opts.threshold) || 0,
  });
  observer.observe(target);
  return observer;
}
