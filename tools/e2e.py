import subprocess, re, time, sys, os, tempfile, xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont, ImageFilter
ADB = os.path.expanduser('~/AppData/Local/Android/Sdk/platform-tools/adb.exe')
PK = 'com.daghan.calories'
HERE = os.path.dirname(os.path.abspath(__file__))


def adb(*a):
    r = subprocess.run([ADB, *a], capture_output=True)
    return (r.stdout + r.stderr).decode('utf8', 'replace')


def dump():
    for _ in range(6):
        adb('shell', 'uiautomator', 'dump', '/sdcard/u.xml')
        s = adb('exec-out', 'cat', '/sdcard/u.xml')
        try:
            return list(ET.fromstring(s[s.index('<?xml'):]).iter('node'))
        except Exception:
            time.sleep(1)
    return []


def texts():
    return [n.get('text') for n in dump() if n.get('text')]


def find(t, nodes=None):
    for n in nodes or dump():
        if t.lower() in (n.get('text') or '').lower() or t.lower() in (n.get('content-desc') or '').lower():
            return n


def tapn(n):
    a = list(map(int, re.findall(r'\d+', n.get('bounds'))))
    adb('shell', 'input', 'tap', str((a[0] + a[2]) // 2), str((a[1] + a[3]) // 2))
    time.sleep(1.2)


def tap(t):
    for i in range(6):
        ns = dump()
        ex = [n for n in ns if n.get('text') == t]
        n = ex[-1] if ex else find(t, ns)
        if n is not None:
            return tapn(n)
        if i > 1:
            adb('shell', 'input', 'swipe', '500', '1700', '500', '900')
        time.sleep(1)
    print('NOT FOUND', t, texts())
    sys.exit(1)


def edits():
    return [n for n in dump() if n.get('class') == 'android.widget.EditText']


def typ(i, v):
    tapn(edits()[i])
    adb('shell', 'input', 'text', v)
    time.sleep(.5)


def back():
    adb('shell', 'input', 'keyevent', '4')
    time.sleep(1.2)


def save():
    for t in ('ADD', 'SAVE'):
        if any(n.get('text') == t for n in dump()):
            return tap(t)
    back()
    tap('ADD' if any(n.get('text') == 'ADD' for n in dump()) else 'SAVE')


def cancel():
    if find('Cancel') is None:
        back()
    if find('Cancel') is not None:
        tap('Cancel')


def label(name, rows, cols, ang, size, blur, bg):
    f = ImageFont.truetype('arial.ttf', size)
    im = Image.new('RGB', (2200, size * 2 * len(rows) + 300), (bg, bg, bg - 10))
    d = ImageDraw.Draw(im)
    for y, r in enumerate(rows):
        for x, c in zip(cols, r):
            d.text((x, 120 + y * size * 1.7), c, font=f, fill=(25, 25, 25))
    im = im.rotate(ang, expand=True, fillcolor=(120, 110, 100), resample=Image.BICUBIC).filter(ImageFilter.GaussianBlur(blur))
    p = os.path.join(tempfile.gettempdir(), name)
    im.save(p, quality=80)
    return p


TR = [('Besin Değerleri', '100 g', '30 g Porsiyon'), ('Enerji (kJ/kcal)', '2247/539', '674/162'), ('Yağ', '30,9 g', '9,3 g'),
      ('Doymuş yağ', '10,6 g', '3,2 g'), ('Karbonhidrat', '57,5 g', '17,3 g'), ('Şekerler', '56,3 g', '16,9 g'), ('Protein', '6,3 g', '1,9 g'), ('Tuz', '0,107 g', '0,03 g')]
EN = [('', 'Per 30g serving', 'Per 100g'), ('Energy', '474kJ / 113kcal', '1580kJ / 375kcal'), ('Fat', '0.9g', '3.0g'), ('of which saturates', '0.2g', '0.6g'),
      ('Carbohydrate', '20g', '67g'), ('of which sugars', '1g', '3.3g'), ('Protein', '3.6g', '12g')]
US = [('Nutrition Facts', ''), ('Serving size 2/3 cup (55g)', ''), ('Amount per serving', ''), ('Calories', '230'), ('Total Fat 8g', '10%'), ('Saturated Fat 1g', '5%'),
      ('Trans Fat 0g', ''), ('Total Carbohydrate 37g', '13%'), ('Protein 3g', '')]
CASES = [('lbl_tr', TR, (100, 900, 1450), 3, 60, .8, 245, ('539', '6.3', '100')), ('lbl_tilt', TR, (100, 900, 1450), -12, 44, 1.5, 200, ('539', '6.3', '100')),
         ('lbl_en', EN, (100, 800, 1500), -4, 56, 1, 245, ('375', '12', '100')), ('lbl_us', US, (100, 1300), 2, 60, 1, 245, ('230', '3', '55')),
         ('lbl_side', TR, (100, 900, 1450), 90, 60, 1, 245, ('539', '6.3', '100'))]

HU = [('Átlagos tápérték', '100 g', '1 adag (30 g)'), ('Energia', '1580 kJ / 375 kcal', '474 kJ / 113 kcal'), ('Zsír', '3,0 g', '0,9 g'), ('amelyből telített zsírsavak', '0,6 g', '0,2 g'),
      ('Szénhidrát', '67 g', '20 g'), ('amelyből cukrok', '3,3 g', '1 g'), ('Fehérje', '12 g', '3,6 g'), ('Só', '1,1 g', '0,3 g')]
BG = [('Хранителна стойност', 'на 100 г', 'Порция 30 г'), ('Енергийна стойност', '1580 kJ / 375 kcal', '474 kJ / 113 kcal'), ('Мазнини', '3,0 г', '0,9 г'), ('от които наситени', '0,6 г', '0,2 г'),
      ('Въглехидрати', '67 г', '20 г'), ('от които захари', '3,3 г', '1 г'), ('Белтъци', '12 г', '3,6 г'), ('Сол', '1,1 г', '0,3 г')]
BG2 = [('Хранителна информация за 100 г', ''), ('Енергийна стойност', '2247 кДж / 539 ккал'), ('Мазнини', '30,9 г'), ('от които наситени мастни киселини', '10,6 г'), ('Въглехидрати', '57,5 г'),
       ('от които захари', '56,3 г'), ('Протеини', '6,3 г'), ('Сол', '0,107 г')]
for i, a in enumerate((0, -6, -3, 3, 6, 90)):
    CASES += [('lbl_hu%d' % i, HU, (100, 900, 1500), a, 56, 1, 235, ('375', '12', '100')), ('lbl_bg%d' % i, BG, (100, 900, 1500), a, 56, 1, 235, ('375', '12', '100')),
              ('lbl_bx%d' % i, BG2, (100, 1300), a, 56, 1, 235, ('539', '6.3', '100'))]

adb('logcat', '-c')
print(adb('install', '-r', os.path.join(HERE, '../app/build/outputs/apk/release/app-release.apk')).strip())
adb('shell', 'pm', 'clear', PK)
adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'enable')
adb('shell', 'am', 'start', '-n', PK + '/.MainActivity')
time.sleep(5)
print('start', texts())
ok = 0
for c in CASES[:int(os.environ.get("N", 99))]:
    adb('shell', 'rm', '-f', '/sdcard/Download/*.jpg', '/sdcard/Pictures/*.jpg')
    adb('shell', 'content', 'delete', '--uri', 'content://media/external/images/media')
    adb('push', label(c[0] + '.jpg', *c[1:7]), '/sdcard/Pictures/' + c[0] + '.jpg')
    adb('shell', 'am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file:///sdcard/Pictures/' + c[0] + '.jpg')
    time.sleep(2)
    tap('Scan nutrition label')
    tap('Choose from gallery')
    time.sleep(3)
    tap('Photo taken')
    time.sleep(6)
    for _ in range(10):
        if find('Reading label') is None:
            break
        time.sleep(2)
    e = [n.get('text') for n in edits()]
    good = tuple(e[1:4]) == c[7]
    ok += good
    print(c[0], 'OK' if good else 'BAD', e, [t for t in texts() if 'match' in t or '⚠' in t])
    if c[0] == 'lbl_tr':
        typ(0, '50')
        print([t for t in texts() if t.startswith('=')])
        save()
    else:
        cancel()
print("scans", ok)
print('after scan', texts())
tap('Add manually')
typ(0, '300')
typ(1, '25,5')
save()
print('manual', texts())
tap('Eat again')
print('again', texts())
tap('Food  (')
print('again form', texts())
cancel()
tap('Enter weight')
typ(0, '82.4')
save()
for _ in range(2):
    adb('shell', 'input', 'swipe', '500', '600', '500', '2000')
time.sleep(1)
tap('Previous day')
tap('Enter weight')
typ(0, '83')
save()
print('weight', texts())
adb('shell', 'am', 'force-stop', PK)
adb('shell', 'am', 'start', '-n', PK + '/.MainActivity')
time.sleep(4)
print('restart', texts())
tap('Manual entry')
tap('Delete')
print('deleted', texts()[:6])
tap('Tap here to change')
typ(0, '1800')
save()
print('goal', texts()[:6])
adb('shell', 'pm', 'grant', PK, 'android.permission.CAMERA')
tap('Scan nutrition label')
tap('Live camera')
for _ in range(15):
    time.sleep(3)
    t = texts()
    print('live', t)
    if 'Scanned food' in t:
        break
print('crashes', re.findall(r'FATAL EXCEPTION.*(?:\n.*){0,6}', adb('logcat', '-d')))
