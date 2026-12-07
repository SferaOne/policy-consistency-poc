#!/usr/bin/env python3
import json, random, time, urllib.request, urllib.error, traceback
from datetime import date, timedelta
from faker import Faker

fake=Faker('ru_RU'); Faker.seed(20261001); random.seed(20261001)
WRITE='http://localhost:8080'; READ='http://localhost:8081'
LINES=['OSAGO']*4+['KASKO']*4+['MORTGAGE']*3+['PROPERTY']*3+['NS']*3+['KNS']*3

def money(a=1000,b=1000000): return round(random.uniform(a,b),2)
def person(): return {'fullName':fake.name(),'birthDate':fake.date_of_birth(minimum_age=18,maximum_age=70).isoformat()}
def vehicle(): return {'owner':fake.name(),'brand':random.choice(['LADA','KIA','BMW','TOYOTA','GEELY']),'model':fake.lexify('Model ????').upper(),'vin':fake.bothify('??###########????').upper(),'year':random.randint(2015,2026),'power':random.randint(80,300)}
def risk(name=None): return {'name':name or random.choice(['Пожар','Ущерб','Смерть НС','Инвалидность НС','Залив']),'sum':money(100000,5000000),'currency':'RUB'}
def header(line):
    start=date.today()+timedelta(days=random.randint(-60,30)); end=start+timedelta(days=365)
    return {'line':line,'number':f'{random.randint(100,999)}-{random.randint(10,99)}-{random.randint(100000,999999)}-26','status':'Действует','issueDate':str(start),'startDate':str(start),'endDate':str(end),'premium':{'amount':money(1000,50000),'currency':'RUB'}}
def rel(t,v): return {'type':t,'value':v}

def make(line):
    rs=[rel('POLICY_HEADER',header(line)),rel('POLICY_HOLDER',person()),rel('SALES_CONTEXT',{'channel':random.choice(['Direct Интернет','Брокеры','Bancassurance','Розничные посредники']),'manager':fake.name()})]
    if line in ('OSAGO','KASKO'):
        rs.append(rel('INSURED_OBJECT',vehicle()))
        for _ in range(random.randint(1,3)): rs.append(rel('DRIVER',{'fullName':fake.name(),'age':random.randint(20,65),'experience':random.randint(1,40)}))
        if line=='KASKO':
            for n in ['Ущерб','Хищение/угон']: rs.append(rel('RISK',risk(n)))
            rs.append(rel('OPTION',{'name':'Аварийный комиссар','enabled':random.choice([True,False])}))
    elif line=='MORTGAGE':
        bank={'name':random.choice(['Газпромбанк','Сбербанк','ВТБ']),'creditEndDate':str(date.today()+timedelta(days=365*random.randint(5,20)))}
        rs.append(rel('MORTGAGE_ATTRIBUTES',bank))
        for obj in ['Квартира','Земля']:
            oid=fake.uuid4(); rs.append(rel('INSURED_OBJECT',{'objectId':oid,'type':obj,'address':fake.address()}))
            for n in ['Пожар','Залив','Противоправные действия третьих лиц']: rs.append(rel('RISK',{'objectId':oid,**risk(n)}))
        rs.append(rel('INSURED_PERSON',person()))
    elif line=='PROPERTY':
        rs.append(rel('PROPERTY_ATTRIBUTES',{'beneficiary':fake.name(),'address':fake.address()}))
        for obj in ['Внутренняя отделка','Движимое имущество']:
            oid=fake.uuid4(); rs.append(rel('INSURED_OBJECT',{'objectId':oid,'name':obj}))
            for n in ['Кража','Повреждение водой']: rs.append(rel('RISK',{'objectId':oid,**risk(n)}))
    elif line in ('NS','KNS'):
        rs.append(rel('INSURED_PERSON',person()))
        rs.append(rel('COVERAGE',{'name':random.choice(['24 часа','Спорт + дорога','Только работа']),'sport':random.choice(['Футбол','Плавание',None])}))
        for n in ['Смерть НС','Инвалидность НС','Временная нетрудоспособность НС']: rs.append(rel('RISK',risk(n)))
        if line=='KNS': rs.append(rel('PROGRAM',{'name':'НС Интернет','agreementId':random.randint(100,999)}))
    return {'source':'faker','insuranceType':line,'__relations':rs}

def request(method,url,data=None):
    raw=None if data is None else json.dumps(data,ensure_ascii=False).encode()
    req=urllib.request.Request(url,data=raw,method=method,headers={'Content-Type':'application/json'})
    try:
        with urllib.request.urlopen(req,timeout=10) as r:
            return json.load(r)
    except urllib.error.HTTPError as e:
        body=e.read().decode('utf-8',errors='replace')
        raise RuntimeError(f'HTTP {e.code} {method} {url}\nResponse body: {body}') from e
    except urllib.error.URLError as e:
        raise RuntimeError(f'Connection error {method} {url}: {e.reason}') from e

def wait_ready(pid,timeout=30):
    until=time.time()+timeout
    while time.time()<until:
        st=request('GET',f'{WRITE}/api/policies/{pid}/status')
        if st['state']=='READY': return st
        time.sleep(.25)
    raise TimeoutError(pid)

