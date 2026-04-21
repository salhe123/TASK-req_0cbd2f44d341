package com.viewer.api;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

class BackupsApiTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    void adminListingRequiresAuth() {
        given().when().get("/api/admin/backups")
            .then().statusCode(401);
    }

    @Test
    void viewerIsForbiddenFromBackupsList() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");
        String username = "bkp-viewer-" + System.nanoTime();
        String password = "viewer-secret";
        String id = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", username, "password", password, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        Map<String, String> viewer = loginAs(username, password);
        given().cookies(viewer).when().get("/api/admin/backups")
            .then().statusCode(403);

        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + id).then().statusCode(204);
    }

    @Test
    void adminCanListBackups() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        Response r = given().cookies(admin).when().get("/api/admin/backups");
        r.then().statusCode(200);
        assertNotNull(r.jsonPath().getList("$"));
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
