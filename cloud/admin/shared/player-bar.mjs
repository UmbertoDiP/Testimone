// Barra player persistente: HTML come stringa + binding separato.
// Perche' esiste: il media element vive fuori da questo HTML (in `#playerhost`), cosi' un re-render
// della barra non interrompe la riproduzione. L'app fa lo stesso con `PlayerBar` + `TrackPlayerState`.

import { iconSvg as defaultIconSvg } from './icons.mjs';

export const PLAYER_LABELS = Object.freeze({
  play: 'Riproduci',
  pause: 'Pausa',
  next: 'Voce successiva',
  prev: 'Voce precedente',
  close: 'Chiudi player',
  speed: 'Velocita',
  seek: 'Posizione della riproduzione',
  loading: 'decifro la voce...',
  locked: 'sblocca il vault per riprodurre',
  error: 'voce non leggibile',
  tooLarge: 'voce oltre il limite di 200 MB: scaricala',
  unsupported: 'formato non supportato dal browser: scaricalo',
  empty: 'nessuna voce in coda',
  download: 'Scarica',
  queuePosition: 'in coda',
});

// Sempre m:ss, mai NaN: un tempo inventato e' peggio di nessun tempo.
export function formatClock(ms) {
  const n = Number(ms);
  if (!Number.isFinite(n) || n <= 0) return '0:00';
  const total = Math.floor(n / 1000);
  const m = Math.floor(total / 60);
  const s = total % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

const esc = (v) => String(v == null ? '' : v)
  .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;').replace(/'/g, '&#39;');

function btn(action, label, icon, extra = '') {
  return `<button type="button" class="pb-btn${extra}" data-player-action="${action}"`
    + ` aria-label="${esc(label)}" title="${esc(label)}">${icon}</button>`;
}

export function playerBarHtml(state = {}, { labels = PLAYER_LABELS, iconSvg = defaultIconSvg } = {}) {
  const status = String(state.status || 'idle');
  if (status === 'idle') return '';
  const item = state.item || null;
  const q = state.queue || { index: 0, size: 0 };
  const speed = Number(state.speed) > 0 ? Number(state.speed) : 1;
  const title = item && item.title ? item.title : (labels.empty || PLAYER_LABELS.empty);
  const sub = item && item.subtitle ? item.subtitle : '';
  const queueLabel = q.size > 1 ? `${q.index + 1}/${q.size} ${labels.queuePosition || ''}`.trim() : '';

  let body;
  if (status === 'locked') {
    body = `<span class="pb-title" data-player-title>${esc(labels.locked || PLAYER_LABELS.locked)}</span>`;
  } else if (status === 'error' || status === 'too_large' || status === 'unsupported') {
    const msg = status === 'too_large' ? labels.tooLarge
      : (status === 'unsupported' ? labels.unsupported : labels.error);
    body = `<div class="pb-main"><span class="pb-title" data-player-title>${esc(title)}</span>`
      + `<span class="pb-sub">${esc(msg || '')}</span></div>`
      + btn('download', labels.download || PLAYER_LABELS.download, iconSvg('download'));
  } else {
    const playing = status === 'playing';
    const loading = status === 'loading';
    const pos = Number(state.positionMs) || 0;
    const dur = Number(state.durationMs) || 0;
    body = `<div class="pb-main">
        <span class="pb-title" data-player-title>${esc(title)}</span>
        ${sub ? `<span class="pb-sub">${esc(sub)}</span>` : ''}
        ${queueLabel ? `<span class="pb-sub">${esc(queueLabel)}</span>` : ''}
      </div>`
      + `<div class="pb-ctrl">`
      + btn('prev', labels.prev || PLAYER_LABELS.prev, iconSvg('skip-back'))
      + btn(playing ? 'pause' : 'play', playing ? (labels.pause || PLAYER_LABELS.pause) : (labels.play || PLAYER_LABELS.play),
        playing ? iconSvg('pause') : iconSvg('play'))
      + btn('next', labels.next || PLAYER_LABELS.next, iconSvg('skip-forward'))
      + `</div>`
      + `<input class="pb-seek" data-player-seek type="range" min="0" max="${Math.max(dur, 1)}" value="${Math.min(pos, Math.max(dur, 1))}"`
      + ` step="1000" aria-label="${esc(labels.seek || PLAYER_LABELS.seek)}"`
      + `${loading ? ' aria-disabled="true" disabled' : ''}>`
      + `<span class="pb-time" data-player-time>${formatClock(pos)} / ${formatClock(dur)}</span>`
      + btn('speed', `${labels.speed || PLAYER_LABELS.speed} ${speed}x`, `<span>${speed}x</span>`)
      + btn('close', labels.close || PLAYER_LABELS.close, iconSvg('x'), ' pb-close');
  }

  const statusMsg = status === 'loading' ? `<span class="pb-sub">${esc(labels.loading || PLAYER_LABELS.loading)}</span>` : '';
  return `<div class="playerbar" data-player-bar data-status="${esc(status)}" role="region"`
    + ` aria-label="${esc(labels.play || PLAYER_LABELS.play)}">${body}${statusMsg}</div>`;
}

// Scorciatoie: mai dentro un campo di testo (chi scrive non deve far partire l'audio).
export function keyToAction(key, { hasNext = false, hasPrev = false, target = null } = {}) {
  const tag = target && target.tagName ? String(target.tagName).toUpperCase() : '';
  const editable = tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT'
    || (target && target.isContentEditable);
  if (editable) return null;
  switch (key) {
    case ' ':
    case 'Spacebar':
    case 'k':
    case 'K':
      return 'toggle';
    case 'ArrowRight':
      return hasNext ? 'next' : 'seek-forward';
    case 'ArrowLeft':
      return hasPrev ? 'prev' : 'seek-back';
    case 'Escape':
      return 'close';
    default:
      return null;
  }
}

export function playerBarBind(root, handlers = {}) {
  if (!root || typeof root.addEventListener !== 'function') return { destroy() {} };
  const onClick = (e) => {
    const b = e.target && e.target.closest ? e.target.closest('[data-player-action]') : null;
    if (!b || !root.contains(b)) return;
    e.preventDefault();
    const a = b.getAttribute('data-player-action');
    if (a === 'play' && handlers.onPlay) handlers.onPlay();
    else if (a === 'pause' && handlers.onPause) handlers.onPause();
    else if (a === 'next' && handlers.onNext) handlers.onNext();
    else if (a === 'prev' && handlers.onPrev) handlers.onPrev();
    else if (a === 'close' && handlers.onClose) handlers.onClose();
    else if (a === 'speed' && handlers.onSpeed) handlers.onSpeed();
    else if (a === 'download' && handlers.onDownload) handlers.onDownload();
  };
  const onSeek = (e) => {
    const el = e.target;
    if (!el || !el.matches || !el.matches('[data-player-seek]')) return;
    if (handlers.onSeek) handlers.onSeek(Number(el.value) || 0);
  };
  root.addEventListener('click', onClick);
  root.addEventListener('input', onSeek);
  root.addEventListener('change', onSeek);
  return {
    destroy() {
      root.removeEventListener('click', onClick);
      root.removeEventListener('input', onSeek);
      root.removeEventListener('change', onSeek);
    },
  };
}
