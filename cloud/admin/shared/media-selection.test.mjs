import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createSelection, SELECTION_ERRORS } from './media-selection.mjs';

const items = [
  { id: 'a', kind: 'audio', bytes: 100 },
  { id: 'b', kind: 'video', bytes: 200 },
  { id: 'c', kind: 'image', bytes: 300 },
];

test('selezione vuota: nessun download, nessuna riproduzione', () => {
  const s = createSelection({ items });
  assert.equal(s.count(), 0);
  assert.equal(s.canDownload(), false);
  assert.equal(s.canPlay(), false);
  assert.deepEqual(s.summary(), { count: 0, bytes: 0, label: '' });
});

test('toggle aggiunge e rimuove', () => {
  const s = createSelection({ items });
  assert.equal(s.toggle('a').ok, true);
  assert.equal(s.has('a'), true);
  assert.equal(s.toggle('a').ok, true);
  assert.equal(s.has('a'), false);
});

test('id sconosciuto non entra nella selezione', () => {
  const s = createSelection({ items });
  const r = s.add('zzz');
  assert.equal(r.ok, false);
  assert.equal(s.count(), 0);
});

test('il tetto di byte rifiuta e lascia la selezione invariata', () => {
  const s = createSelection({ items, maxBytes: 250 });
  assert.equal(s.add('a').ok, true);
  const r = s.add('b');
  assert.equal(r.ok, false);
  assert.equal(r.reason, SELECTION_ERRORS.OVER_LIMIT);
  assert.equal(s.count(), 1);
  assert.equal(s.bytes(), 100);
});

test('il tetto di voci rifiuta', () => {
  const s = createSelection({ items, maxItems: 2 });
  s.add('a');
  s.add('b');
  const r = s.add('c');
  assert.equal(r.ok, false);
  assert.equal(r.reason, SELECTION_ERRORS.OVER_ITEMS);
  assert.equal(s.count(), 2);
});

test('summary dichiara 1, N e "Tutti i N"', () => {
  const s = createSelection({ items });
  s.add('a');
  assert.equal(s.summary().label, '1 selezionato');
  s.add('b');
  assert.equal(s.summary().label, '2 selezionati');
  s.add('c');
  assert.equal(s.summary().label, 'Tutti i 3 selezionati');
});

test('canPlay vero solo con audio o video', () => {
  const s = createSelection({ items });
  s.add('c');
  assert.equal(s.canPlay(), false);
  s.add('b');
  assert.equal(s.canPlay(), true);
});

test('setAll(true) si ferma ai tetti e dichiara quanti restano fuori', () => {
  const s = createSelection({ items, maxItems: 2 });
  const r = s.setAll(true);
  assert.equal(r.count, 2);
  assert.equal(r.skipped, 1);
  assert.equal(r.ok, false);
});

test('setAll(false) e clear svuotano', () => {
  const s = createSelection({ items });
  s.setAll(true);
  assert.equal(s.count(), 3);
  s.setAll(false);
  assert.equal(s.count(), 0);
  s.setAll(true);
  s.clear();
  assert.equal(s.count(), 0);
});

test('items restituisce gli oggetti selezionati, non gli id', () => {
  const s = createSelection({ items });
  s.add('b');
  assert.deepEqual(s.items().map((x) => x.id), ['b']);
});

test('byte mancanti contano zero, mai NaN', () => {
  const s = createSelection({ items: [{ id: 'x' }, { id: 'y', bytes: 'n/d' }] });
  s.setAll(true);
  assert.equal(s.bytes(), 0);
  assert.equal(Number.isNaN(s.bytes()), false);
});
