package com.viewer.projects;

import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProjectAuthorizationServiceTest {

    private ProjectRepository projectRepository;
    private ProjectAssignmentRepository assignmentRepository;
    private ProjectAuthorizationService service;

    private Project project;

    @BeforeEach
    void setUp() {
        projectRepository = mock(ProjectRepository.class);
        assignmentRepository = mock(ProjectAssignmentRepository.class);
        service = new ProjectAuthorizationService(projectRepository, assignmentRepository);

        project = new Project();
        project.setId(UUID.randomUUID());
        project.setName("Tower A");
        when(projectRepository.findById(project.getId())).thenReturn(Optional.of(project));
        when(projectRepository.existsById(project.getId())).thenReturn(true);
    }

    @Test
    void adminCanAccessAnyProject() {
        User admin = user(Role.ADMIN);
        Project out = service.requireAccessibleProject(admin, project.getId());
        assertSame(project, out);
        verify(assignmentRepository, never()).existsByIdUserIdAndIdProjectId(any(), any());
    }

    @Test
    void viewerWithAssignmentCanAccess() {
        User viewer = user(Role.VIEWER);
        when(assignmentRepository.existsByIdUserIdAndIdProjectId(viewer.getId(), project.getId()))
            .thenReturn(true);
        Project out = service.requireAccessibleProject(viewer, project.getId());
        assertSame(project, out);
    }

    @Test
    void viewerLookupOfUnassignedProjectReturns404NotForbidden() {
        User viewer = user(Role.VIEWER);
        when(assignmentRepository.existsByIdUserIdAndIdProjectId(viewer.getId(), project.getId()))
            .thenReturn(false);

        ApiException ex = assertThrows(ApiException.class,
            () -> service.requireAccessibleProject(viewer, project.getId()));
        assertEquals(404, ex.getStatus().value(), "viewer must see 404, NOT 403 (enumeration defense)");
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void missingProjectReturns404ForEveryone() {
        UUID missing = UUID.randomUUID();
        when(projectRepository.findById(missing)).thenReturn(Optional.empty());

        ApiException admin = assertThrows(ApiException.class,
            () -> service.requireAccessibleProject(user(Role.ADMIN), missing));
        assertEquals(404, admin.getStatus().value());

        ApiException viewer = assertThrows(ApiException.class,
            () -> service.requireAccessibleProject(user(Role.VIEWER), missing));
        assertEquals(404, viewer.getStatus().value());
    }

    @Test
    void nullActorIsUnauthenticated() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.requireAccessibleProject(null, project.getId()));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void isAccessibleToHelperReflectsAssignmentRules() {
        User admin = user(Role.ADMIN);
        User assignedViewer = user(Role.VIEWER);
        User otherViewer = user(Role.VIEWER);
        when(assignmentRepository.existsByIdUserIdAndIdProjectId(assignedViewer.getId(), project.getId()))
            .thenReturn(true);
        when(assignmentRepository.existsByIdUserIdAndIdProjectId(otherViewer.getId(), project.getId()))
            .thenReturn(false);

        assertTrue(service.isAccessibleTo(admin, project.getId()));
        assertTrue(service.isAccessibleTo(assignedViewer, project.getId()));
        assertFalse(service.isAccessibleTo(otherViewer, project.getId()));
        assertFalse(service.isAccessibleTo(null, project.getId()));
    }

    private User user(Role role) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setRole(role);
        u.setUsername("u-" + u.getId());
        return u;
    }
}
