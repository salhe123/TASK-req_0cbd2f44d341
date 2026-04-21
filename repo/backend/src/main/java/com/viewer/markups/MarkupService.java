package com.viewer.markups;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.RevisionStatus;
import com.viewer.markups.dto.MarkupRequests;
import com.viewer.markups.dto.MarkupResponse;
import com.viewer.projects.ProjectAuthorizationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class MarkupService {

    private final MarkupRepository markupRepository;
    private final DrawingRevisionRepository revisionRepository;
    private final DrawingRepository drawingRepository;
    private final ProjectAuthorizationService projectAuthz;
    private final MarkupValidator validator;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public MarkupService(MarkupRepository markupRepository,
                         DrawingRevisionRepository revisionRepository,
                         DrawingRepository drawingRepository,
                         ProjectAuthorizationService projectAuthz,
                         MarkupValidator validator,
                         AuditService auditService,
                         ObjectMapper objectMapper) {
        this.markupRepository = markupRepository;
        this.revisionRepository = revisionRepository;
        this.drawingRepository = drawingRepository;
        this.projectAuthz = projectAuthz;
        this.validator = validator;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<MarkupResponse> list(User actor, UUID revisionId) {
        requireRevision(actor, revisionId);
        return markupRepository
            .findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(revisionId)
            .stream()
            .map(m -> MarkupResponse.from(m, objectMapper))
            .collect(Collectors.toList());
    }

    @Transactional
    public MarkupResponse create(User actor, UUID revisionId, MarkupRequests.Create req, String sourceIp) {
        DrawingRevision revision = requireRevision(actor, revisionId);
        MarkupType type = parseType(req.type());
        MarkupColor color = parseColor(req.color());
        validator.validate(type, color, req.noteText(), req.geometry());

        Markup m = new Markup();
        m.setDrawingRevisionId(revision.getId());
        m.setAuthorUserId(actor.getId());
        m.setType(type);
        m.setColor(color);
        m.setNoteText(req.noteText());
        m.setGeometryJson(serializeGeometry(req.geometry()));
        markupRepository.save(m);
        audit(AuditAction.MARKUP_ADDED, actor, m, sourceIp);
        return MarkupResponse.from(m, objectMapper);
    }

    @Transactional
    public MarkupResponse update(User actor, UUID revisionId, UUID markupId,
                                 MarkupRequests.Update req, String sourceIp) {
        requireRevision(actor, revisionId);
        Markup m = markupRepository.findById(markupId)
            .orElseThrow(() -> notFound("Markup"));
        if (!m.getDrawingRevisionId().equals(revisionId) || m.isDeleted()) {
            throw notFound("Markup");
        }
        MarkupColor color = req.color() != null ? parseColor(req.color()) : m.getColor();
        String noteText = req.noteText() != null ? req.noteText() : m.getNoteText();
        JsonNode geometry = req.geometry() != null ? req.geometry() : null;
        if (geometry != null) {
            validator.validate(m.getType(), color, noteText, geometry);
            m.setGeometryJson(serializeGeometry(geometry));
        } else {
            // Re-run validation against current geometry for the (possibly new) color/note.
            validator.validate(m.getType(), color, noteText, readGeometry(m));
        }
        m.setColor(color);
        m.setNoteText(noteText);
        m.setUpdatedAt(Instant.now());
        markupRepository.save(m);
        audit(AuditAction.MARKUP_EDITED, actor, m, sourceIp);
        return MarkupResponse.from(m, objectMapper);
    }

    @Transactional
    public void softDelete(User actor, UUID revisionId, UUID markupId, String sourceIp) {
        requireRevision(actor, revisionId);
        Markup m = markupRepository.findById(markupId)
            .orElseThrow(() -> notFound("Markup"));
        if (!m.getDrawingRevisionId().equals(revisionId) || m.isDeleted()) {
            throw notFound("Markup");
        }
        m.setDeletedAt(Instant.now());
        markupRepository.save(m);
        audit(AuditAction.MARKUP_DELETED, actor, m, sourceIp);
    }

    @Transactional
    public List<MarkupResponse> copyToRevision(User actor, UUID sourceRevisionId,
                                               MarkupRequests.CopyToRevision req, String sourceIp) {
        if (req == null || req.targetRevisionId() == null || req.markupIds() == null || req.markupIds().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "targetRevisionId and a non-empty markupIds array are required");
        }
        requireRevision(actor, sourceRevisionId);
        DrawingRevision target = requireRevision(actor, req.targetRevisionId());
        List<MarkupResponse> out = new ArrayList<>();
        for (UUID id : req.markupIds()) {
            Markup src = markupRepository.findById(id)
                .orElseThrow(() -> notFound("Markup"));
            if (!src.getDrawingRevisionId().equals(sourceRevisionId) || src.isDeleted()) {
                throw notFound("Markup");
            }
            Markup copy = new Markup();
            copy.setDrawingRevisionId(target.getId());
            copy.setAuthorUserId(actor.getId());
            copy.setType(src.getType());
            copy.setColor(src.getColor());
            copy.setNoteText(src.getNoteText());
            copy.setGeometryJson(src.getGeometryJson());
            copy.setCopiedFromMarkupId(src.getId());
            markupRepository.save(copy);
            audit(AuditAction.MARKUP_ADDED, actor, copy, sourceIp);
            out.add(MarkupResponse.from(copy, objectMapper));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<Markup> activeFor(UUID revisionId) {
        return markupRepository.findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(revisionId);
    }

    @Transactional
    public byte[] exportPng(User actor, UUID revisionId, MarkupRequests.ExportPng req,
                            MarkupPngExporter exporter, String sourceIp) {
        DrawingRevision revision = requireRevision(actor, revisionId);
        int zoom = req == null || req.zoomPercent() == null ? 100 : clampZoom(req.zoomPercent());
        int rotation = req == null || req.rotationDegrees() == null ? 0 : normaliseRotation(req.rotationDegrees());
        boolean include = req == null || req.includeMarkups() == null || req.includeMarkups();
        List<Markup> liveMarkups = include
            ? markupRepository.findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(revisionId)
            : List.of();
        byte[] png = exporter.export(java.nio.file.Path.of(revision.getFilePath()), zoom, rotation, include, liveMarkups);
        auditService.record(AuditAction.MARKUP_EXPORTED, actor.getId(), sourceIp,
            "DrawingRevision", revision.getId(), null,
            "{\"markupCount\":" + liveMarkups.size()
                + ",\"zoomPercent\":" + zoom
                + ",\"rotationDegrees\":" + rotation + "}");
        return png;
    }

    private int clampZoom(int value) {
        return Math.max(10, Math.min(2000, value));
    }

    private int normaliseRotation(int value) {
        int n = ((value % 360) + 360) % 360;
        return switch (n) {
            case 0, 90, 180, 270 -> n;
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_ROTATION,
                "rotationDegrees must be one of 0, 90, 180, 270");
        };
    }

    // ---- helpers ----

    DrawingRevision requireRevision(User actor, UUID revisionId) {
        DrawingRevision revision = revisionRepository.findById(revisionId)
            .orElseThrow(() -> notFound("Revision"));
        // Must be able to reach the parent project.
        drawingRepository.findById(revision.getDrawingId())
            .ifPresentOrElse(
                d -> projectAuthz.requireAccessibleProject(actor, d.getProjectId()),
                () -> { throw notFound("Revision"); });
        if (revision.getStatus() == RevisionStatus.SOFT_DELETED && actor.getRole() != Role.ADMIN) {
            throw notFound("Revision");
        }
        return revision;
    }

    void audit(AuditAction action, User actor, Markup m, String sourceIp) {
        String sha = sha256Hex(m.getGeometryJson());
        String after = "{\"markupId\":\"" + m.getId() + "\",\"type\":\""
            + m.getType().name() + "\",\"geometrySha256\":\"" + sha + "\"}";
        auditService.record(action, actor.getId(), sourceIp, "Markup", m.getId(), null, after);
    }

    private String serializeGeometry(JsonNode geometry) {
        try { return objectMapper.writeValueAsString(geometry); }
        catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "geometry must be JSON-serialisable");
        }
    }

    private JsonNode readGeometry(Markup m) {
        try { return objectMapper.readTree(m.getGeometryJson()); }
        catch (Exception e) { return objectMapper.createObjectNode(); }
    }

    private MarkupType parseType(String value) {
        if (value == null) throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "type is required");
        try { return MarkupType.valueOf(value); }
        catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "type must be PIN, SKETCH or HIGHLIGHT_RECT");
        }
    }

    private MarkupColor parseColor(String value) {
        if (value == null) throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "color is required");
        try { return MarkupColor.valueOf(value); }
        catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "color must be one of RED, BLUE, GREEN, BLACK");
        }
    }

    private ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, what + " not found");
    }

    static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
