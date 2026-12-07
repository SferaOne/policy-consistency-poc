plugins {
    id("org.springframework.boot")
    id("io.spring.dependency-management")
}
dependencies {
    implementation(project(":shared"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.postgresql:postgresql")
    implementation("io.nats:jnats:2.21.5")
    implementation("io.temporal:temporal-sdk:1.31.0")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.17")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
