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
class DrawingImportApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void mixedBatchProducesPerFileResultArray() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = createProject(cookies, xsrf, "Import-" + System.nanoTime());

        byte[] dxfGood = validDxf("A-101", 4).getBytes();
        byte[] dxfDup = dxfGood;
        byte[] dxfDifferent = validDxf("A-101", 4, "rev2").getBytes();
        byte[] svgGood = ("<svg xmlns=\"http://www.w3.org/2000/svg\">" +
            "<title>A-200</title><rect width=\"10\" height=\"10\"/></svg>").getBytes();
        byte[] broken = "not a drawing".getBytes();

        // First upload: A-101.dxf + A-200.svg + broken.dxf
        Response first = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", "A-101.dxf", dxfGood, "application/dxf")
            .multiPart("files", "A-200.svg", svgGood, "image/svg+xml")
            .multiPart("files", "broken.dxf", broken, "application/dxf")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        first.then().statusCode(200)
            .body("results.size()", equalTo(3))
            .body("acceptedCount", equalTo(2))
            .body("rejectedCount", equalTo(1));

        // Second upload: same DXF again → DUPLICATE_REVISION;
        // A-101 with different bytes → ACCEPTED as revision 2.
        Response second = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", "A-101.dxf", dxfDup, "application/dxf")
            .multiPart("files", "A-101.dxf", dxfDifferent, "application/dxf")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        second.then().statusCode(200);

        // At least one DUPLICATE_REVISION and at least one ACCEPTED with revisionNumber 2
        String body = second.asString();
        assertTrue(body.contains("DUPLICATE_REVISION"),
            "re-uploading identical bytes must yield DUPLICATE_REVISION");
        assertTrue(body.contains("\"revisionNumber\":2"),
            "second unique hash for same sheet must be revision 2");

        // Cleanup.
        deleteProject(cookies, xsrf, projectId);
    }

    @Test
    @Order(2)
    void unsupportedExtensionIsReportedAsInvalidFormat() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = createProject(cookies, xsrf, "ImportExt-" + System.nanoTime());

        Response r = given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("files", "garbage.pdf", "not svg or dxf".getBytes(), "application/pdf")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import");
        r.then().statusCode(200)
            .body("acceptedCount", equalTo(0))
            .body("rejectedCount", equalTo(1))
            .body("results[0].status", equalTo("INVALID_FORMAT"));

        deleteProject(cookies, xsrf, projectId);
    }

    @Test
    @Order(3)
    void emptyBatchIsRejectedWithValidationFailed() {
        Map<String, String> cookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = cookies.get("XSRF-TOKEN");
        String projectId = createProject(cookies, xsrf, "ImportEmpty-" + System.nanoTime());

        // Post a multipart form with no "files" part. Spring MVC raises
        // MissingServletRequestParameterException which the GlobalExceptionHandler
        // maps to a deterministic 400 validation_failed (never 500).
        given()
            .cookies(cookies).header("X-XSRF-TOKEN", xsrf)
            .multiPart("unrelated", "placeholder", "x".getBytes())
            .when().post("/api/projects/" + projectId + "/drawings:batch-import")
            .then().statusCode(400)
            .body("error", equalTo("validation_failed"))
            .body("message", not(emptyOrNullString()));

        deleteProject(cookies, xsrf, projectId);
    }

    @Test
    @Order(4)
    void viewerCannotImport() {
        Map<String, String> adminCookies = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = adminCookies.get("XSRF-TOKEN");
        String projectId = createProject(adminCookies, xsrf, "ImportAuthz-" + System.nanoTime());

        String viewerName = "importviewer-" + System.nanoTime();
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
        given()
            .cookies(viewerCookies).header("X-XSRF-TOKEN", viewerCookies.get("XSRF-TOKEN"))
            .multiPart("files", "A-1.dxf", validDxf("A-1", 4).getBytes(), "application/dxf")
            .when().post("/api/projects/" + projectId + "/drawings:batch-import")
            .then().statusCode(403);

        given().cookies(adminCookies).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + viewerId).then().statusCode(204);
        deleteProject(adminCookies, xsrf, projectId);
    }

    // ---- helpers ----

    private String createProject(Map<String, String> cookies, String xsrf, String name) {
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
        assertNotNull(cookies.get("VIEWER_SESSION"));
        return cookies;
    }

    private static String validDxf(String sheetName, int insUnits) {
        return validDxf(sheetName, insUnits, null);
    }

    private static String validDxf(String sheetName, int insUnits, String salt) {
        StringBuilder b = new StringBuilder();
        b.append("0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1021\n");
        b.append("9\n$SHEETNAME\n1\n").append(sheetName).append('\n');
        b.append("9\n$INSUNITS\n70\n").append(insUnits).append('\n');
        if (salt != null) b.append("9\n$EXTRA\n1\n").append(salt).append('\n');
        b.append("0\nENDSEC\n0\nEOF\n");
        return b.toString();
    }
}
