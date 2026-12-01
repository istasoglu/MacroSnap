"""python -I foods.py <dir with the two unzipped USDA sets> <foods.txt>  -> name|src|nutrients per 100 g (blank = unknown)"""
import csv, sys, os, glob, re
IDS = [1008, 1003, 1004, 1258, 1005, 2000, 1079, 1093, 1253, 1092, 1087, 1089, 1090, 1095, 1106, 1162, 1114, 1109, 1185, 1175, 1178, 1177]
root, out = sys.argv[1:3]
rd = lambda p: csv.DictReader(open(p, encoding='utf8'))


def clean(s):
    s = re.sub(r"\s*\(Includes foods for USDA's.*?\)", '', s).replace('|', '/')
    s = re.sub(r'\bNFS\b', 'any kind', re.sub(r'\bNS as to ', 'unspecified ', s))
    return ' '.join(s.split())


seen, lines = set(), []
for d in sorted(glob.glob(os.path.join(root, '*_csv_*'))):
    if not os.path.isdir(d):
        continue
    by_nbr = {}
    for r in rd(d + '/nutrient.csv'):
        if int(r['id']) in IDS:
            by_nbr[r['nutrient_nbr'].split('.')[0]] = int(r['id'])
    by_nbr['269'] = 2000
    sr = 'sr_legacy' in d
    vals = {}
    for r in rd(d + '/food_nutrient.csv'):
        i = int(r['nutrient_id'])
        i = i if i >= 1000 else by_nbr.get(str(i))
        if i == 1063:
            i = 2000
        if i in IDS:
            vals.setdefault(r['fdc_id'], {})[i] = float(r['amount'] or 0)
    skip = n = 0
    for r in rd(d + '/food.csv'):
        v, name = vals.get(r['fdc_id'], {}), clean(r['description'])
        if 1008 not in v or 1003 not in v or name.lower() in seen:
            skip += 1
            continue
        seen.add(name.lower())
        n += 1
        branded = sr and r['food_category_id'] in ('3', '21', '22', '25', '35', '36')
        lines.append('|'.join([name, 'b' if branded else 's' if sr else 'd'] + ['%g' % v[i] if i in v else '' for i in IDS]))
    print(d, n, 'skipped', skip)
open(out, 'w', encoding='utf8', newline='\n').write('\n'.join(lines))
