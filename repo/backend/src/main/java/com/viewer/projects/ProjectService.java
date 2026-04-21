package com.viewer.projects;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.auth.UserRepository;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.drawings.Drawing;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.storage.DrawingFileStorage;
import com.viewer.projects.dto.AssignmentResponse;
import com.viewer.projects.dto.ProjectRequests;
import com.viewer.projects.dto.ProjectResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProjectService {

    private static final Set<String> VALID_UNITS = Set.of("FEET_INCHES", "METRIC_MM", "METRIC_M", "UNITLESS");

    private final ProjectRepository projectRepository;
    private final ProjectAssignmentRepository assignmentRepository;
    private final UserRepository userRepository;
    private final ProjectAuthorizationService authorizationService;
    private final AuditService auditService;
    private final DrawingRepository drawingRepository;
    private final DrawingRevisionRepository revisionRepository;
    private final DrawingFileStorage fileStorage;

    public ProjectService(ProjectRepository projectRepository,
                          ProjectAssignmentRepository assignmentRepository,
                          UserRepository userRepository,
                          ProjectAuthorizationService authorizationService,
                          AuditService auditService,
                          DrawingRepository drawingRepository,
                          DrawingRevisionRepository revisionRepository,
                          DrawingFileStorage fileStorage) {
        this.projectRepository = projectRepository;
        this.assignmentRepository = assignmentRepository;
        this.userRepository = userRepository;
        this.authorizationService = authorizationService;
        this.auditService = auditService;
        this.drawingRepository = drawingRepository;
        this.revisionRepository = revisionRepository;
        this.fileStorage = fileStorage;
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> list(User actor) {
        if (actor.getRole() == Role.ADMIN) {
            return projectRepository.findAll().stream()
                .map(ProjectResponse::from)
                .collect(Collectors.toList());
        }
        List<ProjectAssignment> assignments = assignmentRepository.findByIdUserId(actor.getId());
        List<UUID> ids = assignments.stream().map(a -> a.getId().getProjectId()).toList();
        if (ids.isEmpty()) return List.of();
        return projectRepository.findAllById(ids).stream()
            .map(ProjectResponse::from)
            .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ProjectResponse get(User actor, UUID projectId) {
        Project project = authorizationService.requireAccessibleProject(actor, projectId);
        return ProjectResponse.from(project);
    }

    @Transactional
    public ProjectResponse create(User actor, ProjectRequests.Create req, String sourceIp) {
        String unit = req.defaultUnit() == null ? "FEET_INCHES" : req.defaultUnit();
        if (!VALID_UNITS.contains(unit)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "defaultUnit must be one of " + VALID_UNITS);
        }
        Project p = new Project();
        p.setName(req.name());
        p.setDescription(req.description());
        p.setDefaultUnit(unit);
        if (req.retentionDays() != null) p.setRetentionDays(req.retentionDays());
        if (req.retentionEnabled() != null) p.setRetentionEnabled(req.retentionEnabled());
        p.setCreatedBy(actor.getId());
        projectRepository.save(p);
        auditService.record(AuditAction.PROJECT_CREATED, actor.getId(), sourceIp,
            "Project", p.getId(), null, null);
        return ProjectResponse.from(p);
    }

    @Transactional
    public ProjectResponse update(User actor, UUID projectId, ProjectRequests.Update req, String sourceIp) {
        Project p = projectRepository.findById(projectId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Project not found"));
        String beforeJson = "{\"name\":\"" + escapeJson(p.getName()) + "\",\"description\":"
            + jsonString(p.getDescription()) + "}";
        if (req.name() != null) p.setName(req.name());
        if (req.description() != null) p.setDescription(req.description());
        if (req.defaultUnit() != null) {
            if (!VALID_UNITS.contains(req.defaultUnit())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "defaultUnit must be one of " + VALID_UNITS);
            }
            p.setDefaultUnit(req.defaultUnit());
        }
        if (req.retentionDays() != null) p.setRetentionDays(req.retentionDays());
        if (req.retentionEnabled() != null) p.setRetentionEnabled(req.retentionEnabled());
        projectRepository.save(p);
        String afterJson = "{\"name\":\"" + escapeJson(p.getName()) + "\",\"description\":"
            + jsonString(p.getDescription()) + "}";
        auditService.record(AuditAction.PROJECT_UPDATED, actor.getId(), sourceIp,
            "Project", p.getId(), beforeJson, afterJson);
        return ProjectResponse.from(p);
    }

    @Transactional
    public void delete(User actor, UUID projectId, String sourceIp) {
        if (!projectRepository.existsById(projectId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Project not found");
        }

        // Collect disk paths before the cascade so we can clean up after the DB delete.
        List<Path> filesToDelete = new ArrayList<>();
        for (Drawing d : drawingRepository.findByProjectId(projectId)) {
            for (DrawingRevision r : revisionRepository.findByDrawingIdOrderByRevisionNumberAsc(d.getId())) {
                if (r.getFilePath() != null) filesToDelete.add(Path.of(r.getFilePath()));
                if (r.getThumbnailPath() != null) filesToDelete.add(Path.of(r.getThumbnailPath()));
            }
        }

        assignmentRepository.deleteByIdProjectId(projectId);
        projectRepository.deleteById(projectId);
        filesToDelete.forEach(fileStorage::deleteQuietly);

        auditService.record(AuditAction.PROJECT_DELETED, actor.getId(), sourceIp,
            "Project", projectId, null, null);
    }

    @Transactional(readOnly = true)
    public List<AssignmentResponse> listAssignments(UUID projectId) {
        if (!projectRepository.existsById(projectId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Project not found");
        }
        List<AssignmentResponse> out = new ArrayList<>();
        for (ProjectAssignment a : assignmentRepository.findAll()) {
            if (!projectId.equals(a.getId().getProjectId())) continue;
            userRepository.findById(a.getId().getUserId()).ifPresent(u ->
                out.add(new AssignmentResponse(projectId, u.getId(), u.getUsername(), u.getRole().name())));
        }
        return out;
    }

    @Transactional
    public AssignmentResponse assign(User actor, UUID projectId, UUID userId, String sourceIp) {
        if (!projectRepository.existsById(projectId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Project not found");
        }
        User target = userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "User not found"));
        // Admins already have access to every project; only VIEWER accounts
        // need explicit assignment. Rejecting here keeps role semantics clean
        // and matches plan.md §3 ("viewers are assigned to individual projects").
        if (target.getRole() != Role.VIEWER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "Only VIEWER users can be assigned to projects");
        }
        ProjectAssignmentId pk = new ProjectAssignmentId(userId, projectId);
        if (!assignmentRepository.existsById(pk)) {
            assignmentRepository.save(new ProjectAssignment(pk));
            auditService.record(AuditAction.ASSIGNMENT_CHANGED, actor.getId(), sourceIp,
                "ProjectAssignment", projectId, null,
                "{\"userId\":\"" + userId + "\",\"change\":\"added\"}");
        }
        return new AssignmentResponse(projectId, target.getId(), target.getUsername(), target.getRole().name());
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String jsonString(String s) {
        return s == null ? "null" : "\"" + escapeJson(s) + "\"";
    }

    @Transactional
    public void unassign(User actor, UUID projectId, UUID userId, String sourceIp) {
        ProjectAssignmentId pk = new ProjectAssignmentId(userId, projectId);
        if (assignmentRepository.existsById(pk)) {
            assignmentRepository.deleteById(pk);
            auditService.record(AuditAction.ASSIGNMENT_CHANGED, actor.getId(), sourceIp,
                "ProjectAssignment", projectId, null,
                "{\"userId\":\"" + userId + "\",\"change\":\"removed\"}");
        }
    }
}
