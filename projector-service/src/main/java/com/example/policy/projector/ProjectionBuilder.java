package com.example.policy.projector;
import com.example.policy.shared.*; import com.fasterxml.jackson.core.type.TypeReference; import com.fasterxml.jackson.databind.ObjectMapper; import io.nats.client.*; import org.springframework.beans.factory.annotation.Qualifier; import org.springframework.jdbc.core.JdbcTemplate; import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional; import java.nio.charset.StandardCharsets; import java.time.Instant; import java.util.*;
@Service class ProjectionBuilder {
 private final JdbcTemplate projectionDb,writeDb; private final ObjectMapper json; private final JetStream js;
 ProjectionBuilder(JdbcTemplate projectionDb,@Qualifier("writeJdbc") JdbcTemplate writeDb,ObjectMapper json,JetStream js){this.projectionDb=projectionDb;this.writeDb=writeDb;this.json=json;this.js=js;}
 @Transactional boolean rebuild(Events.ProjectionRequested e) throws Exception {
   var existing=projectionDb.query("select version from policy_projection where policy_id=?",rs->rs.next()?rs.getLong(1):null,e.policyId());
   if(existing!=null && existing>=e.version()) return true;
   var p=writeDb.queryForMap("select policy_id,current_version,state from policy where policy_id=?",e.policyId()); long current=((Number)p.get("current_version")).longValue();
   if(current!=e.version()) throw new IllegalStateException("Source version mismatch: event="+e.version()+", current="+current);
   var rows=writeDb.queryForList("select r.relation_type,r.target_type,r.target_system,r.target_id,iv.payload::text payload from relation r left join immutable_value iv on r.target_type='IMMUTABLE_VALUE' and iv.value_id=r.target_id where r.policy_id=? and r.valid_to is null order by r.relation_type",e.policyId());
   Map<String,Object> doc=new LinkedHashMap<>(); doc.put("policyId",e.policyId()); doc.put("version",e.version());
   Map<String,List<Object>> grouped=new LinkedHashMap<>();
   for(var r:rows) {
     Object value;
     if("EXTERNAL".equals(r.get("target_type"))) value=Map.of("targetType","EXTERNAL","targetSystem",Objects.toString(r.get("target_system"),""),"targetId",r.get("target_id").toString());
     else value=json.readValue(r.get("payload").toString(),Object.class);
     grouped.computeIfAbsent(r.get("relation_type").toString(),k->new ArrayList<>()).add(value);
   }
   grouped.forEach((type,values)->doc.put(type,values.size()==1?values.get(0):values));
   projectionDb.update("insert into policy_projection(policy_id,version,document,updated_at) values (?,?,?::jsonb,now()) on conflict(policy_id) do update set version=excluded.version,document=excluded.document,updated_at=excluded.updated_at where policy_projection.version < excluded.version",e.policyId(),e.version(),json.writeValueAsString(doc));
   return true;
 }
 void publishReady(UUID policyId,long version) throws Exception { var e=new Events.ProjectionReady(UUID.randomUUID(),policyId,version,Instant.now()); js.publish(NatsSubjects.PROJECTION_READY,json.writeValueAsBytes(e),PublishOptions.builder().messageId("ready:"+policyId+":"+version).build()); }
}
