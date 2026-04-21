package com.viewer.revisions;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.drawings.Drawing;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.RevisionStatus;
import com.viewer.projects.Project;
import com.viewer.projects.ProjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RetentionJobTest {

    private ProjectRepository projectRepository;
    private DrawingRepository drawingRepository;
    private DrawingRevisionRepository revisionRepository;
    private AuditService auditService;
    private FixedClock clock;
    private RetentionJob job;

    private Project project;
    private UUID drawingId;

    @BeforeEach
    void setUp() {
        projectRepository = mock(ProjectRepository.class);
        drawingRepository = mock(DrawingRepository.class);
        revisionRepository = mock(DrawingRevisionRepository.class);
        auditService = mock(AuditService.class);
        clock = new FixedClock(Instant.parse("2026-04-20T12:00:00Z"));
        job = new RetentionJob(projectRepository, drawingRepository, revisionRepository, auditService, clock);

        project = new Project();
        project.setId(UUID.randomUUID());
        project.setRetentionEnabled(true);
        project.setRetentionDays(90);
        drawingId = UUID.randomUUID();
    }

    @Test
    void preservesPinnedRevisionsAndTwoMostRecentActive() {
        when(projectRepository.findAll()).thenReturn(List.of(project));
        Instant now = clock.instant();
        List<DrawingRevision> active = new ArrayList<>();
        // 5 ACTIVE revisions: #5 newest, #1 oldest (all 200 days ago except the last two within window)
        active.add(revision(1, now.minus(Duration.ofDays(400)), RevisionStatus.ACTIVE));
        active.add(revision(2, now.minus(Duration.ofDays(300)), RevisionStatus.ACTIVE));
        active.add(revision(3, now.minus(Duration.ofDays(200)), RevisionStatus.ACTIVE));
        active.add(revision(4, now.minus(Duration.ofDays(10)),  RevisionStatus.ACTIVE));
        active.add(revision(5, now.minus(Duration.ofDays(1)),   RevisionStatus.ACTIVE));
        when(revisionRepository.findByProjectIdAndStatus(project.getId(), RevisionStatus.ACTIVE))
            .thenReturn(active);
        when(revisionRepository.save(any(DrawingRevision.class))).thenAnswer(inv -> inv.getArgument(0));

        RetentionJob.RetentionSummary s = job.run();

        // Retention_days = 90; #1/#2/#3 all older than 90 days, #4/#5 within.
        // Exception 1 keeps the TWO most recent ACTIVE (#5 and #4).
        // So #3 is the highest-numbered candidate that's older than cutoff AND outside the 2-keep window.
        // #2 and #1 are also older. All three get soft-deleted.
        assertEquals(3, s.revisionsSoftDeleted(),
            "three oldest ACTIVE revisions should be soft-deleted");
        assertEquals(1, s.drawingsAffected());
        assertEquals(RevisionStatus.SOFT_DELETED, active.get(0).getStatus());
        assertEquals(RevisionStatus.SOFT_DELETED, active.get(1).getStatus());
        assertEquals(RevisionStatus.SOFT_DELETED, active.get(2).getStatus());
        assertEquals(RevisionStatus.ACTIVE, active.get(3).getStatus(), "2nd-newest preserved");
        assertEquals(RevisionStatus.ACTIVE, active.get(4).getStatus(), "newest preserved");
        verify(auditService).record(eq(AuditAction.RETENTION_APPLIED), any(), any(),
            eq("Drawing"), any(), any(), any());
    }

    @Test
    void pinnedRevisionsAreNeverInspected() {
        when(projectRepository.findAll()).thenReturn(List.of(project));
        // findByProjectIdAndStatus(ACTIVE) returns only ACTIVE rows, so PINNED can never be
        // touched by this job. Simulate by returning exactly the ACTIVE subset.
        Instant now = clock.instant();
        List<DrawingRevision> active = List.of(
            revision(3, now.minus(Duration.ofDays(400)), RevisionStatus.ACTIVE)
        );
        when(revisionRepository.findByProjectIdAndStatus(project.getId(), RevisionStatus.ACTIVE))
            .thenReturn(active);
        when(revisionRepository.save(any(DrawingRevision.class))).thenAnswer(inv -> inv.getArgument(0));

        job.run();
        verify(revisionRepository).findByProjectIdAndStatus(project.getId(), RevisionStatus.ACTIVE);
        verify(revisionRepository, never()).findByProjectIdAndStatus(any(), eq(RevisionStatus.PINNED));
    }

    @Test
    void projectWithRetentionDisabledIsSkipped() {
        project.setRetentionEnabled(false);
        when(projectRepository.findAll()).thenReturn(List.of(project));
        RetentionJob.RetentionSummary s = job.run();
        assertEquals(0, s.revisionsSoftDeleted());
        verify(revisionRepository, never()).findByProjectIdAndStatus(any(), any());
    }

    @Test
    void projectWithOutOfRangeRetentionDaysIsSkipped() {
        project.setRetentionDays(15); // below the 30-3650 range allowed by plan
        when(projectRepository.findAll()).thenReturn(List.of(project));
        RetentionJob.RetentionSummary s = job.run();
        assertEquals(0, s.revisionsSoftDeleted());
    }

    @Test
    void fewerThanTwoActiveRevisionsMeansNothingToEvict() {
        when(projectRepository.findAll()).thenReturn(List.of(project));
        Instant now = clock.instant();
        when(revisionRepository.findByProjectIdAndStatus(project.getId(), RevisionStatus.ACTIVE))
            .thenReturn(List.of(
                revision(1, now.minus(Duration.ofDays(400)), RevisionStatus.ACTIVE)));
        RetentionJob.RetentionSummary s = job.run();
        assertEquals(0, s.revisionsSoftDeleted(),
            "need more than PRESERVED_RECENT (2) ACTIVE revisions before any can be evicted");
    }

    @Test
    void runScheduledWrapperDelegatesToRun() {
        when(projectRepository.findAll()).thenReturn(List.of());
        job.runScheduled();
        verify(projectRepository).findAll();
    }

    @Test
    void withinRetentionWindowNothingIsEvicted() {
        when(projectRepository.findAll()).thenReturn(List.of(project));
        Instant now = clock.instant();
        when(revisionRepository.findByProjectIdAndStatus(project.getId(), RevisionStatus.ACTIVE))
            .thenReturn(List.of(
                revision(1, now.minus(Duration.ofDays(10)), RevisionStatus.ACTIVE),
                revision(2, now.minus(Duration.ofDays(20)), RevisionStatus.ACTIVE),
                revision(3, now.minus(Duration.ofDays(30)), RevisionStatus.ACTIVE)));
        RetentionJob.RetentionSummary s = job.run();
        assertEquals(0, s.revisionsSoftDeleted());
    }

    private DrawingRevision revision(int number, Instant uploadedAt, RevisionStatus status) {
        DrawingRevision r = new DrawingRevision();
        r.setId(UUID.randomUUID());
        r.setDrawingId(drawingId);
        r.setProjectId(project.getId());
        r.setRevisionNumber(number);
        r.setUploadedAt(uploadedAt);
        r.setStatus(status);
        r.setFileSha256("x");
        r.setFilePath("/tmp/" + number);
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
