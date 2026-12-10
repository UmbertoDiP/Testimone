// Verifica E2E del pannello: player persistente con coda + selezione multipla + download massivo.
// Avvio: PANEL_URL=http://127.0.0.1:8814 node cloud/admin/test/player-check.mjs
// Playwright non e' una dipendenza del pannello (zero dipendenze): si usa quello globale.
//
// Perche' esiste: il contratto del wireframe 2026-12-09 dice che la barra player esiste, che "next"
// cambia voce senza ricaricare e che la selezione produce uno ZIP con manifest. Qui si misura davvero.

import { VAULT_FORMAT, sealKeyFile, sealChunk, sha256Hex } from '../shared/vault-format.mjs';
import { parseStoredZip } from '../shared/zip.mjs';

const BASE_URL = process.env.PANEL_URL || 'http://127.0.0.1:8814';
const RECOVERY_CODE = VAULT_FORMAT.BASE32_ALPHABET[0].repeat(VAULT_FORMAT.RECOVERY_CHARS);

async function loadPlaywright() {
  const candidates = [process.env.PLAYWRIGHT_PATH, 'playwright',
    'file:///C:/Users/umber/AppData/Roaming/npm/node_modules/playwright/index.mjs'];
  for (const c of candidates.filter(Boolean)) {
    try { return await import(c); } catch { /* prova il successivo */ }
  }
  throw new Error('playwright non trovato: imposta PLAYWRIGHT_PATH');
}

const OPUS = (n) => Uint8Array.from([
  0x4f, 0x67, 0x67, 0x53, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
  0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x13,
  0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64, 0x01, 0x01, 0x38, 0x01, 0x80, 0xbb,
  0x00, 0x00, 0x00, 0x00, 0x00, n & 0xff,
]);

async function buildFixture() {
  const vmk = new Uint8Array(32).fill(0x2a);
  const keyFile = await sealKeyFile(vmk, RECOVERY_CODE, 1, 1000);
  const messages = [];
  const manifestFiles = [];
  const blobs = new Map();
  const rows = [];
  blobs.set('k-test-1', keyFile);

  for (const n of [1, 2, 3]) {
    const bytes = OPUS(n);
    const sha = await sha256Hex(bytes);
    const chunk = await sealChunk(vmk, bytes, 1);
    const name = `PTT-20261203-WA000${n}.opus`;
    blobs.set(chunk.id, chunk.blob);
    messages.push({
      id: `wa-${n}`, kind: 'WHATSAPP', thread: 'Marco Rossi', sender: 'Marco Rossi', outgoing: false,
      sent_at: `2026-12-03T10:1${n}:00.000Z`, body: '', media: true,
      media_name: name, media_kind: 'audio', media_mime: 'audio/ogg', media_sha256: sha,
    });
    manifestFiles.push({ kind: 'media', path: `media/wa-${n}-${name}`, sizeBytes: bytes.length, sha256: sha, chunks: [chunk.id] });
    rows.push({ id: `f-med-wa-${n}`, kind: 'file', path: `media/wa-${n}-${name}`, bytes: chunk.blob.length, sizeBytes: bytes.length, sha256: sha, chunks: [chunk.id], stato: 'verified' });
  }

  const metaPlain = new TextEncoder().encode(JSON.stringify(messages));
  const metaChunk = await sealChunk(vmk, metaPlain, 1);
  blobs.set(metaChunk.id, metaChunk.blob);
  manifestFiles.unshift({ kind: 'metadata', path: 'messages.json', sizeBytes: metaPlain.length, chunks: [metaChunk.id] });
  const manifestSealed = await sealChunk(vmk, new TextEncoder().encode(JSON.stringify({ schema: 'shiftrecorder.backup.v1', files: manifestFiles })), 1);
  blobs.set('m-' + manifestSealed.id, manifestSealed.blob);

  rows.push({ id: 'k-test-1', kind: 'keyfile', path: 'backups/u1/k-test-1.bin', sha256: await sha256Hex(keyFile), creato: '2026-12-03T10:20:00Z', bytes: keyFile.length, sizeBytes: keyFile.length, stato: 'verified' });
  rows.push({ id: 'm-' + manifestSealed.id, kind: 'manifest', path: 'backups/u1/m-' + manifestSealed.id + '.bin', sha256: await sha256Hex(manifestSealed.blob), creato: '2026-12-03T10:20:00Z', bytes: manifestSealed.blob.length, sizeBytes: manifestSealed.blob.length, stato: 'verified' });
  return { blobs, rows };
}

