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

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class UsersAdminApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void userResponseNeverExposesPasswordHash() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        Response all = given().cookies(cookies).when().get("/api/admin/users");
        all.then().statusCode(200);
        String body = all.asString();
        assertFalse_contains(body, "passwordHash");
        assertFalse_contains(body, "password_hash");
    }

    @Test
    @Order(2)
    void viewerCannotHitAdminEndpoints() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");

        String viewerUser = "visitor-" + System.nanoTime();
        String viewerPass = "visitor-secret";
        String viewerId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", viewerUser, "password", viewerPass, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        Map<String, String> viewerCookies = loginAs(viewerUser, viewerPass);
        given().cookies(viewerCookies).when().get("/api/admin/users")
            .then().statusCode(403);

        // cleanup
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + viewerId).then().statusCode(204);
    }

    @Test
    @Order(3)
    void unlockAfterFailedLogins() {
        Map<String, String> adminCookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = adminCookies.get("XSRF-TOKEN");

        String username = "locktest-" + System.nanoTime();
        String password = "initial-password-1";
        String userId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", password, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        // 5 consecutive failures → lock.
        for (int i = 0; i < 5; i++) {
            given().contentType(ContentType.JSON)
                .body(Map.of("username", username, "password", "wrong"))
                .when().post("/api/auth/login");
        }

        given().contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", password))
            .when().post("/api/auth/login")
            .then().statusCode(423)
            .body("error", equalTo("account_locked"));

        // Admin unlocks.
        given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().put("/api/admin/users/" + userId + "/unlock")
            .then().statusCode(200)
            .body("locked", equalTo(false));

        // Login succeeds again.
        given().contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", password))
            .when().post("/api/auth/login")
            .then().statusCode(200);

        // cleanup
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + userId).then().statusCode(204);
    }

    @Test
    @Order(4)
    void resetPasswordRotatesCredentials() {
        Map<String, String> adminCookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = adminCookies.get("XSRF-TOKEN");

        String username = "reset-" + System.nanoTime();
        String userId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", "first-password", "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("newPassword", "second-password"))
            .when().post("/api/admin/users/" + userId + "/reset-password")
            .then().statusCode(204);

        given().contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", "first-password"))
            .when().post("/api/auth/login")
            .then().statusCode(401);

        given().contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", "second-password"))
            .when().post("/api/auth/login")
            .then().statusCode(200);

        // cleanup
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + userId).then().statusCode(204);
    }

    @Test
    @Order(5)
    void adminCannotDeleteThemselves() {
        Map<String, String> adminCookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = adminCookies.get("XSRF-TOKEN");
        String adminId = given().cookies(adminCookies).when().get("/api/auth/session")
            .then().statusCode(200).extract().jsonPath().getString("userId");

        given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + adminId)
            .then().statusCode(400);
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

    private static void assertFalse_contains(String body, String needle) {
        if (body.contains(needle)) {
            throw new AssertionError("response body unexpectedly contains '" + needle + "': " + body);
        }
    }
}
