package com.viewer.viewer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class ViewerStateService {

    public static final int ZOOM_MIN = 10;
    public static final int ZOOM_MAX = 2000;
    public static final Set<Integer> VALID_ROTATIONS = Set.of(0, 90, 180, 270);

    private final ViewerStateRepository viewerStateRepository;
    private final DrawingRepository drawingRepository;
    private final DrawingRevisionRepository revisionRepository;
    private final DrawingLayerRepository layerRepository;
    private final ProjectRepository projectRepository;
    private final ProjectAuthorizationService projectAuthz;
    private final MeasurementService measurementService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public ViewerStateService(ViewerStateRepository viewerStateRepository,
                              DrawingRepository drawingRepository,
                              DrawingRevisionRepository revisionRepository,
                              DrawingLayerRepository layerRepository,
                              ProjectRepository projectRepository,
                              ProjectAuthorizationService projectAuthz,
                              MeasurementService measurementService,
                              AuditService auditService,
                              ObjectMapper objectMapper) {
        this.viewerStateRepository = viewerStateRepository;
        this.drawingRepository = drawingRepository;
        this.revisionRepository = revisionRepository;
        this.layerRepository = layerRepository;
        this.projectRepository = projectRepository;
        this.projectAuthz = projectAuthz;
        this.measurementService = measurementService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ViewerStateResponse getOrInitialise(User actor, UUID drawingId) {
        Drawing drawing = requireDrawing(actor, drawingId);
        ViewerState state = viewerStateRepository
            .findByUserIdAndDrawingId(actor.getId(), drawing.getId())
            .orElseGet(() -> defaultFor(actor.getId(), drawing.getId()));
        return ViewerStateResponse.from(state, objectMapper);
    }

    @Transactional
    public ViewerStateResponse update(User actor, UUID drawingId, ViewerStateRequests.Update req) {
        Drawing drawing = requireDrawing(actor, drawingId);

        if (req.zoomPercent() != null && (req.zoomPercent() < ZOOM_MIN || req.zoomPercent() > ZOOM_MAX)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.ZOOM_OUT_OF_RANGE,
                "zoomPercent must be between " + ZOOM_MIN + " and " + ZOOM_MAX);
        }
        if (req.rotationDegrees() != null && !VALID_ROTATIONS.contains(req.rotationDegrees())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_ROTATION,
                "rotationDegrees must be one of 0, 90, 180, 270");
        }

        ViewerState state = viewerStateRepository
            .findByUserIdAndDrawingId(actor.getId(), drawing.getId())
            .orElseGet(() -> defaultFor(actor.getId(), drawing.getId()));

        if (req.zoomPercent() != null) state.setZoomPercent(req.zoomPercent());
        if (req.panX() != null) state.setPanX(req.panX());
        if (req.panY() != null) state.setPanY(req.panY());
        if (req.rotationDegrees() != null) state.setRotationDegrees(req.rotationDegrees());
        if (req.snapEnabled() != null) state.setSnapEnabled(req.snapEnabled());
        if (req.hiddenLayers() != null) {
            try {
                state.setHiddenLayersJson(objectMapper.writeValueAsString(req.hiddenLayers()));
            } catch (Exception ex) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "hiddenLayers must be a JSON-serialisable list");
            }
        }
        state.setUpdatedAt(Instant.now());
        viewerStateRepository.save(state);
        return ViewerStateResponse.from(state, objectMapper);
    }

    @Transactional(readOnly = true)
    public List<LayerResponse> listLayers(User actor, UUID drawingId, UUID revisionId) {
        DrawingRevision revision = requireRevision(actor, drawingId, revisionId);
        return layerRepository.findByDrawingRevisionIdOrderByLayerNameAsc(revision.getId())
            .stream()
            .map(LayerResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public MeasureResponse measure(User actor, UUID drawingId, UUID revisionId, ViewerStateRequests.Measure req) {
        if (req == null || req.pointA() == null || req.pointB() == null
            || req.pointA().x() == null || req.pointA().y() == null
            || req.pointB().x() == null || req.pointB().y() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "pointA and pointB with x/y are required");
        }
        Drawing drawing = requireDrawing(actor, drawingId);
        DrawingRevision revision = requireRevision(actor, drawingId, revisionId);
        Project project = projectRepository.findById(drawing.getProjectId())
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Project not found"));

        NativeUnit projectDefault;
        try { projectDefault = NativeUnit.valueOf(project.getDefaultUnit()); }
        catch (Exception e) { projectDefault = NativeUnit.UNITLESS; }

        MeasurementService.Result r = measurementService.measure(
            drawing.getNativeUnit(), projectDefault, drawing.getScaleFactor(),
            nullToZero(req.pointA().x()), nullToZero(req.pointA().y()),
            nullToZero(req.pointB().x()), nullToZero(req.pointB().y()));
        return new MeasureResponse(r.distanceText(), r.unit(), r.rawDistance());
    }

    @Transactional
    public FileView getFile(User actor, UUID drawingId, UUID revisionId, String sourceIp) {
        Drawing drawing = requireDrawing(actor, drawingId);
        DrawingRevision revision = requireRevision(actor, drawingId, revisionId);

        // Ensure viewer-state row exists; create on first access.
        viewerStateRepository.findByUserIdAndDrawingId(actor.getId(), drawing.getId())
            .orElseGet(() -> {
                ViewerState s = defaultFor(actor.getId(), drawing.getId());
                viewerStateRepository.save(s);
                return s;
            });
        // Audit every open, not just the first, for a complete access trail.
        auditService.record(AuditAction.DRAWING_OPENED, actor.getId(), sourceIp,
            "DrawingRevision", revision.getId(), null,
            "{\"drawingId\":\"" + drawing.getId() + "\"}");

        Path p = Path.of(revision.getFilePath());
        byte[] bytes;
        try { bytes = Files.readAllBytes(p); }
        catch (IOException ex) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND,
                "Revision file is missing on disk");
        }
        String contentType = p.toString().toLowerCase().endsWith(".svg")
            ? "image/svg+xml"
            : "application/octet-stream";
        return new FileView(bytes, contentType, p.getFileName().toString());
    }

    @Transactional(readOnly = true)
    public FileView getThumbnail(User actor, UUID drawingId, UUID revisionId) {
        requireDrawing(actor, drawingId);
        DrawingRevision revision = requireRevision(actor, drawingId, revisionId);

        if (revision.getThumbnailPath() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND,
                "Thumbnail not available for this revision");
        }
        Path p = Path.of(revision.getThumbnailPath());
        byte[] bytes;
        try { bytes = Files.readAllBytes(p); }
        catch (IOException ex) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND,
                "Thumbnail file is missing on disk");
        }
        return new FileView(bytes, "image/png", p.getFileName().toString());
    }

    public record FileView(byte[] bytes, String contentType, String filename) {}

    // ---- internals ----

    private ViewerState defaultFor(UUID userId, UUID drawingId) {
        ViewerState s = new ViewerState();
        s.setUserId(userId);
        s.setDrawingId(drawingId);
        s.setZoomPercent(100);
        s.setPanX(0);
        s.setPanY(0);
        s.setRotationDegrees(0);
        s.setHiddenLayersJson("[]");
        s.setSnapEnabled(false);
        s.setUpdatedAt(Instant.now());
        return s;
    }

    private Drawing requireDrawing(User actor, UUID drawingId) {
        Drawing drawing = drawingRepository.findById(drawingId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Drawing not found"));
        // RBAC: anyone who cannot see the project cannot see the drawing (404 defence)
        projectAuthz.requireAccessibleProject(actor, drawing.getProjectId());
        return drawing;
    }

    private DrawingRevision requireRevision(User actor, UUID drawingId, UUID revisionId) {
        Drawing drawing = requireDrawing(actor, drawingId);
        DrawingRevision revision = revisionRepository.findById(revisionId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Revision not found"));
        if (!revision.getDrawingId().equals(drawing.getId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Revision not found");
        }
        // Viewers must not see SOFT_DELETED revisions; admins may.
        if (revision.getStatus() == RevisionStatus.SOFT_DELETED
            && actor.getRole() != com.viewer.auth.Role.ADMIN) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Revision not found");
        }
        return revision;
    }

    private static BigDecimal nullToZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
