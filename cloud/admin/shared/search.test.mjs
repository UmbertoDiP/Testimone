// T-222 — ricerca locale: normalizzazione, token AND, filtri e intervalli da evidenziare.
// Il caso che conta: "citta" deve trovare "Città", e una query vuota non deve inventare un filtro.

import test from 'node:test';
import assert from 'node:assert/strict';
import {
  normalizeText,
  tokensOf,
  haystackOf,
  matchesText,
  matchesQuery,
  filterByQuery,
  hitRanges,
} from './search.mjs';

test('normalizeText: minuscole, accenti tolti, spazi compattati', () => {
  assert.equal(normalizeText('  Città   di   PIETRO '), 'citta di pietro');
  assert.equal(normalizeText('Perché'), 'perche');
  assert.equal(normalizeText(null), '');
  assert.equal(normalizeText(undefined), '');
  assert.equal(normalizeText('ÀÈÌÒÙ'), 'aeiou');
});

test('tokensOf: query vuota = nessun token (nessun filtro), token in AND', () => {
  assert.deepEqual(tokensOf('   '), []);
  assert.deepEqual(tokensOf(null), []);
  assert.deepEqual(tokensOf('Marco  Rossi'), ['marco', 'rossi']);
  assert.equal(tokensOf('a b c d e f g h i l m').length, 8, 'massimo 8 token');
});

test('haystackOf ignora i campi vuoti e unisce il resto', () => {
  assert.equal(haystackOf('Marco', null, '', 'PTT-1.opus'), 'marco ptt-1.opus');
  assert.equal(haystackOf(), '');
});

test('matchesText: AND sui token, query vuota passa tutto', () => {
  const hay = haystackOf('Marco Rossi', 'audio', 'PTT-20261203.opus');
  assert.equal(matchesText(hay, tokensOf('')), true);
  assert.equal(matchesText(hay, tokensOf('marco')), true);
  assert.equal(matchesText(hay, tokensOf('rossi audio')), true);
  assert.equal(matchesText(hay, tokensOf('marco video')), false);
  assert.equal(matchesText('', tokensOf('marco')), false);
});

test('matchesQuery e filterByQuery su una lista reale di voci', () => {
  const items = [
    { thread: 'Marco Rossi', body: 'ci vediamo alle 8', mediaKind: 'text' },
    { thread: 'Mamma', body: 'cena domenica', mediaKind: 'text' },
    { thread: 'Marco Rossi', body: '', mediaKind: 'audio', mediaName: 'PTT-1.opus' },
  ];
  const pick = (x) => haystackOf(x.thread, x.body, x.mediaName, x.mediaKind);
  assert.equal(filterByQuery(items, '', pick).length, 3, 'query vuota: tutto');
  assert.equal(filterByQuery(items, 'marco', pick).length, 2);
  assert.equal(filterByQuery(items, 'marco audio', pick).length, 1);
  assert.equal(filterByQuery(items, 'cena', pick).length, 1);
  assert.equal(filterByQuery(items, 'inesistente', pick).length, 0);
  assert.equal(matchesQuery('Città di Pietrogrande', 'citta'), true);
});

test('hitRanges: trova gli accenti nel testo originale senza spostare gli indici', () => {
  const text = 'Città di Pietro';
  const ranges = hitRanges(text, 'citta');
  assert.equal(ranges.length, 1);
  assert.equal(text.slice(ranges[0].start, ranges[0].end), 'Città');
  const multi = hitRanges('Marco chiama Marco', 'marco');
  assert.equal(multi.length, 2);
  assert.deepEqual(multi.map((r) => text.slice ? null : null), [null, null]);
  assert.equal(multi[0].start, 0);
  assert.equal(multi[1].start, 13);
});

test('hitRanges: query vuota, testo vuoto e token assenti non producono intervalli', () => {
  assert.deepEqual(hitRanges('qualcosa', ''), []);
  assert.deepEqual(hitRanges('', 'x'), []);
  assert.deepEqual(hitRanges('qualcosa', 'zzz'), []);
  assert.deepEqual(hitRanges(null, 'x'), []);
});

test('hitRanges non sovrappone intervalli quando i token si accavallano', () => {
  const ranges = hitRanges('abab', 'ab ba');
  for (let i = 1; i < ranges.length; i += 1) {
    assert.ok(ranges[i].start >= ranges[i - 1].end, 'intervalli sovrapposti');
  }
});
