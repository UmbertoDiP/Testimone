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

// Un giro di ripetizione si vede cosi': la stessa sequenza di sei parole torna almeno due volte.
function loopRatio(text) {
  const words = String(text || '').toLowerCase().split(/\s+/).filter(Boolean);
  if (words.length < 12) return 0;
  let repeated = 0;
  for (let size = 12; size >= 6; size--) {
    const seen = new Map();
    for (let i = 0; i + size <= words.length; i++) {
      const key = words.slice(i, i + size).join(' ');
      seen.set(key, (seen.get(key) || 0) + 1);
    }
    for (const count of seen.values()) if (count > 1) repeated = Math.max(repeated, count);
    if (repeated > 1) break;
  }
  return repeated;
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
    const ratio = loopRatio(row.text);
    if (ratio > 1) loops.push({ id: row.recordingId, ratio });
    console.log(
      [
        String(row.recordingId).padStart(4),
        `${Math.round((row.durationMs || 0) / 1000)}s`.padStart(6),
        String(row.engine || '-').padEnd(8),
        String(row.status || '-').padEnd(7),
        `parole ${String(row.words || 0).padStart(4)}`,
        `conf ${row.meanConfidence >= 0 ? row.meanConfidence.toFixed(2) : '-'}`,
        ratio > 1 ? `LOOP x${ratio}` : '       ',
        oneLine(row.text, 90),
      ].join(' '),
    );
  }
  console.log(`\npossibili loop: ${loops.length}${loops.length ? ' -> ' + loops.map((l) => l.id + ' x' + l.ratio).join(', ') : ''}`);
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
