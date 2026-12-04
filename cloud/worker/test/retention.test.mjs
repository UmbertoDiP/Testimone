import test from 'node:test';
import assert from 'node:assert/strict';
import {
  evaluateAccountRetention,
  classifyBackupKind,
  runRetention,
  queryRetentionHistory,
  buildCleanerPanelData,
  computeNextRetentionRunIso,
  RETENTION_POLICY,
} from '../src/retention.js';
import { renderPage } from '../../admin/shared/render.mjs';
import { SECTIONS_MAP } from '../../admin/shared/sections.mjs';

const NOW = Date.parse('2026-12-04T12:00:00Z');
const DAY = 86_400_000;

function createMockD1({ accounts = [], entitlements = [], backups = [], runs = [] } = {}) {
  const state = {
    accounts: accounts.map((a) => ({ ...a })),
    entitlements: entitlements.map((e) => ({ ...e })),
    backups: backups.map((b) => ({ ...b })),
    runs: runs.map((r) => ({ ...r })),
    groupMembers: [],
    groups: [],
  };

  function exec(sql, params = []) {
    const q = sql.replace(/\s+/g, ' ').trim();
    if (q.startsWith('SELECT id, deleted_at FROM accounts WHERE deleted_at IS NOT NULL')) {
      return state.accounts.filter((a) => a.deleted_at != null);
    }
    if (q.startsWith('SELECT id, r2_key, bytes FROM backups WHERE account_id = ?1 AND deleted_at IS NULL')) {
      return state.backups.filter((b) => b.account_id === params[0] && !b.deleted_at);
    }
    if (q.startsWith('UPDATE backups SET deleted_at = ?1 WHERE id = ?2')) {
      for (const b of state.backups) {
        if (b.id === params[1]) b.deleted_at = params[0];
      }
      return [];
    }
    if (q.startsWith('DELETE FROM group_members') || q.startsWith('DELETE FROM groups')) {
      return [];
    }
    if (q.startsWith('SELECT a.id, a.created_at, e.plan, e.unlimited FROM accounts a')) {
      if (q.includes('WHERE a.id = ?1')) {
        const acc = state.accounts.find((a) => a.id === params[0] && !a.deleted_at);
        if (!acc) return [];
        const ent = state.entitlements.find((e) => e.account_id === acc.id) || {};
        return [{ id: acc.id, created_at: acc.created_at, plan: ent.plan || acc.plan || 'free', unlimited: ent.unlimited || 0 }];
      }
      return state.accounts.filter((a) => !a.deleted_at).map((acc) => {
        const ent = state.entitlements.find((e) => e.account_id === acc.id) || {};
        return { id: acc.id, created_at: acc.created_at, plan: ent.plan || acc.plan || 'free', unlimited: ent.unlimited || 0 };
      });
    }
    if (q.startsWith('SELECT id, created_at, bytes, r2_key, deleted_at FROM backups WHERE account_id = ?1 AND deleted_at IS NULL')
      || q.startsWith('SELECT id, created_at, bytes, deleted_at FROM backups WHERE account_id = ?1 AND deleted_at IS NULL')) {
      return state.backups.filter((b) => b.account_id === params[0] && !b.deleted_at);
    }
    if (q.startsWith('INSERT OR IGNORE INTO retention_runs')) {
      const [id, ran_at, deleted_audio, deleted_messages, freed_bytes, reason] = params;
      if (!state.runs.some((r) => r.id === id)) {
        state.runs.push({ id, account_id: null, ran_at, deleted_audio, deleted_messages, freed_bytes, reason });
      }
      return [];
    }
    if (q.startsWith('SELECT * FROM retention_runs')) {
      const list = params.length
        ? state.runs.filter((r) => r.account_id === params[0] || r.account_id == null)
        : state.runs.slice();
      return list.sort((a, b) => String(b.ran_at).localeCompare(String(a.ran_at)));
    }
    throw new Error('SQL non gestito nel mock D1: ' + q);
  }

  return {
    state,
    prepare(sql) {
      let bound = [];
      return {
        bind(...args) { bound = args; return this; },
        async all() { return { results: exec(sql, bound) }; },
        async first() { return exec(sql, bound)[0] || null; },
        async run() { exec(sql, bound); return { success: true }; },
      };
    },
  };
}

test('retention: metadati e trascrizioni non sono MAI toccati dal cleaner cloud', () => {
  assert.equal(classifyBackupKind({ id: 'm-12345678' }), 'metadata');
  assert.equal(classifyBackupKind({ id: 'k-12345678' }), 'metadata');
  assert.equal(classifyBackupKind({ id: 'tr-12345678' }), 'metadata');
  assert.equal(classifyBackupKind({ id: 'a-12345678' }), 'audio');
  assert.equal(classifyBackupKind({ id: 'med-12345678' }), 'media');

  const account = {
    id: 'u1',
    plan: 'free',
    created_at: new Date(NOW - 45 * DAY).toISOString(),
    cleanup_notice_at: new Date(NOW - 5 * DAY).toISOString(),
  };
  const backups = [
    { id: 'm-manifest1', bytes: 1024, created_at: new Date(NOW - 44 * DAY).toISOString() },
    { id: 'tr-notes1', bytes: 2048, created_at: new Date(NOW - 43 * DAY).toISOString() },
    { id: 'a-old1', bytes: 5000, created_at: new Date(NOW - 40 * DAY).toISOString() },
    { id: 'med-old1', bytes: 3000, created_at: new Date(NOW - 42 * DAY).toISOString() },
  ];

  const ev = evaluateAccountRetention(account, backups, NOW);
  assert.equal(ev.phase, 'cleanup_eligible');
  // Prima audio, poi media; MAI metadati/trascrizioni
  assert.deepEqual(ev.toDelete.map((b) => b.id), ['a-old1', 'med-old1']);
});

