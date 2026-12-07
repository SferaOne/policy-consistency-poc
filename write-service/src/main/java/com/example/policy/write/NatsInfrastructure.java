package com.example.policy.write;
import com.example.policy.shared.NatsTopology; import io.nats.client.Connection; import jakarta.annotation.PostConstruct; import org.springframework.stereotype.Component;
@Component class NatsInfrastructure { private final Connection c; NatsInfrastructure(Connection c){this.c=c;} @PostConstruct void init() throws Exception { NatsTopology.ensureStream(c); NatsTopology.ensureCpsStream(c); NatsTopology.ensureInsuranceObjectStream(c); } }
