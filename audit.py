import json, time, random, urllib.request, urllib.error, os, collections
from concurrent.futures import ThreadPoolExecutor
os.makedirs('out', exist_ok=True); random.seed(7)
UA={'Content-Type':'application/json','Accept':'application/json','User-Agent':'canonly-data-check'}
def req(url, body=None):
    for i in range(8):
        try:
            r=urllib.request.Request(url,data=json.dumps(body).encode() if body else None,headers=UA)
            return json.load(urllib.request.urlopen(r,timeout=40))
        except urllib.error.HTTPError as e:
            if e.code==404: return None
            print(url[:80],e.code,flush=True); time.sleep(int(e.headers.get('Retry-After') or 10)+2)
        except Exception as e: print(url[:80],e,flush=True); time.sleep(6)
    return {'failed':True}
last=[0]
def ani(q,v):
    w=2.1-(time.time()-last[0]); 
    if w>0: time.sleep(w)
    last[0]=time.time()
    return req('https://graphql.anilist.co',{'query':q,'variables':v})
F='''id idMal title{english romaji native} synonyms coverImage{extraLarge large medium color} format status episodes duration season seasonYear startDate{year month} genres averageScore popularity description(asHtml:false) streamingEpisodes{title} nextAiringEpisode{episode airingAt}'''
Q='query($page:Int,$perPage:Int,$search:String,$year:Int,$status:MediaStatus,$format:MediaFormat,$sort:[MediaSort]){Page(page:$page,perPage:$perPage){pageInfo{hasNextPage total currentPage lastPage}media(type:ANIME,isAdult:false,genre_not_in:["Hentai","Ecchi"],search:$search,seasonYear:$year,status:$status,format:$format,sort:$sort){%s}}}'%F
M={}
def grab(tag,v):
    d=ani(Q,v)
    if not d or 'data' not in d: print('no data',tag); return []
    l=d['data']['Page']['media']
    for m in l: M.setdefault(m['id'],m).setdefault('tags_',[]).append(tag)
    return l
for p in range(1,7): grab('popular',{'page':p,'perPage':50,'sort':['POPULARITY_DESC']})
for y in range(1963,2028):
    grab('year',{'page':1,'perPage':50,'year':y,'sort':['ID']})
for y in range(1998,2027): grab('year_pop',{'page':1,'perPage':25,'year':y,'sort':['POPULARITY_DESC']})
for p in (1,2,3): grab('airing',{'page':p,'perPage':50,'status':'RELEASING','sort':['POPULARITY_DESC']})
for p in (1,2): grab('upcoming',{'page':p,'perPage':50,'status':'NOT_YET_RELEASED','sort':['POPULARITY_DESC']})
grab('hiatus',{'page':1,'perPage':50,'status':'HIATUS','sort':['POPULARITY_DESC']})
print('anime',len(M),flush=True)
# paging behaviour
pg={}
SQ='query($page:Int,$search:String,$sort:[MediaSort]){Page(page:$page,perPage:25){pageInfo{hasNextPage total lastPage}media(type:ANIME,isAdult:false,genre_not_in:["Hentai","Ecchi"],search:$search,sort:$sort){id popularity title{romaji}}}}'
for s in ['naruto','one piece','love','dragon','gundam','the','no','a','girl','magic','']:
    rows=[]
    for p in range(1,7):
        v={'page':p,'sort':['SEARCH_MATCH'] if s else ['TRENDING_DESC']}
        if s: v['search']=s
        d=ani(SQ,v)
        if not d or 'data' not in d: rows.append('fail'); break
        P=d['data']['Page']; rows.append({'n':len(P['media']),'next':P['pageInfo']['hasNextPage'],'total':P['pageInfo']['total'],'ids':[m['id'] for m in P['media']]})
        if not P['pageInfo']['hasNextPage']: break
    pg[s]=rows; print('paging',repr(s),[(r['n'],r['next']) for r in rows if isinstance(r,dict)],flush=True)
