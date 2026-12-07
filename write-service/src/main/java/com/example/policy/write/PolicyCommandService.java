package com.example.policy.write;
import com.example.policy.shared.Events;
import com.example.policy.shared.NatsSubjects;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
@Service class PolicyCommandService {
 private final JdbcTemplate db; private final ObjectMapper json;
 PolicyCommandService(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
 record Result(UUID policyId,long version,String state){}
 @Transactional Result create(Map<String,Object> body) throws Exception {
   UUID policyId=UUID.randomUUID(), reasonId=UUID.randomUUID(); long version=1;
   // Never persist external payloads (PII / insurance-object master data) in Policy audit storage.
   Map<String,Object> auditBody=sanitizeForPolicyAudit(body);
   db.update("insert into reason(reason_id,reason_type,payload) values (?,?,?::jsonb)",reasonId,"CREATE",json.writeValueAsString(auditBody));
   db.update("insert into policy(policy_id,current_version,state,created_at,updated_at) values (?,?, 'TRANSIT',now(),now())",policyId,version);
   int externalCount=0;
   Object rawRelations=body.get("__relations");
   if(rawRelations instanceof List<?> relations) {
     for(Object raw:relations) {
       if(!(raw instanceof Map<?,?> relation)) throw new IllegalArgumentException("__relations items must be objects");
       String type=Objects.toString(relation.get("type"),null);
       if(type==null || type.isBlank()) throw new IllegalArgumentException("relation type is required");
       String requestedTarget=Objects.toString(relation.get("targetType"),"IMMUTABLE_VALUE").toUpperCase(Locale.ROOT);
       Object value=relation.get("value");
       if("CUSTOMER_PROFILE".equals(requestedTarget)) {
         externalCount++; UUID requestId=UUID.randomUUID();
         String partyType=Objects.toString(relation.get("partyType"),"PERSON").toUpperCase(Locale.ROOT);
         @SuppressWarnings("unchecked") Map<String,Object> rawAttrs=value instanceof Map<?,?> ? (Map<String,Object>)value : Map.of("value",value);
         Map<String,Object> cpsAttrs=new LinkedHashMap<>();
         rawAttrs.forEach((k,v)->cpsAttrs.put(k,Map.of("value",v,"source","POLICY","confidence",1.0)));
         var evt=new Events.PartyCreateRequested(requestId,policyId,type,partyType,cpsAttrs,Instant.now());
         db.update("insert into external_relation_request(request_id,policy_id,policy_version,relation_type,target_system,party_type,status,created_reason_id) values (?,?,?,?,?,?,'PENDING',?)",requestId,policyId,version,type,"CUSTOMER_PROFILE",partyType,reasonId);
         db.update("insert into outbox(event_id,subject,payload,status,created_at) values (?,?,?::jsonb,'NEW',now())",requestId,NatsSubjects.CPS_PARTY_CREATE_REQUESTED,json.writeValueAsString(evt));
       } else if("INSURANCE_OBJECT".equals(requestedTarget)) {
         externalCount++; UUID requestId=UUID.randomUUID();
         String objectType=Objects.toString(relation.get("objectType"),"GENERIC").toUpperCase(Locale.ROOT);
         @SuppressWarnings("unchecked") Map<String,Object> data=value instanceof Map<?,?> ? (Map<String,Object>)value : Map.of("value",value);
         var evt=new Events.InsuranceObjectCreateRequested(requestId,policyId,type,objectType,data,Instant.now());
         db.update("insert into external_relation_request(request_id,policy_id,policy_version,relation_type,target_system,object_type,status,created_reason_id) values (?,?,?,?,?,?,'PENDING',?)",requestId,policyId,version,type,"INSURANCE_OBJECT",objectType,reasonId);
         db.update("insert into outbox(event_id,subject,payload,status,created_at) values (?,?,?::jsonb,'NEW',now())",requestId,NatsSubjects.INSURANCE_OBJECT_CREATE_REQUESTED,json.writeValueAsString(evt));
       } else {
         UUID valueId=UUID.randomUUID();
         db.update("insert into immutable_value(value_id,value_type,payload,created_at) values (?,?,?::jsonb,now())",valueId,type,json.writeValueAsString(value));
         db.update("insert into relation(relation_id,policy_id,relation_type,target_type,target_id,valid_from,created_reason_id) values (?,?,?,'IMMUTABLE_VALUE',?,now(),?)",UUID.randomUUID(),policyId,type,valueId,reasonId);
       }
     }
   } else {
     throw new IllegalArgumentException("Canonical draft must contain __relations so data ownership is explicit");
   }
   if(externalCount==0){
     UUID eventId=UUID.randomUUID(); var evt=new Events.ProjectionRequested(eventId,policyId,version,Instant.now());
     db.update("insert into outbox(event_id,subject,payload,status,created_at) values (?,?,?::jsonb,'NEW',now())",eventId,NatsSubjects.PROJECTION_REQUESTED,json.writeValueAsString(evt));
   }
   return new Result(policyId,version,"TRANSIT");
 }
 @Transactional Result createResolved(Map<String,Object> body) throws Exception {
   UUID policyId = body.get("policyId") == null ? UUID.randomUUID() : UUID.fromString(body.get("policyId").toString());
   UUID reasonId=UUID.randomUUID(); long version=1;
   Object rawRelations=body.get("__relations");
   if(!(rawRelations instanceof List<?> relations)) throw new IllegalArgumentException("Resolved policy must contain __relations");

   // This endpoint is intentionally strict: external master-data payloads are forbidden.
   // Temporal (or another orchestrator) must resolve them before calling Policy Write Service.
   db.update("insert into reason(reason_id,reason_type,payload) values (?,?,?::jsonb)",reasonId,"CREATE_RESOLVED",json.writeValueAsString(body));
   db.update("insert into policy(policy_id,current_version,state,created_at,updated_at) values (?,?, 'TRANSIT',now(),now())",policyId,version);

   for(Object raw:relations) {
     if(!(raw instanceof Map<?,?> relation)) throw new IllegalArgumentException("__relations items must be objects");
     String type=Objects.toString(relation.get("type"),null);
     if(type==null || type.isBlank()) throw new IllegalArgumentException("relation type is required");
     String targetType=Objects.toString(relation.get("targetType"),"IMMUTABLE_VALUE").toUpperCase(Locale.ROOT);

     if("EXTERNAL".equals(targetType)) {
       String targetSystem=Objects.toString(relation.get("targetSystem"),null);
       String targetIdRaw=Objects.toString(relation.get("targetId"),null);
       if(targetSystem==null || targetSystem.isBlank()) throw new IllegalArgumentException("targetSystem is required for EXTERNAL relation " + type);
       if(targetIdRaw==null || targetIdRaw.isBlank()) throw new IllegalArgumentException("targetId is required for EXTERNAL relation " + type);
       if(relation.containsKey("value")) throw new IllegalArgumentException("EXTERNAL relation must not contain value payload: " + type);
       UUID targetId=UUID.fromString(targetIdRaw);
       db.update("insert into relation(relation_id,policy_id,relation_type,target_type,target_system,target_id,valid_from,created_reason_id) values (?,?,?,'EXTERNAL',?,?,now(),?)",
               UUID.randomUUID(),policyId,type,targetSystem.toUpperCase(Locale.ROOT),targetId,reasonId);
     } else if("IMMUTABLE_VALUE".equals(targetType)) {
       if(!relation.containsKey("value")) throw new IllegalArgumentException("value is required for IMMUTABLE_VALUE relation " + type);
       UUID valueId=UUID.randomUUID();
       db.update("insert into immutable_value(value_id,value_type,payload,created_at) values (?,?,?::jsonb,now())",valueId,type,json.writeValueAsString(relation.get("value")));
       db.update("insert into relation(relation_id,policy_id,relation_type,target_type,target_id,valid_from,created_reason_id) values (?,?,?,'IMMUTABLE_VALUE',?,now(),?)",UUID.randomUUID(),policyId,type,valueId,reasonId);
     } else {
       throw new IllegalArgumentException("Resolved endpoint accepts only EXTERNAL or IMMUTABLE_VALUE targetType, got " + targetType);
     }
   }

   UUID eventId=UUID.randomUUID();
   var evt=new Events.ProjectionRequested(eventId,policyId,version,Instant.now());
   db.update("insert into outbox(event_id,subject,payload,status,created_at) values (?,?,?::jsonb,'NEW',now())",eventId,NatsSubjects.PROJECTION_REQUESTED,json.writeValueAsString(evt));
   return new Result(policyId,version,"TRANSIT");
 }
 private Map<String,Object> sanitizeForPolicyAudit(Map<String,Object> body){
   Map<String,Object> result=new LinkedHashMap<>();
   Object rr=body.get("__relations");
   if(rr instanceof List<?> relations){
     List<Object> clean=new ArrayList<>();
     for(Object raw:relations){
       if(raw instanceof Map<?,?> r){
         Map<String,Object> c=new LinkedHashMap<>();
         r.forEach((k,v)->{ if(!"value".equals(String.valueOf(k))) c.put(String.valueOf(k),v); });
         String target=Objects.toString(r.get("targetType"),"IMMUTABLE_VALUE");
         if("IMMUTABLE_VALUE".equalsIgnoreCase(target) && r.containsKey("value")) c.put("value",r.get("value"));
         clean.add(c);
       }
     }
     result.put("__relations",clean);
   }
   return result;
 }
 @Transactional Result correct(UUID policyId,Map<String,Object> body) throws Exception {
   var row=db.queryForMap("select current_version,state from policy where policy_id=? for update",policyId);
   if(!"READY".equals(row.get("state"))) throw new IllegalStateException("Policy is TRANSIT and cannot be changed");
   long version=((Number)row.get("current_version")).longValue()+1; UUID reasonId=UUID.randomUUID(),eventId=UUID.randomUUID();
   db.update("insert into reason(reason_id,reason_type,payload) values (?,?,?::jsonb)",reasonId,"CORRECTION",json.writeValueAsString(body));
   for(var e:body.entrySet()) { db.update("update relation set valid_to=now(),closed_reason_id=? where policy_id=? and relation_type=? and valid_to is null",reasonId,policyId,e.getKey()); UUID valueId=UUID.randomUUID(); db.update("insert into immutable_value(value_id,value_type,payload,created_at) values (?,?,?::jsonb,now())",valueId,e.getKey(),json.writeValueAsString(e.getValue())); db.update("insert into relation(relation_id,policy_id,relation_type,target_type,target_id,valid_from,created_reason_id) values (?,?,?,'IMMUTABLE_VALUE',?,now(),?)",UUID.randomUUID(),policyId,e.getKey(),valueId,reasonId); }
   db.update("update policy set current_version=?,state='TRANSIT',updated_at=now() where policy_id=?",version,policyId);
   var evt=new Events.ProjectionRequested(eventId,policyId,version,Instant.now()); db.update("insert into outbox(event_id,subject,payload,status,created_at) values (?,?,?::jsonb,'NEW',now())",eventId,"policy.projection.requested",json.writeValueAsString(evt));
   return new Result(policyId,version,"TRANSIT");
 }
 Map<String,Object> status(UUID id){return db.queryForMap("select policy_id,current_version,state,updated_at from policy where policy_id=?",id);}
}
