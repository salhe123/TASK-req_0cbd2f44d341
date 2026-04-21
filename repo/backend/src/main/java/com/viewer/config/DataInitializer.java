package com.viewer.config;

import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.auth.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (userRepository.countByRole(Role.ADMIN) > 0) {
            return;
        }
        String username = firstNonBlank(cfg("ADMIN_USERNAME"), "admin");
        String passwordEnv = cfg("ADMIN_PASSWORD");
        if (passwordEnv == null || passwordEnv.isBlank()) {
            // Refuse to seed a predictable default admin unless the operator
            // explicitly opts in via VIEWER_ALLOW_DEFAULT_ADMIN=true (intended
            // for first-boot dev setups and integration tests). Production
            // deployments must supply ADMIN_PASSWORD explicitly.
            if (!"true".equalsIgnoreCase(cfg("VIEWER_ALLOW_DEFAULT_ADMIN"))) {
                throw new IllegalStateException(
                    "No ADMIN_PASSWORD set and no admin account exists. Refusing to boot with a "
                        + "default password. Set ADMIN_PASSWORD (and optionally ADMIN_USERNAME), "
                        + "or set VIEWER_ALLOW_DEFAULT_ADMIN=true for a non-production first boot.");
            }
            log.warn("SECURITY WARNING: Bootstrapping with default credentials (username='admin', "
                + "password='admin') because VIEWER_ALLOW_DEFAULT_ADMIN=true. Change the password "
                + "immediately — this mode is for first-boot bring-up only.");
        }
        String password = passwordEnv != null && !passwordEnv.isBlank() ? passwordEnv : "admin";
        if (userRepository.existsByUsername(username)) {
            return;
        }
        User admin = new User();
        admin.setUsername(username);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setRole(Role.ADMIN);
        admin.setActive(true);
        userRepository.save(admin);
    }

    /**
     * Read config from env var first, then system property (lower-cased with
     * dashes — {@code VIEWER_ALLOW_DEFAULT_ADMIN} → {@code viewer.allow-default-admin}).
     * System-property fallback lets unit tests override without touching the
     * JVM's process-level environment block.
     */
    private static String cfg(String envName) {
        String v = System.getenv(envName);
        if (v != null) return v;
        String propName = envName.toLowerCase().replace('_', '.');
        // Also try the direct dot-separated form for convenience.
        v = System.getProperty(propName);
        if (v != null) return v;
        return System.getProperty(envName.toLowerCase().replaceAll("_", "-"));
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }
}
