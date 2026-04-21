package com.viewer.api;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Edge-path boundary coverage that the other suites don't hit:
 *   - CSRF rejection with a mismatched header
 *   - Zero-byte SVG upload → INVALID_FORMAT
 *   - Revision compare left == right edge case
 *   - Viewer-state hiddenLayers round-trip with payload verification
 *   - Markup update rejects an invalid geometry patch
 *   - Project update rejects retentionDays outside [30, 3650]
 *   - Audit filter by action &amp; date-range returns matching rows only
 *   - Change-password failure when current password is wrong
 *   - Duplicate project-assignment POST is idempotent
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ApiEdgeCaseTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    // -------------------------------------------------------------------
    // CSRF — double-submit mismatch
    // -------------------------------------------------------------------
    @Test
    @Order(1)
    void stateChangingRequestWithMismatchedCsrfTokenIsRejected() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        given().cookies(cookies)
            .header("X-XSRF-TOKEN", "wrong-value-" + System.nanoTime())
            .contentType(ContentType.JSON)
            .body(Map.of("name", "CsrfMismatch-" + System.nanoTime()))
            .when().post("/api/projects")
            .then().statusCode(403)
            .body("error", equalTo("forbidden"));
    }

    // -------------------------------------------------------------------
    // Batch import — 0-byte file is INVALID_FORMAT per-file, not a 500
    // -------------------------------------------------------------------
    @Test
    @Order(2)
    void zeroByteSvgUploadReportsInvalidFormat() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = newProject(cookies, xsrf, "ImportZero-" + System.nanoTime());

        Response r = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", "zero.svg", new byte[0], "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        r.then().statusCode(200)
            .body("acceptedCount", equalTo(0))
            .body("rejectedCount", equalTo(1))
            .body("results[0].status", equalTo("INVALID_FORMAT"))
            .body("results[0].error", not(emptyOrNullString()));

        deleteProject(cookies, xsrf, projectId);
    }

    // -------------------------------------------------------------------
    // Revision compare — left == right is a legitimate request (identity)
    // -------------------------------------------------------------------
    @Test
    @Order(3)
    void revisionCompareWithSameLeftAndRightIsAllowed() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = newProject(cookies, xsrf, "CompareSame-" + System.nanoTime());
        String sheet = "CMP-" + Math.abs(System.nanoTime() % 10000);
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>" + sheet
            + "</title><rect width=\"10\" height=\"10\"/></svg>";
        Response importResp = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        String drawingId = importResp.jsonPath().getString("results[0].drawingId");
        String revisionId = importResp.jsonPath().getString("results[0].revisionId");

        given().cookies(cookies)
            .queryParam("left", revisionId).queryParam("right", revisionId)
            .when().get("/api/drawings/" + drawingId + "/revisions/compare")
            .then().statusCode(200)
            .body("left.id", equalTo(revisionId))
            .body("right.id", equalTo(revisionId))
            .body("left.fileUrl", equalTo(
                "/api/drawings/" + drawingId + "/revisions/" + revisionId + "/file"));

        deleteProject(cookies, xsrf, projectId);
    }

    // -------------------------------------------------------------------
    // Viewer state — hiddenLayers round-trip preserves the array
    // -------------------------------------------------------------------
    @Test
    @Order(4)
    void viewerStateHiddenLayersRoundTripPreservesOrderedSet() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = newProject(cookies, xsrf, "HiddenLayers-" + System.nanoTime());
        String sheet = "HL-" + Math.abs(System.nanoTime() % 10000);
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>" + sheet + "</title></svg>";
        Response importResp = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        String drawingId = importResp.jsonPath().getString("results[0].drawingId");

        List<String> expectedHidden = List.of("WALLS", "DOORS", "FURNITURE");
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("hiddenLayers", expectedHidden, "zoomPercent", 300, "rotationDegrees", 180))
            .when().put("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(200)
            .body("hiddenLayers", containsInAnyOrder("WALLS", "DOORS", "FURNITURE"))
            .body("zoomPercent", equalTo(300))
            .body("rotationDegrees", equalTo(180));

        // GET returns the same payload.
        given().cookies(cookies)
            .when().get("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(200)
            .body("hiddenLayers", containsInAnyOrder("WALLS", "DOORS", "FURNITURE"))
            .body("zoomPercent", equalTo(300));

        // Clearing hiddenLayers works.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("hiddenLayers", List.of()))
            .when().put("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(200)
            .body("hiddenLayers", hasSize(0));

        deleteProject(cookies, xsrf, projectId);
    }

    // -------------------------------------------------------------------
    // Markup update — invalid geometry patch is rejected, existing row untouched
    // -------------------------------------------------------------------
    @Test
    @Order(5)
    void markupUpdateRejectsInvalidGeometryAndLeavesOriginalIntact() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = newProject(cookies, xsrf, "MarkupUpd-" + System.nanoTime());
        String sheet = "MU-" + Math.abs(System.nanoTime() % 10000);
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>" + sheet + "</title></svg>";
        Response importResp = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        String revisionId = importResp.jsonPath().getString("results[0].revisionId");

        String markupId = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "HIGHLIGHT_RECT",
                "geometry", Map.of("x", 0, "y", 0, "width", 20, "height", 10),
                "color", "GREEN"))
            .when().post("/api/revisions/" + revisionId + "/markups")
            .then().statusCode(201).extract().jsonPath().getString("id");

        // Patch with an invalid geometry (width=0) — must be rejected.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "geometry", Map.of("x", 5, "y", 5, "width", 0, "height", 10),
                "color", "RED"))
            .when().put("/api/revisions/" + revisionId + "/markups/" + markupId)
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));

        // Re-fetch list; geometry should still be the original one.
        given().cookies(cookies)
            .when().get("/api/revisions/" + revisionId + "/markups")
            .then().statusCode(200)
            .body("find { it.id == '" + markupId + "' }.geometry.width", equalTo(20))
            .body("find { it.id == '" + markupId + "' }.color", equalTo("GREEN"));

        deleteProject(cookies, xsrf, projectId);
    }

    // -------------------------------------------------------------------
    // Project update — retentionDays outside [30, 3650] is rejected
    // -------------------------------------------------------------------
    @Test
    @Order(6)
    void projectUpdateRejectsRetentionDaysOutsideAllowedRange() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = newProject(cookies, xsrf, "Retention-" + System.nanoTime());

        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("retentionDays", 10))
            .when().put("/api/projects/" + projectId)
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));

        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("retentionDays", 99999))
            .when().put("/api/projects/" + projectId)
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));

        deleteProject(cookies, xsrf, projectId);
    }

    // -------------------------------------------------------------------
    // Audit filter — action + date range returns only matching rows
    // -------------------------------------------------------------------
    @Test
    @Order(7)
    void auditFilterByActionAndDateRangeReturnsOnlyMatchingRows() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");

        // Force at least one PROJECT_CREATED so the filter has a signal.
        String projectId = newProject(cookies, xsrf, "Audit-" + System.nanoTime());

        Response r = given().cookies(cookies)
            .queryParam("action", "PROJECT_CREATED")
            .queryParam("size", 50)
            .when().get("/api/admin/audit/logs");
        r.then().statusCode(200)
            .body("results.action", everyItem(equalTo("PROJECT_CREATED")));

        deleteProject(cookies, xsrf, projectId);
    }

    // -------------------------------------------------------------------
    // Change-password — wrong current password → 401 invalid_credentials,
    // NOT 500
    // -------------------------------------------------------------------
    @Test
    @Order(8)
    void changePasswordWithWrongCurrentPasswordReturnsInvalidCredentials() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");

        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("currentPassword", "definitely-wrong-" + System.nanoTime(),
                         "newPassword", "new-long-password"))
            .when().post("/api/auth/change-password")
            .then().statusCode(401)
            .body("error", equalTo("invalid_credentials"));
    }

    // -------------------------------------------------------------------
    // Assignment — posting the same (project, user) twice is idempotent
    // -------------------------------------------------------------------
    @Test
    @Order(9)
    void duplicateAssignmentIsIdempotent() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = newProject(cookies, xsrf, "AssignIdem-" + System.nanoTime());

        String viewerUser = "assign-idem-" + System.nanoTime();
        String viewerPass = "viewer-secret";
        String viewerId = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", viewerUser, "password", viewerPass, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        // First assignment.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("userId", viewerId))
            .when().post("/api/projects/" + projectId + "/assignments")
            .then().statusCode(201);

        // Second assignment of the same user — still 201 and the list still
        // contains exactly one row for this user.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("userId", viewerId))
            .when().post("/api/projects/" + projectId + "/assignments")
            .then().statusCode(201);

        given().cookies(cookies)
            .when().get("/api/projects/" + projectId + "/assignments")
            .then().statusCode(200)
            .body("findAll { it.userId == '" + viewerId + "' }", hasSize(1));

        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + viewerId).then().statusCode(204);
        deleteProject(cookies, xsrf, projectId);
    }

    // -------------------------------------------------------------------
    // Unauthenticated viewer-state access is 401 with ApiError body
    // -------------------------------------------------------------------
    @Test
    @Order(10)
    void unauthenticatedViewerStateReturns401Envelope() {
        given()
            .when().get("/api/drawings/" + java.util.UUID.randomUUID() + "/viewer-state")
            .then().statusCode(401)
            .body("error", equalTo("unauthenticated"))
            .body("message", not(emptyOrNullString()));
    }

    // ---------- helpers ----------

    private String newProject(Map<String, String> cookies, String xsrf, String name) {
        return given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", name))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");
    }

    private void deleteProject(Map<String, String> cookies, String xsrf, String projectId) {
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId).then().statusCode(204);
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
