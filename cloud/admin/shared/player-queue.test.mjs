import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createQueue, normalizeQueueItem, QUEUE_ERRORS } from './player-queue.mjs';

const items = [
  { id: 'a', title: 'Prima', kind: 'audio', bytes: 10 },
  { id: 'b', title: 'Seconda', kind: 'video', bytes: 20 },
  { id: 'c', title: 'Terza', kind: 'audio', bytes: 30 },
];

test('coda vuota: current null e next/prev senza eccezioni', () => {
  const q = createQueue([]);
  assert.equal(q.size, 0);
  assert.equal(q.current(), null);
  assert.equal(q.next(), null);
  assert.equal(q.prev(), null);
  assert.equal(q.hasNext, false);
  assert.deepEqual(q.ended(), { ok: false, reason: QUEUE_ERRORS.EMPTY });
});

test('normalizeQueueItem scarta cio che non ha id', () => {
  assert.equal(normalizeQueueItem(null), null);
  assert.equal(normalizeQueueItem({ title: 'x' }), null);
  assert.equal(normalizeQueueItem({ id: '  ' }), null);
  const ok = normalizeQueueItem({ id: 'a', bytes: '12' });
  assert.equal(ok.id, 'a');
  assert.equal(ok.bytes, 12);
});

test('startIndex fuori range viene limitato', () => {
  assert.equal(createQueue(items, -5).index, 0);
  assert.equal(createQueue(items, 99).index, 2);
  assert.equal(createQueue(items, 'x').index, 0);
});

test('next e prev attraversano la coda senza avvolgere', () => {
  const q = createQueue(items, 0);
  assert.equal(q.next().id, 'b');
  assert.equal(q.next().id, 'c');
  assert.equal(q.next(), null);
  assert.equal(q.index, 2);
  assert.equal(q.hasPrev, true);
  assert.equal(q.prev().id, 'b');
});

test('select con id sconosciuto non muove la posizione', () => {
  const q = createQueue(items, 1);
  assert.equal(q.select('zzz'), null);
  assert.equal(q.index, 1);
  assert.equal(q.select('c').id, 'c');
  assert.equal(q.index, 2);
});

test('selectAt rifiuta indici non validi', () => {
  const q = createQueue(items, 0);
  assert.equal(q.selectAt(-1), null);
  assert.equal(q.selectAt(3), null);
  assert.equal(q.selectAt(1).id, 'b');
});

test('ended resta sull ultima e dichiara la fine', () => {
  const q = createQueue(items, 2);
  const r = q.ended();
  assert.equal(r.ok, true);
  assert.equal(r.atEnd, true);
  assert.equal(r.item.id, 'c');
  assert.equal(q.current().id, 'c');
});

test('clear svuota e azzera', () => {
  const q = createQueue(items, 1);
  q.clear();
  assert.equal(q.size, 0);
  assert.equal(q.index, 0);
  assert.equal(q.current(), null);
});

test('toJSON descrive lo stato per il rendering', () => {
  const q = createQueue(items, 1);
  assert.deepEqual(q.toJSON(), { size: 3, index: 1, item: q.at(1) });
});

test('idempotenza: due select sullo stesso id non duplicano', () => {
  const q = createQueue(items, 0);
  q.select('b');
  q.select('b');
  assert.equal(q.size, 3);
  assert.equal(q.index, 1);
});
