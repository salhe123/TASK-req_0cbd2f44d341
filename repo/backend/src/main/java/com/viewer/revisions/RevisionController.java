package com.viewer.revisions;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.revisions.dto.CompareResponse;
import com.viewer.revisions.dto.RevisionResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/drawings/{drawingId}/revisions")
public class RevisionController {

    private final RevisionService service;

    public RevisionController(RevisionService service) {
        this.service = service;
    }

    @GetMapping
    public List<RevisionResponse> list(@PathVariable UUID drawingId, HttpServletRequest http) {
        return service.list(actor(http), drawingId);
    }

    @GetMapping("/compare")
    public CompareResponse compare(@PathVariable UUID drawingId,
                                   @RequestParam("left") UUID left,
                                   @RequestParam("right") UUID right,
                                   HttpServletRequest http) {
        return service.compare(actor(http), drawingId, left, right, sourceIp(http));
    }

    @PostMapping("/{revisionId}:pin")
    @PreAuthorize("hasRole('ADMIN')")
    public RevisionResponse pin(@PathVariable UUID drawingId,
                                @PathVariable UUID revisionId,
                                HttpServletRequest http) {
        return service.pin(actor(http), drawingId, revisionId, sourceIp(http));
    }

    @PostMapping("/{revisionId}:unpin")
    @PreAuthorize("hasRole('ADMIN')")
    public RevisionResponse unpin(@PathVariable UUID drawingId,
                                  @PathVariable UUID revisionId,
                                  HttpServletRequest http) {
        return service.unpin(actor(http), drawingId, revisionId, sourceIp(http));
    }

    @PostMapping("/{revisionId}:soft-delete")
    @PreAuthorize("hasRole('ADMIN')")
    public RevisionResponse softDelete(@PathVariable UUID drawingId,
                                       @PathVariable UUID revisionId,
                                       HttpServletRequest http) {
        return service.softDelete(actor(http), drawingId, revisionId, sourceIp(http));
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
