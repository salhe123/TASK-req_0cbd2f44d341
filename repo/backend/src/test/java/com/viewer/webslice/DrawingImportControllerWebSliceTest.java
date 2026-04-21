package com.viewer.webslice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Web-slice exercise of the multipart batch-import path: validates that the
 * real multipart resolver + Spring MVC @RequestParam binding + per-file
 * result serialization all work together inside the running JVM (not just
 * against the deployed JAR).
 */
class DrawingImportControllerWebSliceTest extends WebSliceTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void multipartBatchImportGoesThroughRealServletAndResolver() {
        Session admin = loginAdmin();

        // Create a project to import into.
        ResponseEntity<Map> created = authedJsonPost("/api/projects",
            Map.of("name", "ws-import-" + System.nanoTime()), admin);
        assertEquals(201, created.getStatusCode().value());
        String projectId = (String) created.getBody().get("id");

        // Build a real multipart request.
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\">" +
            "<title>WS-A-1</title><rect width=\"10\" height=\"10\"/></svg>";
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("files", new ByteArrayResource(svg.getBytes()) {
            @Override public String getFilename() { return "WS-A-1.svg"; }
        });

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, admin.session + "; " + admin.xsrf);
        headers.add("X-XSRF-TOKEN", admin.xsrfValue);

        ResponseEntity<Map> res = rest.exchange(
            "/api/projects/" + projectId + "/drawings:batch-import",
            HttpMethod.POST,
            new HttpEntity<>(parts, headers),
            Map.class);

        assertEquals(200, res.getStatusCode().value());
        assertEquals(1, res.getBody().get("acceptedCount"));
        assertEquals(0, res.getBody().get("rejectedCount"));
        List<?> results = (List<?>) res.getBody().get("results");
        assertEquals(1, results.size());
        Map<?, ?> first = (Map<?, ?>) results.get(0);
        assertEquals("ACCEPTED", first.get("status"));
        assertNotNull(first.get("drawingId"));
        assertNotNull(first.get("revisionId"));
        assertEquals(1, first.get("revisionNumber"));

        // Cleanup.
        authedDelete("/api/projects/" + projectId, admin);
    }

    @Test
    void multipartWithMissingFilesParamYieldsDeterministic400() {
        Session admin = loginAdmin();
        ResponseEntity<Map> created = authedJsonPost("/api/projects",
            Map.of("name", "ws-import-empty-" + System.nanoTime()), admin);
        String projectId = (String) created.getBody().get("id");

        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("unrelated", "placeholder");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, admin.session + "; " + admin.xsrf);
        headers.add("X-XSRF-TOKEN", admin.xsrfValue);

        ResponseEntity<Map> res = rest.exchange(
            "/api/projects/" + projectId + "/drawings:batch-import",
            HttpMethod.POST,
            new HttpEntity<>(parts, headers),
            Map.class);

        assertEquals(400, res.getStatusCode().value());
        assertEquals("validation_failed", res.getBody().get("error"));

        authedDelete("/api/projects/" + projectId, admin);
    }

    // ---------- helpers ----------

    private record Session(String session, String xsrf, String xsrfValue) {}

    private Session loginAdmin() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> login = rest.postForEntity("/api/auth/login",
            new HttpEntity<>(Map.of("username", "admin", "password", "admin"), headers),
            Map.class);
        assertEquals(200, login.getStatusCode().value());
        List<String> setCookies = login.getHeaders().get(HttpHeaders.SET_COOKIE);
        String session = extractCookie(setCookies, "VIEWER_SESSION");
        String xsrf = extractCookie(setCookies, "XSRF-TOKEN");
        return new Session(session, xsrf, xsrf.split("=", 2)[1]);
    }

    private String extractCookie(List<String> setCookies, String name) {
        return setCookies.stream()
            .filter(c -> c.startsWith(name + "="))
            .map(c -> c.split(";", 2)[0])
            .findFirst().orElseThrow(() -> new AssertionError("cookie missing: " + name));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseEntity<Map> authedJsonPost(String path, Object body, Session admin) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.add(HttpHeaders.COOKIE, admin.session + "; " + admin.xsrf);
        headers.add("X-XSRF-TOKEN", admin.xsrfValue);
        return rest.postForEntity(path, new HttpEntity<>(body, headers), Map.class);
    }

    private void authedDelete(String path, Session admin) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, admin.session + "; " + admin.xsrf);
        headers.add("X-XSRF-TOKEN", admin.xsrfValue);
        rest.exchange(path, HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
    }
}
