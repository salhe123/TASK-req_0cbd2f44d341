package com.viewer.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.viewer.auth.CurrentUser;
import com.viewer.auth.User;
import com.viewer.common.ApiError;
import com.viewer.common.ErrorCodes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Deque;
import java.util.Iterator;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Rolling 60-second request counter per authenticated user.
 * Exceeds limit → 429 rate_limited with Retry-After (seconds).
 * Only post-auth requests are counted (plan §2), so anonymous floods
 * cannot burn a real user's quota.
 */
@Component
@Order(20)
public class RateLimitFilter extends OncePerRequestFilter {

    static final long WINDOW_MILLIS = 60_000L;

    private final int limit;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private final Cache<UUID, Deque<Long>> buckets;

    public RateLimitFilter(AuthProperties properties, Clock clock, ObjectMapper objectMapper) {
        this.limit = properties.getRateLimit().getRequestsPerMinute();
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(5))
            .maximumSize(10_000)
            .build();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        User user = CurrentUser.from(request);
        if (user == null) {
            chain.doFilter(request, response);
            return;
        }
        long now = clock.millis();
        Deque<Long> deque = buckets.get(user.getId(), k -> new ConcurrentLinkedDeque<>());
        if (deque == null) {
            // Caffeine documents a nullable return; treat as "no bucket" and pass through.
            chain.doFilter(request, response);
            return;
        }
        synchronized (deque) {
            Iterator<Long> it = deque.iterator();
            while (it.hasNext()) {
                long ts = it.next();
                if (now - ts >= WINDOW_MILLIS) it.remove();
                else break;
            }
            if (deque.size() >= limit) {
                Long oldestBoxed = deque.peekFirst();
                long oldest = oldestBoxed == null ? now : oldestBoxed;
                long retryAfterMs = WINDOW_MILLIS - (now - oldest);
                long retryAfterSeconds = Math.max(1, (retryAfterMs + 999) / 1000);
                // Jakarta Servlet's HttpServletResponse does not expose a
                // named constant for 429; use the literal.
                response.setStatus(429);
                response.setContentType("application/json");
                response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
                response.getWriter().write(objectMapper.writeValueAsString(
                    ApiError.of(ErrorCodes.RATE_LIMITED,
                        "Too many requests; slow down")));
                return;
            }
            deque.addLast(now);
        }
        chain.doFilter(request, response);
    }

    /** Test hook. */
    public void reset() {
        buckets.invalidateAll();
    }
}
