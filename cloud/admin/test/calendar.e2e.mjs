// E2E CALENDARIO (direttiva 2026-12-04) — 8 combinazioni (360/390/768/1440 x light/dark).
// Verifica la navigazione da tastiera (ARIA grid), il dettaglio giorno e il ritorno del focus.
// Avvio: `npx playwright test cloud/admin/test/calendar.e2e.mjs` con PANEL_URL.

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
    test(`calendar E2E ${vp.name} ${theme}: roving tabindex, frecce, Enter/Escape, focus`, async ({ page }) => {
      const consoleErrors = [];
      page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text()); });
      page.on('pageerror', (e) => consoleErrors.push(String(e)));

      await page.addInitScript(() => window.sessionStorage.setItem('testimone-session', 'e2e-owner-token'));
      await page.route('**/api/**', async (route) => {
        const p = new URL(route.request().url()).pathname;
        if (p === '/api/state' || p === '/api/my/state') {
          const iso = new Date().toISOString();
          return route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
              ok: true,
              generatedAt: iso,
              summary: { accountsTotal: 1, backupsTotal: 1, storageMb: 1, versionsTotal: 1, incidentsOpen: 0, authConfigured: true },
              sections: [
                { id: 'tracking', status: 'ok', source: 'mock', data: { rows: [{ day: '2026-12-04', calls: 1, minutes: 30, messages: 2, media: 1 }], generatedAt: iso } },
                { id: 'backups', status: 'ok', source: 'mock', data: { rows: [{ id: 'b1', creato: '2026-12-04T10:00:00Z', bytes: 100, stato: 'verified' }], generatedAt: iso } },
                { id: 'service', status: 'ok', source: 'mock', data: { state: 'operativo', authState: 'cablata' } },
              ],
            }),
          });
        }
        if (p === '/api/my/entitlements') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, plan: 'pro', status: 'active', credits: 10, catalog: [] }) });
        if (p === '/api/retention/history') return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true, summary: {}, runs: [] }) });
        return route.fulfill({ status: 404, body: '{}' });
      });

      await page.setViewportSize({ width: vp.width, height: vp.height });
      await page.goto(`${BASE_URL}/?theme=${theme}`, { waitUntil: 'domcontentloaded' });
      await page.waitForSelector('[data-cal-day]');

      // 1. Roving tabindex: esattamente UNA cella raggiungibile con Tab.
      const focusable = await page.locator('[data-cal-day][tabindex="0"]').count();
      expect(focusable, `una sola cella con tabindex=0 su ${vp.name} ${theme}`).toBe(1);
      // 2. aria-selected presente su ogni cella (ARIA grid).
      const allSelectedAttr = await page.evaluate(() => {
        const cells = [...document.querySelectorAll('[data-cal-day]')];
        return cells.every((c) => c.hasAttribute('aria-selected'));
      });
      expect(allSelectedAttr, `aria-selected su ogni cella su ${vp.name} ${theme}`).toBe(true);

      // 3. Frecce: il focus si sposta di un giorno e resta dentro il mese.
      await page.locator('[data-cal-day][tabindex="0"]').focus();
      const before = await page.evaluate(() => document.activeElement.getAttribute('data-cal-day'));
      await page.keyboard.press('ArrowRight');
      const after = await page.evaluate(() => document.activeElement.getAttribute('data-cal-day'));
      expect(after, `ArrowRight sposta il focus su ${vp.name} ${theme}`).not.toBe(before);
      expect(after, `ArrowRight resta una cella della griglia su ${vp.name} ${theme}`).toBeTruthy();

      // 4. Enter apre il dettaglio giorno con dialog modale.
      await page.keyboard.press('Enter');
      await expect(page.locator('[data-cal-dialog].is-open')).toBeVisible();
      await expect(page.locator('[data-cal-dialog]')).toHaveAttribute('aria-modal', 'true');

      // 5. Escape chiude e restituisce il focus a una cella giorno.
      await page.keyboard.press('Escape');
      await expect(page.locator('[data-cal-dialog].is-open')).toHaveCount(0);
      const focusBack = await page.evaluate(() => !!(document.activeElement && document.activeElement.matches('[data-cal-day]')));
      expect(focusBack, `focus restituito al giorno dopo Escape su ${vp.name} ${theme}`).toBe(true);

      // 6. 0 overflow orizzontale e 0 errori console.
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
      expect(overflow, `overflow orizzontale su ${vp.name} ${theme}`).toBe(false);
      expect(consoleErrors, `errori console su ${vp.name} ${theme}`).toEqual([]);
    });
  }
}
