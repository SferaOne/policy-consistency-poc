package com.example.policy.write;
import io.nats.client.*; import org.springframework.jdbc.core.JdbcTemplate; import org.springframework.scheduling.annotation.*; import org.springframework.stereotype.Component; import java.nio.charset.StandardCharsets; import java.time.Duration; import java.util.*;
@Component class OutboxPublisher {
 private final JdbcTemplate db; private final JetStream js; OutboxPublisher(JdbcTemplate d,JetStream j){db=d;js=j;}
 @Scheduled(fixedDelayString="${app.outbox.poll-ms:250}") void publish(){
   var rows=db.queryForList("select event_id,subject,payload::text payload from outbox where status='NEW' order by created_at limit 50");
   for(var r:rows) try { var id=r.get("event_id").toString(); var opts=PublishOptions.builder().messageId(id).build(); js.publish(r.get("subject").toString(),r.get("payload").toString().getBytes(StandardCharsets.UTF_8),opts); db.update("update outbox set status='SENT',published_at=now() where event_id=?::uuid",id); } catch(Exception ignored) {}
 }
}
