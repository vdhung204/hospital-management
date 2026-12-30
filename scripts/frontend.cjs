const webOrigin = process.env.HOSPITAL_CORS_ORIGINS || 'http://localhost:5173';
// UI isolation tests. Real API and login flows run in portal, cashier and reception.
const { chromium } = require('playwright-core');
const assert = require('node:assert/strict');
const base = webOrigin;
const reception = ['/reception/patients', '/reception/appointments', '/reception/billing'];
const pharmacy = ['/pharmacy', '/inventory', '/inventory/inbound'];
const worklist = '/technician/worklist';
const admin = ['/admin/services', '/admin/staffs', '/admin/departments', '/admin/auditlogs', '/admin/history/encounters'];
const scenarios = [
  ['ADMIN', [...reception, ...pharmacy, worklist, ...admin], '/doctor/queue'],
  ['DOCTOR', ['/doctor/queue', worklist], '/pharmacy'],
  ['TECHNICIAN', [worklist], '/reception/billing'],
  ['RECEPTIONIST', reception, '/inventory'],
  ['PHARMACIST', pharmacy, '/admin/services'],
];

(async () => {
  const browser = await chromium.launch({ channel: 'chrome', headless: true });
  const errors = [];
  async function session(role) {
    const page = await browser.newPage();
    page.setDefaultTimeout(8000);
    page.on('pageerror', e => errors.push(e.message));
    await page.addInitScript(role => {
      localStorage.setItem('accessToken', 'test-only');
      localStorage.setItem('user', role ? JSON.stringify({
        username: 'demo', fullName: 'Demo', roles: [role === 'DOCTOR' ? role : 'ROLE_' + role]
      }) : '{invalid');
    }, role);
    await page.route('https://fonts.**/*', route => route.abort());
    await page.route('**/api/**', route => {
      const url = route.request().url();
      if (url.endsWith('/portal/encounters/42')) {
        return route.fulfill({ json: {
          id: 42, visitDate: '2026-12-30', prescriptions: [
            { id: 31, status: 'CANCELLED', items: [{ id: 1, drugName: 'Demo A' }] },
            { id: 32, status: 'ACTIVE', items: [{ id: 2, drugName: 'Demo B' }] }
          ]
        } });
      }
      if (url.endsWith('/portal/encounters')) {
        return route.fulfill({ status: 500, json: { message: 'INTERNAL_DETAIL' } });
      }
      return route.fulfill({ json: url.endsWith('/stats') ?
        { totalRevenueToday: 0, insuranceRevenueToday: 0 } : [] });
    });
    return page;
  }
  try {
    for (const [role, expected, denied] of scenarios) {
      const page = await session(role);
      await page.goto(base + denied);
      await page.waitForURL('**/dashboard');
      const nav = page.locator('aside nav');
      await nav.waitFor();
      const links = () => nav.locator('a').evaluateAll(nodes => nodes.map(a => a.pathname));
      const visible = new Set(await links());
      for (const group of await nav.locator('button[aria-expanded]').all()) {
        await group.click();
        for (const link of await links()) visible.add(link);
      }
      assert.deepEqual([...visible].sort(), ['/dashboard', ...expected].sort(), role);
      if (role === 'PHARMACIST') {
        await page.setViewportSize({ width: 390, height: 844 });
        await page.goto(base + '/inventorys');
        await page.waitForURL('**/inventory');
        const toggle = page.getByRole('button', { name: 'Mở menu' });
        await toggle.click();
        await nav.locator('a[href="/inventory/inbound"]').click();
        await page.waitForURL('**/inventory/inbound');
        await page.waitForSelector('[aria-label="Mở menu"][aria-expanded="false"]');
      }
      await page.close();
    }
    const patient = await session('PATIENT');
    await patient.goto(base + '/dashboard');
    await patient.waitForURL('**/portal/dashboard');
    await patient.goto(base + '/portal');
    await patient.waitForURL('**/portal/dashboard');
    await patient.goto(base + '/portal/history');
    const alert = await patient.getByRole('alert').first().innerText();
    assert.match(alert, /Không tải được lịch sử khám/);
    assert.doesNotMatch(alert, /INTERNAL_DETAIL/);
    await patient.goto(base + '/portal/history/42');
    await patient.getByText('Đơn #31 · Đã hủy').waitFor();
    await patient.getByText('Demo B', { exact: false }).waitFor();
    assert.equal(await patient.locator('caption').count(), 2);
    const invalid = await session(null);
    await invalid.goto(base + '/dashboard');
    await invalid.waitForURL('**/login');
    assert.deepEqual(errors, []);
    console.log('PASS frontend: 6 roles, blocked routes, mobile inventory, history 500, invalid session');
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
