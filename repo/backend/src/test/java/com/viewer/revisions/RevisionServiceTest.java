package com.viewer.revisions;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.drawings.Drawing;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.RevisionStatus;
import com.viewer.projects.ProjectAuthorizationService;
import com.viewer.revisions.dto.CompareResponse;
import com.viewer.revisions.dto.RevisionResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RevisionServiceTest {

    private DrawingRepository drawingRepository;
    private DrawingRevisionRepository revisionRepository;
    private ProjectAuthorizationService projectAuthz;
    private AuditService auditService;
    private RevisionService service;

    private User admin;
    private User viewer;
    private Drawing drawing;

    @BeforeEach
    void setUp() {
        drawingRepository = mock(DrawingRepository.class);
        revisionRepository = mock(DrawingRevisionRepository.class);
        projectAuthz = mock(ProjectAuthorizationService.class);
        auditService = mock(AuditService.class);
        service = new RevisionService(drawingRepository, revisionRepository, projectAuthz, auditService);

        admin = user(Role.ADMIN);
        viewer = user(Role.VIEWER);
        drawing = new Drawing();
        drawing.setId(UUID.randomUUID());
        drawing.setProjectId(UUID.randomUUID());
        when(drawingRepository.findById(drawing.getId())).thenReturn(Optional.of(drawing));
        when(revisionRepository.save(any(DrawingRevision.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void viewerListIncludesActiveAndPinnedOnly() {
        service.list(viewer, drawing.getId());
        verify(revisionRepository).findByDrawingIdAndStatusInOrderByRevisionNumberDesc(
            eq(drawing.getId()), eq(List.of(RevisionStatus.ACTIVE, RevisionStatus.PINNED)));
        verify(revisionRepository, never()).findByDrawingIdOrderByRevisionNumberDesc(any());
    }

    @Test
    void adminListIncludesSoftDeleted() {
        service.list(admin, drawing.getId());
        verify(revisionRepository).findByDrawingIdOrderByRevisionNumberDesc(drawing.getId());
        verify(revisionRepository, never()).findByDrawingIdAndStatusInOrderByRevisionNumberDesc(any(), any());
    }

    @Test
    void pinSetsPinnedStatusAndAudits() {
        DrawingRevision r = revision(RevisionStatus.ACTIVE);
        when(revisionRepository.findById(r.getId())).thenReturn(Optional.of(r));
        RevisionResponse out = service.pin(admin, drawing.getId(), r.getId(), "127.0.0.1");
        assertEquals("PINNED", out.status());
        assertEquals(RevisionStatus.PINNED, r.getStatus());
        verify(auditService).record(eq(AuditAction.REVISION_PINNED), eq(admin.getId()), anyString(),
            eq("DrawingRevision"), eq(r.getId()), any(), any());
    }

    @Test
    void pinRejectsSoftDeletedRevision() {
        DrawingRevision r = revision(RevisionStatus.ACTIVE);
        // SOFT_DELETED viewer path yields 404 — simulate admin attempting it directly.
        r.setStatus(RevisionStatus.SOFT_DELETED);
        when(revisionRepository.findById(r.getId())).thenReturn(Optional.of(r));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.pin(admin, drawing.getId(), r.getId(), "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void unpinRevertsToActive() {
        DrawingRevision r = revision(RevisionStatus.PINNED);
        when(revisionRepository.findById(r.getId())).thenReturn(Optional.of(r));
        service.unpin(admin, drawing.getId(), r.getId(), "127.0.0.1");
        assertEquals(RevisionStatus.ACTIVE, r.getStatus());
        verify(auditService).record(eq(AuditAction.REVISION_UNPINNED), any(), any(), any(), any(), any(), any());
    }

    @Test
    void unpinRejectsWhenNotPinned() {
        DrawingRevision r = revision(RevisionStatus.ACTIVE);
        when(revisionRepository.findById(r.getId())).thenReturn(Optional.of(r));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.unpin(admin, drawing.getId(), r.getId(), "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void softDeleteStampsSoftDeletedAtAndAudits() {
        DrawingRevision r = revision(RevisionStatus.ACTIVE);
        when(revisionRepository.findById(r.getId())).thenReturn(Optional.of(r));
        service.softDelete(admin, drawing.getId(), r.getId(), "127.0.0.1");
        assertEquals(RevisionStatus.SOFT_DELETED, r.getStatus());
        assertNotNull(r.getSoftDeletedAt());
        verify(auditService).record(eq(AuditAction.REVISION_SOFT_DELETED), eq(admin.getId()), anyString(),
            eq("DrawingRevision"), eq(r.getId()), any(), any());
    }

    @Test
    void viewerRequestingSoftDeletedRevisionReceives404() {
        DrawingRevision r = revision(RevisionStatus.SOFT_DELETED);
        when(revisionRepository.findById(r.getId())).thenReturn(Optional.of(r));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.compare(viewer, drawing.getId(), r.getId(), r.getId(), "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void compareReturnsMetadataAndAudits() {
        DrawingRevision left = revision(RevisionStatus.ACTIVE);
        DrawingRevision right = revision(RevisionStatus.PINNED);
        when(revisionRepository.findById(left.getId())).thenReturn(Optional.of(left));
        when(revisionRepository.findById(right.getId())).thenReturn(Optional.of(right));

        CompareResponse out = service.compare(admin, drawing.getId(), left.getId(), right.getId(), "127.0.0.1");

        assertEquals(drawing.getId(), out.drawingId());
        assertEquals(left.getId(), out.left().id());
        assertEquals(right.getId(), out.right().id());
        verify(auditService).record(eq(AuditAction.REVISION_COMPARED), eq(admin.getId()), anyString(),
            eq("Drawing"), eq(drawing.getId()), any(), any());
    }

    @Test
    void compareRejectsRevisionsFromDifferentDrawing() {
        DrawingRevision foreign = revision(RevisionStatus.ACTIVE);
        foreign.setDrawingId(UUID.randomUUID());
        when(revisionRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.compare(admin, drawing.getId(), foreign.getId(), foreign.getId(), "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void compareRequiresBothLeftAndRight() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.compare(admin, drawing.getId(), null, UUID.randomUUID(), "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    // ---- helpers ----
    private User user(Role role) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setRole(role);
        u.setUsername("u-" + u.getId());
        return u;
    }

    private DrawingRevision revision(RevisionStatus status) {
        DrawingRevision r = new DrawingRevision();
        r.setId(UUID.randomUUID());
        r.setDrawingId(drawing.getId());
        r.setProjectId(drawing.getProjectId());
        r.setRevisionNumber(1);
        r.setStatus(status);
        r.setFileSha256("deadbeef");
        r.setFilePath("/tmp/x");
        return r;
    }
}
