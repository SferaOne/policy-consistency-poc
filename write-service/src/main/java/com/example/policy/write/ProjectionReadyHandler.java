package com.example.policy.write;

import com.example.policy.shared.Events;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
class ProjectionReadyHandler {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final String workflowIdPrefix;

    ProjectionReadyHandler(JdbcTemplate db, ObjectMapper json,
                           @Value("${app.temporal.workflow-id-prefix:}") String workflowIdPrefix) {
        this.db=db; this.json=json; this.workflowIdPrefix=workflowIdPrefix;
    }

    @Transactional
    void handle(Events.ProjectionReady e) throws Exception {
        db.update("update policy set state='READY',updated_at=now() where policy_id=? and current_version=? and state='TRANSIT'",e.policyId(),e.version());
        String payload=json.writeValueAsString(Map.of("policy_id",e.policyId().toString(),"version",e.version()));
        db.update("insert into temporal_signal_outbox(signal_id,workflow_id,signal_name,payload,dedupe_key,status) values (?,?,?,?,?, 'NEW') on conflict (dedupe_key) do nothing",
                UUID.randomUUID(),workflowIdPrefix+e.policyId(),"policy_projection_ready",payload,e.policyId()+":"+e.version()+":projection-ready");
    }
}
