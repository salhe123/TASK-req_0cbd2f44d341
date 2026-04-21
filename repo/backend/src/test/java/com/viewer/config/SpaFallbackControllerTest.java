package com.viewer.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpaFallbackControllerTest {

    @Test
    void spaShellReturnsHtmlContainingAppRoot() {
        // Controller serves the packaged SPA index.html when present and an
        // inline fallback otherwise. Either way the response must be 200
        // HTML with an <app-root> element so the Angular router can attach.
        SpaFallbackController c = new SpaFallbackController();
        ResponseEntity<String> response = c.spaShell();
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.TEXT_HTML, response.getHeaders().getContentType());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("<app-root"),
            "SPA shell must contain the <app-root> mount point");
    }
}
