// Test del MOTORE del pannello (puro: nessun DOM, nessuna rete).
// Verifica che la mappa di Testimone produca davvero le cinque tab, che ogni sezione abbia una casa e
// che i dati di esempio NON diventino verdi (le card devono dire "dati di esempio" e restare `unknown`).
//
// Esecuzione:  node --test cloud/admin/shared
import test from 'node:test';
import assert from 'node:assert/strict';
import { SECTIONS_MAP, orderedTabs, orderedSections } from './sections.mjs';
import { renderPage, renderSection, composeSections } from './render.mjs';
import { fixtureSnapshot } from './fixture.mjs';
import { tabCounts } from './tabs.mjs';
import { sectionStatus } from './health.mjs';

const NOW = Date.parse('2026-12-02T12:00:00Z');

test('mappa: cinque tab, id e ordine attesi', () => {
  const ids = orderedTabs(SECTIONS_MAP).map((t) => t.id);
  assert.deepEqual(ids, ['panoramica', 'account', 'backup', 'versioni', 'incidenti']);
  assert.equal(SECTIONS_MAP.defaultTab, 'panoramica');
});

test('mappa: ogni sezione ha una tab valida e una fonte dichiarata', () => {
  const tabs = new Set(orderedTabs(SECTIONS_MAP).map((t) => t.id));
  for (const def of orderedSections(SECTIONS_MAP)) {
    assert.ok(tabs.has(def.tab), def.id + ' senza tab valida');
    assert.ok(def.source && String(def.source).length > 3, def.id + ' senza fonte');
  }
});

test('mappa: ogni tab ha almeno una sezione', () => {
  for (const t of orderedTabs(SECTIONS_MAP)) {
    const own = orderedSections(SECTIONS_MAP).filter((d) => d.tab === t.id);
    assert.ok(own.length > 0, t.id + ' vuota');
  }
});

test('render: le cinque tab compaiono nella nav', () => {
  const page = renderPage(fixtureSnapshot(NOW), SECTIONS_MAP, NOW, { tab: 'panoramica', counts: false });
  for (const id of ['panoramica', 'account', 'backup', 'versioni', 'incidenti']) {
    assert.ok(page.tabsHtml.includes('data-tab="' + id + '"'), id);
  }
  assert.equal(page.activeTab, 'panoramica');
});

test('render: con fixture ogni card e unknown, banner "dati di esempio", nessun verde', () => {
  const snap = fixtureSnapshot(NOW);
  const page = renderPage(snap, SECTIONS_MAP, NOW, { tab: 'panoramica', counts: false });
  assert.equal(page.health.level, 'unknown');
  assert.ok(page.sectionsHtml.includes('data-demo="1"'));
  assert.ok(!page.sectionsHtml.includes('lvl-ok'));
  assert.ok(!page.tabsHtml.includes('tabcount'));
});

test('render: le tabelle della fixture mostrano le righe (renderer generico)', () => {
  const snap = fixtureSnapshot(NOW);
  const entries = composeSections(snap.sections, SECTIONS_MAP);
  const accounts = entries.find((e) => e.def.id === 'accounts');
  const html = renderSection(accounts, SECTIONS_MAP, snap, NOW);
  assert.ok(html.includes('<table class="rtable">'));
  assert.ok(html.includes('acc_demo_a'));
  assert.ok(html.includes('dati di <b>esempio</b>'));
});

test('render: una fonte assente diventa "non disponibile" col motivo, mai una card vuota verde', () => {
  const snap = { generatedAt: new Date(NOW).toISOString(), summary: {}, sections: [] };
  const page = renderPage(snap, SECTIONS_MAP, NOW, { tab: 'backup' });
  assert.equal(page.health.level, 'unknown');
  assert.ok(page.sectionsHtml.includes('non disponibile'));
});

test('health: la regola guarda il campo dichiarato (severity), non un altro', () => {
  const def = orderedSections(SECTIONS_MAP).find((d) => d.id === 'incidents');
  const sec = {
    id: 'incidents', status: 'ok', generatedAt: new Date(NOW).toISOString(),
    data: { open: 1, rows: [{ id: 'i1', gravita: 'critical' }] },
  };
  // La riga usa `gravita` ma la regola legge `rows[].severity`: il campo manca -> `unknown` col
  // motivo (mai un `ok` per fede). Con il campo giusto la regola scatta.
  assert.equal(sectionStatus(sec, def, { now: NOW }).level, 'unknown');
  const sec2 = { ...sec, data: { open: 1, rows: [{ id: 'i1', severity: 'critical' }] } };
  assert.equal(sectionStatus(sec2, def, { now: NOW }).level, 'critical');
});

test('health: backup falliti -> critical per la regola failed24h', () => {
  const def = orderedSections(SECTIONS_MAP).find((d) => d.id === 'backups');
  const sec = { id: 'backups', status: 'ok', generatedAt: new Date(NOW).toISOString(), data: { total: 5, failed24h: 2 } };
  assert.equal(sectionStatus(sec, def, { now: NOW }).level, 'critical');
});

test('health: staleness peggiora il livello (dato vecchio non e mai verde)', () => {
  const def = orderedSections(SECTIONS_MAP).find((d) => d.id === 'service');
  const old = new Date(NOW - 60 * 60 * 1000).toISOString();
  const sec = { id: 'service', status: 'ok', generatedAt: old, data: { state: 'operativo', authState: 'cablata', generatedAt: old } };
  const st = sectionStatus(sec, def, { now: NOW });
  assert.notEqual(st.level, 'ok');
});

test('tabCounts: legge dal summary e non inventa zeri', () => {
  const counts = tabCounts({ summary: { accountsTotal: 3, backupsTotal: 0 } }, SECTIONS_MAP);
  assert.equal(counts.account, 3);
  assert.equal(counts.backup, 0);
  assert.equal(counts.versioni, null);
  assert.equal(counts.incidenti, null);
});
