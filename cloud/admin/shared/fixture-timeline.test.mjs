import test from 'node:test';
import assert from 'node:assert/strict';
import { fixtureTimeline } from './fixture.mjs';

const NOW = Date.parse('2026-12-10T12:00:00Z');

test('la vetrina demo ha righe vere, non zeri', () => {
  const items = fixtureTimeline(NOW);
  assert.ok(items.length >= 5, 'almeno 5 righe di esempio');
  assert.ok(items.some((i) => i.kind === 'calls'));
  assert.ok(items.some((i) => i.kind === 'whatsapp'));
  assert.ok(items.every((i) => typeof i.at === 'string' && i.at.length > 10));
});

test('nessuna etichetta generica nelle righe di esempio', () => {
  for (const item of fixtureTimeline(NOW)) {
    assert.notEqual(String(item.thread).trim().toLowerCase(), 'whatsapp');
    assert.notEqual(String(item.thread).trim().toLowerCase(), 'sconosciuto');
    assert.ok(String(item.thread).trim().length > 0);
  }
});

test('la vetrina mostra anche un verdetto di qualita', () => {
  const items = fixtureTimeline(NOW);
  assert.ok(items.some((i) => i.quality === 'OK'));
  assert.ok(items.some((i) => i.quality === 'LOW_SIGNAL' && i.qualityBytesPerSecond > 0));
});

test('date coerenti: tutte nel passato rispetto a now', () => {
  for (const item of fixtureTimeline(NOW)) {
    assert.ok(Date.parse(item.at) <= NOW, item.id);
  }
});
