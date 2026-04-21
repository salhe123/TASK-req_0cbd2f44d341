package com.viewer.revisions;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.drawings.Drawing;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.RevisionStatus;
import com.viewer.projects.ProjectAuthorizationService;
import com.viewer.revisions.dto.CompareResponse;
import com.viewer.revisions.dto.RevisionResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class RevisionService {

    private final DrawingRepository drawingRepository;
    private final DrawingRevisionRepository revisionRepository;
    private final ProjectAuthorizationService projectAuthz;
    private final AuditService auditService;

    public RevisionService(DrawingRepository drawingRepository,
                           DrawingRevisionRepository revisionRepository,
                           ProjectAuthorizationService projectAuthz,
                           AuditService auditService) {
        this.drawingRepository = drawingRepository;
        this.revisionRepository = revisionRepository;
        this.projectAuthz = projectAuthz;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<RevisionResponse> list(User actor, UUID drawingId) {
        Drawing drawing = requireDrawing(actor, drawingId);
        List<DrawingRevision> revisions;
        if (actor.getRole() == Role.ADMIN) {
            revisions = revisionRepository.findByDrawingIdOrderByRevisionNumberDesc(drawing.getId());
        } else {
            revisions = revisionRepository.findByDrawingIdAndStatusInOrderByRevisionNumberDesc(
                drawing.getId(), List.of(RevisionStatus.ACTIVE, RevisionStatus.PINNED));
        }
        return revisions.stream().map(RevisionResponse::from).collect(Collectors.toList());
    }

    @Transactional
    public RevisionResponse pin(User actor, UUID drawingId, UUID revisionId, String sourceIp) {
        DrawingRevision r = requireRevisionInDrawing(actor, drawingId, revisionId);
        if (r.getStatus() == RevisionStatus.SOFT_DELETED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "Cannot pin a soft-deleted revision");
        }
        r.setStatus(RevisionStatus.PINNED);
        revisionRepository.save(r);
        auditService.record(AuditAction.REVISION_PINNED, actor.getId(), sourceIp,
            "DrawingRevision", r.getId(), null, null);
        return RevisionResponse.from(r);
    }

    @Transactional
    public RevisionResponse unpin(User actor, UUID drawingId, UUID revisionId, String sourceIp) {
        DrawingRevision r = requireRevisionInDrawing(actor, drawingId, revisionId);
        if (r.getStatus() != RevisionStatus.PINNED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "Revision is not PINNED");
        }
        r.setStatus(RevisionStatus.ACTIVE);
        revisionRepository.save(r);
        auditService.record(AuditAction.REVISION_UNPINNED, actor.getId(), sourceIp,
            "DrawingRevision", r.getId(), null, null);
        return RevisionResponse.from(r);
    }

    @Transactional
    public RevisionResponse softDelete(User actor, UUID drawingId, UUID revisionId, String sourceIp) {
        DrawingRevision r = requireRevisionInDrawing(actor, drawingId, revisionId);
        if (r.getStatus() == RevisionStatus.SOFT_DELETED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "Revision is already soft-deleted");
        }
        r.setStatus(RevisionStatus.SOFT_DELETED);
        r.setSoftDeletedAt(Instant.now());
        revisionRepository.save(r);
        auditService.record(AuditAction.REVISION_SOFT_DELETED, actor.getId(), sourceIp,
            "DrawingRevision", r.getId(), null, "{\"manual\":true}");
        return RevisionResponse.from(r);
    }

    @Transactional
    public CompareResponse compare(User actor, UUID drawingId, UUID leftId, UUID rightId, String sourceIp) {
        if (leftId == null || rightId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "left and right revision ids are required");
        }
        DrawingRevision left = requireRevisionInDrawing(actor, drawingId, leftId);
        DrawingRevision right = requireRevisionInDrawing(actor, drawingId, rightId);
        auditService.record(AuditAction.REVISION_COMPARED, actor.getId(), sourceIp,
            "Drawing", drawingId, null,
            "{\"left\":\"" + leftId + "\",\"right\":\"" + rightId + "\"}");
        return new CompareResponse(drawingId, RevisionResponse.from(left), RevisionResponse.from(right));
    }

    // ---- helpers ----

    private Drawing requireDrawing(User actor, UUID drawingId) {
        Drawing drawing = drawingRepository.findById(drawingId)
            .orElseThrow(() -> notFound("Drawing"));
        projectAuthz.requireAccessibleProject(actor, drawing.getProjectId());
        return drawing;
    }

    private DrawingRevision requireRevisionInDrawing(User actor, UUID drawingId, UUID revisionId) {
        Drawing drawing = requireDrawing(actor, drawingId);
        DrawingRevision r = revisionRepository.findById(revisionId)
            .orElseThrow(() -> notFound("Revision"));
        if (!r.getDrawingId().equals(drawing.getId())) {
            throw notFound("Revision");
        }
        if (r.getStatus() == RevisionStatus.SOFT_DELETED && actor.getRole() != Role.ADMIN) {
            throw notFound("Revision");
        }
        return r;
    }

    private ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, what + " not found");
    }
}