async function mockApi(page, fixture) {
  await page.addInitScript(() => window.sessionStorage.setItem('testimone-session', 'e2e-owner-token'));
  await page.route('**/api/**', async (route) => {
    const p = new URL(route.request().url()).pathname;
    const iso = new Date().toISOString();
    if (p === '/api/state' || p === '/api/my/state') {
      return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({
        ok: true, generatedAt: iso,
        summary: { accountsTotal: 1, backupsTotal: fixture.rows.length, storageMb: 1, versionsTotal: 1, incidentsOpen: 0, authConfigured: true },
        sections: [
          { id: 'tracking', status: 'ok', source: 'mock', data: { rows: [{ day: '2026-12-03', calls: 0, minutes: 0, messages: 3, media: 3 }], generatedAt: iso } },
          { id: 'service', status: 'ok', source: 'mock', data: { state: 'operativo' } },
        ],
      }) });
    }
    if (p === '/api/my/entitlements') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, plan: 'pro', status: 'active', credits: 10, catalog: [] }) });
    if (p === '/api/retention/history') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, summary: {}, runs: [] }) });
    if (p === '/api/my/backups') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, rows: fixture.rows }) });
    const m = /^\/api\/my\/backups\/([^/]+)\/blob$/.exec(p);
    if (m) {
      const raw = decodeURIComponent(m[1]);
      // Il pannello puo' chiedere il blob con il prefisso di riga (f-/a-/m-) davanti al chunk id.
      const d = fixture.blobs.get(raw) || fixture.blobs.get(raw.replace(/^[kmfa]-/, ''));
      if (!d) return route.fulfill({ status: 404, body: 'x' });
      return route.fulfill({ status: 200, contentType: 'application/octet-stream', body: Buffer.from(d) });
    }
    return route.fulfill({ status: 404, body: '{}' });
  });
}

