const webOrigin = process.env.HOSPITAL_CORS_ORIGINS || 'http://localhost:5173';
const apiOrigin = process.env.VITE_API_BASE_URL || 'http://localhost:8080/api';
const {chromium}=require('playwright-core'), assert=require('node:assert/strict');
(async()=>{
const b=await chromium.launch({channel:'chrome',headless:true});
try{
const base=webOrigin, api=apiOrigin;
const a=await b.newPage(), c=await b.newPage();
for(const page of [a,c]) {page.setDefaultTimeout(12000);page.on('pageerror',e=>console.log('UI ERROR',e.message))}
const username='test'+Date.now(),pw='patient-sample-237',next=pw+'next';
const res=await a.request.post(api+'/auth/register/patient',{data:{username,password:pw,phone:'09'+Date.now().toString().slice(-8),fullName:'Demo Patient'}});
assert.equal(res.status(),200);console.log('PASS register');
async function login(page,p,status=200){
await page.goto(base+'/login');
await page.locator('form input').first().fill(username);
await page.locator('form input').nth(1).fill(p);
let r=page.waitForResponse(r=>r.url().endsWith('/auth/login')&&r.request().method()==='POST');
await page.locator('form button[type=submit]').click();assert.equal((await r).status(),status);
if(status===200) await page.waitForURL('**/portal/dashboard');
else {await page.waitForSelector('.Toastify__toast--error');assert.ok(page.url().endsWith('/login'))}
}
await login(a,pw);await login(c,pw); console.log('PASS two logins');
await a.goto(base+'/portal/profile');
await a.getByRole('button',{name:/Đổi mật khẩu/i}).click();
let inputs=a.locator('form input[type=password]');
for(const [i,p] of [pw,next,next].entries())await inputs.nth(i).fill(p);
await a.getByRole('button',{name:'Xác nhận đổi'}).click();
await a.waitForURL('**/login'); assert.equal(await a.evaluate(()=>localStorage.getItem('accessToken')),null);
console.log('PASS password change and logout A');
const old=c.waitForResponse(r=>r.url().endsWith('/auth/me')&&r.status()===401);
await c.goto(base+'/portal/profile');await old;await c.waitForURL('**/login');assert.equal(await c.evaluate(()=>localStorage.getItem('accessToken')),null);
console.log('PASS stale JWT logout B');
await login(a,next); console.log('PASS new password');
for(let i=0;i<5;i++)await login(c,'invalid',401);
await login(c,next,401); console.log('PASS 5 failures and lockout');
const check=async(path)=>a.evaluate(async url=>(await fetch(url,{headers:{Authorization:'Bearer '+localStorage.accessToken}})).status,api+path);
assert.equal(await check('/portal/encounters'),200,'Active session should survive temporary lock');
const denied=await check('/staffs'); console.log('GET /api/staffs as patient:',denied);
assert.equal(denied,403);console.log('PASS 403 and active session during lock');
}finally{await b.close()}
})().catch(e=>{console.error(e.message);process.exitCode=1})
