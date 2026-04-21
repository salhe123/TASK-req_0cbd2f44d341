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
import static org.junit.jupiter.api.Assertions.assertNotNull;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ProjectsApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void unauthenticatedGetReturns401() {
        given().when().get("/api/projects")
            .then().statusCode(401)
            .body("error", equalTo("unauthenticated"));
    }

    @Test
    @Order(2)
    void adminFullCrudRoundTrip() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");

        // CREATE
        String projectName = "Tower-" + System.nanoTime();
        Response created = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", projectName, "defaultUnit", "METRIC_MM", "retentionDays", 365))
            .when().post("/api/projects");
        created.then().statusCode(201)
            .body("name", equalTo(projectName))
            .body("defaultUnit", equalTo("METRIC_MM"))
            .body("retentionDays", equalTo(365))
            .body("id", not(emptyOrNullString()));
        String projectId = created.jsonPath().getString("id");

        // GET single
        given().cookies(cookies).when().get("/api/projects/" + projectId)
            .then().statusCode(200)
            .body("name", equalTo(projectName));

        // LIST should include it
        given().cookies(cookies).when().get("/api/projects")
            .then().statusCode(200)
            .body("id", hasItem(projectId));

        // UPDATE
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", projectName + "-v2"))
            .when().put("/api/projects/" + projectId)
            .then().statusCode(200)
            .body("name", equalTo(projectName + "-v2"));

        // DELETE
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId)
            .then().statusCode(204);

        // GONE
        given().cookies(cookies).when().get("/api/projects/" + projectId)
            .then().statusCode(404);
    }

    @Test
    @Order(3)
    void viewerListIsFilteredAnd404OnUnassigned() {
        Map<String, String> adminCookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = adminCookies.get("XSRF-TOKEN");

        // Admin creates a project and a viewer user.
        String unassignedName = "Unassigned-" + System.nanoTime();
        String assignedName   = "Assigned-"   + System.nanoTime();

        String unassignedId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", unassignedName))
            .when().post("/api/projects")
            .then().statusCode(201).extract().jsonPath().getString("id");

        String assignedId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", assignedName))
            .when().post("/api/projects")
            .then().statusCode(201).extract().jsonPath().getString("id");

        String viewerUsername = "viewer-" + System.nanoTime();
        String viewerPassword = "viewer-secret";
        String viewerId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", viewerUsername, "password", viewerPassword, "role", "VIEWER"))
            .when().post("/api/admin/users")
            .then().statusCode(201).extract().jsonPath().getString("id");

        // Assign the viewer to only one of the two projects.
        given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("userId", viewerId))
            .when().post("/api/projects/" + assignedId + "/assignments")
            .then().statusCode(201);

        // Viewer logs in and hits /api/projects.
        Map<String, String> viewerCookies = loginAs(viewerUsername, viewerPassword);

        // List is scoped.
        given().cookies(viewerCookies).when().get("/api/projects")
            .then().statusCode(200)
            .body("id", hasItem(assignedId))
            .body("id", not(hasItem(unassignedId)));

        // GET the assigned one → 200.
        given().cookies(viewerCookies).when().get("/api/projects/" + assignedId)
            .then().statusCode(200);

        // GET the unassigned one → 404 (NOT 403 — plan.md enumeration defense).
        given().cookies(viewerCookies).when().get("/api/projects/" + unassignedId)
            .then().statusCode(404)
            .body("error", equalTo("not_found"));

        // Viewer cannot hit admin-only endpoints.
        given().cookies(viewerCookies).when().get("/api/projects/" + assignedId + "/assignments")
            .then().statusCode(403);

        // Cleanup: unassign, delete viewer, delete projects.
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + assignedId + "/assignments/" + viewerId)
            .then().statusCode(204);
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + viewerId).then().statusCode(204);
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + assignedId).then().statusCode(204);
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + unassignedId).then().statusCode(204);
    }

    @Test
    @Order(4)
    void assignmentListReturnsMember() {
        Map<String, String> adminCookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = adminCookies.get("XSRF-TOKEN");

        String projectId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "AssignList-" + System.nanoTime()))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        String userId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", "memb-" + System.nanoTime(), "password", "long-password", "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("userId", userId))
            .when().post("/api/projects/" + projectId + "/assignments")
            .then().statusCode(201);

        given().cookies(adminCookies)
            .when().get("/api/projects/" + projectId + "/assignments")
            .then().statusCode(200)
            .body("userId", hasItem(userId));

        // cleanup
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + userId).then().statusCode(204);
        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId).then().statusCode(204);
    }

    @Test
    @Order(5)
    void createWithoutCsrfHeaderIsRejected() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        given()
            .cookies(cookies)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "NoCsrf-" + System.nanoTime()))
            .when().post("/api/projects")
            .then().statusCode(403);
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
        assertNotNull(cookies.get("VIEWER_SESSION"));
        assertNotNull(cookies.get("XSRF-TOKEN"));
        return cookies;
    }
}
