"""Assemble le catalogue de la télé : œuvres par artiste (Wikidata) et photos remarquables (Commons)."""
import json,urllib.request,urllib.parse,time,re,html,random
H={"User-Agent":"catalogue-tableaux/1.0"}
def get(u,data=None):
    for n in range(5):
        try: return json.loads(urllib.request.urlopen(urllib.request.Request(u,data=data,headers=H),timeout=90).read())
        except Exception as e: err=e; time.sleep(int((getattr(e,'headers',None) or {}).get('Retry-After') or 0) or 8+10*n)
    print("échec",u[:80],err,flush=True); return {}
wd=lambda s:get("https://query.wikidata.org/sparql",urllib.parse.urlencode({"query":s,"format":"json"}).encode()).get("results",{}).get("bindings",[])
G={"Van Gogh":["Vincent van Gogh"],
"Monet":["Claude Monet"],
"Impressionnistes":["Pierre-Auguste Renoir","Camille Pissarro","Alfred Sisley","Paul Cézanne","Edgar Degas","Berthe Morisot","Édouard Manet","Georges Seurat","Paul Signac","Henri-Edmond Cross","Paul Gauguin","Childe Hassam"],
"Estampes japonaises":["Katsushika Hokusai","Utagawa Hiroshige"],
"Klimt et modernes":["Gustav Klimt","Egon Schiele","August Macke","Franz Marc","Amedeo Modigliani","Edvard Munch","Henri Rousseau","Félix Vallotton"],
"Abstrait":["Wassily Kandinsky","Paul Klee","Piet Mondrian","Robert Delaunay","Kazimir Malevich","Hilma af Klint","Theo van Doesburg"],
"Grands paysages":["J. M. W. Turner","Caspar David Friedrich","John Constable","Jean-Baptiste-Camille Corot","Ivan Aivazovsky","Albert Bierstadt","Frederic Edwin Church","Ivan Shishkin","Isaac Levitan","Arkhip Kuindzhi"],
"Maîtres anciens":["Johannes Vermeer","Pieter Bruegel the Elder","Canaletto","Rembrandt","Sandro Botticelli","Raphael","Hendrick Avercamp","Jacob van Ruisdael","Bernardo Bellotto"]}
BAD=re.compile(r"mart[yi]r|crucif|décapit|behead|massacre|déposition|entomb|lament|corps|cadavre|crâne|skull|nude|naked|\bnus?\b|\bnue?s\b|v[ée]nus|baigneu|bather|suicid|exécution|execution|enterrement|funeral|autoportrait|self-portrait|portrait|étude|study|sketch|esquisse|copy|copie|prostitu|odalis|bordel|brothel|viol\b|rape|judith|salom|holopherne|anatom|abattoir|b[œo]euf écorché|slaughter|drawing|dessin|prison|hôpital|hospital",re.I)
W={}
for g,A in G.items():
    n=0
    for a in A:
        s=get("https://www.wikidata.org/w/api.php?"+urllib.parse.urlencode({"action":"wbsearchentities","search":a,"language":"en","format":"json","limit":5})).get("search",[])
        s=[x for x in s if re.search(r"paint|artist|print|draughts|ukiyo",x.get("description",""),re.I)]
        if not s: print("introuvable",a); continue
        kind="" if g=="Estampes japonaises" else "?p wdt:P31 wd:Q3305213."
        rows=wd(f'''SELECT ?p ?img ?links ?aFr ?tFr ?tEn (YEAR(MIN(?date)) AS ?y) WHERE {{ ?p wdt:P170 wd:{s[0]["id"]}; wdt:P18 ?img; wikibase:sitelinks ?links. {kind}
 OPTIONAL{{?p wdt:P571 ?date}} OPTIONAL{{?p rdfs:label ?tFr FILTER(LANG(?tFr)="fr")}} OPTIONAL{{?p rdfs:label ?tEn FILTER(LANG(?tEn)="en")}} OPTIONAL{{wd:{s[0]["id"]} rdfs:label ?aFr FILTER(LANG(?aFr)="fr")}} }} GROUP BY ?p ?img ?links ?aFr ?tFr ?tEn''')
        for r in rows:
            v=lambda k:r.get(k,{}).get("value","")
            f=urllib.parse.unquote(v("img").split("/")[-1]).replace("_"," "); t=v("tFr") or v("tEn")
            if not t or re.match(r"^Q\d+$",t) or BAD.search(t+" "+v("tEn")): continue
            if "Caillebotte" in f: continue
            W.setdefault(f,{"g":g,"t":t[0].upper()+t[1:],"a":(v("aFr") or a)+(", "+v("y") if v("y") else ""),"n":int(v("links")),"fr":bool(v("tFr"))}); n+=1
        print(g,"|",a,"|",s[0]["id"],s[0].get("description","")[:40],"|",len(rows),flush=True); time.sleep(1)
