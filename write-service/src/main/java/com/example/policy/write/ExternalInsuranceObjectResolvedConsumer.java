package com.example.policy.write;
import com.example.policy.shared.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.nats.client.*; import io.nats.client.api.*; import jakarta.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate; import org.springframework.stereotype.Component; import org.springframework.transaction.annotation.Transactional;
import java.time.Duration; import java.time.Instant; import java.util.*;
@Component class ExternalInsuranceObjectResolvedConsumer {
 private final Connection nats; private final ObjectMapper json; private final JdbcTemplate db; private JetStreamSubscription sub; private Thread worker;
 ExternalInsuranceObjectResolvedConsumer(Connection n,ObjectMapper j,JdbcTemplate d){nats=n;json=j;db=d;}
 @PostConstruct void start() throws Exception {
   NatsTopology.ensureInsuranceObjectStream(nats);
   var cc=ConsumerConfiguration.builder().durable("policy-insurance-object-resolved-v1").ackPolicy(AckPolicy.Explicit).build();
   sub=nats.jetStream().subscribe(NatsSubjects.INSURANCE_OBJECT_RESOLVED,PushSubscribeOptions.builder().durable("policy-insurance-object-resolved-v1").configuration(cc).build());
   worker=Thread.ofVirtual().start(()->{while(!Thread.currentThread().isInterrupted()) try {var m=sub.nextMessage(Duration.ofSeconds(1));if(m==null)continue;handle(json.readValue(m.getData(),Events.InsuranceObjectResolved.class));m.ack();}catch(Exception ignored){}});
 }
 @Transactional void handle(Events.InsuranceObjectResolved e) throws Exception {
   var rows=db.queryForList("select * from external_relation_request where request_id=? for update",e.requestId()); if(rows.isEmpty())return;
   var r=rows.get(0); if("RESOLVED".equals(r.get("status")))return;
   UUID policyId=(UUID)r.get("policy_id"); long version=((Number)r.get("policy_version")).longValue(); UUID reasonId=(UUID)r.get("created_reason_id");
   db.update("insert into relation(relation_id,policy_id,relation_type,target_type,target_system,target_id,valid_from,created_reason_id) values (?,?,?,'EXTERNAL',?,?,now(),?)",UUID.randomUUID(),policyId,r.get("relation_type"),r.get("target_system"),e.objectId(),reasonId);
   db.update("update external_relation_request set status='RESOLVED',resolved_target_id=?,resolved_at=now() where request_id=?",e.objectId(),e.requestId());
   Integer pending=db.queryForObject("select count(*) from external_relation_request where policy_id=? and policy_version=? and status='PENDING'",Integer.class,policyId,version);
   if(pending!=null && pending==0){UUID eventId=UUID.randomUUID();var evt=new Events.ProjectionRequested(eventId,policyId,version,Instant.now());db.update("insert into outbox(event_id,subject,payload,status,created_at) values (?,?,?::jsonb,'NEW',now()) on conflict(event_id) do nothing",eventId,NatsSubjects.PROJECTION_REQUESTED,json.writeValueAsString(evt));}
 }
 @PreDestroy void stop(){if(worker!=null)worker.interrupt();}
}
