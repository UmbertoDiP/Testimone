import test from 'node:test';
import assert from 'node:assert/strict';
import { SECTIONS_MAP } from './sections.mjs';
import { messagesDynamicHtml } from './render.mjs';

test('riga senza thread: "Numero sconosciuto", mai "Sconosciuto" o "Chiamata"', () => {
  const data = {
    calls: [{ id: 'a-1', channel: 'calls', thread: '', sender: '', mediaKind: 'audio', at: null, durationMs: 1000, sizeBytes: 10, hasBlob: true }],
    whatsapp: [],
  };
  const html = messagesDynamicHtml(data, SECTIONS_MAP, {
    unlocked: true,
    channel: 'calls',
    filters: { calls: 'all' },
    activePlayer: null,
  });
  assert.match(html, /Numero sconosciuto/);
  assert.doesNotMatch(html, />Sconosciuto</);
  assert.doesNotMatch(html, />Chiamata</);
});

test('riga con numero: il numero resta visibile, nessun ripiego generico', () => {
  const data = {
    calls: [{ id: 'a-2', channel: 'calls', thread: '+39 333 123 4567', sender: '', mediaKind: 'audio', at: null, durationMs: 1000, sizeBytes: 10, hasBlob: true }],
    whatsapp: [],
  };
  const html = messagesDynamicHtml(data, SECTIONS_MAP, {
    unlocked: true,
    channel: 'calls',
    filters: { calls: 'all' },
    activePlayer: null,
  });
  assert.match(html, /\+39 333 123 4567/);
  assert.doesNotMatch(html, />Sconosciuto</);
});
