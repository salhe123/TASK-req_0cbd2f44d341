package com.viewer.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.common.ApiError;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;

@Component
@Order(10)
public class SessionAuthenticationFilter extends OncePerRequestFilter {

    private static final Set<String> PUBLIC_PATHS = Set.of(
        "/api/auth/login",
        "/actuator/health"
    );

    private final SessionService sessionService;
    private final ObjectMapper objectMapper;

    public SessionAuthenticationFilter(SessionService sessionService, ObjectMapper objectMapper) {
        this.sessionService = sessionService;
        this.objectMapper = objectMapper;
    }

    public static boolean isPublic(String path) {
        if (PUBLIC_PATHS.contains(path)) return true;
        return !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (isPublic(path)) {
            chain.doFilter(request, response);
            return;
        }

        String rawToken = extractToken(request);
        if (rawToken == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                ApiError.of(ErrorCodes.UNAUTHENTICATED, "Authentication required"));
            return;
        }
        try {
            User user = sessionService.validateAndTouch(rawToken);
            request.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, user);
            request.setAttribute(CurrentUser.TOKEN_ATTRIBUTE, rawToken);
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                user, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
            SecurityContextHolder.getContext().setAuthentication(auth);
            chain.doFilter(request, response);
        } catch (ApiException ex) {
            writeError(response, ex.getStatus().value(),
                ApiError.of(ex.getCode(), ex.getMessage(), ex.getDetails()));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String extractToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) {
            if (SessionService.COOKIE_NAME.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    private void writeError(HttpServletResponse response, int status, ApiError body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
