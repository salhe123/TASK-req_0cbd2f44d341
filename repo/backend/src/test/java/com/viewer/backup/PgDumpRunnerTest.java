package com.viewer.backup;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PgDumpRunnerTest {

    @Test
    void parsesHostPortAndDatabase() {
        PgDumpRunner.JdbcTarget t = PgDumpRunner.parseJdbc("jdbc:postgresql://db:5432/viewer");
        assertEquals("db", t.host());
        assertEquals(5432, t.port());
        assertEquals("viewer", t.db());
    }

    @Test
    void defaultsPortWhenOmitted() {
        PgDumpRunner.JdbcTarget t = PgDumpRunner.parseJdbc("jdbc:postgresql://host/viewer");
        assertEquals(5432, t.port());
    }

    @Test
    void stripsQueryString() {
        PgDumpRunner.JdbcTarget t = PgDumpRunner.parseJdbc("jdbc:postgresql://db:5432/viewer?sslmode=disable");
        assertEquals("viewer", t.db());
    }

    @Test
    void unsupportedPrefixThrows() {
        assertThrows(IllegalArgumentException.class,
            () -> PgDumpRunner.parseJdbc("mysql://x:1/y"));
    }

    @Test
    void missingDatabaseThrows() {
        assertThrows(IllegalArgumentException.class,
            () -> PgDumpRunner.parseJdbc("jdbc:postgresql://db:5432"));
    }
}
