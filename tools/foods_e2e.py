"""Emulator test of the 1.2 features; run before replacing Calories.apk (the old version), to test the upgrade."""
import os, sys, time, re
src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'e2e.py'), encoding='utf8').read()
exec(src[:src.index('def label(')].replace('os.path.abspath(__file__)', repr(os.path.abspath(__file__))))
fails = 0


def typ(i, v):
    time.sleep(1)
    tapn(edits()[i])
    adb('shell', 'input', 'keyevent', '123')
    adb('shell', 'input', 'keyevent', *['67'] * 60)
    adb('shell', 'input', 'text', v)
    time.sleep(1)



def check(what, cond):
    global fails
    fails += not cond
    print('ok  ' if cond else 'FAIL', what, '' if cond else texts())


def has(*ts):
    a = ' | '.join(texts())
    return all(t in a for t in ts)


def press(desc):
    tapn([n for n in dump() if desc in (n.get('content-desc') or '')][-1])


def start():
    adb('shell', 'am', 'start', '-n', PK + '/.MainActivity')
    time.sleep(4)


root = os.path.join(HERE, '..')
adb('logcat', '-c')
adb('uninstall', PK)
print(adb('install', os.path.join(root, 'Calories.apk')).strip())
start()
tap('Add manually')
typ(0, '300')
typ(1, '25')
save()
tap('Enter weight')
typ(0, '82.4')
save()
for _ in range(2):
    adb('shell', 'input', 'swipe', '500', '600', '500', '2000')
check('1.1 data', has('300 / 2000 kcal'))
print(adb('install', '-r', os.path.join(root, 'app/build/outputs/apk/release/app-release.apk')).strip())
start()
check('kept after upgrade', has('300 / 2000 kcal', 'Manual entry', 'Search foods', 'My foods'))
tap('Search foods')
time.sleep(2)
t0 = time.time()
typ(0, 'chicken%sbreast%sbonelss%sskinless%s200%sgr')
time.sleep(2)
check('results', has('breast, skinless, boneless, meat only, raw', '200 g · 45 g protein', '240 kcal'))
tap('Chicken, broiler or fryers, breast, skinless, boneless, meat only, raw')
check('inside', has('= 240 kcal, 45 g protein'))
back()  # keyboard
adb('shell', 'input', 'swipe', '500', '1700', '500', '900')
time.sleep(1)
print(texts())
check('table', has('Protein', 'Fat', 'Carbs', '45 g', '5.2 g'))
tap('Save to My foods')
tap('ADD')
check('added to day', has('540 / 2000 kcal', '70 / 120 g protein', '200 g · 45 g protein'))
tap('My foods')
check('in my foods', has('meat only, raw', '240 kcal'))
press('Edit Chicken')
e = edits()
tapn(e[-1])
adb('shell', 'input', 'keyevent', '123')
adb('shell', 'input', 'keyevent', *['67'] * 90)
adb('shell', 'input', 'text', 'My%schicken')
save()
check('renamed', has('My chicken') and not has('broiler') and has('New food'))
tap('New food')
tap('Type the numbers')
typ(0, '50')
typ(1, '400')
typ(2, '10')
back()
save()
check('name needed', find('Food name') is not None)
typ(4, 'Granola')
save()
check('typed food', has('Granola', '50 g · 5 g protein', '200 kcal'))
tap('New food')
tap('Find in food database')
time.sleep(1)
typ(0, 'banana')
time.sleep(2)
check('banana per 100 g', has('Banana, raw', '97 kcal'))
typ(0, 'zzqqxxww')
time.sleep(1)
tap('Banana, raw') if has('Banana, raw') else print('no results, as typed on')
back()
back() if find('Cancel') is None else cancel()
for _ in range(3):
    if find('+  New food') is not None:
        break
    back()
check('back in my foods', has('New food', 'Granola'))
tap('Granola')
typ(0, '100')
check('log form', has('= 400 kcal, 10 g protein'))
save()
check('logged', has('940 / 2000 kcal', 'Granola'))
tap('Add manually')
typ(0, '150')
typ(2, 'Coffee')
tap('Save to My foods')
cancel()
tap('My foods')
check('manual saved, not eaten', has('Coffee', '150 kcal'))
press('Edit Granola')
if find('Delete') is None:
    back()
tap('DELETE')
check('deleted', has('Coffee') and not has('Granola'))
press('Back')
check('day entry kept', has('Granola', '940 / 2000 kcal'))
adb('shell', 'am', 'force-stop', PK)
start()
check('after restart', has('Granola', '940 / 2000 kcal'))
tap('My foods')
check('saved after restart', has('My chicken', 'Coffee'))
tap('My chicken')
typ(0, '100')
check('table in saved', has('= 120 kcal, 22.5 g protein'))
tap('ADD')
check('total', has('1060 / 2000 kcal'))
tap('Eat again')
check('eat again', has('My chicken  (120 kcal / 100 g)'))
back()
check('no crashes', 'FATAL EXCEPTION' not in adb('logcat', '-d'))
print('fails', fails)
