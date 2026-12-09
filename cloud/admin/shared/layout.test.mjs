import { test } from 'node:test';
import assert from 'node:assert/strict';
import { hasIcon } from './icons.mjs';
import {
  GROUPS,
  LAYOUT_TABS,
  tabsForRole,
  groupOf,
  normalizeTab,
  groupTabs,
} from './layout.mjs';

test('GROUPS e LAYOUT_TABS dichiarano gruppi, ruoli, schermate app e icone registrate', () => {
  assert.deepEqual(GROUPS, [
    { id: 'mine', label: 'I miei dati' },
    { id: 'platform', label: 'Piattaforma' },
  ]);
  assert.equal(LAYOUT_TABS.length, 12);
  for (const tab of LAYOUT_TABS) {
    assert.ok(typeof tab.app === 'string' && tab.app.length > 0, `manca app per ${tab.id}`);
    assert.ok(hasIcon(tab.icon), `icona ${tab.icon} non registrata in C:\\Users\\umber\\Documents\\MyProjects\\08-mobile-apps\\Testimone\\cloud\\admin\\shared\\icons.mjs`);
    assert.ok(Array.isArray(tab.roles) && tab.roles.length > 0, `mancano roles per ${tab.id}`);
  }
});

test('tabsForRole("user") mostra solo le 7 voci personali in ordine stabile', () => {
  const tabs = tabsForRole('user');
  assert.deepEqual(
    tabs.map((t) => t.id),
    ['calendario', 'messaggi', 'archivio', 'persone', 'dispositivi', 'premium', 'guida'],
  );
  assert.equal(tabs.some((t) => t.group === 'platform'), false);
});

test('tabsForRole("admin") include personali e piattaforma in ordine stabile', () => {
  const tabs = tabsForRole('admin');
  assert.deepEqual(
    tabs.map((t) => t.id),
    [
      'calendario', 'messaggi', 'archivio', 'persone', 'dispositivi', 'premium', 'guida',
      'panoramica', 'account', 'backup', 'versioni', 'incidenti',
    ],
  );
});

test('ruoli sporchi ripiegano su user senza esporre la sezione piattaforma', () => {
  for (const badRole of [null, undefined, '', 'superadmin', 42]) {
    const tabs = tabsForRole(badRole);
    assert.equal(tabs.length, 7);
    assert.equal(tabs.some((t) => t.group === 'platform'), false);
  }
});

test('groupOf riconosce mine, platform e restituisce null su id invalidi', () => {
  assert.equal(groupOf('calendario'), 'mine');
  assert.equal(groupOf('persone'), 'mine');
  assert.equal(groupOf('panoramica'), 'platform');
  assert.equal(groupOf('incidenti'), 'platform');
  assert.equal(groupOf('sconosciuto'), null);
  assert.equal(groupOf(null), null);
});

test('normalizeTab blocca voci admin per user, gestisce sporco ed e idempotente', () => {
  assert.equal(normalizeTab('archivio', 'user'), 'archivio');
  assert.equal(normalizeTab('panoramica', 'user'), 'calendario');
  assert.equal(normalizeTab('backup', 'user'), 'calendario');
  assert.equal(normalizeTab('panoramica', 'admin'), 'panoramica');
  assert.equal(normalizeTab('', 'admin'), 'calendario');
  assert.equal(normalizeTab(null, 'user'), 'calendario');

  const once = normalizeTab('incidenti', 'user');
  assert.equal(normalizeTab(once, 'user'), once);
});

test('groupTabs omette gruppi vuoti per user e restituisce entrambi per admin', () => {
  const userGroups = groupTabs('user');
  assert.equal(userGroups.length, 1);
  assert.equal(userGroups[0].group, 'mine');
  assert.equal(userGroups[0].label, 'I miei dati');
  assert.equal(userGroups[0].tabs.length, 7);

  const adminGroups = groupTabs('admin');
  assert.equal(adminGroups.length, 2);
  assert.equal(adminGroups[0].group, 'mine');
  assert.equal(adminGroups[1].group, 'platform');
  assert.equal(adminGroups[1].label, 'Piattaforma');
  assert.equal(adminGroups[1].tabs.length, 5);
});
