package com.example.policy.projector;

import com.example.policy.shared.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.nats.client.*;
import io.nats.client.api.*;
import jakarta.annotation.*;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
class ProjectionConsumer {
    private final Connection nats;
    private final ObjectMapper json;
    private final ProjectionBuilder builder;
    private JetStreamSubscription sub;
    private Thread worker;

    ProjectionConsumer(Connection n, ObjectMapper j, ProjectionBuilder b) {
        nats = n;
        json = j;
        builder = b;
    }

    @PostConstruct
    void start() throws Exception {
        NatsTopology.ensureStream(nats);
        var js = nats.jetStream();
        var cc = ConsumerConfiguration.builder().durable("projector-v1").ackPolicy(AckPolicy.Explicit).ackWait(Duration.ofSeconds(10)).maxDeliver(10).build();
        sub = js.subscribe(NatsSubjects.PROJECTION_REQUESTED, PushSubscribeOptions.builder().durable("projector-v1").configuration(cc).build());
        worker = Thread.ofVirtual().start(() -> {
            while (!Thread.currentThread().isInterrupted()) try {
                var m = sub.nextMessage(Duration.ofSeconds(1));
                if (m == null) continue;
                var e = json.readValue(m.getData(), Events.ProjectionRequested.class);
                builder.rebuild(e);
                builder.publishReady(e.policyId(), e.version());
                m.ack();
            } catch (Exception ignored) {
            }
        });
    }

    @PreDestroy
    void stop() {
        if (worker != null) worker.interrupt();
    }
}
