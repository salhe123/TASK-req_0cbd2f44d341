package com.viewer.admin;

import com.viewer.admin.dto.UserRequests;
import com.viewer.admin.dto.UserResponse;
import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {

    private final UserAdminService service;

    public UserAdminController(UserAdminService service) {
        this.service = service;
    }

    @GetMapping
    public List<UserResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public UserResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    public ResponseEntity<UserResponse> create(@Valid @RequestBody UserRequests.Create req,
                                               HttpServletRequest http) {
        UserResponse created = service.create(actor(http), req, sourceIp(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public UserResponse update(@PathVariable UUID id,
                               @Valid @RequestBody UserRequests.Update req,
                               HttpServletRequest http) {
        return service.update(actor(http), id, req, sourceIp(http));
    }

    @PutMapping("/{id}/unlock")
    public UserResponse unlock(@PathVariable UUID id, HttpServletRequest http) {
        return service.unlock(actor(http), id, sourceIp(http));
    }

    @PostMapping("/{id}/reset-password")
    public ResponseEntity<Void> resetPassword(@PathVariable UUID id,
                                              @Valid @RequestBody UserRequests.PasswordReset req,
                                              HttpServletRequest http) {
        service.resetPassword(actor(http), id, req, sourceIp(http));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id, HttpServletRequest http) {
        service.delete(actor(http), id, sourceIp(http));
        return ResponseEntity.noContent().build();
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
