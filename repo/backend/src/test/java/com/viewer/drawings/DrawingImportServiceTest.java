package com.viewer.drawings;

import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.drawings.dto.BatchImportResponse;
import com.viewer.drawings.dto.FileImportResult;
import com.viewer.drawings.dto.ImportStatus;
import com.viewer.projects.ProjectAuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DrawingImportServiceTest {

    private FileImportPipeline pipeline;
    private ProjectAuthorizationService authz;
    private DrawingImportService service;

    private User admin;
    private UUID projectId;

    @BeforeEach
    void setUp() {
        pipeline = mock(FileImportPipeline.class);
        authz = mock(ProjectAuthorizationService.class);
        service = new DrawingImportService(pipeline, authz);

        admin = new User();
        admin.setId(UUID.randomUUID());
        admin.setUsername("admin");
        admin.setRole(Role.ADMIN);
        projectId = UUID.randomUUID();
    }

    @Test
    void requiresAccessibleProject() {
        doThrow(new ApiException(org.springframework.http.HttpStatus.NOT_FOUND,
            "not_found", "Project not found"))
            .when(authz).requireAccessibleProject(admin, projectId);

        MultipartFile[] files = { fakeFile("a.dxf") };
        ApiException ex = assertThrows(ApiException.class,
            () -> service.importBatch(admin, projectId, files, "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void rejectsEmptyBatch() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.importBatch(admin, projectId, new MultipartFile[0], "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void rejectsBatchesLargerThan200() {
        MultipartFile[] files = new MultipartFile[201];
        for (int i = 0; i < files.length; i++) files[i] = fakeFile("f" + i + ".dxf");
        ApiException ex = assertThrows(ApiException.class,
            () -> service.importBatch(admin, projectId, files, "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void aggregatesPerFileResultsAndCounts() {
        MultipartFile[] files = {
            fakeFile("A-101.dxf"),
            fakeFile("A-102.dxf"),
            fakeFile("broken.dxf")
        };
        when(pipeline.process(eq(admin.getId()), eq(projectId), eq("A-101.dxf"), any(), anyString()))
            .thenReturn(FileImportResult.accepted("A-101.dxf", UUID.randomUUID(), UUID.randomUUID(), 1));
        when(pipeline.process(eq(admin.getId()), eq(projectId), eq("A-102.dxf"), any(), anyString()))
            .thenReturn(FileImportResult.duplicate("A-102.dxf", UUID.randomUUID(), 3));
        when(pipeline.process(eq(admin.getId()), eq(projectId), eq("broken.dxf"), any(), anyString()))
            .thenReturn(FileImportResult.invalidFormat("broken.dxf", "missing markers"));

        BatchImportResponse resp = service.importBatch(admin, projectId, files, "127.0.0.1");

        assertEquals(3, resp.results().size());
        assertEquals(1, resp.acceptedCount());
        assertEquals(2, resp.rejectedCount());
    }

    @Test
    void unexpectedRuntimeExceptionIsCaughtAsErrorResult() {
        MultipartFile[] files = { fakeFile("kaboom.dxf") };
        when(pipeline.process(any(), any(), anyString(), any(), anyString()))
            .thenThrow(new RuntimeException("boom"));

        BatchImportResponse resp = service.importBatch(admin, projectId, files, "127.0.0.1");

        assertEquals(1, resp.results().size());
        assertEquals(ImportStatus.ERROR, resp.results().get(0).status());
        assertTrue(resp.results().get(0).error().contains("boom"));
    }

    @Test
    void ioExceptionReadingUploadBecomesErrorResult() throws IOException {
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.getOriginalFilename()).thenReturn("x.dxf");
        when(broken.getBytes()).thenThrow(new IOException("disk gone"));

        BatchImportResponse resp = service.importBatch(admin, projectId, new MultipartFile[]{broken}, "127.0.0.1");

        assertEquals(1, resp.results().size());
        assertEquals(ImportStatus.ERROR, resp.results().get(0).status());
    }

    private MultipartFile fakeFile(String name) {
        return new MockMultipartFile("files", name, "application/octet-stream", ("content-" + name).getBytes());
    }
}
