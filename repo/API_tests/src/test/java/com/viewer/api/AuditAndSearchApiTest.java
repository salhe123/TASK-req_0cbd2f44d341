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
class AuditAndSearchApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void auditListReturnsRecentEntries() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        // A login just happened, so we expect USER_LOGIN in the log.
        given().cookies(cookies)
            .queryParam("action", "USER_LOGIN")
            .queryParam("size", 10)
            .when().get("/api/admin/audit/logs")
            .then().statusCode(200)
            .body("results.size()", greaterThanOrEqualTo(1))
            .body("results.action", hasItem("USER_LOGIN"));
    }

    @Test
    @Order(2)
    void csvExportReturnsCsvContentTypeAndHeader() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        Response resp = given().cookies(cookies)
            .queryParam("action", "USER_LOGIN")
            .when().get("/api/admin/audit/logs/export");
        resp.then().statusCode(200);
        assertTrue(resp.getContentType().startsWith("text/csv"));
        String body = resp.asString();
        assertTrue(body.startsWith("id,created_at,actor_user_id,action,"),
            "CSV must have the expected header row");
        assertTrue(body.contains("USER_LOGIN"));
        assertFalse(body.contains("$2a$12"), "CSV must not leak bcrypt hashes");
    }

    @Test
    @Order(3)
    void viewerCannotAccessAuditEndpoints() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");
        String viewerName = "audit-viewer-" + System.nanoTime();
        String viewerPass = "viewer-secret";
        String viewerId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", viewerName, "password", viewerPass, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        Map<String, String> viewerCookies = loginAs(viewerName, viewerPass);
        given().cookies(viewerCookies)
            .when().get("/api/admin/audit/logs")
            .then().statusCode(403);

        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + viewerId).then().statusCode(204);
    }

    @Test
    @Order(4)
    void searchRequiresQueryString() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        given().cookies(cookies).when().get("/api/search?q=")
            .then().statusCode(400);
    }

    @Test
    @Order(5)
    void searchMatchesProjectNameForAdmin() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String needle = "needle" + Math.abs(System.nanoTime() % 100000);
        String projectName = "Tower " + needle;

        String projectId = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", projectName))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        given().cookies(cookies)
            .queryParam("q", needle).queryParam("scope", "projects")
            .when().get("/api/search")
            .then().statusCode(200)
            .body("scope", equalTo("projects"))
            .body("hits.id", hasItem(projectId));

        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId).then().statusCode(204);
    }

    @Test
    @Order(6)
    void viewerSearchIsScopedToAssignments() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");
        String needle = "scoped" + Math.abs(System.nanoTime() % 100000);

        String projectA = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "Alpha " + needle))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");
        String projectB = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "Bravo " + needle))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        String viewerUser = "search-viewer-" + System.nanoTime();
        String viewerPass = "viewer-secret";
        String viewerId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", viewerUser, "password", viewerPass, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");
        given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("userId", viewerId))
            .when().post("/api/projects/" + projectA + "/assignments")
            .then().statusCode(201);

        Map<String, String> viewerCookies = loginAs(viewerUser, viewerPass);
        given().cookies(viewerCookies)
            .queryParam("q", needle).queryParam("scope", "projects")
            .when().get("/api/search")
            .then().statusCode(200)
            .body("hits.id", hasItem(projectA))
            .body("hits.id", not(hasItem(projectB)));

        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + viewerId).then().statusCode(204);
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectA).then().statusCode(204);
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectB).then().statusCode(204);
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
