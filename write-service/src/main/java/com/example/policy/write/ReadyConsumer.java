package com.example.policy.write;
import com.example.policy.shared.*; import com.fasterxml.jackson.databind.ObjectMapper; import io.nats.client.*; import io.nats.client.api.*; import jakarta.annotation.*; import org.springframework.stereotype.Component; import java.time.Duration;
@Component class ReadyConsumer {
 private final Connection nats; private final ObjectMapper json; private final ProjectionReadyHandler handler; private JetStreamSubscription sub; private Thread worker;
 ReadyConsumer(Connection n,ObjectMapper j,ProjectionReadyHandler handler){nats=n;json=j;this.handler=handler;}
 @PostConstruct void start() throws Exception { NatsTopology.ensureStream(nats); var js=nats.jetStream(); var cc=ConsumerConfiguration.builder().durable("write-ready-v1").ackPolicy(AckPolicy.Explicit).build(); sub=js.subscribe(NatsSubjects.PROJECTION_READY,PushSubscribeOptions.builder().durable("write-ready-v1").configuration(cc).build()); worker=Thread.ofVirtual().start(()->{while(!Thread.currentThread().isInterrupted()) try { var m=sub.nextMessage(Duration.ofSeconds(1)); if(m==null) continue; var e=json.readValue(m.getData(),Events.ProjectionReady.class); handler.handle(e); m.ack(); } catch(Exception ignored) {}}); }
 @PreDestroy void stop(){if(worker!=null)worker.interrupt();}
}
