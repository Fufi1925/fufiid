const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
(async () => {
 const browser = await chromium.launch({executablePath: process.env.CHROMIUM_PATH || undefined});
 try {
 const ctx = await browser.newContext();
 const page = await ctx.newPage();
 page.setDefaultTimeout(7500);
 page.on('pageerror', console.error);
 const cdp = await ctx.newCDPSession(page);
 await cdp.send('WebAuthn.enable');
 const {authenticatorId} = await cdp.send('WebAuthn.addVirtualAuthenticator', {options:{
  protocol:'ctap2',transport:'internal',hasResidentKey:true,hasUserVerification:true,isUserVerified:true,automaticPresenceSimulation:true,
 }});
 const name = 'browser-' + crypto.randomBytes(4).toString('hex');
 const password = crypto.randomBytes(30).toString('base64url');
 await page.goto('http://localhost:3000/accounts/signup/');
 await page.getByRole('button',{name:'Helle Ansicht'}).click();
 await page.reload();
 assert.equal(await page.locator('html').getAttribute('data-theme'),'light');
 await page.getByRole('button',{name:'Helle Ansicht'}).click();
 await page.locator('#id_email').fill(name+'@example.test');
 await page.locator('#id_username').fill(name);
 await page.locator('#id_password1').fill(password);
 await page.locator('#id_password2').fill(password);
 await page.locator('form button[type=submit]').click();
 await page.getByText('Hallo, '+name).waitFor();
 console.log('Registration and password session passed');
 await page.goto('http://127.0.0.1:3100/login');
 await page.locator('button[name=allow]').click();
 await page.locator('#note').fill('Browser persistence test');
 await page.getByRole('button',{name:'Speichern',exact:true}).click();
 await page.waitForURL('http://127.0.0.1:3100/');
 assert.equal(await page.locator('#note').inputValue(),'Browser persistence test');
 await page.getByRole('button',{name:/Aus Textspeicher/}).click();
 await page.goto('http://127.0.0.1:3100/login');
 await page.locator('button[name=allow]').click();
 await page.locator('#note').waitFor();
 assert.equal(await page.locator('#note').inputValue(),'Browser persistence test');
 console.log('Separate OIDC client, SSO, persistence and reconnect passed');
 await page.goto('http://localhost:3000/accounts/2fa/webauthn/add/');
 if (page.url().includes('reauthenticate')) {
  await page.locator('input[type=password]').fill(password);
  await page.locator('form button[type=submit]').click();
 }
 await page.locator('#id_name').fill('Chromium test key');
 await page.locator('#id_passwordless').check();
 await page.locator('#mfa_webauthn_add').click();
 await page.waitForURL('**/recovery-codes/');
 const recoveryCode = (await page.locator('#recovery_codes').inputValue()).trim().split(/\s+/)[0];
 assert.ok(recoveryCode);
 await page.goto('http://localhost:3000/accounts/2fa/webauthn/');
 await page.getByText('Chromium test key').first().waitFor();
 const credentials = await cdp.send('WebAuthn.getCredentials',{authenticatorId});
 assert.equal(credentials.credentials.length,1);
 await page.goto('http://localhost:3000/accounts/logout/');
 await page.locator('form button[type=submit]').click();
 await page.goto('http://localhost:3000/accounts/login/');
 await page.locator('#passkey_login').click();
 await page.getByText('Hallo, '+name).waitFor();
 await page.goto('http://localhost:3000/accounts/logout/');
 await page.locator('form button[type=submit]').click();
 await page.goto('http://localhost:3000/accounts/login/');
 await page.locator('#id_login').fill(name);
 await page.locator('#id_password').fill(password);
 await page.locator('form button[type=submit]').first().click();
 await page.locator('#id_code').fill(recoveryCode);
 await page.locator('form:has(#id_code) button[type=submit]').click();
 await page.getByText('Hallo, '+name).waitFor();
 console.log('Password plus recovery code and persistent theme passed');
 console.log('Virtual CTAP2 passkey enrollment and passwordless login passed');
 } finally {await browser.close();}
})().catch(err=>{console.error(err);process.exit(1)});
