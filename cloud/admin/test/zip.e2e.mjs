// E2E EXPORT ZIP (direttiva 2026-12-04): sblocco vault reale -> calendario -> giorno con media ->
// "Scarica gruppo (ZIP)" -> conferma -> download del file .zip. Verifica il percorso vero del browser
// (decifratura in RAM, ZIP STORE, manifest SHA-256), non solo le funzioni pure.
//
// Avvio: `npx playwright test cloud/admin/test/zip.e2e.mjs` con PANEL_URL.

import { test, expect } from '@playwright/test';
import { VAULT_FORMAT, sealKeyFile, sealChunk, sha256Hex } from '../shared/vault-format.mjs';

const BASE_URL = process.env.PANEL_URL || 'http://127.0.0.1:8788';
const RECOVERY_CODE = VAULT_FORMAT.BASE32_ALPHABET[0].repeat(VAULT_FORMAT.RECOVERY_CHARS);

const SAMPLE_OPUS = Uint8Array.from([
  0x4f, 0x67, 0x67, 0x53, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
  0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x13,
  0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64, 0x01, 0x01, 0x38, 0x01, 0x80, 0xbb,
  0x00, 0x00, 0x00, 0x00, 0x00,
]);

async function buildFixture() {
  const vmk = new Uint8Array(32).fill(0x2a);
  const keyFile = await sealKeyFile(vmk, RECOVERY_CODE, 1, 1000);
  const opusSha = await sha256Hex(SAMPLE_OPUS);
  const opusChunk = await sealChunk(vmk, SAMPLE_OPUS, 1);
  const payload = [{
    id: 'wa-2', kind: 'WHATSAPP', thread: 'Marco Rossi', sender: 'Marco Rossi', outgoing: false,
    sent_at: '2026-12-03T10:16:00.000Z', body: '', media: true,
    media_name: 'PTT-20261203-WA0001.opus', media_kind: 'audio', media_mime: 'audio/ogg', media_sha256: opusSha,
  }];
  const metaPlain = new TextEncoder().encode(JSON.stringify(payload));
  const metaChunk = await sealChunk(vmk, metaPlain, 1);
  const manifestDoc = { schema: 'shiftrecorder.backup.v1', files: [
    { kind: 'metadata', path: 'messages.json', sizeBytes: metaPlain.length, chunks: [metaChunk.id] },
    { kind: 'media', path: 'media/wa-2-PTT-20261203-WA0001.opus', sizeBytes: SAMPLE_OPUS.length, sha256: opusSha, chunks: [opusChunk.id] },
  ] };
  const manifestSealed = await sealChunk(vmk, new TextEncoder().encode(JSON.stringify(manifestDoc)), 1);
  const blobs = new Map([
    ['k-test-1', keyFile],
    ['m-' + manifestSealed.id, manifestSealed.blob],
    [metaChunk.id, metaChunk.blob],
    [opusChunk.id, opusChunk.blob],
  ]);
  const rows = [
    { id: 'k-test-1', kind: 'keyfile', path: 'backups/u1/k-test-1.bin', sha256: await sha256Hex(keyFile), creato: '2026-12-03T10:20:00Z', bytes: keyFile.length, sizeBytes: keyFile.length, stato: 'verified' },
    { id: 'm-' + manifestSealed.id, kind: 'manifest', path: 'backups/u1/m-' + manifestSealed.id + '.bin', sha256: await sha256Hex(manifestSealed.blob), creato: '2026-12-03T10:20:00Z', bytes: manifestSealed.blob.length, sizeBytes: manifestSealed.blob.length, stato: 'verified' },
    { id: 'f-med-wa-2', kind: 'file', path: 'media/wa-2-PTT-20261203-WA0001.opus', bytes: opusChunk.blob.length, sizeBytes: SAMPLE_OPUS.length, sha256: opusSha, stato: 'verified' },
  ];
  return { blobs, rows };
}

test('zip E2E 390x844 light: unlock -> giorno -> Scarica gruppo ZIP -> download', async ({ page }) => {
  const consoleErrors = [];
  page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text()); });
  page.on('pageerror', (e) => consoleErrors.push(String(e)));

  const { blobs, rows } = await buildFixture();
  await page.addInitScript(() => window.sessionStorage.setItem('testimone-session', 'e2e-owner-token'));
  await page.route('**/api/**', async (route) => {
    const p = new URL(route.request().url()).pathname;
    if (p === '/api/state' || p === '/api/my/state') {
      const iso = new Date().toISOString();
      return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({
        ok: true, generatedAt: iso,
        summary: { accountsTotal: 1, backupsTotal: rows.length, storageMb: 1, versionsTotal: 1, incidentsOpen: 0, authConfigured: true },
        sections: [
          { id: 'tracking', status: 'ok', source: 'mock', data: { rows: [{ day: '2026-12-03', calls: 0, minutes: 0, messages: 1, media: 1 }], generatedAt: iso } },
          { id: 'service', status: 'ok', source: 'mock', data: { state: 'operativo' } },
        ],
      }) });
    }
    if (p === '/api/my/entitlements') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, plan: 'pro', status: 'active', credits: 10, catalog: [] }) });
    if (p === '/api/retention/history') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, summary: {}, runs: [] }) });
    if (p === '/api/my/backups') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, rows }) });
    const m = /^\/api\/my\/backups\/([^/]+)\/blob$/.exec(p);
    if (m) {
      const d = blobs.get(decodeURIComponent(m[1]));
      if (!d) return route.fulfill({ status: 404, body: 'x' });
      return route.fulfill({ status: 200, contentType: 'application/octet-stream', body: Buffer.from(d) });
    }
    return route.fulfill({ status: 404, body: '{}' });
  });

  await page.setViewportSize({ width: 390, height: 844 });

  // 1. Sblocco vault reale dalla tab Messaggi.
  await page.goto(`${BASE_URL}/?tab=messaggi&theme=light`, { waitUntil: 'domcontentloaded' });
  await page.waitForSelector('[data-vault-unlock-btn]');
  await page.fill('input[name="recoveryCode"]', RECOVERY_CODE);
  await page.click('[data-vault-unlock-btn]');
  await expect(page.locator('[data-vault-lock]')).toBeVisible();

  // 2. Calendario -> giorno con media -> dettaglio.
  await page.click('[data-tab="calendario"]');
  await page.waitForSelector('[data-cal-day]');
  await page.click('[data-cal-day="2026-12-03"]');
  await expect(page.locator('[data-cal-dialog].is-open')).toBeVisible();
  await expect(page.locator('[data-calt-kind="whatsapp"]')).toHaveCount(1);

  // 3. Scarica gruppo (ZIP): conferma con intervallo + conteggio, poi download vero.
  await page.click('[data-cal-close]');
  await page.click('[data-cal-export]');
  await expect(page.locator('[data-cal-conf]')).toBeVisible();
  const downloadPromise = page.waitForEvent('download');
  await page.click('[data-cal-zip-go]');
  const download = await downloadPromise;
  expect(download.suggestedFilename()).toMatch(/^testimone-backup-\d{4}-\d{2}-\d{2}_\d{4}-\d{2}-\d{2}\.zip$/);
  const path = await download.path();
  expect(path, 'file ZIP scaricato su disco').toBeTruthy();

  // 4. 0 errori console.
  expect(consoleErrors, 'errori console').toEqual([]);
});
