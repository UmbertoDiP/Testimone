import test from 'node:test';
import assert from 'node:assert/strict';
import { evaluateAccountRetention, classifyBackupKind, RETENTION_POLICY } from '../src/retention.js';

const NOW = Date.parse('2026-12-03T12:00:00Z');
const DAY = 86_400_000;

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

