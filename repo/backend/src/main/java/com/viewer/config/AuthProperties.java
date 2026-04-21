package com.viewer.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "viewer")
public class AuthProperties {

    private final Session session = new Session();
    private final Lockout lockout = new Lockout();
    private final RateLimit rateLimit = new RateLimit();
    private final Bcrypt bcrypt = new Bcrypt();
    private final Cookie cookie = new Cookie();

    public Session getSession() { return session; }
    public Lockout getLockout() { return lockout; }
    public RateLimit getRateLimit() { return rateLimit; }
    public Bcrypt getBcrypt() { return bcrypt; }
    public Cookie getCookie() { return cookie; }

    public static class Session {
        // Sessions are DB-backed opaque random tokens (see SessionService).
        // No HMAC signing key is used — tokens are validated by token-hash
        // lookup, so there is nothing to sign.
        private int idleTimeoutMinutes = 60;

        public int getIdleTimeoutMinutes() { return idleTimeoutMinutes; }
        public void setIdleTimeoutMinutes(int idleTimeoutMinutes) { this.idleTimeoutMinutes = idleTimeoutMinutes; }
    }

    public static class Cookie {
        private boolean secure = false;

        public boolean isSecure() { return secure; }
        public void setSecure(boolean secure) { this.secure = secure; }
    }

    public static class Lockout {
        private int maxFailedAttempts = 5;
        private int windowMinutes = 30;
        private int durationMinutes = 30;

        public int getMaxFailedAttempts() { return maxFailedAttempts; }
        public void setMaxFailedAttempts(int maxFailedAttempts) { this.maxFailedAttempts = maxFailedAttempts; }

        public int getWindowMinutes() { return windowMinutes; }
        public void setWindowMinutes(int windowMinutes) { this.windowMinutes = windowMinutes; }

        public int getDurationMinutes() { return durationMinutes; }
        public void setDurationMinutes(int durationMinutes) { this.durationMinutes = durationMinutes; }
    }

    public static class RateLimit {
        private int requestsPerMinute = 120;

        public int getRequestsPerMinute() { return requestsPerMinute; }
        public void setRequestsPerMinute(int requestsPerMinute) { this.requestsPerMinute = requestsPerMinute; }
    }

    public static class Bcrypt {
        private int strength = 12;

        public int getStrength() { return strength; }
        public void setStrength(int strength) { this.strength = strength; }
    }
}
