package com.viewer.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.common.ApiError;
import com.viewer.common.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Renders consistent ApiError JSON for Spring Security rejections (CSRF,
 * unauthenticated access) rather than the framework's default empty body.
 */
@Component
public class ApiSecurityEntryPoints {

    private final ObjectMapper objectMapper;

    public ApiSecurityEntryPoints(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public AccessDeniedHandler accessDeniedHandler() {
        return (HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex) ->
            write(response, HttpServletResponse.SC_FORBIDDEN,
                ApiError.of(ErrorCodes.FORBIDDEN, "Forbidden"));
    }

    public AuthenticationEntryPoint authenticationEntryPoint() {
        return (HttpServletRequest request, HttpServletResponse response, AuthenticationException ex) ->
            write(response, HttpServletResponse.SC_UNAUTHORIZED,
                ApiError.of(ErrorCodes.UNAUTHENTICATED, "Authentication required"));
    }

    private void write(HttpServletResponse response, int status, ApiError body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
