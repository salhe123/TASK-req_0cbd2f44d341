package com.viewer.revisions;

import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.RevisionStatus;
import com.viewer.drawings.storage.DrawingFileStorage;
import com.viewer.markups.Markup;
import com.viewer.markups.MarkupRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ReaperJobTest {

    private DrawingRevisionRepository revisionRepository;
    private MarkupRepository markupRepository;
    private DrawingFileStorage fileStorage;
    private FixedClock clock;
    private ReaperJob job;

    @BeforeEach
    void setUp() {
        revisionRepository = mock(DrawingRevisionRepository.class);
        markupRepository = mock(MarkupRepository.class);
        fileStorage = mock(DrawingFileStorage.class);
        clock = new FixedClock(Instant.parse("2026-04-20T12:00:00Z"));
        job = new ReaperJob(revisionRepository, markupRepository, fileStorage, clock);
        when(revisionRepository.save(any(DrawingRevision.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void reapsFilesForRevisionsSoftDeletedLongerThanThirtyDaysAgo() {
        DrawingRevision r = revision("/var/viewer/files/A.dxf", clock.instant().minus(Duration.ofDays(31)));
        when(revisionRepository.findByStatusAndSoftDeletedAtBefore(eq(RevisionStatus.SOFT_DELETED), any()))
            .thenReturn(List.of(r));
        when(markupRepository.findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(r.getId()))
            .thenReturn(List.of());

        ReaperJob.ReaperSummary s = job.run();

        assertEquals(1, s.reaped());
        assertEquals(0, s.skippedDueToReferences());
        verify(fileStorage).deleteQuietly(argThat(p -> p.toString().endsWith("A.dxf")));
    }

    @Test
    void skipsRevisionsStillReferencedByLiveMarkups() {
        DrawingRevision r = revision("/var/viewer/files/A.dxf", clock.instant().minus(Duration.ofDays(45)));
        when(revisionRepository.findByStatusAndSoftDeletedAtBefore(eq(RevisionStatus.SOFT_DELETED), any()))
            .thenReturn(List.of(r));
        Markup living = new Markup();
        living.setId(UUID.randomUUID());
        living.setDrawingRevisionId(r.getId());
        when(markupRepository.findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(r.getId()))
            .thenReturn(List.of(living));

        ReaperJob.ReaperSummary s = job.run();

        assertEquals(0, s.reaped());
        assertEquals(1, s.skippedDueToReferences());
        verify(fileStorage, never()).deleteQuietly(any(Path.class));
    }

    @Test
    void nothingToReapWhenNoCandidatesExist() {
        when(revisionRepository.findByStatusAndSoftDeletedAtBefore(eq(RevisionStatus.SOFT_DELETED), any()))
            .thenReturn(List.of());
        ReaperJob.ReaperSummary s = job.run();
        assertEquals(0, s.reaped());
        verify(markupRepository, never()).findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(any());
    }

    @Test
    void runScheduledWrapperDelegatesToRun() {
        when(revisionRepository.findByStatusAndSoftDeletedAtBefore(eq(RevisionStatus.SOFT_DELETED), any()))
            .thenReturn(List.of());
        job.runScheduled();
        verify(revisionRepository).findByStatusAndSoftDeletedAtBefore(eq(RevisionStatus.SOFT_DELETED), any());
    }

    @Test
    void reapClearsFilePathsToPreventFutureLookupsOnMissingBytes() {
        DrawingRevision r = revision("/var/viewer/files/A.dxf", clock.instant().minus(Duration.ofDays(60)));
        r.setThumbnailPath("/var/viewer/files/A.thumb.png");
        when(revisionRepository.findByStatusAndSoftDeletedAtBefore(eq(RevisionStatus.SOFT_DELETED), any()))
            .thenReturn(List.of(r));
        when(markupRepository.findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(r.getId()))
            .thenReturn(List.of());

        job.run();

        assertEquals("", r.getFilePath());
        assertNull(r.getThumbnailPath());
        verify(fileStorage, times(2)).deleteQuietly(any(Path.class));
    }

    private DrawingRevision revision(String filePath, Instant softDeletedAt) {
        DrawingRevision r = new DrawingRevision();
        r.setId(UUID.randomUUID());
        r.setDrawingId(UUID.randomUUID());
        r.setProjectId(UUID.randomUUID());
        r.setRevisionNumber(1);
        r.setFileSha256("x");
        r.setFilePath(filePath);
        r.setStatus(RevisionStatus.SOFT_DELETED);
        r.setSoftDeletedAt(softDeletedAt);
        return r;
    }

    static final class FixedClock extends Clock {
        private final Instant now;
        FixedClock(Instant now) { this.now = now; }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
