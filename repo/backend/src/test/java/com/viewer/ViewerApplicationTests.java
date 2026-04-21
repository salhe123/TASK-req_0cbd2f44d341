package com.viewer;

import com.viewer.common.ApiError;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class ViewerApplicationTests {

    @Test
    void contextLoads() {
        // Spring context boots successfully on the test profile.
    }

    @Test
    void apiErrorOfHelperPopulatesFields() {
        ApiError err = ApiError.of("forbidden", "Access denied");
        assertEquals("forbidden", err.error());
        assertEquals("Access denied", err.message());
        assertTrue(err.details().isEmpty());
    }
}
