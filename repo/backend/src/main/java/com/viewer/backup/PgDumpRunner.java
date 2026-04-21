package com.viewer.backup;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Thin wrapper around the {@code pg_dump} and {@code pg_restore} binaries.
 * Split out from BackupService so tests can stub it without wrestling with
 * ProcessBuilder.
 */
@Component
public class PgDumpRunner {

    private final String jdbcUrl;
    private final String user;
    private final String password;
    private final String binDir;

    public PgDumpRunner(@Value("${spring.datasource.url}") String jdbcUrl,
                        @Value("${spring.datasource.username}") String user,
                        @Value("${spring.datasource.password}") String password,
                        @Value("${viewer.pg-bin-dir:}") String binDir) {
        this.jdbcUrl = jdbcUrl;
        this.user = user;
        this.password = password;
        this.binDir = binDir;
    }

    /**
     * Resolve pg_dump/pg_restore paths. When {@code viewer.pg-bin-dir} is set
     * (e.g. by the embedded Postgres launcher in ViewerApplication), use that
     * directory; otherwise fall through to PATH resolution.
     */
    private String binary(String name) {
        if (binDir == null || binDir.isBlank()) return name;
        return Path.of(binDir, name).toString();
    }

    public void dump(Path outFile) throws IOException, InterruptedException {
        JdbcTarget t = parseJdbc(jdbcUrl);
        ProcessBuilder pb = new ProcessBuilder(binary("pg_dump"),
            "-h", t.host, "-p", String.valueOf(t.port),
            "-U", user, "-d", t.db,
            "-F", "c", // custom format (compressed)
            "-f", outFile.toString());
        Map<String, String> env = new HashMap<>(pb.environment());
        env.put("PGPASSWORD", password == null ? "" : password);
        pb.environment().putAll(env);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        if (!p.waitFor(10, TimeUnit.MINUTES)) {
            p.destroyForcibly();
            throw new IOException("pg_dump timed out");
        }
        if (p.exitValue() != 0) {
            throw new IOException("pg_dump exited with status " + p.exitValue());
        }
    }

    public void restore(Path archive) throws IOException, InterruptedException {
        JdbcTarget t = parseJdbc(jdbcUrl);
        ProcessBuilder pb = new ProcessBuilder(binary("pg_restore"),
            "-h", t.host, "-p", String.valueOf(t.port),
            "-U", user, "-d", t.db,
            "--clean", "--if-exists",
            archive.toString());
        pb.environment().put("PGPASSWORD", password == null ? "" : password);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        if (!p.waitFor(30, TimeUnit.MINUTES)) {
            p.destroyForcibly();
            throw new IOException("pg_restore timed out");
        }
        if (p.exitValue() != 0) {
            throw new IOException("pg_restore exited with status " + p.exitValue());
        }
    }

    record JdbcTarget(String host, int port, String db) {}

    static JdbcTarget parseJdbc(String url) {
        // Accepts jdbc:postgresql://host:port/db[?query]
        String prefix = "jdbc:postgresql://";
        if (url == null || !url.startsWith(prefix)) {
            throw new IllegalArgumentException("unsupported jdbc url: " + url);
        }
        String body = url.substring(prefix.length());
        int slash = body.indexOf('/');
        if (slash < 0) throw new IllegalArgumentException("jdbc url missing database: " + url);
        String hostPort = body.substring(0, slash);
        String rest = body.substring(slash + 1);
        int qmark = rest.indexOf('?');
        String db = qmark < 0 ? rest : rest.substring(0, qmark);
        int colon = hostPort.indexOf(':');
        String host = colon < 0 ? hostPort : hostPort.substring(0, colon);
        int port = colon < 0 ? 5432 : Integer.parseInt(hostPort.substring(colon + 1));
        return new JdbcTarget(host, port, db);
    }
}
