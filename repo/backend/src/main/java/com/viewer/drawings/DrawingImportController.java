package com.viewer.drawings;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.drawings.dto.BatchImportResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}/drawings:batch-import")
public class DrawingImportController {

    private final DrawingImportService service;

    public DrawingImportController(DrawingImportService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public BatchImportResponse batchImport(@PathVariable UUID projectId,
                                           @RequestParam("files") MultipartFile[] files,
                                           HttpServletRequest http) {
        return service.importBatch(actor(http), projectId, files, sourceIp(http));
    }

    private User actor(HttpServletRequest http) {
        User u = CurrentUser.from(http);
        if (u == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED, "Authentication required");
        }
        return u;
    }

    private String sourceIp(HttpServletRequest http) {
        return com.viewer.common.SourceIp.from(http);
    }
}
