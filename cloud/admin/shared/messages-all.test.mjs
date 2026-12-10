import test from 'node:test';
import assert from 'node:assert/strict';
import { SECTIONS_MAP } from './sections.mjs';
import { messagesDynamicHtml, calendarDynamicHtml } from './render.mjs';

const wa = [
  { id: 'w1', channel: 'whatsapp', thread: 'Capo', sender: '', body: 'turno', mediaKind: 'text', at: '2026-12-03T09:00:00Z' },
  { id: 'w2', channel: 'whatsapp', thread: 'Capo', sender: '', body: '', mediaKind: 'audio', at: '2026-12-03T10:00:00Z', hasBlob: true },
  { id: 'w3', channel: 'whatsapp', thread: 'Mamma', sender: '', body: 'cena', mediaKind: 'text', at: '2026-12-04T11:00:00Z' },
];
const calls = [
  { id: 'c1', channel: 'calls', thread: 'Capo', mediaKind: 'audio', at: '2026-12-03T08:00:00Z', hasBlob: true },
];

test('canale Conversazioni: aggrega per thread con conteggi e ultimo evento', () => {
  const html = messagesDynamicHtml(
    { calls, whatsapp: wa, contacts: [], groups: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'conversations', filters: { conversations: 'all' } },
  );
  assert.match(html, /data-msg-conv="Capo"/);
  assert.match(html, /data-msg-conv="Mamma"/);
  assert.match(html, /2 messaggi/);
  assert.match(html, /1 media/);
});

test('canale Media: unisce chiamate e WhatsApp, esclude il testo', () => {
  const html = messagesDynamicHtml(
    { calls, whatsapp: wa, contacts: [], groups: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'media', filters: { media: 'all' } },
  );
  assert.match(html, /data-msg-row="w2"/);
  assert.match(html, /data-msg-row="c1"/);
  assert.doesNotMatch(html, /data-msg-row="w1"/);
});

test('apri chat filtra il canale WhatsApp al thread scelto e mostra il ritorno', () => {
  const html = messagesDynamicHtml(
    { calls, whatsapp: wa, contacts: [], groups: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'whatsapp', thread: 'Mamma', filters: { whatsapp: 'all' } },
  );
  assert.match(html, /Solo la conversazione/);
  assert.match(html, /Mamma/);
  assert.doesNotMatch(html, /data-msg-row="w1"/);
});

test('dialog giorno: il toggle Tutto mostra gli elementi di tutti i giorni', () => {
  const data = {
    days: [],
    backups: [],
    items: [
      { id: 'w1', kind: 'whatsapp', channel: 'whatsapp', day: '2026-12-03', at: '2026-12-03T09:00:00Z', thread: 'Capo', mediaKind: 'text' },
      { id: 'w3', kind: 'whatsapp', channel: 'whatsapp', day: '2026-12-04', at: '2026-12-04T11:00:00Z', thread: 'Mamma', mediaKind: 'text' },
    ],
  };
  const day = calendarDynamicHtml(data, SECTIONS_MAP, { month: '2026-12', selected: '2026-12-04', dayScope: 'day' });
  assert.match(day, /data-cal-scope="all"/);
  assert.match(day, /Mamma/);
  assert.doesNotMatch(day, /data-calt-id="w1"/);
  const all = calendarDynamicHtml(data, SECTIONS_MAP, { month: '2026-12', selected: '2026-12-04', dayScope: 'all' });
  assert.match(all, /Tutti gli elementi/);
  assert.match(all, /data-calt-id="w1"/);
  assert.match(all, /data-calt-id="w3"/);
});

test('timeline lunga (T-205): si vedono 200 voci e un pulsante dichiara quante restano', () => {
  const items = Array.from({ length: 250 }, (_, i) => ({
    id: 'x' + i,
    kind: 'whatsapp',
    channel: 'whatsapp',
    day: '2026-12-04',
    at: `2026-12-04T${String(8 + (i % 10)).padStart(2, '0')}:${String(i % 60).padStart(2, '0')}:00Z`,
    thread: 'Capo',
    mediaKind: 'text',
  }));
  const data = { days: [], backups: [], items };
  const first = calendarDynamicHtml(data, SECTIONS_MAP, { month: '2026-12', selected: '2026-12-04', dayScope: 'all' });
  const rows = (first.match(/data-calt-id=/g) || []).length;
  assert.equal(rows, 200, 'la prima pagina mostra 200 righe');
  assert.match(first, /data-calt-more/, 'il resto non sparisce in silenzio: c\'e\' il pulsante');
  assert.match(first, /200 di 250/, 'il conteggio dichiara quante voci sono mostrate');
  assert.doesNotMatch(first, /data-calt-id="x249"/, 'la 250a voce non e\' nella prima pagina');

  const second = calendarDynamicHtml(data, SECTIONS_MAP,
    { month: '2026-12', selected: '2026-12-04', dayScope: 'all', timelineLimit: 400 });
  assert.equal((second.match(/data-calt-id=/g) || []).length, 250, 'alzando il limite si vedono tutte');
  assert.doesNotMatch(second, /data-calt-more/, 'senza voci residue il pulsante sparisce');
});

test('timeline con meno del limite non mostra pulsanti ne\' conteggi inutili', () => {
  const data = {
    days: [], backups: [],
    items: [{ id: 'a1', kind: 'calls', day: '2026-12-04', at: '2026-12-04T09:00:00Z', thread: 'Capo', mediaKind: 'text' }],
  };
  const html = calendarDynamicHtml(data, SECTIONS_MAP, { month: '2026-12', selected: '2026-12-04', dayScope: 'day' });
  assert.match(html, /data-calt-id="a1"/);
  assert.doesNotMatch(html, /data-calt-more/);
});

test('ogni riga filtrabile porta il testo su cui cerca la ricerca locale (T-222)', () => {
  const html = messagesDynamicHtml(
    { calls, whatsapp: wa, contacts: [], groups: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'whatsapp', filters: { whatsapp: 'all' } },
  );
  assert.match(html, /data-msg-search/, 'campo di ricerca presente');
  const rows = [...html.matchAll(/<article class="msg-row"[^>]*data-search-text="([^"]*)"/g)].map((m) => m[1]);
  assert.equal(rows.length, 3, 'una riga per messaggio, tutte cercabili');
  assert.ok(rows.some((t) => t.includes('capo')), 'il contatto finisce nel testo cercabile');
  assert.ok(rows.every((t) => !/riproduci|scarica/i.test(t)), 'le etichette dei pulsanti non inquinano la ricerca');
});

test('il dettaglio giorno porta il campo di ricerca e il testo delle sue righe (T-222)', () => {
  const data = {
    days: [], backups: [],
    items: [{ id: 'w1', kind: 'whatsapp', day: '2026-12-04', at: '2026-12-04T09:00:00Z', thread: 'Mamma', body: 'cena', mediaKind: 'text' }],
  };
  const html = calendarDynamicHtml(data, SECTIONS_MAP, { month: '2026-12', selected: '2026-12-04', dayScope: 'day' });
  assert.match(html, /data-cal-search/);
  const row = html.match(/<li class="caltrow"[^>]*data-calt-id="w1"[^>]*>/);
  assert.ok(row, 'riga della timeline presente');
  assert.match(row[0], /data-search-text="[^"]*mamma[^"]*cena/, 'contatto e testo finiscono nel cercabile');
});
