// Test del MOTORE del calendario (puro: nessun DOM, nessuna rete). node --test.
// Verifica i requisiti della direttiva 2026-12-03: griglia lun-dom, mese in italiano, giorni a 0
// esclusi dai badge, totali del mese corretti, `day` dell'API coerente col fuso locale (nessuno
// slittamento), intervalli di export.
//
// Esecuzione:  node --test cloud/admin/shared/calendar.test.mjs

import test from 'node:test';
import assert from 'node:assert/strict';
import {
  MONTHS_IT, WEEKDAYS_IT, pad2, toDayKey, nowDayKey, monthKeyOf, parseMonthKey, shiftMonth,
  monthLabel, weeksOf, buildMonth, dayBadges, dayDetail, weekRange, monthRange, yearRange,
  rangeFor, isValidDayKey, fmtDuration, daySummary, rovingTabIndex, moveFocus,
} from './calendar.mjs';

const NOW = Date.parse('2026-12-03T10:30:00');
const TYPES = [
  { id: 'calls', key: 'calls', label: 'Voce' },
  { id: 'messages', key: 'messages', label: 'WhatsApp' },
  { id: 'media', key: 'media', label: 'Media' },
  { id: 'minutes', key: 'minutes', label: 'Minuti' },
];
const ROWS = [
  { day: '2026-12-03', calls: 1, minutes: 1, messages: 4, media: 1, lastEvent: '2026-12-03 16:33' },
  { day: '2026-12-05', calls: 0, minutes: 0, messages: 0, media: 0 },
  { day: '2026-11-30', calls: 7, minutes: 9, messages: 2, media: 0 },
];

test('mese: etichette italiane e ordine lun-dom', () => {
  assert.equal(MONTHS_IT.length, 12);
  assert.deepEqual(WEEKDAYS_IT, ['Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab', 'Dom']);
  assert.equal(monthLabel('2026-12', MONTHS_IT), 'Dicembre 2026');
  assert.equal(monthLabel('2026-01', MONTHS_IT), 'Gennaio 2026');
});

test('griglia: settimana lun-dom (1 dic 2026 cade di martedi, 0 = cella vuota)', () => {
  const weeks = weeksOf(2026, 11);
  assert.ok(weeks.length >= 5);
  for (const w of weeks) assert.equal(w.length, 7);
  // Dicembre 2026 inizia di martedi: lunedi vuoto, 1 al martedi (indice 1).
  assert.deepEqual(weeks[0].slice(0, 3), [0, 1, 2]);
  // L'ultima settimana del mese ha 31 al giovedi (indice 3) e poi vuoti.
  const last = weeks[weeks.length - 1];
  assert.ok(last.includes(31));
  assert.equal(last.filter((n) => n > 0).pop(), 31);
});

test('navigazione mese: shiftMonth attraversa l anno e parseMonthKey valida', () => {
  assert.equal(shiftMonth('2026-01', -1), '2025-12');
  assert.equal(shiftMonth('2026-12', 1), '2027-01');
  assert.deepEqual(parseMonthKey('2026-12'), { year: 2026, monthIndex: 11 });
  assert.equal(parseMonthKey('2026-13'), null);
  assert.equal(parseMonthKey('x'), null);
  assert.equal(monthKeyOf(new Date(2026, 11, 3)), '2026-12');
});

test('buildMonth: celle con i numeri reali del giorno e nessun badge sugli zeri', () => {
  const m = buildMonth(ROWS, '2026-12', { today: '2026-12-03' });
  assert.equal(m.label, 'Dicembre 2026');
  const cells = m.weeks.flat().filter(Boolean);
  const c3 = cells.find((c) => c.key === '2026-12-03');
  assert.ok(c3, 'cella 3 dicembre presente');
  assert.equal(c3.calls, 1);
  assert.equal(c3.messages, 4);
  assert.equal(c3.media, 1);
  assert.equal(c3.minutes, 1);
  assert.equal(c3.today, true);
  // 5 dicembre: presente nello store ma con tutti i contatori a 0 -> nessun badge.
  const c5 = cells.find((c) => c.key === '2026-12-05');
  assert.equal(c5.has, true);
  assert.deepEqual(dayBadges(c5, TYPES), []);
  // Giorno senza riga nella fonte: `has` false (non e' "0 chiamate", e' "non so").
  const c4 = cells.find((c) => c.key === '2026-12-04');
  assert.equal(c4.has, false);
  assert.deepEqual(dayBadges(c4, TYPES), []);
});

