// runs the real page with hook.js in chromium, with a stand-in for the android side. only ever sends an empty login
const { chromium } = require('playwright'), { execFile } = require('child_process'), run = require('util').promisify(execFile), fs = require('fs'), os = require('os'), path = require('path');
const hook = '<script>' + fs.readFileSync(path.join(__dirname, '../assets/hook.js')) + '</script>', out = process.argv[2];
async function ask(method, url, head, body) {
  const d = fs.mkdtempSync(path.join(os.tmpdir(), 'h')), a = ['-sS', '-m', '20', '--compressed', '-X', method, '-D', d + '/h', '-o', d + '/b', '--suppress-connect-headers'];
  for (const k in head) a.push('-H', k + ': ' + head[k]); if (body) { fs.writeFileSync(d + '/r', body); a.push('--data-binary', '@' + d + '/r'); }
  await run('curl', [...a, url]); const h = fs.readFileSync(d + '/h', 'utf8').trim().split(/\r?\n/), m = {}; for (const l of h.slice(1)) { const i = l.indexOf(':'); if (i > 0) m[l.slice(0, i).toLowerCase()] = l.slice(i + 1).trim(); }
  for (const k of ['content-encoding', 'content-length', 'transfer-encoding', 'set-cookie']) delete m[k];
  return { code: +h[0].split(' ')[1], head: m, body: fs.readFileSync(d + '/b') };
}
(async () => {
  const b = await chromium.launch();
  for (const scripts of [true, false]) {
    const c = await b.newContext({ viewport: { width: 412, height: 860 }, deviceScaleFactor: 1.5 }), p = await c.newPage(); let sent = []; p.on('pageerror', e => console.log('page error', e.message.slice(0, 200)));
    await p.exposeFunction('__send', async (id, method, url, head, body) => { sent.push(method + ' ' + new URL(url).pathname); const h = JSON.parse(head); const a = await ask(method, url, { ...h, origin: 'https://hxagon.xyz' }, Buffer.from(body, 'base64')); const html = (a.head['content-type'] || '').startsWith('text/html'); const o = html ? Buffer.from(hook + a.body) : a.body; setTimeout(() => p.evaluate(([i, c, h, b]) => __hxDone(i, c, h, b, null), [id, a.code, a.head, o.toString('base64')]).catch(() => {}), 10); });
    await p.addInitScript(() => { window.HexDirect = { send: (...a) => window.__send(...a) }; });
    await c.route('**/*', async r => { const u = new URL(r.request().url()); if (u.host !== 'hxagon.xyz') return r.abort(); if (r.request().method() !== 'GET') { console.log('FAIL a form slipped past the hook'); return r.abort(); }
      if (/\.(webm|mp3)$/.test(u.pathname) || (!scripts && u.pathname.startsWith('/_app/'))) return r.abort(); const a = await ask('GET', u.href, {}); let t = a.body; if ((a.head['content-type'] || '').startsWith('text/html')) t = a.body.toString().replace('<head>', '<head>' + hook); return r.fulfill({ status: a.code, headers: a.head, body: t }); });
    await p.goto('https://hxagon.xyz/login', { waitUntil: 'domcontentloaded' }); await p.waitForTimeout(scripts ? 6000 : 500); await p.screenshot({ path: `${out}/hx-login-${scripts}.png` });
    await p.evaluate(() => { const f = [...document.forms].find(f => f.querySelector('[name=password]')); f.noValidate = true; f.querySelectorAll('[required]').forEach(x => x.required = false); f.requestSubmit(); }); await p.waitForTimeout(3500);
    const t = await p.evaluate(() => document.body.innerText); console.log(sent.length === 1 ? 'ok  ' : 'FAIL', 'scripts', scripts, 'sent', sent, '| at least', /at least|must|required|contain/i.test(t)); await p.screenshot({ path: `${out}/hx-after-${scripts}.png` });
    if (scripts) { await p.goto('https://hxagon.xyz/', { waitUntil: 'domcontentloaded' }); await p.waitForTimeout(4000); await p.screenshot({ path: `${out}/hx-home.png` }); }
    await c.close();
  }
  await b.close();
})();
