import test from 'node:test';
import assert from 'node:assert/strict';
import { SECTIONS_MAP } from './sections.mjs';
import { messagesDynamicHtml } from './render.mjs';

const groups = [
  { id: 'g1', name: 'Cantiere', kind: 'work' },
  { id: 'g2', name: 'Casa', kind: 'family' },
];
const items = [
  { id: 'w1', channel: 'whatsapp', thread: 'Capo', sender: '', body: 'turno', mediaKind: 'text', at: '2026-12-03T09:00:00Z', group: { id: 'g1', kind: 'work' } },
  { id: 'w2', channel: 'whatsapp', thread: 'Mamma', sender: '', body: 'cena', mediaKind: 'text', at: '2026-12-03T10:00:00Z', group: { id: 'g2', kind: 'family' } },
];

test('filtro gruppo: chip presenti e filtro applicato (work)', () => {
  const html = messagesDynamicHtml(
    { calls: [], whatsapp: items, contacts: [], groups },
    SECTIONS_MAP,
    { unlocked: true, channel: 'whatsapp', group: 'work', filters: { whatsapp: 'all' }, activePlayer: null },
  );
  assert.match(html, /data-msg-group="work"/);
  assert.match(html, /data-msg-group="family"/);
  assert.match(html, /Capo/);
  assert.doesNotMatch(html, /Mamma/);
});

test('filtro gruppo "tutti": entrambe le chat', () => {
  const html = messagesDynamicHtml(
    { calls: [], whatsapp: items, contacts: [], groups },
    SECTIONS_MAP,
    { unlocked: true, channel: 'whatsapp', group: 'all', filters: { whatsapp: 'all' }, activePlayer: null },
  );
  assert.match(html, /Capo/);
  assert.match(html, /Mamma/);
});

test('senza gruppi nel backup: nessun chip inventato', () => {
  const html = messagesDynamicHtml(
    { calls: [], whatsapp: items, contacts: [], groups: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'whatsapp', group: 'all', filters: { whatsapp: 'all' }, activePlayer: null },
  );
  assert.doesNotMatch(html, /data-msg-group=/);
});

test('filtro gruppo sulle chiamate: solo quelle del gruppo attivo', () => {
  const calls = [
    { id: 'c1', channel: 'calls', thread: 'Capo', sender: 'Capo', mediaKind: 'audio', at: '2026-12-03T09:00:00Z', group: { id: 'g1', kind: 'work' } },
    { id: 'c2', channel: 'calls', thread: 'Mamma', sender: 'Mamma', mediaKind: 'audio', at: '2026-12-03T11:00:00Z', group: { id: 'g2', kind: 'family' } },
  ];
  const work = messagesDynamicHtml(
    { calls, whatsapp: [], contacts: [], groups },
    SECTIONS_MAP,
    { unlocked: true, channel: 'calls', group: 'work', filters: { calls: 'all' }, activePlayer: null },
  );
  assert.match(work, /Capo/);
  assert.doesNotMatch(work, /Mamma/);

  const all = messagesDynamicHtml(
    { calls, whatsapp: [], contacts: [], groups },
    SECTIONS_MAP,
    { unlocked: true, channel: 'calls', group: 'all', filters: { calls: 'all' }, activePlayer: null },
  );
  assert.match(all, /Capo/);
  assert.match(all, /Mamma/);
});
