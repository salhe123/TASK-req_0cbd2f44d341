package com.viewer.common;

import java.util.Map;

public record ApiError(String error, String message, Map<String, Object> details) {
    public static ApiError of(String error, String message) {
        return new ApiError(error, message, Map.of());
    }

    public static ApiError of(String error, String message, Map<String, Object> details) {
        return new ApiError(error, message, details == null ? Map.of() : details);
    }
}
