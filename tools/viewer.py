"""Shows the emulator's screen in a phone frame on http://localhost:8799 and passes taps through."""
import os, subprocess
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs
ADB = os.path.expanduser('~/AppData/Local/Android/Sdk/platform-tools/adb.exe')
PAGE = b'''<!doctype html><meta charset=utf8><title>Calories</title><style>
body{margin:0;height:100vh;display:flex;flex-direction:column;align-items:center;justify-content:center;background:#e5e7eb;font:14px system-ui;gap:10px}
#p{height:calc(100vh - 70px);aspect-ratio:1080/2400;border:10px solid #111;border-radius:36px;overflow:hidden;background:#000;box-sizing:border-box;box-shadow:0 10px 40px #0005}
img{width:100%;height:100%;display:block;cursor:pointer;user-select:none;touch-action:none}button{font:inherit;padding:6px 16px}</style>
<div id=p><img id=i draggable=false alt="Phone screen"></div><div><button id=b>Back</button> Click to tap, drag to scroll, type to enter text</div><script>
const i=document.getElementById('i');let s;const go=u=>fetch(u,{method:'POST'});
const next=()=>{const n=new Image();n.onload=()=>{i.src=n.src;setTimeout(next,150)};n.onerror=()=>setTimeout(next,1000);n.src='/s.png?'+Date.now()};next();
const pt=e=>{const r=i.getBoundingClientRect();return[Math.round((e.clientX-r.left)/r.width*1080),Math.round((e.clientY-r.top)/r.height*2400)]};
i.onpointerdown=e=>{s=pt(e);i.setPointerCapture(e.pointerId)};i.onpointerup=e=>{if(!s)return;const q=pt(e);go('/t?a='+s+','+q);s=null};
document.getElementById('b').onclick=()=>go('/k?c=4');
onkeydown=e=>{if(e.key=='Backspace')go('/k?c=67');else if(e.key.length==1)go('/x?c='+encodeURIComponent(e.key))}</script>'''


def adb(*a):
    return subprocess.run([ADB, *a], capture_output=True).stdout


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def send(self, body, kind):
        self.send_response(200)
        self.send_header('Content-Type', kind)
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.startswith('/s.png'):
            b = adb('exec-out', 'screencap', '-p')
            if not b:
                return self.send_error(503)
            return self.send(b, 'image/png')
        self.send(PAGE, 'text/html')

    def do_POST(self):
        if (self.headers.get('Origin') or '') not in ('http://localhost:8799', 'http://127.0.0.1:8799'):
            return self.send_error(403)
        u = urlparse(self.path)
        q = parse_qs(u.query)
        if u.path == '/t':
            a = [int(v) for v in q['a'][0].split(',')][:4]
            if abs(a[0] - a[2]) + abs(a[1] - a[3]) < 30:
                adb('shell', 'input', 'tap', str(a[0]), str(a[1]))
            else:
                adb('shell', 'input', 'swipe', *map(str, a), '300')
        elif u.path == '/k':
            adb('shell', 'input', 'keyevent', str(int(q['c'][0])))
        elif u.path == '/x':
            c = q['c'][0]
            if len(c) == 1 and (c.isascii() and c.isalnum() or c in '.,-'):
                adb('shell', 'input', 'text', c)
            elif c == ' ':
                adb('shell', 'input', 'keyevent', '62')
        self.send(b'ok', 'text/plain')


ThreadingHTTPServer(('127.0.0.1', 8799), H).serve_forever()
