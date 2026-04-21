package com.viewer.drawings;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.drawings.dto.FileImportResult;
import com.viewer.drawings.parse.DxfScanner;
import com.viewer.drawings.parse.DxfToSvgConverter;
import com.viewer.drawings.parse.SvgInspector;
import com.viewer.drawings.parse.SvgSanitizer;
import com.viewer.drawings.storage.DrawingFileStorage;
import com.viewer.drawings.storage.ThumbnailRenderer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-file pipeline — plan.md §4 step-by-step:
 * format validation → SHA-256 → identity extraction → SHA-dedup → decision tree
 * (new sheet / same sheet + same hash / same sheet + new hash) → layer extraction →
 * $INSUNITS mapping → file storage → thumbnail → FILE_IMPORTED audit.
 *
 * Each call runs in its own transaction. Failures that throw roll back any
 * partial DB writes; the file on disk may be left orphaned and is cleaned
 * by the Phase-7 reaper.
 */
@Service
public class FileImportPipeline {

    private final DrawingRepository drawingRepository;
    private final DrawingRevisionRepository revisionRepository;
    private final DrawingLayerRepository layerRepository;
    private final DrawingFileStorage fileStorage;
    private final ThumbnailRenderer thumbnailRenderer;
    private final AuditService auditService;

    public FileImportPipeline(DrawingRepository drawingRepository,
                              DrawingRevisionRepository revisionRepository,
                              DrawingLayerRepository layerRepository,
                              DrawingFileStorage fileStorage,
                              ThumbnailRenderer thumbnailRenderer,
                              AuditService auditService) {
        this.drawingRepository = drawingRepository;
        this.revisionRepository = revisionRepository;
        this.layerRepository = layerRepository;
        this.fileStorage = fileStorage;
        this.thumbnailRenderer = thumbnailRenderer;
        this.auditService = auditService;
    }

