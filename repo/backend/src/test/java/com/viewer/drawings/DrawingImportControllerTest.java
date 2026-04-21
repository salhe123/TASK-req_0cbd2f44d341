package com.viewer.drawings;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.drawings.dto.BatchImportResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DrawingImportControllerTest {

    @Test
    void unauthenticatedRequestIsRejected() {
        DrawingImportService svc = mock(DrawingImportService.class);
        DrawingImportController c = new DrawingImportController(svc);
        MockHttpServletRequest req = new MockHttpServletRequest();
        ApiException ex = assertThrows(ApiException.class,
            () -> c.batchImport(UUID.randomUUID(), new MockMultipartFile[]{
                new MockMultipartFile("files", "a.dxf", "text/plain", "x".getBytes())
            }, req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void authedRequestDelegatesToService() {
        DrawingImportService svc = mock(DrawingImportService.class);
        DrawingImportController c = new DrawingImportController(svc);

        User admin = new User();
        admin.setId(UUID.randomUUID());
        admin.setRole(Role.ADMIN);
        admin.setUsername("admin");

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, admin);
        req.setRemoteAddr("10.0.0.1");

        UUID projectId = UUID.randomUUID();
        MockMultipartFile[] files = { new MockMultipartFile("files", "a.dxf", "application/dxf", "x".getBytes()) };
        when(svc.importBatch(eq(admin), eq(projectId), any(), any()))
            .thenReturn(new BatchImportResponse(List.of(), 0, 0));

        BatchImportResponse out = c.batchImport(projectId, files, req);
        assertNotNull(out);
        verify(svc).importBatch(eq(admin), eq(projectId), any(), eq("10.0.0.1"));
    }
}
