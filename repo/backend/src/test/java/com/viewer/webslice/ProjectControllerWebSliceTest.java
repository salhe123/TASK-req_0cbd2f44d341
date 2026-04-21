package com.viewer.webslice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Full-stack project CRUD through the real servlet + filter chain. Verifies
 * Spring MVC routing, Jackson deserialization of request bodies,
 * serialization of response bodies, and CSRF enforcement on writes.
 */
class ProjectControllerWebSliceTest extends WebSliceTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void adminFullCrudRoundTripGoesThroughRealMvcStack() {
        Session admin = loginAdmin();

        String name = "ws-crud-" + System.nanoTime();
        ResponseEntity<Map> created = authedPost("/api/projects",
            Map.of("name", name, "defaultUnit", "METRIC_MM"), admin);
        assertEquals(201, created.getStatusCode().value());
        String projectId = (String) created.getBody().get("id");
        assertNotNull(projectId);
        assertEquals(name, created.getBody().get("name"));
        assertEquals("METRIC_MM", created.getBody().get("defaultUnit"));

        // GET single — exercises path variable resolution + serializer.
        ResponseEntity<Map> fetched = authedGet("/api/projects/" + projectId, admin);
        assertEquals(200, fetched.getStatusCode().value());
        assertEquals(name, fetched.getBody().get("name"));

        // LIST — exercises collection serialization.
        ResponseEntity<List> list = authedGet("/api/projects", admin, List.class);
        assertEquals(200, list.getStatusCode().value());
        List<?> listBody = list.getBody();
        assertTrue(listBody.stream()
            .map(o -> (Map<?, ?>) o)
            .anyMatch(p -> projectId.equals(p.get("id"))));

        // DELETE — exercises DELETE dispatch + CSRF.
        ResponseEntity<Void> deleted = authedExchange(
            "/api/projects/" + projectId, HttpMethod.DELETE, null, admin, Void.class);
        assertEquals(204, deleted.getStatusCode().value());

        // GET gone.
        ResponseEntity<Map> gone = authedGet("/api/projects/" + projectId, admin);
        assertEquals(404, gone.getStatusCode().value());
        assertEquals("not_found", gone.getBody().get("error"));
    }

    @Test
    void unauthenticatedPostReturnsEnvelopeNotForm() {
        // No session, no CSRF. The SessionAuthenticationFilter rejects first.
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> res = rest.postForEntity("/api/projects",
            new HttpEntity<>(Map.of("name", "guest"), headers), Map.class);
        assertEquals(401, res.getStatusCode().value());
        assertEquals("unauthenticated", res.getBody().get("error"));
    }

    @Test
    void malformedJsonYieldsValidationFailedEnvelope() {
        Session admin = loginAdmin();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.add(HttpHeaders.COOKIE, admin.session + "; " + admin.xsrf);
        headers.add("X-XSRF-TOKEN", admin.xsrfValue);

        // Intentionally malformed JSON.
        ResponseEntity<Map> res = rest.exchange("/api/projects", HttpMethod.POST,
            new HttpEntity<>("{ this is not json }", headers), Map.class);
        assertEquals(400, res.getStatusCode().value());
        assertEquals("validation_failed", res.getBody().get("error"));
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
        assertNotNull(setCookies);
        String session = extractCookie(setCookies, "VIEWER_SESSION");
        String xsrf = extractCookie(setCookies, "XSRF-TOKEN");
        String xsrfValue = xsrf.split("=", 2)[1];
        return new Session(session, xsrf, xsrfValue);
    }

    private String extractCookie(List<String> setCookies, String name) {
        return setCookies.stream()
            .filter(c -> c.startsWith(name + "="))
            .map(c -> c.split(";", 2)[0])
            .findFirst().orElseThrow(() -> new AssertionError("cookie missing: " + name));
    }

    private <T> ResponseEntity<T> authedExchange(String path, HttpMethod method,
                                                 Object body, Session admin, Class<T> responseType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.add(HttpHeaders.COOKIE, admin.session + "; " + admin.xsrf);
        headers.add("X-XSRF-TOKEN", admin.xsrfValue);
        return rest.exchange(path, method, new HttpEntity<>(body, headers), responseType);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseEntity<Map> authedPost(String path, Object body, Session admin) {
        return authedExchange(path, HttpMethod.POST, body, admin, (Class<Map>)(Class<?>) Map.class);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseEntity<Map> authedGet(String path, Session admin) {
        return authedGet(path, admin, (Class<Map>)(Class<?>) Map.class);
    }

    private <T> ResponseEntity<T> authedGet(String path, Session admin, Class<T> responseType) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, admin.session + "; " + admin.xsrf);
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), responseType);
    }
}
