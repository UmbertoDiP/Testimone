// Playwright E2E — 8 combinazioni (360x800, 390x844, 768x1024, 1440x900 x light/dark)
// Verifica tab Messaggi: separazione Chiamate / WhatsApp, filtri Testo / Audio / Video / Immagini,
// decifratura in memoria e playback originale (OPUS, MP4, WebP), 0 overflow, tap >= 44px,
// contrasto WCAG AA, 0 elementi flottanti fuori header/footer/modali, 0 errori console e screenshot.

import { mkdir } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test, expect } from '@playwright/test';
import {
  VAULT_FORMAT,
  sealKeyFile,
  sealChunk,
  sha256Hex,
} from '../shared/vault-format.mjs';

const BASE_URL = process.env.PANEL_URL || 'http://127.0.0.1:8788';
const SCREENSHOT_DIR = join(tmpdir(), 'opencode', 'testimone-messages');

const VIEWPORTS = [
  { name: '360x800', width: 360, height: 800 },
  { name: '390x844', width: 390, height: 844 },
  { name: '768x1024', width: 768, height: 1024 },
  { name: '1440x900', width: 1440, height: 900 },
];
const THEMES = ['light', 'dark'];

const RECOVERY_CODE = VAULT_FORMAT.BASE32_ALPHABET[0].repeat(VAULT_FORMAT.RECOVERY_CHARS);

// Fixture binarie minime valide per il browser:
// 1x1 WebP lossless
const SAMPLE_WEBP = Uint8Array.from([
  0x52, 0x49, 0x46, 0x46, 0x1a, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50,
  0x56, 0x50, 0x38, 0x4c, 0x0d, 0x00, 0x00, 0x00, 0x2f, 0x00, 0x00, 0x00,
  0x10, 0x07, 0x10, 0x11, 0x11, 0x88, 0x88, 0xfe, 0x07, 0x00,
]);

// Ogg/Opus header minimo (OpusHead + OpusTags)
const SAMPLE_OPUS = Uint8Array.from([
  0x4f, 0x67, 0x67, 0x53, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
  0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x13,
  0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64, 0x01, 0x01, 0x38, 0x01, 0x80, 0xbb,
  0x00, 0x00, 0x00, 0x00, 0x00,
]);

// ISO BMFF ftyp isom (MP4 container header)
const SAMPLE_MP4 = Uint8Array.from([
  0x00, 0x00, 0x00, 0x14, 0x66, 0x74, 0x79, 0x70, 0x69, 0x73, 0x6f, 0x6d,
  0x00, 0x00, 0x02, 0x00, 0x69, 0x73, 0x6f, 0x6d,
]);

