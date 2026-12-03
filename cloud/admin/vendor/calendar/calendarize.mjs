// calendarize — https://github.com/lukeed/calendarize — MIT (c) Luke Edwards <luke.edwards05@gmail.com>
// Vendored 2026-12-03 da `src/index.js` (v1.1.1, 202 B). Adattamento: `export default` + commenti,
// algoritmo INVARIATO. `offset` = 1 -> settimana lun-dom (0 -> domenica-first): il pannello Testimone
// usa offset 1 per la griglia lun-dom italiana. Nessuna dipendenza, nessun DOM.
//
// Perche' esiste: la griglia mese deve essere calcolata allo stesso modo in Node (test) e nel browser
// (navigazione). Una sola implementazione battle-tested invece di una riscritta a mano.

export default function calendarize(target, offset) {
  var i = 0, j = 0, week, out = [], date = new Date(target || new Date());
  var year = date.getFullYear(), month = date.getMonth();

  // day index (of week) for 1st of month
  var first = new Date(year, month, 1 - (offset | 0)).getDay();

  // how many days there are in this month
  var days = new Date(year, month + 1, 0).getDate();

  while (i < days) {
    for (j = 0, week = Array(7); j < 7;) {
      while (j < first) week[j++] = 0;
      week[j++] = ++i > days ? 0 : i;
      first = 0;
    }
    out.push(week);
  }

  return out;
}
