/* CDP smoke test: verify live rendering across tabs and detail sheet */
async function main() {
  const targets = await (await fetch('http://127.0.0.1:9222/json')).json();
  const page = targets.find(t => t.type === 'page' && t.url.includes('127.0.0.1:8765'));
  if (!page) throw new Error('page target not found');
  const ws = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
  let id = 1;
  const pending = new Map();
  ws.onmessage = (e) => {
    const m = JSON.parse(e.data);
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
  };
  function send(method, params = {}) {
    return new Promise(res => { const i = id++; pending.set(i, res); ws.send(JSON.stringify({ id: i, method, params })); });
  }
  async function evalJs(expression) {
    const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
    if (r.result && r.result.exceptionDetails) throw new Error(JSON.stringify(r.result.exceptionDetails));
    return r.result && r.result.result ? r.result.result.value : null;
  }
  const wait = ms => new Promise(r => setTimeout(r, ms));
  await send('Page.reload', { ignoreCache: true });
  for (let i = 0; i < 120; i++) {
    await wait(500);
    const c = await evalJs(`document.querySelectorAll('#cardList .card').length`);
    if (c > 0) break;
  }
  const summary = async (label) => {
    const v = await evalJs(`(() => {
      const cards = [...document.querySelectorAll('#cardList .card')];
      return {count: cards.length, first: cards.slice(0,3).map(c => ({
        name: c.querySelector('.sname')?.textContent,
        score: c.querySelector('.ring-val')?.textContent,
        pct: c.querySelector('.pct')?.textContent
      })), state: document.querySelector('.state-title')?.textContent.trim()};
    })()`);
    console.log(label, JSON.stringify(v, null, 1));
  };
  await summary('综合榜');
  await evalJs(`document.querySelector('[data-mkt="hk"]').click()`);
  await wait(300);
  await summary('港股');
  await evalJs(`document.querySelector('[data-mkt="us"]').click()`);
  await wait(300);
  await summary('美股');
  await evalJs(`document.querySelector('#cardList .card').click()`);
  await wait(300);
  const detail = await evalJs(`(() => ({
    title: document.getElementById('sheetTitle')?.textContent,
    dims: document.querySelectorAll('#sheetBody .dim-row').length,
    hasDisclaimer: document.getElementById('sheetBody')?.textContent.includes('不构成投资建议'),
    visible: document.getElementById('sheet')?.classList.contains('show')
  }))()`);
  console.log('详情面板', JSON.stringify(detail));
  ws.close();
}
main().catch(e => { console.error(e); process.exit(1); });
