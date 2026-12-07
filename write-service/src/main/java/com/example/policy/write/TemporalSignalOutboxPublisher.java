package com.example.policy.write;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowStub;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
class TemporalSignalOutboxPublisher {
    private final JdbcTemplate db; private final ObjectMapper json; private final WorkflowClient temporal;
    TemporalSignalOutboxPublisher(JdbcTemplate db,ObjectMapper json,WorkflowClient temporal){this.db=db;this.json=json;this.temporal=temporal;}

    @Scheduled(fixedDelayString="${app.temporal.signal-poll-ms:500}")
    void publish(){
        var rows=db.queryForList("select signal_id,workflow_id,signal_name,payload::text payload from temporal_signal_outbox where status='NEW' order by created_at limit 50");
        for(var row:rows) try {
            UUID id=(UUID)row.get("signal_id");
            String workflowId=(String)row.get("workflow_id");
            String signal=(String)row.get("signal_name");
            Map<String,Object> payload=json.readValue((String)row.get("payload"),new TypeReference<>(){});
            WorkflowStub stub=temporal.newUntypedWorkflowStub(workflowId);
            stub.signal(signal,payload);
            db.update("update temporal_signal_outbox set status='SENT',sent_at=now() where signal_id=? and status='NEW'",id);
        } catch(Exception ignored) { }
    }
}
