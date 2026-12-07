package com.example.policy.projector;
import io.nats.client.*; import org.springframework.beans.factory.annotation.Value; import org.springframework.context.annotation.*; import org.springframework.jdbc.core.JdbcTemplate; import org.springframework.jdbc.datasource.DriverManagerDataSource; import javax.sql.DataSource; import java.io.IOException;
@Configuration class Config {
 @Bean(destroyMethod="close") Connection nats(@Value("${app.nats.url}") String url) throws IOException,InterruptedException{return Nats.connect(url);}
 @Bean JetStream jetStream(Connection c) throws IOException{return c.jetStream();}
 @Bean("writeJdbc") JdbcTemplate writeJdbc(@Value("${app.write-db.url}")String url,@Value("${app.write-db.username}")String u,@Value("${app.write-db.password}")String p){var ds=new DriverManagerDataSource(url,u,p);return new JdbcTemplate(ds);}
 @Primary @Bean JdbcTemplate projectionJdbc(DataSource ds){return new JdbcTemplate(ds);}
}
