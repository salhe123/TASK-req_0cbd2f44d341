package com.viewer.backup;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RestoreEventTest {

    @Test
    void gettersAndSettersRoundTrip() {
        UUID id = UUID.randomUUID();
        UUID archive = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        Instant start = Instant.parse("2026-04-20T10:00:00Z");
        Instant end = Instant.parse("2026-04-20T10:05:00Z");

        RestoreEvent e = new RestoreEvent();
        e.setId(id);
        e.setArchiveId(archive);
        e.setAdministratorUserId(admin);
        e.setStartedAt(start);
        e.setFinishedAt(end);
        e.setOutcome("SUCCESS");

        assertEquals(id, e.getId());
        assertEquals(archive, e.getArchiveId());
        assertEquals(admin, e.getAdministratorUserId());
        assertEquals(start, e.getStartedAt());
        assertEquals(end, e.getFinishedAt());
        assertEquals("SUCCESS", e.getOutcome());
    }
}
