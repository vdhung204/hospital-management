const webOrigin = process.env.HOSPITAL_CORS_ORIGINS || 'http://localhost:5173';
const apiOrigin = process.env.VITE_API_BASE_URL || 'http://localhost:8080/api';
const { chromium } = require('playwright-core');
const assert = require('node:assert/strict');

(async () => {
  const browser = await chromium.launch({ channel: 'chrome', headless: true });
  try {
    const base = webOrigin;
    const page = await browser.newPage({timeZone: 'Asia/Ho_Chi_Minh'});
    page.setDefaultTimeout(10000);
    page.on('pageerror', e => console.error(e.message));
    const tomorrow = new Intl.DateTimeFormat('sv-SE', {timeZone:'Asia/Ho_Chi_Minh'})
        .format(new Date(Date.now() + 86400000));
    async function login(username, password, target) {
      await page.goto(base + '/login');
      await page.locator('form input').first().fill(username);
      await page.locator('form input').nth(1).fill(password);
      await page.locator('form button[type=submit]').click();
      await page.waitForURL('**/' + target);
    }
    const reg = await page.request.post(apiOrigin+'/auth/register/patient', {
      data:{username:'booking_test', password:'Demo-Booking-Test-26', fullName:'Portal Test', phone:'0900000726'}
    });
    assert.equal(reg.status(),200);
    await login('booking_test','Demo-Booking-Test-26','portal/dashboard');
    await page.goto(base+'/portal/booking');
    await page.getByText('Test OPD',{exact:true}).first().click();
    await page.getByText('Doctor 26',{exact:true}).click();
    await page.getByRole('button',{name:'Tiếp tục'}).click();
    await page.locator('input[type=date]').fill(tomorrow);
    await page.getByRole('button',{name:'09:00'}).click();
    await page.getByRole('button',{name:'Tiếp tục'}).click();
    const saved = page.waitForResponse(r=>r.url().endsWith('/portal/appointments') && r.request().method()==='POST');
    await page.getByRole('button',{name:'Xác nhận Đặt lịch'}).click();
    assert.equal((await saved).status(),200);
    console.log('PASS patient booking via portal');
    await page.waitForURL('**/portal/dashboard');
    await page.evaluate(()=>localStorage.clear());
    await login('cashier_test','test-receptionist-25','dashboard');
    await page.goto(base+'/reception/appointments');
    const admitted = page.waitForResponse(r=>r.url().endsWith('/26/check-in') && r.request().method()==='POST');
    const checkInDialog = page.waitForEvent('dialog').then(dialog => dialog.accept());
    await page.getByRole('button',{name:'Tiếp đón',exact:true}).click();
    await checkInDialog;
    assert.equal((await admitted).status(),200);
    const slip=await page.locator('[role=dialog] svg').screenshot();
    await page.getByRole('button',{name:'Đóng',exact:true}).click();
    console.log('PASS reception check-in');
    await page.getByRole('button',{name:'Đặt lịch mới'}).click();
    const form=page.locator('form').filter({hasText:'Lưu lịch hẹn'});
    await form.locator('select').nth(0).selectOption('25');
    await form.locator('select').nth(1).selectOption('26');
    await form.locator('select').nth(2).selectOption('26');
    await form.locator('input[type=date]').fill(tomorrow);
    await form.getByRole('button',{name:'09:30'}).click();
    assert.equal(await form.getByRole('button',{name:'09:00'}).count(),0);
    const submitted=page.waitForResponse(r=>r.url().endsWith('/api/appointments') && r.request().method()==='POST');
    const switchDay = page.waitForEvent('dialog').then(dialog => dialog.accept());
    const refreshed = page.waitForResponse(r => r.request().method() === 'GET'
        && r.url().includes('/api/appointments?') && r.url().includes(tomorrow));
    await form.getByRole('button',{name:'Lưu lịch hẹn'}).click();
    const result = await submitted;
    assert.equal(result.status(),200);
    const created = await result.json();
    await switchDay;
    const list = await refreshed;
    assert.equal(list.status(),200);
    assert.ok((await list.json()).some(item => item.id === created.id));
    console.log('PASS receptionist booking and exclusion of occupied time');
    await page.goto(base+'/reception/billing');
    const qr=page.waitForResponse(r=>r.url().includes('/billing/encounters?encounterId='));
    await page.locator('input[type=file]').setInputFiles({name:'ticket.png',mimeType:'image/png',buffer:slip});
    assert.equal((await qr).status(),200);
    assert.equal((await (await qr).json()).items.length,0);
    console.log('PASS QR round trip, waiting encounter excluded');
  } finally { await browser.close(); }
})().catch(e=>{console.error(e.message);process.exitCode=1;});
