package com.viewer.markups;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.viewer.markups.dto.MarkupRequests;
import com.viewer.markups.dto.MarkupResponse;
import com.viewer.projects.ProjectAuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MarkupServiceTest {

    private MarkupRepository markupRepository;
    private DrawingRevisionRepository revisionRepository;
    private DrawingRepository drawingRepository;
    private ProjectAuthorizationService projectAuthz;
    private MarkupValidator validator;
    private AuditService auditService;
    private ObjectMapper mapper;
    private MarkupService service;

    private User actor;
    private Drawing drawing;
    private DrawingRevision revision;

    @BeforeEach
    void setUp() {
        markupRepository = mock(MarkupRepository.class);
        revisionRepository = mock(DrawingRevisionRepository.class);
        drawingRepository = mock(DrawingRepository.class);
        projectAuthz = mock(ProjectAuthorizationService.class);
        validator = new MarkupValidator();
        auditService = mock(AuditService.class);
        mapper = new ObjectMapper();
        service = new MarkupService(markupRepository, revisionRepository, drawingRepository,
            projectAuthz, validator, auditService, mapper);

        actor = new User();
        actor.setId(UUID.randomUUID());
        actor.setUsername("alice");
        actor.setRole(Role.ADMIN);

        drawing = new Drawing();
        drawing.setId(UUID.randomUUID());
        drawing.setProjectId(UUID.randomUUID());
        revision = new DrawingRevision();
        revision.setId(UUID.randomUUID());
        revision.setDrawingId(drawing.getId());
        revision.setStatus(RevisionStatus.ACTIVE);

        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        when(drawingRepository.findById(drawing.getId())).thenReturn(Optional.of(drawing));
        when(markupRepository.save(any(Markup.class))).thenAnswer(inv -> {
            Markup m = inv.getArgument(0);
            if (m.getId() == null) m.setId(UUID.randomUUID());
            return m;
        });
    }

    private JsonNode node(String json) {
        try { return mapper.readTree(json); } catch (Exception e) { throw new RuntimeException(e); }
    }

    @Test
    void createPersistsGeometryAndAuditsMarkupAdded() {
        MarkupResponse out = service.create(actor, revision.getId(),
            new MarkupRequests.Create("PIN", node("{\"x\":10,\"y\":20}"), "note here", "RED"),
            "127.0.0.1");
        assertEquals("PIN", out.type());
        assertEquals("RED", out.color());
        ArgumentCaptor<Markup> saved = ArgumentCaptor.forClass(Markup.class);
        verify(markupRepository).save(saved.capture());
        assertEquals(MarkupType.PIN, saved.getValue().getType());
        verify(auditService).record(eq(AuditAction.MARKUP_ADDED), eq(actor.getId()), anyString(),
            eq("Markup"), any(), any(), any());
    }

    @Test
    void createReturns404ForViewerAssignedToDifferentProject() {
        // Viewer lives on Project A; the revision/drawing belongs to Project B.
        // ProjectAuthorizationService.requireAccessibleProject throws 404 for
        // unassigned viewers (anti-enumeration defense). The markup create
        // flow must surface that same 404 rather than proceeding to persist.
        User viewer = new User();
        viewer.setId(UUID.randomUUID());
        viewer.setRole(Role.VIEWER);

        ApiException notFound = new ApiException(
            org.springframework.http.HttpStatus.NOT_FOUND,
            com.viewer.common.ErrorCodes.NOT_FOUND,
            "Project not found");
        when(projectAuthz.requireAccessibleProject(eq(viewer), eq(drawing.getProjectId())))
            .thenThrow(notFound);

        ApiException ex = assertThrows(ApiException.class, () -> service.create(
            viewer, revision.getId(),
            new MarkupRequests.Create("PIN", node("{\"x\":1,\"y\":2}"), null, "RED"),
            "127.0.0.1"));
        assertEquals("not_found", ex.getCode(),
            "viewer from another project must see a 404, not a leaked 403 or a created markup");
        verify(markupRepository, never()).save(any());
        verify(auditService, never()).record(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void listReturns404ForViewerAssignedToDifferentProject() {
        User viewer = new User();
        viewer.setId(UUID.randomUUID());
        viewer.setRole(Role.VIEWER);

        when(projectAuthz.requireAccessibleProject(eq(viewer), eq(drawing.getProjectId())))
            .thenThrow(new ApiException(
                org.springframework.http.HttpStatus.NOT_FOUND,
                com.viewer.common.ErrorCodes.NOT_FOUND,
                "Project not found"));

        ApiException ex = assertThrows(ApiException.class,
            () -> service.list(viewer, revision.getId()));
        assertEquals("not_found", ex.getCode());
        verify(markupRepository, never()).findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(any());
    }

    @Test
    void createRejectsUnknownType() {
        ApiException ex = assertThrows(ApiException.class, () -> service.create(actor, revision.getId(),
            new MarkupRequests.Create("CIRCLE", node("{}"), null, "RED"), "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void updateRejectsWhenMarkupBelongsToDifferentRevision() {
        Markup m = existingPin();
        m.setDrawingRevisionId(UUID.randomUUID());
        when(markupRepository.findById(m.getId())).thenReturn(Optional.of(m));

        ApiException ex = assertThrows(ApiException.class, () -> service.update(actor, revision.getId(),
            m.getId(),
            new MarkupRequests.Update(node("{\"x\":1,\"y\":2}"), "new note", "RED"),
            "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void updateAuditsMarkupEdited() {
        Markup m = existingPin();
        when(markupRepository.findById(m.getId())).thenReturn(Optional.of(m));

        service.update(actor, revision.getId(), m.getId(),
            new MarkupRequests.Update(node("{\"x\":9,\"y\":9}"), "edited note", null),
            "127.0.0.1");

        verify(auditService).record(eq(AuditAction.MARKUP_EDITED), eq(actor.getId()), anyString(),
            eq("Markup"), eq(m.getId()), any(), any());
    }

    @Test
    void updateWithoutGeometryKeepsExistingGeometryButValidatesCombination() {
        Markup m = existingPin();
        when(markupRepository.findById(m.getId())).thenReturn(Optional.of(m));

        // Note: null color → keep RED → validation passes.
        service.update(actor, revision.getId(), m.getId(),
            new MarkupRequests.Update(null, "just-note", null), "127.0.0.1");
        assertEquals("just-note", m.getNoteText());
    }

    @Test
    void softDeleteSetsDeletedAtAndAudits() {
        Markup m = existingPin();
        when(markupRepository.findById(m.getId())).thenReturn(Optional.of(m));

        service.softDelete(actor, revision.getId(), m.getId(), "127.0.0.1");

        assertNotNull(m.getDeletedAt());
        verify(auditService).record(eq(AuditAction.MARKUP_DELETED), eq(actor.getId()), anyString(),
            eq("Markup"), eq(m.getId()), any(), any());
    }

    @Test
    void deletingAlreadyDeletedIsNotFound() {
        Markup m = existingPin();
        m.setDeletedAt(java.time.Instant.now());
        when(markupRepository.findById(m.getId())).thenReturn(Optional.of(m));
        assertThrows(ApiException.class,
            () -> service.softDelete(actor, revision.getId(), m.getId(), "127.0.0.1"));
    }

    @Test
    void listExcludesSoftDeletedMarkups() {
        when(markupRepository.findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(revision.getId()))
            .thenReturn(List.of(existingPin()));
        List<MarkupResponse> out = service.list(actor, revision.getId());
        assertEquals(1, out.size());
    }

    @Test
    void copyToRevisionPreservesTraceabilityAndEmitsMarkupAdded() {
        DrawingRevision target = new DrawingRevision();
        target.setId(UUID.randomUUID());
        target.setDrawingId(drawing.getId());
        target.setStatus(RevisionStatus.ACTIVE);
        when(revisionRepository.findById(target.getId())).thenReturn(Optional.of(target));

        Markup source = existingPin();
        when(markupRepository.findById(source.getId())).thenReturn(Optional.of(source));

        List<MarkupResponse> out = service.copyToRevision(actor, revision.getId(),
            new MarkupRequests.CopyToRevision(target.getId(), List.of(source.getId())),
            "127.0.0.1");

        assertEquals(1, out.size());
        assertEquals(source.getId(), out.get(0).copiedFromMarkupId(),
            "copied_from_markup_id must point back to the source markup");

        ArgumentCaptor<Markup> captor = ArgumentCaptor.forClass(Markup.class);
        verify(markupRepository).save(captor.capture());
        Markup copy = captor.getValue();
        assertEquals(target.getId(), copy.getDrawingRevisionId());
        assertEquals(source.getGeometryJson(), copy.getGeometryJson());
        verify(auditService).record(eq(AuditAction.MARKUP_ADDED), any(), any(), any(), any(), any(), any());
    }

    @Test
    void copyToRevisionRejectsEmptyIdList() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.copyToRevision(actor, revision.getId(),
                new MarkupRequests.CopyToRevision(UUID.randomUUID(), List.of()),
                "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void copyToRevisionRejectsMarkupsFromADifferentSource() {
        DrawingRevision target = new DrawingRevision();
        target.setId(UUID.randomUUID());
        target.setDrawingId(drawing.getId());
        target.setStatus(RevisionStatus.ACTIVE);
        when(revisionRepository.findById(target.getId())).thenReturn(Optional.of(target));

        Markup foreign = existingPin();
        foreign.setDrawingRevisionId(UUID.randomUUID());
        when(markupRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));

        ApiException ex = assertThrows(ApiException.class,
            () -> service.copyToRevision(actor, revision.getId(),
                new MarkupRequests.CopyToRevision(target.getId(), List.of(foreign.getId())),
                "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void auditPayloadIncludesSha256OfGeometry() {
        Markup m = existingPin();
        String expected = MarkupService.sha256Hex(m.getGeometryJson());
        when(markupRepository.findById(m.getId())).thenReturn(Optional.of(m));

        service.softDelete(actor, revision.getId(), m.getId(), "127.0.0.1");

        ArgumentCaptor<String> after = ArgumentCaptor.forClass(String.class);
        verify(auditService).record(eq(AuditAction.MARKUP_DELETED), any(), any(), any(), any(), any(), after.capture());
        assertTrue(after.getValue().contains(expected));
    }

    @Test
    void exportPngDelegatesToExporterAndAudits() {
        when(markupRepository.findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(revision.getId()))
            .thenReturn(List.of(existingPin()));
        MarkupPngExporter exporter = mock(MarkupPngExporter.class);
        when(exporter.export(any(), anyInt(), anyInt(), anyBoolean(), any())).thenReturn(new byte[]{1, 2, 3});
        revision.setFilePath("/tmp/x.svg");

        byte[] bytes = service.exportPng(actor, revision.getId(),
            new MarkupRequests.ExportPng(List.of("WALLS"), true, 150, 90), exporter, "127.0.0.1");

        assertArrayEquals(new byte[]{1, 2, 3}, bytes);
        verify(exporter).export(any(), eq(150), eq(90), eq(true), any());
        verify(auditService).record(eq(AuditAction.MARKUP_EXPORTED), any(), any(), any(), any(), any(), any());
    }

    @Test
    void exportPngRejectsInvalidRotation() {
        revision.setFilePath("/tmp/x.svg");
        MarkupPngExporter exporter = mock(MarkupPngExporter.class);
        ApiException ex = assertThrows(ApiException.class,
            () -> service.exportPng(actor, revision.getId(),
                new MarkupRequests.ExportPng(null, true, 100, 45), exporter, "127.0.0.1"));
        assertEquals("invalid_rotation", ex.getCode());
    }

    // ---- helpers ----
    private Markup existingPin() {
        Markup m = new Markup();
        m.setId(UUID.randomUUID());
        m.setDrawingRevisionId(revision.getId());
        m.setAuthorUserId(actor.getId());
        m.setType(MarkupType.PIN);
        m.setColor(MarkupColor.RED);
        m.setNoteText("hello");
        m.setGeometryJson("{\"x\":10,\"y\":20}");
        return m;
    }

}
