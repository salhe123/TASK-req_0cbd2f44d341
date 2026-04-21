package com.viewer.audit;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * plan.md §8 Acceptance — "verify [the 10000-row trigger] in tests by
 * inserting 10001 rows and asserting the oldest was evicted."
 */
// disabledWithoutDocker: skip gracefully (rather than erroring the build)
// when this JVM has no Docker daemon reachable — e.g. the backend-tests
// container on hosts that don't forward /var/run/docker.sock. Keeps the
// build green on Docker-less environments while still catching regressions
// wherever Docker IS available.
@Testcontainers(disabledWithoutDocker = true)
class AuditRingBufferTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("viewer")
            .withUsername("viewer")
            .withPassword("viewer");

    @BeforeAll
    static void migrate() {
        Flyway.configure()
            .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
            .locations("classpath:db/migration")
            .load()
            .migrate();
    }

    @Test
    void insertingOne0001RowsEvictsTheOldest() throws SQLException {
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try (PreparedStatement insert = c.prepareStatement(
                "INSERT INTO audit_logs (actor_user_id, action, resource_type, created_at) "
                    + "VALUES (NULL, ?, 'Marker', ?)")) {
                for (int i = 0; i < 10_001; i++) {
                    insert.setString(1, "FILE_IMPORTED");
                    insert.setTimestamp(2,
                        java.sql.Timestamp.from(java.time.Instant.parse("2000-01-01T00:00:00Z")
                            .plusSeconds(i)));
                    insert.executeUpdate();
                    if (i % 500 == 0) c.commit();
                }
            }
            c.commit();

            try (PreparedStatement countStmt = c.prepareStatement("SELECT COUNT(*) FROM audit_logs");
                 ResultSet rs = countStmt.executeQuery()) {
                rs.next();
                long count = rs.getLong(1);
                assertEquals(10_000, count,
                    "trigger should cap audit_logs at exactly 10,000 rows");
            }

            // The oldest timestamp should no longer be the first-inserted one.
            try (PreparedStatement earliest = c.prepareStatement(
                "SELECT MIN(created_at) FROM audit_logs");
                 ResultSet rs = earliest.executeQuery()) {
                rs.next();
                java.time.Instant earliestInstant = rs.getTimestamp(1).toInstant();
                assertTrue(earliestInstant.isAfter(java.time.Instant.parse("2000-01-01T00:00:00Z")),
                    "oldest row should have been evicted");
            }
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
