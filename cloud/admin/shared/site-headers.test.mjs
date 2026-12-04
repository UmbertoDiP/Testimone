// Guardia CSP del sito Testimone (2026-12-04): il pannello carica il widget Google (GSI) e il
// suo stylesheet `https://accounts.google.com/gsi/style`. Con `style-src` senza l'host il browser
// blocca il foglio e la console registra un errore: Lighthouse best practices scende a 93.
// Il noindex su `/app/*` e' INTENZIONALE (pannello autenticato): non e' un difetto SEO.
//
// Esecuzione: node --test cloud/admin/shared/site-headers.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const FILE = path.join(HERE, '..', '..', 'site', '_headers');
const SRC = fs.readFileSync(FILE, 'utf8');

function directive(name) {
  const m = SRC.match(/Content-Security-Policy:([^\n]*)/);
  assert.ok(m, 'Content-Security-Policy assente in cloud/site/_headers');
  const d = m[1].split(';').map((s) => s.trim()).find((s) => s.startsWith(name + ' '));
  return d || '';
}

test('style-src consente lo stylesheet GSI (niente errore console sul pannello)', () => {
  const d = directive('style-src');
  assert.ok(d.includes('https://accounts.google.com'), 'style-src deve includere https://accounts.google.com: ' + d);
});

test('script-src consente il client GSI', () => {
  const d = directive('script-src');
  assert.ok(d.includes('https://accounts.google.com/gsi/client'), 'script-src deve includere il client GSI: ' + d);
});

test('connect-src consente API del prodotto e accounts.google.com', () => {
  const d = directive('connect-src');
  assert.ok(d.includes('https://testimone-api.dipuortoumberto.workers.dev'), 'connect-src deve includere l API: ' + d);
  assert.ok(d.includes('https://accounts.google.com'), 'connect-src deve includere accounts.google.com: ' + d);
});

test('/app/* resta noindex intenzionale (pannello autenticato)', () => {
  assert.match(SRC, /\/app\/\*[\s\S]*?X-Robots-Tag:\s*noindex/);
});
