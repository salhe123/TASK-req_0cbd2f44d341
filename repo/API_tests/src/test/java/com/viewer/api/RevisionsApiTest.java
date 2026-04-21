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
class RevisionsApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void pinUnpinSoftDeleteFlowAndVisibility() {
        Ctx c = setupTwoRevisionsOnOneDrawing();
        String xsrf = c.adminCookies.get("XSRF-TOKEN");

        // Pin revision 1.
        given().cookies(c.adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().post("/api/drawings/" + c.drawingId + "/revisions/" + c.r1 + ":pin")
            .then().statusCode(200)
            .body("status", equalTo("PINNED"));

        // Unpin revision 1.
        given().cookies(c.adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().post("/api/drawings/" + c.drawingId + "/revisions/" + c.r1 + ":unpin")
            .then().statusCode(200)
            .body("status", equalTo("ACTIVE"));

        // Soft-delete revision 2.
        given().cookies(c.adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().post("/api/drawings/" + c.drawingId + "/revisions/" + c.r2 + ":soft-delete")
            .then().statusCode(200)
            .body("status", equalTo("SOFT_DELETED"));

        // Admin sees SOFT_DELETED in the list.
        given().cookies(c.adminCookies)
            .when().get("/api/drawings/" + c.drawingId + "/revisions")
            .then().statusCode(200)
            .body("id", hasItems(c.r1, c.r2));

        // Viewer (project-assigned) must NOT see the soft-deleted revision.
        Map<String, String> viewerCookies = c.viewerCookies;
        given().cookies(viewerCookies)
            .when().get("/api/drawings/" + c.drawingId + "/revisions")
            .then().statusCode(200)
            .body("id", hasItem(c.r1))
            .body("id", not(hasItem(c.r2)));

        // Viewer 404 on direct access to soft-deleted revision's layers.
        given().cookies(viewerCookies)
            .when().get("/api/drawings/" + c.drawingId + "/revisions/" + c.r2 + "/layers")
            .then().statusCode(404);

        cleanup(c);
    }

    @Test
    @Order(2)
    void compareEndpointReturnsLeftAndRight() {
        Ctx c = setupTwoRevisionsOnOneDrawing();

        given().cookies(c.adminCookies)
            .queryParam("left", c.r1).queryParam("right", c.r2)
            .when().get("/api/drawings/" + c.drawingId + "/revisions/compare")
            .then().statusCode(200)
            .body("drawingId", equalTo(c.drawingId))
            .body("left.id", equalTo(c.r1))
            .body("right.id", equalTo(c.r2))
            .body("left.fileUrl", containsString("/file"))
            .body("right.fileUrl", containsString("/file"));

        cleanup(c);
    }

    @Test
    @Order(3)
    void compareWithRevisionFromAnotherDrawingIs404() {
        Ctx a = setupTwoRevisionsOnOneDrawing();
        // Make a SECOND drawing by importing a different sheet name.
        String xsrf = a.adminCookies.get("XSRF-TOKEN");
        String secondSheet = "COMP-B-" + Math.abs(System.nanoTime() % 10000);
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>" + secondSheet + "</title></svg>";
        Response importResp = given()
            .cookies(a.adminCookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", secondSheet + ".svg", svg.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + a.projectId + "/drawings:batch-import");
        importResp.then().statusCode(200);
        String foreignRevision = importResp.jsonPath().getString("results[0].revisionId");

        given().cookies(a.adminCookies)
            .queryParam("left", a.r1).queryParam("right", foreignRevision)
            .when().get("/api/drawings/" + a.drawingId + "/revisions/compare")
            .then().statusCode(404);

        cleanup(a);
    }

    @Test
    @Order(4)
    void viewerCannotPinOrUnpin() {
        Ctx c = setupTwoRevisionsOnOneDrawing();
        given().cookies(c.viewerCookies).header("X-XSRF-TOKEN", c.viewerCookies.get("XSRF-TOKEN"))
            .when().post("/api/drawings/" + c.drawingId + "/revisions/" + c.r1 + ":pin")
            .then().statusCode(403);
        cleanup(c);
    }

    // ---- helpers ----

    private record Ctx(Map<String, String> adminCookies, Map<String, String> viewerCookies,
                       String viewerId, String projectId, String drawingId,
                       String r1, String r2) {}

    private Ctx setupTwoRevisionsOnOneDrawing() {
        Map<String, String> adminCookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = adminCookies.get("XSRF-TOKEN");

        String projectId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "Rev-" + System.nanoTime()))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        String sheet = "REV-" + Math.abs(System.nanoTime() % 10000);
        String svg1 = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"100\">" +
            "<title>" + sheet + "</title><rect width=\"10\" height=\"10\"/></svg>";
        String svg2 = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"200\">" +
            "<title>" + sheet + "</title><rect width=\"20\" height=\"20\"/></svg>";

        Response firstImport = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg1.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        firstImport.then().statusCode(200);
        String drawingId = firstImport.jsonPath().getString("results[0].drawingId");
        String r1 = firstImport.jsonPath().getString("results[0].revisionId");

        Response secondImport = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg2.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        secondImport.then().statusCode(200);
        String r2 = secondImport.jsonPath().getString("results[0].revisionId");

        String viewerName = "revviewer-" + System.nanoTime();
        String viewerPass = "viewer-secret";
        String viewerId = given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", viewerName, "password", viewerPass, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");
        given()
            .cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("userId", viewerId))
            .when().post("/api/projects/" + projectId + "/assignments")
            .then().statusCode(201);

        Map<String, String> viewerCookies = loginAs(viewerName, viewerPass);
        return new Ctx(adminCookies, viewerCookies, viewerId, projectId, drawingId, r1, r2);
    }

    private void cleanup(Ctx c) {
        String xsrf = c.adminCookies.get("XSRF-TOKEN");
        given().cookies(c.adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + c.viewerId).then().statusCode(204);
        given().cookies(c.adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + c.projectId).then().statusCode(204);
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
        return cookies;
    }
}
