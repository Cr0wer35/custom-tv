"""Écarte les œuvres introuvables ou trop sombres, met les favoris en tête et embarque les premières dans l'appli.
Usage : trier.py <dossier des aperçus> [collection…]   (sans collection : toutes)"""
import json,sys,urllib.request,urllib.parse,urllib.error,time,os,hashlib,io
from PIL import Image,ImageStat
D=sys.argv[1]; ASSETS="../accueil/assets"; UA={"User-Agent":"catalogue-tableaux/1.0"}
brut=json.load(open("catalogue-brut.json"))
# Original de 696 Mo, que Commons refuse de réduire : autre reproduction du même tableau.
SWAP={"Van Gogh - Starry Night - Google Art Project.jpg":"Van Gogh - Starry Night 2.jpg"}
for l in brut.values():
    for x in l: x["f"]=SWAP.get(x["f"],x["f"])
# Choix faits à l'œil sur les planches : œuvres écartées (nus, scènes dures, schémas, cadres visibles), têtes de liste, titres français.
CHOIX=json.load(open("choix.json"))
for c,l in CHOIX["ajouts"].items(): brut[c]=l+brut[c]
only=sys.argv[2:] or list(brut)
FAV=["La Nuit étoilée","Amandier en fleurs","Iris","Champ de blé aux corbeaux","Le Café de nuit","La Maison jaune","La Vigne rouge","Ferme en Provence","Le Mûrier","Le Champ de blé vert avec cyprès","La Méridienne","Verger en fleur avec vue d'Arles","Champs de fleurs en Hollande","Vase de roses","Wheatfield under Thunderclouds","La Moisson","Poppy field","Chaumières à Auvers-sur-Oise"]
FR={"Wheatfield under Thunderclouds":"Champ de blé sous un ciel d'orage","Poppy field":"Champ de coquelicots","Landscape with Dunes":"Paysage avec dunes","Outskirts of Paris":"Aux abords de Paris"}
def grab(f,w):
    for n in range(6):
        try: return urllib.request.urlopen(urllib.request.Request("https://commons.wikimedia.org/wiki/Special:FilePath/"+urllib.parse.quote(f)+"?width=%d"%w,headers=UA),timeout=60).read()
        except urllib.error.HTTPError as e:
            if e.code!=429: return None
            time.sleep(int(e.headers.get("Retry-After") or 0) or 10+10*n)
        except Exception: time.sleep(5)
def look(f):
    p=D+"/"+hashlib.md5(f.encode()).hexdigest()+".jpg"
    if not os.path.exists(p):
        b=grab(f,250); time.sleep(.4)
        if not b: return None
        open(p,"wb").write(b)
    try: im=Image.open(p).convert("RGB").resize((64,40))
    except Exception: return None
    l=ImageStat.Stat(im.convert("L")).mean[0]; s=ImageStat.Stat(im.convert("HSV")).mean[1]
    return l,s
def key(f):
    h=0; u=f.encode("utf-16-be")
    for i in range(0,len(u),2): h=(h*31+u[i]*256+u[i+1])&0xffffffff
    return "%x-%d"%(h,len(u)//2)
out=json.load(open("catalogue.json")) if os.path.exists("catalogue.json") else {}
for c in only:
    keep=[]; lost=dark=0
    ecartes=set(CHOIX["ecarter"].get(c,[])); tete=CHOIX["en_tete"].get(c,[])
    for x in brut[c]:
        if x["f"] in ecartes: continue
        v=look(x["f"])
        if not v: lost+=1; continue
        # Les nuits bleues restent : on n'écarte que ce qui est sombre ET terne, ou presque noir.
        if "espace" not in c and (v[0]<48 or v[0]<85 and v[1]<120) and x["t"] not in FAV and x["f"] not in tete: dark+=1; continue
        keep.append(dict(x,t=CHOIX["titres"].get(x["f"]) or FR.get(x["t"],x["t"])))
    if c=="Van Gogh":
        fav=[FR.get(t,t) for t in FAV]; keep.sort(key=lambda x:fav.index(x["t"].replace(" sur le Rhône","")) if x["t"].replace(" sur le Rhône","") in fav else 99)
    if tete: keep.sort(key=lambda x:tete.index(x["f"]) if x["f"] in tete else 99)
    out[c]=keep; print(c,len(brut[c]),"->",len(keep),"| introuvables",lost,"| sombres",dark,flush=True)
out={c:out[c] for c in brut}
json.dump(out,open("catalogue.json","w"),ensure_ascii=False,separators=(",",":"))
json.dump(out,open(ASSETS+"/catalogue.json","w"),ensure_ascii=False,separators=(",",":"))
if os.environ.get("SEC"): sys.exit()
os.makedirs(ASSETS+"/oeuvres",exist_ok=True)
for c in only:
    for x in out[c][:20 if c=="Van Gogh" else 8]:
        p=ASSETS+"/oeuvres/"+key(x["f"])+".jpg"
        if os.path.exists(p): continue
        b=grab(x["f"],1920); time.sleep(1)
        if not b: print("pas d'image en grand :",x["f"]); continue
        im=Image.open(io.BytesIO(b)).convert("RGB"); im.save(p,quality=88); print("embarquée",x["t"],im.size,flush=True)
garde={key(x["f"])+".jpg" for l in out.values() for x in l}
for f in os.listdir(ASSETS+"/oeuvres"):
    if f not in garde: os.remove(ASSETS+"/oeuvres/"+f); print("retirée de l'appli",f)
