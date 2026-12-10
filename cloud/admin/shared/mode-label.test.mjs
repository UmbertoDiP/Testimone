// La modalita' del telefono nel pannello: "a turno" oppure "sempre attivo".
// Perche' esiste: il pannello deve mostrare la scelta dell'utente con parole leggibili, non con
// la chiave grezza (SHIFT/ALWAYS_ON) e solo quando la fonte la espone. Nessun valore inventato:
// se il campo manca, la sezione semplicemente non lo mostra.

import test from 'node:test';
import assert from 'node:assert/strict';

import { SECTIONS_MAP, orderedSections } from './sections.mjs';
import { bodyGeneric } from './render.mjs';

const serviceDef = () => orderedSections(SECTIONS_MAP).find((d) => d.id === 'service');

test('modalita: le etichette del pannello dichiarano il campo in italiano', () => {
  const def = serviceDef();
  assert.equal(def.labels.mode, 'modalità');
  assert.equal(def.labels.shiftMode, 'modalità');
  assert.equal(def.values.mode.SHIFT, 'a turno');
  assert.equal(def.values.mode.ALWAYS_ON, 'sempre attivo');
});

test('modalita: il render mostra la parola, non la chiave grezza', () => {
  const html = bodyGeneric({ state: 'operativo', mode: 'ALWAYS_ON' }, { def: serviceDef() });
  assert.ok(html.includes('sempre attivo'), html);
  assert.ok(!html.includes('ALWAYS_ON'), 'la chiave grezza non deve arrivare all utente');
});

test('modalita: "a turno" resta leggibile e il campo assente non inventa nulla', () => {
  const shift = bodyGeneric({ mode: 'SHIFT' }, { def: serviceDef() });
  assert.ok(shift.includes('a turno'), shift);
  const missing = bodyGeneric({ state: 'operativo' }, { def: serviceDef() });
  assert.ok(!missing.includes('modalità'), 'senza il campo non si mostra la modalita');
});

test('modalita: una sezione senza mappa dei valori stampa il valore originale', () => {
  const html = bodyGeneric({ mode: 'ALWAYS_ON' }, { def: { labels: { mode: 'modalità' } } });
  assert.ok(html.includes('ALWAYS_ON'), 'nessuna mappa = nessuna traduzione, ma nessun crash');
});
