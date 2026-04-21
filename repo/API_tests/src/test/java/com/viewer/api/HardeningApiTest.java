package com.viewer.api;

import io.restassured.response.Response;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;

/**
 * plan.md §10 final hardening: security headers + enumeration-defence check.
 */
class HardeningApiTest extends BaseApiTest {

    @Test
    void responsesCarryContentSecurityPolicyAndNosniffHeaders() {
        Response r = given().when().get("/actuator/health");
        r.then().statusCode(200);

        String csp = r.getHeader("Content-Security-Policy");
        assertNotNull(csp, "Content-Security-Policy header must be present");
        assertTrue(csp.contains("default-src 'self'"),
            "CSP should restrict to same-origin by default");

        String nosniff = r.getHeader("X-Content-Type-Options");
        assertNotNull(nosniff);
        assertEquals("nosniff", nosniff.toLowerCase());

        String frame = r.getHeader("X-Frame-Options");
        assertNotNull(frame);
        assertEquals("DENY", frame.toUpperCase());
    }

    @Test
    void unauthenticatedApiAccessReturnsApiErrorEnvelope() {
        given().when().get("/api/projects")
            .then().statusCode(401)
            .body("error", org.hamcrest.Matchers.equalTo("unauthenticated"));
    }
}
