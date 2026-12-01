import os,re
s=open('e2e.py',encoding='utf8').read()
exec(s[:s.index('TR = [')])
print(adb('install','-r',os.path.join(HERE,'../app/build/outputs/apk/release/app-release.apk')).strip()[-60:]); adb('logcat','-c')
adb('shell','pm','clear',PK); adb('shell','pm','grant',PK,'android.permission.CAMERA')
adb('shell','am','start','-n',PK+'/.MainActivity'); time.sleep(4)
tap('Scan nutrition label'); tap('Live camera'); t0=time.time()
for _ in range(int(os.environ.get("N","25"))):
    t=texts(); print(round(time.time()-t0),t)
    if 'Scanned food' in t: break
    time.sleep(1)
print('crashes',re.findall(r'FATAL EXCEPTION.*(?:\n.*){0,6}',adb('logcat','-d'))); print(adb('logcat','-d','-s','Scan:*','Ocr:*')[-600:])
