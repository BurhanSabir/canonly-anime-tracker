import json,re
src=open('fetch.py').read().split('# --- filler')[0]; exec(src)
Q='''query($s:String){Page(perPage:50){media(search:$s,type:ANIME){id title{romaji english} format status episodes startDate{year month day} genres isAdult popularity relations{edges{relationType node{id type}}}}}}'''
out={}
for s in ["Shingeki no Kyojin","Attack on Titan","Code Geass","Kimetsu no Yaiba","Fate/stay night","Fate/","Monogatari Series","Boku no Hero Academia","Naruto","Boruto","Dragon Ball","One Piece","Evangelion","Steins;Gate","Hagane no Renkinjutsushi","Suzumiya Haruhi","Madoka","Psycho-Pass","Jujutsu Kaisen"]:
    d=req('https://graphql.anilist.co',{'query':Q,'variables':{'s':s}}); time.sleep(2.2)
    out[s]=d['data']['Page']['media']; print(s,len(out[s]),flush=True)
json.dump(out,open('out/search.json','w'),ensure_ascii=False)
