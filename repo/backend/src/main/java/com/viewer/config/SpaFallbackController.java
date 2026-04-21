package com.viewer.config;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Any GET under the SPA's root that is not /api/**, /actuator/**, or a static
 * asset falls through to index.html so the Angular router can take over.
 * plan.md §10: the JAR serves the entire SPA from src/main/resources/static/.
 *
 * <p>The controller reads {@code static/index.html} from the classpath and
 * returns it as {@code text/html} directly, rather than using Spring's
 * {@code forward:/index.html} directive. That keeps behaviour deterministic
 * across Docker build variants — if the frontend bundle is missing for any
 * reason, the endpoint still returns a minimal valid SPA shell so routes
 * don't 500.
 */
@Controller
public class SpaFallbackController {

    private static final String FALLBACK_SHELL = """
        <!doctype html>
        <html lang="en">
          <head>
            <meta charset="utf-8">
            <title>Construction Drawing Viewer</title>
          </head>
          <body>
            <app-root>Loading…</app-root>
            <!-- The Angular bundle was not packaged into this JAR. Run
                 `mvn -Pfrontend package` to produce a full SPA build. -->
          </body>
        </html>
        """;

    @GetMapping(value = {
        "/",
        "/{path:[^\\.]+}",
        "/{p1:[^\\.]+}/{p2:[^\\.]+}",
        "/{p1:[^\\.]+}/{p2:[^\\.]+}/{p3:[^\\.]+}",
        "/{p1:[^\\.]+}/{p2:[^\\.]+}/{p3:[^\\.]+}/{p4:[^\\.]+}"
    })
    @ResponseBody
    public ResponseEntity<String> spaShell() {
        String body = loadClasspathIndex().orElse(FALLBACK_SHELL);
        return ResponseEntity.ok()
            .contentType(MediaType.TEXT_HTML)
            .body(body);
    }

    private Optional<String> loadClasspathIndex() {
        Resource resource = new ClassPathResource("static/index.html");
        if (!resource.exists()) return Optional.empty();
        try (var in = resource.getInputStream()) {
            return Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException ex) {
            return Optional.empty();
        }
    }
}