async function buildVaultFixture() {
  const vmk = new Uint8Array(32).fill(0x2a);
  const keyFile = await sealKeyFile(vmk, RECOVERY_CODE, 1, 1000);

  const opusSha = await sha256Hex(SAMPLE_OPUS);
  const mp4Sha = await sha256Hex(SAMPLE_MP4);
  const webpSha = await sha256Hex(SAMPLE_WEBP);
  const callSha = await sha256Hex(SAMPLE_OPUS);

  const opusChunk = await sealChunk(vmk, SAMPLE_OPUS, 1);
  const mp4Chunk = await sealChunk(vmk, SAMPLE_MP4, 1);
  const webpChunk = await sealChunk(vmk, SAMPLE_WEBP, 1);
  const callChunk = await sealChunk(vmk, SAMPLE_OPUS, 1);

  const messagesPayload = [
    {
      id: 'wa-1',
      kind: 'WHATSAPP',
      thread: 'Marco Rossi',
      sender: 'Marco Rossi',
      outgoing: false,
      sent_at: '2026-12-03T10:15:00.000Z',
      body: 'Conferma appuntamento alle 15',
      media: false,
    },
    {
      id: 'wa-2',
      kind: 'WHATSAPP',
      thread: 'Marco Rossi',
      sender: 'Marco Rossi',
      outgoing: false,
      sent_at: '2026-12-03T10:16:00.000Z',
      body: '',
      media: true,
      media_name: 'PTT-20261203-WA0001.opus',
      media_kind: 'audio',
      media_mime: 'audio/ogg',
      media_sha256: opusSha,
    },
    {
      id: 'wa-3',
      kind: 'WHATSAPP',
      thread: 'Marco Rossi',
      sender: 'Marco Rossi',
      outgoing: true,
      sent_at: '2026-12-03T10:17:00.000Z',
      body: 'Video sopralluogo',
      media: true,
      media_name: 'VID-20261203-WA0002.mp4',
      media_kind: 'video',
      media_mime: 'video/mp4',
      media_sha256: mp4Sha,
    },
    {
      id: 'wa-4',
      kind: 'WHATSAPP',
      thread: 'Marco Rossi',
      sender: 'Marco Rossi',
      outgoing: false,
      sent_at: '2026-12-03T10:18:00.000Z',
      body: 'Foto ricevuta',
      media: true,
      media_name: 'IMG-20261203-WA0003.webp',
      media_kind: 'image',
      media_mime: 'image/webp',
      media_sha256: webpSha,
    },
  ];
  const metaPlain = new TextEncoder().encode(JSON.stringify(messagesPayload));
  const metaChunk = await sealChunk(vmk, metaPlain, 1);

  const manifestDoc = {
    schema: 'shiftrecorder.backup.v1',
    files: [
      { id: 'a-call-1', kind: 'audio', path: 'audio/call-1.opus', sizeBytes: SAMPLE_OPUS.length, sha256: callSha, chunks: [callChunk.id] },
      { kind: 'metadata', path: 'messages.json', sizeBytes: metaPlain.length, chunks: [metaChunk.id] },
      { kind: 'media', path: 'media/wa-2-PTT-20261203-WA0001.opus', sizeBytes: SAMPLE_OPUS.length, sha256: opusSha, chunks: [opusChunk.id] },
      { kind: 'media', path: 'media/wa-3-VID-20261203-WA0002.mp4', sizeBytes: SAMPLE_MP4.length, sha256: mp4Sha, chunks: [mp4Chunk.id] },
      { kind: 'media', path: 'media/wa-4-IMG-20261203-WA0003.webp', sizeBytes: SAMPLE_WEBP.length, sha256: webpSha, chunks: [webpChunk.id] },
    ],
  };
  const manifestSealed = await sealChunk(vmk, new TextEncoder().encode(JSON.stringify(manifestDoc)), 1);

  const blobs = new Map([
    ['k-test-1', keyFile],
    ['m-' + manifestSealed.id, manifestSealed.blob],
    ['a-call-1', callChunk.blob],
    [callChunk.id, callChunk.blob],
    [metaChunk.id, metaChunk.blob],
    [opusChunk.id, opusChunk.blob],
    [mp4Chunk.id, mp4Chunk.blob],
    [webpChunk.id, webpChunk.blob],
  ]);

  const backupRows = [
    { id: 'k-test-1', kind: 'keyfile', path: 'backups/u1/k-test-1.bin', sha256: await sha256Hex(keyFile), creato: '2026-12-03T10:20:00Z', bytes: keyFile.length, sizeBytes: keyFile.length, stato: 'verified' },
    { id: 'm-' + manifestSealed.id, kind: 'manifest', path: 'backups/u1/m-' + manifestSealed.id + '.bin', sha256: await sha256Hex(manifestSealed.blob), creato: '2026-12-03T10:20:00Z', bytes: manifestSealed.blob.length, sizeBytes: manifestSealed.blob.length, stato: 'verified' },
    { id: 'a-call-1', kind: 'audio', path: 'audio/call-1.opus', contactName: 'Luca Bianchi', startedAtEpochMs: Date.parse('2026-12-03T09:00:00Z'), durationMs: 42000, bytes: callChunk.blob.length, sizeBytes: SAMPLE_OPUS.length, sha256: callSha, stato: 'verified' },
    { id: 'f-med-wa-2', kind: 'file', path: 'media/wa-2-PTT-20261203-WA0001.opus', bytes: opusChunk.blob.length, sizeBytes: SAMPLE_OPUS.length, sha256: opusSha, stato: 'verified' },
    { id: 'f-med-wa-3', kind: 'file', path: 'media/wa-3-VID-20261203-WA0002.mp4', bytes: mp4Chunk.blob.length, sizeBytes: SAMPLE_MP4.length, sha256: mp4Sha, stato: 'verified' },
    { id: 'f-med-wa-4', kind: 'file', path: 'media/wa-4-IMG-20261203-WA0003.webp', bytes: webpChunk.blob.length, sizeBytes: SAMPLE_WEBP.length, sha256: webpSha, stato: 'verified' },
  ];

  return { blobs, backupRows };
}

