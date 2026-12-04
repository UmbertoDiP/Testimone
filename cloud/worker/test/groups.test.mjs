import test from 'node:test';
import assert from 'node:assert/strict';
import { upsertMyGroups, postTrackGroupDaily, hasForbiddenPiiFields } from '../src/groups.js';

function fakeDb() {
  const calls = [];
  return {
    calls,
    prepare(sql) {
      return {
        bind(...args) {
          return {
            async run() { calls.push({ sql, args }); return { meta: { changes: 1 } }; },
            async all() { return { results: [] }; },
          };
        },
      };
    },
  };
}

test('groups: rifiuta payload contenenti PII (phone, email, body)', async () => {
  assert.equal(hasForbiddenPiiFields({ phoneNumber: '+393331112222' }), true);
  assert.equal(hasForbiddenPiiFields({ id: 'grp_1', name: 'Lavoro 1', kind: 'work' }), false);

  const req = new Request('https://test/api/my/groups', {
    method: 'POST',
    body: JSON.stringify({ groups: [{ id: 'grp_1', name: 'Lavoro', email: 'a@b.com' }] }),
  });
  const res = await upsertMyGroups(req, { DB: fakeDb() }, { ownerKey: 'u1', isAdmin: false });
  assert.equal(res.status, 400);
  assert.equal(res.body.code, 'pii_forbidden');
});

test('groups: admin auto-approva i gruppi nel sync', async () => {
  const db = fakeDb();
  const req = new Request('https://test/api/my/groups', {
    method: 'POST',
    body: JSON.stringify({ groups: [{ id: 'grp_w1', name: 'Lavoro 1', kind: 'work', confirmed: false }] }),
  });
  const res = await upsertMyGroups(req, { DB: db }, { ownerKey: 'admin_1', isAdmin: true });
  assert.equal(res.status, 200);
  assert.equal(res.body.applied, 1);
  // Il 6° parametro bindato e' `confirmed`: per admin deve essere 1
  assert.equal(db.calls[0].args[5], 1);
});

test('track_group_daily: accetta solo contatori aggregati senza PII', async () => {
  const db = fakeDb();
  const req = new Request('https://test/api/track/groups', {
    method: 'POST',
    body: JSON.stringify({
      rows: [{ groupId: 'grp_w1', day: '2026-12-03', calls: 2, callsSeconds: 120, messages: 15, media: 1, lastEventMs: 1700000000000 }],
    }),
  });
  const res = await postTrackGroupDaily(req, { DB: db }, { ownerKey: 'u1', isAdmin: false });
  assert.equal(res.status, 200);
  assert.equal(res.body.upserted, 1);
});

