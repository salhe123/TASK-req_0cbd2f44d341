package com.viewer.webslice;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Path;

/**
 * Web-slice test harness: boots the whole Spring Boot application against a
 * real Postgres (Testcontainers), binds to a random port, and exposes a
 * TestRestTemplate. Unlike the plain "controller + mock" unit tests, these
 * exercise the real filter chain, CSRF, Jackson serialization, and Spring
 * MVC dispatch — the same path an HTTP client actually takes.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
// All web-slice tests extend this base; skip gracefully on Docker-less hosts.
@Testcontainers(disabledWithoutDocker = true)
public abstract class WebSliceTestBase {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("viewer")
            .withUsername("viewer")
            .withPassword("viewer");

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");

        // Per-JVM-temp storage roots so tests never collide with each other
        // or with the packaged runtime.
        Path tmp = Path.of(System.getProperty("java.io.tmpdir"));
        registry.add("viewer.file-storage-root", () -> tmp.resolve("viewer-ws-files").toString());
        registry.add("viewer.backup-dir",        () -> tmp.resolve("viewer-ws-backups").toString());

        // Tiny BCrypt cost so the test boot doesn't spend seconds hashing.
        registry.add("viewer.bcrypt.strength", () -> "4");
    }
}
