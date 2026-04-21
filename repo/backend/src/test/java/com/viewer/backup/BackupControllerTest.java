package com.viewer.backup;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class BackupControllerTest {

    @Test
    void unauthenticatedRunNowRejected() {
        BackupController c = new BackupController(mock(BackupService.class));
        MockHttpServletRequest req = new MockHttpServletRequest();
        ApiException ex = assertThrows(ApiException.class, () -> c.runNow(req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void runNowReturns201() {
        BackupService s = mock(BackupService.class);
        BackupArchive archive = new BackupArchive();
        archive.setId(UUID.randomUUID());
        archive.setFilePath("/x");
        when(s.runNow(any(), any())).thenReturn(archive);
        BackupController c = new BackupController(s);
        User u = new User(); u.setId(UUID.randomUUID()); u.setRole(Role.ADMIN); u.setUsername("admin");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, u);
        var response = c.runNow(req);
        assertEquals(201, response.getStatusCode().value());
        verify(s).runNow(eq(u), any());
    }

    @Test
    void listReturnsMapped() {
        BackupService s = mock(BackupService.class);
        BackupArchive a = new BackupArchive(); a.setId(UUID.randomUUID()); a.setFilePath("/a");
        when(s.listAll()).thenReturn(List.of(a));
        BackupController c = new BackupController(s);
        assertEquals(1, c.list().size());
    }
}