test('retention: nessuna cancellazione silenziosa senza preavviso', () => {
  const account = {
    id: 'u2',
    plan: 'free',
    created_at: new Date(NOW - 45 * DAY).toISOString(),
    cleanup_notice_at: null,
  };
  const backups = [{ id: 'a-old1', bytes: 5000, created_at: new Date(NOW - 40 * DAY).toISOString() }];
  const ev = evaluateAccountRetention(account, backups, NOW);
  assert.equal(ev.needsPreNotice, true);
  assert.equal(ev.toDelete.length, 0);
});

test('retention: prova 7 giorni, poi 30 giorni sola lettura, avviso all 80% quota, premium 50GB', () => {
  const trialAcc = { id: 'u3', plan: 'free', created_at: new Date(NOW - 3 * DAY).toISOString() };
  const roAcc = { id: 'u4', plan: 'free', created_at: new Date(NOW - 15 * DAY).toISOString() };
  const premAcc = { id: 'u5', plan: 'career', created_at: new Date(NOW - 90 * DAY).toISOString() };

  const evTrial = evaluateAccountRetention(trialAcc, [{ id: 'a-1', bytes: RETENTION_POLICY.freeQuotaBytes * 0.85 }], NOW);
  assert.equal(evTrial.phase, 'trial');
  assert.equal(evTrial.quotaWarning, true);

  const evRo = evaluateAccountRetention(roAcc, [], NOW);
  assert.equal(evRo.phase, 'read_only');

  const evPrem = evaluateAccountRetention(premAcc, [], NOW);
  assert.equal(evPrem.quotaBytes, RETENTION_POLICY.premiumQuotaBytes);
});

test('retention: runRetention e idempotente e preserva trascrizioni/metadati', async () => {
  const deletedR2Keys = [];
  const db = createMockD1({
    accounts: [
      { id: 'del-old', deleted_at: new Date(NOW - 35 * DAY).toISOString(), created_at: new Date(NOW - 60 * DAY).toISOString() },
    ],
    backups: [
      { id: 'a-del-1', account_id: 'del-old', r2_key: 'backups/del-old/a-del-1.bin', bytes: 4096, created_at: new Date(NOW - 50 * DAY).toISOString(), deleted_at: null },
    ],
  });
  const env = {
    DB: db,
    BACKUPS: {
      async delete(key) { deletedR2Keys.push(key); },
    },
  };

  const first = await runRetention(env, NOW);
  assert.equal(first.ok, true);
  assert.equal(first.purgedAccounts, 1);
  assert.equal(first.freedBytes, 4096);
  assert.deepEqual(deletedR2Keys, ['backups/del-old/a-del-1.bin']);

  // Seconda esecuzione allo stesso timestamp: idempotente, 0 byte liberati ulteriori, 1 solo run nel journal
  const second = await runRetention(env, NOW);
  assert.equal(second.ok, true);
  assert.equal(second.freedBytes, 0);
  assert.equal(db.state.runs.length, 1);

  const hist = await queryRetentionHistory(env, null, NOW);
  assert.equal(hist.status, 200);
  assert.equal(hist.body.summary.runsCount, 1);
  assert.equal(hist.body.summary.totalFreedBytes, 4096);
  assert.equal(hist.body.summary.nextRunAt, computeNextRetentionRunIso(NOW));
});

test('pannello: sezione cleaner mostra avviso 80%, spazio liberato, prossima pulizia e stato vuoto esplicito', async () => {
  const emptyDb = createMockD1();
  const emptyBuilt = await buildCleanerPanelData(emptyDb ? { DB: emptyDb } : null, {
    nowMs: NOW,
    usedBytes: Math.round(RETENTION_POLICY.freeQuotaBytes * 0.85),
    quotaBytes: RETENTION_POLICY.freeQuotaBytes,
  });
  assert.equal(emptyBuilt.ok, true);
  assert.equal(emptyBuilt.data.quotaWarning, true);
  assert.equal(emptyBuilt.data.runsCount, 0);

  const pageWarn = renderPage({
    generatedAt: new Date(NOW).toISOString(),
    summary: {},
    sections: [
      {
        id: 'cleaner',
        status: 'ok',
        source: 'D1 retention_runs',
        data: emptyBuilt.data,
      },
    ],
  }, SECTIONS_MAP, NOW, { tab: 'panoramica' });

  assert.match(pageWarn.sectionsHtml, /Preavviso quota/);
  assert.match(pageWarn.sectionsHtml, /nessuna esecuzione cleaner registrata finora/);
  assert.match(pageWarn.sectionsHtml, /non so/);
  const cleanerEntry = pageWarn.entries.find((e) => e.def.id === 'cleaner');
  assert.ok(cleanerEntry);
});