for g,L in json.load(open("photos.json")).items():
    for f in L: W.setdefault(f,{"g":{"paysages":"Photos : nature","villes":"Photos : villes","espace":"Photos : espace"}[g],"photo":1,"n":0})
# Inutile de décrire 20 000 fichiers : les plus connus de chaque collection suffisent, et Commons limite le débit.
random.seed(7); K=[]
for g in {e["g"] for e in W.values()}:
    L=[f for f in W if W[f]["g"]==g]; random.shuffle(L); L.sort(key=lambda f:-W[f]["n"]); K+=L[:450]
print(len(W),"candidats,",len(K),"retenus",flush=True); info={}
for i in range(0,len(K),50):
    j=get("https://commons.wikimedia.org/w/api.php",urllib.parse.urlencode({"action":"query","format":"json","formatversion":2,"titles":"|".join("File:"+k for k in K[i:i+50]),"prop":"imageinfo","iiprop":"size|mime|extmetadata","iiextmetadatafilter":"Artist|LicenseShortName|ObjectName"}).encode())
    q=j.get("query",{}); back={x["to"]:x["from"] for x in q.get("normalized",[])}
    for p in q.get("pages",[]):
        if p.get("imageinfo"): info[back.get(p["title"],p["title"])[5:]]=p["imageinfo"][0]
    time.sleep(2)
print(len(info),"décrits",flush=True)
txt=lambda s:re.sub(r"\s+"," ",html.unescape(re.sub(r"<[^>]+>"," ",s or ""))).strip()
C={}
for f,e in W.items():
    i=info.get(f)
    if not i or i["mime"] not in("image/jpeg","image/png","image/tiff") or i["width"]<1800 or not 1.18<=i["width"]/i["height"]<=2.4: continue
    if e.get("photo"):
        m=i.get("extmetadata",{}); t=txt(re.sub(r"\.\w+$","",f)); t=re.sub(r"[_]+"," ",t); t=re.sub(r"\s*[-,(]?\s*(\d{4}[-.]\d\d[-.]\d\d|\d{6,}|DSC\w+|IMG\w+|edit\d*|\(?cropped\)?)\)?","",t,flags=re.I).strip(" -,")
        a=txt(m.get("Artist",{}).get("value","")) or "Wikimedia Commons"
        if len(t)<4 or re.search(r"map|diagram|animation|portrait|church interior|skelet",t,re.I): continue
        a=("NASA" if "NASA" in a else a[:60]); l=txt(m.get("LicenseShortName",{}).get("value",""))
        e={"g":e["g"],"t":t[:70],"a":"Photo "+a+(", "+l if l.startswith("CC BY") else ""),"n":0}
    C.setdefault(e["g"],[]).append({"f":f,"t":e["t"],"a":e["a"],"n":e["n"]})
out={}; random.seed(7)
for g in list(G)+["Photos : nature","Photos : villes","Photos : espace"]:
    L=C.get(g,[]); seen=set(); L2=[]
    if g.startswith("Photos"): random.shuffle(L)
    else: L.sort(key=lambda x:-x["n"])
    for x in L:
        k=(x["t"].lower(),x["a"])
        if k in seen: continue
        seen.add(k); L2.append(x)
    out[g]=[{k:x[k] for k in("f","t","a")} for x in L2[:200]]; print(g,len(L),"->",len(out[g]),[x["t"] for x in out[g][:4]],flush=True)
json.dump(out,open("catalogue.json","w"),ensure_ascii=False,separators=(",",":"))
