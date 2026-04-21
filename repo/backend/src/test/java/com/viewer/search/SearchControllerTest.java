package com.viewer.search;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.search.dto.SearchResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SearchControllerTest {

    @Test
    void unauthenticatedIsRejected() {
        SearchController c = new SearchController(mock(SearchService.class));
        ApiException ex = assertThrows(ApiException.class,
            () -> c.search("hello", null, "all", new MockHttpServletRequest()));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void authedDelegatesToService() {
        SearchService svc = mock(SearchService.class);
        SearchController c = new SearchController(svc);
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setRole(Role.ADMIN);
        u.setUsername("a");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, u);
        UUID pid = UUID.randomUUID();
        when(svc.search(eq(u), eq("q"), eq(pid), eq("drawings")))
            .thenReturn(new SearchResponse("drawings", List.of()));
        SearchResponse out = c.search("q", pid, "drawings", req);
        assertEquals("drawings", out.scope());
    }
}
