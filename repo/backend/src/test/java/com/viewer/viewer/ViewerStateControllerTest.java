package com.viewer.viewer;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.viewer.dto.ViewerStateRequests;
import com.viewer.viewer.dto.ViewerStateResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ViewerStateControllerTest {

    private ViewerStateService service;
    private ViewerStateController controller;
    private User viewer;

    @BeforeEach
    void setUp() {
        service = mock(ViewerStateService.class);
        controller = new ViewerStateController(service);
        viewer = new User();
        viewer.setId(UUID.randomUUID());
        viewer.setRole(Role.VIEWER);
        viewer.setUsername("viewer");
    }

    @Test
    void unauthenticatedGetIsRejected() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        ApiException ex = assertThrows(ApiException.class,
            () -> controller.getViewerState(UUID.randomUUID(), req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void viewerStateGetDelegates() {
        MockHttpServletRequest req = authed();
        UUID id = UUID.randomUUID();
        when(service.getOrInitialise(viewer, id))
            .thenReturn(new ViewerStateResponse(id, 100, 0, 0, 0, List.of(), false, "now"));
        ViewerStateResponse out = controller.getViewerState(id, req);
        assertEquals(100, out.zoomPercent());
    }

    @Test
    void viewerStatePutDelegates() {
        MockHttpServletRequest req = authed();
        UUID id = UUID.randomUUID();
        ViewerStateRequests.Update u = new ViewerStateRequests.Update(
            150, 10.0, 12.0, 90, List.of("WALLS"), true);
        when(service.update(eq(viewer), eq(id), eq(u)))
            .thenReturn(new ViewerStateResponse(id, 150, 10, 12, 90, List.of("WALLS"), true, "now"));
        ViewerStateResponse out = controller.putViewerState(id, u, req);
        assertEquals(150, out.zoomPercent());
        assertEquals(90, out.rotationDegrees());
    }

    @Test
    void layersDelegates() {
        MockHttpServletRequest req = authed();
        UUID drawingId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();
        when(service.listLayers(viewer, drawingId, revisionId)).thenReturn(List.of());
        assertEquals(0, controller.layers(drawingId, revisionId, req).size());
    }

    @Test
    void measureDelegates() {
        MockHttpServletRequest req = authed();
        UUID d = UUID.randomUUID();
        UUID r = UUID.randomUUID();
        ViewerStateRequests.Measure m = new ViewerStateRequests.Measure(
            new ViewerStateRequests.Point(BigDecimal.ZERO, BigDecimal.ZERO),
            new ViewerStateRequests.Point(BigDecimal.ONE, BigDecimal.ONE));
        when(service.measure(eq(viewer), eq(d), eq(r), eq(m)))
            .thenReturn(new com.viewer.viewer.dto.MeasureResponse("x", "mm", BigDecimal.ONE));
        assertEquals("x", controller.measure(d, r, m, req).distanceText());
    }

    @Test
    void fileEndpointRespondsWithContentType() {
        MockHttpServletRequest req = authed();
        UUID d = UUID.randomUUID();
        UUID r = UUID.randomUUID();
        when(service.getFile(eq(viewer), eq(d), eq(r), any()))
            .thenReturn(new ViewerStateService.FileView("xyz".getBytes(), "image/svg+xml", "A.svg"));
        var response = controller.file(d, r, req);
        assertEquals(200, response.getStatusCode().value());
        assertArrayEquals("xyz".getBytes(), response.getBody());
        assertTrue(response.getHeaders().getContentType().toString().contains("svg"));
        assertTrue(response.getHeaders().getFirst("Content-Disposition").contains("A.svg"));
    }

    private MockHttpServletRequest authed() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, viewer);
        req.setRemoteAddr("10.0.0.1");
        return req;
    }
}
