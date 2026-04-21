package com.viewer.search;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.search.dto.SearchResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/search")
public class SearchController {

    private final SearchService service;

    public SearchController(SearchService service) {
        this.service = service;
    }

    @GetMapping
    public SearchResponse search(@RequestParam("q") String q,
                                 @RequestParam(value = "projectId", required = false) UUID projectId,
                                 @RequestParam(value = "scope", required = false) String scope,
                                 HttpServletRequest http) {
        User actor = CurrentUser.from(http);
        if (actor == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED, "Authentication required");
        }
        return service.search(actor, q, projectId, scope);
    }
}
