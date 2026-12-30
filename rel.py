import json
src=open('audit.py').read().split("F='''id")[0]; exec(src)
M=json.load(open('out/media.json')); E=json.load(open('out/episodes.json'))
ids=[int(i) for i in E if M[i]['streamingEpisodes']]
out={}
for k in range(0,len(ids),50):
    d=ani('query($ids:[Int]){Page(perPage:50){media(id_in:$ids,type:ANIME){id relations{edges{relationType node{type format}}}}}}',{'ids':ids[k:k+50]})
    for m in d['data']['Page']['media']: out[m['id']]=[e['relationType'] for e in m['relations']['edges'] if e['node']['type']=='ANIME']
json.dump(out,open('out/rel.json','w')); print(len(out))
