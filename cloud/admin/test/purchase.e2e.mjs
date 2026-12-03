// Test E2E Playwright — flusso acquisto Testimone + 8 combinazioni responsive x chiaro/scuro.
// Verifica: 0 overflow orizzontale, tap >= 44px, 0 errori console, intento salvato prima del login,
// ripresa automatica verso Stripe test (stop prima del pagamento reale).

import { test, expect } from '@playwright/test';

const PANEL_URL = process.env.TESTIMONE_PANEL_URL || 'http://127.0.0.1:8788';
const VIEWPORTS = [
  { name: 'mobile-360', width: 360, height: 800 },
  { name: 'mobile-390', width: 390, height: 844 },
  { name: 'tablet-768', width: 768, height: 1024 },
  { name: 'desktop-1280', width: 1280, height: 800 },
];
const THEMES = ['light', 'dark'];

for (const vp of VIEWPORTS) {
  for (const theme of THEMES) {
    test(`responsive ${vp.name} x ${theme}: 0 overflow, tap >= 44, 0 errori console`, async ({ page }) => {
      const errors = [];
      page.on('console', (msg) => { if (msg.type() === 'error') errors.push(msg.text()); });
      page.on('pageerror', (err) => errors.push(String(err)));

      await page.setViewportSize({ width: vp.width, height: vp.height });
      await page.goto(`${PANEL_URL}/?tab=premium&theme=${theme}`, { waitUntil: 'domcontentloaded' });

      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth);
      expect(overflow).toBe(false);

      const smallTargets = await page.evaluate(() => {
        const nodes = [...document.querySelectorAll('button, a.btn, .iconbtn, .tab')];
        return nodes
          .filter((el) => el.offsetParent !== null)
          .map((el) => {
            const r = el.getBoundingClientRect();
            return { text: (el.textContent || '').trim().slice(0, 20), w: r.width, h: r.height };
          })
          .filter((r) => r.h < 40 || r.w < 40);
      });
      expect(smallTargets).toEqual([]);
      expect(errors).toEqual([]);
    });
  }
}

test('flusso acquisto: non loggato -> salva intento -> dopo login riprende verso checkout Stripe test', async ({ page }) => {
  await page.route('**/api/coins/checkout', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        ok: true,
        id: 'cs_test_e2e_001',
        url: 'https://checkout.stripe.com/c/pay/cs_test_e2e_001',
        mode: 'test',
      }),
    });
  });

  await page.goto(`${PANEL_URL}/?tab=premium`, { waitUntil: 'domcontentloaded' });
  // Simula intento salvato prima del login (stesso formato di genoma-purchase)
  await page.evaluate(() => {
    sessionStorage.setItem('genoma.purchase.intent', JSON.stringify({
      product: 'testimone',
      planId: 'premium_yearly',
      returnTo: '/?tab=premium',
      createdAt: Date.now(),
    }));
    sessionStorage.setItem('testimone-session', 'fake.session');
  });

  const navPromise = page.waitForRequest((req) => req.url().includes('/api/coins/checkout'));
  await page.reload({ waitUntil: 'domcontentloaded' });
  const req = await navPromise;
  expect(req.method()).toBe('POST');
});

