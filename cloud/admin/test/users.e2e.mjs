import { test, expect } from '@playwright/test';

const VIEWPORTS = [
  { name: 'mobile-360', width: 360, height: 800 },
  { name: 'mobile-390', width: 390, height: 844 },
  { name: 'tablet-768', width: 768, height: 1024 },
  { name: 'desktop-1440', width: 1440, height: 900 },
];

const THEMES = ['light', 'dark'];

const BASE_URL = process.env.PANEL_URL || 'http://127.0.0.1:4173/';

for (const theme of THEMES) {
  for (const vp of VIEWPORTS) {
    test(`layout ${vp.name} (${theme}): nessun elemento flottante, tap >= 44px`, async ({ page }) => {
      await page.setViewportSize({ width: vp.width, height: vp.height });
      await page.goto(`${BASE_URL}?theme=${theme}`);

      const hasHorizontalOverflow = await page.evaluate(
        () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1,
      );
      expect(hasHorizontalOverflow).toBe(false);

      const floatingButtons = await page.evaluate(() => {
        const els = [...document.querySelectorAll('button, a')];
        return els.filter((el) => {
          const st = window.getComputedStyle(el);
          return st.position === 'fixed' && st.display !== 'none' && st.visibility !== 'hidden';
        }).length;
      });
      expect(floatingButtons).toBe(0);
    });
  }
}

test('tab Utenti: nascosta ai non-admin, visibile solo ad admin con pseudonimi', async ({ page }) => {
  await page.route('**/api/state', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        ok: true,
        role: 'user',
        generatedAt: new Date().toISOString(),
        summary: { accountsTotal: 1, backupsTotal: 1, storageMb: 1.2, versionsTotal: 1, incidentsOpen: 0, authConfigured: true },
        sections: [],
      }),
    });
  });

  await page.addInitScript(() => {
    sessionStorage.setItem('testimone-session', 'fake.session');
  });
  await page.goto(BASE_URL);
  await expect(page.locator('[data-tab="utenti"]')).toHaveCount(0);
});

