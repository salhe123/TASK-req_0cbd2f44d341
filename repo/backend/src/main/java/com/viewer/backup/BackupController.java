package com.viewer.backup;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.backup.dto.BackupArchiveResponse;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/backups")
@PreAuthorize("hasRole('ADMIN')")
public class BackupController {

    private final BackupService service;

    public BackupController(BackupService service) {
        this.service = service;
    }

    @GetMapping
    public List<BackupArchiveResponse> list() {
        return service.listAll().stream().map(BackupArchiveResponse::from).toList();
    }

    @PostMapping("/run-now")
    public ResponseEntity<BackupArchiveResponse> runNow(HttpServletRequest http) {
        User actor = CurrentUser.from(http);
        if (actor == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED, "Authentication required");
        }
        BackupArchive a = service.runNow(actor, sourceIp(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(BackupArchiveResponse.from(a));
    }

    private String sourceIp(HttpServletRequest http) {
        return com.viewer.common.SourceIp.from(http);
    }
}
