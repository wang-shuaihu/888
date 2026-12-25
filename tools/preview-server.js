/* Local preview server + Eastmoney API proxy (no dependencies) */
const http = require('http');
const fs = require('fs');
const path = require('path');

const ASSETS = path.resolve(__dirname, '..', 'android', 'assets');
const PORT = +(process.env.PORT || 8765);
const allowedHost = h => h === 'eastmoney.com' || h.endsWith('.eastmoney.com');
const MIME = { '.html': 'text/html; charset=utf-8', '.js': 'application/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8' };

const server = http.createServer(async (req, res) => {
  const u = new URL(req.url, 'http://127.0.0.1');
  if (u.pathname === '/proxy') {
    const target = u.searchParams.get('url') || '';
    let parsed;
    try { parsed = new URL(target); } catch (_) {
      res.writeHead(400); return res.end('invalid url');
    }
    if (!allowedHost(parsed.hostname)) { res.writeHead(403); return res.end('host not allowed'); }
    let lastErr;
    for (let attempt = 0; attempt < 3; attempt++) {
      try {
        const r = await fetch(target, { headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36', 'Referer': 'https://quote.eastmoney.com/' } });
        const text = await r.text();
        if (!r.ok) throw new Error('upstream ' + r.status);
        res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8', 'Access-Control-Allow-Origin': '*' });
        return res.end(text);
      } catch (e) {
        lastErr = e;
        await new Promise(r => setTimeout(r, 250 * (attempt + 1)));
      }
    }
    res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
    return res.end(JSON.stringify({ error: String(lastErr) }));
  }
  const file = path.join(ASSETS, u.pathname === '/' ? 'index.html' : path.basename(u.pathname));
  if (!fs.existsSync(file)) { res.writeHead(404); return res.end('not found'); }
  res.writeHead(200, { 'Content-Type': MIME[path.extname(file)] || 'application/octet-stream' });
  fs.createReadStream(file).pipe(res);
});
server.listen(PORT, '127.0.0.1', () => console.log('SectorRadar preview: http://127.0.0.1:' + PORT));
