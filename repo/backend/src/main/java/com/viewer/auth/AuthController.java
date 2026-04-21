package com.viewer.auth;

import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.config.AuthProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthProperties properties;

    public AuthController(AuthService authService, AuthProperties properties) {
        this.authService = authService;
        this.properties = properties;
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank String newPassword) {}

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginRequest req,
                                                     HttpServletRequest http,
                                                     HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(req.username(), req.password(), sourceIp(http));
        long maxAge = properties.getSession().getIdleTimeoutMinutes() * 60L;
        response.addHeader("Set-Cookie", buildCookie(result.session().rawToken(), maxAge).toString());
        response.addHeader("Set-Cookie", buildCsrfCookie(UUID.randomUUID().toString(), maxAge).toString());
        return ResponseEntity.ok(sessionPayload(result.user(), result.session().entity().getExpiresAt()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest http,
                                                      HttpServletResponse response) {
        User actor = CurrentUser.from(http);
        String token = CurrentUser.token(http);
        authService.logout(actor, token, sourceIp(http));
        response.addHeader("Set-Cookie", clearCookie().toString());
        response.addHeader("Set-Cookie", clearCsrfCookie().toString());
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    @GetMapping("/session")
    public ResponseEntity<Map<String, Object>> session(HttpServletRequest http) {
        User user = CurrentUser.from(http);
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.UNAUTHENTICATED, "No active session");
        }
        Instant expiresAt = Instant.now().plusSeconds(
            properties.getSession().getIdleTimeoutMinutes() * 60L);
        return ResponseEntity.ok(sessionPayload(user, expiresAt));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Map<String, String>> changePassword(@Valid @RequestBody ChangePasswordRequest req,
                                                              HttpServletRequest http) {
        User actor = CurrentUser.from(http);
        if (actor == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.UNAUTHENTICATED, "Authentication required");
        }
        authService.changePassword(actor, req.currentPassword(), req.newPassword(), sourceIp(http));
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    private Map<String, Object> sessionPayload(User user, Instant sessionExpiresAt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", user.getId().toString());
        body.put("username", user.getUsername());
        body.put("role", user.getRole().name());
        body.put("sessionExpiresAt", sessionExpiresAt.toString());
        return body;
    }

    private ResponseCookie buildCookie(String token, long maxAgeSeconds) {
        return ResponseCookie.from(SessionService.COOKIE_NAME, token)
            .httpOnly(true)
            .secure(properties.getCookie().isSecure())
            .sameSite("Strict")
            .path("/")
            .maxAge(maxAgeSeconds)
            .build();
    }

    private ResponseCookie clearCookie() {
        return ResponseCookie.from(SessionService.COOKIE_NAME, "")
            .httpOnly(true)
            .secure(properties.getCookie().isSecure())
            .sameSite("Strict")
            .path("/")
            .maxAge(0)
            .build();
    }

    private ResponseCookie buildCsrfCookie(String token, long maxAgeSeconds) {
        // Readable by the SPA (double-submit pattern). Spring Security's
        // CookieCsrfTokenRepository reads this cookie name by default.
        return ResponseCookie.from("XSRF-TOKEN", token)
            .httpOnly(false)
            .secure(properties.getCookie().isSecure())
            .sameSite("Strict")
            .path("/")
            .maxAge(maxAgeSeconds)
            .build();
    }

    private ResponseCookie clearCsrfCookie() {
        return ResponseCookie.from("XSRF-TOKEN", "")
            .httpOnly(false)
            .secure(properties.getCookie().isSecure())
            .sameSite("Strict")
            .path("/")
            .maxAge(0)
            .build();
    }

    private String sourceIp(HttpServletRequest request) {
        return com.viewer.common.SourceIp.from(request);
    }
}
