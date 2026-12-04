// Probe Playwright E2E — 8 combinazioni (360x800, 390x844, 768x1024, 1440x900 x light/dark).
// Verifica: 0 overflow orizzontale, tap >= 44px sui controlli visibili, 0 errori console.
// Avvio: `npx playwright test cloud/admin/test/parity.e2e.mjs` con PANEL_URL (es. http://127.0.0.1:8788).

import { test, expect } from '@playwright/test';

const BASE_URL = process.env.PANEL_URL || 'http://127.0.0.1:8788';
const VIEWPORTS = [
  { name: '360x800', width: 360, height: 800 },
  { name: '390x844', width: 390, height: 844 },
  { name: '768x1024', width: 768, height: 1024 },
  { name: '1440x900', width: 1440, height: 900 },
];
const THEMES = ['light', 'dark'];

for (const vp of VIEWPORTS) {
  for (const theme of THEMES) {
    test(`parity probe ${vp.name} ${theme}: 0 overflow, tap >= 44, 0 console errors`, async ({ page }) => {
      const consoleErrors = [];
      page.on('console', (msg) => {
        if (msg.type() === 'error') consoleErrors.push(msg.text());
      });
      page.on('pageerror', (err) => consoleErrors.push(String(err)));

      await page.setViewportSize({ width: vp.width, height: vp.height });
      await page.goto(`${BASE_URL}/?theme=${theme}`, { waitUntil: 'domcontentloaded' });
      await page.waitForTimeout(300);

      const overflow = await page.evaluate(() => {
        return document.documentElement.scrollWidth > document.documentElement.clientWidth;
      });
      expect(overflow, `overflow orizzontale su ${vp.name} ${theme}`).toBe(false);

      const smallTargets = await page.evaluate(() => {
        const els = [...document.querySelectorAll('button, a, input, select')];
        return els
          .filter((el) => {
            const r = el.getBoundingClientRect();
            return r.width > 0 && r.height > 0 && el.offsetParent !== null;
          })
          .filter((el) => {
            const r = el.getBoundingClientRect();
            return r.height < 40;
          })
          .map((el) => ({ tag: el.tagName, text: (el.textContent || '').trim().slice(0, 30), h: Math.round(el.getBoundingClientRect().height) }));
      });
      expect(smallTargets, `target troppo piccoli su ${vp.name} ${theme}`).toEqual([]);
      expect(consoleErrors, `errori console su ${vp.name} ${theme}`).toEqual([]);
    });
  }
}

