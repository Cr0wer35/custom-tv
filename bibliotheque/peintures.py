"""Interroge Wikidata : peintures connues, artiste mort avant 1955, image disponible sur Commons."""
import json,urllib.request,urllib.parse,collections,time
def q(s):
    for k in range(3):
        try: return json.loads(urllib.request.urlopen(urllib.request.Request("https://query.wikidata.org/sparql",data=urllib.parse.urlencode({"query":s,"format":"json"}).encode(),headers={"User-Agent":"catalogue-tableaux/1.0"}),timeout=90).read())["results"]["bindings"]
        except Exception as e: print("essai",k,e); time.sleep(5)
    return []
def base(cond,links): return q(f"""SELECT ?p ?img ?links ?aFr ?aEn ?tFr ?tEn (YEAR(SAMPLE(?date)) AS ?y) (GROUP_CONCAT(DISTINCT STRAFTER(STR(?m),"entity/");separator=",") AS ?mov) (GROUP_CONCAT(DISTINCT STRAFTER(STR(?g),"entity/");separator=",") AS ?gen) WHERE {{
 {cond} ?p wdt:P18 ?img; wikibase:sitelinks ?links; wdt:P170 ?a. FILTER(?links>={links}) ?a wdt:P570 ?d. FILTER(YEAR(?d)<1955)
 OPTIONAL{{?p wdt:P571 ?date}} OPTIONAL{{?p wdt:P136 ?g}} OPTIONAL{{?a wdt:P135 ?m}}
 OPTIONAL{{?p rdfs:label ?tFr FILTER(LANG(?tFr)="fr")}} OPTIONAL{{?p rdfs:label ?tEn FILTER(LANG(?tEn)="en")}}
 OPTIONAL{{?a rdfs:label ?aFr FILTER(LANG(?aFr)="fr")}} OPTIONAL{{?a rdfs:label ?aEn FILTER(LANG(?aEn)="en")}}
}} GROUP BY ?p ?img ?links ?aFr ?aEn ?tFr ?tEn""")
R={}
def add(rows,tag):
    for r in rows:
        v=lambda k:r.get(k,{}).get("value","")
        e=R.setdefault(v("p").split("/")[-1],{"img":urllib.parse.unquote(v("img").split("/")[-1]),"links":int(v("links")),"a":v("aFr") or v("aEn"),"t":v("tFr") or v("tEn"),"fr":bool(v("tFr")),"y":v("y"),"mov":v("mov"),"gen":v("gen"),"tags":[]})
        if tag not in e["tags"]: e["tags"].append(tag)
    print(tag,len(rows),"total",len(R),flush=True)
P="?p wdt:P31 wd:Q3305213."
add(base(P,5),"connu")
for g,t in (("Q191163","paysage"),("Q158607","marine"),("Q170571","nature morte"),("Q2414609","veduta"),("Q1935974","ville")): add(base(P+f"?p wdt:P136 wd:{g}.",1),t)
add(base("VALUES ?a {wd:Q5586 wd:Q200798 wd:Q467337 wd:Q335022 wd:Q1370850 wd:Q1346177}",0),"japon")
add(base("VALUES ?a {wd:Q61064 wd:Q44007 wd:Q151803 wd:Q131680 wd:Q164683 wd:Q153739 wd:Q235281 wd:Q157541 wd:Q312616 wd:Q33981 wd:Q160422}"+P,0),"moderne")
json.dump(R,open("peintures.json","w"),ensure_ascii=False)
print(collections.Counter(m for e in R.values() for m in e["mov"].split(",")).most_common(25))
