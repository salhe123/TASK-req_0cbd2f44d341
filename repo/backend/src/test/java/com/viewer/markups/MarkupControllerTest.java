package com.viewer.markups;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.markups.dto.MarkupRequests;
import com.viewer.markups.dto.MarkupResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MarkupControllerTest {

    private MarkupService service;
    private MarkupPngExporter exporter;
    private MarkupController controller;
    private User actor;
    private ObjectMapper mapper;

    @BeforeEach
    void setUp() {
        service = mock(MarkupService.class);
        exporter = mock(MarkupPngExporter.class);
        controller = new MarkupController(service, exporter);
        actor = new User();
        actor.setId(UUID.randomUUID());
        actor.setRole(Role.ADMIN);
        actor.setUsername("alice");
        mapper = new ObjectMapper();
    }

    @Test
    void unauthenticatedRequestReturnsUnauthenticated() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        ApiException ex = assertThrows(ApiException.class,
            () -> controller.list(UUID.randomUUID(), req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void createReturns201() throws Exception {
        MockHttpServletRequest req = authed();
        UUID revisionId = UUID.randomUUID();
        MarkupRequests.Create body = new MarkupRequests.Create(
            "PIN", mapper.readTree("{\"x\":1,\"y\":2}"), "note", "RED");
        when(service.create(eq(actor), eq(revisionId), eq(body), any()))
            .thenReturn(sampleResponse("PIN"));
        var response = controller.create(revisionId, body, req);
        assertEquals(201, response.getStatusCode().value());
    }

    @Test
    void updateDelegatesToService() throws Exception {
        MockHttpServletRequest req = authed();
        UUID revisionId = UUID.randomUUID();
        UUID markupId = UUID.randomUUID();
        MarkupRequests.Update body = new MarkupRequests.Update(
            mapper.readTree("{\"x\":3,\"y\":4}"), "edit", "RED");
        when(service.update(eq(actor), eq(revisionId), eq(markupId), eq(body), any()))
            .thenReturn(sampleResponse("PIN"));
        MarkupResponse out = controller.update(revisionId, markupId, body, req);
        assertEquals("PIN", out.type());
    }

    @Test
    void deleteReturns204() {
        MockHttpServletRequest req = authed();
        UUID revisionId = UUID.randomUUID();
        UUID markupId = UUID.randomUUID();
        var response = controller.delete(revisionId, markupId, req);
        assertEquals(204, response.getStatusCode().value());
        verify(service).softDelete(eq(actor), eq(revisionId), eq(markupId), any());
    }

    @Test
    void copyReturnsListFromService() {
        MockHttpServletRequest req = authed();
        UUID source = UUID.randomUUID();
        MarkupRequests.CopyToRevision body = new MarkupRequests.CopyToRevision(
            UUID.randomUUID(), List.of(UUID.randomUUID()));
        when(service.copyToRevision(eq(actor), eq(source), eq(body), any()))
            .thenReturn(List.of(sampleResponse("PIN")));
        List<MarkupResponse> out = controller.copy(source, body, req);
        assertEquals(1, out.size());
    }

    @Test
    void exportPngReturnsImagePng() {
        MockHttpServletRequest req = authed();
        UUID revisionId = UUID.randomUUID();
        MarkupRequests.ExportPng body = new MarkupRequests.ExportPng(List.of(), true, 100, 0);
        when(service.exportPng(eq(actor), eq(revisionId), eq(body), eq(exporter), any()))
            .thenReturn(new byte[]{1, 2, 3});
        var response = controller.exportPng(revisionId, body, req);
        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getHeaders().getContentType().toString().contains("png"));
        assertArrayEquals(new byte[]{1, 2, 3}, response.getBody());
    }

    private MockHttpServletRequest authed() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, actor);
        req.setRemoteAddr("10.0.0.1");
        return req;
    }

    private MarkupResponse sampleResponse(String type) {
        return new MarkupResponse(UUID.randomUUID(), UUID.randomUUID(), actor.getId(), type,
            mapper.createObjectNode(), null, "RED", null, Instant.now(), Instant.now(), null);
    }
}
