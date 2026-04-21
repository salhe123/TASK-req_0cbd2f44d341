package com.viewer.api;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.HashMap;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void loginSucceedsWithSeededAdminCredentials() {
        Response response = given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", ADMIN_USERNAME, "password", ADMIN_PASSWORD))
            .when().post("/api/auth/login");

        response.then().statusCode(200)
            .body("username", equalTo(ADMIN_USERNAME))
            .body("role", equalTo("ADMIN"))
            .body("userId", not(emptyOrNullString()))
            .body("sessionExpiresAt", not(emptyOrNullString()));

        assertNotNull(response.getCookie("VIEWER_SESSION"),
            "login must issue VIEWER_SESSION cookie");
        assertNotNull(response.getCookie("XSRF-TOKEN"),
            "login must seed XSRF-TOKEN cookie for the SPA");
    }

    @Test
    @Order(2)
    void invalidCredentialsReturn401WithCode() {
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", ADMIN_USERNAME, "password", "definitely-wrong-" + System.nanoTime()))
            .when().post("/api/auth/login")
            .then().statusCode(401)
            .body("error", equalTo("invalid_credentials"))
            .body("message", not(emptyOrNullString()));
    }

    @Test
    @Order(3)
    void missingFieldsReturnValidationFailed() {
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", "", "password", ""))
            .when().post("/api/auth/login")
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));
    }

    @Test
    @Order(4)
    void unauthenticatedProtectedEndpointReturns401() {
        given()
            .when().get("/api/auth/session")
            .then().statusCode(401)
            .body("error", equalTo("unauthenticated"));
    }

    @Test
    @Order(5)
    void sessionEndpointReturnsPayloadWhenAuthenticated() {
        Map<String, String> cookies = loginAndReturnCookies();

        given()
            .cookies(cookies)
            .when().get("/api/auth/session")
            .then().statusCode(200)
            .body("username", equalTo(ADMIN_USERNAME))
            .body("role", equalTo("ADMIN"));
    }

    @Test
    @Order(6)
    void logoutInvalidatesSession() {
        Map<String, String> cookies = loginAndReturnCookies();

        given()
            .cookies(cookies)
            .header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"))
            .when().post("/api/auth/logout")
            .then().statusCode(200)
            .body("status", equalTo("ok"));

        given()
            .cookies(cookies)
            .when().get("/api/auth/session")
            .then().statusCode(401);
    }

    @Test
    @Order(7)
    void stateChangingRequestWithoutCsrfHeaderIsRejected() {
        Map<String, String> cookies = loginAndReturnCookies();

        given()
            .cookies(cookies) // includes XSRF-TOKEN cookie but we omit the header
            .contentType(ContentType.JSON)
            .body(Map.of("currentPassword", ADMIN_PASSWORD, "newPassword", "irrelevant"))
            .when().post("/api/auth/change-password")
            .then().statusCode(403);
    }

    @Test
    @Order(8)
    void changePasswordRoundTripRotatesTheCredential() {
        Map<String, String> cookies = loginAndReturnCookies();
        String interim = "interim-" + System.nanoTime();

        given()
            .cookies(cookies)
            .header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"))
            .contentType(ContentType.JSON)
            .body(Map.of("currentPassword", ADMIN_PASSWORD, "newPassword", interim))
            .when().post("/api/auth/change-password")
            .then().statusCode(200);

        // old password no longer works
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", ADMIN_USERNAME, "password", ADMIN_PASSWORD))
            .when().post("/api/auth/login")
            .then().statusCode(401)
            .body("error", equalTo("invalid_credentials"));

        // restore original for later tests
        Map<String, String> interimCookies = loginAs(ADMIN_USERNAME, interim);
        given()
            .cookies(interimCookies)
            .header("X-XSRF-TOKEN", interimCookies.get("XSRF-TOKEN"))
            .contentType(ContentType.JSON)
            .body(Map.of("currentPassword", interim, "newPassword", ADMIN_PASSWORD))
            .when().post("/api/auth/change-password")
            .then().statusCode(200);
    }

    @Test
    @Order(9)
    void nonApiPathsDoNotRequireAuthentication() {
        given()
            .when().get("/actuator/health")
            .then().statusCode(200)
            .body("status", equalTo("UP"));
    }

    @Test
    @Order(10)
    void repeatedAuthenticatedGetsStayBelowRateLimit() {
        // 50 GETs well below the 120/min cap; everything should still return 200.
        Map<String, String> cookies = loginAndReturnCookies();
        for (int i = 0; i < 50; i++) {
            given()
                .cookies(cookies)
                .when().get("/api/auth/session")
                .then().statusCode(200);
        }
    }

    // ---- helpers ----

    private Map<String, String> loginAndReturnCookies() {
        return loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
    }

    private Map<String, String> loginAs(String username, String password) {
        Response response = given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", password))
            .when().post("/api/auth/login");
        response.then().statusCode(200);
        Map<String, String> cookies = new HashMap<>();
        cookies.put("VIEWER_SESSION", response.getCookie("VIEWER_SESSION"));
        cookies.put("XSRF-TOKEN", response.getCookie("XSRF-TOKEN"));
        return cookies;
    }
}
