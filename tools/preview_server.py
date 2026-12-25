"""Local preview server + Eastmoney API proxy (Python stdlib only)."""
import json
import os
import sys
import time
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ASSETS = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', 'android', 'assets'))
PORT = int(os.environ.get('PORT', '8765'))
MIME = {'.html': 'text/html; charset=utf-8', '.js': 'application/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8'}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        if u.path == '/proxy':
            q = urllib.parse.parse_qs(u.query)
            target = (q.get('url') or [''])[0]
            try:
                p = urllib.parse.urlparse(target)
            except Exception:
                self.send_error(400); return
            if not (p.hostname == 'eastmoney.com' or (p.hostname or '').endswith('.eastmoney.com')) or p.scheme != 'https':
                self.send_error(403); return
            req = urllib.request.Request(target, headers={
                'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36',
                'Referer': 'https://quote.eastmoney.com/'
            })
            last = None
            for i in range(2):
                try:
                    with urllib.request.urlopen(req, timeout=6) as r:
                        body = r.read()
                    self.send_response(200)
                    self.send_header('Content-Type', 'application/json; charset=utf-8')
                    self.send_header('Access-Control-Allow-Origin', '*')
                    self.send_header('Content-Length', str(len(body)))
                    self.end_headers()
                    self.wfile.write(body)
                    return
                except Exception as e:
                    last = e
                    time.sleep(0.15 * (i + 1))
            body = json.dumps({'error': str(last)}).encode('utf-8')
            self.send_response(502)
            self.send_header('Content-Type', 'application/json; charset=utf-8')
            self.send_header('Content-Length', str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        name = 'index.html' if u.path == '/' else os.path.basename(u.path)
        file = os.path.join(ASSETS, name)
        if not os.path.isfile(file):
            self.send_error(404); return
        with open(file, 'rb') as f:
            body = f.read()
        self.send_response(200)
        self.send_header('Content-Type', MIME.get(os.path.splitext(name)[1], 'application/octet-stream'))
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == '__main__':
    print(f'SectorRadar preview: http://127.0.0.1:{PORT}', flush=True)
    ThreadingHTTPServer(('127.0.0.1', PORT), Handler).serve_forever()
