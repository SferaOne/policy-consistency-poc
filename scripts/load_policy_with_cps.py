#!/usr/bin/env python3
import json,time,requests
WRITE='http://localhost:8080'; READ='http://localhost:8081'
payload={
  '__relations':[
    {'type':'POLICY_HEADER','value':{'line':'DMS','number':'DMS-CPS-001','status':'ISSUED'}},
    {'type':'POLICY_HOLDER','targetType':'CUSTOMER_PROFILE','partyType':'LEGAL_ENTITY','value':{'name':'ООО Тестовый работодатель','inn':'7812345678'}},
    {'type':'INSURED_PERSON','targetType':'CUSTOMER_PROFILE','partyType':'PERSON','value':{'fullName':'Иванов Иван Иванович','birthDate':'1985-04-12','phone':'+79990000001'}},
    {'type':'INSURED_PERSON','targetType':'CUSTOMER_PROFILE','partyType':'PERSON','value':{'fullName':'Петрова Анна Сергеевна','birthDate':'1972-09-03','phone':'+79990000002'}},
    {'type':'RISK','value':{'riskCode':'AMBULATORY','name':'Амбулаторно-поликлиническая помощь'}}
  ]
}
r=requests.post(WRITE+'/api/policies',json=payload,timeout=15);r.raise_for_status(); created=r.json(); pid=created['policyId'];print('policy',pid,created)
for _ in range(120):
 s=requests.get(f'{WRITE}/api/policies/{pid}',timeout=10);s.raise_for_status(); st=s.json(); print('state',st.get('state'))
 if st.get('state')=='READY': break
 time.sleep(.5)
else: raise TimeoutError('Policy did not become READY')
p=requests.get(f'{READ}/api/projections/{pid}',timeout=10);p.raise_for_status(); print(json.dumps(p.json(),ensure_ascii=False,indent=2))
