package com.viewer.projects;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.projects.dto.AssignmentResponse;
import com.viewer.projects.dto.ProjectRequests;
import com.viewer.projects.dto.ProjectResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService service;

    public ProjectController(ProjectService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProjectResponse> list(HttpServletRequest http) {
        return service.list(currentUser(http));
    }

    @GetMapping("/{id}")
    public ProjectResponse get(@PathVariable UUID id, HttpServletRequest http) {
        return service.get(currentUser(http), id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProjectResponse> create(@Valid @RequestBody ProjectRequests.Create req,
                                                  HttpServletRequest http) {
        ProjectResponse created = service.create(currentUser(http), req, sourceIp(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ProjectResponse update(@PathVariable UUID id,
                                  @Valid @RequestBody ProjectRequests.Update req,
                                  HttpServletRequest http) {
        return service.update(currentUser(http), id, req, sourceIp(http));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable UUID id, HttpServletRequest http) {
        service.delete(currentUser(http), id, sourceIp(http));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/assignments")
    @PreAuthorize("hasRole('ADMIN')")
    public List<AssignmentResponse> listAssignments(@PathVariable UUID id) {
        return service.listAssignments(id);
    }

    @PostMapping("/{id}/assignments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AssignmentResponse> assign(@PathVariable UUID id,
                                                     @Valid @RequestBody ProjectRequests.AssignmentCreate req,
                                                     HttpServletRequest http) {
        UUID targetId = parseUuid(req.userId());
        AssignmentResponse out = service.assign(currentUser(http), id, targetId, sourceIp(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(out);
    }

    @DeleteMapping("/{id}/assignments/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> unassign(@PathVariable UUID id,
                                         @PathVariable UUID userId,
                                         HttpServletRequest http) {
        service.unassign(currentUser(http), id, userId, sourceIp(http));
        return ResponseEntity.noContent().build();
    }

    private User currentUser(HttpServletRequest http) {
        User u = CurrentUser.from(http);
        if (u == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED, "Authentication required");
        }
        return u;
    }

    private String sourceIp(HttpServletRequest http) {
        return com.viewer.common.SourceIp.from(http);
    }

    private UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "userId must be a UUID");
        }
    }
}
