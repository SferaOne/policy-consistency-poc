#!/usr/bin/env python3
import argparse, json, random, time, uuid
from collections import Counter
from datetime import date, timedelta
import requests
from faker import Faker

fake = Faker("ru_RU")
WRITE="http://localhost:8080"; READ="http://localhost:8081"

RULES=[
 (0,17,["AMBULATORY","PEDIATRICS","EMERGENCY","DENTISTRY"]),
 (18,39,["AMBULATORY","EMERGENCY","DENTISTRY"]),
 (40,59,["AMBULATORY","EMERGENCY","DENTISTRY","CARDIOLOGY","CHECKUP_40_PLUS"]),
 (60,120,["AMBULATORY","EMERGENCY","CARDIOLOGY","CHECKUP_60_PLUS","HOME_VISIT"])
]
NAMES={
 "AMBULATORY":"Амбулаторно-поликлиническая помощь","PEDIATRICS":"Педиатрическая помощь",
 "EMERGENCY":"Скорая и неотложная медицинская помощь","DENTISTRY":"Стоматология",
 "CARDIOLOGY":"Кардиология","CHECKUP_40_PLUS":"Профосмотр 40+",
 "CHECKUP_60_PLUS":"Профосмотр 60+","HOME_VISIT":"Вызов врача на дом"
}
def risks(age):
    return next(x for a,b,x in RULES if a<=age<=b)
def rel(t,v): return {"type":t,"targetType":"IMMUTABLE_VALUE","value":v}
def birth(age,on):
    d=fake.date_between(date(on.year-age-1,on.month,on.day)+timedelta(days=1),date(on.year-age,on.month,on.day))
    actual=on.year-d.year-((on.month,on.day)<(d.month,d.day))
    return d,actual
def generate(n,seed):
    Faker.seed(seed); random.seed(seed); start=date.today(); end=start+timedelta(days=364)
    buckets=[(5,17),(18,39),(40,59),(60,78)]
    ages=[random.randint(*buckets[i]) for i in range(min(n,4))]
    while len(ages)<n: ages.append(random.randint(*random.choice(buckets)))
    random.shuffle(ages)
    rr=[
      rel("POLICY_HEADER",{"line":"DMS_COLLECTIVE","number":f"DMS-{start.year}-{fake.random_number(8,True)}","status":"Действует","issueDate":start.isoformat(),"startDate":start.isoformat(),"endDate":end.isoformat(),"insuredCount":n}),
      rel("POLICY_HOLDER",{"organizationId":str(uuid.uuid4()),"type":"LEGAL_ENTITY","name":fake.company(),"inn":str(fake.random_number(10,True))}),
      rel("SALES_CONTEXT",{"channel":"Corporate","manager":fake.name(),"department":"Корпоративное страхование"})
    ]
    for a in ages:
        d,a=birth(a,start); pid=str(uuid.uuid4())
        rr.append(rel("INSURED_PERSON",{"personId":pid,"fullName":fake.name(),"birthDate":d.isoformat(),"age":a}))
        for code in risks(a):
            rr.append(rel("RISK",{"riskCode":code,"name":NAMES[code],"insuredPersonId":pid,"ageAtPolicyStart":a}))
    return {"reason":{"type":"CREATE","payload":{"source":"faker-collective-dms"}},"__relations":rr}
def req(method,url,payload=None):
    r=requests.request(method,url,json=payload,timeout=15)
    if not r.ok: raise RuntimeError(f"{method} {url}: HTTP {r.status_code}: {r.text[:1500]}")
    return r.json()
def normalize(proj):
    d=proj.get("document")
    if isinstance(d,dict) and "value" in d: d=d["value"]
    if isinstance(d,str): d=json.loads(d)
    if not isinstance(d,dict): raise ValueError(f"Unexpected document: {d!r}")
    return d
def counts(doc):
    return {k:(len(v) if isinstance(v,list) else 1) for k,v in doc.items() if k not in {"policyId","version"}}
def wait_ready(pid,timeout=30):
    end=time.time()+timeout; last=None
    while time.time()<end:
        last=req("GET",f"{WRITE}/api/policies/{pid}")
        if last.get("state")=="READY": return last
        time.sleep(.25)
    raise TimeoutError(f"READY timeout: {last}")
def main():
    p=argparse.ArgumentParser(); p.add_argument("--persons",type=int,default=20); p.add_argument("--seed",type=int,default=20261001); p.add_argument("--generate-only",action="store_true"); a=p.parse_args()
    payload=generate(a.persons,a.seed)
    expected=dict(Counter(x["type"] for x in payload["__relations"]))
    open("collective-dms.generated.json","w",encoding="utf8").write(json.dumps(payload,ensure_ascii=False,indent=2))
    print("expected:",expected)
    if a.generate_only:return
    created=req("POST",f"{WRITE}/api/policies",payload); pid=created["policyId"]; st=wait_ready(pid)
    proj=req("GET",f"{READ}/api/projections/{pid}"); doc=normalize(proj); actual=counts(doc)
    errors=[]
    if expected!=actual: errors.append(f"cardinality expected={expected}, actual={actual}")
    people={x["personId"]:x for x in ([doc.get("INSURED_PERSON")] if isinstance(doc.get("INSURED_PERSON"),dict) else doc.get("INSURED_PERSON",[]))}
    risklist=[doc.get("RISK")] if isinstance(doc.get("RISK"),dict) else doc.get("RISK",[])
    byperson={}
    for r in risklist: byperson.setdefault(r.get("insuredPersonId"),[]).append(r.get("riskCode"))
    for pid2,person in people.items():
        e=set(risks(int(person["age"]))); x=set(byperson.get(pid2,[]))
        if e!=x: errors.append(f"{person['fullName']} age={person['age']}: expected={sorted(e)}, actual={sorted(x)}")
    wv=st.get("current_version",st.get("currentVersion"))
    if wv!=proj.get("version"): errors.append(f"version write={wv}, projection={proj.get('version')}")
    report={"policyId":pid,"writeStatus":st,"expectedRelations":expected,"actualRelations":actual,"errors":errors,"ok":not errors}
    open("collective-dms.report.json","w",encoding="utf8").write(json.dumps(report,ensure_ascii=False,indent=2))
    print("policy:",pid); print("actual:",actual); print("RESULT:","OK" if not errors else "FAIL")
    for e in errors: print(" -",e)
if __name__=="__main__": main()
