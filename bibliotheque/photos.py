"""Images remarquables de Wikimedia Commons, par catégorie (licence et auteur conservés pour le cartel)."""
import json,urllib.request,urllib.parse,time
H={"User-Agent":"catalogue-tableaux/1.0"}
def api(**k):
    for n in range(3):
        try: return json.loads(urllib.request.urlopen(urllib.request.Request("https://commons.wikimedia.org/w/api.php?"+urllib.parse.urlencode({"action":"query","format":"json",**k}),headers=H),timeout=60).read())
        except Exception as e: time.sleep(4)
    return {}
def cats(c,d):
    o=[c]
    if d:
        for m in api(list="categorymembers",cmtitle=c,cmtype="subcat",cmlimit=200).get("query",{}).get("categorymembers",[]): o+=cats(m["title"],d-1)
    return o
C={"paysages":["Category:Featured pictures of landscapes","Category:Featured pictures of mountains","Category:Featured pictures of lakes","Category:Featured pictures of coasts","Category:Featured pictures of deserts","Category:Featured pictures of forests","Category:Featured pictures of waterfalls"],
"villes":["Category:Featured pictures of architecture","Category:Featured pictures of cityscapes","Category:Featured night shots","Category:Featured pictures of bridges","Category:Featured pictures of Paris"],
"espace":["Category:Featured pictures of astronomy","Category:Featured pictures of Hubble images","Category:Featured pictures from NASA","Category:Featured pictures of space"]}
O={}
for k,L in C.items():
    f=set(); S=set()
    for c in L:
        for s in cats(c,1):
            if s in S: continue
            S.add(s); r={}
            while True:
                j=api(list="categorymembers",cmtitle=s,cmtype="file",cmlimit=500,**r); f|={m["title"][5:] for m in j.get("query",{}).get("categorymembers",[])}
                if "continue" not in j or len(f)>4000: break
                r={"cmcontinue":j["continue"]["cmcontinue"]}
    O[k]=sorted(f); print(k,len(S),"catégories",len(f),"fichiers",flush=True)
json.dump(O,open("photos.json","w"),ensure_ascii=False)
