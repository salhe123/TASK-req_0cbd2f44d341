package com.viewer.common;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Static façade for resolving the client source IP in audit calls. Reads the
 * trust flag from environment/system properties so controllers can stay
 * lightweight (no constructor injection churn). Operators that terminate TLS
 * behind a trusted reverse proxy can set {@code VIEWER_TRUST_FORWARDED_FOR=true}
 * to honour the {@code X-Forwarded-For} header; otherwise the TCP peer address
 * is used, which is non-spoofable by the client.
 */
public final class SourceIp {

    private SourceIp() {}

    public static String from(HttpServletRequest request) {
        if (request == null) return null;
        if (trustForwardedFor()) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                int comma = xff.indexOf(',');
                return (comma >= 0 ? xff.substring(0, comma) : xff).trim();
            }
        }
        return request.getRemoteAddr();
    }

    private static boolean trustForwardedFor() {
        String envValue = System.getenv("VIEWER_TRUST_FORWARDED_FOR");
        if (envValue != null) return "true".equalsIgnoreCase(envValue.trim());
        String propValue = System.getProperty("viewer.trust-forwarded-for");
        return "true".equalsIgnoreCase(propValue == null ? "" : propValue.trim());
    }
}
