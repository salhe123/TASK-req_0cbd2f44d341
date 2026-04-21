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
import static org.junit.jupiter.api.Assertions.assertNotNull;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ViewerStateApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void viewerStateFullRoundTripIncludingClampRejections() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");

        // Create a project and import a small SVG so we have a drawing to view.
        String projectId = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "ViewerState-" + System.nanoTime(), "defaultUnit", "METRIC_MM"))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"100\">" +
            "<title>VS-A-1</title><rect width=\"10\" height=\"10\"/></svg>";
        Response importResp = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", "vs.svg", svg.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        importResp.then().statusCode(200);
        String drawingId = importResp.jsonPath().getString("results[0].drawingId");
        String revisionId = importResp.jsonPath().getString("results[0].revisionId");

        // Initial GET returns defaults.
        given().cookies(cookies)
            .when().get("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(200)
            .body("zoomPercent", equalTo(100))
            .body("rotationDegrees", equalTo(0))
            .body("snapEnabled", equalTo(false));

        // PUT zoom below 10 rejected with zoom_out_of_range.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("zoomPercent", 9))
            .when().put("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(400)
            .body("error", equalTo("zoom_out_of_range"));

        // PUT zoom above 2000 rejected.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("zoomPercent", 2001))
            .when().put("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(400)
            .body("error", equalTo("zoom_out_of_range"));

        // PUT rotation outside whitelist rejected.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("rotationDegrees", 45))
            .when().put("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(400)
            .body("error", equalTo("invalid_rotation"));

        // Valid PUT persists values and hiddenLayers array.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("zoomPercent", 250, "rotationDegrees", 90,
                "panX", 10.5, "panY", -4.25,
                "hiddenLayers", List.of("WALLS", "DOORS"),
                "snapEnabled", true))
            .when().put("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(200)
            .body("zoomPercent", equalTo(250))
            .body("rotationDegrees", equalTo(90))
            .body("hiddenLayers", hasItems("WALLS", "DOORS"))
            .body("snapEnabled", equalTo(true));

        // Layers endpoint returns the list (SVG imports have no layers).
        given().cookies(cookies)
            .when().get("/api/drawings/" + drawingId + "/revisions/" + revisionId + "/layers")
            .then().statusCode(200)
            .body("$", instanceOf(java.util.List.class));

        // Measurement: 3,4,0,0 → 5 mm (project default METRIC_MM, drawing UNITLESS from SVG).
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "pointA", Map.of("x", 0, "y", 0),
                "pointB", Map.of("x", 3, "y", 4)))
            .when().post("/api/drawings/" + drawingId + "/revisions/" + revisionId + "/measure")
            .then().statusCode(200)
            .body("unit", equalTo("mm"))
            .body("distanceText", equalTo("5.00 mm"));

        // First file GET returns bytes.
        Response file = given().cookies(cookies)
            .when().get("/api/drawings/" + drawingId + "/revisions/" + revisionId + "/file");
        file.then().statusCode(200);
        String body = file.asString();
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("<svg"));

        // Cleanup.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId).then().statusCode(204);
    }

    @Test
    @Order(2)
    void measurementOnFeetInchesDrawingFormatsAsFeetInches() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");

        String projectId = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "Imperial-" + System.nanoTime(), "defaultUnit", "FEET_INCHES"))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        String dxf = "0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1021\n" +
            "9\n$SHEETNAME\n1\nA-200\n" +
            "9\n$INSUNITS\n70\n1\n" + // inches
            "0\nENDSEC\n0\nEOF\n";
        Response importResp = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", "A-200.dxf", dxf.getBytes(), "application/dxf")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        importResp.then().statusCode(200);
        String drawingId = importResp.jsonPath().getString("results[0].drawingId");
        String revisionId = importResp.jsonPath().getString("results[0].revisionId");

        // 147.5" measurement → "12' 3 1/2\"" per plan example.
        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "pointA", Map.of("x", 0, "y", 0),
                "pointB", Map.of("x", 147.5, "y", 0)))
            .when().post("/api/drawings/" + drawingId + "/revisions/" + revisionId + "/measure")
            .then().statusCode(200)
            .body("unit", equalTo("in"))
            .body("distanceText", equalTo("12' 3 1/2\""));

        given().cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId).then().statusCode(204);
    }

    @Test
    @Order(3)
    void viewerStateRequiresAuthentication() {
        given().when().get("/api/drawings/" + java.util.UUID.randomUUID() + "/viewer-state")
            .then().statusCode(401);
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
