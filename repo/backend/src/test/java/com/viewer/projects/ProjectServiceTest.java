package com.viewer.projects;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.auth.UserRepository;
import com.viewer.common.ApiException;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.storage.DrawingFileStorage;
import com.viewer.projects.dto.AssignmentResponse;
import com.viewer.projects.dto.ProjectRequests;
import com.viewer.projects.dto.ProjectResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ProjectServiceTest {

    private ProjectRepository projectRepository;
    private ProjectAssignmentRepository assignmentRepository;
    private UserRepository userRepository;
    private ProjectAuthorizationService authorizationService;
    private AuditService auditService;
    private DrawingRepository drawingRepository;
    private DrawingRevisionRepository drawingRevisionRepository;
    private DrawingFileStorage drawingFileStorage;
    private ProjectService service;

    private User admin;
    private User viewer;

    @BeforeEach
    void setUp() {
        projectRepository = mock(ProjectRepository.class);
        assignmentRepository = mock(ProjectAssignmentRepository.class);
        userRepository = mock(UserRepository.class);
        authorizationService = mock(ProjectAuthorizationService.class);
        auditService = mock(AuditService.class);
        drawingRepository = mock(DrawingRepository.class);
        drawingRevisionRepository = mock(DrawingRevisionRepository.class);
        drawingFileStorage = mock(DrawingFileStorage.class);
        service = new ProjectService(projectRepository, assignmentRepository,
            userRepository, authorizationService, auditService,
            drawingRepository, drawingRevisionRepository, drawingFileStorage);

        admin = user(Role.ADMIN);
        viewer = user(Role.VIEWER);
    }

    @Test
    void adminListSeesAllProjects() {
        Project a = project("Alpha");
        Project b = project("Beta");
        when(projectRepository.findAll()).thenReturn(List.of(a, b));
        List<ProjectResponse> out = service.list(admin);
        assertEquals(2, out.size());
        verify(assignmentRepository, never()).findByIdUserId(any());
    }

    @Test
    void viewerListIsScopedToAssignments() {
        Project a = project("Alpha");
        Project b = project("Beta");
        ProjectAssignment assignment = new ProjectAssignment(new ProjectAssignmentId(viewer.getId(), a.getId()));
        when(assignmentRepository.findByIdUserId(viewer.getId())).thenReturn(List.of(assignment));
        when(projectRepository.findAllById(List.of(a.getId()))).thenReturn(List.of(a));

        List<ProjectResponse> out = service.list(viewer);
        assertEquals(1, out.size());
        assertEquals("Alpha", out.get(0).name());
        // Viewer should NOT see Beta
        assertFalse(out.stream().anyMatch(p -> "Beta".equals(p.name())));
    }

    @Test
    void viewerWithZeroAssignmentsGetsEmptyList() {
        when(assignmentRepository.findByIdUserId(viewer.getId())).thenReturn(List.of());
        List<ProjectResponse> out = service.list(viewer);
        assertTrue(out.isEmpty());
        verify(projectRepository, never()).findAllById(any());
    }

    @Test
    void getDelegatesToAuthorizationService() {
        Project p = project("Alpha");
        when(authorizationService.requireAccessibleProject(viewer, p.getId())).thenReturn(p);
        ProjectResponse out = service.get(viewer, p.getId());
        assertEquals(p.getId(), out.id());
        verify(authorizationService).requireAccessibleProject(viewer, p.getId());
    }

    @Test
    void createPersistsProjectAndAudits() {
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> {
            Project arg = inv.getArgument(0);
            arg.setId(UUID.randomUUID());
            return arg;
        });

        ProjectRequests.Create req = new ProjectRequests.Create(
            "Tower A", "desc", "FEET_INCHES", 365, true);
        ProjectResponse out = service.create(admin, req, "127.0.0.1");
        assertEquals("Tower A", out.name());
        assertEquals(admin.getId(), out.createdBy());
        verify(auditService).record(eq(AuditAction.PROJECT_CREATED), eq(admin.getId()),
            eq("127.0.0.1"), eq("Project"), any(), any(), any());
    }

    @Test
    void createRejectsInvalidUnit() {
        ProjectRequests.Create req = new ProjectRequests.Create(
            "Tower A", null, "NONSENSE", null, null);
        ApiException ex = assertThrows(ApiException.class,
            () -> service.create(admin, req, "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void createDefaultsUnitToFeetInches() {
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> {
            Project arg = inv.getArgument(0);
            arg.setId(UUID.randomUUID());
            return arg;
        });
        ProjectRequests.Create req = new ProjectRequests.Create(
            "Tower A", null, null, null, null);
        ProjectResponse out = service.create(admin, req, "127.0.0.1");
        assertEquals("FEET_INCHES", out.defaultUnit());
    }

    @Test
    void updateAppliesPartialPatch() {
        Project p = project("Old Name");
        when(projectRepository.findById(p.getId())).thenReturn(Optional.of(p));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectRequests.Update req = new ProjectRequests.Update(
            "New Name", null, "METRIC_MM", 700, null);
        ProjectResponse out = service.update(admin, p.getId(), req, "127.0.0.1");

        assertEquals("New Name", out.name());
        assertEquals("METRIC_MM", out.defaultUnit());
        assertEquals(700, out.retentionDays());
        verify(auditService).record(eq(AuditAction.PROJECT_UPDATED), any(), any(), any(), any(), any(), any());
    }

    @Test
    void updateMissingProjectReturns404() {
        when(projectRepository.findById(any())).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class,
            () -> service.update(admin, UUID.randomUUID(), new ProjectRequests.Update(
                "x", null, null, null, null), "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void deleteRemovesAssignmentsBeforeProject() {
        UUID id = UUID.randomUUID();
        when(projectRepository.existsById(id)).thenReturn(true);

        service.delete(admin, id, "127.0.0.1");

        verify(assignmentRepository).deleteByIdProjectId(id);
        verify(projectRepository).deleteById(id);
        verify(auditService).record(eq(AuditAction.PROJECT_DELETED), any(), any(), any(), any(), any(), any());
    }

    @Test
    void deleteMissingProjectReturns404() {
        UUID id = UUID.randomUUID();
        when(projectRepository.existsById(id)).thenReturn(false);
        ApiException ex = assertThrows(ApiException.class,
            () -> service.delete(admin, id, "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void assignCreatesMembershipAndAudits() {
        UUID projectId = UUID.randomUUID();
        UUID userId = viewer.getId();
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(viewer));
        when(assignmentRepository.existsById(any())).thenReturn(false);

        AssignmentResponse out = service.assign(admin, projectId, userId, "127.0.0.1");

        assertEquals(projectId, out.projectId());
        assertEquals(userId, out.userId());
        verify(assignmentRepository).save(any(ProjectAssignment.class));
        verify(auditService).record(eq(AuditAction.ASSIGNMENT_CHANGED), any(), any(),
            eq("ProjectAssignment"), eq(projectId), any(), any());
    }

    @Test
    void assignIsIdempotentAndDoesNotReAudit() {
        UUID projectId = UUID.randomUUID();
        UUID userId = viewer.getId();
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(viewer));
        when(assignmentRepository.existsById(any())).thenReturn(true);

        service.assign(admin, projectId, userId, "127.0.0.1");

        verify(assignmentRepository, never()).save(any());
        verify(auditService, never()).record(eq(AuditAction.ASSIGNMENT_CHANGED), any(), any(),
            any(), any(), any(), any());
    }

    @Test
    void assignUnknownProjectReturns404() {
        UUID projectId = UUID.randomUUID();
        when(projectRepository.existsById(projectId)).thenReturn(false);
        ApiException ex = assertThrows(ApiException.class,
            () -> service.assign(admin, projectId, UUID.randomUUID(), "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void assignRejectsAdminTargetWith400() {
        UUID projectId = UUID.randomUUID();
        when(projectRepository.existsById(projectId)).thenReturn(true);
        User otherAdmin = user(Role.ADMIN);
        when(userRepository.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));

        ApiException ex = assertThrows(ApiException.class,
            () -> service.assign(admin, projectId, otherAdmin.getId(), "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void assignUnknownUserReturns404() {
        UUID projectId = UUID.randomUUID();
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(userRepository.findById(any())).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class,
            () -> service.assign(admin, projectId, UUID.randomUUID(), "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void unassignRemovesAndAuditsWhenPresent() {
        UUID projectId = UUID.randomUUID();
        UUID userId = viewer.getId();
        when(assignmentRepository.existsById(any())).thenReturn(true);

        service.unassign(admin, projectId, userId, "127.0.0.1");

        verify(assignmentRepository).deleteById(any());
        verify(auditService).record(eq(AuditAction.ASSIGNMENT_CHANGED), any(), any(),
            any(), any(), any(), any());
    }

    @Test
    void unassignIsNoopWhenAbsent() {
        when(assignmentRepository.existsById(any())).thenReturn(false);
        service.unassign(admin, UUID.randomUUID(), UUID.randomUUID(), "127.0.0.1");
        verify(assignmentRepository, never()).deleteById(any());
        verify(auditService, never()).record(eq(AuditAction.ASSIGNMENT_CHANGED), any(), any(),
            any(), any(), any(), any());
    }

    @Test
    void listAssignmentsMissingProjectReturns404() {
        UUID id = UUID.randomUUID();
        when(projectRepository.existsById(id)).thenReturn(false);
        ApiException ex = assertThrows(ApiException.class, () -> service.listAssignments(id));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void listAssignmentsReturnsPerProjectRows() {
        UUID projectId = UUID.randomUUID();
        when(projectRepository.existsById(projectId)).thenReturn(true);
        ProjectAssignment own = new ProjectAssignment(new ProjectAssignmentId(viewer.getId(), projectId));
        ProjectAssignment foreign = new ProjectAssignment(new ProjectAssignmentId(UUID.randomUUID(), UUID.randomUUID()));
        when(assignmentRepository.findAll()).thenReturn(List.of(own, foreign));
        when(userRepository.findById(viewer.getId())).thenReturn(Optional.of(viewer));

        List<AssignmentResponse> out = service.listAssignments(projectId);
        assertEquals(1, out.size());
        assertEquals(viewer.getUsername(), out.get(0).username());
    }

    // ---- helpers ----
    private User user(Role role) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setUsername("u-" + u.getId());
        u.setRole(role);
        u.setActive(true);
        return u;
    }

    private Project project(String name) {
        Project p = new Project();
        p.setId(UUID.randomUUID());
        p.setName(name);
        return p;
    }
}
