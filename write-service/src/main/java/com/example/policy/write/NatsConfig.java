package com.example.policy.write;
import io.nats.client.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import java.io.IOException;
@Configuration class NatsConfig {
 @Bean(destroyMethod="close") Connection nats(@Value("${app.nats.url}") String url) throws IOException, InterruptedException { return Nats.connect(url); }
 @Bean JetStream jetStream(Connection c) throws IOException { return c.jetStream(); }
}
