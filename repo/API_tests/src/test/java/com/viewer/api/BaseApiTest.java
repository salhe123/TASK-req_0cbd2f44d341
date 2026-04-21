package com.viewer.api;

import io.restassured.RestAssured;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import org.junit.jupiter.api.BeforeAll;

public abstract class BaseApiTest {

    @BeforeAll
    static void configure() {
        String baseUri = System.getenv().getOrDefault("API_BASE_URL", "http://api:8080");
        RestAssured.baseURI = baseUri;
        RestAssured.config = RestAssuredConfig.config().httpClient(
            HttpClientConfig.httpClientConfig()
                .setParam("http.connection.timeout", 10000)
                .setParam("http.socket.timeout", 30000)
        );
    }
}
