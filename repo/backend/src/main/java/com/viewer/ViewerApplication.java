package com.viewer;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@SpringBootApplication
@EnableScheduling
public class ViewerApplication {

    private static final Logger log = LoggerFactory.getLogger(ViewerApplication.class);

    public static void main(String[] args) throws Exception {
        if (isEmbeddedDbEnabled()) {
            startEmbeddedPostgres();
        }
        SpringApplication.run(ViewerApplication.class, args);
    }

    /**
     * Resolution order for the "embedded Postgres vs external Postgres"
     * deployment mode — embedded is the default so a bare `java -jar
     * viewer.jar` boots without any external service (CONTRACT_CHANGES.md
     * CC-01). Operators opt into external Postgres by setting {@code DB_URL}
     * (or {@code VIEWER_EMBEDDED_DB=false}).
     *
     * <ol>
     *   <li>{@code VIEWER_EMBEDDED_DB} explicit → honour it.</li>
     *   <li>{@code DB_URL} / {@code spring.datasource.url} set → external.</li>
     *   <li>Otherwise → embedded (the "single JDK-only command" path).</li>
     * </ol>
     */
    private static boolean isEmbeddedDbEnabled() {
        String explicit = firstNonBlank(
            System.getenv("VIEWER_EMBEDDED_DB"),
            System.getProperty("viewer.embedded-db"));
        if (explicit != null) return "true".equalsIgnoreCase(explicit.trim());

        boolean externalUrlConfigured = firstNonBlank(
            System.getenv("DB_URL"),
            System.getenv("SPRING_DATASOURCE_URL"),
            System.getProperty("spring.datasource.url")) != null;
        return !externalUrlConfigured;
    }

    /**
     * Start a real PostgreSQL instance inside this JVM's process tree. This
     * satisfies the "single JDK-only launch" deployment constraint
     * (CONTRACT_CHANGES.md CC-01) — from the operator's perspective there is
     * still one command (`java -jar viewer.jar`), but the process also owns
     * a co-located Postgres. Data is persisted under FILE_STORAGE_ROOT so
     * restarts keep state.
     *
     * Binary paths (pg_dump / pg_restore) are exported via system properties
     * so {@link com.viewer.backup.PgDumpRunner} can find them without PATH
     * configuration.
     */
    private static void startEmbeddedPostgres() throws IOException {
        String storageRoot = firstNonBlank(
            System.getenv("FILE_STORAGE_ROOT"),
            System.getProperty("viewer.file-storage-root"),
            System.getProperty("java.io.tmpdir") + "/viewer");
        Path dataDir = Paths.get(storageRoot, "embedded-pg").toAbsolutePath();
        Files.createDirectories(dataDir);

        EmbeddedPostgres pg = EmbeddedPostgres.builder()
            .setDataDirectory(dataDir)
            .setCleanDataDirectory(false)
            .setPort(0) // ephemeral free port
            .start();

        int port = pg.getPort();
        String jdbcUrl = "jdbc:postgresql://localhost:" + port + "/postgres";
        System.setProperty("spring.datasource.url", jdbcUrl);
        System.setProperty("spring.datasource.username", "postgres");
        System.setProperty("spring.datasource.password", "postgres");

        // Hand the Postgres bin directory to PgDumpRunner so backup/restore
        // works without pg_dump/pg_restore on PATH. The "postgres" executable
        // lives at <runtime>/bin/postgres — we reuse the same bin dir.
        try {
            Path runtime = resolveRuntimePath(pg);
            if (runtime != null) {
                System.setProperty("viewer.pg-bin-dir", runtime.resolve("bin").toString());
            }
        } catch (Exception ex) {
            log.warn("Could not locate embedded Postgres bin directory; backups will require pg_dump on PATH.", ex);
        }

        log.info("Embedded PostgreSQL started on port {} (data dir {}). URL={}", port, dataDir, jdbcUrl);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { pg.close(); } catch (Exception ignored) {}
        }, "embedded-postgres-stop"));
    }

    /**
     * Zonky does not expose a stable public getter for the install directory
     * across all versions. Poll for common accessor names reflectively and
     * fall back to null if none resolves — caller treats null as "unknown".
     */
    private static Path resolveRuntimePath(EmbeddedPostgres pg) {
        for (String method : new String[]{"getRuntimePath", "getPostgresDirectory", "getInstallationPath"}) {
            try {
                Object result = pg.getClass().getMethod(method).invoke(pg);
                if (result instanceof Path p) return p;
                if (result instanceof java.io.File f) return f.toPath();
            } catch (NoSuchMethodException ignored) {
                // try next candidate
            } catch (ReflectiveOperationException ex) {
                return null;
            }
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return null;
    }
}