test.beforeAll(async () => {
  await mkdir(SCREENSHOT_DIR, { recursive: true });
});

for (const vp of VIEWPORTS) {
  for (const theme of THEMES) {
    test(`messages E2E ${vp.name} ${theme}: Chiamate/WhatsApp, filtri, playback, AA e screenshot`, async ({ page }) => {
      const { blobs, backupRows } = await buildVaultFixture();
      const consoleErrors = [];
      page.on('console', (msg) => {
        if (msg.type() === 'error') consoleErrors.push(msg.text());
      });
      page.on('pageerror', (err) => consoleErrors.push(String(err)));

      await page.addInitScript(() => {
        window.sessionStorage.setItem('testimone-session', 'e2e-owner-token');
      });

      await page.route('**/api/**', async (route) => {
        const url = new URL(route.request().url());
        const path = url.pathname;
        if (path === '/api/state' || path === '/api/my/state') {
          return route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
              ok: true,
              generatedAt: new Date().toISOString(),
              summary: { accountsTotal: 1, backupsTotal: backupRows.length, storageMb: 1.2, versionsTotal: 1, incidentsOpen: 0, authConfigured: true },
              sections: [
                { id: 'service', status: 'ok', source: 'mock', data: { state: 'operativo', authState: 'cablata' } },
              ],
            }),
          });
        }
        if (path === '/api/my/entitlements') {
          return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, plan: 'pro', status: 'active', credits: 100, catalog: [] }) });
        }
        if (path === '/api/retention/history') {
          return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, summary: {}, runs: [] }) });
        }
        if (path === '/api/my/backups') {
          return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, rows: backupRows }) });
        }
        const mBlob = /^\/api\/my\/backups\/([^/]+)\/blob$/.exec(path);
        if (mBlob) {
          const id = decodeURIComponent(mBlob[1]);
          const data = blobs.get(id);
          if (!data) return route.fulfill({ status: 404, body: 'not found' });
          return route.fulfill({
            status: 200,
            contentType: 'application/octet-stream',
            body: Buffer.from(data),
          });
        }
        return route.fulfill({ status: 404, body: '{}' });
      });

      await page.setViewportSize({ width: vp.width, height: vp.height });
      await page.goto(`${BASE_URL}/?tab=messaggi&theme=${theme}`, { waitUntil: 'domcontentloaded' });
      await page.waitForSelector('[data-msg-root]');

      // 1. Verifica stato locked esplicito + screenshot locked
      await expect(page.locator('#sections')).not.toContainText('sezione non presente nello snapshot');
      await expect(page.locator('[data-vault-unlock-btn]')).toBeVisible();
      await expect(page.locator('[data-vault-unlock-btn]')).toContainText('Sblocca il vault');
      await expect(page.locator('[data-msg-channel="calls"]')).toHaveAttribute('aria-selected', 'true');
      await page.screenshot({
        path: join(SCREENSHOT_DIR, `messages-${vp.name}-${theme}-locked.png`),
        fullPage: true,
      });

      // Sblocco vault in RAM
      await page.fill('input[name="recoveryCode"]', RECOVERY_CODE);
      await page.click('[data-vault-unlock-btn]');
      await expect(page.locator('[data-vault-lock]')).toBeVisible();

      // 2. Playback audio chiamata originale + screenshot calls
      await page.click('[data-msg-play="a-call-1"]');
      const callAudio = page.locator('[data-msg-player="a-call-1"] audio');
      await expect(callAudio).toBeVisible();
      await expect(callAudio).toHaveAttribute('src', /^blob:/);
      await page.screenshot({
        path: join(SCREENSHOT_DIR, `messages-${vp.name}-${theme}-calls.png`),
        fullPage: true,
      });
      await page.click('[data-msg-close="a-call-1"]');

      // 3. Passa a WhatsApp e verifica tutti i filtri
      await page.click('[data-msg-channel="whatsapp"]');
      await expect(page.locator('[data-msg-channel="whatsapp"]')).toHaveAttribute('aria-selected', 'true');
      await page.screenshot({
        path: join(SCREENSHOT_DIR, `messages-${vp.name}-${theme}-whatsapp.png`),
        fullPage: true,
      });

      // Filtro Testo
      await page.click('[data-msg-filter="text"]');
      await expect(page.locator('[data-msg-row="wa-1"]')).toContainText('Conferma appuntamento alle 15');

      // Filtro Audio (OPUS) + playback
      await page.click('[data-msg-filter="audio"]');
      await page.click('[data-msg-play="wa-2"]');
      const waAudio = page.locator('[data-msg-player="wa-2"] audio');
      await expect(waAudio).toBeVisible();
      await expect(waAudio).toHaveAttribute('src', /^blob:/);

      // Filtro Video (MP4) + playback
      await page.click('[data-msg-filter="video"]');
      await page.click('[data-msg-play="wa-3"]');
      const waVideo = page.locator('[data-msg-player="wa-3"] video');
      await expect(waVideo).toBeVisible();
      await expect(waVideo).toHaveAttribute('src', /^blob:/);

      // Filtro Immagini (WebP) + render
      await page.click('[data-msg-filter="image"]');
      await page.click('[data-msg-play="wa-4"]');
      const waImg = page.locator('[data-msg-player="wa-4"] img');
      await expect(waImg).toBeVisible();
      await expect(waImg).toHaveAttribute('src', /^blob:/);

      // Filtro Documenti -> stato vuoto esplicito
      await page.click('[data-msg-filter="document"]');
      await expect(page.locator('[data-msg-empty]')).toContainText('nessun documento importato');

      // Ritorna su Tutti per la misura di contrasto, tap e layout completo
      await page.click('[data-msg-filter="all"]');

      // 3b. Verifica navigazione tra tab e ritorno su Messaggi (no "sezione non presente")
      await page.click('[data-tab="panoramica"]');
      await page.click('[data-tab="messaggi"]');
      await expect(page.locator('#sections')).not.toContainText('sezione non presente nello snapshot');
      await expect(page.locator('[data-msg-root]')).toBeVisible();

      // 4. Layout: 0 overflow orizzontale
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
      expect(overflow, `overflow orizzontale su ${vp.name} ${theme}`).toBe(false);

      // 5. Target touch >= 44px su tutti i controlli visibili nella tab Messaggi
      const smallTargets = await page.evaluate(() => {
        const els = [...document.querySelectorAll('[data-msg-root] button, [data-msg-root] input, [data-msg-root] a')];
        return els
          .filter((el) => {
            const r = el.getBoundingClientRect();
            return r.width > 0 && r.height > 0 && el.offsetParent !== null;
          })
          .filter((el) => el.getBoundingClientRect().height < 44 || el.getBoundingClientRect().width < 44)
          .map((el) => ({
            tag: el.tagName,
            text: (el.textContent || '').trim().slice(0, 30),
            w: Math.round(el.getBoundingClientRect().width),
            h: Math.round(el.getBoundingClientRect().height),
          }));
      });
      expect(smallTargets, `target < 44px su ${vp.name} ${theme}`).toEqual([]);

      // 6. Nessun elemento flottante (fixed/sticky) fuori header (.top), footer (.foot) o modali ([role="dialog"])
      const rogueFloating = await page.evaluate(() => {
        const all = [...document.querySelectorAll('*')];
        return all
          .filter((el) => {
            const st = getComputedStyle(el);
            if (st.position !== 'fixed' && st.position !== 'sticky') return false;
            if (st.display === 'none' || st.visibility === 'hidden') return false;
            if (el.closest('header.top, footer.foot, [role="dialog"], .menu-panel')) return false;
            const r = el.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          })
          .map((el) => ({ tag: el.tagName, cls: el.className, pos: getComputedStyle(el).position }));
      });
      expect(rogueFloating, `elementi flottanti non ammessi su ${vp.name} ${theme}`).toEqual([]);

      // 7. Contrasto WCAG AA (>= 4.5 testo normale, >= 3.0 testo grande >= 18.66px bold o >= 24px)
      const lowContrast = await page.evaluate(() => {
        function parseRgba(str) {
          const m = /rgba?\(\s*([\d.]+)\s*,\s*([\d.]+)\s*,\s*([\d.]+)(?:\s*,\s*([\d.]+))?\s*\)/.exec(str || '');
          if (!m) return { r: 0, g: 0, b: 0, a: 0 };
          return {
            r: Number(m[1]),
            g: Number(m[2]),
            b: Number(m[3]),
            a: m[4] === undefined ? 1 : Number(m[4]),
          };
        }
        function composite(fg, bg) {
          const a = fg.a + bg.a * (1 - fg.a);
          if (a === 0) return { r: 0, g: 0, b: 0, a: 0 };
          return {
            r: (fg.r * fg.a + bg.r * bg.a * (1 - fg.a)) / a,
            g: (fg.g * fg.a + bg.g * bg.a * (1 - fg.a)) / a,
            b: (fg.b * fg.a + bg.b * bg.a * (1 - fg.a)) / a,
            a,
          };
        }
        function effectiveBg(el) {
          let cur = el;
          const layers = [];
          while (cur && cur.nodeType === 1) {
            const bg = parseRgba(getComputedStyle(cur).backgroundColor);
            if (bg.a > 0) layers.push(bg);
            cur = cur.parentElement;
          }
          let acc = { r: 255, g: 255, b: 255, a: 1 };
          for (let i = layers.length - 1; i >= 0; i--) {
            acc = composite(layers[i], acc);
          }
          return acc;
        }
        function lum(c) {
          const ch = [c.r, c.g, c.b].map((v) => {
            const s = v / 255;
            return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
          });
          return 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2];
        }
        function ratio(c1, c2) {
          const l1 = lum(c1);
          const l2 = lum(c2);
          return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
        }

        const root = document.querySelector('#sec-messagesHub') || document.querySelector('[data-msg-root]');
        if (!root) return [];
        const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
        const failures = [];
        let node;
        while ((node = walker.nextNode())) {
          const text = (node.nodeValue || '').trim();
          if (!text) continue;
          const el = node.parentElement;
          if (!el) continue;
          const r = el.getBoundingClientRect();
          if (r.width === 0 || r.height === 0) continue;
          const st = getComputedStyle(el);
          if (st.display === 'none' || st.visibility === 'hidden') continue;
          const fg = parseRgba(st.color);
          const bg = effectiveBg(el);
          const cr = ratio(fg, bg);
          const fs = parseFloat(st.fontSize) || 13;
          const fw = parseInt(st.fontWeight, 10) || 400;
          const isLarge = fs >= 24 || (fs >= 18.66 && fw >= 700);
          const minRequired = isLarge ? 3.0 : 4.5;
          if (cr < minRequired) {
            failures.push({
              text: text.slice(0, 30),
              ratio: Math.round(cr * 100) / 100,
              min: minRequired,
              color: st.color,
              bg: `rgb(${Math.round(bg.r)},${Math.round(bg.g)},${Math.round(bg.b)})`,
            });
          }
        }
        return failures;
      });
      expect(lowContrast, `contrasto < WCAG AA su ${vp.name} ${theme}`).toEqual([]);
      expect(consoleErrors, `errori console su ${vp.name} ${theme}`).toEqual([]);
    });
  }
}