test('buildMonth: totali del mese corretti (solo i giorni del mese)', () => {
  const m = buildMonth(ROWS, '2026-12', { today: '2026-12-03' });
  assert.equal(m.totals.calls, 1);
  assert.equal(m.totals.messages, 4);
  assert.equal(m.totals.media, 1);
  assert.equal(m.totals.minutes, 1);
  assert.equal(m.daysWithData, 2); // 3 e 5 dicembre (il 30 novembre e' fuori dal mese)
});

test('fuso: il day dell API resta lo stesso (nessuno slittamento di un giorno)', () => {
  // La chiave `day` e' opaca: 2026-12-03 deve stare nella cella del 3, qualunque sia il fuso.
  const m = buildMonth([{ day: '2026-12-03', calls: 2 }], '2026-12', { today: '2026-12-03' });
  const cell = m.weeks.flat().find((c) => c && c.n === 3);
  assert.equal(cell.key, '2026-12-03');
  // toDayKey e' il giorno LOCALE di un istante (per i backup): andata e ritorno coerente.
  assert.equal(toDayKey(new Date(2026, 11, 3, 23, 59)), '2026-12-03');
  assert.equal(toDayKey(new Date(2026, 0, 1, 0, 0)), '2026-01-01');
  assert.equal(isValidDayKey('2026-12-03'), true);
  assert.equal(isValidDayKey('2026-13-03'), false);
  assert.equal(isValidDayKey('3/12/2026'), false);
});

test('dayDetail: aggregato del giorno + backup del giorno', () => {
  const data = {
    days: ROWS,
    backups: [
      { id: 'b1', day: '2026-12-03', bytes: 1200, stato: 'verificato' },
      { id: 'b2', day: '2026-12-03', bytes: 800, stato: 'da verificare' },
      { id: 'b3', day: '2026-12-04', bytes: 10, stato: 'verificato' },
    ],
  };
  const d = dayDetail(data, '2026-12-03');
  assert.equal(d.agg.calls, 1);
  assert.equal(d.agg.messages, 4);
  assert.deepEqual(d.backups.map((b) => b.id), ['b1', 'b2']);
  const none = dayDetail(data, '2026-12-09');
  assert.equal(none.agg, null);
  assert.deepEqual(none.backups, []);
});

test('intervalli di export: giorno, settimana, mese, anno', () => {
  // 3 dicembre 2026 e' giovedi: settimana lun 30 nov - dom 6 dic.
  assert.deepEqual(weekRange('2026-12-03'), { from: '2026-11-30', to: '2026-12-06' });
  assert.deepEqual(monthRange('2026-12'), { from: '2026-12-01', to: '2026-12-31' });
  assert.deepEqual(yearRange('2026-12'), { from: '2026-01-01', to: '2026-12-31' });
  const ctx = { dayKey: '2026-12-03', monthKey: '2026-12' };
  assert.deepEqual(rangeFor('day', ctx), { from: '2026-12-03', to: '2026-12-03' });
  assert.deepEqual(rangeFor('week', ctx), { from: '2026-11-30', to: '2026-12-06' });
  assert.deepEqual(rangeFor('month', ctx), { from: '2026-12-01', to: '2026-12-31' });
  assert.deepEqual(rangeFor('year', ctx), { from: '2026-01-01', to: '2026-12-31' });
  assert.equal(rangeFor('interval', ctx), null); // intervallo = due date scelte a mano
  // settimana a cavallo d'anno
  assert.deepEqual(weekRange('2026-01-01'), { from: '2025-12-29', to: '2026-01-04' });
});

