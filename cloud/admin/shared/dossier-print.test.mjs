import test from 'node:test';
import assert from 'node:assert/strict';
import { buildDossierPrintHtml, shortHash } from './dossier-print.mjs';

test('shortHash tronca a 12 caratteri e gestisce valori assenti', () => {
  assert.equal(shortHash('abcdef1234567890fedcba9876543210'), 'abcdef123456');
  assert.equal(shortHash(''), 'n/d');
  assert.equal(shortHash(null), 'n/d');
});

test('buildDossierPrintHtml genera copertina, indice numerato, timeline e hash abbreviati', () => {
  const fullHash1 = '1111222233334444555566667777888899990000aaaabbbbccccddddeeeeffff';
  const fullHash2 = 'fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210';
  const rootHash = '9999888877776666555544443333222211110000ffffffeeeeddddccccbbbbaaaa';

  const html = buildDossierPrintHtml({
    subject: 'Contestazione turni Marzo 2026',
    counterparty: 'Azienda Rossi S.r.l.',
    range: { from: '2026-03-01', to: '2026-03-31' },
    generatedAt: '2026-04-01T10:00:00.000Z',
    manifest: { schema: 'testimone.export.v1', chainRoot: rootHash },
    items: [
      {
        id: 'msg-2',
        day: '2026-03-15',
        at: '2026-03-15T14:30:00.000Z',
        channel: 'whatsapp',
        thread: 'Responsabile Turni',
        mediaKind: 'image',
        mediaName: 'foto-orario.jpg',
        sizeBytes: 204800,
        sha256: fullHash2,
      },
      {
        id: 'call-1',
        day: '2026-03-10',
        at: '2026-03-10T09:15:00.000Z',
        channel: 'calls',
        thread: 'Ufficio Personale',
        mediaKind: 'audio',
        mediaName: 'chiamata-01.m4a',
        sizeBytes: 1048576,
        sha256: fullHash1,
      },
    ],
  });

  const flat = html.replace(/\s+/g, ' ');
  assert.match(html, /@page\s*\{\s*size:\s*A4;\s*margin:\s*14mm;\s*\}/);
  assert.match(html, /Contestazione turni Marzo 2026/);
  assert.match(html, /Azienda Rossi S\.r\.l\./);
  assert.match(html, /2026-03-01 -&gt; 2026-03-31/);
  assert.match(flat, /<th>Totale elementi<\/th><td>2<\/td>/);

  // Verifica indice numerato (ordinato cronologicamente: call-1 prima di msg-2)
  const indexMatch = html.match(/<table class="dossier-table" data-dossier-index>[\s\S]*?<\/table>/);
  assert.ok(indexMatch, 'tabella indice presente');
  const indexRows = indexMatch[0].match(/<tr>[\s\S]*?<\/tr>/g) || [];
  assert.equal(indexRows.length, 3); // 1 header + 2 righe
  assert.match(indexRows[1].replace(/\s+/g, ' '), /<td class="num">1<\/td> <td>chiamata-01\.m4a<\/td>/);
  assert.match(indexRows[2].replace(/\s+/g, ' '), /<td class="num">2<\/td> <td>foto-orario\.jpg<\/td>/);

  // Verifica hash abbreviati a 12 caratteri e assenza dell'hash completo nelle righe
  assert.ok(html.includes('111122223333'));
  assert.ok(html.includes('fedcba987654'));
  assert.ok(!html.includes(fullHash1));
  assert.ok(!html.includes(fullHash2));

  // Verifica chainRoot nel pie' di pagina
  assert.ok(html.includes(rootHash));
});

test('buildDossierPrintHtml gestisce lo stato vuoto esplicito senza dati', () => {
  const html = buildDossierPrintHtml({
    subject: 'Fascicolo vuoto',
    range: { from: '2026-05-01', to: '2026-05-31' },
    items: [],
  });

  assert.match(html, /nessun elemento nel periodo/);
  assert.match(html.replace(/\s+/g, ' '), /<th>Totale elementi<\/th><td>0<\/td>/);
  assert.equal(html.includes('data-dossier-index'), false);
});
