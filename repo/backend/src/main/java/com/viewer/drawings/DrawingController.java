package com.viewer.drawings;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.drawings.dto.DrawingResponse;
import com.viewer.projects.ProjectAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class DrawingController {

    // Prompt-canonical taxonomy (5 values). Expanding beyond this set requires
    // a contract revision in CONTRACT_CHANGES.md.
    static final Set<String> DISCIPLINES = Set.of(
        "ARCHITECTURAL","STRUCTURAL","MECHANICAL","ELECTRICAL","PLUMBING");

    // Prompt-canonical taxonomy: ISO A0–A4 only. "Unknown/unsized" is
    // represented by NULL rather than a sentinel value to keep the enum
    // tight. Any expansion must be paired with a CONTRACT_CHANGES.md note.
    static final Set<String> SHEET_SIZES = Set.of("A0","A1","A2","A3","A4");

    private final DrawingRepository drawingRepository;
    private final DrawingRevisionRepository revisionRepository;
    private final ProjectAuthorizationService authorizationService;

    public DrawingController(DrawingRepository drawingRepository,
                             DrawingRevisionRepository revisionRepository,
                             ProjectAuthorizationService authorizationService) {
        this.drawingRepository = drawingRepository;
        this.revisionRepository = revisionRepository;
        this.authorizationService = authorizationService;
    }

    @GetMapping("/projects/{projectId}/drawings")
    public List<DrawingResponse> listByProject(@PathVariable UUID projectId,
                                               HttpServletRequest http) {
        User actor = requireActor(http);
        authorizationService.requireAccessibleProject(actor, projectId);
        List<Drawing> drawings = drawingRepository.findByProjectId(projectId);
        List<DrawingResponse> out = new ArrayList<>(drawings.size());
        for (Drawing d : drawings) {
            // Latest *visible* revision — pinned or active, most recent revision
            // number. Soft-deleted revisions are skipped. This is what the
            // sheet-index panel shows as the thumbnail.
            DrawingRevision latest = revisionRepository
                .findByDrawingIdAndStatusInOrderByRevisionNumberDesc(
                    d.getId(),
                    List.of(RevisionStatus.ACTIVE, RevisionStatus.PINNED))
                .stream().findFirst().orElse(null);
            out.add(DrawingResponse.from(d, latest));
        }
        return out;
    }

    @PatchMapping("/drawings/{drawingId}")
    @PreAuthorize("hasRole('ADMIN')")
    public DrawingResponse updateMetadata(@PathVariable UUID drawingId,
                                          @RequestBody DrawingResponse.MetadataUpdate req,
                                          HttpServletRequest http) {
        requireActor(http);
        Drawing drawing = drawingRepository.findById(drawingId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Drawing not found"));
        if (req.title() != null) {
            String title = req.title().trim();
            if (title.length() > 255) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "title must be 255 characters or fewer");
            }
            drawing.setTitle(title);
        }
        if (req.discipline() != null) {
            if (!req.discipline().isEmpty() && !DISCIPLINES.contains(req.discipline())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "discipline must be one of " + DISCIPLINES);
            }
            drawing.setDiscipline(req.discipline().isEmpty() ? null : req.discipline());
        }
        if (req.sheetSize() != null) {
            if (!req.sheetSize().isEmpty() && !SHEET_SIZES.contains(req.sheetSize())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "sheetSize must be one of " + SHEET_SIZES);
            }
            drawing.setSheetSize(req.sheetSize().isEmpty() ? null : req.sheetSize());
        }
        if (req.scaleFactor() != null) {
            // DB CHECK enforces > 0 too, but we reject here so the operator
            // gets a 400 validation error instead of a 500 persistence failure.
            if (!Double.isFinite(req.scaleFactor()) || req.scaleFactor() <= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "scaleFactor must be a positive finite number");
            }
            drawing.setScaleFactor(req.scaleFactor());
        }
        drawingRepository.save(drawing);
        return DrawingResponse.from(drawing);
    }

    private User requireActor(HttpServletRequest http) {
        User u = CurrentUser.from(http);
        if (u == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED, "Authentication required");
        }
        return u;
    }
}
