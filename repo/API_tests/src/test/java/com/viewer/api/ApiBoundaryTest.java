package com.viewer.api;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.MultiPartSpecification;
import io.restassured.builder.MultiPartSpecBuilder;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Boundary tests that the other suites don't drive end-to-end:
 *   - rate-limit 120 pass, 121st → 429 account-level (plan §4 §cap rule)
 *   - batch-import 200-file cap rejection (plan §4)
 *   - backup /run-now triggers real pg_dump inside api container (plan §9)
 *   - account lockout 423 after 5 failed logins (plan §2)
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ApiBoundaryTest extends BaseApiTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "admin";

    @Test
    @Order(1)
    void oneTwentyFirstRequestWithinRollingWindowReturns429WithRetryAfter() {
        // Create a dedicated viewer so we don't poison the admin user's counter.
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");
        String uname = "rl-" + System.nanoTime();
        String pwd = "viewer-secret";
        String userId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", uname, "password", pwd, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        Map<String, String> dedicated = loginAs(uname, pwd);

        // Fire 120 authenticated GETs; all must stay 200.
        for (int i = 0; i < 120; i++) {
            int status = given().cookies(dedicated).when().get("/api/auth/session").statusCode();
            if (status != 200) {
                fail("request #" + (i + 1) + " expected 200 but got " + status);
            }
        }

        // The 121st request within the same rolling 60-second window must be rejected.
        Response over = given().cookies(dedicated).when().get("/api/auth/session");
        assertEquals(429, over.statusCode(),
            "121st request inside the rate-limit window must return 429");
        assertEquals("rate_limited", over.jsonPath().getString("error"));
        assertNotNull(over.getHeader("Retry-After"),
            "429 response must include a Retry-After header");

        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + userId).then().statusCode(204);
    }

    @Test
    @Order(2)
    void batchImportRejects201Files() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");
        String projectId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("name", "Cap-" + System.nanoTime()))
            .when().post("/api/projects").then().statusCode(201)
            .extract().jsonPath().getString("id");

        List<MultiPartSpecification> parts = new ArrayList<>();
        String stub = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>X</title></svg>";
        for (int i = 0; i < 201; i++) {
            parts.add(new MultiPartSpecBuilder(stub.getBytes())
                .fileName("f" + i + ".svg")
                .controlName("files")
                .mimeType("image/svg+xml")
                .build());
        }

        var request = given().cookies(admin).header("X-XSRF-TOKEN", xsrf);
        for (MultiPartSpecification p : parts) request = request.multiPart(p);
        Response resp = request.when().post("/api/projects/" + projectId + "/drawings:batch-import");

        resp.then().statusCode(400)
            .body("error", equalTo("validation_failed"));

        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/projects/" + projectId).then().statusCode(204);
    }

    @Test
    @Order(3)
    void backupRunNowTriggersRealPgDump() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");

        Response resp = given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().post("/api/admin/backups/run-now");
        resp.then().statusCode(201)
            .body("id", not(emptyOrNullString()))
            .body("filePath", allOf(containsString("backup_"), endsWith(".dump")))
            .body("sizeBytes", greaterThan(0));

        String id = resp.jsonPath().getString("id");

        // Subsequent list must include the new archive.
        given().cookies(admin)
            .when().get("/api/admin/backups")
            .then().statusCode(200)
            .body("id", hasItem(id));

        // An audit row for BACKUP_CREATED should now exist.
        given().cookies(admin)
            .queryParam("action", "BACKUP_CREATED")
            .queryParam("size", 5)
            .when().get("/api/admin/audit/logs")
            .then().statusCode(200)
            .body("results.action", hasItem("BACKUP_CREATED"));
    }

    @Test
    @Order(4)
    void fiveFailedLoginsReturnAccountLockedOnSixth() {
        Map<String, String> admin = loginAs(ADMIN_USERNAME, ADMIN_PASSWORD);
        String xsrf = admin.get("XSRF-TOKEN");
        String uname = "locksixth-" + System.nanoTime();
        String pwd = "initial-password-9";
        String userId = given()
            .cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .contentType(ContentType.JSON)
            .body(Map.of("username", uname, "password", pwd, "role", "VIEWER"))
            .when().post("/api/admin/users").then().statusCode(201)
            .extract().jsonPath().getString("id");

        // Attempts 1..5 all return 401 invalid_credentials; the lock is
        // stamped on the 5th failure but not observed until the next login.
        for (int i = 0; i < 5; i++) {
            given().contentType(ContentType.JSON)
                .body(Map.of("username", uname, "password", "wrong"))
                .when().post("/api/auth/login")
                .then().statusCode(401)
                .body("error", equalTo("invalid_credentials"));
        }

        // The 6th attempt (even with the correct password) observes the lock:
        // 423 account_locked per plan.md §2.
        given().contentType(ContentType.JSON)
            .body(Map.of("username", uname, "password", pwd))
            .when().post("/api/auth/login")
            .then().statusCode(423)
            .body("error", equalTo("account_locked"))
            .body("message", not(emptyOrNullString()));

        given().cookies(admin).header("X-XSRF-TOKEN", xsrf)
            .when().delete("/api/admin/users/" + userId).then().statusCode(204);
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
