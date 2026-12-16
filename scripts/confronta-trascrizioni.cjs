// Report delle trascrizioni esportate dal telefono (`--ez dump`), con confronto prima/dopo.
//
// Uso:
//   node scripts/confronta-trascrizioni.cjs dopo.json
//   node scripts/confronta-trascrizioni.cjs dopo.json prima.json
//
// Il solo file "dopo" stampa la qualita' per riga e segnala i giri di ripetizione; con due
// file mostra la tabella registrazione per registrazione (motore, parole, confidenza).
const fs = require('node:fs');

const [, , afterPath, beforePath] = process.argv;
if (!afterPath) {
  console.error('uso: node scripts/confronta-trascrizioni.cjs <dopo.json> [prima.json]');
  process.exit(1);
}

const read = (path) => {
  const parsed = JSON.parse(fs.readFileSync(path, 'utf8'));
  return Array.isArray(parsed) ? parsed : parsed.recordings || parsed.items || [];
};
const after = read(afterPath);
const before = beforePath ? read(beforePath) : null;

// Un loop vero e' lo stesso frammento ripetuto DI FILA (stessa regola del guardiano on-device).
// Una frase che torna piu' tardi nel discorso e' lingua normale: prima veniva segnalata e il
// report diceva 14 loop quando i loop veri erano 4.
function loopRuns(text) {
  const words = String(text || '').split(/\s+/).filter(Boolean);
  const MIN_REPEATS = 3;
  const SINGLE_REPEATS = 6;
  const MAX_WORDS = 12;
  const repeats = (start, size) => {
    let n = 1;
    let cursor = start + size;
    while (cursor + size <= words.length) {
      let same = true;
      for (let offset = 0; offset < size; offset++) {
        if (words[cursor + offset] !== words[start + offset]) {
          same = false;
          break;
        }
      }
      if (!same) break;
      n++;
      cursor += size;
    }
    return n;
  };
  let runs = 0;
  let removed = 0;
  let index = 0;
  while (index < words.length) {
    const available = words.length - index;
    const maxSize = Math.min(MAX_WORDS, Math.floor(available / MIN_REPEATS));
    let best = null;
    let bestRemoved = 0;
    for (let size = maxSize; size >= 1; size--) {
      const required = size === 1 ? SINGLE_REPEATS : MIN_REPEATS;
      const n = repeats(index, size);
      if (n < required) continue;
      const took = size * (n - 1);
      if (took > bestRemoved || (took === bestRemoved && best && size < best.size)) {
        best = { size, n };
        bestRemoved = took;
      }
    }
    if (!best) {
      index++;
      continue;
    }
    runs++;
    removed += best.size * (best.n - 1);
    index += best.size * best.n;
  }
  return { runs, removed };
}

const oneLine = (text, max = 120) => String(text || '').replace(/\s+/g, ' ').trim().slice(0, max) || '(vuoto)';
const engines = (list) => {
  const map = new Map();
  for (const row of list) map.set(row.engine || '(nessuno)', (map.get(row.engine || '(nessuno)') || 0) + 1);
  return [...map].map(([name, count]) => `${name}=${count}`).join(', ');
};

if (!before) {
  console.log(`righe: ${after.length} · motori: ${engines(after)}\n`);
  const loops = [];
  for (const row of after) {
    const { runs, removed } = loopRuns(row.text);
    if (runs > 0) loops.push({ id: row.recordingId, runs, removed });
    console.log(
      [
        String(row.recordingId).padStart(4),
        `${Math.round((row.durationMs || 0) / 1000)}s`.padStart(6),
        String(row.engine || '-').padEnd(8),
        String(row.status || '-').padEnd(7),
        `parole ${String(row.words || 0).padStart(4)}`,
        `conf ${row.meanConfidence >= 0 ? row.meanConfidence.toFixed(2) : '-'}`,
        runs > 0 ? `LOOP x${runs}` : '       ',
        oneLine(row.text, 90),
      ].join(' '),
    );
  }
  console.log(`\nloop consecutivi: ${loops.length}${loops.length ? ' -> ' + loops.map((l) => l.id + ' x' + l.runs + ' (' + l.removed + ' parole)').join(', ') : ''}`);
  process.exit(0);
}

const byId = (list) => new Map(list.map((row) => [String(row.recordingId), row]));
const first = byId(before);
const second = byId(after);
const engineName = (row) => (row ? `${row.engine} ${row.modelVersion || ''}`.trim() : '-');

let changed = 0;
console.log('\nregistrazione      durata  prima                       dopo                        parole        confidenza');
console.log('-'.repeat(120));
const ordered = [...first.values()].sort((a, b) => (a.startedAtEpochMs || 0) - (b.startedAtEpochMs || 0));
for (const b of ordered) {
  const a = second.get(String(b.recordingId));
  if (a && a.text !== b.text) changed++;
  const when = new Date(b.startedAtEpochMs || 0).toISOString().slice(0, 16).replace('T', ' ');
  console.log(
    [
      when.padEnd(17),
      `${Math.round((b.durationMs || 0) / 60000)}min`.padStart(7),
      `${engineName(b)} ${b.status || '-'}`.padEnd(27),
      `${engineName(a)} ${a ? a.status : '-'}`.padEnd(27),
      `${b.words || 0} -> ${a ? a.words || 0 : 0}`.padStart(14),
      `${b.meanConfidence >= 0 ? b.meanConfidence.toFixed(3) : '-'} -> ${a && a.meanConfidence >= 0 ? a.meanConfidence.toFixed(3) : '-'}`.padStart(19),
    ].join(' '),
  );
}
console.log(`\nrighe confrontate: ${ordered.length}, testi cambiati: ${changed}`);
console.log('motori dopo:', engines(after));