    @Transactional
    public FileImportResult process(UUID actorId, UUID projectId, String filename, byte[] bytes, String sourceIp) {
        if (filename == null || filename.isBlank()) filename = "unnamed";

        String ext = extensionOf(filename);
        if (!"dxf".equals(ext) && !"svg".equals(ext)) {
            return FileImportResult.invalidFormat(filename,
                "Unsupported file extension; only .dxf and .svg are accepted");
        }

        Extracted meta = parseOrReject(ext, bytes, filename);
        if (meta == null) {
            return FileImportResult.invalidFormat(filename,
                "dxf".equals(ext)
                    ? "DXF missing $ACADVER or ENDSEC markers"
                    : "Missing <svg> root");
        }

        String sha = sha256Hex(bytes);

        // Plan §4 step 4 — project-scoped SHA dedup short-circuit.
        Optional<DrawingRevision> sameSha = revisionRepository
            .findFirstByProjectIdAndFileSha256(projectId, sha);
        if (sameSha.isPresent()) {
            DrawingRevision existing = sameSha.get();
            return FileImportResult.duplicate(filename, existing.getDrawingId(), existing.getRevisionNumber());
        }

        String sheetNumber = meta.sheetName != null && !meta.sheetName.isBlank()
            ? meta.sheetName.trim()
            : filenameStem(filename);

        Optional<Drawing> existingDrawing = drawingRepository
            .findByProjectAndSheetIgnoreCase(projectId, sheetNumber);

        Drawing drawing;
        int newRevisionNumber;
        if (existingDrawing.isEmpty()) {
            drawing = new Drawing();
            drawing.setProjectId(projectId);
            drawing.setSheetNumber(sheetNumber);
            drawing.setTitle(sheetNumber);
            drawing.setNativeUnit(meta.nativeUnit);
            // Scale is taken from $DIMSCALE / $CELTSCALE in the DXF header when
            // available, so measurements match the file author's intent without
            // manual calibration. SVG uploads fall through to the 1.0 default
            // (admins can override via PATCH /api/drawings/{id}).
            if (meta.scaleFactor != null && meta.scaleFactor > 0) {
                drawing.setScaleFactor(meta.scaleFactor);
            }
            drawing = drawingRepository.save(drawing);
            newRevisionNumber = 1;
        } else {
            drawing = existingDrawing.get();

            // The prompt cap is "up to 10 stored revisions per drawing" — a
            // hard cap on the total number of retained rows, not just on live
            // rows. When at cap, evict the oldest non-PINNED revision: prefer
            // an already-SOFT_DELETED row (they're the natural eviction queue)
            // and fall back to the oldest ACTIVE row. Eviction is a hard
            // delete — DB row plus on-disk files — so the cap stays literally
            // bounded instead of growing through soft-deleted rows over time.
            List<DrawingRevision> all = revisionRepository
                .findByDrawingIdOrderByRevisionNumberAsc(drawing.getId());
            if (all.size() >= 10) {
                DrawingRevision victim = all.stream()
                    .filter(r -> r.getStatus() == RevisionStatus.SOFT_DELETED).findFirst()
                    .or(() -> all.stream().filter(r -> r.getStatus() == RevisionStatus.ACTIVE).findFirst())
                    .orElse(null);
                if (victim == null) {
                    return FileImportResult.revisionLimit(filename, drawing.getId(),
                        "All 10 revisions are PINNED; unpin one before importing another");
                }
                if (victim.getFilePath() != null) {
                    fileStorage.deleteQuietly(Path.of(victim.getFilePath()));
                }
                if (victim.getThumbnailPath() != null) {
                    fileStorage.deleteQuietly(Path.of(victim.getThumbnailPath()));
                }
                revisionRepository.delete(victim);
                auditService.record(AuditAction.REVISION_SOFT_DELETED, actorId, sourceIp,
                    "DrawingRevision", victim.getId(), null,
                    "{\"reason\":\"auto-evicted-at-10-rev-cap\",\"hardDeleted\":true}");
            }

            // Plan: revision numbering is monotonically increasing — we use
            // max-seen + 1 so evicting row N does not let a later import
            // reuse the number N.
            int max = revisionRepository.findTopByDrawingIdOrderByRevisionNumberDesc(drawing.getId())
                .map(DrawingRevision::getRevisionNumber).orElse(0);
            newRevisionNumber = max + 1;
        }

        DrawingRevision revision = new DrawingRevision();
        revision.setDrawingId(drawing.getId());
        revision.setProjectId(projectId);
        revision.setDiscipline(drawing.getDiscipline());
        revision.setRevisionNumber(newRevisionNumber);
        revision.setFileSha256(sha);
        revision.setUploadedBy(actorId);
        revision.setStatus(RevisionStatus.ACTIVE);

        // Persist first to get an id, then write the bytes to a path that
        // embeds that id. We use the pre-generated UUID on the way in.
        UUID revisionId = UUID.randomUUID();
        revision.setId(revisionId);

        // DXF is converted to SVG at import time so the viewer always has a
        // renderable SVG asset (and per-layer <g data-layer> structure the
        // Angular canvas uses for layer toggles). The original DXF bytes are
        // only needed for audit/evidence, not for rendering, so we do not
        // persist them separately.
        //
        // Every stored SVG — whether uploaded raw or generated from DXF —
        // passes through SvgSanitizer first, which strips <script>,
        // event-handler attributes, and external/javascript: hrefs. This
        // keeps the viewer and compare panes safe regardless of how they
        // render the bytes.
        byte[] viewerBytes;
        String storedExt;
        java.util.Map<String, Integer> skipped = null;
        if ("dxf".equals(ext)) {
            DxfToSvgConverter.Result conv = DxfToSvgConverter.convert(bytes);
            byte[] rawSvg = conv.svg().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            viewerBytes = SvgSanitizer.sanitize(rawSvg);
            storedExt = "svg";
            if (!conv.skippedEntities().isEmpty()) {
                skipped = new java.util.LinkedHashMap<>();
                for (var entry : conv.skippedEntities().entrySet()) {
                    skipped.put("SKIPPED_" + entry.getKey(), entry.getValue());
                }
            }
        } else {
            viewerBytes = SvgSanitizer.sanitize(bytes);
            storedExt = "svg";
        }
        Path diskPath = fileStorage.saveDrawingFile(projectId, drawing.getId(), revisionId, storedExt, viewerBytes);
        revision.setFilePath(diskPath.toString());
        registerRollbackCleanup(diskPath);

        byte[] thumb = thumbnailRenderer.renderSvg(viewerBytes);
        Path thumbPath = fileStorage.saveThumbnail(projectId, drawing.getId(), revisionId, thumb);
        revision.setThumbnailPath(thumbPath.toString());
        registerRollbackCleanup(thumbPath);

        revisionRepository.save(revision);

        for (DxfScanner.LayerInfo li : meta.layers) {
            DrawingLayer layer = new DrawingLayer();
            layer.setDrawingRevisionId(revisionId);
            layer.setLayerName(li.name());
            layer.setColorRgb(li.colorRgb());
            layer.setDefaultVisible(li.defaultVisible());
            layerRepository.save(layer);
        }

        auditService.record(AuditAction.FILE_IMPORTED, actorId, sourceIp,
            "DrawingRevision", revisionId, null,
            "{\"sha256\":\"" + sha + "\",\"size\":" + bytes.length
                + ",\"revisionNumber\":" + newRevisionNumber
                + (skipped == null ? "" : ",\"skipped\":" + skipped.size())
                + "}");

        return FileImportResult.accepted(filename, drawing.getId(), revisionId, newRevisionNumber, skipped);
    }

    /**
     * Register a file for deletion if the enclosing transaction rolls back.
     * The storage write has already happened (we needed a real path in order
     * to set it on the revision row), so if the DB row never commits we'd
     * otherwise leave an orphan. The synchronisation hook fires only on
     * rollback — on commit the file stays and is tracked by the revision row.
     *
     * No-op when called outside an active transaction (e.g. in unit tests).
     */
    private void registerRollbackCleanup(Path path) {
        if (path == null) return;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    fileStorage.deleteQuietly(path);
                }
            }
        });
    }

    private Extracted parseOrReject(String ext, byte[] bytes, String filename) {
        if ("dxf".equals(ext)) {
            DxfScanner scanner = new DxfScanner(bytes);
            if (!scanner.isValidAscii()) return null;
            return new Extracted(
                scanner.sheetName().orElse(null),
                scanner.nativeUnit(),
                scanner.layers(),
                scanner.scaleFactor().orElse(null));
        }
        SvgInspector.SvgMetadata svg = SvgInspector.inspect(bytes);
        if (!svg.valid()) return null;
        return new Extracted(svg.title(), NativeUnit.UNITLESS, List.of(), null);
    }

    private static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return (dot < 0 || dot == filename.length() - 1) ? "" : filename.substring(dot + 1).toLowerCase();
    }

    private static String filenameStem(String filename) {
        String base = filename;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) base = base.substring(slash + 1);
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        return base;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private record Extracted(String sheetName,
                             NativeUnit nativeUnit,
                             List<DxfScanner.LayerInfo> layers,
                             Double scaleFactor) {}
}
