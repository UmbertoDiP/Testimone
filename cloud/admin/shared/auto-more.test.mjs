import test from 'node:test';
import assert from 'node:assert/strict';
import { nextTimelineLimit, attachAutoMore, TIMELINE_STEP, TIMELINE_MAX } from './auto-more.mjs';

test('tetto iniziale: si parte dal blocco, non da tutto', () => {
  assert.equal(nextTimelineLimit(200, 5000), 400);
});

test('tetto non supera il totale', () => {
  assert.equal(nextTimelineLimit(200, 250), 250);
  assert.equal(nextTimelineLimit(200, 200), 200);
});

test('tetto non supera il massimo dichiarato', () => {
  assert.equal(nextTimelineLimit(TIMELINE_MAX - 50, 90000), TIMELINE_MAX);
});

test('valori storti dal DOM non fanno un tetto negativo', () => {
  assert.equal(nextTimelineLimit(0, 10), TIMELINE_STEP);
  assert.equal(nextTimelineLimit('boh', 0), TIMELINE_STEP);
});

class FakeIO {
  constructor(cb, opts) { this.cb = cb; this.opts = opts; this.observed = []; this.disconnected = false; }
  observe(el) { this.observed.push(el); }
  disconnect() { this.disconnected = true; }
  trigger(entries) { this.cb(entries); }
}

test('sentitella in vista: carica il blocco successivo UNA volta', () => {
  const el = { tag: 'more' };
  const root = { querySelector: (sel) => (sel === '[data-calt-more]' ? el : null) };
  let calls = 0;
  let io = null;
  const Impl = function (cb, opts) {
    io = new FakeIO(cb, opts);
    return io;
  };
  attachAutoMore({ root, onMore: () => { calls += 1; }, IntersectionObserverImpl: Impl });
  assert.deepEqual(io.observed, [el]);
  io.trigger([{ isIntersecting: true }]);
  io.trigger([{ isIntersecting: true }]);
  assert.equal(calls, 1, 'un blocco per volta, mai due render in fila');
  assert.equal(io.disconnected, true);
});

test('sentitella fuori vista: nessun caricamento', () => {
  const root = { querySelector: () => ({}) };
  let calls = 0;
  let io = null;
  const Impl = function (cb, opts) { io = new FakeIO(cb, opts); return io; };
  attachAutoMore({ root, onMore: () => { calls += 1; }, IntersectionObserverImpl: Impl });
  io.trigger([{ isIntersecting: false }]);
  assert.equal(calls, 0);
});

test('senza IntersectionObserver il pulsante resta la via', () => {
  const root = { querySelector: () => ({}) };
  const io = attachAutoMore({ root, onMore: () => {}, IntersectionObserverImpl: null });
  assert.equal(io, null);
});

test('senza sentinella (timeline corta) non si osserva nulla', () => {
  const root = { querySelector: () => null };
  const io = attachAutoMore({ root, onMore: () => {}, IntersectionObserverImpl: FakeIO });
  assert.equal(io, null);
});
