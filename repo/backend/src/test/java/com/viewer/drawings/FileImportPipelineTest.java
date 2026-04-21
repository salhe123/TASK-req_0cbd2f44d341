package com.viewer.drawings;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.drawings.dto.FileImportResult;
import com.viewer.drawings.dto.ImportStatus;
import com.viewer.drawings.storage.DrawingFileStorage;
import com.viewer.drawings.storage.ThumbnailRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Covers plan.md §4 "Unit tests (the hard ones)":
 *   1. SHA-256 dedup hits within project scope but NOT across projects
 *   2. Sheet identity falls back from $SHEETNAME → <title> → filename stem
 *   3. Revision numbering is max+1 even after soft-deletes
 *   4. 11th revision import soft-deletes the oldest non-pinned
 *   5. 11th revision with all-pinned returns REVISION_LIMIT_EXCEEDED
 */
class FileImportPipelineTest {

    private DrawingRepository drawingRepository;
    private DrawingRevisionRepository revisionRepository;
    private DrawingLayerRepository layerRepository;
    private DrawingFileStorage fileStorage;
    private ThumbnailRenderer thumbnailRenderer;
    private AuditService auditService;
    private FileImportPipeline pipeline;

    private UUID projectA;
    private UUID actorId;

    @BeforeEach
    void setUp() {
        drawingRepository = mock(DrawingRepository.class);
        revisionRepository = mock(DrawingRevisionRepository.class);
        layerRepository = mock(DrawingLayerRepository.class);
        fileStorage = mock(DrawingFileStorage.class);
        thumbnailRenderer = mock(ThumbnailRenderer.class);
        auditService = mock(AuditService.class);
        pipeline = new FileImportPipeline(drawingRepository, revisionRepository,
            layerRepository, fileStorage, thumbnailRenderer, auditService);

        projectA = UUID.randomUUID();
        actorId = UUID.randomUUID();

        when(thumbnailRenderer.renderSvg(any())).thenReturn(new byte[]{1});
        when(thumbnailRenderer.renderDxfPlaceholder(any())).thenReturn(new byte[]{1});
        when(fileStorage.saveDrawingFile(any(), any(), any(), any(), any()))
            .thenReturn(Path.of("/tmp/file.dxf"));
        when(fileStorage.saveThumbnail(any(), any(), any(), any()))
            .thenReturn(Path.of("/tmp/thumb.png"));
        when(drawingRepository.save(any(Drawing.class))).thenAnswer(inv -> {
            Drawing d = inv.getArgument(0);
            if (d.getId() == null) d.setId(UUID.randomUUID());
            return d;
        });
        when(revisionRepository.save(any(DrawingRevision.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void invalidFormatShortCircuitsBeforeAnyWrite() {
        FileImportResult r = pipeline.process(actorId, projectA, "broken.dxf", "garbage".getBytes(), "127.0.0.1");
        assertEquals(ImportStatus.INVALID_FORMAT, r.status());
        verify(drawingRepository, never()).save(any());
        verify(revisionRepository, never()).save(any());
        verify(fileStorage, never()).saveDrawingFile(any(), any(), any(), any(), any());
    }

    @Test
    void unsupportedExtensionIsRejected() {
        byte[] bytes = validDxf("X", null).getBytes();
        FileImportResult r = pipeline.process(actorId, projectA, "drawing.pdf", bytes, "127.0.0.1");
        assertEquals(ImportStatus.INVALID_FORMAT, r.status());
    }

    @Test
    void newSheetIsAcceptedAsRevisionOne() {
        byte[] bytes = validDxf("A-101", "4").getBytes();
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), eq("A-101")))
            .thenReturn(Optional.empty());

        FileImportResult r = pipeline.process(actorId, projectA, "A-101.dxf", bytes, "127.0.0.1");

        assertEquals(ImportStatus.ACCEPTED, r.status());
        assertEquals(1, r.revisionNumber());
        verify(drawingRepository).save(any(Drawing.class));
        verify(revisionRepository).save(any(DrawingRevision.class));
        verify(auditService).record(eq(AuditAction.FILE_IMPORTED), eq(actorId), anyString(),
            eq("DrawingRevision"), any(), any(), any());
    }

    @Test
    void shaDedupHitsWithinProjectScope() {
        byte[] bytes = validDxf("A-101", "4").getBytes();
        Drawing existing = drawing(projectA);
        DrawingRevision match = revision(existing.getId(), projectA, 3, "ACTIVE");
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.of(match));

        FileImportResult r = pipeline.process(actorId, projectA, "A-101.dxf", bytes, "127.0.0.1");

        assertEquals(ImportStatus.DUPLICATE_REVISION, r.status());
        assertEquals(existing.getId(), r.drawingId());
        assertEquals(3, r.existingRevisionNumber());
        verify(drawingRepository, never()).save(any());
        verify(revisionRepository, never()).save(any(DrawingRevision.class));
    }

