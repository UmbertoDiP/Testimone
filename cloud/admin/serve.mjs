// Server statico minimo per guardare il pannello in locale. Zero dipendenze.
//
// Perche' esiste: i moduli sono `.mjs` e il server di Python li serve come `text/plain`, quindi il
// browser rifiuta il modulo ("strict MIME type checking"). Qui i tipi sono dichiarati.
// Non e' un backend: `/api/state` non esiste, quindi il pannello mostra la FIXTURE dichiarata (con il
// banner "DATI DI ESEMPIO"). Per i dati veri serve il Worker (`cloud/worker`).
//
// Uso:  node cloud/admin/serve.mjs [porta]     (default 8814)
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { extname, join, normalize, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = fileURLToPath(new URL('.', import.meta.url));
const PORT = Number(process.argv[2]) || 8814;

const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
};

const server = createServer(async (req, res) => {
  const url = new URL(req.url || '/', 'http://127.0.0.1');
  const rel = url.pathname === '/' ? 'index.html' : decodeURIComponent(url.pathname).replace(/^\/+/, '');
  // Nessun path traversal: il file risolto deve restare dentro la cartella del pannello.
  const full = normalize(join(ROOT, rel));
  if (!full.startsWith(normalize(ROOT + (ROOT.endsWith(sep) ? '' : sep)))) {
    res.writeHead(403).end('forbidden');
    return;
  }
  try {
    const buf = await readFile(full);
    res.writeHead(200, {
      'content-type': TYPES[extname(full).toLowerCase()] || 'application/octet-stream',
      'cache-control': 'no-store',
    });
    res.end(buf);
  } catch {
    // Qualsiasi /api/* qui non esiste: 404 esplicito, il client passa alla fixture dichiarata.
    res.writeHead(404, { 'content-type': 'application/json; charset=utf-8' })
      .end(JSON.stringify({ ok: false, code: 'not_found', reason: 'server statico: nessuna API' }));
  }
});

server.listen(PORT, '127.0.0.1', () => {
  console.log('pannello Testimone: http://127.0.0.1:' + PORT + '/');
  console.log('dati: FIXTURE dichiarata (il Worker non e in ascolto qui)');
});
