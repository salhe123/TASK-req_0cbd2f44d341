package com.viewer.viewer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.drawings.Drawing;
import com.viewer.drawings.DrawingLayer;
import com.viewer.drawings.DrawingLayerRepository;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.NativeUnit;
import com.viewer.drawings.RevisionStatus;
import com.viewer.projects.Project;
import com.viewer.projects.ProjectAuthorizationService;
import com.viewer.projects.ProjectRepository;
import com.viewer.viewer.dto.LayerResponse;
import com.viewer.viewer.dto.MeasureResponse;
import com.viewer.viewer.dto.ViewerStateRequests;
import com.viewer.viewer.dto.ViewerStateResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ViewerStateServiceTest {

    private ViewerStateRepository stateRepository;
    private DrawingRepository drawingRepository;
    private DrawingRevisionRepository revisionRepository;
    private DrawingLayerRepository layerRepository;
    private ProjectRepository projectRepository;
    private ProjectAuthorizationService projectAuthz;
    private AuditService auditService;
    private ViewerStateService service;

    private User viewer;
    private User admin;
    private Drawing drawing;
    private Project project;

    @BeforeEach
    void setUp() {
        stateRepository = mock(ViewerStateRepository.class);
        drawingRepository = mock(DrawingRepository.class);
        revisionRepository = mock(DrawingRevisionRepository.class);
        layerRepository = mock(DrawingLayerRepository.class);
        projectRepository = mock(ProjectRepository.class);
        projectAuthz = mock(ProjectAuthorizationService.class);
        auditService = mock(AuditService.class);
        MeasurementService measurementService = new MeasurementService();
        ObjectMapper mapper = new ObjectMapper();

        service = new ViewerStateService(stateRepository, drawingRepository, revisionRepository,
            layerRepository, projectRepository, projectAuthz, measurementService, auditService, mapper);

        viewer = user(Role.VIEWER);
        admin  = user(Role.ADMIN);
        project = new Project();
        project.setId(UUID.randomUUID());
        project.setDefaultUnit("METRIC_MM");
        drawing = new Drawing();
        drawing.setId(UUID.randomUUID());
        drawing.setProjectId(project.getId());
        drawing.setSheetNumber("A-101");
        drawing.setNativeUnit(NativeUnit.FEET_INCHES);

        when(drawingRepository.findById(drawing.getId())).thenReturn(Optional.of(drawing));
        when(projectRepository.findById(project.getId())).thenReturn(Optional.of(project));
        when(stateRepository.save(any(ViewerState.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void getOrInitialiseReturns404WhenViewerIsNotAssignedToDrawingsProject() {
        // Drawing lives on a project the viewer does not have access to.
        // requireAccessibleProject throws 404 (anti-enumeration) — the service
        // must surface that directly without creating a viewer_state row.
        when(projectAuthz.requireAccessibleProject(eq(viewer), eq(project.getId())))
            .thenThrow(new ApiException(
                org.springframework.http.HttpStatus.NOT_FOUND,
                com.viewer.common.ErrorCodes.NOT_FOUND, "Project not found"));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.getOrInitialise(viewer, drawing.getId()));
        assertEquals("not_found", ex.getCode());
        verify(stateRepository, never()).save(any());
    }

    @Test
    void getFileReturns404WhenViewerIsNotAssignedToDrawingsProject() {
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.ACTIVE);
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        when(projectAuthz.requireAccessibleProject(eq(viewer), eq(project.getId())))
            .thenThrow(new ApiException(
                org.springframework.http.HttpStatus.NOT_FOUND,
                com.viewer.common.ErrorCodes.NOT_FOUND, "Project not found"));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.getFile(viewer, drawing.getId(), revision.getId(), "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
        verify(auditService, never()).record(eq(AuditAction.DRAWING_OPENED), any(), any(),
            any(), any(), any(), any());
    }

    @Test
    void listLayersReturns404WhenViewerIsNotAssignedToDrawingsProject() {
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.ACTIVE);
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        when(projectAuthz.requireAccessibleProject(eq(viewer), eq(project.getId())))
            .thenThrow(new ApiException(
                org.springframework.http.HttpStatus.NOT_FOUND,
                com.viewer.common.ErrorCodes.NOT_FOUND, "Project not found"));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.listLayers(viewer, drawing.getId(), revision.getId()));
        assertEquals("not_found", ex.getCode());
        verify(layerRepository, never()).findByDrawingRevisionIdOrderByLayerNameAsc(any());
    }

    @Test
    void getOrInitialiseReturnsDefaultsWhenAbsent() {
        when(stateRepository.findByUserIdAndDrawingId(viewer.getId(), drawing.getId()))
            .thenReturn(Optional.empty());
        ViewerStateResponse out = service.getOrInitialise(viewer, drawing.getId());
        assertEquals(100, out.zoomPercent());
        assertEquals(0, out.panX());
        assertEquals(0, out.rotationDegrees());
        assertTrue(out.hiddenLayers().isEmpty());
    }

    @Test
    void zoomBelowTenRejectedWithZoomOutOfRange() {
        when(stateRepository.findByUserIdAndDrawingId(any(), any())).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class, () -> service.update(
            viewer, drawing.getId(),
            new ViewerStateRequests.Update(5, null, null, null, null, null)));
        assertEquals("zoom_out_of_range", ex.getCode());
    }

    @Test
    void zoomAboveTwoThousandRejectedWithZoomOutOfRange() {
        when(stateRepository.findByUserIdAndDrawingId(any(), any())).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class, () -> service.update(
            viewer, drawing.getId(),
            new ViewerStateRequests.Update(2001, null, null, null, null, null)));
        assertEquals("zoom_out_of_range", ex.getCode());
    }

    @Test
    void rotationNotInWhitelistRejected() {
        ApiException ex = assertThrows(ApiException.class, () -> service.update(
            viewer, drawing.getId(),
            new ViewerStateRequests.Update(null, null, null, 45, null, null)));
        assertEquals("invalid_rotation", ex.getCode());
    }

    @Test
    void rotationWhitelistAcceptsZeroNinetyOneEightyTwoSeventy() {
        when(stateRepository.findByUserIdAndDrawingId(any(), any())).thenReturn(Optional.empty());
        for (int r : List.of(0, 90, 180, 270)) {
            ViewerStateResponse out = service.update(viewer, drawing.getId(),
                new ViewerStateRequests.Update(null, null, null, r, null, null));
            assertEquals(r, out.rotationDegrees());
        }
    }

    @Test
    void updatePersistsHiddenLayersAsJson() {
        when(stateRepository.findByUserIdAndDrawingId(any(), any())).thenReturn(Optional.empty());
        ViewerStateResponse out = service.update(viewer, drawing.getId(),
            new ViewerStateRequests.Update(150, 12.0, 34.0, 90, List.of("WALLS", "DOORS"), true));
        assertEquals(150, out.zoomPercent());
        assertEquals(12.0, out.panX());
        assertEquals(34.0, out.panY());
        assertTrue(out.snapEnabled());
        assertTrue(out.hiddenLayers().contains("WALLS"));
        assertTrue(out.hiddenLayers().contains("DOORS"));
    }

    @Test
    void listLayersAuthorises() {
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.ACTIVE);
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        DrawingLayer layer = new DrawingLayer();
        layer.setId(UUID.randomUUID());
        layer.setDrawingRevisionId(revision.getId());
        layer.setLayerName("WALLS");
        layer.setColorRgb(0xFF0000);
        layer.setDefaultVisible(true);
        when(layerRepository.findByDrawingRevisionIdOrderByLayerNameAsc(revision.getId()))
            .thenReturn(List.of(layer));

        List<LayerResponse> layers = service.listLayers(viewer, drawing.getId(), revision.getId());
        assertEquals(1, layers.size());
        assertEquals("WALLS", layers.get(0).name());
    }

    @Test
    void viewerSeesSoftDeletedRevisionAsNotFound() {
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.SOFT_DELETED);
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.listLayers(viewer, drawing.getId(), revision.getId()));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void adminSeesSoftDeletedRevision() {
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.SOFT_DELETED);
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        when(layerRepository.findByDrawingRevisionIdOrderByLayerNameAsc(revision.getId()))
            .thenReturn(List.of());
        List<LayerResponse> layers = service.listLayers(admin, drawing.getId(), revision.getId());
        assertNotNull(layers);
    }

    @Test
    void measureFallsBackToProjectDefaultUnitWhenDrawingIsUnitless() {
        drawing.setNativeUnit(NativeUnit.UNITLESS);
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.ACTIVE);
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));

        MeasureResponse out = service.measure(viewer, drawing.getId(), revision.getId(),
            new ViewerStateRequests.Measure(
                new ViewerStateRequests.Point(BigDecimal.ZERO, BigDecimal.ZERO),
                new ViewerStateRequests.Point(new BigDecimal("3"), new BigDecimal("4"))));

        assertEquals("mm", out.unit(), "project default METRIC_MM must be used");
        assertTrue(out.distanceText().endsWith(" mm"));
    }

    @Test
    void measureRejectsMissingPayload() {
        ApiException ex = assertThrows(ApiException.class, () -> service.measure(
            viewer, drawing.getId(), UUID.randomUUID(),
            new ViewerStateRequests.Measure(null, null)));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void firstFileGetWritesDrawingOpenedAudit(@TempDir Path tempDir) throws Exception {
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.ACTIVE);
        Path filePath = tempDir.resolve("A-101.svg");
        Files.writeString(filePath, "<svg xmlns=\"http://www.w3.org/2000/svg\"/>");
        revision.setFilePath(filePath.toString());
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        when(stateRepository.findByUserIdAndDrawingId(viewer.getId(), drawing.getId()))
            .thenReturn(Optional.empty());

        ViewerStateService.FileView view = service.getFile(viewer, drawing.getId(), revision.getId(), "127.0.0.1");

        assertNotNull(view.bytes());
        assertEquals("image/svg+xml", view.contentType());
        verify(auditService).record(eq(AuditAction.DRAWING_OPENED), eq(viewer.getId()), anyString(),
            eq("DrawingRevision"), eq(revision.getId()), any(), any());
    }

    @Test
    void subsequentFileGetAlsoWritesDrawingOpenedAudit(@TempDir Path tempDir) throws Exception {
        // Every open is an auditable access event — not just the first time a
        // viewer-state row is created. This is required by plan.md §5's audit
        // trail so a forensic search can reconstruct who opened which drawing
        // when, which matters even across repeat visits.
        DrawingRevision revision = revision(drawing.getId(), RevisionStatus.ACTIVE);
        Path filePath = tempDir.resolve("A-101.svg");
        Files.writeString(filePath, "<svg xmlns=\"http://www.w3.org/2000/svg\"/>");
        revision.setFilePath(filePath.toString());
        when(revisionRepository.findById(revision.getId())).thenReturn(Optional.of(revision));
        ViewerState existing = new ViewerState();
        existing.setUserId(viewer.getId());
        existing.setDrawingId(drawing.getId());
        when(stateRepository.findByUserIdAndDrawingId(viewer.getId(), drawing.getId()))
            .thenReturn(Optional.of(existing));

        service.getFile(viewer, drawing.getId(), revision.getId(), "127.0.0.1");

        verify(auditService).record(eq(AuditAction.DRAWING_OPENED), eq(viewer.getId()), anyString(),
            eq("DrawingRevision"), eq(revision.getId()), any(), any());
    }

    @Test
    void missingDrawingReturns404() {
        UUID id = UUID.randomUUID();
        when(drawingRepository.findById(id)).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class,
            () -> service.getOrInitialise(viewer, id));
        assertEquals("not_found", ex.getCode());
    }

    // ---- helpers ----

    private User user(Role role) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setUsername("u-" + u.getId());
        u.setRole(role);
        u.setActive(true);
        return u;
    }

    private DrawingRevision revision(UUID drawingId, RevisionStatus status) {
        DrawingRevision r = new DrawingRevision();
        r.setId(UUID.randomUUID());
        r.setDrawingId(drawingId);
        r.setProjectId(drawing.getProjectId());
        r.setRevisionNumber(1);
        r.setStatus(status);
        r.setFileSha256("deadbeef");
        r.setFilePath("/tmp/x");
        return r;
    }
}