test('formattazione: durata e riepilogo giorno', () => {
  assert.equal(fmtDuration(40), '0:40'); // 40 min
  assert.equal(fmtDuration(1), '0:01');
  assert.equal(fmtDuration(0), '0:00');
  assert.equal(fmtDuration(75), '1h 15m');
  assert.equal(daySummary({ calls: 1, minutes: 40, messages: 4, media: 1 }), '1 voci | 0:40 | 4 messaggi | 1 media');
  assert.equal(daySummary(null), '');
});

test('pad2 e nowDayKey: formato stabile', () => {
  assert.equal(pad2(3), '03');
  assert.equal(pad2(12), '12');
  assert.equal(nowDayKey(NOW), '2026-12-03');
});

// TASTIERA (direttiva 2026-12-04): roving tabindex e movimento focus PURI.

test('rovingTabIndex: un solo giorno col focus (selezionato, senno oggi, senno il primo)', () => {
  const cells = [
    { key: '2026-12-01', n: 1 },
    { key: '2026-12-03', n: 3, today: true },
    { key: '2026-12-09', n: 9 },
  ];
  const senzaSelezione = rovingTabIndex(cells, null);
  assert.deepEqual(senzaSelezione.map((c) => c.tabindex), [-1, 0, -1]);
  assert.deepEqual(senzaSelezione.map((c) => c.selected), [false, false, false]);
  const conSelezione = rovingTabIndex(cells, '2026-12-09');
  assert.deepEqual(conSelezione.map((c) => c.tabindex), [-1, -1, 0]);
  assert.deepEqual(conSelezione.map((c) => c.selected), [false, false, true]);
  // selezione fuori dal mese mostrato: si ricade su oggi (mai tabindex 0 su nessuno).
  const fuori = rovingTabIndex(cells, '2026-11-30');
  assert.deepEqual(fuori.map((c) => c.tabindex), [-1, 0, -1]);
});

test('moveFocus: frecce giorno/settimana, Home/End settimana, PageUp/PageDown mese', () => {
  const m = { monthKey: '2026-12' };
  // 3 dicembre 2026 = giovedi.
  assert.equal(moveFocus('2026-12-03', 'ArrowLeft', m), '2026-12-02');
  assert.equal(moveFocus('2026-12-03', 'ArrowRight', m), '2026-12-04');
  assert.equal(moveFocus('2026-12-08', 'ArrowUp', m), '2026-12-01');
  assert.equal(moveFocus('2026-12-08', 'ArrowDown', m), '2026-12-15');
  assert.equal(moveFocus('2026-12-03', 'Home', m), '2026-12-01'); // lunedi 30 nov -> clamp al 1
  assert.equal(moveFocus('2026-12-03', 'End', m), '2026-12-06'); // domenica
  assert.equal(moveFocus('2026-12-03', 'PageUp', m), '2026-11-03');
  assert.equal(moveFocus('2026-12-03', 'PageDown', m), '2027-01-03');
  // clamp ai bordi del mese: non si esce dalla griglia mostrata.
  assert.equal(moveFocus('2026-12-01', 'ArrowLeft', m), '2026-12-01');
  assert.equal(moveFocus('2026-12-31', 'ArrowRight', m), '2026-12-31');
  assert.equal(moveFocus('2026-12-31', 'ArrowDown', m), '2026-12-31');
  // PageUp da fine mese: giorno clampato all'ultimo del mese precedente.
  assert.equal(moveFocus('2026-12-31', 'PageUp', m), '2026-11-30');
  // tasto sconosciuto o giorno invalido: nessun movimento inventato.
  assert.equal(moveFocus('2026-12-03', 'Tab', m), '2026-12-03');
  assert.equal(moveFocus('x', 'ArrowLeft', m), 'x');
});
