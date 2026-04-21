package com.viewer.search;

import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.projects.ProjectAssignment;
import com.viewer.projects.ProjectAssignmentId;
import com.viewer.projects.ProjectAssignmentRepository;
import com.viewer.search.dto.SearchResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class SearchServiceTest {

    private EntityManager em;
    private ProjectAssignmentRepository assignmentRepository;
    private SearchService service;
    private Query query;

    @BeforeEach
    void setUp() {
        em = mock(EntityManager.class);
        assignmentRepository = mock(ProjectAssignmentRepository.class);
        service = new SearchService(em, assignmentRepository);
        query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());
    }

    @Test
    void emptyQueryRejected() {
        User admin = user(Role.ADMIN);
        ApiException ex = assertThrows(ApiException.class,
            () -> service.search(admin, "", null, "all"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void invalidScopeRejected() {
        User admin = user(Role.ADMIN);
        ApiException ex = assertThrows(ApiException.class,
            () -> service.search(admin, "x", null, "nonsense"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void viewerWithoutAssignmentsReturnsEmpty() {
        User viewer = user(Role.VIEWER);
        when(assignmentRepository.findByIdUserId(viewer.getId())).thenReturn(List.of());
        SearchResponse out = service.search(viewer, "hello", null, "all");
        assertEquals(0, out.hits().size());
        verify(em, never()).createNativeQuery(anyString());
    }

    @Test
    void viewerWithProjectIdNotAssignedReturns404() {
        User viewer = user(Role.VIEWER);
        UUID projectId = UUID.randomUUID();
        when(assignmentRepository.findByIdUserId(viewer.getId())).thenReturn(List.of());
        ApiException ex = assertThrows(ApiException.class,
            () -> service.search(viewer, "x", projectId, "projects"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void viewerWithAssignmentsQueriesWithScopedIds() {
        User viewer = user(Role.VIEWER);
        UUID assignedProjectId = UUID.randomUUID();
        when(assignmentRepository.findByIdUserId(viewer.getId())).thenReturn(List.of(
            new ProjectAssignment(new ProjectAssignmentId(viewer.getId(), assignedProjectId))));
        service.search(viewer, "x", null, "projects");
        verify(em, atLeastOnce()).createNativeQuery(anyString());
        verify(query, atLeastOnce()).setParameter(eq("ids"), any());
    }

    @Test
    void adminSearchWithoutProjectIdSkipsAssignmentFilter() {
        User admin = user(Role.ADMIN);
        service.search(admin, "x", null, "projects");
        verify(assignmentRepository, never()).findByIdUserId(any());
    }

    @Test
    void allScopeCallsAllThreeBranches() {
        User admin = user(Role.ADMIN);
        service.search(admin, "x", null, "all");
        verify(em, times(3)).createNativeQuery(anyString());
    }

    private User user(Role role) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setRole(role);
        u.setUsername("u-" + u.getId());
        return u;
    }

    private static <T> T eq(T v) { return org.mockito.ArgumentMatchers.eq(v); }
}
