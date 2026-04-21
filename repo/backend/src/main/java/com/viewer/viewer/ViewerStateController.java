package com.viewer.viewer;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.viewer.dto.LayerResponse;
import com.viewer.viewer.dto.MeasureResponse;
import com.viewer.viewer.dto.ViewerStateRequests;
import com.viewer.viewer.dto.ViewerStateResponse;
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
@RequestMapping("/api/drawings")
public class ViewerStateController {

    private final ViewerStateService service;

    public ViewerStateController(ViewerStateService service) {
        this.service = service;
    }

    @GetMapping("/{drawingId}/viewer-state")
    public ViewerStateResponse getViewerState(@PathVariable UUID drawingId, HttpServletRequest http) {
        return service.getOrInitialise(actor(http), drawingId);
    }

    @PutMapping("/{drawingId}/viewer-state")
    public ViewerStateResponse putViewerState(@PathVariable UUID drawingId,
                                              @Valid @RequestBody ViewerStateRequests.Update req,
                                              HttpServletRequest http) {
        return service.update(actor(http), drawingId, req);
    }

    @GetMapping("/{drawingId}/revisions/{revisionId}/layers")
    public List<LayerResponse> layers(@PathVariable UUID drawingId,
                                      @PathVariable UUID revisionId,
                                      HttpServletRequest http) {
        return service.listLayers(actor(http), drawingId, revisionId);
    }

    @PostMapping("/{drawingId}/revisions/{revisionId}/measure")
    public MeasureResponse measure(@PathVariable UUID drawingId,
                                   @PathVariable UUID revisionId,
                                   @Valid @RequestBody ViewerStateRequests.Measure req,
                                   HttpServletRequest http) {
        return service.measure(actor(http), drawingId, revisionId, req);
    }

    @GetMapping("/{drawingId}/revisions/{revisionId}/file")
    public ResponseEntity<byte[]> file(@PathVariable UUID drawingId,
                                       @PathVariable UUID revisionId,
                                       HttpServletRequest http) {
        ViewerStateService.FileView view = service.getFile(actor(http), drawingId, revisionId, sourceIp(http));
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(view.contentType()))
            .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + view.filename() + "\"")
            .body(view.bytes());
    }

    @GetMapping("/{drawingId}/revisions/{revisionId}/thumbnail")
    public ResponseEntity<byte[]> thumbnail(@PathVariable UUID drawingId,
                                            @PathVariable UUID revisionId,
                                            HttpServletRequest http) {
        ViewerStateService.FileView view = service.getThumbnail(actor(http), drawingId, revisionId);
        return ResponseEntity.ok()
            .contentType(MediaType.IMAGE_PNG)
            .header(HttpHeaders.CACHE_CONTROL, "max-age=3600, immutable")
            .body(view.bytes());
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
