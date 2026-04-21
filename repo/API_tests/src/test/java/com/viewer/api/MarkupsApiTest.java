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

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MarkupsApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void markupCrudRoundTripIncludingSoftDelete() {
        Ctx c = setupRevision();
        String xsrf = c.cookies.get("XSRF-TOKEN");

        // CREATE — valid PIN
        String markupId = given()
            .cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "PIN",
                "geometry", Map.of("x", 10, "y", 20),
                "noteText", "first pin",
                "color", "RED"))
            .when().post("/api/revisions/" + c.revisionId + "/markups")
            .then().statusCode(201)
            .body("type", equalTo("PIN"))
            .body("color", equalTo("RED"))
            .extract().jsonPath().getString("id");

        // LIST
        given().cookies(c.cookies)
            .when().get("/api/revisions/" + c.revisionId + "/markups")
            .then().statusCode(200)
            .body("id", hasItem(markupId));

        // UPDATE
        given().cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "geometry", Map.of("x", 15, "y", 25),
                "noteText", "edited pin",
                "color", "RED"))
            .when().put("/api/revisions/" + c.revisionId + "/markups/" + markupId)
            .then().statusCode(200)
            .body("noteText", equalTo("edited pin"));

        // SOFT-DELETE
        given().cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/revisions/" + c.revisionId + "/markups/" + markupId)
            .then().statusCode(204);

        // LIST after delete → gone
        given().cookies(c.cookies)
            .when().get("/api/revisions/" + c.revisionId + "/markups")
            .then().statusCode(200)
            .body("id", not(hasItem(markupId)));

        cleanup(c);
    }

    @Test
    @Order(2)
    void pinWithWrongColorRejected() {
        Ctx c = setupRevision();
        String xsrf = c.cookies.get("XSRF-TOKEN");
        given().cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "PIN",
                "geometry", Map.of("x", 1, "y", 1),
                "noteText", "", "color", "BLUE"))
            .when().post("/api/revisions/" + c.revisionId + "/markups")
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));
        cleanup(c);
    }

    @Test
    @Order(3)
    void sketchWithTooManyPointsRejected() {
        Ctx c = setupRevision();
        String xsrf = c.cookies.get("XSRF-TOKEN");

        List<Map<String, Object>> pts = new java.util.ArrayList<>();
        for (int i = 0; i < 2001; i++) pts.add(Map.of("x", i, "y", 0));

        given().cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "SKETCH",
                "geometry", Map.of("strokeWidth", 2, "points", pts),
                "color", "BLUE"))
            .when().post("/api/revisions/" + c.revisionId + "/markups")
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));

        cleanup(c);
    }

    @Test
    @Order(4)
    void copyToRevisionSetsCopiedFromMarkupId() {
        Ctx c = setupRevision();
        String xsrf = c.cookies.get("XSRF-TOKEN");

        // Import a second revision for the same drawing by uploading a different SVG
        // body — matches same sheet name so it becomes revision 2.
        String svg2 = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"200\">" +
            "<title>" + c.sheetName + "</title><rect width=\"200\" height=\"200\"/></svg>";
        Response second = given()
            .cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", c.sheetName + ".svg", svg2.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + c.projectId + "/drawings:batch-import");
        second.then().statusCode(200);
        String secondRev = second.jsonPath().getString("results[0].revisionId");
        assertNotNull(secondRev);

        // Create a source markup on revision 1.
        String sourceId = given()
            .cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "PIN",
                "geometry", Map.of("x", 3, "y", 4),
                "noteText", "copy source",
                "color", "RED"))
            .when().post("/api/revisions/" + c.revisionId + "/markups")
            .then().statusCode(201).extract().jsonPath().getString("id");

        // Copy into revision 2.
        Response copyResp = given()
            .cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("targetRevisionId", secondRev, "markupIds", List.of(sourceId)))
            .when().post("/api/revisions/" + c.revisionId + "/markups:copy-to-revision");
        copyResp.then().statusCode(200)
            .body("size()", equalTo(1))
            .body("[0].copiedFromMarkupId", equalTo(sourceId))
            .body("[0].drawingRevisionId", equalTo(secondRev));

        cleanup(c);
    }

    @Test
    @Order(5)
    void pngExportReturnsImagePng() {
        Ctx c = setupRevision();
        String xsrf = c.cookies.get("XSRF-TOKEN");

        Response export = given()
            .cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "visibleLayers", List.of(),
                "includeMarkups", true,
                "zoomPercent", 100,
                "rotationDegrees", 0))
            .when().post("/api/revisions/" + c.revisionId + "/markups:export-png");
        export.then().statusCode(200);
        assertTrue(export.getContentType().startsWith("image/png"));
        assertTrue(export.asByteArray().length > 0);

        cleanup(c);
    }

    @Test
    @Order(6)
    void highlightRectWithZeroWidthRejected() {
        Ctx c = setupRevision();
        String xsrf = c.cookies.get("XSRF-TOKEN");

        given().cookies(c.cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "HIGHLIGHT_RECT",
                "geometry", Map.of("x", 0, "y", 0, "width", 0, "height", 10),
                "color", "GREEN"))
            .when().post("/api/revisions/" + c.revisionId + "/markups")
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"));

        cleanup(c);
    }

    // ---- helpers ----

    private record Ctx(Map<String, String> cookies, String projectId, String sheetName,
                       String drawingId, String revisionId) {}

    private Ctx setupRevision() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "Markups-" + System.nanoTime()))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        String sheetName = "MK-" + Math.abs(System.nanoTime() % 10000);
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"100\">" +
            "<title>" + sheetName + "</title><rect width=\"200\" height=\"100\"/></svg>";
        Response importResp = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheetName + ".svg", svg.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        importResp.then().statusCode(200).body("acceptedCount", equalTo(1));

        String drawingId = importResp.jsonPath().getString("results[0].drawingId");
        String revisionId = importResp.jsonPath().getString("results[0].revisionId");
        return new Ctx(cookies, projectId, sheetName, drawingId, revisionId);
    }

    private void cleanup(Ctx c) {
        given().cookies(c.cookies).header("X-XSRF-TOKEN", c.cookies.get("XSRF-TOKEN"))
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
        return cookies;
    }
}
