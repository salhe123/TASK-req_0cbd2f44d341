package com.viewer.projects;

import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Enforces Viewer-vs-Admin project scoping. Per plan.md:
 * "For any Viewer id-lookup outside their scope, return 404 (NOT 403 — we don't leak existence)."
 */
@Service
public class ProjectAuthorizationService {

    private final ProjectRepository projectRepository;
    private final ProjectAssignmentRepository assignmentRepository;

    public ProjectAuthorizationService(ProjectRepository projectRepository,
                                       ProjectAssignmentRepository assignmentRepository) {
        this.projectRepository = projectRepository;
        this.assignmentRepository = assignmentRepository;
    }

    public Project requireAccessibleProject(User actor, UUID projectId) {
        if (actor == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.UNAUTHENTICATED, "Authentication required");
        }
        Project project = projectRepository.findById(projectId).orElse(null);
        if (project == null) {
            throw notFound();
        }
        if (actor.getRole() == Role.ADMIN) {
            return project;
        }
        boolean assigned = assignmentRepository
            .existsByIdUserIdAndIdProjectId(actor.getId(), projectId);
        if (!assigned) {
            throw notFound();
        }
        return project;
    }

    public boolean isAccessibleTo(User actor, UUID projectId) {
        if (actor == null) return false;
        if (actor.getRole() == Role.ADMIN) {
            return projectRepository.existsById(projectId);
        }
        return assignmentRepository.existsByIdUserIdAndIdProjectId(actor.getId(), projectId);
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND,
            ErrorCodes.NOT_FOUND, "Project not found");
    }
}
