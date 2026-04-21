package com.viewer.api;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Smoke checks that exercise the app's publicly reachable surface without
 * assuming internal state. Auth is fully shipped so these tests verify the
 * <em>real</em> behavior — not the Phase-0 placeholders that used to return
 * 501 not_implemented.
 */
class HealthApiTest extends BaseApiTest {

    @Test
    void actuatorHealthReturnsUp() {
        given()
            .when().get("/actuator/health")
            .then().statusCode(200)
            .body("status", equalTo("UP"));
    }

    @Test
    void loginEndpointRejectsUnknownUsernameWithInvalidCredentials() {
        // Plan §2: do not disclose whether a username exists — unknown users
        // and wrong passwords both yield 401 invalid_credentials.
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", "definitely-not-a-user-" + System.nanoTime(),
                         "password", "anything"))
            .when().post("/api/auth/login")
            .then().statusCode(401)
            .body("error", equalTo("invalid_credentials"))
            .body("message", not(emptyOrNullString()));
    }

    @Test
    void loginEndpointRejectsEmptyCredentialsWithValidationFailed() {
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", "", "password", ""))
            .when().post("/api/auth/login")
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));
    }

    @Test
    void sessionEndpointReturnsUnauthenticatedWithoutCookie() {
        given()
            .when().get("/api/auth/session")
            .then().statusCode(401)
            .body("error", equalTo("unauthenticated"));
    }

    @Test
    void adminLoginIssuesSessionAndCsrfCookies() {
        Response response = given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", "admin", "password", "admin"))
            .when().post("/api/auth/login");
        response.then().statusCode(200)
            .body("role", equalTo("ADMIN"))
            .body("userId", not(emptyOrNullString()));
        assertNotNull(response.getCookie("VIEWER_SESSION"),
            "login must issue VIEWER_SESSION cookie");
        assertNotNull(response.getCookie("XSRF-TOKEN"),
            "login must seed XSRF-TOKEN cookie for the SPA");
        assertTrue(response.getHeader("Set-Cookie").contains("SameSite=Strict"),
            "session cookie must be SameSite=Strict");
    }
}