""""
def normalize_document(proj):
    doc=proj.get('document',proj)
    if isinstance(doc,str):
        try: doc=json.loads(doc)
        except json.JSONDecodeError: pass
    return doc
"""

def normalize_document(proj):
    doc = proj.get('document')

    if doc is None:
        return {}

    # PostgreSQL/R2DBC JSONB wrapper:
    # {
    #   "type": "jsonb",
    #   "value": "{\"POLICY_HEADER\": {...}, ...}",
    #   "null": false
    # }
    if isinstance(doc, dict) and 'value' in doc:
        doc = doc['value']

    # JSONB value приходит строкой — десериализуем
    if isinstance(doc, str):
        try:
            doc = json.loads(doc)
        except json.JSONDecodeError as e:
            raise ValueError(
                f'Cannot deserialize projection document JSON: {e}; '
                f'document={doc[:500]}'
            ) from e

    if not isinstance(doc, dict):
        raise ValueError(
            f'Unexpected projection document type: '
            f'{type(doc).__name__}; value={doc!r}'
        )

    return doc


def relation_counts(doc):
    if not isinstance(doc,dict): return {}
    return {k:(len(v) if isinstance(v,list) else 1) for k,v in doc.items() if k not in ('policyId','version')}

def print_failure(item):
    print('  --- FAILURE CONTEXT ---')
    print(f"  stage: {item.get('stage')}")
    if item.get('policyId'): print(f"  policyId: {item['policyId']}")
    if item.get('reason'): print(f"  reason: {item['reason']}")
    if item.get('writeStatus') is not None: print('  writeStatus:',json.dumps(item['writeStatus'],ensure_ascii=False,default=str))
    if item.get('projection') is not None: print('  projection:',json.dumps(item['projection'],ensure_ascii=False,default=str))
    if item.get('expectedRelations') is not None: print('  expectedRelations:',json.dumps(item['expectedRelations'],ensure_ascii=False))
    if item.get('actualRelations') is not None: print('  actualRelations:  ',json.dumps(item['actualRelations'],ensure_ascii=False))
    if item.get('relationDiff'):
        print('  relationDiff:')
        for k,v in item['relationDiff'].items(): print(f"    {k}: expected={v['expected']}, actual={v['actual']}")
    if item.get('error'): print('  error:',item['error'])
    print('  -----------------------')

def main():
    report=[]; generated=[]
    for i,line in enumerate(LINES,1):
        payload=make(line); generated.append(payload)
        item={'n':i,'line':line,'ok':False,'stage':'create'}
        try:
            created=request('POST',f'{WRITE}/api/policies',payload); pid=created['policyId']; item['policyId']=pid; item['created']=created
            item['stage']='wait-ready'
            st=wait_ready(pid); item['writeStatus']=st
            item['stage']='read-projection'
            proj=request('GET',f'{READ}/api/projections/{pid}');item['projection']=proj
            expected={}
            for r in payload['__relations']: expected[r['type']]=expected.get(r['type'],0)+1
            doc=normalize_document(proj); actual=relation_counts(doc)
            item['expectedRelations']=expected; item['actualRelations']=actual
            write_version=st.get('current_version',st.get('currentVersion'))
            projection_version=proj.get('version')
            version_ok=write_version==projection_version
            diff={k:{'expected':v,'actual':actual.get(k,0)} for k,v in expected.items() if actual.get(k,0)!=v}
            unexpected={k:{'expected':0,'actual':v} for k,v in actual.items() if k not in expected}
            diff.update(unexpected); item['relationDiff']=diff
            item['versionCheck']={'write':write_version,'projection':projection_version,'ok':version_ok}
            item['ok']=version_ok and not diff
            item['stage']='validation'
            if not version_ok: item['reason']=f'version mismatch: write={write_version}, projection={projection_version}'
            elif diff: item['reason']='relation cardinality mismatch'
            else: item['reason']='OK'
            print(f'{i:02d}/20 {line:8s} {pid} ' + ('OK' if item['ok'] else 'FAIL'))
            if not item['ok']: print_failure(item)
        except Exception as e:
            item['reason']='exception while executing load/projection check'; item['error']=f'{type(e).__name__}: {e}'; item['traceback']=traceback.format_exc()
            print(f"{i:02d}/20 {line:8s} {item.get('policyId','-')} FAIL")
            print_failure(item)
        report.append(item)
    with open('generated-policies.json','w',encoding='utf8') as f: json.dump(generated,f,ensure_ascii=False,indent=2)
    with open('load-report.json','w',encoding='utf8') as f: json.dump(report,f,ensure_ascii=False,indent=2,default=str)
    failed=[x for x in report if not x['ok']]
    print(f'\nSummary: {len(report)-len(failed)} OK, {len(failed)} FAIL')
    if failed:
        print('Failed policies:', ', '.join(f"#{x['n']} {x['line']} {x.get('policyId','-')} [{x.get('stage')}]" for x in failed))
        print('Full diagnostics: scripts/load-report.json')
        raise SystemExit(2)
    print('All 20 policies projected successfully')
if __name__=='__main__': main()