const results = [];
const check = (name, ok, detail = '') => {
  results.push({ name, ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? ' — ' + detail : ''}`);
};

const { chromium } = await loadPlaywright();
const browser = await chromium.launch();
const fixture = await buildFixture();

// --- 1. percorso funzionale completo a 390x844 -----------------------------------------------
{
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, acceptDownloads: true });
  const page = await ctx.newPage();
  const errors = [];
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  page.on('pageerror', (e) => errors.push(String(e)));
  await mockApi(page, fixture);

  page.on('response', (r) => { if (r.status() >= 400) console.log('HTTP', r.status(), r.url()); });
  await page.goto(`${BASE_URL}/?tab=messaggi&theme=light`, { waitUntil: 'domcontentloaded' });
  await page.waitForSelector('[data-vault-unlock-btn]');
  await page.fill('input[name="recoveryCode"]', RECOVERY_CODE);
  await page.click('[data-vault-unlock-btn]');
  try {
    await page.waitForSelector('[data-vault-lock]', { timeout: 15000 });
    check('vault sbloccato', true);
  } catch (e) {
    console.log('DEBUG console:', errors.slice(0, 6).join(' || '));
    console.log('DEBUG body:', (await page.textContent('body')).slice(0, 400));
    throw e;
  }

  // ricerca locale nei messaggi (T-222): filtra il DOM senza ri-renderizzare
  await page.click('[data-tab="messaggi"]');
  await page.waitForSelector('[data-msg-search]');
  await page.click('[data-msg-channel="whatsapp"]');
  await page.waitForTimeout(200);
  const rowsBefore = await page.locator('[data-msg-row]:visible').count();
  check('ricerca: righe visibili prima di cercare', rowsBefore > 0, `${rowsBefore} righe`);
  await page.fill('[data-msg-search]', '0003');
  await page.waitForTimeout(200);
  const rowsAfter = await page.locator('[data-msg-row]:visible').count();
  const counterTxt = (await page.textContent('[data-msg-search-count]')) || '';
  check('ricerca: filtra le righe', rowsAfter === 1 && rowsBefore > rowsAfter, `${rowsBefore} -> ${rowsAfter}`);
  const wordAfter = rowsAfter === 1 ? 'risultato' : 'risultati';
  check('ricerca: contatore coerente', counterTxt.includes(`${rowsAfter} ${wordAfter}`), counterTxt.trim());
  await page.fill('[data-msg-search]', 'zzzznonesiste');
  await page.waitForTimeout(200);
  const rowsNone = await page.locator('[data-msg-row]:visible').count();
  const emptyShown = await page.isVisible('[data-msg-search-empty]');
  check('ricerca: zero risultati dichiarato', rowsNone === 0 && emptyShown, `${rowsNone} righe, nota=${emptyShown}`);
  await page.fill('[data-msg-search]', '');
  await page.waitForTimeout(200);
  const rowsBack = await page.locator('[data-msg-row]:visible').count();
  check('ricerca: svuotando torna tutto', rowsBack === rowsBefore, `${rowsBack} di ${rowsBefore}`);

  await page.click('[data-tab="calendario"]');
  await page.waitForSelector('[data-cal-day="2026-12-03"]');
  await page.click('[data-cal-day="2026-12-03"]');
  await page.waitForSelector('[data-cal-dialog].is-open');

  const rowCount = await page.locator('[data-media-row]').count();
  check('righe media nel giorno', rowCount >= 3, `${rowCount} righe`);

  // ricerca nel dettaglio giorno: stesso comportamento, altra lista
  const calBefore = await page.locator('[data-cal-dialog] [data-calt-id]:visible').count();
  await page.fill('[data-cal-search]', '0002');
  await page.waitForTimeout(200);
  const calAfter = await page.locator('[data-cal-dialog] [data-calt-id]:visible').count();
  const calCount = (await page.textContent('[data-cal-search-count]')) || '';
  const wordCal = calAfter === 1 ? 'risultato' : 'risultati';
  check('ricerca giorno: filtra la timeline', calAfter === 1 && calBefore > calAfter, `${calBefore} -> ${calAfter}`);
  check('ricerca giorno: contatore coerente', calCount.includes(`${calAfter} ${wordCal}`), calCount.trim());
  await page.fill('[data-cal-search]', '');
  await page.waitForTimeout(150);
  const calBack = await page.locator('[data-cal-dialog] [data-calt-id]:visible').count();
  check('ricerca giorno: svuotando torna tutto', calBack === calBefore, `${calBack} di ${calBefore}`);

  // player persistente: play dalla prima riga
  await page.click('[data-media-play]');
  await page.waitForSelector('[data-player-bar]', { timeout: 5000 });
  const st1 = await page.getAttribute('[data-player-bar]', 'data-status');
  const title1 = (await page.textContent('[data-player-title]')) || '';
  // Con la fixture il blob non e' decifrabile: cio' che si verifica qui e' il CABLAGGIO
  // (barra presente, coda costruita, stato dichiarato). La riproduzione vera si prova sul vault reale.
  check('barra player presente con stato dichiarato', ['playing', 'paused', 'loading', 'error'].includes(st1), `status=${st1}`);

  // next: cambia voce senza ricaricare
  await page.click('[data-player-action="next"]');
  await page.waitForTimeout(400);
  const pos2 = (await page.textContent('[data-player-bar]')) || '';
  check('next avanza nella coda', /2\/3/.test(pos2), pos2.replace(/\s+/g, ' ').slice(0, 90));

  // velocita'
  await page.click('[data-player-action="speed"]');
  await page.waitForTimeout(200);
  const speedTxt = (await page.textContent('[data-player-action="speed"]')) || '';
  check('velocita cambiata', /1[.,]25x|1[.,]5x|2x/.test(speedTxt), speedTxt.trim());

  // selezione multipla
  const boxes = page.locator('[data-media-select]');
  await boxes.nth(0).check();
  await boxes.nth(1).check();
  await page.waitForSelector('[data-selection-bar]');
  const selTxt = (await page.textContent('[data-selection-count]')) || '';
  check('barra selezione con conteggio', /2 selezionati/.test(selTxt), selTxt.trim());

  // download massivo della selezione
  const dl = page.waitForEvent('download', { timeout: 15000 });
  await page.click('[data-selection-zip]');
  const download = await dl;
  const path = await download.path();
  check('ZIP della selezione scaricato', Boolean(path), download.suggestedFilename());

  if (path) {
    const { readFileSync } = await import('node:fs');
    const buf = readFileSync(path);
    const entries = parseStoredZip(new Uint8Array(buf));
    const names = entries.map((e) => e.name);
    const manifest = entries.find((e) => e.name === 'manifest.json');
    let files = 0;
    if (manifest) {
      const doc = JSON.parse(new TextDecoder().decode(manifest.bytes || manifest.data));
      files = Array.isArray(doc.entries) ? doc.entries.length
        : (Array.isArray(doc.files) ? doc.files.length : 0);
    }
    check('manifest dello ZIP presente', Boolean(manifest), names.join(', '));
    check('ZIP contiene i 2 file selezionati', files >= 2, `manifest files=${files}`);
  }

  // chiusura player
  await page.click('[data-player-action="close"]');
  await page.waitForTimeout(300);
  const barGone = await page.locator('[data-player-bar]').count();
  check('chiudi player lo rimuove', barGone === 0);

  // I 404 sui blob sono la fixture (nessun byte reale): si escludono, il resto deve essere pulito.
  const unexpected = errors.filter((t) => !/status of 404/.test(t));
  check('zero errori console (esclusi i 404 della fixture)', unexpected.length === 0, unexpected.slice(0, 3).join(' | '));
  await ctx.close();
}

// --- 2. breakpoint x temi: overflow e target tattili -----------------------------------------
for (const vp of [{ w: 360, h: 800 }, { w: 390, h: 844 }, { w: 768, h: 1024 }, { w: 1440, h: 900 }]) {
  for (const theme of ['light', 'dark']) {
    const ctx = await browser.newContext({ viewport: { width: vp.w, height: vp.h } });
    const page = await ctx.newPage();
    await mockApi(page, fixture);
    await page.goto(`${BASE_URL}/?theme=${theme}`, { waitUntil: 'domcontentloaded' });
    await page.waitForTimeout(400);
    const m = await page.evaluate(() => ({
      overflow: document.documentElement.scrollWidth > document.documentElement.clientWidth,
      small: [...document.querySelectorAll('button, a, input, select')]
        .filter((el) => { const b = el.getBoundingClientRect(); return b.width > 0 && b.height > 0 && el.offsetParent !== null && b.height < 40; }).length,
    }));
    check(`layout ${vp.w}x${vp.h} ${theme}: zero overflow`, !m.overflow);
    check(`layout ${vp.w} ${theme}: nessun target < 40 px`, m.small === 0, `${m.small} sotto soglia`);
    await ctx.close();
  }
}

await browser.close();

const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} PASS`);
if (failed.length) {
  console.log('FALLITI: ' + failed.map((f) => f.name).join(' | '));
  process.exit(1);
}
