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
 * Full-invariant API tests: rather than asserting only the immediate
 * response status + body fragment, each test verifies the cross-persistence
 * side-effects of the operation:
 *
 *   - admin lists diverge from viewer lists after soft-delete
 *   - password reset fails the old credential AND issues the exact audit row
 *   - batch import produces exactly N FILE_IMPORTED rows, no more no less
 *   - markup soft-delete hides from GET list AND emits MARKUP_DELETED
 *   - password_hash never appears in any user payload body
 *
 * Each test is self-hermetic: creates its own project/user/drawing and
 * tears them down after.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FullInvariantApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void softDeletingRevisionDivergesAdminVsViewerVisibilityAndEmitsAudit() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");

        // Fresh project + two revisions + assigned viewer.
        String projectId = createProject(admin, xsrf, "FI-SoftDel-" + System.nanoTime());
        String sheet = "SD-" + Math.abs(System.nanoTime() % 10000);
        String[] revisions = importTwoRevisions(admin, xsrf, projectId, sheet);
        String drawingId = revisions[0];
        String rev1Id    = revisions[1];
        String rev2Id    = revisions[2];

        String viewerUser = "fi-del-viewer-" + System.nanoTime();
        String viewerId = createViewer(admin, xsrf, viewerUser, "viewer-secret");
        assign(admin, xsrf, projectId, viewerId);
        Map<String, String> viewer = loginAs(viewerUser, "viewer-secret");

        // Soft-delete revision 2.
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().post("/api/drawings/" + drawingId + "/revisions/" + rev2Id + ":soft-delete")
            .then().statusCode(200)
            .body("status", equalTo("SOFT_DELETED"))
            .body("softDeletedAt", not(emptyOrNullString()));

        // Admin sees BOTH revisions, one SOFT_DELETED.
        Response adminList = given().cookies(admin)
            .when().get("/api/drawings/" + drawingId + "/revisions");
        adminList.then().statusCode(200);
        List<Map<String, Object>> adminRevs = adminList.jsonPath().getList("$");
        assertEquals(2, adminRevs.size(), "admin must still see both revisions");
        assertTrue(adminRevs.stream().anyMatch(r ->
            rev2Id.equals(r.get("id")) && "SOFT_DELETED".equals(r.get("status"))),
            "admin list must include the soft-deleted revision flagged SOFT_DELETED");

        // Viewer only sees the ACTIVE one.
        Response viewerList = given().cookies(viewer)
            .when().get("/api/drawings/" + drawingId + "/revisions");
        viewerList.then().statusCode(200);
        List<Map<String, Object>> viewerRevs = viewerList.jsonPath().getList("$");
        assertEquals(1, viewerRevs.size(), "viewer list must be filtered");
        assertEquals(rev1Id, viewerRevs.get(0).get("id"));

        // Viewer gets 404 when probing soft-deleted revision layers (enumeration defence).
        given().cookies(viewer)
            .when().get("/api/drawings/" + drawingId + "/revisions/" + rev2Id + "/layers")
            .then().statusCode(404)
            .body("error", equalTo("not_found"));

        // Audit trail contains REVISION_SOFT_DELETED with resourceId = rev2Id.
        Response auditRes = given().cookies(admin)
            .queryParam("action", "REVISION_SOFT_DELETED")
            .queryParam("size", 200)
            .when().get("/api/admin/audit/logs");
        auditRes.then().statusCode(200);
        List<Map<String, Object>> auditRows = auditRes.jsonPath().getList("results");
        assertTrue(auditRows.stream().anyMatch(r -> rev2Id.equals(r.get("resourceId"))),
            "audit trail must include REVISION_SOFT_DELETED for the specific revision");

        // Cleanup.
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + viewerId).then().statusCode(204);
        deleteProject(admin, xsrf, projectId);
    }

    @Test
    @Order(2)
    void passwordResetRotatesCredentialsAndNeverExposesHash() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");

        String username = "fi-reset-" + System.nanoTime();
        String initial = "initial-password";
        Response createRes = given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", initial, "role", "VIEWER"))
            .when().post("/api/admin/users");
        createRes.then().statusCode(201);
        String createdBody = createRes.asString();
        String userId = createRes.jsonPath().getString("id");
        assertFalse(createdBody.toLowerCase().contains("password"),
            "user create response must not echo any password data: " + createdBody);

        // Reset password via admin.
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("newPassword", "fresh-password"))
            .when().post("/api/admin/users/" + userId + "/reset-password")
            .then().statusCode(204);

        // Old password fails; new password succeeds.
        given().contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", initial))
            .when().post("/api/auth/login")
            .then().statusCode(401)
            .body("error", equalTo("invalid_credentials"));

        given().contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", "fresh-password"))
            .when().post("/api/auth/login")
            .then().statusCode(200);

        // Audit row for USER_PASSWORD_RESET exists.
        Response auditRes = given().cookies(admin)
            .queryParam("action", "USER_PASSWORD_RESET")
            .queryParam("size", 50)
            .when().get("/api/admin/audit/logs");
        List<Map<String, Object>> rows = auditRes.jsonPath().getList("results");
        assertTrue(rows.stream().anyMatch(r -> userId.equals(r.get("resourceId"))),
            "audit trail must include USER_PASSWORD_RESET for the specific user");

        // No user body on the list endpoint carries a hash.
        Response allUsers = given().cookies(admin)
            .when().get("/api/admin/users");
        allUsers.then().statusCode(200);
        String allBody = allUsers.asString().toLowerCase();
        assertFalse(allBody.contains("password_hash"),
            "GET /api/admin/users must never serialize password_hash");
        assertFalse(allBody.contains("passwordhash"),
            "GET /api/admin/users must never serialize passwordHash");
        assertFalse(allBody.matches("(?s).*\\$2[aby]\\$\\d\\d\\$.*"),
            "GET /api/admin/users must not leak a bcrypt-formatted value");

        // Cleanup.
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + userId).then().statusCode(204);
    }

    @Test
    @Order(3)
    void batchImportProducesExactlyOneFileImportedAuditRowPerAcceptedFile() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");
        String projectId = createProject(admin, xsrf, "FI-Import-" + System.nanoTime());

        // Baseline: count existing FILE_IMPORTED rows.
        int before = given().cookies(admin)
            .queryParam("action", "FILE_IMPORTED")
            .queryParam("size", 500)
            .when().get("/api/admin/audit/logs")
            .then().statusCode(200).extract()
            .jsonPath().getList("results").size();

        // Import 3 distinct SVGs.
        var req = given().cookies(admin).header("X-XSRF-TOKEN", xsrf);
        for (int i = 1; i <= 3; i++) {
            String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + (10 * i)
                + "\" height=\"" + (10 * i) + "\"><title>FI-" + i + "</title></svg>";
            req = req.multiPart("files", "FI-" + i + ".svg", svg.getBytes(), "image/svg+xml");
        }
        Response imp = req.when().post("/api/projects/" + projectId + "/drawings:batch-import");
        imp.then().statusCode(200)
            .body("acceptedCount", equalTo(3))
            .body("rejectedCount", equalTo(0));

        int after = given().cookies(admin)
            .queryParam("action", "FILE_IMPORTED")
            .queryParam("size", 500)
            .when().get("/api/admin/audit/logs")
            .then().statusCode(200).extract()
            .jsonPath().getList("results").size();

        assertEquals(before + 3, after,
            "exactly three FILE_IMPORTED audit rows should have been emitted");

        // Cleanup.
        deleteProject(admin, xsrf, projectId);
    }

    @Test
    @Order(4)
    void markupSoftDeleteHidesFromListAndEmitsExactAuditRow() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");

        String projectId = createProject(admin, xsrf, "FI-Markup-" + System.nanoTime());
        String sheet = "MK-" + Math.abs(System.nanoTime() % 10000);
        String[] revisions = importTwoRevisions(admin, xsrf, projectId, sheet);
        String revisionId = revisions[1];

        String markupId = given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "PIN",
                "geometry", Map.of("x", 5, "y", 5),
                "noteText", "to-be-deleted",
                "color", "RED"))
            .when().post("/api/revisions/" + revisionId + "/markups")
            .then().statusCode(201).extract().jsonPath().getString("id");

        int beforeAuditCount = given().cookies(admin)
            .queryParam("action", "MARKUP_DELETED").queryParam("size", 500)
            .when().get("/api/admin/audit/logs")
            .then().statusCode(200).extract().jsonPath().getList("results").size();

        // Soft-delete via the API.
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/revisions/" + revisionId + "/markups/" + markupId)
            .then().statusCode(204);

        // GET list no longer includes it.
        Response list = given().cookies(admin)
            .when().get("/api/revisions/" + revisionId + "/markups");
        list.then().statusCode(200);
        assertFalse(list.jsonPath().getList("id").contains(markupId),
            "soft-deleted markup must not appear in the non-deleted list");

        // Exactly one more MARKUP_DELETED audit row exists — and references our markupId.
        Response after = given().cookies(admin)
            .queryParam("action", "MARKUP_DELETED").queryParam("size", 500)
            .when().get("/api/admin/audit/logs");
        after.then().statusCode(200);
        List<Map<String, Object>> rows = after.jsonPath().getList("results");
        assertEquals(beforeAuditCount + 1, rows.size(),
            "exactly one additional MARKUP_DELETED audit row expected");
        assertTrue(rows.stream().anyMatch(r -> markupId.equals(r.get("resourceId"))),
            "audit row must reference the exact markup id");

        // Cleanup.
        deleteProject(admin, xsrf, projectId);
    }

    @Test
    @Order(5)
    void userDeleteRemovesFromListAndEmitsAuditRow() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");

        String uname = "fi-del-" + System.nanoTime();
        String userId = createViewer(admin, xsrf, uname, "viewer-secret");

        // User appears in admin list.
        Response before = given().cookies(admin).when().get("/api/admin/users");
        before.then().statusCode(200);
        assertTrue(before.jsonPath().getList("id").contains(userId),
            "new user should appear in the admin list before deletion");

        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + userId).then().statusCode(204);

        // User is gone.
        Response after = given().cookies(admin).when().get("/api/admin/users");
        after.then().statusCode(200);
        assertFalse(after.jsonPath().getList("id").contains(userId),
            "user should be absent from the admin list after deletion");

        // Audit row USER_DELETED references the deleted user.
        Response audit = given().cookies(admin)
            .queryParam("action", "USER_DELETED").queryParam("size", 200)
            .when().get("/api/admin/audit/logs");
        List<Map<String, Object>> rows = audit.jsonPath().getList("results");
        assertTrue(rows.stream().anyMatch(r -> userId.equals(r.get("resourceId"))),
            "audit trail must reference the specific deleted user id");
    }

    // ---------- helpers ----------

    private String createProject(Map<String, String> cookies, String xsrf, String name) {
        return given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", name))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");
    }

    private void deleteProject(Map<String, String> cookies, String xsrf, String projectId) {
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId).then().statusCode(204);
    }

    private String createViewer(Map<String, String> admin, String xsrf, String username, String password) {
        return given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", password, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");
    }

    private void assign(Map<String, String> admin, String xsrf, String projectId, String userId) {
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("userId", userId))
            .when().post("/api/projects/" + projectId + "/assignments")
            .then().statusCode(201);
    }

    private String[] importTwoRevisions(Map<String, String> admin, String xsrf,
                                         String projectId, String sheet) {
        String svg1 = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"100\">" +
            "<title>" + sheet + "</title><rect width=\"10\" height=\"10\"/></svg>";
        String svg2 = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"200\">" +
            "<title>" + sheet + "</title><rect width=\"20\" height=\"20\"/></svg>";
        Response first = given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg1.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        first.then().statusCode(200).body("acceptedCount", equalTo(1));
        String drawingId = first.jsonPath().getString("results[0].drawingId");
        String rev1      = first.jsonPath().getString("results[0].revisionId");
        Response second = given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg2.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        second.then().statusCode(200).body("acceptedCount", equalTo(1));
        String rev2 = second.jsonPath().getString("results[0].revisionId");
        return new String[]{drawingId, rev1, rev2};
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
