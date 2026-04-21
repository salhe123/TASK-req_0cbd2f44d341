package com.viewer.webslice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real-stack checks of AuthController:
 *   1. unauthenticated /api/auth/session returns the 401 ApiError envelope
 *      dispatched through our SessionAuthenticationFilter + controller
 *      advice (not a default Spring error page).
 *   2. login with bad creds returns 401 invalid_credentials via real Jackson
 *      serialization.
 *   3. login with the seeded admin returns 200, a VIEWER_SESSION cookie,
 *      and an XSRF-TOKEN cookie.
 *   4. CSRF-protected endpoint rejects the request when X-XSRF-TOKEN is
 *      absent.
 */
class AuthControllerWebSliceTest extends WebSliceTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void unauthenticatedSessionReturns401ApiErrorEnvelope() {
        ResponseEntity<Map> res = rest.getForEntity("/api/auth/session", Map.class);
        assertEquals(401, res.getStatusCode().value());
        assertEquals("unauthenticated", res.getBody().get("error"));
        assertNotNull(res.getBody().get("message"));
    }

    @Test
    void loginWithBadCredentialsReturns401InvalidCredentialsEnvelope() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, String>> body = new HttpEntity<>(
            Map.of("username", "admin", "password", "definitely-wrong"), headers);

        ResponseEntity<Map> res = rest.postForEntity("/api/auth/login", body, Map.class);
        assertEquals(401, res.getStatusCode().value());
        assertEquals("invalid_credentials", res.getBody().get("error"));
    }

    @Test
    void loginWithSeededAdminReturns200WithSessionAndCsrfCookies() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, String>> body = new HttpEntity<>(
            Map.of("username", "admin", "password", "admin"), headers);

        ResponseEntity<Map> res = rest.postForEntity("/api/auth/login", body, Map.class);
        assertEquals(200, res.getStatusCode().value());
        assertEquals("ADMIN", res.getBody().get("role"));
        assertEquals("admin", res.getBody().get("username"));

        List<String> setCookies = res.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookies, "response must have Set-Cookie headers");
        assertTrue(setCookies.stream().anyMatch(c -> c.startsWith("VIEWER_SESSION=")),
            "session cookie missing: " + setCookies);
        assertTrue(setCookies.stream().anyMatch(c -> c.startsWith("XSRF-TOKEN=")),
            "XSRF cookie missing: " + setCookies);
        assertTrue(setCookies.stream().anyMatch(c -> c.contains("HttpOnly")
                && c.contains("SameSite=Strict")),
            "session cookie must be HttpOnly + SameSite=Strict");
    }

    @Test
    void csrfProtectedEndpointRejectsMissingTokenWith403Envelope() {
        // First login to get a session cookie.
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> login = rest.postForEntity("/api/auth/login",
            new HttpEntity<>(Map.of("username", "admin", "password", "admin"), headers),
            Map.class);
        assertEquals(200, login.getStatusCode().value());
        List<String> loginCookies = login.getHeaders().get(HttpHeaders.SET_COOKIE);
        String sessionCookie = loginCookies.stream()
            .filter(c -> c.startsWith("VIEWER_SESSION="))
            .map(c -> c.split(";", 2)[0])
            .findFirst().orElseThrow();

        // Now POST /api/projects WITHOUT the X-XSRF-TOKEN header.
        HttpHeaders postHeaders = new HttpHeaders();
        postHeaders.setContentType(MediaType.APPLICATION_JSON);
        postHeaders.add(HttpHeaders.COOKIE, sessionCookie);
        ResponseEntity<Map> res = rest.exchange("/api/projects", HttpMethod.POST,
            new HttpEntity<>(Map.of("name", "ws-csrf-" + System.nanoTime()), postHeaders),
            Map.class);
        assertEquals(403, res.getStatusCode().value());
        assertEquals("forbidden", res.getBody().get("error"));
    }
}
