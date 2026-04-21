package com.viewer.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Skip when no Docker daemon is reachable from this JVM; don't error.
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlywayMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("viewer")
            .withUsername("viewer")
            .withPassword("viewer");

    static MigrateResult migrateResult;

    @BeforeAll
    static void migrate() {
        Flyway flyway = Flyway.configure()
            .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
            .locations("classpath:db/migration")
            .load();
        migrateResult = flyway.migrate();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    @Test
    @Order(1)
    void flywayAppliesAllMigrations() {
        assertNotNull(migrateResult, "migrate() result was null");
        assertTrue(migrateResult.success, "Flyway migration did not succeed");
        assertTrue(migrateResult.migrationsExecuted >= 2,
            "expected both V1 and V2 to run, got " + migrateResult.migrationsExecuted);
    }

    @Test
    @Order(2)
    void allExpectedTablesExist() throws Exception {
        Set<String> expected = Set.of(
            "users", "sessions", "project_assignments", "projects",
            "drawings", "drawing_revisions", "drawing_layers", "viewer_states",
            "markups", "audit_logs", "backup_archives", "restore_events"
        );
        Set<String> actual = new HashSet<>();
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(
                "SELECT table_name FROM information_schema.tables " +
                "WHERE table_schema = 'public' AND table_type = 'BASE TABLE'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) actual.add(rs.getString(1));
        }
        for (String t : expected) {
            assertTrue(actual.contains(t), "missing table: " + t);
        }
    }

    @Test
    @Order(3)
    void caseInsensitiveSheetUniqueIndexExists() throws Exception {
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(
                "SELECT indexdef FROM pg_indexes " +
                "WHERE schemaname = 'public' AND indexname = 'uq_drawings_project_sheet'");
             ResultSet rs = ps.executeQuery()) {
            assertTrue(rs.next(), "uq_drawings_project_sheet index missing");
            String def = rs.getString(1).toLowerCase();
            assertTrue(def.contains("unique"), "index is not UNIQUE: " + def);
            assertTrue(def.contains("lower(sheet_number"), "index does not use LOWER(sheet_number): " + def);
        }
    }

    @Test
    @Order(4)
    void ginIndexesForFullTextSearchExist() throws Exception {
        Set<String> expected = Set.of(
            "idx_projects_name_tsv",
            "idx_drawings_title_tsv",
            "idx_markups_note_tsv"
        );
        Set<String> actual = new HashSet<>();
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) actual.add(rs.getString(1));
        }
        for (String idx : expected) {
            assertTrue(actual.contains(idx), "missing GIN index: " + idx);
        }
    }

    @Test
    @Order(5)
    void revisionCompositeAndShaIndexesExist() throws Exception {
        Set<String> expected = Set.of(
            "idx_revisions_sha256_project",
            "idx_revisions_filter",
            "uq_revisions_drawing_num"
        );
        Set<String> actual = new HashSet<>();
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) actual.add(rs.getString(1));
        }
        for (String idx : expected) {
            assertTrue(actual.contains(idx), "missing index: " + idx);
        }
    }

    @Test
    @Order(6)
    void auditTriggerIsInstalled() throws Exception {
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(
                "SELECT tgname FROM pg_trigger WHERE tgname = 'trg_audit_logs_ring_buffer'");
             ResultSet rs = ps.executeQuery()) {
            assertTrue(rs.next(), "audit trigger trg_audit_logs_ring_buffer not installed");
        }
    }

    @Test
    @Order(7)
    void migrationsAreIdempotent() {
        // Running Flyway a second time on the same DB should report 0 new migrations.
        Flyway flyway = Flyway.configure()
            .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
            .locations("classpath:db/migration")
            .load();
        MigrateResult rerun = flyway.migrate();
        assertEquals(0, rerun.migrationsExecuted, "Flyway re-run should apply no new migrations");
    }
}