json.dump(pg,open('out/paging.json','w'))
# search words
WORDS=[('narut','Naruto'),('one pi','One Piece'),('aot','Attack on Titan'),('jjk','Jujutsu Kaisen'),('mha','My Hero Academia'),('bnha','My Hero Academia'),('fmab','Brotherhood'),('hxh','Hunter'),('opm','One-Punch'),('dbz','Dragon Ball Z'),('sao','Sword Art'),('attack titan','Attack on Titan'),('onepiece','One Piece'),('one punch','One-Punch'),('spy family','SPY'),('kimetsu','Demon Slayer'),('demonslayer','Demon Slayer'),('deathnote','Death Note'),('fullmetal','Fullmetal'),('jojo','JoJo'),('re zero','Re:ZERO'),('rezero','Re:ZERO'),('steins gate','Steins;Gate'),('konosuba','KONOSUBA'),('kaguya','Kaguya'),('oshi no','Oshi no Ko'),('frieren','Frieren'),('solo level','Solo Leveling'),('dandadan','DAN'),('chainsaw','Chainsaw'),('haikyu','HAIKYU'),('kuroko','Kuroko'),('slam dunk','Slam Dunk'),('bleech','Bleach'),('narutoo','Naruto'),('fairy tale','Fairy Tail'),('tokyo gul','Tokyo Ghoul'),('ナルト','NARUTO'),('進撃の巨人','Attack on Titan'),('kimi no na wa','Your Name'),('spirited','Spirited'),('ghibli',''),('pokemon','Pok'),('doraemon','Doraemon'),('detective conan','Case Closed'),('mushoku','Mushoku'),('eminence','Eminence'),('blue lock','Blue Lock'),('vinland','Vinland'),('code geas','Code Geass'),('evangelion','Evangelion'),('gintama','Gintama'),('monster','Monster'),('beserk','Berserk'),('hellsing','Hellsing'),('zom','Zom'),('86','86'),('k','K'),('x','')]
sr={}
for w,want in WORDS:
    d=ani(SQ.replace('title{romaji}','title{romaji english}'),{'page':1,'search':w,'sort':['SEARCH_MATCH']})
    l=(d or {}).get('data',{}).get('Page',{}).get('media',[]) if d else []
    sr[w]=[want,[[m['id'],m['title']['english'] or m['title']['romaji'],m['popularity']] for m in l]]
json.dump(sr,open('out/search_words.json','w'),ensure_ascii=False)
# calendar size
A='query($page:Int,$a:Int,$b:Int){Page(page:$page,perPage:50){pageInfo{hasNextPage}airingSchedules(airingAt_greater:$a,airingAt_lesser:$b,sort:TIME){id media{id}}}}'
now=int(time.time()); n=0;p=1
while p<20:
    d=ani(A,{'page':p,'a':now,'b':now+7*86400}); P=d['data']['Page']; n+=len(P['airingSchedules'])
    if not P['pageInfo']['hasNextPage']: break
    p+=1
print('airing in a week',n,'pages',p,flush=True)
json.dump(M,open('out/media.json','w'),ensure_ascii=False)
# images: the file the app shows in lists and the big one
def head(u):
    for i in range(3):
        try:
            r=urllib.request.Request(u,headers={'User-Agent':'canonly-data-check'}); x=urllib.request.urlopen(r,timeout=25); b=x.read(); return [x.status,len(b),x.headers.get('Content-Type')]
        except urllib.error.HTTPError as e:
            if e.code in(429,503): time.sleep(5*(i+1)); continue
            return [e.code,0,None]
        except Exception as e: err=str(e); time.sleep(2)
    return [0,0,'error']
ids=list(M); random.shuffle(ids); pick=ids[:900]+[i for i in ids[900:] if 'popular' in M[i]['tags_']]
jobs=[]
for i in pick:
    c=M[i]['coverImage'] or {}; big=c.get('extraLarge') or c.get('large')
    if big:
        jobs.append((i,'list',big.replace('/cover/large/','/cover/medium/')))
        if random.random()<0.35: jobs.append((i,'big',big))
with ThreadPoolExecutor(8) as ex: res=list(ex.map(lambda j:head(j[2]),jobs))
json.dump([[*j,*r] for j,r in zip(jobs,res)],open('out/images.json','w'))
print('images',len(jobs),collections.Counter(r[0] for r in res),flush=True)
# episodes
def ok(m): return m['idMal'] and m['format']!='MOVIE' and m['episodes']!=1 and m['format']!='MUSIC'
pop=[i for i in M if 'popular' in M[i]['tags_'] and ok(M[i])]
rest=[i for i in ids if i not in set(pop) and ok(M[i])]
air=[i for i in rest if 'airing' in M[i]['tags_'] or 'hiatus' in M[i]['tags_']][:90]
other=[i for i in rest if i not in set(air)][:330]
E={}
t0=time.time()
for k,i in enumerate(pop+air+other):
    eps=[];p=1;st='ok'
    while p<=50:
        time.sleep(0.56); d=req(f'https://api.tenrai.org/v1/anime/{M[i]["idMal"]}/episodes?page={p}')
        if d is None: st='404'; break
        if d.get('failed'): st='failed'; break
        eps+=[[e.get('mal_id'),e.get('title'),e.get('filler'),e.get('recap')] for e in d['data']]
        if not d['pagination'].get('has_next_page'): break
        p+=1
    E[i]={'st':st,'eps':eps,'pages':p}
    if k%100==0: print('episodes',k,round(time.time()-t0),flush=True); json.dump(E,open('out/episodes.json','w'),ensure_ascii=False)
json.dump(E,open('out/episodes.json','w'),ensure_ascii=False); print('done',len(E))
