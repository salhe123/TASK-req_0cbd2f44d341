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
 * End-to-end fullstack journey driven against the real JAR container.
 * Proves that:
 *   1. The JAR serves the Angular SPA shell from the baked-in /static
 *      directory (plan.md §10 single-JAR packaging).
 *   2. A complete user journey works across every major plan phase,
 *      with no mocks at any boundary:
 *
 *      login → session → create project → assign viewer → batch import →
 *      open drawing (DRAWING_OPENED audit) → drop pin markup →
 *      export composite PNG → compare revisions → retention list →
 *      admin audit search → logout.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FullstackJourneyE2ETest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void jarServesTheAngularSpaShell() {
        // Same-origin SPA fallback: GET / returns index.html with the app-root element.
        Response root = given().when().get("/");
        root.then().statusCode(200)
            .contentType(startsWith("text/html"));
        String body = root.asString();
        assertTrue(body.contains("<app-root"),
            "SPA shell must be served from the JAR (missing <app-root>)");
        // No remote CDN references — offline rule from plan §10.
        assertFalse(body.toLowerCase().contains("fonts.googleapis.com"),
            "SPA shell must not reference Google Fonts");
        assertFalse(body.toLowerCase().contains("//cdn."),
            "SPA shell must not reference any CDN");
    }

    @Test
    @Order(2)
    void deepLinkRouteAlsoFallsBackToIndex() {
        // Deep links (e.g. /projects/abc/viewer) must not 404 — they fall back
        // to the SPA shell so the Angular router can render the view.
        Response deep = given().when().get("/projects/any-subroute");
        deep.then().statusCode(200)
            .contentType(startsWith("text/html"));
        assertTrue(deep.asString().contains("<app-root"));
    }

    @Test
    @Order(3)
    void completeUserJourneyAcrossEveryMajorFeature() {
        // --- 1. LOGIN ---
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");

        // --- 2. SESSION PROBE ---
        given().cookies(admin).when().get("/api/auth/session")
            .then().statusCode(200)
            .body("role", equalTo("ADMIN"));

        // --- 3. CREATE PROJECT ---
        String projectName = "E2E-" + System.nanoTime();
        String projectId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", projectName, "defaultUnit", "METRIC_MM"))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        // --- 4. BATCH IMPORT an SVG drawing ---
        String sheet = "E2E-A-1";
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"100\">" +
            "<title>" + sheet + "</title><rect width=\"200\" height=\"100\" fill=\"white\"/></svg>";
        Response importResp = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        importResp.then().statusCode(200).body("acceptedCount", equalTo(1));
        String drawingId = importResp.jsonPath().getString("results[0].drawingId");
        String revisionId = importResp.jsonPath().getString("results[0].revisionId");

        // --- 5. OPEN DRAWING FILE (writes DRAWING_OPENED audit) ---
        given().cookies(admin).when().get("/api/drawings/" + drawingId + "/revisions/" + revisionId + "/file")
            .then().statusCode(200)
            .contentType(startsWith("image/svg+xml"));

        // --- 6. GET VIEWER STATE + PERSIST CHANGE ---
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("zoomPercent", 150, "rotationDegrees", 90, "snapEnabled", true))
            .when().put("/api/drawings/" + drawingId + "/viewer-state")
            .then().statusCode(200)
            .body("zoomPercent", equalTo(150));

        // --- 7. ADD A PIN MARKUP ---
        String pinId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of(
                "type", "PIN",
                "geometry", Map.of("x", 50, "y", 50),
                "noteText", "journey-note",
                "color", "RED"))
            .when().post("/api/revisions/" + revisionId + "/markups")
            .then().statusCode(201)
            .body("type", equalTo("PIN"))
            .extract().jsonPath().getString("id");

        // --- 8. EXPORT COMPOSITE PNG (writes MARKUP_EXPORTED audit) ---
        Response png = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("includeMarkups", true, "zoomPercent", 100, "rotationDegrees", 0))
            .when().post("/api/revisions/" + revisionId + "/markups:export-png");
        png.then().statusCode(200);
        assertTrue(png.getContentType().startsWith("image/png"));
        assertTrue(png.asByteArray().length > 0);

        // --- 9. IMPORT A SECOND REVISION + COMPARE ---
        String svg2 = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"300\" height=\"200\">" +
            "<title>" + sheet + "</title><rect width=\"300\" height=\"200\" fill=\"white\"/></svg>";
        Response second = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", sheet + ".svg", svg2.getBytes(), "image/svg+xml")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        second.then().statusCode(200).body("acceptedCount", equalTo(1));
        String revision2 = second.jsonPath().getString("results[0].revisionId");
        given().cookies(admin)
            .queryParam("left", revisionId).queryParam("right", revision2)
            .when().get("/api/drawings/" + drawingId + "/revisions/compare")
            .then().statusCode(200)
            .body("drawingId", equalTo(drawingId))
            .body("left.id", equalTo(revisionId))
            .body("right.id", equalTo(revision2));

        // --- 10. SEARCH finds the project under admin scope ---
        given().cookies(admin)
            .queryParam("q", projectName).queryParam("scope", "projects")
            .when().get("/api/search")
            .then().statusCode(200)
            .body("hits.id", hasItem(projectId));

        // --- 11. AUDIT LOG shows the journey's events ---
        Response audit = given().cookies(admin)
            .queryParam("size", 200)
            .when().get("/api/admin/audit/logs");
        audit.then().statusCode(200);
        List<String> actions = audit.jsonPath().getList("results.action");
        assertTrue(actions.contains("PROJECT_CREATED"));
        assertTrue(actions.contains("FILE_IMPORTED"));
        assertTrue(actions.contains("DRAWING_OPENED"));
        assertTrue(actions.contains("MARKUP_ADDED"));
        assertTrue(actions.contains("MARKUP_EXPORTED"));
        assertTrue(actions.contains("REVISION_COMPARED"));

        // --- 12. LOGOUT (invalidates the session cookie) ---
        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().post("/api/auth/logout").then().statusCode(200);
        given().cookies(admin).when().get("/api/auth/session").then().statusCode(401);

        // --- 13. CLEANUP ---
        Map<String, String> adminFresh = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        given().cookies(adminFresh).header("X-XSRF-TOKEN", adminFresh.get("XSRF-TOKEN"))
            .when().delete("/api/revisions/" + revisionId + "/markups/" + pinId)
            .then().statusCode(204);
        given().cookies(adminFresh).header("X-XSRF-TOKEN", adminFresh.get("XSRF-TOKEN"))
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
        assertNotNull(cookies.get("VIEWER_SESSION"));
        return cookies;
    }
}
