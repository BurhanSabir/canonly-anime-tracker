import json, time, urllib.request, urllib.error, os
os.makedirs('out', exist_ok=True)
def req(url, body=None):
    for i in range(8):
        try:
            r = urllib.request.Request(url, data=json.dumps(body).encode() if body else None,
                headers={'Content-Type':'application/json','Accept':'application/json','User-Agent':'canonly-guide-check'})
            return json.load(urllib.request.urlopen(r, timeout=40))
        except urllib.error.HTTPError as e:
            print(url, e.code, flush=True)
            if e.code == 404: return None
            time.sleep(int(e.headers.get('Retry-After') or 10) + 2)
        except Exception as e:
            print(url, e, flush=True); time.sleep(8)
    raise SystemExit('gave up on '+url)
# --- filler
cfg = json.load(open('config.json'))
fill = {}
for name, mal in cfg['filler'].items():
    eps, page = [], 1
    while True:
        d = req(f'https://api.tenrai.org/v1/anime/{mal}/episodes?page={page}')
        time.sleep(0.6)
        if not d: break
        eps += [[e['mal_id'], e.get('title'), bool(e.get('filler')), bool(e.get('recap')), (e.get('aired') or '')[:10]] for e in d['data']]
        if not d['pagination'].get('has_next_page'): break
        page += 1
    fill[name] = eps; print(name, len(eps), flush=True)
json.dump(fill, open('out/filler2.json','w'), ensure_ascii=False)
# --- relations
Q = '''query($ids:[Int]){Page(perPage:50){media(id_in:$ids,type:ANIME){id idMal title{romaji english} format status episodes duration
 startDate{year month day} endDate{year month day} genres isAdult popularity
 relations{edges{relationType node{id type}}}}}}'''
nodes = {}
fr = {}
SKIP = {'CHARACTER','OTHER','ADAPTATION','SOURCE'}
for name, seeds in cfg['series'].items():
    seen, front = set(seeds), list(seeds)
    for level in range(3):
        need = [i for i in front if i not in nodes]
        for k in range(0, len(need), 50):
            d = req('https://graphql.anilist.co', {'query':Q,'variables':{'ids':need[k:k+50]}})
            for m in d['data']['Page']['media']: nodes[m['id']] = m
            time.sleep(2.2)
        nxt = []
        for i in front:
            for e in (nodes.get(i) or {}).get('relations',{}).get('edges',[]):
                n = e['node']
                if n['type']=='ANIME' and e['relationType'] not in SKIP and n['id'] not in seen:
                    seen.add(n['id']); nxt.append(n['id'])
        front = nxt
        if not front or len(seen) > 140: break
    fr[name] = sorted(seen); print(name, len(seen), flush=True)
json.dump({'nodes':nodes,'series':fr}, open('out/relations2.json','w'), ensure_ascii=False)
