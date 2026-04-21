package com.viewer.markups;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.markups.dto.MarkupRequests;
import com.viewer.markups.dto.MarkupResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/revisions/{revisionId}/markups")
public class MarkupController {

    private final MarkupService service;
    private final MarkupPngExporter exporter;

    public MarkupController(MarkupService service, MarkupPngExporter exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @GetMapping
    public List<MarkupResponse> list(@PathVariable UUID revisionId, HttpServletRequest http) {
        return service.list(actor(http), revisionId);
    }

    @PostMapping
    public ResponseEntity<MarkupResponse> create(@PathVariable UUID revisionId,
                                                 @Valid @RequestBody MarkupRequests.Create req,
                                                 HttpServletRequest http) {
        MarkupResponse created = service.create(actor(http), revisionId, req, sourceIp(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{markupId}")
    public MarkupResponse update(@PathVariable UUID revisionId,
                                 @PathVariable UUID markupId,
                                 @Valid @RequestBody MarkupRequests.Update req,
                                 HttpServletRequest http) {
        return service.update(actor(http), revisionId, markupId, req, sourceIp(http));
    }

    @DeleteMapping("/{markupId}")
    public ResponseEntity<Void> delete(@PathVariable UUID revisionId,
                                       @PathVariable UUID markupId,
                                       HttpServletRequest http) {
        service.softDelete(actor(http), revisionId, markupId, sourceIp(http));
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = ":copy-to-revision")
    public List<MarkupResponse> copy(@PathVariable UUID revisionId,
                                     @Valid @RequestBody MarkupRequests.CopyToRevision req,
                                     HttpServletRequest http) {
        return service.copyToRevision(actor(http), revisionId, req, sourceIp(http));
    }

    @PostMapping(path = ":export-png")
    public ResponseEntity<byte[]> exportPng(@PathVariable UUID revisionId,
                                            @RequestBody(required = false) MarkupRequests.ExportPng req,
                                            HttpServletRequest http) {
        byte[] png = service.exportPng(actor(http), revisionId, req, exporter, sourceIp(http));
        return ResponseEntity.ok()
            .contentType(MediaType.IMAGE_PNG)
            .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"markup-export.png\"")
            .body(png);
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
