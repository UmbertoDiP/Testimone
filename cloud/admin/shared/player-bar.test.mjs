import { test } from 'node:test';
import assert from 'node:assert/strict';
import { playerBarHtml, formatClock, keyToAction, playerBarBind, PLAYER_LABELS } from './player-bar.mjs';

const icon = (name) => `<svg data-icon="${name}"></svg>`;
const item = { id: 'a', title: 'Mario Rossi', subtitle: 'audio 0:42', kind: 'audio' };

test('formatClock: sempre m:ss, mai NaN', () => {
  assert.equal(formatClock(0), '0:00');
  assert.equal(formatClock(7000), '0:07');
  assert.equal(formatClock(63000), '1:03');
  assert.equal(formatClock(3660000), '61:00');
  assert.equal(formatClock(null), '0:00');
  assert.equal(formatClock(NaN), '0:00');
  assert.equal(formatClock(-500), '0:00');
});

test('idle non produce HTML: zero pixel occupati', () => {
  assert.equal(playerBarHtml({ status: 'idle' }), '');
});

test('playing mostra titolo, tempo e le azioni del contratto', () => {
  const html = playerBarHtml({ status: 'playing', item, positionMs: 5000, durationMs: 42000, speed: 1, queue: { index: 0, size: 3 } }, { iconSvg: icon });
  assert.match(html, /data-status="playing"/);
  assert.match(html, /Mario Rossi/);
  assert.match(html, /0:05 \/ 0:42/);
  for (const a of ['pause', 'next', 'prev', 'speed', 'close']) {
    assert.match(html, new RegExp(`data-player-action="${a}"`), `manca ${a}`);
  }
  assert.match(html, /1\/3/);
});

test('paused chiede play, non pause', () => {
  const html = playerBarHtml({ status: 'paused', item }, { iconSvg: icon });
  assert.match(html, /data-player-action="play"/);
  assert.doesNotMatch(html, /data-player-action="pause"/);
});

test('loading disabilita il seek e lo dichiara', () => {
  const html = playerBarHtml({ status: 'loading', item }, { iconSvg: icon });
  assert.match(html, /aria-disabled="true"/);
  assert.match(html, /decifro la voce/);
});

test('error, too_large e unsupported offrono il download', () => {
  for (const status of ['error', 'too_large', 'unsupported']) {
    const html = playerBarHtml({ status, item }, { iconSvg: icon });
    assert.match(html, /data-player-action="download"/, `manca download per ${status}`);
  }
  assert.match(playerBarHtml({ status: 'too_large', item }, { iconSvg: icon }), /200 MB/);
});

test('locked dichiara che serve sbloccare il vault', () => {
  const html = playerBarHtml({ status: 'locked' }, { iconSvg: icon });
  assert.match(html, /sblocca il vault/);
});

test('ogni bottone icona ha aria-label e type=button', () => {
  const html = playerBarHtml({ status: 'playing', item }, { iconSvg: icon });
  const buttons = html.match(/<button[^>]*>/g) || [];
  assert.ok(buttons.length >= 5);
  for (const b of buttons) {
    assert.match(b, /type="button"/);
    assert.match(b, /aria-label="[^"]+"/);
  }
});

test('keyToAction: spazio/k toggle, frecce, escape', () => {
  assert.equal(keyToAction(' '), 'toggle');
  assert.equal(keyToAction('k'), 'toggle');
  assert.equal(keyToAction('ArrowRight', { hasNext: true }), 'next');
  assert.equal(keyToAction('ArrowRight', { hasNext: false }), 'seek-forward');
  assert.equal(keyToAction('ArrowLeft', { hasPrev: true }), 'prev');
  assert.equal(keyToAction('ArrowLeft', { hasPrev: false }), 'seek-back');
  assert.equal(keyToAction('Escape'), 'close');
  assert.equal(keyToAction('a'), null);
});

test('keyToAction non scatta dentro un campo di testo', () => {
  assert.equal(keyToAction(' ', { target: { tagName: 'INPUT' } }), null);
  assert.equal(keyToAction(' ', { target: { tagName: 'TEXTAREA' } }), null);
  assert.equal(keyToAction(' ', { target: { isContentEditable: true } }), null);
});

test('playerBarBind senza root non esplode', () => {
  const b = playerBarBind(null, {});
  assert.equal(typeof b.destroy, 'function');
  b.destroy();
});

test('PLAYER_LABELS copre tutti gli stati usati dal rendering', () => {
  for (const k of ['play', 'pause', 'next', 'prev', 'close', 'speed', 'seek', 'loading', 'locked', 'error', 'tooLarge', 'unsupported', 'download']) {
    assert.equal(typeof PLAYER_LABELS[k], 'string', `manca ${k}`);
    assert.ok(PLAYER_LABELS[k].length > 0);
  }
});
