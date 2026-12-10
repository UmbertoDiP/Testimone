import test from 'node:test';
import assert from 'node:assert/strict';
import { mediaQualityOf, QUALITY_VERDICTS } from './media-quality.mjs';

test('audio con segnale: verdetto OK, nessun allarme', () => {
  const q = mediaQualityOf({ quality: 'OK', qualityBytesPerSecond: 4200 });
  assert.equal(q.key, QUALITY_VERDICTS.OK);
  assert.equal(q.tone, 'ok');
  assert.equal(q.needsAttention, false);
  assert.match(q.label, /verificato/);
});

test('silenzio digitale: LOW_SIGNAL e allarme, con i byte/secondo nel dettaglio', () => {
  const q = mediaQualityOf({ quality: 'LOW_SIGNAL', qualityBytesPerSecond: 120 });
  assert.equal(q.key, QUALITY_VERDICTS.LOW_SIGNAL);
  assert.equal(q.needsAttention, true);
  assert.equal(q.tone, 'warn');
  assert.match(q.detail, /120 B\/s/);
});

test('file troncato: TOO_SMALL e allarme', () => {
  const q = mediaQualityOf({ quality: 'TOO_SMALL', qualityBytesPerSecond: 0 });
  assert.equal(q.tone, 'bad');
  assert.equal(q.needsAttention, true);
});

test('registrazione mai misurata: si dichiara non misurata, mai verde', () => {
  const q = mediaQualityOf({});
  assert.equal(q.key, 'UNMEASURED');
  assert.equal(q.tone, 'muted');
  assert.equal(q.needsAttention, false);
  assert.doesNotMatch(q.label, /verificato/);
});

test('valore sconosciuto dal manifest: non si inventa un verdetto', () => {
  const q = mediaQualityOf({ quality: 'BOH', qualityBytesPerSecond: 99 });
  assert.equal(q.key, 'UNMEASURED');
  assert.equal(q.tone, 'muted');
});

test('minuscole e spazi non cambiano il verdetto', () => {
  assert.equal(mediaQualityOf({ quality: ' low_signal ' }).key, QUALITY_VERDICTS.LOW_SIGNAL);
});

// La regola vale solo se arriva a schermo: si rende la scheda Chiamate vera.
import { SECTIONS_MAP } from './sections.mjs';
import { messagesDynamicHtml } from './render.mjs';

const call = (id, extra) => ({
  id,
  channel: 'calls',
  thread: 'Luca Bianchi',
  sender: '',
  at: '2026-12-03T09:00:00Z',
  mediaKind: 'audio',
  mediaMime: 'audio/opus',
  mediaName: 'audio/' + id + '.opus',
  hasBlob: true,
  sizeBytes: 10_080,
  durationMs: 42_000,
  ...extra,
});

test('scheda Chiamate: il verdetto compare accanto alla riga', () => {
  const html = messagesDynamicHtml(
    { calls: [call('a-1', { quality: 'LOW_SIGNAL', qualityBytesPerSecond: 120 })], whatsapp: [], contacts: [], groups: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'calls', filters: { calls: 'all' }, activePlayer: null },
  );
  assert.match(html, /data-quality="LOW_SIGNAL"/);
  assert.match(html, /segnale assente o troppo basso/);
  assert.match(html, /120 B\/s/);
});

test('scheda Chiamate: senza misura la riga dichiara "non misurato"', () => {
  const html = messagesDynamicHtml(
    { calls: [call('a-2')], whatsapp: [], contacts: [], groups: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'calls', filters: { calls: 'all' }, activePlayer: null },
  );
  assert.match(html, /data-quality="UNMEASURED"/);
  assert.doesNotMatch(html, /audio verificato/);
});
