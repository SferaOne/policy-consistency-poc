#!/usr/bin/env python3
import json,time,requests
WRITE='http://localhost:8080'; READ='http://localhost:8081'; CPS='http://localhost:8090'; IOS='http://localhost:8092'
payload={'__relations':[
 {'type':'POLICY_HEADER','value':{'line':'OSAGO','number':'FULL-DECOMP-001','status':'ISSUED'}},
 {'type':'POLICY_HOLDER','targetType':'CUSTOMER_PROFILE','partyType':'PERSON','value':{'fullName':'Иванов Иван Иванович','birthDate':'1987-02-27','inn':'401570610924','snils':'17416347571','phone':'79036400102','identityCard':{'docType':'12','series':'6106','number':'394093'}}},
 {'type':'OWNER','targetType':'CUSTOMER_PROFILE','partyType':'PERSON','value':{'fullName':'Иванов Иван Иванович','birthDate':'1987-02-27','inn':'401570610924'}},
 {'type':'INSURED_OBJECT','targetType':'INSURANCE_OBJECT','objectType':'VEHICLE','value':{'vin':'3FA6P0HRXDR131487','licensePlate':'Е382МО177','writtenMake':'Mercedes-Benz','writtenModel':'E55AMG','productionYear':2015,'vehicleDocument':{'docType':'31','series':'99АА','number':'794614'}}},
 {'type':'RATES','value':{'tb':5436,'kt':1.9,'kbm':0.5,'ko':1,'kvs':1.62,'km':1.2,'ks':1}},
 {'type':'POLICY_TERMS','value':{'effectiveDate':'2026-10-06','expirationDate':'2027-10-05','premiumAmount':10039.2}}
]}
r=requests.post(WRITE+'/api/policies',json=payload,timeout=15);r.raise_for_status(); c=r.json();pid=c['policyId'];print('policy',pid)
for _ in range(120):
 st=requests.get(f'{WRITE}/api/policies/{pid}',timeout=10).json();print('state',st['state'])
 if st['state']=='READY':break
 time.sleep(.5)
else:raise TimeoutError('Policy did not become READY')
p=requests.get(f'{READ}/api/projections/{pid}',timeout=10);p.raise_for_status();print(json.dumps(p.json(),ensure_ascii=False,indent=2))
