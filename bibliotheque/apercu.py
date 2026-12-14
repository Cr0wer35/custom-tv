"""Planche-contact d'une partie du catalogue. Usage : apercu.py <dossier> <collection> <début> <nombre>"""
import json,sys,urllib.request,urllib.parse,io,time,os,hashlib
from PIL import Image,ImageDraw
d,c,a,n=sys.argv[1],sys.argv[2],int(sys.argv[3]),int(sys.argv[4])
L=json.load(open("catalogue.json"))[c][a:a+n]; W=8; S=Image.new("RGB",(W*245,-(-len(L)//W)*185),"black"); D=ImageDraw.Draw(S)
for i,x in enumerate(L):
    p=d+"/"+hashlib.md5(x["f"].encode()).hexdigest()+".jpg"
    for k in range(4):
        if os.path.exists(p): break
        try: b=urllib.request.urlopen(urllib.request.Request("https://commons.wikimedia.org/wiki/Special:FilePath/"+urllib.parse.quote(x["f"])+"?width=250",headers={"User-Agent":"catalogue-tableaux/1.0"}),timeout=40).read(); open(p,"wb").write(b); time.sleep(.4)
        except Exception as e: time.sleep(5)
    if not os.path.exists(p): continue
    try: im=Image.open(p).convert("RGB")
    except Exception: continue
    im.thumbnail((240,165)); S.paste(im,(i%W*245,i//W*185)); D.text((i%W*245+2,i//W*185+167),f"{a+i} "+x["t"][:34].encode("latin-1","ignore").decode("latin-1"),fill="white")
S.save(d+"/planche-"+c.replace(" ","").replace(":","")+".png")