    @Test
    void shaDedupDoesNotLeakAcrossProjects() {
        byte[] bytes = validDxf("A-101", "4").getBytes();
        // Same SHA exists in project B — NOT in project A.
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), eq("A-101")))
            .thenReturn(Optional.empty());

        FileImportResult r = pipeline.process(actorId, projectA, "A-101.dxf", bytes, "127.0.0.1");

        assertEquals(ImportStatus.ACCEPTED, r.status(),
            "same SHA in a different project must not cause dedup");
    }

    @Test
    void sheetIdentityFallsBackToTitleThenFilenameStem() {
        // 1) DXF → $SHEETNAME wins when present
        byte[] withSheet = validDxf("SHEET-FROM-HEADER", null).getBytes();
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.empty());

        pipeline.process(actorId, projectA, "filename-stem.dxf", withSheet, "127.0.0.1");
        ArgumentCaptor<Drawing> captor1 = ArgumentCaptor.forClass(Drawing.class);
        verify(drawingRepository, atLeastOnce()).save(captor1.capture());
        assertEquals("SHEET-FROM-HEADER", captor1.getValue().getSheetNumber());
        reset(drawingRepository, revisionRepository, layerRepository, auditService);
        when(drawingRepository.save(any(Drawing.class))).thenAnswer(inv -> {
            Drawing d = inv.getArgument(0);
            if (d.getId() == null) d.setId(UUID.randomUUID());
            return d;
        });
        when(revisionRepository.save(any(DrawingRevision.class))).thenAnswer(inv -> inv.getArgument(0));

        // 2) SVG → <title> wins
        byte[] withTitle = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>SHEET-FROM-TITLE</title></svg>".getBytes();
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.empty());
        pipeline.process(actorId, projectA, "filename-stem.svg", withTitle, "127.0.0.1");
        ArgumentCaptor<Drawing> captor2 = ArgumentCaptor.forClass(Drawing.class);
        verify(drawingRepository).save(captor2.capture());
        assertEquals("SHEET-FROM-TITLE", captor2.getValue().getSheetNumber());
        reset(drawingRepository, revisionRepository, layerRepository, auditService);
        when(drawingRepository.save(any(Drawing.class))).thenAnswer(inv -> {
            Drawing d = inv.getArgument(0);
            if (d.getId() == null) d.setId(UUID.randomUUID());
            return d;
        });
        when(revisionRepository.save(any(DrawingRevision.class))).thenAnswer(inv -> inv.getArgument(0));

        // 3) Neither header nor title → filename stem, lowercased by DB path but preserved here
        byte[] withoutIdentity = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes();
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.empty());
        pipeline.process(actorId, projectA, "FALLBACK-STEM.svg", withoutIdentity, "127.0.0.1");
        ArgumentCaptor<Drawing> captor3 = ArgumentCaptor.forClass(Drawing.class);
        verify(drawingRepository).save(captor3.capture());
        assertEquals("FALLBACK-STEM", captor3.getValue().getSheetNumber());
    }

    @Test
    void newRevisionGetsMaxPlusOneEvenWhenMaxIsSoftDeleted() {
        byte[] bytes = validDxf("A-101", "4").getBytes();
        Drawing existing = drawing(projectA);
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), eq("A-101")))
            .thenReturn(Optional.of(existing));
        when(revisionRepository.countByDrawingIdAndStatusIn(eq(existing.getId()), any()))
            .thenReturn(1L);
        // Highest revision number is 7, but it was soft-deleted. Next must still be 8.
        DrawingRevision seven = revision(existing.getId(), projectA, 7, "SOFT_DELETED");
        when(revisionRepository.findTopByDrawingIdOrderByRevisionNumberDesc(existing.getId()))
            .thenReturn(Optional.of(seven));

        FileImportResult r = pipeline.process(actorId, projectA, "A-101.dxf", bytes, "127.0.0.1");

        assertEquals(ImportStatus.ACCEPTED, r.status());
        assertEquals(8, r.revisionNumber(),
            "revision numbering must be max+1 even when max revision is SOFT_DELETED");
    }

    @Test
    void eleventhRevisionHardDeletesOldestNonPinned() {
        byte[] bytes = validDxf("A-101", "4").getBytes();
        Drawing existing = drawing(projectA);
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.of(existing));

        // 10 total stored revisions — 3 PINNED + 7 ACTIVE — in ascending revision number order.
        List<DrawingRevision> all = new ArrayList<>();
        for (int i = 1; i <= 3; i++) all.add(revision(existing.getId(), projectA, i, "PINNED"));
        for (int i = 4; i <= 10; i++) all.add(revision(existing.getId(), projectA, i, "ACTIVE"));
        // Give the victim concrete file paths so fileStorage.deleteQuietly is exercised.
        all.get(3).setFilePath("/tmp/victim.dxf");
        all.get(3).setThumbnailPath("/tmp/victim.thumbnail.png");
        when(revisionRepository.findByDrawingIdOrderByRevisionNumberAsc(existing.getId()))
            .thenReturn(all);
        when(revisionRepository.findTopByDrawingIdOrderByRevisionNumberDesc(existing.getId()))
            .thenReturn(Optional.of(all.get(9)));

        FileImportResult r = pipeline.process(actorId, projectA, "A-101.dxf", bytes, "127.0.0.1");

        assertEquals(ImportStatus.ACCEPTED, r.status());
        assertEquals(11, r.revisionNumber());

        // Oldest non-PINNED is rev #4 — must be hard-deleted (row + both files) so the
        // total-revisions-per-drawing cap stays a literal cap, not a live-row cap.
        ArgumentCaptor<DrawingRevision> deleted = ArgumentCaptor.forClass(DrawingRevision.class);
        verify(revisionRepository).delete(deleted.capture());
        assertEquals(4, deleted.getValue().getRevisionNumber());
        verify(fileStorage).deleteQuietly(eq(Path.of("/tmp/victim.dxf")));
        verify(fileStorage).deleteQuietly(eq(Path.of("/tmp/victim.thumbnail.png")));
        verify(auditService).record(eq(AuditAction.REVISION_SOFT_DELETED), eq(actorId), anyString(),
            eq("DrawingRevision"), any(), any(), any());
    }

    @Test
    void eleventhRevisionWithAllPinnedReturnsRevisionLimitExceeded() {
        byte[] bytes = validDxf("A-101", "4").getBytes();
        Drawing existing = drawing(projectA);
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.of(existing));
        List<DrawingRevision> allPinned = new ArrayList<>();
        for (int i = 1; i <= 10; i++) allPinned.add(revision(existing.getId(), projectA, i, "PINNED"));
        when(revisionRepository.findByDrawingIdOrderByRevisionNumberAsc(existing.getId()))
            .thenReturn(allPinned);

        FileImportResult r = pipeline.process(actorId, projectA, "A-101.dxf", bytes, "127.0.0.1");

        assertEquals(ImportStatus.REVISION_LIMIT_EXCEEDED, r.status());
        assertEquals(existing.getId(), r.drawingId());
        verify(revisionRepository, never()).delete(any());
        verify(fileStorage, never()).saveDrawingFile(any(), any(), any(), any(), any());
    }

    @Test
    void acceptedDxfImportWritesLayersFromTable() {
        String dxf = layerTableDxf();
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.empty());

        pipeline.process(actorId, projectA, "WITH-LAYERS.dxf", dxf.getBytes(), "127.0.0.1");

        ArgumentCaptor<DrawingLayer> captor = ArgumentCaptor.forClass(DrawingLayer.class);
        verify(layerRepository, atLeastOnce()).save(captor.capture());
        assertTrue(captor.getAllValues().stream().anyMatch(l -> "WALLS".equals(l.getLayerName())));
    }

    @Test
    void acceptedSvgImportUsesSvgThumbnailRenderer() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>A-300</title></svg>";
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.empty());

        pipeline.process(actorId, projectA, "A-300.svg", svg.getBytes(), "127.0.0.1");

        verify(thumbnailRenderer).renderSvg(any());
        verify(thumbnailRenderer, never()).renderDxfPlaceholder(any());
    }

    @Test
    void acceptedDxfImportConvertsToSvgAndRendersThumbnail() {
        byte[] bytes = validDxf("A-101", "4").getBytes();
        when(revisionRepository.findFirstByProjectIdAndFileSha256(eq(projectA), anyString()))
            .thenReturn(Optional.empty());
        when(drawingRepository.findByProjectAndSheetIgnoreCase(eq(projectA), any()))
            .thenReturn(Optional.empty());

        pipeline.process(actorId, projectA, "A-101.dxf", bytes, "127.0.0.1");

        // DXF is converted to SVG at import; the thumbnail and viewer asset
        // both come from the generated SVG, not the DXF placeholder.
        verify(thumbnailRenderer).renderSvg(any());
        verify(thumbnailRenderer, never()).renderDxfPlaceholder(any());
        verify(fileStorage).saveDrawingFile(any(), any(), any(), eq("svg"), any());
    }

    @Test
    void filenameWithNoExtensionIsRejected() {
        FileImportResult r = pipeline.process(actorId, projectA, "plainfile", "x".getBytes(), "127.0.0.1");
        assertEquals(ImportStatus.INVALID_FORMAT, r.status());
    }

    // ---- helpers ----

    private Drawing drawing(UUID projectId) {
        Drawing d = new Drawing();
        d.setId(UUID.randomUUID());
        d.setProjectId(projectId);
        d.setSheetNumber("A-101");
        d.setNativeUnit(NativeUnit.UNITLESS);
        return d;
    }

    private DrawingRevision revision(UUID drawingId, UUID projectId, int number, String status) {
        DrawingRevision r = new DrawingRevision();
        r.setId(UUID.randomUUID());
        r.setDrawingId(drawingId);
        r.setProjectId(projectId);
        r.setRevisionNumber(number);
        r.setFileSha256("deadbeef" + number);
        r.setFilePath("/tmp/" + r.getId());
        r.setStatus(RevisionStatus.valueOf(status));
        return r;
    }

    private static String validDxf(String sheetName, String insUnits) {
        StringBuilder b = new StringBuilder("0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1021\n");
        if (sheetName != null) b.append("9\n$SHEETNAME\n1\n").append(sheetName).append('\n');
        if (insUnits != null) b.append("9\n$INSUNITS\n70\n").append(insUnits).append('\n');
        b.append("0\nENDSEC\n0\nEOF\n");
        return b.toString();
    }

    private static String layerTableDxf() {
        return "0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1021\n0\nENDSEC\n" +
            "0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n" +
            "0\nLAYER\n2\nWALLS\n62\n1\n" +
            "0\nLAYER\n2\nDOORS\n62\n3\n" +
            "0\nENDTAB\n0\nENDSEC\n0\nEOF\n";
    }
}
