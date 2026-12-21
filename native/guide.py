import csv, json, pathlib, sys
from PIL import Image
root = pathlib.Path(sys.argv[1]).resolve()
out = pathlib.Path('assets')
(out/'art').mkdir(parents=True,exist_ok=True)
data = {s['id']:s for s in json.loads((root/'data/species.json').read_text())['species']}
assert len(data)==11011
(out/'credits.txt').write_text("""AviList Core Team (2026). AviList: The Global Avian Checklist v2026. Names, taxonomy, eBird codes and ranges reformatted for BirdScope.
https://doi.org/10.2173/avilist.v2026

Bird stickers: huashu-bird-sticker by Huashu. AI illustrations resized and recompressed for offline use. Images can contain errors.
https://github.com/alchaincyf/huashu-bird-sticker

Both under CC BY 4.0
https://creativecommons.org/licenses/by/4.0/

Data compilation
""" + (root/'LICENSES/MIT.txt').read_text())
with open(out/'birds.tsv','w') as f:
    for i,row in enumerate(csv.DictReader(open(root/'data/species.csv',encoding='utf-8-sig'))):
        s=data[row['id']]
        t=s['taxonomy']
        path=(root/row['sticker_file']).resolve()
        assert root in path.parents
        if path.is_file():
            with Image.open(path) as im:
                im.thumbnail((198,198))
                im.save(out/'art'/f'{i}.webp',quality=76,method=1)
        fields=[s['names'].get('en') or s['scientificName'], s['scientificName'], t['family'], t.get('familyEnglish'), t['order'], s.get('range',{}).get('text'), row['ebird'],row['inaturalist'],row['gbif']]
        print('\t'.join(' '.join((x or '').split()) for x in fields),file=f)
assert i==11010
print('Illustrations',len(list((out/'art').glob('*.webp'))))
assert len(list((out/'art').glob('*.webp')))>10900
